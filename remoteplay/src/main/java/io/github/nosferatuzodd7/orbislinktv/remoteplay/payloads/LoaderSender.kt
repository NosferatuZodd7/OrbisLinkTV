// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import java.io.Closeable
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

/** [opened]: the port took the connection, whatever came after. */
data class LoaderResult(val sent: Boolean, val error: String? = null, val opened: Boolean = sent)

/** Sends a payload's bytes to a jailbroken console's loader port; a fake in tests. */
interface LoaderSender {
    fun send(host: String, port: Int, bytes: ByteArray): LoaderResult
}

/**
 * Sends a payload whole to a console's loader port over TCP (GoldHEN's BinLoader 9090, the PS5's ELF loader 9021, …).
 * A subset ported from OrbisLink's `PayloadSender`: connect, write the file, close. A closed port, and one that takes
 * nothing more for [writeTimeoutMs], are each a failure of their own, never a silent one.
 * It does not read back what the payload prints: [LoaderSession] does.
 */
class TcpLoaderSender(
    private val connectTimeoutMs: Int = 3_000,
    private val writeTimeoutMs: Int = 15_000,
) : LoaderSender {
    override fun send(host: String, port: Int, bytes: ByteArray): LoaderResult {
        val socket = Socket()
        return try {
            socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
            val out = FtpClient.GuardedOutput(socket, writeTimeoutMs)
            try { out.write(bytes, 0, bytes.size) } finally { out.stopGuard() }
            LoaderResult(sent = true)
        } catch (e: Exception) {
            LoaderResult(sent = false, error = e.message ?: e.javaClass.simpleName, opened = socket.isConnected)
        } finally {
            runCatching { socket.close() }
        }
    }
}

/**
 * A payload on its way to a loader port, on a thread of its own, and that connection held open until [close]: what the
 * payload prints comes back on it, each line to [onLine] on that thread. Nothing of it is kept nor logged here.
 */
class LoaderSession(
    host: String,
    port: Int,
    bytes: ByteArray,
    connectTimeoutMs: Int = 3_000,
    private val onLine: (String) -> Unit,
) : Closeable {
    private val socket = Socket()

    /** The payload went out whole: from here on it runs, or never will. */
    @Volatile var sent = false
        private set

    /** Why the payload did not go out whole; null while it is on its way and once it went. */
    @Volatile var error: String? = null
        private set

    init {
        thread(isDaemon = true, name = "loader-session") {
            try {
                socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
                socket.getOutputStream().apply { write(bytes); flush() }
                sent = true
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
                return@thread
            }
            runCatching { listen() } // ended by the console or by [close]
        }
    }

    private fun listen() {
        val input = socket.getInputStream().bufferedReader()
        val line = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0 || c == '\n'.code) {
                if (line.isNotEmpty()) onLine(line.trimEnd('\r', '\u0000').toString())
                line.clear()
                if (c < 0) return
            } else if (line.length < MAX_LINE) {
                line.append(c.toChar())
            }
        }
    }

    /** Also ends a send or a connect under way. */
    override fun close() {
        runCatching { socket.close() }
    }

    private companion object {
        const val MAX_LINE = 4096
    }
}
