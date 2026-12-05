package com.josiskino.fieldops.data.remote

import com.josiskino.fieldops.data.local.EvidenceFiles
import com.josiskino.fieldops.data.local.OutboxRow
import com.josiskino.fieldops.domain.Coordinates
import com.josiskino.fieldops.domain.DeviceRegistration
import com.josiskino.fieldops.domain.DrivingRoute
import com.josiskino.fieldops.domain.RouteRepository
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class ServerStatus(
    val id: String,
    val status: String,
    val revision: Long,
    val updatedAt: Long,
    val technicianId: String? = null,
    val acceptedAt: Long? = null,
)

internal sealed interface SendOutcome {
    data class Accepted(val status: ServerStatus) : SendOutcome
    data class Conflict(val status: ServerStatus) : SendOutcome
    data object Retry : SendOutcome
    data object Rejected : SendOutcome
}

internal interface SyncGateway {
    val changes: Flow<Unit>

    /** True when an accepted closure means the server stored its evidence files. */
    val uploadsEvidence: Boolean
    suspend fun send(operation: OutboxRow): SendOutcome
    suspend fun pull(): List<ServerStatus>
}

internal object LocalDemoGateway : SyncGateway, DeviceRegistration, RouteRepository {
    override val changes: Flow<Unit> = emptyFlow()
    override val uploadsEvidence = false
    override suspend fun drivingRoute(interventionId: String, origin: Coordinates): DrivingRoute? = null
    override suspend fun update(installationId: String, technicianId: String, token: String?): Boolean = true
    override suspend fun send(operation: OutboxRow): SendOutcome = SendOutcome.Accepted(
        ServerStatus(
            operation.interventionId,
            JSONObject(operation.payload).getString("status"),
            operation.baseRevision + 1,
            operation.createdAt,
            JSONObject(operation.payload).optString("technicianId").takeIf { it.isNotEmpty() },
            JSONObject(operation.payload).optLong("acceptedAt").takeIf { it > 0 },
        ),
    )

    override suspend fun pull(): List<ServerStatus> = emptyList()
}

internal class HttpSyncGateway(private val endpoint: String, private val files: EvidenceFiles) : SyncGateway, DeviceRegistration, RouteRepository {
    override val uploadsEvidence = true

    override val changes: Flow<Unit> = callbackFlow {
        val stream = connection("/events").apply {
            connectTimeout = 5_000
            readTimeout = 15_000
        }
        launch(Dispatchers.IO) {
            try {
                if (stream.responseCode != 200) throw IOException("Event stream unavailable")
                stream.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (line.startsWith("data: ") && trySend(Unit).isClosed) break
                    }
                }
                close(IOException("Event stream closed"))
            } catch (error: IOException) {
                close(error)
            }
        }
        awaitClose { stream.disconnect() }
    }.retryWhen { cause, _ ->
        if (cause !is IOException) return@retryWhen false
        emit(Unit)
        delay(5_000)
        true
    }.flowOn(Dispatchers.IO)

    override suspend fun drivingRoute(interventionId: String, origin: Coordinates): DrivingRoute? =
        withContext(Dispatchers.IO) {
            try {
                val body = JSONObject()
                    .put("interventionId", interventionId)
                    .put("latitude", origin.latitude)
                    .put("longitude", origin.longitude)
                    .toString().toByteArray(Charsets.UTF_8)
                val (code, response) = request("/route", body, "POST")
                if (code != 200) return@withContext null
                val route = JSONObject(response)
                val encoded = route.getJSONArray("points")
                val points = List(encoded.length()) { index ->
                    val point = encoded.getJSONArray(index)
                    Coordinates(point.getDouble(0), point.getDouble(1))
                }
                DrivingRoute(points, route.getInt("distanceMeters"), route.getLong("durationSeconds"))
            } catch (_: IOException) {
                null
            } catch (_: JSONException) {
                null
            }
        }

    override suspend fun update(installationId: String, technicianId: String, token: String?): Boolean =
        withContext(Dispatchers.IO) {
            val payload = JSONObject()
                .put("id", installationId)
                .put("technicianId", technicianId)
                .put("token", token ?: JSONObject.NULL)
                .toString().toByteArray(Charsets.UTF_8)
            val (code, _) = request("/devices", payload, "POST")
            code == 204
        }

    override suspend fun send(operation: OutboxRow): SendOutcome = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject(operation.payload)
            val proof = payload.optJSONObject("evidence")
            if (proof != null) {
                val ids = listOf("beforePhotoId", "afterPhotoId", "signatureId")
                    .mapNotNull { key -> proof.optString(key).takeIf { it.isNotBlank() } }
                for (id in ids) {
                    val bytes = files.read(id) ?: return@withContext SendOutcome.Rejected
                    val type = if (id.endsWith(".png")) "image/png" else "image/jpeg"
                    val (code, _) = request("/evidence/$id", bytes, "PUT", type)
                    if (code != 204) return@withContext code.toFailure()
                }
            }
            val body = payload
                .put("type", operation.type)
                .put("operationId", operation.id)
                .put("baseRevision", operation.baseRevision)
                .put("previousStatus", operation.previousStatus)
                .toString().toByteArray(Charsets.UTF_8)
            val (code, response) = request("/operations", body, "POST", "application/json")
            when (code) {
                200 -> SendOutcome.Accepted(JSONObject(response).toStatus())
                409 -> SendOutcome.Conflict(JSONObject(response).toStatus())
                else -> code.toFailure()
            }
        } catch (_: IOException) {
            SendOutcome.Retry
        } catch (_: JSONException) {
            SendOutcome.Retry
        }
    }

    override suspend fun pull(): List<ServerStatus> = withContext(Dispatchers.IO) {
        val (code, response) = request("/interventions")
        if (code != 200) throw IOException("Could not read server changes")
        val rows = JSONArray(response)
        List(rows.length()) { rows.getJSONObject(it).toStatus() }
    }

    private fun Int.toFailure(): SendOutcome =
        if (this == 408 || this == 429 || this >= 500) SendOutcome.Retry else SendOutcome.Rejected

    private fun request(
        path: String,
        body: ByteArray? = null,
        method: String = "GET",
        contentType: String = "application/json",
    ): Pair<Int, String> {
        val connection = connection(path)
        return try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.requestMethod = method
            if (body != null) {
                connection.setRequestProperty("Content-Type", contentType)
                connection.setFixedLengthStreamingMode(body.size)
                connection.doOutput = true
                connection.outputStream.use { it.write(body) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            code to (stream?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            connection.disconnect()
        }
    }

    private fun connection(path: String): HttpURLConnection =
        URI(endpoint.trimEnd('/') + path).toURL().openConnection() as HttpURLConnection

    private fun JSONObject.toStatus() = ServerStatus(
        getString("id"),
        getString("status"),
        getLong("revision"),
        getLong("updatedAt"),
        optString("technicianId").takeIf { it.isNotEmpty() },
        optLong("acceptedAt").takeIf { it > 0 },
    )
}
