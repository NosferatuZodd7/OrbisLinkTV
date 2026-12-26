// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.RegisteredConsole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** The JVM-testable half of the chiaki backend: native event codes and the registration lookup. */
class ChiakiSessionBackendTest {
    private class Recorder : SessionEvents {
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

    // CredentialStore.save puts the newest last, and the console's card shows that account.
    @Test
    fun withTwoAccountsOnAConsoleTheNewestRegistrationIsUsed() {
        fun reg(id: String, account: String) = RegisteredConsole(id, "PS5", account, true, 1000100, ByteArray(16), ByteArray(16), 0)
        val stored = listOf(reg("A1B2C3D4E5F6", "AAAAAAAAAAA="), reg("A1B2C3D4E5F6", "AQIDBAUGBwg="), reg("0A1B2C3D4E5F", "CAcGBQQDAgE="))
        assertEquals("AQIDBAUGBwg=", registrationFor("A1B2C3D4E5F6", stored).accountId)
    }
}
