// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

import android.media.MediaCodecInfo
import android.media.MediaFormat
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.RegisteredConsole
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.MediaCodecInfoBuilder
import org.robolectric.shadows.ShadowMediaCodecList

/** The JVM-testable half of the chiaki backend: native event codes and the registration lookup. */
class ChiakiSessionBackendTest {
    internal class Recorder : SessionEvents {
        val log = mutableListOf<String>()
        override fun onConnected() { log += "connected" }
        override fun onQuit(reason: QuitReason, code: Int) { log += "quit $reason ${code.toUInt().toString(16)}" }
        override fun onRumble(left: Int, right: Int) { log += "rumble $left $right" }
        override fun onLoginPinRequested(incorrect: Boolean) { log += "pin $incorrect" }
        override fun onContentBlocked(blocked: Boolean) { log += "blocked $blocked" }
        override fun onDecoderFailed() { log += "decoder" }
    }

    @Test
    fun nativeEventCodesMatchSessionJni() {
        val r = Recorder()
        dispatchNativeEvent(EVENT_CONNECTED, 0, 0, r)
        dispatchNativeEvent(EVENT_QUIT, 11, 0, r)
        dispatchNativeEvent(EVENT_QUIT, 2, 0x80108b12.toInt(), r) // refused: the console's own code
        dispatchNativeEvent(EVENT_RUMBLE, 255, 7, r)
        dispatchNativeEvent(EVENT_LOGIN_PIN, 0, 0, r) // pin_incorrect == 0: first request
        dispatchNativeEvent(EVENT_LOGIN_PIN, 1, 0, r) // pin_incorrect != 0: a passcode was rejected
        dispatchNativeEvent(EVENT_CANT_DISPLAY, 1, 0, r)
        dispatchNativeEvent(EVENT_DECODER_FAILED, 0, 0, r)
        dispatchNativeEvent(42, 0, 0, r) // unknown: ignored
        assertEquals(
            listOf("connected", "quit StreamConnectionRemoteDisconnected 0", "quit SessionRequestUnknown 80108b12", "rumble 255 7", "pin false", "pin true", "blocked true", "decoder"),
            r.log,
        )
    }

    @Test
    fun registrationLookupIsByHostIdIgnoringCase() {
        val stored = listOf(RegisteredConsole("A1B2C3D4E5F6", "PS5", "AAAAAAAAAAA=", true, 1000100, ByteArray(16), ByteArray(16), 0))
        assertEquals("PS5", registrationFor("a1b2c3d4e5f6", stored).nickname)
        val e = assertThrows(SessionStartException::class.java) { registrationFor("000000000000", stored) }
        assertEquals(SessionError.NotRegistered, e.error)
    }

    // Before Android 10 only the name tells.
    @Test
    fun aProcessorsDecoderIsKnownByItsName() {
        for (name in listOf("OMX.google.hevc.decoder", "c2.android.hevc.decoder", "OMX.ffmpeg.hevc.decoder", "OMX.qcom.video.decoder.hevcswvdec")) assertTrue(name, isSoftwareDecoder(name))
        for (name in listOf("OMX.amlogic.hevc.decoder.awesome", "OMX.MTK.VIDEO.DECODER.HEVC", "OMX.qcom.video.decoder.hevc", "OMX.Nvidia.h265.decode", "OMX.rk.video_decoder.hevc")) assertFalse(name, isSoftwareDecoder(name))
    }

    // CredentialStore.save puts the newest last, and the console's card shows that account.
    @Test
    fun withTwoAccountsOnAConsoleTheNewestRegistrationIsUsed() {
        fun reg(id: String, account: String) = RegisteredConsole(id, "PS5", account, true, 1000100, ByteArray(16), ByteArray(16), 0)
        val stored = listOf(reg("A1B2C3D4E5F6", "AAAAAAAAAAA="), reg("A1B2C3D4E5F6", "AQIDBAUGBwg="), reg("0A1B2C3D4E5F", "CAcGBQQDAgE="))
        assertEquals("AQIDBAUGBwg=", registrationFor("A1B2C3D4E5F6", stored).accountId)
    }
}

/** Which HEVC decoder counts: the one of the TV's chip, by Android's own answer (before Android 10: [isSoftwareDecoder]). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HevcDecoderTest {
    /** Android reads its list once: a new one for each question. */
    private fun available(vararg decoders: MediaCodecInfo): Boolean {
        ShadowMediaCodecList.reset()
        decoders.forEach(ShadowMediaCodecList::addCodec)
        return ChiakiSessionBackend(RuntimeEnvironment.getApplication()).hevcDecoderAvailable()
    }

    @After
    fun forget() = ShadowMediaCodecList.reset()

    @Test
    fun aProcessorsHevcDecoderIsNotOffered() {
        val processor = decoder("c2.maker.hevc.decoder", "video/hevc", hardware = false) // Android tells, not the name
        val chip = decoder("OMX.google.hevc.decoder", "video/hevc", hardware = true)
        assertFalse(available(processor, decoder("c2.maker.avc.decoder", "video/avc", hardware = true)))
        assertFalse(available(processor, decoder("c2.maker.hevc.encoder", "video/hevc", hardware = true, encoder = true)))
        assertTrue(available(processor, chip))
    }

    @Test
    @Config(sdk = [28])
    fun beforeAndroid10TheNameTells() {
        val processor = decoder("OMX.google.hevc.decoder", "video/hevc", hardware = null)
        assertFalse(available(processor))
        assertTrue(available(processor, decoder("OMX.maker.hevc.decoder", "video/hevc", hardware = null)))
    }

    // Every console gets H.264 when nothing else was chosen: how the TV decodes it is not asked.
    @Test
    fun aProcessorsH264DecoderStillPlays() {
        ShadowMediaCodecList.addCodec(decoder("c2.android.avc.decoder", "video/avc", hardware = false))
        val request = SessionRequest(TestConsole, StreamSettings())
        val e = assertThrows(SessionStartException::class.java) { ChiakiSessionBackend(RuntimeEnvironment.getApplication()).open(request, ChiakiSessionBackendTest.Recorder()) }
        assertNotEquals(SessionError.DecoderUnavailable, e.error) // past the decoder: this TV has no registration
    }

    private fun decoder(name: String, mime: String, hardware: Boolean?, encoder: Boolean = false) = MediaCodecInfoBuilder.newBuilder()
        .setName(name).setIsEncoder(encoder).apply { if (hardware != null) setIsHardwareAccelerated(hardware).setIsSoftwareOnly(!hardware) }
        .setCapabilities(
            MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
                .setMediaFormat(MediaFormat().apply { setString(MediaFormat.KEY_MIME, mime) })
                .setColorFormats(intArrayOf(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)).setIsEncoder(encoder).build(),
        ).build()
}
