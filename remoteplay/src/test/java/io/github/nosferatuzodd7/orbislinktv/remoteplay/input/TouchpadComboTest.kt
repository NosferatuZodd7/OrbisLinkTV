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
    fun theOverlaysTwoClicksLandOnTheirHalves() {
        val left = ControllerState.touchpadClick(left = true)
        val right = ControllerState.touchpadClick(left = false)
        assertEquals(TOUCHPAD, left.buttons)
        assertEquals(TOUCHPAD, right.buttons)
        assertTrue(left.touch!!.isLeft)
        assertFalse(right.touch!!.isLeft)
    }

    @Test
    fun aDevicePositionMapsThroughItsMotionRangesOntoTheTouchpad() {
        // A fake range like hid-playstation's DualSense touchpad: x 0..1919, y 0..1079.
        assertEquals(ControllerState.Touch(0, 0), touchpadPoint(0f, 0f, 1919f, 0f, 0f, 1079f))
        assertEquals(ControllerState.Touch(1919, 941), touchpadPoint(1919f, 0f, 1919f, 1079f, 0f, 1079f))
        val right = touchpadPoint(1500f, 0f, 1919f, 540f, 0f, 1079f)!!
        assertFalse(right.isLeft)
        assertEquals(470, right.y)
        assertTrue(touchpadPoint(-10f, -100f, 100f, 0f, -1f, 1f)!!.isLeft) // ranges need not start at 0
        assertEquals(ControllerState.Touch(1919, 0), touchpadPoint(5000f, 0f, 1919f, -5f, 0f, 1079f)) // clamped
    }

    @Test
    fun noRangeOrPositionIsNoPoint() {
        assertEquals(null, touchpadPoint(10f, 0f, 0f, 10f, 0f, 100f))
        assertEquals(null, touchpadPoint(Float.NaN, 0f, 100f, 10f, 0f, 100f))
    }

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

    @Test
    fun onlyATouchpadSourceIsACapturedTouchpad() {
        assertTrue(isCapturedTouchpad(InputDevice.SOURCE_TOUCHPAD))
        assertFalse(isCapturedTouchpad(InputDevice.SOURCE_MOUSE_RELATIVE)) // a captured mouse or air mouse
        assertFalse(isCapturedTouchpad(InputDevice.SOURCE_MOUSE)) // the cursor, without capture
        assertFalse(isCapturedTouchpad(InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK))
    }

    @Test
    fun aCapturedFingerPicksItsSideNotTheCursors() {
        // A DualSense touchpad as hid-playstation reports it once captured: X 0..1919, Y 0..1079.
        fun side(x: Float) = touchpadPoint(x, 0f, 1919f, 540f, 0f, 1079f)!!.isLeft
        assertTrue(side(200f))
        assertTrue(side(950f))
        assertFalse(side(1000f))
        assertFalse(side(1800f))
        assertEquals(941, touchpadPoint(0f, 0f, 1919f, 1079f, 0f, 1079f)!!.y) // Y is scaled onto the DS4 pad
    }
}
