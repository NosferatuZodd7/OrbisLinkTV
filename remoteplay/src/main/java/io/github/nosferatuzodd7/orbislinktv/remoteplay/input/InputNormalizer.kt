// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.input

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** An axis' range as `InputDevice.getMotionRange(axis)` reports it. */
data class AxisRange(val min: Float, val max: Float) {
    /** [value] scaled to 0..1 over this range: a trigger resting at -1 (an old-kernel DS4 on AXIS_RX) reads 0. */
    fun unit(value: Float) = if (max > min) ((value - min) / (max - min)).coerceIn(0f, 1f) else 0f
}

/**
 * Which axes carry the sticks, triggers and hat on one device, decided once from the axes it reports. Android drivers
 * differ: triggers come as AXIS_LTRIGGER/RTRIGGER, as AXIS_BRAKE/GAS, or, without either, on one of the Z/RZ and RX/RY
 * pairs, the other being the right stick. A trigger pair is the one whose range starts at 0 or above; a stick is
 * centred on 0. Derived from the ranges only, never from the device name; not checked on real hardware yet.
 */
class AxisLayout private constructor(
    val leftTrigger: Pair<Int, AxisRange>?,
    val rightTrigger: Pair<Int, AxisRange>?,
    val rightStick: Pair<Int, Int>?,
    val hasLeftStick: Boolean,
    val hasHat: Boolean,
) {
    val hasAnalogTriggers get() = leftTrigger != null && rightTrigger != null

    companion object {
        fun from(ranges: Map<Int, AxisRange>): AxisLayout {
            fun pair(a: Int, b: Int) = ranges[a]?.let { ra -> ranges[b]?.let { rb -> (a to ra) to (b to rb) } }
            fun isTriggerPair(a: Int, b: Int) = pair(a, b)?.let { (x, y) -> x.second.min >= 0f && y.second.min >= 0f } == true
            val triggers = pair(MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_RTRIGGER)
                ?: pair(MotionEvent.AXIS_BRAKE, MotionEvent.AXIS_GAS)
                ?: when {
                    isTriggerPair(MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ) && pair(MotionEvent.AXIS_RX, MotionEvent.AXIS_RY) != null ->
                        pair(MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ)
                    isTriggerPair(MotionEvent.AXIS_RX, MotionEvent.AXIS_RY) && pair(MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ) != null ->
                        pair(MotionEvent.AXIS_RX, MotionEvent.AXIS_RY)
                    else -> null
                }
            val triggerAxes = setOfNotNull(triggers?.first?.first, triggers?.second?.first)
            val rightStick = listOf(MotionEvent.AXIS_Z to MotionEvent.AXIS_RZ, MotionEvent.AXIS_RX to MotionEvent.AXIS_RY)
                .firstOrNull { (x, y) -> x in ranges && y in ranges && x !in triggerAxes && y !in triggerAxes }
            return AxisLayout(
                leftTrigger = triggers?.first,
                rightTrigger = triggers?.second,
                rightStick = rightStick,
                hasLeftStick = MotionEvent.AXIS_X in ranges && MotionEvent.AXIS_Y in ranges,
                hasHat = MotionEvent.AXIS_HAT_X in ranges && MotionEvent.AXIS_HAT_Y in ranges,
            )
        }
    }
}

/**
 * Turns one gamepad's key and motion events into a [ControllerState]. Keys, hat and axes are kept apart and combined
 * on read, so releasing a D-pad key never clears a hat direction that is still held, and analog values are kept as
 * they come (only the sticks get a radial dead zone).
 */
class InputNormalizer(private val layout: AxisLayout, private val stickDeadZone: Float = DEFAULT_STICK_DEAD_ZONE) {
    private var keyButtons = 0
    private var hatButtons = 0
    private var keyL2 = false
    private var keyR2 = false
    private var analogL2 = 0
    private var analogR2 = 0
    private var left = 0.toShort() to 0.toShort()
    private var right = 0.toShort() to 0.toShort()

    val state: ControllerState
        get() = ControllerState(
            buttons = keyButtons or hatButtons,
            l2 = if (keyL2) 255 else analogL2,
            r2 = if (keyR2) 255 else analogR2,
            leftX = left.first, leftY = left.second, rightX = right.first, rightY = right.second,
        )

    /** Returns false for keys a gamepad does not send to the console. */
    fun onKey(keyCode: Int, down: Boolean): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_L2 -> keyL2 = down
            KeyEvent.KEYCODE_BUTTON_R2 -> keyR2 = down
            else -> {
                val bit = buttonFor(keyCode) ?: return false
                keyButtons = if (down) keyButtons or bit else keyButtons and bit.inv()
            }
        }
        return true
    }

    /** Reads every axis of a motion event through [axis] (`MotionEvent.getAxisValue`). */
    fun onMotion(axis: (Int) -> Float) {
        if (layout.hasLeftStick) left = stick(axis(MotionEvent.AXIS_X), axis(MotionEvent.AXIS_Y))
        layout.rightStick?.let { (x, y) -> right = stick(axis(x), axis(y)) }
        layout.leftTrigger?.let { (id, range) -> analogL2 = (range.unit(axis(id)) * 255).roundToInt() }
        layout.rightTrigger?.let { (id, range) -> analogR2 = (range.unit(axis(id)) * 255).roundToInt() }
        if (layout.hasHat) {
            val x = axis(MotionEvent.AXIS_HAT_X)
            val y = axis(MotionEvent.AXIS_HAT_Y)
            hatButtons = (if (x < -HAT_THRESHOLD) ControllerState.DPAD_LEFT else 0) or
                (if (x > HAT_THRESHOLD) ControllerState.DPAD_RIGHT else 0) or
                (if (y < -HAT_THRESHOLD) ControllerState.DPAD_UP else 0) or
                (if (y > HAT_THRESHOLD) ControllerState.DPAD_DOWN else 0)
        }
    }

    /** Everything released: the controller went away, or the stream paused. */
    fun release() {
        keyButtons = 0; hatButtons = 0; keyL2 = false; keyR2 = false; analogL2 = 0; analogR2 = 0
        left = 0.toShort() to 0.toShort(); right = left
    }

    // Radial dead zone: the stick's distance from the centre is rescaled from [deadZone, 1] to [0, 1], keeping its
    // direction, so small diagonals are not snapped to an axis as a per-axis dead zone would.
    private fun stick(x: Float, y: Float): Pair<Short, Short> {
        val magnitude = hypot(x, y)
        if (magnitude <= stickDeadZone) return 0.toShort() to 0.toShort()
        val scale = min(1f, (magnitude - stickDeadZone) / (1f - stickDeadZone)) / magnitude
        return toShort(x * scale) to toShort(y * scale)
    }

    companion object {
        const val DEFAULT_STICK_DEAD_ZONE = 0.10f
        private const val HAT_THRESHOLD = 0.5f

        private fun toShort(value: Float) = (value * Short.MAX_VALUE).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

        /**
         * Android key codes to chiaki buttons: the mapping chiaki-ng's own Android client uses
         * (third-party/chiaki-ng/android/app/src/main/java/com/metallic/chiaki/session/StreamInput.kt), which follows
         * the keys AOSP's Sony key layouts emit for a DS4/DualSense (Cross = BUTTON_A, Circle = BUTTON_B, Square =
         * BUTTON_X, Triangle = BUTTON_Y, Share/Create = BUTTON_SELECT, Options = BUTTON_START, PS = BUTTON_MODE).
         * The D-pad also comes as DPAD keys on some controllers, so those count too (chiaki-ng only reads the hat).
         *
         * The touchpad click is not mapped: its key in AOSP's Vendor_054c_Product_*.kl could not be checked from this
         * build environment (the AOSP source host is not reachable), and guessing would send a wrong button. It is
         * shown as unavailable until verified on a real controller.
         */
        fun buttonFor(keyCode: Int): Int? = when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> ControllerState.CROSS
            KeyEvent.KEYCODE_BUTTON_B -> ControllerState.MOON
            KeyEvent.KEYCODE_BUTTON_X -> ControllerState.BOX
            KeyEvent.KEYCODE_BUTTON_Y -> ControllerState.PYRAMID
            KeyEvent.KEYCODE_BUTTON_L1 -> ControllerState.L1
            KeyEvent.KEYCODE_BUTTON_R1 -> ControllerState.R1
            KeyEvent.KEYCODE_BUTTON_THUMBL -> ControllerState.L3
            KeyEvent.KEYCODE_BUTTON_THUMBR -> ControllerState.R3
            KeyEvent.KEYCODE_BUTTON_SELECT -> ControllerState.SHARE
            KeyEvent.KEYCODE_BUTTON_START -> ControllerState.OPTIONS
            KeyEvent.KEYCODE_BUTTON_MODE -> ControllerState.PS
            KeyEvent.KEYCODE_DPAD_LEFT -> ControllerState.DPAD_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> ControllerState.DPAD_RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> ControllerState.DPAD_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> ControllerState.DPAD_DOWN
            else -> null
        }

        /**
         * Only gamepads and joysticks drive gameplay. A TV remote (SOURCE_DPAD/SOURCE_KEYBOARD without either) never
         * does, even during a stream: its keys stay with the UI (Back opens the stream menu).
         */
        fun isGamepadSource(source: Int) =
            source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
                source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK
    }
}
