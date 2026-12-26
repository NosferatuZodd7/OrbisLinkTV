// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.session

import android.animation.ValueAnimator
import android.content.res.Configuration
import android.view.InputDevice
import android.view.KeyEvent
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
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
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.VideoCodec
import io.github.nosferatuzodd7.orbislinktv.session.PadLayouts
import io.github.nosferatuzodd7.orbislinktv.session.StreamSettingsStore
import io.github.nosferatuzodd7.orbislinktv.sessionBackendFactory
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.LAUNCH_COVER_TAG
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

    protected fun coverShown() = rule.onAllNodesWithTag(LAUNCH_COVER_TAG).fetchSemanticsNodes().isNotEmpty()

    /** A setting's row as [focusedLabel] reads it: its name, then its value. */
    protected fun row(@StringRes label: Int, value: String) = "${string(label)}, $value"

    /** Whether the focus is on the sheet's Stream settings row (its title, over the values in use). */
    protected fun onStreamSettings() = rule.focusedLabel()?.startsWith(string(R.string.session_settings) + ", ") == true

    /** From Play, Right to ⋯ More. */
    protected fun toMore() {
        repeat(4) { if (rule.focusedLabel() != string(R.string.hero_more)) press(Key.DirectionRight) }
        assertEquals(string(R.string.hero_more), rule.focusedLabel())
    }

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
        // TalkBack: a busy indicator that says what it is doing, on the button that keeps the focus.
        rule.onNode(isFocused()).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, string(R.string.session_connecting, Ps5.name)))
        rule.onNode(isFocused()).assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate))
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

    // L1/R1 (and a remote's page keys) while connecting: no other tab behind the billboard, nothing to the console.
    @Test
    fun shouldersAndPageKeysWhileConnectingChangeNothing() {
        val session = play()
        for (code in listOf(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_PAGE_UP)) {
            val source = if (code == KeyEvent.KEYCODE_PAGE_DOWN || code == KeyEvent.KEYCODE_PAGE_UP) InputDevice.SOURCE_KEYBOARD else GAMEPAD
            rule.runOnUiThread {
                for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                    rule.activity.dispatchKeyEvent(KeyEvent(0, 0, action, code, 0, 0, PAD_ID, 0, 0, source))
                }
            }
            rule.mainClock.advanceTimeBy(500)
            assertEquals("after $code", string(R.string.hero_connecting), rule.focusedLabel())
            assertTrue("after $code", rule.onAllNodesWithText(string(R.string.settings_controllers)).fetchSemanticsNodes().isEmpty())
        }
        assertTrue(coordinatorState() is SessionState.Connecting)
        assertTrue(session.input.none { it.buttons != 0 })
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
        val lefts = (0 until 35).map { // the shake starts 120 ms in and lasts 280 ms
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
            assertTrue(tag, (if (tag == "en") "screen" else "ecrã") in resources.getString(R.string.session_error_timeout)) // what it waits for is there
            // It throws away a good registration, and needs a new PIN: only where nothing else helps.
            val register = SessionError.entries.filter { "regist" in resources.getString(it.labelRes()) }
            assertEquals(tag, listOf(SessionError.NotRegistered, SessionError.CredentialsUnavailable, SessionError.RegistrationUnknown), register)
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

    // The tile grows for 500 ms before the stream opens under it; the cover then waits for the first frame.
    @Test
    fun connectingThenStreamingExpandsIntoTheStream() {
        val session = play()
        rule.mainClock.autoAdvance = false
        session.events.onConnected()
        awaitState { it is SessionState.Streaming }
        assertTrue(msUntilTheStream() in 500..1_000)
        rule.mainClock.advanceTimeBy(600)
        assertTrue(surfaceShown())
        assertTrue(coverShown()) // no frame yet
        session.frames = 1
        rule.mainClock.advanceTimeBy(400) // the next frame's check, then 250 ms of fade
        assertFalse(coverShown())
        rule.mainClock.autoAdvance = true
        // The launch is over: Back ends the stream rather than cancelling anything.
        assertTrue(surfaceShown())
    }

    // The cover looks for the first picture every frame: it starts going a frame after it, not a timer's tick later.
    @Test
    fun theCoverGoesAFrameAfterTheFirstPicture() {
        val session = play()
        rule.mainClock.autoAdvance = false
        session.events.onConnected()
        awaitState { it is SessionState.Streaming }
        msUntilTheStream()
        // The picture comes right after a look: the latest it can be seen.
        val reads = session.mainThreadReads
        var waited = 0
        while (session.mainThreadReads == reads && waited < 200) {
            rule.mainClock.advanceTimeBy(16)
            waited += 16
        }
        session.frames = 1
        var ms = 0
        while (coverShown() && ms < 1_000) {
            rule.mainClock.advanceTimeBy(16)
            ms += 16
        }
        // 250 ms of fade and a few frames around it; a 50 ms timer between looks took a frame more (320 ms).
        assertTrue("$ms ms", ms <= 250 + 4 * 16)
        rule.mainClock.autoAdvance = true
    }

    // With no frame the cover holds for 2 s at most, then the stream shows anyway.
    @Test
    fun withNoFrameTheCoverGoesAfterTwoSeconds() {
        val session = play()
        rule.mainClock.autoAdvance = false
        session.events.onConnected()
        awaitState { it is SessionState.Streaming }
        msUntilTheStream()
        rule.mainClock.advanceTimeBy(1_500)
        assertTrue(coverShown())
        rule.mainClock.advanceTimeBy(1_000)
        assertFalse(coverShown())
        rule.mainClock.autoAdvance = true
    }

    @Test
    fun moreSheetStreamSettingsChangeAndPersist() {
        waitForPlay()
        toMore()
        press(Key.DirectionCenter)
        assertEquals(row(R.string.session_settings, "720p · 60 fps · Auto · H.264"), rule.focusedLabel())
        press(Key.DirectionCenter)
        assertEquals(row(R.string.setting_resolution, "720p"), rule.focusedLabel())
        // OK and Right step up, Left down, round at either end.
        press(Key.DirectionCenter)
        assertEquals(row(R.string.setting_resolution, "1080p"), rule.focusedLabel())
        press(Key.DirectionRight)
        assertEquals(row(R.string.setting_resolution, "360p"), rule.focusedLabel())
        press(Key.DirectionLeft)
        assertEquals(row(R.string.setting_resolution, "1080p"), rule.focusedLabel())
        press(Key.DirectionDown)
        assertEquals(row(R.string.setting_fps, "60 fps"), rule.focusedLabel())
        press(Key.DirectionCenter)
        assertEquals(row(R.string.setting_fps, "30 fps"), rule.focusedLabel())
        press(Key.DirectionDown)
        assertEquals(row(R.string.setting_bitrate, string(R.string.setting_bitrate_auto, 15)), rule.focusedLabel()) // 1080p's own
        press(Key.DirectionLeft)
        assertEquals(row(R.string.setting_bitrate, "30 Mbit/s"), rule.focusedLabel())
        StreamSettingsStore.create(rule.activity).load().let {
            assertEquals(Resolution.P1080, it.resolution)
            assertEquals(30, it.fps)
            assertEquals(30_000, it.bitrateKbps)
        }
        // No HEVC decoder here: the codec stays H.264, and the row says why.
        press(Key.DirectionDown)
        assertEquals(row(R.string.setting_codec, "H.264"), rule.focusedLabel())
        press(Key.DirectionCenter)
        assertEquals(row(R.string.setting_codec, "H.264"), rule.focusedLabel())
        assertTrue(rule.onAllNodesWithText(string(R.string.setting_codec_no_decoder)).fetchSemanticsNodes().isNotEmpty())
        back()
        rule.waitForIdle()
        assertEquals(row(R.string.session_settings, "1080p · 30 fps · 30 Mbit/s · H.264"), rule.focusedLabel())
        back()
        rule.waitForIdle()
        assertEquals(string(R.string.hero_more), rule.focusedLabel())
        press(Key.DirectionCenter)
        press(Key.DirectionCenter)
        assertEquals(row(R.string.setting_resolution, "1080p"), rule.focusedLabel()) // kept
    }

    // With a decoder, a PS5 can choose HEVC, and the row says so with no note.
    @Test
    fun aPs5WithADecoderChoosesHevc() {
        backend.hevc = true
        waitForPlay()
        toMore()
        press(Key.DirectionCenter)
        press(Key.DirectionCenter)
        repeat(3) { press(Key.DirectionDown) }
        press(Key.DirectionRight)
        assertEquals(row(R.string.setting_codec, "HEVC"), rule.focusedLabel())
        assertEquals(VideoCodec.H265, StreamSettingsStore.create(rule.activity).load().codec)
        assertTrue(rule.onAllNodesWithText(string(R.string.setting_codec_no_decoder)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun controllersAreNotOnTheBillboard() {
        val pad = string(R.string.session_controller_ready, "Wireless Controller")
        fun none() = listOf(string(R.string.controllers_title), pad, string(R.string.session_connect_no_controller)).none { rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
        waitForPlay()
        assertTrue(none())
        toMore()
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

/** No gamepad on the TV: while connecting, one line under the hero says the stream will need one. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NoControllerHintTest : LaunchTestBase(animations = true) {
    init {
        inputDevicesFactory = { NoPads }
    }

    @Test
    fun theHintShowsOnlyWhileConnecting() {
        val hint = string(R.string.session_connect_no_controller)
        fun shown() = rule.onAllNodesWithText(hint).fetchSemanticsNodes().isNotEmpty()
        waitForPlay()
        assertFalse(shown()) // at rest the billboard says nothing about it
        val session = play()
        rule.waitUntil(5_000) { shown() }
        session.events.onQuit(QuitReason.SessionRequestInUse)
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.error_console_in_use)).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5_000) { !shown() }
    }

    // After 6 s the line says the connection is still going, and how to stop it.
    @Test
    fun aLongConnectSaysItIsStillGoing() {
        waitForPlay()
        val pressed = rule.mainClock.currentTime
        play() // the light crossing the name takes some of the test's time
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(pressed + 5_000 - rule.mainClock.currentTime)
        assertTrue(rule.onAllNodesWithText(string(R.string.session_still_connecting)).fetchSemanticsNodes().isEmpty())
        rule.mainClock.advanceTimeBy(1_500)
        assertTrue(rule.onAllNodesWithText(string(R.string.session_still_connecting)).fetchSemanticsNodes().isNotEmpty())
        rule.mainClock.autoAdvance = true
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
