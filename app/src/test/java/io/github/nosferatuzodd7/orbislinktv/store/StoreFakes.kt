package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.ConsoleFiles
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadPaths
import io.github.nosferatuzodd7.orbislinktv.updater.Downloader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** A console's disk in memory. [log] is what was done to it, in order; [gone] makes every call fail as a dead console does. */
class FakeConsole : ConsoleFiles {
    val files: MutableMap<String, ByteArray> = ConcurrentHashMap()
    val folders: MutableSet<String> = ConcurrentHashMap.newKeySet<String>().apply { addAll(listOf("/", "/data", "/user", "/user/app")) }
    val opened = CopyOnWriteArrayList<String>()
    val log = CopyOnWriteArrayList<String>()
    @Volatile var gone = false

    /** The symlinks among [files]. */
    val links: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Whether this one ("size /path", "list /path", "rename /from /to") is lost on the way, done but not answered, or answered no. */
    var loses: (String) -> Boolean = { false }
    var mutes: (String) -> Boolean = { false }
    var refuses: (String) -> Boolean = { false }
    var chmod = true
    var renames = true

    /** A disk that says yes and keeps only this many bytes of a file. */
    var keeps = Int.MAX_VALUE

    /** Switched off once an upload has taken this many bytes. */
    var diesAfter = Long.MAX_VALUE

    fun folder(path: String) = apply { generateSequence(path) { it.substringBeforeLast('/') }.takeWhile { it.isNotEmpty() }.forEach(folders::add) }
    fun file(path: String, bytes: ByteArray) = apply { folder(path.substringBeforeLast('/')); files[path] = bytes }
    fun file(path: String, text: String) = file(path, text.toByteArray())
    fun under(path: String) = files.keys.filter { it.startsWith("$path/") }.map { it.removePrefix("$path/") }.toSet()

    fun link(path: String) = file(path, "").apply { links += path }

    private fun <T> live(call: String = "", block: () -> T): T =
        if (gone || loses(call)) throw FtpException("no answer") else if (refuses(call)) throw FtpException("no", final = true) else block().also { if (mutes(call)) throw FtpException("no answer") }

    // Filtered as FtpClient does.
    override fun list(dir: String) = listAll(dir).filter { !it.isSymlink && PayloadPaths.safeName(it.name) }

    override fun listAll(dir: String): List<FtpEntry> = live("list $dir") {
        if (dir !in folders) throw FtpException("no such folder", final = true, missing = true)
        fun inside(path: String) = path.startsWith("$dir/") && '/' !in path.removePrefix("$dir/")
        folders.filter(::inside).map { FtpEntry(it.substringAfterLast('/'), it, isDirectory = true) } +
            files.filterKeys(::inside).map { (path, bytes) -> FtpEntry(path.substringAfterLast('/'), path, bytes.size.toLong(), isSymlink = path in links) }
    }

    override fun fetch(path: String, maxBytes: Int): ByteArray = live { files[path] ?: throw FtpException("no such file", final = true) }
    override fun size(path: String): Long? = live("size $path") { files[path]?.size?.toLong() }
    override fun store(path: String, bytes: ByteArray) = upload(path) { it.write(bytes) }
    override fun copyRange(path: String, offset: Long, length: Long, sink: OutputStream) = live {
        val bytes = files[path] ?: throw FtpException("no such file", final = true)
        for (at in offset until minOf(offset + length, bytes.size.toLong()) step 1000) sink.write(bytes, at.toInt(), minOf(1000, offset + length - at, bytes.size - at).toInt())
    }

    private fun minOf(a: Int, b: Long, c: Long) = kotlin.comparisons.minOf(a.toLong(), b, c)

    override fun upload(path: String, write: (OutputStream) -> Unit) = live {
        if (path.substringBeforeLast('/') !in folders) throw FtpException("no such folder", final = true)
        log += "upload $path"
        val got = ByteArrayOutputStream()
        try {
            write(object : OutputStream() {
                override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
                override fun write(bytes: ByteArray, offset: Int, length: Int) {
                    got.write(bytes, offset, length)
                    if (got.size() > diesAfter) {
                        gone = true
                        throw FtpException("connection reset")
                    }
                }
            })
        } finally {
            files[path] = got.toByteArray().let { it.copyOf(minOf(it.size, keeps)) } // what arrived stays, as on a real server
        }
    }

    override fun delete(path: String): Unit = live {
        log += "delete $path"
        files.remove(path) ?: throw FtpException("no such file", final = true)
        links -= path
    }

    override fun makeDir(path: String): Unit = live {
        if (path.substringBeforeLast('/').ifEmpty { "/" } !in folders) throw FtpException("no parent", final = true)
        folders += path
    }

    override fun removeDir(path: String): Unit = live("rmdir $path") {
        if (listAll(path).isNotEmpty()) throw FtpException("not empty", final = true)
        folders -= path
    }

    override fun rename(from: String, to: String): Unit = live("rename $from $to") {
        if (!renames || (from !in folders && from !in files) || to in folders || to.substringBeforeLast('/') !in folders) throw FtpException("cannot rename", final = true)
        log += "rename $from $to"
        files.remove(from)?.let { files[to] = it }
        if (links.remove(from)) links += to
        if (folders.remove(from)) {
            folders += to
            folders.filter { it.startsWith("$from/") }.forEach { folders -= it; folders += to + it.removePrefix(from) }
            files.keys.filter { it.startsWith("$from/") }.forEach { files[to + it.removePrefix(from)] = files.remove(it)!!; if (links.remove(it)) links += to + it.removePrefix(from) }
        }
    }

    override fun openToAll(path: String): Unit = live {
        if (!chmod) throw FtpException("not supported", final = true)
        opened += path
    }
}

/** HTTPS answers by URL, with ranges as GitHub and PKG-Zone give them. [cuts]: the connection breaks after so many bytes, once each. */
class FakeStoreWeb {
    val bodies: MutableMap<String, ByteArray> = ConcurrentHashMap()
    val statuses = HashMap<String, Int>()
    val asked = CopyOnWriteArrayList<String>()
    val ranges = CopyOnWriteArrayList<String>()
    val cuts = ArrayDeque<Int>()
    var down = false

    /** Whether a whole file comes with its size. */
    var sized = true

    fun body(url: String, bytes: ByteArray) = apply { bodies[url] = bytes }
    fun body(url: String, text: String) = body(url, text.toByteArray())
    val downloader = Downloader(allowedHosts = null, userAgent = "test", open = ::Answer)

    inner class Answer(url: URL) : HttpURLConnection(url) {
        private val name = url.toString()
        private val bytes = bodies[name]
        private var told = false
        private val range: LongRange? get() = getRequestProperty("Range")?.removePrefix("bytes=")?.split('-')
            ?.let { (from, to) -> from.toLong()..minOf(to.toLongOrNull() ?: Long.MAX_VALUE, bytes!!.size - 1L) }

        override fun connect() {}
        override fun disconnect() {}
        override fun usingProxy() = false
        override fun getResponseCode(): Int {
            if (down) throw IOException("no route")
            if (!told) {
                told = true
                asked += name
                getRequestProperty("Range")?.let { ranges += it.removePrefix("bytes=") }
            }
            return statuses[name] ?: if (bytes == null) 404 else if (range != null) 206 else 200
        }

        override fun getHeaderField(header: String?): String? = when (header) {
            "Content-Length" -> if (sized) "${bytes!!.size}" else null
            "Content-Range" -> range?.let { "bytes ${it.first}-${it.last}/${bytes!!.size}" }
            else -> null
        }

        override fun getInputStream(): InputStream {
            val part = range?.let { bytes!!.copyOfRange(it.first.toInt(), it.last.toInt() + 1) } ?: bytes!!
            val cut = if (part.size > 5_000) cuts.removeFirstOrNull() else null // the big download, not a list or a range before it
            return ByteArrayInputStream(if (cut == null) part else part.copyOf(minOf(cut, part.size)))
        }
    }
}

fun failureOf(block: () -> Unit): StoreFailure = try {
    block()
    throw AssertionError("it did not fail")
} catch (e: StoreException) {
    e.failure
}

fun hexBytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
