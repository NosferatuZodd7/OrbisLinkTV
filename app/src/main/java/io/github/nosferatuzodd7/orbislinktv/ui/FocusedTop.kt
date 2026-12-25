// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.Focusability
import androidx.compose.ui.focus.FocusTargetModifierNode
import androidx.compose.ui.focus.getFocusedRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Where the focused control inside a [focusGroupReading] group is, asked on demand. */
internal class FocusedTop {
    internal var node: FocusTargetModifierNode? = null

    /** The top edge of the focused control inside the group, or null when nothing inside it has the focus. */
    fun read(): Float? = bounds()?.top

    /** All of its edges, from the group's own corner. */
    fun bounds(): Rect? = node?.takeIf { it.focusState.hasFocus }?.getFocusedRect()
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
 * bottom of its hero); null for the default, 35% of the window's height. [steps]: a page's own answer in place of both,
 * whether the bar steps aside while the focus is on the page. [covered]: a side sheet is over the screen, so
 * the bar is not drawn over it. [hidesBackdrop]: a picture of the screen's own covers the app's
 * background. All are reset when the screen leaves.
 */
@Stable
internal class TopBarState {
    var scrolled by mutableStateOf(false)
    var hideBelow by mutableStateOf<Float?>(null)
    var steps by mutableStateOf<Boolean?>(null)
    var covered by mutableStateOf(false)
    var hidesBackdrop by mutableStateOf(false)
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

/**
 * For a page's first focusable controls: focus coming into them scrolls the page back to its top. The title and text
 * above them take no focus, and PivotBringIntoView shows only 30% of the view above a control, so without this Up from
 * here would leave for the top bar with them still out of view. [rest] is where the page stops instead, when what is
 * above them can be too tall for them to fit under it.
 */
internal fun Modifier.showsPageTop(scroll: ScrollState, rest: () -> Int = { 0 }): Modifier = this then ShowsPageTopElement(scroll) { (scroll.value - rest()).toFloat() }

/**
 * [showsPageTop] for a lazy list, whose first item (a heading) sits above its first focusable one. Its offset is not
 * known, but it is less than a view's height above the control just focused; the scroll stops at the top.
 */
internal fun Modifier.showsPageTop(list: LazyListState): Modifier =
    this then ShowsPageTopElement(list) { list.layoutInfo.viewportSize.height.toFloat() }

private class ShowsPageTopElement(val page: ScrollableState, val above: () -> Float) : ModifierNodeElement<ShowsPageTopNode>() {
    override fun create() = ShowsPageTopNode(page, above)
    override fun update(node: ShowsPageTopNode) {
        node.page = page
        node.above = above
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "showsPageTop"
    }
    override fun equals(other: Any?) = other is ShowsPageTopElement && other.page === page
    override fun hashCode() = page.hashCode()
}

private class ShowsPageTopNode(var page: ScrollableState, var above: () -> Float) : Modifier.Node(), FocusEventModifierNode {
    private var hadFocus = false

    override fun onFocusEvent(focusState: FocusState) {
        hadFocus = focusState.hasFocus.also { if (it && !hadFocus) coroutineScope.launch { toTop() } }
    }

    private suspend fun toTop() {
        // The focused control's own bring-into-view starts with this and, the later one, cancels it: go again while the
        // focus is still here (a few times, never a tug of war). Moved on to another control, whose bring-into-view it
        // was, stay there.
        repeat(3) {
            try {
                page.animateScrollBy(-above())
                return
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                if (!hadFocus) return
            }
        }
    }
}
