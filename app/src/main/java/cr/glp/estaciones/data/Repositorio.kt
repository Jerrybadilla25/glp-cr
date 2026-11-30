package cr.glp.estaciones.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** De dónde salieron los datos que se están mostrando. */
enum class OrigenDatos {
    /** Archivo descargado antes y guardado en el teléfono. */
    CACHE,

    /** El JSON que viene dentro del APK. */
    RESPALDO_APK,
}

/** Datos listos para usar, con su procedencia. */
data class DatosCargados(
    val archivo: ArchivoEstaciones,
    val origen: OrigenDatos,
    /** Momento en que se guardó en el teléfono, en milisegundos. Null si es el respaldo del APK. */
    val guardadoEl: Long?,
)

/**
 * Lee y guarda el JSON de estaciones.
 *
 * Orden de preferencia al abrir la app:
 *   1. Archivo guardado en el teléfono (lo más nuevo que se haya descargado).
 *   2. JSON incluido en el APK (`assets/estaciones.json`).
 *
 * Nunca consulta a Aresep. Solo, si el chofer toca "Actualizar", baja
 * `estaciones.json` desde GitHub Pages.
 */
class RepositorioDatos(private val ctx: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val prefs = ctx.getSharedPreferences("glp_datos", Context.MODE_PRIVATE)

    private val archivoCache: File
        get() = File(ctx.filesDir, "estaciones.json")

    /**
     * Carga los datos disponibles sin usar la red.
     * Siempre devuelve algo si el APK trae su respaldo; lanza si ni eso sirve.
     */
    suspend fun cargar(): DatosCargados = withContext(Dispatchers.IO) {
        leerArchivo(archivoCache, OrigenDatos.CACHE)?.let { return@withContext it }
        leerRespaldoApk()
    }

    /**
     * Baja `estaciones.json` desde [url] y lo guarda.
     *
     * No sobrescribe nada si la descarga o el parseo fallan: los datos que ya
     * están en el teléfono se quedan como estaban.
     */
    suspend fun descargar(url: String): Result<DatosCargados> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = descargarBytes(url)
            val texto = bytes.toString(Charsets.UTF_8)

            val archivo = try {
                json.decodeFromString<ArchivoEstaciones>(texto)
            } catch (e: Exception) {
                error(
                    "El archivo descargado no tiene el formato esperado.\n" +
                        "¿Seguro que es el estaciones.json generado por el script?\n\n" +
                        "Detalle técnico: ${e.message}",
                )
            }

            validar(archivo)

            // Guardado atómico: primero a un temporal y luego renombramos,
            // para que un corte de batería no deje un JSON a medias.
            val temporal = File(ctx.filesDir, "estaciones.json.tmp")
            temporal.writeBytes(bytes)
            if (!temporal.renameTo(archivoCache)) {
                archivoCache.delete()
                if (!temporal.renameTo(archivoCache)) {
                    temporal.delete()
                    error("No se pudo guardar el archivo en el teléfono.")
                }
            }
            prefs.edit().putLong(CLAVE_GUARDADO, System.currentTimeMillis()).apply()

            DatosCargados(
                archivo = archivo,
                origen = OrigenDatos.CACHE,
                guardadoEl = System.currentTimeMillis(),
            )
        }
    }

    /** Milisegundos desde la última actualización, o null si nunca se actualizó. */
    fun milisegundosDesdeActualizacion(): Long? {
        val guardado = prefs.getLong(CLAVE_GUARDADO, 0L)
        if (guardado <= 0L) return null
        return System.currentTimeMillis() - guardado
    }

    /** Días desde la última actualización, o null. */
    fun diasDesdeActualizacion(): Long? {
        val ms = milisegundosDesdeActualizacion() ?: return null
        return ms / (1000L * 60 * 60 * 24)
    }

    // ── Internos ────────────────────────────────────────────────────────────

    private fun leerArchivo(archivo: File, origen: OrigenDatos): DatosCargados? {
        if (!archivo.exists() || archivo.length() == 0L) return null
        return runCatching {
            val texto = archivo.readText(Charsets.UTF_8)
            val datos = json.decodeFromString<ArchivoEstaciones>(texto)
            validar(datos)
            DatosCargados(
                archivo = datos,
                origen = origen,
                guardadoEl = prefs.getLong(CLAVE_GUARDADO, 0L).takeIf { it > 0L },
            )
        }.getOrNull()
    }

    private fun leerRespaldoApk(): DatosCargados {
        val texto = runCatching {
            ctx.assets.open("estaciones.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrElse {
            error(
                "La app no trae datos de respaldo. " +
                    "Corré scripts/actualizar-datos.mjs y volvé a compilar el APK.",
            )
        }

        val datos = runCatching { json.decodeFromString<ArchivoEstaciones>(texto) }.getOrElse {
            error("El archivo de respaldo incluido en la app está dañado: ${it.message}")
        }

        validar(datos)
        return DatosCargados(archivo = datos, origen = OrigenDatos.RESPALDO_APK, guardadoEl = null)
    }

    /** Rechaza archivos que no sirven, con un mensaje que explique por qué. */
    private fun validar(datos: ArchivoEstaciones) {
        if (datos.estaciones.isEmpty()) {
            error("El archivo no trae ninguna estación.")
        }
        if (datos.formato != 1) {
            error(
                "El archivo es de una versión distinta (formato ${datos.formato}). " +
                    "Actualizá la app o volvé a generar el JSON.",
            )
        }
        val fueraDePais = datos.estaciones.count {
            it.lat !in 8.0..11.4 || it.lng !in -86.0..-82.3
        }
        if (fueraDePais > 0) {
            error(
                "El archivo tiene $fueraDePais estación(es) con coordenadas fuera de " +
                    "Costa Rica. Revisá cómo se generó.",
            )
        }
    }

    private fun descargarBytes(url: String): ByteArray {
        val conexion = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            requestMethod = "GET"
            instanceFollowRedirects = true
            // GitHub Pages a veces sirve desde caché; pedimos la versión vigente.
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("Accept", "application/json")
        }

        try {
            val codigo = conexion.responseCode
            if (codigo != HttpURLConnection.HTTP_OK) {
                val detalle = when (codigo) {
                    404 -> "La URL no existe. Revisá Config.URL_DATOS."
                    403 -> "El servidor negó el acceso a la URL."
                    else -> "El servidor respondió $codigo."
                }
                error("No se pudo descargar los datos.\n$detalle\n\nURL: $url")
            }
            return conexion.inputStream.use { it.readBytes() }
        } catch (e: Exception) {
            throw IllegalStateException(
                "No se pudo conectar para descargar los datos.\n" +
                    "Revisá tu conexión a internet.\n\n" +
                    "Detalle: ${e.message}\nURL: $url",
                e,
            )
        } finally {
            conexion.disconnect()
        }
    }

    private companion object {
        const val CLAVE_GUARDADO = "guardado_el"
    }
}
