// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import javax.imageio.ImageIO

/**
 * The QRs of scripts/make-payload-qrs.py: exactly the known payloads with an official page have one, each a project
 * page (never a download or a file), and each PNG decodes to its own page. Payloads named only have none.
 */
@RunWith(RobolectricTestRunner::class)
class PayloadQrTest {
    private val page = Regex("https://github\\.com/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")

    @Test
    fun everyOfficialPageHasAQrThatDecodesToIt() {
        val linked = PayloadLayout.KNOWN.filter { it.source.isNotEmpty() }
        assertEquals(5, linked.size) // etaHEN, klogsrv, Titan Core, ps5debug-NG, OnionHEN
        val resources = RuntimeEnvironment.getApplication().resources
        for (entry in linked) {
            assertTrue(entry.source, page.matches(entry.source))
            val qr = payloadPageQr(entry.source)
            assertNotNull(entry.source, qr)
            val file = File("src/main/res/drawable-nodpi/${resources.getResourceEntryName(qr!!)}.png")
            assertEquals(entry.keys, entry.source, decode(file))
        }
        // No QR left over from a page that is gone.
        val files = File("src/main/res/drawable-nodpi").list { _, name -> name.startsWith("payload_qr_") }!!
        assertEquals(linked.map { it.source }.toSet().size, files.size)
    }

    @Test
    fun payloadsNamedOnlyHaveNoQr() {
        for (file in listOf("relapse.elf", "relapse-exploit.elf", "byepervisor.elf", "HyperHEN_v0.9.5.elf", "goldhen.bin", "kstuff.elf")) {
            val known = PayloadLayout.knownPayload(file)
            assertNotNull(file, known)
            assertEquals(file, "", known!!.source)
            assertNull(file, payloadPageQr(known.source))
        }
        for (entry in PayloadLayout.KNOWN.filter { it.source.isEmpty() }) assertNull(entry.keys, payloadPageQr(entry.source))
    }

    /**
     * Reads a version 4 QR drawn one pixel per module with a 4-module quiet zone, in byte mode: the format bits, the
     * mask, the codewords in their zigzag, the two blocks' data codewords, then the bytes. A clean render needs no error
     * correction, so a wrong module shows up as a wrong text.
     */
    private fun decode(file: File): String {
        val image = ImageIO.read(file)
        val size = 33
        assertEquals(size + 8, image.width)
        fun dark(row: Int, col: Int) = image.getRGB(col + 4, row + 4) and 0xFF < 128

        // The first copy of the format bits, beside the top-left finder; the second, by the other two, must agree.
        val first = (0..14).map { i ->
            when {
                i < 6 -> dark(i, 8)
                i == 6 -> dark(7, 8)
                i == 7 -> dark(8, 8)
                i == 8 -> dark(8, 7)
                else -> dark(8, 14 - i)
            }
        }
        val second = (0..14).map { i -> if (i < 8) dark(8, size - 1 - i) else dark(size - 15 + i, 8) }
        assertEquals(first, second)
        val format = first.foldIndexed(0) { i, acc, bit -> if (bit) acc or (1 shl i) else acc } xor 0x5412
        assertEquals("error correction M", 0, format shr 13)
        val mask = (format shr 10) and 7

        fun function(row: Int, col: Int) = row == 6 || col == 6 ||
            (row <= 8 && col <= 8) || (row <= 8 && col >= size - 8) || (row >= size - 8 && col <= 8) ||
            (row in 24..28 && col in 24..28) // the one alignment pattern of version 4
        fun masked(row: Int, col: Int) = when (mask) {
            0 -> (row + col) % 2 == 0
            1 -> row % 2 == 0
            2 -> col % 3 == 0
            3 -> (row + col) % 3 == 0
            4 -> (row / 2 + col / 3) % 2 == 0
            5 -> row * col % 2 + row * col % 3 == 0
            6 -> (row * col % 2 + row * col % 3) % 2 == 0
            else -> ((row + col) % 2 + row * col % 3) % 2 == 0
        }

        val bits = mutableListOf<Boolean>()
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) for (j in 0..1) {
                val col = right - j
                val row = if ((right + 1) and 2 == 0) size - 1 - vert else vert
                if (!function(row, col)) bits += dark(row, col) != masked(row, col)
            }
            right -= 2
        }
        val codewords = bits.chunked(8).filter { it.size == 8 }.map { b -> b.fold(0) { acc, bit -> acc shl 1 or (if (bit) 1 else 0) } }
        assertEquals(100, codewords.size)
        // Version 4-M: two blocks of 32 data codewords, interleaved.
        val data = (0 until 32).map { codewords[2 * it] } + (0 until 32).map { codewords[2 * it + 1] }
        val stream = data.flatMap { byte -> (7 downTo 0).map { byte shr it and 1 } }
        fun read(from: Int, count: Int) = (from until from + count).fold(0) { acc, i -> acc shl 1 or stream[i] }
        assertEquals("byte mode", 0b0100, read(0, 4))
        val length = read(4, 8)
        return String(ByteArray(length) { read(12 + 8 * it, 8).toByte() }, Charsets.ISO_8859_1)
    }
}
