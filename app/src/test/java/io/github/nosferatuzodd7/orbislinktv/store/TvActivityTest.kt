// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.ConsoleFiles
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpClient
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps4
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What this TV says of its own jobs in its activity file on the console. Jobs on real threads, a console's disk in memory. */
@RunWith(RobolectricTestRunner::class)
class TvActivityTest {
    @get:Rule val temp = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.Default)
    @Volatile private var clock = 0L
    @Volatile private var still: (sure: Boolean) -> Boolean = { true }
    private val jobs = StoreJobs(scope, { _, sure -> still(sure) }, now = { clock })
    private val console = FakeConsole()
    private val own = "0a1b2c3d"
    private val file = "/data/orbislink/activity/$own.json"
    private val web = FakeStoreWeb()
    private var unlock = Unlock.Hen("etaHEN", null, installer = PackageInstaller.EtahenDpi2)
    private val tools by lazy { OfficialTools(temp.root, web.downloader, enabled = true) }

    /** Each file as it took its name, and whatever else a test does with a call. */
    private val written = CopyOnWriteArrayList<ConsoleActivity>()
    @Volatile private var loses: (String) -> Boolean = { false }

    init {
        console.loses = { call -> loses(call).also { if (!it && call.startsWith("rename") && call.endsWith(" $file")) written += read(file.removeSuffix("json") + "new") } }
    }

    @After fun tearDown() = scope.cancel()

    private fun read(path: String) = ConsoleActivity.read(own, console.files.getValue(path)) as ConsoleActivity
    private fun until(what: () -> Boolean) { val end = System.nanoTime() + 10_000_000_000; while (!what()) { assertTrue("$written", System.nanoTime() < end); Thread.sleep(5) } }
    private fun ended(withinMs: Long = 10_000): StoreJob = runBlocking { withTimeout(withinMs) { jobs.state.first { it != null && it !is StoreJob.Running }!! } }.also { jobs.taken(Ps5) }
    private fun states() = written.map { (it.jobs + it.history.take(1)).first().state }

    private var installing = { "7" }
    private val store by lazy {
        web.body("${PackageStore.BASE}/store.db", "SQLite format 3\u0000").body("https://api.pkg-zone.com/x", "\u007FCNT and the rest")
        ConsoleStore(
            Ps5.copy(address = "127.0.0.1"), unlock, jobs, temp.root, own, { console }, web.downloader, web.downloader,
            packages = PackageStore(temp.root, web.downloader) { listOf(mapOf("id" to "LAPY00000", "name" to "Jogo de Exemplo", "package" to "https://api.pkg-zone.com/x", "pv" to "ps5")) },
            answering = { PackageInstaller.EtahenDpi2 },
            installer = {
                object : Installer(ConsoleHttp("127.0.0.1", 1), StoreFailure.DpiOff) {
                    override val takesPath = true
                    override val stops = true
                    override fun check() = Unit
                    override fun install(target: String) = installing()
                    override fun progress(task: String) = InstallStep(false)
                    override fun stop(task: String) = false
                }
            },
        )
    }

    /** A job said as an app's install. */
    private fun start(name: String = "Jogo de Exemplo", titleId: String = "PPSA99999", paths: List<String> = emptyList(), work: (JobControl) -> StoreOutcome) = assertTrue(
        jobs.start(Ps5, name, said = StoreJobs.Said(jobs.activity(Ps5, 1337, own) { console }) { ActivityJob(it, "store_app", "tv", "waiting", name, titleId, paths = paths) }, work = work),
    )

    private val done = StoreOutcome(R.string.hbstore_installed)

    @Test
    fun aJobIsSaidBeforeItsFirstStepThenAtEachChangeAndEveryTenSecondsAndAtItsEnd() {
        start { control ->
            assertEquals(listOf("waiting"), states())
            console.makeDir("/data/homebrew")
            control.at(Stage.Sending, 1, 10)
            until { written.size == 2 }
            clock += 300
            control.at(Stage.Sending, 5, 10)
            Thread.sleep(1_200)
            assertEquals(2, written.size) // how far it is, is no change
            clock += 10_000
            until { written.size == 3 }
            control.at(Stage.Repairing, stoppable = false)
            until { written.size == 4 }
            control.at(Stage.Removing, stoppable = false)
            until { written.size == 5 }
            done
        }
        assertTrue(ended() is StoreJob.Done)
        until { written.size == 6 }
        assertEquals(listOf("waiting", "sending", "sending", "installing", "removing", "done"), states())
        assertEquals(listOf(-1 to -1L, 10 to 10L, 50 to 10L, -1 to -1L, -1 to -1L), written.take(5).map { it.jobs.single().percent to it.jobs.single().bytes })
        assertEquals((1L..6L).toList(), written.map { it.count })
        assertEquals(1, written.map { it.run to (it.jobs + it.history).single().id }.distinct().size)
        assertEquals(emptyList<ActivityJob>(), written.last().jobs)
        clock += 60_000
        Thread.sleep(1_200)
        assertEquals(6, written.size) // and then it is quiet
    }

    @Test
    fun howAJobEndedIsSaidInTheTablesWords() {
        fun end(work: (JobControl) -> StoreOutcome): String {
            written.clear()
            start(work = work)
            ended()
            until { written.lastOrNull()?.jobs?.isEmpty() == true }
            return written.last().history.first().state
        }
        assertEquals("done", end { done })
        assertEquals("failed", end { throw StoreException(StoreFailure.NoSpace) })
        assertEquals("cancelled", end { throw StoreCancelled() })
        assertEquals("unconfirmed", end { it.at(Stage.Installing); throw StoreException(StoreFailure.ConsoleLost) })
        assertEquals("failed", end { it.at(Stage.Sending); throw StoreException(StoreFailure.ConsoleLost) })
    }

    // The table of operations: its op for each, and what it touches, so that the others can tell that it is the same thing.
    @Test
    fun eachOperationIsSaidAsTheTableHasItAndWithWhatItTouches() {
        fun said(begin: () -> Boolean): List<Any> {
            written.clear()
            assertTrue(begin())
            ended()
            until { written.last().jobs.isEmpty() }
            return written.first { it.jobs.isNotEmpty() }.jobs.single().run { listOf(op, title, titleId) + paths.map { it.replace(id, "<id>") } }
        }
        val app = CatalogueApp("PPSA99999", "Outro Jogo", "game", "", "1.0", "01.000.002", true, true, 5, "")
        val staging = "/data/orbislink/staging/$own/<id>"
        assertEquals(listOf("store_app", "Outro Jogo", "PPSA99999", staging, "/data/homebrew/PPSA99999"), said { store.repair(app) })
        val row = store.refresh().rows.single()
        assertEquals(listOf("store_app_remove", "Jogo de Exemplo", "LAPY00000", "/data/homebrew/LAPY00000"), said { store.remove(row) })
        assertEquals(listOf("leftover_delete", "PPSA99999", "PPSA99999", left.path), said { store.removeLeftover(left) })
        assertEquals("", left.copy(name = "Jogo de Exemplo.exfat").titleId)
        assertEquals("LAPY00000", left.copy(name = "LAPY00000.pkg").titleId)
        assertEquals(listOf("store_tool", "etaHEN", "", "${store.toolFolder}/etaHEN.bin"), said { store.putTool(tools, ToolOffer(OfficialTool.EtaHen, "v1.0", "etaHEN.bin", "", "", "2026-12-01")) })
        val package0 = row.sources.single()
        written.clear()
        store.install(package0, agreedToReplace = false)
        until { jobs.state.value.let { it is StoreJob.Running && it.stage == Stage.Installing } }
        assertEquals(listOf("store_pkg", "Jogo de Exemplo", "LAPY00000", staging), written.first().jobs.single().run { listOf(op, title, titleId) + paths.map { it.replace(id, "<id>") } })
        assertTrue(console.folders.any { it == written.first().jobs.single().paths.single() }) // the very folder
        jobs.cancel(Ps5)
        ended()
    }

    // Nothing says when a handed one ends: it is no history, until it can no longer be on its way.
    @Test
    fun aPackageThatCannotBeFollowedIsHandedAndStaysSoWhileItIsOnItsWay() {
        store.install(store.refresh().rows.single().sources.single(), agreedToReplace = false)
        until { jobs.state.value.let { it is StoreJob.Running && it.stage == Stage.Installing } }
        jobs.cancel(Ps5)
        ended()
        until { written.last().jobs.singleOrNull()?.state == "handed" }
        start("Outro Jogo") { done }
        ended()
        until { written.last().history.isNotEmpty() }
        assertEquals(listOf("Jogo de Exemplo" to "handed"), written.last().jobs.map { it.title to it.state })
        clock += 3 * 3_600_000
        start("Terceiro") { done }
        ended()
        until { written.last().history.size == 3 }
        assertEquals(listOf("done", "unconfirmed", "done"), written.last().history.map { it.state })
        assertEquals(emptyList<ActivityJob>(), written.last().jobs)
    }

    private fun handOver() {
        store.install(store.refresh().rows.single().sources.single(), agreedToReplace = false)
        until { jobs.state.value.let { it is StoreJob.Running && it.stage == Stage.Installing } }
        jobs.cancel(Ps5)
        ended()
        until { written.last().jobs.singleOrNull()?.state == "handed" }
    }

    private fun itArrives() { console.folder("/user/app/LAPY00000").file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to "01.00")) }

    // The TV read its version on the console: the next file says so, and looking alone writes none.
    @Test
    fun aHandedPackageThatTheConsoleHasIsSaidToBeDone() {
        for (another in listOf(false, true)) {
            handOver()
            if (another) { // that the handed one is in the file only
                start("Outro Jogo") { done }
                ended()
                until { written.last().history.firstOrNull()?.title == "Outro Jogo" }
            }
            itArrives()
            val before = written.size
            store.refresh()
            Thread.sleep(1_200)
            assertEquals(before, written.size)
            start("Terceiro") { done }
            ended()
            until { written.last().history.firstOrNull()?.title == "Terceiro" }
            assertEquals("$another", "done", written.last().history.first { it.title == "Jogo de Exemplo" }.state)
            assertEquals(emptyList<ActivityJob>(), written.last().jobs)
            console.folders.removeAll { it.startsWith("/user/app/") }
            console.files.keys.removeAll { "/appmeta/" in it || "/activity/" in it }
        }
    }

    // Its copy stays as the console may be installing it: nobody knows that it failed.
    @Test
    fun anInstallAskedForWithoutAnAnswerIsNotConfirmedToHaveFailed() {
        fun end(why: StoreFailure): String {
            installing = { throw StoreException(why) }
            store.install(store.refresh().rows.single().sources.single(), agreedToReplace = false)
            assertEquals(why, (ended() as StoreJob.Failed).error.failure)
            until { written.last().jobs.isEmpty() }
            return written.last().history.first().state
        }
        assertEquals("failed", end(StoreFailure.NoSpace))
        assertEquals("unconfirmed", end(StoreFailure.DpiOff))
        itArrives()
        store.refresh()
        start("Outro Jogo") { done }
        ended()
        until { written.last().run { jobs.isEmpty() && history.size == 3 } }
        assertEquals(listOf("done", "done", "failed"), written.last().history.map { it.state })
    }

    // Only the last one that was given: of an earlier one, and of another operation, it says nothing.
    @Test
    fun aPackageGivenBeforeTheAppWasClosedIsDoneOnceTheConsoleHasIt() {
        fun old(n: Int, state: String, op: String = "store_pkg", titleId: String = "LAPY00000") = ActivityJob("%016x".format(n), op, "tv", state, "$n", titleId)
        val history = listOf(old(3, "unconfirmed"), old(4, "unconfirmed", "store_app_remove"), old(5, "unconfirmed", titleId = "LAPY00001"))
        for ((given, before) in listOf(old(1, "handed") to emptyList(), old(1, "installing") to emptyList(), null to listOf(old(2, "unconfirmed")), null to listOf(old(1, "failed"), old(2, "unconfirmed")), null to listOf(old(2, "done")))) {
            console.file(file, ConsoleActivity.write(own, "c41b09e2", 7, listOfNotNull(given), before + history))
            itArrives()
            store.refresh()
            written.clear()
            start { done }
            ended()
            until { written.last().jobs.isEmpty() }
            assertEquals("$given $before", (listOfNotNull(given) + before).map { if (it.state == "failed") "failed" else "done" } + history.map { "unconfirmed" }, written.last().history.drop(1).map { it.state })
        }
    }

    // There the version before it may be what the console has: only one that was handed over, which goes where none is, is known.
    @Test
    fun onAPs4WhatNobodySawTheEndOfMayBeTheVersionBefore() {
        for ((state, end) in listOf("installing" to "unconfirmed", "handed" to "done")) {
            console.file(file, ConsoleActivity.write(own, "c41b09e2", 7, listOf(ActivityJob("%016x".format(1), "store_pkg", "tv", state, "1", "LAPY00000")), emptyList()))
            jobs.arrived(Ps4, "LAPY00000")
            written.clear()
            assertTrue(jobs.start(Ps4, "2", said = StoreJobs.Said(jobs.activity(Ps4, 2121, own) { console }) { ActivityJob(it, "store_app", "tv", "waiting", "2") }) { done })
            runBlocking { withTimeout(10_000) { jobs.state.first { it is StoreJob.Done } } }
            until { written.lastOrNull()?.jobs?.isEmpty() == true }
            assertEquals(listOf("done", end), written.last().history.map { it.state })
        }
    }

    @Test
    fun aHandedPackageWhoseCopyWasDeletedHereIsNotSaidToBeDone() {
        handOver()
        assertTrue(store.removeLeftover(store.leftovers { true }.items.single { it.kind == Leftover.Kind.Handed }))
        assertTrue(ended() is StoreJob.Done)
        start("Outro Jogo") { done }
        ended()
        until { written.last().history.firstOrNull()?.title == "Outro Jogo" }
        assertTrue(written.last().run { jobs + history }.single { it.title == "Jogo de Exemplo" }.state != "done")
    }

    @Test
    fun theHistoryThereIsKeptAndAJobOfAnEarlierRunIsNotKnownToHaveEnded() {
        fun old(n: Int, state: String) = ActivityJob("%016x".format(n), "store_app", "tv", state, "$n")
        console.file(file, ConsoleActivity.write(own, "c41b09e2", 7, listOf(old(1, "sending"), old(2, "handed")), listOf(old(3, "done"), old(4, "failed"))))
        start { done }
        ended()
        until { written.last().jobs.isEmpty() }
        assertEquals(listOf("1" to "unconfirmed", "2" to "unconfirmed", "3" to "done", "4" to "failed"), written.first().history.map { it.title to it.state })
        assertEquals(listOf("Jogo de Exemplo", "1", "2", "3", "4"), written.last().history.map { it.title })
        // Another app's file with this name, or one that is cut, is no history.
        console.file(file, "{")
        start("Outro") { done }
        ended()
        until { written.last().jobs.isEmpty() && written.last().history.size == 1 }
    }

    @Test
    fun aWriteThatFailsStopsNothingAndIsTriedAgainAndTheNextJobStillTellsTheEnd() {
        loses = { "/activity" in it && !it.startsWith("fetch") }
        start { done }
        assertTrue(ended() is StoreJob.Done)
        start("Outro") { done }
        assertTrue(ended() is StoreJob.Done)
        assertEquals(0, written.size)
        loses = { false }
        clock += 10_000
        until { written.isNotEmpty() && written.last().jobs.isEmpty() }
        assertEquals(listOf("Outro" to "done", "Jogo de Exemplo" to "done"), written.last().history.map { it.title to it.state })
    }

    // Written without what it had, the others would lose it too.
    @Test
    fun aHistoryThatCouldNotBeReadIsNotWrittenOver() {
        val before = ConsoleActivity.write(own, "c41b09e2", 7, emptyList(), listOf(ActivityJob("%016x".format(3), "store_app", "tv", "done", "3")))
        console.file(file, before)
        loses = { it == "fetch $file" }
        start { done }
        assertTrue(ended() is StoreJob.Done)
        assertTrue(before.contentEquals(console.files[file]))
        loses = { false }
        clock += 10_000
        until { written.isNotEmpty() && written.last().jobs.isEmpty() }
        assertEquals(listOf("Jogo de Exemplo", "3"), written.last().history.map { it.title })
    }

    // It was on its way from its other name.
    @Test
    fun theHistoryOfAnAppClosedBetweenTheDeleteAndTheRenameIsKept() {
        console.file("/data/orbislink/activity/$own.new", ConsoleActivity.write(own, "c41b09e2", 7, emptyList(), listOf(ActivityJob("%016x".format(3), "store_app", "tv", "done", "3"))))
        start { done }
        ended()
        until { written.last().jobs.isEmpty() }
        assertEquals(listOf("Jogo de Exemplo", "3"), written.last().history.map { it.title })
    }

    // Another jailbreak since, with its FTP server on another port, and the one before again: one file, whoever gives it.
    @Test
    fun theHistoryIsOneWhereverTheConsoleAnswers() {
        val down = object : ConsoleFiles by console {
            override fun <T> asking(ask: () -> Unit, request: () -> T): T = throw FtpException("no answer")
            override fun list(dir: String, maxBytes: Int) = throw FtpException("no answer")
        }
        var first: ConsoleFiles = console
        fun job(port: Int, name: String, work: (JobControl) -> StoreOutcome = { done }) {
            val activity = jobs.activity(Ps5, port, own) { if (port == 1337) first else console }
            assertTrue(jobs.start(Ps5, name, said = StoreJobs.Said(activity) { ActivityJob(it, "store_app", "tv", "waiting", name) }, work = work))
            assertTrue(ended() is StoreJob.Done)
        }
        job(1337, "1")
        until { written.last().jobs.isEmpty() }
        first = down
        job(1337, "2")
        job(2121, "3")
        until { written.last().run { jobs.isEmpty() && history.size == 3 } }
        first = console
        clock += 20_000
        job(1337, "4")
        until { written.last().run { jobs.isEmpty() && history.first().title == "4" } }
        assertEquals(listOf("4", "3", "2", "1"), written.last().history.map { it.title })
        assertEquals((1L..written.size).toList(), written.map { it.count })
    }

    // ---- Through the real FTP client ----

    private fun real(ftp: MiniFtp) = ConsoleStore(Ps5.copy(address = "127.0.0.1"), unlock.copy(port = ftp.port), jobs, temp.root, own)

    // The job's files and what is said of it are connections of their own.
    @Test
    fun aServerThatTakesOneConnectionLosesNoJobToItsActivityFile() {
        for (full in MiniFtp.Full.entries) MiniFtp(console, full).use { ftp ->
            for (n in 1..25) console.file("${left.path}/$n.bin", "1")
            written.clear()
            val store = real(ftp)
            assertTrue(store.removeLeftover(store.leftovers { true }.items.single()))
            assertEquals("$full", R.string.storage_deleted, (ended(60_000) as? StoreJob.Done)?.outcome?.message) // many connections, on a machine that may be busy
            if (full != MiniFtp.Full.DoesNotListen) assertTrue("$full", ftp.turnedAway.get() > 0) // they did meet
            until { clock += 1_000; written.lastOrNull()?.jobs?.isEmpty() == true }
            assertEquals("done", written.last().history.first().state)
        }
    }

    @Test
    fun aServerThatTakesAFileAndSaysNothingHoldsAJobUpForSecondsOnly() {
        console.file("${left.path}/a.bin", "123")
        MiniFtp(console, MiniFtp.Full.Says421).use { ftp ->
            val store = real(ftp)
            val one = store.leftovers { true }.items.single()
            ftp.hangs = { it.endsWith(".new") }
            fun ms(call: () -> Unit) = System.nanoTime().let { began -> call(); (System.nanoTime() - began) / 1_000_000 }
            val first = ms { store.removeLeftover(one); assertTrue(ended(60_000) is StoreJob.Done) }
            assertTrue("$first", first in 4_000..20_000) // not the half minute of an upload's
        }
    }

    @Test
    fun aWriteThatTakesForeverHoldsNeitherTheJobNorItsEnd() {
        val gate = CountDownLatch(1)
        start { control ->
            loses = { if (it.startsWith("upload $file".removeSuffix("json"))) gate.await(); false }
            control.at(Stage.Sending, 1, 10)
            Thread.sleep(800) // it is being written
            control.at(Stage.Sending, 10, 10)
            done
        }
        assertTrue(ended() is StoreJob.Done)
        assertEquals(1, written.size)
        gate.countDown()
        until { written.last().history.size == 1 }
    }

    @Test
    fun nothingIsWrittenWithoutFtpNorOnAnotherConsoleNorByLooking() {
        store.refresh()
        store.leftovers { true }
        assertEquals(emptyList<String>(), console.log)
        for (who in listOf<(Boolean) -> Boolean>({ false }, { sure -> !sure })) { // another console, or one that does not say who it is
            still = who
            store.removeLeftover(left)
            ended()
            Thread.sleep(1_200)
        }
        still = { true }
        store.unlock = unlock.copy(ftpSilent = true)
        store.removeLeftover(left)
        ended()
        Thread.sleep(700)
        assertEquals(emptyList<String>(), console.log.filter { "/activity" in it })
    }

    // ---- The others, before the work ----

    private val pc = "/data/orbislink/activity/3f9a1c07.json"
    private var count = 0L
    private val theirs = ActivityJob("8f2b7d1e5a904c63", "store_app", "pc", "sending", "Outro nome", "PPSA99999", percent = 42)
    private fun others(vararg doing: ActivityJob) { console.file(pc, ConsoleActivity.write("3f9a1c07", "c41b09e2", ++count, doing.toList(), emptyList())); console.dates[pc] = "$count" }
    /** The PC app's own cases (its test nobody_is_named). */
    @Test
    fun whatEveryDeviceCanReadNamesNobody() {
        fun kept(title: String, path: String) = ActivityJob("0".repeat(16), "leftover_delete", "tv", "removing", title, paths = listOf(path, "/data/homebrew/PPSA00000-app")).nameless().let { (it.title == title) to (it.paths.size == 2) }
        val game = "Jogo de Exemplo"
        for (path in listOf(
            "/data/SAVEDATA/0123456789abcdef/CUSA00000", "/data/SAVEDATA/0123456789abcdef", "/user/home/1000ab0c/game.pkg", "/user/home/20240101/game.pkg", "/mnt/usb0/PS4/SAVEDATA/0011223344556677.zip",
            "/data/orbislink/staging/3f9a1c07/0123456789abcdef/8899aabbccddeeff", "/data/orbislink/staging/3f9a1c07/0123456789abcdef/a/1000ab0c", "/mnt/usb0/staging/1000ab0c", "/data/SAVEDATA/0123456789ABCDEF",
        )) assertEquals(path, true to false, kept(game, path))
        for (title in listOf("1000ab0c", "0011223344556677", "0011223344556677.zip", "1000ab0c.pkg", "0011223344556677.tar.gz", "0011223344556677 (1).zip", "1000AB0C.zip", "1000ab0c (1).zip", "8899aabbccddeeff_save.zip", "Save 8899aabbccddeeff", "save-8899AABBCCDDEEFF.tar.gz", "\u200B0011223344556677.zip")) assertEquals(title, false to true, kept(title, "/data/pkg/a.pkg"))
        for (path in listOf("/mnt/usb0/20240101/Jogo de Exemplo", "/data/orbislink/staging/3f9a1c07/0123456789abcdef/PPSA00000-app", "/data/orbislink/staging/3f9a1c07/0123456789abcdef")) assertEquals(path, true to true, kept(game, path))
        for (title in listOf("20240101", "12345678 Game", "00112233445566778 Game", "0011223344556677x")) assertEquals(title, true to true, kept(title, "/data/pkg/a.pkg"))
        start("0011223344556677.zip", "", listOf("/data/SAVEDATA/0011223344556677")) { done }
        ended()
        until { states().contains("done") }
        assertTrue("$written", written.any { it.jobs.isNotEmpty() } && written.all { all -> (all.jobs + all.history).all { it.title.isEmpty() && it.paths.isEmpty() } })
        val nameless = written.last().history.first()
        assertEquals(listOf("PPSA00000", "/data/pkg/a.pkg", ""), listOf(nameless.copy(titleId = "PPSA00000"), nameless.copy(paths = listOf("/data/pkg/a.pkg")), nameless).map { it.name })
    }

    private fun asked(): StoreJob.Asks = ended().let { it as? StoreJob.Asks ?: throw AssertionError("$it") }
    private val never: (JobControl) -> StoreOutcome = { throw IllegalStateException() } // it began: [StoreFailure.Unexpected]
    private val left = Leftover(Leftover.Kind.Previous, "/data/orbislink/previous/PPSA99999-2", "PPSA99999", true, 3, "")

    @Test
    fun theSameTitleOnAnotherDeviceIsAskedAboutOnceWithNothingWrittenBeforeTheYes() {
        others(theirs)
        start(work = never)
        val question = asked()
        assertEquals(listOf(OtherJob("3f9a1c07", theirs, noNews = false)), question.others)
        Thread.sleep(700)
        assertEquals(emptyList<String>(), console.log)

        start { if (states() == listOf("waiting")) done else never(it) }
        val again = asked()
        others(theirs.copy(percent = 61, state = "installing")) // further on is nothing new
        assertTrue(again.goOn())
        assertTrue(ended() is StoreJob.Done)
    }

    @Test
    fun aPathThatIsOneOfOursOrInsideOrAboveIsTheSameThingAndOneBesideItIsNot() {
        val mine = listOf("/data/homebrew/PPSA99999")
        for (path in listOf("/data/homebrew/PPSA99999", "/data/homebrew/PPSA99999/eboot.bin", "/data/homebrew")) {
            others(theirs.copy(titleId = "", paths = listOf("/data/x", path)))
            start(paths = mine, work = never)
            assertEquals(path, 1, asked().others.size)
        }
        for (one in listOf(theirs.copy(titleId = "", paths = listOf("/data/homebrew/PPSA999990", "/data/homebrew/PPSA9999")), theirs.copy(titleId = "PPSA00001"))) {
            others(one)
            start(paths = mine) { done }
            assertTrue(ended() is StoreJob.Done)
        }
        others(theirs.copy(titleId = ""))
        start(titleId = "") { done } // two that have none have not the same
        assertTrue(ended() is StoreJob.Done)
        console.file(pc, ConsoleActivity.write("3f9a1c07", "c41b09e2", ++count, emptyList(), listOf(theirs.copy(state = "done")))) // it ended
        start { done }
        assertTrue(ended() is StoreJob.Done)
    }

    // Both pressed in the same second: what the other wrote meanwhile is seen once this TV's own is there, and that goes back.
    @Test
    fun whatBeganMeanwhileTakesTheFileBackAndIsAskedAndOnlyThatIsNew() {
        var second = false
        loses = { if (it.startsWith("rename") && !second) { second = true; others(theirs) }; false }
        start(work = never)
        val question = asked()
        assertEquals(listOf("waiting"), written.take(1).map { it.jobs.single().state })
        assertEquals(2, written.size)
        assertEquals(emptyList<ActivityJob>(), written.last().jobs + written.last().history)
        start(work = never)
        val before = asked()
        loses = { if (it.startsWith("rename")) others(theirs, theirs.copy(id = "11c0aa52e87b9d04")); false }
        assertTrue(before.goOn())
        assertEquals(2, asked().others.size)
        loses = { false }
        others(theirs)
        assertTrue(question.goOn())
        assertEquals(StoreFailure.Unexpected, (ended() as StoreJob.Failed).error.failure) // the yes was enough: [never] began
    }

    @Test
    fun oneWithoutNewsIsAskedAboutAsSuchAndAgainOnlyWhenItIsAtWorkAfterAll() {
        others(theirs)
        start(work = never)
        val early = asked()
        clock += 20_000
        start(work = never)
        asked()
        clock += 25_000
        start(work = never)
        val question = asked()
        assertEquals(listOf(true), question.others.map { it.noNews })
        others(theirs.copy(percent = 43))
        assertTrue(question.goOn())
        assertEquals(listOf(false), asked().others.map { it.noNews })
        clock += 20_000
        start(work = never)
        asked()
        clock += 25_000
        start { done }
        assertEquals(listOf(true), asked().others.map { it.noNews })
        // Its silence is no news to who agreed while it was at work.
        assertTrue(early.goOn())
        assertEquals(StoreFailure.Unexpected, (ended() as StoreJob.Failed).error.failure) // [never] began
    }

    private fun told(): Told {
        lateinit var told: Told
        start { told = (jobs.state.value as StoreJob.Running).told; done }
        assertTrue(ended() is StoreJob.Done)
        return told
    }

    @Test
    fun whatCannotBeKnownOrIsAnotherTitleIsToldAndStopsNothing() {
        assertEquals(Told(), told())
        console.file(pc, "{")
        assertEquals(Told(unknown = true), told())
        console.file(pc, """{"format":2}""")
        assertEquals(Told(unknown = true, newer = true), told())
        others(theirs.copy(titleId = "PPSA00001", from = "phone-pc"))
        assertEquals(Told(sending = "phone-pc"), told())
        others(theirs.copy(titleId = "PPSA00001", state = "waiting"))
        assertEquals(Told(), told())
        loses = { it == "list /data/orbislink/activity" } // it answered before
        assertEquals(Told(unknown = true), told())
    }

    @Test
    fun filesThatDoNotAnswerAskNothingAndHoldTheJobUpOnce() {
        val asked = CopyOnWriteArrayList<String>()
        loses = { asked += it; "/activity" in it }
        start { assertEquals(listOf("list /data/orbislink/activity"), asked.filter { it.startsWith("list") }); done } // what says how it goes may be reading this TV's own file already
        assertTrue(ended() is StoreJob.Done)
    }

    // Nothing in the table deletes what somebody uses, whatever is answered.
    @Test
    fun aLeftoverInUseIsNotDeletedAndOneOfADeviceWithoutNewsIsAskedAbout() {
        console.file("${left.path}/a.bin", "123").folder("/data/homebrew/PPSA99999")
        others(theirs.copy(titleId = "", paths = listOf("${left.path}/a.bin")))
        fun removed() = ended().let { end -> if (end is StoreJob.Failed) end.error.failure to end.error.detail else end }
        store.removeLeftover(left)
        assertEquals(StoreFailure.InUse to "pc", removed())
        clock += 20_000
        store.removeLeftover(left)
        removed()
        clock += 25_000
        store.removeLeftover(left.copy(kind = Leftover.Kind.Only))
        val question = asked()
        assertEquals(Stage.Deleting, question.stage)
        assertEquals(setOf("a.bin"), console.under(left.path))
        assertTrue(question.goOn())
        assertEquals(R.string.storage_deleted, (ended() as StoreJob.Done).outcome.message)
    }

    // Nobody promised news of one that only waits: its device may have been closed for good, and it would refuse for ever. Nor does a file decide for /data.
    @Test
    fun whatOnlyWaitsOnAnotherDeviceIsAskedAboutAndRefusesNoDeletion() {
        console.file("${left.path}/a.bin", "123").folder("/data/homebrew/PPSA99999")
        for (state in listOf("waiting", "paused", "handed", "asking")) for (path in listOf(left.path, "/data")) {
            others(theirs.copy(titleId = "", state = state, paths = listOf(path)))
            store.removeLeftover(left)
            assertEquals(Stage.Deleting, asked().stage)
        }
        assertEquals(setOf("a.bin"), console.under(left.path))
    }

    // Each try of the person's may be the only reading there is.
    @Test
    fun aDeviceOffSinceTheLastTryIsNotUsingAnythingNow() {
        console.file("${left.path}/a.bin", "123").folder("/data/homebrew/PPSA99999")
        others(theirs.copy(titleId = "", paths = listOf(left.path)))
        store.removeLeftover(left)
        assertEquals(StoreFailure.InUse, (ended() as StoreJob.Failed).error.failure)
        clock += 24 * 3_600_000
        store.removeLeftover(left)
        assertEquals(listOf(true), asked().others.map { it.noNews })
    }

    // A server with no more room turns away whoever asks, and the device at work is who fills it.
    @Test
    fun readingsWithoutAnAnswerMakeNoDeviceSilentForADeletion() {
        console.file("${left.path}/a.bin", "123").folder("/data/homebrew/PPSA99999")
        fun write() = others(theirs.copy(titleId = "", paths = listOf(left.path)))
        fun outlivesATry() {
            store.removeLeftover(left)
            assertEquals(StoreFailure.InUse, (ended() as StoreJob.Failed).error.failure)
        }
        write()
        store.others()
        repeat(6) { clock += 10_000; write() } // on another page meanwhile
        loses = { it == "list /data/orbislink/activity" }
        outlivesATry()
        repeat(9) { clock += 5_000; store.others() }
        assertTrue(store.others()!!.devices.single().noNews) // for a page that shows it
        outlivesATry()
        loses = { false }
        outlivesATry()
    }

    @Test
    fun aDeviceThatHoldsTheOnlyConnectionIsNotSilent() {
        console.file("${left.path}/a.bin", "123").folder("/data/homebrew/PPSA99999")
        others(theirs.copy(titleId = "", paths = listOf(left.path)))
        MiniFtp(console, MiniFtp.Full.Says421).use { ftp ->
            val store = real(ftp)
            assertEquals(1, store.others()!!.devices.size)
            clock += 60_000
            val held = CountDownLatch(1)
            val over = CountDownLatch(1)
            val sender = kotlin.concurrent.thread {
                FtpClient(FtpClient.Config("127.0.0.1", ftp.port, busyMs = 8_000)).upload("/data/orbislink/part") { it.write(1); it.flush(); held.countDown(); over.await() }
            }
            assertTrue(held.await(10, java.util.concurrent.TimeUnit.SECONDS))
            store.removeLeftover(left)
            val end = ended()
            over.countDown()
            sender.join()
            assertEquals(StoreFailure.InUse, (end as? StoreJob.Failed)?.error?.failure)
        }
    }

    @Test
    fun theStoresLineOfADeviceAtWorkGoesWhenTheConsoleIsOff() {
        others(theirs)
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        assertTrue("42%" in store.others()!!.atWork(context)!!)
        console.gone = true
        repeat(9) { clock += 5_000; store.others() }
        assertEquals(null, store.others()!!.atWork(context))
    }

    @Test
    fun aStopWhileTheOthersAreReadAsksNothing() {
        others(theirs)
        loses = { if (it.startsWith("fetch")) jobs.cancel(Ps5); false }
        start(work = never)
        assertTrue(ended() is StoreJob.Cancelled)
        Thread.sleep(700)
        assertEquals(emptyList<String>(), console.log)
    }
}
