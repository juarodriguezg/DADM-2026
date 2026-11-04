package com.example.empresas.reto9.data

import android.content.Context
import android.location.Geocoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Convierte direcciones en coordenadas. Primero usa el Geocoder del sistema, que no requiere
 * clave ni facturación y entiende la nomenclatura colombiana ("Calle 26 # 69-76"). Nominatim
 * queda de respaldo solo para teléfonos sin ese servicio, porque con esa nomenclatura puede
 * devolver una calle parecida en otra ciudad.
 */
class AddressGeocoder(context: Context, private val nominatim: NominatimClient) {

    private val geocoder = if (Geocoder.isPresent()) Geocoder(context) else null

    /** @return la ubicación, o null si no se encontró o no hubo conexión. */
    suspend fun locate(address: String): LatLon? = try {
        if (geocoder != null) {
            try {
                fromSystem(geocoder, address)
            } catch (_: IOException) {
                fromNominatim(address)
            }
        } else {
            fromNominatim(address)
        }
    } catch (_: IOException) {
        null
    }

    @Suppress("DEPRECATION") // La versión con callback solo existe desde API 33 y minSdk es 24
    private suspend fun fromSystem(geocoder: Geocoder, address: String): LatLon? =
        withContext(Dispatchers.IO) {
            geocoder.getFromLocationName(address, 1)?.firstOrNull()?.let { LatLon(it.latitude, it.longitude) }
        }

    private suspend fun fromNominatim(address: String): LatLon? =
        nominatim.search(address, limit = 1).firstOrNull()?.location
}
