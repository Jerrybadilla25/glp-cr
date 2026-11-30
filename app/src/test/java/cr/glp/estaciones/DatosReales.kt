package cr.glp.estaciones

import cr.glp.estaciones.data.ArchivoEstaciones
import cr.glp.estaciones.data.Estacion
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Carga el `estaciones.json` REAL que se empaqueta en el APK.
 *
 * Es a propósito: las pruebas no corren sobre datos inventados, sino sobre el
 * mismo archivo que va a ver el chofer. Así, si el script de actualización
 * genera algo raro, las pruebas lo detectan.
 */
object DatosReales {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /** Rutas candidatas: según se corra desde la raíz o desde app/. */
    private val candidatas = listOf(
        File("src/main/assets/estaciones.json"),
        File("app/src/main/assets/estaciones.json"),
    )

    @Volatile
    private var cache: ArchivoEstaciones? = null

    fun archivo(): ArchivoEstaciones = cache ?: synchronized(this) {
        cache ?: cargar().also { cache = it }
    }

    fun estaciones(): List<Estacion> = archivo().estaciones

    private fun cargar(): ArchivoEstaciones {
        val ruta = candidatas.firstOrNull { it.exists() }
            ?: error(
                "No se encontró estaciones.json. Rutas probadas:\n" +
                    candidatas.joinToString("\n") { "  · ${it.absolutePath}" } +
                    "\n\nCorré: node scripts/actualizar-datos.mjs",
            )

        val texto = ruta.readText(Charsets.UTF_8)
        return json.decodeFromString<ArchivoEstaciones>(texto)
    }
}
