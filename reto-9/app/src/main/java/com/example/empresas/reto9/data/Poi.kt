package com.example.empresas.reto9.data

import androidx.annotation.StringRes
import com.example.empresas.reto9.R

/** Etiqueta de OpenStreetMap, p. ej. `amenity=hospital`. */
data class OsmTag(val key: String, val value: String)

enum class PoiCategory(@StringRes val label: Int, val color: Int, val tags: List<OsmTag>) {
    HOSPITAL(R.string.poi_hospital, 0xFFD32F2F.toInt(), listOf(OsmTag("amenity", "hospital"))),
    TOURISM(
        R.string.poi_tourism, 0xFF2E7D32.toInt(),
        listOf(OsmTag("tourism", "attraction"), OsmTag("tourism", "museum")),
    ),
    PHARMACY(R.string.poi_pharmacy, 0xFF00838F.toInt(), listOf(OsmTag("amenity", "pharmacy"))),
    RESTAURANT(R.string.poi_restaurant, 0xFFEF6C00.toInt(), listOf(OsmTag("amenity", "restaurant"))),
}

data class Poi(
    val id: Long,
    val name: String,
    val category: PoiCategory,
    val location: LatLon,
)
