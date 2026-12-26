// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.input

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val GAMEPAD = InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK
private val centred = AxisRange(-1f, 1f)

/** A DualSense on Generic.kl (generic hid-input): X/Y left stick, Z/RZ right stick, RX/RY triggers resting at -1, hat. */
val GenericDualSenseAxes = listOf(
    MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ,
    MotionEvent.AXIS_RX, MotionEvent.AXIS_RY, MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y,
).associateWith { centred }

fun genericDualSense(id: Int = 7) = GamepadInfo(
    id, "Wireless Controller", ControllerProfile.detect(0x054C, 0x0CE6), GenericDualSenseAxes, hasRumble = false,
    descriptor = "d$id", guessGeneric = true,
)

class PadButtonsTest {
    // HID button usage n is scan code 303 + n (hid-input, Gamepad application); Generic.kl names 304.. in this order.
    @Test
    fun genericLayoutFollowsTheDualSenseUsageOrder() {
        val table = mapOf(
            KeyEvent.KEYCODE_BUTTON_A to PadButton.Square, // usage 1
            KeyEvent.KEYCODE_BUTTON_B to PadButton.Cross,
            KeyEvent.KEYCODE_BUTTON_C to PadButton.Circle,
            KeyEvent.KEYCODE_BUTTON_X to PadButton.Triangle,
            KeyEvent.KEYCODE_BUTTON_Y to PadButton.L1,
            KeyEvent.KEYCODE_BUTTON_Z to PadButton.R1,
            KeyEvent.KEYCODE_BUTTON_L1 to PadButton.L2,
            KeyEvent.KEYCODE_BUTTON_R1 to PadButton.R2,
            KeyEvent.KEYCODE_BUTTON_L2 to PadButton.Create,
            KeyEvent.KEYCODE_BUTTON_R2 to PadButton.Options,
            KeyEvent.KEYCODE_BUTTON_SELECT to PadButton.L3,
            KeyEvent.KEYCODE_BUTTON_START to PadButton.R3,
            KeyEvent.KEYCODE_BUTTON_MODE to PadButton.PS,
            KeyEvent.KEYCODE_BUTTON_THUMBL to PadButton.Touchpad, // usage 14
        )
        table.forEach { (key, button) -> assertEquals("key $key", button, padButton(key, ButtonLayout.Generic)) }
        assertNull(padButton(KeyEvent.KEYCODE_BUTTON_THUMBR, ButtonLayout.Generic)) // usage 15, Mute: not a console button
        assertEquals(PadButton.DpadUp, padButton(KeyEvent.KEYCODE_DPAD_UP, ButtonLayout.Generic))
        assertEquals(ControllerState.TOUCHPAD, PadButton.Touchpad.bit)
    }

    @Test
    fun androidLayoutIsAospSonyKeyLayout() {
        val table = mapOf(
            KeyEvent.KEYCODE_BUTTON_A to PadButton.Cross,
            KeyEvent.KEYCODE_BUTTON_B to PadButton.Circle,
            KeyEvent.KEYCODE_BUTTON_X to PadButton.Square,
            KeyEvent.KEYCODE_BUTTON_Y to PadButton.Triangle,
            KeyEvent.KEYCODE_BUTTON_L1 to PadButton.L1,
            KeyEvent.KEYCODE_BUTTON_R1 to PadButton.R1,
            KeyEvent.KEYCODE_BUTTON_L2 to PadButton.L2,
            KeyEvent.KEYCODE_BUTTON_R2 to PadButton.R2,
            KeyEvent.KEYCODE_BUTTON_SELECT to PadButton.Create,
            KeyEvent.KEYCODE_BUTTON_START to PadButton.Options,
            KeyEvent.KEYCODE_BUTTON_THUMBL to PadButton.L3,
            KeyEvent.KEYCODE_BUTTON_THUMBR to PadButton.R3,
            KeyEvent.KEYCODE_BUTTON_MODE to PadButton.PS,
            KeyEvent.KEYCODE_DPAD_LEFT to PadButton.DpadLeft,
        )
        table.forEach { (key, button) -> assertEquals("key $key", button, padButton(key, ButtonLayout.Android)) }
        assertNull(padButton(KeyEvent.KEYCODE_BUTTON_C, ButtonLayout.Android))
        assertNull(padButton(KeyEvent.KEYCODE_BUTTON_Z, ButtonLayout.Android))
        assertNull(padButton(KeyEvent.KEYCODE_BACK, ButtonLayout.Android))
    }

    @Test
    fun calibrationIsCrossThenCircle() {
        assertEquals(ButtonLayout.Android, calibratedLayout(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B))
        assertEquals(ButtonLayout.Generic, calibratedLayout(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_C))
        // Anything else is a wrong button, and nothing is stored.
        assertNull(calibratedLayout(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_C))
        assertNull(calibratedLayout(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_A))
        assertNull(calibratedLayout(KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_B))
    }

    @Test
    fun layoutResolution() {
        val generic = genericDualSense()
        val android = generic.copy(guessGeneric = false)
        val other = generic.copy(profile = ControllerProfile.detect(0x045E, 0x0B13))
        // Auto: the calibration wins over the guess.
        assertEquals(ButtonLayout.Generic, resolveLayout(generic, LayoutChoice.Auto, null))
        assertEquals(ButtonLayout.Android, resolveLayout(android, LayoutChoice.Auto, null))
        assertEquals(ButtonLayout.Android, resolveLayout(generic, LayoutChoice.Auto, ButtonLayout.Android))
        assertEquals(ButtonLayout.Generic, resolveLayout(android, LayoutChoice.Auto, ButtonLayout.Generic))
        // A fixed choice wins over both.
        assertEquals(ButtonLayout.Android, resolveLayout(generic, LayoutChoice.Android, ButtonLayout.Generic))
        assertEquals(ButtonLayout.Generic, resolveLayout(android, LayoutChoice.Generic, ButtonLayout.Android))
        // Non-Sony pads are always Android.
        assertEquals(ButtonLayout.Android, resolveLayout(other, LayoutChoice.Generic, ButtonLayout.Generic))
    }

    @Test
    fun genericSonyAxesHaveAnalogTriggersOnRxRy() {
        val pad = genericDualSense()
        val layout = pad.axisLayout(ButtonLayout.Generic)
        assertTrue(layout.hasAnalogTriggers)
        assertEquals(MotionEvent.AXIS_RX, layout.leftTrigger?.first)
        assertEquals(MotionEvent.AXIS_RY, layout.rightTrigger?.first)
        assertEquals(MotionEvent.AXIS_Z to MotionEvent.AXIS_RZ, layout.rightStick)
        // Read as the Android layout (or any other pad with these ranges) nothing tells the triggers apart.
        assertFalse(pad.axisLayout(ButtonLayout.Android).hasAnalogTriggers)

        val n = InputNormalizer(layout, ButtonLayout.Generic)
        val values = mutableMapOf(MotionEvent.AXIS_RX to -1f, MotionEvent.AXIS_RY to -1f)
        n.onMotion { values[it] ?: 0f }
        assertEquals(0, n.state.l2) // at rest
        assertEquals(0, n.state.r2)
        values += mapOf(MotionEvent.AXIS_RX to 0f, MotionEvent.AXIS_RY to 1f, MotionEvent.AXIS_Z to 0f, MotionEvent.AXIS_RZ to -1f)
        values += mapOf(MotionEvent.AXIS_HAT_X to 1f)
        n.onMotion { values[it] ?: 0f }
        assertEquals(128, n.state.l2)
        assertEquals(255, n.state.r2)
        assertEquals(0.toShort(), n.state.rightX)
        assertEquals((-Short.MAX_VALUE).toShort(), n.state.rightY)
        assertEquals(ControllerState.DPAD_RIGHT, n.state.buttons)
        // The L2 key (BUTTON_L1 here), down from the start of the pull, changes nothing of how far it is pulled.
        n.onKey(KeyEvent.KEYCODE_BUTTON_L1, true)
        assertEquals(128, n.state.l2)
    }

    @Test
    fun managerReadsAGenericSonyPadWithItsLayoutAndRereadsOnChange() {
        var layout = ButtonLayout.Generic
        val manager = ControllerManager(FakeInputDevices(genericDualSense())) { layout }.apply { start() }
        assertTrue(manager.onKey(7, GAMEPAD, KeyEvent.KEYCODE_BUTTON_B, true))
        assertTrue(manager.onKey(7, GAMEPAD, KeyEvent.KEYCODE_BUTTON_THUMBL, true))
        assertEquals(ControllerState.CROSS or ControllerState.TOUCHPAD, manager.state.buttons)
        assertFalse(manager.onKey(7, GAMEPAD, KeyEvent.KEYCODE_BUTTON_THUMBR, true)) // Mute
        assertEquals(ButtonLayout.Generic, manager.layoutOf(manager.controllers.value.single()))

        layout = ButtonLayout.Android
        manager.layoutsChanged()
        assertTrue(manager.state.isIdle) // released, nothing stays held under the old layout
        manager.onKey(7, GAMEPAD, KeyEvent.KEYCODE_BUTTON_B, true)
        assertEquals(ControllerState.MOON, manager.state.buttons)
    }
}
