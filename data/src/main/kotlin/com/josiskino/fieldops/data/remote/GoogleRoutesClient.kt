package com.josiskino.fieldops.data.remote

import com.josiskino.fieldops.domain.Coordinates
import com.josiskino.fieldops.domain.DrivingRoute
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/**
 * Calls the Routes API with the app's Maps key. The Android package and signing certificate headers
 * let the key stay restricted to this app.
 */
internal class GoogleRoutesClient(
    private val apiKey: String,
    private val androidPackage: String,
    private val certificateSha1: String?,
) {
    suspend fun route(origin: Coordinates, destination: Coordinates): DrivingRoute? = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("origin", origin.toWaypoint())
            .put("destination", destination.toWaypoint())
            .put("travelMode", "DRIVE")
            .put("polylineQuality", "OVERVIEW")
            .toString().toByteArray(Charsets.UTF_8)
        val connection = URI(ENDPOINT).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 8_000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("X-Goog-Api-Key", apiKey)
            connection.setRequestProperty("X-Goog-FieldMask", "routes.distanceMeters,routes.duration,routes.polyline.encodedPolyline")
            connection.setRequestProperty("X-Android-Package", androidPackage)
            certificateSha1?.let { connection.setRequestProperty("X-Android-Cert", it) }
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
            if (connection.responseCode != 200) return@withContext null
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            val route = JSONObject(response).optJSONArray("routes")?.optJSONObject(0) ?: return@withContext null
            val points = decodePolyline(route.getJSONObject("polyline").getString("encodedPolyline"))
            if (points.size < 2) return@withContext null
            DrivingRoute(
                points,
                route.optInt("distanceMeters"),
                route.optString("duration").removeSuffix("s").toDoubleOrNull()?.toLong() ?: 0L,
            )
        } catch (_: IOException) {
            null
        } catch (_: JSONException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun Coordinates.toWaypoint() = JSONObject().put(
        "location",
        JSONObject().put("latLng", JSONObject().put("latitude", latitude).put("longitude", longitude)),
    )

    private companion object {
        const val ENDPOINT = "https://routes.googleapis.com/directions/v2:computeRoutes"
    }
}

/** Decodes a Google encoded polyline. */
internal fun decodePolyline(encoded: String): List<Coordinates> {
    var index = 0
    var latitude = 0
    var longitude = 0
    fun delta(): Int {
        var value = 0
        var shift = 0
        var chunk: Int
        do {
            require(index < encoded.length && shift <= 30) { "Invalid route polyline" }
            chunk = encoded[index++].code - 63
            value = value or ((chunk and 31) shl shift)
            shift += 5
        } while (chunk >= 32)
        return if (value and 1 != 0) (value shr 1).inv() else value shr 1
    }
    val points = mutableListOf<Coordinates>()
    while (index < encoded.length) {
        latitude += delta()
        longitude += delta()
        points += Coordinates(latitude / 100_000.0, longitude / 100_000.0)
    }
    return points
}
