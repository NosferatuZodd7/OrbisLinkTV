// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * This TV's microphone for voice chat: an AudioRecord on the VOICE_COMMUNICATION source (the platform's echo
 * cancellation, on TVs that have it), 48 kHz mono 16-bit, read on its own thread in 10 ms frames, the frame session-jni.c
 * encodes, each handed to [send] at position 0. The audio goes nowhere else: never stored, never logged; only starting
 * and stopping (and which kind of microphone) are. [start] and [stop] may come from any thread, but not from [send].
 * With a [route], the microphone is picked and routed first (a Bluetooth headset's call path), and undone at the end.
 */
class MicCapture(
    private val send: (ByteBuffer) -> Unit,
    /** Called from the capture thread when the recorder fails on its own (not after [stop]); [start] may follow. */
    private val ended: () -> Unit = {},
    private val route: MicRoute? = null,
    private val open: () -> AudioRecord? = ::create,
) {
    private var thread: Thread? = null
    /** Set by [start], or by the capture thread when a Bluetooth headset's SCO had to come up first. */
    @Volatile private var record: AudioRecord? = null
    /** The thread that should be capturing; null once stopped or failed. A late old thread never stops a new one. */
    @Volatile private var live: Thread? = null

    /** Why the last [start] returned false or the capture ended on its own; null while it works or after [stop]. */
    @Volatile var problem: MicProblem? = null
        private set

    /** The microphone being recorded, as [route] picked it; null without a route or when stopped. */
    @Volatile var device: AudioDeviceInfo? = null
        private set

    /** False when nothing can be recorded (no microphone, no permission, or another app holds it). */
    @Synchronized
    fun start(): Boolean {
        thread?.let { old ->
            if (live === old) return true
            old.join(JOIN_MS) // a failed capture finishing its [ended]: before a fresh recorder
        }
        thread = null
        device = null
        problem = route?.begin()
        if (problem != null) return false
        // API 28-30, Bluetooth headset: no input exists for it until SCO is up, so the capture thread opens it then.
        val record = if (route?.needsSco == true) null else opened() ?: return fail()
        this.record = record
        device = route?.input
        thread = Thread({ capture(record) }, "OrbisLinkMic").also { live = it; it.start() }
        Log.i(TAG, "Microphone started")
        return true
    }

    /**
     * Stops the recorder, which ends a blocking read, and waits at most [JOIN_MS] for the thread; the thread releases the
     * recorder on its way out, so a read that never returns delays only the release, never the caller.
     */
    @Synchronized
    fun stop() {
        val t = thread ?: return
        live = null
        try {
            record?.stop()
        } catch (e: IllegalStateException) {
            // already stopped and released by the thread
        }
        t.join(JOIN_MS)
        thread = null
        record = null
        device = null
        problem = null
        route?.end()
        Log.i(TAG, "Microphone stopped")
    }

    private fun fail(): Boolean {
        route?.end()
        problem = MicProblem.Unopened
        return false
    }

    /** A started recorder on the routed microphone; null when it cannot be opened or started. */
    private fun opened(): AudioRecord? {
        val record = open()
        if (record == null) {
            Log.i(TAG, "Microphone: none available")
            return null
        }
        route?.input?.let(record::setPreferredDevice)
        try {
            record.startRecording()
        } catch (e: IllegalStateException) {
            record.release()
            Log.i(TAG, "Microphone: could not start")
            return null
        }
        return record
    }

    private fun capture(first: AudioRecord?) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val frame = ByteBuffer.allocateDirect(FRAME_BYTES).order(ByteOrder.nativeOrder())
        val me = Thread.currentThread()
        var failure: MicProblem? = null
        var record = first
        try {
            failure = route?.awaitReady { live === me }
            if (record == null && failure == null && live === me) {
                record = opened()
                this.record = record // for stop(): set before the loop checks live, so a stop() in between is still seen
                if (record == null) failure = MicProblem.Unopened
            }
            var count = 0
            while (record != null && failure == null && live === me) {
                frame.clear()
                val read = record.read(frame, FRAME_BYTES) // blocking: a full frame, or an error (or 0 once stopped)
                if (read <= 0) failure = MicProblem.ReadFailed
                else if (++count % LOST_CHECK_FRAMES == 0 && route?.lost() == true) failure = MicProblem.ScoLost
                else if (read == FRAME_BYTES && live === me) send(frame) // not a frame read as stop() came
            }
            if (failure != null && live === me) live = null else failure = null // after stop(): not a failure
        } finally {
            try {
                record?.stop()
            } catch (e: IllegalStateException) {
                // stop() got there first
            }
            record?.release()
        }
        if (failure != null) {
            problem = failure
            route?.end()
            Log.w(TAG, "Microphone stopped: $failure")
            ended()
        }
    }

    companion object {
        private const val TAG = "OrbisLinkMic"
        private const val JOIN_MS = 500L
        const val RATE = 48_000
        /** 480 samples: session-jni.c's OLTV_MIC_FRAME_SAMPLES. */
        const val FRAME_BYTES = 480 * 2
        /** How often (in frames, 10 ms each) a Bluetooth headset is checked for still being there. */
        private const val LOST_CHECK_FRAMES = 25

        /** An initialised recorder, not started; null when this TV cannot record (or RECORD_AUDIO is not granted). */
        fun create(): AudioRecord? {
            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (min <= 0) return null
            val record = try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(min, FRAME_BYTES * 4),
                )
            } catch (e: SecurityException) {
                return null
            } catch (e: IllegalArgumentException) {
                return null
            }
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                return null
            }
            return record
        }
    }
}

/**
 * Whether this TV can record: a recorder for the stream's format initialises. Nothing is recorded (the recorder is
 * released at once). Needs RECORD_AUDIO; false without it.
 */
fun canRecordMicrophone(): Boolean = MicCapture.create()?.let { it.release(); true } ?: false
