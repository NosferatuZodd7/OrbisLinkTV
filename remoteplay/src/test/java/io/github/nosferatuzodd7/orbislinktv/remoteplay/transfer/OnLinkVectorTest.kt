// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import org.junit.Assert.assertEquals
import org.junit.Test

/** The §3.2 accept rule (`source_addresses`) and the §8.3 hint-use rule (`address_hints`) against the vectors. */
class OnLinkVectorTest {
    private val top = VectorJson.load("/transfer/transfer-v1.json")

    @Suppress("UNCHECKED_CAST")
    private fun interfaces(): List<OnLink.Interface> {
        val src = top["source_addresses"] as Map<String, Any?>
        return (src["tv_interfaces"] as List<Map<String, Any?>>).map { iface ->
            OnLink.Interface(
                up = iface["up"] as Boolean,
                loopback = iface["loopback"] as Boolean,
                pointToPoint = iface["point_to_point"] as Boolean,
                addresses = (iface["addresses"] as List<String>).map { OnLink.address(it) },
            )
        }
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun everySourceAddressMatchesItsVerdict() {
        val ifaces = interfaces()
        val cases = (top["source_addresses"] as Map<String, Any?>)["cases"] as List<Map<String, Any?>>
        assertEquals(25, cases.size)
        for (c in cases) {
            val got = OnLink.accept(ifaces, c["local"] as String, c["source"] as String)
            assertEquals("${c["source"]} -> ${c["local"]} (${c["why"]})", c["accept"], got)
        }
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun everyAddressHintMatchesWhetherItIsUsed() {
        val ifaces = interfaces()
        for (h in top["address_hints"] as List<Map<String, Any?>>) {
            val hint = h["address_hint"] as String
            assertEquals("hint used '$hint'", h["used"], OnLink.hintUsable(ifaces, hint))
        }
    }
}
