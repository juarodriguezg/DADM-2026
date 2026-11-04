package com.example.empresas.reto9.data

/** Busca lugares de interés dentro de un radio usando las categorías de Nominatim. */
class PoiRepository(private val nominatim: NominatimClient) {

    /** @throws java.io.IOException si no hay conexión o el servicio falla. */
    suspend fun nearby(center: LatLon, radiusKm: Int, category: PoiCategory): List<Poi> {
        val radiusMeters = radiusKm * 1_000.0
        val box = GeoBox.around(center, radiusMeters)
        return category.tags.flatMap { tag ->
            // Nominatim también devuelve coincidencias por nombre, como una estación llamada
            // "Hospital", y lugares sin nombre: solo sirven los de la etiqueta pedida con nombre
            nominatim.search("[${tag.value}]", MAX_PER_TAG, box)
                .filter { it.tag == tag && it.name.isNotBlank() }
                .filter { center.distanceMetersTo(it.location) <= radiusMeters }
                .map { Poi(it.id, it.name, category, it.location) }
        }
    }

    private companion object {
        /** Máximo que permite Nominatim por búsqueda. */
        const val MAX_PER_TAG = 40
    }
}
