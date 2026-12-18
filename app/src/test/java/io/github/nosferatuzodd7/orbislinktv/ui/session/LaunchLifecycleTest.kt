// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.session

import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.lifecycle.Lifecycle
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.EndReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.QuitReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.focusedLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A launch interrupted at each step (Back, a failure, Home, a recreation), and what the billboard keeps afterwards. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class LaunchLifecycleTest : LaunchTestBase(animations = true) {
    private fun shown(@StringRes id: Int) = rule.onAllNodesWithText(string(id)).fetchSemanticsNodes().isNotEmpty()

    /** Whether the stream composed in the next [frames] frames of the held clock. */
    private fun streamWithin(frames: Int): Boolean {
        var seen = false
        repeat(frames) {
            rule.mainClock.advanceTimeBy(16)
            if (surfaceShown()) seen = true
        }
        return seen
    }

    /** Connected, then 200 ms into the tile's growth, with the main clock held. */
    private fun expanding(): FakeSession {
        val session = play()
        rule.mainClock.autoAdvance = false
        session.events.onConnected()
        awaitState { it is SessionState.Streaming }
        rule.mainClock.advanceTimeBy(200)
        assertFalse(surfaceShown())
        return session
    }

    @Test
    fun backDuringTheExpandCancels() {
        expanding()
        back()
        awaitState { it.isOver }
        val seen = streamWithin(100)
        rule.mainClock.autoAdvance = true
        assertFalse("the stream opened after Back during the expand", seen)
        assertEquals(SessionState.Disconnected(Ps5, EndReason.UserStopped), coordinatorState())
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        assertTrue(noEndingShown())
    }

    @Test
    fun aFailureDuringTheExpandStaysOnTheBillboard() {
        val session = expanding()
        session.events.onQuit(QuitReason.SessionRequestInUse)
        awaitState { it.isOver }
        val seen = streamWithin(100)
        rule.mainClock.autoAdvance = true
        assertFalse(seen)
        rule.waitUntil(5_000) { shown(R.string.error_console_in_use) }
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
    }

    // The stream already open under the cover: the billboard comes back with the message, never "Connecting…" again.
    @Test
    fun aFailureDuringTheRevealComesBackToPlay() {
        val session = play()
        rule.mainClock.autoAdvance = false
        session.events.onConnected()
        awaitState { it is SessionState.Streaming }
        msUntilTheStream()
        assertTrue(coverShown())
        session.events.onQuit(QuitReason.SessionRequestInUse)
        awaitState { it.isOver }
        val labels = (0 until 40).mapNotNull {
            rule.mainClock.advanceTimeBy(16)
            rule.focusedLabel()
        }
        rule.mainClock.autoAdvance = true
        assertFalse(labels.toString(), string(R.string.hero_connecting) in labels)
        rule.waitUntil(5_000) { shown(R.string.error_console_in_use) }
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
    }

    // A key on the stream while the cover still hides it (Back opens the menu there): the cover goes at once.
    @Test
    fun aKeyDuringTheRevealDropsTheCover() {
        val session = play()
        rule.mainClock.autoAdvance = false
        session.events.onConnected()
        awaitState { it is SessionState.Streaming }
        msUntilTheStream()
        assertTrue(coverShown())
        press(Key.Back)
        rule.mainClock.advanceTimeBy(400) // the next 50 ms check, then 250 ms of fade
        assertFalse(coverShown())
        rule.mainClock.autoAdvance = true
    }

    @Test
    fun homeWhileConnectingEndsTheSessionAndSaysWhy() {
        play()
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        awaitState { it.isOver }
        assertEquals(SessionState.Disconnected(Ps5, EndReason.AppBackgrounded), coordinatorState())
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        rule.waitUntil(5_000) { shown(R.string.session_ended_background) }
        assertFalse(surfaceShown())
        assertTrue(backend.sessions.single().closed)
    }

    @Test
    fun homeDuringTheExpandEndsTheSession() {
        expanding()
        rule.mainClock.autoAdvance = true
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        awaitState { it.isOver }
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        rule.waitUntil(5_000) { shown(R.string.session_ended_background) }
        assertTrue(backend.sessions.single().closed)
    }

    @Test
    fun recreatedWhileConnectingEndsTheSessionAndPlayWorksAgain() {
        play()
        rule.activityRule.scenario.recreate()
        awaitState { it.isOver }
        assertEquals(SessionState.Disconnected(Ps5, EndReason.AppBackgrounded), coordinatorState())
        assertTrue(backend.sessions.single().closed)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        rule.waitUntil(5_000) { shown(R.string.session_ended_background) }
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { backend.sessions.size == 2 }
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_connecting) }
    }

    @Test
    fun recreatedDuringTheExpand() {
        expanding()
        rule.mainClock.autoAdvance = true
        rule.activityRule.scenario.recreate()
        awaitState { it.isOver }
        assertTrue(backend.sessions.single().closed)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
    }

    // Forget asked, then cancelled; Stream settings opened next: Back returns to Stream settings, not to Forget.
    @Test
    fun backFromStreamSettingsAfterAForgetCancelReturnsToStreamSettings() {
        waitForPlay()
        toMore()
        press(Key.DirectionCenter)
        assertTrue(onStreamSettings())
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        assertEquals(string(R.string.console_forget), rule.focusedLabel())
        press(Key.DirectionCenter) // Forget asks
        back() // and is cancelled
        rule.waitForIdle()
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        assertTrue(onStreamSettings())
        press(Key.DirectionCenter)
        assertEquals(row(R.string.setting_resolution, "720p"), rule.focusedLabel())
        back()
        rule.waitForIdle()
        assertTrue(rule.focusedLabel().toString(), onStreamSettings())
    }

    // Spec 1.5: the message "must not reappear hours later when the user returns from the Settings tab".
    @Test
    fun theEndingMessageGoesWithATabRoundTrip() {
        val session = play()
        session.events.onQuit(QuitReason.SessionRequestInUse)
        rule.waitUntil(5_000) { shown(R.string.error_console_in_use) }
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        repeat(3) { if (rule.focusedLabel() != string(R.string.nav_consoles)) press(Key.DirectionUp) }
        press(Key.DirectionRight)
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        assertFalse(shown(R.string.error_console_in_use))
        press(Key.DirectionLeft)
        rule.mainClock.advanceTimeBy(600)
        rule.waitUntil(5_000) { shown(R.string.hero_play) }
        assertFalse(shown(R.string.error_console_in_use))
    }

    // And with Home: back on the billboard, the old ending is gone.
    @Test
    fun theEndingMessageGoesWithHome() {
        val session = play()
        session.events.onQuit(QuitReason.SessionRequestInUse)
        rule.waitUntil(5_000) { shown(R.string.error_console_in_use) }
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitUntil(5_000) { shown(R.string.hero_play) }
        rule.waitUntil(5_000) { !shown(R.string.error_console_in_use) }
    }
}

/** With animations off, a connect that lands with the Back press opens nothing. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class LaunchLifecycleReducedMotionTest : LaunchTestBase(animations = false) {
    @Test
    fun backWithALateConnectOpensNothing() {
        val session = play()
        var seen = false
        rule.runOnUiThread {
            rule.activity.onBackPressedDispatcher.onBackPressed()
            session.events.onConnected()
        }
        repeat(200) {
            if (surfaceShown()) seen = true
            Thread.sleep(2)
        }
        rule.waitUntil(5_000) { coordinatorState().isOver }
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        assertFalse("the stream opened after Back", seen)
    }

    @Test
    fun backAtTheCutOpensNothing() {
        val session = play()
        rule.mainClock.autoAdvance = false
        session.events.onConnected()
        awaitState { it is SessionState.Streaming }
        // Back in the same main-thread turn that would see Streaming: no frame in between.
        back()
        awaitState { it.isOver }
        var seen = false
        repeat(60) {
            rule.mainClock.advanceTimeBy(16)
            if (surfaceShown()) seen = true
        }
        rule.mainClock.autoAdvance = true
        assertFalse("the stream opened after Back", seen)
    }
}
