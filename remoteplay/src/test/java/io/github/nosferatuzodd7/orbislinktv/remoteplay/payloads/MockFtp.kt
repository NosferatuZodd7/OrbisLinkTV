// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import kotlin.concurrent.thread

/**
 * A tiny in-memory FTP server on loopback, speaking the subset the HEN consoles' servers do (greeting, anonymous
 * login, PASV, LIST/MLSD, SIZE, RETR, STOR, DELE). Mirrors the mock console's `FtpSession` closely enough to exercise
 * [FtpClient]. Test-only; never used in the app.
 */
// ps4Style: like the PS4 servers, LIST of a folder that does not exist lists the current folder ("/") instead of failing.
// abortRetr: RETR sends half of the file, then 426, as a server whose transfer broke off.
// refuseRetr: the reply to every RETR, though SIZE knows the file. noSize: a server without SIZE.
// live: a folder lists the files and folders that are in it now, not what [dir] said.
// refuseList: a folder that opens (CWD) but may not be listed. dropOnSize: the connection is cut when SIZE is asked.
class MockFtp(
    private val mlsd: Boolean,
    private val stall: Boolean = false,
    private val ps4Style: Boolean = false,
    private val abortRetr: Boolean = false,
    private val refuseList: Boolean = false,
    private val dropOnSize: Boolean = false,
    private val refuseRetr: String? = null,
    private val noSize: Boolean = false,
    private val live: Boolean = false,
    private val pasvReply: String? = null, // sent instead of the real address
    private val pasvHost: String = "127.0.0.1", // named in the 227 instead; something else listens there, on the same port
    private val charset: Charset = StandardCharsets.UTF_8, // of the names on its disk
) {
    data class Node(
        val name: String,
        val isDir: Boolean = false,
        val size: Long = 0,
        val isSymlink: Boolean = false,
        val target: String = "",
    )

    private val listings = HashMap<String, List<Node>>()
    private val files = HashMap<String, ByteArray>()
    private lateinit var listener: ServerSocket
    private var accepting: Thread? = null

    /** Connections to [pasvHost], which is not this server. */
    val strayed = java.util.concurrent.atomic.AtomicInteger()
    @Volatile private var running = true

    /** An upload is accepted and never read, as from a console switched off in the middle. */
    @Volatile var stuckStor = false

    /** The reply after an upload: "552 …" is a full disk. */
    @Volatile var storReply = "226 Transfer complete"

    /** The reply after a listing: "426 …" is one that broke off. */
    @Volatile var listReply = "226 Transfer complete"

    /** The yes to DELE, RNTO and RMD: 226 in older ftpsrv code. */
    @Volatile var done = "250 Done"

    /** Every command as it came, but the login's; what [answers] gives for one is sent as it is, and nothing is done. */
    val commands = java.util.concurrent.CopyOnWriteArrayList<String>()
    @Volatile var answers: (String) -> String? = { null }

    /** The connection ends right after one of [answers]. */
    @Volatile var hangsUp = false

    /** Room for so many bytes a file: a longer upload is cut there and answered 552. */
    @Volatile var room = Int.MAX_VALUE

    /** What a server with no more room says; one that did not notice says 226. */
    @Volatile var fullReply = "552 No space left"

    /** Left out of every [live] listing. */
    @Volatile var hidden = ""

    /** RETR of this file ends at once, with nothing sent and a 226. */
    @Volatile var readsEmpty = ""

    /** Of the commands with no data connection, those that are done and never answered: the connection ends instead. */
    @Volatile var mutes: (String) -> Boolean = { false }

    /** The next so many connections get no greeting: [full], or nothing at all, and are closed. */
    val turnsAway = java.util.concurrent.atomic.AtomicInteger()
    @Volatile var full: String? = "421 Too many connections"
    val folders = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    val opened = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    val port: Int get() = listener.localPort

    fun dir(path: String, nodes: List<Node>) { listings[norm(path)] = nodes }
    fun file(path: String, bytes: ByteArray) { files[norm(path)] = bytes }
    fun content(path: String): ByteArray? = files[norm(path)]
    fun has(path: String): Boolean = files.containsKey(norm(path))

    fun start(port: Int = 0) {
        listener = ServerSocket(port, 8, InetAddress.getByName("127.0.0.1"))
        accepting = thread(isDaemon = true) {
            while (running) {
                val conn = try { listener.accept() } catch (e: Exception) { break }
                thread(isDaemon = true) { runCatching { serve(conn) } }
            }
        }
    }

    fun close() {
        running = false
        runCatching { listener.close() }
        accepting?.join(2_000) // the port is free once it has stopped
    }

    private fun serve(conn: Socket) {
        val reader = BufferedReader(InputStreamReader(conn.getInputStream(), charset))
        val out = conn.getOutputStream()
        var muted = false
        fun send(line: String) { if (!muted) out.write((line + "\r\n").toByteArray(charset)); out.flush() }
        if (turnsAway.getAndUpdate { maxOf(0, it - 1) } > 0) { full?.let(::send); return conn.close() }
        send("220 Mock FTP Server")
        if (stall) { while (running) Thread.sleep(50); return } // accept, greet, then never answer: a read timeout
        var dataListener: ServerSocket? = null
        var restAt = 0
        var renameFrom = ""
        while (true) {
            val line = reader.readLine() ?: break
            val sp = line.indexOf(' ')
            val cmd = (if (sp == -1) line else line.substring(0, sp)).uppercase()
            val arg = if (sp == -1) "" else line.substring(sp + 1)
            if (cmd !in listOf("USER", "PASS", "TYPE")) commands += line
            val answer = answers(line)
            if (answer != null) {
                out.write(answer.toByteArray(charset))
                if (hangsUp) break else continue
            }
            muted = mutes(line)
            when (cmd) {
                "USER" -> send("331 Need password")
                "PASS" -> send("230 Logged in")
                "TYPE" -> send("200 Type set")
                "FEAT" -> {
                    send("211-Features")
                    send(" SIZE")
                    if (mlsd) send(" MLSD")
                    send("211 End")
                }
                "PASV" -> {
                    dataListener = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 5_000 }
                    val p = dataListener.localPort
                    if (pasvHost != "127.0.0.1") {
                        val other = ServerSocket(p, 1, InetAddress.getByName(pasvHost))
                        thread(isDaemon = true) { other.use { while (running) { it.accept().close(); strayed.incrementAndGet() } } }
                    }
                    send(pasvReply ?: "227 Entering Passive Mode (${pasvHost.replace('.', ',')},${p shr 8},${p and 0xFF})")
                }
                "CWD" -> if (listings.containsKey(norm(arg)) || norm(arg) in folders || (live && nodesIn(norm(arg)).isNotEmpty())) send("250 OK") else send("550 Invalid directory")
                "LIST", "MLSD" -> {
                    val nodes = if (live) nodesIn(norm(arg)) else listings[norm(arg)] ?: if (ps4Style) listings["/"] else null
                    if (nodes == null || refuseList) { send("550 No such folder"); dataListener?.close(); dataListener = null }
                    else {
                        send("150 Here it comes")
                        val data = dataListener!!.accept()
                        val body = nodes.joinToString("") { (if (cmd == "LIST") unixLine(it) else mlsdLine(it)) + "\r\n" }
                        data.getOutputStream().write(body.toByteArray(charset))
                        data.close(); dataListener.close(); dataListener = null
                        send(listReply)
                    }
                }
                "REST" -> { restAt = arg.trim().toInt(); send("350 Restarting at $restAt") }
                "SIZE" -> if (dropOnSize) break else if (noSize) send("502 Not supported") else files[norm(arg)]?.let { send("213 ${it.size}") } ?: send("550 No such file")
                "RETR" -> {
                    val bytes = files[norm(arg)]
                    if (bytes == null || refuseRetr != null) { send(refuseRetr ?: "550 No such file"); dataListener?.close(); dataListener = null }
                    else {
                        send("150 Sending")
                        val data = dataListener!!.accept()
                        // A reader that stops early closes its end: the rest is not written, as on a real server.
                        val from = minOf(restAt, bytes.size)
                        val count = if (norm(arg) == readsEmpty) 0 else if (abortRetr) (bytes.size - from) / 2 else bytes.size - from
                        runCatching { data.getOutputStream().write(bytes, from, count) }
                        restAt = 0
                        data.close(); dataListener.close(); dataListener = null
                        send(if (abortRetr) "426 Transfer aborted" else "226 Transfer complete")
                    }
                }
                "STOR" -> {
                    send("150 Receiving")
                    val data = dataListener!!.accept()
                    while (stuckStor && running) Thread.sleep(50)
                    val sent = data.getInputStream().readBytes()
                    files[norm(arg)] = sent.copyOf(minOf(sent.size, room))
                    data.close(); dataListener.close(); dataListener = null
                    send(if (sent.size > room) fullReply else storReply)
                }
                "DELE" -> if (files.remove(norm(arg)) != null) send(done) else send("550 No such file")
                // Like the PS5's ftpsrv: MKD of a folder that is there already is refused.
                "MKD" -> if (folders.add(norm(arg))) send("257 Created") else send("550 File exists")
                "RMD" -> if (files.keys.any { it.startsWith(norm(arg) + "/") }) send("550 Directory not empty") else if (folders.remove(norm(arg))) send(done) else send("550 Not a directory")
                "RNFR" -> if (files.containsKey(norm(arg))) { renameFrom = norm(arg); send("350 Ready") } else send("550 No such file")
                "RNTO" -> { files[norm(arg)] = files.remove(renameFrom)!!; send(done) }
                "SITE" -> if (arg.startsWith("CHMOD 777 ") && norm(arg.removePrefix("CHMOD 777 ")).let { it in files || it in folders }) { opened.add(norm(arg.removePrefix("CHMOD 777 "))); send("200 OK") } else send("500 What")
                "QUIT" -> { send("221 Bye"); break }
                else -> send("502 Not supported")
            }
            if (muted) break
        }
        runCatching { conn.close() }
    }

    private fun nodesIn(dir: String): List<Node> = (files.keys + folders).filter { it.substringBeforeLast('/') == dir.trimEnd('/') && it != hidden }
        .map { Node(it.substringAfterLast('/'), isDir = it in folders, size = files[it]?.size?.toLong() ?: 0) }

    private fun unixLine(n: Node): String {
        val perms = when { n.isSymlink -> "lrwxrwxrwx"; n.isDir -> "drwxr-xr-x"; else -> "-rw-r--r--" }
        val shown = if (n.isSymlink) "${n.name} -> ${n.target}" else n.name
        return "$perms   1 ps4 ps4 ${n.size} Jan 01 00:00 $shown"
    }

    private fun mlsdLine(n: Node): String {
        val type = when { n.isSymlink -> "OS.unix=symlink"; n.isDir -> "dir"; else -> "file" }
        return "type=$type;size=${n.size};modify=20260101000000; ${n.name}"
    }

    private fun norm(path: String) = "/" + path.split('/').filter { it.isNotEmpty() }.joinToString("/")
}
