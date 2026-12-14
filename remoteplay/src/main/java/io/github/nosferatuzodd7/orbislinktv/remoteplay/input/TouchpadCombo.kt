// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.input

import android.view.InputDevice

/**
 * The touchpad click from the pad's own buttons, for drivers that give no touchpad (Android's Sony layout, older
 * kernels): Create held, then Options pressed. While both stay held the console gets the touchpad instead of the two;
 * once either is released the click ends, and the other is kept back until it is released too, so it never arrives
 * as a press of its own. Options first, then Create, stays the stream menu's chord ([apply] leaves both bits).
 */
class TouchpadCombo {
    private var previous = 0
    private var clicking = false
    private var keptBack = 0

    /** The merged buttons as pressed now ([ControllerState.buttons]) to the buttons the console gets. */
    fun apply(buttons: Int): Int {
        val both = buttons and PAIR == PAIR
        if (!clicking && both && previous and PAIR == ControllerState.SHARE) clicking = true
        previous = buttons
        if (clicking) {
            if (both) return buttons and PAIR.inv() or ControllerState.TOUCHPAD
            clicking = false
            keptBack = buttons and PAIR
        }
        keptBack = keptBack and buttons
        return buttons and keptBack.inv()
    }

    private companion object {
        const val PAIR = ControllerState.SHARE or ControllerState.OPTIONS
    }
}

/**
 * Whether an input device is a Sony pad's touchpad: with hid-playstation (and hid-sony) it is a device of its own,
 * vendor 054c, a touchpad or mouse source, whose click arrives as BUTTON_PRIMARY. A TV remote's pointer or any other
 * mouse is never one.
 */
fun isSonyTouchpad(vendorId: Int, sources: Int): Boolean =
    vendorId == ControllerProfile.SONY_VENDOR_ID &&
        (sources and InputDevice.SOURCE_TOUCHPAD == InputDevice.SOURCE_TOUCHPAD || sources and InputDevice.SOURCE_MOUSE == InputDevice.SOURCE_MOUSE)
