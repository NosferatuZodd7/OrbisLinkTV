// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class InstallationIdTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun itIsMadeOnceAndADamagedOneIsReplaced() {
        val file = File(temp.root, "folder/installation-id")
        val first = InstallationId.load(file)
        assertTrue(first, first.matches(Regex("[0-9a-f]{8}")))
        assertEquals(first, InstallationId.load(file))
        for (damaged in listOf("", "0a1b", "../../..", "0A1B2C3D")) {
            file.writeText(damaged)
            val next = InstallationId.load(file)
            assertTrue(next, next.matches(Regex("[0-9a-f]{8}")))
            assertEquals(next, InstallationId.load(file))
        }
        // Not kept (a full disk, a folder in its place): the app still has one, for this run.
        assertNotEquals(InstallationId.load(temp.newFolder("there")), InstallationId.load(File(temp.root, "there")))
    }
}
