// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun withNothingAnsweringOneKnownFolderNamesTheEnablerWithoutCaseAnythingElseIsHen() {
        assertEquals("GoldHEN", UnlockDetect.detect("220 ftp", dir("homebrew", "GOLDHEN", "pkg")).name)
        assertEquals("etaHEN", UnlockDetect.detect("220 ftp", dir("etahen")).name)
        assertEquals("nexHEN", UnlockDetect.detect("220 ftp", dir("nexHEN", "payloads")).name)
        assertEquals("HEN", UnlockDetect.detect("220 ftp", dir("GoldHEN2", "hen")).name)
        assertEquals(Unlock.Hen("nexHEN", null, folderOnly = true), UnlockDetect.detect("220 ftpsrv.elf", dir("nexHEN")))
        assertEquals(Unlock.Hen("HEN", null), UnlockDetect.detect("220 ftp", dir("homebrew")))
        // Answers FTP but /data could not be listed: some enabler, unnamed.
        assertEquals(Unlock.Hen("HEN", null), UnlockDetect.detect("220 ftp", null))
    }

    // The rule both apps follow, line by line: the installer that answers, the greeting or etaHEN's port, the folders.
    @Test
    fun whoAnswersDecidesNeverTheFoldersLeftBehind() {
        val ftpsrv = "220-Welcome to ftpsrv.elf running on pid 77"
        val goldhen = "220 GoldHEN v2.4b18 FTP Server"
        val etahen = "220 etaHEN 2.5B FTP"
        val both = dir("GoldHEN", "nexHEN")
        val ps5Both = dir("etaHEN", "nexHEN")
        fun told(installer: PackageInstaller?, greeting: String, data: List<FtpEntry>?, port: Int = 2121) = UnlockDetect.detect(greeting, data, port, installer)

        // 1. nexHEN's queue: before a greeting, and without another's version.
        val nexPs4 = PackageInstaller.NexhenPs4
        for (greeting in listOf(ftpsrv, goldhen, "")) for (data in listOf(both, dir("GoldHEN"), emptyList(), null)) {
            assertEquals(Unlock.Hen("nexHEN", null, installer = nexPs4), told(nexPs4, greeting, data))
        }
        assertEquals(Unlock.Hen("nexHEN", null, 1337, PackageInstaller.NexhenPs5), told(PackageInstaller.NexhenPs5, etahen, ps5Both, port = 1337))
        // 2. etaHEN's DPI v2.
        val dpi = PackageInstaller.EtahenDpi2
        assertEquals(Unlock.Hen("etaHEN", null, installer = dpi), told(dpi, ftpsrv, ps5Both))
        assertEquals(Unlock.Hen("etaHEN", "2.5B", 1337, dpi), told(dpi, etahen, dir("nexHEN"), port = 1337))
        // 3. Remote Package Installer: GoldHEN's with its greeting, or with its folder and no other's, else some enabler's.
        val rpi = PackageInstaller.Rpi
        assertEquals(Unlock.Hen("HEN", null, installer = rpi), told(rpi, "220 ftp", both))
        assertEquals(Unlock.Hen("GoldHEN", null, installer = rpi, folderOnly = true), told(rpi, "220 ftp", dir("GoldHEN")))
        assertEquals(Unlock.Hen("GoldHEN", "2.4b18", installer = rpi), told(rpi, goldhen, both))
        assertEquals(Unlock.Hen("GoldHEN", "2.4b18", installer = rpi), told(rpi, goldhen, emptyList()))
        assertEquals(Unlock.Hen("HEN", null, installer = rpi), told(rpi, "220 ftp", dir("nexHEN")))
        assertEquals(Unlock.Hen("HEN", null, installer = rpi), told(rpi, etahen, null))
        // 4. The greeting, or a PS5's 1337; the installer is silent.
        assertEquals(Unlock.Hen("GoldHEN", "2.4b18"), told(null, goldhen, both))
        assertEquals(Unlock.Hen("GoldHEN", "2.4b18"), told(null, goldhen, dir("nexHEN")))
        assertEquals(Unlock.Hen("GoldHEN", null), told(null, "220 GoldHEN FTP Server", both))
        assertEquals(Unlock.Hen("etaHEN", "2.5B"), told(null, etahen, ps5Both))
        assertEquals(Unlock.Hen("etaHEN", null, port = 1337, byPort = true), told(null, ftpsrv, ps5Both, port = 1337))
        assertEquals(Unlock.Hen("etaHEN", null, port = 1337, byPort = true), told(null, "220 ftp", dir("nexHEN"), port = 1337))
        // 5. The folders: one is a name, said to be by its folder; several or none, nobody knows.
        assertEquals(Unlock.Hen("GoldHEN", null, folderOnly = true), told(null, ftpsrv, dir("GoldHEN")))
        for (data in listOf(both, emptyList(), null)) assertEquals(Unlock.Hen("HEN", null), told(null, ftpsrv, data))
        for (data in listOf(ps5Both, dir("GoldHEN", "etaHEN", "nexHEN"))) assertEquals(Unlock.Hen("HEN", null, etahenLeft = true), told(null, ftpsrv, data))
        assertEquals(Unlock.Hen("etaHEN", null, folderOnly = true, etahenLeft = true), told(null, ftpsrv, dir("etaHEN")))
        // A file of that name is no folder; a link to one is.
        assertEquals(Unlock.Hen("GoldHEN", null, folderOnly = true), told(null, ftpsrv, listOf(FtpEntry("GoldHEN", "/data/GoldHEN", isSymlink = true), FtpEntry("nexHEN", "/data/nexHEN", size = 5))))
        // Words that are not a greeting's, or not the name's.
        for (greeting in listOf("530 GoldHEN says no", "GoldHEN", "220 MyGoldHENx", "220-ftpsrv.elf\n220 GoldHEN")) assertEquals(greeting, Unlock.Hen("HEN", null), told(null, greeting, both))
    }

    // Its FTP plugin has etaHEN's port and names nobody: its folder tells, on a PS5 only.
    @Test
    fun onionhenIsToldFromEtahenByItsFolderAndChangesNothingOnAPs4() {
        fun probed(console: Console, port: Int, data: List<FtpEntry>?, installer: PackageInstaller? = null) =
            UnlockProbe({ _, _ -> installer }) { _, at -> if (at == port) "220 Service is ready" to data else null }.probe(console)
        assertEquals(Unlock.Hen("OnionHEN", null, 1337, folderOnly = true, onionhenAlone = true), probed(ps5, 1337, dir("onionhen", "pkg")))
        assertEquals(Unlock.Hen("HEN", null, 1337, etahenLeft = true), probed(ps5, 1337, dir("etaHEN", "OnionHEN")))
        assertEquals(Unlock.Hen("etaHEN", null, 1337, byPort = true), probed(ps5, 1337, dir("etaHEN")))
        assertEquals(Unlock.Hen("etaHEN", null, 1337, maybeOnionhen = true, byPort = true), probed(ps5, 1337, null))
        assertEquals(Unlock.Hen("etaHEN", null, 1337, PackageInstaller.EtahenDpi2, maybeOnionhen = true), probed(ps5, 1337, dir("etaHEN", "OnionHEN"), PackageInstaller.EtahenDpi2))
        assertEquals(Unlock.Hen("GoldHEN", null, folderOnly = true), probed(ps4, 2121, dir("GoldHEN", "OnionHEN")))
        assertEquals(Unlock.Hen("GoldHEN", null, installer = PackageInstaller.Rpi, folderOnly = true), probed(ps4, 2121, dir("GoldHEN", "OnionHEN"), PackageInstaller.Rpi))
        assertEquals(Unlock.Hen("HEN", null), probed(ps4, 2121, dir("OnionHEN")))
    }

    @Test
    fun theInstallerIsAskedOnceBesideTheFtpServerAndItsFailureIsNoAnswer() {
        val asked = mutableListOf<String>()
        val both = dir("GoldHEN", "nexHEN")
        val found = UnlockProbe({ console, _ -> asked += console.address; PackageInstaller.NexhenPs4 }) { _, _ -> "220 ftp" to both }.probe(ps4)
        assertEquals(Unlock.Hen("nexHEN", null, installer = PackageInstaller.NexhenPs4), found)
        assertEquals(listOf(ps4.address), asked)
        assertEquals(Unlock.Hen("HEN", null), UnlockProbe({ _, _ -> throw StackOverflowError() }) { _, _ -> "220 ftp" to both }.probe(ps4))
        // The FTP server answers only once the installer has been asked: neither waits for the other.
        val installerAsked = java.util.concurrent.CountDownLatch(1)
        UnlockProbe({ _, _ -> installerAsked.countDown(); null }) { _, _ -> assertTrue(installerAsked.await(5, TimeUnit.SECONDS)); "220 ftp" to both }.probe(ps4)
    }

    /** Where Payloads, Trophies and NOVA's setup look. A port not found yet is not waited for long; the one that answered is, when the console pauses. */
    @Test
    fun aServerThatAnsweredIsWaitedForLongerThanAPortBeingTried() {
        fun tried(isPs5: Boolean) = UnlockProbe.servers("192.0.2.10", isPs5).map { it.config.port to it.connectMs }
        assertEquals(listOf(1337, 2121, 21, 2120).map { it to 1_200 }, tried(isPs5 = true))
        assertEquals(listOf(2121 to 10_000), tried(isPs5 = false))
        val ftp = MockFtp(mlsd = false)
        ftp.start()
        try {
            val found = UnlockProbe.servers("127.0.0.1", isPs5 = true).first().config
            val client = FtpClient(found.copy(port = ftp.port))
            runCatching { client.list("/data") }
            assertEquals(10_000, client.connectMs)
        } finally {
            ftp.close()
        }
    }

    /** All of a PS5's at once, so that those that swallow a connection add no wait to each other's; the first in order that answers counts. */
    @Test
    fun aPs5sPortsAreAskedAtOnceEtahensCountsFirstAndNothingAnsweringIsRemotePlayOnly() {
        val asked = CopyOnWriteArrayList<Int>()
        fun probed(console: Console, vararg answers: Int): Unlock {
            asked.clear()
            val all = CyclicBarrier(UnlockProbe.ports(console).size)
            return UnlockProbe { host, port ->
                assertEquals(console.address, host)
                asked += port
                all.await(5, TimeUnit.SECONDS)
                if (port in answers) "220 ftp" to dir("nexHEN") else null
            }.probe(console)
        }
        assertEquals(Unlock.Hen("nexHEN", null, folderOnly = true), probed(ps5, 2121))
        assertEquals(setOf(1337, 2121, 21, 2120), asked.toSet())
        for ((answers, port) in listOf(intArrayOf(1337, 2121, 21, 2120) to 1337, intArrayOf(2121, 21) to 2121, intArrayOf(21, 2120) to 21, intArrayOf(2120) to 2120)) assertEquals(port, (probed(ps5, *answers) as Unlock.Hen).port)
        assertEquals(4, asked.size)
        assertEquals(Unlock.RemotePlayOnly, probed(ps5))
        assertEquals(Unlock.Hen("nexHEN", null, folderOnly = true), probed(ps4, 2121))
        assertEquals(Unlock.RemotePlayOnly, probed(ps4))
        assertEquals(listOf(2121), asked)
    }

    // Its installer proves an enabler runs, whatever its FTP server does.
    @Test
    fun anInstallerThatAnswersWithoutTheFtpServerStillNamesTheEnabler() {
        fun alone(installer: PackageInstaller, console: Console) = UnlockProbe({ _, _ -> installer }) { _, _ -> null }.probe(console)
        assertEquals(Unlock.Hen("nexHEN", null, 2121, PackageInstaller.NexhenPs4, ftpSilent = true), alone(PackageInstaller.NexhenPs4, ps4))
        assertEquals(Unlock.Hen("HEN", null, 2121, PackageInstaller.Rpi, ftpSilent = true), alone(PackageInstaller.Rpi, ps4))
        assertEquals(Unlock.Hen("etaHEN", null, 1337, PackageInstaller.EtahenDpi2, ftpSilent = true, maybeOnionhen = true), alone(PackageInstaller.EtahenDpi2, ps5))
        assertEquals(Unlock.Hen("OnionHEN", null, 1337, ftpSilent = true), alone(PackageInstaller.OnionhenPage, ps5))
    }

    // A payload any of them may run: the name is the one there would be without it, and OnionHEN's where its page answers too.
    @Test
    fun prosperoManagerInstallsAndNamesNobody() {
        for (port in listOf(1337, 2121)) for (greeting in listOf("220 etaHEN FTP", "220 ftp")) {
            for (data in listOf(null, dir("etaHEN"), dir("nexHEN"), dir("OnionHEN"), dir("etaHEN", "OnionHEN"))) {
                val without = UnlockDetect.detect(greeting, data, port, ps5 = true)
                assertEquals(without.copy(installer = PackageInstaller.Prospero), UnlockDetect.detect(greeting, data, port, PackageInstaller.Prospero, ps5 = true))
            }
        }
        val onion = UnlockDetect.detect("220 ftp", dir("etaHEN", "OnionHEN"), 1337, PackageInstaller.ProsperoUnderOnionhen, ps5 = true)
        assertEquals("OnionHEN" to PackageInstaller.ProsperoUnderOnionhen, onion.name to onion.installer)
        fun alone(installer: PackageInstaller) = UnlockProbe({ _, _ -> installer }) { _, _ -> null }.probe(ps5)
        assertEquals(Unlock.Hen("HEN", null, 2121, PackageInstaller.Prospero, ftpSilent = true), alone(PackageInstaller.Prospero))
        assertEquals(Unlock.Hen("OnionHEN", null, 1337, PackageInstaller.ProsperoUnderOnionhen, ftpSilent = true), alone(PackageInstaller.ProsperoUnderOnionhen))
    }

    @Test
    fun whatIsKnownToRunIsNotWhatIsOnlyLikely() {
        fun sure(data: List<FtpEntry>?, port: Int = 2121, installer: PackageInstaller? = null, greeting: String = "220 ftp") = UnlockDetect.detect(greeting, data, port, installer, ps5 = true).sure
        for (port in listOf(2121, 1337)) assertTrue(sure(dir("etaHEN", "nexHEN"), port, PackageInstaller.NexhenPs5))
        assertTrue(sure(dir("etaHEN", "nexHEN"), 1337, PackageInstaller.EtahenDpi2))
        assertTrue(sure(null, greeting = "220 etaHEN FTP"))
        for (data in listOf(null, dir(), dir("etaHEN"), dir("etaHEN", "nexHEN"), dir("etaHEN", "OnionHEN"))) assertFalse(sure(data, 1337)) // the port alone
        for (data in listOf(null, dir("etaHEN"), dir("nexHEN"), dir("etaHEN", "nexHEN"))) assertFalse(sure(data)) // the folders alone
    }

    @Test
    fun theClientKeepsTheGreetingItReads() {
        val s = MockFtp(mlsd = false).also { server = it; it.start() }
        s.dir("/data", listOf(MockFtp.Node("GoldHEN", isDir = true)))
        val client = FtpClient(FtpClient.Config(host = "127.0.0.1", port = s.port, connectTimeoutMs = 2_000, readTimeoutMs = 4_000))
        assertNull(client.greeting)
        assertEquals("GoldHEN", UnlockDetect.detect("220 ftp", client.list("/data/")).name)
        assertEquals("220 Mock FTP Server", client.greeting)
    }
}
