package cr.glp.estaciones.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Lee los datos que viajan dentro del APK.
 *
 * ─── Por qué ya no hay descargas ───
 * Hasta la 1.0.5 la app bajaba `estaciones.json` desde GitHub Pages con un
 * botón "Actualizar". Se quitó a propósito:
 *
 *  · Un solo camino de datos, más simple de razonar y de probar.
 *  · Nada que pueda fallar por red, URL mal configurada o servidor caído.
 *  · Aresep y Open Charge Map reciben una sola consulta, y la hacen los
 *    scripts del proyecto, nunca la app.
 *  · Las correcciones llegan a todos los usuarios con la actualización del APK.
 *
 * Todo lo que el usuario ve está en `assets/`. Si hay que actualizar los
 * datos: se corren los scripts, se recompila y se publica la versión nueva.
 */
class RepositorioDatos(private val ctx: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * Borra el archivo que dejaban las versiones anteriores al descargar.
     *
     * Si quedara, taparía los datos nuevos incluidos en el APK: es justo el
     * error que hay que evitar al migrar desde la 1.0.5 en adelante.
     */
    fun limpiarCacheAnterior() {
        runCatching {
            val viejo = File(ctx.filesDir, "estaciones.json")
            if (viejo.exists()) viejo.delete()
            ctx.getSharedPreferences("glp_datos", Context.MODE_PRIVATE).edit()
                .remove("guardado_el")
                .apply()
        }
    }

    suspend fun cargarEstaciones(): ArchivoEstaciones = withContext(Dispatchers.IO) {
        val texto = leerAsset("estaciones.json") {
            "La app no trae las estaciones. " +
                "Corré scripts/actualizar-datos.mjs y volvé a compilar el APK."
        }

        val datos = runCatching { json.decodeFromString<ArchivoEstaciones>(texto) }.getOrElse {
            error("El archivo de estaciones incluido en la app está dañado: ${it.message}")
        }

        if (datos.estaciones.isEmpty()) error("El archivo de estaciones no trae ninguna.")
        if (datos.formato != 1) {
            error(
                "Las estaciones vienen en un formato distinto (${datos.formato}). " +
                    "Volvé a generar el archivo.",
            )
        }
        val fueraDePais = datos.estaciones.count {
            it.lat !in 8.0..11.4 || it.lng !in -86.0..-82.3
        }
        if (fueraDePais > 0) {
            error("Hay $fueraDePais estación(es) con coordenadas fuera de Costa Rica.")
        }

        datos
    }

    suspend fun cargarCargadores(): ArchivoCargadores = withContext(Dispatchers.IO) {
        val texto = leerAsset("cargadores.json") {
            "La app no trae los cargadores eléctricos. " +
                "Corré scripts/actualizar-cargadores.mjs y volvé a compilar el APK."
        }

        val datos = runCatching { json.decodeFromString<ArchivoCargadores>(texto) }.getOrElse {
            error("El archivo de cargadores incluido en la app está dañado: ${it.message}")
        }

        if (datos.cargadores.isEmpty()) error("El archivo de cargadores no trae ninguno.")
        if (datos.formato != 1) {
            error(
                "Los cargadores vienen en un formato distinto (${datos.formato}). " +
                    "Volvé a generar el archivo.",
            )
        }

        datos
    }

    private fun leerAsset(nombre: String, mensajeSiFalta: () -> String): String =
        runCatching {
            ctx.assets.open(nombre).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrElse { error(mensajeSiFalta()) }
}
