// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import java.net.InetSocketAddress
import java.net.Socket

data class LoaderResult(val sent: Boolean, val error: String? = null)

/** Sends a payload's bytes to a jailbroken console's loader port; a fake in tests. */
interface LoaderSender {
    fun send(host: String, port: Int, bytes: ByteArray): LoaderResult
}

/**
 * Sends a payload whole to a console's loader port over TCP (GoldHEN's BinLoader 9090, the PS5's ELF loader 9021, …).
 * A subset ported from OrbisLink's `PayloadSender`: connect, write the file, close. A port that does not answer is a
 * clear failure (the menu turns it into "not supported on this console"), never a silent one.
 * shortcut: does not read back what the payload prints; add the listen loop if the UI later shows a payload's output.
 */
class TcpLoaderSender(
    private val connectTimeoutMs: Int = 3_000,
    private val writeTimeoutMs: Int = 15_000,
) : LoaderSender {
    override fun send(host: String, port: Int, bytes: ByteArray): LoaderResult {
        val socket = Socket()
        return try {
            socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
            socket.soTimeout = writeTimeoutMs
            socket.getOutputStream().apply { write(bytes); flush() }
            LoaderResult(sent = true)
        } catch (e: Exception) {
            LoaderResult(sent = false, error = e.message ?: e.javaClass.simpleName)
        } finally {
            runCatching { socket.close() }
        }
    }
}
