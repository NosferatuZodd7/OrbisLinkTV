// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.session

import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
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
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.RemotePlaySession
import io.github.nosferatuzodd7.orbislinktv.inputDevicesFactory
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.AxisRange
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerProfile
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.GamepadInfo
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.InputDeviceSource
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.LayoutChoice
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.BackendSession
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.RawStats
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.RemotePlaySessionBackend
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionEvents
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionRequest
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
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

private class FakeSession(val events: SessionEvents) : BackendSession {
    val input = CopyOnWriteArrayList<ControllerState>()
    @Volatile var closed = false

    override fun setSurface(surface: Surface?) = Unit

    override fun setControllerState(state: ControllerState) {
        input += state
    }

    override fun stats() = RawStats(0, null, null, null)

    @Volatile var gotoBedCalls = 0
    val muted = CopyOnWriteArrayList<Boolean>()

    override fun setMuted(muted: Boolean) {
        this.muted += muted
    }

    override fun gotoBed() = true.also { gotoBedCalls++ }

    override fun storedPasscode(): CharArray? = null

    val submittedPins = CopyOnWriteArrayList<String>()

    override fun submitLoginPin(pin: CharArray) {
        submittedPins += String(pin)
    }

    override fun close() {
        closed = true
    }
}

private class FakeBackend : RemotePlaySessionBackend {
    val sessions = CopyOnWriteArrayList<FakeSession>()

    override fun open(request: SessionRequest, events: SessionEvents): BackendSession = FakeSession(events).also { sessions += it }

    override fun hevcDecoderAvailable() = false
}

private const val PAD_ID = 7
private const val GAMEPAD = InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK

private class OnePad : InputDeviceSource {
    private val pad = GamepadInfo(
        PAD_ID, "Wireless Controller", ControllerProfile.detect(0x054C, 0x0CE6),
        mapOf(MotionEvent.AXIS_X to AxisRange(-1f, 1f), MotionEvent.AXIS_Y to AxisRange(-1f, 1f)), hasRumble = true,
    )

    override fun deviceIds() = intArrayOf(PAD_ID)

    override fun gamepad(id: Int) = pad.takeIf { id == PAD_ID }

    override fun setListener(listener: InputManager.InputDeviceListener?) = Unit

    override fun rumble(id: Int, left: Int, right: Int) = Unit
}

/** Into the stream screen and out again, with a fake session backend: no native code, no console (Robolectric). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StreamNavigationTest {
    private val backend = FakeBackend()

    init {
        RemotePlaySession.reset()
        remotePlayRepositoryFactory = { FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { registered += Ps5.id } }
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

    /** Launch (focus on Play) → pre-session → Start → stream, connected. */
    private fun openStream() {
        openStreamConnecting()
        backend.sessions.last().events.onConnected()
        rule.waitUntil(5_000) { coordinatorState() is SessionState.Streaming }
    }

    /** As [openStream], but the console has not answered yet (still CONNECTING). */
    private fun openStreamConnecting() {
        waitForText(Ps5.name)
        // The app opens with the focus on the registered console's Play.
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        press(Key.DirectionCenter)
        waitForText(string(R.string.session_start))
        rule.onNode(isFocused()).assertTextEquals(string(R.string.session_start))
        press(Key.DirectionCenter)
        waitForTag(STREAM_SURFACE_TAG)
        rule.waitUntil(5_000) { backend.sessions.isNotEmpty() }
    }

    // The console asks for its sign-in passcode: the keypad opens on "1", the digits are masked, there is no "remember"
    // control, and the typed passcode is only sent (BackendSession has no way to save one, §8.3 of the transfer spec).
    @Test
    fun loginPinPromptSendsTheMaskedDigitsAndOffersNoRemember() {
        openStreamConnecting()
        val session = backend.sessions.single()
        session.events.onLoginPinRequested(incorrect = false)
        waitForTag(LOGIN_PIN_TAG)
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
        session.events.onConnected()
        rule.waitUntil(5_000) { coordinatorState() is SessionState.Streaming }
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

        // Back on the pre-session screen, which says how the session ended.
        waitForText(string(R.string.session_ended_user))
        waitForTag(STREAM_SURFACE_TAG, present = false)
        assertTrue(backend.sessions.single().closed)
        rule.onNode(isFocused()).assert(hasText(string(R.string.session_start)))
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
    fun consoleEndingTheSessionReturnsToPreSession() {
        openStream()
        backend.sessions.single().events.onQuit(io.github.nosferatuzodd7.orbislinktv.remoteplay.session.QuitReason.StreamConnectionRemoteShutdown)
        waitForText(string(R.string.session_ended_console))
        waitForTag(STREAM_SURFACE_TAG, present = false)
    }
}
