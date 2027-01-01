// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.input

import android.view.InputDevice
import android.view.MotionEvent
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** An axis' range as `InputDevice.getMotionRange(axis)` reports it, with the dead zone its driver gives it ([flat]; 0: none). */
data class AxisRange(val min: Float, val max: Float, val flat: Float = 0f) {
    /** [value] scaled to 0..1 over this range: a trigger resting at -1 (an old-kernel DS4 on AXIS_RX) reads 0. */
    fun unit(value: Float) = if (max > min) ((value - min) / (max - min)).coerceIn(0f, 1f) else 0f
}

/**
 * Which axes carry the sticks, triggers and hat on one device, decided once from the axes it reports. Android drivers
 * differ: triggers come as AXIS_LTRIGGER/RTRIGGER, as AXIS_BRAKE/GAS, or, without either, on one of the Z/RZ and RX/RY
 * pairs, the other being the right stick. A trigger pair is the one whose range starts at 0 or above; a stick is
 * centred on 0. With no key layout of its own (Generic.kl) Android centres all four on 0, and a trigger there rests at
 * -1, a stick held to one side: the kernel's gamepad drivers (xpad, hid-playstation) have the triggers on Z/RZ, and
 * either give a dead zone to the sticks alone or are a Sony pad's ([from]'s `sonyDriver`). Any other pad centred on both
 * pairs keeps its right stick on Z/RZ, as HID has it. Derived from the ranges, never from the device name; not checked
 * on real hardware yet.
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
        fun from(ranges: Map<Int, AxisRange>, sonyGeneric: Boolean = false, sonyDriver: Boolean = false): AxisLayout {
            fun pair(a: Int, b: Int) = ranges[a]?.let { ra -> ranges[b]?.let { rb -> (a to ra) to (b to rb) } }
            fun isTriggerPair(a: Int, b: Int) = pair(a, b)?.let { (x, y) -> x.second.min >= 0f && y.second.min >= 0f } == true
            fun hasDeadZone(a: Int, b: Int) = pair(a, b)?.let { (x, y) -> x.second.flat > 0f && y.second.flat > 0f } == true
            fun hasNone(a: Int, b: Int) = pair(a, b)?.let { (x, y) -> x.second.flat == 0f && y.second.flat == 0f } == true
            val triggers = pair(MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_RTRIGGER)
                ?: pair(MotionEvent.AXIS_BRAKE, MotionEvent.AXIS_GAS)
                ?: when {
                    sonyGeneric && pair(MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ) != null -> pair(MotionEvent.AXIS_RX, MotionEvent.AXIS_RY)
                    isTriggerPair(MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ) && pair(MotionEvent.AXIS_RX, MotionEvent.AXIS_RY) != null ->
                        pair(MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ)
                    isTriggerPair(MotionEvent.AXIS_RX, MotionEvent.AXIS_RY) && pair(MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ) != null ->
                        pair(MotionEvent.AXIS_RX, MotionEvent.AXIS_RY)
                    hasNone(MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ) && (hasDeadZone(MotionEvent.AXIS_RX, MotionEvent.AXIS_RY) || (sonyDriver && hasNone(MotionEvent.AXIS_RX, MotionEvent.AXIS_RY))) ->
                        pair(MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ)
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
class InputNormalizer(
    private val layout: AxisLayout,
    private val buttons: ButtonLayout = ButtonLayout.Android,
    private val stickDeadZone: Float = DEFAULT_STICK_DEAD_ZONE,
) {
    private var keyButtons = 0
    private var hatButtons = 0
    private var keyL2 = false
    private var keyR2 = false
    private var analogL2 = 0
    private var analogR2 = 0
    private val movedTriggers = mutableSetOf<Int>()

    /**
     * Whether a trigger is read by its key alone, by its axis (null: it has none). A pad with both has the key down from
     * the start of the pull, and Android tells it before the axis: until one is known it says nothing.
     */
    private val readByKey = mutableMapOf<Int?, Boolean>(null to true)
    private var left = 0.toShort() to 0.toShort()
    private var right = 0.toShort() to 0.toShort()

    val state: ControllerState
        get() = ControllerState(
            buttons = keyButtons or hatButtons,
            l2 = if (keyL2 && readByKey[layout.leftTrigger?.first] == true) 255 else analogL2,
            r2 = if (keyR2 && readByKey[layout.rightTrigger?.first] == true) 255 else analogR2,
            leftX = left.first, leftY = left.second, rightX = right.first, rightY = right.second,
        )

    /** Returns false for keys a gamepad does not send to the console. */
    fun onKey(keyCode: Int, down: Boolean): Boolean {
        when (val button = padButton(keyCode, buttons) ?: return false) {
            PadButton.L2 -> { if (keyL2) stillAfterKey(layout.leftTrigger); keyL2 = down }
            PadButton.R2 -> { if (keyR2) stillAfterKey(layout.rightTrigger); keyR2 = down }
            else -> keyButtons = if (down) keyButtons or button.bit else keyButtons and button.bit.inv()
        }
        return true
    }

    /** Reads every axis of a motion event through [axis] (`MotionEvent.getAxisValue`). */
    fun onMotion(axis: (Int) -> Float) {
        if (layout.hasLeftStick) left = stick(axis(MotionEvent.AXIS_X), axis(MotionEvent.AXIS_Y))
        layout.rightStick?.let { (x, y) -> right = stick(axis(x), axis(y)) }
        layout.leftTrigger?.let { (id, range) -> analogL2 = trigger(id, range, axis(id)) }
        layout.rightTrigger?.let { (id, range) -> analogR2 = trigger(id, range, axis(id)) }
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

    /** Its key was down and now repeats or goes up: an axis that had something to say would have said it by now. */
    private fun stillAfterKey(trigger: Pair<Int, AxisRange>?) {
        readByKey.putIfAbsent(trigger?.first, true)
    }

    // Android gives 0 for an axis until it first moves, which is half way for a trigger that rests at -1.
    private fun trigger(id: Int, range: AxisRange, value: Float): Int {
        if (value != 0f) movedTriggers += id
        val pull = if (id in movedTriggers) (range.unit(value) * 255).roundToInt() else 0
        if (pull > NOISE) readByKey[id] = false
        return pull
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
        private const val NOISE = 25 // of 255: an axis that says no more may be a dead one

        private fun toShort(value: Float) = (value * Short.MAX_VALUE).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

        /**
         * Only gamepads and joysticks drive gameplay. A TV remote (SOURCE_DPAD/SOURCE_KEYBOARD without either) never
         * does, even during a stream: its keys stay with the UI (Back opens the stream menu).
         */
        fun isGamepadSource(source: Int) =
            source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
                source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK

        /**
         * Whether a device listed as a gamepad source is a controller. Seen on a Mi Box: its remote ("Consumer Control")
         * and "virtual-search" claim a gamepad source from their key maps; they have no stick and no face buttons.
         */
        fun isController(sources: Int, hasStick: Boolean, hasFaceButtons: Boolean) =
            isGamepadSource(sources) && (hasStick || hasFaceButtons)
    }
}
