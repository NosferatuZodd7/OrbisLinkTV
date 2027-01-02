package io.github.nosferatuzodd7.orbislinktv.ui.store

import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.store.Catalogue
import io.github.nosferatuzodd7.orbislinktv.store.ActivityJob
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleActivity
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleHttp
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleStore
import io.github.nosferatuzodd7.orbislinktv.store.Doubt
import io.github.nosferatuzodd7.orbislinktv.store.FakeConsole
import io.github.nosferatuzodd7.orbislinktv.store.FakeStoreWeb
import io.github.nosferatuzodd7.orbislinktv.store.InstallStep
import io.github.nosferatuzodd7.orbislinktv.store.InstalledAs
import io.github.nosferatuzodd7.orbislinktv.store.Installer
import io.github.nosferatuzodd7.orbislinktv.store.OfficialTool
import io.github.nosferatuzodd7.orbislinktv.store.OfficialTools
import io.github.nosferatuzodd7.orbislinktv.store.PackageStore
import io.github.nosferatuzodd7.orbislinktv.store.StoreException
import io.github.nosferatuzodd7.orbislinktv.store.StoreFailure
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreJobs
import io.github.nosferatuzodd7.orbislinktv.store.StoreOutcome
import io.github.nosferatuzodd7.orbislinktv.store.StoreRow
import io.github.nosferatuzodd7.orbislinktv.store.Unfinished
import io.github.nosferatuzodd7.orbislinktv.store.hexOf
import io.github.nosferatuzodd7.orbislinktv.store.sfo
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps4
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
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
    private val jobs = StoreJobs(scope, { _, _ -> true })
    private val console = FakeConsole()
    private val gate = CountDownLatch(1)
    private var offered = true
    private var running = Unlock.Hen("etaHEN", null, port = 1337, installer = PackageInstaller.EtahenDpi2)
    private var probes = 0
    @Volatile private var ftpPort = 0
    private val web = FakeStoreWeb()
    private val tools by lazy { OfficialTools(temp.root, web.downloader, enabled = true) }

    /** Whose signature the catalogue takes. */
    private var signer = emptyList<ByteArray>()

    // Null, no installer answers.
    private var installer: Installer? = null
    private val installerCalls = CopyOnWriteArrayList<String>()
    private val notes get() = Unfinished(File(temp.root, "staged-${Ps5.id}"))

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    // What still runs reads Main as it ends: it ends first.
    @After fun tearDown() {
        gate.countDown()
        runBlocking { listOf(scope, viewModel.viewModelScope).forEach { it.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    private val viewModel by lazy {
        web.body("${PackageStore.BASE}/store.db", "SQLite format 3\u0000")
        val packages = PackageStore(temp.root, web.downloader) { listOf(mapOf("id" to "LAPY00000", "name" to "Jogo de Exemplo", "version" to "2.0", "package" to "https://api.pkg-zone.com/x", "pv" to "ps5")) }
        StoreViewModel(store(packages), jobs, tools, { probes++; running.takeIf { offered } })
    }

    private fun store(packages: PackageStore = PackageStore(temp.root, web.downloader) { emptyList() }) = ConsoleStore(
        Ps5, running, jobs, temp.root, "0a1b2c3d", { ftpPort = it; console }, web.downloader, web.downloader,
        catalogue = Catalogue(temp.root, web.downloader, signer), packages = packages, answering = { running.installer.takeIf { installer != null } }, installer = { installer!! },
    )

    private fun until(what: (StoreUiState) -> Boolean) = runBlocking { withTimeout(10_000) { viewModel.state.first(what) } }
    private fun step() = viewModel.state.value.sheet?.step

    /** Runs until cancelled or [gate]. */
    private fun install(stoppable: Boolean = true) = jobs.start(Ps5, "Jogo de Exemplo") { control ->
        control.at(Stage.Sending, 1, 10, stoppable)
        while (gate.count > 0) { control.check(); Thread.sleep(5) }
        StoreOutcome(R.string.hbstore_installed)
    }

    /** The console has 1.0 of the package, which its installer can remove for the Store's 2.0. */
    private fun updatable(install: () -> Unit = {}) {
        running = Unlock.Hen("GoldHEN", null, installer = PackageInstaller.Rpi)
        installed("01.00")
        web.body("https://api.pkg-zone.com/x", "\u007FCNT and the rest")
        installer = object : Installer(ConsoleHttp("127.0.0.1", 1), StoreFailure.RpiClosed) {
            override val takesPath = true
            override val uninstalls = true
            override fun check() = Unit
            override fun uninstall(titleId: String) { installerCalls += "uninstall $titleId"; console.folders -= "/user/app/$titleId" }
            override fun install(target: String) = "7".also { installerCalls += "install"; install() }
            override fun progress(task: String) = InstallStep(true)
        }
    }

    private fun installed(version: String) = console.folder("/user/app/LAPY00000").file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to version))

    /** Installs the package from its sheet, the question answered. */
    private fun installFromItsSheet() {
        val row = until { it.contents != null && !it.reading }.contents!!.rows.single()
        viewModel.open(row)
        viewModel.askInstall(row.sources.single())
        viewModel.confirm()
    }

    @Test
    fun aYesToAnUpdateRemovesTheInstalledVersionForTheNewOne() {
        updatable()
        installFromItsSheet()
        until { it.sheet?.step is StoreStep.Done }
        assertEquals(listOf("uninstall LAPY00000", "install"), installerCalls)
    }

    /** The catalogue has PPSA99999 1.0; [shared]: another app of its uses that title ID too. */
    private fun catalogue(shared: Boolean = false) {
        val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        signer = listOf(pair.public.encoded.takeLast(32).toByteArray())
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip -> for ((name, text) in listOf("eboot.bin" to "new", "sce_sys/param.json" to VERSION)) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()) } }
        }.toByteArray()
        val index = """{"schema":3,"apps":[{"titleid":"PPSA99999","status":"available","name":"Outro Jogo","format":"zip","size":5,"version":"1.0","content_version":"01.000.002","conflicts_with":[${if (shared) "\"outra\"" else ""}]}]}"""
        val detail = """{"titleid":"PPSA99999","artifact_url":"https://files.example.com/a.zip","sha256":"${hexOf("SHA-256", zip)}"}"""
        val manifest = """{"files":{"index.json":"${hexOf("SHA-256", index.toByteArray())}","apps/PPSA99999.json":"${hexOf("SHA-256", detail.toByteArray())}"},"sequence":1}"""
        val base = Catalogue.BASES[0]
        web.body(base + "manifest.json", manifest).body(base + "index.json", index).body(base + "apps/PPSA99999.json", detail).body("https://files.example.com/a.zip", zip)
            .body(base + "manifest.sig", Signature.getInstance("Ed25519").run { initSign(pair.private); update(manifest.toByteArray()); sign() })
    }

    // Without the yes such an app is refused for ever; with one nobody gave, another app goes unasked.
    @Test
    fun aYesToAnAppThatSharesItsIdReachesTheJobAndOnlyAYes() {
        catalogue(shared = true)
        val eboot = "/data/homebrew/PPSA99999/eboot.bin"
        fun install(there: Boolean): StoreStep {
            val row = until { s -> !s.reading && s.contents?.rows?.any { it.titleId == "PPSA99999" && (it.installedAs != null) == there } == true }.contents!!.rows.single { it.titleId == "PPSA99999" }
            viewModel.open(row)
            viewModel.askInstall(row.ready(false).single())
            console.file(eboot, "theirs") // by now, if not before
            viewModel.confirm()
            return until { it.sheet?.step is StoreStep.Done || it.sheet?.step is StoreStep.Failed }.sheet!!.step
        }
        assertEquals(StoreFailure.AlreadyInstalled, (install(there = false) as StoreStep.Failed).error.failure) // nothing was asked
        assertEquals("theirs", console.files[eboot]!!.decodeToString())
        viewModel.back()
        assertTrue(install(there = true) is StoreStep.Done)
        assertEquals("new", console.files[eboot]!!.decodeToString())
    }

    // Straight from its line, without a question; cut, Try again ends it, and the page shows what the console has then.
    @Test
    fun aRepairGoesFromItsLineToItsEndAndATryAgainEndsOneThatWasCut() {
        catalogue()
        val app = "/data/homebrew/PPSA99999"
        console.file("$app/sce_sys/param.json", VERSION).file("$app/save.dat", "mine")
        val row = until { it.contents != null && !it.reading }.contents!!.rows.single { it.titleId == "PPSA99999" }
        val shown = CopyOnWriteArrayList<StoreJob.Running>()
        scope.launch(Dispatchers.Unconfined) { viewModel.state.collect { s -> (s.sheet?.step as? StoreStep.Working)?.let { shown += it.job } } }
        viewModel.open(row)
        var first: Stage? = null // at the job's first request: who looks at the state from another thread may miss it
        console.refuses = { if (first == null) first = (step() as StoreStep.Working).job.stage; it.startsWith("rename /data/orbislink/staging") || it.startsWith("rename /data/orbislink/previous") }
        viewModel.repair()
        val cut = until { it.sheet?.step is StoreStep.Failed }.sheet!!.step as StoreStep.Failed
        assertEquals(StoreFailure.UpdateCut to true, cut.error.failure to cut.canRetry)
        until { s -> !s.reading && s.contents!!.rows.single { it.titleId == "PPSA99999" }.installedAs == null }
        console.refuses = { false }
        viewModel.retry()
        assertEquals(R.string.hbstore_repaired, (until { it.sheet?.step is StoreStep.Done }.sheet!!.step as StoreStep.Done).outcome.message)
        assertEquals(setOf("eboot.bin", "sce_sys/param.json", "save.dat"), console.under(app))
        assertEquals(Stage.Looking, first)
        assertTrue("$shown", shown.all { it.repairs } && shown.any { it.stage == Stage.Repairing })
        // Another version by now: nothing is done, and the list is read again.
        until { s -> !s.reading && s.contents!!.rows.single { it.titleId == "PPSA99999" }.repairable != null }
        console.file("$app/sce_sys/param.json", VERSION.replace("002", "001"))
        viewModel.open(viewModel.state.value.contents!!.rows.single { it.titleId == "PPSA99999" })
        viewModel.repair()
        assertEquals(StoreFailure.NotSameVersion, (until { it.sheet?.step is StoreStep.Failed }.sheet!!.step as StoreStep.Failed).error.failure)
        until { s -> s.contents!!.rows.single { it.titleId == "PPSA99999" }.update }
    }

    // What is in the app's place by then is not what the list shows: it is read again, and Try again, which would be refused, is not there.
    @Test
    fun aNewAppThatLostFilesOrThatAnotherDevicePutThereIsShownAsItIs() {
        catalogue()
        val app = "/data/homebrew/PPSA99999"
        fun row() = until { it.contents != null && !it.reading }.contents!!.rows.single { it.titleId == "PPSA99999" }
        for ((event, change, end) in listOf(
            Triple("rename ", { console.files.keys.removeAll { it.startsWith("/data/orbislink/staging/") && it.endsWith("/eboot.bin") } }, StoreFailure.AppNotWhole to false),
            Triple("mkdir /data/homebrew", { console.file("$app/sce_sys/param.json", VERSION); true }, StoreFailure.AppChanged to true),
        )) {
            assertNull(event, row().installedAs)
            viewModel.open(row())
            viewModel.askInstall(row().ready(false).single())
            console.loses = { if (it.startsWith(event)) change(); false }
            viewModel.confirm()
            val failed = until { it.sheet?.step is StoreStep.Failed }.sheet!!.step as StoreStep.Failed
            console.loses = { false }
            assertEquals(event, end, failed.error.failure to failed.canRetry)
            until { s -> !s.reading && s.contents!!.rows.single { it.titleId == "PPSA99999" }.repairable != null }
            viewModel.back()
            console.files.keys.removeAll { it.startsWith("$app/") }
            console.folders.removeAll { it.startsWith(app) }
            viewModel.readAgain()
            until { s -> !s.reading && s.contents!!.rows.single { it.titleId == "PPSA99999" }.installedAs == null }
        }
    }

    // Two presses before the TV draws again: the second run would end saying that nothing was missing, in place of what the first one did.
    @Test
    fun aSecondPressOnRepairOrTryAgainBeginsNothing() {
        catalogue()
        val app = "/data/homebrew/PPSA99999"
        console.file("$app/sce_sys/param.json", VERSION)
        viewModel.open(until { it.contents != null && !it.reading }.contents!!.rows.single { it.titleId == "PPSA99999" })
        for (press in listOf(viewModel::repair, viewModel::retry)) {
            val held = CountDownLatch(1)
            console.refuses = { call -> held.await(); press == viewModel::repair && call.startsWith("mkdir ") }
            repeat(2) { press() }
            // The first may still wait for a reading that just ended; a second would wait for as long as the first is held.
            val waits = runBlocking { withTimeoutOrNull(5_000) { jobs.waiting.first { it.isEmpty() }; false } } ?: true
            held.countDown()
            assertFalse(waits)
            val end = until { it.sheet?.step !is StoreStep.Working && !it.reading }.sheet!!.step
            if (press == viewModel::repair) assertTrue("$end", end is StoreStep.Failed)
            else assertEquals(R.string.hbstore_repaired, (end as StoreStep.Done).outcome.message)
        }
    }

    // Closed with the page in the background, the app never showed that end: it is noted until the user answers it, and then not said again by a reading already under way.
    @Test
    fun aReplacementThatFailedIsNotedUntilItsSheetIsClosed() {
        updatable {
            console.refuses = { if (it == "list /user/app") gate.await(); false }
            throw StoreException(StoreFailure.CouldNotFetch)
        }
        installFromItsSheet()
        assertTrue((until { it.sheet?.step is StoreStep.Failed }.sheet!!.step as StoreStep.Failed).error.oldRemoved)
        until { it.reading }
        Thread.sleep(200)
        assertEquals(listOf("LAPY00000"), notes.replacing())
        viewModel.back()
        gate.countDown()
        until { !it.reading }
        assertNull(step())
        repeat(100) { if (notes.replacing().isNotEmpty()) Thread.sleep(20) }
        assertEquals(emptyList<String>(), notes.replacing())
    }

    // Over a sheet the user has open it would take its place: the next reading says it.
    @Test
    fun aReplacementThatNeverEndedIsNotSaidOverAnOpenSheet() {
        val row = until { it.contents != null && !it.reading }.contents!!.rows.single()
        notes.replace("LAPY00000")
        console.refuses = { gate.await(); false }
        viewModel.readAgain()
        viewModel.open(row)
        gate.countDown()
        until { !it.reading && it.contents!!.cut.isNotEmpty() }
        assertEquals(StoreStep.Details, step())
        viewModel.back()
        viewModel.readAgain()
        assertEquals(StoreFailure.ReplaceCut, (until { it.sheet != null }.sheet!!.step as StoreStep.Failed).error.failure)
    }

    // Installed since the list was read: once refused, the list shows it.
    @Test
    fun aListThatWasOldIsReadAgain() {
        updatable()
        console.folders -= "/user/app/LAPY00000"
        for ((there, failure) in listOf("02.00" to StoreFailure.AlreadyInstalled, "03.00" to StoreFailure.NewerInstalled)) {
            until { it.contents != null && !it.reading && it.contents.rows.single().installedAs == null }
            val row = viewModel.state.value.contents!!.rows.single()
            viewModel.open(row)
            viewModel.askInstall(row.sources.single())
            installed(there)
            viewModel.confirm()
            assertEquals(failure, (until { it.sheet?.step is StoreStep.Failed }.sheet!!.step as StoreStep.Failed).error.failure)
            until { it.contents!!.rows.single().installedAs == InstalledAs.Package }
            viewModel.back()
            console.folders -= "/user/app/LAPY00000"
            viewModel.readAgain()
        }
        assertEquals(emptyList<String>(), console.log.filterNot { "/activity/" in it } + installerCalls)
    }

    /** A PC is sending the package to this console too. */
    private fun aPcIsAtIt() = console.file("/data/orbislink/activity/3f9a1c07.json", ConsoleActivity.write("3f9a1c07", "c41b09e2", 1, listOf(ActivityJob("8f2b7d1e5a904c63", "store_pkg", "pc", "sending", "Jogo de Exemplo", "LAPY00000", percent = 42)), emptyList()))

    @Test
    fun whatAnotherDeviceIsDoingWithItIsAskedOnceAfterTheYesAndTheSafeAnswerBeginsNothing() {
        updatable()
        aPcIsAtIt()
        installFromItsSheet()
        until { it.sheet?.step is StoreStep.ConfirmOther }
        assertNull(jobs.state.value)
        viewModel.back() // Let it finish
        assertEquals(StoreStep.Details, step())
        assertEquals(emptyList<String>(), console.log + installerCalls)
        viewModel.askInstall(viewModel.state.value.sheet!!.row!!.sources.single())
        viewModel.confirm()
        until { it.sheet?.step is StoreStep.ConfirmOther }
        viewModel.confirm()
        until { it.sheet?.step is StoreStep.Done }
        assertEquals(listOf("uninstall LAPY00000", "install"), installerCalls)
    }

    // The person had left the page: the question waits for them there, and its yes still knows what it was for.
    @Test
    fun aQuestionNobodySawIsAskedWhenThePageOpens() {
        console.file("/data/homebrew/LAPY00000/eboot.bin", "x")
        aPcIsAtIt()
        ConsoleStore(Ps5, running, jobs, temp.root, "0a1b2c3d", { console }, web.downloader, web.downloader)
            .remove(StoreRow("LAPY00000", "Jogo de Exemplo", "game", "", "", "", "", emptyList(), InstalledAs.Folder, ""))
        runBlocking { withTimeout(10_000) { jobs.state.first { it is StoreJob.Asks } } }
        assertEquals(Stage.Removing, (until { it.sheet?.step is StoreStep.ConfirmOther }.sheet!!.step as StoreStep.ConfirmOther).job.stage)
        viewModel.confirm()
        assertEquals("/data/orbislink/removed/LAPY00000", (until { it.sheet?.step is StoreStep.Done }.sheet!!.step as StoreStep.Done).outcome.detail)
    }

    @Test
    fun stoppingAnInstallIsAskedFirstAndItGoesOnMeanwhile() {
        until { it.contents != null }
        viewModel.open(viewModel.state.value.contents!!.rows.single())
        install()
        until { (it.sheet?.step as? StoreStep.Working)?.job?.stage == Stage.Sending }
        viewModel.stop()
        assertTrue(step() is StoreStep.ConfirmStop)
        assertTrue(jobs.state.value is StoreJob.Running)
        viewModel.back() // Keep installing
        assertTrue(step() is StoreStep.Working)
        viewModel.stop()
        viewModel.confirm()
        until { it.sheet?.step == StoreStep.Details }
        assertNull(jobs.state.value)
        viewModel.back()
        assertNull(viewModel.state.value.sheet)
    }

    // The console may take a while to let go: the question is answered at once all the same.
    @Test
    fun aStopSaysThatItIsStoppingUntilTheJobLetsGo() {
        viewModel.open(until { it.contents != null }.contents!!.rows.single())
        jobs.start(Ps5, "Jogo de Exemplo") { control ->
            control.at(Stage.Sending, 1, 10)
            gate.await()
            control.check()
            StoreOutcome(R.string.hbstore_installed)
        }
        until { (it.sheet?.step as? StoreStep.Working)?.job?.stage == Stage.Sending }
        viewModel.stop()
        viewModel.confirm()
        until { (it.sheet?.step as? StoreStep.Working)?.job?.cancelling == true }
        gate.countDown()
        until { it.sheet?.step == StoreStep.Details }
    }

    // It may take half a minute to let go: the list is free meanwhile, and only a stop that came too late, or something gone wrong, brings the sheet back.
    @Test
    fun aSheetThatIsStoppingCanBeClosed() {
        val row = until { it.contents != null }.contents!!.rows.single()
        for (end in listOf(null, StoreStep.Failed::class, StoreStep.Done::class)) {
            val release = CountDownLatch(1)
            viewModel.open(row)
            jobs.start(Ps5, "Jogo de Exemplo") { control ->
                control.at(Stage.Sending, 1, 10)
                release.await(10, TimeUnit.SECONDS)
                control.at(Stage.Installing, 2, 10)
                if (end == StoreStep.Failed::class) throw StoreException(StoreFailure.Stopped, oldRemoved = true)
                if (end == null) control.check()
                StoreOutcome(R.string.hbstore_installed)
            }
            until { (it.sheet?.step as? StoreStep.Working)?.job?.stage == Stage.Sending }
            viewModel.stop()
            viewModel.confirm()
            until { (it.sheet?.step as? StoreStep.Working)?.job?.cancelling == true }
            viewModel.back()
            assertNull(step())
            viewModel.open(row) // one at a time: the one that is stopping
            assertTrue((step() as StoreStep.Working).job.cancelling)
            viewModel.back()
            assertNull(step())
            release.countDown()
            if (end != null) assertEquals("LAPY00000", until { end.isInstance(it.sheet?.step) }.sheet!!.row?.titleId)
            else {
                runBlocking { withTimeout(10_000) { jobs.state.first { it == null } } }
                until { !it.reading }
                assertNull(step())
            }
        }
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

    // Whatever it can do by then, it opens over nothing: the page's top says how far it is, and OK there opens it with its app.
    @Test
    fun aJobWhoseSheetWasClosedGoesOnUntilItIsAskedFor() {
        val row = until { it.contents != null }.contents!!.rows.single()
        viewModel.open(row)
        jobs.start(Ps5, "Jogo de Exemplo") { control ->
            var done = 0L
            while (gate.count > 0) { control.at(Stage.Replacing, ++done, 1_000_000, stoppable = false); Thread.sleep(5) }
            control.at(Stage.Installing, 1, 10)
            while (true) { control.check(); Thread.sleep(5) }
            @Suppress("UNREACHABLE_CODE") StoreOutcome(R.string.hbstore_installed)
        }
        until { (it.sheet?.step as? StoreStep.Working)?.job?.stage == Stage.Replacing }
        viewModel.back()
        Thread.sleep(500) // it is told five times a second
        assertNull(step())
        gate.countDown()
        until { it.here?.stage == Stage.Installing }
        assertNull(step())
        viewModel.openJob()
        assertEquals("LAPY00000", viewModel.state.value.sheet!!.row?.titleId) // the question before a stop goes by it
        assertEquals(Stage.Installing, (step() as StoreStep.Working).job.stage)
        viewModel.back()
        assertNull(step())
        assertFalse((jobs.state.value as StoreJob.Running).cancelling)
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
        for (error in listOf(StoreException(StoreFailure.UpdateCut, "/x"), StoreException(StoreFailure.RemovalCut, "/x"), StoreException(StoreFailure.ToolCut), StoreException(StoreFailure.ConsoleLost, oldRemoved = true))) {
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
        for (then in listOf(StoreFailure.NexhenSilent, StoreFailure.OnionhenSilent, StoreFailure.ProsperoSilent)) {
            jobs.start(Ps5, "Jogo de Exemplo") { throw StoreException(then, oldRemoved = true) }
            val error = (until { it.sheet?.step is StoreStep.Failed }.sheet!!.step as StoreStep.Failed).error
            assertEquals(StoreFailure.NoInstallerPs5, error.failure)
            assertTrue(error.oldRemoved)
            viewModel.back()
        }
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
    fun aToolsPictureThatComesIsShownAndOneThatDoesNotStopsNothing() {
        web.breaks = "TITAN-CORE"
        web.body("https://raw.githubusercontent.com/ItsJokerZz/nexHEN/HEAD/source/bootstrapper/assets/images/icons/logo.png", java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAAAAAA6fptVAAAACklEQVR4nGNoAAAAggCBd81ytgAAAABJRU5ErkJggg=="))
        assertEquals(setOf(OfficialTool.NexHen), until { it.toolPictures.isNotEmpty() && it.contents != null }.toolPictures.keys)
    }

    @Test
    fun aToolThatBreaksInAnUnforeseenWayIsAnError() {
        until { it.contents != null }
        fun failure() = (until { it.sheet?.step is StoreStep.Failed }.sheet!!.step as StoreStep.Failed).error.failure
        web.breaks = "api.github.com"
        viewModel.openTool(OfficialTool.TitanCore)
        assertEquals(StoreFailure.Unexpected, failure())
        web.breaks = null
        web.body(
            "https://api.github.com/repos/devchmod/TITAN-CORE/releases/latest",
            """{"tag_name":"v1.0","assets":[{"name":"titan.elf","browser_download_url":"https://github.com/devchmod/TITAN-CORE/releases/download/v1.0/titan.elf","digest":"sha256:${"0".repeat(64)}"}]}""",
        )
        viewModel.retry()
        until { it.sheet?.step is StoreStep.ConfirmTool }
        File(temp.root, "official-tools.json").mkdir() // where the yes is kept
        viewModel.confirm()
        assertEquals(StoreFailure.Unexpected, failure())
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

    // Another console's job took its place before anyone was at this page: only that end says where the user's files are.
    @Test
    fun anEndNobodySawIsSaidWhenThePageOpensAlsoAfterAnotherConsolesJob() {
        fun run(console: io.github.nosferatuzodd7.orbislinktv.remoteplay.Console, work: () -> StoreOutcome) {
            assertTrue(jobs.start(console, "Jogo de Exemplo") { work() })
            runBlocking { withTimeout(10_000) { jobs.state.first { it !is StoreJob.Running } } }
        }
        run(Ps5) { throw StoreException(StoreFailure.UpdateCut, "/x") }
        run(Ps4) { StoreOutcome(R.string.hbstore_installed) }
        assertEquals(StoreFailure.UpdateCut, (until { it.sheet?.step is StoreStep.Failed }.sheet!!.step as StoreStep.Failed).error.failure)
        assertEquals(Ps4, jobs.state.value!!.console) // left to its own page
        assertNull(jobs.taken(Ps5))
    }

    // The console is asked about before it is said, which takes seconds on a slow one.
    @Test
    fun aFailureIsNotLostWithAPageThatClosesWhileTheConsoleIsAskedAndNoOtherJobIsAskedForMeanwhile() {
        val probing = CountDownLatch(1)
        var slow = false
        fun page() = StoreViewModel(store(), jobs, tools, { if (slow) { probing.countDown(); kotlinx.coroutines.delay(60_000) }; running })
        fun StoreViewModel.wait(what: (StoreUiState) -> Boolean) = runBlocking { withTimeout(10_000) { state.first(what) } }
        val first = page()
        first.wait { it.contents != null }
        jobs.start(Ps5, "Jogo de Exemplo") { gate.await(); throw StoreException(StoreFailure.NoSpace) }
        first.wait { it.sheet?.step is StoreStep.Working }
        first.back()
        slow = true
        gate.countDown()
        assertTrue(probing.await(10, TimeUnit.SECONDS))
        assertNull(first.state.value.sheet)
        assertEquals("Jogo de Exemplo", first.state.value.here?.name) // another card opens this one's sheet
        runBlocking { first.viewModelScope.coroutineContext.job.cancelAndJoin() }
        slow = false
        val second = page()
        assertEquals(StoreFailure.NoSpace, (second.wait { it.sheet?.step is StoreStep.Failed }.sheet!!.step as StoreStep.Failed).error.failure)
        assertNull(jobs.taken(Ps5))
        runBlocking { second.viewModelScope.coroutineContext.job.cancelAndJoin() }
    }

    // The console is still being asked about the older one when the newer is asked for: each is seen until the person closes it.
    @Test
    fun anOlderFailureTakesThePlaceOfNoQuestionNorOfAnotherEnd() {
        updatable()
        aPcIsAtIt()
        jobs.start(Ps5, "Antigo") { throw StoreException(StoreFailure.NoSpace) }
        runBlocking { withTimeout(10_000) { jobs.state.first { it is StoreJob.Failed } } }
        web.body("${PackageStore.BASE}/store.db", "SQLite format 3\u0000")
        val packages = PackageStore(temp.root, web.downloader) { listOf(mapOf("id" to "LAPY00000", "name" to "Jogo de Exemplo", "version" to "2.0", "package" to "https://api.pkg-zone.com/x", "pv" to "ps5")) }
        val page = StoreViewModel(store(packages), jobs, tools, { withContext(Dispatchers.IO) { gate.await() }; running })
        fun wait(what: (StoreUiState) -> Boolean) = runBlocking { withTimeout(10_000) { page.state.first(what) } }
        page.open(wait { it.contents != null && !it.reading }.contents!!.rows.single())
        page.askInstall(page.state.value.sheet!!.row!!.sources.single())
        page.confirm()
        runBlocking { withTimeout(10_000) { jobs.state.first { it is StoreJob.Asks } } }
        gate.countDown()
        wait { it.sheet?.step is StoreStep.ConfirmOther }
        Thread.sleep(500)
        assertTrue("${page.state.value.sheet?.step}", page.state.value.sheet?.step is StoreStep.ConfirmOther)
        page.confirm()
        wait { it.sheet?.step is StoreStep.Done }
        Thread.sleep(500)
        assertTrue("${page.state.value.sheet?.step}", page.state.value.sheet?.step is StoreStep.Done)
        page.back()
        val failed = wait { it.sheet?.step is StoreStep.Failed }.sheet!!.step as StoreStep.Failed
        assertEquals("Antigo" to false, failed.name to failed.canRetry) // Try again would repeat the other one
        page.back()
        assertNull(jobs.taken(Ps5))
        runBlocking { page.viewModelScope.coroutineContext.job.cancelAndJoin() }
    }

    @Test
    fun aJobAskedForWhileAnotherConsolesRunsWaitsForItAndStoppingTheWaitStopsNothingThere() {
        console.file("/data/homebrew/LAPY00000/eboot.bin", "x")
        val row = until { it.contents != null }.contents!!.rows.single()
        jobs.start(Ps4, "Jogo de Exemplo") { gate.await(); it.check(); StoreOutcome(R.string.hbstore_installed) }
        viewModel.open(row)
        viewModel.askInstall(row.sources.single())
        viewModel.confirm()
        viewModel.stop() // nothing was done: nothing is asked
        assertEquals(StoreStep.Details, step())
        until { it.here == null }
        viewModel.askRemove()
        viewModel.confirm()
        assertFalse((jobs.state.value as StoreJob.Running).cancelling)
        gate.countDown()
        until { it.sheet?.step is StoreStep.Done }
        assertEquals(setOf("LAPY00000/eboot.bin"), console.under("/data/orbislink/removed"))
    }

    // Regression: its sheet said for ever that it was under way.
    @Test
    fun aJobThatEndsBeforeItIsNoLongerWaitingIsSeenToEnd() {
        until { it.contents != null && !it.reading }
        jobs.queue(StoreJob.Running(Ps5, "Jogo de Exemplo")) {
            jobs.start(Ps5, "Jogo de Exemplo") { StoreOutcome(R.string.hbstore_installed) }
            Thread.sleep(300)
            true
        }
        until { it.sheet?.step is StoreStep.Done }
        runBlocking { withTimeout(10_000) { jobs.waiting.first { it.isEmpty() } } }
        Thread.sleep(100)
        assertTrue("${step()}", step() is StoreStep.Done)
    }

    // Left waiting, the page closed: it is the app's to begin, and how it ended is said once where it was asked for.
    @Test
    fun aJobLeftWaitingIsNotLostWithItsPageAndAnotherPageShowsIt() {
        console.file("/data/homebrew/LAPY00000/eboot.bin", "x")
        val row = until { it.contents != null }.contents!!.rows.single()
        jobs.start(Ps4, "Jogo de Exemplo") { gate.await(); StoreOutcome(R.string.hbstore_installed) }
        viewModel.open(row)
        viewModel.askRemove()
        viewModel.confirm()
        viewModel.back()
        assertNull(step())
        assertTrue(until { it.elsewhere != null }.waits)
        viewModel.viewModelScope.cancel()
        val again = StoreViewModel(store(), jobs, tools, { running })
        fun sheet(what: (StoreUiState) -> Boolean) = runBlocking { withTimeout(10_000) { again.state.first(what) } }.sheet
        assertEquals(Stage.Removing, (sheet { it.waits && it.contents != null }!!.step as StoreStep.Working).job.stage) // its list is there meanwhile
        again.back()
        gate.countDown()
        assertTrue(sheet { it.sheet?.step is StoreStep.Done } != null)
        assertNull(jobs.taken(Ps5))
        assertEquals(setOf("LAPY00000/eboot.bin"), console.under("/data/orbislink/removed"))
        runBlocking { again.viewModelScope.coroutineContext.job.cancelAndJoin() }
    }

    @Test
    fun aPageOpenedWhileAJobRunsShowsItAndReadsAfterIt() {
        install()
        until { it.sheet?.step is StoreStep.Working }
        assertNull(viewModel.state.value.contents)
        gate.countDown()
        until { it.sheet?.step is StoreStep.Done && it.contents != null }
    }

    private companion object {
        const val VERSION = """{"titleId":"PPSA99999","contentVersion":"01.000.002"}"""
    }
}
