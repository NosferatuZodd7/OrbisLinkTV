package io.github.nosferatuzodd7.orbislinktv.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Shapes
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme

// Design tokens. The final design replaces these values; screens only read them through the theme or here.

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8AB4F8),
    onPrimary = Color(0xFF0B1E3A),
    background = Color(0xFF101114),
    onBackground = Color(0xFFE6E7EA),
    surface = Color(0xFF1A1C20),
    onSurface = Color(0xFFE6E7EA),
    surfaceVariant = Color(0xFF2A2D33),
    onSurfaceVariant = Color(0xFFB4B7BE),
    border = Color(0xFF8AB4F8),
)

// tv-material defaults until the design arrives.
private val AppTypography = Typography()
private val AppShapes = Shapes()

object Spacing {
    val Small = 8.dp
    val Medium = 16.dp
    val Large = 24.dp
}

/** Overscan-safe margins for TV (about 5% of a 960x540 dp screen), applied once by the app shell. */
val OverscanPadding = PaddingValues(horizontal = 48.dp, vertical = 27.dp)

val FocusBorderWidth = 2.dp

@Composable
fun OrbisLinkTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, shapes = AppShapes, typography = AppTypography, content = content)
}
