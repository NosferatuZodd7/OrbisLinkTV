// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The cases OrbisLink on the PC runs too: install_rules.tsv is the same file, byte for byte. Its head says what each column is. */
class InstallRulesTest {
    @Test
    fun everyCaseEndsAsTheTableSays() {
        val rows = tableOfCases("install_rules")
        for ((case, asked, installed, queued, consoleAndExpected) in rows.map { it.take(4) + it.drop(4).joinToString("\t") }) {
            val (console, expected) = consoleAndExpected.split('\t')
            val (kind, free) = console.split(':') + ""
            val target = InstallTarget(kind == "ps5", installedOf(installed), packagesOf(queued), free.toLongOrNull())
            assertEquals(case, expected, said(whatGoes(packagesOf(asked), target)))
        }
        assertEquals(36, rows.size)
    }

    /** One tried again by itself is held to its game too, which may be tried again with it. */
    @Test
    fun anUpdateTriedAgainGoesWithItsGame() {
        val both = packagesOf("g1|game|CUSA00001|1.00||40|Game ; u1|update|CUSA00001|1.08||2|Game")
        val empty = InstallTarget(isPs5 = false, installed = emptyList())
        assertEquals(Refusal.NoGame, refusalOf(both[1], empty))
        assertNull(refusalOf(both[1], empty, along = both))
        assertEquals(InstallPlan(emptyList(), emptyList(), null), whatGoes(emptyList(), empty))
    }

    private fun said(plan: InstallPlan) = plan.goes.joinToString(" ") { it.id }.ifEmpty { "-" } +
        plan.refused.joinToString("") { (one, why) -> " / ${one.id} ${WORDS[why]}" } +
        plan.nothing?.let { " = ${WORDS[it]}" }.orEmpty() + if (plan.nothing == Refusal.NoRoom) " ${plan.missingBytes}" else ""

    private companion object {
        val WORDS = mapOf(
            Refusal.Installed to "installed", Refusal.Queued to "queued", Refusal.Older to "old", Refusal.OnlyPs5 to "type", Refusal.NoGame to "nogame", Refusal.NoRoom to "space",
        )
    }
}
