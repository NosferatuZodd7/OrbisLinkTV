package io.github.nosferatuzodd7.orbislinktv.nova

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * The frozen NOVA v1 crypto (PROTOCOL.md §4.3, test vectors in Appendix A). Pure JVM: no JSON, no Android, so the
 * security-critical part is proven by plain JUnit against the published vectors before anything else is built.
 *
 * Byte conventions that matter: every HMAC message is the UTF-8 bytes of the string; `device_secret` is a 64-char
 * lowercase hex string and wherever it is a key the key is the **32 bytes it decodes to**, never its ASCII; the pairing
 * key is the 6 ASCII digits of the code; `session_key` is the raw 32-byte HMAC output used as raw key bytes.
 */
object NovaCrypto {

    fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(message)

    /** `proof = hex(HMAC-SHA256(key = code ASCII, "nova-pair|" + pairingId + "|" + clientNonce))`. */
    fun pairingProof(code: String, pairingId: String, clientNonce: String): String =
        hex(hmacSha256(code.toByteArray(Charsets.UTF_8), utf8("nova-pair|$pairingId|$clientNonce")))

    /** `proof = hex(HMAC-SHA256(key = 32 bytes of deviceSecret, "nova-login|" + serverNonce + "|" + clientNonce))`. */
    fun loginProof(deviceSecretHex: String, serverNonce: String, clientNonce: String): String =
        hex(hmacSha256(hexToBytes(deviceSecretHex), utf8("nova-login|$serverNonce|$clientNonce")))

    /** `session_key = HMAC-SHA256(key = 32 bytes of deviceSecret, "nova-session|" + serverNonce + "|" + clientNonce)`, raw. */
    fun sessionKey(deviceSecretHex: String, serverNonce: String, clientNonce: String): ByteArray =
        hmacSha256(hexToBytes(deviceSecretHex), utf8("nova-session|$serverNonce|$clientNonce"))

    /**
     * The per-request MAC over [macedText] — the exact request bytes with `mac` last and blanked, ending `"mac":""}`
     * (PROTOCOL.md §4.3). The caller inserts the returned hex between the last two quotes to form the wire text.
     */
    fun computeMac(sessionKey: ByteArray, macedText: String): String =
        hex(hmacSha256(sessionKey, utf8(macedText)))

    /** 32 lowercase hex chars (16 random bytes), the nonce shape the protocol requires. */
    fun randomNonce(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return hex(bytes)
    }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    /**
     * Decodes lowercase hex. Strict on purpose (the protocol is all-lowercase hex): only `0-9a-f`, never uppercase or
     * Unicode digits that [Character.digit] would otherwise accept, and an even length (optionally [expectedBytes]).
     * @throws IllegalArgumentException when [s] is not valid lowercase hex of the required length.
     */
    fun hexToBytes(s: String, expectedBytes: Int = -1): ByteArray {
        require(s.length % 2 == 0) { "hex length is odd" }
        require(expectedBytes < 0 || s.length == expectedBytes * 2) { "expected $expectedBytes bytes of hex" }
        return ByteArray(s.length / 2) {
            ((hexDigit(s[it * 2]) shl 4) or hexDigit(s[it * 2 + 1])).toByte()
        }
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        else -> throw IllegalArgumentException("not lowercase hex")
    }

    private fun utf8(s: String) = s.toByteArray(Charsets.UTF_8)
}
