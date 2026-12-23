// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The enabler from the FTP greeting and /data, as OrbisLink on the PC tells it; a fake FTP, example addresses only. */
class UnlockTest {
    private val ps4 = Console("A1B2C3D4E5F6", "PS4", "192.0.2.10", ConsoleState.Ready, isPs5 = false, systemVersion = "09000000")
    private val ps5 = ps4.copy(address = "192.0.2.24", isPs5 = true)
    private var server: MockFtp? = null

    @After fun tearDown() = server?.close() ?: Unit

    private fun dir(vararg names: String) = names.map { FtpEntry(it, "/data/$it", isDirectory = true) }

    @Test
    fun theVersionIsWhatTheGreetingSaysRightAfterTheName() {
        assertEquals("2.4b18", UnlockDetect.versionInGreeting("220 GoldHEN v2.4b18 FTP Server", "GoldHEN"))
        assertEquals("2.5B", UnlockDetect.versionInGreeting("220-goldhen_2.5B.", "GoldHEN"))
        assertEquals("1.9", UnlockDetect.versionInGreeting("220 etaHEN: V1.9 ready", "etaHEN"))
        assertNull(UnlockDetect.versionInGreeting("220 GoldHEN FTP Server", "GoldHEN")) // no number
        assertNull(UnlockDetect.versionInGreeting("220 GoldHEN v2 ready", "GoldHEN")) // no dot
        assertNull(UnlockDetect.versionInGreeting("220 ftpsrv.elf", "etaHEN")) // not named
        assertNull(UnlockDetect.versionInGreeting("220 GoldHEN v2.4", ""))
    }

    @Test
    fun theEnablerIsItsFolderInDataWithoutCaseAnythingElseIsHen() {
        assertEquals("GoldHEN", UnlockDetect.henFolder(dir("homebrew", "GOLDHEN", "pkg")))
        assertEquals("etaHEN", UnlockDetect.henFolder(dir("etahen")))
        assertEquals("nexHEN", UnlockDetect.henFolder(dir("nexHEN", "payloads")))
        assertNull(UnlockDetect.henFolder(dir("GoldHEN2", "hen")))
        assertEquals(Unlock.Hen("GoldHEN", "2.4b18"), UnlockDetect.detect("220 GoldHEN v2.4b18", dir("GoldHEN")))
        assertEquals(Unlock.Hen("nexHEN", null), UnlockDetect.detect("220 ftpsrv.elf", dir("nexHEN")))
        assertEquals(Unlock.Hen("HEN", null), UnlockDetect.detect("220 GoldHEN v2.4b18", dir("homebrew")))
        // Answers FTP but /data could not be listed: some enabler, unnamed.
        assertEquals(Unlock.Hen("HEN", null), UnlockDetect.detect("220 GoldHEN v2.4b18", null))
    }

    // The Store chooses the package installer by these: the port that answered, and whether the name is certain.
    @Test
    fun theUnlockKeepsItsPortAndSaysWhenSeveralEnablersLeftFolders() {
        assertEquals(Unlock.Hen("etaHEN", null, port = 1337), UnlockProbe { _, _ -> "220 ftp" to dir("etaHEN") }.probe(ps5))
        assertEquals(Unlock.Hen("etaHEN", null, port = 1337, several = true), UnlockProbe { _, _ -> "220 ftp" to dir("etaHEN", "nexHEN") }.probe(ps5))
    }

    @Test
    fun aPs5AsksEtahensPortFirstThenNexhensAndNothingAnsweringIsRemotePlayOnly() {
        val asked = mutableListOf<Int>()
        val nexhen = UnlockProbe { host, port ->
            assertEquals("192.0.2.24", host)
            asked += port
            if (port == 2121) "220 ftpsrv.elf" to dir("nexHEN") else null
        }
        assertEquals(Unlock.Hen("nexHEN", null), nexhen.probe(ps5))
        assertEquals(listOf(1337, 2121), asked)

        asked.clear()
        assertEquals(Unlock.Hen("GoldHEN", "2.4b18"), UnlockProbe { _, port -> asked += port; "220 GoldHEN v2.4b18" to dir("GoldHEN") }.probe(ps4))
        assertEquals(listOf(2121), asked)

        assertEquals(Unlock.RemotePlayOnly, UnlockProbe { _, _ -> null }.probe(ps5))
    }

    @Test
    fun theClientKeepsTheGreetingItReads() {
        val s = MockFtp(mlsd = false).also { server = it; it.start() }
        s.dir("/data", listOf(MockFtp.Node("GoldHEN", isDir = true)))
        val client = FtpClient(FtpClient.Config(host = "127.0.0.1", port = s.port, connectTimeoutMs = 2_000, readTimeoutMs = 4_000))
        assertNull(client.greeting)
        assertEquals("GoldHEN", UnlockDetect.henFolder(client.list("/data/")))
        assertEquals("220 Mock FTP Server", client.greeting)
    }
}
