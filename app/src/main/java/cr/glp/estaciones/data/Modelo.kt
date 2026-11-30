package cr.glp.estaciones.data

import kotlinx.serialization.Serializable

/**
 * Contenido completo del archivo `estaciones.json`.
 *
 * Ese archivo lo genera `scripts/actualizar-datos.mjs` a partir del servicio
 * público de Aresep. La app NUNCA consulta Aresep directamente.
 */
@Serializable
data class ArchivoEstaciones(
    val formato: Int = 1,
    val fuente: String? = null,
    val urlFuente: String? = null,
    /** Cuándo se generó el archivo (ISO 8601), según el script. */
    val generadoEl: String? = null,
    val total: Int = 0,
    val conGlp: Int = 0,
    val estaciones: List<Estacion> = emptyList(),
)

/**
 * Una estación de servicio.
 *
 * `glp = true` significa que Aresep reporta que la estación vende gas GLP.
 * NO significa que hoy haya producto disponible.
 */
@Serializable
data class Estacion(
    val id: String,
    val nombre: String,
    val direccion: String? = null,
    val provincia: String? = null,
    val canton: String? = null,
    val distrito: String? = null,
    val lat: Double,
    val lng: Double,
    val glp: Boolean = false,
    /** Fecha (YYYY-MM-DD) de la inspección más reciente, o null si no hay dato. */
    val ultimaInspeccion: String? = null,
    /** Normalmente "CUMPLE". Se muestra solo si es distinto. */
    val incumplimiento: String? = null,
    val mantenimiento: Boolean = false,
) {
    /**
     * "Distrito · Cantón · Provincia", sin repetir valores y omitiendo nulos.
     * En Costa Rica hay distritos que se llaman igual que su cantón,
     * así que repetirlos solo gasta espacio en pantalla.
     */
    val zona: String
        get() = listOfNotNull(distrito, canton, provincia)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" · ")

    /**
     * Pista de ubicación para la tarjeta. Preferimos la dirección exacta;
     * si viene vacía usamos la zona.
     */
    val ubicacionLegible: String
        get() = direccion?.trim()?.takeIf { it.isNotEmpty() } ?: zona
}

/** Una estación ya medida desde el origen de búsqueda actual. */
data class EstacionCercana(
    val estacion: Estacion,
    val distanciaKm: Double,
)
