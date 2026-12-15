package io.github.nosferatuzodd7.orbislinktv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester

/**
 * The controls of a tab's screen that open a page below it. Back from that page composes the screen anew, with no
 * memory of its focus (a focusRestorer does not find the control again): the opener's index, kept with the screen's
 * saved state, puts the focus back on it once.
 */
class Openers internal constructor(count: Int, private val last: MutableIntState) {
    private val focus = List(count) { FocusRequester() }

    fun requester(index: Int): FocusRequester = focus[index]

    fun open(index: Int, action: () -> Unit): () -> Unit = {
        last.intValue = index
        action()
    }

    internal suspend fun restore(backFromPage: () -> Boolean) {
        val index = last.intValue.takeIf { it >= 0 } ?: return
        last.intValue = -1 // once: coming back to the tab later from the side menu leaves the focus on the menu
        withFrameNanos {} // the controls are placed a frame after the screen is composed
        if (!backFromPage()) return // the page was left another way (a tab): the focus stays where that put it
        // A focusRestorer round the screen (Consoles) turns a request from outside it into its own fallback; the
        // next request, made from inside, lands, or meets the next restorer in (the tile row's): one request per level.
        repeat(3) { focus[index].requestFocus() }
    }
}

/** Whether the screen is shown again by Back from a page above it, rather than reached from a tab; asked once it is placed. */
internal val LocalBackFromPage = staticCompositionLocalOf<() -> Boolean> { { true } }

@Composable
fun rememberOpeners(count: Int): Openers {
    val last = rememberSaveable { mutableIntStateOf(-1) }
    val openers = remember { Openers(count, last) }
    val backFromPage = LocalBackFromPage.current
    LaunchedEffect(Unit) { openers.restore(backFromPage) }
    return openers
}
