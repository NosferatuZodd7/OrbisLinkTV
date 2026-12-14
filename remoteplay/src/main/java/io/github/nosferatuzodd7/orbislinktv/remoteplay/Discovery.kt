// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay

import java.net.Inet4Address
import java.net.NetworkInterface

/** Why a discovery call failed; the message is fit to show the user. */
sealed class DiscoveryException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class InvalidAddress(val address: String) :
        DiscoveryException("\"$address\" is not an IP address or a name that resolves.")

    class NoAnswer(val address: String, val timeoutMs: Int) :
        DiscoveryException(
            "No console answered at $address within $timeoutMs ms. " +
                "Is Remote Play enabled on the console, the address right and the TV on the same network?",
        )

    class Unavailable(cause: Throwable) :
        DiscoveryException("Console discovery could not start: ${cause.message}", cause)
}

/** Turns the native field list (see [ChiakiNative.FIELDS_PER_CONSOLE]) into consoles. Text is UTF-8 from the network. */
internal fun consolesFrom(fields: Array<ByteArray?>): List<Console> =
    fields.toList().chunked(ChiakiNative.FIELDS_PER_CONSOLE).filter { it.size == ChiakiNative.FIELDS_PER_CONSOLE }.map { f ->
        fun text(i: Int) = f[i]?.toString(Charsets.UTF_8)
        Console(
            id = text(0).orEmpty(),
            name = text(1).orEmpty(),
            address = text(2).orEmpty(),
            state = when (text(3)) {
                "ready" -> ConsoleState.Ready
                "standby" -> ConsoleState.Standby
                else -> ConsoleState.Unknown
            },
            isPs5 = text(4) == "1",
            systemVersion = text(5).orEmpty(),
            runningAppName = text(6)?.takeIf { it.isNotEmpty() },
            runningTitleId = text(7)?.takeIf { it.isNotEmpty() },
        )
    }

internal class LanTargets(val broadcasts: List<String>, val hosts: List<String>)

/**
 * What a scan asks, ported from OrbisLink's net/lan_scan.cpp: 255.255.255.255 leaves through one interface only
 * and some routers do not pass broadcasts between Wi-Fi and cable, so also each interface's own broadcast address
 * and, on small private networks (/23 or smaller), every address one by one (at most [maxHosts], our own left out).
 * [addresses] are the IPv4 addresses of the up, non-loopback interfaces, with their prefix length.
 */
internal fun lanTargets(addresses: List<Pair<Inet4Address, Int>>, maxHosts: Int = 1024): LanTargets {
    val broadcasts = linkedSetOf("255.255.255.255")
    val hosts = linkedSetOf<Int>()
    val own = addresses.map { it.first.toInt() }.toSet()
    for ((inet, prefix) in addresses) {
        val address = inet.toInt()
        // No address yet, link-local, or a network with no room for a console.
        if (address == 0 || inet.isLinkLocalAddress || inet.isLoopbackAddress || prefix <= 0 || prefix >= 31) continue
        val mask = -1 shl (32 - prefix)
        val network = address and mask
        val broadcast = network or mask.inv()
        broadcasts += ipv4Text(broadcast)
        if (prefix < 23 || !isPrivate(address)) continue
        for (host in network + 1 until broadcast) {
            if (hosts.size >= maxHosts) break
            if (host !in own) hosts += host
        }
    }
    return LanTargets(broadcasts.toList(), hosts.map(::ipv4Text))
}

/** IPv4 addresses of this device's interfaces that are up: Ethernet, Wi-Fi or both. */
internal fun localIpv4Addresses(): List<Pair<Inet4Address, Int>> =
    runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.interfaceAddresses }
            .mapNotNull { ia -> (ia.address as? Inet4Address)?.let { it to ia.networkPrefixLength.toInt() } }
    }.getOrDefault(emptyList())

private fun Inet4Address.toInt(): Int = address.fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 0xff) }

private fun ipv4Text(ip: Int) = "${ip ushr 24}.${(ip ushr 16) and 0xff}.${(ip ushr 8) and 0xff}.${ip and 0xff}"

private fun isPrivate(ip: Int): Boolean =
    (ip ushr 24) == 10 || (ip ushr 20) == ((172 shl 4) or 1) || (ip ushr 16) == ((192 shl 8) or 168)
