// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import java.io.Closeable
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * The TV's receive window (REGISTRATION_TRANSFER.md §3, §6.1): a TCP listener on 7721 (or any free port), UDP
 * 7720 broadcast announcements on LAN interfaces every second, and acceptance of the first on-link connection,
 * after which it stops announcing and closes the listener. The handshake itself is [TvReceiver].
 *
 * Only broadcasts are sent, so no Android `MulticastLock` is needed (that lock is for receiving); the socket
 * sets `SO_BROADCAST`. Not exercised off a real network: the on-link rule, framing and crypto are unit-tested,
 * this is the glue that runs them over sockets.
 */
internal class TransferWindow(private val tvNameBytes: ByteArray) : Closeable {
    private val listener = bindListener()
    @Volatile private var announcing = true
    private var announcer: Thread? = null

    /** The TCP port the TV listens on (§3.2). */
    val port: Int get() = listener.localPort

    /** The TV's own LAN IPv4 addresses, to show for manual entry (§3.2). */
    fun displayAddresses(): List<String> = lanInterfaces().flatMap { ni ->
        ni.interfaceAddresses.mapNotNull { it.address as? Inet4Address }.map { it.hostAddress }
    }

    /** Starts the 1 s announcer. [onError] is best effort; a per-interface send failure does not end the window (§3.1). */
    fun startAnnouncing() {
        announcer = Thread {
            while (announcing && !Thread.currentThread().isInterrupted) {
                broadcastOnce()
                try {
                    Thread.sleep(1000)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }.apply { isDaemon = true; name = "oltr-announce"; start() }
    }

    /**
     * Blocks until the first on-link connection arrives (§3.2), then stops announcing and closes the listener and
     * returns the accepted socket; or null when [deadlineMillis] (the end of the 120 s window) passes first.
     */
    fun awaitOnLinkConnection(deadlineMillis: Long): Socket? {
        try {
            while (true) {
                val remaining = deadlineMillis - System.currentTimeMillis()
                if (remaining <= 0) return null
                listener.soTimeout = remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                val socket = try {
                    listener.accept()
                } catch (_: SocketTimeoutException) {
                    return null
                } catch (_: java.io.IOException) {
                    return null // the listener was closed (cancel) or the accept failed: the window ends
                }
                val onLink = try {
                    OnLink.accept(OnLink.snapshot(), socket.localAddress, socket.inetAddress)
                } catch (e: Exception) {
                    // Reading the interfaces threw: close the connection and report a failure (not a quiet timeout).
                    runCatching { socket.close() }
                    throw java.io.IOException("on-link check failed", e)
                }
                if (onLink) return socket
                runCatching { socket.close() } // off-link: close unanswered, keep the window open (§3.2)
            }
        } finally {
            // One connection per window: once accepted (or the window ends) stop announcing and close the listener.
            stopAnnouncing()
            runCatching { listener.close() }
        }
    }

    private fun broadcastOnce() {
        for (ni in lanInterfaces()) {
            for (ia in ni.interfaceAddresses) {
                val addr = ia.address as? Inet4Address ?: continue
                val payload = TransferAnnouncement.bytes(tvNameBytes, port)
                runCatching {
                    DatagramSocket(InetSocketAddress(addr, 0)).use { sock ->
                        sock.broadcast = true
                        ia.broadcast?.let { sock.send(DatagramPacket(payload, payload.size, it, ANNOUNCE_PORT)) }
                        sock.send(DatagramPacket(payload, payload.size, LIMITED_BROADCAST, ANNOUNCE_PORT))
                    }
                }
            }
        }
    }

    private fun stopAnnouncing() {
        announcing = false
        announcer?.interrupt()
    }

    override fun close() {
        stopAnnouncing()
        runCatching { listener.close() }
    }

    // The interface list can throw (SocketException) or be null: that round then has no addresses, never a crash
    // in the announcer thread.
    private fun lanInterfaces(): List<NetworkInterface> =
        runCatching { NetworkInterface.getNetworkInterfaces()?.toList() }.getOrNull().orEmpty().filter {
            runCatching { it.isUp && !it.isLoopback && !it.isPointToPoint }.getOrDefault(false)
        }

    companion object {
        const val ANNOUNCE_PORT = 7720
        const val DEFAULT_TCP_PORT = 7721
        const val WINDOW_MILLIS = 120_000L
        private val LIMITED_BROADCAST: InetAddress = InetAddress.getByName("255.255.255.255")

        private fun bindListener(): ServerSocket =
            try {
                ServerSocket(DEFAULT_TCP_PORT)
            } catch (_: java.io.IOException) {
                ServerSocket(0) // 7721 in use: any free port (§3.2)
            }
    }
}

/** The announcement datagram (§3.1): compact UTF-8 JSON, non-ASCII raw, only `"` and `\` escaped. */
internal object TransferAnnouncement {
    fun bytes(tvNameBytes: ByteArray, port: Int): ByteArray {
        val name = String(tvNameBytes, Charsets.UTF_8).replace("\\", "\\\\").replace("\"", "\\\"")
        return """{"oltr":1,"name":"$name","port":$port}""".toByteArray(Charsets.UTF_8)
    }
}
