// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.AutoStart
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.Kind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The menu's decisions: load, confirm, cancel, and the "not supported" reports. No console address leaves here. */
@OptIn(ExperimentalCoroutinesApi::class)
class PayloadsCoordinatorTest {
    private val host = "198.51.100.11"

    private fun transportWithOnePs5Payload(): FakeTransport = FakeTransport().apply {
        dir("/data/etaHEN/payloads", FtpEntry("etahen.elf", "/data/etaHEN/payloads/etahen.elf", 64))
        dir("/data/etaHEN/plugins")
        dir("/data/ps5_autoloader", FtpEntry("kstuff.elf", "/data/ps5_autoloader/kstuff.elf", 32))
        text("/data/ps5_autoloader/autoload.txt", "")
        dir("/data/pldmgr/payloads")
        files["/data/etaHEN/payloads/etahen.elf"] = ByteArray(64)
        files["/data/ps5_autoloader/kstuff.elf"] = ByteArray(32)
    }

    private fun coordinator(t: FakeTransport, loaderOk: Boolean): Pair<PayloadsCoordinator, FakeLoader> {
        val loader = FakeLoader(loaderOk)
        val engine = PayloadsEngine(Kind.PS5, host, t, loader)
        return PayloadsCoordinator(engine, { true }, blocking = UnconfinedTestDispatcher()) to loader
    }

    @Test
    fun refreshLoadsTheListOfPayloads() = runTest {
        val (c, _) = coordinator(transportWithOnePs5Payload(), loaderOk = true)
        c.refresh()
        val state = c.state.value
        assertTrue(state is PayloadsState.Ready)
        assertTrue((state as PayloadsState.Ready).items.any { it.name == "etahen.elf" })
    }

    // Regression (seen on a PS4 with its FTP server off): every folder failed and the menu said "no payloads".
    @Test
    fun noFolderAnsweringIsAnErrorNotAnEmptyList() = runTest {
        val t = FakeTransport()
        PayloadLayout.folders(Kind.PS5).forEach { t.unreachable += it.path }
        val (c, _) = coordinator(t, loaderOk = true)
        c.refresh()
        assertEquals(PayloadsState.Error, c.state.value)
    }

    @Test
    fun cancellingAConfirmationSendsNothing() = runTest {
        val t = transportWithOnePs5Payload()
        val (c, loader) = coordinator(t, loaderOk = true)
        c.refresh()
        val item = (c.state.value as PayloadsState.Ready).items.first { it.name == "etahen.elf" }
        c.askExecute(item)
        assertTrue(c.pending.value is PendingAction.Execute)
        c.cancel()
        assertNull(c.pending.value)
        assertTrue(loader.sends.isEmpty())
        assertFalse(t.fetched.contains(item.path)) // the payload itself was never fetched
    }

    @Test
    fun confirmingAnExecuteFetchesAndSendsOnce() = runTest {
        val t = transportWithOnePs5Payload()
        val (c, loader) = coordinator(t, loaderOk = true)
        c.refresh()
        val item = (c.state.value as PayloadsState.Ready).items.first { it.name == "etahen.elf" }
        c.askExecute(item)
        val outcome = c.confirm()
        assertEquals(PayloadOutcome.Executed("etahen.elf"), outcome)
        assertEquals(1, loader.sends.size)
        assertNull(c.pending.value)
        // A second confirm after the first consumed the action does nothing.
        assertNull(c.confirm())
        assertEquals(1, loader.sends.size)
    }

    @Test
    fun nothingConfirmedIsDoneOnAnotherConsoleThatHasTheAddress() = runTest {
        val t = transportWithOnePs5Payload()
        val loader = FakeLoader(true)
        val c = PayloadsCoordinator(PayloadsEngine(Kind.PS5, host, t, loader), { false }, UnconfinedTestDispatcher())
        c.refresh()
        val item = (c.state.value as PayloadsState.Ready).items.first { it.name == "etahen.elf" }
        val files = t.files.keys.toSet()
        c.askExecute(item)
        assertEquals(PayloadOutcome.NoAnswer("etahen.elf"), c.confirm())
        c.askBoot(item, true)
        assertEquals(PayloadOutcome.NoAnswer("etahen.elf"), c.confirm())
        assertNull(c.pending.value)
        assertEquals(0 to files, loader.sends.size to t.files.keys)
    }

    // The file takes a while to read: the yes from before that is not one for the send.
    @Test
    fun aConsoleSilentAtTheVeryLastGetsNoPayloadAndKeepsItsBootList() = runTest {
        val t = transportWithOnePs5Payload()
        val loader = FakeLoader(true)
        var silent = false
        val c = PayloadsCoordinator(PayloadsEngine(Kind.PS5, host, t, loader, isStill = { !silent }), { true }, UnconfinedTestDispatcher())
        c.refresh()
        fun item(name: String) = (c.state.value as PayloadsState.Ready).items.first { it.name == name }
        silent = true
        c.askExecute(item("etahen.elf"))
        assertEquals(PayloadOutcome.NoAnswer("etahen.elf") to 0, c.confirm() to loader.sends.size)
        val before = t.files.mapValues { it.value.decodeToString() }
        for (name in listOf("etahen.elf", "kstuff.elf")) { // a marker beside it, and a list
            c.askBoot(item(name), true)
            assertEquals(PayloadOutcome.BootFailed(name) to before, c.confirm() to t.files.mapValues { it.value.decodeToString() })
        }
    }

    // An open page kept GoldHEN's port for a console that restarted under nexHEN, and the other way round.
    @Test
    fun runAsksAgainWhichJailbreakAnswersAndUsesItsPort() = runTest {
        for ((before, now, port) in listOf(Triple("GoldHEN", "nexHEN", 9021), Triple("nexHEN", "GoldHEN", 9090))) {
            var answers: String? = before
            val loader = FakeLoader(true)
            val c = PayloadsCoordinator(PayloadsEngine(Kind.PS4, host, ps4WithBothFolders(), loader), { true }, UnconfinedTestDispatcher()) { answers }
            c.refresh()
            c.askExecute((c.state.value as PayloadsState.Ready).items.single())
            answers = now
            assertEquals(PayloadOutcome.Executed("x.elf"), c.confirm())
            assertEquals(listOf(port), loader.sends.map { it.port })
            assertEquals(port, (c.state.value as PayloadsState.Ready).items.single().port) // the page follows too
        }
    }

    // etaHEN serves FTP on 1337 and nexHEN on 2121: an open page kept the port of the one that ran before.
    @Test
    fun runFollowsAPs5ThatRestartedUnderTheOtherJailbreak() = runTest {
        for ((before, now) in listOf("etaHEN" to "nexHEN", "nexHEN" to "etaHEN")) {
            var answers: String? = before
            val servers = listOf("etaHEN", "nexHEN").associateWith { withEveryFolder(Kind.PS5, "/data/ps5_autoloader").apply { gone = it != before } }
            val loader = FakeLoader(true)
            val engine = PayloadsEngine(Kind.PS5, host, FirstAnsweringTransport(servers.values.toList()), loader)
            val c = PayloadsCoordinator(engine, { true }, UnconfinedTestDispatcher()) { answers }
            c.refresh()
            c.askExecute((c.state.value as PayloadsState.Ready).items.single())
            answers = now
            servers.forEach { (name, server) -> server.gone = name != now }
            assertEquals(PayloadOutcome.Executed("x.elf"), c.confirm())
            assertEquals(listOf(9021), loader.sends.map { it.port })
            assertTrue(c.state.value is PayloadsState.Ready)
        }
    }

    @Test
    fun runSendsNothingWhenTheConsoleRestartedWithoutTheFile() = runTest {
        var answers: String? = "GoldHEN"
        val t = ps4WithBothFolders()
        val loader = FakeLoader(true)
        val c = PayloadsCoordinator(PayloadsEngine(Kind.PS4, host, t, loader), { true }, UnconfinedTestDispatcher()) { answers }
        c.refresh()
        c.askExecute((c.state.value as PayloadsState.Ready).items.single())
        answers = "nexHEN"
        t.dir("/data/payloads")
        assertEquals(PayloadOutcome.ExecuteFailed("x.elf"), c.confirm())
        assertTrue(loader.sends.isEmpty())
    }

    private fun ps4WithBothFolders() = withEveryFolder(Kind.PS4)

    private fun withEveryFolder(kind: Kind, home: String = "/data/payloads") = FakeTransport().apply {
        PayloadLayout.folders(kind).forEach { dir(it.path) }
        dir(home, FtpEntry("x.elf", "$home/x.elf", 5))
        files["$home/x.elf"] = ByteArray(5)
    }

    @Test
    fun aLoaderThatDoesNotAnswerReportsNotSupported() = runTest {
        val t = transportWithOnePs5Payload()
        val (c, _) = coordinator(t, loaderOk = false)
        c.refresh()
        val item = (c.state.value as PayloadsState.Ready).items.first { it.name == "etahen.elf" }
        c.askExecute(item)
        // The message names the port that did not answer, so the user knows which loader to start.
        assertEquals(PayloadOutcome.ExecuteNotSupported("etahen.elf", 9021), c.confirm())
    }

    @Test
    fun confirmingBootThroughAMarkerChangesItAndRefreshesTheList() = runTest {
        val t = transportWithOnePs5Payload()
        val (c, _) = coordinator(t, loaderOk = true)
        c.refresh()
        val item = (c.state.value as PayloadsState.Ready).items.first { it.name == "etahen.elf" }
        assertEquals(AutoStart.MARKER, item.bootMechanism)
        c.askBoot(item, on = true)
        assertEquals(PayloadOutcome.BootChanged("etahen.elf", true), c.confirm())
        assertTrue(t.stored.containsKey("/data/etaHEN/payloads/etahen.elf.auto_start"))
        // The list was re-read, so the item now shows as booting.
        assertTrue((c.state.value as PayloadsState.Ready).items.first { it.name == "etahen.elf" }.onBoot)
    }

    // Regression: the page kept saying "off" while the console started the file.
    @Test
    fun aBootChangeThatFailedShowsWhatTheConsoleHasNow() = runTest {
        val t = transportWithOnePs5Payload().apply { mutesStore = true }
        val (c, _) = coordinator(t, loaderOk = true)
        c.refresh()
        fun item() = (c.state.value as PayloadsState.Ready).items.first { it.name == "etahen.elf" }
        c.askBoot(item(), on = true)
        assertEquals(PayloadOutcome.BootFailed("etahen.elf"), c.confirm())
        assertTrue(item().onBoot)
    }

    @Test
    fun bootIsReportedNotSupportedForAFolderWithoutAMechanism() = runTest {
        val t = transportWithOnePs5Payload()
        val (c, _) = coordinator(t, loaderOk = true)
        val noBoot = PayloadItem(
            name = "x.elf", path = "/x.elf", folderId = "f", size = 1, version = "", description = "", source = "",
            port = 9021, critical = false, bootMechanism = AutoStart.NONE, configPath = "", onBoot = false,
        )
        c.askBoot(noBoot, on = true)
        assertEquals(PayloadOutcome.BootNotSupported("x.elf"), c.confirm())
    }
}
