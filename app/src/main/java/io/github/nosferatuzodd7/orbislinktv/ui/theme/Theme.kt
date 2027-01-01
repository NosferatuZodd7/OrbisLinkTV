package io.github.nosferatuzodd7.orbislinktv.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Shapes
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import io.github.nosferatuzodd7.orbislinktv.R

// Premiere (docs/design.md): a black canvas, white glass controls, and one white fill on screen, which is the focus.
// Green, amber and red only say a state, always with a word; the viewer's accent preset (Settings > Appearance) is
// decoration only: the current tab's underline, progress, small detail. Screens read colours through
// MaterialTheme.colorScheme or OrbisTheme.colors, and every size in dp or sp, which the interface size (UiSize) scales
// in this one place.

@Immutable
data class OrbisColors(
    /** The canvas: black. */
    val background: Color,
    /** An opaque surface for cards and panels whose backdrop is not dark enough for glass. */
    val panel: Color,
    /** A raised opaque surface: dialogs, menus. */
    val panelAlt: Color,
    /** A resting control (button, chip, list row) on a dark scrim: white at 24%. */
    val glass: Color,
    /** A raised panel or sheet over a dimmed screen: white at 26%. */
    val glassRaised: Color,
    /** The one white fill: whatever has the focus. Its content is [onFocus]. Unspecified in a theme, whose [ring] alone is the focus. */
    val focus: Color,
    val onFocus: Color,
    val text: Color,
    /** The second and last text tier: white at 72%. */
    val textMuted: Color,
    /** Decoration only (the current tab's underline, progress, small detail): never focus, never a large fill. */
    val accent: Color,
    /** The accent gradient's second stop; in a theme, the accent for words: a group's name. */
    val accent2: Color,
    val ok: Color,
    val warn: Color,
    val error: Color,
    // What only a theme changes ([Theme]); these are the app's own look. Unspecified: it has no colour of its own for that.
    /** The line around a card with the focus, and around a theme's every control with it. */
    val ring: Color = focus,
    /** The line around a card, a panel or a row. */
    val edge: Color = Color.Transparent,
    /** The line around a button at rest, its words, and the line around a small one or a chip. */
    val outline: Color = Color.Transparent,
    val control: Color = text,
    val outlineSmall: Color = outline,
    /** The page's or the question's one main action, and its words. */
    val main: Color = Color.Unspecified,
    val onMain: Color = control,
    /** What can be typed in, and its line. */
    val field: Color = panelAlt,
    val fieldEdge: Color = Color.Transparent,
    /** The open one of a list. */
    val chosen: Color = glass,
    /** The chosen one of a few, its words and its line. */
    val pick: Color = chosen,
    val onPick: Color = text,
    val pickEdge: Color = Color.Transparent,
    /** The line between two rows. */
    val divider: Color = Color.White.copy(alpha = 0.12f),
    /** The error red for words: #FF5D6C reaches 7:1 only on pure black. */
    val danger: Color = Color(0xFFFF8A95),
    /** The line around a button that deletes; filled, the yes to deleting, and its words. */
    val dangerEdge: Color = error,
    val delete: Color = Color.Unspecified,
    val onDelete: Color = danger,
    /** Neither good nor wrong: the sign of a piece of information, a console in rest mode. */
    val info: Color = Color.Unspecified,
    /** The open padlock of a jailbreak. */
    val hen: Color = Color.Unspecified,
    /** A fact's fill. */
    val tag: Color = Color.Unspecified,
    /** How strong a second line is in its control's own colour. */
    val second: Float = 0.72f,
    /** A page's title. */
    val title: Color = Color.Unspecified,
    /** What the consoles' grey pictures are tinted with. */
    val cover: Color = Color.Unspecified,
    /** The foot of a side sheet, under its buttons. */
    val foot: Color = Color(0xFF111114),
)

/** Whether these are the app's own look's: a theme never fills what has the focus. */
internal val OrbisColors.own get() = focus.isSpecified

/** The accent presets, named after the ecosystem's logos: [start] → [end]. */
enum class Accent(val start: Color, val end: Color) {
    Aurora(Color(0xFFE5408F), Color(0xFF7B3FE4)), // OrbisLink TV
    Orbis(Color(0xFF5B7CFF), Color(0xFF2FB5F5)), // OrbisLink PC
    Nova(Color(0xFF18C6B3), Color(0xFF2F6BFF)),
    Sdk(Color(0xFFF5A524), Color(0xFFF0445A)),
    Mono(Color(0xFFDADDF0), Color(0xFF8E94B8)),
}

/** What is drawn behind every screen: soft accent glows, one diagonal wash, black only, or the Orbit loop ([OrbitBackground]). */
enum class Backdrop { Aurora, Gradient, Solid, Orbit }

/** The two Orbit videos (docs/design.md, "Orbit"); the swatch is the video's own background and rod colours. */
enum class OrbitPalette(val swatchStart: Color, val swatchEnd: Color) {
    Graphite(Color(0xFF232328), Color(0xFF9EBCD8)),
    Indigo(Color(0xFF2A2152), Color(0xFF4E5CD7)),
}

/** How the Orbit backdrop moves: the looping video, its first frame, or neither (black only). */
enum class Motion { Video, Still, Off }

/** How strong the backdrop's colour is: a multiplier on its alpha. */
enum class Intensity(val alpha: Float) { Low(0.55f), Medium(1f), High(1.45f) }

/** How a transfer shows how far it is: the bar, large figures over two rows of dots, a figure in an orbit, or a tile that lights up dot by dot. */
enum class TransferLook { Original, Letters, Orbit, Cover }

/**
 * A whole look: the app's own, or one of the three OrbisLink has on every device (docs/design.md, "Themes"; Themes.kt).
 * [key]: its saved name. [scene]: what burns or flowers on the billboard, at [pictures] a second at most.
 */
enum class Theme(val key: String, val scene: String? = null, val pictures: Int = 0) {
    Premiere("premiere"), Tactical("tactical"), Ember("ember", "bonfire", 30), Bloom("bloom", "bloom", 24)
}

/** The viewer's look, from Settings > Appearance; [AppearanceStore] keeps it. */
@Immutable
data class Appearance(
    // Down to [motion]: of the app's own look only ([shown]).
    val accent: Accent = Accent.Aurora,
    val backdrop: Backdrop = Backdrop.Orbit,
    val intensity: Intensity = Intensity.Medium,
    val orbit: OrbitPalette = OrbitPalette.Graphite,
    val motion: Motion = Motion.Video,
    val transfer: TransferLook = TransferLook.Letters,
    /** The billboard's card about OrbisLink for PC: on until "Don't show again"; Settings > Appearance turns it back on. */
    val siblingTip: Boolean = true,
    /** Keep the last screen of each console's stream as its picture (PreviewStore); off deletes them all. */
    val saveLastScreen: Boolean = true,
    val theme: Theme = Theme.Premiere,
    /** The [theme]'s scene on the billboard, where it has one. */
    val scene: Boolean = true,
) {
    /** As it is drawn: a theme brings its own colours and backdrop, and the choices it hides in Settings do nothing. */
    internal fun shown() = if (theme == Theme.Premiere) this else Appearance(backdrop = Backdrop.Solid, transfer = transfer, siblingTip = siblingTip, saveLastScreen = saveLastScreen, theme = theme, scene = scene)
}

fun orbisColors(accent: Accent) = OrbisColors(
    background = Color.Black,
    panel = Color(0xFF1C1C20),
    panelAlt = Color(0xFF26262B),
    glass = Color.White.copy(alpha = 0.24f),
    glassRaised = Color.White.copy(alpha = 0.26f),
    focus = Color(0xFFF0F0F0),
    onFocus = Color.Black,
    text = Color.White,
    textMuted = Color.White.copy(alpha = 0.72f),
    accent = accent.start,
    accent2 = accent.end,
    ok = Color(0xFF3DD68C),
    warn = Color(0xFFF5B83D),
    error = Color(0xFFFF5D6C),
)

/** The default look, for previews and tests. */
val PremiereColors = orbisColors(Accent.Aurora)

/**
 * The interface size chosen in Settings. Every dp and sp scales by [factor], so the whole layout shrinks or grows
 * together; the overscan margins do not ([overscanPadding]). Small keeps every focus target at least 40 dp on screen
 * ([FocusTargetHeight]), and no text goes under [MIN_TEXT_SP] in any size.
 */
enum class UiSize(val factor: Float) { Small(0.85f), Medium(1f), Large(1.15f) }

/** The smallest text on screen, in sp after scaling: about 24 px on a 1080p TV, legible from the sofa. */
const val MIN_TEXT_SP = 12f

private val LocalOrbisColors = staticCompositionLocalOf { PremiereColors }
private val LocalAppearance = staticCompositionLocalOf { Appearance() }
private val LocalUiSize = staticCompositionLocalOf { UiSize.Medium }
// The density before the interface size: a theme inside another one scales from this, not twice.
private val LocalUnscaledDensity = staticCompositionLocalOf<Density?> { null }

object OrbisTheme {
    val colors: OrbisColors @Composable @ReadOnlyComposable get() = LocalOrbisColors.current
    val appearance: Appearance @Composable @ReadOnlyComposable get() = LocalAppearance.current
    val uiSize: UiSize @Composable @ReadOnlyComposable get() = LocalUiSize.current
}

internal val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_bold, FontWeight.Bold),
)

/** Archivo SemiCondensed ExtraBold: hero names and page titles only. */
val DisplayFamily = FontFamily(Font(R.font.archivo_semicondensed_extrabold, FontWeight.ExtraBold))

/** Only for what is copied or compared: addresses, ports, versions. */
val MonoFamily = FontFamily(Font(R.font.jetbrains_mono_regular, FontWeight.Normal), Font(R.font.jetbrains_mono_medium, FontWeight.Medium))

/**
 * At Medium (1.0): hero 56 and page titles 40 in Archivo; row titles 24, buttons 18, body 17, captions 14 in Figtree.
 * A style under [MIN_TEXT_SP] after [size] stops there (captions are 12 on screen at Small).
 */
internal fun typography(size: UiSize, theme: Theme = Theme.Premiere, title: Color = Color.Unspecified): Typography {
    fun style(sp: Float, weight: FontWeight, leading: Float = 1.3f, family: FontFamily = Figtree): TextStyle {
        val fontSize = maxOf(sp, MIN_TEXT_SP / size.factor)
        return TextStyle(
            fontFamily = family,
            fontWeight = weight,
            fontSize = fontSize.sp,
            lineHeight = (fontSize * leading).sp,
            letterSpacing = if (family == DisplayFamily) (-0.005).em else TextUnit.Unspecified,
        )
    }
    fun display(sp: Float) = style(sp, FontWeight.ExtraBold, 1.08f, DisplayFamily)
    val own = Typography(
        displayLarge = display(56f), // the hero's name
        displayMedium = display(40f), // page titles
        displaySmall = display(32f),
        headlineLarge = display(40f),
        headlineMedium = display(40f),
        headlineSmall = style(24f, FontWeight.SemiBold, 1.2f), // row titles
        titleLarge = style(22f, FontWeight.SemiBold, 1.25f),
        titleMedium = style(20f, FontWeight.SemiBold, 1.25f),
        titleSmall = style(18f, FontWeight.SemiBold),
        bodyLarge = style(17f, FontWeight.Normal, 1.45f),
        bodyMedium = style(17f, FontWeight.Normal, 1.45f),
        bodySmall = style(15f, FontWeight.Normal, 1.4f),
        labelLarge = style(18f, FontWeight.SemiBold), // buttons
        labelMedium = style(16f, FontWeight.Medium),
        labelSmall = style(14f, FontWeight.Normal), // the caption floor
    )
    return own.of(theme, title)
}

/** [radius], or none in Tactical, where everything is square. */
@Composable
@ReadOnlyComposable
internal fun corner(radius: Dp) = if (square) 0.dp else radius

/** Whether nothing is round: Tactical. */
internal val square: Boolean @Composable @ReadOnlyComposable get() = LocalAppearance.current.theme == Theme.Tactical

/** Radius follows hierarchy: buttons and fields 12, tiles and rows 12, sheets and dialogs 20; chips and tabs are pills. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp), // buttons, fields
    medium = RoundedCornerShape(12.dp), // tiles, cards, rows
    large = RoundedCornerShape(20.dp), // sheets, panels, dialogs
    extraLarge = RoundedCornerShape(28.dp),
)

private val SquareShapes = RoundedCornerShape(0.dp).let { Shapes(it, it, it, it, it) }

private val Pill = RoundedCornerShape(percent = 50)

val PillShape: Shape @Composable @ReadOnlyComposable get() = if (square) SquareShapes.small else Pill

/** A state's dot, a ring around a number or a sign. */
internal val DotShape: Shape @Composable @ReadOnlyComposable get() = if (square) SquareShapes.small else CircleShape

private fun colorScheme(c: OrbisColors) = darkColorScheme(
    primary = c.focus.takeOrElse { c.main },
    onPrimary = c.onFocus.takeOrElse { c.onMain },
    secondary = c.accent,
    background = c.background,
    onBackground = c.text,
    surface = c.panel,
    onSurface = c.text,
    surfaceVariant = c.panelAlt,
    onSurfaceVariant = c.textMuted,
    inverseSurface = c.focus.takeOrElse { c.main },
    inverseOnSurface = c.onFocus.takeOrElse { c.onMain },
    border = c.ring, // the focus ring
    borderVariant = Color.Transparent,
    error = c.error,
)

object Spacing {
    val Small = 8.dp
    val Medium = 12.dp
    val Large = 16.dp
    val XLarge = 24.dp
}

/** A large interface and large text together: a page then has room for little more than its first row of cards. */
@Composable
internal fun largest() = OrbisTheme.uiSize.factor * LocalDensity.current.fontScale > 1.4f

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

/**
 * The size of [qr], a picture with one pixel a module: up to [size], less where the room is less, and always the same
 * whole number of screen pixels a module, so that every one is as wide as the next.
 */
internal fun Modifier.qrSize(qr: ImageBitmap, size: Dp): Modifier = layout { measurable, constraints ->
    val side = minOf(size.roundToPx(), constraints.maxWidth, constraints.maxHeight) / qr.width * qr.width
    val placed = measurable.measure(Constraints.fixed(side, side))
    layout(side, side) { placed.place(0, 0) }
}

/** A focus ring's width (fields, tiles): never a 1 dp stroke. */
val FocusBorderWidth = 3.dp

/**
 * Behind everything: the viewer's accent as soft gradients over black (no image, no live blur). Aurora is two large
 * glows and a faint third; Gradient one diagonal wash; Solid black only. Orbit paints nothing here: it is a view of its
 * own, and nothing is painted under an opaque video.
 */
fun Modifier.ambientBackground(c: OrbisColors, appearance: Appearance) = drawBehind {
    if (appearance.backdrop == Backdrop.Orbit) return@drawBehind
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
        Backdrop.Solid, Backdrop.Orbit -> Unit
    }
}

private fun DrawScope.glow(color: Color, alpha: Float, x: Float, y: Float, radius: Float) {
    val tone = color.copy(alpha = alpha.coerceAtMost(1f))
    drawRect(Brush.radialGradient(listOf(tone, tone.copy(alpha = 0f)), Offset(size.width * x, size.height * y), size.width * radius))
}

/** A quiet opaque surface on the backdrop, with no edge but a theme's. [raised] for dialogs and menus. */
fun Modifier.panel(c: OrbisColors, shape: Shape, raised: Boolean = false) = background(if (raised) c.panelAlt else c.panel, shape).edged(c, shape)

/** The app's theme at the interface size [size] and the viewer's [appearance] (the defaults unless they chose others). */
@Composable
fun OrbisLinkTvTheme(size: UiSize = UiSize.Medium, appearance: Appearance = Appearance(), content: @Composable () -> Unit) {
    val unscaled = LocalUnscaledDensity.current ?: LocalDensity.current
    val colors = appearance.theme.colors ?: orbisColors(appearance.accent)
    // fontScale stays the system's: the viewer's text size and the interface size multiply once, not twice.
    CompositionLocalProvider(
        LocalUnscaledDensity provides unscaled,
        LocalDensity provides Density(unscaled.density * size.factor, unscaled.fontScale),
        LocalUiSize provides size,
        LocalAppearance provides appearance.shown(),
        LocalOrbisColors provides colors,
    ) {
        MaterialTheme(colorScheme(colors), if (appearance.theme == Theme.Tactical) SquareShapes else AppShapes, typography(size, appearance.theme, colors.title), content = content)
    }
}
