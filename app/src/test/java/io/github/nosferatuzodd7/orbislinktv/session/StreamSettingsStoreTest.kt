// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.session

import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.Resolution
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.StreamSettings
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.VideoCodec
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class StreamSettingsStoreTest {
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("stream_settings_test", android.content.Context.MODE_PRIVATE)

    @Test
    fun savesAndLoadsEveryField() {
        val store = StreamSettingsStore(prefs)
        assertEquals(StreamSettings(), store.load())
        val custom = StreamSettings(Resolution.P1080, fps = 30, bitrateKbps = 20000, codec = VideoCodec.H265)
        store.save(custom)
        assertEquals(custom, StreamSettingsStore(prefs).load())
    }

    @Test
    fun unknownStoredValuesFallBackToDefaults() {
        prefs.edit().putString("resolution", "P4320").putInt("fps", 120).apply()
        assertEquals(StreamSettings(), StreamSettingsStore(prefs).load())
    }

    @Test
    fun stepsCycleThroughChiakiValuesOnly() {
        var s = StreamSettings(Resolution.P360)
        val seen = List(4) { s.resolution.also { s = SettingSteps.resolution(s) } }
        assertEquals(Resolution.entries, seen)
        assertEquals(30, SettingSteps.fps(StreamSettings(fps = 60)).fps)
        assertEquals(5000, SettingSteps.bitrate(StreamSettings()).bitrateKbps)
        assertEquals(null, SettingSteps.bitrate(StreamSettings(bitrateKbps = 30000)).bitrateKbps)
        // HEVC only when allowed (PS5 + decoder); otherwise the step stays on H.264.
        assertEquals(VideoCodec.H264, SettingSteps.codec(StreamSettings(), hevcAllowed = false).codec)
        assertEquals(VideoCodec.H265, SettingSteps.codec(StreamSettings(), hevcAllowed = true).codec)
        // Down as well as up, round; a console that cannot use HEVC leaves the stored choice alone.
        assertEquals(Resolution.entries.last(), SettingSteps.resolution(StreamSettings(resolution = Resolution.entries.first()), by = -1).resolution)
        assertEquals(30000, SettingSteps.bitrate(StreamSettings(), by = -1).bitrateKbps)
        assertEquals(VideoCodec.H265, SettingSteps.codec(StreamSettings(codec = VideoCodec.H265), hevcAllowed = false).codec)
    }
}
