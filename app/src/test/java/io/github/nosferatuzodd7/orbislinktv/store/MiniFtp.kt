// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** An FTP server on loopback over [disk] that takes one connection at a time; the next is turned away as [full] says. */
class MiniFtp(private val disk: FakeConsole, private val full: Full) : AutoCloseable {
    enum class Full { Says421, HangsUp, DoesNotListen }

    @Volatile private var server = listen(0)
    val port = server.localPort
    private val room = Semaphore(1)
    val turnedAway = AtomicInteger()

    /** An upload there gets no end. */
    @Volatile var hangs: (String) -> Boolean = { false }

    init {
        thread(isDaemon = true) {
            runCatching {
                while (true) {
                    val one = server.accept()
                    if (full == Full.DoesNotListen) {
                        server.close()
                        runCatching { one.use(::serve) }
                        server = listen(port)
                    } else thread(isDaemon = true) { runCatching { one.use(::serve) } }
                }
            }
        }
    }

    override fun close() = server.close()

    private fun listen(port: Int) = ServerSocket().apply { reuseAddress = true; bind(java.net.InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 50) }

    private fun serve(s: Socket) {
        val out = s.getOutputStream()
        fun say(text: String) { out.write("$text\r\n".toByteArray()); out.flush() }
        if (!room.tryAcquire(30, java.util.concurrent.TimeUnit.MILLISECONDS)) { // the one before may have just hung up
            turnedAway.incrementAndGet()
            if (full == Full.Says421) say("421 Too many connections")
            return
        }
        try {
            say("220 hello")
            val input = s.getInputStream().bufferedReader()
            var data: ServerSocket? = null
            var from = ""
            fun done(change: () -> Unit) = say(try { change(); "250 done" } catch (_: FtpException) { "550 no" })
            while (true) {
                val line = input.readLine() ?: return
                Thread.sleep(3)
                val path = line.substringAfter(' ', "")
                when (line.substringBefore(' ')) {
                    "USER" -> say("331 x")
                    "PASS" -> say("230 x")
                    "FEAT" -> say("211-F\r\n MLSD\r\n211 End")
                    "CWD" -> say(if (path in disk.folders) "250 ok" else "550 no")
                    "PASV" -> { data = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")); say("227 (127,0,0,1,${data.localPort shr 8},${data.localPort and 255})") }
                    "MLSD" -> {
                        say("150 x")
                        val list = disk.listAll(path).joinToString("") { "type=${if (it.isDirectory) "dir" else "file"};size=${it.size}; ${it.name}\r\n" }
                        data!!.accept().use { it.getOutputStream().write(list.toByteArray()) }
                        say("226 x")
                    }
                    "SIZE" -> say(disk.files[path]?.let { "213 ${it.size}" } ?: "550 no")
                    "RETR" -> disk.files[path].let { bytes -> if (bytes == null) say("550 no") else { say("150 x"); data!!.accept().use { it.getOutputStream().write(bytes) }; say("226 x") } }
                    "STOR" -> {
                        say("150 x")
                        val got = ByteArrayOutputStream()
                        data!!.accept().use { it.getInputStream().copyTo(got) }
                        if (hangs(path)) { input.readLine(); return }
                        done { disk.store(path, got.toByteArray()) }
                    }
                    "DELE" -> done { disk.delete(path) }
                    "MKD" -> done { disk.makeDir(path) }
                    "RMD" -> say(try { disk.removeDir(path); "250 done" } catch (e: FtpException) { if (e.notEmpty) "550 Directory not empty" else "550 no" })
                    "RNFR" -> { from = path; say("350 x") }
                    "RNTO" -> done { disk.rename(from, path) }
                    else -> say("200 x")
                }
            }
        } finally {
            room.release()
        }
    }
}
