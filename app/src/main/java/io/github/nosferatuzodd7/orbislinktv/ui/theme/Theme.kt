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
import androidx.compose.ui.graphics.luminance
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

// Night aurora (docs/design.md): blue-black darks, quiet opaque surfaces, and one vivid two-stop accent the viewer
// picks (Settings > Appearance). The accent marks where the focus is and what is chosen; green, amber and red only say
// a state. Screens read colours through MaterialTheme.colorScheme or OrbisTheme.colors, and every size in dp or sp,
// which the interface size (UiSize) scales in this one place.

@Immutable
data class OrbisColors(
    /** Night: the app's background. */
    val background: Color,
    /** Cards and panels. */
    val panel: Color,
    /** A raised or focused surface, dialogs. */
    val panelAlt: Color,
    /** Hairline borders and dividers. */
    val line: Color,
    val text: Color,
    val textMuted: Color,
    /** Focus ring, selected tab, the primary button. */
    val accent: Color,
    /** The accent gradient's second stop. */
    val accent2: Color,
    val textOnAccent: Color,
    val ok: Color,
    val warn: Color,
    val error: Color,
)

/** The accent presets, named after the ecosystem's logos: [start] → [end]. */
enum class Accent(val start: Color, val end: Color) {
    Aurora(Color(0xFFE5408F), Color(0xFF7B3FE4)), // OrbisLink TV
    Orbis(Color(0xFF5B7CFF), Color(0xFF2FB5F5)), // OrbisLink PC
    Nova(Color(0xFF18C6B3), Color(0xFF2F6BFF)),
    Sdk(Color(0xFFF5A524), Color(0xFFF0445A)),
    Mono(Color(0xFFDADDF0), Color(0xFF8E94B8)),
}

/** What is drawn behind every screen: soft accent glows, one diagonal wash, night only, or the Orbit loop ([OrbitBackground]). */
enum class Backdrop { Aurora, Gradient, Solid, Orbit }

/** The two Orbit videos (docs/design.md, "Orbit"); the swatch is the video's own background and rod colours. */
enum class OrbitPalette(val swatchStart: Color, val swatchEnd: Color) {
    Graphite(Color(0xFF232328), Color(0xFF9EBCD8)),
    Indigo(Color(0xFF2A2152), Color(0xFF4E5CD7)),
}

/** How the Orbit backdrop moves: the looping video, its first frame, or neither (night only). */
enum class Motion { Video, Still, Off }

/** How strong the backdrop's colour is: a multiplier on its alpha. */
enum class Intensity(val alpha: Float) { Low(0.55f), Medium(1f), High(1.45f) }

/** The viewer's look, from Settings > Appearance; [AppearanceStore] keeps it. */
@Immutable
data class Appearance(
    val accent: Accent = Accent.Aurora,
    val backdrop: Backdrop = Backdrop.Aurora,
    val intensity: Intensity = Intensity.Medium,
    val orbit: OrbitPalette = OrbitPalette.Graphite,
    val motion: Motion = Motion.Video,
)

private val Night = Color(0xFF0B0D17)

fun orbisColors(accent: Accent, backdrop: Backdrop = Backdrop.Aurora) = OrbisColors(
    background = Night,
    panel = Color(0xFF151829),
    panelAlt = Color(0xFF1E2236),
    line = Color(0xFF2A2F48),
    text = Color(0xFFECEEFF),
    // Over Orbit's brightest frame under its thinnest veil, the usual muted tone falls to 2:1; this one keeps 4.5:1.
    textMuted = if (backdrop == Backdrop.Orbit) Color(0xFFC5C9E2) else Color(0xFF8E94B8),
    accent = accent.start,
    accent2 = accent.end,
    // White on the deep accents, night on the light ones (NOVA's teal, SDK's amber, Mono): AA either way.
    textOnAccent = if (accent.start.luminance() > 0.35f) Night else Color.White,
    ok = Color(0xFF3DD68C),
    warn = Color(0xFFF5B83D),
    error = Color(0xFFFF5D6C),
)

/** The default look, for previews and tests. */
val NightAurora = orbisColors(Accent.Aurora)

/**
 * The interface size chosen in Settings. Every dp and sp scales by [factor], so the whole layout shrinks or grows
 * together; the overscan margins do not ([overscanPadding]). Small keeps every focus target at least 40 dp on screen
 * ([FocusTargetHeight]), and no text goes under [MIN_TEXT_SP] in any size.
 */
enum class UiSize(val factor: Float) { Small(0.85f), Medium(0.92f), Large(1f) }

/** The smallest text on screen, in sp after scaling: about 24 px on a 1080p TV, legible from the sofa. */
const val MIN_TEXT_SP = 12f

private val LocalOrbisColors = staticCompositionLocalOf { NightAurora }
private val LocalAppearance = staticCompositionLocalOf { Appearance() }
private val LocalUiSize = staticCompositionLocalOf { UiSize.Medium }
// The density before the interface size: a theme inside another one scales from this, not twice.
private val LocalUnscaledDensity = staticCompositionLocalOf<Density?> { null }

object OrbisTheme {
    val colors: OrbisColors @Composable @ReadOnlyComposable get() = LocalOrbisColors.current
    val appearance: Appearance @Composable @ReadOnlyComposable get() = LocalAppearance.current
    val uiSize: UiSize @Composable @ReadOnlyComposable get() = LocalUiSize.current
}

private val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_bold, FontWeight.Bold),
)

/** Only for what is copied or compared: addresses, ports, versions. */
val MonoFamily = FontFamily(Font(R.font.jetbrains_mono_regular, FontWeight.Normal), Font(R.font.jetbrains_mono_medium, FontWeight.Medium))

/**
 * One family, a calm scale (at Large, on the 960×540 dp canvas): display 28, headline 22, title 17, body 15, label 13,
 * small 12. A style under [MIN_TEXT_SP] after [size] stops there.
 */
internal fun typography(size: UiSize): Typography {
    fun style(sp: Float, weight: FontWeight, leading: Float = 1.3f): TextStyle {
        val fontSize = maxOf(sp, MIN_TEXT_SP / size.factor)
        return TextStyle(fontFamily = Figtree, fontWeight = weight, fontSize = fontSize.sp, lineHeight = (fontSize * leading).sp)
    }
    return Typography(
        displayLarge = style(28f, FontWeight.SemiBold, 1.2f),
        displayMedium = style(28f, FontWeight.SemiBold, 1.2f),
        displaySmall = style(28f, FontWeight.SemiBold, 1.2f),
        headlineLarge = style(22f, FontWeight.SemiBold, 1.2f),
        headlineMedium = style(22f, FontWeight.SemiBold, 1.2f),
        headlineSmall = style(19f, FontWeight.SemiBold, 1.25f),
        titleLarge = style(17f, FontWeight.SemiBold),
        titleMedium = style(17f, FontWeight.SemiBold),
        titleSmall = style(15f, FontWeight.SemiBold),
        bodyLarge = style(15f, FontWeight.Normal, 1.4f),
        bodyMedium = style(15f, FontWeight.Normal, 1.4f),
        bodySmall = style(13f, FontWeight.Normal, 1.4f),
        labelLarge = style(14f, FontWeight.Medium),
        labelMedium = style(13f, FontWeight.Medium),
        labelSmall = style(12f, FontWeight.Normal),
    )
}

/** Radius follows hierarchy: buttons 12, cards and rows 14, panels and dialogs 22; chips and tabs are pills. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp), // buttons, fields
    medium = RoundedCornerShape(14.dp), // cards, rows
    large = RoundedCornerShape(22.dp), // panels, dialogs, the rail
    extraLarge = RoundedCornerShape(28.dp),
)

val PillShape = RoundedCornerShape(percent = 50)

private fun colorScheme(c: OrbisColors) = darkColorScheme(
    primary = c.accent,
    onPrimary = c.textOnAccent,
    secondary = c.accent2,
    background = c.background,
    onBackground = c.text,
    surface = c.panel,
    onSurface = c.text,
    surfaceVariant = c.panelAlt,
    onSurfaceVariant = c.textMuted,
    inverseSurface = c.panelAlt,
    inverseOnSurface = c.text,
    border = c.accent, // the focus ring
    borderVariant = c.line,
    error = c.error,
)

object Spacing {
    val Small = 8.dp
    val Medium = 12.dp
    val Large = 16.dp
    val XLarge = 24.dp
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

val FocusBorderWidth = 2.dp

/**
 * The one bold thing: the viewer's accent behind everything, as soft gradients over night (no image, no live blur).
 * Aurora is two large glows and a faint third; Gradient one diagonal wash; Solid night only.
 */
fun Modifier.ambientBackground(c: OrbisColors, appearance: Appearance) = drawBehind {
    drawRect(c.background)
    val k = appearance.intensity.alpha
    when (appearance.backdrop) {
        Backdrop.Aurora -> {
            // Bright and small rather than faint and wide: a faint magenta over night reads as maroon.
            glow(c.accent, 0.36f * k, 0.95f, -0.08f, 0.48f)
            glow(c.accent2, 0.34f * k, 0.08f, 1.08f, 0.55f)
            glow(c.accent2, 0.12f * k, 0.62f, 0.55f, 0.36f)
        }
        Backdrop.Gradient -> drawRect(
            Brush.linearGradient(
                0f to c.accent.copy(alpha = (0.22f * k).coerceAtMost(1f)),
                0.4f to c.accent2.copy(alpha = (0.10f * k).coerceAtMost(1f)),
                0.85f to Color.Transparent,
                start = Offset(size.width, 0f),
                end = Offset(0f, size.height),
            ),
        )
        Backdrop.Solid, Backdrop.Orbit -> Unit // Orbit is a view of its own, above this night
    }
}

private fun DrawScope.glow(color: Color, alpha: Float, x: Float, y: Float, radius: Float) {
    val tone = color.copy(alpha = alpha.coerceAtMost(1f))
    drawRect(Brush.radialGradient(listOf(tone, tone.copy(alpha = 0f)), Offset(size.width * x, size.height * y), size.width * radius))
}

/** A quiet surface on the backdrop: the panel colour, opaque, with a hairline edge. [raised] for dialogs and menus. */
fun Modifier.panel(c: OrbisColors, shape: Shape, raised: Boolean = false) = this
    .background(if (raised) c.panelAlt else c.panel, shape)
    .border(1.dp, c.line, shape)

/** The app's theme at the interface size [size] and the viewer's [appearance] (the defaults unless they chose others). */
@Composable
fun OrbisLinkTvTheme(size: UiSize = UiSize.Medium, appearance: Appearance = Appearance(), content: @Composable () -> Unit) {
    val unscaled = LocalUnscaledDensity.current ?: LocalDensity.current
    val colors = orbisColors(appearance.accent, appearance.backdrop)
    // fontScale stays the system's: the viewer's text size and the interface size multiply once, not twice.
    CompositionLocalProvider(
        LocalUnscaledDensity provides unscaled,
        LocalDensity provides Density(unscaled.density * size.factor, unscaled.fontScale),
        LocalUiSize provides size,
        LocalAppearance provides appearance,
        LocalOrbisColors provides colors,
    ) {
        MaterialTheme(colorScheme = colorScheme(colors), shapes = AppShapes, typography = typography(size), content = content)
    }
}
