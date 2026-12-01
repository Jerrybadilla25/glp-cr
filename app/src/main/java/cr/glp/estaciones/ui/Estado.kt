package cr.glp.estaciones.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cr.glp.estaciones.data.Cargador
import cr.glp.estaciones.data.CargadorCercano
import cr.glp.estaciones.data.Config
import cr.glp.estaciones.data.Estacion
import cr.glp.estaciones.data.EstacionCercana
import cr.glp.estaciones.data.Fechas
import cr.glp.estaciones.data.Modo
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

    /** Qué se está mostrando: GLP, gasolina o cargadores eléctricos. */
    val modo: Modo = Modo.GLP,

    val estacionesVisibles: List<EstacionCercana> = emptyList(),
    val cargadoresVisibles: List<CargadorCercano> = emptyList(),

    /** Cuántas estaciones de combustible hay dentro del radio. */
    val conteoEnRadio: Int = 0,
    val totalEstaciones: Int = 0,
    val totalGlp: Int = 0,
    val totalCargadores: Int = 0,

    val origen: Origen? = null,
    val radioKm: Int = Config.RADIO_DEFECTO_GLP,
    val seleccionadaId: String? = null,

    val buscandoUbicacion: Boolean = false,

    /** Aviso persistente en pantalla (permiso negado, etc.). */
    val aviso: String? = null,
    val avisoDetalle: String? = null,

    /** Aviso cuando la app amplió el radio sola. */
    val avisoRadio: String? = null,

    /** Fecha de los datos de Aresep, ya formateada ("30 nov 2026"). */
    val generadoEl: String? = null,

    /** La estación más cercana del modo actual (tarjeta destacada). */
    val destacada: EstacionCercana? = null,

    /** El cargador más cercano (tarjeta destacada en modo eléctrico). */
    val destacadaCargador: CargadorCercano? = null,

    /** El mapa se movió lejos del punto de búsqueda. */
    val centroLejos: Boolean = false,
) {
    /** Cuántos elementos hay para mostrar en el modo actual. */
    val cantidadVisible: Int
        get() = if (modo == Modo.ELECTRICO) cargadoresVisibles.size else estacionesVisibles.size

    val vacio: Boolean
        get() = cantidadVisible == 0
}

/**
 * Cerebro de la pantalla.
 *
 * Los datos vienen siempre del APK: no hay descargas ni botón de actualizar.
 * Las tres vistas (GLP, gasolina, eléctrico) comparten el mismo origen de
 * búsqueda, el mismo radio y la misma lógica de distancia.
 */
class EstadoApp(app: Application) : AndroidViewModel(app) {

    private val repo = RepositorioDatos(app)

    private val prefs = app.getSharedPreferences("glp_prefs", android.content.Context.MODE_PRIVATE)

    /** Todas las estaciones cargadas, sin filtrar. */
    private var estaciones: List<Estacion> = emptyList()

    /** Todos los cargadores cargados, sin filtrar. */
    private var cargadores: List<Cargador> = emptyList()

    /** Origen por GPS, para poder volver a él tras buscar en el mapa. */
    private var origenGps: Origen? = null

    /** Centro actual del mapa, para el botón "Buscar en esta zona". */
    private var centroMapa: Pair<Double, Double>? = null

    /**
     * Cuándo pedimos centrar el mapa. Mientras la animación corre, el mapa pasa
     * por puntos lejanos y dispara eventos que parecerían "el chofer lo movió".
     */
    private var ultimoCentradoMs = 0L

    private val modoInicial: Modo =
        Modo.entries.getOrElse(prefs.getInt(Config.PREF_MODO, Config.MODO_DEFECTO)) { Modo.GLP }

    var ui: EstadoUi by mutableStateOf(
        EstadoUi(
            modo = modoInicial,
            radioKm = prefs.getInt(
                Config.PREF_RADIO,
                if (modoInicial == Modo.GLP) Config.RADIO_DEFECTO_GLP
                else Config.RADIO_DEFECTO_TODAS,
            ),
        ),
    )
        private set

    var peticionCentrado: PeticionCentrado? by mutableStateOf(null)
        private set

    private var semilla = 0L

    // ── Arranque ────────────────────────────────────────────────────────────

    fun iniciar() {
        if (!ui.cargando) return
        viewModelScope.launch {
            // Al migrar desde una versión que descargaba datos hay que borrar el
            // archivo viejo: si no, taparía el que viene dentro del APK.
            repo.limpiarCacheAnterior()

            val resEstaciones = runCatching { repo.cargarEstaciones() }
            val resCargadores = runCatching { repo.cargarCargadores() }

            resEstaciones.onSuccess { datos ->
                estaciones = datos.estaciones
                ui = ui.copy(
                    totalEstaciones = estaciones.size,
                    totalGlp = estaciones.count { it.glp },
                    generadoEl = Fechas.desdeIso(datos.generadoEl),
                )
            }.onFailure { e ->
                ui = ui.copy(
                    cargando = false,
                    errorFatal = e.message ?: "No se pudieron cargar las estaciones.",
                )
                return@launch
            }

            // Si faltan los cargadores la app igual sirve para combustibles.
            resCargadores.onSuccess { datos ->
                cargadores = datos.cargadores
                ui = ui.copy(totalCargadores = cargadores.size)
            }.onFailure {
                cargadores = emptyList()
            }

            ui = ui.copy(cargando = false)

            if (Ubicacion.tienePermiso(getApplication())) {
                pedirUbicacion()
            } else {
                usarRespaldoSanJose(
                    aviso = "Necesitamos tu ubicación para ordenar los resultados.",
                    detalle = "Mientras tanto mostramos San José.",
                    silencioso = false,
                )
            }
        }
    }

    // ── Ubicación ───────────────────────────────────────────────────────────

    fun pedirUbicacion() {
        viewModelScope.launch {
            ui = ui.copy(buscandoUbicacion = true, aviso = null, avisoDetalle = null)

            Ubicacion.ultimaConocida(getApplication())?.let { atajo ->
                aplicarOrigen(Origen(atajo.lat, atajo.lng, TipoOrigen.GPS))
            }

            when (val resultado = Ubicacion.obtener(getApplication())) {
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

    fun alPermisoConcedido() = pedirUbicacion()

    fun alPermisoNegado() {
        usarRespaldoSanJose(
            aviso = "No diste permiso de ubicación.",
            detalle = "Mostrando desde San José. Podés activarlo en los ajustes del teléfono.",
            silencioso = false,
        )
    }

    private fun usarRespaldoSanJose(aviso: String, detalle: String?, silencioso: Boolean) {
        if (ui.origen?.tipo == TipoOrigen.GPS) return
        aplicarOrigen(Origen(Config.SAN_JOSE_LAT, Config.SAN_JOSE_LNG, TipoOrigen.RESPALDO))
        if (!silencioso) ui = ui.copy(aviso = aviso, avisoDetalle = detalle)
    }

    private fun aplicarOrigen(origen: Origen) {
        if (origen.tipo == TipoOrigen.GPS) origenGps = origen
        ui = ui.copy(origen = origen, seleccionadaId = null, centroLejos = false, avisoRadio = null)
        recalcular()
        centrar(origen.lat, origen.lng, Config.ZOOM_INICIAL)
    }

    // ── Interacción ─────────────────────────────────────────────────────────

    /** Cambia entre GLP, gasolina y eléctrico. */
    fun cambiarModo(nuevo: Modo) {
        if (ui.modo == nuevo) return
        prefs.edit().putInt(Config.PREF_MODO, nuevo.ordinal).apply()
        ui = ui.copy(modo = nuevo, seleccionadaId = null, avisoRadio = null)
        recalcular()
    }

    /** El chofer tocó un punto del mapa: buscar desde ahí. */
    fun buscarDesdeMapa(lat: Double, lng: Double) {
        aplicarOrigen(Origen(lat, lng, TipoOrigen.PUNTO_MAPA))
    }

    fun volverAMiUbicacion() {
        val gps = origenGps
        if (gps != null) {
            ui = ui.copy(origen = gps, seleccionadaId = null, centroLejos = false, avisoRadio = null)
            recalcular()
            centrar(gps.lat, gps.lng, Config.ZOOM_INICIAL)
        } else {
            pedirUbicacion()
        }
    }

    fun cambiarRadio(km: Int) {
        if (ui.radioKm == km) return
        prefs.edit().putInt(Config.PREF_RADIO, km).apply()
        ui = ui.copy(radioKm = km, seleccionadaId = null, avisoRadio = null)
        recalcular()
    }

    /** Tocar una tarjeta o un marcador. Sirve para estaciones y para cargadores. */
    fun seleccionar(id: String) {
        val origen = ui.origen ?: return
        ui = ui.copy(seleccionadaId = id)

        if (ui.modo == Modo.ELECTRICO) {
            val c = cargadores.firstOrNull { it.id == id } ?: return
            centrar(c.lat, c.lng, Config.ZOOM_SELECCION)
        } else {
            val e = estaciones.firstOrNull { it.id == id } ?: return
            centrar(e.lat, e.lng, Config.ZOOM_SELECCION)
            // Si quedó fuera del radio, la agregamos para que el detalle la muestre.
            if (ui.estacionesVisibles.none { it.estacion.id == id }) {
                ui = ui.copy(
                    estacionesVisibles = ui.estacionesVisibles +
                        EstacionCercana(e, Distancia.km(origen.lat, origen.lng, e.lat, e.lng)),
                )
            }
        }
    }

    fun cerrarDetalle() {
        ui = ui.copy(seleccionadaId = null)
    }

    fun cerrarAviso() {
        ui = ui.copy(aviso = null, avisoDetalle = null)
    }

    /**
     * El mapa se movió. Si el centro quedó lejos del punto de búsqueda,
     * mostramos el botón "Buscar en esta zona".
     */
    fun alMoverMapa(lat: Double, lng: Double) {
        centroMapa = lat to lng
        if (System.currentTimeMillis() - ultimoCentradoMs < 1200L) return
        val origen = ui.origen ?: return
        val lejos = Distancia.km(origen.lat, origen.lng, lat, lng) > Config.KM_PARA_BUSCAR_EN_ZONA
        if (lejos != ui.centroLejos) ui = ui.copy(centroLejos = lejos)
    }

    fun buscarEnCentroMapa() {
        val centro = centroMapa ?: return
        buscarDesdeMapa(centro.first, centro.second)
    }

    // ── Cálculos ────────────────────────────────────────────────────────────

    /**
     * Recalcula distancias, aplica radio y modo, y ordena.
     *
     * Si no hay nada dentro del radio, amplía por la escalera 10 → 25 → 50 km
     * y avisa a qué distancia quedó lo más cercano. Vale para los tres modos.
     */
    private fun recalcular() {
        val origen = ui.origen
        if (origen == null) {
            ui = ui.copy(
                estacionesVisibles = emptyList(),
                cargadoresVisibles = emptyList(),
                conteoEnRadio = 0,
                destacada = null,
                destacadaCargador = null,
            )
            return
        }

        if (ui.modo == Modo.ELECTRICO) recalcularCargadores(origen)
        else recalcularEstaciones(origen)
    }

    private fun recalcularEstaciones(origen: Origen) {
        val conDistancia = estaciones
            .map { EstacionCercana(it, Distancia.km(origen.lat, origen.lng, it.lat, it.lng)) }
            .sortedBy { it.distanciaKm }

        // En modo GLP solo compiten las que venden GLP; en gasolina, todas
        // (todas las del registro venden combustible).
        val enModo = if (ui.modo == Modo.GLP) conDistancia.filter { it.estacion.glp } else conDistancia

        val (radio, avisoRadio) = radioAjustado(
            radioActual = ui.radioKm,
            hayEnRadio = { r -> enModo.any { it.distanciaKm <= r } },
            masCercano = enModo.firstOrNull()?.distanciaKm,
            queEs = if (ui.modo == Modo.GLP) "con GLP" else "con gasolina",
        )

        val visibles = enModo.filter { it.distanciaKm <= radio }

        ui = ui.copy(
            radioKm = radio,
            avisoRadio = avisoRadio,
            estacionesVisibles = visibles,
            cargadoresVisibles = emptyList(),
            conteoEnRadio = conDistancia.count { it.distanciaKm <= radio },
            destacada = visibles.firstOrNull(),
            destacadaCargador = null,
        )
    }

    private fun recalcularCargadores(origen: Origen) {
        val conDistancia = cargadores
            .map { CargadorCercano(it, Distancia.km(origen.lat, origen.lng, it.lat, it.lng)) }
            .sortedBy { it.distanciaKm }

        val (radio, avisoRadio) = radioAjustado(
            radioActual = ui.radioKm,
            hayEnRadio = { r -> conDistancia.any { it.distanciaKm <= r } },
            masCercano = conDistancia.firstOrNull()?.distanciaKm,
            queEs = "cargador",
        )

        val visibles = conDistancia.filter { it.distanciaKm <= radio }

        ui = ui.copy(
            radioKm = radio,
            avisoRadio = avisoRadio,
            cargadoresVisibles = visibles,
            estacionesVisibles = emptyList(),
            conteoEnRadio = visibles.size,
            destacada = null,
            destacadaCargador = visibles.firstOrNull(),
        )
    }

    /**
     * Decide el radio definitivo y el aviso.
     *
     * Si ya hay algo dentro del radio elegido, no toca nada. Si no hay nada,
     * sube al primer escalón de [Config.RADIOS_AMPLIACION] que contenga lo más
     * cercano, y explica a qué distancia quedó.
     */
    private fun radioAjustado(
        radioActual: Int,
        hayEnRadio: (Int) -> Boolean,
        masCercano: Double?,
        queEs: String,
    ): Pair<Int, String?> {
        if (hayEnRadio(radioActual)) return radioActual to null

        if (masCercano == null) return radioActual to "No hay $queEs registrado en el país."

        val ampliado = Config.RADIOS_AMPLIACION.firstOrNull {
            it > radioActual && it >= masCercano
        }

        return if (ampliado != null) {
            ampliado to "Lo más cercano $queEs está a ${
                Distancia.formatearAprox(masCercano)
            }. Ampliamos a $ampliado km."
        } else {
            radioActual to "Lo más cercano $queEs está a ${
                Distancia.formatearAprox(masCercano)
            }, más lejos de 50 km."
        }
    }

    private fun centrar(lat: Double, lng: Double, zoom: Double) {
        semilla += 1
        ultimoCentradoMs = System.currentTimeMillis()
        peticionCentrado = PeticionCentrado(lat, lng, zoom, semilla)
    }
}
