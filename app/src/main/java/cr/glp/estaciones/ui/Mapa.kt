package cr.glp.estaciones.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Typeface
import android.util.Log
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import cr.glp.estaciones.data.Config
import cr.glp.estaciones.data.EstacionCercana
import org.osmdroid.config.Configuration as OsmConfig
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import java.io.File

private const val ETIQUETA = "GLP-MAPA"

/** A partir de cuántos pines conviene agrupar para que el mapa siga legible. */
private const val UMBRAL_AGRUPAR = 40

/** Lado de la celda de agrupación, en dp. */
private const val CELDA_DP = 90

/**
 * Mapa con las estaciones y el punto de origen.
 *
 * ── Por qué un Overlay propio y no markers de osmdroid ──
 * Primero se escribió con `Marker`, y en el emulador reventó con:
 *
 *   NullPointerException: Attempt to invoke virtual method
 *   'MapViewRepository MapView.getRepository()' on a null object reference
 *   at org.osmdroid.views.overlay.infowindow.InfoWindow.<init>
 *   at org.osmdroid.views.overlay.Marker.<init>
 *
 * El constructor de `Marker` arrastra la maquinaria de ventanas emergentes
 * (InfoWindow), que depende de un repositorio interno de osmdroid.
 * Aquí no hacían falta globitos: la app abre su propia tarjeta de detalle.
 *
 * Así que se dibuja directamente sobre el canvas del mapa: menos piezas,
 * más rápido con cientos de estaciones, y el toque lo resolvemos nosotros.
 * Se usa osmdroid, que no requiere API key ni cuenta de facturación.
 */
@Composable
fun MapaEstaciones(
    estaciones: List<EstacionCercana>,
    origen: Origen?,
    seleccionadaId: String?,
    peticion: PeticionCentrado?,
    onSeleccionar: (String) -> Unit,
    onTocarMapa: (Double, Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Nombres distintos a las propiedades del overlay para no sombrearlas.
    val tocarActual = rememberUpdatedState(onTocarMapa)
    val seleccionarActual = rememberUpdatedState(onSeleccionar)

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
                setTileSource(TileSourceFactory.MAPNIK)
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

                // Ciclo de vida atado a la VISTA, no a la composición.
                // Compose puede recrear efectos al recomponer; si el onDispose de
                // un efecto viejo llamara a onDetach(), osmdroid vaciaría la lista
                // de overlays y el mapa se quedaría sin dibujar para siempre.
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
            // Red de seguridad: si algo vaciara la lista de overlays, la reponemos.
            if (!mv.overlays.contains(capa)) mv.overlays.add(capa)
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
 * siempre corresponde al zoom y al encuadre actuales. No hay estado que se
 * pueda quedar viejo.
 */
private class OverlayEstaciones : Overlay() {

    var origen: Origen? = null
    var estaciones: List<EstacionCercana> = emptyList()
    var seleccionadaId: String? = null

    var alSeleccionar: (String) -> Unit = {}
    var alTocarMapa: (Double, Double) -> Unit = { _, _ -> }
    var alZoomGrupo: (GeoPoint) -> Unit = {}

    /** Zona tocable de lo último dibujado, para resolver el toque. */
    private class Zona(
        val x: Int,
        val y: Int,
        val radio: Int,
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

    /** Reutilizado para no crear un Point por estación en cada fotograma. */
    private val punto = Point()

    private var verificadoMilisegundos = 0L

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return

        zonas.clear()

        val densidad = mapView.resources.displayMetrics.density
        val proyeccion = mapView.projection

        // 1. Origen (azul).
        origen?.let { o ->
            proyeccion.toPixels(GeoPoint(o.lat, o.lng), punto)
            dibujarPin(canvas, punto.x, punto.y, AZUL, (13 * densidad).toInt(), null)
        }

        if (estaciones.isEmpty()) {
            return
        }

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

        val radioPin = (13 * densidad).toInt()

        if (cantidad <= UMBRAL_AGRUPAR) {
            // Pocas: un pin por estación, con la seleccionada encima de las demás.
            var indiceSeleccionada = -1
            for (i in 0 until cantidad) {
                val e = estaciones[i]
                if (e.estacion.id == seleccionadaId) {
                    indiceSeleccionada = i
                    continue
                }
                dibujarEstacion(
                    canvas, e, xs[i], ys[i], radioPin,
                    if (e.estacion.glp) VERDE else GRIS,
                )
            }
            if (indiceSeleccionada >= 0) {
                dibujarEstacion(
                    canvas, estaciones[indiceSeleccionada],
                    xs[indiceSeleccionada], ys[indiceSeleccionada],
                    (17 * densidad).toInt(), AMBAR,
                )
            }
            return
        }

        // Muchas: agrupar por celdas de pantalla.
        val celda = (CELDA_DP * densidad).toInt().coerceAtLeast(24)
        val grupos = Cluster.agrupar(xs, ys, celda)

        var individuales = 0
        var agrupados = 0

        for (grupo in grupos) {
            if (grupo.size == 1) {
                val i = grupo[0]
                val e = estaciones[i]
                dibujarEstacion(
                    canvas, e, xs[i], ys[i], radioPin,
                    if (e.estacion.glp) VERDE else GRIS,
                )
                individuales++
                continue
            }

            var lat = 0.0
            var lng = 0.0
            var sumaX = 0
            var sumaY = 0
            var contieneSeleccion = false
            for (i in grupo) {
                lat += estaciones[i].estacion.lat
                lng += estaciones[i].estacion.lng
                sumaX += xs[i]
                sumaY += ys[i]
                if (estaciones[i].estacion.id == seleccionadaId) contieneSeleccion = true
            }
            val n = grupo.size
            lat /= n
            lng /= n
            val cx = sumaX / n
            val cy = sumaY / n

            val radioGrupo = (23 * densidad).toInt()
            dibujarPin(canvas, cx, cy, if (contieneSeleccion) AMBAR else VERDE, radioGrupo, n.toString())
            zonas.add(Zona(cx, cy, radioGrupo + (6 * densidad).toInt(), null, lat, lng))
            agrupados++
        }

        // Un log por segundo como máximo: sirve para verificar en el emulador
        // sin llenar el logcat durante el arrastre del mapa.
        val ahora = System.currentTimeMillis()
        if (ahora - verificadoMilisegundos > 1000) {
            verificadoMilisegundos = ahora
            Log.d(
                ETIQUETA,
                "dibujados $individuales pines y $agrupados grupos (de $cantidad estaciones)",
            )
        }
    }

    private fun dibujarEstacion(
        canvas: Canvas,
        e: EstacionCercana,
        x: Int,
        y: Int,
        radioPx: Int,
        color: Int,
    ) {
        dibujarPin(canvas, x, y, color, radioPx, null)
        zonas.add(Zona(x, y, radioPx + 12, e.estacion.id, e.estacion.lat, e.estacion.lng))
    }

    /**
     * Pin circular: aro blanco (para que se lea sobre cualquier mapa), relleno
     * del color pedido y, si hay [texto], el número del grupo.
     */
    private fun dibujarPin(canvas: Canvas, x: Int, y: Int, color: Int, radioPx: Int, texto: String?) {
        val cx = x.toFloat()
        val cy = y.toFloat()
        val r = radioPx.toFloat()

        canvas.drawCircle(cx, cy, r, pincelBlanco)

        pincelColor.color = color
        canvas.drawCircle(cx, cy, r * 0.80f, pincelColor)

        if (texto != null) {
            pincelTexto.textSize = r * 0.95f
            val desplazamiento = (pincelTexto.descent() + pincelTexto.ascent()) / 2f
            canvas.drawText(texto, cx, cy - desplazamiento, pincelTexto)
        }
    }

    /**
     * Resuelve el toque: primero busca un pin o un grupo; si no, es un toque
     * al mapa para buscar desde ese punto.
     */
    override fun onSingleTapConfirmed(e: MotionEvent, mapView: MapView): Boolean {
        val x = e.x.toInt()
        val y = e.y.toInt()

        var mejor: Zona? = null
        var mejorDistancia = Long.MAX_VALUE

        for (z in zonas) {
            val dx = (x - z.x).toLong()
            val dy = (y - z.y).toLong()
            val d = dx * dx + dy * dy
            val radio = z.radio.toLong()
            if (d <= radio * radio && d < mejorDistancia) {
                mejorDistancia = d
                mejor = z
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
        const val GRIS = 0xFF475569.toInt()
        const val AMBAR = 0xFFF59E0B.toInt()
        const val AZUL = 0xFF1D4ED8.toInt()
    }
}
