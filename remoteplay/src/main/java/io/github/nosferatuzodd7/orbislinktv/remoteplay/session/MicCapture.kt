// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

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
 * and stopping are. [start] and [stop] may come from any thread, but not from [send].
 */
internal class MicCapture(
    private val send: (ByteBuffer) -> Unit,
    /** Called from the capture thread when the recorder fails on its own (not after [stop]); [start] may follow. */
    private val ended: () -> Unit = {},
    private val open: () -> AudioRecord? = ::create,
) {
    private var thread: Thread? = null
    private var record: AudioRecord? = null
    /** The thread that should be capturing; null once stopped or failed. A late old thread never stops a new one. */
    @Volatile private var live: Thread? = null

    /** False when nothing can be recorded (no microphone, no permission, or another app holds it). */
    @Synchronized
    fun start(): Boolean {
        thread?.let { old ->
            if (live === old) return true
            old.join(JOIN_MS) // a failed capture finishing its [ended]: before a fresh recorder
        }
        thread = null
        val record = open()
        if (record == null) {
            Log.i(TAG, "Microphone: none available")
            return false
        }
        try {
            record.startRecording()
        } catch (e: IllegalStateException) {
            record.release()
            Log.i(TAG, "Microphone: could not start")
            return false
        }
        this.record = record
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
        Log.i(TAG, "Microphone stopped")
    }

    private fun capture(record: AudioRecord) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val frame = ByteBuffer.allocateDirect(FRAME_BYTES).order(ByteOrder.nativeOrder())
        val me = Thread.currentThread()
        var failed = false
        try {
            while (live === me) {
                frame.clear()
                val read = record.read(frame, FRAME_BYTES) // blocking: a full frame, or an error (or 0 once stopped)
                if (read <= 0) {
                    failed = live === me
                    if (failed) live = null
                    break
                }
                if (read == FRAME_BYTES) send(frame)
            }
        } finally {
            try {
                record.stop()
            } catch (e: IllegalStateException) {
                // stop() got there first
            }
            record.release()
        }
        if (failed) {
            Log.w(TAG, "Microphone read failed; stopped")
            ended()
        }
    }

    companion object {
        private const val TAG = "OrbisLinkMic"
        private const val JOIN_MS = 500L
        const val RATE = 48_000
        /** 480 samples: session-jni.c's OLTV_MIC_FRAME_SAMPLES. */
        const val FRAME_BYTES = 480 * 2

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
