package com.example.empresas.reto9.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull

/** Posición del teléfono con el LocationManager de Android, sin depender de Google Play Services. */
class DeviceLocation(context: Context) {

    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(LocationManager::class.java)

    fun hasPermission() = PERMISSIONS.any {
        ContextCompat.checkSelfPermission(appContext, it) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Pide la posición a todos los proveedores activos y se queda con la primera que llegue:
     * el GPS tarda o falla bajo techo, y la red suele responder antes. Si nadie responde a
     * tiempo usa la última posición conocida. Requiere permiso: ver [hasPermission].
     *
     * @return la posición, o null si la ubicación está apagada o no hay ninguna disponible.
     */
    @SuppressLint("MissingPermission")
    suspend fun current(): LatLon? {
        val providers = manager.getProviders(true).filter { it != LocationManager.PASSIVE_PROVIDER }
        if (providers.isEmpty()) return null
        val location = withTimeoutOrNull(TIMEOUT_MS) { firstFix(providers) }
            ?: providers.mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }
        return location?.let { LatLon(it.latitude, it.longitude) }
    }

    @SuppressLint("MissingPermission")
    private suspend fun firstFix(providers: List<String>): Location? = callbackFlow {
        val signal = CancellationSignal()
        // Los callbacks llegan en el hilo principal, así que este contador no necesita sincronizar
        var pending = providers.size
        providers.forEach { provider ->
            LocationManagerCompat.getCurrentLocation(
                manager, provider, signal, ContextCompat.getMainExecutor(appContext),
            ) { location ->
                if (location != null) trySend(location)
                if (--pending == 0) close()
            }
        }
        awaitClose { signal.cancel() }
    }.firstOrNull()

    companion object {
        private const val TIMEOUT_MS = 20_000L

        val PERMISSIONS = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
    }
}
