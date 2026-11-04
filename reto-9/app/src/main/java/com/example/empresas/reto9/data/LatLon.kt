package com.example.empresas.reto9.data

import android.location.Location
import kotlin.math.cos

data class LatLon(val lat: Double, val lon: Double) {

    fun distanceMetersTo(other: LatLon): Float {
        val result = FloatArray(1)
        Location.distanceBetween(lat, lon, other.lat, other.lon, result)
        return result[0]
    }
}

/** Rectángulo que contiene un círculo; sirve para encuadrar el mapa y acotar búsquedas. */
data class GeoBox(val north: Double, val east: Double, val south: Double, val west: Double) {
    companion object {
        private const val METERS_PER_DEGREE = 111_320.0

        fun around(center: LatLon, radiusMeters: Double): GeoBox {
            val dLat = radiusMeters / METERS_PER_DEGREE
            val dLon = dLat / cos(Math.toRadians(center.lat))
            return GeoBox(center.lat + dLat, center.lon + dLon, center.lat - dLat, center.lon - dLon)
        }
    }
}
