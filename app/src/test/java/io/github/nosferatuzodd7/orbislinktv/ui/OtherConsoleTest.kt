// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.nova.DeviceCredential
import io.github.nosferatuzodd7.orbislinktv.nova.Scope
import io.github.nosferatuzodd7.orbislinktv.novasetup.FakeLoaderPort
import io.github.nosferatuzodd7.orbislinktv.novasetup.FakeNovaHen
import io.github.nosferatuzodd7.orbislinktv.novasetup.NOVA_CLIENT_NAME
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaConsole
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaJob
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaReleases
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetup
import io.github.nosferatuzodd7.orbislinktv.novasetup.PS5_ELF
import io.github.nosferatuzodd7.orbislinktv.novasetup.withNova
import io.github.nosferatuzodd7.orbislinktv.novasetup.withoutNova
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Registration
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RegistrationException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RejectReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.ConsoleFiles
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.LoaderResult
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.LoaderSender
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfig
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaSetting
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.store.Catalogue
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleHttp
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleStore
import io.github.nosferatuzodd7.orbislinktv.store.FakeConsole
import io.github.nosferatuzodd7.orbislinktv.store.FakeControl
import io.github.nosferatuzodd7.orbislinktv.store.FakeStoreWeb
import io.github.nosferatuzodd7.orbislinktv.store.InstallStep
import io.github.nosferatuzodd7.orbislinktv.store.Installer
import io.github.nosferatuzodd7.orbislinktv.store.Leftover
import io.github.nosferatuzodd7.orbislinktv.store.OfficialTools
import io.github.nosferatuzodd7.orbislinktv.store.PackageApp
import io.github.nosferatuzodd7.orbislinktv.store.PackageStore
import io.github.nosferatuzodd7.orbislinktv.store.StoreException
import io.github.nosferatuzodd7.orbislinktv.store.StoreFailure
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreJobs
import io.github.nosferatuzodd7.orbislinktv.store.StoreOutcome
import io.github.nosferatuzodd7.orbislinktv.store.StoreWork
import io.github.nosferatuzodd7.orbislinktv.store.Unfinished
import io.github.nosferatuzodd7.orbislinktv.store.hexOf
import io.github.nosferatuzodd7.orbislinktv.store.sfo
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesError
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesViewModel
import io.github.nosferatuzodd7.orbislinktv.ui.nova.FakeNovaStore
import io.github.nosferatuzodd7.orbislinktv.ui.nova.FakeNovaTransport
import io.github.nosferatuzodd7.orbislinktv.ui.nova.TEST_SECRET
import io.github.nosferatuzodd7.orbislinktv.ui.nova.happyPath
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.PayloadsViewModel
import io.github.nosferatuzodd7.orbislinktv.ui.settings.StorageViewModel
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreViewModel
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Two consoles of one person, the router restarts, and the second one gets the first one's address. Everything the app
 * has reaches a console by its address, as its sockets do; each test says what must not happen to the other console.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class OtherConsoleTest {
    @get:Rule val temp = TemporaryFolder()

    /** One console: who it says it is, and its disk. */
    private class Box(val console: Console, val disk: FakeConsole = FakeConsole()) {
        /** What its installer was told to do. */
        val done = CopyOnWriteArrayList<String>()
    }

    /** The network now: which console has each address. */
    private val lan = ConcurrentHashMap<String, Box>()

    /** Each request opens a connection of its own to the address, as FtpClient does. */
    private inner class Wire(private val address: String) : ConsoleFiles {
        private val disk get() = lan[address]?.disk ?: throw FtpException("no answer")
        override fun list(dir: String, maxBytes: Int) = disk.list(dir, maxBytes)
        override fun listAll(dir: String): List<FtpEntry> = disk.listAll(dir)
        override fun fetch(path: String, maxBytes: Int) = disk.fetch(path, maxBytes)
        override fun size(path: String) = disk.size(path)
        override fun store(path: String, bytes: ByteArray) = disk.store(path, bytes)
        override fun copyRange(path: String, offset: Long, length: Long, sink: OutputStream) = disk.copyRange(path, offset, length, sink)
        override fun upload(path: String, write: (OutputStream) -> Unit) = disk.upload(path, write).also { sent() }
        override fun delete(path: String) = disk.delete(path)
        override fun makeDir(path: String) = disk.makeDir(path)
        override fun removeDir(path: String) = disk.removeDir(path)
        override fun rename(from: String, to: String) = disk.rename(from, to)
        override fun openToAll(path: String) = disk.openToAll(path)
    }

    /** Called once a file is on a console. */
    private var sent: () -> Unit = {}

    private val hen = Unlock.Hen("etaHEN", null, port = 1337)

    /** Discovery and the unlock's probe, both by address. */
    private val repository = object : RemotePlayRepository {
        override suspend fun discoverConsoles() = Result.success(lan.map { (address, box) -> box.console.copy(address = address) }.sortedBy { it.id })
        override suspend fun addConsole(address: String) = lan[address]?.let { Result.success(it.console.copy(address = address)) } ?: Result.failure(IOException("no answer"))
        override suspend fun registrations(): Result<List<Registration>> = Result.success(emptyList())
        override suspend fun registerConsole(console: Console, pin: String, accountId: String) = Result.failure<Registration>(RegistrationException.Rejected(RejectReason.WrongPin)).also { reached += lan[console.address]!!.console.name }
        override suspend fun wakeConsole(console: Console) = Result.success(Unit).also { reached += lan[console.address]!!.console.name }
        override suspend fun unlock(console: Console): Result<Unlock> = Result.success(if (lan[console.address] != null) hen else Unlock.RemotePlayOnly)
    }

    /** Who got each PIN and wake-up sent. */
    private val reached = CopyOnWriteArrayList<String>()

    private val a = Box(Console("AAAAAAAAAAAA", "Sala", HERE, ConsoleState.Ready, isPs5 = true, systemVersion = "09000000"))
    private val b = Box(Console("BBBBBBBBBBBB", "Quarto", THERE, ConsoleState.Ready, isPs5 = true, systemVersion = "09000000"))

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = StoreJobs(scope, repository::isStill)
    private val opened = ArrayList<ViewModel>()
    private val web = FakeStoreWeb()
    private lateinit var catalogue: Catalogue
    private var installer: (String) -> Installer? = { null }

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        lan[HERE] = a
        lan[THERE] = b
        catalogue()
    }

    @After fun tearDown() {
        runBlocking { (listOf(scope) + opened.map { it.viewModelScope }).forEach { it.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    /** The router restarted and gave the addresses the other way round. */
    private fun swapped() { lan[HERE] = b; lan[THERE] = a }

    private fun <T : ViewModel> T.kept() = also { opened += it }
    private fun <T> Flow<T>.until(what: (T) -> Boolean): T = runBlocking { withTimeout(10_000) { first(what) } }

    private fun consoles(on: CoroutineDispatcher = Dispatchers.Default) = ConsolesViewModel(repository, on).kept().also { it.state.until { s -> s.unlocks.size == lan.size } }
    private fun store(console: Console) = ConsoleStore(
        console, hen, jobs, temp.root, "0a1b2c3d", { Wire(console.address) }, web.downloader, web.downloader, catalogue = catalogue,
        packages = PackageStore(temp.root, web.downloader) { listOf(mapOf("id" to "LAPY00000", "name" to "Pacote", "version" to "2.0", "package" to "https://api.pkg-zone.com/x", "pv" to "ps5")) },
        answering = { installer(console.address)?.let { PackageInstaller.Rpi } }, installer = { installer(console.address)!! },
    )

    /** The Store's page of [console] as the app makes it. */
    private fun page(consoles: ConsolesViewModel, console: Console = a.console) = StoreViewModel(store(console), jobs, OfficialTools(temp.root, web.downloader, enabled = true), {
        if (consoles.storeStillOffered(console)) consoles.state.value.unlocks[console.id] as? Unlock.Hen else null
    }).kept()

    private fun StoreViewModel.sheetOf(id: String) = open(state.until { it.contents != null && !it.reading }.contents!!.rows.single { it.titleId == id })
    private fun StoreViewModel.end() = state.until { it.sheet?.step is StoreStep.Done || it.sheet?.step is StoreStep.Failed || it.lost }.let { s ->
        when (val step = s.sheet?.step) { is StoreStep.Done -> "done ${step.outcome}"; is StoreStep.Failed -> "failed ${step.error.failure}"; else -> "lost ${s.lost}" }
    }

    private fun Box.app(vararg files: Pair<String, String>) = apply { disk.file("$APP/sce_sys/param.json", VERSION); files.forEach { (n, t) -> disk.file("$APP/$n", t) } }
    private fun Box.all() = disk.files.mapValues { it.value.decodeToString() }.toSortedMap()

    private fun catalogue() {
        val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip -> for ((name, text) in listOf("eboot.bin" to "new", "sce_sys/param.json" to VERSION)) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()) } }
        }.toByteArray()
        val index = """{"schema":3,"apps":[{"titleid":"PPSA99999","status":"available","name":"Outro Jogo","format":"zip","size":5,"version":"1.0","content_version":"01.000.002","conflicts_with":[]}]}"""
        val detail = """{"titleid":"PPSA99999","artifact_url":"https://files.example.com/a.zip","sha256":"${hexOf("SHA-256", zip)}"}"""
        val manifest = """{"files":{"index.json":"${hexOf("SHA-256", index.toByteArray())}","apps/PPSA99999.json":"${hexOf("SHA-256", detail.toByteArray())}"},"sequence":1}"""
        val base = Catalogue.BASES[0]
        web.body(base + "manifest.json", manifest).body(base + "index.json", index).body(base + "apps/PPSA99999.json", detail).body("https://files.example.com/a.zip", zip)
            .body(base + "manifest.sig", Signature.getInstance("Ed25519").run { initSign(pair.private); update(manifest.toByteArray()); sign() })
            .body("${PackageStore.BASE}/store.db", "SQLite format 3\u0000").body("https://api.pkg-zone.com/x", "\u007FCNT and the rest")
        catalogue = Catalogue(temp.root, web.downloader, listOf(pair.public.encoded.takeLast(32).toByteArray()))
    }

    // --- A question open on the screen while the router restarts ---

    @Test fun aRemovalAgreedToIsNotDoneOnTheOtherConsole() = removal(told = false)

    /** Discovery has found both again: the billboard knows A's new address, the page open on it does not. */
    @Test fun aRemovalAgreedToIsNotDoneOnTheOtherConsoleWhenTheAppFoundBothAgain() = removal(told = true)

    private fun removal(told: Boolean) {
        a.app("eboot.bin" to "new")
        b.app("eboot.bin" to "new", "save.dat" to "of the other")
        val consoles = consoles()
        val page = page(consoles)
        page.sheetOf("PPSA99999")
        page.askRemove()
        val before = b.all()
        swapped()
        if (told) consoles.foundAgain()
        page.confirm()
        val end = page.end()
        assertEquals(end, before, b.all())
    }

    private fun ConsolesViewModel.foundAgain() { lookQuietly(); state.until { s -> s.consoles.any { it.id == a.console.id && it.address == THERE } } }

    @Test
    fun aRepairIsNotDoneOnTheOtherConsole() {
        a.app("eboot.bin" to "new")
        b.app("save.dat" to "of the other") // its own lacks a file
        val page = page(consoles())
        page.sheetOf("PPSA99999")
        val before = b.all()
        swapped()
        page.repair()
        val end = page.end()
        assertEquals(end, before, b.all())
    }

    @Test
    fun anInstallIsNotDoneOnTheOtherConsole() {
        val page = page(consoles())
        page.sheetOf("PPSA99999")
        page.askInstall(page.state.value.sheet!!.row!!.ready(false).single())
        val before = b.all()
        swapped()
        page.confirm()
        val end = page.end()
        assertEquals(end, before, b.all())
    }

    @Test fun thePackageOfTheOtherConsoleIsNotUninstalled() = packageUpdate(underWay = false)

    /** The download took long, and the router restarted meanwhile. */
    @Test fun thePackageOfTheOtherConsoleIsNotUninstalledByAnUpdateUnderWay() = packageUpdate(underWay = true)

    private fun packageUpdate(underWay: Boolean) {
        val calls = CopyOnWriteArrayList<String>()
        fun Box.has(version: String) = disk.folder("/user/app/LAPY00000").file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to version))
        a.has("01.00"); b.has("01.00")
        installer = { address ->
            object : Installer(ConsoleHttp("127.0.0.1", 1), StoreFailure.RpiClosed) {
                override val takesPath = true
                override val uninstalls = true
                override fun check() = Unit
                override fun uninstall(titleId: String) { http.opened(); calls += "${lan[address]!!.console.name} uninstall"; lan[address]!!.disk.folders -= "/user/app/$titleId" }
                override fun install(target: String) = "7".also { http.opened(); calls += "${lan[address]!!.console.name} install" }
                override fun progress(task: String) = InstallStep(true)
            }
        }
        val rpi = hen.copy(installer = PackageInstaller.Rpi)
        val page = StoreViewModel(store(a.console).apply { unlock = rpi }, jobs, OfficialTools(temp.root, web.downloader, enabled = true), { rpi }).kept()
        page.sheetOf("LAPY00000")
        page.askInstall(page.state.value.sheet!!.row!!.sources.single())
        if (underWay) sent = ::swapped else swapped()
        page.confirm()
        assertEquals("failed ConsoleLost" to emptyList<String>(), page.end() to calls.toList())
    }

    /**
     * The address goes to another console between any two requests of a job, after an outage of none or of some. It is as it
     * was; and what the job says is true of its own console, which has nothing on it that nobody will delete.
     */
    @Test
    fun aJobUnderWayTouchesNothingOfTheConsoleThatGetsItsAddress() {
        val wrong = LinkedHashSet<String>()
        for (outage in listOf(0, 1, 3)) for (what in JOBS) for (other in listOf("same", "lacking", "older", "none")) {
            var at = 1
            while (true) {
                val a = Box(a.console).before(what)
                val b = Box(b.console).apply { when (other) { "same" -> has(NEW, "of B"); "lacking" -> has(NEW, "of B", whole = false); "older" -> has(OLD, "of B") }; disk.folder(MINE) }
                val address = Address(a, b, at, outage)
                val before = b.everything()
                val unfinished = Unfinished(temp.newFile())
                val control = FakeControl { stage, done -> what == "stopped" && stage == StoreStep.Stage.Sending && done > 0 }.apply { still = { sure -> address.now().let { it != b && (it != null || !sure) } } }
                val work = StoreWork(address, control, unfinished, "0a1b2c3d", newJob = { "1" }, sleep = {}, now = { address.n * 10_000L })
                val end = runCatching { work.does(what, address.installer) }
                if (!address.over) break
                val case = "$what, outage $outage from request $at, the other has $other: ${end.map { it.message }}"
                if (b.everything() != before) wrong += "$case: ${(before - b.everything().toSet()) to (b.everything() - before.toSet())}"
                if (!truth(what, end, a)) wrong += "$case: not true of its own"
                val forgotten = a.disk.under(STAGING).filterNot { "$STAGING/0a1b2c3d/1" in unfinished.all() || unfinished.isHanded("$STAGING/0a1b2c3d/1") }
                if (forgotten.isNotEmpty()) wrong += "$case: left $forgotten"
                at++
            }
            assertTrue("$what: $at requests", at > 5)
        }
        assertEquals("${wrong.size}\n" + wrong.take(60).joinToString("\n"), 0, wrong.size)
    }

    private fun Box.before(what: String) = apply { when (what) { "install" -> {}; "repair" -> has(NEW, "of A", whole = false); "permissions" -> has(NEW, "of A").disk.run { files -= "$CUT/more.dat"; folders -= CUT; closed = mutableSetOf(APP, "$APP/eboot.bin") }; else -> has(OLD, "of A") } }

    private fun StoreWork.does(what: String, installer: Installer) = when (what) {
        "remove" -> remove("PPSA99999")
        "tool" -> putTool(TOOLS, "x.elf") { "tool".toByteArray() }
        "copy" -> removeLeftover(Leftover(Leftover.Kind.Previous, COPY, "PPSA99999", true, 6, ""))
        "package" -> installPackage(LAPY, web.downloader, installer, InetAddress.getByName("127.0.0.1"), agreedToReplace = true)
        else -> installFolder(catalogue.refresh().apps.single(), catalogue.detail("PPSA99999"), web.downloader, false, repairs = what == "repair" || what == "permissions")
    }

    /** Whether what the job says at its end is so on [a]. */
    private fun truth(what: String, end: Result<StoreOutcome>, a: Box): Boolean {
        val failed = end.exceptionOrNull() as? StoreException
        val old = a.disk.files["$APP/save.dat"]?.decodeToString()
        return when (failed?.failure) {
            null -> end.isSuccess || what == "stopped"
            StoreFailure.ConsoleLost -> if (what == "package") failed.oldRemoved == ("uninstall" in a.done) else what == "install" || old == "of A"
            StoreFailure.UpdateCut, StoreFailure.RemovalCut -> old == "of A" || a.disk.files.any { (path, text) -> path.startsWith("${failed.detail}/") && path.endsWith("/save.dat") && text.decodeToString() == "of A" }
            StoreFailure.ToolCut -> true
            else -> false
        }
    }

    /**
     * It is there, and silent when asked who it is: before one change, or from that one on. Each change needs an answer of
     * its own, none is made without, what the job then says is so, nothing is forgotten in its folder, and Try again ends it.
     */
    @Test
    fun aConsoleSilentWhenAskedWhoItIsIsNotChangedAndTryAgainEndsIt() {
        val wrong = LinkedHashSet<String>()
        fun Box.end(what: String) = listOf(APP, COPY, TOOLS).flatMap { folder -> disk.under(folder).map { "$folder/$it ${disk.files["$folder/$it"]!!.decodeToString()}" } }.sorted() to
            (what to if (what == "package") done.lastOrNull { it != "stop" } to (done.count { it == "uninstall" }) else disk.closed.orEmpty().toSet())
        for (once in listOf(true, false)) for (what in JOBS - "stopped") {
            var whole: Any? = null // how it is when nothing goes wrong
            var at = 0
            while (true) {
                val a = Box(a.console).before(what)
                val address = Address(a, a, Int.MAX_VALUE, 0)
                val unfinished = Unfinished(temp.newFile())
                var asked = 0
                var answered = false
                fun work(job: String, silent: (Int) -> Boolean) = StoreWork(
                    address, FakeControl().apply { still = { sure -> if (sure) answered = !silent(++asked); !sure || answered }; address.changing = { if (!answered) wrong += "$what, silent at $at: $it"; answered = false } },
                    unfinished, "0a1b2c3d", newJob = { job }, sleep = {}, now = { address.n * 10_000L },
                )
                val end = runCatching { work("1") { at > 0 && if (once) it == at else it >= at }.does(what, address.installer) }
                if (at > asked) break
                val case = "$what, silent at question $at${if (once) "" else " and on"}: ${end.map { it.message }}"
                if (!truth(what, end, a)) wrong += "$case: not true"
                if (what == "tool" && (end.exceptionOrNull() as? StoreException)?.failure == StoreFailure.ConsoleLost && a.disk.files["$TOOLS/x.elf"]?.decodeToString() != "of A") wrong += "$case: no tool"
                if (what == "copy" && end.isFailure && ((end.exceptionOrNull() as StoreException).deleted == true) != (a.disk.under(COPY).size < 2)) wrong += "$case: not true of what was deleted"
                if (a.disk.under(STAGING).isNotEmpty()) wrong += "$case: left ${a.disk.under(STAGING)}, handed ${unfinished.isHanded("$STAGING/0a1b2c3d/1")}"
                val again = if (at == 0) null else runCatching {
                    val work = work("2") { false }
                    // Storage lists what is there now.
                    if (what == "copy") work.leftovers().items.singleOrNull { it.path == COPY }?.let(work::removeLeftover) else work.does(what, address.installer)
                }
                val left = end.getOrNull()?.left.orEmpty()
                if (at == 0) whole = a.end(what)
                // Silent only for one of the user's files, which the job then says where it is.
                else if (left.isNotEmpty()) { if (listOf("save.dat", "more.dat").any { file -> (left + APP).none { "$it/$file" in a.disk.files || it.endsWith("/$file") && it in a.disk.files } }) wrong += "$case: $left, not all there" }
                else if (a.end(what) != whole) wrong += "$case, and again $again: ${a.end(what)}, not $whole"
                at++
            }
            assertTrue("$what: $at questions", at > 1)
        }
        assertEquals("${wrong.size}\n" + wrong.take(60).joinToString("\n"), 0, wrong.size)
    }

    /** The question before the uninstall had no answer, so nothing was asked of it; what the other console's list lacks says nothing of this one's. */
    @Test
    fun aPackageThatIsStillThereIsNotSaidToHaveBeenRemoved() {
        val wrong = ArrayList<String>()
        for (at in 0..40) {
            val a = Box(a.console).before("package")
            val address = Address(a, Box(b.console), at, 0)
            val control = FakeControl().apply { still = { sure -> address.now() == a || !sure } } // the other one is silent
            val end = runCatching { StoreWork(address, control, Unfinished(temp.newFile()), "0a1b2c3d", newJob = { "1" }, sleep = {}, now = { address.n * 10_000L }).does("package", address.installer) }
            if ((end.exceptionOrNull() as? StoreException)?.oldRemoved == true && "/user/app/LAPY00000" in a.disk.folders) wrong += "from request $at"
        }
        assertEquals(emptyList<String>(), wrong)
    }

    /** Set aside, and then its address went to another one that is silent: the job says where the app is. */
    @Test
    fun anUpdateCutBetweenItsRenamesSaysWhereTheAppIs() {
        val wrong = ArrayList<String>()
        for (what in listOf("update", "repair")) for (outage in listOf(0, 2)) for (at in 0..60) {
            val a = Box(a.console).before(what)
            val address = Address(a, Box(b.console).has(OLD, "of B"), at, outage)
            val control = FakeControl().apply { still = { sure -> address.now() == a || !sure } }
            val end = runCatching { StoreWork(address, control, Unfinished(temp.newFile()), "0a1b2c3d", newJob = { "1" }, sleep = {}, now = { address.n * 10_000L }).does(what, address.installer) }
            if (end.isFailure && APP !in a.disk.folders && (end.exceptionOrNull() as StoreException).failure != StoreFailure.UpdateCut) wrong += "$what, outage $outage from request $at: ${end.exceptionOrNull()!!.message}"
        }
        assertEquals(emptyList<String>(), wrong)
    }

    /** A job number is each console's own: the other one's install is not stopped by it. */
    @Test
    fun anInstallOfTheOtherConsoleIsNotStopped() {
        val stopped = ArrayList<Int>()
        for (at in 0..40) {
            val b = Box(b.console)
            val address = Address(Box(a.console).before("package"), b, at, 0)
            var asked = 0
            val control = FakeControl().apply { still = { sure -> address.now().let { if (it != b) true else if (asked++ % 2 == 0) !sure else false } } } // one question in two is lost
            runCatching { StoreWork(address, control, Unfinished(temp.newFile()), "0a1b2c3d", newJob = { "1" }, sleep = {}, now = { address.n * 10_000L }).does("package", address.installer) }
            if ("stop" in b.done) stopped += at
        }
        assertEquals(emptyList<Int>(), stopped)
    }

    /** It will not be changed while it is silent: that is known before the download, not after all of it was sent. */
    @Test
    fun nothingIsSentToAConsoleThatIsSilentFromTheStart() {
        val sent = JOBS.filter { it != "stopped" }.associateWith { what ->
            val a = Box(a.console).before(what)
            val address = Address(a, a, Int.MAX_VALUE, 0)
            runCatching { StoreWork(address, FakeControl().apply { still = { sure -> !sure } }, Unfinished(temp.newFile()), "0a1b2c3d", newJob = { "1" }, sleep = {}, now = { address.n * 10_000L }).does(what, address.installer) }
            a.disk.log.count { it.startsWith("upload") }
        }.filterValues { it > 0 }
        assertEquals(emptyMap<String, Int>(), sent)
    }

    /** It says who it is, and its address is the other one's before anything else is done there. */
    @Test
    fun aConsoleThatLeavesRightAfterItsAnswerLeavesNothingToTheOther() {
        val wrong = LinkedHashSet<String>()
        for (what in JOBS) {
            var at = 1
            while (true) {
                val b = Box(b.console).before(what)
                val address = Address(Box(a.console).before(what), b, Int.MAX_VALUE, 0)
                val before = b.everything()
                var asked = 0
                val control = FakeControl().apply { still = { address.now() == address.a && true.also { if (++asked == at) address.left = true } } }
                runCatching { StoreWork(address, control, Unfinished(temp.newFile()), "0a1b2c3d", newJob = { "1" }, sleep = {}, now = { address.n * 10_000L }).does(what, address.installer) }
                if (asked < at) break
                b.everything().let { if (it != before) wrong += "$what, gone after answer $at: lost ${before - it.toSet()}, new ${it - before.toSet()}" }
                at++
            }
            assertTrue("$what: $at questions", at > 2)
        }
        assertEquals("${wrong.size}\n" + wrong.take(60).joinToString("\n"), 0, wrong.size)
    }

    /** One that says it is another: nothing is made on it, a folder neither. */
    @Test
    fun novaSettingsMakeNoFolderOnTheOtherConsole() {
        val made = ArrayList<Int>()
        var at = 0
        while (true) {
            val a = Box(a.console).apply { disk.file(NovaConfig.PATH, """{"schema_version":2}""") }
            val b = Box(b.console)
            val address = Address(a, b, at, 0)
            val before = b.everything()
            runCatching { NovaConfig(address, "0a1b2c3d", { address.now() == a }, pause = {}).turnOn(setOf(NovaSetting.LanAccess)) }
            if (!address.over) break
            if (b.everything() != before) made += at
            at++
        }
        assertEquals(emptyList<Int>(), made)
    }

    /** What was done by each of a console's own programs, and its disk. */
    private fun Box.everything() = disk.files.map { "${it.key} ${it.value.decodeToString().take(60)}" }.sorted() + disk.folders.sorted() + disk.opened + done

    /** One of each kind of thing a job changes, on both consoles by the same names. */
    private fun Box.has(version: String, save: String, whole: Boolean = true) = apply {
        disk.file("$APP/sce_sys/param.json", version).file("$APP/save.dat", save).file("$TOOLS/x.elf", save).file("$COPY/a", "old").file("$COPY/b", "old")
            .folder("/user/app/LAPY00000").file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to "01.00"))
            .file("$CUT/more.dat", save)
        if (whole) disk.file("$APP/eboot.bin", "new")
    }

    /** One address: [a]'s until request [at], nobody's for [outage] of them, then [b]'s. */
    private class Address(val a: Box, val b: Box, val at: Int, val outage: Int) : ConsoleFiles {
        var n = 0
        /** Whether [a] was no longer there for something. */
        var over = false
        /** [b] has it already, whatever [at]. */
        var left = false
        fun now() = if (n < at && !left) a else (if (n < at + outage && !left) null else b).also { over = true }
        fun next() = now().also { n++ }
        /** Who has the connection of the request being asked about: one that leaves meanwhile answers no more, and nobody else does. */
        private var open: Box? = null
        override fun <T> asking(ask: () -> Unit, request: () -> T): T {
            open = now()
            try { if (open != null) ask(); return request() } finally { open = null }
        }
        private fun disk() = next()?.takeIf { it == (open ?: it) }?.disk ?: throw FtpException("no answer")
        /** Told of each change but those in the job's own folder and to what is only on its way. */
        var changing: (String) -> Unit = {}
        private fun change(call: String, path: String) = disk().also { if (path != MINE && !path.startsWith("$MINE/") && !path.endsWith("-new")) changing("$call $path") }
        override fun list(dir: String, maxBytes: Int) = disk().list(dir, maxBytes)
        override fun listAll(dir: String): List<FtpEntry> = disk().listAll(dir)
        override fun fetch(path: String, maxBytes: Int) = disk().fetch(path, maxBytes)
        override fun size(path: String) = disk().size(path)
        override fun store(path: String, bytes: ByteArray) = change("store", path).store(path, bytes)
        override fun copyRange(path: String, offset: Long, length: Long, sink: OutputStream) = disk().copyRange(path, offset, length, sink)
        override fun upload(path: String, write: (OutputStream) -> Unit) = change("upload", path).upload(path, write)
        override fun delete(path: String) = change("delete", path).delete(path)
        override fun makeDir(path: String) = disk().makeDir(path)
        override fun removeDir(path: String) = change("rmdir", path).removeDir(path)
        override fun rename(from: String, to: String) = change("rename", to).rename(from, to)
        override fun openToAll(path: String) = change("open", path).openToAll(path)

        val installer = object : Installer(ConsoleHttp("127.0.0.1", 1), StoreFailure.RpiClosed) {
            private fun box() = now().also { if (it != null) http.opened() }.let { there -> next().takeIf { it == there } } ?: throw StoreException(silent)
            override val takesPath = true
            override val uninstalls = true
            override fun check() { box() }
            override fun uninstall(titleId: String) { box().run { changing("uninstall"); done += "uninstall"; disk.folders -= "/user/app/$titleId" } }
            override fun install(target: String) = "7".also { box().run { changing("install"); done += "install"; if (target !in disk.files) throw StoreException(StoreFailure.Refused) } }
            // The other one has a task of the same number, which failed.
            override fun progress(task: String) = if (box() == a) InstallStep(polls++ > 2) else throw StoreException(StoreFailure.Refused)
            override fun stop(task: String) = box().done.add("stop")
            private var polls = 0
        }
    }

    /** Both had the same update, so both have an earlier copy with one name and one size. */
    @Test
    fun aCopyOnTheOtherConsoleIsNotDeletedInStorage() {
        a.app("eboot.bin" to "new").disk.file("$COPY/eboot.bin", "old")
        b.app("eboot.bin" to "new").disk.file("$COPY/eboot.bin", "OLD")
        val consoles = consoles()
        val stores = { consoles.state.value.consoles.associateWith { store(it) } }
        val page = StorageViewModel(stores(), jobs, { consoles.answeringHen(it.id); stores() }).kept()
        val one = page.state.until { !it.busy && it.left != null }.left!!.items.single()
        assertEquals(a.console.id, page.state.value.chosen!!.id)
        page.ask(one)
        swapped()
        page.agree()
        val note = page.state.until { !it.busy && it.note != null }.note
        assertEquals("$note", "OLD", b.disk.files["$COPY/eboot.bin"]?.decodeToString())
    }

    /** Confirmed, and waiting for another console's job to end: nobody is asked again when its turn comes. */
    @Test
    fun aJobThatWaitedItsTurnIsNotDoneOnTheOtherConsole() {
        a.app("eboot.bin" to "new")
        b.app("eboot.bin" to "new")
        val gate = CountDownLatch(1)
        jobs.start(b.console, "Um jogo grande") { gate.await(); StoreOutcome(R.string.hbstore_installed) }
        val page = page(consoles())
        page.sheetOf("PPSA99999")
        page.askRemove()
        page.confirm()
        val before = b.all()
        swapped()
        gate.countDown()
        val end = page.end()
        assertEquals(end, before, b.all())
    }

    /** The page, open since before, reads the other console and shows it as its own. */
    @Test
    fun thePageDoesNotShowTheOtherConsolesAppsAsItsOwn() {
        b.app("eboot.bin" to "new")
        val consoles = consoles()
        val page = page(consoles)
        page.state.until { it.contents != null && !it.reading }
        swapped()
        consoles.foundAgain()
        page.readAgain()
        val s = page.state.until { !it.reading || it.lost }
        assertEquals(true, s.lost || s.error != null || s.contents!!.rows.single { it.titleId == "PPSA99999" }.installedAs == null)
    }

    /**
     * The addresses change while an update is being sent: it stops and says that the console did not answer, not that it lost
     * its unlock, and once found at its new address the same update ends there. The other one is as it was all along.
     */
    @Test
    fun anUpdateTheAddressesChangedUnderEndsWhereTheConsoleIsNow() {
        a.before("update")
        b.app("eboot.bin" to "new", "save.dat" to "of B")
        val consoles = consoles()
        val page = page(consoles)
        consoles.openConsole(a.console.id)
        val before = b.all()
        sent = { sent = {}; swapped() }
        page.sheetOf("PPSA99999")
        page.askInstall(page.state.value.sheet!!.row!!.sources.single())
        page.confirm()
        val end = page.end()
        assertTrue(end, end == "failed ConsoleLost" || end.startsWith("lost"))
        page.state.until { it.lost }
        assertEquals(R.string.session_error_unreachable, consoles.state.value.selected!!.closed)
        assertEquals(before, b.all())

        runBlocking { page.viewModelScope.coroutineContext.job.cancelAndJoin() } // lost, it closed
        consoles.state.until { s -> s.unlocks.keys.contains(a.console.id) && s.consoles.any { it.id == a.console.id && it.address == THERE } }
        val now = page(consoles, a.console.copy(address = THERE))
        now.sheetOf("PPSA99999")
        now.askInstall(now.state.value.sheet!!.row!!.sources.single())
        now.confirm()
        val again = now.end()
        assertTrue(again, again.startsWith("done"))
        assertEquals(before to listOf(VERSION, "of A"), b.all() to listOf("sce_sys/param.json", "save.dat").map { a.disk.files["$APP/$it"]?.decodeToString() })
        assertEquals(emptySet<String>(), a.disk.under(STAGING))
    }

    // --- Nothing open: the console that was there is off, and the other one is turned on and gets its address ---

    @Test
    fun aConsoleThatIsOffIsNotOfferedAtAnAddressTheOtherOneHas() {
        lan.remove(THERE) // only A is on
        b.app("eboot.bin" to "new")
        val consoles = consoles()
        lan[HERE] = b // A is off, B on, with the address A had
        consoles.lookQuietly()
        val s = consoles.state.until { s -> s.consoles.any { it.id == b.console.id } }
        assertEquals(listOf(ConsoleState.Unknown, ConsoleState.Ready), s.consoles.map { it.state })
        consoles.openConsole(a.console.id)
        var to: Console? = null
        consoles.openStore(a.console) { to = it }
        val until = System.nanoTime() + 2_000_000_000
        while (to == null && System.nanoTime() < until) Thread.sleep(10)
        val rows = to?.let { page(consoles, it).state.until { it.contents != null && !it.reading }.contents!!.rows }
        assertEquals(null, to?.name)
    }

    /** On its card: what is typed or pressed there is for that one, which is then found where it is now. */
    @Test
    fun aPinOrAWakeUpDoesNotReachTheOtherConsole() {
        for (what in listOf<(ConsolesViewModel) -> Unit>({ it.register("12345678", "AQIDBAUGBwg=") }, { it.wake() })) {
            lan[HERE] = a; lan[THERE] = b
            val consoles = consoles(Dispatchers.Unconfined) // the look its card begins is over before the addresses change
            consoles.openConsole(a.console.id)
            swapped()
            what(consoles)
            assertEquals(ConsolesError.NoAnswer, consoles.state.until { it.selected!!.error != null }.selected!!.error)
            assertEquals(emptyList<String>(), reached)
            consoles.state.until { s -> s.consoles.any { it.id == a.console.id && it.address == THERE && it.state == ConsoleState.Ready } }
        }
    }

    // --- Payloads and NOVA ---

    @Test
    fun aPayloadIsNotRunNorSetToStartOnTheOtherConsole() {
        for (box in listOf(a, b)) box.disk.file("/data/etaHEN/payloads/x.elf", "payload of ${box.console.name}")
        val sent = CopyOnWriteArrayList<String>()
        val loader = object : LoaderSender {
            override fun send(host: String, port: Int, bytes: ByteArray): LoaderResult { sent += "${lan[host]!!.console.name}: ${bytes.decodeToString()}"; return LoaderResult(true) }
        }
        val consoles = consoles()
        val page = PayloadsViewModel(a.console, repository::isStill, Wire(a.console.address), loader, hen = { consoles.answeringHen(a.console.id) }).kept()
        val item = (page.state.until { it is PayloadsState.Ready } as PayloadsState.Ready).items.single()
        page.askExecute(item)
        swapped()
        page.confirm()
        val run = page.message.until { it != null }
        val before = b.all()
        page.askBoot(item, true)
        page.confirm()
        val boot = page.message.until { it != null }
        assertEquals(emptyList<String>() to before, sent.filter { it.startsWith(b.console.name) } to b.all())
    }

    @Test
    fun novaIsNotSentToNorPairedWithTheOtherConsole() {
        withNova()
        lan["127.0.0.1"] = a // the loader is a real port
        val sala = a.console.copy(address = "127.0.0.1")
        val nova = FakeNovaHen().apply { publish("0.1.0", 1) }
        for (box in listOf(a, b)) box.disk.file(NovaConfig.PATH, """{"schema_version":2}""")
        val bridge = FakeNovaTransport().apply { down = IOException("connection refused"); version = "0.1.0" }
        var print: (String) -> Unit = {}
        val loader = FakeLoaderPort(PS5_ELF.size) { print = it; bridge.down = null }
        bridge.route = { method, id -> if (method == "auth.pair.begin") print("NOVA pairing code for '$NOVA_CLIENT_NAME': 482913"); happyPath(method, id) }
        val pairing = FakeNovaStore(DeviceCredential("dev-of-A", "f".repeat(64), setOf(Scope.READ_SYSTEM)))
        try {
            NovaReleases(temp.root, nova.web.downloader).run { agree(find(NovaConsole.Ps5)) }
            val setup = NovaSetup(NovaReleases(temp.root, nova.web.downloader), pairing, scope, "0a1b2c3d", { bridge }, repository::isStill, { listOf(Wire(it.address)) }, { false }, io = Dispatchers.IO, loaderPort = loader.port, probeMs = 1_000, bridgeWaitMs = 1_000, settle = {})
            val before = b.all()
            lan["127.0.0.1"] = b
            setup.connect(sala, lanAccepted = true, notices = true)
            val end = setup.job.until { it is NovaJob.Ended } as NovaJob.Ended
            assertEquals(Triple(0, before, "dev-of-A"), Triple(loader.received.size, b.all(), pairing.credential!!.deviceId))
        } finally {
            loader.close()
            withoutNova()
        }
    }

    private companion object {
        const val HERE = "192.0.2.20"
        const val THERE = "192.0.2.21"
        const val APP = "/data/homebrew/PPSA99999"
        const val COPY = "/data/orbislink/previous/PPSA99999-1"
        const val CUT = "/data/orbislink/previous/PPSA99999-moving-1"
        const val VERSION = """{"titleId":"PPSA99999","contentVersion":"01.000.002"}"""
        const val NEW = VERSION
        const val OLD = """{"titleId":"PPSA99999","contentVersion":"01.000.001"}"""
        const val STAGING = "/data/orbislink/staging"
        const val MINE = "$STAGING/0a1b2c3d"
        const val TOOLS = "/data/etaHEN/payloads"
        val JOBS = listOf("install", "update", "stopped", "repair", "permissions", "remove", "package", "copy", "tool")
        val LAPY = PackageApp("LAPY00000", "Pacote", "", "", "2.0", "", "", "", "", "https://api.pkg-zone.com/x", "", "", "", "")
    }
}
