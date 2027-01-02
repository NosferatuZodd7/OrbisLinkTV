// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.lang.reflect.Modifier

/**
 * The Trophy Vault's FTP is read-only (docs/design.md, "Trophy Vault"). Two checks: what its API offers, and what a
 * server actually receives during whole PS4 and PS5 reads.
 */
@RunWith(RobolectricTestRunner::class)
class TrophyFtpReadOnlyTest {
    @get:Rule val tmp = TemporaryFolder()

    private val writeLike = Regex("(?i)stor|stou|appe|append|dele|delete|remove|rnfr|rnto|rename|move|mkd|mkdir|rmd|rmdir|site|chmod|put|upload|write|send|create")

    // A new method on the interface or its implementation must be added here on purpose, and none may look like a write.
    @Test
    fun theTrophyFtpApiHasOnlyReadOperations() {
        val reads = setOf("list", "size", "read", "readRange", "readToFile")
        assertEquals(reads, TrophyFtp::class.java.declaredMethods.map { it.name }.toSet())
        val implemented = FtpTrophyFiles::class.java.declaredMethods
            .filter { !it.isSynthetic && !Modifier.isPrivate(it.modifiers) }.map { it.name }.toSet()
        assertEquals(reads, implemented)
        val every = (TrophyFtp::class.java.declaredMethods + FtpTrophyFiles::class.java.declaredMethods).map { it.name }
        assertEquals(emptyList<String>(), every.filter { writeLike.containsMatchIn(it) })
        // Nothing but the interface's own methods is reachable from outside either (Object's aside).
        assertEquals(reads, FtpTrophyFiles::class.java.methods.filter { it.declaringClass != Any::class.java }.map { it.name }.toSet())
    }

    // The Payloads page's client can write: the trophy sources never call it for that, not even inside a read or where no
    // fixture goes. Whatever it offers beyond the reads below counts as a write, an operation it gains later too.
    @Test
    fun theTrophySourcesNeverCallTheClientsWrites() {
        val sources = File("src/main").walk().filter { it.isFile && it.extension in setOf("kt", "java") }.toList()
        assertTrue("found the sources", sources.size >= 5)
        // One with a module's name after a "$" is internal to remoteplay: no source here can call it.
        val writes = FtpClient::class.java.methods.filter { it.declaringClass != Any::class.java && !it.isSynthetic && "$" !in it.name }.map { it.name }.toSet() -
            setOf("getGreeting", "list", "listAll", "size", "fetch", "fetchRange", "copyRange", "download")
        assertEquals(setOf("store", "delete", "upload", "rename", "makeDir", "removeDir", "removeFolderOrLink", "openToAll", "asking"), writes)
        val names = writes.joinToString("|")
        // Called on anything or on nothing (inside a with or a run), or passed on; `delete()` with nothing in it is a local file's.
        val call = Regex("""::($names)\b|\b($names)\s*\((?!\))""")
        assertEquals(emptyList<String>(), sources.filter { call.containsMatchIn(it.readText()) }.map { it.name })
        // The client itself is named in one file only, so no other can reach its writes.
        assertEquals(listOf("TrophyFtp.kt"), sources.filter { "FtpClient" in it.readText() }.map { it.name })
    }

    private val forbidden = setOf("STOR", "STOU", "APPE", "DELE", "RNFR", "RNTO", "MKD", "XMKD", "RMD", "XRMD", "SITE", "CHMOD")

    private fun ftp(server: FakeFtpServer) =
        FtpTrophyFiles(listOf(FtpClient(FtpClient.Config("127.0.0.1", server.port, connectTimeoutMs = 2_000, readTimeoutMs = 4_000))))

    private fun assertOnlyReads(server: FakeFtpServer) {
        val verbs = server.commands.map { it.substringBefore(' ').uppercase() }
        assertEquals(emptyList<String>(), verbs.filter { it in forbidden })
        // And nothing else unexpected: only login, listing, size and reads.
        assertEquals(emptySet<String>(), verbs.toSet() - setOf("USER", "PASS", "TYPE", "FEAT", "PASV", "CWD", "LIST", "MLSD", "SIZE", "REST", "RETR", "QUIT"))
        assertTrue("the read reached the server", "RETR" in verbs)
    }

    @Test
    fun aWholePs4ReadSendsNoWriteCommand() {
        FakeFtpServer(Fixtures.ps4Tree(Fixtures.ps4Database(tmp.root))).use { server ->
            val ftp = ftp(server)
            assertEquals(true, TrophyVault.trophiesReadable(ftp, isPs5 = false, ps5Enabled = false, payloadsFtpAnswers = true))
            val read = TrophyVault(ftp, tmp.newFolder(), isPs5 = false, ps5Enabled = false).read() as TrophyRead.Users
            val images = TrophyImages(ftp, isPs5 = false, ps5Enabled = false)
            for (game in read.users.single().games) {
                images.gameIcon(game.npCommId)
                game.trophies.forEach { images.trophyImage(game.npCommId, it.id) }
            }
            assertOnlyReads(server)
            assertTrue("REST" in server.commands.map { it.substringBefore(' ') }) // the TRP was read in parts
        }
    }

    @Test
    fun aWholePs5ReadSendsNoWriteCommand() {
        FakeFtpServer(Fixtures.ps5Tree()).use { server ->
            val ftp = ftp(server)
            assertEquals(true, TrophyVault.trophiesReadable(ftp, isPs5 = true, ps5Enabled = true, payloadsFtpAnswers = true))
            val vault = TrophyVault(ftp, tmp.root, isPs5 = true, ps5Enabled = true)
            val read = vault.read() as TrophyRead.Users
            assertEquals(1, read.users.single().games.size)
            val asked = server.commands.size
            vault.readAgain(read) // the other set is damaged
            assertTrue(server.commands.size > asked)
            val images = TrophyImages(ftp, isPs5 = true, ps5Enabled = true)
            images.gameIcon(Fixtures.SET)
            images.trophyImage(Fixtures.SET, 1)
            assertOnlyReads(server)
        }
    }

    // The recorder sees writes: the same server, sent a write by the Payloads client, records it.
    @Test
    fun theRecordingServerWouldSeeAWrite() {
        FakeFtpServer(ConsoleTree()).use { server ->
            runCatching { FtpClient(FtpClient.Config("127.0.0.1", server.port, connectTimeoutMs = 2_000, readTimeoutMs = 4_000)).delete("/data/x") }
            assertTrue(server.commands.any { it.startsWith("DELE") })
        }
    }
}
