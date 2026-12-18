// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.session

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.Resolution
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.StreamSettings
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.VideoCodec

/** The stream settings, in the app's private SharedPreferences (not secret). Unknown or broken values fall back to defaults. */
class StreamSettingsStore(private val prefs: SharedPreferences) {
    fun load(): StreamSettings {
        val defaults = StreamSettings()
        return try {
            StreamSettings(
                resolution = prefs.getString(RESOLUTION, null)?.let(Resolution::valueOf) ?: defaults.resolution,
                fps = prefs.getInt(FPS, defaults.fps),
                bitrateKbps = prefs.getInt(BITRATE, 0).takeIf { it > 0 },
                codec = prefs.getString(CODEC, null)?.let(VideoCodec::valueOf) ?: defaults.codec,
            )
        } catch (e: IllegalArgumentException) { // a value this version does not know
            defaults
        }
    }

    fun save(settings: StreamSettings) {
        prefs.edit {
            putString(RESOLUTION, settings.resolution.name)
            putInt(FPS, settings.fps)
            putInt(BITRATE, settings.bitrateKbps ?: 0)
            putString(CODEC, settings.codec.name)
        }
    }

    /** Settings → Microphone in Remote Play: off unless the user turned it on (MicrophoneSetting). */
    fun loadMicrophone() = prefs.getBoolean(MICROPHONE, false)

    fun saveMicrophone(on: Boolean) = prefs.edit { putBoolean(MICROPHONE, on) }

    fun loadPicture() =
        PictureOffset(prefs.getInt(PICTURE_X, 0), prefs.getInt(PICTURE_Y, 0), prefs.getInt(PICTURE_SIZE, PictureOffset.FULL)).moved(0, 0).resized(0)

    fun savePicture(picture: PictureOffset) = prefs.edit {
        putInt(PICTURE_X, picture.x)
        putInt(PICTURE_Y, picture.y)
        putInt(PICTURE_SIZE, picture.size)
    }

    companion object {
        private const val PICTURE_X = "picture_x"
        private const val PICTURE_Y = "picture_y"
        private const val PICTURE_SIZE = "picture_size"
        private const val RESOLUTION = "resolution"
        private const val FPS = "fps"
        private const val BITRATE = "bitrate_kbps"
        private const val CODEC = "codec"
        private const val MICROPHONE = "microphone"

        fun create(context: Context) = StreamSettingsStore(context.getSharedPreferences("stream_settings", Context.MODE_PRIVATE))
    }
}

/**
 * Where the stream sits on the screen, in thousandths of its width and height; (0, 0) is where Android puts it. For a
 * TV or projector whose picture is shifted against its frame. Kept within [MAX] each way. [size] shrinks it, both ways
 * alike so it stays 16:9, for a TV that cuts the edges off (overscan): from [FULL] down to [MIN_SIZE], 1 % a step.
 */
data class PictureOffset(val x: Int = 0, val y: Int = 0, val size: Int = FULL) {
    fun moved(dx: Int, dy: Int) = copy(x = (x + dx).coerceIn(-MAX, MAX), y = (y + dy).coerceIn(-MAX, MAX))

    fun resized(d: Int) = copy(size = (size + d).coerceIn(MIN_SIZE, FULL))

    companion object {
        const val MAX = 150
        const val STEP = 5
        const val FULL = 1000
        const val MIN_SIZE = 800
        const val SIZE_STEP = 10
    }
}

/** Each setting is one button that steps through its values, [by] one up (+1) or down (-1), round: a D-pad picker. */
object SettingSteps {
    /** null is "Auto": the resolution's own bitrate. */
    val bitrates = listOf(null, 5000, 10000, 15000, 20000, 30000)

    fun resolution(s: StreamSettings, by: Int = 1) =
        s.copy(resolution = Resolution.entries[Math.floorMod(s.resolution.ordinal + by, Resolution.entries.size)])

    fun fps(s: StreamSettings) = s.copy(fps = if (s.fps == 60) 30 else 60)

    fun bitrate(s: StreamSettings, by: Int = 1) = s.copy(bitrateKbps = bitrates[Math.floorMod(bitrates.indexOf(s.bitrateKbps) + by, bitrates.size)])

    /**
     * HEVC can be chosen only where [hevcAllowed] (a PS5 and a decoder on this TV); elsewhere the stored codec stays as it
     * is, since it is every console's setting.
     */
    fun codec(s: StreamSettings, hevcAllowed: Boolean) =
        if (!hevcAllowed) s else s.copy(codec = if (s.codec == VideoCodec.H264) VideoCodec.H265 else VideoCodec.H264)
}
