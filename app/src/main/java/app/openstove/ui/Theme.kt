package app.openstove.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Palette OpenStove : fond noir, texte et accents bleus. */
val FlameBlue = Color(0xFF3B82F6)
val FlameSky = Color(0xFF60A5FA)
val FlamePale = Color(0xFF93C5FD)
val Ember = Color(0xFFFF8A3D)
val Danger = Color(0xFFFF6B6B)
val Ok = Color(0xFF4ADE80)

private val Scheme = darkColorScheme(
    primary = FlameBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0D2A4D),
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = FlameSky,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF14243A),
    onSecondaryContainer = Color(0xFFD6E6FF),
    background = Color.Black,
    onBackground = FlameSky,
    surface = Color.Black,
    onSurface = Color(0xFFDCE8FF),
    surfaceVariant = Color(0xFF0E1625),
    onSurfaceVariant = Color(0xFF8FA6C8),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF060A12),
    surfaceContainer = Color(0xFF0A111D),
    surfaceContainerHigh = Color(0xFF0F1828),
    surfaceContainerHighest = Color(0xFF152036),
    outline = Color(0xFF2A3A55),
    outlineVariant = Color(0xFF1A2538),
    error = Danger,
)

/** Taille d'affichage courante et moyen de la changer. */
class UiScale(val value: Float, val set: (Float) -> Unit)

val LocalUiScale = androidx.compose.runtime.staticCompositionLocalOf { UiScale(1f) {} }

@Composable
fun PoeleTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}
