// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.store

import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.store.ActivityJob
import io.github.nosferatuzodd7.orbislinktv.store.Catalogue
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleActivity
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleHttp
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleStore
import io.github.nosferatuzodd7.orbislinktv.store.FakeConsole
import io.github.nosferatuzodd7.orbislinktv.store.FakeStoreWeb
import io.github.nosferatuzodd7.orbislinktv.store.InstallStep
import io.github.nosferatuzodd7.orbislinktv.store.InstalledAs
import io.github.nosferatuzodd7.orbislinktv.store.Installer
import io.github.nosferatuzodd7.orbislinktv.store.OfficialTools
import io.github.nosferatuzodd7.orbislinktv.store.PackageStore
import io.github.nosferatuzodd7.orbislinktv.store.StoreException
import io.github.nosferatuzodd7.orbislinktv.store.StoreFailure
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreJobs
import io.github.nosferatuzodd7.orbislinktv.store.StoreNote
import io.github.nosferatuzodd7.orbislinktv.store.StoreOutcome
import io.github.nosferatuzodd7.orbislinktv.store.hexOf
import io.github.nosferatuzodd7.orbislinktv.store.sfo
import java.io.ByteArrayOutputStream
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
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

/** An app asked for on several consoles of one person, each with its disk, over the real jobs and the page of the first one. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SeveralConsolesTest {
    @get:Rule val temp = TemporaryFolder()

    private class Box(val console: Console, val disk: FakeConsole = FakeConsole())

    private fun box(at: Int, name: String, state: ConsoleState = ConsoleState.Ready, isPs5: Boolean = true) =
        Box(Console("0A1B2C3D4E0$at", name, "192.0.2.3$at", state, isPs5, systemVersion = "09000000"))

    private val sala = box(1, "Sala")
    private val quarto = box(2, "Quarto")
    private val sotao = box(3, "Sótão")
    private val cave = box(4, "Cave")
    private val boxes = CopyOnWriteArrayList(listOf(sala, quarto, sotao, cave))

    /** The network now: which console answers at each address. */
    private val lan = ConcurrentHashMap(boxes.associateBy { it.console.address })

    /** Those asked for their Store, in order, and the ones that are not unlocked. */
    private val asked = CopyOnWriteArrayList<String>()
    private val locked = HashSet<Box>()

    private val hen = Unlock.Hen("etaHEN", null, port = 1337)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = StoreJobs(scope, { console, _ -> lan[console.address]?.console?.id == console.id })
    private val web = FakeStoreWeb()
    private lateinit var key: ByteArray
    private val pages = ArrayList<StoreViewModel>()

    /** An installer that does as it is told, and what it was told; null: none answers. */
    private val told = CopyOnWriteArrayList<String>()
    private var installs = false
    private var step = { InstallStep(true) }

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        catalogue()
    }

    @After fun tearDown() {
        boxes.forEach { it.disk.loses = { false } }
        runBlocking { (listOf(scope) + pages.map { it.viewModelScope }).forEach { it.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    private fun catalogue() {
        val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        key = pair.public.encoded.takeLast(32).toByteArray()
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip -> for ((name, text) in listOf("eboot.bin" to "new", "sce_sys/param.json" to version(2))) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()) } }
        }.toByteArray()
        val index = """{"schema":3,"apps":[{"titleid":"PPSA99999","status":"available","name":"Loja de Exemplo","format":"zip","size":5,"version":"1.0","content_version":"01.000.002","conflicts_with":[]}]}"""
        val detail = """{"titleid":"PPSA99999","artifact_url":"https://files.example.com/a.zip","sha256":"${hexOf("SHA-256", zip)}"}"""
        val manifest = """{"files":{"index.json":"${hexOf("SHA-256", index.toByteArray())}","apps/PPSA99999.json":"${hexOf("SHA-256", detail.toByteArray())}"},"sequence":1}"""
        val base = Catalogue.BASES[0]
        web.body(base + "manifest.json", manifest).body(base + "index.json", index).body(base + "apps/PPSA99999.json", detail).body("https://files.example.com/a.zip", zip)
            .body(base + "manifest.sig", Signature.getInstance("Ed25519").run { initSign(pair.private); update(manifest.toByteArray()); sign() })
            .body("${PackageStore.BASE}/store.db", "SQLite format 3\u0000").body("https://api.pkg-zone.com/x", "\u007FCNT and the rest")
    }

    private fun version(n: Int) = """{"titleId":"PPSA99999","contentVersion":"01.000.00$n"}"""
    private fun Box.has(n: Int) = disk.file("$APP/eboot.bin", "old").file("$APP/sce_sys/param.json", version(n))
    private val Box.version get() = disk.files["$APP/sce_sys/param.json"]?.decodeToString()

    /** The app's files wait for [gate]; the latch it gives opens when the first one is there. */
    private fun Box.holdsUploads(gate: CountDownLatch) = CountDownLatch(1).also { there ->
        disk.loses = { if (it.startsWith("upload ") && "/activity/" !in it) { there.countDown(); gate.await(10, TimeUnit.SECONDS) }; false }
    }
    private val Box.written get() = disk.log.filterNot { "/activity/" in it }

    /** A PC is sending the app to this console too. */
    private fun Box.aPcIsAtIt() = disk.file("/data/orbislink/activity/3f9a1c07.json", ConsoleActivity.write("3f9a1c07", "c41b09e2", 1, listOf(ActivityJob("8f2b7d1e5a904c63", "store_app", "pc", "sending", "Loja de Exemplo", "PPSA99999", percent = 42)), emptyList()))

    /** As the app makes it: each console's own lists and its own catalogue, never read unless its page is opened. */
    private fun store(box: Box) = ConsoleStore(
        box.console, if (installs) hen.copy(installer = PackageInstaller.Rpi) else hen, jobs, temp.root, "0a1b2c3d", { lan[box.console.address]?.disk ?: FakeConsole().apply { gone = true } }, web.downloader, web.downloader,
        catalogue = Catalogue(temp.root, web.downloader, listOf(key)),
        packages = PackageStore(temp.root, web.downloader) { listOf(mapOf("id" to "LAPY00000", "name" to "Pacote", "version" to "2.0", "package" to "https://api.pkg-zone.com/x", "pv" to "ps5")) },
        answering = { PackageInstaller.Rpi.takeIf { installs } }, installer = { installer(box) },
    )

    private fun installer(box: Box) = object : Installer(ConsoleHttp("127.0.0.1", 1), StoreFailure.RpiClosed) {
        override val takesPath = true
        override val uninstalls = true
        override fun check() = Unit
        override fun uninstall(titleId: String) { http.opened(); told += "${box.console.name} uninstall"; box.disk.folders -= "/user/app/$titleId" }
        override fun install(target: String) = "7".also { http.opened(); told += "${box.console.name} install" }
        override fun progress(task: String) = step()
    }

    private fun page(of: Box = sala) = StoreViewModel(
        store(of), jobs, OfficialTools(temp.root, web.downloader, enabled = true), { hen.takeIf { of !in locked } }, saved = { boxes.map { it.console } },
        storeOf = { one -> asked += one.name; boxes.single { it.console.id == one.id }.takeIf { it !in locked && one.state == ConsoleState.Ready }?.let(::store) },
    ).also { pages += it }

    private fun StoreViewModel.until(what: (StoreUiState) -> Boolean) = runBlocking { withTimeout(10_000) { state.first(what) } }
    private val StoreUiState.open get() = sheet?.step as? StoreStep.Several
    private fun StoreViewModel.several(what: (StoreStep.Several) -> Boolean = { true }) = until { s -> s.open?.let(what) == true }.open!!
    private fun StoreStep.Several.of(box: Box) = rows.single { it.console.id == box.console.id }

    /** The page with every console looked at. */
    private fun StoreViewModel.open(titleId: String = "PPSA99999", except: Box? = null) = run {
        details(titleId)
        assertTrue(state.value.severalOffered)
        openSeveral()
        several { s -> s.rows.none { it.unseen && it.console.id != except?.console?.id } }
    }

    private fun StoreViewModel.details(titleId: String = "PPSA99999") = open(until { it.contents != null && !it.reading }.contents!!.rows.single { it.titleId == titleId })

    private fun StoreViewModel.install(vararg on: Box) {
        on.forEach { choose(it.console) }
        askSeveral()
        confirm()
    }

    @Test
    fun noneIsTickedAndEachSaysWhatItHas() {
        quarto.has(1); sotao.has(2)
        val off = box(5, "Garagem", ConsoleState.Unknown).also { boxes += it; lan[it.console.address] = it }
        val kept = box(6, "Escritório").also { boxes += it; lan[it.console.address] = it; locked += it }
        val page = page()
        val step = page.open()
        assertEquals(emptySet<String>(), step.chosen)
        assertEquals(boxes.map { it.console.name }, step.rows.map { it.console.name })
        assertEquals(listOf(true, true, false, true, false, false), step.rows.map { it.source != null })
        assertTrue(step.of(quarto).source!!.newer)
        assertEquals(listOf(R.string.hbstore_several_off, R.string.hbstore_several_locked), listOf(off, kept).map { step.of(it).why })
        // Each once, in turn, and never this page's own again.
        assertEquals(boxes.drop(1).map { it.console.name }, asked)

        listOf(sotao, off, kept).forEach { page.choose(it.console) }
        assertEquals(emptySet<String>(), page.state.value.open!!.chosen)
        page.askSeveral()
        assertNull(page.state.value.open!!.over)
        page.choose(quarto.console); page.choose(sala.console); page.choose(sala.console)
        assertEquals(listOf(quarto.console.id), page.state.value.open!!.chosen.toList())
        assertEquals("nothing is written on one that was only looked at", emptyList<String>(), boxes.flatMap { it.disk.log } + off.disk.read.keys)
        // Closed and opened again, no choice is remembered.
        page.back()
        assertEquals(StoreStep.Details, page.state.value.sheet!!.step)
        page.openSeveral()
        assertEquals(emptySet<String>(), page.several().chosen)
    }

    @Test
    fun eachHasItsJobAndOneThatFailsOrAsksStopsNoOther() {
        quarto.has(1)
        quarto.disk.refuses = { it.startsWith("upload ") && "/activity/" !in it }
        sotao.aPcIsAtIt()
        val page = page()
        page.open()
        page.install(sala, quarto, sotao, cave)
        val end = page.several { s -> s.rows.all { it.job != null && it.job !is StoreJob.Running } }
        assertTrue("$end", end.of(sala).job is StoreJob.Done && end.of(quarto).job is StoreJob.Failed && end.of(sotao).job is StoreJob.Asks && end.of(cave).job is StoreJob.Done)
        assertEquals(listOf(version(2), version(1), null, version(2)), boxes.map { it.version })
        assertEquals("nothing before the yes", emptyList<String>(), sotao.written)

        page.choose(sotao.console)
        assertTrue(page.state.value.open!!.over is StoreStep.Several.End)
        page.confirm()
        assertTrue("still one of those asked for together", page.several { it.of(sotao).job is StoreJob.Done }.of(sotao).job!!.several)
        assertEquals(version(2), sotao.version)
        // The failure is told in full, and then the console can be chosen again.
        page.choose(quarto.console)
        page.back()
        quarto.disk.refuses = { false }
        page.several { it.of(quarto).source != null }
        page.install(quarto)
        page.several { it.of(quarto).job is StoreJob.Done }
        assertEquals(version(2), quarto.version)
    }

    /** The safe answer: what the PC does is left to end, and nothing of it stays to be asked. */
    @Test
    fun noToWhatOneAsksLeavesThatConsoleAsItWas() {
        quarto.aPcIsAtIt()
        val page = page()
        page.open()
        page.install(quarto)
        page.several { it.of(quarto).job is StoreJob.Asks }
        page.choose(quarto.console)
        page.back()
        page.several { it.of(quarto).job == null && !it.of(quarto).unseen }
        assertEquals(emptyList<String>(), quarto.written)
        assertEquals(emptyList<StoreJob>(), jobs.all())
    }

    @Test
    fun theyGoOnWithThePageClosedAndNoEndIsLost() {
        val gate = CountDownLatch(1)
        sala.holdsUploads(gate)
        quarto.disk.refuses = { it.startsWith("upload ") && "/activity/" !in it }
        sotao.aPcIsAtIt()
        val page = page()
        page.open()
        page.install(sala, quarto, sotao, cave)
        page.several { it.of(sala).job is StoreJob.Running && !it.of(sala).waits && it.of(cave).waits }
        page.back()
        assertNull("its job is the list's to show", page.state.value.sheet)
        page.openJob()
        page.several()
        page.back()
        gate.countDown()
        page.until { it.sheet?.step is StoreStep.Done } // this console's own, as always
        page.back()
        val line = page.until { s -> s.several.size == 3 && s.several.none { it.job is StoreJob.Running } }.several
        assertEquals("what asks is said first", listOf("Sótão", "Quarto", "Cave"), line.map { it.console.name })
        page.openJob()
        val again = page.several { s -> s.rows.none { it.unseen } }
        assertTrue(again.of(sotao).job is StoreJob.Asks && again.of(quarto).job is StoreJob.Failed && again.of(cave).job is StoreJob.Done)
        assertTrue("one page does not take another's", pages.size == 1)
        page.back()
        // The row said all of the one that went well; the others stay, for here and for their own pages.
        page.until { s -> s.several.size == 2 }
        val own = page(quarto)
        own.until { it.sheet?.step is StoreStep.Failed }
        page.until { s -> s.several.size == 1 }
    }

    /** The Store opened again while its console works has no list yet: the page has those asked for, and ends with the last one told. */
    @Test
    fun aStoreWithoutItsListShowsWhatWasAskedForBefore() {
        val gate = CountDownLatch(1)
        quarto.disk.refuses = { it.startsWith("upload ") && "/activity/" !in it }
        sotao.disk.refuses = { it.startsWith("upload ") && "/activity/" !in it }
        cave.holdsUploads(gate)
        val page = page()
        page.open()
        page.install(quarto, sotao, cave)
        page.several { it.of(cave).job is StoreJob.Running && !it.of(cave).waits }
        val other = page(cave)
        other.until { it.several.size == 3 }
        other.openJob()
        assertEquals(listOf(quarto, sotao, cave).map { it.console.id }.toSet(), other.several().rows.map { it.console.id }.toSet())
        for ((left, one) in listOf(2 to quarto, 1 to sotao)) {
            other.choose(one.console)
            other.back()
            assertEquals(left, other.state.value.open!!.rows.size)
        }
        other.choose(cave.console)
        other.confirm()
        gate.countDown()
        other.until { it.sheet == null }
        assertNull(cave.version)
    }

    @Test
    fun anotherConsoleAtTheAddressOfAChosenOneIsLeftAsItIs() {
        quarto.has(1)
        cave.disk.file("$APP/save.dat", "of the other").file("$APP/sce_sys/param.json", version(1))
        val page = page()
        page.open()
        page.choose(quarto.console); page.choose(sotao.console)
        page.askSeveral()
        lan[quarto.console.address] = cave
        page.confirm()
        val end = page.several { s -> s.rows.count { it.job != null && it.job !is StoreJob.Running } == 2 }
        assertEquals(StoreFailure.ConsoleLost, (end.of(quarto).job as StoreJob.Failed).error.failure)
        assertTrue(end.of(sotao).job is StoreJob.Done)
        assertEquals(emptyList<String>(), cave.disk.log)
    }

    @Test
    fun oneIsStoppedOnItsConsoleOrOnAll() {
        val gate = CountDownLatch(1)
        val sending = sala.holdsUploads(gate)
        val page = page()
        page.open()
        page.install(sala, quarto, sotao, cave)
        assertTrue(sending.await(10, TimeUnit.SECONDS))
        page.several { it.of(sala).job is StoreJob.Running && !it.of(sala).waits && it.of(cave).waits }
        page.choose(quarto.console)
        assertEquals(StoreStep.Several.Stop(quarto.console), page.state.value.open!!.over)
        page.stopHere()
        page.several { it.over == null && it.of(quarto).source != null && it.of(cave).waits && !(it.of(sala).job as StoreJob.Running).cancelling }
        // From the sheet of this console's own job too.
        page.back()
        val own = pages[0]
        own.openJob()
        page.choose(cave.console)
        page.confirm()
        page.several { it.of(sotao).job == null && it.of(cave).job == null && (it.of(sala).job as StoreJob.Running).cancelling }
        gate.countDown()
        page.several { s -> s.rows.all { it.job == null && it.source != null } }
        assertEquals(listOf(null, null, null, null), boxes.map { it.version })
        assertEquals(emptyList<String>(), (quarto.written + sotao.written + cave.written))
    }

    /** The question of all says that the installed one goes, and only there it does. */
    @Test
    fun aPackageTakesThePlaceOfTheInstalledOneOnlyWhereThereIsOne() {
        installs = true
        quarto.disk.folder("/user/app/LAPY00000").file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to "01.00"))
        val page = page()
        page.open("LAPY00000")
        page.install(quarto, sotao)
        page.several { s -> s.rows.count { it.job is StoreJob.Done } == 2 }
        assertEquals(listOf("Quarto uninstall", "Quarto install", "Sótão install"), told)
        assertFalse("Cave" in told.joinToString())
    }

    /** Its row is on the page all the same: the question is about it, and on all is on it too. */
    @Test
    fun oneBegunAloneInItsOwnStoreIsStoppedFromThePage() {
        val gate = CountDownLatch(1)
        val sending = quarto.holdsUploads(gate)
        val own = page(quarto)
        own.details()
        own.askInstall(own.state.value.sheet!!.row!!.ready(false).first())
        own.confirm()
        assertTrue(sending.await(10, TimeUnit.SECONDS))
        own.back()
        val page = page()
        page.open()
        page.install(sotao, cave)
        page.several { it.of(quarto).job is StoreJob.Running && !it.of(quarto).waits && it.of(cave).waits }
        page.choose(quarto.console)
        assertEquals(StoreStep.Several.Stop(quarto.console), page.state.value.open!!.over)
        page.confirm()
        page.several { it.of(sotao).job == null && it.of(cave).job == null && (it.of(quarto).job as StoreJob.Running).cancelling }
        gate.countDown()
        page.several { s -> s.rows.all { it.job == null && it.source != null } }
        assertEquals(listOf(null, null, null, null), boxes.map { it.version })
    }

    /** "Stop installing" is not about it, and nobody would know that the app stays there. */
    @Test
    fun aRemovalThatWaitsIsNotStoppedWithTheInstalls() {
        cave.has(1)
        val gate = CountDownLatch(1)
        val sending = quarto.holdsUploads(gate)
        val page = page()
        page.open()
        page.install(quarto, sotao)
        assertTrue(sending.await(10, TimeUnit.SECONDS))
        val own = page(cave)
        own.details()
        own.askRemove()
        own.confirm()
        own.viewModelScope.cancel() // one Store at a time: this one would take the end
        page.several { it.of(cave).waits }
        page.choose(quarto.console)
        page.confirm()
        page.several { it.of(sotao).job == null && (it.of(quarto).job as StoreJob.Running).cancelling }
        assertTrue(page.state.value.open!!.of(cave).waits)
        gate.countDown()
        page.several { it.of(cave).job is StoreJob.Done }
        assertEquals(listOf(null, null, null, null), boxes.map { it.version })
    }

    /** Past the point of stopping its yes would do nothing. */
    @Test
    fun theQuestionToStopGoesWithWhatCanBeStopped() {
        val page = page()
        page.open()
        val past = CountDownLatch(1); val end = CountDownLatch(1)
        assertTrue(jobs.start(quarto.console, "Loja de Exemplo", titleId = "PPSA99999", several = true) { control ->
            past.await(10, TimeUnit.SECONDS); control.at(StoreStep.Stage.HomeScreen, stoppable = false); end.await(10, TimeUnit.SECONDS)
            StoreOutcome(R.string.hbstore_installed_app)
        })
        page.several { it.of(quarto).job is StoreJob.Running }
        page.choose(quarto.console)
        assertEquals(StoreStep.Several.Stop(quarto.console), page.state.value.open!!.over)
        past.countDown()
        page.several { it.over == null && !(it.of(quarto).job as StoreJob.Running).stoppable }
        end.countDown()
    }

    /** Two apps wait for one console: the first one's end brings the second, and the yes is not about that. */
    @Test
    fun theQuestionToStopOneAppNeverBecomesAnothers() {
        val first = CountDownLatch(1); val second = CountDownLatch(1)
        for ((titleId, gate) in listOf("PPSA99999" to first, "LAPY00000" to second)) {
            jobs.queue(StoreJob.Running(sala.console, titleId, titleId = titleId)) { jobs.start(sala.console, titleId, titleId = titleId) { gate.await(10, TimeUnit.SECONDS); StoreOutcome(R.string.hbstore_installed) } }
        }
        val page = page()
        page.until { it.here?.titleId == "PPSA99999" && !it.waits && it.sheet?.step is StoreStep.Working }
        page.stop()
        assertTrue(page.state.value.sheet!!.step is StoreStep.ConfirmStop)
        first.countDown()
        val step = page.until { s -> s.here?.titleId == "LAPY00000" && (s.sheet?.step as? StoreStep.ConfirmStop)?.job?.titleId != "PPSA99999" }.sheet!!.step
        assertTrue("$step", step is StoreStep.Working)
        second.countDown()
    }

    /** What the list alone says is not asked of a console, each time the page opens. */
    @Test
    fun aPs4IsNotAskedAboutAnAppThatIsOnlyForPs5() {
        val ps4 = box(7, "Arrecadação", isPs5 = false).also { boxes += it; lan[it.console.address] = it }
        val sent = CopyOnWriteArrayList<String>()
        ps4.disk.refuses = { sent += it; false }
        val one = page().open().of(ps4)
        assertEquals(StoreNote.Ps5Folder, one.app!!.sources.single().note)
        assertNull(one.source)
        assertFalse(ps4.console.name in asked)
        assertEquals(emptyList<String>(), sent)
    }

    /** It lets go once the page is closed: nobody has to be told of it. */
    @Test
    fun oneStoppedWithThePageClosedCanBeChosenAgain() {
        val gate = CountDownLatch(1)
        val sending = quarto.holdsUploads(gate)
        val page = page()
        page.open()
        page.install(quarto)
        assertTrue(sending.await(10, TimeUnit.SECONDS))
        page.choose(quarto.console)
        page.confirm()
        page.back()
        gate.countDown()
        runBlocking { withTimeout(10_000) { jobs.state.first { it is StoreJob.Cancelled } } }
        page.details()
        page.openSeveral()
        page.several { it.of(quarto).source != null }
    }

    /** [quarto] is at work for long: the others are looked at, also one whose error was closed meanwhile, and it only once it ends. */
    @Test
    fun aConsoleAtWorkIsNotLookedAtAndHoldsUpNoOther() {
        sotao.disk.refuses = { it.startsWith("upload ") && "/activity/" !in it }
        val first = page()
        first.open()
        first.install(sotao)
        first.several { it.of(sotao).job is StoreJob.Failed }
        first.back()
        val gate = CountDownLatch(1)
        assertTrue(jobs.start(quarto.console, "Outra", titleId = "LAPY00000") { gate.await(20, TimeUnit.SECONDS); StoreOutcome(R.string.hbstore_installed) })
        asked.clear()
        val page = page()
        page.open(except = quarto)
        page.choose(sotao.console)
        page.back()
        page.several { it.of(sotao).source != null }
        assertTrue(page.state.value.open!!.of(quarto).unseen)
        assertEquals(setOf("Cave", "Sótão"), asked.toSet())
        gate.countDown()
        page.several { it.of(quarto).source != null }
    }

    /** The turn of a job comes while its console is being looked at for another app. */
    @Test
    fun aJobBeginsAfterTheLookAtItsConsole() {
        installs = true
        val gate = CountDownLatch(1); val look = CountDownLatch(1)
        val atWork = sala.holdsUploads(gate)
        val page = page(cave)
        page.open()
        page.install(sala, quarto)
        page.several { it.of(quarto).waits }
        assertTrue(atWork.await(10, TimeUnit.SECONDS))
        page.back()
        val looked = CountDownLatch(1)
        quarto.disk.refuses = { if (it == "list /user/app") { looked.countDown(); look.await(10, TimeUnit.SECONDS) }; false }
        page.details("LAPY00000")
        page.openSeveral()
        assertTrue(looked.await(10, TimeUnit.SECONDS))
        gate.countDown()
        runBlocking { withTimeout(10_000) { jobs.state.first { it !is StoreJob.Running } } }
        Thread.sleep(300) // it would have begun
        assertEquals(emptyList<String>(), quarto.disk.log)
        look.countDown()
        runBlocking { withTimeout(10_000) { jobs.untold.first { all -> all.any { it is StoreJob.Done } }; jobs.state.first { it is StoreJob.Done && it.console.id == quarto.console.id } } }
        assertEquals(version(2), quarto.version)
    }

    /** Told once, here: that console's own Store does not say it again. */
    @Test
    fun aVersionThatIsGoneIsToldOnce() {
        installs = true
        step = { throw StoreException(StoreFailure.ConsoleLost) }
        quarto.disk.folder("/user/app/LAPY00000").file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to "01.00"))
        val page = page()
        page.open("LAPY00000")
        page.install(quarto)
        assertTrue((page.several { it.of(quarto).job is StoreJob.Failed }.of(quarto).job as StoreJob.Failed).error.oldRemoved)
        page.choose(quarto.console)
        page.back()
        page.several { it.of(quarto).job == null }
        page.back()
        val own = page(quarto)
        val contents = own.until { it.contents != null && !it.reading }
        assertEquals(emptySet<String>() to null, contents.contents!!.cut.toSet() to own.state.value.sheet)
    }

    /** Its row says only that it is done: what stayed there is still to be told. */
    @Test
    fun aGoodEndWithMoreToSayOutlivesThePage() {
        val page = page()
        page.open()
        for ((box, left) in listOf(quarto to listOf("/data/orbislink/previous/PPSA99999-1/save.dat"), sotao to emptyList())) {
            assertTrue(jobs.start(box.console, "Loja de Exemplo", titleId = "PPSA99999", several = true) { StoreOutcome(R.string.hbstore_installed_app, left = left) })
            page.several { it.of(box).job is StoreJob.Done }
        }
        page.back()
        assertEquals(listOf("Quarto"), jobs.all().map { it.console.name })
    }

    /** As of any other: what it has is read before it can be chosen again. */
    @Test
    fun whatWasJustInstalledHereIsNotOfferedBeforeTheListIsRead() {
        val page = page()
        page.open()
        page.install(sala)
        page.several { it.of(sala).job is StoreJob.Done }
        val gate = CountDownLatch(1)
        sala.disk.loses = { gate.await(10, TimeUnit.SECONDS); false }
        page.choose(sala.console)
        page.back()
        assertNull(page.state.value.open!!.of(sala).source)
        gate.countDown()
        assertEquals(InstalledAs.Folder, page.several { !it.of(sala).unseen }.of(sala).app!!.installedAs)
        // One that cannot be read is not left to be looked at for ever.
        sala.disk.loses = { false }
        sala.disk.gone = true
        page.readAgain()
        page.until { it.error != null }
        assertFalse(page.state.value.open!!.of(sala).unseen)
    }

    /** Nobody looks at it any more: its row goes back to what was last known. */
    @Test
    fun thisConsoleLostWhileItsListIsReadIsNotLeftToBeLookedAt() {
        val page = page()
        page.open()
        page.install(sala)
        page.several { it.of(sala).job is StoreJob.Done }
        val reads = CountDownLatch(1); val gate = CountDownLatch(1)
        sala.disk.loses = { reads.countDown(); gate.await(10, TimeUnit.SECONDS); sala.disk.gone = true; true }
        page.choose(sala.console)
        page.back()
        assertTrue(reads.await(10, TimeUnit.SECONDS))
        assertTrue(page.state.value.open!!.of(sala).unseen)
        locked += sala
        gate.countDown()
        assertFalse(page.until { it.lost }.open!!.of(sala).unseen)
    }

    private companion object {
        const val APP = "/data/homebrew/PPSA99999"
    }
}
