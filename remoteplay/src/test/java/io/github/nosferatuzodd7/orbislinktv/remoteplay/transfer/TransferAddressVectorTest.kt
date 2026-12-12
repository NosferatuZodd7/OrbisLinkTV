// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import org.junit.Assert.assertEquals
import org.junit.Test

/** The §8.2 `address_hint` validity rule against every `address_hints` vector (the `payload_accepted` column). */
class TransferAddressVectorTest {
    private val top = VectorJson.load("/transfer/transfer-v1.json")

    @Test
    @Suppress("UNCHECKED_CAST")
    fun everyAddressHintMatchesItsAcceptance() {
        val hints = top["address_hints"] as List<Map<String, Any?>>
        assertEquals(30, hints.size)
        for (h in hints) {
            val hint = h["address_hint"] as String
            assertEquals("hint '$hint'", h["payload_accepted"], TransferAddress.validHint(hint))
        }
    }
}
