package io.github.nosferatuzodd7.orbislinktv.ui.theme

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.ProvideTextStyle
import androidx.tv.material3.Surface
import androidx.tv.material3.Text

/** The height of a focus target: 48 dp, which stays above 40 dp on screen at the smallest interface size. */
val FocusTargetHeight = 48.dp

/** A [compact][OrbisButton] button's height: 40 dp on screen at every interface size, never less. */
val CompactTargetHeight: Dp @Composable @ReadOnlyComposable get() = maxOf(40.dp, 40.dp / OrbisTheme.uiSize.factor)

/** The soft light round a focused control, in the accent. */
@Composable
@ReadOnlyComposable
internal fun focusGlow() = Glow(elevationColor = OrbisTheme.colors.accent.copy(alpha = 0.35f), elevation = 10.dp)

/**
 * The app's button: a dark plate with 12 dp corners that grows a little and gets the accent ring when focused. [primary]
 * is the one accent-filled button a screen may have, for its main action; focused, its ring is white so it still shows.
 * [compact] is shorter, with smaller text and less padding, for dense panels (the stream menu, keypads, dialogs).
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
    val ring = Border(BorderStroke(FocusBorderWidth, if (primary) c.text else c.accent), shape = shape)
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        scale = ButtonDefaults.scale(focusedScale = 1.03f, pressedScale = 0.98f),
        glow = ButtonDefaults.glow(focusedGlow = focusGlow()),
        shape = ButtonDefaults.shape(shape),
        colors = ButtonDefaults.colors(
            containerColor = if (primary) c.accent else c.panelAlt,
            contentColor = if (primary) c.textOnAccent else c.text,
            focusedContainerColor = if (primary) c.accent else c.panelAlt,
            focusedContentColor = if (primary) c.textOnAccent else c.text,
            pressedContainerColor = if (primary) c.accent else c.panelAlt,
            pressedContentColor = if (primary) c.textOnAccent else c.text,
            disabledContainerColor = c.panel,
            disabledContentColor = c.textMuted.copy(alpha = 0.6f),
        ),
        border = ButtonDefaults.border(
            border = Border(BorderStroke(1.dp, if (primary) Color.Transparent else c.line), shape = shape),
            focusedBorder = ring,
            pressedBorder = ring,
        ),
        contentPadding = PaddingValues(horizontal = if (compact) 12.dp else 16.dp),
    ) {
        // The height goes on the content: on the button itself the label would sit at its top.
        val row = @Composable {
            Row(Modifier.heightIn(min = if (compact) CompactTargetHeight else FocusTargetHeight), verticalAlignment = Alignment.CenterVertically, content = content)
        }
        ProvideTextStyle(if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge, row)
    }
}

/**
 * A pill for one of a few choices (interface size, accent, backdrop): the chosen one is tinted with the accent and edged
 * in it, the focused one gets the 2 dp ring, so both read at once. [swatch] shows a preset's own gradient before the label.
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
    val chosen = c.accent.copy(alpha = 0.24f).compositeOver(c.panel)
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = FocusTargetHeight),
        shape = ClickableSurfaceDefaults.shape(PillShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) chosen else c.panel,
            contentColor = c.text,
            focusedContainerColor = if (selected) chosen else c.panelAlt,
            focusedContentColor = c.text,
            pressedContainerColor = if (selected) chosen else c.panelAlt,
            pressedContentColor = c.text,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, if (selected) c.accent.copy(alpha = 0.7f) else c.line)),
            focusedBorder = Border(BorderStroke(FocusBorderWidth, c.accent)),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = focusGlow()),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
    ) {
        Row(Modifier.heightIn(min = FocusTargetHeight).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (swatch != null) {
                Box(Modifier.size(14.dp).background(swatch, CircleShape))
                Spacer(Modifier.width(8.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * A card or list row: a flat panel with a hairline edge and 14 dp corners; focused, it grows 4%, gets the 2 dp accent
 * ring and a soft accent glow. [highlight] keeps a fainter accent-gradient edge and glow on it when not focused, for a
 * card in a state worth seeing at a glance (a payload that starts at boot).
 */
@Composable
fun OrbisCard(onClick: () -> Unit, modifier: Modifier = Modifier, highlight: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val c = OrbisTheme.colors
    val edge = if (highlight) BorderStroke(1.5.dp, Brush.linearGradient(listOf(c.accent, c.accent2))) else BorderStroke(1.dp, c.line)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(MaterialTheme.shapes.medium),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = c.panel,
            contentColor = c.text,
            focusedContainerColor = c.panelAlt,
            focusedContentColor = c.text,
            pressedContainerColor = c.panelAlt,
            pressedContentColor = c.text,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(edge),
            focusedBorder = Border(BorderStroke(FocusBorderWidth, c.accent)),
        ),
        glow = ClickableSurfaceDefaults.glow(
            glow = if (highlight) Glow(c.accent.copy(alpha = 0.2f), 8.dp) else Glow.None,
            focusedGlow = focusGlow(),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        content = content,
    )
}
