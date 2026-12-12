// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.StandardCharsets

/** The announcement datagram (§3.1) is byte-exact with the `announcement` vector. */
class TransferAnnouncementTest {
    private val top = VectorJson.load("/transfer/transfer-v1.json")

    @Test
    @Suppress("UNCHECKED_CAST")
    fun announcementMatchesTheVector() {
        val a = top["announcement"] as Map<String, Any?>
        val bytes = TransferAnnouncement.bytes("Living Room TV".toByteArray(StandardCharsets.UTF_8), 7721)
        assertEquals(a["text"], String(bytes, StandardCharsets.UTF_8))
        assertArrayEquals(VectorJson.hex(a["hex"] as String), bytes)
    }

    @Test
    fun quotesAndBackslashesInTheNameAreEscaped() {
        val bytes = TransferAnnouncement.bytes("""a"b\c""".toByteArray(StandardCharsets.UTF_8), 7721)
        assertEquals("""{"oltr":1,"name":"a\"b\\c","port":7721}""", String(bytes, StandardCharsets.UTF_8))
    }
}
