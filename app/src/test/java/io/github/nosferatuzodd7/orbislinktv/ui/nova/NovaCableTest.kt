// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.nova

import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NovaCableTest {
    private fun Passage.at(time: Float) = lights.filter { it.alpha(time) > 0f }.map { it.glint }

    // What was sent gets to the console, whose answer paints the cable, and only then is it celebrated.
    @Test
    fun whatIsSentArrivesBeforeTheAnswerLeaves() {
        val light = turn(Cable.Sends)!!.first.lights.single()
        val p = passage(Cable.Sends, Cable.On, light, 800f) // half way
        assertEquals(350, p.atConsole)
        assertEquals(listOf(Glint.Sending), p.at(100f))
        assertEquals(0f, p.lights[0].place(350f).share, 0.001f)
        assertEquals(0f, p.wipe!!.done(350f), 0f)
        assertEquals(listOf(Glint.Reading), p.at(900f))
        assertTrue(p.ring(tv = false, 400f) > 0f && p.ring(tv = true, 400f) == 0f)
        assertTrue(p.ring(tv = true, 1500f) > 0f)
        assertEquals(350 + 1200 - 300 + 1400, p.end)
        assertEquals(0f, p.swell(p.end.toFloat()), 0f)
        assertNull(passage(Cable.Asks, Cable.On).celebratesAt)
        assertNull(passage(Cable.Sends, Cable.Newer).celebratesAt)
    }

    // Every passage ends as the state looks at rest, so nothing jumps when it is over.
    @Test
    fun everyPassageEndsAsTheStateStands() {
        for (was in Cable.entries) for (now in Cable.entries) if (was != now) {
            val p = passage(was, now)
            val end = p.end.toFloat()
            assertEquals("$was to $now", still(now, moves = true).lights.map { it.glint to it.from }, p.lights.filter { it.alpha(end) > 0f }.map { it.glint to it.place(end) })
            assertEquals("$was to $now", 1f, p.glow(now.state, end), 0f)
            if (was.state != now.state) assertEquals("$was to $now", 0f, p.glow(was.state, end), 0f)
            assertEquals("$was to $now", 0f, p.swell(end), 0f)
            for (tv in listOf(false, true)) assertTrue(p.ring(tv, end).let { it == 0f || it == 1f })
        }
    }

    // What fails stays still, and only what goes on repeats.
    @Test
    fun onlyAQuestionAndASendingRepeat() {
        assertEquals(setOf(Cable.Asks, Cable.Sends), Cable.entries.filter { turn(it) != null }.toSet())
        assertTrue(Cable.entries.filter { it.state == NovaPanelState.Failed || it.state == NovaPanelState.NoAnswer }.all { still(it).lights.isEmpty() })
    }
}
