package com.example.empresas.reto9

import android.app.Application
import com.example.empresas.reto9.data.AddressGeocoder
import com.example.empresas.reto9.data.CompanyDbHelper
import com.example.empresas.reto9.data.CompanyRepository
import com.example.empresas.reto9.data.DeviceLocation
import com.example.empresas.reto9.data.MapPreferences
import com.example.empresas.reto9.data.NominatimClient
import com.example.empresas.reto9.data.PoiRepository
import org.osmdroid.config.Configuration
import java.io.File

/** Crea un único repositorio (y una única conexión SQLite) para toda la app. */
class EmpresasApp : Application() {
    val repository by lazy { CompanyRepository(CompanyDbHelper(this)) }

    private val nominatim by lazy { NominatimClient(USER_AGENT) }
    val geocoder by lazy { AddressGeocoder(this, nominatim) }
    val pois by lazy { PoiRepository(nominatim) }
    val deviceLocation by lazy { DeviceLocation(this) }
    val mapPreferences by lazy { MapPreferences(this) }

    override fun onCreate() {
        super.onCreate()
        // Debe quedar listo antes de crear un MapView; la caché privada evita pedir permisos de almacenamiento
        Configuration.getInstance().apply {
            userAgentValue = USER_AGENT
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(osmdroidBasePath, "tiles")
            tileFileSystemCacheMaxBytes = 50L * 1024 * 1024
            tileFileSystemCacheTrimBytes = 40L * 1024 * 1024
        }
    }

    private companion object {
        // OSM bloquea "osmdroid", "Dalvik" y "com.example...". No responde con un error: envía
        // HTTP 200 con una imagen de "Access blocked" que luego se queda en la caché de teselas
        const val USER_AGENT = "Empresas-Reto9/1.0 (curso DADM; Android)"
    }
}
