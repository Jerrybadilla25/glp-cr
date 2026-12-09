package cr.glp.estaciones.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cr.glp.estaciones.R
import cr.glp.estaciones.data.Cargador
import cr.glp.estaciones.data.CargadorCercano
import cr.glp.estaciones.data.Config
import cr.glp.estaciones.data.EstacionCercana
import cr.glp.estaciones.data.Fechas
import cr.glp.estaciones.data.Modo
import cr.glp.estaciones.geo.DeepLinks
import cr.glp.estaciones.geo.Distancia

/** Estados de la hoja inferior. */
enum class EstadoHoja { ASOMADA, MEDIA, EXPANDIDA }

/** Acciones que la pantalla puede disparar. */
data class Acciones(
    val alSeleccionar: (String) -> Unit,
    val alCerrarDetalle: () -> Unit,
    val alCambiarRadio: (Int) -> Unit,
    val alCambiarModo: (Modo) -> Unit,
    val alTocarMapa: (Double, Double) -> Unit,
    val alMoverMapa: (Double, Double) -> Unit,
    val alVolverAUbicacion: () -> Unit,
    val alReintentarUbicacion: () -> Unit,
    val alBuscarEnZona: () -> Unit,
    val alCerrarAviso: () -> Unit,
    /**
     * Fase 2: confirmar / reportar. Todavía no hace nada; está aquí para que la
     * UI tenga el hueco reservado y no haya que rediseñar.
     */
    val alConfirmar: (String) -> Unit = {},
)

@Composable
fun PantallaGlp(
    estado: EstadoUi,
    peticionCentrado: PeticionCentrado?,
    acciones: Acciones,
) {
    if (estado.errorFatal != null) {
        PantallaErrorFatal(estado.errorFatal, alReintentar = acciones.alReintentarUbicacion)
        return
    }

    val estacionSel = estado.estacionesVisibles.firstOrNull {
        it.estacion.id == estado.seleccionadaId
    }
    val cargadorSel = estado.cargadoresVisibles.firstOrNull {
        it.cargador.id == estado.seleccionadaId
    }
    val esElectrico = estado.modo == Modo.ELECTRICO

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val alturaMaxima = maxHeight
        val densidad = LocalDensity.current

        var hoja by remember { mutableStateOf(EstadoHoja.ASOMADA) }
        var fraccion by remember { mutableFloatStateOf(FRACCION_ASOMADA) }
        var altoApilado by remember { mutableStateOf(0.dp) }

        MapaEstaciones(
            estaciones = estado.estacionesVisibles,
            cargadores = estado.cargadoresVisibles,
            origen = estado.origen,
            seleccionadaId = estado.seleccionadaId,
            peticion = peticionCentrado,
            alturaCubierta = altoApilado,
            onSeleccionar = acciones.alSeleccionar,
            onTocarMapa = acciones.alTocarMapa,
            onMoverMapa = acciones.alMoverMapa,
            modifier = Modifier.fillMaxSize(),
        )

        // ── Degradado superior: que la hora y los íconos se lean sobre el mapa ──
        ScrimSuperior()

        // ── Atribución exigida por las fuentes de datos ──
        AtribucionDatos(
            esElectrico = esElectrico,
            modifier = Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(start = 12.dp, top = 10.dp),
        )

        // ── Aviso: buscando desde un punto del mapa ──
        if (estado.origen?.tipo == TipoOrigen.PUNTO_MAPA) {
            Text(
                text = "Buscando desde un punto del mapa",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF334155),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(start = 12.dp, top = 38.dp)
                    .background(color = Color(0xCCFFFFFF), shape = RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }

        // ── Botones flotantes sobre el mapa ──
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = altoApilado + 16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (estado.centroLejos) {
                Button(
                    onClick = acciones.alBuscarEnZona,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Buscar en esta zona", style = MaterialTheme.typography.labelLarge)
                }
            }

            FilledIconButton(
                onClick = acciones.alVolverAUbicacion,
                modifier = Modifier.size(56.dp),
                shape = CircleShape,
            ) {
                if (estado.buscandoUbicacion) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_mi_ubicacion),
                        contentDescription = "Volver a mi ubicación",
                    )
                }
            }
        }

        // Al tocar un resultado, la hoja se colapsa: así se ve el detalle y se
        // sigue viendo el mapa, en vez de apilar dos tarjetas.
        LaunchedEffect(estado.seleccionadaId) {
            if (estado.seleccionadaId != null && hoja != EstadoHoja.ASOMADA) {
                hoja = EstadoHoja.ASOMADA
                fraccion = FRACCION_ASOMADA
            }
        }

        // ── Hoja inferior (contiene la lista o el detalle) ──
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { altoApilado = with(densidad) { it.height.toDp() } },
        ) {
            val haySeleccion = estacionSel != null || cargadorSel != null
            val fraccionEfectiva =
                if (haySeleccion && hoja == EstadoHoja.ASOMADA) FRACCION_DETALLE else fraccion

            HojaInferior(
                estado = estado,
                acciones = acciones,
                estadoHoja = hoja,
                seleccionEstacion = estacionSel,
                seleccionCargador = cargadorSel,
                altura = alturaMaxima * fraccionEfectiva,
                alArrastrar = { deltaPx ->
                    val altoPx = with(densidad) { alturaMaxima.toPx() }
                    if (altoPx > 0f) {
                        fraccion = (fraccion - deltaPx / altoPx)
                            .coerceIn(FRACCION_ASOMADA - 0.04f, FRACCION_EXPANDIDA)
                    }
                },
                alSoltar = {
                    val destinos = listOf(
                        EstadoHoja.ASOMADA to FRACCION_ASOMADA,
                        EstadoHoja.MEDIA to FRACCION_MEDIA,
                        EstadoHoja.EXPANDIDA to FRACCION_EXPANDIDA,
                    )
                    val (mejor, valor) = destinos.minBy { kotlin.math.abs(it.second - fraccion) }
                    hoja = mejor
                    fraccion = valor
                },
                alTocarAsa = {
                    hoja = if (hoja == EstadoHoja.ASOMADA) EstadoHoja.MEDIA else EstadoHoja.ASOMADA
                    fraccion = if (hoja == EstadoHoja.ASOMADA) FRACCION_ASOMADA else FRACCION_MEDIA
                },
            )
        }
    }
}

private const val FRACCION_ASOMADA = 0.34f
/**
 * Alto de la hoja cuando se muestra un detalle. Necesita más que el estado
 * asomado normal porque lleva conectores y los dos botones de navegación.
 */
private const val FRACCION_DETALLE = 0.40f
private const val FRACCION_MEDIA = 0.58f
private const val FRACCION_EXPANDIDA = 0.92f

/** Degradado oscuro arriba del mapa, para que la barra de estado se lea. */
@Composable
private fun ScrimSuperior() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(96.dp)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.42f),
                        Color.Black.copy(alpha = 0.12f),
                        Color.Transparent,
                    ),
                ),
            ),
    )
}

/**
 * Crédito de las fuentes. Los términos de Open Charge Map exigen que la
 * atribución y la licencia se vean en pantalla, no escondidas en un menú.
 */
@Composable
private fun AtribucionDatos(esElectrico: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = "© OpenStreetMap",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF334155),
            modifier = Modifier
                .background(color = Color(0xCCFFFFFF), shape = RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
        if (esElectrico) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = "© Open Charge Map · CC BY 4.0",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF334155),
                modifier = Modifier
                    .background(color = Color(0xCCFFFFFF), shape = RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

// ── Hoja inferior ───────────────────────────────────────────────────────────

@Composable
private fun HojaInferior(
    estado: EstadoUi,
    acciones: Acciones,
    estadoHoja: EstadoHoja,
    seleccionEstacion: EstacionCercana?,
    seleccionCargador: CargadorCercano?,
    altura: Dp,
    alArrastrar: (Float) -> Unit,
    alSoltar: () -> Unit,
    alTocarAsa: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(altura),
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 14.dp,
    ) {
        Column(Modifier.fillMaxSize()) {
            val arrastre = rememberDraggableState { delta -> alArrastrar(delta) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = arrastre,
                        onDragStopped = { alSoltar() },
                    )
                    .clickable { alTocarAsa() }
                    .padding(vertical = 12.dp)
                    .height(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .width(44.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                )
            }

            if (estadoHoja == EstadoHoja.ASOMADA) {
                // Una sola tarjeta a la vez: el detalle manda, y si no hay nada
                // seleccionado se muestra lo más cercano.
                when {
                    seleccionCargador != null -> TarjetaDetalleCargador(
                        cercano = seleccionCargador,
                        alCerrar = acciones.alCerrarDetalle,
                    )

                    seleccionEstacion != null -> TarjetaDetalleEstacion(
                        cercana = seleccionEstacion,
                        alCerrar = acciones.alCerrarDetalle,
                    )

                    else -> ContenidoAsomado(estado, acciones)
                }
            } else {
                ContenidoLista(estado, acciones)
            }
        }
    }
}

/**
 * Estado "asomado": solo lo más cercano del modo actual y su botón de Waze.
 * La idea es llegar a navegar en dos toques: abrir la app y tocar Waze.
 */
@Composable
private fun ContenidoAsomado(estado: EstadoUi, acciones: Acciones) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        if (estado.avisoRadio != null) {
            Text(
                text = estado.avisoRadio,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
        }

        val cercano: Any? = if (estado.modo == Modo.ELECTRICO) {
            estado.destacadaCargador
        } else {
            estado.destacada
        }

        when (cercano) {
            null -> {
                Text(
                    text = "No hay nada para mostrar.",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Tocá el mapa en otra zona o ampliá el radio.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            is CargadorCercano -> TarjetaDestacadaCargador(
                cercano = cercano,
                alTocar = { acciones.alSeleccionar(cercano.cargador.id) },
            )

            is EstacionCercana -> TarjetaDestacadaEstacion(
                cercana = cercano,
                alTocar = { acciones.alSeleccionar(cercano.estacion.id) },
            )
        }
    }
}

/** Tarjeta grande del resultado más cercano, con Waze a lo ancho. */
@Composable
private fun TarjetaDestacadaEstacion(
    cercana: EstacionCercana,
    alTocar: () -> Unit,
) {
    val ctx = LocalContext.current
    val estacion = cercana.estacion

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = alTocar),
        // Sin fondo a propósito: la tarjeta se apoya en la hoja y deja ver el
        // color de la superficie. El botón de Waze ya marca la acción principal.
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = estacion.nombre,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = estacion.ubicacionLegible,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(10.dp))
                PastillaDistancia(cercana.distanciaKm, color = MaterialTheme.colorScheme.primary)
            }

            Spacer(Modifier.height(10.dp))

            Button(
                onClick = { DeepLinks.abrirWaze(ctx, estacion.lat, estacion.lng) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Waze", style = MaterialTheme.typography.titleMedium)
            }

            Spacer(Modifier.height(6.dp))

            Button(
                onClick = { DeepLinks.abrirGoogleMaps(ctx, estacion.lat, estacion.lng) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Google Maps", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }

        }
    }
}

/** Tarjeta destacada de un punto de carga. */
@Composable
private fun TarjetaDestacadaCargador(cercano: CargadorCercano, alTocar: () -> Unit) {
    val ctx = LocalContext.current
    val c = cercano.cargador

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = alTocar),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = c.nombre,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = c.ubicacionLegible,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(10.dp))
                PastillaDistancia(cercano.distanciaKm, color = CelesteElectrico)
            }

            if (c.resumenConectores.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = c.resumenConectores,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotonNavegacion("Waze", Modifier.weight(1f), relleno = true) {
                    DeepLinks.abrirWaze(ctx, c.lat, c.lng)
                }
                BotonNavegacion("Google Maps", Modifier.weight(1f), relleno = false) {
                    DeepLinks.abrirGoogleMaps(ctx, c.lat, c.lng)
                }
            }
        }
    }
}

// ── Contenido con la lista completa ─────────────────────────────────────────

@Composable
private fun ContenidoLista(estado: EstadoUi, acciones: Acciones) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(textoConteo(estado), style = MaterialTheme.typography.titleMedium)
            Text(
                textoSubtitulo(estado),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(8.dp))
            SelectorModo(estado, acciones)
            Spacer(Modifier.height(6.dp))
            SelectorRadio(estado, acciones)

            if (estado.avisoRadio != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = estado.avisoRadio,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (estado.aviso != null) {
                Spacer(Modifier.height(10.dp))
                Banner(estado, acciones)
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = "Distancias ${Config.LEYENDA_DISTANCIA}.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
        }

        if (estado.vacio) {
            SinResultados(estado, acciones)
        } else if (estado.modo == Modo.ELECTRICO) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.navigationBars),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items = estado.cargadoresVisibles, key = { it.cargador.id }) { cercano ->
                    TarjetaCargador(
                        cercano = cercano,
                        seleccionado = estado.seleccionadaId == cercano.cargador.id,
                        alSeleccionar = { acciones.alSeleccionar(cercano.cargador.id) },
                        alConfirmar = { acciones.alConfirmar(cercano.cargador.id) },
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.navigationBars),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items = estado.estacionesVisibles, key = { it.estacion.id }) { cercana ->
                    TarjetaEstacion(
                        cercana = cercana,
                        seleccionada = estado.seleccionadaId == cercana.estacion.id,
                        alSeleccionar = { acciones.alSeleccionar(cercana.estacion.id) },
                        alConfirmar = { acciones.alConfirmar(cercana.estacion.id) },
                    )
                }
            }
        }
    }
}

/** Los tres modos, excluyentes entre sí. */
@Composable
private fun SelectorModo(estado: EstadoUi, acciones: Acciones) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = estado.modo == Modo.GLP,
            onClick = { acciones.alCambiarModo(Modo.GLP) },
            label = { Text("Solo GLP") },
        )
        FilterChip(
            selected = estado.modo == Modo.GASOLINA,
            onClick = { acciones.alCambiarModo(Modo.GASOLINA) },
            label = { Text("Gasolina") },
        )
        FilterChip(
            selected = estado.modo == Modo.ELECTRICO,
            onClick = { acciones.alCambiarModo(Modo.ELECTRICO) },
            label = { Text("Eléctrico") },
        )
    }
}

/**
 * Radios en una sola fila que se desliza con el dedo.
 *
 * El degradado de la derecha es la pista de que hay más chips: sin él, el
 * último quedaba cortado a media palabra y parecía un error de la app.
 */
@Composable
private fun SelectorRadio(estado: EstadoUi, acciones: Acciones) {
    val desplazamiento = rememberScrollState()
    val quedanMas = desplazamiento.canScrollForward

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(desplazamiento),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (km in Config.RADIOS_KM) {
                FilterChip(
                    selected = estado.radioKm == km,
                    onClick = { acciones.alCambiarRadio(km) },
                    label = { Text("$km km") },
                )
            }
        }

        if (quedanMas) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .width(36.dp)
                    .height(40.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                                MaterialTheme.colorScheme.surface,
                            ),
                        ),
                    ),
            )
        }
    }
}

// ── Tarjetas de la lista ────────────────────────────────────────────────────

@Composable
private fun TarjetaEstacion(
    cercana: EstacionCercana,
    seleccionada: Boolean,
    alSeleccionar: () -> Unit,
    alConfirmar: () -> Unit,
) {
    val ctx = LocalContext.current
    val estacion = cercana.estacion

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = alSeleccionar),
        colors = CardDefaults.cardColors(
            containerColor = if (seleccionada) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = estacion.nombre,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = estacion.ubicacionLegible,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (estacion.zona.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = estacion.zona,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                PastillaDistancia(
                    cercana.distanciaKm,
                    color = if (estacion.glp) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color(0xFF64748B)
                    },
                )
            }

            if (!estacion.glp) {
                Spacer(Modifier.height(6.dp))
                EtiquetaSimple("Solo gasolina", Color(0xFF64748B))
            }

            val incumple = estacion.incumplimiento != null &&
                estacion.incumplimiento != "CUMPLE" &&
                estacion.incumplimiento.isNotBlank()
            if (incumple) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Incumplimiento registrado por Aresep",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotonNavegacion("Waze", Modifier.weight(1f), relleno = true) {
                    DeepLinks.abrirWaze(ctx, estacion.lat, estacion.lng)
                }
                BotonNavegacion("Google Maps", Modifier.weight(1f), relleno = false) {
                    DeepLinks.abrirGoogleMaps(ctx, estacion.lat, estacion.lng)
                }
            }

            SlotConfirmar(alConfirmar)
        }
    }
}

/** Tarjeta de un punto de carga eléctrico. */
@Composable
private fun TarjetaCargador(
    cercano: CargadorCercano,
    seleccionado: Boolean,
    alSeleccionar: () -> Unit,
    alConfirmar: () -> Unit,
) {
    val ctx = LocalContext.current
    val c = cercano.cargador

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = alSeleccionar),
        colors = CardDefaults.cardColors(
            containerColor = if (seleccionado) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = c.nombre,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listaFuenteCargador(c),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = c.ubicacionLegible,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (c.zona.isNotEmpty()) {
                        Text(
                            text = c.zona,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                PastillaDistancia(cercano.distanciaKm, color = CelesteElectrico)
            }

            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (c.esRapido) EtiquetaSimple("Carga rápida", CelesteElectrico)
                c.acceso?.let { acceso ->
                    if (acceso != "Público") EtiquetaSimple(acceso, Color(0xFFB45309))
                }
                if (!c.esOperativo) EtiquetaSimple(c.estado ?: "No operativo", Color(0xFF64748B))
            }

            if (c.resumenConectores.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = c.resumenConectores,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotonNavegacion("Waze", Modifier.weight(1f), relleno = true) {
                    DeepLinks.abrirWaze(ctx, c.lat, c.lng)
                }
                BotonNavegacion("Google Maps", Modifier.weight(1f), relleno = false) {
                    DeepLinks.abrirGoogleMaps(ctx, c.lat, c.lng)
                }
            }

            SlotConfirmar(alConfirmar)
        }
    }
}

/** Línea chica con la fuente del dato del cargador. */
private fun listaFuenteCargador(c: Cargador): String {
    // Sin el prefijo "Dato de Open Charge Map": la atribución ya se muestra
    // sobre el mapa cuando está activo el modo eléctrico.
    val partes = mutableListOf<String>()
    c.operador?.let { partes += it }
    Fechas.desdeIso(c.verificado)?.let { partes += "verificado $it" }
    return partes.joinToString(" · ")
}

/**
 * Espacio reservado para la fase 2: "Confirmar / Reportar".
 *
 * Todavía no se dibuja nada a propósito: un botón que no hace nada confunde
 * más de lo que ayuda. Cuando exista el backend se reemplaza el cuerpo.
 */
@Composable
private fun SlotConfirmar(alConfirmar: () -> Unit) {
    // TODO(fase 2): botón "¿Sigue despachando?" con fecha de última confirmación.
    @Suppress("UNUSED_EXPRESSION")
    alConfirmar
}


// ── Detalle flotante ────────────────────────────────────────────────────────

@Composable
private fun TarjetaDetalleEstacion(
    cercana: EstacionCercana,
    alCerrar: () -> Unit,
) {
    val ctx = LocalContext.current
    val estacion = cercana.estacion
    val inspeccion = Fechas.desdeIso(estacion.ultimaInspeccion)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 14.dp,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(estacion.nombre, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${
                            Distancia.formatearAprox(cercana.distanciaKm)
                        } · ${estacion.ubicacionLegible}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (inspeccion != null) {
                        Text(
                            text = "Última inspección: $inspeccion",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = alCerrar, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (estacion.glp) {
                        "Confirme por teléfono: el dato indica que vende GLP, " +
                            "no que haya producto hoy."
                    } else {
                        "Esta estación no reporta venta de GLP."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotonNavegacion("Waze", Modifier.weight(1f), relleno = true, alto = 52.dp) {
                    DeepLinks.abrirWaze(ctx, estacion.lat, estacion.lng)
                }
                BotonNavegacion("Google Maps", Modifier.weight(1f), relleno = false, alto = 52.dp) {
                    DeepLinks.abrirGoogleMaps(ctx, estacion.lat, estacion.lng)
                }
            }
        }
    }
}

@Composable
private fun TarjetaDetalleCargador(cercano: CargadorCercano, alCerrar: () -> Unit) {
    val ctx = LocalContext.current
    val c = cercano.cargador

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 14.dp,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(c.nombre, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = listaFuenteCargador(c),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${
                            Distancia.formatearAprox(cercano.distanciaKm)
                        } · ${c.ubicacionLegible}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = alCerrar, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                }
            }

            // Los conectores van en una sola línea: en el detalle asomado no hay
            // alto para una lista y lo importante es qué conector y cuánta potencia.
            if (c.resumenConectores.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = c.resumenConectores,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(6.dp))

            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Dato de Open Charge Map: no confirma que esté libre hoy.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotonNavegacion("Waze", Modifier.weight(1f), relleno = true, alto = 52.dp) {
                    DeepLinks.abrirWaze(ctx, c.lat, c.lng)
                }
                BotonNavegacion("Google Maps", Modifier.weight(1f), relleno = false, alto = 52.dp) {
                    DeepLinks.abrirGoogleMaps(ctx, c.lat, c.lng)
                }
            }
        }
    }
}

// ── Piezas pequeñas ─────────────────────────────────────────────────────────

/** Celeste de los puntos de carga. El mismo que usa el mapa. */
private val CelesteElectrico = Color(0xFF0E7490)

@Composable
private fun PastillaDistancia(distanciaKm: Double, color: Color) {
    Surface(shape = RoundedCornerShape(12.dp), color = color) {
        Text(
            text = Distancia.formatearAprox(distanciaKm),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun EtiquetaSimple(texto: String, color: Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = color) {
        Text(
            text = texto,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun BotonNavegacion(
    texto: String,
    modifier: Modifier = Modifier,
    relleno: Boolean,
    alto: Dp = 48.dp,
    alTocar: () -> Unit,
) {
    val colores = if (relleno) {
        ButtonDefaults.buttonColors()
    } else {
        ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
    Button(
        onClick = alTocar,
        modifier = modifier.heightIn(min = alto),
        colors = colores,
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(texto, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun Banner(estado: EstadoUi, acciones: Acciones) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.errorContainer) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    estado.aviso ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                estado.avisoDetalle?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            IconButton(onClick = acciones.alCerrarAviso, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Cerrar aviso",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun SinResultados(estado: EstadoUi, acciones: Acciones) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = if (estado.cargando) "Cargando…" else "Nada en este radio",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = textoAyudaVacio(estado),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (!estado.cargando) {
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val siguiente = Config.RADIOS_KM.firstOrNull { it > estado.radioKm }
                if (siguiente != null) {
                    Button(
                        onClick = { acciones.alCambiarRadio(siguiente) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("Ampliar a $siguiente km") }
                }
            }
        }
    }
}

@Composable
private fun PantallaErrorFatal(mensaje: String, alReintentar: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(48.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text("No se pudieron cargar los datos", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            Text(
                mensaje,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = alReintentar, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Reintentar")
            }
        }
    }
}

// ── Textos ──────────────────────────────────────────────────────────────────

private fun textoConteo(estado: EstadoUi): String {
    val n = estado.cantidadVisible
    val singular = if (estado.modo == Modo.ELECTRICO) "cargador" else "estación"
    val plural = if (estado.modo == Modo.ELECTRICO) "cargadores" else "estaciones"
    return when {
        n == 0 -> "Sin resultados"
        n == 1 -> "1 $singular"
        else -> "$n $plural"
    }
}

private fun textoSubtitulo(estado: EstadoUi): String {
    val que = when (estado.modo) {
        Modo.GLP -> "con GLP"
        Modo.GASOLINA -> "con gasolina"
        Modo.ELECTRICO -> "cargadores"
    }
    val partes = mutableListOf("$que en ${estado.radioKm} km")
    if (estado.modo != Modo.ELECTRICO) {
        estado.generadoEl?.let { partes += "datos de $it" }
    }
    if (estado.origen?.tipo == TipoOrigen.PUNTO_MAPA) {
        partes += "desde el punto que tocaste"
    }
    return partes.joinToString(" · ")
}

private fun textoAyudaVacio(estado: EstadoUi): String = when {
    estado.origen?.tipo == TipoOrigen.RESPALDO ->
        "No tenemos tu ubicación, así que buscamos desde San José. " +
            "Activá la ubicación para ver lo que está cerca de vos."

    estado.modo == Modo.ELECTRICO && estado.totalCargadores == 0 ->
        "Esta versión de la app no trae los cargadores eléctricos."

    else ->
        "Probá ampliando el radio de búsqueda o tocando otro punto del mapa."
}
