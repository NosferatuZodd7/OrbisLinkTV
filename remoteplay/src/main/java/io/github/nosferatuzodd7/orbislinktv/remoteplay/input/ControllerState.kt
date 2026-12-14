// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.input

import kotlin.math.max

/**
 * One normalized controller snapshot. It is the only mapping owner between Android input and the console: every field
 * maps 1:1 to chiaki's `ChiakiControllerState` (third-party/chiaki-ng/lib/include/chiaki/controller.h) and goes to
 * `chiaki_session_set_controller_state` unchanged (session.c in :remoteplay's cpp).
 *
 * - [buttons]: bitmask of the `CHIAKI_CONTROLLER_BUTTON_*` values below;
 * - [l2], [r2]: `l2_state`/`r2_state`, 0 (released) to 255 (fully pressed);
 * - sticks: `left_x`..`right_y`, -32768..32767, Android's orientation (x right +, y down +), as chiaki-ng's own Android
 *   client passes `AXIS_X`/`AXIS_Y` (android/.../session/StreamInput.kt).
 * - [touch]: one finger on the touchpad (chiaki's `touches`, DS4 touchpad space), or none. A touchpad click always
 *   carries one ([withClickTouch]): PS2 classics on the PS4 read a click on the left half as Select and on the right
 *   half as Start, and ignore a click with no finger.
 * Gyro, accelerometer and orientation stay at chiaki's idle values (not exposed by Android, D10).
 */
data class ControllerState(
    val buttons: Int = 0,
    val l2: Int = 0,
    val r2: Int = 0,
    val leftX: Short = 0,
    val leftY: Short = 0,
    val rightX: Short = 0,
    val rightY: Short = 0,
    val touch: Touch? = null,
) {
    /** A finger on the DS4 touchpad: [x] 0..[TOUCHPAD_MAX_X], [y] 0..[TOUCHPAD_MAX_Y]. */
    data class Touch(val x: Int, val y: Int) {
        init {
            require(x in 0..TOUCHPAD_MAX_X && y in 0..TOUCHPAD_MAX_Y) { "touch outside the touchpad" }
        }

        val isLeft get() = x < (TOUCHPAD_MAX_X + 1) / 2
    }

    init {
        require(l2 in 0..255 && r2 in 0..255) { "triggers are 0..255" }
        require(buttons and ALL_BUTTONS.inv() == 0) { "unknown button bits" }
    }

    fun isPressed(button: Int) = buttons and button != 0

    val isIdle get() = this == IDLE

    /** With the touchpad clicked, the finger defaults to the right half (Start in PS2 classics); without, no finger. */
    fun withClickTouch() = copy(touch = if (isPressed(TOUCHPAD)) touch ?: TOUCH_RIGHT else null)

    /**
     * Two controllers driving one session (chiaki's `chiaki_controller_state_or`): buttons OR-ed, the stronger trigger,
     * each stick from the controller that pushes it further.
     */
    infix fun or(other: ControllerState) = ControllerState(
        buttons = buttons or other.buttons,
        l2 = max(l2, other.l2),
        r2 = max(r2, other.r2),
        leftX = stronger(leftX, other.leftX),
        leftY = stronger(leftY, other.leftY),
        rightX = stronger(rightX, other.rightX),
        rightY = stronger(rightY, other.rightY),
        touch = touch ?: other.touch,
    )

    companion object {
        // CHIAKI_CONTROLLER_BUTTON_* (controller.h); the values must not change.
        const val CROSS = 1 shl 0
        const val MOON = 1 shl 1 // Circle
        const val BOX = 1 shl 2 // Square
        const val PYRAMID = 1 shl 3 // Triangle
        const val DPAD_LEFT = 1 shl 4
        const val DPAD_RIGHT = 1 shl 5
        const val DPAD_UP = 1 shl 6
        const val DPAD_DOWN = 1 shl 7
        const val L1 = 1 shl 8
        const val R1 = 1 shl 9
        const val L3 = 1 shl 10
        const val R3 = 1 shl 11
        const val OPTIONS = 1 shl 12
        const val SHARE = 1 shl 13
        const val TOUCHPAD = 1 shl 14
        const val PS = 1 shl 15
        const val ALL_BUTTONS = (1 shl 16) - 1
        const val DPAD = DPAD_LEFT or DPAD_RIGHT or DPAD_UP or DPAD_DOWN

        val IDLE = ControllerState()

        // chiaki-ng's PS_TOUCHPAD_MAX_X/Y: the DS4 touchpad is 1920 x 942.
        const val TOUCHPAD_MAX_X = 1919
        const val TOUCHPAD_MAX_Y = 941
        val TOUCH_LEFT = Touch(480, 470)
        val TOUCH_RIGHT = Touch(1440, 470)

        /** A touchpad click on one half: left is Select and right is Start in PS2 classics. */
        fun touchpadClick(left: Boolean) = ControllerState(buttons = TOUCHPAD, touch = if (left) TOUCH_LEFT else TOUCH_RIGHT)

        private fun stronger(a: Short, b: Short): Short = if (kotlin.math.abs(a.toInt()) >= kotlin.math.abs(b.toInt())) a else b
    }
}
