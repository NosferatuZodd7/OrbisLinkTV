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
        assertEquals(65, rows.size)
    }

    /** One tried again by itself is held to its game too, which may be tried again with it. */
    @Test
    fun anUpdateTriedAgainGoesWithItsGame() {
        val both = packagesOf("g1|game|CUSA00001|1.00||40|Game ; u1|update|CUSA00001|1.08||2|Game")
        val empty = InstallTarget(isPs5 = false, installed = emptyList())
        assertEquals(Refusal.NoGame, refusalOf(both[1], empty))
        assertNull(refusalOf(both[1], empty, along = both))
        assertEquals(Refusal.NoGame, refusalOf(both[1], empty, along = packagesOf("g2|game|CUSA00002|1.00||40|Other")))
        assertEquals(InstallPlan(emptyList(), emptyList(), null), whatGoes(emptyList(), empty))
    }

    /** The table tells a PS5 package by its title ID; in the app its header does, and a console may not have said its type yet. */
    @Test
    fun onlyAPs5PackageForAPs4IsOfTheWrongType() {
        val ps5 = packagesOf("g1|game|ELJM00001|1.00||40|Game").single().copy(isPs5 = true)
        fun why(one: GroupPackage, isPs5: Boolean?) = refusalOf(one, InstallTarget(isPs5, installed = emptyList()))
        assertEquals(listOf(Refusal.OnlyPs5, null, null), listOf(false, true, null).map { why(ps5, it) })
        assertNull(why(ps5.copy(titleId = "PPSA00001", isPs5 = false), isPs5 = false))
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
