// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

import android.app.Application
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioDeviceInfo.TYPE_BLE_HEADSET
import android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO
import android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC
import android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
import android.media.AudioDeviceInfo.TYPE_BUS
import android.media.AudioDeviceInfo.TYPE_FM_TUNER
import android.media.AudioDeviceInfo.TYPE_REMOTE_SUBMIX
import android.media.AudioDeviceInfo.TYPE_TELEPHONY
import android.media.AudioDeviceInfo.TYPE_USB_DEVICE
import android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET
import android.media.AudioManager
import android.os.Looper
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
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers

/** A device as AudioManager lists it, with [name] as its product name. */
internal fun device(type: Int, name: String = "Example $type"): AudioDeviceInfo =
    AudioDeviceInfoBuilder.newBuilder().setType(type).build().also {
        val port = ReflectionHelpers.getField<Any>(it, "mPort")
        ReflectionHelpers.setField(port, "mName", name)
        // The builder maps types as outputs; on newer SDKs the built-in microphone has no output twin.
        if (it.type != type && type == TYPE_BUILTIN_MIC) ReflectionHelpers.setField(port, "mType", DEVICE_IN_BUILTIN_MIC)
    }

/** AudioSystem.DEVICE_IN_BUILTIN_MIC (hidden). */
private const val DEVICE_IN_BUILTIN_MIC = 0x80000004.toInt()

/** The platform's sticky answer to startBluetoothSco, delivered to registered receivers (on the main looper). */
internal fun Application.scoState(state: Int) {
    @Suppress("DEPRECATION")
    sendStickyBroadcast(Intent(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED).putExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, state))
    shadowOf(Looper.getMainLooper()).idle()
}

/** API 28-30 (the Mi Box S runs 9): Bluetooth SCO by startBluetoothSco, waiting for SCO_AUDIO_STATE_CONNECTED. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MicRouteLegacyTest {
    private val app = RuntimeEnvironment.getApplication()
    private val audio = app.getSystemService(AudioManager::class.java)
    private val route = MicRoute(app, scoWaitMs = 200)

    private fun inputs(vararg devices: AudioDeviceInfo) = shadowOf(audio).setInputDevices(devices.toList())

    @Test
    fun aBluetoothHeadsetIsPreferredAndItsScoAwaited() {
        inputs(device(TYPE_BUILTIN_MIC), device(TYPE_BLUETOOTH_SCO, "Example Headset"), device(TYPE_USB_DEVICE))
        shadowOf(audio).setIsBluetoothScoAvailableOffCall(true)
        assertNull(route.begin())
        assertEquals(TYPE_BLUETOOTH_SCO, route.input!!.type)
        assertEquals(AudioManager.MODE_IN_COMMUNICATION, audio.mode)
        assertTrue(audio.isBluetoothScoOn)
        app.scoState(AudioManager.SCO_AUDIO_STATE_CONNECTED)
        assertNull(route.awaitReady { true })
        assertFalse(route.lost())
    }

    // Its owner may have named it after themselves, and a log can go with a bug report.
    @Test
    fun theHeadsetsNameIsNotLogged() {
        inputs(device(TYPE_BLUETOOTH_SCO, "Example Headset"))
        shadowOf(audio).setIsBluetoothScoAvailableOffCall(true)
        assertNull(route.begin())
        val lines = ShadowLog.getLogs().mapNotNull { it.msg }
        assertTrue(lines.toString(), lines.any { "Microphone input: Bluetooth headset" in it })
        assertEquals(emptyList<String>(), lines.filter { "Example Headset" in it })
    }

    @Test
    fun scoThatNeverConnectsTimesOut() {
        inputs(device(TYPE_BLUETOOTH_SCO))
        shadowOf(audio).setIsBluetoothScoAvailableOffCall(true)
        assertNull(route.begin())
        app.scoState(AudioManager.SCO_AUDIO_STATE_CONNECTING)
        assertEquals(MicProblem.ScoTimeout, route.awaitReady { true })
    }

    @Test
    fun scoDroppedAfterConnectingIsLost() {
        inputs(device(TYPE_BLUETOOTH_SCO))
        shadowOf(audio).setIsBluetoothScoAvailableOffCall(true)
        route.begin()
        app.scoState(AudioManager.SCO_AUDIO_STATE_CONNECTED)
        assertNull(route.awaitReady { true })
        app.scoState(AudioManager.SCO_AUDIO_STATE_DISCONNECTED)
        assertTrue(route.lost())
    }

    @Test
    fun aConnectedStateFromBeforeBeginIsNotTakenAsReady() {
        inputs(device(TYPE_BLUETOOTH_SCO))
        shadowOf(audio).setIsBluetoothScoAvailableOffCall(true)
        app.scoState(AudioManager.SCO_AUDIO_STATE_CONNECTED) // a session that just ended: its SCO is still going down
        assertNull(route.begin())
        assertEquals(MicProblem.ScoTimeout, route.awaitReady { true })
    }

    @Test
    fun aFreshConnectionAfterAStaleOneIsReadyAndNotLost() {
        inputs(device(TYPE_BLUETOOTH_SCO))
        shadowOf(audio).setIsBluetoothScoAvailableOffCall(true)
        app.scoState(AudioManager.SCO_AUDIO_STATE_CONNECTED) // stale
        route.begin()
        app.scoState(AudioManager.SCO_AUDIO_STATE_DISCONNECTED) // the old session's stop lands
        app.scoState(AudioManager.SCO_AUDIO_STATE_CONNECTING)
        app.scoState(AudioManager.SCO_AUDIO_STATE_CONNECTED)
        assertNull(route.awaitReady { true })
        assertFalse(route.lost())
    }

    @Test
    fun scoAlreadyUpAnnouncesNothingAndCountsOnceSettled() {
        inputs(device(TYPE_BLUETOOTH_SCO))
        shadowOf(audio).setIsBluetoothScoAvailableOffCall(true)
        val patient = MicRoute(app, scoWaitMs = MicRoute.SCO_SETTLE_MS * 3)
        app.scoState(AudioManager.SCO_AUDIO_STATE_CONNECTED) // up for another client: the platform says nothing new
        val start = System.nanoTime() // before begin(), which the settle time counts from
        assertNull(patient.begin())
        assertNull(patient.awaitReady { true })
        assertTrue((System.nanoTime() - start) / 1_000_000 >= MicRoute.SCO_SETTLE_MS)
        assertFalse(patient.lost())
        patient.end()
    }

    @Test
    fun endUndoesScoAndRestoresTheMode() {
        inputs(device(TYPE_BLUETOOTH_SCO))
        shadowOf(audio).setIsBluetoothScoAvailableOffCall(true)
        audio.mode = AudioManager.MODE_NORMAL
        route.begin()
        route.end()
        assertEquals(AudioManager.MODE_NORMAL, audio.mode)
        assertFalse(audio.isBluetoothScoOn)
        assertNull(route.input)
        route.end() // twice: nothing more to undo
        assertEquals(AudioManager.MODE_NORMAL, audio.mode)
    }

    @Test
    fun aBoxWithoutScoOffCallFallsBackToAnotherMicrophone() {
        inputs(device(TYPE_BLUETOOTH_SCO), device(TYPE_WIRED_HEADSET))
        shadowOf(audio).setIsBluetoothScoAvailableOffCall(false)
        assertNull(route.begin())
        assertEquals(TYPE_WIRED_HEADSET, route.input!!.type)
        assertEquals("no call mode for a wired headset", AudioManager.MODE_NORMAL, audio.mode)
        assertFalse(audio.isBluetoothScoOn)
        assertNull("nothing to wait for", route.awaitReady { true })
    }

    @Test
    fun onlyABluetoothHeadsetAndNoScoOffCallIsNoSco() {
        inputs(device(TYPE_BLUETOOTH_SCO))
        shadowOf(audio).setIsBluetoothScoAvailableOffCall(false)
        assertEquals(MicProblem.NoSco, route.check())
        assertEquals(MicProblem.NoSco, route.begin())
        assertEquals(AudioManager.MODE_NORMAL, audio.mode)
        assertNull(route.input)
    }

    @Test
    fun noBluetoothHeadsetUsesTheBuiltInMicrophoneWithoutACall() {
        inputs(device(TYPE_BUILTIN_MIC))
        shadowOf(audio).setIsBluetoothScoAvailableOffCall(true)
        assertNull(route.begin())
        assertEquals(TYPE_BUILTIN_MIC, route.input!!.type)
        assertEquals(AudioManager.MODE_NORMAL, audio.mode)
        assertFalse(audio.isBluetoothScoOn)
    }

    @Test
    fun remoteAndVirtualInputsAreNeverOffered() {
        inputs(device(TYPE_REMOTE_SUBMIX), device(TYPE_FM_TUNER), device(TYPE_TELEPHONY), device(TYPE_BUS))
        assertEquals(emptyList<AudioDeviceInfo>(), usableInputs(audio))
        assertEquals(MicProblem.NoInput, route.check())
        assertEquals(MicProblem.NoInput, route.begin())
    }
}

/** API 31+ (37: the SDK the app's tests run on): setCommunicationDevice to the headset, cleared at the end. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class MicRouteTest {
    private val app = RuntimeEnvironment.getApplication()
    private val audio = app.getSystemService(AudioManager::class.java)
    private val route = MicRoute(app)

    @Test
    fun aBleHeadsetIsPreferredAsTheCommunicationDevice() {
        val ble = device(TYPE_BLE_HEADSET, "Example Buds")
        shadowOf(audio).setInputDevices(listOf(device(TYPE_BUILTIN_MIC), device(TYPE_BLUETOOTH_SCO), ble))
        shadowOf(audio).setAvailableCommunicationDevices(listOf(device(TYPE_BUILTIN_SPEAKER), device(TYPE_BLUETOOTH_SCO), device(TYPE_BLE_HEADSET)))
        assertNull(route.begin())
        assertEquals(ble, route.input)
        assertEquals(TYPE_BLE_HEADSET, audio.communicationDevice!!.type)
        assertEquals(AudioManager.MODE_IN_COMMUNICATION, audio.mode)
        assertNull(route.awaitReady { true })
        assertFalse(route.lost())
        route.end()
        assertNull(audio.communicationDevice)
        assertEquals(AudioManager.MODE_NORMAL, audio.mode)
    }

    @Test
    fun aHeadsetThatIsNotACommunicationDeviceFallsBack() {
        shadowOf(audio).setInputDevices(listOf(device(TYPE_BLUETOOTH_SCO), device(TYPE_BUILTIN_MIC)))
        shadowOf(audio).setAvailableCommunicationDevices(listOf(device(TYPE_BUILTIN_SPEAKER)))
        assertNull(route.begin())
        assertEquals(TYPE_BUILTIN_MIC, route.input!!.type)
        assertNull(audio.communicationDevice)
        assertEquals(AudioManager.MODE_NORMAL, audio.mode)
    }

    @Test
    fun aRefusedCommunicationDeviceIsNoScoAndUndone() {
        shadowOf(audio).setInputDevices(listOf(device(TYPE_BLUETOOTH_SCO)))
        shadowOf(audio).setAvailableCommunicationDevices(listOf(device(TYPE_BLUETOOTH_SCO)))
        shadowOf(audio).lockCommunicationDevice(true)
        try {
            assertEquals(MicProblem.NoSco, route.begin())
            assertEquals(AudioManager.MODE_NORMAL, audio.mode)
        } finally {
            shadowOf(audio).lockCommunicationDevice(false)
        }
    }

    @Test
    fun anotherCommunicationDeviceTakingOverIsLost() {
        shadowOf(audio).setInputDevices(listOf(device(TYPE_BLUETOOTH_SCO)))
        shadowOf(audio).setAvailableCommunicationDevices(listOf(device(TYPE_BLUETOOTH_SCO), device(TYPE_BUILTIN_SPEAKER)))
        route.begin()
        audio.clearCommunicationDevice() // the headset went away
        assertTrue(route.lost())
    }
}
