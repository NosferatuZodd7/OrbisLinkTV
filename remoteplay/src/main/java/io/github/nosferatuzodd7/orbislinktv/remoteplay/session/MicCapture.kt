// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * This TV's microphone for voice chat: an AudioRecord on the VOICE_COMMUNICATION source (the platform's echo
 * cancellation, on TVs that have it), 48 kHz mono 16-bit, read on its own thread in 10 ms frames, the frame session-jni.c
 * encodes, each handed to [send] at position 0. The audio goes nowhere else: never stored, never logged; only starting
 * and stopping are. [start] and [stop] may come from any thread, but not from [send].
 */
internal class MicCapture(private val send: (ByteBuffer) -> Unit) {
    private var thread: Thread? = null
    @Volatile private var running = false

    /** False when nothing can be recorded (no microphone, no permission, or another app holds it). */
    @Synchronized
    fun start(): Boolean {
        if (thread != null) return true
        val record = create()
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
        running = true
        thread = Thread({ capture(record) }, "OrbisLinkMic").apply { start() }
        Log.i(TAG, "Microphone started")
        return true
    }

    /** Returns once the thread has ended and the recorder is released: at most one 10 ms read later. */
    @Synchronized
    fun stop() {
        val t = thread ?: return
        running = false
        t.join()
        thread = null
        Log.i(TAG, "Microphone stopped")
    }

    private fun capture(record: AudioRecord) {
        val frame = ByteBuffer.allocateDirect(FRAME_BYTES).order(ByteOrder.nativeOrder())
        try {
            while (running) {
                frame.clear()
                val read = record.read(frame, FRAME_BYTES) // blocking: a full frame, or an error
                if (read < 0) {
                    Log.w(TAG, "Microphone read failed ($read); stopped")
                    break
                }
                if (read == FRAME_BYTES) send(frame)
            }
        } finally {
            record.stop()
            record.release()
        }
    }

    companion object {
        private const val TAG = "OrbisLinkMic"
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
