package io.github.nosferatuzodd7.orbislinktv.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.ProvideTextStyle

/** The height of every focus target: 56 dp, which stays above 48 dp on screen at the smallest interface size. */
val FocusTargetHeight = 56.dp

/** A [compact] button's height: 48 dp, still above 40 dp on screen at the smallest interface size. */
val CompactTargetHeight = 48.dp

private val Pill = RoundedCornerShape(percent = 50)

/**
 * The app's button: a glass pill that grows a little and gets a champagne edge when focused. [primary] is the one solid
 * button a screen may have, for its main action. [compact] is shorter, with smaller text and less padding at the sides, for dense panels
 * (the stream menu, keypads); screens otherwise keep the full size.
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
    val container = if (primary) c.primaryFill else c.panel.copy(alpha = 0.72f)
    val onContainer = if (primary) c.primaryText else c.text
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        scale = ButtonDefaults.scale(focusedScale = 1.06f, pressedScale = 0.97f),
        glow = ButtonDefaults.glow(focusedGlow = Glow(elevationColor = c.brass.copy(alpha = 0.25f), elevation = 8.dp)),
        shape = ButtonDefaults.shape(Pill),
        colors = ButtonDefaults.colors(
            containerColor = container,
            contentColor = onContainer,
            focusedContainerColor = if (primary) c.primaryFill else c.panelAlt,
            focusedContentColor = if (primary) c.primaryText else c.ink,
            pressedContainerColor = if (primary) c.primaryFill else c.panelAlt,
            pressedContentColor = if (primary) c.primaryText else c.ink,
            disabledContainerColor = c.panel.copy(alpha = 0.35f),
            disabledContentColor = c.textMuted.copy(alpha = 0.6f),
        ),
        border = ButtonDefaults.border(
            border = Border(BorderStroke(1.dp, if (primary) Color.Transparent else Color.White.copy(alpha = 0.14f)), shape = Pill),
            focusedBorder = Border(BorderStroke(FocusBorderWidth, c.brass), shape = Pill),
            pressedBorder = Border(BorderStroke(FocusBorderWidth, c.brass), shape = Pill),
        ),
        contentPadding = PaddingValues(horizontal = if (compact) 12.dp else 22.dp),
    ) {
        // The height goes on the content: on the button itself the label would sit at its top.
        val row = @Composable {
            Row(Modifier.heightIn(min = if (compact) CompactTargetHeight else FocusTargetHeight), verticalAlignment = Alignment.CenterVertically, content = content)
        }
        if (compact) ProvideTextStyle(MaterialTheme.typography.labelMedium, row) else row()
    }
}
