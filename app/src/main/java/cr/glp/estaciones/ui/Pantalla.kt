package cr.glp.estaciones.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.unit.sp
import cr.glp.estaciones.R
import cr.glp.estaciones.data.Config
import cr.glp.estaciones.data.EstacionCercana
import cr.glp.estaciones.data.Fechas
import cr.glp.estaciones.geo.DeepLinks
import cr.glp.estaciones.geo.Distancia

/** Estados de la hoja inferior. */
enum class EstadoHoja { ASOMADA, MEDIA, EXPANDIDA }

/** Acciones que la pantalla puede disparar. */
data class Acciones(
    val alSeleccionar: (String) -> Unit,
    val alCerrarDetalle: () -> Unit,
    val alCambiarRadio: (Int) -> Unit,
    val alCambiarFiltro: (Boolean) -> Unit,
    val alTocarMapa: (Double, Double) -> Unit,
    val alMoverMapa: (Double, Double) -> Unit,
    val alVolverAUbicacion: () -> Unit,
    val alReintentarUbicacion: () -> Unit,
    val alBuscarEnZona: () -> Unit,
    val alAlternarMapaOscuro: () -> Unit,
    val alCerrarAviso: () -> Unit,
    val alActualizarDatos: () -> Unit,
    /**
     * Fase 2: confirmar / reportar una estación. Todavía no hace nada; está
     * aquí para que la UI tenga el hueco reservado y no haya que rediseñar.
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

    val seleccionada = estado.estacionesVisibles.firstOrNull {
        it.estacion.id == estado.seleccionadaId
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val alturaMaxima = maxHeight
        val densidad = LocalDensity.current

        var hoja by remember { mutableStateOf(EstadoHoja.ASOMADA) }
        var fraccion by remember { mutableFloatStateOf(FRACCION_ASOMADA) }
        var altoApilado by remember { mutableStateOf(0.dp) }

        MapaEstaciones(
            estaciones = estado.estacionesVisibles,
            origen = estado.origen,
            seleccionadaId = estado.seleccionadaId,
            peticion = peticionCentrado,
            mapaOscuro = estado.mapaOscuro,
            alturaCubierta = altoApilado,
            onSeleccionar = acciones.alSeleccionar,
            onTocarMapa = acciones.alTocarMapa,
            onMoverMapa = acciones.alMoverMapa,
            modifier = Modifier.fillMaxSize(),
        )

        // ── Degradado superior: que la hora y los íconos se lean sobre el mapa ──
        ScrimSuperior()

        // ── Atribución del mapa (la piden OpenStreetMap y CARTO) ──
        Text(
            text = if (estado.mapaOscuro) "© OpenStreetMap · © CARTO" else "© OpenStreetMap",
            style = MaterialTheme.typography.labelSmall,
            color = if (estado.mapaOscuro) Color.White.copy(alpha = 0.85f) else Color(0xFF334155),
            modifier = Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(start = 12.dp, top = 10.dp)
                .background(
                    color = if (estado.mapaOscuro) Color(0x66000000) else Color(0xCCFFFFFF),
                    shape = RoundedCornerShape(6.dp),
                )
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )

        // ── Interruptor de mapa oscuro ──
        IconButton(
            onClick = acciones.alAlternarMapaOscuro,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(end = 8.dp, top = 4.dp)
                .size(48.dp)
                .background(
                    color = if (estado.mapaOscuro) Color(0x99000000) else Color(0xCCFFFFFF),
                    shape = CircleShape,
                ),
        ) {
            Icon(
                painter = painterResource(
                    if (estado.mapaOscuro) R.drawable.ic_luna else R.drawable.ic_sol,
                ),
                contentDescription = if (estado.mapaOscuro) {
                    "Usar mapa claro"
                } else {
                    "Usar mapa oscuro"
                },
                tint = if (estado.mapaOscuro) Color.White else Color(0xFF0F172A),
                modifier = Modifier.size(22.dp),
            )
        }

        // ── Aviso: buscando desde un punto del mapa ──
        // Va abajo y a la izquierda a propósito. Arriba tapaba los pines
        // cercanos y competía con la barra de estado del teléfono.
        if (estado.origen?.tipo == TipoOrigen.PUNTO_MAPA) {
            AvisoPuntoDeBusqueda(
                alVolver = acciones.alVolverAUbicacion,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, bottom = altoApilado + 14.dp),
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
            // Solo aparece si el chofer movió el mapa a otra zona.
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

        // ── Detalle + hoja inferior ──
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { altoApilado = with(densidad) { it.height.toDp() } },
        ) {
            if (seleccionada != null) {
                TarjetaDetalle(
                    cercana = seleccionada,
                    fechaDatos = estado.generadoEl,
                    alCerrar = acciones.alCerrarDetalle,
                )
            }

            HojaInferior(
                estado = estado,
                acciones = acciones,
                estadoHoja = hoja,
                altura = alturaMaxima * fraccion,
                alArrastrar = { deltaPx ->
                    val altoPx = with(densidad) { alturaMaxima.toPx() }
                    if (altoPx > 0f) {
                        fraccion = (fraccion - deltaPx / altoPx)
                            .coerceIn(FRACCION_ASOMADA - 0.04f, FRACCION_EXPANDIDA)
                    }
                },
                alSoltar = {
                    // Encaja en el anclaje más cercano.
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

// Fracciones de la hoja inferior, relativas a la altura de la pantalla.
private const val FRACCION_ASOMADA = 0.30f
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

// ── Hoja inferior ───────────────────────────────────────────────────────────

@Composable
private fun HojaInferior(
    estado: EstadoUi,
    acciones: Acciones,
    estadoHoja: EstadoHoja,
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
            // Asa: arrastrar o tocar para cambiar de estado.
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
                ContenidoAsomado(estado, acciones)
            } else {
                ContenidoLista(estado, acciones)
            }
        }
    }
}

/**
 * Estado "asomado": solo la estación con GLP más cercana y su botón de Waze.
 * La idea es llegar a navegar en dos toques: abrir la app y tocar Waze.
 */
@Composable
private fun ContenidoAsomado(estado: EstadoUi, acciones: Acciones) {
    val cercana = estado.destacada

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        if (estado.avisoRadio != null) {
            Text(
                text = estado.avisoRadio,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
        }

        if (cercana == null) {
            Text(
                text = "No hay estaciones para mostrar.",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Tocá el mapa en otra zona o cambiá el filtro.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }

        TarjetaDestacada(
            cercana = cercana,
            fechaDatos = estado.generadoEl,
            alTocar = { acciones.alSeleccionar(cercana.estacion.id) },
        )

        Spacer(Modifier.height(6.dp))
        Text(
            text = "Deslizá hacia arriba para ver las ${estado.estacionesVisibles.size} más cercanas",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Tarjeta grande de la estación más cercana con GLP, con Waze a lo ancho. */
@Composable
private fun TarjetaDestacada(
    cercana: EstacionCercana,
    fechaDatos: String?,
    alTocar: () -> Unit,
) {
    val ctx = LocalContext.current
    val estacion = cercana.estacion

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = alTocar),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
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
                PastillaDistancia(cercana.distanciaKm, esGlp = true)
            }

            Spacer(Modifier.height(10.dp))

            // Waze a lo ancho: es el botón que el chofer va a tocar.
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

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotonNavegacion(
                    texto = "Google Maps",
                    modifier = Modifier.weight(1f),
                    relleno = false,
                ) {
                    DeepLinks.abrirGoogleMaps(ctx, estacion.lat, estacion.lng)
                }
            }

            Spacer(Modifier.height(6.dp))
            LineaConfianza(fechaDatos)
        }
    }
}

// ── Contenido con la lista completa ─────────────────────────────────────────

@Composable
private fun ContenidoLista(estado: EstadoUi, acciones: Acciones) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(textoConteo(estado), style = MaterialTheme.typography.titleMedium)
                    Text(
                        textoSubtitulo(estado),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = acciones.alActualizarDatos, modifier = Modifier.size(48.dp)) {
                    if (estado.actualizando) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "Actualizar datos")
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            SelectorRadio(estado, acciones)
            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = estado.soloGlp,
                    onClick = { acciones.alCambiarFiltro(true) },
                    label = { Text("Solo GLP") },
                )
                FilterChip(
                    selected = !estado.soloGlp,
                    onClick = { acciones.alCambiarFiltro(false) },
                    label = { Text("Todas") },
                )
            }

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

            Spacer(Modifier.height(4.dp))
            Text(
                text = "Distancias ${Config.LEYENDA_DISTANCIA}.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
        }

        if (estado.estacionesVisibles.isEmpty()) {
            SinResultados(estado, acciones)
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
                        fechaDatos = estado.generadoEl,
                        alSeleccionar = { acciones.alSeleccionar(cercana.estacion.id) },
                        alConfirmar = { acciones.alConfirmar(cercana.estacion.id) },
                    )
                }
            }
        }
    }
}

/**
 * Radios en dos filas: en una sola fila el último chip quedaba cortado y no
 * había pista de que se podía deslizar.
 */
@Composable
private fun SelectorRadio(estado: EstadoUi, acciones: Acciones) {
    val filas = Config.RADIOS_KM.chunked(3)
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        for (fila in filas) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (km in fila) {
                    FilterChip(
                        selected = estado.radioKm == km,
                        onClick = { acciones.alCambiarRadio(km) },
                        label = { Text("$km km") },
                    )
                }
            }
        }
    }
}

// ── Tarjeta de la lista ─────────────────────────────────────────────────────

@Composable
private fun TarjetaEstacion(
    cercana: EstacionCercana,
    seleccionada: Boolean,
    fechaDatos: String?,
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
                    // Confianza del dato: de dónde sale y de cuándo es.
                    LineaConfianza(fechaDatos)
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
                PastillaDistancia(cercana.distanciaKm, esGlp = estacion.glp)
            }

            if (!estacion.glp) {
                Spacer(Modifier.height(6.dp))
                EtiquetaSoloGasolina()
            }

            // Aviso de incumplimiento: el campo no es constante en los datos,
            // una estación sí trae una falta registrada.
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

            // Hueco reservado para la fase 2 (confirmaciones de choferes).
            SlotConfirmar(alConfirmar)
        }
    }
}

/**
 * Espacio reservado para la fase 2: "Confirmar / Reportar".
 *
 * Todavía no se dibuja nada a propósito: un botón que no hace nada confunde
 * más de lo que ayuda. Cuando exista el backend, se reemplaza el cuerpo de
 * esta función y la tarjeta ya tiene su lugar ganado.
 */
@Composable
private fun SlotConfirmar(alConfirmar: () -> Unit) {
    // TODO(fase 2): botón "¿Sigue despachando GLP?" con fecha de última confirmación.
    @Suppress("UNUSED_EXPRESSION")
    alConfirmar
}

/** "Dato de Aresep · actualizado 30 nov 2026" */
@Composable
private fun LineaConfianza(fechaDatos: String?) {
    Text(
        text = if (fechaDatos != null) "Dato de Aresep · actualizado $fechaDatos" else "Dato de Aresep",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

// ── Detalle flotante ────────────────────────────────────────────────────────

@Composable
private fun TarjetaDetalle(
    cercana: EstacionCercana,
    fechaDatos: String?,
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
                    Spacer(Modifier.height(2.dp))
                    LineaConfianza(fechaDatos)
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

            // Aviso honesto: el dato dice que vende GLP, no que haya hoy.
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

// ── Piezas pequeñas ─────────────────────────────────────────────────────────

/**
 * Insignia de distancia.
 *
 * Verde SOLO si la estación vende GLP: el verde no debe significar dos cosas.
 * Para "solo gasolina" va en gris neutro.
 */
@Composable
private fun PastillaDistancia(distanciaKm: Double, esGlp: Boolean) {
    val fondo = if (esGlp) MaterialTheme.colorScheme.primary else Color(0xFF64748B)
    Surface(shape = RoundedCornerShape(12.dp), color = fondo) {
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
private fun EtiquetaSoloGasolina() {
    Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFF64748B)) {
        Text(
            text = "Solo gasolina",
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

/**
 * Aviso discreto de que las distancias se miden desde un punto tocado en el
 * mapa, no desde el carro. Va sobre el mapa pero abajo, fuera del centro.
 */
@Composable
private fun AvisoPuntoDeBusqueda(alVolver: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Buscando desde un punto",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = alVolver,
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text("Mi ubicación", style = MaterialTheme.typography.labelMedium)
            }
        }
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
            text = if (estado.cargando) "Cargando estaciones…" else "Ninguna estación en este radio",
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
                if (estado.soloGlp) {
                    Button(
                        onClick = { acciones.alCambiarFiltro(false) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("Ver todas") }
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
            Text("No se pudieron cargar las estaciones", style = MaterialTheme.typography.titleLarge)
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
    val n = estado.estacionesVisibles.size
    return when {
        n == 0 -> "Sin estaciones"
        n == 1 -> "1 estación"
        else -> "$n estaciones"
    }
}

private fun textoSubtitulo(estado: EstadoUi): String {
    val partes = mutableListOf<String>()
    partes += if (estado.soloGlp) "con GLP en ${estado.radioKm} km" else "en ${estado.radioKm} km"
    estado.generadoEl?.let { partes += "datos de $it" }
    return partes.joinToString(" · ")
}

private fun textoAyudaVacio(estado: EstadoUi): String = when {
    estado.origen?.tipo == TipoOrigen.RESPALDO ->
        "No tenemos tu ubicación, así que buscamos desde San José. " +
            "Activá la ubicación para ver lo que está cerca de vos."

    estado.soloGlp && estado.conteoEnRadio > 0 ->
        "Hay ${estado.conteoEnRadio} estación(es) en ${estado.radioKm} km, " +
            "pero ninguna reporta venta de GLP. Probá con \"Ver todas\"."

    else ->
        "Probá ampliando el radio de búsqueda o tocando otro punto del mapa."
}
