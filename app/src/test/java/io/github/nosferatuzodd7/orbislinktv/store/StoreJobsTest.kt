package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps4
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyPairGenerator
import java.security.Signature
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowSystemClock

/** One job at a time, on real threads: the work blocks. */
@RunWith(RobolectricTestRunner::class)
class StoreJobsTest {
    @get:Rule val temp = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.Default)
    private var clock = 0L
    private val jobs = StoreJobs(scope, { _, _ -> true }, now = { clock })
    private val started = CountDownLatch(1)
    private val gate = CountDownLatch(1)

    private fun <T : StoreJob> ended(type: Class<T>): T = runBlocking { withTimeout(10_000) { type.cast(jobs.state.first { it !is StoreJob.Running && it != null })!! } }

    /** Runs until cancelled. */
    private fun endless(control: JobControl): StoreOutcome {
        started.countDown()
        while (true) { control.check(); Thread.sleep(5) }
    }

    @Test
    fun aSecondJobIsNotStartedWhileOneRuns() {
        assertTrue(jobs.start(Ps5, "um") { started.countDown(); gate.await(); StoreOutcome(R.string.hbstore_installed) })
        assertFalse(jobs.start(Ps5, "dois") { throw AssertionError("two at once") })
        assertNull(jobs.taken(Ps5)) // a running one stays
        assertTrue(jobs.state.value is StoreJob.Running)
        gate.countDown()
        assertEquals("um", ended(StoreJob.Done::class.java).name)
        assertTrue(jobs.start(Ps5, "dois") { throw StoreException(StoreFailure.ConsoleLost) })
        assertEquals(StoreFailure.ConsoleLost, ended(StoreJob.Failed::class.java).error.failure)
        jobs.taken(Ps5)
        assertNull(jobs.state.value)
    }

    /** Two consoles ask while a third works: each in its turn, one given up never, and one whose console a page reads only after that. */
    @Test
    fun whatWaitsBeginsInTheOrderAsked() {
        val begun = java.util.concurrent.CopyOnWriteArrayList<String>()
        val consoles = (1..4).map { Ps5.copy(id = "0A1B2C3D4E6$it") }
        fun queue(at: Console) = jobs.queue(StoreJob.Running(at, at.id)) { jobs.start(at, at.id) { begun += at.id; StoreOutcome(R.string.hbstore_installed) } }
        jobs.start(Ps5, "um") { gate.await(); StoreOutcome(R.string.hbstore_installed) }
        val reading = kotlinx.coroutines.Job()
        jobs.reads(consoles[1], reading)
        consoles.forEach(::queue)
        assertEquals(consoles, jobs.waiting.value.map { it.console })
        val third = jobs.waiting.value[2]
        assertTrue(jobs.giveUp(third))
        assertFalse(jobs.giveUp(third))
        gate.countDown()
        runBlocking { withTimeout(10_000) { jobs.waiting.first { it.size == 2 } } }
        Thread.sleep(200)
        assertEquals(listOf(consoles[0].id), begun)
        reading.complete()
        runBlocking { withTimeout(10_000) { jobs.waiting.first { it.isEmpty() }; jobs.state.first { it is StoreJob.Done && it.console == consoles[3] } } }
        assertEquals(listOf(0, 1, 3).map { consoles[it].id }, begun)
        assertTrue(listOf(Ps5, consoles[0], consoles[1], consoles[3]).all { jobs.taken(it) is StoreJob.Done })
    }

    /** Nobody saw how the first one went when the second one on the same console began. */
    @Test
    fun twoEndsOfOneConsoleAreBothTold() {
        jobs.start(Ps5, "um") { throw StoreException(StoreFailure.ConsoleLost) }
        ended(StoreJob.Failed::class.java)
        jobs.start(Ps5, "dois") { StoreOutcome(R.string.hbstore_installed) }
        ended(StoreJob.Done::class.java)
        jobs.start(Ps4, "de outra") { StoreOutcome(R.string.hbstore_installed) }
        runBlocking { withTimeout(10_000) { jobs.state.first { it is StoreJob.Done && it.console == Ps4 } } }
        assertEquals(listOf("um", "dois", null), List(3) { jobs.taken(Ps5)?.name })
        assertEquals("de outra", jobs.taken(Ps4)?.name)
    }

    /** One app asked for on three consoles, the first under way, and another app that waits for the second. */
    @Test
    fun oneIsGivenUpOnOneConsoleOrOnAllAndNothingElseIs() {
        val (a, b, c) = (1..3).map { Ps5.copy(id = "0A1B2C3D4E6$it") }
        fun ask(at: Console, name: String, several: Boolean = true) =
            jobs.queue(StoreJob.Running(at, name, titleId = name, several = several)) { jobs.start(at, name, titleId = name, several = several, work = ::endless) }
        fun waiting() = jobs.waiting.value.map { it.console.id to it.name }
        ask(a, "app")
        started.await(5, TimeUnit.SECONDS)
        runBlocking { withTimeout(10_000) { jobs.waiting.first { it.isEmpty() } } }
        ask(b, "app"); ask(b, "other"); ask(c, "app"); ask(c, "app", several = false)
        assertEquals(5, jobs.all().size)
        jobs.stop("app", b)
        assertEquals(listOf(b.id to "other", c.id to "app", c.id to "app"), waiting())
        assertFalse((jobs.state.value as StoreJob.Running).cancelling)
        jobs.stop("app")
        runBlocking { withTimeout(10_000) { jobs.state.first { it is StoreJob.Running && it.name == "other" }; jobs.waiting.first { it.size == 1 } } }
        assertEquals("only what was asked for together", listOf(c.id to "app"), waiting())
        val end = jobs.taken(a)
        assertTrue(end is StoreJob.Cancelled && end.several && end.titleId == "app")
        scope.cancel()
    }

    @Test
    fun cancellingOrTheScopesEndStopsTheWork() {
        jobs.start(Ps5, "um", work = ::endless)
        started.await(5, TimeUnit.SECONDS)
        jobs.cancel(Ps5)
        ended(StoreJob.Cancelled::class.java)

        val running = CountDownLatch(1)
        jobs.start(Ps5, "dois") { running.countDown(); endless(it) }
        running.await(5, TimeUnit.SECONDS)
        scope.cancel()
        ended(StoreJob.Cancelled::class.java)
        jobs.start(Ps5, "tarde") { throw AssertionError("the scope is over") }
        ended(StoreJob.Cancelled::class.java) // never left "running"
    }

    // A fast "busy" comes well within the time in which nothing more of a stage is told.
    @Test
    fun thatAJobCanBeStoppedIsToldAtOnce() {
        jobs.start(Ps5, "um") { control ->
            control.at(Stage.Installing, 0, 10, stoppable = false)
            control.at(Stage.Installing, 0, 10)
            endless(control)
        }
        started.await(5, TimeUnit.SECONDS)
        jobs.cancel(Ps5)
        ended(StoreJob.Cancelled::class.java)
        scope.cancel()
    }

    // Looked at while nexHEN's package server was off, and known only by a port that etaHEN shares: turned on since, it is found.
    @Test
    fun anInstallAsksWhoAnswersNowWhateverTheLookFound() {
        val web = FakeStoreWeb().body("${PackageStore.BASE}/store.db", "SQLite format 3\u0000").body("https://api.pkg-zone.com/x", "\u007FCNT and the rest")
        val packages = PackageStore(temp.root, web.downloader) { listOf(mapOf("id" to "LAPY00000", "name" to "Jogo de Exemplo", "package" to "https://api.pkg-zone.com/x", "pv" to "ps5")) }
        val disk = FakeConsole()
        // Its real port, on an address of this machine that nothing else uses.
        FakeInstallerPort("127.0.0.77", PackageInstaller.NexhenPs5.port) { call, _ ->
            200 to if (call == "GET /state") """{"items":[]}""" else """{"status":"fail","error":"example words"}"""
        }.use {
            val store = ConsoleStore(Ps5.copy(address = "127.0.0.77"), Unlock.Hen("etaHEN", null, port = 1337), jobs, temp.root, "0a1b2c3d", { disk }, web.downloader, web.downloader, packages = packages)
            assertTrue(store.install(store.refresh().rows.single().sources.single(), agreedToReplace = false))
            val error = ended(StoreJob.Failed::class.java).error
            assertEquals("${error.failure} ${it.asked}", "example words", error.detail)
        }
        scope.cancel()
    }

    // Reaching the thread's handler ends the app on Android.
    @Test
    fun aJobThatBreaksInAnUnforeseenWayIsAFailure() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        var caught: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, e -> caught = e }
        try {
            jobs.start(Ps5, "um") { throw IllegalStateException() }
            assertEquals(StoreFailure.Unexpected, (ended(StoreJob::class.java) as StoreJob.Failed).error.failure)
            Thread.sleep(200)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
        assertNull(caught)
    }

    @Test
    fun pastThePointOfNoReturnACancelIsNotTaken() {
        jobs.start(Ps5, "um") { it.at(Stage.HomeScreen, stoppable = false); started.countDown(); gate.await(); it.check(); StoreOutcome(R.string.hbstore_installed) }
        started.await(5, TimeUnit.SECONDS)
        jobs.cancel(Ps5)
        assertFalse((jobs.state.value as StoreJob.Running).cancelling)
        gate.countDown()
        ended(StoreJob.Done::class.java)
    }

    @Test
    fun progressTellsTheStageTheBytesAndTheSpeedOfTheLastSeconds() {
        jobs.start(Ps5, "um") { control ->
            for (second in 0L..10L) { clock = second * 1_000; control.at(Stage.Sending, if (second < 5) 0 else (second - 5) * 1_000_000, 6_000_000) }
            clock += 10
            control.at(Stage.Sending, 5_100_000, 6_000_000) // too soon to be told
            started.countDown(); gate.await(); StoreOutcome(R.string.hbstore_installed)
        }
        started.await(5, TimeUnit.SECONDS)
        assertEquals(StoreJob.Running(Ps5, "um", Stage.Sending, 5_000_000, 6_000_000, bytesPerSecond = 1_000_000), jobs.state.value)
        gate.countDown()
    }

    // The whole way from a row to the console, through what the screen will call.
    @Test
    fun aConsolesStoreRefreshesAndRunsItsJobs() {
        val web = FakeStoreWeb()
        val console = FakeConsole().file("/data/homebrew/PPSA99999/eboot.bin", "x")
        val app = PackageStore.packagesIn(listOf(mapOf("id" to "PPSA99998", "package" to "https://api.pkg-zone.com/x")))
        val database = "SQLite format 3\u0000".toByteArray()
        web.body("${PackageStore.BASE}/api.php?db_check_hash=true", """{"hash":"${hexOf("MD5", database)}"}""").body("${PackageStore.BASE}/store.db", database)
        var answering: PackageInstaller? = null
        val store = ConsoleStore(
            Ps5.copy(address = "127.0.0.1"), Unlock.Hen("HEN", null), jobs, temp.root, "0a1b2c3d", { console }, web.downloader, web.downloader,
            packages = PackageStore(temp.root, web.downloader) { listOf(mapOf("id" to app[0].titleId, "package" to app[0].packageUrl)) },
            answering = { answering },
            installed = { throw AssertionError("none of these installs") },
        )
        val contents = store.refresh()
        assertEquals(StoreFailure.CatalogueSilent, contents.catalogue.error?.failure) // one store down, the other shows
        val source = contents.rows.single().sources.single()
        assertEquals(StoreFailure.NoInstallerPs5, store.silent)
        store.install(source, agreedToReplace = false)
        assertEquals(StoreFailure.NoInstallerPs5, ended(StoreJob.Failed::class.java).error.failure)
        jobs.taken(Ps5)
        // What installs is what answers then, not what the probe found when the page opened.
        answering = PackageInstaller.EtahenDpi2
        store.install(source, agreedToReplace = false)
        assertEquals(StoreFailure.DpiOff, ended(StoreJob.Failed::class.java).error.failure) // nothing listens there in this test
        jobs.taken(Ps5)
        store.remove(contents.rows.single().copy(titleId = "PPSA99999"))
        assertEquals("/data/orbislink/removed/PPSA99999", ended(StoreJob.Done::class.java).outcome.detail)
    }

    // Nothing says how it went: it is not offered to that console again until it lists it with a version, or hours have gone by.
    @Test
    fun whatWasGivenToAConsoleAndCannotBeFollowedIsOnItsWayThere() {
        val web = FakeStoreWeb().body("${PackageStore.BASE}/store.db", "SQLite format 3\u0000").body("https://api.pkg-zone.com/x", "\u007FCNT and the rest")
        val packages = PackageStore(temp.root, web.downloader) { listOf(mapOf("id" to "LAPY00000", "package" to "https://api.pkg-zone.com/x", "pv" to "ps5")) }
        val console = FakeConsole()
        fun store(at: Console, files: FakeConsole) = ConsoleStore(
            at.copy(address = "127.0.0.1"), Unlock.Hen("HEN", null), jobs, temp.root, "0a1b2c3d", { files }, web.downloader, web.downloader, packages = packages, answering = { PackageInstaller.EtahenDpi2 },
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
        val store = store(Ps5, console)
        val row = { store.refresh().rows.single() }
        fun offered() = row().let { it.doubt to it.ready(false).size }
        val source = row().sources.single()
        fun give() {
            store.install(source, agreedToReplace = false)
            runBlocking { withTimeout(10_000) { jobs.state.first { (it as? StoreJob.Running)?.stage == Stage.Installing } } }
            jobs.cancel(Ps5)
            assertEquals(R.string.hbstore_install_followed, ended(StoreJob.Done::class.java).outcome.message)
            jobs.taken(Ps5)
        }
        give()

        assertEquals(Doubt.OnItsWay to 0, offered())
        assertEquals(null to 1, store(Ps5.copy(id = "0A1B2C3D4E6F"), FakeConsole()).refresh().rows.single().let { it.doubt to it.ready(false).size })
        store.install(source, agreedToReplace = false) // from a list read before
        assertEquals(StoreFailure.AlreadyDownloading, ended(StoreJob.Failed::class.java).error.failure)
        jobs.taken(Ps5)

        clock += 3 * 3_600_000
        assertEquals(null to 1, offered())
        clock -= 3 * 3_600_000
        console.folder("/user/app/LAPY00000")
        assertEquals(Doubt.OnItsWay to 0, offered())
        console.file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to "01.00"))
        assertEquals(InstalledAs.Package, row().installedAs)
        console.folders -= "/user/app/LAPY00000" // deleted there since
        assertEquals(null to 1, offered())

        // Its file deleted by the user in Settings: the console no longer has what to install.
        give()
        val file = store.leftovers { true }.items.last { it.kind == Leftover.Kind.Handed }
        console.refuses = { it.startsWith("delete ") }
        store.removeLeftover(file)
        ended(StoreJob.Failed::class.java)
        jobs.taken(Ps5)
        assertEquals(Doubt.OnItsWay to 0, offered())
        console.refuses = { false }
        store.removeLeftover(file)
        ended(StoreJob.Done::class.java)
        assertEquals(null to 1, offered())
    }

    // Two hours of the console's, that the TV may have slept through.
    @Test
    fun whatIsOnItsWayIsNotSoForLongerWhenTheTvSleeps() {
        val jobs = StoreJobs(scope, { _, _ -> true })
        jobs.handedOver(Ps5, "LAPY00000")
        assertTrue(jobs.isOnItsWay(Ps5, "LAPY00000"))
        ShadowSystemClock.simulateDeepSleep(Duration.ofHours(3))
        assertFalse(jobs.isOnItsWay(Ps5, "LAPY00000"))
    }

    // An open Store shows it too, under the app's name: the app itself stays.
    @Test
    fun aDeletionInStorageIsNotSaidToRemoveTheApp() {
        val console = FakeConsole().file("/data/homebrew/PPSA99999/eboot.bin", "x").file("/data/orbislink/previous/PPSA99999-1/eboot.bin", "x")
        val store = ps4Store(console)
        val copy = store.leftovers { true }.items.single()
        console.refuses = { if (it.startsWith("delete ")) gate.await(); false }
        assertTrue(store.removeLeftover(copy))
        val context = RuntimeEnvironment.getApplication()
        val running = jobs.state.value as StoreJob.Running
        assertFalse(running.stoppable)
        assertTrue("OrbisLink" in context.getString(running.stage.label))
        gate.countDown()
        val end = ended(StoreJob.Done::class.java)
        assertTrue("OrbisLink" in end.outcome.text(context, end.name))
        assertEquals(setOf("PPSA99999/eboot.bin"), console.under("/data/homebrew"))
    }

    @Test
    fun aDeletionInStorageThatStoppedHalfWayIsNotSaidToBeOfTheApp() {
        for (language in listOf("en", "pt-rPT")) for (lost in listOf(true, false)) {
            RuntimeEnvironment.setQualifiers(language)
            val console = FakeConsole().file("/data/homebrew/PPSA99999/eboot.bin", "x")
                .file("/data/orbislink/previous/PPSA99999-1/a.bin", "x").file("/data/orbislink/previous/PPSA99999-1/b.bin", "x")
            val store = ps4Store(console)
            val copy = store.leftovers { true }.items.single()
            var deletes = 0
            val second = { call: String -> call.startsWith("delete ") && call.endsWith(".bin") && ++deletes == 2 }
            if (lost) console.loses = { if (second(it)) console.gone = true; console.gone } else console.refuses = second
            assertTrue(store.removeLeftover(copy))
            val end = ended(StoreJob.Failed::class.java)
            assertEquals(true, end.error.deleted)
            val text = end.error.text(RuntimeEnvironment.getApplication(), end.name)
            assertTrue(text, "OrbisLink" in text)
            jobs.taken(end.console)
        }
    }

    private val rpiWeb = FakeStoreWeb().body("${PackageStore.BASE}/store.db", "SQLite format 3\u0000").body("https://api.pkg-zone.com/x", "\u007FCNT and the rest")

    /** A PS4's Store, whose installer removes the installed LAPY00000 (0.90) for its 1.0. */
    private fun ps4Store(console: FakeConsole, jobs: StoreJobs = this.jobs, onUninstall: () -> Unit = { console.folders -= "/user/app/LAPY00000" }, onInstall: () -> Unit = {}) = ConsoleStore(
        Ps4.copy(address = "127.0.0.1"), Unlock.Hen("GoldHEN", null, installer = PackageInstaller.Rpi), jobs, temp.root, "0a1b2c3d", { console }, rpiWeb.downloader, rpiWeb.downloader,
        packages = PackageStore(temp.root, rpiWeb.downloader) { listOf(mapOf("id" to "LAPY00000", "version" to "1.0", "package" to "https://api.pkg-zone.com/x")) }, answering = { PackageInstaller.Rpi },
        installer = {
            object : Installer(ConsoleHttp("127.0.0.1", 1), StoreFailure.RpiClosed) {
                override val takesPath = true
                override val uninstalls = true
                override fun check() = Unit
                override fun uninstall(titleId: String) = onUninstall()
                override fun install(target: String) = "7".also { onInstall() }
                override fun progress(task: String) = InstallStep(true)
            }
        },
    )

    private fun oldOnPs4() = FakeConsole().file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to "00.90")).folder("/user/app/LAPY00000")

    private fun ConsoleStore.update() = install(refresh().rows.single().sources.single(), agreedToReplace = true)

    // It failed with nobody at the page, and the app was closed before the user came back.
    @Test
    fun aReplacementThatFailedIsKnownAtTheNextStartUntilItWasSaid() {
        val console = oldOnPs4()
        ps4Store(console, onInstall = { throw StoreException(StoreFailure.CouldNotFetch) }).update()
        assertTrue(ended(StoreJob.Failed::class.java).error.oldRemoved)
        val next = ps4Store(console, StoreJobs(scope, { _, _ -> true }))
        assertEquals(listOf("LAPY00000"), next.refresh().cut)
        next.told("LAPY00000")
        assertEquals(emptyList<String>(), next.refresh().cut)
    }

    // Refused, it was never done: gone later, it went by the user. Without an answer, the console may only have been slow.
    @Test
    fun aRemovalTheConsoleRefusedIsNotSaidToBeDone() {
        for ((failure, cut) in listOf(StoreFailure.Running to emptyList(), StoreFailure.RpiClosed to listOf("LAPY00000"))) {
            val console = oldOnPs4()
            val store = ps4Store(console, onUninstall = { throw StoreException(failure) })
            store.update()
            assertEquals(failure to false, ended(StoreJob.Failed::class.java).error.let { it.failure to it.oldRemoved })
            jobs.taken(Ps4)
            console.folders -= "/user/app/LAPY00000"
            assertEquals("$failure", cut, store.refresh().cut)
        }
    }

    // The app is closed once the installed version is gone: its next start says so, until that was shown.
    @Test
    fun aReplacementThatNeverEndedIsKnownAtTheNextStart() {
        val console = oldOnPs4()
        ps4Store(console, onInstall = { started.countDown(); gate.await() }).update()
        assertTrue(started.await(5, TimeUnit.SECONDS))
        val next = ps4Store(console, StoreJobs(scope, { _, _ -> true }))
        assertEquals(listOf("LAPY00000"), next.refresh().cut)
        console.refuses = { it == "list /user/app" }
        assertEquals(emptyList<String>(), next.refresh().cut) // not known
        console.refuses = { false }
        assertEquals(listOf("LAPY00000"), next.refresh().cut)
        next.told("LAPY00000")
        assertEquals(emptyList<String>(), next.refresh().cut)

        // One that ended says it itself, and one whose app is there needs nothing said, then or later.
        Unfinished(File(temp.root, "staged-${Ps4.id}")).replace("LAPY00000")
        gate.countDown()
        ended(StoreJob.Done::class.java)
        assertEquals(emptyList<String>(), next.refresh().cut)
        Unfinished(File(temp.root, "staged-${Ps4.id}")).replace("LAPY00000")
        console.folder("/user/app/LAPY00000")
        assertEquals(emptyList<String>(), next.refresh().cut)
        console.folders -= "/user/app/LAPY00000"
        assertEquals(emptyList<String>(), next.refresh().cut)
    }

    // Each console has its own list of what this TV was still sending; what an installer was given is in none.
    @Test
    fun anInstallClearsOnlyWhatThisTvWasStillSendingThere() {
        val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip -> for (name in listOf("eboot.bin", "sce_sys/param.json")) { zip.putNextEntry(ZipEntry(name)); zip.write("{}".toByteArray()) } }
        }.toByteArray()
        val index = """{"schema":3,"apps":[{"titleid":"PPSA99999","status":"available","name":"Jogo de Exemplo","format":"zip","size":5}]}"""
        val detail = """{"titleid":"PPSA99999","artifact_url":"https://files.example.com/a.zip","sha256":"${hexOf("SHA-256", zip)}"}"""
        val manifest = """{"files":{"index.json":"${hexOf("SHA-256", index.toByteArray())}","apps/PPSA99999.json":"${hexOf("SHA-256", detail.toByteArray())}"},"sequence":1}"""
        val base = Catalogue.BASES[0]
        val web = FakeStoreWeb().body(base + "manifest.json", manifest).body(base + "index.json", index).body(base + "apps/PPSA99999.json", detail).body("https://files.example.com/a.zip", zip)
            .body(base + "manifest.sig", Signature.getInstance("Ed25519").run { initSign(pair.private); update(manifest.toByteArray()); sign() })
        var told = 0
        val console = FakeConsole()
        for (job in 1..3) console.file("/data/orbislink/staging/0a1b2c3d/$job/LAPY00000.pkg", "$job")
        val store = ConsoleStore(
            Ps5, Unlock.Hen("HEN", null), jobs, temp.root, "0a1b2c3d", { console }, web.downloader, web.downloader,
            catalogue = Catalogue(temp.root, web.downloader, listOf(pair.public.encoded.takeLast(32).toByteArray())),
            installed = { told++ },
        )
        Unfinished(File(temp.root, "staged-${Ps5.id}")) += "/data/orbislink/staging/0a1b2c3d/2"
        Unfinished(File(temp.root, "staged-another")) += "/data/orbislink/staging/0a1b2c3d/3"
        val app = store.refresh().rows.single().sources.single()
        web.breaks = "apps/PPSA99999.json"
        assertEquals(StoreFailure.Unexpected, failureOf { store.detail(app.folder!!) }) // for the page to say, not the app's end
        web.breaks = null
        store.install(app, agreedToReplace = false)
        ended(StoreJob.Done::class.java)
        assertEquals(setOf("1/LAPY00000.pkg", "3/LAPY00000.pkg"), console.under("/data/orbislink/staging/0a1b2c3d"))
        assertEquals(1, told)
    }
}
