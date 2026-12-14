// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRouting
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.SystemClock
import android.util.Log
import java.nio.ByteBuffer

/**
 * Plays the console's decoded audio (16-bit PCM). audio-decoder.c creates it and calls [open], [write] and [close]
 * by name, all from its output thread only.
 *
 * An AudioTrack, not AAudio: the audio policy moves a track to the new output device by itself when Bluetooth
 * headphones connect or go, where the AAudio stream went silent on a Bluetooth route. Over Bluetooth (A2DP) the buffer
 * is larger than on a wired route, but kept short, as the Bluetooth link itself adds about 150-250 ms. No low-latency
 * performance mode is asked for on any route. The track is never paused or stopped while the session runs. Every API
 * used here is on API 28.
 *
 * The queue is frames written minus the playback head: what sits in the track's own buffer, not yet taken by the
 * mixer. A non-blocking write never queues more than the buffer holds, so the buffer size bounds the latency we add;
 * the drop cap only matters when the device's minimum buffer is larger than the cap.
 */
internal class PcmSink {
    private var track: AudioTrack? = null
    private var channels = 0
    private var rate = 0
    private var bluetooth = false // the route [track] was sized for
    private var written = 0L // frames written to [track]
    private var dropping = false
    private var lastRecreateMs = -RECREATE_INTERVAL_MS
    private var framesSinceUnderrunCheck = 0L
    private var underruns = 0
    private var underrunChecks = 0
    private val timestamp = AudioTimestamp()

    @Volatile private var rerouted = false
    private val onRouting = AudioRouting.OnRoutingChangedListener { rerouted = true } // on the main looper

    fun open(channels: Int, rate: Int) {
        this.channels = channels
        this.rate = rate
        if (!create()) Log.w(TAG, "No audio output for $channels channels at $rate Hz; retrying while the stream runs")
    }

    /** [size] bytes from [pcm]'s position. Never blocks: past the latency cap, or with a full buffer, audio is dropped. */
    fun write(pcm: ByteBuffer, size: Int) {
        problem()?.let(::recreate)
        val t = track ?: return
        if (t.playState != AudioTrack.PLAYSTATE_PLAYING) return
        val frameBytes = channels * 2
        val queued = (written - t.playbackHeadPosition.toLong()) and 0xFFFFFFFFL // the head wraps as an unsigned int
        dropping = dropAudio(queued, rate, bluetooth, dropping)
        if (dropping) return
        val r = t.write(pcm, size, AudioTrack.WRITE_NON_BLOCKING)
        if (r < 0) {
            recreate("write failed ($r)")
            return
        }
        written += r / frameBytes
        framesSinceUnderrunCheck += r / frameBytes
        if (framesSinceUnderrunCheck >= rate * UNDERRUN_LOG_SECONDS) {
            framesSinceUnderrunCheck = 0
            val count = t.underrunCount
            if (count > underruns) Log.i(TAG, "Audio underruns: ${count - underruns} in about $UNDERRUN_LOG_SECONDS s")
            underruns = count
            if (++underrunChecks % (60 / UNDERRUN_LOG_SECONDS) == 0) logLatency(t)
        }
    }

    /** Once a minute: how long a frame written now takes to be played, as far as the output reports it. */
    private fun logLatency(t: AudioTrack) {
        if (!Log.isLoggable(TAG, Log.DEBUG) || !t.getTimestamp(timestamp)) return
        val sinceTimestampFrames = (System.nanoTime() - timestamp.nanoTime) * rate / 1_000_000_000L
        val pending = written - timestamp.framePosition - sinceTimestampFrames
        Log.d(TAG, "Audio latency: about ${pending * 1000 / rate} ms (${t.bufferSizeInFrames * 1000L / rate} ms buffer)")
    }

    fun close() = release()

    private fun problem(): String? {
        val t = track
        return when {
            t == null -> "there was none"
            t.playState != AudioTrack.PLAYSTATE_PLAYING -> "it was not playing"
            rerouted && isBluetooth(t.routedDevice?.type) != bluetooth -> "the output device changed"
            else -> {
                rerouted = false
                null
            }
        }
    }

    private fun recreate(why: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastRecreateMs < RECREATE_INTERVAL_MS) return
        lastRecreateMs = now
        Log.i(TAG, "Recreating the audio output: $why")
        release()
        create()
    }

    private fun create(): Boolean {
        var t = build(bluetooth) ?: return false
        val routedToBluetooth = isBluetooth(t.routedDevice?.type)
        if (routedToBluetooth != bluetooth) { // sized for the wrong route: once more with the right size
            t.release()
            bluetooth = routedToBluetooth
            t = build(bluetooth) ?: return false
        }
        rerouted = false
        t.addOnRoutingChangedListener(onRouting, null)
        try {
            t.play()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Audio output could not start", e)
            t.removeOnRoutingChangedListener(onRouting)
            t.release()
            return false
        }
        track = t
        written = 0
        dropping = false
        framesSinceUnderrunCheck = 0
        underrunChecks = 0
        underruns = t.underrunCount
        val route = if (bluetooth) "Bluetooth" else "wired or built-in"
        Log.i(TAG, "Audio output: $channels ch, $rate Hz, ${t.bufferSizeInFrames * 1000L / rate} ms buffer, $route")
        return true
    }

    private fun build(bluetooth: Boolean): AudioTrack? {
        val mask = channelMask(channels) ?: return null
        val minBuffer = AudioTrack.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) return null
        val t = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(mask)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(bufferBytes(rate, channels * 2, minBuffer, bluetooth))
                .build()
        } catch (e: RuntimeException) { // IllegalArgumentException, UnsupportedOperationException
            Log.w(TAG, "Audio output could not be created", e)
            return null
        }
        if (t.state != AudioTrack.STATE_INITIALIZED) {
            t.release()
            return null
        }
        return t
    }

    private fun release() {
        track?.let {
            it.removeOnRoutingChangedListener(onRouting)
            it.stop()
            it.release()
        }
        track = null
    }

    companion object {
        private const val TAG = "OrbisLinkAudio"
        private const val RECREATE_INTERVAL_MS = 1000L
        private const val UNDERRUN_LOG_SECONDS = 10

        fun channelMask(channels: Int): Int? = when (channels) {
            1 -> AudioFormat.CHANNEL_OUT_MONO
            2 -> AudioFormat.CHANNEL_OUT_STEREO
            else -> null // the Opus header is mapping family 0: one or two channels
        }

        fun isBluetooth(deviceType: Int?): Boolean =
            deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || deviceType == AudioDeviceInfo.TYPE_HEARING_AID

        /** Bluetooth: ~160 ms or twice the minimum, as A2DP drains in bursts. Otherwise ~80 ms, for low latency. */
        fun bufferBytes(rate: Int, frameBytes: Int, minBufferBytes: Int, bluetooth: Boolean): Int {
            fun ms(ms: Int) = rate * ms / 1000 * frameBytes
            return if (bluetooth) maxOf(ms(160), minBufferBytes * 2) else maxOf(ms(80), minBufferBytes)
        }

        /** The latency cap: start dropping above the high mark, play again once under the low one. */
        fun dropAudio(queuedFrames: Long, rate: Int, bluetooth: Boolean, dropping: Boolean): Boolean {
            val queuedMs = queuedFrames * 1000 / rate
            return if (bluetooth) {
                if (dropping) queuedMs > 180 else queuedMs > 300
            } else {
                if (dropping) queuedMs > 150 else queuedMs > 250
            }
        }
    }
}
