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

/**
 * Qué muestra la app. Es excluyente: la lista y el mapa cambian juntos.
 */
enum class Modo {
    /** Solo estaciones que venden GLP. */
    GLP,

    /** Todas las estaciones de combustible (todas venden gasolina). */
    GASOLINA,

    /** Puntos de carga para vehículos eléctricos. */
    ELECTRICO,
}

// ── Cargadores eléctricos (Open Charge Map) ─────────────────────────────────

/** Contenido de `cargadores.json`. */
@Serializable
data class ArchivoCargadores(
    val formato: Int = 1,
    val fuente: String? = null,
    val licencia: String? = null,
    val generadoEl: String? = null,
    val total: Int = 0,
    val cargadores: List<Cargador> = emptyList(),
)

/** Un conector de un punto de carga. */
@Serializable
data class Conector(
    val tipo: String,
    val kw: Double? = null,
    val cantidad: Int = 1,
    val corriente: String? = null,
) {
    /** "CCS 150 kW" o "Type 2" si no hay potencia declarada. */
    val etiqueta: String
        get() = if (kw != null) "$tipo ${kw.toInt()} kW" else tipo
}

/** Un punto de carga para vehículos eléctricos. */
@Serializable
data class Cargador(
    val id: String,
    val nombre: String,
    val direccion: String? = null,
    val ciudad: String? = null,
    val provincia: String? = null,
    val lat: Double,
    val lng: Double,
    val operador: String? = null,
    val acceso: String? = null,
    val estado: String? = null,
    val tomas: Int = 1,
    val conectores: List<Conector> = emptyList(),
    val verificado: String? = null,
) {
    /** "Ciudad · Provincia", sin repetir valores ni nulos. */
    val zona: String
        get() = listOfNotNull(ciudad, provincia)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" · ")

    val ubicacionLegible: String
        get() = direccion?.trim()?.takeIf { it.isNotEmpty() } ?: zona.ifEmpty { "Sin dirección" }

    /** "CCS 150 kW · GB/T 150 kW", sin repetir. */
    val resumenConectores: String
        get() = conectores.map { it.etiqueta }.distinct().joinToString(" · ")

    /** La potencia más alta del punto, para ordenar o destacar. */
    val potenciaMaxima: Double?
        get() = conectores.mapNotNull { it.kw }.maxOrNull()?.takeIf { it > 0 }

    /** ¿Es carga rápida? Se considera así desde 50 kW. */
    val esRapido: Boolean
        get() = (potenciaMaxima ?: 0.0) >= 50.0

    val esOperativo: Boolean
        get() = estado == null || estado == "Operativo"
}

/** Un cargador ya medido desde el origen de búsqueda actual. */
data class CargadorCercano(
    val cargador: Cargador,
    val distanciaKm: Double,
)
