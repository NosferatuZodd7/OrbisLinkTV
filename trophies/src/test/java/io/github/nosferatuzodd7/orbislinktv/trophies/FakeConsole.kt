// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Collections
import kotlin.concurrent.thread

/** A console's files for the tests (made-up data only); folders are those of the files plus [dirs]. */
class ConsoleTree {
    val files = LinkedHashMap<String, ByteArray>()
    val dirs = LinkedHashSet<String>()

    fun file(path: String, bytes: ByteArray) = apply { files[path] = bytes }
    fun dir(path: String) = apply { dirs += path }

    fun isDir(path: String): Boolean = path == "/" || path in dirs || files.keys.any { it.startsWith("$path/") } || dirs.any { it.startsWith("$path/") }

    fun list(dir: String): List<FtpEntry>? {
        if (!isDir(dir)) return null
        val prefix = if (dir == "/") "/" else "$dir/"
        val names = (files.keys + dirs).filter { it.startsWith(prefix) }.map { it.removePrefix(prefix).substringBefore('/') }.toSortedSet()
        return names.map { n -> FtpEntry(n, prefix + n, size = files[prefix + n]?.size?.toLong() ?: 0, isDirectory = files[prefix + n] == null) }
    }
}

/** [TrophyFtp] over a [ConsoleTree], without sockets; [lostAfter] calls, every call fails as a console gone. */
class MemoryFtp(private val tree: ConsoleTree, private val lostAfter: Int = Int.MAX_VALUE) : TrophyFtp {
    var calls = 0
        private set

    private fun call() {
        if (++calls > lostAfter) throw FtpException("the console closed the connection")
    }

    private fun bytes(path: String) = tree.files[path] ?: throw FtpException("server said: 550 No such file", final = true, missing = true)

    override fun list(dir: String): List<FtpEntry> {
        call()
        return tree.list(dir) ?: throw FtpException("no such folder", final = true, missing = true)
    }

    override fun size(path: String): Long? = call().let { tree.files[path]?.size?.toLong() }

    override fun read(path: String, maxBytes: Int): ByteArray {
        call()
        return bytes(path).also { if (it.size > maxBytes) throw FtpException("file too large", final = true) }
    }

    override fun readRange(path: String, offset: Long, length: Int): ByteArray {
        call()
        val b = bytes(path)
        val from = minOf(offset, b.size.toLong()).toInt()
        return b.copyOfRange(from, minOf(b.size.toLong(), from.toLong() + length).toInt())
    }

    override fun readToFile(path: String, target: File, maxBytes: Long) {
        call()
        val b = bytes(path)
        if (b.size > maxBytes) throw FtpException("file too large", final = true)
        target.writeBytes(b)
    }
}

/** [base], but data inside a container comes one byte short (its header and table do not), as when a file changed. */
class ShortData(private val base: TrophyFtp) : TrophyFtp by base {
    override fun readRange(path: String, offset: Long, length: Int): ByteArray =
        base.readRange(path, offset, length).let { if (offset > 0x60 && it.isNotEmpty()) it.copyOf(it.size - 1) else it }
}

/**
 * A loopback FTP server serving a [ConsoleTree] the way the HEN servers do (anonymous login, PASV, CWD, LIST, SIZE,
 * REST, RETR), recording every command it receives. Anything else, a write included, is recorded and refused (502).
 * [dropOnRetrOf]: the server is gone from halfway through sending that file, as when a console restarts mid-read.
 */
class FakeFtpServer(private val tree: ConsoleTree, private val dropOnRetrOf: String? = null) : AutoCloseable {
    val commands: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val listener = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    @Volatile private var running = true
    val port: Int get() = listener.localPort

    init {
        thread(isDaemon = true) {
            while (running) {
                val conn = try { listener.accept() } catch (e: Exception) { break }
                thread(isDaemon = true) { runCatching { serve(conn) } }
            }
        }
    }

    override fun close() {
        running = false
        runCatching { listener.close() }
    }

    private fun serve(conn: Socket) {
        val reader = BufferedReader(InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))
        val out = conn.getOutputStream()
        fun send(line: String) { out.write((line + "\r\n").toByteArray(StandardCharsets.UTF_8)); out.flush() }
        send("220 Fake console FTP")
        var data: ServerSocket? = null
        var rest = 0
        while (true) {
            val line = reader.readLine() ?: break
            commands += line
            val verb = line.substringBefore(' ').uppercase()
            val arg = line.substringAfter(' ', "")
            when (verb) {
                "USER" -> send("331 Need password")
                "PASS" -> send("230 Logged in")
                "TYPE" -> send("200 Type set")
                "FEAT" -> { send("211-Features"); send(" SIZE"); send(" REST STREAM"); send("211 End") }
                "PASV" -> {
                    data = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 5_000 }
                    val p = data.localPort
                    send("227 Entering Passive Mode (127,0,0,1,${p shr 8},${p and 0xFF})")
                }
                "CWD" -> send(if (tree.isDir(arg)) "250 OK" else "550 No such folder")
                "LIST" -> {
                    val entries = tree.list(arg)
                    if (entries == null) { send("550 No such folder"); data?.close() } else {
                        send("150 Here it comes")
                        data!!.accept().use { s ->
                            s.getOutputStream().write(entries.joinToString("") {
                                (if (it.isDirectory) "drwxr-xr-x" else "-rw-r--r--") + "   1 ps4 ps4 ${it.size} Jan 01 00:00 ${it.name}\r\n"
                            }.toByteArray(StandardCharsets.UTF_8))
                        }
                        data.close()
                        send("226 Transfer complete")
                    }
                }
                "SIZE" -> tree.files[arg]?.let { send("213 ${it.size}") } ?: send("550 No such file")
                "REST" -> { rest = arg.toInt(); send("350 Restarting at $rest") }
                "RETR" -> {
                    val bytes = tree.files[arg]
                    if (bytes == null) { send("550 No such file"); data?.close() } else {
                        send("150 Sending")
                        val s = data!!.accept()
                        val from = minOf(rest, bytes.size)
                        rest = 0
                        if (arg == dropOnRetrOf) {
                            runCatching { s.getOutputStream().write(bytes, from, (bytes.size - from) / 2) }
                            s.close(); data.close(); conn.close(); close() // the console is gone: no reply, nothing more
                            return
                        }
                        runCatching { s.getOutputStream().write(bytes, from, bytes.size - from) }
                        s.close(); data.close()
                        send("226 Transfer complete")
                    }
                }
                "QUIT" -> { send("221 Bye"); break }
                else -> send("502 Not allowed")
            }
        }
        runCatching { conn.close() }
    }
}
