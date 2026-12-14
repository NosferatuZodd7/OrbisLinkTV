package io.github.nosferatuzodd7.orbislinktv.ui.theme

import androidx.compose.runtime.getValue
import android.animation.ValueAnimator
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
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

private val FocusEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * Grows the control to [scale] while [interactions] has the focus, in 120 ms; only through the graphics layer, so
 * nothing is laid out again. With the system's animations off there is no scale at all: the white fill alone shows the
 * focus. tv-material's own scale and glow stay off (a glow is a blur redrawn on every video frame).
 */
@Composable
internal fun Modifier.focusScale(interactions: MutableInteractionSource, scale: Float): Modifier {
    val focused by interactions.collectIsFocusedAsState()
    val animationsOn = remember { ValueAnimator.areAnimatorsEnabled() }
    val target = if (focused && animationsOn) scale else 1f
    val current by animateFloatAsState(target, tween(120, easing = FocusEasing), label = "focus scale")
    return graphicsLayer { scaleX = current; scaleY = current }
}

private val NoScale = 1f

/**
 * The app's button: glass at rest, and the screen's one white fill, with black content, while it has the focus (no
 * ring, no glow). [primary] is a screen's main action, where its focus lands: a touch more glass at rest. [compact] is
 * shorter, with smaller text and less padding, for dense panels (the stream menu, keypads, dialogs).
 */
@Composable
fun OrbisButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    compact: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val c = OrbisTheme.colors
    val shape = MaterialTheme.shapes.small
    val interactions = remember { MutableInteractionSource() }
    val rest = if (primary) Color.White.copy(alpha = 0.24f) else c.glass
    Button(
        onClick = onClick,
        modifier = modifier.focusScale(interactions, 1.05f),
        enabled = enabled,
        scale = ButtonDefaults.scale(scale = NoScale, focusedScale = NoScale, pressedScale = NoScale, disabledScale = NoScale, focusedDisabledScale = NoScale),
        glow = ButtonDefaults.glow(glow = Glow.None, focusedGlow = Glow.None, pressedGlow = Glow.None),
        shape = ButtonDefaults.shape(shape),
        colors = ButtonDefaults.colors(
            containerColor = rest,
            contentColor = c.text,
            focusedContainerColor = c.focus,
            focusedContentColor = c.onFocus,
            pressedContainerColor = c.focus,
            pressedContentColor = c.onFocus,
            disabledContainerColor = Color.White.copy(alpha = 0.10f),
            disabledContentColor = c.textMuted,
        ),
        border = ButtonDefaults.border(border = Border.None, focusedBorder = Border.None, pressedBorder = Border.None),
        contentPadding = PaddingValues(horizontal = if (compact) 14.dp else 20.dp),
        interactionSource = interactions,
    ) {
        // The height goes on the content: on the button itself the label would sit at its top.
        val row = @Composable {
            Row(Modifier.heightIn(min = if (compact) CompactTargetHeight else FocusTargetHeight), verticalAlignment = Alignment.CenterVertically, content = content)
        }
        ProvideTextStyle(if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge, row)
    }
}

/**
 * A pill for one of a few choices (interface size, accent, backdrop): glass at rest, white with black content while
 * focused; the chosen one carries a check mark, not a tint. [swatch] shows a preset's own colours before the label.
 */
@Composable
fun OrbisChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    swatch: Brush? = null,
) {
    val c = OrbisTheme.colors
    val interactions = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = FocusTargetHeight).focusScale(interactions, 1.05f),
        shape = ClickableSurfaceDefaults.shape(PillShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = c.glass,
            contentColor = c.text,
            focusedContainerColor = c.focus,
            focusedContentColor = c.onFocus,
            pressedContainerColor = c.focus,
            pressedContentColor = c.onFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(scale = NoScale, focusedScale = NoScale, pressedScale = NoScale),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None, pressedGlow = Glow.None),
        interactionSource = interactions,
    ) {
        Row(Modifier.heightIn(min = FocusTargetHeight).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Icon(OrbisIcons.Check, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            if (swatch != null) {
                Box(Modifier.size(16.dp).background(swatch, CircleShape))
                Spacer(Modifier.width(8.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * A row of a list that opens a page (Settings): glass at rest, the white fill with black content while focused, like a
 * button. Its content reads LocalContentColor, so it turns black with the fill.
 */
@Composable
fun OrbisRow(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = OrbisTheme.colors
    val interactions = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        modifier = modifier.focusScale(interactions, 1.05f),
        shape = ClickableSurfaceDefaults.shape(MaterialTheme.shapes.medium),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = c.glass,
            contentColor = c.text,
            focusedContainerColor = c.focus,
            focusedContentColor = c.onFocus,
            pressedContainerColor = c.focus,
            pressedContentColor = c.onFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(scale = NoScale, focusedScale = NoScale, pressedScale = NoScale),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None, pressedGlow = Glow.None),
        interactionSource = interactions,
        content = content,
    )
}

/** A tile's focus: a 3 dp white ring 2 dp outside its 12 dp-cornered edge, while [interactions] has the focus. */
@Composable
internal fun Modifier.tileFocusRing(interactions: MutableInteractionSource): Modifier {
    val focused by interactions.collectIsFocusedAsState()
    val color = OrbisTheme.colors.focus
    return drawWithContent {
        drawContent()
        if (!focused) return@drawWithContent
        val width = FocusBorderWidth.toPx()
        val out = 2.dp.toPx() + width / 2 // the stroke is centred on its path
        drawRoundRect(
            color,
            topLeft = Offset(-out, -out),
            size = Size(size.width + 2 * out, size.height + 2 * out),
            cornerRadius = CornerRadius(12.dp.toPx() + out),
            style = Stroke(width),
        )
    }
}

/**
 * A card or tile: an opaque panel at rest (its text may sit over a bright backdrop); focused, it grows 6% and gets the
 * white ring 2 dp outside it. Its own fill never turns white: the ring is the focus. [highlight] gives it a 2 dp edge
 * in the accent gradient, for a card in a state worth seeing at a glance (a payload that starts at boot).
 */
@Composable
fun OrbisCard(onClick: () -> Unit, modifier: Modifier = Modifier, highlight: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val c = OrbisTheme.colors
    val interactions = remember { MutableInteractionSource() }
    val edge = if (highlight) Border(BorderStroke(2.dp, Brush.linearGradient(listOf(c.accent, c.accent2)))) else Border.None
    Surface(
        onClick = onClick,
        modifier = modifier.focusScale(interactions, 1.06f).tileFocusRing(interactions),
        shape = ClickableSurfaceDefaults.shape(MaterialTheme.shapes.medium),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = c.panel,
            contentColor = c.text,
            focusedContainerColor = c.panel,
            focusedContentColor = c.text,
            pressedContainerColor = c.panel,
            pressedContentColor = c.text,
        ),
        border = ClickableSurfaceDefaults.border(border = edge, focusedBorder = edge, pressedBorder = edge),
        scale = ClickableSurfaceDefaults.scale(scale = NoScale, focusedScale = NoScale, pressedScale = NoScale),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None, pressedGlow = Glow.None),
        interactionSource = interactions,
        content = content,
    )
}
