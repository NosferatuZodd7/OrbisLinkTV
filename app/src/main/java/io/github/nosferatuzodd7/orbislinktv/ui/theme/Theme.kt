package io.github.nosferatuzodd7.orbislinktv.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Shapes
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import io.github.nosferatuzodd7.orbislinktv.R

// Graphite (docs/design.md): the visual family of OrbisLink on the PC. Champagne (brass) marks what is focused or
// chosen, the cold blue (accent) what is active or technical; green, amber and red only say a state.
// Screens read colours through MaterialTheme.colorScheme or OrbisTheme.colors, and every size in dp or sp, which the
// interface size (UiSize) scales in this one place.

@Immutable
data class OrbisColors(
    val background: Color,
    val backgroundDeep: Color,
    val panel: Color,
    val panelAlt: Color,
    /** How much of the room shows through a pane: 1 is opaque. */
    val panelOpacity: Float,
    val text: Color,
    val ink: Color,
    val textMuted: Color,
    val accent: Color,
    val textOnAccent: Color,
    val brass: Color,
    val ok: Color,
    val warn: Color,
    val error: Color,
    val primaryFill: Color,
    val primaryText: Color,
)

val Graphite = OrbisColors(
    background = Color(0xFF141416),
    backgroundDeep = Color(0xFF0B0B0D),
    panel = Color(0xFF28282C),
    panelAlt = Color(0xFF323237),
    panelOpacity = 0.58f,
    text = Color(0xFFF4F1EA),
    ink = Color(0xFFFAF8F4),
    textMuted = Color(0xFFA9A49C),
    accent = Color(0xFF9EBCD8),
    textOnAccent = Color(0xFF10151A),
    brass = Color(0xFFD8C3A0),
    ok = Color(0xFF8CC7A1),
    warn = Color(0xFFE2B66E),
    error = Color(0xFFE58A80),
    primaryFill = Color(0xFFF4F1EA),
    primaryText = Color(0xFF16161A),
)

/**
 * The interface size chosen in Settings. Every dp and sp scales by [factor], so the whole layout shrinks or grows
 * together; the overscan margins do not ([overscanPadding]). Large is the approved mockup's size. Small keeps every
 * focus target of 56 dp at least 48 dp on screen, and no text goes under [MIN_TEXT_SP] in any size.
 */
enum class UiSize(val factor: Float) { Small(0.86f), Medium(0.92f), Large(1f) }

/** The smallest text on screen, in sp after scaling. */
const val MIN_TEXT_SP = 14f

private val LocalOrbisColors = staticCompositionLocalOf { Graphite }
private val LocalUiSize = staticCompositionLocalOf { UiSize.Medium }
// The density before the interface size: a theme inside another one scales from this, not twice.
private val LocalUnscaledDensity = staticCompositionLocalOf<Density?> { null }

object OrbisTheme {
    val colors: OrbisColors @Composable @ReadOnlyComposable get() = LocalOrbisColors.current
    val uiSize: UiSize @Composable @ReadOnlyComposable get() = LocalUiSize.current
}

private val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_bold, FontWeight.Bold),
)

/** For what is copied or compared: addresses, ports, sizes, versions. */
val MonoFamily = FontFamily(Font(R.font.jetbrains_mono_regular, FontWeight.Normal), Font(R.font.jetbrains_mono_medium, FontWeight.Medium))

/** The type scale at the mockup's size (960×540 dp); a style under [MIN_TEXT_SP] after [size] stops there. */
internal fun typography(size: UiSize): Typography {
    fun style(sp: Float, weight: FontWeight): TextStyle {
        val fontSize = maxOf(sp, MIN_TEXT_SP / size.factor)
        return TextStyle(fontFamily = Figtree, fontWeight = weight, fontSize = fontSize.sp, lineHeight = (fontSize * 1.25f).sp)
    }
    return Typography(
        displayLarge = style(48f, FontWeight.Bold),
        displayMedium = style(48f, FontWeight.Bold),
        displaySmall = style(36f, FontWeight.Bold),
        headlineLarge = style(36f, FontWeight.Bold),
        headlineMedium = style(36f, FontWeight.Bold),
        headlineSmall = style(28f, FontWeight.SemiBold),
        titleLarge = style(24f, FontWeight.SemiBold),
        titleMedium = style(24f, FontWeight.SemiBold),
        titleSmall = style(20f, FontWeight.SemiBold),
        bodyLarge = style(20f, FontWeight.Normal),
        bodyMedium = style(20f, FontWeight.Normal),
        bodySmall = style(16f, FontWeight.Normal),
        labelLarge = style(20f, FontWeight.SemiBold),
        labelMedium = style(16f, FontWeight.SemiBold),
        labelSmall = style(14f, FontWeight.Medium),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp), // cards
    large = RoundedCornerShape(28.dp), // panels
    extraLarge = RoundedCornerShape(40.dp),
)

private fun colorScheme(c: OrbisColors) = darkColorScheme(
    primary = c.accent,
    onPrimary = c.textOnAccent,
    secondary = c.brass,
    background = c.background,
    onBackground = c.text,
    surface = c.panel,
    onSurface = c.text,
    surfaceVariant = c.panelAlt,
    onSurfaceVariant = c.textMuted,
    inverseSurface = c.primaryFill,
    inverseOnSurface = c.primaryText,
    border = c.brass, // the focus outline
    error = c.error,
)

object Spacing {
    val Small = 8.dp
    val Medium = 16.dp
    val Large = 24.dp
}

/**
 * Overscan-safe margins for TV (about 5% of a 960x540 dp screen), applied once by the app shell. They stay the same
 * on screen whatever the interface size, so they are divided by the factor that scales every dp.
 */
@Composable
@ReadOnlyComposable
fun overscanPadding(): PaddingValues {
    val factor = OrbisTheme.uiSize.factor
    return PaddingValues(horizontal = 48.dp / factor, vertical = 27.dp / factor)
}

val FocusBorderWidth = 3.dp

/**
 * The room behind the glass: dim, with a warm light at the top right and a cold one at the bottom left. Drawn as soft
 * gradients, so it needs no image and no live blur.
 */
fun Modifier.ambientBackground(c: OrbisColors) = drawBehind {
    drawRect(Brush.linearGradient(listOf(c.background, c.backgroundDeep), Offset.Zero, Offset(size.width * 0.4f, size.height)))
    light(Color(0x8C5A3C28), 0.50f, 0.60f, 0.45f)
    light(Color(0x6BC9965A), 0.78f, 0.18f, 0.42f)
    light(Color(0x386E8CAF), 0.20f, 0.85f, 0.36f)
    light(Color(0x4DB47846), 0.92f, 0.80f, 0.28f)
}

private fun DrawScope.light(color: Color, x: Float, y: Float, radius: Float) = drawRect(
    Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), Offset(size.width * x, size.height * y), size.width * radius),
)

/** The app's theme at the interface size [size] (Medium unless the viewer chose another). */
/** Glass plate: the panel at [opacity], a light from the top and a fine bright edge. */
fun Modifier.glass(c: OrbisColors, shape: Shape, opacity: Float = c.panelOpacity) = this
    .background(c.panel.copy(alpha = opacity), shape)
    .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.08f), 0.45f to Color.Transparent), shape)
    .border(1.dp, Color.White.copy(alpha = 0.14f), shape)

@Composable
fun OrbisLinkTvTheme(size: UiSize = UiSize.Medium, content: @Composable () -> Unit) {
    val unscaled = LocalUnscaledDensity.current ?: LocalDensity.current
    // fontScale stays the system's: the viewer's text size and the interface size multiply once, not twice.
    CompositionLocalProvider(
        LocalUnscaledDensity provides unscaled,
        LocalDensity provides Density(unscaled.density * size.factor, unscaled.fontScale),
        LocalUiSize provides size,
        LocalOrbisColors provides Graphite,
    ) {
        MaterialTheme(colorScheme = colorScheme(Graphite), shapes = AppShapes, typography = typography(size), content = content)
    }
}
