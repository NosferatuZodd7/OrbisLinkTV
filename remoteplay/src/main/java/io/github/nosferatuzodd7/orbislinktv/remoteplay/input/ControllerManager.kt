// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.input

import android.content.Context
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A connected gamepad, as read once from its `InputDevice`: plain data, so tests build it without a device. */
data class GamepadInfo(
    val id: Int,
    val name: String,
    val profile: ControllerProfile,
    val axes: Map<Int, AxisRange>,
    /** The device has at least one vibrator the app can drive. */
    val hasRumble: Boolean,
    /** `InputDevice.getDescriptor`: stable across reconnects. Kept only in private storage, never logged. */
    val descriptor: String = "",
    /** The device has KEYCODE_BUTTON_C, which only Generic.kl gives a Sony pad: the [ButtonLayout.Generic] guess. */
    val guessGeneric: Boolean = false,
) {
    val isSony get() = profile.vendorId == ControllerProfile.SONY_VENDOR_ID

    /** Sticks, triggers and hat when the buttons are read as [buttons]. */
    fun axisLayout(buttons: ButtonLayout) =
        AxisLayout.from(axes, sonyGeneric = isSony && buttons == ButtonLayout.Generic, sonyDriver = isSony && !guessGeneric)
}

/** The input devices of the system, behind an interface so [ControllerManager] runs on the JVM. */
interface InputDeviceSource {
    fun deviceIds(): IntArray

    /** The device as a gamepad, or null when it is not one (a TV remote, a keyboard, or already gone). */
    fun gamepad(id: Int): GamepadInfo?

    fun setListener(listener: InputManager.InputDeviceListener?)

    /** Drives the device's motors: [left] low-frequency, [right] high-frequency, 0..255; both 0 stops. */
    fun rumble(id: Int, left: Int, right: Int)

    /** The device is a Sony pad's touchpad ([isSonyTouchpad]). */
    fun isSonyTouchpad(id: Int): Boolean = false
}

/**
 * Tracks the connected gamepads (InputManager add/remove/change) and their input. Several gamepads drive one session
 * together ([ControllerState.or]). A gamepad that disconnects has every input released at once, so nothing stays
 * pressed on the console. Call everything from the main thread, where input events arrive.
 */
class ControllerManager(
    private val source: InputDeviceSource,
    /** The button layout each gamepad is read with ([resolveLayout]); call [layoutsChanged] when its answer changes. */
    private val layoutOf: (GamepadInfo) -> ButtonLayout = { ButtonLayout.Android },
) {
    private val normalizers = LinkedHashMap<Int, InputNormalizer>()
    private val combo = TouchpadCombo()

    /** The Sony touchpad last used, if its click is held down, and where its finger is (null: none, or not known). */
    private var touchpad: Int? = null
    private var touchpadClicked = false
    private var touchpadTouch: ControllerState.Touch? = null
    private val _controllers = MutableStateFlow<List<GamepadInfo>>(emptyList())

    /** Connected gamepads, in the order they were seen. */
    val controllers: StateFlow<List<GamepadInfo>> = _controllers.asStateFlow()

    /** Called with the merged state each time it changes. */
    var onStateChanged: ((ControllerState) -> Unit)? = null

    /** The merged state of every gamepad. */
    var state: ControllerState = ControllerState.IDLE
        private set

    /** The gamepad that last sent input: rumble goes to it. */
    private var lastActive: Int? = null

    /** The gamepad last made to rumble, until it is stopped: not always the one in use by then. */
    private var rumbling: Int? = null

    private val listener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = refresh()

        override fun onInputDeviceRemoved(deviceId: Int) = refresh()

        // A device can change into, or out of, a gamepad (e.g. a Bluetooth reconnect): re-read it, released.
        override fun onInputDeviceChanged(deviceId: Int) {
            normalizers.remove(deviceId)
            refresh()
        }
    }

    fun start() {
        source.setListener(listener)
        refresh()
    }

    fun stop() {
        source.setListener(null)
        releaseAll()
    }

    /** A key from any device. Returns true when it was a gamepad's game input (the console consumes it). */
    fun onKey(deviceId: Int, source: Int, keyCode: Int, down: Boolean): Boolean {
        if (!InputNormalizer.isGamepadSource(source)) return false
        val normalizer = normalizer(deviceId) ?: return false
        if (!normalizer.onKey(keyCode, down)) return false
        lastActive = deviceId
        publish()
        return true
    }

    /** A joystick motion from any device; [axis] reads `MotionEvent.getAxisValue`. Returns true when consumed. */
    fun onMotion(deviceId: Int, source: Int, axis: (Int) -> Float): Boolean {
        if (!InputNormalizer.isGamepadSource(source)) return false
        val normalizer = normalizer(deviceId) ?: return false
        normalizer.onMotion(axis)
        lastActive = deviceId
        publish()
        return true
    }

    fun onKeyEvent(event: KeyEvent): Boolean {
        val down = when (event.action) {
            KeyEvent.ACTION_DOWN -> true
            KeyEvent.ACTION_UP -> false
            else -> return false
        }
        return onKey(event.deviceId, event.source, event.keyCode, down)
    }

    /**
     * The pad button [event] is, read with its gamepad's layout; a key from anything else (the TV remote, a keyboard,
     * a device not seen yet) is read with the Android table.
     */
    fun buttonOf(event: KeyEvent): PadButton? {
        val pad = if (InputNormalizer.isGamepadSource(event.source)) gamepad(event.deviceId) else null
        return padButton(event.keyCode, pad?.let(layoutOf) ?: ButtonLayout.Android)
    }

    /** The layout [pad] is read with now. */
    fun layoutOf(pad: GamepadInfo): ButtonLayout = layoutOf.invoke(pad)

    /** The layout choice or a calibration changed: every gamepad is released and read again with its new layout. */
    fun layoutsChanged() {
        normalizers.values.forEach(InputNormalizer::release)
        publish()
        normalizers.clear()
    }

    /**
     * A pointer event from any device: only a Sony pad's own touchpad counts (all its events are taken, its click,
     * BUTTON_PRIMARY, is the touchpad button), so a TV remote's or a mouse's pointer is never touched. [touch] is where
     * the finger is ([touchpadPoint]), null with none; a click without one goes to the right half. True when consumed.
     */
    fun onTouchpad(deviceId: Int, clicked: Boolean, touch: ControllerState.Touch? = null): Boolean {
        if (!source.isSonyTouchpad(deviceId)) return false
        touchpad = deviceId
        touchpadClicked = clicked
        touchpadTouch = touch
        publish()
        return true
    }

    fun onMotionEvent(event: MotionEvent): Boolean =
        if (InputNormalizer.isGamepadSource(event.source)) {
            event.action == MotionEvent.ACTION_MOVE && onMotion(event.deviceId, event.source, event::getAxisValue)
        } else {
            val clicked = event.buttonState and MotionEvent.BUTTON_PRIMARY != 0
            onTouchpad(event.deviceId, clicked, if (clicked || event.hasFirstFinger()) event.touchpadPoint() else null)
        }

    /**
     * The finger the event's position is of is on the touchpad after it: a cursor (no capture) says nothing of one. When
     * the first of two lifts, or another comes before it, the touch ends and the next event begins one where the other is.
     * shortcut: one finger, as [ControllerState.touch]; chiaki takes two, for the few games that pinch.
     */
    private fun MotionEvent.hasFirstFinger() = isCapturedTouchpad(source) && when (actionMasked) {
        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_BUTTON_RELEASE -> true
        MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> actionIndex > 0
        else -> false
    }

    private fun MotionEvent.touchpadPoint(): ControllerState.Touch? {
        val xRange = device?.getMotionRange(MotionEvent.AXIS_X, source) ?: return null
        val yRange = device?.getMotionRange(MotionEvent.AXIS_Y, source) ?: return null
        return touchpadPoint(x, xRange.min, xRange.max, y, yRange.min, yRange.max)
    }

    /** Releases every input of every gamepad: the stream paused or ended. */
    fun releaseAll() {
        normalizers.values.forEach(InputNormalizer::release)
        releaseTouchpad()
        publish()
        rumble(0, 0)
    }

    /** Rumble from the console, to the gamepad in use (decision D10: DualSense haptics arrive as DS4 rumble). */
    fun rumble(left: Int, right: Int) {
        val id = if (left > 0 || right > 0) lastActive ?: _controllers.value.firstOrNull { it.hasRumble }?.id else null
        rumbling?.takeIf { it != id }?.let { source.rumble(it, 0, 0) }
        rumbling = id
        if (id != null) source.rumble(id, left.coerceIn(0, 255), right.coerceIn(0, 255))
    }

    private fun gamepad(id: Int) = _controllers.value.firstOrNull { it.id == id } ?: source.gamepad(id)

    private fun normalizer(id: Int): InputNormalizer? = normalizers[id] ?: source.gamepad(id)?.let { info ->
        val buttons = layoutOf(info)
        InputNormalizer(info.axisLayout(buttons), buttons).also {
            normalizers[id] = it
            if (_controllers.value.none { c -> c.id == id }) _controllers.value = _controllers.value + info
        }
    }

    private fun refresh() {
        val all = source.deviceIds().toList()
        if (touchpad !in all) releaseTouchpad()
        val present = all.mapNotNull(source::gamepad)
        val ids = present.map { it.id }.toSet()
        normalizers.keys.retainAll(ids) // a removed gamepad's held inputs go with it
        if (lastActive !in ids) lastActive = null
        _controllers.value = present
        publish()
    }

    private fun releaseTouchpad() {
        touchpad = null
        touchpadClicked = false
        touchpadTouch = null
    }

    private fun publish() {
        val pads = normalizers.values.fold(ControllerState.IDLE) { acc, n -> acc or n.state }
        val click = if (touchpadClicked) ControllerState.TOUCHPAD else 0
        val merged = pads.copy(buttons = combo.apply(pads.buttons) or click, touch = touchpadTouch).withClickTouch()
        if (merged != state) {
            state = merged
            onStateChanged?.invoke(merged)
        }
    }
}

/** [InputDeviceSource] on the platform's InputManager. */
class AndroidInputDevices(context: Context) : InputDeviceSource {
    private val inputManager = context.getSystemService(InputManager::class.java)
    private var listener: InputManager.InputDeviceListener? = null

    override fun deviceIds(): IntArray = inputManager.inputDeviceIds

    override fun gamepad(id: Int): GamepadInfo? {
        val device = inputManager.getInputDevice(id) ?: return null
        if (device.isVirtual) return null
        val axes = device.motionRanges
            .filter { InputNormalizer.isGamepadSource(it.source) }
            .associate { it.axis to AxisRange(it.min, it.max, it.flat) }
        val hasStick = MotionEvent.AXIS_X in axes && MotionEvent.AXIS_Y in axes
        val hasFaceButtons = device.hasKeys(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B).all { it }
        if (!InputNormalizer.isController(device.sources, hasStick, hasFaceButtons)) return null
        return GamepadInfo(
            id, device.name, ControllerProfile.detect(device.vendorId, device.productId), axes, vibrators(device).isNotEmpty(),
            descriptor = device.descriptor,
            guessGeneric = device.hasKeys(KeyEvent.KEYCODE_BUTTON_C)[0],
        )
    }

    override fun isSonyTouchpad(id: Int) =
        inputManager.getInputDevice(id)?.let { !it.isVirtual && isSonyTouchpad(it.vendorId, it.sources) } == true

    override fun setListener(listener: InputManager.InputDeviceListener?) {
        this.listener?.let(inputManager::unregisterInputDeviceListener)
        this.listener = listener
        listener?.let { inputManager.registerInputDeviceListener(it, Handler(Looper.getMainLooper())) }
    }

    override fun rumble(id: Int, left: Int, right: Int) {
        val vibrators = inputManager.getInputDevice(id)?.let(::vibrators).orEmpty()
        val strengths = rumbleStrengths(left, right, vibrators.size)
        vibrators.zip(strengths).forEach { (vibrator, strength) ->
            if (strength == 0) {
                vibrator.cancel()
            } else {
                val amplitude = if (vibrator.hasAmplitudeControl()) strength else VibrationEffect.DEFAULT_AMPLITUDE
                // The console sends a new value when the rumble changes and 0 when it stops; the long duration only
                // bounds a missed stop.
                vibrator.vibrate(VibrationEffect.createOneShot(RUMBLE_MAX_MS, amplitude))
            }
        }
    }

    // API 31+: one vibrator per motor through VibratorManager; before that a single combined one (ADR-0004).
    private fun vibrators(device: InputDevice): List<Vibrator> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = device.vibratorManager
            manager.vibratorIds.map(manager::getVibrator)
        } else {
            @Suppress("DEPRECATION")
            listOfNotNull(device.vibrator.takeIf { it.hasVibrator() })
        }

    private companion object {
        const val RUMBLE_MAX_MS = 10_000L
    }
}

/**
 * Motor strengths for [motors] vibrators (VibrationEffect amplitude 1..255, 0 = off): with two, low-frequency left
 * and high-frequency right as the console sends them; with one, the stronger of the two.
 */
fun rumbleStrengths(left: Int, right: Int, motors: Int): List<Int> = when {
    motors >= 2 -> listOf(left, right) + List(motors - 2) { 0 }
    motors == 1 -> listOf(maxOf(left, right))
    else -> emptyList()
}
