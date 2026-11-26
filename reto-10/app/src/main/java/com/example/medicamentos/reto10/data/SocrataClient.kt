package com.example.medicamentos.reto10.data

import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Cliente mínimo de la API SODA (Socrata) con la que datos.gov.co publica sus conjuntos de datos.
 * Cada conjunto se consulta en /resource/{id}.json con parámetros SoQL ($where, $order, $limit…)
 * y responde un arreglo JSON de filas, que se procesa con org.json del SDK de Android.
 */
class SocrataClient(private val userAgent: String) {

    /** @throws IOException si no hay conexión o el servicio sigue fallando tras reintentar. */
    suspend fun query(datasetId: String, params: Map<String, String>): JSONArray {
        val url = "$BASE_URL/$datasetId.json".toUri().buildUpon()
            .apply { params.forEach { (key, value) -> appendQueryParameter(key, value) } }
            .build().toString()
        var attempt = 0
        while (true) {
            try {
                val body = withContext(Dispatchers.IO) { get(url) }
                return try {
                    JSONArray(body)
                } catch (e: JSONException) {
                    throw IOException("Respuesta inválida de datos.gov.co", e)
                }
            } catch (e: TransientException) {
                // Sin token de aplicación, datos.gov.co responde 503/429 de vez en cuando
                if (++attempt >= MAX_ATTEMPTS) throw IOException("datos.gov.co no está disponible (${e.code})")
                delay(RETRY_DELAY_MS * attempt)
            }
        }
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("User-Agent", userAgent)
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            when {
                code == HttpURLConnection.HTTP_OK ->
                    return connection.inputStream.bufferedReader().use { it.readText() }
                code == 429 || code >= 500 -> throw TransientException(code)
                else -> throw IOException("datos.gov.co respondió $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    private class TransientException(val code: Int) : Exception()

    private companion object {
        const val BASE_URL = "https://www.datos.gov.co/resource"
        const val TIMEOUT_MS = 20_000
        const val MAX_ATTEMPTS = 3
        const val RETRY_DELAY_MS = 1_500L
    }
}
