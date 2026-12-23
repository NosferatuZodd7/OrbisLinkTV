package io.github.nosferatuzodd7.orbislinktv.store

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** RFC 8032 §7.1's vectors 1 to 3, and what must not pass. */
class Ed25519Test {
    private data class Vector(val key: String, val message: String, val signature: String)

    private val vectors = listOf(
        Vector(
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a", "",
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b",
        ),
        Vector(
            "3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c", "72",
            "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00",
        ),
        Vector(
            "fc51cd8e6218a1a38da47ed00230f0580816ed13ba3303ac5deb911548908025", "af82",
            "6291d657deec24024827e69c3abe01a30ce548a284743a445e3680d7db5ac3ac18ff9b538d16f290ae67f760984dc6594a7c15e9716ed28dc027beceea1ec40a",
        ),
    )

    @Test
    fun theRfcsVectorsPass() = vectors.forEach { assertTrue(Ed25519.verify(hexBytes(it.key), hexBytes(it.message), hexBytes(it.signature))) }

    @Test
    fun anyOtherMessageKeyOrSignatureDoesNot() {
        val (key, message, signature) = vectors[2].let { Triple(hexBytes(it.key), hexBytes(it.message), hexBytes(it.signature)) }
        assertFalse(Ed25519.verify(key, message + 0, signature))
        assertFalse(Ed25519.verify(hexBytes(vectors[1].key), message, signature))
        for (at in listOf(0, 31, 32, 63)) assertFalse(Ed25519.verify(key, message, signature.copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }))
        assertFalse(Ed25519.verify(key, message, signature.copyOf(63)))

        // The same signature with S + L: the equation still holds, and it must be refused all the same (§5.1.7).
        val l = java.math.BigInteger.ONE.shiftLeft(252) + java.math.BigInteger("27742317777372353535851937790883648493")
        val s = java.math.BigInteger(1, signature.copyOfRange(32, 64).reversedArray()) + l
        val malleable = signature.copyOf(32) + s.toByteArray().reversedArray().copyOf(32)
        assertFalse(Ed25519.verify(key, message, malleable))
    }
}
