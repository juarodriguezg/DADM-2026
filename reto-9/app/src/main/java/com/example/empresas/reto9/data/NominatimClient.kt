package com.example.empresas.reto9.data

import android.os.SystemClock
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class NominatimPlace(
    val id: Long,
    val name: String,
    val tag: OsmTag,
    val location: LatLon,
)

/**
 * Buscador de OpenStreetMap: gratis y sin clave de API. Su política de uso exige identificar
 * la app y no pasar de una petición por segundo, así que aquí todas van en fila.
 */
class NominatimClient(private val userAgent: String) {

    private val queue = Mutex()
    private var lastRequestAt = 0L

    /** @throws IOException si no hay conexión o el servicio falla. */
    suspend fun search(query: String, limit: Int, box: GeoBox? = null): List<NominatimPlace> {
        val url = ENDPOINT.toUri().buildUpon()
            .appendQueryParameter("q", query)
            .appendQueryParameter("format", "jsonv2")
            .appendQueryParameter("limit", limit.toString())
            .appendQueryParameter("accept-language", Locale.getDefault().toLanguageTag())
            .apply {
                if (box != null) {
                    appendQueryParameter("bounded", "1")
                    appendQueryParameter("viewbox", box.toViewbox())
                }
            }
            .build().toString()
        val body = queue.withLock {
            delay(lastRequestAt + MIN_INTERVAL_MS - SystemClock.elapsedRealtime())
            try {
                withContext(Dispatchers.IO) { get(url) }
            } finally {
                lastRequestAt = SystemClock.elapsedRealtime()
            }
        }
        return parse(body)
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("User-Agent", userAgent)
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("Nominatim respondió ${connection.responseCode}")
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(body: String): List<NominatimPlace> = try {
        val places = JSONArray(body)
        List(places.length()) { i ->
            val place = places.getJSONObject(i)
            NominatimPlace(
                id = place.getLong("place_id"),
                name = place.optString("name"),
                tag = OsmTag(place.optString("category"), place.optString("type")),
                location = LatLon(place.getString("lat").toDouble(), place.getString("lon").toDouble()),
            )
        }
    } catch (e: JSONException) {
        throw IOException("Respuesta inválida de Nominatim", e)
    } catch (e: NumberFormatException) {
        throw IOException("Coordenadas inválidas de Nominatim", e)
    }

    private fun GeoBox.toViewbox() =
        String.format(Locale.US, "%.6f,%.6f,%.6f,%.6f", west, north, east, south)

    private companion object {
        const val ENDPOINT = "https://nominatim.openstreetmap.org/search"
        const val MIN_INTERVAL_MS = 1_100L
        const val TIMEOUT_MS = 15_000
    }
}
