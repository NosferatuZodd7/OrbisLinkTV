// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.session

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.MicCapture
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.MicProblem
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.MicRoute
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.canRecordMicrophone
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.usableInputs
import java.nio.ByteBuffer
import kotlin.concurrent.thread

/**
 * Settings → Microphone in Remote Play (voice chat), off by default. RECORD_AUDIO (and on API 31+ BLUETOOTH_CONNECT,
 * for a Bluetooth headset's microphone) is asked for only when the user turns it on or tests it, and before a stream
 * only if it was revoked since; refused, the option is off again and says which permission and where to allow it. A TV
 * with no microphone apps can use (built-in, wired, USB, Bluetooth headset: never the remote control's) shows it as
 * unavailable; [refresh] reads that again. A microphone that is there but cannot be opened, or a Bluetooth headset this
 * TV does not let apps use, leaves the option off, with a note. [test] records through the stream's own routing and
 * shows which microphone and its level; nothing recorded is kept or sent.
 */
@Stable
class MicrophoneSetting(
    private val context: Context,
    private val store: StreamSettingsStore,
    /** Asks for [MICROPHONE_PERMISSIONS]; the callback learns whether the user answered, or left the question. */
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

    // Not FEATURE_MICROPHONE: a voice remote declares it, and apps cannot record from it.
    private fun present() = usableInputs(context.getSystemService(AudioManager::class.java)).isNotEmpty()

    /**
     * The note for the first permission needed and not granted; null when all are. Both are asked for together, but
     * Nearby devices only matters when the microphone is a Bluetooth headset's: refused, a USB or built-in one still works.
     */
    @StringRes
    private fun missing(): Int? = MICROPHONE_PERMISSIONS.firstOrNull { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        ?.takeIf { it == Manifest.permission.RECORD_AUDIO || MicRoute(context).picksBluetooth() }
        ?.let { if (it == Manifest.permission.RECORD_AUDIO) R.string.microphone_refused else R.string.microphone_bluetooth_refused }

    private val granted get() = missing() == null

    fun set(wanted: Boolean) {
        note = null
        when {
            !wanted -> save(false)
            granted -> turnOn()
            else -> ask { if (granted) turnOn() else refused() }
        }
    }

    /**
     * Before a stream: [play] learns whether the microphone goes with it. A revoked permission is asked for first; one
     * that also [wakes] its console is not begun by a question left without an answer.
     */
    fun beforeStream(wakes: Boolean = false, play: (Boolean) -> Unit) {
        if (on) refresh() // a microphone unplugged since Settings: nothing to ask for
        beforeStreamChecked(wakes, play)
    }

    private fun beforeStreamChecked(wakes: Boolean, play: (Boolean) -> Unit) = when {
        !on || !available -> play(false)
        granted -> play(true)
        else -> ask { answered ->
            if (wakes && !answered) return@ask
            val allowed = granted
            if (!allowed) {
                refused()
                Toast.makeText(context, note!!, Toast.LENGTH_LONG).show()
            }
            play(allowed)
        }
    }

    private fun turnOn() {
        val route = MicRoute(context)
        val problem = route.check()
        // A Bluetooth headset's microphone has no input until routed (on API 28-30, until SCO is up), so a plain recorder
        // cannot check it here; the stream and Test microphone route it and say in words if it fails.
        if (problem == null && (route.picksBluetooth() || microphoneProbe())) return save(true)
        note = problem?.note() ?: R.string.microphone_unopened
        save(false)
    }

    private fun refused() {
        note = missing()
        save(false)
    }

    /** Test microphone: on while asked for (and allowed); its microphone, level and words below. */
    var testing by mutableStateOf(false)
        private set
    /** The microphone the test records; null before it is picked. */
    var testDevice by mutableStateOf<AudioDeviceInfo?>(null)
        private set
    /** Whether frames arrive: only then is there a level to show. */
    var testHearing by mutableStateOf(false)
        private set
    /** The last frame's peak, 0 to 1. */
    var testLevel by mutableFloatStateOf(0f)
        private set
    /** Nothing above a whisper for [silenceHintMs]. */
    var testQuiet by mutableStateOf(false)
        private set
    /** Why the test cannot record (or stopped), in words; null otherwise. */
    @get:StringRes
    var testNote by mutableStateOf<Int?>(null)
        private set
    @Volatile private var capture: MicCapture? = null
    @Volatile private var loudAt = 0L

    /** Starts the test (asking for the permissions first, like the option) or stops it. Never changes the option. */
    fun test(on: Boolean) {
        if (!on) return stopTest()
        if (testing) return
        testNote = null
        testing = true
        if (granted) return startTest()
        ask {
            when {
                !testing -> Unit // stopped while the dialog was up: nothing starts
                granted -> startTest()
                else -> {
                    testing = false
                    testNote = missing()
                }
            }
        }
    }

    private fun startTest() {
        val mic = MicCapture(send = ::heard, ended = { ended() }, route = MicRoute(context))
        capture = mic
        if (!mic.start()) {
            testNote = mic.problem?.note()
            capture = null
            testing = false
            return
        }
        loudAt = System.nanoTime()
        testDevice = mic.device
        // A recorder whose reads never return gives no frame and no error: say so rather than "Connecting" for ever.
        thread(isDaemon = true, name = "OrbisLinkMicWatch") {
            Thread.sleep(firstFrameMs)
            if (capture === mic && !testHearing) {
                mic.stop()
                testNote = R.string.microphone_unopened
                clearTest()
            }
        }
    }

    /** From the capture thread: the frame's peak; the audio itself goes nowhere. */
    private fun heard(pcm: ByteBuffer) {
        val samples = pcm.asShortBuffer()
        var peak = 0
        for (i in 0 until samples.limit()) peak = maxOf(peak, kotlin.math.abs(samples[i].toInt()))
        val now = System.nanoTime()
        if (peak >= QUIET) loudAt = now
        testLevel = peak / 32768f
        testHearing = true
        testQuiet = now - loudAt >= silenceHintMs * 1_000_000
    }

    /** From the capture thread: the microphone stopped on its own (a headset that never connected, or went away). */
    private fun ended() {
        testNote = capture?.problem?.note()
        clearTest()
    }

    private fun stopTest() {
        capture?.stop()
        clearTest()
    }

    private fun clearTest() {
        capture = null
        testing = false
        testDevice = null
        testHearing = false
        testLevel = 0f
        testQuiet = false
    }

    private fun save(value: Boolean) {
        on = value
        store.saveMicrophone(value)
    }
}

/** Whether a recorder opens now; tests replace it. */
internal var microphoneProbe: () -> Boolean = ::canRecordMicrophone

/** How long the test hears nothing before it says so. */
const val SILENCE_HINT_MS = 3_000L
internal var silenceHintMs = SILENCE_HINT_MS

/** How long the test waits for a first frame before it says the microphone gives none: past the SCO wait. */
val FIRST_FRAME_MS = MicRoute.SCO_WAIT_MS + 2_000
internal var firstFrameMs = FIRST_FRAME_MS

/** Below this peak (about -40 dBFS) a frame counts as silence. */
private const val QUIET = 328

/** What the microphone needs: RECORD_AUDIO, and from API 31 BLUETOOTH_CONNECT for a Bluetooth headset's. */
@SuppressLint("InlinedApi") // a string, asked for only from API 31
val MICROPHONE_PERMISSIONS = listOfNotNull(
    Manifest.permission.RECORD_AUDIO,
    Manifest.permission.BLUETOOTH_CONNECT.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S },
).toTypedArray()

@StringRes
private fun MicProblem.note() = when (this) {
    MicProblem.NoInput -> R.string.microphone_none
    MicProblem.NoSco -> R.string.microphone_no_sco
    MicProblem.ScoTimeout -> R.string.microphone_sco_timeout
    MicProblem.ScoLost -> R.string.microphone_sco_lost
    MicProblem.Unopened, MicProblem.ReadFailed -> R.string.microphone_unopened
}

/** The kind of microphone, for Test microphone. */
@StringRes
fun microphoneType(type: Int) = when (type) {
    AudioDeviceInfo.TYPE_BLE_HEADSET -> R.string.microphone_type_ble
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> R.string.microphone_type_bluetooth
    AudioDeviceInfo.TYPE_WIRED_HEADSET -> R.string.microphone_type_wired
    AudioDeviceInfo.TYPE_USB_HEADSET -> R.string.microphone_type_usb_headset
    AudioDeviceInfo.TYPE_USB_DEVICE -> R.string.microphone_type_usb
    else -> R.string.microphone_type_builtin
}

/**
 * The app's [MicrophoneSetting], asking through the activity's permission dialog.
 * shortcut: an answer that arrives after the activity was recreated is dropped (nothing changes, Play is pressed again);
 * keep the pending action in saved state if a TV ever recreates the activity under the dialog.
 */
@Composable
fun rememberMicrophoneSetting(store: StreamSettingsStore): MicrophoneSetting {
    val context = LocalContext.current.applicationContext
    val pending = remember { arrayOfNulls<(Boolean) -> Unit>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        pending[0]?.invoke(answers.isNotEmpty())
        pending[0] = null
    }
    return remember {
        MicrophoneSetting(context, store) { answer ->
            pending[0] = answer
            launcher.launch(MICROPHONE_PERMISSIONS)
        }
    }
}
