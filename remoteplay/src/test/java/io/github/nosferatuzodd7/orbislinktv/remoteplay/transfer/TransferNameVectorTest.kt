// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import org.junit.Assert.assertEquals
import org.junit.Test

/** The §7 name rules against every `names` vector (these pin the tv_name/pc_name rules: Nd/No rejected, Nl allowed). */
class TransferNameVectorTest {
    private val top = VectorJson.load("/transfer/transfer-v1.json")

    @Test
    @Suppress("UNCHECKED_CAST")
    fun everyNameVectorMatchesItsVerdict() {
        val names = top["names"] as List<Map<String, Any?>>
        assertEquals(39, names.size)
        for (n in names) {
            val bytes = VectorJson.hex(n["utf8_hex"] as String)
            val valid = TransferName.validFromBytes(bytes, TransferName.Kind.TV) != null
            assertEquals("name ${n["utf8_hex"]}", n["valid"], valid)
        }
    }

    @Test
    fun consoleNameMayBeEmptyButTvNameMayNot() {
        assertEquals(null, TransferName.validFromBytes(ByteArray(0), TransferName.Kind.TV))
        assertEquals("", TransferName.isValidDecoded("", TransferName.Kind.CONSOLE).let { if (it) "" else "x" })
    }
}
