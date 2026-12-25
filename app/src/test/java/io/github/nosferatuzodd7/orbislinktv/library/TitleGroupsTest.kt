// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cases OrbisLink on the PC runs too: title_groups.tsv is the same file, byte for byte. Its head says what each column is. */
class TitleGroupsTest {
    @Test
    fun everyCaseEndsAsTheTableSays() {
        val lines = javaClass.getResource("/title_groups.tsv")!!.readText().lines().filter { it.isNotEmpty() && !it.startsWith("#") }.map { it.split('\t') }
        for ((case, packages, installed, expected) in lines.drop(1)) {
            assertEquals(case, expected, groupTitles(packages.split(" ; ").map(::packageOf), installedOf(installed)).joinToString(" / ", transform = ::said))
        }
        assertEquals(43, lines.size - 1)
    }

    @Test
    fun installsInTheOrderThatWorks() {
        val group = groupTitles(listOf("d|dlc|CUSA00001|1.00|EXTRA1|1|Extra", "u|update|CUSA00001|1.02||2|Game", "g|game|CUSA00001|1.00||3|Game").map(::packageOf), null).single()
        assertEquals(listOf("g", "u", "d"), group.chosen)
        assertEquals(emptyList<TitleGroup>(), groupTitles(emptyList(), null))
    }

    /** What the table's text does not show: sizes, the parts' names, that the game is there, and the first of two alike. */
    @Test
    fun aPartOfTheConsoleKeepsWhatIsKnownOfIt() {
        val installed = listOf(
            InstalledTitle("CUSA00001", "Game", "1.00", listOf(InstalledPart(PartKind.App, size = 40))),
            InstalledTitle("cusa00001", "Another", "1.08", emptyList()),
        )
        val expected = TitleGroup(
            "CUSA00001", "Game", TitleGroup.State.Ready, installed = true,
            games = listOf(GroupPart("", "", "", "", 40, installed = true)),
            updates = listOf(GroupPart("u", "Game", "1.08", "", 2, chosen = true)),
            dlc = emptyList(),
        )
        assertEquals(listOf(expected), groupTitles(listOf(packageOf("u|update|CUSA00001|1.08||2|Game")), installed))
    }

    /** Not the Store's comparison, for which a version without numbers is equal to any other. */
    @Test
    fun aVersionIsReadAsThePcReadsIt() {
        assertTrue(compareVersions("01.10", "1.9") > 0)
        assertTrue(compareVersions("1.02", "1.10") < 0)
        assertEquals(0, compareVersions("01.00", "1"))
        assertTrue(compareVersions("1.00", "") > 0)
        assertTrue(compareVersions("1.99999999999999999999", "1.2") > 0)
    }

    private fun packageOf(text: String): GroupPackage {
        val (id, kind, titleId, version, label) = text.split('|')
        val (size, title) = text.split('|').drop(5)
        return GroupPackage(id, PACKAGES[kind] ?: PackageKind.Other, titleId, title, version, label, size.toLong())
    }

    private fun installedOf(text: String): List<InstalledTitle>? = when (text) {
        "?" -> null
        "-" -> emptyList()
        else -> text.split('|').let { (titleId, version, title, parts) ->
            listOf(InstalledTitle(titleId, title, version, parts.split(',').filter { it.isNotEmpty() }.map { it.split(':') }.map { (kind, what) ->
                if (kind == "addon") InstalledPart(PartKind.Addon, label = what) else InstalledPart(if (kind == "app") PartKind.App else PartKind.Patch, size = what.toLong())
            }))
        }
    }

    private fun said(group: TitleGroup): String = "${group.titleId.ifEmpty { "-" }} ${group.title} ${group.state.name.replaceFirstChar { it.lowercase() }}:" +
        said("game", group.games) + said("update", group.updates) + said("dlc", group.dlc)

    private fun said(what: String, parts: List<GroupPart>) = if (parts.isEmpty()) "" else parts.joinToString("", " $what") {
        " " + it.id.ifEmpty { "-" + it.label.ifEmpty { it.version } } + (if (it.chosen) "+" else "") + if (it.installed) "!" else ""
    }

    private companion object {
        val PACKAGES = mapOf("game" to PackageKind.Game, "update" to PackageKind.Update, "dlc" to PackageKind.Dlc)
    }
}
