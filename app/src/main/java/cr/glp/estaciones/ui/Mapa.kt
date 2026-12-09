package cr.glp.estaciones.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.Typeface
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import cr.glp.estaciones.data.CargadorCercano
import cr.glp.estaciones.data.Config
import cr.glp.estaciones.data.EstacionCercana
import cr.glp.estaciones.geo.Distancia
import org.osmdroid.config.Configuration as OsmConfig
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.gestures.RotationGestureOverlay
import java.io.File
import kotlin.math.abs

/** A partir de cuántos marcadores conviene agrupar para que el mapa siga legible. */
private const val UMBRAL_AGRUPAR = 26

/** Lado de la celda de agrupación, en dp. */
private const val CELDA_DP = 110

/** Qué representa un marcador en el mapa. */
private enum class Clase {
    /** Estación que vende GLP. */
    GLP,

    /** Estación de solo gasolina. */
    GASOLINA,

    /** Punto de carga eléctrico. */
    ELECTRICO,
}

/**
 * Mapa con los resultados del modo actual.
 *
 * Marcadores:
 *  · GLP        → píldora verde con gotón y la distancia ("~1.3 km").
 *  · Gasolina   → punto gris chico, sin texto.
 *  · Eléctrico  → píldora celeste con un rayo y la distancia.
 *  · Grupos     → círculo neutro con el número, y un aro del color del tipo
 *                 que contiene, para no perder de vista qué hay adentro.
 *
 * Se dibuja sobre el canvas con un Overlay propio en vez de usar `Marker` de
 * osmdroid: su constructor arrastra la maquinaria de ventanas emergentes
 * (InfoWindow) que reventaba en ejecución, y aquí no hacen falta globitos.
 */
@Composable
fun MapaEstaciones(
    estaciones: List<EstacionCercana>,
    cargadores: List<CargadorCercano>,
    origen: Origen?,
    seleccionadaId: String?,
    peticion: PeticionCentrado?,
    /**
     * Altura de la hoja inferior. El mapa se centra en el área VISIBLE, no en
     * el centro geométrico de la pantalla; si no, al tocar un resultado el
     * marcador queda escondido detrás de la hoja.
     */
    alturaCubierta: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Unspecified,
    onSeleccionar: (String) -> Unit,
    onTocarMapa: (Double, Double) -> Unit,
    onMoverMapa: (Double, Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Nombres distintos a las propiedades del overlay para no sombrearlas.
    val tocarActual = rememberUpdatedState(onTocarMapa)
    val seleccionarActual = rememberUpdatedState(onSeleccionar)
    val moverActual = rememberUpdatedState(onMoverMapa)

    var mapView by remember { mutableStateOf<MapView?>(null) }
    var overlay by remember { mutableStateOf<OverlayEstaciones?>(null) }

    AndroidView(
        modifier = modifier,
        factory = { contexto ->
            // osmdroid exige un User-Agent propio: el servidor de teselas de OSM
            // bloquea clientes que no se identifican.
            OsmConfig.getInstance().apply {
                userAgentValue = contexto.packageName
                val base = File(contexto.cacheDir, "osmdroid").apply { mkdirs() }
                osmdroidBasePath = base
                osmdroidTileCache = File(base, "teselas")
            }

            MapView(contexto).apply {
                // Siempre las teselas claras de OpenStreetMap: lo que cambia con
                // el tema del teléfono es la interfaz, no el mapa.
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                minZoomLevel = 6.0
                maxZoomLevel = 19.0
                setTilesScaledToDpi(true)
                controller.setZoom(Config.ZOOM_INICIAL)
                controller.setCenter(GeoPoint(Config.SAN_JOSE_LAT, Config.SAN_JOSE_LNG))

                // Rotación con dos dedos, como en Waze. Va antes que la capa de
                // marcadores para quedarse con el gesto multitáctil; el toque
                // simple sigue llegando a la capa de abajo.
                overlays.add(RotationGestureOverlay(this))

                val capa = OverlayEstaciones().apply {
                    alSeleccionar = { id -> seleccionarActual.value(id) }
                    alTocarMapa = { lat, lng -> tocarActual.value(lat, lng) }
                    alZoomGrupo = { punto ->
                        controller.animateTo(
                            punto,
                            (zoomLevelDouble + 2).coerceAtMost(19.0),
                            400L,
                        )
                    }
                }
                overlays.add(capa)
                overlay = capa
                mapView = this

                // Avisa al ViewModel cuando el mapa se aleja del punto de búsqueda
                // (para el botón "Buscar en esta zona").
                addMapListener(object : MapListener {
                    override fun onScroll(event: ScrollEvent?): Boolean {
                        mapCenter?.let { moverActual.value(it.latitude, it.longitude) }
                        return false
                    }

                    override fun onZoom(event: ZoomEvent?): Boolean {
                        mapCenter?.let { moverActual.value(it.latitude, it.longitude) }
                        return false
                    }
                })

                // Ciclo de vida atado a la VISTA, no a la composición: si un
                // onDispose viejo llamara a onDetach(), osmdroid vaciaría la
                // lista de overlays y el mapa se quedaría sin dibujar.
                addOnAttachStateChangeListener(
                    object : android.view.View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: android.view.View) {
                            (v as MapView).onResume()
                        }

                        override fun onViewDetachedFromWindow(v: android.view.View) {
                            (v as MapView).onPause()
                        }
                    },
                )
            }
        },
        update = { mv ->
            mapView = mv
            val capa = overlay ?: return@AndroidView
            capa.origen = origen
            capa.estaciones = estaciones
            capa.cargadores = cargadores
            capa.seleccionadaId = seleccionadaId

            // Red de seguridad: si algo vaciara la lista de overlays, la reponemos.
            if (!mv.overlays.contains(capa)) mv.overlays.add(capa)

            // Desplaza el centro del mapa hacia arriba para que el punto
            // centrado caiga en la mitad del área visible.
            if (alturaCubierta != androidx.compose.ui.unit.Dp.Unspecified) {
                val tapadoPx = (alturaCubierta.value * mv.resources.displayMetrics.density).toInt()
                mv.setMapCenterOffset(0, -(tapadoPx / 2))
            }

            mv.invalidate()
        },
        onRelease = { mv ->
            mv.onPause()
            mv.onDetach()
        },
    )

    // Centrado imperativo: GPS, selección, botón "mi ubicación".
    LaunchedEffect(peticion?.id) {
        val p = peticion ?: return@LaunchedEffect
        val mv = mapView ?: return@LaunchedEffect
        mv.controller.animateTo(GeoPoint(p.lat, p.lng), p.zoom, 450L)
    }
}

/**
 * Capa que dibuja el origen y los resultados, y resuelve los toques.
 *
 * Cada fotograma recalcula las posiciones en píxeles, así que la agrupación
 * siempre corresponde al zoom y al encuadre actuales.
 */
private class OverlayEstaciones : Overlay() {

    var origen: Origen? = null
    var estaciones: List<EstacionCercana> = emptyList()
    var cargadores: List<CargadorCercano> = emptyList()
    var seleccionadaId: String? = null

    var alSeleccionar: (String) -> Unit = {}
    var alTocarMapa: (Double, Double) -> Unit = { _, _ -> }
    var alZoomGrupo: (GeoPoint) -> Unit = {}

    /** Un marcador ya resuelto, sin importar de qué fuente venga. */
    private class Punto(
        val id: String,
        val lat: Double,
        val lng: Double,
        val clase: Clase,
        val texto: String,
    )

    /** Zona tocable de lo último dibujado. Rectangular: píldoras, puntos y grupos. */
    private class Zona(
        val x: Int,
        val y: Int,
        val medioAncho: Int,
        val medioAlto: Int,
        val id: String?,
        val lat: Double,
        val lng: Double,
    )

    private val zonas = ArrayList<Zona>(160)

    private val pincelBlanco = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        alpha = 235
    }
    private val pincelColor = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pincelTexto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private val punto = Point()
    private val trazo = Path()

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return

        zonas.clear()
        val densidad = mapView.resources.displayMetrics.density
        val proyeccion = mapView.projection

        // 1. Origen (azul): es la ubicación del chofer, no un resultado.
        origen?.let { o ->
            proyeccion.toPixels(GeoPoint(o.lat, o.lng), punto)
            dibujarPuntoOrigen(canvas, punto.x, punto.y, (12 * densidad).toInt())
        }

        // 2. Resultados del modo actual. Solo una de las dos listas viene con
        //    datos, pero se unifican para compartir agrupación y dibujo.
        val puntos = ArrayList<Punto>(estaciones.size + cargadores.size)
        for (e in estaciones) {
            puntos.add(
                Punto(
                    id = e.estacion.id,
                    lat = e.estacion.lat,
                    lng = e.estacion.lng,
                    clase = if (e.estacion.glp) Clase.GLP else Clase.GASOLINA,
                    texto = Distancia.formatear(e.distanciaKm),
                ),
            )
        }
        for (c in cargadores) {
            puntos.add(
                Punto(
                    id = c.cargador.id,
                    lat = c.cargador.lat,
                    lng = c.cargador.lng,
                    clase = Clase.ELECTRICO,
                    texto = Distancia.formatear(c.distanciaKm),
                ),
            )
        }

        if (puntos.isEmpty()) {
            mapView.invalidate()
            return
        }

        val cantidad = puntos.size
        val xs = IntArray(cantidad)
        val ys = IntArray(cantidad)
        for (i in 0 until cantidad) {
            proyeccion.toPixels(GeoPoint(puntos[i].lat, puntos[i].lng), punto)
            xs[i] = punto.x
            ys[i] = punto.y
        }

        val altoPildora = (26 * densidad).toInt()
        val radioPunto = (6 * densidad).toInt()

        if (cantidad <= UMBRAL_AGRUPAR) {
            var indiceSeleccionado = -1
            for (i in 0 until cantidad) {
                if (puntos[i].id == seleccionadaId) {
                    indiceSeleccionado = i
                    continue
                }
                dibujarPunto(canvas, puntos[i], xs[i], ys[i], altoPildora, radioPunto, densidad)
            }
            // El seleccionado se dibuja al final para que quede encima.
            if (indiceSeleccionado >= 0) {
                dibujarPunto(
                    canvas, puntos[indiceSeleccionado],
                    xs[indiceSeleccionado], ys[indiceSeleccionado],
                    (30 * densidad).toInt(), radioPunto, densidad,
                )
            }
            return
        }

        // Muchos: agrupar por celdas de pantalla.
        val celda = (CELDA_DP * densidad).toInt().coerceAtLeast(24)
        val grupos = Cluster.agrupar(xs, ys, celda)

        for (grupo in grupos) {
            if (grupo.size == 1) {
                val i = grupo[0]
                dibujarPunto(canvas, puntos[i], xs[i], ys[i], altoPildora, radioPunto, densidad)
                continue
            }

            var lat = 0.0
            var lng = 0.0
            var sumaX = 0
            var sumaY = 0
            // El grupo toma el color del tipo más "importante" que contenga.
            var claseGrupo: Clase? = null
            for (i in grupo) {
                lat += puntos[i].lat
                lng += puntos[i].lng
                sumaX += xs[i]
                sumaY += ys[i]
                claseGrupo = when {
                    claseGrupo == Clase.GLP || puntos[i].clase == Clase.GLP -> Clase.GLP
                    claseGrupo == Clase.ELECTRICO || puntos[i].clase == Clase.ELECTRICO ->
                        Clase.ELECTRICO
                    else -> Clase.GASOLINA
                }
            }
            val n = grupo.size
            val cx = sumaX / n
            val cy = sumaY / n

            val radioGrupo = (18 * densidad).toInt()
            dibujarGrupo(canvas, cx, cy, radioGrupo, n.toString(), claseGrupo)
            val toque = radioGrupo + (8 * densidad).toInt()
            zonas.add(Zona(cx, cy, toque, toque, null, lat / n, lng / n))
        }
    }

    /** Dibuja un resultado según su tipo. */
    private fun dibujarPunto(
        canvas: Canvas,
        p: Punto,
        x: Int,
        y: Int,
        altoPx: Int,
        radioPuntoPx: Int,
        densidad: Float,
    ) {
        val seleccionado = p.id == seleccionadaId

        // Todas llevan píldora con la distancia, incluso las de solo gasolina:
        // en el modo "Gasolina" son el resultado principal y un punto sin texto
        // obligaba a tocarlo para saber qué era.
        val color = when {
            seleccionado -> AMBAR
            p.clase == Clase.GLP -> VERDE
            p.clase == Clase.ELECTRICO -> CELESTE
            else -> GRIS
        }
        val (mw, mh) = dibujarPildora(canvas, x, y, color, p.texto, altoPx, p.clase)

        val margen = (8 * densidad).toInt()
        zonas.add(Zona(x, y, mw + margen, mh + margen, p.id, p.lat, p.lng))
    }

    /**
     * Píldora con ícono y distancia. El ícono es un gotón para GLP y un rayo
     * para eléctrico: la forma se distingue incluso sin mirar el color.
     *
     * @return la mitad del ancho y del alto para el hit-test.
     */
    private fun dibujarPildora(
        canvas: Canvas,
        x: Int,
        y: Int,
        color: Int,
        texto: String,
        altoPx: Int,
        clase: Clase,
    ): Pair<Int, Int> {
        pincelTexto.textSize = altoPx * 0.54f
        pincelTexto.letterSpacing = 0.01f
        val anchoTexto = pincelTexto.measureText(texto)

        // El gotón (GLP) y el rayo (eléctrico) son marcas de tipo. Gasolina va
        // sin ícono: el texto alcanza y la píldora queda más angosta.
        val conIcono = clase != Clase.GASOLINA
        val icono = if (conIcono) altoPx * 0.46f else 0f
        val separacion = if (conIcono) altoPx * 0.16f else 0f
        val relleno = altoPx * 0.34f
        val anchoTotal = anchoTexto + icono + separacion + relleno * 2

        val medioAncho = anchoTotal / 2f
        val medioAlto = altoPx / 2f

        val izq = x - medioAncho
        val arr = y - medioAlto
        val der = x + medioAncho
        val aba = y + medioAlto
        val radio = altoPx * 0.36f

        // Aro blanco: una píldora blanca apenas más grande, debajo.
        val grosor = (altoPx * 0.13f).coerceAtLeast(2f)
        pincelColor.color = Color.WHITE
        canvas.drawRoundRect(
            izq - grosor, arr - grosor, der + grosor, aba + grosor,
            radio + grosor, radio + grosor, pincelColor,
        )

        pincelColor.color = color
        canvas.drawRoundRect(izq, arr, der, aba, radio, radio, pincelColor)

        val desfase = (pincelTexto.descent() + pincelTexto.ascent()) / 2f

        if (conIcono) {
            val cxIcono = izq + relleno + icono / 2f
            if (clase == Clase.GLP) {
                dibujarGota(canvas, cxIcono, y.toFloat(), icono / 2f)
            } else {
                dibujarRayo(canvas, cxIcono, y.toFloat(), icono)
            }
            val cxTexto = cxIcono + icono / 2f + separacion + anchoTexto / 2f
            canvas.drawText(texto, cxTexto, y - desfase, pincelTexto)
        } else {
            canvas.drawText(texto, x.toFloat(), y - desfase, pincelTexto)
        }

        return medioAncho.toInt() to medioAlto.toInt()
    }

    /** Gotón blanco: círculo + punta, igual que el ícono de la app. */
    private fun dibujarGota(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        pincelColor.color = Color.WHITE
        canvas.drawCircle(cx, cy + r * 0.16f, r * 0.82f, pincelColor)
        trazo.reset()
        trazo.moveTo(cx - r * 0.62f, cy + r * 0.12f)
        trazo.lineTo(cx + r * 0.62f, cy + r * 0.12f)
        trazo.lineTo(cx, cy - r * 1.05f)
        trazo.close()
        canvas.drawPath(trazo, pincelColor)
    }

    /** Rayo blanco, para los puntos de carga eléctricos. */
    private fun dibujarRayo(canvas: Canvas, cx: Float, cy: Float, lado: Float) {
        pincelColor.color = Color.WHITE
        val r = lado / 2f
        trazo.reset()
        trazo.moveTo(cx + r * 0.25f, cy - r)
        trazo.lineTo(cx - r * 0.55f, cy + r * 0.15f)
        trazo.lineTo(cx - r * 0.05f, cy + r * 0.15f)
        trazo.lineTo(cx - r * 0.25f, cy + r)
        trazo.lineTo(cx + r * 0.55f, cy - r * 0.15f)
        trazo.lineTo(cx + r * 0.05f, cy - r * 0.15f)
        trazo.close()
        canvas.drawPath(trazo, pincelColor)
    }

    /**
     * Grupo: círculo neutro con el número y un aro del color del tipo que
     * contiene, para no perder de vista qué hay adentro.
     */
    private fun dibujarGrupo(
        canvas: Canvas,
        x: Int,
        y: Int,
        radioPx: Int,
        texto: String,
        clase: Clase?,
    ) {
        val cx = x.toFloat()
        val cy = y.toFloat()
        val r = radioPx.toFloat()

        canvas.drawCircle(cx, cy, r + r * 0.16f, pincelBlanco)
        val aro = when (clase) {
            Clase.GLP -> VERDE
            Clase.ELECTRICO -> CELESTE
            else -> null
        }
        if (aro != null) {
            pincelColor.color = aro
            canvas.drawCircle(cx, cy, r * 1.08f, pincelColor)
        }
        pincelColor.color = NEUTRO
        canvas.drawCircle(cx, cy, r * 0.88f, pincelColor)

        pincelTexto.letterSpacing = 0f
        pincelTexto.textSize = r * 0.95f
        val desfase = (pincelTexto.descent() + pincelTexto.ascent()) / 2f
        canvas.drawText(texto, cx, cy - desfase, pincelTexto)
    }

    /** Punto de origen: la ubicación del chofer. */
    private fun dibujarPuntoOrigen(canvas: Canvas, x: Int, y: Int, radioPx: Int) {
        canvas.drawCircle(x.toFloat(), y.toFloat(), radioPx.toFloat(), pincelBlanco)
        pincelColor.color = AZUL
        canvas.drawCircle(x.toFloat(), y.toFloat(), radioPx * 0.78f, pincelColor)
    }

    /**
     * Resuelve el toque: primero busca un marcador o un grupo; si no, es un
     * toque al mapa para buscar desde ese punto.
     */
    override fun onSingleTapConfirmed(e: MotionEvent, mapView: MapView): Boolean {
        val x = e.x.toInt()
        val y = e.y.toInt()

        var mejor: Zona? = null
        var mejorDistancia = Long.MAX_VALUE

        for (z in zonas) {
            val dx = (x - z.x).toLong()
            val dy = (y - z.y).toLong()
            if (abs(dx) <= z.medioAncho && abs(dy) <= z.medioAlto) {
                val d = dx * dx + dy * dy
                if (d < mejorDistancia) {
                    mejorDistancia = d
                    mejor = z
                }
            }
        }

        val zona = mejor
        if (zona != null) {
            val id = zona.id
            if (id != null) alSeleccionar(id) else alZoomGrupo(GeoPoint(zona.lat, zona.lng))
            return true
        }

        val geo = mapView.projection.fromPixels(x, y)
        alTocarMapa(geo.latitude, geo.longitude)
        return true
    }

    private companion object {
        /** Verde: solo GLP. */
        const val VERDE = 0xFF0B6E4F.toInt()

        /** Celeste: solo eléctrico. Distinto del azul de la ubicación. */
        const val CELESTE = 0xFF0891B2.toInt()

        /** Gris de las estaciones de solo gasolina (llevan la distancia encima). */
        const val GRIS = 0xFF475569.toInt()

        /** Fondo de los grupos. */
        const val NEUTRO = 0xFF475569.toInt()

        /** Seleccionado. */
        const val AMBAR = 0xFFF59E0B.toInt()

        /** Ubicación del chofer. */
        const val AZUL = 0xFF1D4ED8.toInt()
    }
}
