package com.example.empresas.reto9.data

data class Company(
    val id: Long = 0,
    val name: String,
    val url: String = "",
    val phone: String = "",
    val email: String = "",
    val products: String = "",
    val classifications: Set<Classification> = emptySet(),
    val address: String = "",
    /** null si no hay dirección o no se pudo ubicar. */
    val location: LatLon? = null,
)
