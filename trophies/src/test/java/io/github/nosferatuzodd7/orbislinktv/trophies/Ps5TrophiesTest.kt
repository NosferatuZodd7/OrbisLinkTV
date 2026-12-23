// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpClient
import io.github.nosferatuzodd7.orbislinktv.trophies.Fixtures.EARNED_AT
import io.github.nosferatuzodd7.orbislinktv.trophies.Fixtures.SET
import io.github.nosferatuzodd7.orbislinktv.trophies.Fixtures.USER
import io.github.nosferatuzodd7.orbislinktv.trophies.Fixtures.assertPng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The PS5 reader (test builds only) against a made-up PS5, and its gate. */
@RunWith(RobolectricTestRunner::class)
class Ps5TrophiesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun vault(ftp: TrophyFtp, enabled: Boolean = true, language: String = "pt-PT") =
        TrophyVault(ftp, tmp.root, isPs5 = true, ps5Enabled = enabled, language = language)

    @Test
    fun readsPs5GamesFromTheSetsAndTheUsersProgress() {
        val read = vault(MemoryFtp(Fixtures.ps5Tree())).read() as TrophyRead.Users
        val only = read.users.single() // PlayerTwo played nothing
        assertEquals(TrophyUser(USER, "PlayerOne"), only.user)
        assertEquals(1, only.skipped) // the other set's TRPTITLE.DAT fails its SHA-256
        assertEquals(Unsupported.PS4_GAMES_ON_PS5, only.notSupported)
        val game = only.games.single()
        assertEquals(SET, game.npCommId)
        assertEquals("PPSA00000", game.titleId) // from npbind.dat
        assertEquals("Jogo de Exemplo", game.name) // tropmeta_pt-PT.json
        assertEquals(listOf("Platina", "Ouro", "Segredo"), game.trophies.map { it.name })
        assertEquals(listOf(Grade.PLATINUM, Grade.GOLD, Grade.BRONZE), game.trophies.map { it.grade })
        assertEquals(listOf(false, true, true), game.trophies.map { it.earned })
        assertEquals(EARNED_AT, game.trophies[1].earnedAtMs)
        assertNull(game.trophies[2].earnedAtMs) // earned, no time set
        assertTrue(game.trophies[2].hidden)
        assertEquals(GradeCount(1, 1), game.grades[Grade.GOLD])
        assertEquals(GradeCount(0, 1), game.grades[Grade.PLATINUM])
        assertEquals(66, game.progress)
    }

    @Test
    fun aDamagedSetIsSkippedNotThrown() {
        val conf = "${TrophyVault.PS5_CONF}/$SET/TROPHY.UCP"
        for (bad in listOf(ByteArray(0), ByteArray(200), Fixtures.ucp("tropconf.json" to "{not json".toByteArray()))) {
            val read = vault(MemoryFtp(Fixtures.ps5Tree().file(conf, bad))).read() as TrophyRead.Users
            assertEquals(2, read.users.single().skipped)
        }
    }

    @Test
    fun aLanguageTheSetDoesNotHaveFallsBackToEnglish() {
        val read = vault(MemoryFtp(Fixtures.ps5Tree()), language = "ja-JP").read() as TrophyRead.Users
        assertEquals("Example Game", read.users.single().games.single().name)
    }

    // PS4 games on a PS5: said to be there and not supported, their sealed image never asked for.
    @Test
    fun aUserWithOnlyPs4GamesIsNotSupportedAndNothingOfThemIsRead() {
        val games = "/user/home/$USER/trophy/data/sce_trop"
        val tree = ConsoleTree().file("$games/trophy.img", ByteArray(64)).file("$games/sealedkey", ByteArray(96))
        FakeFtpServer(tree).use { server ->
            val ftp = FtpTrophyFiles(listOf(FtpClient(FtpClient.Config("127.0.0.1", server.port, connectTimeoutMs = 2_000, readTimeoutMs = 4_000))))
            val only = (vault(ftp).read() as TrophyRead.Users).users.single()
            assertEquals(Unsupported.PS4_GAMES_ON_PS5, only.notSupported)
            assertEquals(emptyList<TrophyGame>(), only.games)
            assertEquals(emptyList<String>(), server.commands.filter { "trophy.img" in it || "sealedkey" in it })
        }
    }

    // The gate: without the test-build flag a PS5 is "not supported in this build" and nothing is asked of it.
    @Test
    fun aBuildWithoutThePs5ReaderAsksThePs5Nothing() {
        val ftp = MemoryFtp(Fixtures.ps5Tree())
        assertEquals(TrophyRead.NotSupported(Unsupported.PS5_NOT_IN_THIS_BUILD), vault(ftp, enabled = false).read())
        assertEquals(0, ftp.calls)
        assertEquals(false, TrophyVault.trophiesReadable(ftp, isPs5 = true, ps5Enabled = false, payloadsFtpAnswers = true))
        assertEquals(0, ftp.calls)
    }

    @Test
    fun aConsoleThatStopsAnsweringAtAnyStepIsConsoleLost() {
        val calls = MemoryFtp(Fixtures.ps5Tree()).also { vault(it).read() }.calls
        for (lostAfter in 0 until calls) {
            assertEquals("lost after $lostAfter calls", TrophyRead.ConsoleLost, vault(MemoryFtp(Fixtures.ps5Tree(), lostAfter)).read())
        }
    }

    @Test
    fun aSetWhoseTextsAreOverTheLimitOrComeShortIsSkipped() {
        val conf = Fixtures.tropconf("0000" to "B").toByteArray()
        fun tree(config: ByteArray) = ConsoleTree()
            .file("/user/home/$USER/trophy2/nobackup/data/$SET/TRPTITLE.DAT", Fixtures.trpTitle(emptyMap(), 1))
            .file("/user/trophy2/nobackup/conf/$SET/TROPHY.UCP", Fixtures.ucp("tropconf.json" to config))
        fun read(ftp: TrophyFtp) = (vault(ftp).read() as TrophyRead.Users).users.single().let { it.games.size to it.skipped }
        assertEquals(1 to 0, read(MemoryFtp(tree(conf))))
        assertEquals(0 to 1, read(MemoryFtp(tree(conf + ByteArray(Ps5Trophies.MAX_JSON) { ' '.code.toByte() }))))
        assertEquals(0 to 1, read(ShortData(MemoryFtp(tree(conf + " ".toByteArray()))))) // still valid JSON, one byte short
    }

    @Test
    fun eachStepSaysTheUserAndTheGameByNumber() {
        val steps = mutableListOf<TrophyStep>()
        vault(MemoryFtp(Fixtures.ps5Tree())).read { steps += it }
        assertEquals(listOf(TrophyStep(1, 2), TrophyStep(1, 2, 1, 2), TrophyStep(1, 2, 2, 2), TrophyStep(2, 2)), steps)
    }

    @Test
    fun withoutThePs5SwitchNoPictureIsAskedFor() {
        val ftp = MemoryFtp(Fixtures.ps5Tree())
        val images = TrophyImages(ftp, isPs5 = true, ps5Enabled = false)
        assertEquals(TrophyPicture.None, images.gameIcon(SET))
        assertEquals(TrophyPicture.None, images.trophyImage(SET, 1))
        assertEquals(0, ftp.calls)
    }

    @Test
    fun picturesComeFromTheUcp() {
        val images = TrophyImages(MemoryFtp(Fixtures.ps5Tree()), isPs5 = true, ps5Enabled = true, language = "pt-PT")
        assertPng("ps5 icon", images.gameIcon(SET)) // no icon0_pt-PT.png: the en-US one
        assertPng("ps5 gold", images.trophyImage(SET, 1))
        assertEquals(TrophyPicture.None, images.trophyImage(SET, 0))
    }
}
