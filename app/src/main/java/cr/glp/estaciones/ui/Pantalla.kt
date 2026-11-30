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
import cr.glp.estaciones.data.Config
import cr.glp.estaciones.data.EstacionCercana
import cr.glp.estaciones.data.Fechas
import cr.glp.estaciones.geo.DeepLinks
import cr.glp.estaciones.geo.Distancia

/** Acciones que la pantalla puede disparar. */
data class Acciones(
    val alSeleccionar: (String) -> Unit,
    val alCerrarDetalle: () -> Unit,
    val alCambiarRadio: (Int) -> Unit,
    val alCambiarFiltro: (Boolean) -> Unit,
    val alTocarMapa: (Double, Double) -> Unit,
    val alVolverAUbicacion: () -> Unit,
    val alReintentarUbicacion: () -> Unit,
    val alCerrarAviso: () -> Unit,
    val alActualizarDatos: () -> Unit,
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

        // Altura del panel inferior, como fracción de la pantalla.
        // 0.40 = asomado (se ve el mapa). 0.90 = casi pantalla completa (para leer la lista).
        var fraccion by remember { mutableFloatStateOf(0.42f) }
        var altoApilado by remember { mutableStateOf(0.dp) }

        MapaEstaciones(
            estaciones = estado.estacionesVisibles,
            origen = estado.origen,
            seleccionadaId = estado.seleccionadaId,
            peticion = peticionCentrado,
            alturaCubierta = altoApilado,
            onSeleccionar = acciones.alSeleccionar,
            onTocarMapa = acciones.alTocarMapa,
            modifier = Modifier.fillMaxSize(),
        )

        // ── Chip superior: solo cuando se está buscando desde un punto del mapa ──
        if (estado.origen?.tipo == TipoOrigen.PUNTO_MAPA) {
            ChipBuscandoDesdeAqui(
                alVolver = acciones.alVolverAUbicacion,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = 12.dp, start = 12.dp, end = 12.dp),
            )
        }

        // ── Botón "mi ubicación" flotando sobre el mapa ──
        FilledIconButton(
            onClick = acciones.alVolverAUbicacion,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = altoApilado + 16.dp)
                .size(56.dp),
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

        // ── Detalle + panel inferior ──
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { altoApilado = with(densidad) { it.height.toDp() } },
        ) {
            if (seleccionada != null) {
                TarjetaDetalle(
                    cercana = seleccionada,
                    alCerrar = acciones.alCerrarDetalle,
                )
            }

            PanelInferior(
                estado = estado,
                acciones = acciones,
                altura = alturaMaxima * fraccion,
                alArrastrar = { deltaPx ->
                    val altoPx = with(densidad) { alturaMaxima.toPx() }
                    if (altoPx > 0f) {
                        fraccion = (fraccion - deltaPx / altoPx).coerceIn(0.30f, 0.92f)
                    }
                },
                alSoltar = {
                    fraccion = if (fraccion > 0.62f) 0.90f else 0.42f
                },
            )
        }
    }
}

// ── Panel inferior ──────────────────────────────────────────────────────────

@Composable
private fun PanelInferior(
    estado: EstadoUi,
    acciones: Acciones,
    altura: Dp,
    alArrastrar: (Float) -> Unit,
    alSoltar: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(altura),
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 12.dp,
    ) {
        Column(Modifier.fillMaxSize()) {
            // Asa para arrastrar.
            val estadoArrastre = rememberDraggableState { delta -> alArrastrar(delta) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = estadoArrastre,
                        onDragStopped = { alSoltar() },
                    )
                    .padding(vertical = 10.dp),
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

            // Encabezado: cuántas hay.
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            textoConteo(estado),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            textoSubtitulo(estado),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = acciones.alActualizarDatos) {
                        if (estado.actualizando) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Actualizar datos",
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Selector de radio.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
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

                Spacer(Modifier.height(8.dp))

                // Filtro GLP / todas.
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

                // Aviso (permiso negado, datos viejos, error de red...).
                if (estado.aviso != null) {
                    Spacer(Modifier.height(10.dp))
                    Banner(estado, acciones)
                }

                Spacer(Modifier.height(10.dp))
            }

            // Lista.
            if (estado.estacionesVisibles.isEmpty()) {
                SinResultados(estado, acciones)
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.navigationBars),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(
                        items = estado.estacionesVisibles,
                        key = { it.estacion.id },
                    ) { cercana ->
                        TarjetaEstacion(
                            cercana = cercana,
                            seleccionada = estado.seleccionadaId == cercana.estacion.id,
                            alSeleccionar = { acciones.alSeleccionar(cercana.estacion.id) },
                        )
                    }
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
    alSeleccionar: () -> Unit,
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
                    Spacer(Modifier.height(2.dp))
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
                PastillaDistancia(Distancia.formatear(cercana.distanciaKm))
            }

            Spacer(Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                EtiquetaGlp(estacion.glp)
                Spacer(Modifier.weight(1f))
            }

            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotonNavegacion(
                    texto = "Waze",
                    modifier = Modifier.weight(1f),
                    relleno = true,
                ) {
                    DeepLinks.abrirWaze(ctx, estacion.lat, estacion.lng)
                }
                BotonNavegacion(
                    texto = "Google Maps",
                    modifier = Modifier.weight(1f),
                    relleno = false,
                ) {
                    DeepLinks.abrirGoogleMaps(ctx, estacion.lat, estacion.lng)
                }
            }
        }
    }
}

// ── Detalle flotante ────────────────────────────────────────────────────────

@Composable
private fun TarjetaDetalle(cercana: EstacionCercana, alCerrar: () -> Unit) {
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
                            Distancia.formatear(cercana.distanciaKm)
                        } · ${estacion.ubicacionLegible}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (estacion.zona.isNotEmpty()) {
                        Text(
                            text = estacion.zona,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (inspeccion != null) {
                        Text(
                            text = "Última inspección: $inspeccion",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = alCerrar) {
                    Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                }
            }

            Spacer(Modifier.height(10.dp))
            EtiquetaGlp(estacion.glp)
            Spacer(Modifier.height(6.dp))

            Text(
                text = if (estacion.glp) {
                    "Confirmá por teléfono antes de ir: el dato indica que la " +
                        "estación vende GLP, no que haya producto hoy."
                } else {
                    "Esta estación no reporta venta de GLP."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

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

@Composable
private fun PastillaDistancia(texto: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primary,
    ) {
        Text(
            text = texto,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun EtiquetaGlp(vendeGlp: Boolean) {
    val color = if (vendeGlp) Color(0xFF0B6E4F) else Color(0xFF475569)
    val texto = if (vendeGlp) "Vende GLP" else "Solo gasolina"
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
    alto: Dp = 46.dp,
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
private fun ChipBuscandoDesdeAqui(alVolver: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Buscando desde este punto",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.inverseOnSurface,
            )
            TextButton(onClick = alVolver) {
                Text("Mi ubicación", color = MaterialTheme.colorScheme.inversePrimary)
            }
        }
    }
}

@Composable
private fun Banner(estado: EstadoUi, acciones: Acciones) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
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
            IconButton(onClick = acciones.alCerrarAviso) {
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
                    Button(onClick = { acciones.alCambiarRadio(siguiente) }) {
                        Text("Ampliar a $siguiente km")
                    }
                }
                if (estado.soloGlp) {
                    Button(onClick = { acciones.alCambiarFiltro(false) }) {
                        Text("Ver todas")
                    }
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
            Button(onClick = alReintentar) { Text("Reintentar") }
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

    partes += when {
        estado.soloGlp && estado.radioKm > 0 -> "con GLP en ${
            estado.radioKm
        } km"
        estado.radioKm > 0 -> "en ${estado.radioKm} km"
        else -> ""
    }

    estado.generadoEl?.let { partes += "datos de $it" }

    return partes.filter { it.isNotEmpty() }.joinToString(" · ")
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
