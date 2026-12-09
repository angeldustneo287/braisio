package app.openstove.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Palette OpenStove : accents bleus, en sombre (fond noir) ou en clair (fond blanc).
 * Les couleurs qui changent avec le thème se lisent via [LocalPalette] (getters @Composable) ;
 * dans un Canvas, les lire avant le bloc de dessin.
 */
@Immutable
class Palette(
    val blue: Color, val sky: Color, val pale: Color, val ember: Color, val danger: Color, val ok: Color,
    /** Texte fort (grands chiffres, titres de cartes). */
    val ink: Color,
    /** Fond des éléments inactifs (piste de jauge, grille du planning). */
    val track: Color, val grid: Color,
    /** Éléments désactivés / sélection grisée. */
    val muted: Color,
    /** Bouton « Éteindre ». */
    val offButton: Color, val onOffButton: Color,
    /** Repère de consigne sur la jauge et curseur « maintenant ». */
    val marker: Color,
    val dark: Boolean,
)

private val DarkPalette = Palette(
    blue = Color(0xFF3B82F6), sky = Color(0xFF60A5FA), pale = Color(0xFF93C5FD),
    ember = Color(0xFFFF8A3D), danger = Color(0xFFFF6B6B), ok = Color(0xFF4ADE80),
    ink = Color.White, track = Color(0xFF152036), grid = Color(0xFF1C2A44), muted = Color(0xFF2A3A55),
    offButton = Color(0xFF1C2A44), onOffButton = Color.White, marker = Color.White, dark = true,
)

private val LightPalette = Palette(
    blue = Color(0xFF2563EB), sky = Color(0xFF1D4ED8), pale = Color(0xFF3F5F8F),
    ember = Color(0xFFEA580C), danger = Color(0xFFDC2626), ok = Color(0xFF16A34A),
    ink = Color(0xFF0F1B2D), track = Color(0xFFDCE6F3), grid = Color(0xFFC9D6E8), muted = Color(0xFFB8C7DC),
    offButton = Color(0xFFE3ECF8), onOffButton = Color(0xFF1D4ED8), marker = Color(0xFF0F1B2D), dark = false,
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

val FlameBlue: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.blue
val FlameSky: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.sky
val FlamePale: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.pale
val Ember: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.ember
val Danger: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.danger
val Ok: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.ok
val Ink: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.ink

private val DarkScheme = darkColorScheme(
    primary = DarkPalette.blue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0D2A4D),
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = DarkPalette.sky,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF14243A),
    onSecondaryContainer = Color(0xFFD6E6FF),
    background = Color.Black,
    onBackground = DarkPalette.sky,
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
    error = DarkPalette.danger,
)

private val LightScheme = lightColorScheme(
    primary = LightPalette.blue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBE8FE),
    onPrimaryContainer = Color(0xFF0B2A5B),
    secondary = LightPalette.sky,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3ECF8),
    onSecondaryContainer = Color(0xFF0B2A5B),
    background = Color.White,
    onBackground = LightPalette.sky,
    surface = Color.White,
    onSurface = Color(0xFF0F1B2D),
    surfaceVariant = Color(0xFFEEF3FA),
    onSurfaceVariant = Color(0xFF55657E),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F9FD),
    surfaceContainer = Color(0xFFF1F5FB),
    surfaceContainerHigh = Color(0xFFEAF0F9),
    surfaceContainerHighest = Color(0xFFE1E9F5),
    outline = Color(0xFFB8C7DC),
    outlineVariant = Color(0xFFD5DFEC),
    error = LightPalette.danger,
)

/** Thème choisi : 0 = comme le téléphone, 1 = clair, 2 = sombre. */
class ThemeChoice(val value: Int, val set: (Int) -> Unit)

val LocalThemeChoice = staticCompositionLocalOf { ThemeChoice(0) {} }

/** Taille d'affichage courante et moyen de la changer. */
class UiScale(val value: Float, val set: (Float) -> Unit)

val LocalUiScale = androidx.compose.runtime.staticCompositionLocalOf { UiScale(1f) {} }

@Composable
fun PoeleTheme(choice: Int = 0, content: @Composable () -> Unit) {
    val dark = when (choice) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    CompositionLocalProvider(LocalPalette provides if (dark) DarkPalette else LightPalette) {
        val scheme = if (dark) DarkScheme else LightScheme
        MaterialTheme(colorScheme = scheme) {
            // Fond de toute l'appli (la fenêtre est noire par défaut).
            androidx.compose.foundation.layout.Box(
                androidx.compose.ui.Modifier.fillMaxSize().background(scheme.background),
            ) { content() }
        }
    }
}
