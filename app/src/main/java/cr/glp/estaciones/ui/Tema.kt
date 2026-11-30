package cr.glp.estaciones.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// ── Paleta ──────────────────────────────────────────────────────────────────
// Pensada para leerse de un vistazo desde el asiento del vehículo:
// contrastes altos, verde para "vende GLP", gris azulado para "solo gasolina".

val VerdeGlp = Color(0xFF0B6E4F)
val VerdeGlpClaro = Color(0xFF16A97A)
val AzulOrigen = Color(0xFF1D4ED8)
val AmbarSeleccion = Color(0xFFF59E0B)
val GrisGasolina = Color(0xFF475569)

private val Claro = lightColorScheme(
    primary = VerdeGlp,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3F5E7),
    onPrimaryContainer = Color(0xFF052E22),
    secondary = Color(0xFF334155),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF0F172A),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEEF2F6),
    onSurfaceVariant = Color(0xFF334155),
    outline = Color(0xFF94A3B8),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

private val Oscuro = darkColorScheme(
    primary = VerdeGlpClaro,
    onPrimary = Color(0xFF002D1F),
    primaryContainer = Color(0xFF0B4A36),
    onPrimaryContainer = Color(0xFFB8F5DF),
    secondary = Color(0xFFCBD5E1),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF334155),
    onSecondaryContainer = Color(0xFFE2E8F0),
    background = Color(0xFF0F172A),
    onBackground = Color(0xFFE8EEF6),
    surface = Color(0xFF16223A),
    onSurface = Color(0xFFE8EEF6),
    surfaceVariant = Color(0xFF22314D),
    onSurfaceVariant = Color(0xFFB9C6D8),
    outline = Color(0xFF64748B),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
)

/**
 * Tipografía más grande que el Material por defecto.
 * La app se usa con el teléfono en el soporte del carro, a un brazo de distancia.
 */
private val Tipografia = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
)

@Composable
fun TemaGlp(
    oscuro: Boolean = isSystemInDarkTheme(),
    contenido: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (oscuro) Oscuro else Claro,
        typography = Tipografia,
        content = contenido,
    )
}
