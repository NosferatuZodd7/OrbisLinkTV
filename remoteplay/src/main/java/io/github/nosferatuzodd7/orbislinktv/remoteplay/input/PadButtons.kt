// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.input

import android.view.KeyEvent

/**
 * Which key codes a Sony pad's buttons arrive as.
 * - [Android]: AOSP's Sony key layouts (Vendor_054c_Product_*.kl): Cross = BUTTON_A, Circle = BUTTON_B, as chiaki-ng's
 *   Android client assumes. Every non-Sony pad is read this way too.
 * - [Generic]: no Sony key layout applies (e.g. a DualSense before Android 12, or without the kernel's
 *   hid-playstation driver): generic hid-input gives HID button n the scan code 303 + n, and Generic.kl names them in
 *   order, so Square = BUTTON_A, Cross = BUTTON_B, Circle = BUTTON_C and so on (table in [padButton]).
 */
enum class ButtonLayout { Android, Generic }

/** The user's choice for Sony pads; [Auto] is the pad's own calibration, or a guess until it is calibrated. */
enum class LayoutChoice { Auto, Android, Generic }

/** A PlayStation pad button and its chiaki bit; L2 and R2 are triggers (bit 0, the normalizer sends 255). */
enum class PadButton(val bit: Int) {
    Cross(ControllerState.CROSS), Circle(ControllerState.MOON), Square(ControllerState.BOX), Triangle(ControllerState.PYRAMID),
    L1(ControllerState.L1), R1(ControllerState.R1), L2(0), R2(0),
    Create(ControllerState.SHARE), Options(ControllerState.OPTIONS), L3(ControllerState.L3), R3(ControllerState.R3),
    PS(ControllerState.PS), Touchpad(ControllerState.TOUCHPAD),
    DpadUp(ControllerState.DPAD_UP), DpadDown(ControllerState.DPAD_DOWN), DpadLeft(ControllerState.DPAD_LEFT), DpadRight(ControllerState.DPAD_RIGHT),
}

/**
 * The pad button behind [keyCode] in [layout], or null for keys that are not one. The D-pad also comes as DPAD keys
 * on some controllers (the hat is read in [InputNormalizer.onMotion]).
 *
 * Generic: DualSense HID button usages 1..14 are Square, Cross, Circle, Triangle, L1, R1, L2, R2, Create, Options, L3,
 * R3, PS, touchpad click (hid-playstation.c bit order); 15 is Mute (USB only), not a console button. In the Android
 * layout the touchpad click is not on the gamepad's keys: it comes from the touchpad's own device
 * ([ControllerManager.onTouchpad]) or from Create then Options ([TouchpadCombo]).
 */
fun padButton(keyCode: Int, layout: ButtonLayout): PadButton? = when (keyCode) {
    KeyEvent.KEYCODE_DPAD_UP -> PadButton.DpadUp
    KeyEvent.KEYCODE_DPAD_DOWN -> PadButton.DpadDown
    KeyEvent.KEYCODE_DPAD_LEFT -> PadButton.DpadLeft
    KeyEvent.KEYCODE_DPAD_RIGHT -> PadButton.DpadRight
    else -> when (layout) {
        ButtonLayout.Android -> when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> PadButton.Cross
            KeyEvent.KEYCODE_BUTTON_B -> PadButton.Circle
            KeyEvent.KEYCODE_BUTTON_X -> PadButton.Square
            KeyEvent.KEYCODE_BUTTON_Y -> PadButton.Triangle
            KeyEvent.KEYCODE_BUTTON_L1 -> PadButton.L1
            KeyEvent.KEYCODE_BUTTON_R1 -> PadButton.R1
            KeyEvent.KEYCODE_BUTTON_L2 -> PadButton.L2
            KeyEvent.KEYCODE_BUTTON_R2 -> PadButton.R2
            KeyEvent.KEYCODE_BUTTON_SELECT -> PadButton.Create
            KeyEvent.KEYCODE_BUTTON_START -> PadButton.Options
            KeyEvent.KEYCODE_BUTTON_THUMBL -> PadButton.L3
            KeyEvent.KEYCODE_BUTTON_THUMBR -> PadButton.R3
            KeyEvent.KEYCODE_BUTTON_MODE -> PadButton.PS
            else -> null
        }
        ButtonLayout.Generic -> when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> PadButton.Square
            KeyEvent.KEYCODE_BUTTON_B -> PadButton.Cross
            KeyEvent.KEYCODE_BUTTON_C -> PadButton.Circle
            KeyEvent.KEYCODE_BUTTON_X -> PadButton.Triangle
            KeyEvent.KEYCODE_BUTTON_Y -> PadButton.L1
            KeyEvent.KEYCODE_BUTTON_Z -> PadButton.R1
            KeyEvent.KEYCODE_BUTTON_L1 -> PadButton.L2
            KeyEvent.KEYCODE_BUTTON_R1 -> PadButton.R2
            KeyEvent.KEYCODE_BUTTON_L2 -> PadButton.Create
            KeyEvent.KEYCODE_BUTTON_R2 -> PadButton.Options
            KeyEvent.KEYCODE_BUTTON_SELECT -> PadButton.L3
            KeyEvent.KEYCODE_BUTTON_START -> PadButton.R3
            KeyEvent.KEYCODE_BUTTON_MODE -> PadButton.PS
            KeyEvent.KEYCODE_BUTTON_THUMBL -> PadButton.Touchpad
            else -> null // BUTTON_THUMBR is Mute
        }
    }
}

/** The layout [pad] is read with: non-Sony pads always Android; Sony pads by [choice], Auto = [calibrated] or the guess. */
fun resolveLayout(pad: GamepadInfo, choice: LayoutChoice, calibrated: ButtonLayout?): ButtonLayout = when {
    !pad.isSony || choice == LayoutChoice.Android -> ButtonLayout.Android
    choice == LayoutChoice.Generic -> ButtonLayout.Generic
    else -> calibrated ?: if (pad.guessGeneric) ButtonLayout.Generic else ButtonLayout.Android
}

/**
 * The layout from two presses the user was asked for, Cross then Circle; null when they match neither layout (a
 * wrong button), so a stray press never stores a wrong layout. Not from scan codes: they differ between drivers.
 */
fun calibratedLayout(cross: Int, circle: Int): ButtonLayout? = when {
    cross == KeyEvent.KEYCODE_BUTTON_A && circle == KeyEvent.KEYCODE_BUTTON_B -> ButtonLayout.Android
    cross == KeyEvent.KEYCODE_BUTTON_B && circle == KeyEvent.KEYCODE_BUTTON_C -> ButtonLayout.Generic
    else -> null
}
