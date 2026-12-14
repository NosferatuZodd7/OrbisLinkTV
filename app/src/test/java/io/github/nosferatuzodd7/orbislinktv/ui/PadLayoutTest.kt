// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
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
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.AxisRange
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerProfile
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.GamepadInfo
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.InputDeviceSource
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.LayoutChoice
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.settings.CONTROLLER_TEST_TAG
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val PAD_ID = 7
private const val GAMEPAD = InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK

/** A DualSense as Android 9 without hid-playstation shows it: Generic.kl, so it has BUTTON_C. */
private class GenericDualSense : InputDeviceSource {
    private val pad = GamepadInfo(
        PAD_ID, "Wireless Controller", ControllerProfile.detect(0x054C, 0x0CE6),
        listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ, MotionEvent.AXIS_RX, MotionEvent.AXIS_RY)
            .associateWith { AxisRange(-1f, 1f) },
        hasRumble = false, descriptor = "fake-descriptor", guessGeneric = true,
    )

    override fun deviceIds() = intArrayOf(PAD_ID)

    override fun gamepad(id: Int) = pad.takeIf { id == PAD_ID }

    override fun setListener(listener: InputManager.InputDeviceListener?) = Unit

    override fun rumble(id: Int, left: Int, right: Int) = Unit
}

/** The PlayStation button layout through the whole app: navigation, the calibration banner and the controller test. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PadLayoutTest {
    init {
        RemotePlaySession.reset()
        remotePlayRepositoryFactory = { FakeRemotePlayRepository(Result.success(emptyList())) }
        inputDevicesFactory = { GenericDualSense() }
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @After fun tearDown() = RemotePlaySession.reset()

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun assertFocused(@StringRes id: Int) = rule.onNode(isFocused()).assertTextEquals(string(id))

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun shown(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun focusedText() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString()

    private fun tagShown(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    /** One action of the pad's key through the window, as it arrives; returns whether the app handled it. */
    private fun pad(keyCode: Int, action: Int): Boolean {
        var handled = false
        rule.runOnUiThread {
            rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).requestFocus()
            handled = rule.activity.window.decorView.dispatchKeyEvent(KeyEvent(0, 0, action, keyCode, 0, 0, PAD_ID, 0, 0, GAMEPAD))
        }
        rule.waitForIdle()
        return handled
    }

    private fun tap(keyCode: Int) {
        // Handled both ways: an unhandled key would get the system's Generic.kcm fallback (Center, Back, Menu...).
        assertTrue("down ${KeyEvent.keyCodeToString(keyCode)}", pad(keyCode, KeyEvent.ACTION_DOWN))
        assertTrue("up ${KeyEvent.keyCodeToString(keyCode)}", pad(keyCode, KeyEvent.ACTION_UP))
    }

    private fun choose(choice: LayoutChoice) = rule.runOnUiThread { RemotePlaySession.padLayouts(rule.activity).setChoice(choice) }

    @Test
    fun genericLayoutNavigatesWithCrossCircleAndShoulders() {
        choose(LayoutChoice.Generic)
        rule.upToTopBar()
        assertFocused(R.string.nav_consoles)
        tap(KeyEvent.KEYCODE_BUTTON_Z) // R1
        assertFocused(R.string.nav_settings)
        tap(KeyEvent.KEYCODE_BUTTON_R1) // R2: no tab change
        assertFocused(R.string.nav_settings)
        tap(KeyEvent.KEYCODE_BUTTON_Y) // L1
        assertFocused(R.string.nav_consoles)
        tap(KeyEvent.KEYCODE_BUTTON_Z)
        press(Key.DirectionDown)
        assertFocused(R.string.settings_accounts)

        // Square, Triangle, R3, the touchpad and Mute: taken, nothing opens.
        listOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR)
            .forEach(::tap)
        assertFocused(R.string.settings_accounts)

        tap(KeyEvent.KEYCODE_BUTTON_B) // Cross
        rule.waitUntil(5_000) { shown(string(R.string.accounts_add)) }
        tap(KeyEvent.KEYCODE_BUTTON_C) // Circle
        rule.waitUntil(5_000) { shown(string(R.string.settings_controllers)) && !shown(string(R.string.accounts_add)) }
    }

    @Test
    fun calibrationAsksForCrossThenCircleWithoutTakingTheFocus() {
        choose(LayoutChoice.Auto) // no longer the default
        rule.waitUntil(5_000) { tagShown(CALIBRATION_BANNER_TAG) }
        assertTrue(shown(string(R.string.calibration_cross, "Wireless Controller")))
        rule.upToTopBar()
        assertFocused(R.string.nav_consoles)

        // A wrong second button: asked again, nothing stored.
        tap(KeyEvent.KEYCODE_BUTTON_B)
        assertTrue(shown(string(R.string.calibration_circle)))
        tap(KeyEvent.KEYCODE_BUTTON_A)
        assertTrue(shown(string(R.string.calibration_not_recognised)))

        // The TV remote keeps working meanwhile.
        press(Key.DirectionRight)
        assertFocused(R.string.nav_settings)
        rule.mainClock.advanceTimeBy(TAB_DEBOUNCE_MS) // Settings opens once its tab has kept the focus

        tap(KeyEvent.KEYCODE_BUTTON_B)
        tap(KeyEvent.KEYCODE_BUTTON_C)
        rule.waitUntil(5_000) { !tagShown(CALIBRATION_BANNER_TAG) }
        assertFocused(R.string.nav_settings) // the presses moved nothing
        val prefs = rule.activity.getSharedPreferences("pad_layouts", 0)
        assertEquals("Generic", prefs.getString("calibrated:fake-descriptor", null))

        // Now read as calibrated: Circle is Back.
        tap(KeyEvent.KEYCODE_BUTTON_C)
        assertFocused(R.string.nav_consoles)

        // Choosing Automatic again forgets it.
        choose(LayoutChoice.Auto)
        rule.waitUntil(5_000) { tagShown(CALIBRATION_BANNER_TAG) }
        assertTrue(prefs.all.keys.none { it.startsWith("calibrated:") })
    }

    @Test
    fun controllerTestShowsEachKeyAndTakesThePad() {
        choose(LayoutChoice.Generic)
        rule.upToTopBar()
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionDown) // Controllers
        press(Key.DirectionCenter) // into its choices
        // Past the chips (they may wrap) and the list's row, onto the test's.
        repeat(4) { if (focusedText() != string(R.string.settings_controller_test)) press(Key.DirectionDown) }
        assertFocused(R.string.settings_controller_test)
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { tagShown(CONTROLLER_TEST_TAG) }

        assertTrue(pad(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_DOWN))
        assertTrue(shown(KeyEvent.keyCodeToString(KeyEvent.KEYCODE_BUTTON_B))) // the name on a device, the number here
        assertTrue(shown(string(R.string.controller_test_button, string(R.string.pad_layout_name_generic), string(R.string.pad_cross))))
        assertTrue(shown(string(R.string.controller_test_sends, string(R.string.pad_cross) + " · L2 0")))
        assertTrue(pad(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_UP))
        // The pad's D-pad and Circle stay on the screen: nothing navigates.
        tap(KeyEvent.KEYCODE_DPAD_DOWN)
        tap(KeyEvent.KEYCODE_BUTTON_C)
        assertTrue(tagShown(CONTROLLER_TEST_TAG))

        // Circle held for a second leaves, and nothing stays pressed.
        pad(KeyEvent.KEYCODE_BUTTON_C, KeyEvent.ACTION_DOWN)
        rule.mainClock.advanceTimeBy(1_100)
        rule.waitUntil(5_000) { !tagShown(CONTROLLER_TEST_TAG) }
        assertTrue(RemotePlaySession.controllers(rule.activity).state.isIdle)
        // Its release is not a Back: Settings stays open, focus back on the item that opened the test.
        assertTrue(pad(KeyEvent.KEYCODE_BUTTON_C, KeyEvent.ACTION_UP))
        assertFocused(R.string.settings_controller_test)
    }
}
