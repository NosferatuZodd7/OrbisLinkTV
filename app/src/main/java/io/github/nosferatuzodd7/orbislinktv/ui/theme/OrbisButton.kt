package io.github.nosferatuzodd7.orbislinktv.ui.theme

import androidx.compose.runtime.getValue
import android.animation.ValueAnimator
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.ProvideTextStyle
import androidx.tv.material3.Surface
import androidx.tv.material3.Text

/** The height of a focus target: 48 dp, which stays above 40 dp on screen at the smallest interface size. */
val FocusTargetHeight = 48.dp

/** A [compact][OrbisButton] button's height: 40 dp on screen at every interface size, never less. */
val CompactTargetHeight: Dp @Composable @ReadOnlyComposable get() = maxOf(40.dp, 40.dp / OrbisTheme.uiSize.factor)

/** The house curve for every eased move: the focus growth, the launch, a message making room. */
internal val FocusEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** Whether a control draws its focus (the white fill or ring): set from the same state that draws it, for tests. */
internal val FocusShown = SemanticsPropertyKey<Boolean>("FocusShown")

/** What a node paints between the backdrop and its content, bottom first (a control's resting fill, a panel): ContrastTest composites it under the text. */
internal val Underlay = SemanticsPropertyKey<List<Color>>("Underlay")

/**
 * The focus as the focus node itself has it. An InteractionSource only reports a focus gained after its collector
 * starts, so a control focused in its first composition (most screens' first control) stayed drawn as unfocused.
 */
@Composable
internal fun rememberFocused(): MutableState<Boolean> = remember { mutableStateOf(false) }

/**
 * Follows the focus of the control this modifier wraps into [focused], and grows the control to [scale] while focused,
 * in 120 ms; only through the graphics layer, so nothing is laid out again. With the system's animations off there is
 * no scale at all: the white fill alone shows the focus. tv-material's own scale and glow stay off (a glow is a blur
 * redrawn on every video frame).
 */
@Composable
internal fun Modifier.focusLook(focused: MutableState<Boolean>, scale: Float, resting: Color? = null, origin: TransformOrigin = TransformOrigin.Center): Modifier {
    val animationsOn = remember { ValueAnimator.areAnimatorsEnabled() }
    val target = if (focused.value && animationsOn) scale else 1f
    val current by animateFloatAsState(target, tween(120, easing = FocusEasing), label = "focus scale")
    return onFocusChanged { focused.value = it.isFocused }
        .semantics {
            this[FocusShown] = focused.value
            if (resting != null) this[Underlay] = listOf(resting)
        }
        .graphicsLayer { scaleX = current; scaleY = current; transformOrigin = origin }
}

private val NoScale = 1f

private val GrowFromStart = TransformOrigin(0f, 0.5f)

/** A primary button's least width, so the first slot keeps its size whatever its label says. */
val PrimaryMinWidth = 176.dp

private val DisabledFill = Color.White.copy(alpha = 0.10f)

/**
 * The app's button: glass at rest, and the screen's one white fill, with black content, while it has the focus (no
 * ring, no glow). [primary] is a screen's main action, in its first slot, where its focus lands: at least 176 dp wide,
 * the same glass as the rest (one white, one glass: its place tells it apart, not a tint). [compact] is
 * shorter, with smaller text and less padding, for dense panels (the stream menu, keypads, dialogs). [resting] is its
 * fill at rest where the glass would let too much of the backdrop through.
 */
@Composable
fun OrbisButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    main: Boolean = primary, // the action the screen or the question is for, wherever it stands: a theme fills it
    compact: Boolean = false,
    danger: Boolean = false,
    resting: Color = OrbisTheme.colors.glass,
    grow: Float = 1.05f,
    row: Boolean = false, // a full row of a list or a sheet: it keeps their edges, and its words are the text's in every look
    side: Dp = if (compact) 14.dp else 20.dp,
    onLongClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val c = OrbisTheme.colors
    val shape = MaterialTheme.shapes.small
    val focused = rememberFocused()
    val on = focused.value && enabled
    val rest = (if (!main) Color.Unspecified else if (danger) c.delete else c.main).takeOrElse { if (danger) Color.Transparent else resting }
    val words = if (danger) (if (main) c.onDelete else c.danger) else if (main) c.onMain else if (row) c.text else c.control
    val fill = if (on) c.focus.takeOrElse { rest } else rest
    val ink = if (on) c.onFocus.takeOrElse { words } else words
    val off = if (c.own) DisabledFill else resting
    val edge = if (!enabled) c.divider else if (main) Color.Transparent else if (danger) c.dangerEdge else if (row) c.edge else if (compact) c.outlineSmall else c.outline
    Button(
        onClick = onClick,
        onLongClick = onLongClick,
        // A primary button opens a row at the page's keyline: it grows from its left edge, so it keeps that line.
        modifier = modifier.focusLook(focused, if (row) NoScale else grow, resting = if (enabled) rest else off, origin = if (primary) GrowFromStart else TransformOrigin.Center)
            .outlined({ on }, shape, edge).then(if (primary && !compact) Modifier.widthIn(min = PrimaryMinWidth) else Modifier),
        enabled = enabled,
        scale = ButtonDefaults.scale(scale = NoScale, focusedScale = NoScale, pressedScale = NoScale, disabledScale = NoScale, focusedDisabledScale = NoScale),
        glow = ButtonDefaults.glow(glow = Glow.None, focusedGlow = Glow.None, pressedGlow = Glow.None),
        shape = ButtonDefaults.shape(shape),
        // Drawn from [focused], not from tv-material's own focus state (see rememberFocused).
        colors = ButtonDefaults.colors(
            // A destructive action is red text on no fill at rest (a lighter red, for 7:1 on a dark panel); focused it is
            // the one white fill like any other.
            containerColor = fill,
            contentColor = ink,
            focusedContainerColor = c.focus.takeOrElse { rest },
            focusedContentColor = c.onFocus.takeOrElse { words },
            pressedContainerColor = c.focus.takeOrElse { rest },
            pressedContentColor = c.onFocus.takeOrElse { words },
            disabledContainerColor = off,
            disabledContentColor = c.textMuted,
        ),
        border = ButtonDefaults.border(border = Border.None, focusedBorder = Border.None, pressedBorder = Border.None),
        contentPadding = PaddingValues(horizontal = side),
    ) {
        // The height goes on the content: on the button itself the label would sit at its top.
        val content = @Composable {
            Row(Modifier.heightIn(min = if (compact) CompactTargetHeight else FocusTargetHeight), verticalAlignment = Alignment.CenterVertically, content = content)
        }
        val style = if (compact) MaterialTheme.typography.labelMedium.asButton() else MaterialTheme.typography.labelLarge
        ProvideTextStyle(if (row) style.asWritten() else style, content)
    }
}

/**
 * A pill for one of a few choices (interface size, accent, backdrop): glass at rest, white with black content while
 * focused; the chosen one carries a check mark, not a tint, and says so to TalkBack. [swatch] shows a preset's own colours before the label.
 */
@Composable
fun OrbisChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    swatch: Brush? = null,
    name: String = "", // in the label: never in capitals
) {
    val c = OrbisTheme.colors
    val focused = rememberFocused()
    val resting = if (selected) c.pick else c.glass
    val words = if (selected) c.onPick else c.control
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { this.selected = selected }.heightIn(min = FocusTargetHeight).focusLook(focused, 1.05f, resting = resting)
            .outlined({ focused.value }, PillShape, if (selected) c.pickEdge else c.outlineSmall, if (selected) EdgeWidth * 2 else EdgeWidth),
        shape = ClickableSurfaceDefaults.shape(PillShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (focused.value) c.focus.takeOrElse { resting } else resting,
            contentColor = if (focused.value) c.onFocus.takeOrElse { words } else words,
            focusedContainerColor = c.focus.takeOrElse { resting },
            focusedContentColor = c.onFocus.takeOrElse { words },
            pressedContainerColor = c.focus.takeOrElse { resting },
            pressedContentColor = c.onFocus.takeOrElse { words },
        ),
        scale = ClickableSurfaceDefaults.scale(scale = NoScale, focusedScale = NoScale, pressedScale = NoScale),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None, pressedGlow = Glow.None),
    ) {
        Row(Modifier.heightIn(min = FocusTargetHeight).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Icon(OrbisIcons.Check, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            if (swatch != null) {
                Box(Modifier.size(16.dp).background(swatch, DotShape))
                Spacer(Modifier.width(8.dp))
            }
            Text(MaterialTheme.typography.labelLarge.run { addressed(naming(label, name)) }, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * A row of a list that opens a page (Settings): glass at rest, the white fill with black content while focused, like a
 * button. Its content reads LocalContentColor, so it turns black with the fill. [chosen]: the one whose choices are open.
 * Not [usable], it only looks so: it takes the focus, to be read.
 */
@Composable
fun OrbisRow(onClick: () -> Unit, modifier: Modifier = Modifier, chosen: Boolean = false, usable: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    val c = OrbisTheme.colors
    val focused = rememberFocused()
    val resting = if (chosen) c.chosen else c.glass
    val shape = MaterialTheme.shapes.medium
    Surface(
        onClick = onClick,
        modifier = modifier.focusLook(focused, 1.05f, resting = resting).outlined({ focused.value }, shape, if (usable) c.edge else c.divider),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (focused.value) c.focus.takeOrElse { resting } else resting,
            contentColor = if (focused.value) c.onFocus.takeOrElse { c.text } else c.text,
            focusedContainerColor = c.focus.takeOrElse { resting },
            focusedContentColor = c.onFocus.takeOrElse { c.text },
            pressedContainerColor = c.focus.takeOrElse { resting },
            pressedContentColor = c.onFocus.takeOrElse { c.text },
        ),
        scale = ClickableSurfaceDefaults.scale(scale = NoScale, focusedScale = NoScale, pressedScale = NoScale),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None, pressedGlow = Glow.None),
        content = content,
    )
}

/** At the start of the [chosen][OrbisRow] row of a list. */
@Composable
internal fun BoxScope.ChosenBar() = Box(Modifier.align(Alignment.CenterStart).padding(start = 6.dp).size(3.dp, 20.dp).background(OrbisTheme.colors.accent, PillShape))

/** In a row 12 dp apart, after its [primary][OrbisButton] button: room for its 5% growth to the right, and a theme's ring outside that. */
@Composable
internal fun PrimaryRoom() = Spacer(Modifier.width(0.dp))

/** Between a control and the ring outside it. */
internal val FocusRingGap = 2.dp

/** Between the chips and the small buttons of a line: more in a theme, whose ring is outside them. Between two lines they grow less, and [Spacing.Small] does. */
internal val ChipGap @Composable @ReadOnlyComposable get() = if (OrbisTheme.colors.own) Spacing.Small else Spacing.Medium

/** A tile's focus: a 3 dp ring, white or the theme's, 2 dp outside its 12 dp-cornered edge, while [focused]. */
@Composable
internal fun Modifier.tileFocusRing(focused: MutableState<Boolean>): Modifier {
    val color = OrbisTheme.colors.ring
    val corner = corner(12.dp)
    return drawWithContent {
        drawContent()
        if (!focused.value) return@drawWithContent
        val width = FocusBorderWidth.toPx()
        val out = FocusRingGap.toPx() + width / 2 // the stroke is centred on its path
        drawRoundRect(
            color,
            topLeft = Offset(-out, -out),
            size = Size(size.width + 2 * out, size.height + 2 * out),
            cornerRadius = CornerRadius(if (corner == 0.dp) 0f else corner.toPx() + out),
            style = Stroke(width),
        )
    }
}

/**
 * A card or tile: an opaque panel at rest (its text may sit over a bright backdrop); focused, it grows 6% and gets the
 * white ring 2 dp outside it. Its own fill never turns white, and nothing else has an edge: the ring is the focus.
 */
@Composable
fun OrbisCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    color: Color = OrbisTheme.colors.panel,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = OrbisTheme.colors
    val focused = rememberFocused()
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.focusLook(focused, 1.06f, resting = color).edged(c, MaterialTheme.shapes.medium).tileFocusRing(focused),
        shape = ClickableSurfaceDefaults.shape(MaterialTheme.shapes.medium),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = color,
            contentColor = c.text,
            focusedContainerColor = color,
            focusedContentColor = c.text,
            pressedContainerColor = color,
            pressedContentColor = c.text,
        ),
        scale = ClickableSurfaceDefaults.scale(scale = NoScale, focusedScale = NoScale, pressedScale = NoScale),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None, pressedGlow = Glow.None),
        content = content,
    )
}
