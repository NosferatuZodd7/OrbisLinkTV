// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.input

import android.view.InputDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val CREATE = ControllerState.SHARE
private const val OPTIONS = ControllerState.OPTIONS
private const val TOUCHPAD = ControllerState.TOUCHPAD
private const val CROSS = ControllerState.CROSS

class TouchpadComboTest {
    private val combo = TouchpadCombo()

    @Test
    fun createThenOptionsIsTheTouchpadAloneUntilOptionsIsReleased() {
        assertEquals(CREATE, combo.apply(CREATE))
        assertEquals(TOUCHPAD, combo.apply(CREATE or OPTIONS))
        assertEquals(TOUCHPAD or CROSS, combo.apply(CREATE or OPTIONS or CROSS)) // other buttons pass
        assertEquals(0, combo.apply(CREATE)) // Options up: the click ends, Create is kept back...
        assertEquals(0, combo.apply(0)) // ...until it is released too
        assertEquals(CREATE, combo.apply(CREATE)) // a new press is a press
    }

    @Test
    fun releasingCreateFirstKeepsOptionsBack() {
        combo.apply(CREATE)
        assertEquals(TOUCHPAD, combo.apply(CREATE or OPTIONS))
        assertEquals(0, combo.apply(OPTIONS))
        assertEquals(CROSS, combo.apply(OPTIONS or CROSS))
        assertEquals(0, combo.apply(0))
        assertEquals(OPTIONS, combo.apply(OPTIONS))
    }

    @Test
    fun optionsThenCreateStaysBothTheMenuChord() {
        assertEquals(OPTIONS, combo.apply(OPTIONS))
        assertEquals(OPTIONS or CREATE, combo.apply(OPTIONS or CREATE))
        assertEquals(CREATE, combo.apply(CREATE))
    }

    @Test
    fun bothInOneEventIsNotTheCombo() {
        assertEquals(CREATE or OPTIONS, combo.apply(CREATE or OPTIONS))
    }

    @Test
    fun onlyASonyTouchpadOrMouseIsTheSonyTouchpad() {
        assertTrue(isSonyTouchpad(0x054C, InputDevice.SOURCE_TOUCHPAD))
        assertTrue(isSonyTouchpad(0x054C, InputDevice.SOURCE_MOUSE or InputDevice.SOURCE_KEYBOARD))
        assertFalse(isSonyTouchpad(0x054C, InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK)) // the pad itself
        assertFalse(isSonyTouchpad(0x2717, InputDevice.SOURCE_MOUSE or InputDevice.SOURCE_DPAD)) // a TV remote's pointer
        assertFalse(isSonyTouchpad(0x046D, InputDevice.SOURCE_TOUCHPAD)) // another vendor's touchpad
    }
}
