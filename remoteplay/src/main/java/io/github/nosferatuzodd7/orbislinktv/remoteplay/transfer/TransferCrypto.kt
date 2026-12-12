// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The cryptography of orbislink-transfer/1 (REGISTRATION_TRANSFER.md §5): P-256 ECDH with explicit point
 * validation, HKDF-SHA256 built from HMAC, AES-256-GCM, the commitment, and the SAS / confirmation codes.
 * Only standard primitives. Secret byte arrays are the caller's to [zero]; this object keeps no state.
 */
internal object TransferCrypto {
    // P-256 (secp256r1) field prime p and curve constant b; a = -3 mod p (SEC 1 / FIPS 186-4).
    private val P = BigInteger("ffffffff00000001000000000000000000000000ffffffffffffffffffffffff", 16)
    private val B = BigInteger("5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b", 16)
    private val THREE = BigInteger.valueOf(3)

    private val EC_PARAMS: ECParameterSpec = AlgorithmParameters.getInstance("EC").run {
        init(ECGenParameterSpec("secp256r1"))
        getParameterSpec(ECParameterSpec::class.java)
    }

    const val LABEL_COMMIT = "OLTR1 commit"
    const val LABEL_TRANSCRIPT = "OLTR1 transcript"
    const val LABEL_PC_TV = "OLTR1 pc->tv"
    const val LABEL_TV_PC = "OLTR1 tv->pc"
    const val LABEL_SAS = "OLTR1 sas"
    const val LABEL_CONFIRM = "OLTR1 confirm"

    /** A fresh ephemeral P-256 key pair. @throws java.security.GeneralSecurityException if the RNG/keygen fails. */
    fun generateKeyPair(): KeyPair = KeyPairGenerator.getInstance("EC").run {
        initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        generateKeyPair()
    }

    /** A fresh 32-byte nonce. */
    fun generateNonce(): ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }

    /** The uncompressed SEC1 encoding `0x04 || x(32) || y(32)` of an EC public key. */
    fun publicKeyToSec1(key: ECPublicKey): ByteArray {
        val x = unsigned32(key.w.affineX)
        val y = unsigned32(key.w.affineY)
        return byteArrayOf(0x04) + x + y
    }

    /**
     * Validates a peer public key per §5.2 and imports it: exactly 65 bytes, first byte `0x04`, `x < p`, `y < p`,
     * and `y² ≡ x³ − 3x + b (mod p)`. Returns null if any check fails (which also rejects the point at infinity).
     */
    fun validatePublicKey(sec1: ByteArray): ECPublicKey? {
        if (sec1.size != 65 || sec1[0] != 0x04.toByte()) return null
        val x = BigInteger(1, sec1.copyOfRange(1, 33))
        val y = BigInteger(1, sec1.copyOfRange(33, 65))
        if (x >= P || y >= P) return null
        val lhs = y.modPow(BigInteger.valueOf(2), P)
        val rhs = (x.modPow(THREE, P) - THREE * x + B).mod(P)
        if (lhs != rhs) return null
        return runCatching {
            KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), EC_PARAMS)) as ECPublicKey
        }.getOrNull()
    }

    /** The 32-byte big-endian x-coordinate of the ECDH shared point (§5.1). Caller [zero]s the result. */
    fun ecdh(ownPrivate: PrivateKey, peerPublic: ECPublicKey): ByteArray {
        val agree = KeyAgreement.getInstance("ECDH")
        agree.init(ownPrivate)
        agree.doPhase(peerPublic, true)
        return leftPad32(agree.generateSecret())
    }

    fun sha256(vararg parts: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").run {
        parts.forEach { update(it) }
        digest()
    }

    fun commit(tvPub65: ByteArray, tvNonce: ByteArray): ByteArray =
        sha256(LABEL_COMMIT.toByteArray(Charsets.US_ASCII), tvPub65, tvNonce)

    /** th = SHA-256("OLTR1 transcript" || TV_COMMIT || PC_HELLO || TV_REVEAL), each a complete frame. */
    fun transcriptHash(tvCommit: ByteArray, pcHello: ByteArray, tvReveal: ByteArray): ByteArray =
        sha256(LABEL_TRANSCRIPT.toByteArray(Charsets.US_ASCII), tvCommit, pcHello, tvReveal)

    /** HKDF-Extract (RFC 5869): HMAC-SHA256(key = salt, message = IKM). */
    fun hkdfExtract(salt: ByteArray, ikm: ByteArray): ByteArray = hmac(salt, ikm)

    /** HKDF-Expand for one block only (every length here is ≤ 32): first [length] bytes of HMAC(prk, label || 0x01). */
    fun hkdfExpand(prk: ByteArray, label: String, length: Int): ByteArray {
        require(length in 1..32)
        val t = hmac(prk, label.toByteArray(Charsets.US_ASCII) + byteArrayOf(0x01))
        return if (length == 32) t else t.copyOf(length).also { zero(t) }
    }

    /** A 6-digit SAS (mod 1_000_000) or 4-digit conf (mod 10_000) from an 8-byte big-endian value (§5.4). */
    fun codeFrom(bytes8: ByteArray, modulus: Long, digits: Int): String {
        var v = 0L
        for (b in bytes8) v = (v shl 8) or (b.toLong() and 0xFF)
        // v is read as unsigned 64-bit; take it mod `modulus` without sign trouble.
        val n = java.lang.Long.remainderUnsigned(v, modulus)
        return String.format(Locale.ROOT, "%0${digits}d", n)
    }

    /**
     * AES-256-GCM with a 12-byte zero IV and aad = th || frameType (§5.5). [seal] returns ciphertext||tag;
     * [open] returns the plaintext or null if the tag fails. One (key, IV) pair is used once per session.
     */
    fun seal(key: ByteArray, th: ByteArray, frameType: Byte, plaintext: ByteArray): ByteArray =
        gcm(Cipher.ENCRYPT_MODE, key, th, frameType).doFinal(plaintext)

    fun open(key: ByteArray, th: ByteArray, frameType: Byte, body: ByteArray): ByteArray? =
        runCatching { gcm(Cipher.DECRYPT_MODE, key, th, frameType).doFinal(body) }.getOrNull()

    /** Imports a P-256 private key from a 32-byte big-endian scalar. Test support (real sessions generate keys). */
    fun privateKeyFromScalar(scalar32: ByteArray): PrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(
            java.security.spec.ECPrivateKeySpec(BigInteger(1, scalar32), EC_PARAMS),
        )

    fun zero(vararg arrays: ByteArray?) = arrays.forEach { it?.fill(0) }

    private fun gcm(mode: Int, key: ByteArray, th: ByteArray, frameType: Byte): Cipher {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, ByteArray(12)))
        cipher.updateAAD(th)
        cipher.updateAAD(byteArrayOf(frameType))
        return cipher
    }

    private fun hmac(key: ByteArray, message: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal(message)
    }

    private fun unsigned32(v: BigInteger): ByteArray = leftPad32(v.toByteArray())

    // BigInteger.toByteArray and some ECDH providers add or drop a leading byte; normalize to 32 big-endian bytes.
    private fun leftPad32(raw: ByteArray): ByteArray = when {
        raw.size == 32 -> raw
        raw.size > 32 -> raw.copyOfRange(raw.size - 32, raw.size) // drop a leading 0x00 sign byte
        else -> ByteArray(32).also { raw.copyInto(it, 32 - raw.size) }
    }
}
