// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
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
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import io.github.nosferatuzodd7.orbislinktv.session.StreamSettingsStore
import io.github.nosferatuzodd7.orbislinktv.session.microphoneProbe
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
import org.robolectric.shadows.ShadowToast

/**
 * Settings → Microphone in Remote Play through the whole app (Robolectric: no microphone is opened, no console): off by
 * default, RECORD_AUDIO asked for only when turned on (and before a stream if it was revoked), a refusal leaves it off
 * with a message, and a stream with it off never records. [microphone] and [storedOn] are the TV and the stored choice
 * when the app starts.
 */
@OptIn(ExperimentalTestApi::class)
abstract class MicrophoneAppTest(microphone: Boolean, storedOn: Boolean) {
    protected val backend = FakeBackend()
    protected val app = RuntimeEnvironment.getApplication()
    protected val store = StreamSettingsStore.create(app)

    init {
        RemotePlaySession.reset()
        remotePlayRepositoryFactory = { FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { registered += Ps5.id } }
        sessionBackendFactory = { backend }
        inputDevicesFactory = { NoPads }
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_MICROPHONE, microphone)
        if (storedOn) store.saveMicrophone(true) // else nothing stored: the default
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @After fun tearDown() {
        RemotePlaySession.reset()
        microphoneProbe = ::canRecordMicrophone
    }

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

    /** The permission dialog's answer, as the platform delivers it to ActivityResultContracts.RequestPermission. */
    protected fun answer(granted: Boolean) {
        val request = lastRequest()!!
        if (granted) shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val result = if (granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
        @Suppress("DEPRECATION")
        rule.runOnUiThread { rule.activity.onRequestPermissionsResult(request.requestCode, request.requestedPermissions, intArrayOf(result)) }
        rule.waitForIdle()
    }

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
        assertEquals(listOf(Manifest.permission.RECORD_AUDIO), lastRequest()!!.requestedPermissions.toList())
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
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        play()
        rule.waitUntil(5_000) { backend.sessions.isNotEmpty() }
        assertEquals("connecting: nothing recorded", emptyList<Boolean>(), recorded())
        connect()
        assertEquals(listOf(true), recorded())
        assertNull("already allowed: not asked again", lastRequest())
    }

    @Test
    fun turningItOffDuringAStreamStopsRecordingAtOnce() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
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
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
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
        assertEquals(listOf(Manifest.permission.RECORD_AUDIO), lastRequest()!!.requestedPermissions.toList())
        assertTrue("the stream waits for the answer", backend.sessions.isEmpty())
        answer(granted = false)
        assertFalse(store.loadMicrophone())
        assertEquals(string(R.string.microphone_refused), ShadowToast.getTextOfLatestToast())
        connect()
        assertEquals(emptyList<Boolean>(), recorded())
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
    fun aStreamOnATvWithoutAMicrophoneNeverRecords() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        play()
        connect()
        assertEquals(emptyList<Boolean>(), recorded())
    }
}
