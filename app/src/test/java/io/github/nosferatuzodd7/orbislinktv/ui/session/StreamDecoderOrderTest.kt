// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.session

import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.ExperimentalTestApi
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.QuitReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One hardware decoder on many boxes: Orbit's player is released when its view leaves the window, and the stream's
 * decoder starts when its surface is created, which needs its view in the window. Never both in one frame: Orbit's
 * view is gone before the stream's comes, and back only once the session (and its decoder) is closed.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StreamDecoderOrderTest : LaunchTestBase(animations = true) {
    private fun surfaces(view: View = rule.activity.window.decorView): List<SurfaceView> = when (view) {
        is SurfaceView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { surfaces(view.getChildAt(it)) }
        else -> emptyList()
    }

    /** Orbit's video view (its own SurfaceView subclass) and the stream's plain SurfaceView, attached now. */
    private fun attached(): Pair<Boolean, Boolean> {
        var orbit = false
        var stream = false
        rule.runOnUiThread {
            val all = surfaces().filter { it.isAttachedToWindow }
            orbit = all.any { it.javaClass != SurfaceView::class.java }
            stream = all.any { it.javaClass == SurfaceView::class.java }
        }
        return orbit to stream
    }

    @Test
    fun orbitsVideoIsGoneBeforeTheStreamSurfaceAndBackAfter() {
        val session = play()
        assertTrue("Orbit plays while connecting", attached().first)
        rule.mainClock.autoAdvance = false
        session.events.onConnected()
        awaitState { it is SessionState.Streaming }
        var ms = 0
        while (ms < 3_000) { // the tile's growth, then the stream
            val (orbit, stream) = attached()
            assertFalse("both at $ms ms", orbit && stream)
            if (stream) break
            rule.mainClock.advanceTimeBy(16)
            ms += 16
        }
        assertTrue(attached().second)
        rule.mainClock.autoAdvance = true
        session.events.onQuit(QuitReason.Stopped)
        awaitState { it.isOver }
        assertTrue(session.closed) // the stream's decoder is gone first
        rule.waitUntil(5_000) { attached() == (true to false) }
    }
}
