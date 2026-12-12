// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The strict §8.2 payload parser against every `payloads` vector (§11), each padded to the 2048-byte plaintext. */
class TransferPayloadVectorTest {
    private val top = VectorJson.load("/transfer/transfer-v1.json")

    @Test
    @Suppress("UNCHECKED_CAST")
    fun everyPayloadVectorMatchesItsVerdict() {
        val payloads = top["payloads"] as List<Map<String, Any?>>
        assertEquals(51, payloads.size)
        for (p in payloads) {
            val json = VectorJson.hex(p["text_hex"] as String)
            val plaintext = json + ByteArray(2048 - json.size) { 0x20 }
            val accepted = TransferPayload.parse(plaintext) != null
            assertEquals("payload: ${p["name"]}", p["accept"], accepted)
        }
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun rpKeyTypeAtTheTopOfTheRangeBecomesNegativeInt() {
        val p = (top["payloads"] as List<Map<String, Any?>>).first { it["name"] == "rp_key_type 4294967295" }
        val json = VectorJson.hex(p["text_hex"] as String)
        val parsed = TransferPayload.parse(json + ByteArray(2048 - json.size) { 0x20 })!!
        assertEquals(-1, parsed.rpKeyType) // 0xFFFFFFFF via toLong().toInt()
        assertEquals(0xFFFFFFFFL, parsed.rpKeyType.toLong() and 0xFFFFFFFFL)
        assertTrue(parsed.registKey.size == 16 && parsed.rpKey.size == 16)
    }
}
