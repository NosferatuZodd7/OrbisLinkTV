// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Looper
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.RemotePlaySession
import io.github.nosferatuzodd7.orbislinktv.inputDevicesFactory
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import io.github.nosferatuzodd7.orbislinktv.session.StreamSettingsStore
import io.github.nosferatuzodd7.orbislinktv.session.microphoneProbe
import io.github.nosferatuzodd7.orbislinktv.session.FIRST_FRAME_MS
import io.github.nosferatuzodd7.orbislinktv.session.SILENCE_HINT_MS
import io.github.nosferatuzodd7.orbislinktv.session.firstFrameMs
import io.github.nosferatuzodd7.orbislinktv.session.silenceHintMs
import io.github.nosferatuzodd7.orbislinktv.sessionBackendFactory
import io.github.nosferatuzodd7.orbislinktv.ui.PrimaryLabels
import io.github.nosferatuzodd7.orbislinktv.ui.TAB_DEBOUNCE_MS
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.canRecordMicrophone
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.focusedLabel
import io.github.nosferatuzodd7.orbislinktv.ui.session.FakeBackend
import io.github.nosferatuzodd7.orbislinktv.ui.session.NoPads
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.ShadowAudioRecord
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Settings → Microphone in Remote Play through the whole app (Robolectric: no microphone is opened, no console): off by
 * default, RECORD_AUDIO asked for only when turned on (and before a stream if it was revoked), a refusal leaves it off
 * with a message, and a stream with it off never records. [microphone] (a built-in one) and [storedOn] are the TV and
 * the stored choice when the app starts.
 */
@OptIn(ExperimentalTestApi::class)
abstract class MicrophoneAppTest(microphone: Boolean, storedOn: Boolean, console: Console = Ps5) {
    protected val repository = FakeRemotePlayRepository(Result.success(listOf(console))).apply { registered += console.id }
    protected val backend = FakeBackend()
    protected val app = RuntimeEnvironment.getApplication()
    protected val store = StreamSettingsStore.create(app)
    protected val audio: AudioManager = app.getSystemService(AudioManager::class.java)

    init {
        RemotePlaySession.reset()
        remotePlayRepositoryFactory = { repository }
        sessionBackendFactory = { backend }
        inputDevicesFactory = { NoPads }
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_MICROPHONE, microphone)
        if (microphone) shadowOf(audio).setInputDevices(listOf(micDevice(AudioDeviceInfo.TYPE_BUILTIN_MIC)))
        if (storedOn) store.saveMicrophone(true) // else nothing stored: the default
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @After fun tearDown() {
        RemotePlaySession.reset()
        microphoneProbe = ::canRecordMicrophone
        ShadowAudioRecord.clearSource()
        silenceHintMs = SILENCE_HINT_MS
        firstFrameMs = FIRST_FRAME_MS
        reading.set(false)
    }

    /** Whether any recorder was read: the test's frames come only from [frames]; [neverRead] records it. */
    protected val reading = AtomicBoolean()

    protected fun neverRead() = ShadowAudioRecord.setSourceProvider {
        reading.set(true)
        object : ShadowAudioRecord.AudioRecordSource {}
    }

    /** What turning the microphone on asks for: RECORD_AUDIO, and on API 31+ BLUETOOTH_CONNECT for a headset's. */
    protected val asked = listOfNotNull(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.BLUETOOTH_CONNECT.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S },
    )

    protected fun grantAll() = shadowOf(app).grantPermissions(*asked.toTypedArray())

    protected val coordinator get() = RemotePlaySession.coordinator(app)

    protected fun string(@StringRes id: Int) = rule.activity.getString(id)

    protected fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    protected fun shown(@StringRes id: Int) = rule.onAllNodesWithText(string(id)).fetchSemanticsNodes().isNotEmpty()

    /** Settings, Down to the Microphone row; returns its value, shown under its name. */
    protected fun toMicrophoneRow(): String {
        rule.waitUntil(5_000) { rule.focusedLabel() in PrimaryLabels.map(::string) }
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        rule.mainClock.advanceTimeBy(TAB_DEBOUNCE_MS)
        press(Key.DirectionDown)
        val label = string(R.string.settings_microphone)
        repeat(8) { if (rule.focusedLabel()?.startsWith(label) != true) press(Key.DirectionDown) }
        return rule.focusedLabel()!!.removePrefix(label).removePrefix(", ")
    }

    /** Into the choices, on [choice] (On first, Off to its right), and OK. */
    protected fun choose(@StringRes choice: Int) {
        press(Key.DirectionRight)
        if (choice == R.string.choice_off) press(Key.DirectionRight)
        assertEquals(string(choice), rule.focusedLabel())
        press(Key.DirectionCenter)
        rule.waitForIdle()
    }

    protected fun lastRequest() = shadowOf(rule.activity).lastRequestedPermission

    /**
     * The permission dialog's answer, as the platform delivers it to ActivityResultContracts.RequestMultiplePermissions:
     * [granted] for RECORD_AUDIO, [bluetooth] for BLUETOOTH_CONNECT.
     */
    protected fun answer(granted: Boolean, bluetooth: Boolean = granted) {
        val request = lastRequest()!!
        val results = request.requestedPermissions.map { permission ->
            val yes = if (permission == Manifest.permission.BLUETOOTH_CONNECT) bluetooth else granted
            if (yes) shadowOf(app).grantPermissions(permission)
            if (yes) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
        }
        @Suppress("DEPRECATION")
        rule.runOnUiThread { rule.activity.onRequestPermissionsResult(request.requestCode, request.requestedPermissions, results.toIntArray()) }
        rule.waitForIdle()
    }

    /** From the Microphone row: Right to its choices, Down to Test microphone. */
    protected fun toTest() {
        toMicrophoneRow()
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        assertEquals(string(R.string.microphone_test), rule.focusedLabel())
    }

    /** Each frame the recorder gives: every sample [sample]. */
    protected fun frames(sample: Short) = ShadowAudioRecord.setSourceProvider {
        object : ShadowAudioRecord.AudioRecordSource {
            override fun readInDirectBuffer(buffer: ByteBuffer, sizeInBytes: Int, isBlocking: Boolean): Int {
                Thread.sleep(5)
                val shorts = buffer.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
                repeat(sizeInBytes / 2) { shorts.put(it, sample) }
                return sizeInBytes
            }
        }
    }

    /** The level bar's value in percent, from its description; null while no bar shows. */
    protected fun level(): Int? {
        val prefix = string(R.string.microphone_level).substringBefore('%')
        val bar = rule.onAllNodes(SemanticsMatcher("level bar") { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith(prefix) } == true
        }).fetchSemanticsNodes().firstOrNull() ?: return null
        return bar.config[SemanticsProperties.ContentDescription].first().removePrefix(prefix).filter(Char::isDigit).toInt()
    }

    protected fun showsText(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    protected fun play() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        press(Key.DirectionCenter)
    }

    /** The console answers: streaming. */
    protected fun connect() {
        rule.waitUntil(5_000) { backend.sessions.isNotEmpty() }
        backend.sessions.last().events.onConnected()
        rule.waitUntil(5_000) { RemotePlaySession.coordinator(app).state.value is SessionState.Streaming }
    }

    protected fun recorded() = backend.sessions.last().microphone.toList()

    /** From Settings' choices back to the console's Play: Back to the Settings tab, Left to Consoles, Down. */
    protected fun backToPlay() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.mainClock.advanceTimeBy(TAB_DEBOUNCE_MS)
        press(Key.DirectionLeft)
        rule.mainClock.advanceTimeBy(TAB_DEBOUNCE_MS)
        press(Key.DirectionDown)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MicrophoneSettingTest : MicrophoneAppTest(microphone = true, storedOn = false) {
    @Test
    fun offByDefault() {
        assertFalse(store.loadMicrophone())
        assertEquals(string(R.string.choice_off), toMicrophoneRow())
        assertNull("nothing asked just by opening Settings", lastRequest())
    }

    @Test
    fun turningItOnAsksForThePermissionAndKeepsItOnceAllowed() {
        toMicrophoneRow()
        choose(R.string.choice_on)
        assertEquals(asked, lastRequest()!!.requestedPermissions.toList())
        assertFalse("not on before the answer", store.loadMicrophone())
        answer(granted = true)
        assertTrue(store.loadMicrophone())
        press(Key.DirectionLeft)
        assertEquals("${string(R.string.settings_microphone)}, ${string(R.string.choice_on)}", rule.focusedLabel())
    }

    @Test
    fun aRefusalTurnsItBackOffWithAMessage() {
        toMicrophoneRow()
        choose(R.string.choice_on)
        answer(granted = false)
        assertFalse(store.loadMicrophone())
        assertTrue(shown(R.string.microphone_refused))
        press(Key.DirectionLeft)
        assertEquals("${string(R.string.settings_microphone)}, ${string(R.string.choice_off)}", rule.focusedLabel())
    }

    @Test
    fun aBluetoothRefusalWithABluetoothHeadsetTurnsItBackOffSaysWhichPermissionAndRecordsNothing() {
        neverRead()
        shadowOf(audio).setInputDevices(listOf(micDevice(AudioDeviceInfo.TYPE_BUILTIN_MIC), micDevice(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)))
        shadowOf(audio).setAvailableCommunicationDevices(listOf(micDevice(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)))
        toMicrophoneRow()
        choose(R.string.choice_on)
        answer(granted = true, bluetooth = false)
        assertFalse(store.loadMicrophone())
        assertTrue(shown(R.string.microphone_bluetooth_refused))
        assertFalse(shown(R.string.microphone_refused))
        press(Key.DirectionDown) // Test microphone: asks again, and refused records nothing
        press(Key.DirectionCenter)
        answer(granted = true, bluetooth = false)
        assertTrue(shown(R.string.microphone_bluetooth_refused))
        assertNull(level())
        assertFalse(reading.get())
        assertNull("no headset routed", audio.communicationDevice)
    }

    @Test
    fun aBluetoothRefusalWithoutABluetoothHeadsetStillTurnsItOn() {
        toMicrophoneRow()
        choose(R.string.choice_on)
        answer(granted = true, bluetooth = false)
        assertTrue("the built-in microphone needs no Nearby devices", store.loadMicrophone())
        assertFalse(shown(R.string.microphone_bluetooth_refused))
    }

    @Test
    fun aMicrophoneThatGivesNoFramesSaysSoInsteadOfConnectingForever() {
        grantAll()
        val stuck = java.util.concurrent.CountDownLatch(1)
        ShadowAudioRecord.setSourceProvider {
            object : ShadowAudioRecord.AudioRecordSource {
                override fun readInDirectBuffer(buffer: ByteBuffer, sizeInBytes: Int, isBlocking: Boolean): Int {
                    stuck.await(10, java.util.concurrent.TimeUnit.SECONDS) // a read that never returns
                    return sizeInBytes
                }
            }
        }
        firstFrameMs = 300
        try {
            toTest()
            press(Key.DirectionCenter)
            rule.waitUntil(5_000) { shown(R.string.microphone_unopened) }
            assertFalse(shown(R.string.microphone_connecting))
            assertNull(level())
        } finally {
            stuck.countDown()
        }
    }

    @Test
    fun theTestAsksLikeTheOptionAndARefusalRecordsNothing() {
        neverRead()
        toTest()
        press(Key.DirectionCenter)
        assertEquals(asked, lastRequest()!!.requestedPermissions.toList())
        answer(granted = false)
        assertTrue(shown(R.string.microphone_refused))
        assertNull(level())
        assertFalse(reading.get())
        assertFalse("the option itself is left as it was", store.loadMicrophone())
    }

    @Test
    fun theAppDeclaresTheRoutingPermissions() {
        @Suppress("DEPRECATION")
        val declared = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions!!.toList()
        assertTrue(declared.containsAll(listOf(Manifest.permission.MODIFY_AUDIO_SETTINGS, Manifest.permission.BLUETOOTH_CONNECT)))
    }

    @Test
    fun aMicrophoneThatCannotBeOpenedLeavesItOffWithItsChoices() {
        microphoneProbe = { false } // allowed, but another app holds it
        toMicrophoneRow()
        choose(R.string.choice_on)
        answer(granted = true)
        assertFalse(store.loadMicrophone())
        assertTrue(shown(R.string.microphone_unopened))
        assertFalse(shown(R.string.microphone_none))
        assertEquals("the focus stays on the choice", string(R.string.choice_on), rule.focusedLabel())
        press(Key.DirectionRight)
        assertEquals(string(R.string.choice_off), rule.focusedLabel())
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        assertEquals("${string(R.string.settings_microphone)}, ${string(R.string.choice_off)}", rule.focusedLabel())
    }

    @Test
    fun aStreamWithItOffNeverRecords() {
        play()
        connect()
        assertFalse(RemotePlaySession.coordinator(app).microphone.value)
        assertEquals(emptyList<Boolean>(), recorded())
        assertNull(lastRequest())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MicrophoneOnTest : MicrophoneAppTest(microphone = true, storedOn = true) {
    @Test
    fun aStreamWithItOnAndAllowedRecordsOnceStreaming() {
        grantAll()
        play()
        rule.waitUntil(5_000) { backend.sessions.isNotEmpty() }
        assertEquals("connecting: nothing recorded", emptyList<Boolean>(), recorded())
        connect()
        assertEquals(listOf(true), recorded())
        assertNull("already allowed: not asked again", lastRequest())
    }

    @Test
    fun turningItOffDuringAStreamStopsRecordingAtOnce() {
        grantAll()
        toMicrophoneRow()
        // A stream running behind Settings, started as Play starts it with the option on.
        rule.runOnUiThread {
            coordinator.setMicrophone(true)
            assertTrue(coordinator.start(Ps5, store.load()))
        }
        connect()
        assertEquals(listOf(true), recorded())
        choose(R.string.choice_off)
        assertFalse(store.loadMicrophone())
        assertEquals(listOf(true, false), recorded())
    }

    @Test
    fun turnedOffBeforeAStreamItNeverRecords() {
        grantAll()
        toMicrophoneRow()
        choose(R.string.choice_off)
        backToPlay()
        play()
        connect()
        assertEquals(emptyList<Boolean>(), recorded())
        assertFalse(coordinator.microphone.value)
    }

    @Test
    fun aRevokedPermissionIsAskedForAtPlayAndARefusalStreamsWithoutIt() {
        play() // on, but the permission was revoked since it was allowed
        assertEquals(asked, lastRequest()!!.requestedPermissions.toList())
        assertTrue("the stream waits for the answer", backend.sessions.isEmpty())
        answer(granted = false)
        assertFalse(store.loadMicrophone())
        assertEquals(string(R.string.microphone_refused), ShadowToast.getTextOfLatestToast())
        connect()
        assertEquals(emptyList<Boolean>(), recorded())
    }
}

/** The console sleeps: the question comes before its wake-up. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MicrophoneAsleepTest : MicrophoneAppTest(microphone = true, storedOn = true, Ps5.copy(state = ConsoleState.Standby)) {
    private fun wakeAndPlay() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_wake_and_play) }
        press(Key.DirectionCenter)
        assertEquals(asked, lastRequest()!!.requestedPermissions.toList())
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(10))
        assertTrue("the wake waits for the answer", repository.wakeCalls.isEmpty())
    }

    @Test
    fun aQuestionLeftWithoutAnAnswerWakesNothing() {
        wakeAndPlay()
        // As the platform tells it: no permissions, no results.
        @Suppress("DEPRECATION")
        rule.runOnUiThread { rule.activity.onRequestPermissionsResult(lastRequest()!!.requestCode, emptyArray(), IntArray(0)) }
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(10))
        assertTrue(repository.wakeCalls.isEmpty())
        assertTrue(coordinator.state.value.isOver)
        assertTrue("nothing was refused", store.loadMicrophone())
        assertEquals(string(R.string.hero_wake_and_play), rule.focusedLabel())
    }

    // An answer: it plays without the microphone, as on a console that is on.
    @Test
    fun aRefusalWakesAndPlaysWithoutIt() {
        wakeAndPlay()
        answer(granted = false)
        rule.waitUntil(5_000) { repository.wakeCalls.size == 1 }
        assertEquals(string(R.string.microphone_refused), ShadowToast.getTextOfLatestToast())
        assertEquals(SessionState.Connecting(repository.discovered.getOrThrow().single(), waiting = true), coordinator.state.value)
        assertFalse(coordinator.microphone.value)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MicrophoneUnavailableTest : MicrophoneAppTest(microphone = false, storedOn = true) {
    @Test
    fun aTvWithoutAMicrophoneShowsItUnavailableAndNeverRecords() {
        assertEquals(string(R.string.microphone_unavailable), toMicrophoneRow())
        assertTrue(shown(R.string.microphone_none))
        press(Key.DirectionRight) // nothing to choose: the focus stays on the row
        assertTrue(rule.focusedLabel()!!.startsWith(string(R.string.settings_microphone)))
        assertNull(lastRequest())
    }

    @Test
    fun aMicrophonePluggedInLaterShowsWhenSettingsOpens() {
        val usb = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_USB_DEVICE).build()
        shadowOf(app.getSystemService(AudioManager::class.java)).setInputDevices(listOf(usb)) // after the app started
        assertEquals(string(R.string.choice_on), toMicrophoneRow())
        press(Key.DirectionRight)
        assertEquals(string(R.string.choice_on), rule.focusedLabel())
    }

    @Test
    fun aRemoteControlOrVirtualMicrophoneIsNotOffered() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_MICROPHONE, true) // the voice remote's
        shadowOf(audio).setInputDevices(listOf(micDevice(AudioDeviceInfo.TYPE_REMOTE_SUBMIX), micDevice(AudioDeviceInfo.TYPE_TELEPHONY)))
        assertEquals(string(R.string.microphone_unavailable), toMicrophoneRow())
        assertTrue(shown(R.string.microphone_none))
    }

    @Test
    fun aStreamOnATvWithoutAMicrophoneNeverRecords() {
        grantAll()
        play()
        connect()
        assertEquals(emptyList<Boolean>(), recorded())
    }
}

/**
 * API 28 (the Mi Box S, Android 9): a Bluetooth headset is the only microphone; Test microphone records it through the
 * stream's own routing (SCO), shows which microphone and a level, says in words what went wrong, and stops on leaving.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MicrophoneLegacyTest : MicrophoneAppTest(microphone = false, storedOn = false) {
    init {
        shadowOf(audio).setInputDevices(listOf(micDevice(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, "Example Headset")))
        shadowOf(audio).setIsBluetoothScoAvailableOffCall(true)
    }

    private fun sco(state: Int) {
        @Suppress("DEPRECATION")
        app.sendStickyBroadcast(Intent(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED).putExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, state))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun routeUndone() = audio.mode == AudioManager.MODE_NORMAL && !audio.isBluetoothScoOn

    @Test
    fun turningItOnAsksOnlyForTheMicrophone() {
        toMicrophoneRow()
        choose(R.string.choice_on)
        assertEquals(listOf(Manifest.permission.RECORD_AUDIO), lastRequest()!!.requestedPermissions.toList())
    }

    @Test
    fun withOnlyABluetoothHeadsetItTurnsOnThoughAnUnroutedRecorderFindsNothing() {
        microphoneProbe = { false } // as on the box: without SCO up, no input for VOICE_COMMUNICATION
        toMicrophoneRow()
        choose(R.string.choice_on)
        answer(granted = true)
        assertTrue(store.loadMicrophone())
        assertFalse(shown(R.string.microphone_unopened))
        assertTrue("SCO is not left on by turning it on", routeUndone())
    }

    @Test
    fun theTestShowsTheHeadsetAndALevelThatMovesWithSound() {
        grantAll()
        frames(sample = 16_000)
        toTest()
        press(Key.DirectionCenter)
        sco(AudioManager.SCO_AUDIO_STATE_CONNECTED)
        rule.waitUntil(5_000) { (level() ?: 0) > 0 }
        assertTrue(showsText("Example Headset"))
        assertTrue(showsText(string(R.string.microphone_type_bluetooth)))
        assertEquals(AudioManager.MODE_IN_COMMUNICATION, audio.mode)
        assertNull("nothing recorded is kept or asked", lastRequest())
    }

    @Test
    fun silenceShowsTheBarAtZeroThenAHint() {
        grantAll()
        frames(sample = 0)
        silenceHintMs = 300
        toTest()
        press(Key.DirectionCenter)
        sco(AudioManager.SCO_AUDIO_STATE_CONNECTED)
        rule.waitUntil(5_000) { level() != null }
        assertEquals(0, level())
        rule.waitUntil(5_000) { shown(R.string.microphone_quiet) }
        assertEquals(0, level())
    }

    @Test
    fun movingAwayStopsTheTestAndUndoesTheRoute() {
        grantAll()
        frames(sample = 16_000)
        toTest()
        press(Key.DirectionCenter)
        sco(AudioManager.SCO_AUDIO_STATE_CONNECTED)
        rule.waitUntil(5_000) { (level() ?: 0) > 0 }
        press(Key.DirectionUp) // back to On / Off
        rule.waitUntil(5_000) { level() == null }
        assertTrue(routeUndone())
    }

    @Test
    fun leavingSettingsStopsTheTest() {
        grantAll()
        frames(sample = 16_000)
        toTest()
        press(Key.DirectionCenter)
        sco(AudioManager.SCO_AUDIO_STATE_CONNECTED)
        rule.waitUntil(5_000) { (level() ?: 0) > 0 }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.mainClock.advanceTimeBy(TAB_DEBOUNCE_MS)
        press(Key.DirectionLeft) // to Consoles
        rule.mainClock.advanceTimeBy(TAB_DEBOUNCE_MS)
        rule.waitUntil(5_000) { routeUndone() }
    }

    @Test
    fun headphonesThatNeverConnectTheirMicrophoneSaySo() {
        grantAll()
        frames(sample = 16_000)
        toTest()
        press(Key.DirectionCenter)
        sco(AudioManager.SCO_AUDIO_STATE_CONNECTING)
        assertTrue(shown(R.string.microphone_connecting))
        rule.waitUntil(10_000) { shown(R.string.microphone_sco_timeout) }
        assertNull("no bar without a working microphone", level())
        assertTrue(routeUndone())
    }

    @Test
    fun aTvWithoutScoForAppsSaysSoOnTheOptionAndTheTest() {
        shadowOf(audio).setIsBluetoothScoAvailableOffCall(false)
        grantAll()
        toMicrophoneRow()
        choose(R.string.choice_on)
        assertFalse(store.loadMicrophone())
        assertTrue(shown(R.string.microphone_no_sco))
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertTrue(shown(R.string.microphone_no_sco))
        assertNull(level())
        assertTrue(routeUndone())
    }
}

/** A device as AudioManager lists it, named [name]. */
private fun micDevice(type: Int, name: String = "Example $type"): AudioDeviceInfo =
    AudioDeviceInfoBuilder.newBuilder().setType(type).build().also {
        val port = ReflectionHelpers.getField<Any>(it, "mPort")
        ReflectionHelpers.setField(port, "mName", name)
        // The builder maps types as outputs; on newer SDKs the built-in microphone has no output twin.
        if (it.type != type && type == AudioDeviceInfo.TYPE_BUILTIN_MIC) ReflectionHelpers.setField(port, "mType", 0x80000004.toInt())
    }
