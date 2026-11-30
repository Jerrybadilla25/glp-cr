package cr.glp.estaciones.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cr.glp.estaciones.data.Config
import cr.glp.estaciones.data.DatosCargados
import cr.glp.estaciones.data.Estacion
import cr.glp.estaciones.data.EstacionCercana
import cr.glp.estaciones.data.Fechas
import cr.glp.estaciones.data.OrigenDatos
import cr.glp.estaciones.data.RepositorioDatos
import cr.glp.estaciones.geo.Distancia
import cr.glp.estaciones.geo.ResultadoUbicacion
import cr.glp.estaciones.geo.Ubicacion
import kotlinx.coroutines.launch

/** De dónde salió el punto que se usa como centro de búsqueda. */
enum class TipoOrigen {
    /** GPS del teléfono. */
    GPS,

    /** El chofer tocó un punto del mapa. */
    PUNTO_MAPA,

    /** No hubo permiso: San José por defecto. */
    RESPALDO,
}

data class Origen(val lat: Double, val lng: Double, val tipo: TipoOrigen)

/** Petición imperativa de "centrá el mapa acá". El [id] fuerza que se repita. */
data class PeticionCentrado(val lat: Double, val lng: Double, val zoom: Double, val id: Long)

/** Estado completo de la pantalla. */
data class EstadoUi(
    val cargando: Boolean = true,
    val errorFatal: String? = null,

    val estacionesVisibles: List<EstacionCercana> = emptyList(),
    /** Cuántas estaciones hay dentro del radio, ANTES del filtro "solo GLP". */
    val conteoEnRadio: Int = 0,
    val totalEstaciones: Int = 0,
    val totalGlp: Int = 0,

    val origen: Origen? = null,
    val radioKm: Int = Config.RADIO_DEFECTO_KM,
    val soloGlp: Boolean = Config.SOLO_GLP_DEFECTO,
    val seleccionadaId: String? = null,

    val buscandoUbicacion: Boolean = false,
    val actualizando: Boolean = false,

    /** Aviso persistente en pantalla (permiso negado, datos viejos, etc.). */
    val aviso: String? = null,
    val avisoDetalle: String? = null,

    val generadoEl: String? = null,
    val origenDatos: OrigenDatos? = null,
)

/**
 * Cerebro de la pantalla.
 *
 * Reglas que respeta:
 *  · Los datos se cargan del teléfono (o del APK), nunca de Aresep.
 *  · Sin permiso de ubicación, se centra en San José y se avisa.
 *  · Si el GPS falla, se usan los últimos datos guardados y se avisa.
 */
class EstadoApp(app: Application) : AndroidViewModel(app) {

    private val repo = RepositorioDatos(app)

    private val prefs = app.getSharedPreferences("glp_prefs", android.content.Context.MODE_PRIVATE)

    /** Todas las estaciones cargadas, sin filtrar. */
    private var todas: List<Estacion> = emptyList()

    /** Origen por GPS, para poder volver a él tras buscar en el mapa. */
    private var origenGps: Origen? = null

    var ui: EstadoUi by mutableStateOf(
        EstadoUi(
            radioKm = prefs.getInt(Config.PREF_RADIO, Config.RADIO_DEFECTO_KM),
            soloGlp = prefs.getBoolean(Config.PREF_SOLO_GLP, Config.SOLO_GLP_DEFECTO),
        ),
    )
        private set

    var peticionCentrado: PeticionCentrado? by mutableStateOf(null)
        private set

    private var semilla = 0L

    // ── Arranque ────────────────────────────────────────────────────────────

    /** Carga los datos y, si ya hay permiso, intenta ubicar. */
    fun iniciar() {
        if (!ui.cargando) return // ya se inicializó
        viewModelScope.launch {
            cargarDatosLocales()

            if (Ubicacion.tienePermiso(getApplication())) {
                pedirUbicacion()
            } else {
                // La Activity va a pedir el permiso; Mientras, mostramos San José
                // para que el mapa nunca esté vacío.
                usarRespaldoSanJose(
                    aviso = "Necesitamos tu ubicación para ordenar las estaciones.",
                    detalle = "Mientras tanto mostramos San José.",
                    silencioso = false,
                )
            }
        }
    }

    private suspend fun cargarDatosLocales() {
        val resultado = runCatching { repo.cargar() }

        resultado.fold(
            onSuccess = { datos ->
                aplicarDatos(datos)
                ui = ui.copy(cargando = false)
                recalcular()
                // Si el chofer ya nos dio permiso antes, ubicamos de una vez.
                if (Ubicacion.tienePermiso(getApplication()) && ui.origen?.tipo == TipoOrigen.RESPALDO) {
                    pedirUbicacion()
                }
            },
            onFailure = { e ->
                ui = ui.copy(
                    cargando = false,
                    errorFatal = e.message ?: "No se pudieron cargar las estaciones.",
                )
            },
        )
    }

    private fun aplicarDatos(datos: DatosCargados) {
        todas = datos.archivo.estaciones

        val dias = repo.diasDesdeActualizacion()
        val generado = Fechas.desdeIso(datos.archivo.generadoEl)

        ui = ui.copy(
            totalEstaciones = todas.size,
            totalGlp = todas.count { it.glp },
            generadoEl = generado,
            origenDatos = datos.origen,
        )

        // Aviso de datos viejos: el script se corre a mano cada ~6 meses,
        // así que si pasó mucho tiempo conviene que el chofer lo sepa.
        if (dias != null && dias > Config.DIAS_DATOS_VIEJOS && ui.aviso == null) {
            ui = ui.copy(
                aviso = "Los datos tienen $dias días.",
                avisoDetalle = "Conviene actualizarlos desde el menú.",
            )
        }
    }

    // ── Ubicación ───────────────────────────────────────────────────────────

    /**
     * Pide la ubicación. Primero centra con la última conocida (instantáneo),
     * luego refina con un fix real.
     */
    fun pedirUbicacion() {
        viewModelScope.launch {
            ui = ui.copy(buscandoUbicacion = true, aviso = null, avisoDetalle = null)

            // Atajo: si el sistema tiene una posición reciente, la usamos ya.
            Ubicacion.ultimaConocida(getApplication())?.let { atajo ->
                aplicarOrigen(Origen(atajo.lat, atajo.lng, TipoOrigen.GPS))
            }

            val resultado = Ubicacion.obtener(getApplication())

            when (resultado) {
                is ResultadoUbicacion.Ok -> {
                    aplicarOrigen(Origen(resultado.lat, resultado.lng, TipoOrigen.GPS))
                    ui = ui.copy(buscandoUbicacion = false, aviso = null, avisoDetalle = null)
                }

                ResultadoUbicacion.SinPermiso -> {
                    usarRespaldoSanJose(
                        aviso = "No diste permiso de ubicación.",
                        detalle = "Mostrando desde San José. Podés activarlo en los ajustes del teléfono.",
                        silencioso = false,
                    )
                    ui = ui.copy(buscandoUbicacion = false)
                }

                is ResultadoUbicacion.Falla -> {
                    usarRespaldoSanJose(
                        aviso = "No pudimos obtener tu ubicación.",
                        detalle = resultado.mensaje,
                        silencioso = false,
                    )
                    ui = ui.copy(buscandoUbicacion = false)
                }
            }
        }
    }

    /** Lo llama la Activity cuando el chofer concede el permiso. */
    fun alPermisoConcedido() {
        pedirUbicacion()
    }

    /** Lo llama la Activity cuando el chofer niega el permiso. */
    fun alPermisoNegado() {
        usarRespaldoSanJose(
            aviso = "No diste permiso de ubicación.",
            detalle = "Mostrando desde San José. Podés activarlo en los ajustes del teléfono.",
            silencioso = false,
        )
    }

    private fun usarRespaldoSanJose(aviso: String, detalle: String?, silencioso: Boolean) {
        // No pisamos un origen GPS válido: el respaldo es último recurso.
        if (ui.origen?.tipo == TipoOrigen.GPS) return
        aplicarOrigen(Origen(Config.SAN_JOSE_LAT, Config.SAN_JOSE_LNG, TipoOrigen.RESPALDO))
        if (!silencioso) {
            ui = ui.copy(aviso = aviso, avisoDetalle = detalle)
        }
    }

    private fun aplicarOrigen(origen: Origen) {
        if (origen.tipo == TipoOrigen.GPS) origenGps = origen
        ui = ui.copy(origen = origen, seleccionadaId = null)
        recalcular()
        centrar(origen.lat, origen.lng, Config.ZOOM_INICIAL)
    }

    // ── Interacción ─────────────────────────────────────────────────────────

    /** El chofer tocó un punto del mapa: buscar desde ahí. */
    fun buscarDesdeMapa(lat: Double, lng: Double) {
        aplicarOrigen(Origen(lat, lng, TipoOrigen.PUNTO_MAPA))
    }

    /** Botón "volver a mi ubicación". */
    fun volverAMiUbicacion() {
        val gps = origenGps
        if (gps != null) {
            ui = ui.copy(origen = gps, seleccionadaId = null)
            recalcular()
            centrar(gps.lat, gps.lng, Config.ZOOM_INICIAL)
        } else {
            pedirUbicacion()
        }
    }

    fun cambiarRadio(km: Int) {
        if (ui.radioKm == km) return
        prefs.edit().putInt(Config.PREF_RADIO, km).apply()
        ui = ui.copy(radioKm = km, seleccionadaId = null)
        recalcular()
    }

    fun cambiarFiltro(soloGlp: Boolean) {
        if (ui.soloGlp == soloGlp) return
        prefs.edit().putBoolean(Config.PREF_SOLO_GLP, soloGlp).apply()
        ui = ui.copy(soloGlp = soloGlp, seleccionadaId = null)
        recalcular()
    }

    /** Tocar una tarjeta o un marcador. */
    fun seleccionar(id: String) {
        val cercana = todas.firstOrNull { it.id == id } ?: return
        val origen = ui.origen
        val distancia = if (origen != null) {
            Distancia.km(origen.lat, origen.lng, cercana.lat, cercana.lng)
        } else {
            0.0
        }
        ui = ui.copy(seleccionadaId = id)
        centrar(cercana.lat, cercana.lng, Config.ZOOM_SELECCION)
        // Aseguramos que la estación seleccionada esté en la lista visible.
        if (ui.estacionesVisibles.none { it.estacion.id == id }) {
            ui = ui.copy(estacionesVisibles = ui.estacionesVisibles + EstacionCercana(cercana, distancia))
        }
    }

    fun cerrarDetalle() {
        ui = ui.copy(seleccionadaId = null)
    }

    /** Estación actualmente seleccionada, si sigue existiendo. */
    fun estacionSeleccionada(): EstacionCercana? {
        val id = ui.seleccionadaId ?: return null
        return ui.estacionesVisibles.firstOrNull { it.estacion.id == id }
    }

    fun cerrarAviso() {
        ui = ui.copy(aviso = null, avisoDetalle = null)
    }

    // ── Actualización manual ────────────────────────────────────────────────

    fun actualizarDatos() {
        if (ui.actualizando) return

        if (!Config.urlConfigurada()) {
            ui = ui.copy(
                aviso = "Falta configurar la URL de los datos.",
                avisoDetalle = "Editá Config.URL_DATOS en el código y volvé a compilar.",
            )
            return
        }

        viewModelScope.launch {
            ui = ui.copy(actualizando = true, aviso = null, avisoDetalle = null)

            repo.descargar(Config.URL_DATOS).fold(
                onSuccess = { datos ->
                    aplicarDatos(datos)
                    ui = ui.copy(actualizando = false)
                    recalcular()
                    ui = ui.copy(
                        aviso = "Datos actualizados.",
                        avisoDetalle = "Ahora hay ${todas.size} estaciones.",
                    )
                },
                onFailure = { e ->
                    ui = ui.copy(
                        actualizando = false,
                        aviso = "No se pudieron actualizar los datos.",
                        avisoDetalle = e.message ?: "Error desconocido. Seguimos con los datos que ya teníamos.",
                    )
                },
            )
        }
    }

    // ── Cálculos ────────────────────────────────────────────────────────────

    /** Recalcula distancias, aplica radio y filtro, y ordena. */
    private fun recalcular() {
        val origen = ui.origen
        if (origen == null || todas.isEmpty()) {
            ui = ui.copy(estacionesVisibles = emptyList(), conteoEnRadio = 0)
            return
        }

        val enRadio = todas
            .map {
                EstacionCercana(
                    estacion = it,
                    distanciaKm = Distancia.km(origen.lat, origen.lng, it.lat, it.lng),
                )
            }
            .filter { it.distanciaKm <= ui.radioKm }
            .sortedBy { it.distanciaKm }

        val visibles = if (ui.soloGlp) enRadio.filter { it.estacion.glp } else enRadio

        ui = ui.copy(estacionesVisibles = visibles, conteoEnRadio = enRadio.size)
    }

    private fun centrar(lat: Double, lng: Double, zoom: Double) {
        semilla += 1
        peticionCentrado = PeticionCentrado(lat, lng, zoom, semilla)
    }
}
