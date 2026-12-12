// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import org.junit.Assert.assertEquals
import org.junit.Test

/** The §5.6 code-entry rules against every `codes` vector. */
class TransferCodesVectorTest {
    private val top = VectorJson.load("/transfer/transfer-v1.json")

    @Test
    @Suppress("UNCHECKED_CAST")
    fun everyCodeVectorMatchesItsVerdict() {
        val codes = top["codes"] as List<Map<String, Any?>>
        assertEquals(19, codes.size)
        for (c in codes) {
            val expected = c["expected"] as String
            val verdict = TransferCodes.check(c["typed"] as String, expected, expected.length)
            assertEquals("code ${c["typed"]}", c["verdict"], verdict.name.lowercase())
        }
    }
}
