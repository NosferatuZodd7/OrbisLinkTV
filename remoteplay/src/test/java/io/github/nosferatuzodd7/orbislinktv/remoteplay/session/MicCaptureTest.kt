// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecord
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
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
import org.robolectric.shadows.ShadowAudioRecord

/** MicCapture on Robolectric's AudioRecord: each read returns [result] (a full frame by default) after 2 ms. */
@RunWith(RobolectricTestRunner::class)
class MicCaptureTest {
    private val records = CopyOnWriteArrayList<AudioRecord>()
    @Volatile private var result = MicCapture.FRAME_BYTES
    private val frames = AtomicInteger()
    private val ended = CountDownLatch(1)

    init {
        ShadowAudioRecord.setSourceProvider { record ->
            records.addIfAbsent(record) // asked on each read
            object : ShadowAudioRecord.AudioRecordSource {
                override fun readInDirectBuffer(buffer: ByteBuffer, sizeInBytes: Int, isBlocking: Boolean): Int {
                    Thread.sleep(2)
                    return result
                }
            }
        }
    }

    private val mic = MicCapture(send = { frames.incrementAndGet() }, ended = { ended.countDown() })

    @After fun tearDown() {
        mic.stop()
        ShadowAudioRecord.clearSource()
    }

    private fun waitFor(what: String, check: () -> Boolean) {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!check()) {
            assertTrue(what, System.nanoTime() < until)
            Thread.sleep(5)
        }
    }

    private fun micThreads() = Thread.getAllStackTraces().keys.filter { it.name == "OrbisLinkMic" && it.isAlive }

    @Test
    fun framesReachSendUntilStopThenTheRecorderIsReleased() {
        assertTrue(mic.start())
        waitFor("frames sent") { frames.get() >= 3 }
        mic.stop()
        assertEquals("thread ended", emptyList<Thread>(), micThreads())
        val sent = frames.get()
        Thread.sleep(50)
        assertEquals("nothing after stop", sent, frames.get())
        assertEquals(AudioRecord.STATE_UNINITIALIZED, records.single().state) // released
    }

    @Test
    fun noUsableRecorderIsFalse() {
        val none = MicCapture(send = { frames.incrementAndGet() }, open = { null })
        assertFalse(none.start())
        none.stop() // nothing to stop
        assertEquals(0, frames.get())
    }

    @Test
    fun aReadErrorIsReportedAndAFreshRecorderStartsAfter() {
        result = AudioRecord.ERROR_INVALID_OPERATION
        assertTrue(mic.start())
        assertTrue("the end is reported", ended.await(5, TimeUnit.SECONDS))
        waitFor("thread ended") { micThreads().isEmpty() }
        assertEquals(AudioRecord.STATE_UNINITIALIZED, records.single().state)

        result = MicCapture.FRAME_BYTES
        assertTrue(mic.start()) // the dead thread is not taken as running
        waitFor("frames from a new recorder") { frames.get() >= 1 }
        assertEquals(2, records.size)
    }

    @Test
    fun zeroBytesReadIsAFailureNotABusyLoop() {
        result = 0
        assertTrue(mic.start())
        assertTrue(ended.await(5, TimeUnit.SECONDS))
        assertEquals(0, frames.get())
    }
}

/**
 * MicCapture with [MicRoute] on API 28 (the Mi Box S): a Bluetooth headset's recorder is opened, and its frames read,
 * only once its SCO is up, and the route is undone however the capture ends. As on the box, where the headset is the
 * only input, a recorder opens only while SCO is connected ([open]); Robolectric's would open at any time.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MicCaptureRouteTest {
    private val app = RuntimeEnvironment.getApplication()
    private val audio = app.getSystemService(AudioManager::class.java)
    private val records = CopyOnWriteArrayList<AudioRecord>()
    @Volatile private var result = MicCapture.FRAME_BYTES
    private val frames = AtomicInteger()
    private val ended = CountDownLatch(1)
    private val headset = device(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, "Example Headset")
    @Volatile private var connected = false
    private val open = { if (connected) MicCapture.create() else null }

    init {
        ShadowAudioRecord.setSourceProvider { record ->
            records.addIfAbsent(record)
            object : ShadowAudioRecord.AudioRecordSource {
                override fun readInDirectBuffer(buffer: ByteBuffer, sizeInBytes: Int, isBlocking: Boolean): Int {
                    Thread.sleep(2)
                    return result
                }
            }
        }
        shadowOf(audio).setInputDevices(listOf(device(AudioDeviceInfo.TYPE_BUILTIN_MIC), headset))
        shadowOf(audio).setIsBluetoothScoAvailableOffCall(true)
    }

    private val mic = MicCapture(send = { frames.incrementAndGet() }, ended = { ended.countDown() }, route = MicRoute(app, scoWaitMs = 300), open = open)

    private fun sco(state: Int) {
        connected = state == AudioManager.SCO_AUDIO_STATE_CONNECTED
        app.scoState(state)
    }

    @After fun tearDown() {
        mic.stop()
        ShadowAudioRecord.clearSource()
    }

    private fun assertRouteUndone() {
        assertEquals(AudioManager.MODE_NORMAL, audio.mode)
        assertFalse(audio.isBluetoothScoOn)
    }

    @Test
    fun theHeadsetIsRecordedOnceScoConnectsAndUndoneOnStop() {
        assertTrue(mic.start())
        assertEquals(headset, mic.device)
        assertEquals(AudioManager.MODE_IN_COMMUNICATION, audio.mode)
        Thread.sleep(100)
        assertEquals("nothing read before SCO is up", 0, frames.get())
        sco(AudioManager.SCO_AUDIO_STATE_CONNECTED)
        waitUntil("frames once connected") { frames.get() >= 3 }
        mic.stop()
        assertRouteUndone()
        assertNull(mic.problem)
        assertEquals(AudioRecord.STATE_UNINITIALIZED, records.single().state)
    }

    @Test
    fun scoThatNeverConnectsEndsTheCaptureAndSaysSo() {
        assertTrue(mic.start())
        assertTrue(ended.await(5, TimeUnit.SECONDS))
        assertEquals(MicProblem.ScoTimeout, mic.problem)
        assertEquals(0, frames.get())
        assertEquals("never read", emptyList<AudioRecord>(), records)
        assertRouteUndone()
    }

    @Test
    fun scoDroppingMidCaptureEndsItAndSaysSo() {
        assertTrue(mic.start())
        sco(AudioManager.SCO_AUDIO_STATE_CONNECTED)
        waitUntil("frames") { frames.get() >= 3 }
        sco(AudioManager.SCO_AUDIO_STATE_DISCONNECTED)
        assertTrue(ended.await(5, TimeUnit.SECONDS))
        assertEquals(MicProblem.ScoLost, mic.problem)
        assertRouteUndone()
    }

    @Test
    fun aReadFailureUndoesTheRoute() {
        result = AudioRecord.ERROR_INVALID_OPERATION
        assertTrue(mic.start())
        sco(AudioManager.SCO_AUDIO_STATE_CONNECTED)
        assertTrue(ended.await(5, TimeUnit.SECONDS))
        assertEquals(MicProblem.ReadFailed, mic.problem)
        assertRouteUndone()
    }

    @Test
    fun noUsableMicrophoneOpensNothing() {
        shadowOf(audio).setInputDevices(listOf(device(AudioDeviceInfo.TYPE_REMOTE_SUBMIX)))
        assertFalse(mic.start())
        assertEquals(MicProblem.NoInput, mic.problem)
        assertEquals(emptyList<AudioRecord>(), records)
        assertRouteUndone()
    }

    @Test
    fun aRecorderThatDoesNotOpenOnceConnectedSaysSoAndUndoesTheRoute() {
        val unopened = MicCapture(send = {}, ended = { ended.countDown() }, route = MicRoute(app, scoWaitMs = 300), open = { null })
        assertTrue("SCO first: the recorder is opened once it is up", unopened.start())
        sco(AudioManager.SCO_AUDIO_STATE_CONNECTED)
        assertTrue(ended.await(5, TimeUnit.SECONDS))
        assertEquals(MicProblem.Unopened, unopened.problem)
        assertRouteUndone()
    }

    @Test
    fun withoutBluetoothTheRecorderOpensAtOnceAndAFailureIsImmediate() {
        shadowOf(audio).setInputDevices(listOf(device(AudioDeviceInfo.TYPE_BUILTIN_MIC)))
        val unopened = MicCapture(send = {}, route = MicRoute(app), open = { null })
        assertFalse(unopened.start())
        assertEquals(MicProblem.Unopened, unopened.problem)
        assertRouteUndone()
    }

    private fun waitUntil(what: String, check: () -> Boolean) {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!check()) {
            assertTrue(what, System.nanoTime() < until)
            Thread.sleep(5)
        }
    }
}
