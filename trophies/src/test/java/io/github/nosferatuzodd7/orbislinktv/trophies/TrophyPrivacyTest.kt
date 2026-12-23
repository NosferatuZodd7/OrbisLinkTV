// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Account data (user IDs, names) appears on screen only: the trophy code never logs, and its types never print it. */
class TrophyPrivacyTest {
    private val logging = Regex("""android\.util\.Log\b|\bLog\.[a-z]+\(|\bprintln\(|\bprint\(|\bTimber\b|printStackTrace|\bLogger\b|System\.(out|err)""")

    @Test
    fun theTrophySourcesNeverLog() {
        // Gradle runs unit tests from the module's folder.
        val sources = File("src/main").walk().filter { it.isFile && it.extension in setOf("kt", "java") }.toList()
        assertTrue("found the sources", sources.size >= 5)
        val hits = sources.flatMap { f -> f.readLines().withIndex().filter { logging.containsMatchIn(it.value) }.map { "${f.name}:${it.index + 1}" } }
        assertEquals(emptyList<String>(), hits)
    }

    @Test
    fun theModelsNeverPrintAUserOrTheirId() {
        val user = TrophyUser("00000001", "PlayerOne")
        val read = TrophyRead.Users(listOf(UserTrophies(user, emptyList(), skipped = 1, notSupported = Unsupported.PS4_GAMES_ON_PS5)))
        for (text in listOf(user.toString(), read.toString(), read.users.single().toString())) {
            assertFalse(text, text.contains("PlayerOne"))
            assertFalse(text, text.contains("00000001"))
        }
        // Still a value: equal users compare equal.
        assertEquals(TrophyUser("00000001", "PlayerOne"), user)
    }
}
