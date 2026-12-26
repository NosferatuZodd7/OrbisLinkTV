// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.theme

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Font
import java.awt.RenderingHints
import java.awt.font.TextAttribute
import java.awt.image.BufferedImage
import java.io.File

/** The dots of a text and their light over time, with the app's own Archivo drawn by the JVM. */
class DotLightTest {
    private val archivo = Font.createFont(Font.TRUETYPE_FONT, File("src/main/res/font/archivo_semicondensed_extrabold.ttf"))

    internal class JvmPen(font: Font, size: Float) : Pen {
        private val font = font.deriveFont(size).deriveFont(mapOf(TextAttribute.KERNING to TextAttribute.KERNING_ON, TextAttribute.TRACKING to -0.005f))
        private fun BufferedImage.pen() = createGraphics().also {
            it.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            it.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
        }
        private val metrics = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).pen().fontRenderContext

        override fun width(text: String) = font.getStringBounds(text, metrics).width.toFloat()

        override fun ink(letter: String, width: Int, height: Int, zoom: Float, x: Float, bands: List<Band>): IntArray {
            val picture = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            for (band in bands) with(picture.pen()) {
                font = this@JvmPen.font
                clipRect(0, band.top, width, band.bottom - band.top)
                translate(x.toDouble(), band.baseline.toDouble())
                scale(zoom.toDouble(), (zoom * band.tall).toDouble())
                drawString(letter, 0, 0)
            }
            return IntArray(width * height) { picture.getRGB(it % width, it / width) ushr 24 }
        }
    }

    private fun dots(text: String, size: Float = 112f, pitch: Int = 5) = letters(text, size, pitch, JvmPen(archivo, size))

    private fun lit(dots: List<Dot>) = dots.filter { it.light > 0.3f }.map { it.col to it.row }.toSet()

    @Test
    fun aDotIsAWholeNumberOfPxAndALetterTooSmallForItsRowsStaysInType() {
        // 56 sp at 1080p, 4K and 720p; at Large and Small; 44 sp at 1080p; 44 sp at 720p; 36 sp at 720p.
        assertEquals(listOf(5, 10, 3, 6, 4, 4), listOf(112f, 224f, 74.67f, 128.8f, 95.2f, 88f).map(::dotPitch))
        assertNull(dotPitch(58.67f))
        assertNull(dotPitch(48f))
    }

    @Test
    fun aCapitalAndASmallLetterStandOnTheBaselineInWholeRows() {
        val p = lit(dots("P"))
        val stem = p.minOf { it.first }
        assertEquals("a stem from the first row to the last", (-15..-1).toList(), p.filter { it.first == stem }.map { it.second }.sorted())
        assertEquals(-15..-1, p.minOf { it.second }..p.maxOf { it.second })
        assertEquals(-12..-1, lit(dots("x")).let { x -> x.minOf { it.second }..x.maxOf { it.second } })
    }

    @Test
    fun anAccentStaysOverItsLetterAndACedillaUnder() {
        for ((plain, accented) in listOf("E" to "É", "a" to "ã", "o" to "ó", "A" to "Â")) {
            val top = lit(dots(plain)).minOf { it.second }
            val over = lit(dots(accented)).filter { it.second < top }
            assertTrue("$accented has its accent", over.size >= 4)
            assertTrue("$accented is not cut at the top", over.minOf { it.second } > -22)
        }
        assertTrue(lit(dots("ç")).any { it.second > 1 })
    }

    @Test
    fun twoLettersNeverTouchAndTheNameKeepsTheWidthOfTheType() {
        for (name in listOf("Sala PS4", "Quarto PS5", "Escritório PS5", "Illinois", "Avó Ângela: Função")) for ((size, pitch) in listOf(112f to 5, 88f to 4, 74.67f to 3)) {
            val pen = JvmPen(archivo, size)
            val whole = letters(name, size, pitch, pen)
            for (i in 1 until name.length) if (name[i] != ' ' && name[i - 1] != ' ') {
                // A letter's dots do not depend on what follows it, so those of the last are the ones that are new.
                val before = lit(letters(name.substring(0, i), size, pitch, pen))
                val last = lit(letters(name.substring(0, i + 1), size, pitch, pen)) - before
                assertTrue("$name at $size: ${name[i - 1]}${name[i]}", last.none { (c, r) -> (r - 1..r + 1).any { c to it in before || c - 1 to it in before } })
            }
            assertEquals("$name at $size", pen.width(name) / pitch, whole.maxOf { it.col } + 1f, name.length * 0.4f)
        }
    }

    // Each letter it says Archivo has is there; the others are the system's to draw.
    @Test
    fun aNameIsInDotsOnlyWhenArchivoHasAllItsLetters() {
        for (c in Char.MIN_VALUE..Char.MAX_VALUE) if (inArchivo(c.toString())) assertTrue("U+%04X".format(c.code), archivo.canDisplay(c))
        for (name in listOf("Sala PS4", "Escritório", "São João", "Đặng’s PS5 – 2.º", "Łódź", "Șerban")) assertTrue(name, inArchivo(name))
        for (name in listOf("リビングのPS5", "غرفة", "Гостиная", "Sala 🎮", "e\u0301", "")) assertFalse(name, inArchivo(name))
    }

    @Test
    fun onlyTheDotsThatDifferChangeFromTheTop() {
        val (sala, quarto) = dots("Sala PS4") to dots("Quarto PS5")
        val change = DotChange(sala, quarto, 1f)
        val same = change.to.indices.filter { change.from[it] > 0f && change.from[it] == change.to[it] }
        val new = change.to.indices.filter { change.from[it] == 0f && change.to[it] > 0f }
        val gone = change.to.indices.filter { change.from[it] > 0.3f && change.to[it] == 0f }
        assertTrue("${same.size} ${new.size} ${gone.size}", same.size > 50 && new.size > 100 && gone.size > 100)
        change.light(0f)
        assertArrayEquals(change.from, change.now, 0f)
        for (frame in 1..75) {
            change.light(frame / 60f)
            for (i in same) { assertEquals(change.to[i], change.now[i], 0f); assertEquals(0f, change.heat[i], 0f) }
            assertTrue("never too bright to be a dot, nor dark", change.now.all { it in 0f..1.4f } && change.heat.all { it in 0f..1f })
        }
        change.light(0.2f)
        fun done(rows: IntRange) = new.filter { it / change.cols in rows }.let { row -> row.count { change.now[it] > 0f } / row.size.toFloat() }
        assertEquals("the top is written", 1f, done(0..4), 0f)
        assertEquals("the foot is not", 0f, done(change.rows - 6..change.rows - 1), 0f)
        change.light(0.45f)
        assertTrue("all written in 0.45 s", new.all { change.now[it] > 0f })
        change.light(CHANGE)
        assertArrayEquals("at rest", change.to, change.now, 0.001f)
        change.settle()
        assertArrayEquals(change.to, change.now, 0f)
        assertEquals("no warm light stays", 0f, change.heat.max(), 0f)
    }

    // Ready to unknown: the same dots, weaker; none goes out on the way.
    @Test
    fun aStateChangesTheStrengthOfTheSameDots() {
        val name = dots("Sala PS4")
        val change = DotChange(name, name, 0.74f)
        for (i in change.to.indices) assertEquals(change.from[i] * 0.74f, change.to[i], 0.0001f)
        for (frame in 0..75) { change.light(frame / 60f); for (i in change.to.indices) assertTrue(change.now[i] in change.to[i] - 0.0001f..change.from[i] + 0.0001f) }
    }

    @Test
    fun theLightCrossesFromTheLeftAndLeavesTheNameAsItWas() {
        val name = dots("Sala PS4")
        val change = DotChange(name, name, 0.88f)
        fun hottest(t: Float): Float { change.light(CHANGE + t, CHANGE); return change.now.indices.filter { change.now[it] > 1.05f }.map { it % change.cols }.average().toFloat() }
        val path = listOf(0.3f, 0.6f, 0.9f, 1.1f).map(::hottest)
        assertEquals("$path", path.sorted(), path)
        assertTrue("$path", path.first() < 25 && path.last() > 55)
        assertTrue("warm behind it", change.heat.max() > 0.4f)
        assertTrue("no dot is weaker than at rest", change.now.indices.all { change.now[it] >= change.to[it] - 0.001f })
        change.light(CHANGE + PASS, CHANGE)
        assertArrayEquals(change.to, change.now, 0.02f)
    }

    // The whole text painted: each dot in its own whole px, dark between them.
    @Test
    fun eachDotIsPaintedInItsOwnPx() {
        for (pitch in 3..10) {
            val stamps = dotStamps(pitch)
            for (stamp in stamps) assertEquals("the same from each side", stamp.toList(), stamp.reversed())
            assertTrue("a brighter dot is larger", stamps.toList().zipWithNext().all { (a, b) -> a.sum() <= b.sum() } && stamps.last().sum() > stamps.first().sum())
            val change = DotChange(emptyList(), listOf(Dot(2, -3, 1f), Dot(5, 0, 0.5f)), 1f)
            assertEquals("the baseline and the left edge are in", listOf(0, -3, 6, 4), listOf(change.left, change.top, change.cols, change.rows))
            change.settle()
            val px = IntArray(6 * 4 * pitch * pitch)
            change.paint(px, pitch, stamps)
            val painted = px.indices.filter { px[it] ushr 24 != 0 }.map { it % (6 * pitch) / pitch to it / (6 * pitch) / pitch }.toSet()
            assertEquals(setOf(2 to 0, 5 to 3), painted)
        }
    }

    // What a letter gives around it is soft, warm and at its strongest under a quarter.
    @Test
    fun theLightAroundIsFaintAndReachesNoFurtherThanItsMargin() {
        val change = DotChange(emptyList(), dots("Sala PS4"), 1f)
        val around = glow(change.to, change.cols, change.rows)
        val w = change.cols + 2 * EDGE
        assertEquals(w * (change.rows + 2 * EDGE), around.size)
        val alpha = around.map { it ushr 24 }
        assertTrue("${alpha.max()}", alpha.max() in 20..90)
        assertTrue("it ends before its picture does", alpha.indices.filter { it % w == 0 || it % w == w - 1 || it < w || it >= around.size - w }.all { alpha[it] <= 2 })
    }
}
