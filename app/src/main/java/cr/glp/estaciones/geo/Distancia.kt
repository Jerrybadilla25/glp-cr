package cr.glp.estaciones.geo

import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Cálculo de distancias sobre la esfera terrestre (fórmula de Haversine).
 *
 * Por qué Haversine y no una resta de coordenadas: en Costa Rica las
 * distancias son de 1 a 200 km y la aproximación plana introduce errores
 * visibles. Haversine es exacta para este uso y cuesta lo mismo.
 *
 * Validación: con esta fórmula, desde San José (9.9281, -84.0907) salen
 * 62 estaciones con GLP dentro de 25 km. El propio servidor de Aresep,
 * haciendo el filtro espacial en su base de datos, devuelve exactamente 62.
 * Ese es el caso de prueba en `DistanciaTest`.
 */
object Distancia {

    /** Radio medio de la Tierra en kilómetros (IUGG). */
    private const val RADIO_TIERRA_KM = 6371.0088

    private const val RADIANES = Math.PI / 180.0

    /** Distancia en kilómetros entre dos coordenadas. */
    fun km(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val dLat = (lat2 - lat1) * RADIANES
        val dLng = (lng2 - lng1) * RADIANES
        val a = sin(dLat / 2).pow(2) +
            cos(lat1 * RADIANES) * cos(lat2 * RADIANES) * sin(dLng / 2).pow(2)
        // asin(sqrt(a)) es más estable numéricamente que atan2 para distancias cortas.
        return 2 * RADIO_TIERRA_KM * asin(sqrt(a))
    }

    /**
     * Formatea una distancia para leerla de un vistazo desde el vehículo.
     *
     *   menos de 1 km  →  "850 m"
     *   menos de 10 km →  "3.2 km"
     *   10 km o más    →  "47 km"
     *
     * Se usa Locale.US a propósito: en un tablero se lee mejor "3.2 km" que
     * "3,2 km", y así el formato no cambia según el idioma del teléfono.
     */
    fun formatear(distanciaKm: Double): String {
        if (!distanciaKm.isFinite() || distanciaKm < 0) return "—"
        return when {
            distanciaKm < 1.0 -> "${(distanciaKm * 1000 / 10).roundToInt() * 10} m"
            distanciaKm < 10.0 -> String.format(Locale.US, "%.1f km", distanciaKm)
            else -> "${distanciaKm.roundToInt()} km"
        }
    }

    /**
     * Igual que [formatear] pero con "~" adelante.
     *
     * El "~" no es decorativo: la distancia es en línea recta, no por carretera.
     * En Costa Rica, entre la recta y la ruta real puede haber mucha diferencia
     * (montañas, ríos, un solo puente). Mostrar "1.5 km" a secas sería mentirle
     * al chofer.
     */
    fun formatearAprox(distanciaKm: Double): String = "~" + formatear(distanciaKm)

    /**
     * Versión corta para los marcadores del mapa: solo el número, sin unidad.
     * Se usa dentro de la píldora verde, donde " km" no cabe.
     *
     *   "850" (metros) · "3.2" · "47"
     */
    fun corto(distanciaKm: Double): String {
        if (!distanciaKm.isFinite() || distanciaKm < 0) return "—"
        return when {
            distanciaKm < 1.0 -> "${(distanciaKm * 1000 / 10).roundToInt() * 10}"
            distanciaKm < 10.0 -> String.format(Locale.US, "%.1f", distanciaKm)
            else -> "${distanciaKm.roundToInt()}"
        }
    }
}
