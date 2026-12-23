// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

/** A file inside a TROPHY.TRP (PS4) or TROPHY.UCP (PS5). [flag]: TRP only, 0 for a plain PNG (3 is encrypted config). */
internal data class ArchiveEntry(val name: String, val offset: Long, val size: Long, val flag: Int)

/**
 * The table TROPHY.TRP and TROPHY.UCP share, written from their published layout: big-endian, a magic at 0, the entry
 * count at 0x10, the entry size (0x40) at 0x14, the entries from 0x60. An entry is a NUL-padded name of 0x20 bytes, the
 * offset and the size (u64 each), then in a TRP a u32 flag. Nothing here decrypts anything.
 */
internal object Archive {
    const val TRP_MAGIC = 0xDCA24D00.toInt()
    const val UCP_MAGIC = 0xB228C60A.toInt()
    const val MAX_ENTRIES = 4096
    private const val TABLE = 0x60
    private const val ROW = 0x40

    /**
     * The entries of the container of [fileSize] bytes that [read] reads (offset, length), or null when it is not one
     * with [magic] or its table does not fit. An entry pointing outside the file, or with an unprintable name, is left out.
     */
    fun table(magic: Int, fileSize: Long, read: (Long, Int) -> ByteArray): List<ArchiveEntry>? {
        if (fileSize < TABLE) return null
        val head = read(0, TABLE)
        if (head.size < TABLE) return null
        val h = ByteBuffer.wrap(head)
        val count = h.getInt(0x10)
        if (h.getInt(0) != magic || h.getInt(0x14) != ROW || count < 0 || count > MAX_ENTRIES) return null
        if (TABLE + count.toLong() * ROW > fileSize) return null
        val rows = if (count == 0) ByteArray(0) else read(TABLE.toLong(), count * ROW)
        if (rows.size < count * ROW) return null
        val r = ByteBuffer.wrap(rows)
        return (0 until count).mapNotNull { i ->
            val at = i * ROW
            var end = at
            while (end < at + 0x20 && rows[end] != 0.toByte()) end++
            val name = String(rows, at, end - at, StandardCharsets.ISO_8859_1)
            val offset = r.getLong(at + 0x20)
            val size = r.getLong(at + 0x28)
            val printable = name.isNotEmpty() && name.all { it in '!'..'~' && it != '/' && it != '\\' }
            // Written so that no sum can overflow: offset + size <= fileSize.
            if (!printable || offset < 0 || size < 0 || size > fileSize || offset > fileSize - size) null
            else ArchiveEntry(name, offset, size, r.getInt(at + 0x30))
        }
    }

    private val PNG = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A)

    fun isPng(bytes: ByteArray): Boolean = bytes.size > PNG.size && PNG.indices.all { bytes[it] == PNG[it] }
}
