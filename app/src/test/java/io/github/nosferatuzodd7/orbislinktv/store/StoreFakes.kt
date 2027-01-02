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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** A console's disk in memory. [log] is what was done to it, in order; [gone] makes every call fail as a dead console does. */
class FakeConsole : ConsoleFiles {
    val files: MutableMap<String, ByteArray> = ConcurrentHashMap()
    val folders: MutableSet<String> = ConcurrentHashMap.newKeySet<String>().apply { addAll(listOf("/", "/data", "/user", "/user/app")) }
    val opened = CopyOnWriteArrayList<String>()

    /** What a listing says of when a file was written. */
    val dates: MutableMap<String, String> = ConcurrentHashMap()
    val log = CopyOnWriteArrayList<String>()
    @Volatile var gone = false

    /** How many bytes of a file were read in parts. */
    val read: MutableMap<String, Long> = ConcurrentHashMap()

    /** The symlinks among [files]; what one holds is where it leads. */
    val links: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Lists what a link leads to in its place, and none that leads nowhere, as both PS5 servers do (stat). */
    var statsLinks = false

    /** Its RMD is of where a link leads, as on a server that resolves paths itself; its DELE is of the link. */
    var rmdFollowsLinks = false

    /** Whether this one ("size /path", "list /path", "rename /from /to") is lost on the way, done but not answered, or answered no. */
    var loses: (String) -> Boolean = { false }
    var mutes: (String) -> Boolean = { false }
    var refuses: (String) -> Boolean = { false }

    /** Whether this rename gets its yes without being done. */
    var lies: (String) -> Boolean = { false }
    var chmod = true

    /** What is not open to everyone; null when a listing does not say. */
    var closed: MutableSet<String>? = null
    var renames = true

    /** A disk that says yes and keeps only this many bytes of a file. */
    var keeps = Int.MAX_VALUE

    /** Switched off once an upload has taken this many bytes. */
    var diesAfter = Long.MAX_VALUE

    fun folder(path: String) = apply { generateSequence(path) { it.substringBeforeLast('/') }.takeWhile { it.isNotEmpty() }.forEach(folders::add) }
    fun file(path: String, bytes: ByteArray) = apply { folder(path.substringBeforeLast('/')); files[path] = bytes }
    fun file(path: String, text: String) = file(path, text.toByteArray())
    fun under(path: String) = files.keys.filter { it.startsWith("$path/") }.map { it.removePrefix("$path/") }.toSet()

    fun link(path: String, to: String = "") = file(path, to).apply { links += path }

    /** [path] as the console finds it: through the links on its way, and through itself if it is one and [last]. */
    private fun real(path: String, last: Boolean = false): String {
        val above = path.substringBeforeLast('/')
        val at = (if (above.isEmpty()) "" else real(above, last = true)) + path.removePrefix(above)
        return files[at]?.takeIf { last && at in links }?.decodeToString()?.takeIf { it.startsWith("/") } ?: at
    }

    private fun <T> live(call: String = "", block: () -> T): T =
        if (gone || loses(call)) throw FtpException("no answer") else if (refuses(call)) throw FtpException("no", final = true) else block().also { if (mutes(call)) throw FtpException("no answer") }

    // Filtered as FtpClient does.
    override fun list(dir: String, maxBytes: Int) = listAll(dir).filter { !it.isSymlink && PayloadPaths.safeName(it.name) }

    override fun listAll(dir: String): List<FtpEntry> = live("list $dir") {
        inside(real(dir, last = true)).mapNotNull { path ->
            val name = path.substringAfterLast('/')
            val shown = if (statsLinks) real(path, last = true) else path
            when {
                shown in folders -> FtpEntry(name, "$dir/$name", isDirectory = true, open = closed?.let { shown !in it })
                statsLinks && shown in links -> null
                else -> files[shown]?.let { FtpEntry(name, "$dir/$name", it.size.toLong(), isSymlink = shown in links, modified = dates[shown].orEmpty(), open = closed?.let { shown !in it }) }
            }
        }
    }

    private fun inside(dir: String): List<String> {
        if (dir !in folders) throw FtpException("no such folder", final = true, missing = true)
        return (folders + files.keys).filter { it.startsWith("$dir/") && '/' !in it.removePrefix("$dir/") }.sorted()
    }

    override fun fetch(path: String, maxBytes: Int): ByteArray = live("fetch $path") { files[path] ?: throw FtpException("no such file", final = true, missing = true) }
    override fun size(path: String): Long? = live("size $path") { files[path]?.size?.toLong() }
    override fun store(path: String, bytes: ByteArray) = upload(path) { it.write(bytes) }
    override fun copyRange(path: String, offset: Long, length: Long, sink: OutputStream) = live("read $path") {
        val bytes = files[path] ?: throw FtpException("no such file", final = true)
        read.merge(path, minOf(length, bytes.size - offset), Long::plus)
        for (at in offset until minOf(offset + length, bytes.size.toLong()) step 1000) sink.write(bytes, at.toInt(), minOf(1000, offset + length - at, bytes.size - at).toInt())
    }

    private fun minOf(a: Int, b: Long, c: Long) = kotlin.comparisons.minOf(a.toLong(), b, c)

    override fun upload(path: String, write: (OutputStream) -> Unit) = live("upload $path") {
        @Suppress("NAME_SHADOWING") val path = real(path, last = true)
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

    override fun delete(path: String): Unit = live("delete $path") {
        log += "delete $path"
        files.remove(real(path)) ?: throw FtpException("no such file", final = true)
        links -= real(path)
    }

    override fun makeDir(path: String): Unit = live("mkdir $path") {
        if (path.substringBeforeLast('/').ifEmpty { "/" } !in folders) throw FtpException("no parent", final = true)
        folders += path
    }

    override fun removeDir(path: String): Unit = live("rmdir $path") {
        val at = real(path, last = rmdFollowsLinks)
        if (inside(at).isNotEmpty()) throw FtpException("not empty", final = true, notEmpty = true)
        folders -= at
    }

    override fun rename(from: String, to: String): Unit = live("rename $from $to") {
        if (lies("rename $from $to")) return@live
        @Suppress("NAME_SHADOWING") val from = real(from)
        @Suppress("NAME_SHADOWING") val to = real(to)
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
        if (path !in folders && path !in files) throw FtpException("no such file", final = true)
        opened += path
        closed?.remove(path)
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

    /** Addresses with this in them fail in a way nobody foresaw. */
    @Volatile var breaks: String? = null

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
            check(breaks?.let { it in name } != true)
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

/** A param.sfo with these texts. */
internal fun sfo(vararg values: Pair<String, String>): ByteArray {
    val keys = values.joinToString("") { it.first + "\u0000" }.toByteArray()
    val keysAt = 0x14 + 16 * values.size
    val b = ByteBuffer.allocate(keysAt + keys.size + 16 * values.size).order(ByteOrder.LITTLE_ENDIAN)
    b.putInt(0x46535000).putInt(0x101).putInt(keysAt).putInt(keysAt + keys.size).putInt(values.size)
    var key = 0
    values.forEachIndexed { i, (name, value) ->
        b.putShort(key.toShort()).putShort(0x0204).putInt(value.length + 1).putInt(16).putInt(16 * i)
        key += name.length + 1
    }
    b.put(keys)
    values.forEachIndexed { i, (_, value) -> b.position(keysAt + keys.size + 16 * i); b.put(value.toByteArray()) }
    return b.array()
}
