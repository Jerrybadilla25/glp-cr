package cr.glp.estaciones.data

/**
 * Formato de fechas sin `java.time`.
 *
 * motivo: minSdk es 24 y `java.time` pide API 26 (o activar desugaring, que
 * suma peso y configuración). Las fechas que maneja la app vienen siempre como
 * "YYYY-MM-DD", así que parsearlas a mano es más simple y no falla.
 */
object Fechas {

    private val MESES = listOf(
        "ene", "feb", "mar", "abr", "may", "jun",
        "jul", "ago", "set", "oct", "nov", "dic",
    )

    /**
     * Convierte "2025-07-03" en "3 jul 2025".
     * Devuelve null si la entrada no sirve, para que la UI simplemente omita el dato.
     */
    fun desdeIso(iso: String?): String? {
        if (iso == null || iso.length < 10) return null
        val anio = iso.substring(0, 4).toIntOrNull() ?: return null
        val mes = iso.substring(5, 7).toIntOrNull() ?: return null
        val dia = iso.substring(8, 10).toIntOrNull() ?: return null
        if (mes !in 1..12 || dia !in 1..31 || anio !in 1900..2200) return null
        return "$dia ${MESES[mes - 1]} $anio"
    }
}
