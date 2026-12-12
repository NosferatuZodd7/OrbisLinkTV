// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Byte-for-byte crypto from the `ps5-without-passcode` success vector (REGISTRATION_TRANSFER.md §5, §11). */
class TransferCryptoVectorTest {
    private val top = VectorJson.load("/transfer/transfer-v1.json")

    @Suppress("UNCHECKED_CAST")
    private fun success(name: String) =
        (top["success"] as List<Map<String, Any?>>).first { it["name"] == name }

    private fun Map<String, Any?>.bytes(k: String) = VectorJson.hex(this[k] as String)

    @Test
    fun ps5VectorMatchesEveryIntermediateValue() {
        val v = success("ps5-without-passcode")
        val tvPub = v.bytes("tv_public_key")
        val pcPub = v.bytes("pc_public_key")
        val tvNonce = v.bytes("tv_nonce")
        val th = v.bytes("th")

        // Public keys validate (§5.2) and the TV's encoding round-trips.
        val tvKey = TransferCrypto.validatePublicKey(tvPub); assertNotNull(tvKey)
        val pcKey = TransferCrypto.validatePublicKey(pcPub); assertNotNull(pcKey)
        assertArrayEquals(tvPub, TransferCrypto.publicKeyToSec1(tvKey!!))

        assertArrayEquals(v.bytes("commit"), TransferCrypto.commit(tvPub, tvNonce))
        assertArrayEquals(th, TransferCrypto.transcriptHash(v.bytes("tv_commit"), v.bytes("pc_hello"), v.bytes("tv_reveal")))

        val tvPriv = TransferCrypto.privateKeyFromScalar(v.bytes("tv_private_key"))
        val z = TransferCrypto.ecdh(tvPriv, pcKey!!)
        assertArrayEquals(v.bytes("z"), z)

        val prk = TransferCrypto.hkdfExtract(th, z)
        assertArrayEquals(v.bytes("prk"), prk)
        assertArrayEquals(v.bytes("k_pc"), TransferCrypto.hkdfExpand(prk, TransferCrypto.LABEL_PC_TV, 32))
        assertArrayEquals(v.bytes("k_tv"), TransferCrypto.hkdfExpand(prk, TransferCrypto.LABEL_TV_PC, 32))

        val sas8 = TransferCrypto.hkdfExpand(prk, TransferCrypto.LABEL_SAS, 8)
        val conf8 = TransferCrypto.hkdfExpand(prk, TransferCrypto.LABEL_CONFIRM, 8)
        assertArrayEquals(v.bytes("sas8"), sas8)
        assertArrayEquals(v.bytes("conf8"), conf8)
        assertEquals(v["sas"], TransferCrypto.codeFrom(sas8, 1_000_000L, 6))
        assertEquals(v["conf"], TransferCrypto.codeFrom(conf8, 10_000L, 4))

        // PC_SEALED opens to the padded payload; TV_RESULT seals to the exact bytes.
        val kPc = v.bytes("k_pc")
        val sealedBody = v.bytes("pc_sealed").copyOfRange(3, v.bytes("pc_sealed").size)
        val plaintext = TransferCrypto.open(kPc, th, TransferFrame.PC_SEALED.toByte(), sealedBody)
        assertNotNull(plaintext)
        val expectedPlain = v.bytes("payload_hex") + ByteArray((v["padding_spaces"] as Long).toInt()) { 0x20 }
        assertArrayEquals(expectedPlain, plaintext)

        val kTv = v.bytes("k_tv")
        val status = byteArrayOf((v["status"] as Long).toByte())
        val resultBody = TransferCrypto.seal(kTv, th, TransferFrame.TV_RESULT.toByte(), status)
        assertArrayEquals(v.bytes("tv_result"), TransferFrame.encode(TransferFrame.TV_RESULT, resultBody))
    }

    @Test
    fun theCommonMistakesInThePitfallsAreNotWhatWeProduce() {
        val v = success("ps5-without-passcode")
        @Suppress("UNCHECKED_CAST") val pitfalls = v["pitfalls"] as Map<String, Any?>
        // sas8/conf8 read little-endian, and salt/IKM swapped, must NOT equal our values.
        assertEquals("878674", pitfalls["sas_if_sas8_read_little_endian"]) // guards the vector, not our code
        val tvPriv = TransferCrypto.privateKeyFromScalar(v.bytes("tv_private_key"))
        val z = TransferCrypto.ecdh(tvPriv, TransferCrypto.validatePublicKey(v.bytes("pc_public_key"))!!)
        val swapped = TransferCrypto.hkdfExtract(z, v.bytes("th")) // wrong order on purpose
        assertArrayEquals(VectorJson.hex(pitfalls["prk_if_salt_and_ikm_swapped"] as String), swapped)
        org.junit.Assert.assertNotEquals(v["prk"], pitfalls["prk_if_salt_and_ikm_swapped"])
    }
}
