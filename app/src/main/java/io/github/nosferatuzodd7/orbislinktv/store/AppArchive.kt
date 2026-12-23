// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

internal class ArchiveEntry(val name: String, val method: Int, val crc: Long, val packed: Long, val size: Long, val offset: Long) {
    val isFolder get() = name.endsWith('/')
}

/**
 * The app folder inside a store's ZIP, installed as the ZIP streams past: the TV keeps none of it. The list of files is
 * read first from the archive's end (ranges), then the whole archive goes by once, hashed, each file of the app handed
 * on as it is unpacked. What was handed on counts only if [unpack] returns the hash the signed catalogue gives.
 * The rules are OrbisLink's (`store/zip_reader.cpp`, `findAppIn` in `store/store_installer.cpp`).
 */
internal class AppArchive private constructor(private val directory: ByteArray, private val directoryAt: Long, private val prefix: String, entries: List<ArchiveEntry>) {
    /** The app's files by their path inside its folder, in the order the archive holds them. */
    val files: List<Pair<String, ArchiveEntry>>

    /** Every folder they need, parents first. */
    val folders: List<String>

    init {
        val app = entries.filter { it.name.startsWith(prefix) && it.name.length > prefix.length }.map { it.name.removePrefix(prefix) to it }
        files = app.filter { !it.second.isFolder }.sortedBy { it.second.offset }
        folders = app.flatMap { (name, _) -> name.indices.filter { name[it] == '/' }.map { name.substring(0, it) } }.toSortedSet().toList()
        if (files.map { it.first }.toSet().size != files.size) damaged()
    }

    /**
     * Reads the whole archive from [input], giving [store] each file's path and what writes it, and returns the
     * archive's SHA-256. [passed] is called with the bytes read so far; it may throw to stop.
     */
    fun unpack(input: InputStream, passed: (Long) -> Unit, store: (path: String, write: (OutputStream) -> Unit) -> Unit): String {
        val stream = Hashed(input, passed)
        for ((path, entry) in files) {
            stream.skipTo(entry.offset)
            val local = ByteBuffer.wrap(stream.exactly(30)).order(ByteOrder.LITTLE_ENDIAN)
            if (local.getInt(0) != 0x04034b50) damaged()
            stream.skipTo(stream.at + local.unsigned(26) + local.unsigned(28))
            val end = stream.at + entry.packed
            store(path) { out -> copy(stream, entry, out) }
            if (stream.at > end) damaged()
            stream.skipTo(end)
        }
        // The list the files were chosen by is this same archive's.
        stream.skipTo(directoryAt)
        if (!stream.exactly(directory.size).contentEquals(directory)) damaged()
        val buffer = ByteArray(BLOCK)
        while (stream.read(buffer, 0, buffer.size) >= 0) Unit
        return hex(stream.digest.digest())
    }

    private fun copy(stream: Hashed, entry: ArchiveEntry, out: OutputStream) {
        val packed = Part(stream, entry.packed, extra = entry.method != 0)
        val inflater = Inflater(true)
        try {
            val source = if (entry.method == 0) packed else InflaterInputStream(packed, inflater, BLOCK)
            val crc = CRC32()
            val buffer = ByteArray(BLOCK)
            var size = 0L
            while (size <= entry.size) {
                // Here an IOException is the archive's; outside, it is the console's.
                val n = try {
                    source.read(buffer)
                } catch (_: IOException) {
                    damaged()
                }
                if (n < 0) break
                crc.update(buffer, 0, n)
                size += n
                out.write(buffer, 0, n)
            }
            if (size != entry.size || crc.value != entry.crc) damaged()
        } finally {
            inflater.end()
        }
    }

    private class Hashed(private val input: InputStream, private val passed: (Long) -> Unit) : InputStream() {
        val digest: MessageDigest = MessageDigest.getInstance("SHA-256")
        var at = 0L

        override fun read(): Int = throw UnsupportedOperationException("read in blocks")

        override fun read(into: ByteArray, offset: Int, length: Int): Int {
            val n = input.read(into, offset, length)
            if (n > 0) {
                digest.update(into, offset, n)
                at += n
                passed(at)
            }
            return n
        }

        fun exactly(size: Int) = ByteArray(size).also { into ->
            var got = 0
            while (got < size) got += read(into, got, size - got).also { if (it < 0) damaged() }
        }

        fun skipTo(offset: Long) {
            if (offset < at) damaged() // files on top of each other
            val buffer = ByteArray(BLOCK)
            while (at < offset) if (read(buffer, 0, minOf(buffer.size.toLong(), offset - at).toInt()) < 0) damaged()
        }
    }

    /** The next [left] bytes of the stream; with [extra] one zero more: an Inflater without a header may ask for a byte past the end. */
    private class Part(private val stream: InputStream, private var left: Long, private var extra: Boolean) : InputStream() {
        override fun read(): Int = throw UnsupportedOperationException("read in blocks")

        override fun read(into: ByteArray, offset: Int, length: Int): Int {
            if (left > 0) {
                val n = stream.read(into, offset, minOf(length.toLong(), left).toInt())
                if (n > 0) left -= n
                return n
            }
            if (!extra) return -1
            extra = false
            into[offset] = 0
            return 1
        }
    }

    companion object {
        private const val BLOCK = 64 * 1024
        private const val TAIL = 22 + 65_535

        // shortcut: an archive whose list of files is over 4 MiB (some 40 000 files) is refused; raise it if an app needs more.
        private const val MAX_DIRECTORY = 4L shl 20

        private fun damaged(): Nothing = throw StoreException(StoreFailure.ArchiveDamaged)

        private fun ByteBuffer.unsigned(at: Int) = getShort(at).toInt() and 0xFFFF

        private fun ByteBuffer.unsigned32(at: Int) = getInt(at).toLong() and 0xFFFFFFFF

        /** Reads the list of an archive of [size] bytes through [read] (offset, length) and finds the app [titleId] in it. */
        fun open(size: Long, titleId: String, read: (Long, Int) -> ByteArray): AppArchive {
            fun block(offset: Long, length: Int): ByteBuffer {
                if (offset < 0 || offset + length > size) damaged()
                return ByteBuffer.wrap(read(offset, length).also { if (it.size != length) damaged() }).order(ByteOrder.LITTLE_ENDIAN)
            }
            if (size < 22) damaged()
            val tail = block(maxOf(0, size - TAIL), minOf(size, TAIL.toLong()).toInt())
            val end = (tail.limit() - 22 downTo 0).firstOrNull { tail.getInt(it) == 0x06054b50 } ?: damaged()
            if (tail.unsigned(end + 4) != 0 || tail.unsigned(end + 6) != 0) damaged() // split in several files
            var count = tail.unsigned(end + 10).toLong()
            var length = tail.unsigned32(end + 12)
            var at = tail.unsigned32(end + 16)
            if (count == 0xFFFFL || length == 0xFFFFFFFF || at == 0xFFFFFFFF) {
                // ZIP64: a locator just before points at the 64-bit record.
                val locator = block(size - tail.limit() + end - 20, 20)
                if (locator.getInt(0) != 0x07064b50) damaged()
                val record = block(locator.getLong(8), 56)
                if (record.getInt(0) != 0x06064b50) damaged()
                count = record.getLong(32)
                length = record.getLong(40)
                at = record.getLong(48)
            }
            if (length !in 0..MAX_DIRECTORY || at < 0 || at + length > size) damaged()
            val directory = block(at, length.toInt())
            val entries = entriesIn(directory, count)
            return AppArchive(directory.array(), at, appFolder(entries, titleId), entries)
        }

        private fun entriesIn(b: ByteBuffer, count: Long): List<ArchiveEntry> = buildList {
            var at = 0
            for (i in 0 until count) {
                if (at + 46 > b.limit() || b.getInt(at) != 0x02014b50) damaged()
                val nameLength = b.unsigned(at + 28)
                val extraLength = b.unsigned(at + 30)
                val next = at + 46 + nameLength + extraLength + b.unsigned(at + 32)
                if (next > b.limit()) damaged()
                // 64-bit values, in this order, for the fields that do not fit in 32.
                val wide = mutableListOf(b.unsigned32(at + 24), b.unsigned32(at + 20), b.unsigned32(at + 42))
                var e = at + 46 + nameLength
                val extraEnd = e + extraLength
                while (e + 4 <= extraEnd) {
                    val fieldEnd = e + 4 + b.unsigned(e + 2)
                    if (fieldEnd > extraEnd) break
                    if (b.unsigned(e) == 0x0001) {
                        var f = e + 4
                        for (k in wide.indices) if (wide[k] == 0xFFFFFFFF && f + 8 <= fieldEnd) { wide[k] = b.getLong(f); f += 8 }
                    }
                    e = fieldEnd
                }
                val name = String(b.array(), at + 46, nameLength, Charsets.UTF_8).replace('\\', '/')
                val method = b.unsigned(at + 10)
                val encrypted = b.unsigned(at + 8) and 1 != 0
                if (encrypted || !staysInside(name) || wide.any { it < 0 } || (!name.endsWith('/') && method != 0 && method != 8)) damaged()
                add(ArchiveEntry(name, method, b.unsigned32(at + 16), packed = wide[1], size = wide[0], offset = wide[2]))
                at = next
            }
        }

        /** A name that stays in the folder it is unpacked into, and that an FTP command can carry. */
        private fun staysInside(name: String): Boolean {
            if (name.isEmpty() || name[0] == '/' || name.getOrNull(1) == ':' || name.any { it.code < 0x20 || it.code == 0x7F }) return false
            return name.removeSuffix("/").split('/').none { it.isEmpty() || it == "." || it == ".." }
        }

        /**
         * The folder with eboot.bin and sce_sys/param.json, up to three deep: the shallowest wins, then the one named
         * after the title. Two that tie are refused, as is none.
         */
        private fun appFolder(entries: List<ArchiveEntry>, titleId: String): String {
            val names = entries.mapTo(HashSet()) { it.name }
            val folders = names.filter { it == PARAM || it.endsWith("/$PARAM") }.map { it.removeSuffix(PARAM) }
                .filter { "${it}eboot.bin" in names && it.count { c -> c == '/' } <= 3 }
            fun score(folder: String) = 4 * (8 - folder.count { it == '/' }) + if (folder.endsWith("$titleId/")) 1 else 0
            val best = folders.maxOfOrNull(::score) ?: throw StoreException(StoreFailure.ArchiveNoApp)
            return folders.singleOrNull { score(it) == best } ?: throw StoreException(StoreFailure.ArchiveSeveralApps)
        }

        const val PARAM = "sce_sys/param.json"
    }
}
