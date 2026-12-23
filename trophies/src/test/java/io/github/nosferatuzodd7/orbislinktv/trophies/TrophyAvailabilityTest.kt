// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** When a console's card offers "Trophies": the Payloads page's FTP answering, then the trophy folder there. */
@RunWith(RobolectricTestRunner::class)
class TrophyAvailabilityTest {
    @get:Rule val tmp = TemporaryFolder()

    // NOVA alone (the console unlocked, but no FTP answering) is not enough, and nothing is sent to find out.
    @Test
    fun withoutThePayloadsFtpAnsweringTheAnswerIsNoAndNothingIsSent() {
        val ftp = MemoryFtp(Fixtures.ps4Tree(Fixtures.ps4Database(tmp.root)))
        assertFalse(TrophyVault.trophiesReadable(ftp, isPs5 = false, ps5Enabled = true, payloadsFtpAnswers = false))
        assertFalse(TrophyVault.trophiesReadable(ftp, isPs5 = true, ps5Enabled = true, payloadsFtpAnswers = false))
        assertEquals(0, ftp.calls)
    }

    @Test
    fun onlyThePortsThePayloadsPageUsesAreAsked() {
        assertEquals(listOf(2121), FtpTrophyFiles.ports(isPs5 = false))
        assertEquals(listOf(1337, 2121), FtpTrophyFiles.ports(isPs5 = true))
    }

    @Test
    fun aPs4IsReadableWhenAUserHasATrophyList() {
        assertTrue(TrophyVault.trophiesReadable(MemoryFtp(Fixtures.ps4Tree(ByteArray(1))), isPs5 = false, ps5Enabled = false, payloadsFtpAnswers = true))
        val none = ConsoleTree().file("/user/home/00000001/username.dat", Fixtures.name("PlayerOne"))
        assertFalse(TrophyVault.trophiesReadable(MemoryFtp(none), isPs5 = false, ps5Enabled = false, payloadsFtpAnswers = true))
    }

    @Test
    fun aPs5IsReadableInATestBuildWhenItHasASet() {
        assertTrue(TrophyVault.trophiesReadable(MemoryFtp(Fixtures.ps5Tree()), isPs5 = true, ps5Enabled = true, payloadsFtpAnswers = true))
        assertFalse(TrophyVault.trophiesReadable(MemoryFtp(Fixtures.ps5Tree()), isPs5 = true, ps5Enabled = false, payloadsFtpAnswers = true))
        val ps4GamesOnly = ConsoleTree().dir("/user/home/00000001/trophy/data/sce_trop").dir(TrophyVault.PS5_CONF)
        assertFalse(TrophyVault.trophiesReadable(MemoryFtp(ps4GamesOnly), isPs5 = true, ps5Enabled = true, payloadsFtpAnswers = true))
    }

    @Test
    fun aConsoleThatStopsAnsweringIsNotReadableAndNothingIsThrown() {
        val tree = Fixtures.ps4Tree(ByteArray(1))
        for (lostAfter in 0..1) { // the users, then the first one's list
            assertFalse(TrophyVault.trophiesReadable(MemoryFtp(tree, lostAfter), isPs5 = false, ps5Enabled = false, payloadsFtpAnswers = true))
        }
        assertFalse(TrophyVault.trophiesReadable(MemoryFtp(Fixtures.ps5Tree(), 0), isPs5 = true, ps5Enabled = true, payloadsFtpAnswers = true))
    }
}
