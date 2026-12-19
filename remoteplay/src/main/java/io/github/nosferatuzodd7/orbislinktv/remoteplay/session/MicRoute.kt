// SPDX-License-Identifier: AGPL-3.0-or-later
@file:SuppressLint("InlinedApi") // TYPE_BLE_HEADSET is a constant that only API 31+ ever reports: harmless below

package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

import android.annotation.SuppressLint
import android.content.Context
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log

/** Why the microphone cannot be used, or stopped. */
enum class MicProblem {
    /** No microphone apps can use: none built in, no USB or wired one, no Bluetooth headset with a microphone. */
    NoInput,
    /** Only a Bluetooth headset, and this TV does not let apps open its microphone (no SCO outside calls). */
    NoSco,
    /** The Bluetooth headset did not connect its microphone within [MicRoute.SCO_WAIT_MS]. */
    ScoTimeout,
    /** The Bluetooth headset dropped its microphone while recording. */
    ScoLost,
    /** A microphone is there but could not be opened (another app may hold it). */
    Unopened,
    /** The recorder stopped giving audio. */
    ReadFailed,
}

/**
 * Picks the microphone for voice chat and routes the platform to it: a Bluetooth headset (BLE first, then SCO), a wired
 * or USB headset, a USB microphone, the built-in one. A Bluetooth headset's microphone only works in call mode, so for
 * it the mode becomes MODE_IN_COMMUNICATION and: on API 31+ the headset is the communication device; on API 28-30
 * startBluetoothSco + setBluetoothScoOn, and [awaitReady] waits for SCO_AUDIO_STATE_CONNECTED. [end] undoes all of it.
 * Remote-control, virtual and tuner inputs are never picked. Needs MODIFY_AUDIO_SETTINGS (without it the platform
 * ignores the SCO and mode calls).
 */
class MicRoute(context: Context, private val scoWaitMs: Long = SCO_WAIT_MS) {
    private val context = context.applicationContext
    private val audio = context.getSystemService(AudioManager::class.java)
    private var mode: Int? = null
    @Volatile private var sco = false
    /** API 31+: the communication device's type while routed to it. */
    @Volatile private var call: Int? = null

    /** The microphone picked by [begin], for AudioRecord.setPreferredDevice; null before and after. */
    @Volatile var input: AudioDeviceInfo? = null
        private set

    /** Why no microphone can be used now, without routing anything; null when one can. */
    fun check(): MicProblem? {
        val inputs = usableInputs(audio)
        return when {
            inputs.isEmpty() -> MicProblem.NoInput
            inputs.none(::routable) -> MicProblem.NoSco
            else -> null
        }
    }

    /** Routes to the best microphone ([input]); null when done, else why not (nothing left routed). */
    @Synchronized
    fun begin(): MicProblem? {
        end()
        check()?.let { return it }
        val device = usableInputs(audio).first(::routable)
        if (device.type in BLUETOOTH && !callTo(device)) {
            end()
            return MicProblem.NoSco
        }
        input = device
        Log.i(TAG, "Microphone input: ${typeName(device.type)}, ${device.productName}")
        return null
    }

    /** API 28-30 with a Bluetooth headset: waits until its SCO audio is up, while [alive]; null once ready. */
    fun awaitReady(alive: () -> Boolean): MicProblem? {
        if (!sco) return null
        val until = System.nanoTime() + scoWaitMs * 1_000_000
        while (scoState() != AudioManager.SCO_AUDIO_STATE_CONNECTED) {
            if (!alive()) return null
            if (System.nanoTime() > until) {
                Log.w(TAG, "Bluetooth SCO did not connect in ${scoWaitMs} ms")
                return MicProblem.ScoTimeout
            }
            Thread.sleep(POLL_MS)
        }
        return null
    }

    /** Whether the Bluetooth headset's microphone went away since [begin]. */
    fun lost(): Boolean = when {
        sco -> scoState() != AudioManager.SCO_AUDIO_STATE_CONNECTED
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && call != null -> audio.communicationDevice?.type != call
        else -> false
    }

    /** Undoes [begin]: SCO or the communication device, and the mode as it was. Safe to call again. */
    @Synchronized
    fun end() {
        if (sco) {
            @Suppress("DEPRECATION")
            audio.isBluetoothScoOn = false
            @Suppress("DEPRECATION")
            audio.stopBluetoothSco()
            sco = false
        }
        if (call != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) audio.clearCommunicationDevice()
        call = null
        mode?.let { audio.mode = it }
        mode = null
        input = null
    }

    private fun routable(device: AudioDeviceInfo) = when {
        device.type !in BLUETOOTH -> true
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> audio.availableCommunicationDevices.any { it.type == device.type }
        else -> device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO && audio.isBluetoothScoAvailableOffCall
    }

    private fun callTo(device: AudioDeviceInfo): Boolean {
        mode = audio.mode
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val out = audio.availableCommunicationDevices.first { it.type == device.type }
            if (!audio.setCommunicationDevice(out)) return false
            call = out.type
        } else {
            sco = true
            @Suppress("DEPRECATION")
            audio.startBluetoothSco()
            @Suppress("DEPRECATION")
            audio.isBluetoothScoOn = true
        }
        return true
    }

    /** The last SCO audio state the platform announced (a sticky broadcast: read without a receiver). */
    private fun scoState() = context.registerReceiver(null, IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED))
        ?.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, AudioManager.SCO_AUDIO_STATE_ERROR)

    companion object {
        private const val TAG = "OrbisLinkMic"
        /** How long a Bluetooth headset gets to connect its microphone (SCO) on API 28-30. */
        const val SCO_WAIT_MS = 4_000L
        private const val POLL_MS = 50L
        private val BLUETOOTH = setOf(AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
    }
}

/** The microphones voice chat may use, best first. */
private val PREFERENCE = listOf(
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_BUILTIN_MIC,
)

/** This TV's microphones voice chat can use, best first: never a remote control's, a tuner or a virtual input. */
fun usableInputs(audio: AudioManager): List<AudioDeviceInfo> =
    audio.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.type in PREFERENCE }.sortedBy { PREFERENCE.indexOf(it.type) }

/** For logs: the kind of microphone, never anything recorded. */
private fun typeName(type: Int) = when (type) {
    AudioDeviceInfo.TYPE_BLE_HEADSET -> "BLE headset"
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth headset"
    AudioDeviceInfo.TYPE_WIRED_HEADSET -> "wired headset"
    AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
    AudioDeviceInfo.TYPE_USB_DEVICE -> "USB microphone"
    else -> "built-in microphone"
}
