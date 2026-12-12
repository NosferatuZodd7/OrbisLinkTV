// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

/**
 * Strict textual IP parsing for orbislink-transfer/1: `address_hint` validity (§8.2) and the on-link rules
 * (§3.2, §8.3). Deliberately not [java.net.InetAddress], which resolves names and accepts lenient forms.
 */
internal object TransferAddress {
    private const val HEX = "0123456789abcdefABCDEF"

    /** 4 bytes of a dotted-decimal IPv4 address, or null. No leading zeros (`010` is rejected), exactly 4 octets. */
    fun ipv4(s: String): ByteArray? {
        val parts = s.split('.')
        if (parts.size != 4) return null
        val out = ByteArray(4)
        for (i in 0..3) {
            val p = parts[i]
            if (p.isEmpty() || p.length > 3 || p.any { it !in '0'..'9' }) return null
            if (p.length > 1 && p[0] == '0') return null
            val v = p.toInt()
            if (v > 255) return null
            out[i] = v.toByte()
        }
        return out
    }

    /** 16 bytes of an RFC 4291 §2.2 IPv6 address (any case, at most one `::`, optional embedded IPv4 last), or null. */
    fun ipv6(s: String): ByteArray? {
        if (s.isEmpty() || s.any { it != ':' && it != '.' && it !in HEX }) return null
        val dc = s.indexOf("::")
        if (dc >= 0 && dc != s.lastIndexOf("::")) return null // at most one "::"
        if (dc < 0) {
            val head = parseGroups(s.split(':'), allowIpv4Last = true) ?: return null
            return if (head.size == 16) head else null
        }
        val headTokens = s.substring(0, dc).let { if (it.isEmpty()) emptyList() else it.split(':') }
        val tailTokens = s.substring(dc + 2).let { if (it.isEmpty()) emptyList() else it.split(':') }
        val head = parseGroups(headTokens, allowIpv4Last = false) ?: return null
        val tail = parseGroups(tailTokens, allowIpv4Last = true) ?: return null
        val zeros = 16 - head.size - tail.size
        if (zeros < 2) return null // "::" must stand for at least one all-zero group
        return head + ByteArray(zeros) + tail
    }

    /** The §8.2 `address_hint` rule: an IPv4 or IPv6 literal with no zone, port, brackets or whitespace. */
    fun validHint(s: String): Boolean = ipv4(s) != null || ipv6(s) != null

    /** Parses an address that may be either family; returns the 4 or 16 bytes, reading IPv4-mapped IPv6 as IPv4 (§3.2). */
    fun parse(s: String): ByteArray? {
        ipv4(s)?.let { return it }
        val v6 = ipv6(s) ?: return null
        // ::ffff:a.b.c.d — an IPv4-mapped address is read as the IPv4 it carries.
        val mapped = ByteArray(10) + byteArrayOf(0xFF.toByte(), 0xFF.toByte())
        return if (v6.copyOfRange(0, 12).contentEquals(mapped)) v6.copyOfRange(12, 16) else v6
    }

    private fun parseGroups(tokens: List<String>, allowIpv4Last: Boolean): ByteArray? {
        val out = ArrayList<Byte>(16)
        for ((idx, t) in tokens.withIndex()) {
            if (allowIpv4Last && idx == tokens.size - 1 && t.contains('.')) {
                val v4 = ipv4(t) ?: return null
                v4.forEach { out.add(it) }
            } else {
                if (t.length !in 1..4 || t.any { it !in HEX }) return null
                val v = t.toInt(16)
                out.add((v ushr 8).toByte()); out.add(v.toByte())
            }
        }
        return if (out.size <= 16) out.toByteArray() else null
    }
}
