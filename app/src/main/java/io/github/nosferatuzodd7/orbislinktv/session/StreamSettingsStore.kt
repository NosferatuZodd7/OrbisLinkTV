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

    companion object {
        private const val RESOLUTION = "resolution"
        private const val FPS = "fps"
        private const val BITRATE = "bitrate_kbps"
        private const val CODEC = "codec"

        fun create(context: Context) = StreamSettingsStore(context.getSharedPreferences("stream_settings", Context.MODE_PRIVATE))
    }
}

/** Each setting is one button that steps through its values: the D-pad-friendly form of a picker. */
object SettingSteps {
    /** null is "Auto": the resolution's own bitrate. */
    val bitrates = listOf(null, 5000, 10000, 15000, 20000, 30000)

    fun resolution(s: StreamSettings) = s.copy(resolution = Resolution.entries[(s.resolution.ordinal + 1) % Resolution.entries.size])

    fun fps(s: StreamSettings) = s.copy(fps = if (s.fps == 60) 30 else 60)

    fun bitrate(s: StreamSettings) = s.copy(bitrateKbps = bitrates[(bitrates.indexOf(s.bitrateKbps) + 1) % bitrates.size])

    /** HEVC is offered only when [hevcAllowed] (a PS5 and a decoder on this TV). */
    fun codec(s: StreamSettings, hevcAllowed: Boolean) =
        s.copy(codec = if (s.codec == VideoCodec.H264 && hevcAllowed) VideoCodec.H265 else VideoCodec.H264)
}
