// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.theme

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Font
import java.io.File
import kotlin.math.abs

/** What the looks of a transfer light, and when; the figures with the app's own Archivo drawn by the JVM. */
class TransferMeterTest {
    private val archivo = Font.createFont(Font.TRUETYPE_FONT, File("src/main/res/font/archivo_semicondensed_extrabold.ttf"))
    private val glyphs = HashMap<Pair<Char, Float>, List<Dot>>()

    private fun dots(percent: Int, rows: Int) = figure(percent, rows) { c, tall -> glyphs.getOrPut(c to tall) { letters(c.toString(), tall * 6 / CAP, 6, DotLightTest.JvmPen(archivo, tall * 6 / CAP)) } }

    private fun face(percent: Int) = FloatArray(COLUMNS * FIGURE).also { for (d in dots(percent, FIGURE)) if (d.row in -FIGURE..-1) it[(d.row + FIGURE) * COLUMNS + d.col] = d.light }

    @Test
    fun aHundredIsOnlySaidAtTheEnd() {
        assertEquals(listOf(0, 0, 37, 99, 100, 100), listOf(0f, 0.0099f, 0.3779f, 0.9999f, 1f, 1.2f).map(::percent))
        for (n in 0..100) assertEquals(n, percent(n / 100f))
    }

    @Test
    fun everyFigureHasRoomAndNoTwoOfItsSignsTouch() {
        for (rows in listOf(FIGURE, 18, 16)) for (n in 0..100) {
            val columns = dots(n, rows).groupBy { it.col }
            assertEquals("$n", 0, columns.keys.min())
            assertTrue("$n: ${columns.keys.max()}", columns.keys.max() < COLUMNS)
            assertTrue("$n: a dark column before each sign after the first", (0..columns.keys.max()).count { it !in columns } >= n.toString().length)
            assertTrue("$n", dots(n, rows).none { it.row < -rows - 1 || it.row > 0 })
        }
    }

    // As in the drawing: the middle of a stroke is at its full light, its edges are weaker, so the thin sign stands back behind the number.
    @Test
    fun theThinSignStandsBackBehindTheNumber() {
        val (plain, soft) = face(62).let { it to softEdges(it) }
        assertEquals("the same dots", plain.map { it > 0f }, soft.map { it > 0f })
        for (i in plain.indices) if (i / COLUMNS in 1 until FIGURE - 1 && i % COLUMNS in 1 until COLUMNS - 1 && listOf(-1, 0, 1).all { y -> (-1..1).all { plain[i + y * COLUMNS + it] == 1f } }) assertEquals(1f, soft[i], 0f)
        val sign = dots(62, FIGURE).filter { it.row in -FIGURE..-1 && it.light == 1f && it.col > 50 }.map { (it.row + FIGURE) * COLUMNS + it.col }
        val number = dots(62, FIGURE).filter { it.row in -FIGURE..-1 && it.light == 1f && it.col < 40 }.map { (it.row + FIGURE) * COLUMNS + it.col }
        val (weak, strong) = sign.map { soft[it] }.average() to number.map { soft[it] }.average()
        assertTrue("$weak $strong", weak in 0.7..0.85 && strong > 0.88)
    }

    private fun LettersLight.foot() = now.copyOfRange(FOOT * COLUMNS, (FOOT + 1) * COLUMNS)

    // One beat after another, 21 to 37%: the new number is written from the top, then the foot's end is pushed to its column.
    @Test
    fun aLineOfLightWritesTheNumberAndPushesTheFootToItsColumn() {
        val (was, now) = face(21) to face(37)
        val light = LettersLight(FOOT + 2)
        light.sending(0.3f, 1, was, now, 21, 21, 37)
        val line = 0.3f / 0.75f * FOOT
        for (i in now.indices) assertEquals("row ${i / COLUMNS}", (if (i / COLUMNS <= line) now else was)[i] > 0f, light.now[i] > 0f)
        assertEquals("not yet", 21, light.foot().count { it > 0.5f })
        val ends = generateSequence(0.75f) { it + 0.03f }.takeWhile { it < BEAT }.map { light.sending(it, 1, was, now, 21, 21, 37); light.foot().count { v -> v > 0.8f } }.toList()
        assertEquals("only forward", ends.sorted(), ends)
        light.sending(BEAT - 0.01f, 2, now, now, 21, 37, 37)
        assertEquals("one column for each 1%", 37, light.foot().count { it > 0.5f })
        assertTrue("never past it", light.foot().drop(37).all { it < 0.2f })
        // Every beat, and the last one of another part that is only at 4%.
        for (t in 0..40) { light.sending(t * 0.03f, 3, now, face(4), 37, 37, 4); assertTrue(light.foot().drop(38).none { it > 0.5f }) }
        light.sending(BEAT - 0.01f, 4, face(4), face(4), 37, 4, 4)
        assertEquals(4, light.foot().count { it > 0.5f })
    }

    @Test
    fun atRestTheFootHasAColumnForEachPercentAndStoppedItIsWeakerAndCold() {
        val light = LettersLight(FOOT + 2)
        for (n in listOf(0, 1, 37, 100)) for (strength in listOf(1f, 0.5f)) {
            light.rest(face(n), n, strength)
            assertEquals(n, light.foot().count { it > 0.4f })
            assertEquals(strength, light.now.max(), 0f)
            assertEquals("no warm light", 0f, light.heat.max(), 0f)
        }
    }

    // Nothing that could be read as an amount: the foot stays unlit but for the light that comes back from the far end.
    @Test
    fun withNoAmountOnlyALightMovesAlongTheFoot() {
        val light = LettersLight(2)
        val heads = listOf(0.3f, 0.5f, 0.7f, 0.9f).map { t ->
            light.unknown(t)
            assertTrue("$t", light.now.count { it > 0.5f } in 2..24)
            light.now.indices.maxBy { light.now[it] } % COLUMNS
        }
        assertEquals("$heads", heads.sortedDescending(), heads)
    }

    @Test
    fun theBeltsDotsAreAsFarApartAllTheWayRoundFromTheFarSide() {
        val path = Ellipse(158f, 97f)
        val steps = (0 until 144).map { (path.at(it / 144f) - path.at((it + 1) / 144f)).getDistance() }
        assertTrue("${steps.min()} ${steps.max()}", steps.max() - steps.min() < 0.05f)
        assertEquals(listOf(0f, 1f), listOf(path.near(0f), path.near(0.5f)).map { Math.round(it * 1000) / 1000f })
        assertTrue("clockwise", path.at(0.25f).x > 150f && path.at(0.75f).x < -150f)
        assertEquals("and on, past one round", path.at(0.4f).x, path.at(3.4f).x, 0.1f)
    }

    @Test
    fun asManyDotsOfTheTileAreLitAsTheFractionSaysFromTheLeft() {
        for (n in 0..100) assertEquals(n * 9f, Turns.count { it <= n / 100f }.toFloat(), 1f)
        val columns = Turns.indices.filter { Turns[it] <= 0.5f }.map { it % CELLS }
        assertTrue(columns.max() < CELLS / 2 + 4 && Turns.indices.filter { Turns[it] > 0.5f }.all { it % CELLS > CELLS / 2 - 5 })
    }

    @Test
    fun aStillTileHasNoDotsOnTheirWayAndAStoppedOneIsWeaker() {
        fun tile(front: Float = 0.37f, time: Float = 1f, cold: Float = 0f, waits: Boolean = false, moves: Boolean = false) = TileLight(tileInk(dots(7, 18).filter { it.col < 14 })).apply { light(front, time, cold, waits, moves) }.color
        assertArrayEquals(tile(time = 1f), tile(time = 9f), 0f)
        assertTrue(!tile(time = 1f, moves = true).contentEquals(tile(time = 1.3f, moves = true)))
        val (lit, stopped) = tile() to tile(cold = 1f)
        assertTrue(lit.indices.all { stopped[it] <= lit[it] } && stopped.sum() < lit.sum() * 0.8f)
        assertTrue("with no amount nothing is lit", tile(front = 0f, waits = true).max() < 90f)
        for (c in listOf(0f, 1f)) for (t in 0..50) assertTrue(tile(front = t / 50f, time = t / 7f, cold = c, moves = true).all { it in 0f..255f })
    }

    @Test
    fun theLetterOfATileIsInItsMiddle() {
        val ink = tileInk(letters("J", 18 * 6 / CAP, 6, DotLightTest.JvmPen(archivo, 18 * 6 / CAP)))
        val on = ink.indices.filter { ink[it] > 0f }
        for (at in listOf(on.map { it % CELLS }, on.map { it / CELLS })) assertTrue(abs(at.min() - (CELLS - 1 - at.max())) <= 1)
        assertEquals(0f, tileInk(emptyList()).max(), 0f)
    }
}
