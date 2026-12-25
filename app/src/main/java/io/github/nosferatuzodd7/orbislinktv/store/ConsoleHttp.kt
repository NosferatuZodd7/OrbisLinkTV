// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * HTTP to a console's installer, over a plain socket as `TcpLoaderSender` does for the loaders: the installers speak no
 * TLS, and Android's own client would need the whole app opened to cleartext. One request per connection, its
 * whole answer within [readTimeoutMs]. No Origin header, which nexHEN refuses.
 */
internal class ConsoleHttp(private val host: String, private val port: Int, private val connectTimeoutMs: Int = 5_000, private val readTimeoutMs: Int = 30_000) {
    /** [local]: the TV's address on the network the console is on. */
    class Reply(val status: Int, val body: String, val local: InetAddress)

    /** Called with each request's connection open and nothing sent yet: from here on only who is there now can get it. May throw. */
    var opened: () -> Unit = {}

    fun get(path: String): Reply = ask("GET", path, null, "")

    fun postJson(path: String, body: String): Reply = ask("POST", path, "application/json", body)

    fun postForm(path: String, body: String): Reply = ask("POST", path, "application/x-www-form-urlencoded", body)

    private fun ask(method: String, path: String, type: String?, body: String): Reply = Socket().use { socket ->
        socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
        opened()
        val bytes = body.toByteArray()
        val head = buildString {
            append("$method $path HTTP/1.1\r\nHost: $host:$port\r\nConnection: close\r\n")
            if (type != null) append("Content-Type: $type\r\n")
            if (method == "POST") append("Content-Length: ${bytes.size}\r\n")
            append("\r\n")
        }
        socket.getOutputStream().run { write(head.toByteArray() + bytes); flush() }
        val input = Timed(socket, readTimeoutMs).buffered()
        val lines = readHead(input) ?: throw IOException("no answer")
        val status = Regex("HTTP/\\d\\.\\d (\\d{3}).*").matchEntire(lines.first())?.groupValues?.get(1)?.toInt() ?: throw IOException("not HTTP")
        val length = headerOf(lines, "Content-Length")?.toIntOrNull()?.takeIf { it >= 0 }
        val wanted = length ?: Int.MAX_VALUE
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (out.size() < wanted) {
            val n = input.read(buffer, 0, minOf(buffer.size, wanted - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_BODY) throw IOException("the answer is too long")
        }
        // Not an answer, as for the PC's client: a refusal may lack its code, a task's number its last digits.
        if (length != null && out.size() < wanted) throw IOException("the answer was cut short")
        Reply(status, out.toByteArray().decodeToString(), socket.localAddress)
    }

    /** Reads until [limitMs] from now, however slowly the bytes come. */
    private class Timed(private val socket: Socket, limitMs: Int) : FilterInputStream(socket.getInputStream()) {
        private val end = System.nanoTime() + limitMs * 1_000_000L

        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            val left = (end - System.nanoTime()) / 1_000_000
            if (left <= 0) throw SocketTimeoutException("the answer is too slow")
            socket.soTimeout = left.toInt()
            return super.read(bytes, offset, length)
        }
    }

    companion object {
        private const val MAX_BODY = 1 shl 20
        private const val MAX_HEAD = 16 * 1024

        /** The lines up to the empty one; null when the connection ends or they pass 16 KiB first. */
        fun readHead(input: InputStream): List<String>? {
            val head = StringBuilder()
            while (!head.endsWith("\r\n\r\n")) {
                val c = input.read()
                if (c < 0 || head.length >= MAX_HEAD) return null
                head.append(c.toChar())
            }
            return head.trimEnd().lines().map { it.trimEnd('\r') }
        }

        fun headerOf(lines: List<String>, name: String): String? =
            lines.drop(1).firstOrNull { it.substringBefore(':').trim().equals(name, ignoreCase = true) }?.substringAfter(':')?.trim()
    }
}
