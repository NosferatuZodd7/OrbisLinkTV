// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import java.net.InetAddress
import java.net.NetworkInterface

/**
 * The LAN-only rules of orbislink-transfer/1: whether to accept a connection (§3.2) and whether to use an
 * `address_hint` (§8.3). Pure, over a small snapshot of the TV's interfaces, so the networking layer can build
 * it from [java.net.NetworkInterface] and the tests from the vectors.
 */
internal object OnLink {
    /** One of the TV's addresses: the raw bytes (4 or 16) and its on-link prefix length. */
    class Address(val bytes: ByteArray, val prefixLen: Int)

    class Interface(val up: Boolean, val loopback: Boolean, val pointToPoint: Boolean, val addresses: List<Address>) {
        val lan: Boolean get() = up && !loopback && !pointToPoint
    }

    /** Parses "a.b.c.d/nn" or "ipv6/nn"; for tests and for turning a NetworkInterface's `InterfaceAddress` list into [Address]. */
    fun address(cidr: String): Address {
        val slash = cidr.lastIndexOf('/')
        val bytes = TransferAddress.parse(cidr.substring(0, slash)) ?: error("bad interface address $cidr")
        return Address(bytes, cidr.substring(slash + 1).toInt())
    }

    /** §3.2: accept only an on-link source arriving on a LAN interface, never the TV's own address (text form, for tests). */
    fun accept(interfaces: List<Interface>, localAddress: String, sourceAddress: String): Boolean {
        val local = TransferAddress.parse(localAddress) ?: return false
        val source = TransferAddress.parse(sourceAddress) ?: return false
        return acceptBytes(interfaces, null, local, source)
    }

    /** §3.2 over a live socket's addresses, reading IPv4-mapped IPv6 as IPv4 and resolving the arrival interface by
     *  the local address's scope (so a link-local address shared by several interfaces picks the right one). */
    fun accept(interfaces: List<Interface>, localAddress: InetAddress, sourceAddress: InetAddress): Boolean {
        val scoped = runCatching { NetworkInterface.getByInetAddress(localAddress) }.getOrNull()?.let { toInterface(it) }
        return acceptBytes(interfaces, scoped, unmap(localAddress.address), unmap(sourceAddress.address))
    }

    private fun acceptBytes(interfaces: List<Interface>, scopedArrival: Interface?, local: ByteArray, source: ByteArray): Boolean {
        val arrival = scopedArrival?.takeIf { it.addresses.any { a -> a.bytes.contentEquals(local) } }
            ?: interfaces.firstOrNull { it.addresses.any { a -> a.bytes.contentEquals(local) } }
            ?: return false
        if (!arrival.lan) return false
        if (interfaces.any { it.addresses.any { a -> a.bytes.contentEquals(source) } }) return false // the TV's own
        return onLink(arrival.addresses, source)
    }

    /** A snapshot of the host's interfaces, as [java.net.NetworkInterface] reports them when a connection arrives. */
    fun snapshot(): List<Interface> =
        NetworkInterface.getNetworkInterfaces().asSequence().map { toInterface(it) }.toList()

    private fun toInterface(ni: NetworkInterface) = Interface(
        up = runCatching { ni.isUp }.getOrDefault(false),
        loopback = runCatching { ni.isLoopback }.getOrDefault(false),
        pointToPoint = runCatching { ni.isPointToPoint }.getOrDefault(false),
        addresses = ni.interfaceAddresses.mapNotNull { ia ->
            ia.address?.let { Address(unmap(it.address), ia.networkPrefixLength.toInt()) }
        },
    )

    private fun unmap(raw: ByteArray): ByteArray {
        if (raw.size != 16) return raw
        val prefix = ByteArray(10) + byteArrayOf(0xFF.toByte(), 0xFF.toByte())
        return if (raw.copyOfRange(0, 12).contentEquals(prefix)) raw.copyOfRange(12, 16) else raw
    }

    /** §8.3: whether the TV may use a received `address_hint` to pre-seed the console (never the TV's own, never link-local). */
    fun hintUsable(interfaces: List<Interface>, hint: String): Boolean {
        val h = TransferAddress.parse(hint) ?: return false
        if (interfaces.any { it.addresses.any { a -> a.bytes.contentEquals(h) } }) return false
        if (h.size == 16 && isLinkLocal(h)) return false
        return interfaces.filter { it.lan }.any { onLink(it.addresses, h) }
    }

    private fun onLink(ifaceAddresses: List<Address>, source: ByteArray): Boolean {
        if (source.size == 4) {
            for (a in ifaceAddresses.filter { it.bytes.size == 4 }) {
                if (!prefixMatch(source, a.bytes, a.prefixLen)) continue
                if (a.prefixLen <= 30 && (source.contentEquals(networkAddress(a)) || source.contentEquals(broadcastAddress(a)))) continue
                return true
            }
            return false
        }
        if (isLinkLocal(source)) return true // fe80::/10, scoped to this (LAN) interface
        return ifaceAddresses.any { it.bytes.size == 16 && sameSlash64(source, it.bytes) }
    }

    private fun prefixMatch(a: ByteArray, b: ByteArray, prefix: Int): Boolean {
        var bits = prefix
        var i = 0
        while (bits >= 8) {
            if (a[i] != b[i]) return false
            i++; bits -= 8
        }
        if (bits > 0) {
            val mask = (0xFF shl (8 - bits)) and 0xFF
            if ((a[i].toInt() and mask) != (b[i].toInt() and mask)) return false
        }
        return true
    }

    private fun networkAddress(a: Address): ByteArray = maskHost(a, set = false)
    private fun broadcastAddress(a: Address): ByteArray = maskHost(a, set = true)

    private fun maskHost(a: Address, set: Boolean): ByteArray {
        val out = a.bytes.copyOf()
        var bits = a.prefixLen
        for (i in out.indices) {
            val keep = when {
                bits >= 8 -> 0xFF
                bits <= 0 -> 0x00
                else -> (0xFF shl (8 - bits)) and 0xFF
            }
            val hostMask = keep.inv() and 0xFF
            out[i] = if (set) (out[i].toInt() or hostMask).toByte() else (out[i].toInt() and keep).toByte()
            bits -= 8
        }
        return out
    }

    private fun isLinkLocal(v6: ByteArray): Boolean = v6[0] == 0xFE.toByte() && (v6[1].toInt() and 0xC0) == 0x80

    private fun sameSlash64(a: ByteArray, b: ByteArray): Boolean {
        for (i in 0 until 8) if (a[i] != b[i]) return false
        return true
    }
}
