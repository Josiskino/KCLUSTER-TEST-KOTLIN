package com.josiskino.fieldops.data.remote

import com.josiskino.fieldops.data.local.EvidenceFiles
import com.josiskino.fieldops.data.local.OutboxRow
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.Dispatchers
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
)

internal sealed interface SendOutcome {
    data class Accepted(val status: ServerStatus) : SendOutcome
    data class Conflict(val status: ServerStatus) : SendOutcome
    data object Retry : SendOutcome
    data object Rejected : SendOutcome
}

internal interface SyncGateway {
    suspend fun send(operation: OutboxRow): SendOutcome
    suspend fun pull(): List<ServerStatus>
}

internal object LocalDemoGateway : SyncGateway {
    override suspend fun send(operation: OutboxRow): SendOutcome = SendOutcome.Accepted(
        ServerStatus(
            operation.interventionId,
            JSONObject(operation.payload).getString("status"),
            operation.baseRevision + 1,
            operation.createdAt,
            JSONObject(operation.payload).optString("technicianId").takeIf { it.isNotEmpty() },
        ),
    )

    override suspend fun pull(): List<ServerStatus> = emptyList()
}

internal class HttpSyncGateway(private val endpoint: String, private val files: EvidenceFiles) : SyncGateway {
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
        val connection = URI(endpoint.trimEnd('/') + path).toURL().openConnection() as HttpURLConnection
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

    private fun JSONObject.toStatus() = ServerStatus(
        getString("id"),
        getString("status"),
        getLong("revision"),
        getLong("updatedAt"),
        optString("technicianId").takeIf { it.isNotEmpty() },
    )
}
