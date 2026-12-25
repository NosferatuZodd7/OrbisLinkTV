package io.github.nosferatuzodd7.orbislinktv.ui.store

import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleStore
import io.github.nosferatuzodd7.orbislinktv.store.Doubt
import io.github.nosferatuzodd7.orbislinktv.store.FakeConsole
import io.github.nosferatuzodd7.orbislinktv.store.FakeStoreWeb
import io.github.nosferatuzodd7.orbislinktv.store.OfficialTool
import io.github.nosferatuzodd7.orbislinktv.store.OfficialTools
import io.github.nosferatuzodd7.orbislinktv.store.PackageStore
import io.github.nosferatuzodd7.orbislinktv.store.StoreException
import io.github.nosferatuzodd7.orbislinktv.store.StoreFailure
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreJobs
import io.github.nosferatuzodd7.orbislinktv.store.StoreOutcome
import io.github.nosferatuzodd7.orbislinktv.store.Unfinished
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps4
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The Store's sheet over jobs on real threads, and the console asked again whenever one fails. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StoreViewModelTest {
    @get:Rule val temp = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val jobs = StoreJobs(scope)
    private val console = FakeConsole()
    private val gate = CountDownLatch(1)
    private var offered = true
    private var running = Unlock.Hen("etaHEN", null, port = 1337, installer = PackageInstaller.EtahenDpi2)
    private var probes = 0
    @Volatile private var ftpPort = 0

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    // What still runs reads Main as it ends: it ends first.
    @After fun tearDown() {
        gate.countDown()
        runBlocking { listOf(scope, viewModel.viewModelScope).forEach { it.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    private val viewModel by lazy {
        val web = FakeStoreWeb()
        web.body("${PackageStore.BASE}/store.db", "SQLite format 3\u0000")
        val packages = PackageStore(temp.root, web.downloader) { listOf(mapOf("id" to "LAPY00000", "name" to "Jogo de Exemplo", "package" to "https://api.pkg-zone.com/x", "pv" to "ps5")) }
        val store = ConsoleStore(Ps5, running, jobs, temp.root, "0a1b2c3d", { ftpPort = it; console }, web.downloader, web.downloader, packages = packages, answering = { null })
        StoreViewModel(store, jobs, OfficialTools(temp.root, web.downloader, enabled = true), { probes++; running.takeIf { offered } })
    }

    private fun until(what: (StoreUiState) -> Boolean) = runBlocking { withTimeout(10_000) { viewModel.state.first(what) } }
    private fun step() = viewModel.state.value.sheet?.step

    /** Runs until cancelled or [gate]. */
    private fun install(stoppable: Boolean = true) = jobs.start(Ps5, "Jogo de Exemplo") { control ->
        control.at(Stage.Sending, 1, 10, stoppable)
        while (gate.count > 0) { control.check(); Thread.sleep(5) }
        StoreOutcome(R.string.hbstore_installed)
    }

    @Test
    fun stoppingAnInstallIsAskedFirstAndItGoesOnMeanwhile() {
        until { it.contents != null }
        viewModel.open(viewModel.state.value.contents!!.rows.single())
        install()
        until { (it.sheet?.step as? StoreStep.Working)?.job?.stage == Stage.Sending }
        viewModel.back()
        assertTrue(step() is StoreStep.ConfirmStop)
        assertTrue(jobs.state.value is StoreJob.Running)
        viewModel.back() // Keep installing
        assertTrue(step() is StoreStep.Working)
        viewModel.back()
        viewModel.confirm()
        until { it.sheet?.step == StoreStep.Details }
        assertNull(jobs.state.value)
        viewModel.back()
        assertNull(viewModel.state.value.sheet)
    }

    @Test
    fun aJobNobodyCanStopLeavesTheListFreeAndComesBackWhenItEnds() {
        until { it.contents != null }
        install(stoppable = false)
        until { (it.sheet?.step as? StoreStep.Working)?.job?.stoppable == false }
        viewModel.back()
        assertNull(viewModel.state.value.sheet)
        viewModel.open(viewModel.state.value.contents!!.rows.single()) // one at a time: the one under way
        assertTrue(step() is StoreStep.Working)
        viewModel.back()
        gate.countDown()
        until { it.sheet?.step is StoreStep.Done }
    }

    @Test
    fun aRemovalSaysSoFromItsFirstMomentAndCannotBeStopped() {
        console.file("/data/homebrew/LAPY00000/eboot.bin", "x")
        console.refuses = { if (it.startsWith("rename")) gate.await(); false }
        val steps = CopyOnWriteArrayList<StoreStep?>()
        until { it.contents != null }
        scope.launch(Dispatchers.Unconfined) { viewModel.state.collect { steps += it.sheet?.step } }
        viewModel.open(viewModel.state.value.contents!!.rows.single())
        viewModel.askRemove()
        viewModel.confirm()
        runBlocking { withTimeout(10_000) { jobs.state.first { it is StoreJob.Running } } }
        assertEquals(Stage.Removing, (step() as StoreStep.Working).job.stage)
        gate.countDown()
        until { it.sheet?.step is StoreStep.Done }
        val shown = steps.filterIsInstance<StoreStep.Working>().map { it.job.stage to it.job.stoppable }.distinct()
        assertEquals(listOf(Stage.Removing to false), shown)
        assertEquals(setOf("LAPY00000/eboot.bin"), console.under("/data/orbislink/removed"))
    }

    // The list is still being read again: the removal waits for it, closed or not, and nothing else begins meanwhile.
    @Test
    fun aRemovalClosedWhileItWaitsIsStillTheJobUnderWay() {
        console.file("/data/homebrew/LAPY00000/eboot.bin", "x")
        until { it.contents != null }
        val row = viewModel.state.value.contents!!.rows.single()
        console.refuses = { gate.await(); false }
        viewModel.readAgain()
        viewModel.open(row)
        viewModel.askRemove()
        viewModel.confirm()
        assertNull(jobs.state.value)
        viewModel.back()
        assertNull(step())
        viewModel.open(row)
        assertEquals(Stage.Removing, (step() as StoreStep.Working).job.stage)
        viewModel.back()
        viewModel.viewModelScope.cancel() // the page is left
        gate.countDown()
        runBlocking { withTimeout(10_000) { jobs.state.first { it is StoreJob.Done } } }
        assertEquals(setOf("LAPY00000/eboot.bin"), console.under("/data/orbislink/removed"))
    }

    // Twice the same: the second end is told too.
    @Test
    fun aFailureOnAConsoleStillUnlockedOffersToTryAgain() {
        until { it.contents != null }
        val asked = probes
        viewModel.open(viewModel.state.value.contents!!.rows.single())
        repeat(2) { round ->
            if (round == 0) {
                viewModel.askInstall(viewModel.state.value.contents!!.rows.single().sources.single())
                viewModel.confirm()
            } else {
                viewModel.retry()
            }
            val failed = until { it.sheet?.step is StoreStep.Failed }.sheet!!.step as StoreStep.Failed
            assertTrue(failed.canRetry)
        }
        assertEquals(asked + 2, probes)
        assertEquals(false, viewModel.state.value.lost)
    }

    @Test
    fun aFailureOnAConsoleNoLongerUnlockedClosesThePageAndShowsNoError() {
        until { it.contents != null }
        val seen = mutableListOf<StoreStep?>()
        offered = false
        jobs.start(Ps5, "Jogo de Exemplo") { throw StoreException(StoreFailure.ConsoleLost) }
        val state = until { it.lost.also { _ -> seen += step() } }
        assertNull(state.sheet)
        assertTrue(seen.none { it is StoreStep.Failed })
        assertNull(jobs.state.value) // nor when it opens again
    }

    // Where the user's files are, or that the installed version is gone, is known only to the job that ended.
    @Test
    fun whatAJobLeftOnTheConsoleIsSaidAlsoWhenTheConsoleIsLost() {
        until { it.contents != null }
        offered = false
        for (error in listOf(StoreException(StoreFailure.UpdateCut, "/x"), StoreException(StoreFailure.RemovalCut, "/x"), StoreException(StoreFailure.ConsoleLost, oldRemoved = true))) {
            jobs.start(Ps5, "Jogo de Exemplo") { throw error }
            val said = until { it.sheet?.step is StoreStep.Failed }.sheet!!.step as StoreStep.Failed
            assertEquals(error.failure to error.oldRemoved, said.error.failure to said.error.oldRemoved)
            assertFalse(said.canRetry)
            assertTrue(viewModel.state.value.lost)
            viewModel.back()
            assertNull(viewModel.state.value.sheet)
        }
    }

    @Test
    fun howAJobEndedStaysWhenTheConsoleIsLostAfterIt() {
        running = Unlock.Hen("HEN", null) // silent: asked again after the job
        until { it.contents != null }
        offered = false
        jobs.start(Ps5, "Jogo de Exemplo") { StoreOutcome(R.string.hbstore_installed_app, left = listOf("/x")) }
        assertTrue(until { it.lost }.sheet?.step is StoreStep.Done)
    }

    @Test
    fun aReadingThatBreaksInAnUnforeseenWayIsAnError() {
        console.refuses = { throw IllegalStateException() }
        assertEquals(StoreFailure.Unexpected, until { it.error != null }.error!!.failure)
        console.refuses = { false }
        viewModel.readAgain()
        until { it.contents != null }
    }

    // The app was closed in the middle of a replacement.
    @Test
    fun aReplacementThatNeverEndedIsSaidOnce() {
        Unfinished(File(temp.root, "staged-${Ps5.id}")).replace("LAPY00000")
        val failed = until { it.sheet != null }.sheet!!.step as StoreStep.Failed
        assertEquals("Jogo de Exemplo" to StoreFailure.ReplaceCut, failed.name to failed.error.failure)
        assertFalse(failed.canRetry)
        until { !it.reading }
        viewModel.back()
        console.refuses = { gate.await(); false }
        viewModel.readAgain()
        until { it.reading }
        gate.countDown()
        until { !it.reading }
        assertNull(viewModel.state.value.sheet)
    }

    @Test
    fun aConsoleLostWhileItIsReadClosesThePageToo() {
        offered = false
        console.gone = true
        until { it.lost }
        assertNull(viewModel.state.value.error)
        offered = true
    }

    @Test
    fun aListReadAgainStaysAndSaysThatItIsBeingRead() {
        val before = until { it.contents != null }
        assertEquals(false, before.reading)
        console.refuses = { gate.await(); false }
        viewModel.readAgain()
        assertEquals(before.contents, until { it.reading }.contents) // it waits for the reading before it to end
        gate.countDown()
        until { !it.reading }
        console.gone = true
        viewModel.readAgain()
        assertEquals(false, until { it.error != null }.reading)
    }

    // Read, and refused: nothing says that it is installed, that it is not, nor that a disk is full, and it can still be installed.
    @Test
    fun aConsoleThatDoesNotLetItsListBeReadIsNotKnownYet() {
        console.refuses = { it == "list /user/app" }
        val page = until { it.contents != null || it.error != null }
        assertNull(page.error)
        val row = page.contents!!.rows.single()
        assertEquals(null to Doubt.NotRead, row.installedAs to row.doubt)
        assertEquals(1, row.ready(false).size)
        assertTrue(page.contents.unread)
    }

    // The user turns it on while reading the message: Try again asks who answers now, and all that hangs from it follows.
    @Test
    fun anInstallerThatWokeUpIsFoundByTryAgain() {
        running = Unlock.Hen("HEN", null)
        val silent = until { it.contents != null }
        assertEquals(StoreFailure.NoInstallerPs5, silent.silent)
        assertEquals("/data/ps5_autoloader", silent.toolFolder)
        assertEquals(0, probes) // the card asked just before the page opened
        viewModel.readAgain()
        until { probes == 1 && !it.reading }
        assertEquals(StoreFailure.NoInstallerPs5, viewModel.state.value.silent)

        running = Unlock.Hen("etaHEN", null, port = 1337, installer = PackageInstaller.EtahenDpi2)
        viewModel.readAgain()
        val awake = until { it.silent == null && !it.reading }
        assertEquals("/data/etaHEN/payloads", awake.toolFolder)
        assertEquals(1, awake.contents!!.rows.size)
        viewModel.readAgain() // one that answers is not asked each time
        until { !it.reading }
        assertEquals(2, probes)

        // Another jailbreak since: a failure asks too, and the page never keeps the one before.
        running = Unlock.Hen("nexHEN", null, installer = PackageInstaller.NexhenPs5)
        jobs.start(Ps5, "Jogo de Exemplo") { throw StoreException(StoreFailure.DpiOff) }
        until { it.sheet?.step is StoreStep.Failed }
        assertEquals("/data/ps5_autoloader", viewModel.state.value.toolFolder)
    }

    // It says what is down, and what to turn on for the jailbreak that runs now, not for the one the page opened under.
    @Test
    fun aSilentFtpServerOrAnotherJailbreaksInstallerIsSaidAsItIsNow() {
        until { it.contents != null }
        assertEquals(1337, ftpPort)
        running = Unlock.Hen("GoldHEN", null)
        jobs.start(Ps5, "Jogo de Exemplo") { throw StoreException(StoreFailure.NexhenSilent, oldRemoved = true) }
        val error = (until { it.sheet?.step is StoreStep.Failed }.sheet!!.step as StoreStep.Failed).error
        assertEquals(viewModel.state.value.silent, error.failure)
        assertTrue(error.oldRemoved && error.failure != StoreFailure.NexhenSilent)
        running = Unlock.Hen("nexHEN", null, installer = PackageInstaller.NexhenPs5, ftpSilent = true)
        console.gone = true
        viewModel.readAgain()
        assertEquals(StoreFailure.FtpSilent, until { it.error != null }.error!!.failure)
        running = running.copy(ftpSilent = false)
        console.gone = false
        viewModel.readAgain()
        until { it.error == null && !it.reading }
        assertEquals(2121, ftpPort) // its FTP server is another too
    }

    // The folder is the one of the jailbreak that answers when the tool is asked for; with none known, nothing is offered.
    @Test
    fun aToolGoesWhereTheJailbreakThatRunsNowReadsItOrNowhere() {
        until { it.contents != null }
        assertEquals("/data/etaHEN/payloads", viewModel.state.value.toolFolder)
        running = Unlock.Hen("HEN", null, etahenLeft = true)
        viewModel.openTool(OfficialTool.TitanCore)
        assertEquals(StoreFailure.ToolNoFolder, (until { it.sheet?.step is StoreStep.Failed }.sheet!!.step as StoreStep.Failed).error.failure)
        running = Unlock.Hen("nexHEN", null, installer = PackageInstaller.NexhenPs5)
        viewModel.retry()
        val asked = until { it.sheet?.step is StoreStep.Failed }
        assertEquals("/data/ps5_autoloader", asked.toolFolder)
        assertEquals(StoreFailure.ToolSilent, (asked.sheet!!.step as StoreStep.Failed).error.failure) // looked for: the example web has no release
    }

    @Test
    fun aConsoleLostWhileItsInstallerIsAskedAgainClosesThePage() {
        running = Unlock.Hen("HEN", null)
        until { it.contents != null }
        offered = false
        viewModel.readAgain()
        until { it.lost }
    }

    // Another console's job says what it is and where, and its end is for its own console's page.
    @Test
    fun anotherConsolesJobNeitherHoldsThisListNorEndsHere() {
        jobs.start(Ps4, "Jogo de Exemplo") { it.at(Stage.Installing, stoppable = false); gate.await(); throw StoreException(StoreFailure.ConsoleLost) }
        val page = until { it.contents != null }
        assertNull(page.sheet)
        assertEquals(Ps4 to "Jogo de Exemplo", page.elsewhere?.let { it.console to it.name })
        viewModel.open(page.contents!!.rows.single())
        assertEquals(StoreStep.Details, step())
        gate.countDown()
        until { it.elsewhere == null }
        assertEquals(StoreStep.Details, step())
        assertEquals(0, probes)
        assertEquals(Ps4, (jobs.state.value as StoreJob.Failed).console) // still there for its own page
    }

    @Test
    fun aJobAskedForWhileAnotherConsolesRunsWaitsForItAndStoppingTheWaitStopsNothingThere() {
        console.file("/data/homebrew/LAPY00000/eboot.bin", "x")
        val row = until { it.contents != null }.contents!!.rows.single()
        jobs.start(Ps4, "Jogo de Exemplo") { gate.await(); it.check(); StoreOutcome(R.string.hbstore_installed) }
        viewModel.open(row)
        viewModel.askInstall(row.sources.single())
        viewModel.confirm()
        viewModel.back()
        assertTrue(step() is StoreStep.ConfirmStop)
        viewModel.confirm()
        assertEquals(StoreStep.Details, step())
        viewModel.askRemove()
        viewModel.confirm()
        assertFalse((jobs.state.value as StoreJob.Running).cancelling)
        gate.countDown()
        until { it.sheet?.step is StoreStep.Done }
        assertEquals(setOf("LAPY00000/eboot.bin"), console.under("/data/orbislink/removed"))
    }

    @Test
    fun aPageOpenedWhileAJobRunsShowsItAndReadsAfterIt() {
        install()
        until { it.sheet?.step is StoreStep.Working }
        assertNull(viewModel.state.value.contents)
        gate.countDown()
        until { it.sheet?.step is StoreStep.Done && it.contents != null }
    }
}
