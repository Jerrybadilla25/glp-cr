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
import cr.glp.estaciones.data.Config
import cr.glp.estaciones.data.EstacionCercana
import cr.glp.estaciones.geo.Distancia
import org.osmdroid.config.Configuration as OsmConfig
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import java.io.File
import kotlin.math.abs

/** A partir de cuántos marcadores conviene agrupar para que el mapa siga legible. */
private const val UMBRAL_AGRUPAR = 26

/** Lado de la celda de agrupación, en dp. */
private const val CELDA_DP = 110

/**
 * Teselas oscuras de CARTO. Se usan de noche: el mapa claro encandila.
 *
 * Las teselas de CARTO son gratuitas para uso no comercial y piden atribución.
 * Si la app crece mucho, conviene pasar a un plan pago o a un servidor propio.
 */
private val TESELAS_OSCURAS = XYTileSource(
    "CartoOscuro",
    0,
    19,
    256,
    ".png",
    arrayOf("https://a.basemaps.cartocdn.com/dark_all/"),
    "© OpenStreetMap · © CARTO",
)

/**
 * Mapa con las estaciones y el punto de origen.
 *
 * Marcadores:
 *  · Con GLP → píldora verde con un gotón y la distancia en corto.
 *  · Sin GLP → punto gris chico, sin texto. Solo se dibujan en modo "Todas".
 *  · Grupos  → círculo neutro con el número; aro verde si contiene alguna GLP.
 *
 * Se dibuja sobre el canvas con un Overlay propio en vez de usar `Marker` de
 * osmdroid: el constructor de `Marker` arrastra la maquinaria de ventanas
 * emergentes (InfoWindow) que reventaba en ejecución, y aquí no hacen falta
 * globitos porque la app abre su propia tarjeta.
 */
@Composable
fun MapaEstaciones(
    estaciones: List<EstacionCercana>,
    origen: Origen?,
    seleccionadaId: String?,
    peticion: PeticionCentrado?,
    mapaOscuro: Boolean,
    /**
     * Altura de la hoja inferior. El mapa se centra en el área VISIBLE, no en
     * el centro geométrico de la pantalla; si no, al tocar una estación el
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
    // Qué teselas están puestas ahora, para no reasignarlas en cada recomposición.
    var oscuroAplicado by remember { mutableStateOf<Boolean?>(null) }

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
                setTileSource(if (mapaOscuro) TESELAS_OSCURAS else TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                minZoomLevel = 6.0
                maxZoomLevel = 19.0
                setTilesScaledToDpi(true)
                controller.setZoom(Config.ZOOM_INICIAL)
                controller.setCenter(GeoPoint(Config.SAN_JOSE_LAT, Config.SAN_JOSE_LNG))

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
                        val c = mapCenter
                        if (c != null) moverActual.value(c.latitude, c.longitude)
                        return false
                    }

                    override fun onZoom(event: ZoomEvent?): Boolean {
                        val c = mapCenter
                        if (c != null) moverActual.value(c.latitude, c.longitude)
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
            capa.seleccionadaId = seleccionadaId
            capa.oscuro = mapaOscuro

            // Cambio de teselas en caliente, sin recrear la vista.
            if (oscuroAplicado != mapaOscuro) {
                mv.setTileSource(if (mapaOscuro) TESELAS_OSCURAS else TileSourceFactory.MAPNIK)
                oscuroAplicado = mapaOscuro
            }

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

    // Centrado imperativo: GPS, selección de estación, botón "mi ubicación".
    LaunchedEffect(peticion?.id) {
        val p = peticion ?: return@LaunchedEffect
        val mv = mapView ?: return@LaunchedEffect
        mv.controller.animateTo(GeoPoint(p.lat, p.lng), p.zoom, 450L)
    }
}

/**
 * Capa que dibuja el origen y las estaciones, y resuelve los toques.
 *
 * Cada fotograma recalcula las posiciones en píxeles, así que la agrupación
 * siempre corresponde al zoom y al encuadre actuales.
 */
private class OverlayEstaciones : Overlay() {

    var origen: Origen? = null
    var estaciones: List<EstacionCercana> = emptyList()
    var seleccionadaId: String? = null
    var oscuro: Boolean = false

    var alSeleccionar: (String) -> Unit = {}
    var alTocarMapa: (Double, Double) -> Unit = { _, _ -> }
    var alZoomGrupo: (GeoPoint) -> Unit = {}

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

    private val zonas = ArrayList<Zona>(128)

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

    /** Reutilizado para no crear objetos por estación en cada fotograma. */
    private val punto = Point()
    private val trazo = Path()

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return

        zonas.clear()

        val densidad = mapView.resources.displayMetrics.density
        val proyeccion = mapView.projection

        // 1. Origen (azul): es la ubicación del chofer, no una estación.
        origen?.let { o ->
            proyeccion.toPixels(GeoPoint(o.lat, o.lng), punto)
            dibujarPuntoOrigen(canvas, punto.x, punto.y, (12 * densidad).toInt())
        }

        if (estaciones.isEmpty()) return

        val cantidad = estaciones.size
        val xs = IntArray(cantidad)
        val ys = IntArray(cantidad)
        for (i in 0 until cantidad) {
            proyeccion.toPixels(
                GeoPoint(estaciones[i].estacion.lat, estaciones[i].estacion.lng),
                punto,
            )
            xs[i] = punto.x
            ys[i] = punto.y
        }

        val altoPildora = (22 * densidad).toInt()
        val radioPunto = (6 * densidad).toInt()

        if (cantidad <= UMBRAL_AGRUPAR) {
            var indiceSeleccionada = -1
            for (i in 0 until cantidad) {
                val e = estaciones[i]
                if (e.estacion.id == seleccionadaId) {
                    indiceSeleccionada = i
                    continue
                }
                dibujarEstacion(canvas, e, xs[i], ys[i], altoPildora, radioPunto, densidad)
            }
            // La seleccionada se dibuja al final para que quede encima.
            if (indiceSeleccionada >= 0) {
                dibujarEstacion(
                    canvas, estaciones[indiceSeleccionada],
                    xs[indiceSeleccionada], ys[indiceSeleccionada],
                    (26 * densidad).toInt(), radioPunto, densidad,
                )
            }
            return
        }

        // Muchas: agrupar por celdas de pantalla.
        val celda = (CELDA_DP * densidad).toInt().coerceAtLeast(24)
        val grupos = Cluster.agrupar(xs, ys, celda)

        for (grupo in grupos) {
            if (grupo.size == 1) {
                val i = grupo[0]
                dibujarEstacion(
                    canvas, estaciones[i], xs[i], ys[i], altoPildora, radioPunto, densidad,
                )
                continue
            }

            var lat = 0.0
            var lng = 0.0
            var sumaX = 0
            var sumaY = 0
            var tieneGlp = false
            for (i in grupo) {
                lat += estaciones[i].estacion.lat
                lng += estaciones[i].estacion.lng
                sumaX += xs[i]
                sumaY += ys[i]
                if (estaciones[i].estacion.glp) tieneGlp = true
            }
            val n = grupo.size
            val cx = sumaX / n
            val cy = sumaY / n

            val radioGrupo = (18 * densidad).toInt()
            dibujarGrupo(canvas, cx, cy, radioGrupo, n.toString(), tieneGlp)
            val toque = radioGrupo + (8 * densidad).toInt()
            zonas.add(Zona(cx, cy, toque, toque, null, lat / n, lng / n))
        }
    }

    /**
     * Una estación. Con GLP va como píldora verde con la distancia; sin GLP,
     * como punto gris chico sin texto (solo aparece en modo "Todas").
     */
    private fun dibujarEstacion(
        canvas: Canvas,
        e: EstacionCercana,
        x: Int,
        y: Int,
        altoPx: Int,
        radioPuntoPx: Int,
        densidad: Float,
    ) {
        val seleccionada = e.estacion.id == seleccionadaId

        if (!e.estacion.glp) {
            // Punto neutro: no compite con el verde y no tapa los nombres de calles.
            val color = if (oscuro) 0xFFCBD5E1.toInt() else 0xFF64748B.toInt()
            canvas.drawCircle(x.toFloat(), y.toFloat(), radioPuntoPx.toFloat(), pincelBlanco)
            pincelColor.color = color
            canvas.drawCircle(x.toFloat(), y.toFloat(), radioPuntoPx * 0.72f, pincelColor)

            val lado = radioPuntoPx + (10 * densidad).toInt()
            zonas.add(Zona(x, y, lado, lado, e.estacion.id, e.estacion.lat, e.estacion.lng))
            return
        }

        val color = if (seleccionada) AMBAR else VERDE
        // Con unidad: "260 m" / "1.3 km". Un número pelado es ambiguo.
        val (mw, mh) = dibujarPildoraGlp(canvas, x, y, color, Distancia.formatear(e.distanciaKm), altoPx)

        val margen = (8 * densidad).toInt()
        zonas.add(Zona(x, y, mw + margen, mh + margen, e.estacion.id, e.estacion.lat, e.estacion.lng))
    }

    /**
     * Píldora verde: aro blanco, relleno verde, un gotón blanco y la distancia.
     * Devuelve la mitad del ancho y del alto para el hit-test.
     */
    private fun dibujarPildoraGlp(
        canvas: Canvas,
        x: Int,
        y: Int,
        color: Int,
        texto: String,
        altoPx: Int,
    ): Pair<Int, Int> {
        // Un poco más chico que antes: ahora el texto incluye la unidad.
        pincelTexto.textSize = altoPx * 0.54f
        pincelTexto.letterSpacing = 0.01f
        val anchoTexto = pincelTexto.measureText(texto)

        val gota = altoPx * 0.46f
        val separacion = altoPx * 0.16f
        val relleno = altoPx * 0.34f
        val anchoTotal = anchoTexto + gota + separacion + relleno * 2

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

        // Gotón blanco a la izquierda, para que se lea "combustible" de un vistazo.
        val cxGota = izq + relleno + gota / 2f
        dibujarGota(canvas, cxGota, y.toFloat(), gota / 2f)

        // Distancia a la derecha del gotón, centrada verticalmente.
        val desfase = (pincelTexto.descent() + pincelTexto.ascent()) / 2f
        val cxTexto = cxGota + gota / 2f + separacion + anchoTexto / 2f
        canvas.drawText(texto, cxTexto, y - desfase, pincelTexto)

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

    /**
     * Grupo de estaciones: círculo neutro con el número. Si contiene al menos
     * una con GLP, lleva un aro verde: el verde significa GLP y nada más.
     */
    private fun dibujarGrupo(
        canvas: Canvas,
        x: Int,
        y: Int,
        radioPx: Int,
        texto: String,
        tieneGlp: Boolean,
    ) {
        val cx = x.toFloat()
        val cy = y.toFloat()
        val r = radioPx.toFloat()

        // Aro blanco siempre, para que se lea sobre cualquier tesela.
        canvas.drawCircle(cx, cy, r + r * 0.16f, pincelBlanco)
        if (tieneGlp) {
            pincelColor.color = VERDE
            canvas.drawCircle(cx, cy, r * 1.08f, pincelColor)
        }
        pincelColor.color = if (oscuro) 0xFF334155.toInt() else 0xFF475569.toInt()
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
            if (id != null) {
                alSeleccionar(id)
            } else {
                alZoomGrupo(GeoPoint(zona.lat, zona.lng))
            }
            return true
        }

        val geo = mapView.projection.fromPixels(x, y)
        alTocarMapa(geo.latitude, geo.longitude)
        return true
    }

    private companion object {
        const val VERDE = 0xFF0B6E4F.toInt()
        const val AMBAR = 0xFFF59E0B.toInt()
        const val AZUL = 0xFF1D4ED8.toInt()
    }
}
