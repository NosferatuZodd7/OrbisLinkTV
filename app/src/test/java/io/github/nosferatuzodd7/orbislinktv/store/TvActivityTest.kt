// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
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
    private fun ended(): StoreJob = runBlocking { withTimeout(10_000) { jobs.state.first { it != null && it !is StoreJob.Running }!! } }.also { jobs.taken(Ps5) }
    private fun states() = written.map { (it.jobs + it.history.take(1)).first().state }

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
                    override fun install(target: String) = "7"
                    override fun progress(task: String) = InstallStep(false)
                    override fun stop(task: String) = false
                }
            },
        )
    }

    /** A job said as an app's install. */
    private fun start(name: String = "Jogo de Exemplo", work: (JobControl) -> StoreOutcome) = assertTrue(
        jobs.start(Ps5, name, said = StoreJobs.Said(jobs.activity(Ps5, 1337, own) { console }) { ActivityJob(it, "store_app", "tv", "waiting", name, "PPSA99999") }, work = work),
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
        val left = Leftover(Leftover.Kind.Previous, "/data/orbislink/previous/PPSA99999-2", "PPSA99999", true, 3, "")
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
        jobs.cancel()
        ended()
    }

    // Nothing says when a handed one ends: it is no history, until it can no longer be on its way.
    @Test
    fun aPackageThatCannotBeFollowedIsHandedAndStaysSoWhileItIsOnItsWay() {
        store.install(store.refresh().rows.single().sources.single(), agreedToReplace = false)
        until { jobs.state.value.let { it is StoreJob.Running && it.stage == Stage.Installing } }
        jobs.cancel()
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
        val left = Leftover(Leftover.Kind.Previous, "/data/orbislink/previous/PPSA99999-2", "PPSA99999", true, 3, "")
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
}
