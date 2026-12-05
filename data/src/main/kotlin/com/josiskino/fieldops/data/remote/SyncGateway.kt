package com.josiskino.fieldops.data.remote

import com.josiskino.fieldops.data.local.OutboxRow
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class ServerStatus(val id: String, val status: String, val revision: Long, val updatedAt: Long)

internal sealed interface SendOutcome {
    data class Accepted(val status: ServerStatus) : SendOutcome
    data class Conflict(val status: ServerStatus) : SendOutcome
    data object Retry : SendOutcome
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
        ),
    )

    override suspend fun pull(): List<ServerStatus> = emptyList()
}

internal class HttpSyncGateway(private val endpoint: String) : SyncGateway {
    override suspend fun send(operation: OutboxRow): SendOutcome = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject(operation.payload)
                .put("operationId", operation.id)
                .put("baseRevision", operation.baseRevision)
                .put("previousStatus", operation.previousStatus)
                .toString()
            val (code, response) = request("/operations", body)
            when (code) {
                200 -> SendOutcome.Accepted(JSONObject(response).toStatus())
                409 -> SendOutcome.Conflict(JSONObject(response).toStatus())
                else -> SendOutcome.Retry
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

    private fun request(path: String, body: String? = null): Pair<Int, String> {
        val connection = URI(endpoint.trimEnd('/') + path).toURL().openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            if (body != null) {
                connection.requestMethod = "POST"
                connection.setRequestProperty("Content-Type", "application/json")
                connection.doOutput = true
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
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
    )
}
