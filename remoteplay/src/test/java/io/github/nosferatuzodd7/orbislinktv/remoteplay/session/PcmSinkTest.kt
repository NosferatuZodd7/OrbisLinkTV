// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.PcmSink.Companion.bufferBytes
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.PcmSink.Companion.channelMask
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.PcmSink.Companion.dropAudio
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.PcmSink.Companion.isBluetooth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmSinkTest {
    private val rate = 48000
    private val stereo = 4 // bytes per frame
    private fun ms(ms: Long) = rate * ms / 1000 // frames

    @Test
    fun `one and two channels map to mono and stereo, others are refused`() {
        assertEquals(AudioFormat.CHANNEL_OUT_MONO, channelMask(1))
        assertEquals(AudioFormat.CHANNEL_OUT_STEREO, channelMask(2))
        assertNull(channelMask(0))
        assertNull(channelMask(6))
    }

    @Test
    fun `A2DP and hearing aids count as Bluetooth, the jack and HDMI do not`() {
        assertTrue(isBluetooth(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertTrue(isBluetooth(AudioDeviceInfo.TYPE_HEARING_AID))
        assertFalse(isBluetooth(AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
        assertFalse(isBluetooth(AudioDeviceInfo.TYPE_HDMI))
        assertFalse(isBluetooth(null)) // not routed yet
    }

    @Test
    fun `wired output gets about 80 ms or the minimum, whichever is bigger`() {
        assertEquals(3840 * stereo, bufferBytes(rate, stereo, 3840, bluetooth = false)) // 80 ms
        assertEquals(20000, bufferBytes(rate, stereo, 20000, bluetooth = false))
    }

    @Test
    fun `Bluetooth gets about 160 ms or twice the minimum, whichever is bigger`() {
        assertEquals(7680 * stereo, bufferBytes(rate, stereo, 3840, bluetooth = true)) // 160 ms
        assertEquals(2 * 20000, bufferBytes(rate, stereo, 20000, bluetooth = true))
    }

    @Test
    fun `wired output drops above 250 ms queued until it is back under 150 ms`() {
        assertFalse(dropAudio(ms(250), rate, bluetooth = false, dropping = false))
        assertTrue(dropAudio(ms(251), rate, bluetooth = false, dropping = false))
        assertTrue(dropAudio(ms(200), rate, bluetooth = false, dropping = true))
        assertFalse(dropAudio(ms(150), rate, bluetooth = false, dropping = true))
    }

    @Test
    fun `Bluetooth drops only above 300 ms queued, until it is back under 180 ms`() {
        assertFalse(dropAudio(ms(300), rate, bluetooth = true, dropping = false))
        assertTrue(dropAudio(ms(301), rate, bluetooth = true, dropping = false))
        assertTrue(dropAudio(ms(250), rate, bluetooth = true, dropping = true))
        assertFalse(dropAudio(ms(180), rate, bluetooth = true, dropping = true))
    }

    @Test
    fun `a drop keeps skipping until the queue has drained to the low mark`() {
        // 10 ms packets arrive while the queue (frames written minus the head) drains in real time.
        var queued = ms(320)
        var dropping = false
        var skipped = 0
        repeat(30) {
            dropping = dropAudio(queued, rate, bluetooth = true, dropping)
            if (dropping) skipped++ else queued += ms(10)
            queued -= ms(10)
        }
        assertEquals(14, skipped) // 320 ms down to 180 ms, not just one packet
        assertTrue(queued <= ms(190))
    }
}
