// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.input

import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.InputDeviceBuilder
import org.robolectric.shadows.ShadowInputManagerGlobal

// Axis sets as the two driver generations report them (fake InputDevice.getMotionRange data, not read from hardware).
private val stick = AxisRange(-1f, 1f)
private val trigger = AxisRange(0f, 1f)

/** Current kernels with AOSP's Sony key layouts: triggers on LTRIGGER/RTRIGGER (and BRAKE/GAS), right stick on Z/RZ. */
val SonyAxes = mapOf(
    MotionEvent.AXIS_X to stick, MotionEvent.AXIS_Y to stick, MotionEvent.AXIS_Z to stick, MotionEvent.AXIS_RZ to stick,
    MotionEvent.AXIS_LTRIGGER to trigger, MotionEvent.AXIS_RTRIGGER to trigger,
    MotionEvent.AXIS_BRAKE to trigger, MotionEvent.AXIS_GAS to trigger,
    MotionEvent.AXIS_HAT_X to stick, MotionEvent.AXIS_HAT_Y to stick,
)

private const val GAMEPAD = InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK
private const val REMOTE = InputDevice.SOURCE_DPAD or InputDevice.SOURCE_KEYBOARD

class InputNormalizerTest {
    private fun motion(vararg values: Pair<Int, Float>): (Int) -> Float = { axis -> values.toMap()[axis] ?: 0f }

    @Test
    fun detectsFamiliesFromVendorAndProduct() {
        assertEquals(ControllerFamily.DualShock4, ControllerProfile.detect(0x054C, 0x05C4).family)
        assertEquals(ControllerFamily.DualShock4, ControllerProfile.detect(0x054C, 0x09CC).family)
        assertEquals(ControllerFamily.DualSense, ControllerProfile.detect(0x054C, 0x0CE6).family)
        assertEquals(ControllerFamily.DualSenseEdge, ControllerProfile.detect(0x054C, 0x0DF2).family)
        assertEquals(ControllerFamily.Generic, ControllerProfile.detect(0x054C, 0x0268).family) // another Sony product
        assertEquals(ControllerFamily.Generic, ControllerProfile.detect(0x045E, 0x0CE6).family) // same product, other vendor
    }

    @Test
    fun buttonsMapToChiakiBits() {
        val n = InputNormalizer(AxisLayout.from(SonyAxes))
        assertTrue(n.onKey(KeyEvent.KEYCODE_BUTTON_A, true))
        assertTrue(n.onKey(KeyEvent.KEYCODE_BUTTON_START, true))
        assertTrue(n.onKey(KeyEvent.KEYCODE_BUTTON_MODE, true))
        assertEquals(ControllerState.CROSS or ControllerState.OPTIONS or ControllerState.PS, n.state.buttons)
        n.onKey(KeyEvent.KEYCODE_BUTTON_A, false)
        assertEquals(ControllerState.OPTIONS or ControllerState.PS, n.state.buttons)
        // Not a gamepad button: left for the UI.
        assertFalse(n.onKey(KeyEvent.KEYCODE_BACK, true))
        // Bits are chiaki's (controller.h): a change here breaks every button on the console.
        assertEquals(1, ControllerState.CROSS)
        assertEquals(1 shl 12, ControllerState.OPTIONS)
        assertEquals(1 shl 15, ControllerState.PS)
    }

    @Test
    fun sonyTriggersAreAnalogFromLtriggerAndRtrigger() {
        val layout = AxisLayout.from(SonyAxes)
        assertEquals(MotionEvent.AXIS_LTRIGGER, layout.leftTrigger?.first)
        assertEquals(MotionEvent.AXIS_Z to MotionEvent.AXIS_RZ, layout.rightStick)
        val n = InputNormalizer(layout)
        n.onMotion(motion(MotionEvent.AXIS_LTRIGGER to 0.5f, MotionEvent.AXIS_RTRIGGER to 1f))
        assertEquals(128, n.state.l2) // 0.5 * 255 rounded: the analog value is kept, not snapped to pressed
        assertEquals(255, n.state.r2)
    }

    @Test
    fun brakeAndGasWhenThereAreNoTriggerAxes() {
        val axes = SonyAxes - MotionEvent.AXIS_LTRIGGER - MotionEvent.AXIS_RTRIGGER
        val n = InputNormalizer(AxisLayout.from(axes))
        n.onMotion(motion(MotionEvent.AXIS_BRAKE to 0.25f, MotionEvent.AXIS_GAS to 0.75f))
        assertEquals(64, n.state.l2)
        assertEquals(191, n.state.r2)
    }

    /** An old-kernel DS4 without the key layout: triggers on RX/RY resting at -1, right stick on Z/RZ. */
    @Test
    fun triggersOnRxRyRestingAtMinusOneReadZeroAtRest() {
        val axes = mapOf(
            MotionEvent.AXIS_X to stick, MotionEvent.AXIS_Y to stick, MotionEvent.AXIS_Z to stick, MotionEvent.AXIS_RZ to stick,
            MotionEvent.AXIS_RX to AxisRange(-1f, 1f), MotionEvent.AXIS_RY to AxisRange(-1f, 1f),
        )
        // Both pairs centred on 0: nothing tells which is the trigger, so no analog triggers are guessed.
        assertFalse(AxisLayout.from(axes).hasAnalogTriggers)
        // With RX/RY reported from 0 they are the triggers and Z/RZ the right stick.
        val zeroBased = axes + mapOf(MotionEvent.AXIS_RX to AxisRange(0f, 1f), MotionEvent.AXIS_RY to AxisRange(0f, 1f))
        val layout = AxisLayout.from(zeroBased)
        assertEquals(MotionEvent.AXIS_RX, layout.leftTrigger?.first)
        assertEquals(MotionEvent.AXIS_Z to MotionEvent.AXIS_RZ, layout.rightStick)
        // A range starting at -1 scales its rest to 0.
        assertEquals(0f, AxisRange(-1f, 1f).unit(-1f))
        assertEquals(1f, AxisRange(-1f, 1f).unit(1f))
    }

    @Test
    fun genericPadWithTriggersOnZAndRzUsesRxRyAsRightStick() {
        val axes = mapOf(
            MotionEvent.AXIS_X to stick, MotionEvent.AXIS_Y to stick,
            MotionEvent.AXIS_Z to trigger, MotionEvent.AXIS_RZ to trigger,
            MotionEvent.AXIS_RX to stick, MotionEvent.AXIS_RY to stick,
        )
        val layout = AxisLayout.from(axes)
        assertEquals(MotionEvent.AXIS_Z, layout.leftTrigger?.first)
        assertEquals(MotionEvent.AXIS_RX to MotionEvent.AXIS_RY, layout.rightStick)
    }

    @Test
    fun digitalTriggerKeysWithoutAxesArePressedOrReleased() {
        val n = InputNormalizer(AxisLayout.from(mapOf(MotionEvent.AXIS_X to stick, MotionEvent.AXIS_Y to stick)))
        assertFalse(AxisLayout.from(emptyMap()).hasAnalogTriggers)
        n.onKey(KeyEvent.KEYCODE_BUTTON_L2, true)
        assertEquals(255, n.state.l2)
        n.onKey(KeyEvent.KEYCODE_BUTTON_L2, false)
        assertEquals(0, n.state.l2)
    }

    // Regression: a Sony pad has the trigger's key down from the start of the pull, and each pull reached the game as a full one.
    // Android tells the key before the axis of the same moment: not even the first pull may begin as a full one.
    @Test
    fun aTriggerThatIsAKeyAndAnAxisIsAsFarAsItIsPulled() {
        fun check(n: InputNormalizer, key: Int, axis: Int, range: AxisRange, sent: (ControllerState) -> Int) = repeat(2) {
            fun pull(share: Float) = n.onMotion(motion(axis to range.min + share * (range.max - range.min))).let { sent(n.state) }
            n.onKey(key, true)
            assertEquals("key $key, down", 0, sent(n.state))
            assertEquals("key $key", listOf(13, 77, 128, 255, 128, 8), listOf(0.05f, 0.3f, 0.5f, 1f, 0.5f, 0.03f).map(::pull))
            n.onKey(key, true) // Android repeats a key that is held
            assertEquals("key $key, held", 8, sent(n.state))
            n.onKey(key, false)
            assertEquals("key $key, up", 0, pull(0f))
        }
        val android = InputNormalizer(AxisLayout.from(SonyAxes))
        check(android, KeyEvent.KEYCODE_BUTTON_L2, MotionEvent.AXIS_LTRIGGER, trigger) { it.l2 }
        check(android, KeyEvent.KEYCODE_BUTTON_R2, MotionEvent.AXIS_RTRIGGER, trigger) { it.r2 }
        val generic = InputNormalizer(genericDualSense().axisLayout(ButtonLayout.Generic), ButtonLayout.Generic)
        check(generic, KeyEvent.KEYCODE_BUTTON_L1, MotionEvent.AXIS_RX, stick) { it.l2 }
        check(generic, KeyEvent.KEYCODE_BUTTON_R1, MotionEvent.AXIS_RY, stick) { it.r2 }
    }

    // Some pads say that they have the axis and only send the key. That is known once the key is held, or let go, with the axis still.
    @Test
    fun aTriggerWhoseAxisNeverMovesIsReadByItsKey() {
        for (rest in listOf(0f, -1f)) {
            val n = InputNormalizer(genericDualSense().axisLayout(ButtonLayout.Generic), ButtonLayout.Generic)
            fun moveStick() = n.onMotion(motion(MotionEvent.AXIS_X to 1f, MotionEvent.AXIS_RX to rest, MotionEvent.AXIS_RY to rest))
            moveStick()
            n.onKey(KeyEvent.KEYCODE_BUTTON_L1, true)
            n.onKey(KeyEvent.KEYCODE_BUTTON_L1, true) // held: Android repeats it
            moveStick()
            assertEquals(255, n.state.l2)
            n.onKey(KeyEvent.KEYCODE_BUTTON_L1, false)
            assertEquals(0, n.state.l2)
            n.onKey(KeyEvent.KEYCODE_BUTTON_R1, true)
            n.onKey(KeyEvent.KEYCODE_BUTTON_R1, false)
            n.release() // the stream's menu, say
            n.onKey(KeyEvent.KEYCODE_BUTTON_R1, true)
            assertEquals(255, n.state.r2) // from the second press on, at once
        }
    }

    @Test
    fun stickRadialDeadZoneKeepsDirectionAndFullRange() {
        val n = InputNormalizer(AxisLayout.from(SonyAxes))
        n.onMotion(motion(MotionEvent.AXIS_X to 0.05f, MotionEvent.AXIS_Y to 0.05f)) // inside 0.10 radius
        assertEquals(0.toShort(), n.state.leftX)
        assertEquals(0.toShort(), n.state.leftY)
        n.onMotion(motion(MotionEvent.AXIS_X to 1f))
        assertEquals(Short.MAX_VALUE, n.state.leftX)
        n.onMotion(motion(MotionEvent.AXIS_X to -1f))
        assertEquals((-Short.MAX_VALUE).toShort(), n.state.leftX)
        // A small diagonal outside the dead zone stays diagonal (a per-axis dead zone would zero both here).
        n.onMotion(motion(MotionEvent.AXIS_RZ to 0.09f, MotionEvent.AXIS_Z to 0.09f))
        assertTrue(n.state.rightX > 0 && n.state.rightX == n.state.rightY)
        // Android's y grows downwards and goes to chiaki unchanged.
        n.onMotion(motion(MotionEvent.AXIS_Y to 1f))
        assertEquals(Short.MAX_VALUE, n.state.leftY)
    }

    @Test
    fun hatAndDpadKeysCombineWithoutClearingEachOther() {
        val n = InputNormalizer(AxisLayout.from(SonyAxes))
        n.onMotion(motion(MotionEvent.AXIS_HAT_X to -1f, MotionEvent.AXIS_HAT_Y to 1f))
        assertEquals(ControllerState.DPAD_LEFT or ControllerState.DPAD_DOWN, n.state.buttons)
        n.onKey(KeyEvent.KEYCODE_DPAD_UP, true)
        n.onKey(KeyEvent.KEYCODE_DPAD_UP, false)
        assertEquals(ControllerState.DPAD_LEFT or ControllerState.DPAD_DOWN, n.state.buttons)
        n.onMotion(motion())
        assertEquals(0, n.state.buttons)
    }

    @Test
    fun onlyGamepadSourcesCount() {
        assertTrue(InputNormalizer.isGamepadSource(GAMEPAD))
        assertTrue(InputNormalizer.isGamepadSource(InputDevice.SOURCE_JOYSTICK))
        assertFalse(InputNormalizer.isGamepadSource(REMOTE))
        assertFalse(InputNormalizer.isGamepadSource(InputDevice.SOURCE_KEYBOARD))
    }

    @Test
    fun aRemoteThatClaimsAGamepadSourceIsNoController() {
        assertTrue(InputNormalizer.isController(GAMEPAD, hasStick = true, hasFaceButtons = true))
        assertTrue(InputNormalizer.isController(GAMEPAD, hasStick = false, hasFaceButtons = true)) // a pad without sticks
        assertTrue(InputNormalizer.isController(InputDevice.SOURCE_JOYSTICK, hasStick = true, hasFaceButtons = false))
        assertFalse(InputNormalizer.isController(GAMEPAD or REMOTE, hasStick = false, hasFaceButtons = false))
        assertFalse(InputNormalizer.isController(REMOTE, hasStick = true, hasFaceButtons = true))
    }

    @Test
    fun mergingTwoControllers() {
        val a = ControllerState(buttons = ControllerState.CROSS, l2 = 10, leftX = 100)
        val b = ControllerState(buttons = ControllerState.MOON, l2 = 200, leftX = -3000)
        val m = a or b
        assertEquals(ControllerState.CROSS or ControllerState.MOON, m.buttons)
        assertEquals(200, m.l2)
        assertEquals((-3000).toShort(), m.leftX)
    }

    @Test
    fun rumbleStrengthsPerMotorCount() {
        assertEquals(listOf(10, 200), rumbleStrengths(10, 200, 2))
        assertEquals(listOf(200), rumbleStrengths(10, 200, 1))
        assertEquals(emptyList<Int>(), rumbleStrengths(10, 200, 0))
    }
}

class FakeInputDevices(vararg pads: GamepadInfo) : InputDeviceSource {
    val pads = pads.associateBy { it.id }.toMutableMap()
    val touchpads = mutableSetOf<Int>()
    var deviceListener: InputManager.InputDeviceListener? = null
    val rumbles = mutableListOf<Triple<Int, Int, Int>>()

    override fun deviceIds() = (pads.keys + touchpads).toIntArray()

    override fun isSonyTouchpad(id: Int) = id in touchpads

    override fun gamepad(id: Int) = pads[id]

    override fun setListener(listener: InputManager.InputDeviceListener?) {
        deviceListener = listener
    }

    override fun rumble(id: Int, left: Int, right: Int) {
        rumbles += Triple(id, left, right)
    }

    fun remove(id: Int) {
        pads.remove(id)
        deviceListener?.onInputDeviceRemoved(id)
    }
}

fun dualSense(id: Int = 7) = GamepadInfo(id, "Wireless Controller", ControllerProfile.detect(0x054C, 0x0CE6), SonyAxes, hasRumble = true)

fun ds4(id: Int = 8) = GamepadInfo(id, "Wireless Controller", ControllerProfile.detect(0x054C, 0x09CC), SonyAxes, hasRumble = true)

class ControllerManagerTest {
    @Test
    fun listsGamepadsAndReleasesEverythingOnDisconnect() {
        val devices = FakeInputDevices(dualSense(), ds4())
        val manager = ControllerManager(devices)
        val states = mutableListOf<ControllerState>()
        manager.onStateChanged = { states += it }
        manager.start()
        assertEquals(listOf(ControllerFamily.DualSense, ControllerFamily.DualShock4), manager.controllers.value.map { it.profile.family })

        assertTrue(manager.onKey(7, GAMEPAD, KeyEvent.KEYCODE_BUTTON_A, true))
        assertTrue(manager.onMotion(7, GAMEPAD) { if (it == MotionEvent.AXIS_RTRIGGER) 1f else 0f })
        assertTrue(manager.onKey(8, GAMEPAD, KeyEvent.KEYCODE_BUTTON_Y, true))
        assertEquals(ControllerState.CROSS or ControllerState.PYRAMID, manager.state.buttons)
        assertEquals(255, manager.state.r2)

        devices.remove(7) // the DualSense goes away with Cross and R2 held
        assertEquals(ControllerState(buttons = ControllerState.PYRAMID), manager.state)
        assertEquals(manager.state, states.last())
        assertEquals(listOf(ControllerFamily.DualShock4), manager.controllers.value.map { it.profile.family })

        devices.remove(8)
        assertTrue(manager.state.isIdle)
    }

    // One pad that only sends the trigger's key, and one with both; then the first comes back as the other, with the same id.
    @Test
    fun howATriggerIsReadIsLearntForEachPadAndAgainWhenItComesBack() {
        val devices = FakeInputDevices(dualSense(), ds4())
        val manager = ControllerManager(devices).apply { start() }
        fun l2(id: Int, down: Boolean) = manager.onKey(id, GAMEPAD, KeyEvent.KEYCODE_BUTTON_L2, down)
        fun pull(id: Int, to: Float) = manager.onMotion(id, GAMEPAD) { if (it == MotionEvent.AXIS_LTRIGGER) to else 0f }
        l2(8, true); l2(8, false)
        l2(7, true); pull(7, 0.5f)
        assertEquals(128, manager.state.l2)
        l2(8, true)
        assertEquals(255, manager.state.l2) // the one pulled further
        l2(8, false)
        assertEquals(128, manager.state.l2)
        pull(7, 0f); l2(7, false)
        devices.deviceListener?.onInputDeviceChanged(8)
        l2(8, true)
        assertEquals(0, manager.state.l2)
        pull(8, 0.5f)
        assertEquals(128, manager.state.l2)
    }

    // One step of noise on an axis that never follows the trigger is not a pull.
    @Test
    fun aTriggersKeyStillCountsWhenItsDeadAxisHasNoise() {
        val manager = ControllerManager(FakeInputDevices(dualSense())).apply { start() }
        fun l2(down: Boolean) = manager.onKey(7, GAMEPAD, KeyEvent.KEYCODE_BUTTON_L2, down)
        fun axis(to: Float) = manager.onMotion(7, GAMEPAD) { if (it == MotionEvent.AXIS_LTRIGGER) to else 0f }
        axis(1f / 255)
        l2(true); l2(false)
        repeat(3) {
            l2(true)
            assertEquals(255, manager.state.l2)
            l2(false)
        }
    }

    @Test
    fun aSonyTouchpadsClickIsTheTouchpadButtonAndOtherPointersAreLeftAlone() {
        val devices = FakeInputDevices(dualSense()).apply { touchpads += 9 }
        val manager = ControllerManager(devices).apply { start() }
        assertTrue(manager.onTouchpad(9, clicked = true))
        assertEquals(ControllerState.TOUCHPAD, manager.state.buttons)
        assertTrue(manager.onTouchpad(9, clicked = false))
        assertTrue(manager.state.isIdle)
        assertFalse(manager.onTouchpad(3, clicked = true)) // a remote's pointer
        assertTrue(manager.state.isIdle)
        manager.onTouchpad(9, clicked = true)
        manager.releaseAll()
        assertTrue(manager.state.isIdle)
    }

    @Test
    fun createThenOptionsIsAClickOnTheRightHalf() {
        val manager = ControllerManager(FakeInputDevices(dualSense())).apply { start() }
        manager.onKey(7, GAMEPAD, KeyEvent.KEYCODE_BUTTON_SELECT, true)
        manager.onKey(7, GAMEPAD, KeyEvent.KEYCODE_BUTTON_START, true)
        assertEquals(ControllerState.touchpadClick(left = false), manager.state) // Start in a PS2 classic
        manager.onKey(7, GAMEPAD, KeyEvent.KEYCODE_BUTTON_START, false)
        assertNull(manager.state.touch) // the finger goes with the click
    }

    @Test
    fun aSonyTouchpadsClickCarriesItsFingerOrElseTheRightHalf() {
        val devices = FakeInputDevices(dualSense()).apply { touchpads += 9 }
        val manager = ControllerManager(devices).apply { start() }
        manager.onTouchpad(9, clicked = true, touch = ControllerState.Touch(100, 200))
        assertEquals(ControllerState(buttons = ControllerState.TOUCHPAD, touch = ControllerState.Touch(100, 200)), manager.state)
        manager.onTouchpad(9, clicked = true) // no usable position
        assertEquals(ControllerState.TOUCH_RIGHT, manager.state.touch)
        manager.onTouchpad(9, clicked = false)
        assertTrue(manager.state.isIdle)
    }

    @Test
    fun aFingerOnASonyTouchpadIsSentWithoutAClickToo() {
        val devices = FakeInputDevices(dualSense()).apply { touchpads += 9 }
        val manager = ControllerManager(devices).apply { start() }
        for (x in listOf(100, 900)) {
            manager.onTouchpad(9, clicked = false, touch = ControllerState.Touch(x, 200))
            assertEquals(ControllerState(touch = ControllerState.Touch(x, 200)), manager.state)
        }
        manager.onKey(7, GAMEPAD, KeyEvent.KEYCODE_BUTTON_A, true) // it goes on while the pad is used
        assertEquals(ControllerState(buttons = ControllerState.CROSS, touch = ControllerState.Touch(900, 200)), manager.state)
        manager.onKey(7, GAMEPAD, KeyEvent.KEYCODE_BUTTON_A, false)
        devices.touchpads -= 9
        devices.deviceListener?.onInputDeviceRemoved(9)
        assertTrue(manager.state.isIdle)
    }

    @Test
    fun tvRemoteNeverDrivesTheSession() {
        val manager = ControllerManager(FakeInputDevices(dualSense())).apply { start() }
        // Same device id even: the event's source decides (a combined remote+pad reports per-event sources).
        assertFalse(manager.onKey(7, REMOTE, KeyEvent.KEYCODE_DPAD_CENTER, true))
        assertFalse(manager.onKey(7, REMOTE, KeyEvent.KEYCODE_BUTTON_A, true))
        assertFalse(manager.onKey(99, GAMEPAD, KeyEvent.KEYCODE_BUTTON_A, true)) // unknown device: not a gamepad
        assertTrue(manager.state.isIdle)
    }

    @Test
    fun releaseAllStopsRumbleAndClearsInput() {
        val devices = FakeInputDevices(dualSense())
        val manager = ControllerManager(devices).apply { start() }
        manager.onKey(7, GAMEPAD, KeyEvent.KEYCODE_BUTTON_L1, true)
        manager.rumble(300, 40) // clamped
        assertEquals(Triple(7, 255, 40), devices.rumbles.last())
        manager.releaseAll()
        assertTrue(manager.state.isIdle)
        assertEquals(Triple(7, 0, 0), devices.rumbles.last())
    }

    // Stick noise from another pad, even inside the dead zone, makes it the one in use while the first still shakes.
    @Test
    fun theStopGoesToThePadThatRumbles() {
        val devices = FakeInputDevices(dualSense(), ds4())
        val manager = ControllerManager(devices).apply { start() }
        fun rumble7ThenTouch8() {
            devices.rumbles.clear()
            manager.onKey(7, GAMEPAD, KeyEvent.KEYCODE_BUTTON_A, true)
            manager.rumble(200, 200)
            manager.onMotion(8, GAMEPAD) { 0.01f }
        }
        rumble7ThenTouch8()
        manager.rumble(0, 0)
        assertEquals(listOf(Triple(7, 200, 200), Triple(7, 0, 0)), devices.rumbles)
        rumble7ThenTouch8()
        manager.releaseAll()
        assertEquals(listOf(Triple(7, 200, 200), Triple(7, 0, 0)), devices.rumbles)
        rumble7ThenTouch8()
        manager.rumble(90, 0) // goes on, on the pad now in use
        assertEquals(listOf(Triple(7, 200, 200), Triple(7, 0, 0), Triple(8, 90, 0)), devices.rumbles)
    }

    @Test
    fun rumbleWithoutInputYetGoesToTheFirstGamepadThatCanRumble() {
        val devices = FakeInputDevices(dualSense().copy(hasRumble = false), ds4())
        ControllerManager(devices).apply { start() }.rumble(1, 2)
        assertEquals(Triple(8, 1, 2), devices.rumbles.single())
        assertNull(ControllerManager(FakeInputDevices()).apply { start(); rumble(1, 2) }.controllers.value.firstOrNull())
    }
}

/** Robolectric's input devices have no list of motors at all. */
@Implements(className = "android.hardware.input.InputManagerGlobal")
class NoMotors : ShadowInputManagerGlobal() {
    @Implementation
    fun getVibratorIds(@Suppress("UNUSED_PARAMETER") deviceId: Int) = intArrayOf()
}

/** The system's own input devices and events (Robolectric), as Android's input reader makes them for each kernel driver. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], shadows = [NoMotors::class]) // InputDevice.Builder
class AndroidInputDevicesTest {
    private val context = RuntimeEnvironment.getApplication()
    private val system = shadowOf(context.getSystemService(InputManager::class.java))
    private val manager = ControllerManager(AndroidInputDevices(context), layoutOf = { resolveLayout(it, LayoutChoice.Auto, null) })
    private val triggers = listOf(MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ)
    private val others = listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_RX, MotionEvent.AXIS_RY)

    /** A pad on Generic.kl: every one of these axes goes from -1 to 1, a trigger's too. [flat]: the dead zone its driver gives an axis. */
    private fun pad(vendor: Int, product: Int, buttonC: Boolean, flat: (Int) -> Float) {
        val device = InputDeviceBuilder.newBuilder().setId(7).setName("Pad").setVendorId(vendor).setProductId(product).setDescriptor("d").setSources(GAMEPAD)
        (others + triggers).forEach { device.addMotionRange(it, InputDevice.SOURCE_JOYSTICK, -1f, 1f, flat(it), 0f, 0f) }
        system.addInputDevice(device.build())
        system.addInputDeviceKeys(7, intArrayOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B) + if (buttonC) intArrayOf(KeyEvent.KEYCODE_BUTTON_C) else intArrayOf())
        manager.start()
    }

    private fun move(vararg axes: Pair<Int, Float>) = manager.onMotion(7, InputDevice.SOURCE_JOYSTICK) { axes.toMap()[it] ?: 0f }

    private fun triggersOnZAndRz() {
        move(MotionEvent.AXIS_X to 1f) // Android gives 0 for an axis until it first moves, a trigger at rest too
        assertEquals(ControllerState(leftX = Short.MAX_VALUE), manager.state)
        move(MotionEvent.AXIS_Z to -1f) // L2 pressed and released once
        assertTrue("the camera turns: ${manager.state}", manager.state.isIdle)
        move(MotionEvent.AXIS_Z to 0f, MotionEvent.AXIS_RZ to 1f)
        assertEquals(255, manager.state.r2)
        move(MotionEvent.AXIS_Z to -1f, MotionEvent.AXIS_RZ to -1f)
        assertTrue("the camera turns: ${manager.state}", manager.state.isIdle)
        move(MotionEvent.AXIS_Z to 0f, MotionEvent.AXIS_RZ to -1f, MotionEvent.AXIS_RX to 1f)
        assertEquals(ControllerState(l2 = 128, rightX = Short.MAX_VALUE), manager.state)
    }

    // An Xbox 360 copy: the kernel's xpad gives its sticks a dead zone and its triggers none.
    @Test
    fun aTriggerAtRestOnAnUnknownPadDoesNotTurnTheCamera() {
        pad(0x1BAD, 0x0001, buttonC = false) { if (it in triggers) 0f else 128f / 32768 }
        triggersOnZAndRz()
    }

    // hid-playstation without a Sony key layout: no dead zone for any axis, and no BUTTON_C.
    @Test
    fun aTriggerAtRestOnASonyPadWithItsDriverDoesNotTurnTheCamera() {
        pad(0x054C, 0x0DF2, buttonC = false) { 0f }
        triggersOnZAndRz()
    }

    // hid-input gives every axis of a pad it does not know the same dead zone: by HID's own custom the right stick is Z and RZ.
    @Test
    fun anUnknownHidPadKeepsItsRightStickOnZAndRz() {
        for (buttonC in listOf(true, false)) {
            pad(0x2DC8, 0x0001, buttonC) { 1f / 8 }
            move(MotionEvent.AXIS_Z to 1f, MotionEvent.AXIS_RX to -1f, MotionEvent.AXIS_RY to -1f)
            assertEquals(ControllerState(rightX = Short.MAX_VALUE), manager.state)
        }
    }

    @Test
    fun aGenericDualSensesTriggersAreReleasedUntilTheyFirstMove() {
        pad(0x054C, 0x0CE6, buttonC = true) { 1f / 8 }
        move(MotionEvent.AXIS_X to 1f)
        assertEquals(ControllerState(leftX = Short.MAX_VALUE), manager.state)
        move(MotionEvent.AXIS_RX to -0.5f)
        assertEquals(64, manager.state.l2)
        move(MotionEvent.AXIS_RX to 0f) // now it is half way
        assertEquals(128, manager.state.l2)
    }

    // hid-playstation's touchpad, captured: X 0..1919, Y 0..1079.
    @Test
    fun aFingerThatSlidesOnTheTouchpadIsSentAsItMovesAndLifts() {
        val touchpad = InputDeviceBuilder.newBuilder().setId(9).setName("Touchpad").setVendorId(0x054C).setProductId(0x0CE6).setDescriptor("t").setSources(InputDevice.SOURCE_TOUCHPAD)
        for (source in listOf(InputDevice.SOURCE_TOUCHPAD, InputDevice.SOURCE_MOUSE)) {
            touchpad.addMotionRange(MotionEvent.AXIS_X, source, 0f, 1919f, 0f, 0f, 0f)
            touchpad.addMotionRange(MotionEvent.AXIS_Y, source, 0f, 1079f, 0f, 0f, 0f)
        }
        system.addInputDevice(touchpad.build())
        manager.start()
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT

        /** The x sent after [action] with the fingers at [xs]; null: no finger. */
        fun send(action: Int, vararg xs: Float, buttons: Int = 0, source: Int = InputDevice.SOURCE_TOUCHPAD): Int? {
            val ids = Array(xs.size) { MotionEvent.PointerProperties().apply { id = it } }
            val at = Array(xs.size) { MotionEvent.PointerCoords().apply { x = xs[it]; y = 0f } }
            val event = MotionEvent.obtain(0, 0, action, xs.size, ids, at, 0, buttons, 1f, 1f, 9, 0, source, 0)
            shadowOf(event).setDevice(InputDevice.getDevice(9)) // Robolectric does not look it up
            assertTrue(manager.onMotionEvent(event))
            assertEquals(buttons != 0, manager.state.isPressed(ControllerState.TOUCHPAD))
            return manager.state.touch?.x
        }
        assertEquals(100, send(MotionEvent.ACTION_DOWN, 100f))
        assertEquals(700, send(MotionEvent.ACTION_MOVE, 700f))
        assertEquals(700, send(MotionEvent.ACTION_BUTTON_PRESS, 700f, buttons = MotionEvent.BUTTON_PRIMARY))
        assertEquals(750, send(MotionEvent.ACTION_MOVE, 750f, buttons = MotionEvent.BUTTON_PRIMARY))
        assertEquals(750, send(MotionEvent.ACTION_BUTTON_RELEASE, 750f)) // the finger is still there
        assertEquals(800, send(MotionEvent.ACTION_MOVE, 800f))
        assertNull(send(MotionEvent.ACTION_UP, 800f))
        for (gone in listOf(MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP)) {
            assertEquals(300, send(MotionEvent.ACTION_DOWN, 300f))
            assertNull(send(gone, 300f))
        }

        // A second finger is not followed, and takes over with a touch of its own: the first does not jump there.
        send(MotionEvent.ACTION_DOWN, 300f)
        assertEquals(300, send(MotionEvent.ACTION_POINTER_DOWN or second, 300f, 1500f))
        assertEquals(300, send(MotionEvent.ACTION_POINTER_UP or second, 300f, 1500f))
        send(MotionEvent.ACTION_POINTER_DOWN or second, 300f, 1500f)
        assertNull(send(MotionEvent.ACTION_POINTER_UP, 300f, 1500f))
        assertEquals(1500, send(MotionEvent.ACTION_MOVE, 1500f))

        // Without capture it is a mouse's cursor, where no finger may be: only its click counts.
        assertNull(send(MotionEvent.ACTION_HOVER_MOVE, 500f, source = InputDevice.SOURCE_MOUSE))
        assertNull(send(MotionEvent.ACTION_MOVE, 500f, source = InputDevice.SOURCE_MOUSE))
    }
}
