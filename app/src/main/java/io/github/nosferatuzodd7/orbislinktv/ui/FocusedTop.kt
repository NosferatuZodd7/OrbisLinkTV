// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.Focusability
import androidx.compose.ui.focus.FocusTargetModifierNode
import androidx.compose.ui.focus.getFocusedRect
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo

/** Where the focused control inside a [focusGroupReading] group is, asked on demand. */
internal class FocusedTop {
    internal var node: FocusTargetModifierNode? = null

    /** The top edge of the focused control inside the group, or null when nothing inside it has the focus. */
    fun read(): Float? = node?.takeIf { it.focusState.hasFocus }?.getFocusedRect()?.top
}

/** A focus group, like Modifier.focusGroup(), that [reader] can ask where its focused control is. */
internal fun Modifier.focusGroupReading(reader: FocusedTop): Modifier = this then FocusedTopElement(reader)

private class FocusedTopElement(val reader: FocusedTop) : ModifierNodeElement<FocusedTopNode>() {
    override fun create() = FocusedTopNode(reader)
    override fun update(node: FocusedTopNode) {
        node.reader.node = null
        node.reader = reader
        reader.node = node.target
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "focusGroupReading"
    }
    override fun equals(other: Any?) = other is FocusedTopElement && other.reader === reader
    override fun hashCode() = reader.hashCode()
}

private class FocusedTopNode(var reader: FocusedTop) : DelegatingNode() {
    val target = delegate(FocusTargetModifierNode(Focusability.Never))

    override fun onAttach() {
        reader.node = target
    }

    override fun onDetach() {
        if (reader.node === target) reader.node = null
    }
}

/**
 * What a screen tells the top bar. [scrolled]: its page is scrolled (the bar steps aside, so nothing scrolls under
 * it). [hideBelow]: a line, in root pixels, below which a focused control sends the bar away (the billboard sets the
 * bottom of its hero); null for the default, 35% of the window's height. [covered]: a side sheet is over the screen, so
 * the bar is not drawn over it. All are reset when the screen leaves.
 */
@Stable
internal class TopBarState {
    var scrolled by mutableStateOf(false)
    var hideBelow by mutableStateOf<Float?>(null)
    var covered by mutableStateOf(false)
}

internal val LocalTopBar = staticCompositionLocalOf { TopBarState() }

/** The room a full-height screen leaves at its top for the top bar: in its scrolling content, so nothing is cut off. */
internal val LocalTopInset = compositionLocalOf { 0.dp }

/** Tells the top bar whether [scroll] has moved from its top. */
@Composable
internal fun ReportScroll(scroll: ScrollState) {
    val bar = LocalTopBar.current
    LaunchedEffect(scroll, bar) { snapshotFlow { scroll.value > 0 }.collect { bar.scrolled = it } }
    DisposableEffect(bar) { onDispose { bar.scrolled = false } }
}
