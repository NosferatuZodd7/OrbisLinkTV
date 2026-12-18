// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.session

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.canRecordMicrophone

/**
 * Settings → Microphone in Remote Play (voice chat), off by default. RECORD_AUDIO is asked for only when the user turns
 * it on, and before a stream only if it was revoked since; refused, the option is off again and says why. A TV with no
 * built-in microphone (FEATURE_MICROPHONE) and no input device (USB, Bluetooth) plugged in shows it as unavailable;
 * [refresh] reads that again. A microphone that is there but cannot be opened leaves the option off, with a note.
 */
@Stable
class MicrophoneSetting(
    private val context: Context,
    private val store: StreamSettingsStore,
    /** Asks for RECORD_AUDIO; the answer comes back through the callback. */
    private val ask: ((Boolean) -> Unit) -> Unit,
) {
    var available by mutableStateOf(present())
        private set
    /** The stored choice; it applies only while [available]. */
    var on by mutableStateOf(store.loadMicrophone())
        private set

    /** Why the option has just gone (or stayed) off; null otherwise. */
    @get:StringRes
    var note by mutableStateOf<Int?>(null)
        private set

    /** Reads again whether a microphone is there: one may have been plugged in or out since. */
    fun refresh() {
        available = present()
    }

    private fun present() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE) ||
        context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_INPUTS).isNotEmpty()

    private val granted get() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun set(wanted: Boolean) {
        note = null
        when {
            !wanted -> save(false)
            granted -> turnOn()
            else -> ask { allowed -> if (allowed) turnOn() else refused() }
        }
    }

    /** Before a stream: [play] learns whether the microphone goes with it. A revoked permission is asked for first. */
    fun beforeStream(play: (Boolean) -> Unit) {
        if (on) refresh() // a microphone unplugged since Settings: nothing to ask for
        beforeStreamChecked(play)
    }

    private fun beforeStreamChecked(play: (Boolean) -> Unit) = when {
        !on || !available -> play(false)
        granted -> play(true)
        else -> ask { allowed ->
            if (!allowed) {
                refused()
                Toast.makeText(context, R.string.microphone_refused, Toast.LENGTH_LONG).show()
            }
            play(allowed)
        }
    }

    private fun turnOn() {
        if (microphoneProbe()) return save(true)
        note = R.string.microphone_unopened
        save(false)
    }

    private fun refused() {
        note = R.string.microphone_refused
        save(false)
    }

    private fun save(value: Boolean) {
        on = value
        store.saveMicrophone(value)
    }
}

/** Whether a recorder opens now; tests replace it. */
internal var microphoneProbe: () -> Boolean = ::canRecordMicrophone

/**
 * The app's [MicrophoneSetting], asking through the activity's permission dialog.
 * shortcut: an answer that arrives after the activity was recreated is dropped (nothing changes, Play is pressed again);
 * keep the pending action in saved state if a TV ever recreates the activity under the dialog.
 */
@Composable
fun rememberMicrophoneSetting(store: StreamSettingsStore): MicrophoneSetting {
    val context = LocalContext.current.applicationContext
    val pending = remember { arrayOfNulls<(Boolean) -> Unit>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        pending[0]?.invoke(allowed)
        pending[0] = null
    }
    return remember {
        MicrophoneSetting(context, store) { answer ->
            pending[0] = answer
            launcher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}
