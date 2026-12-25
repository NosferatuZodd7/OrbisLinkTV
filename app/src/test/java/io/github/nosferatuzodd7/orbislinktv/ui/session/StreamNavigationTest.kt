// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.session

import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.RemotePlaySession
import io.github.nosferatuzodd7.orbislinktv.inputDevicesFactory
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.LayoutChoice
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.QuitReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import io.github.nosferatuzodd7.orbislinktv.session.PadLayouts
import io.github.nosferatuzodd7.orbislinktv.sessionBackendFactory
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.focusedLabel
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Into the stream screen and out again, with a fake session backend: no native code, no console (Robolectric). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StreamNavigationTest {
    private val backend = FakeBackend()
    private val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { registered += Ps5.id }

    init {
        RemotePlaySession.reset()
        remotePlayRepositoryFactory = { repository }
        sessionBackendFactory = { backend }
        inputDevicesFactory = { OnePad() }
        // The AOSP Sony layout (Cross = BUTTON_A), chosen in Settings: no calibration is asked for.
        PadLayouts.create(RuntimeEnvironment.getApplication()).setChoice(LayoutChoice.Android)
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @After fun tearDown() = RemotePlaySession.reset()

    private fun string(@StringRes id: Int) = rule.activity.getString(id)

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    /** Right along the overlay's one row of actions to [id]. */
    private fun moveTo(@StringRes id: Int) {
        repeat(10) { if (rule.focusedLabel() != string(id)) press(Key.DirectionRight) }
        rule.onNode(isFocused()).assertTextEquals(string(id))
    }

    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    private fun waitForText(text: String) = rule.waitUntil(5_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForTag(tag: String, present: Boolean = true) =
        rule.waitUntil(5_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() == present }

    private fun key(keyCode: Int, action: Int, source: Int, deviceId: Int = PAD_ID) = rule.runOnUiThread {
        rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).requestFocus()
        rule.activity.window.decorView.dispatchKeyEvent(KeyEvent(0, 0, action, keyCode, 0, 0, deviceId, 0, 0, source))
    }

    private fun coordinatorState() = RemotePlaySession.coordinator(rule.activity).state.value

    /** Launch (focus on Play) → Play → connected: the tile grows into the stream. */
    private fun openStream() {
        openStreamConnecting()
        backend.sessions.last().events.onConnected()
        rule.waitUntil(5_000) { coordinatorState() is SessionState.Streaming }
        waitForTag(STREAM_SURFACE_TAG)
    }

    /** As [openStream], but the console has not answered yet (still CONNECTING): the billboard, Play showing the progress. */
    private fun openStreamConnecting() {
        waitForText(Ps5.name)
        // The app opens with the focus on the registered console's Play.
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { backend.sessions.isNotEmpty() }
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_connecting) }
        assertTrue(rule.onAllNodesWithTag(STREAM_SURFACE_TAG).fetchSemanticsNodes().isEmpty())
    }

    private val asleep = Result.success(listOf(Ps5.copy(state = ConsoleState.Standby)))

    private fun waitForWake(discoveries: Int) {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.console_wake) }
        assertEquals(discoveries, repository.discoverCalls)
    }

    // "Wake it again from its card", says the menu: the console is looked for once more when it has had time to go down.
    @Test
    fun afterRestModeTheCardOffersWake() {
        openStream()
        rule.runOnUiThread { assertTrue(RemotePlaySession.coordinator(rule.activity).gotoBed()) }
        waitForText(string(R.string.session_ended_rest))
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertEquals(1, repository.discoverCalls) // still going down: it would answer as awake
        repository.discovered = asleep
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        waitForWake(discoveries = 2)
        waitForText(string(R.string.session_ended_rest))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(10))
        assertEquals(2, repository.discoverCalls) // once, not on a timer
    }

    @Test
    fun afterAShutDownTheCardOffersWakeOnceItAnswersAsAsleep() {
        openStream()
        backend.sessions.last().events.onQuit(QuitReason.StreamConnectionRemoteShutdown)
        waitForText(string(R.string.session_ended_console))
        repository.discovered = asleep
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        waitForWake(discoveries = 2)
    }

    /** Asleep since the app was last in front: its card offers Wake, and it is pressed. */
    private fun wake() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        repository.discovered = asleep
        awayAndBack()
        waitForWake(discoveries = 2)
        press(Key.DirectionCenter)
        waitForText(string(R.string.console_wake_sent))
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
    }

    private fun awayAndBack() {
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    private fun idle(seconds: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
        rule.waitForIdle()
    }

    // A console that is starting still answers as asleep: its card keeps Play, and what was said of the wake-up.
    @Test
    fun wakePlayTooSoonThenPlayAgain() {
        wake()
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { backend.sessions.size == 1 }
        backend.sessions.last().events.onQuit(QuitReason.SessionRequestConnectionRefused)
        waitForText(string(R.string.session_error_unreachable))
        rule.waitUntil(5_000) { repository.discoverCalls == 3 }
        idle(5)
        repository.discovered = Result.success(listOf(Ps5))
        idle(60)
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { backend.sessions.size == 2 }
        assertEquals(1, repository.wakeCalls.size)
    }

    @Test
    fun wakeThenHomeAndBackKeepsPlayUntilItIsClearThatItNeverWoke() {
        wake()
        awayAndBack()
        rule.waitUntil(5_000) { repository.discoverCalls == 3 }
        idle(60)
        assertEquals(string(R.string.hero_play), rule.focusedLabel())
        waitForText(string(R.string.console_wake_sent))
        idle(120)
        waitForWake(discoveries = 4)
        assertTrue(rule.onAllNodesWithText(string(R.string.console_wake_sent)).fetchSemanticsNodes().isEmpty())
    }

    // The TV wakes with the app in front and its network is not up yet.
    @Test
    fun theAppBackInFrontBeforeTheNetworkLooksOnceMore() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        repository.discovered = Result.failure(java.io.IOException("no network"))
        awayAndBack()
        rule.waitUntil(5_000) { repository.discoverCalls == 2 }
        idle(2)
        repository.discovered = asleep
        idle(600)
        waitForWake(discoveries = 3)
    }

    @Test
    fun playThatFindsNobodyLooksForTheConsolesAgain() {
        openStreamConnecting()
        repository.discovered = asleep
        backend.sessions.last().events.onQuit(QuitReason.SessionRequestConnectionRefused)
        waitForText(string(R.string.session_error_unreachable))
        waitForWake(discoveries = 2)
    }

    // The next evening, with the app still in memory; on another tab too.
    @Test
    fun theAppBackInFrontLooksForTheConsolesAgain() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        rule.waitUntil(5_000) { rule.mainClock.advanceTimeBy(50); rule.onAllNodesWithText(string(R.string.settings_controllers)).fetchSemanticsNodes().isNotEmpty() }
        repository.discovered = asleep
        awayAndBack()
        rule.waitUntil(5_000) { repository.discoverCalls == 2 }
        press(Key.DirectionLeft)
        rule.waitUntil(5_000) { rule.mainClock.advanceTimeBy(50); rule.onAllNodesWithText(string(R.string.console_wake)).fetchSemanticsNodes().isNotEmpty() }
    }

    // The console asks for its sign-in passcode: on the billboard (no stream yet), the keypad opens on "1", the digits are
    // masked, there is no "remember" control, and the typed passcode is only sent (BackendSession has no way to save
    // one, §8.3 of the transfer spec).
    @Test
    fun loginPinIsAskedOnTheBillboard() {
        openStreamConnecting()
        val session = backend.sessions.single()
        session.events.onLoginPinRequested(incorrect = false)
        waitForTag(LOGIN_PIN_TAG)
        assertTrue(rule.onAllNodesWithTag(STREAM_SURFACE_TAG).fetchSemanticsNodes().isEmpty())
        rule.onNode(isFocused()).assertTextEquals("1")
        assertTrue(rule.onAllNodes(hasText("Remember", substring = true, ignoreCase = true)).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodes(hasText("Memorizar", substring = true, ignoreCase = true)).fetchSemanticsNodes().isEmpty())

        repeat(4) { press(Key.DirectionCenter) } // 1111
        rule.onAllNodesWithText("••••").fetchSemanticsNodes().single()
        assertTrue(rule.onAllNodesWithText("1111", substring = true).fetchSemanticsNodes().isEmpty()) // never in clear

        // Below the keypad there is only Disconnect; back up to OK.
        repeat(4) { press(Key.DirectionDown) }
        rule.onNode(isFocused()).assertTextEquals(string(R.string.stream_disconnect))
        press(Key.DirectionUp)
        repeat(2) { press(Key.DirectionRight) }
        rule.onNode(isFocused()).assertTextEquals(string(R.string.keypad_ok))
        press(Key.DirectionCenter)

        rule.waitUntil(5_000) { session.submittedPins.isNotEmpty() }
        assertEquals(listOf("1111"), session.submittedPins.toList())
        waitForTag(LOGIN_PIN_TAG, present = false)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_connecting) } // back on the progress
        session.events.onConnected()
        rule.waitUntil(5_000) { coordinatorState() is SessionState.Streaming }
        waitForTag(STREAM_SURFACE_TAG)
    }

    @Test
    fun backOpensTheMenuResumeClosesItDisconnectLeaves() {
        openStream()
        rule.onNodeWithTag(STREAM_SURFACE_TAG).assertIsDisplayed()

        back()
        waitForTag(STREAM_MENU_TAG)
        rule.onNode(isFocused()).assertTextEquals(string(R.string.stream_resume))
        press(Key.DirectionCenter)
        waitForTag(STREAM_MENU_TAG, present = false)
        assertTrue(coordinatorState() is SessionState.Streaming)

        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_disconnect) // the row's last action
        press(Key.DirectionCenter)

        // Back on the billboard, on Play, with nothing to say: the user ended it.
        waitForTag(STREAM_SURFACE_TAG, present = false)
        assertTrue(backend.sessions.single().closed)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        assertTrue(rule.onAllNodes(hasText(string(R.string.session_ended_console))).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodes(hasText(string(R.string.session_ended_rest))).fetchSemanticsNodes().isEmpty())
    }

    // Where the SurfaceView's holder view really is: the SurfaceView puts the video by it. Semantics bounds are clipped
    // to the window and missed the bug, so this reads the view.
    private fun surfaceView(): SurfaceView {
        fun find(v: View): SurfaceView? = v as? SurfaceView ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        var found: SurfaceView? = null
        rule.runOnUiThread { found = find(rule.activity.window.decorView) }
        return found!!
    }

    private fun surfaceLeft(): Int {
        val at = IntArray(2)
        rule.runOnUiThread { surfaceView().getLocationInWindow(at) }
        return at[0]
    }

    // Regression (seen on TVs, PS4 and PS5 alike): the stream sat at the overscan margins' offset at full size.
    @Test
    fun theStreamFillsTheWindowFromItsCorner() {
        openStream()
        rule.waitForIdle()
        val at = IntArray(2)
        val window = IntArray(2)
        rule.runOnUiThread {
            surfaceView().getLocationInWindow(at)
            window[0] = rule.activity.window.decorView.width
            window[1] = surfaceView().width
        }
        assertEquals(listOf(0, 0), at.toList())
        assertEquals(window[0], window[1])
    }

    // The picture position (for a stream shown off the TV's frame): the arrows move the picture, it is kept, and Reset
    // puts it back. The stream itself starts at the window's left edge.
    @Test
    fun picturePositionMovesTheStreamAndIsKept() {
        rule.activity.getSharedPreferences("stream_settings", 0).edit().clear().commit()
        openStream()
        assertEquals(0, surfaceLeft())
        val width = rule.onNodeWithTag(STREAM_SURFACE_TAG).fetchSemanticsNode().size.width

        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_picture)
        press(Key.DirectionCenter)
        waitForTag(PICTURE_ADJUST_TAG)
        repeat(4) { press(Key.DirectionRight) } // 4 × 0.5 % of the width
        rule.waitForIdle()
        assertEquals(width * 20 / 1000, surfaceLeft())
        assertTrue(backend.sessions.single().input.none { it.buttons != 0 }) // the arrows never reach the console
        press(Key.DirectionCenter)
        waitForTag(PICTURE_ADJUST_TAG, present = false)
        assertEquals(20, rule.activity.getSharedPreferences("stream_settings", 0).getInt("picture_x", 0))

        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_picture_reset)
        press(Key.DirectionCenter)
        rule.waitForIdle()
        assertEquals(0, surfaceLeft())
    }

    // The picture size (for a TV that cuts the edges off): Down shrinks it, centred and still 16:9; it is kept.
    @Test
    fun pictureSizeShrinksTheStreamCentredAndIsKept() {
        rule.activity.getSharedPreferences("stream_settings", 0).edit().clear().commit()
        openStream()
        val full = rule.onNodeWithTag(STREAM_SURFACE_TAG).fetchSemanticsNode().size

        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_picture_size)
        press(Key.DirectionCenter)
        waitForTag(PICTURE_ADJUST_TAG)
        repeat(5) { press(Key.DirectionDown) } // 5 × 1 %: 95 %
        rule.waitForIdle()
        val small = rule.onNodeWithTag(STREAM_SURFACE_TAG).fetchSemanticsNode().size
        assertEquals(full.width * 950 / 1000, small.width)
        assertEquals(full.height * 950 / 1000, small.height)
        assertEquals((full.width - small.width) / 2, surfaceLeft())
        assertTrue(backend.sessions.single().input.none { it.buttons != 0 })
        press(Key.DirectionCenter)
        waitForTag(PICTURE_ADJUST_TAG, present = false)
        assertEquals(950, rule.activity.getSharedPreferences("stream_settings", 0).getInt("picture_size", 0))
    }

    @Test
    fun restModeAsksFirstWithCancelFocusedThenPutsTheConsoleToRest() {
        openStream()
        val session = backend.sessions.single()
        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_mute)
        moveTo(R.string.stream_rest)
        press(Key.DirectionCenter)

        // Cancel is focused; Back closes the question, the stream keeps running and focus returns to Rest mode.
        waitForTag(REST_CONFIRM_TAG)
        rule.onNode(isFocused()).assertTextEquals(string(R.string.stream_rest_cancel))
        back()
        waitForTag(REST_CONFIRM_TAG, present = false)
        waitForTag(STREAM_MENU_TAG)
        rule.waitUntil(5_000) { rule.onAllNodes(isFocused() and hasText(string(R.string.stream_rest))).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, session.gotoBedCalls)
        assertTrue(coordinatorState() is SessionState.Streaming)

        press(Key.DirectionCenter)
        waitForTag(REST_CONFIRM_TAG)
        press(Key.DirectionRight)
        rule.onNode(isFocused()).assertTextEquals(string(R.string.stream_rest))
        press(Key.DirectionCenter)

        waitForText(string(R.string.session_ended_rest))
        assertEquals(1, session.gotoBedCalls)
        assertTrue(session.closed)
    }

    @Test
    fun muteTogglesTheConsoleAudioAndStaysForTheNextSession() {
        openStream()
        val session = backend.sessions.single()
        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_mute)
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { session.muted.lastOrNull() == true }
        rule.onNode(isFocused()).assertTextEquals(string(R.string.stream_unmute))
        assertTrue(RemotePlaySession.coordinator(rule.activity).muted.value)
    }

    @Test
    fun gamepadDrivesTheConsoleAndTheTvRemoteDoesNot() {
        openStream()
        val session = backend.sessions.single()
        key(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_DOWN, GAMEPAD)
        rule.waitUntil(5_000) { session.input.lastOrNull() == ControllerState(buttons = ControllerState.CROSS) }
        key(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_UP, GAMEPAD)
        rule.waitUntil(5_000) { session.input.last().isIdle }

        // Circle on the gamepad is a game button, not Back: no menu.
        key(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_DOWN, GAMEPAD)
        key(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_UP, GAMEPAD)
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag(STREAM_MENU_TAG).fetchSemanticsNodes().isEmpty())

        // The TV remote's Center never reaches the console.
        val before = session.input.size
        key(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN, InputDevice.SOURCE_DPAD or InputDevice.SOURCE_KEYBOARD, deviceId = 3)
        key(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_UP, InputDevice.SOURCE_DPAD or InputDevice.SOURCE_KEYBOARD, deviceId = 3)
        rule.waitForIdle()
        assertEquals(before, session.input.size)
    }

    @Test
    fun optionsPlusShareOpensTheMenuAndReleasesEverything() {
        openStream()
        val session = backend.sessions.single()
        key(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.ACTION_DOWN, GAMEPAD)
        key(KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.ACTION_DOWN, GAMEPAD)
        waitForTag(STREAM_MENU_TAG)
        assertTrue(session.input.last().isIdle)
    }

    @Test
    fun createThenOptionsIsATouchpadClickNotTheMenu() {
        openStream()
        val session = backend.sessions.single()
        key(KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.ACTION_DOWN, GAMEPAD)
        key(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.ACTION_DOWN, GAMEPAD)
        rule.waitForIdle()
        assertEquals(ControllerState.TOUCHPAD, session.input.last().buttons)
        assertTrue(rule.onAllNodesWithTag(STREAM_MENU_TAG).fetchSemanticsNodes().isEmpty())
        key(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.ACTION_UP, GAMEPAD)
        rule.waitForIdle()
        assertTrue(session.input.last().isIdle) // Create still held, kept back
    }

    @Test
    fun streamEndingShowsWhyOnTheBillboard() {
        openStream()
        backend.sessions.single().events.onQuit(io.github.nosferatuzodd7.orbislinktv.remoteplay.session.QuitReason.StreamConnectionRemoteShutdown)
        waitForText(string(R.string.session_ended_console))
        waitForTag(STREAM_SURFACE_TAG, present = false)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
    }
}
