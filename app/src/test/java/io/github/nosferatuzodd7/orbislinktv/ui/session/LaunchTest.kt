// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.session

import android.animation.ValueAnimator
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.RemotePlaySession
import io.github.nosferatuzodd7.orbislinktv.inputDevicesFactory
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.LayoutChoice
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.EndReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.QuitReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.Resolution
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionError
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import io.github.nosferatuzodd7.orbislinktv.session.PadLayouts
import io.github.nosferatuzodd7.orbislinktv.session.StreamSettingsStore
import io.github.nosferatuzodd7.orbislinktv.sessionBackendFactory
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.focusedLabel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/** Play on the billboard: the progress in place, the expand into the stream, a failure or Back staying on the billboard. */
@OptIn(ExperimentalTestApi::class)
abstract class LaunchTestBase(animations: Boolean) {
    protected val backend = FakeBackend()

    init {
        RemotePlaySession.reset()
        remotePlayRepositoryFactory = { FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { registered += Ps5.id } }
        sessionBackendFactory = { backend }
        inputDevicesFactory = { OnePad() }
        PadLayouts.create(RuntimeEnvironment.getApplication()).setChoice(LayoutChoice.Android)
        StreamSettingsStore.create(RuntimeEnvironment.getApplication()).save(io.github.nosferatuzodd7.orbislinktv.remoteplay.session.StreamSettings())
        setAnimatorScale(if (animations) 1f else 0f) // before the activity, which reads it once
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @After fun tearDown() {
        RemotePlaySession.reset()
        setAnimatorScale(1f)
    }

    protected fun string(@StringRes id: Int, vararg args: Any): String = rule.activity.getString(id, *args)

    protected fun press(key: Key) {
        rule.onNode(isFocused()).performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    protected fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    protected fun coordinatorState() = RemotePlaySession.coordinator(rule.activity).state.value

    protected fun surfaceShown() = rule.onAllNodesWithTag(STREAM_SURFACE_TAG).fetchSemanticsNodes().isNotEmpty()

    protected fun waitForPlay() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
    }

    /** Play pressed, the session opened, Play showing "Connecting…". */
    protected fun play(): FakeSession {
        waitForPlay()
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { backend.sessions.isNotEmpty() }
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_connecting) }
        return backend.sessions.single()
    }

    /** The primary slot's left edge in the window, nudge included. */
    protected fun primaryLeft() = rule.onNode(isFocused()).fetchSemanticsNode().boundsInRoot.left

    /** Every message a session's ending can show on the billboard, none of which may be up. */
    protected fun noEndingShown() = (SessionError.entries.map { it.labelRes() } + EndReason.entries.mapNotNull { it.labelRes() })
        .none { rule.onAllNodesWithText(string(it)).fetchSemanticsNodes().isNotEmpty() }

    /** Frame by frame on the held main clock: how long until the stream's surface is composed. */
    protected fun msUntilTheStream(): Int {
        var ms = 0
        while (!surfaceShown() && ms < 3_000) {
            rule.mainClock.advanceTimeBy(16)
            ms += 16
        }
        return ms
    }

    /** Waits on the session's own thread, with the main clock held. */
    protected fun awaitState(test: (SessionState) -> Boolean) {
        val until = System.currentTimeMillis() + 5_000
        while (!test(coordinatorState())) {
            check(System.currentTimeMillis() < until) { "state stayed ${coordinatorState()}" }
            Thread.sleep(5)
        }
    }

    private fun setAnimatorScale(scale: Float) {
        ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, scale)
    }
}

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class LaunchTest : LaunchTestBase(animations = true) {
    @Test
    fun playShowsProgressInPlaceAndKeepsTheFocus() {
        waitForPlay()
        val width = rule.onNode(isFocused()).fetchSemanticsNode().size.width
        play()
        assertFalse(surfaceShown())
        assertEquals(width, rule.onNode(isFocused()).fetchSemanticsNode().size.width) // no width jump
        rule.onNode(isFocused()).assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(string(R.string.session_connecting, Ps5.name))))
        // Nothing leaves the button while connecting: not the row, not the tiles, not the top bar.
        for (key in listOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionDown, Key.DirectionUp, Key.Menu)) {
            press(key)
            rule.mainClock.advanceTimeBy(300)
            assertEquals("after $key", string(R.string.hero_connecting), rule.focusedLabel())
        }
        assertTrue(rule.onAllNodesWithText(string(R.string.sheet_close)).fetchSemanticsNodes().isEmpty()) // Menu opened no sheet
        press(Key.DirectionCenter) // a second OK starts nothing
        assertEquals(1, backend.sessions.size)
    }

    @Test
    fun inUseKeepsTheUserOnTheBillboardWithTheMessage() {
        val session = play()
        val left = primaryLeft()
        rule.mainClock.autoAdvance = false
        session.events.onQuit(QuitReason.SessionRequestInUse)
        awaitState { it is SessionState.Failed }
        assertEquals(SessionState.Failed(Ps5, SessionError.InUse), coordinatorState())
        // Frame by frame: the button shakes and settles, the stream never shows.
        val lefts = (0 until 25).map {
            rule.mainClock.advanceTimeBy(16)
            assertFalse(surfaceShown())
            primaryLeft()
        }
        assertTrue("the button nudges", lefts.any { it != left })
        assertEquals(left, lefts.last())
        rule.mainClock.autoAdvance = true
        val message = string(R.string.error_console_in_use)
        rule.waitUntil(5_000) { rule.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        assertFalse(surfaceShown())
        // Read out once by TalkBack while the focus stays on Play.
        assertTrue(
            rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite) and hasAnyDescendant(hasText(message)), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        // Play again: the message goes while connecting.
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { backend.sessions.size == 2 }
        rule.waitUntil(5_000) { rule.onAllNodesWithText(message).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun eachSessionErrorHasItsOwnMessage() {
        val ids = SessionError.entries.map { it.labelRes() }
        assertEquals(ids.size, ids.toSet().size)
        for (tag in listOf("en", "pt-PT")) {
            val config = Configuration(rule.activity.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
            val resources = rule.activity.createConfigurationContext(config).resources
            val texts = ids.map(resources::getString)
            assertEquals(tag, texts.size, texts.toSet().size)
            // The owner's wording: "Remote Play" throughout this flow, in pt-PT too.
            assertTrue(tag, texts.none { "Reprodução Remota" in it })
        }
    }

    // A connect that lands with the Back press is ignored: the user asked to stop, nothing opens.
    @Test
    fun backWhileConnectingCancelsTheSession() {
        val session = play()
        rule.runOnUiThread {
            session.events.onConnected()
            rule.activity.onBackPressedDispatcher.onBackPressed()
        }
        rule.waitUntil(5_000) { coordinatorState() == SessionState.Disconnected(Ps5, EndReason.UserStopped) }
        assertTrue(session.closed)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        rule.mainClock.advanceTimeBy(1_000)
        assertFalse(surfaceShown())
        assertTrue(noEndingShown())
    }

    @Test
    fun backOnThePasscodeCancelsOnTheBillboard() {
        val session = play()
        session.events.onLoginPinRequested(incorrect = false)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag(LOGIN_PIN_TAG).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(isFocused()).assert(hasText("1"))
        back()
        rule.waitUntil(5_000) { coordinatorState() == SessionState.Disconnected(Ps5, EndReason.UserStopped) }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag(LOGIN_PIN_TAG).fetchSemanticsNodes().isEmpty() }
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        assertTrue(noEndingShown())
    }

    // The tile grows for 400 ms before the stream opens under it.
    @Test
    fun connectingThenStreamingExpandsIntoTheStream() {
        val session = play()
        rule.mainClock.autoAdvance = false
        session.events.onConnected()
        awaitState { it is SessionState.Streaming }
        assertTrue(msUntilTheStream() in 400..1_000)
        rule.mainClock.advanceTimeBy(600)
        assertTrue(surfaceShown())
        rule.mainClock.autoAdvance = true
    }

    @Test
    fun moreSheetStreamSettingsChangeAndPersist() {
        waitForPlay()
        repeat(4) { if (rule.focusedLabel() != string(R.string.hero_more)) press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        assertEquals(string(R.string.session_settings), rule.focusedLabel())
        press(Key.DirectionCenter)
        assertEquals(string(R.string.setting_resolution, "720p"), rule.focusedLabel())
        press(Key.DirectionCenter)
        assertEquals(string(R.string.setting_resolution, "1080p"), rule.focusedLabel())
        press(Key.DirectionDown)
        assertEquals(string(R.string.setting_fps, 60), rule.focusedLabel())
        press(Key.DirectionCenter)
        assertEquals(string(R.string.setting_fps, 30), rule.focusedLabel())
        StreamSettingsStore.create(rule.activity).load().let {
            assertEquals(Resolution.P1080, it.resolution)
            assertEquals(30, it.fps)
        }
        // No HEVC decoder here: the note shows, and the codec stays H.264.
        repeat(2) { press(Key.DirectionDown) }
        assertEquals(string(R.string.setting_codec, "H.264"), rule.focusedLabel())
        press(Key.DirectionCenter)
        assertEquals(string(R.string.setting_codec, "H.264"), rule.focusedLabel())
        assertTrue(rule.onAllNodesWithText(string(R.string.setting_hevc_unavailable)).fetchSemanticsNodes().isNotEmpty())
        back()
        rule.waitForIdle()
        assertEquals(string(R.string.session_settings), rule.focusedLabel())
        back()
        rule.waitForIdle()
        assertEquals(string(R.string.hero_more), rule.focusedLabel())
        press(Key.DirectionCenter)
        press(Key.DirectionCenter)
        assertEquals(string(R.string.setting_resolution, "1080p"), rule.focusedLabel()) // kept
    }

    @Test
    fun controllersAreNotOnTheBillboard() {
        val pad = string(R.string.session_controller_ready, "Wireless Controller")
        fun none() = listOf(string(R.string.controllers_title), pad, string(R.string.session_no_controller)).none { rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
        waitForPlay()
        assertTrue(none())
        repeat(4) { if (rule.focusedLabel() != string(R.string.hero_more)) press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        assertTrue(none())
        press(Key.DirectionCenter)
        assertTrue(none())
        back()
        back()
        rule.waitForIdle()
        repeat(4) { if (rule.focusedLabel() != string(R.string.hero_play)) press(Key.DirectionLeft) }
        play()
        assertTrue(none())
    }
}

/** No gamepad on the TV: the registered hero says the remote does not play games, and a message takes its place. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NoControllerHintTest : LaunchTestBase(animations = true) {
    init {
        inputDevicesFactory = { NoPads }
    }

    @Test
    fun theHintShowsUntilAMessageTakesItsSlot() {
        val hint = string(R.string.session_no_controller)
        fun shown() = rule.onAllNodesWithText(hint).fetchSemanticsNodes().isNotEmpty()
        waitForPlay()
        assertTrue(shown())
        val session = play()
        assertTrue(shown()) // still true while connecting: the stream would open with no way to play
        session.events.onQuit(QuitReason.SessionRequestInUse)
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.error_console_in_use)).fetchSemanticsNodes().isNotEmpty() }
        assertFalse(shown())
    }
}

/** With Android's "Remove animations": no shake, no growth; the cuts land at once. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class LaunchReducedMotionTest : LaunchTestBase(animations = false) {
    @Test
    fun aFailureShowsTheMessageWithNoShake() {
        val session = play()
        val left = primaryLeft()
        rule.mainClock.autoAdvance = false
        session.events.onQuit(QuitReason.SessionRequestInUse)
        awaitState { it is SessionState.Failed }
        repeat(25) {
            rule.mainClock.advanceTimeBy(16)
            assertEquals(left, primaryLeft())
        }
        rule.mainClock.autoAdvance = true
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.error_console_in_use)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun streamingOpensTheStreamAtOnce() {
        val session = play()
        rule.mainClock.autoAdvance = false
        session.events.onConnected()
        awaitState { it is SessionState.Streaming }
        assertTrue(msUntilTheStream() <= 100)
        rule.mainClock.autoAdvance = true
    }
}
