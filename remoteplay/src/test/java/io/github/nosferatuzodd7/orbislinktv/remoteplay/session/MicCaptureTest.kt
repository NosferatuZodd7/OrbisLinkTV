// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

import android.media.AudioRecord
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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
