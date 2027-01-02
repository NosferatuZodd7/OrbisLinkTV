// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import java.io.ByteArrayOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/** One entry a listing returned. [name] is a single path segment; [path] is the absolute path on the console. */
data class FtpEntry(
    val name: String,
    val path: String,
    val size: Long = 0,
    val isDirectory: Boolean = false,
    val isSymlink: Boolean = false,
    /** Its date as the server writes it: only good to tell whether it is still the same one. */
    val modified: String = "",
    /** Whether everyone may do anything with it, as after [ConsoleFiles.openToAll]; null when the server does not say. */
    val open: Boolean? = null,
)

/**
 * The server refused, or the transfer failed. [final]: the server answered no, for whatever reason; it does not say the
 * file is absent. [missing]: the folder (CWD said 550) or file (SIZE and RETR both said 550) does not exist. [notEmpty]:
 * RMD found something in the folder. The PS5's servers (ftpsrv, etaHEN's) say so of no link. [passing]: a no for now (4xx).
 * [silent]: no server said a word, nor refused, until the limit ran out: asked again, it is waited for as long again.
 */
class FtpException(
    message: String,
    val final: Boolean = false,
    val missing: Boolean = false,
    val notEmpty: Boolean = false,
    val passing: Boolean = false,
    val silent: Boolean = false,
) : IOException(message)

/** What the payload menu needs of a console's files; a real FTP client in the app, a fake in tests. */
interface PayloadTransport {
    /** Lists [dir]; entries whose name is unsafe (see [PayloadPaths.safeName]) or that are symlinks are dropped. A listing longer than [maxBytes] fails: for a folder that anyone may fill. */
    fun list(dir: String, maxBytes: Int = Int.MAX_VALUE): List<FtpEntry>

    /** Reads the whole small file at [path] into memory, failing if it is larger than [maxBytes]. */
    fun fetch(path: String, maxBytes: Int): ByteArray

    /** Writes a small file at [path] (boot markers, a boot list's new text); returns only once the server says it is whole. */
    fun store(path: String, bytes: ByteArray)

    fun delete(path: String)

    fun rename(from: String, to: String)

    /** Does [request], one of these calls, with [ask] called once its connection is open: from there on only who is there now can get it. [ask] may throw. */
    fun <T> asking(ask: () -> Unit, request: () -> T): T { ask(); return request() }
}

/** [files], each change made only when [isStill], asked with its connection open, says for sure that its console is the one there; readings go on without. */
internal class SureChanges(private val files: PayloadTransport, private val isStill: () -> Boolean) : PayloadTransport by files {
    fun <T> sure(change: () -> T): T = files.asking({ if (!isStill()) throw FtpException("the console did not say that it is still there") }, change)

    override fun store(path: String, bytes: ByteArray) = sure { files.store(path, bytes) }
    override fun delete(path: String) = sure { files.delete(path) }
    override fun rename(from: String, to: String) = sure { files.rename(from, to) }
}

/** What the Store needs on top: folders, and files streamed through without the TV keeping them. */
interface ConsoleFiles : PayloadTransport {
    /**
     * All of [dir], for moving or deleting it whole: names with dots inside and symlinks too, which are only ever moved
     * or deleted as themselves. A name no command can carry fails the listing: [dir] is then not known whole.
     * The PS5's servers list what a link leads to: one to a folder looks like a folder (only [removeDir] tells), and one
     * that leads nowhere is not listed.
     */
    fun listAll(dir: String): List<FtpEntry>

    /** The size the server gives for [path]; null when it gives none (no such file, or no SIZE). */
    fun size(path: String): Long?

    /** Copies up to [length] bytes of [path] from [offset] into [sink], as they arrive. */
    fun copyRange(path: String, offset: Long, length: Long, sink: OutputStream)

    /**
     * Stores at [path] what [write] writes; returns only once the server says the file is whole. What [write] throws
     * comes out as it is, unless it is an IOException: that is the console's connection, an [FtpException].
     */
    fun upload(path: String, write: (OutputStream) -> Unit)

    /** Makes the folder [path] (its parent must exist); one that is there already is fine. */
    fun makeDir(path: String)

    /** Removes the empty folder [path]; never a link, whatever it leads to ([FtpException.notEmpty]). */
    fun removeDir(path: String)

    /**
     * Deletes [path], listed as a folder, when it is a link or empty, as the PC does (its removeFolderOrLink). DELE first:
     * it takes a link and no folder with something in it, while a server's RMD may be of where a link leads. Only after
     * [FtpException.notEmpty] is it a folder to go into; any other failure is a doubt, and nothing in it is touched.
     */
    fun removeFolderOrLink(path: String) {
        try {
            return delete(path)
        } catch (e: FtpException) {
            if (!e.final || e.passing) throw e
        }
        removeDir(path)
    }

    /** `SITE CHMOD 777`: an app's files must be open to everyone for the console to run them. */
    fun openToAll(path: String)
}

/**
 * The first of [candidates] whose server answers, kept from then on: a PS5's FTP server is on 1337 under etaHEN and on
 * 2121 under nexHEN. Only a server that does not answer moves on to the next; a final answer (no such folder) comes
 * from a live server, which is then the one used.
 */
class FirstAnsweringTransport(private val candidates: List<PayloadTransport>) : PayloadTransport {
    @Volatile private var chosen: PayloadTransport? = null

    private fun <T> run(op: (PayloadTransport) -> T): T {
        chosen?.let { return op(it) }
        var last: FtpException? = null
        for (candidate in candidates) {
            try {
                return op(candidate).also { chosen = candidate }
            } catch (e: FtpException) {
                if (e.final) throw e.also { chosen = candidate }
                if (last == null || !e.silent) last = e
            }
        }
        throw last ?: FtpException("no FTP server")
    }

    /** Only for readings: a console that restarted under another enabler answers on another port. A write is never repeated. */
    private fun <T> read(op: (PayloadTransport) -> T): T {
        val kept = chosen ?: return run(op)
        return try {
            op(kept)
        } catch (e: FtpException) {
            if (e.final) throw e
            chosen = null
            run(op)
        }
    }

    override fun list(dir: String, maxBytes: Int) = read { it.list(dir, maxBytes) }

    override fun fetch(path: String, maxBytes: Int) = read { it.fetch(path, maxBytes) }

    override fun store(path: String, bytes: ByteArray) = run { it.store(path, bytes) }

    override fun delete(path: String) = run { it.delete(path) }

    override fun rename(from: String, to: String) = run { it.rename(from, to) }

    // Whichever of them does it.
    override fun <T> asking(ask: () -> Unit, request: () -> T): T = candidates.fold(request) { inner, one -> { one.asking(ask, inner) } }()
}

/**
 * A small FTP client for the HEN servers (GoldHEN 2121, etaHEN on the PS5): anonymous login, passive mode, and only
 * LIST/MLSD, SIZE, RETR (whole, or a range after REST) and STOR/DELE of small files inside the fixed payload folders
 * (the Trophy Vault reads through it too, never writing: `:trophies`' TrophyFtp). A subset ported from OrbisLink's `FtpClient` (which is libcurl-based) so the TV adds no dependency. One operation opens, runs and closes
 * its own control connection: HEN servers dislike parallel connections, and the menu never needs two at once.
 */
class FtpClient(internal val config: Config) : ConsoleFiles {
    /** The server's 220 greeting from the last connection that got one (it may name the HEN and its version). */
    @Volatile var greeting: String? = null
        private set

    /** Each thread's own: another may be reading meanwhile (the Store's file server). */
    private val asks = ThreadLocal<() -> Unit>()

    override fun <T> asking(ask: () -> Unit, request: () -> T): T {
        asks.set(ask)
        return try { request() } finally { asks.remove() }
    }

    data class Config(
        val host: String,
        val port: Int = 2121,
        val user: String = "anonymous",
        val password: String = "anonymous@orbislinktv",
        val connectTimeoutMs: Int = 10_000,
        /** The same until it has answered once, for one of several ports being tried. */
        val firstConnectMs: Int = connectTimeoutMs,
        val readTimeoutMs: Int = 15_000,
        /** A console that takes nothing of an upload for this long is gone (sockets have no write timeout of their own). */
        val writeTimeoutMs: Int = 30_000,
        /** How long a server that has no room for one more connection now is asked again, at each operation: for a job, not for a page that reads. */
        val busyMs: Int = 0,
    )

    internal val connectMs get() = if (greeting == null) config.firstConnectMs else config.connectTimeoutMs

    private val server = "${config.host}:${config.port}"

    // §FTP safety: a server-returned name must be a safe single segment, and symlinks are never followed.
    override fun list(dir: String, maxBytes: Int): List<FtpEntry> = entries(dir, maxBytes).filter { !it.isSymlink && PayloadPaths.safeName(it.name) }

    override fun listAll(dir: String): List<FtpEntry> = entries(dir).onEach {
        if (!PayloadPaths.oneSegment(it.name.replace(HALF_BACKSLASH, "_"))) throw FtpException("a name that is not one path segment", final = true)
    }

    private fun entries(dir: String, maxBytes: Int = Int.MAX_VALUE): List<FtpEntry> = session { s ->
        val base = PayloadPaths.normalize(dir)
        // The PS4 servers list their current folder when asked for one that does not exist, so ask first.
        // Never which one: a path may name an account.
        if (s.command("CWD $base", expect = null).startsWith("550")) throw FtpException("no such folder", final = true, missing = true)
        val machine = s.featureMlsd()
        val raw = s.transferIn(if (machine) "MLSD $base" else "LIST $base", maxBytes)
        if (machine) parseMachineListing(raw, base) else parseListing(raw, base)
    }

    override fun fetch(path: String, maxBytes: Int): ByteArray =
        ByteArrayOutputStream().also { download(path, it, maxBytes.toLong()) }.toByteArray()

    /** Copies the file at [path] into [sink], failing if it is larger than [maxBytes]. */
    fun download(path: String, sink: OutputStream, maxBytes: Long): Unit = session { s ->
        val sizeReply = s.command("SIZE $path", expect = null)
        s.sizeIn(sizeReply)?.let { if (it > maxBytes) throw FtpException("file too large: $it bytes", final = true) }
        // The servers answer 550 to a RETR for any failure to open, so it means "no such file" only if SIZE said so too.
        s.retr(path, sink, maxBytes, offset = 0, whole = true, absent = sizeReply.startsWith("550"))
    }

    /** Up to [length] bytes of [path] from [offset] (fewer at its end): REST, then a RETR stopped once read. */
    fun fetchRange(path: String, offset: Long, length: Int): ByteArray = session { s ->
        ByteArrayOutputStream().also { s.retr(path, it, length.toLong(), offset, whole = false) }.toByteArray()
    }

    override fun size(path: String): Long? = session { s -> s.size(path) }

    override fun store(path: String, bytes: ByteArray) = upload(path) { it.write(bytes) }

    override fun delete(path: String) = session { s -> s.done("DELE $path") }

    override fun copyRange(path: String, offset: Long, length: Long, sink: OutputStream): Unit =
        session { s -> s.retr(path, sink, length, offset, whole = false) }

    override fun upload(path: String, write: (OutputStream) -> Unit): Unit = session { s -> s.upload(path, write) }

    override fun makeDir(path: String): Unit = session { s ->
        // Some servers (the PS5's ftpsrv) refuse MKD for a folder that is there already; going into it tells.
        val reply = s.command("MKD $path", expect = null)
        if (!reply.startsWith("2")) s.command("CWD $path", expect = 250)
    }

    override fun rename(from: String, to: String): Unit = session { s ->
        s.command("RNFR $from", expect = 350)
        s.done("RNTO $to")
    }

    override fun removeDir(path: String): Unit = session { s ->
        try {
            s.done("RMD $path")
        } catch (e: FtpException) {
            throw FtpException(e.message.orEmpty(), e.final, notEmpty = e.final && saysNotEmpty(e.message.orEmpty(), path))
        }
    }

    override fun openToAll(path: String): Unit = session { s ->
        val reply = s.command("SITE CHMOD 777 $path", expect = null)
        if (!reply.startsWith("2")) throw FtpException("server said: ${reply.trim()}", final = true)
    }

    /** One that is turned away is asked for again ([Config.busyMs]): only before the greeting, when nothing was sent yet. */
    private fun <T> session(block: (Session) -> T): T {
        val began = System.nanoTime()
        while (true) {
            val control = Socket()
            var greeted = false
            try {
                control.connect(InetSocketAddress(config.host, config.port), connectMs)
                control.soTimeout = config.readTimeoutMs
                val s = Session(control, config)
                if (s.greeting.startsWith("421")) throw FtpException("server said: ${s.greeting.trim()}")
                greeted = true
                lastThere[server] = System.nanoTime()
                greeting = s.greeting
                s.login()
                asks.get()?.invoke()
                return block(s)
            } catch (e: IOException) {
                val since = when {
                    greeted || e is SocketTimeoutException -> null
                    control.isConnected -> began
                    else -> lastThere[server].takeIf { e is ConnectException } // off, unless it was there a moment ago
                }
                // A console or folder that does not answer (refused, timed out, reset): a failure the menu can report,
                // not a thrown exception the caller must know the socket layer for. Not final: trying again may work.
                if (since == null || System.nanoTime() - since >= config.busyMs * 1_000_000L) throw e as? FtpException ?: FtpException(e.message ?: e.javaClass.simpleName, final = false, silent = !greeted && e is SocketTimeoutException)
            } finally {
                runCatching { control.close() }
                if (greeted) lastThere[server] = System.nanoTime()
            }
            Thread.sleep(AGAIN_MS)
        }
    }

    /** One logged-in control connection. Each data transfer opens its own PASV socket. */
    private class Session(private val control: Socket, private val config: Config) {
        private val reader = control.getInputStream().buffered()
        private val writer = control.getOutputStream()
        private var mlsd: Boolean? = null
        val greeting: String = readReply()

        fun login() {
            command("USER ${config.user}", expect = null) // 331 (need password) or 230 (no password needed)
            command("PASS ${config.password}", expect = null)
            command("TYPE I", expect = 200)
        }

        fun featureMlsd(): Boolean {
            mlsd?.let { return it }
            val reply = runCatching { command("FEAT", expect = null) }.getOrNull() ?: ""
            // The HEN servers that have it name MLSD in the FEAT list; most only have LIST.
            return (reply.lineSequence().any { it.trim().equals("MLSD", ignoreCase = true) }).also { mlsd = it }
        }

        // Only an answer without a size is null; a console gone while asked throws, as everywhere else.
        fun size(path: String): Long? = sizeIn(command("SIZE $path", expect = null))

        fun sizeIn(reply: String): Long? =
            if (reply.startsWith("213")) reply.substringAfterLast(' ').trim().toLongOrNull() else null

        /** Runs a data command whose data connection carries text (LIST/MLSD), returning what the server sent. */
        fun transferIn(dataCommand: String, maxBytes: Int): String {
            val data = openPassive()
            val text = try {
                command(dataCommand, expect = 150) // 150/125: about to open the data connection
                val input = data.getInputStream()
                val bytes = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    bytes.write(buf, 0, n)
                    if (bytes.size() > maxBytes) throw FtpException("the listing is too long: over $maxBytes bytes", final = true)
                }
                decoded(bytes.toByteArray())
            } finally {
                runCatching { data.close() }
            }
            // Whole only if the server says so (226), as a file: what a cut listing lacks would pass for absent.
            val end = readReply()
            if (!end.startsWith("2")) throw FtpException("the listing did not finish: ${end.trim()}")
            return text
        }

        /**
         * RETR of [path] into [sink], from [offset] (REST first) and at most [limit] bytes. [whole]: a longer file is an
         * error; otherwise the read just stops there and the data connection is closed early. [absent]: SIZE already
         * said 550, so a 550 here is a missing file.
         */
        fun retr(path: String, sink: OutputStream, limit: Long, offset: Long, whole: Boolean, absent: Boolean = false) {
            val data = openPassive()
            var replyDue = false
            try {
                if (offset > 0) command("REST $offset", expect = 350)
                command("RETR $path", expect = 150, absent = absent)
                replyDue = true
                val input = data.getInputStream()
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (total < limit) {
                    val n = input.read(buf, 0, minOf(buf.size.toLong(), limit - total).toInt())
                    if (n < 0) break
                    sink.write(buf, 0, n)
                    total += n
                }
                if (whole && total >= limit && input.read() >= 0) throw FtpException("file too large (over $limit bytes)", final = true)
                runCatching { data.close() }
                replyDue = false
                // A whole file is whole only if the server says so (226): a 426 means it stopped partway.
                val end = readReply()
                if (whole && !end.startsWith("2")) throw FtpException("the transfer did not finish: ${end.trim()}")
            } finally {
                runCatching { data.close() }
                // Only a started transfer has a reply to come (226, or 426/550 when stopped early); a refused RETR
                // (550, no such file) has none, and waiting for one would turn it into a timeout.
                if (replyDue) readReply()
            }
        }

        fun upload(path: String, write: (OutputStream) -> Unit) {
            val data = openPassive()
            val out = GuardedOutput(data, config.writeTimeoutMs)
            try {
                val reply = command("STOR $path", expect = null)
                if (!reply.startsWith("1")) throw FtpException("server said: ${reply.trim()}", final = true)
                write(out)
                out.flush()
            } finally {
                out.stopGuard()
                runCatching { data.close() }
            }
            // The file is whole only if the server says so: a full disk or an aborted transfer shows up here.
            val end = readReply()
            if (!end.startsWith("2")) throw FtpException("the transfer did not finish: ${end.trim()}", final = !end.startsWith("426"))
        }

        private fun openPassive(): Socket {
            val reply = command("PASV", expect = 227)
            val nums = PASV.find(reply)?.groupValues?.drop(1)?.map { it.toIntOrNull() ?: -1 }?.takeIf { n -> n.all { it in 0..255 } }
                ?: throw FtpException("the console did not open a data connection")
            val port = (nums[4] shl 8) or nums[5]
            if (port == 0) throw FtpException("the console did not open a data connection")
            val data = Socket()
            // To the console itself: the address in the answer may be any other machine's.
            data.connect(InetSocketAddress(control.inetAddress, port), config.connectTimeoutMs)
            data.soTimeout = config.readTimeoutMs
            return data
        }

        /** Sends a command and reads its reply. When [expect] is set, a different code throws (final for 4xx/5xx; missing for 550 if [absent]). */
        fun command(line: String, expect: Int?, absent: Boolean = false): String {
            writer.write(encoded(line + "\r\n"))
            writer.flush()
            val reply = readReply()
            if (expect != null) {
                val code = reply.take(3).toIntOrNull()
                if (code != expect) {
                    throw FtpException("server said: ${reply.trim()}", final = code != null && code >= 400, missing = absent && code == 550)
                }
            }
            return reply
        }

        /** Sends a command that is done once answered. Any 2xx is a yes: older ftpsrv code says 226 to DELE, RNTO and RMD. */
        fun done(line: String) {
            val reply = command(line, expect = null)
            val passing = reply.startsWith("4")
            if (!reply.startsWith("2")) throw FtpException("server said: ${reply.trimEnd('\n')}", final = passing || reply.startsWith("5"), passing = passing)
        }

        /** Reads one reply, joining a multi-line reply ("211-..." … "211 end"); one cut before its end is none. */
        private fun readReply(): String {
            val first = readLine()
            if (first.length >= 4 && first[3] == '-') {
                val code = first.take(3)
                val sb = StringBuilder(first).append('\n')
                while (true) {
                    val line = readLine()
                    sb.append(line).append('\n')
                    if (line.length >= 4 && line.startsWith(code) && line[3] == ' ') break
                }
                return sb.toString()
            }
            return first
        }

        /** One whole line. Only "\n" or "\r\n" ends it, as on the PC: a "\r" inside is part of what the server says. */
        private fun readLine(): String {
            val line = ByteArrayOutputStream()
            while (true) {
                val c = reader.read()
                if (c < 0) throw FtpException("the console closed the connection")
                if (c == '\n'.code) return decoded(line.toByteArray()).removeSuffix("\r")
                line.write(c)
            }
        }
    }

    /** Closes [socket] when one write has been stuck for [timeoutMs]: a console switched off mid-upload answers nothing. */
    internal class GuardedOutput(private val socket: Socket, timeoutMs: Int) : FilterOutputStream(socket.getOutputStream()) {
        @Volatile private var since = 0L
        private val guard = thread(isDaemon = true, name = "upload-guard") {
            try {
                while (true) {
                    Thread.sleep(minOf(1_000, timeoutMs / 2).toLong())
                    val started = since
                    if (started != 0L && System.nanoTime() - started > timeoutMs * 1_000_000L) socket.close()
                }
            } catch (_: InterruptedException) {
            }
        }

        // In pieces, so the guard times the console's pace and not the size of what one call hands over.
        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            var at = offset
            while (at < offset + length) {
                val n = minOf(64 * 1024, offset + length - at)
                since = System.nanoTime()
                out.write(bytes, at, n)
                since = 0
                at += n
            }
        }

        fun stopGuard() = guard.interrupt()
    }

    companion object {
        private const val AGAIN_MS = 250L

        /** When each server last had a connection of this app's. */
        private val lastThere = ConcurrentHashMap<String, Long>()

        private val PASV = Regex("""\((\d+),(\d+),(\d+),(\d+),(\d+),(\d+)\)""")

        // The forms servers are known to use, the whole answer to the letter; \u0001 is the very path asked for.
        private val NOT_EMPTY = Regex(
            "(?:(?:enotempty|error|\\[errno [0-9]+\\]|rmd|rmdir|remove|directory delete failed|(?:can't|cannot|could not) (?:remove|delete)(?: (?:the )?(?:directory|dir))?|(?:the )?directory):? ){0,4}" +
                "(?:(?:\u0001/?(?::|,| -)|[\"'`(<\\[]\u0001/?[\"')>\\]](?::|,| -)?) (?:remove \u0001: )?directory not empty|(?:(?:\u0001/?|[\"'`(<\\[]\u0001/?[\"')>\\]]) is |is )?not empty)" +
                "\\.?(?: \\((?:os error |errno )?[0-9]+\\))?(?: *|(?::|,)? (?:rmd |rmdir )?(?:\u0001/?|[\"'`(<\\[]\u0001/?[\"')>\\]]))",
        )

        // A character of UTF-8, or one byte that is of none.
        private val NOT_ASCII = Regex("[\u00C2-\u00DF][\u0080-\u00BF]|[\u00E0-\u00EF][\u0080-\u00BF]{2}|[\u00F0-\u00F4][\u0080-\u00BF]{3}|[\u0080-\u00FF]")

        // In Shift_JIS a character's second byte may be a backslash's; its first is one that [decoded] keeps.
        private val HALF_BACKSLASH = Regex("[\\uDC80-\\uDCFF]\\\\")

        /** What a server says. A name on its disk may not be UTF-8: a byte that is not stays as U+DC00 and its value, which no text has, for [encoded] to send back. */
        private fun decoded(bytes: ByteArray): String = NOT_ASCII.replace(bytes.toString(StandardCharsets.ISO_8859_1)) {
            val those = it.value.toByteArray(StandardCharsets.ISO_8859_1)
            val text = those.toString(StandardCharsets.UTF_8)
            if (text.toByteArray().contentEquals(those)) text else String(CharArray(those.size) { at -> (0xDC00 + it.value[at].code).toChar() })
        }

        internal fun encoded(text: String): ByteArray = ByteArrayOutputStream().also { out ->
            text.codePoints().forEach { if (it in 0xDC80..0xDCFF) out.write(it and 0xFF) else out.write(String(Character.toChars(it)).toByteArray()) }
        }.toByteArray()

        /**
         * Whether [answer], RMD's refusal, says that the folder [path] has something in it, as the PC reads it
         * (readRefusal in its ftp_client.cpp). A name may have these words too: one in [path], or in the real path of a
         * folder reached through a link, which some servers say instead. In doubt it is a no, and nobody goes in.
         */
        internal fun saysNotEmpty(answer: String, path: String): Boolean {
            val reply = answer.removePrefix("server said: ")
            // As on the PC, only a 5xx is final.
            if (!reply.startsWith("5") || '\u0001' in reply || listOf("not empty", "not a directory").any { path.contains(it, ignoreCase = true) }) return false
            val said = reply.replace(Regex("^[0-9]{3}[ -]"), "").replace(path.trimEnd('/'), "\u0001").lowercase(Locale.ROOT)
            return said.length < 200 && NOT_EMPTY.matches(said)
        }

        /** Lenient parser of a Unix/MS-DOS LIST reply; ported from OrbisLink's `FtpClient::parseListing`. */
        fun parseListing(listing: String, baseDir: String): List<FtpEntry> {
            val base = PayloadPaths.normalize(baseDir)
            val entries = mutableListOf<FtpEntry>()
            for (rawLine in listing.split('\n')) {
                val line = rawLine.removeSuffix("\r")
                if (line.isBlank()) continue
                val e = parseUnixLine(line) ?: parseDosLine(line) ?: FtpEntry(name = line, path = "")
                if (e.name.isEmpty() || e.name == "." || e.name == "..") continue
                entries.add(e.copy(path = PayloadPaths.normalize("$base/${e.name}")))
            }
            return sortEntries(entries)
        }

        /** Parser of an MLSD reply ("type=dir;size=0;modify=…; name"); ported from `FtpClient::parseMachineListing`. */
        fun parseMachineListing(listing: String, baseDir: String): List<FtpEntry> {
            val base = PayloadPaths.normalize(baseDir)
            val entries = mutableListOf<FtpEntry>()
            for (rawLine in listing.split('\n')) {
                val line = rawLine.removeSuffix("\r")
                val space = line.indexOf(' ')
                if (space <= 0 || space + 1 >= line.length) continue
                val name = line.substring(space + 1)
                if (name == "." || name == "..") continue
                var type = ""
                var typed = false
                var size = 0L
                var modified = ""
                var open: Boolean? = null
                for (fact in line.substring(0, space).split(';')) {
                    val eq = fact.indexOf('='); if (eq == -1) continue
                    val key = fact.substring(0, eq).lowercase()
                    val value = fact.substring(eq + 1)
                    when (key) {
                        "type" -> { type = value.lowercase(); typed = true }
                        "size", "sizd" -> size = value.toLongOrNull() ?: 0
                        "modify" -> modified = value
                        "unix.mode" -> open = value.toIntOrNull(8)?.let { it and 0x1FF == 0x1FF }
                    }
                }
                if (!typed || type == "cdir" || type == "pdir") continue
                val isDir = type == "dir"
                entries.add(
                    FtpEntry(
                        name = name,
                        path = PayloadPaths.normalize("$base/$name"),
                        size = if (isDir) 0 else size,
                        isDirectory = isDir,
                        isSymlink = type.contains("slink") || type.contains("symlink"),
                        modified = modified,
                        open = open,
                    ),
                )
            }
            return sortEntries(entries)
        }

        private val BEFORE_NAME = Regex("^(?:\\S+\\s+){7}\\S+\\s")
        private val MODE = Regex("^.(?:[r-][w-][xsS-]){2}[r-][w-][xtT-]")

        // Field order of a Unix LIST: drwxr-xr-x  2 user group  4096 Jan 01 00:00 name with spaces
        private fun parseUnixLine(line: String): FtpEntry? {
            if (line.length < 10) return null
            val first = line[0]
            if (first !in "d-lbcps") return null
            val fields = line.trimStart().split(Regex("\\s+"), limit = 9)
            if (fields.size < 9) return null
            // One space before it: any other is the name's, and "one " is not "one".
            var name = BEFORE_NAME.replaceFirst(line, "")
            if (name.isEmpty()) return null
            val symlink = first == 'l'
            if (symlink) {
                val arrow = name.indexOf(" -> ")
                if (arrow != -1) name = name.substring(0, arrow)
            }
            return FtpEntry(name = name, path = "", size = fields[4].toLongOrNull() ?: 0, isDirectory = first == 'd', isSymlink = symlink, modified = fields.subList(5, 8).joinToString(" "), open = MODE.find(fields[0])?.value?.drop(1)?.none { it in "-ST" })
        }

        // MS-DOS format, in case some server uses it: 01-01-70  00:00AM       <DIR>          name
        private fun parseDosLine(line: String): FtpEntry? {
            val fields = line.trimStart().split(Regex("\\s+"), limit = 4)
            if (fields.size < 4) return null
            val date = fields[0]
            if (date.length < 6 || !date.contains('-')) return null
            val name = fields[3]
            if (name.isEmpty()) return null
            val modified = "$date ${fields[1]}"
            return if (fields[2] == "<DIR>") FtpEntry(name = name, path = "", isDirectory = true, modified = modified)
            else fields[2].toLongOrNull()?.let { FtpEntry(name = name, path = "", size = it, modified = modified) }
        }

        private fun sortEntries(entries: List<FtpEntry>): List<FtpEntry> =
            entries.sortedWith(compareByDescending<FtpEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
    }
}
