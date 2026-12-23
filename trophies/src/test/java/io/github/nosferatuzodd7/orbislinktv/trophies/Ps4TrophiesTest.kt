// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpClient
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import io.github.nosferatuzodd7.orbislinktv.trophies.Fixtures.EARNED_AT
import io.github.nosferatuzodd7.orbislinktv.trophies.Fixtures.OTHER_SET
import io.github.nosferatuzodd7.orbislinktv.trophies.Fixtures.SET
import io.github.nosferatuzodd7.orbislinktv.trophies.Fixtures.USER
import io.github.nosferatuzodd7.orbislinktv.trophies.Fixtures.assertPng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException

/** The PS4 reader against made-up consoles: what it reads, the PC's grade mapping, and the temporary copy's lifetime. */
@RunWith(RobolectricTestRunner::class)
class Ps4TrophiesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val cache get() = tmp.root.resolve("cache").apply { mkdirs() }

    private fun vault(ftp: TrophyFtp) = TrophyVault(ftp, cache, isPs5 = false, ps5Enabled = false)

    @Test
    fun readsEachUsersGamesProgressAndTrophies() {
        val read = vault(MemoryFtp(Fixtures.ps4Tree(Fixtures.ps4Database(tmp.root)))).read() as TrophyRead.Users
        // PlayerTwo has no trophy_local.db, and "not-a-user" is not 8 hex digits: one user.
        val only = read.users.single()
        assertEquals(TrophyUser(USER, "PlayerOne"), only.user)
        // By name; the title with status 1 (removed) is not listed.
        assertEquals(listOf("Another Example", "Jogo de Exemplo"), only.games.map { it.name })
        val game = only.games.first { it.npCommId == SET }
        assertEquals(40, game.progress)
        assertEquals(GradeCount(earned = 1, total = 1), game.grades[Grade.GOLD])
        assertEquals(GradeCount(earned = 1, total = 2), game.grades[Grade.BRONZE])
        assertEquals(2, game.earned)
        assertEquals(5, game.total)
        // 1 platinum, 2 gold, 3 silver, any other value (4, 9) bronze.
        assertEquals(listOf(Grade.PLATINUM, Grade.GOLD, Grade.SILVER, Grade.BRONZE, Grade.BRONZE), game.trophies.map { it.grade })
        val gold = game.trophies[1]
        assertTrue(gold.earned)
        assertEquals(EARNED_AT, gold.earnedAtMs)
        assertEquals(EARNED_AT, game.trophies[3].earnedAtMs) // no offset: taken as UTC
        assertNull(game.trophies[0].earnedAtMs)
        assertTrue(game.trophies[4].hidden)
        assertFalse(game.trophies[3].hidden)
        assertEquals(1, only.games.first { it.npCommId == OTHER_SET }.trophies.size)
    }

    @Test
    fun theTemporaryCopyIsGoneAfterASuccessfulRead() {
        vault(MemoryFtp(Fixtures.ps4Tree(Fixtures.ps4Database(tmp.root)))).read()
        assertEquals(emptyList<String>(), cache.list()!!.toList())
    }

    @Test
    fun aDamagedDatabaseIsSkippedAndItsCopyIsGone() {
        val read = vault(MemoryFtp(Fixtures.ps4Tree("not an SQLite file at all".toByteArray()))).read() as TrophyRead.Users
        assertEquals(1, read.users.single().skipped)
        assertEquals(emptyList<TrophyGame>(), read.users.single().games)
        assertEquals(emptyList<String>(), cache.list()!!.toList())
    }

    // The console restarts halfway through sending trophy_local.db: a typed result, no exception, and no copy left.
    @Test
    fun aConsoleLostMidDownloadIsConsoleLostAndLeavesNoCopy() {
        val db = Fixtures.ps4Database(tmp.root)
        FakeFtpServer(Fixtures.ps4Tree(db), dropOnRetrOf = "/user/home/$USER/trophy/db/trophy_local.db").use { server ->
            val ftp = FtpTrophyFiles(listOf(FtpClient(FtpClient.Config("127.0.0.1", server.port, connectTimeoutMs = 2_000, readTimeoutMs = 3_000))))
            assertEquals(TrophyRead.ConsoleLost, vault(ftp).read())
        }
        assertEquals(emptyList<String>(), cache.list()!!.toList())
    }

    @Test
    fun aConsoleThatStopsAnsweringAtAnyStepIsConsoleLost() {
        val tree = Fixtures.ps4Tree(Fixtures.ps4Database(tmp.root))
        val calls = MemoryFtp(tree).also { vault(it).read() }.calls
        for (lostAfter in 0 until calls) {
            assertEquals("lost after $lostAfter calls", TrophyRead.ConsoleLost, vault(MemoryFtp(tree, lostAfter)).read())
            assertEquals(emptyList<String>(), cache.list()!!.toList())
        }
    }

    // A copy left by an app killed mid-read is account data on this device: the next read removes it.
    @Test
    fun aCopyLeftByAKilledAppIsRemoved() {
        val left = cache.resolve("trophies-123.db").apply { writeText("old") }
        val other = cache.resolve("something-else").apply { writeText("not ours") }
        vault(MemoryFtp(ConsoleTree().dir("/user/home"))).read()
        assertFalse(left.exists())
        assertTrue(other.exists())
    }

    @Test
    fun noRoomForTheCopyIsAnUnreadListNotALostConsole() {
        val ftp = MemoryFtp(Fixtures.ps4Tree(Fixtures.ps4Database(tmp.root)))
        val read = TrophyVault(ftp, tmp.root.resolve("no-such-folder"), isPs5 = false, ps5Enabled = false).read() as TrophyRead.Users
        assertEquals(listOf(1, 1), read.users.map { it.skipped })
        // A full disk while the copy is written (/dev/full: every write fails), over the real client.
        val full = File("/dev/full")
        assumeTrue(full.exists())
        FakeFtpServer(Fixtures.ps4Tree(ByteArray(1_000))).use { server ->
            val files = FtpTrophyFiles(listOf(FtpClient(FtpClient.Config("127.0.0.1", server.port, connectTimeoutMs = 2_000, readTimeoutMs = 3_000))))
            val e = assertThrows(IOException::class.java) { files.readToFile("/user/home/$USER/trophy/db/trophy_local.db", full, 4_096) }
            assertFalse("$e", e is FtpException)
        }
    }

    @Test
    fun aConsoleWithoutUsersReadsAsNone() {
        assertEquals(TrophyRead.Users(emptyList()), vault(MemoryFtp(ConsoleTree())).read())
    }

    @Test
    fun aUserNameThatDoesNotReadAsOneIsEmpty() {
        val tree = Fixtures.ps4Tree(Fixtures.ps4Database(tmp.root))
        tree.file("/user/home/$USER/username.dat", byteArrayOf('A'.code.toByte(), 0x07, 'B'.code.toByte()))
        assertEquals("", (vault(MemoryFtp(tree)).read() as TrophyRead.Users).users.single().user.name)
        tree.file("/user/home/$USER/username.dat", ByteArray(65) { 'x'.code.toByte() }) // over the PC's 64 bytes
        assertEquals("", (vault(MemoryFtp(tree)).read() as TrophyRead.Users).users.single().user.name)
    }

    @Test
    fun picturesComeFromTheLooseFilesElseFromTheTrpsPlainPngs() {
        val images = TrophyImages(MemoryFtp(Fixtures.ps4Tree(ByteArray(0))), isPs5 = false)
        assertPng("icon of Jogo de Exemplo", images.gameIcon(SET))
        assertPng("gold", images.trophyImage(SET, 1))
        assertEquals(TrophyPicture.None, images.trophyImage(SET, 2)) // neither loose nor in a TRP
        assertPng("icon from the TRP", images.gameIcon(OTHER_SET))
        assertPng("plain picture", images.trophyImage(OTHER_SET, 0))
        assertEquals(TrophyPicture.None, images.trophyImage(OTHER_SET, 1)) // a PNG, but flagged encrypted: never taken
        assertEquals(TrophyPicture.None, images.trophyImage(OTHER_SET, 2)) // flagged plain, but not a PNG
        assertEquals(TrophyPicture.None, images.gameIcon("../../etc")) // a set ID from the console is only used in its documented shape
    }

    @Test
    fun aConsoleLostWhileAskedAPictureIsConsoleLost() {
        for (lostAfter in 0..3) { // the loose file, the TRP's size, its header, its rows
            assertEquals(TrophyPicture.ConsoleLost, TrophyImages(MemoryFtp(Fixtures.ps4Tree(ByteArray(0)), lostAfter), isPs5 = false).gameIcon(OTHER_SET))
        }
    }
}
