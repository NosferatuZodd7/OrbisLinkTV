package io.github.nosferatuzodd7.orbislinktv.nova

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * The frozen crypto against PROTOCOL.md Appendix A. These vectors are the single source of truth: a mismatch means the
 * implementation is wrong, never the vector. Pure JUnit (no org.json, no Android) so it runs without Robolectric.
 */
class NovaCryptoTest {
    private val code = "123456"
    private val pairingId = "p-0001"
    private val clientNonce = "000102030405060708090a0b0c0d0e0f"
    private val serverNonce = "0f0e0d0c0b0a09080706050403020100"
    private val deviceSecret = "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff"
    private val sessionKeyHex = "efe40f15a47b610223f7fead6ee4fcc36ca8b05411c76a7db6884483fe345b6a"

    @Test
    fun pairingProofMatchesVector() {
        assertEquals(
            "0d150dcaf907edd6feee9166593ce849db1674277bafcf467723aeb13d0d71cf",
            NovaCrypto.pairingProof(code, pairingId, clientNonce),
        )
    }

    @Test
    fun loginProofMatchesVector() {
        assertEquals(
            "f8d7a9a99390edf55f8f28be11a747cb6ae9a42ee47bcb6aab42294daa519a9e",
            NovaCrypto.loginProof(deviceSecret, serverNonce, clientNonce),
        )
    }

    @Test
    fun loginProofWithAsciiHexKeyIsTheWrongValue() {
        // The documented pitfall: using the 64 ASCII chars as the key instead of the 32 decoded bytes.
        val wrong = NovaCrypto.hex(
            NovaCrypto.hmacSha256(
                deviceSecret.toByteArray(Charsets.UTF_8),
                "nova-login|$serverNonce|$clientNonce".toByteArray(Charsets.UTF_8),
            ),
        )
        assertEquals("a7787786f2156f1c19390bc4042ca20b132c1432d50700816025d7571a1b6210", wrong)
        assertEquals(false, wrong == NovaCrypto.loginProof(deviceSecret, serverNonce, clientNonce))
    }

    @Test
    fun sessionKeyMatchesVector() {
        assertEquals(sessionKeyHex, NovaCrypto.hex(NovaCrypto.sessionKey(deviceSecret, serverNonce, clientNonce)))
    }

    @Test
    fun macOverCanonicalTextMatchesVector() {
        val maced = """{"id":"c-1","method":"system.getInfo","params":{},"protocol":"nova.bridge","seq":1,"version":"1.0","mac":""}"""
        assertEquals(
            "aa70ea742b2edd983baf27de1dbd067df4ba9e1d3fb99fbe4176d3a96d798580",
            NovaCrypto.computeMac(NovaCrypto.hexToBytes(sessionKeyHex), maced),
        )
    }

    @Test
    fun hexToBytesIsStrictLowercaseHexOfTheRightLength() {
        // Must not accept uppercase, non-hex, odd length, Unicode digits, or the wrong length when one is required.
        assertThrows(IllegalArgumentException::class.java) { NovaCrypto.hexToBytes("AA") }
        assertThrows(IllegalArgumentException::class.java) { NovaCrypto.hexToBytes("zz") }
        assertThrows(IllegalArgumentException::class.java) { NovaCrypto.hexToBytes("abc") }
        assertThrows(IllegalArgumentException::class.java) { NovaCrypto.hexToBytes("٠١") } // Arabic-Indic digits
        assertThrows(IllegalArgumentException::class.java) { NovaCrypto.hexToBytes("00", expectedBytes = 32) }
        assertEquals(2, NovaCrypto.hexToBytes("00ff").size)
    }

    @Test
    fun nestedMacInParamsPlaysNoRole() {
        // The only `mac` that is blanked is the last member of the top-level object; a `mac` inside params is data.
        val a = "a".repeat(64)
        val maced = """{"id":"c-2","method":"system.getStatus","params":{"note":{"mac":"$a"}},"protocol":"nova.bridge","seq":2,"version":"1.0","mac":""}"""
        assertEquals(
            "571243fabc9e7f7ec6511d2aefde99607cdc947e77203fd1f6643dd699690691",
            NovaCrypto.computeMac(NovaCrypto.hexToBytes(sessionKeyHex), maced),
        )
    }
}
