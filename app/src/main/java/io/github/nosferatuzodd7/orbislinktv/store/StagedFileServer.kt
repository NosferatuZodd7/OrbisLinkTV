// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.ConsoleFiles
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread

/**
 * Hands an installer that takes addresses (the PS4's Remote Package Installer, a PS5's nexHEN) the package that is already
 * whole and checked on that same console: each request is read back over FTP and nothing is kept here. It answers what OrbisLink's
 * `LocalHttpServer` does (several connections at once; "a-b", "a-" and "-n" ranges), only to [console], and only on a
 * random path. Open only while its install runs. Never tried on a console: how the installer's requests and the
 * console's FTP server get on together is still to be confirmed.
 */
internal class StagedFileServer(
    private val files: ConsoleFiles,
    private val path: String,
    private val size: Long,
    private val console: InetAddress,
    local: InetAddress,
) : Closeable {
    private val socket = ServerSocket(0, 16, local)
    private val route = "/f/${hex(ByteArray(16).also(SecureRandom()::nextBytes))}/${path.substringAfterLast('/')}"
    private val slots = Semaphore(8)
    private val clients: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    private val sent = ArrayList<LongRange>()

    /** Grows with every byte sent, also one that was sent before. */
    @Volatile var writes = 0L
        private set

    val url = "http://${local.hostAddress}:${socket.localPort}$route"

    /** The bytes of the file sent so far, each counted once however often it was asked for. */
    val served: Long get() = synchronized(sent) { sent.sumOf { it.last - it.first + 1 } }

    init {
        thread(isDaemon = true, name = "store-server") {
            while (true) {
                val client = try {
                    socket.accept()
                } catch (_: IOException) {
                    return@thread // closed
                }
                if (client.inetAddress != console || !slots.tryAcquire()) {
                    runCatching { client.close() }
                    continue
                }
                clients += client
                if (socket.isClosed) runCatching { client.close() } // closed between the two
                thread(isDaemon = true, name = "store-server-client") {
                    try {
                        client.use(::answer)
                    } catch (_: IOException) {
                        // The console closed it, or its FTP server did: it asks again for what it lacks.
                    } finally {
                        clients -= client
                        slots.release()
                    }
                }
            }
        }
    }

    /** Ends the transfers under way too. */
    override fun close() {
        socket.close()
        clients.forEach { runCatching { it.close() } }
    }

    private fun answer(client: Socket) {
        client.soTimeout = 30_000
        val lines = ConsoleHttp.readHead(client.getInputStream().buffered()) ?: return
        val out = client.getOutputStream()
        val (method, target) = lines.first().split(' ').let { it[0] to it.getOrElse(1) { "" } }
        fun head(status: String, length: Long, vararg extra: String) {
            val headers = listOf("HTTP/1.1 $status", "Content-Type: application/octet-stream", "Accept-Ranges: bytes", "Content-Length: $length", "Connection: close") + extra
            out.write((headers.joinToString("\r\n") + "\r\n\r\n").toByteArray())
            out.flush()
        }
        if (method != "GET" && method != "HEAD") return head("405 Method Not Allowed", 0, "Allow: GET, HEAD")
        if (target.substringBefore('?') != route) return head("404 Not Found", 0)
        val asked = ConsoleHttp.headerOf(lines, "Range")
        val range = when (val r = rangeOf(asked, size)) {
            Range.Malformed -> return head("400 Bad Request", 0)
            Range.Outside -> return head("416 Range Not Satisfiable", 0, "Content-Range: bytes */$size")
            is Range.Bytes -> r
        }
        val length = range.last - range.first + 1
        if (asked == null) head("200 OK", length) else head("206 Partial Content", length, "Content-Range: bytes ${range.first}-${range.last}/$size")
        if (method == "HEAD") return
        files.copyRange(path, range.first, length, Counted(out, range.first))
        out.flush()
    }

    private inner class Counted(private val out: OutputStream, private var at: Long) : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            if (length == 0) return
            out.write(bytes, offset, length)
            cover(at, at + length - 1)
            at += length
        }
    }

    private fun cover(first: Long, last: Long) = synchronized(sent) {
        writes += last - first + 1
        val touching = sent.filter { it.first <= last + 1 && it.last + 1 >= first }
        sent.removeAll(touching.toSet())
        sent += minOf(first, touching.minOfOrNull { it.first } ?: first)..maxOf(last, touching.maxOfOrNull { it.last } ?: last)
    }

    internal sealed interface Range {
        data class Bytes(val first: Long, val last: Long) : Range
        data object Outside : Range
        data object Malformed : Range
    }

    companion object {
        /** The first range of a Range header on a file of [size] bytes, as OrbisLink reads it; the whole file without one. */
        internal fun rangeOf(header: String?, size: Long): Range {
            if (header == null) return Range.Bytes(0, size - 1)
            if (!header.startsWith("bytes=", ignoreCase = true)) return Range.Malformed
            val m = Regex("\\s*(\\d{0,18})-(\\d{0,18})\\s*").matchEntire(header.substring(6).substringBefore(',')) ?: return Range.Malformed
            val from = m.groupValues[1].toLongOrNull()
            val to = m.groupValues[2].toLongOrNull()
            return when {
                from == null && to == null -> Range.Malformed
                from == null -> if (to == 0L) Range.Outside else Range.Bytes(maxOf(0, size - to!!), size - 1)
                from >= size || (to != null && to < from) -> Range.Outside
                else -> Range.Bytes(from, minOf(to ?: (size - 1), size - 1))
            }
        }
    }
}
