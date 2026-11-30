package cr.glp.estaciones.geo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import cr.glp.estaciones.data.Config
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Resultado de intentar obtener la ubicación del chofer. */
sealed interface ResultadoUbicacion {
    data class Ok(val lat: Double, val lng: Double) : ResultadoUbicacion
    /** El chofer negó el permiso. */
    data object SinPermiso : ResultadoUbicacion
    /** Hay permiso pero el GPS no respondió. */
    data class Falla(val mensaje: String) : ResultadoUbicacion
}

/**
 * Obtiene la ubicación del chofer.
 *
 * Estrategia:
 *   1. Si el teléfono tiene Google Play Services, usa FusedLocationProvider,
 *      que es más preciso y gasta menos batería que el GPS crudo.
 *   2. Si no lo tiene (teléfonos sin servicios de Google), usa LocationManager.
 *   3. Respeta un tope duro de [Config.TIEMPO_MAX_UBICACION_MS]. Si se vence,
 *      devuelve la última ubicación conocida en vez de dejar al chofer
 *      mirando un spinner.
 */
object Ubicacion {

    fun tienePermiso(ctx: Context): Boolean {
        val fino = ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val grueso = ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fino || grueso
    }

    /** ¿El teléfono tiene Google Play Services? */
    fun tienePlayServices(ctx: Context): Boolean = runCatching {
        GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(ctx) == ConnectionResult.SUCCESS
    }.getOrDefault(false)

    /**
     * Última ubicación conocida por el sistema, sin encender el GPS.
     * Sirve para centrar el mapa de inmediato mientras llega un fix real.
     *
     * Se consulta solo con LocationManager: es instantáneo y no bloquea el
     * hilo principal. El fix fresco lo trae [obtener] con FusedLocation.
     */
    @SuppressLint("MissingPermission")
    fun ultimaConocida(ctx: Context): ResultadoUbicacion.Ok? {
        if (!tienePermiso(ctx)) return null

        return runCatching {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return null
            val proveedores = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER,
            )
            var mejor: Location? = null
            for (p in proveedores) {
                val l = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
                if (mejor == null || l.time > mejor!!.time) mejor = l
            }
            mejor?.let { ResultadoUbicacion.Ok(it.latitude, it.longitude) }
        }.getOrNull()
    }

    /**
     * Pide una ubicación nueva. Suspende hasta tener un fix o hasta agotar
     * el tiempo límite, y en ese caso intenta con la última conocida.
     */
    @SuppressLint("MissingPermission")
    suspend fun obtener(ctx: Context): ResultadoUbicacion {
        if (!tienePermiso(ctx)) return ResultadoUbicacion.SinPermiso

        val limite = Config.TIEMPO_MAX_UBICACION_MS

        // Atajo: si acabamos de recibir un fix (menos de 2 minutos), ya sirve.
        val reciente = ultimaConocidaFresca(ctx, maxEdadMs = 120_000)
        if (reciente != null) return reciente

        val fresco = withTimeoutOrNull(limite) {
            if (tienePlayServices(ctx)) obtenerConFused(ctx) else obtenerConLocationManager(ctx)
        }

        return freshOrFallback(fresco, ctx)
    }

    private fun freshOrFallback(
        resultado: ResultadoUbicacion?,
        ctx: Context,
    ): ResultadoUbicacion {
        if (resultado is ResultadoUbicacion.Ok) return resultado

        ultimaConocida(ctx)?.let { return it }

        return ResultadoUbicacion.Falla(
            "No pudimos obtener tu ubicación. Revisá que el GPS esté encendido " +
                "y que haya cielo abierto.",
        )
    }

    /** Última ubicación, pero solo si no es muy vieja. */
    @SuppressLint("MissingPermission")
    private fun ultimaConocidaFresca(ctx: Context, maxEdadMs: Long): ResultadoUbicacion.Ok? {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        val candidatos = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        ).mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }

        val mejor = candidatos.maxByOrNull { it.time } ?: return null
        val edad = System.currentTimeMillis() - mejor.time
        if (edad in 0..maxEdadMs) {
            return ResultadoUbicacion.Ok(mejor.latitude, mejor.longitude)
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private suspend fun obtenerConFused(ctx: Context): ResultadoUbicacion =
        suspendCancellableCoroutine { cont ->
            runCatching {
                val cliente = LocationServices.getFusedLocationProviderClient(ctx)

                // El token de cancelación debe ser un objeto explícito:
                // pasando `null` literal Kotlin no puede elegir la sobrecarga.
                val token = com.google.android.gms.tasks.CancellationTokenSource().token

                cliente.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, token)
                    .addOnSuccessListener { loc: Location? ->
                        if (!cont.isActive) return@addOnSuccessListener
                        if (loc == null) {
                            cont.resume(
                                ResultadoUbicacion.Falla("El GPS no devolvió una posición."),
                            )
                        } else {
                            cont.resume(ResultadoUbicacion.Ok(loc.latitude, loc.longitude))
                        }
                    }
                    .addOnFailureListener { e: Exception ->
                        if (cont.isActive) {
                            cont.resume(ResultadoUbicacion.Falla(e.message ?: "Error de GPS."))
                        }
                    }

                cont.invokeOnCancellation { /* la tarea de GMS no se puede cancelar */ }
            }.onFailure { e ->
                if (cont.isActive) {
                    cont.resume(ResultadoUbicacion.Falla(e.message ?: "Error de GPS."))
                }
            }
        }

    @SuppressLint("MissingPermission")
    private suspend fun obtenerConLocationManager(ctx: Context): ResultadoUbicacion =
        suspendCancellableCoroutine { cont ->
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            if (lm == null) {
                if (cont.isActive) cont.resume(ResultadoUbicacion.Falla("Sin servicio de ubicación."))
                return@suspendCancellableCoroutine
            }

            // En Android 12+ hay que apuntar a un proveedor explícito.
            val proveedor = when {
                runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ->
                    LocationManager.GPS_PROVIDER
                runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
                    LocationManager.NETWORK_PROVIDER
                else -> {
                    if (cont.isActive) cont.resume(
                        ResultadoUbicacion.Falla("El GPS está apagado. Encendelo e intentá de nuevo."),
                    )
                    return@suspendCancellableCoroutine
                }
            }

            val listener = object : android.location.LocationListener {
                override fun onLocationChanged(location: Location) {
                    runCatching { lm.removeUpdates(this) }
                    if (cont.isActive) {
                        cont.resume(ResultadoUbicacion.Ok(location.latitude, location.longitude))
                    }
                }

                @Deprecated("API 29 y anteriores")
                override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
                override fun onProviderEnabled(provider: String) = Unit
                override fun onProviderDisabled(provider: String) {
                    runCatching { lm.removeUpdates(this) }
                    if (cont.isActive) {
                        cont.resume(ResultadoUbicacion.Falla("Se apagó el GPS."))
                    }
                }
            }

            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    lm.requestLocationUpdates(
                        proveedor, 0L, 0f, listener, Looper.getMainLooper(),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    lm.requestSingleUpdate(proveedor, listener, Looper.getMainLooper())
                }
            }.onFailure { e ->
                if (cont.isActive) cont.resume(
                    ResultadoUbicacion.Falla(e.message ?: "No se pudo iniciar el GPS."),
                )
            }

            cont.invokeOnCancellation { runCatching { lm.removeUpdates(listener) } }
        }
}
