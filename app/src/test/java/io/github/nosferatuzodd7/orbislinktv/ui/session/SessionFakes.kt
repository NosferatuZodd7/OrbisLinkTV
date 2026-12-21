// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.session

import android.hardware.input.InputManager
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Surface
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.AxisRange
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerProfile
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.GamepadInfo
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.InputDeviceSource
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.BackendSession
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.RawStats
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.RemotePlaySessionBackend
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionError
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionEvents
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionRequest
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionStartException
import java.util.concurrent.CopyOnWriteArrayList

/* A session backend and one gamepad for the app's JVM tests: no native code, no console (Robolectric). */

class FakeSession(val events: SessionEvents) : BackendSession {
    val input = CopyOnWriteArrayList<ControllerState>()
    @Volatile var closed = false

    override fun setSurface(surface: Surface?) = Unit

    override fun setControllerState(state: ControllerState) {
        input += state
    }

    /**
     * Frames the decoder has shown. Robolectric never creates the stream's surface, so none are unless a test sets them:
     * until then the launch's cover waits out its 2 s cap.
     */
    @Volatile var frames = 0L

    /** Reads of the frame count on the main thread: the launch's cover looking for the first picture. */
    @Volatile var mainThreadReads = 0

    override fun stats(): RawStats {
        if (Looper.myLooper() == Looper.getMainLooper()) mainThreadReads++
        return RawStats(frames, null, null, null)
    }

    @Volatile var gotoBedCalls = 0
    val muted = CopyOnWriteArrayList<Boolean>()

    override fun setMuted(muted: Boolean) {
        this.muted += muted
    }

    /** Each microphone change: true starts recording on a real backend. */
    val microphone = CopyOnWriteArrayList<Boolean>()

    override fun setMicrophone(on: Boolean) {
        microphone += on
    }

    override fun gotoBed() = true.also { gotoBedCalls++ }

    override fun storedPasscode(): CharArray? = null

    val submittedPins = CopyOnWriteArrayList<String>()

    override fun submitLoginPin(pin: CharArray) {
        submittedPins += String(pin)
    }

    override fun close() {
        closed = true
    }
}

class FakeBackend : RemotePlaySessionBackend {
    val sessions = CopyOnWriteArrayList<FakeSession>()
    /** The error the next opens fail with; null: they succeed. */
    @Volatile var failOpen: SessionError? = null

    override fun open(request: SessionRequest, events: SessionEvents): BackendSession {
        failOpen?.let { throw SessionStartException(it) }
        return FakeSession(events).also { sessions += it }
    }

    /** Whether this TV can decode HEVC. */
    @Volatile var hevc = false

    override fun hevcDecoderAvailable() = hevc
}

internal const val PAD_ID = 7
internal const val GAMEPAD = InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK

internal class OnePad : InputDeviceSource {
    private val pad = GamepadInfo(
        PAD_ID, "Wireless Controller", ControllerProfile.detect(0x054C, 0x0CE6),
        mapOf(MotionEvent.AXIS_X to AxisRange(-1f, 1f), MotionEvent.AXIS_Y to AxisRange(-1f, 1f)), hasRumble = true,
    )

    override fun deviceIds() = intArrayOf(PAD_ID)

    override fun gamepad(id: Int) = pad.takeIf { id == PAD_ID }

    override fun setListener(listener: InputManager.InputDeviceListener?) = Unit

    override fun rumble(id: Int, left: Int, right: Int) = Unit
}

internal object NoPads : InputDeviceSource {
    override fun deviceIds() = intArrayOf()

    override fun gamepad(id: Int): GamepadInfo? = null

    override fun setListener(listener: InputManager.InputDeviceListener?) = Unit

    override fun rumble(id: Int, left: Int, right: Int) = Unit
}
