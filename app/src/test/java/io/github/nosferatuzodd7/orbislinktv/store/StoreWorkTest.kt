package io.github.nosferatuzodd7.orbislinktv.store

import android.content.Context
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.ConsoleFiles
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The jobs on a console in memory: what ends up on it when all goes well, and what does not when something breaks. */
@RunWith(RobolectricTestRunner::class) // org.json
class StoreWorkTest {
    private val console = FakeConsole()
    private val web = FakeStoreWeb()
    private val control = FakeControl()
    private var clock = 0L
    private var onSleep = {}
    private val unfinished = Unfinished(File.createTempFile("staged", null).apply { deleteOnExit() })
    private var jobs = 0
    private val work = StoreWork(console, control, unfinished, "0a1b2c3d", newJob = { "${++jobs}" }, sleep = { clock += it; onSleep() }, now = { clock })
    private val loopback = InetAddress.getByName("127.0.0.1")

    /** Does what a console's installer does with the target it is given, as the test says. */
    private inner class TestInstaller(
        override val takesPath: Boolean = true,
        override val uninstalls: Boolean = false,
        override val stops: Boolean = true,
        val steps: ArrayDeque<InstallStep?> = ArrayDeque(listOf(InstallStep(true))),
        val onInstall: (String) -> Unit = {},
        val onUninstall: () -> Unit = {},
    ) : Installer(ConsoleHttp("127.0.0.1", 1), StoreFailure.NexhenSilent) {
        val calls = mutableListOf<String>()
        var closed = false

        override fun check() { if (closed) throw StoreException(silent) }
        override fun install(target: String): String { calls += "install"; onInstall(target); return "7" }
        override fun progress(task: String): InstallStep? = if (steps.size > 1) steps.removeFirst() else steps.first()
        override fun stop(task: String): Boolean { calls += "stop"; return stops }
        override fun uninstall(titleId: String) {
            calls += "uninstall $titleId, staged ${console.files["$OWN/$jobs/LAPY00000.pkg"]?.size}"
            console.folders -= "/user/app/$titleId"
            onUninstall()
        }
    }

    // ── packages ────────────────────────────────────────────────────────────────

    private val pkg = byteArrayOf(0x7F) + "CNT".toByteArray() + ByteArray(200_000) { (it % 251).toByte() }
    private val url = "https://api.pkg-zone.com/download.php?tid=LAPY00000"
    private val app = PackageApp("LAPY00000", "Jogo de Exemplo", "", "", "1.0", "", "", "", hexOf("MD5", pkg), url, "", "", "", "")
    private fun install(app: PackageApp = this.app, installer: Installer = TestInstaller(), agreed: Boolean = false) =
        work.installPackage(app, web.downloader, installer, loopback, agreed)

    @Test
    fun aPackageIsWholeOnTheConsoleBeforeTheInstallerHearsOfItAndGoesOnceInstalled() {
        web.body(url, pkg)
        console.file("$OWN/cut/OLD000000.pkg", "left over").folder("$STAGING_DIR/PPSA99998") // the folder is another app's
        unfinished += "$OWN/cut"
        var handed: ByteArray? = null
        val installer = TestInstaller(onInstall = { handed = console.files[it] })
        assertEquals(R.string.hbstore_installed, install(installer = installer).message)
        assertTrue(handed!!.contentEquals(pkg))
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
        assertTrue("$STAGING_DIR/PPSA99998" in console.folders)
        assertFalse(OWN in console.folders)
        assertTrue(console.log.indexOf("delete $OWN/cut/OLD000000.pkg") in 0 until console.log.indexOfFirst { it.startsWith("upload") })
        assertEquals(listOf(Stage.Checking, Stage.Sending, Stage.Installing), control.stages)
    }

    @Test
    fun aPackageThatIsNotTheOneListedNeverReachesTheInstaller() {
        val installer = TestInstaller()
        web.body(url, pkg.copyOf().also { it[100_000] = 1 })
        assertEquals(StoreFailure.PackageHash, failureOf { install(installer = installer) })
        web.body(url, "<html>not found</html>")
        assertEquals(StoreFailure.NotAPackage, failureOf { install(installer = installer) })
        assertEquals(1, console.log.count { it.startsWith("upload") }) // the page was not even sent
        assertEquals(StoreFailure.NotHttps, failureOf { install(app.copy(packageUrl = "http://example.com/a.pkg"), installer) })
        assertEquals(emptyList<String>(), installer.calls)
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
    }

    @Test
    fun aPackageTheConsoleKeptOnlyAPartOfNeverReachesTheInstaller() {
        web.body(url, pkg)
        console.keeps = pkg.size - 1
        val installer = TestInstaller()
        assertEquals(StoreFailure.ConsoleWouldNotWrite, failureOf { install(installer = installer) })
        assertEquals(emptyList<String>(), installer.calls)
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
    }

    // Nothing says how long it should be, nor what its MD5 is: a cut one would pass for whole.
    @Test
    fun aPackageWithoutAnMd5NeedsItsSize() {
        web.body(url, pkg).sized = false
        val installer = TestInstaller()
        assertEquals(StoreFailure.DownloadBroke, failureOf { install(app.copy(md5 = ""), installer) })
        assertEquals(emptyList<String>(), installer.calls)
        install() // its MD5 is enough
        web.sized = true
        install(app.copy(md5 = "")) // and so is its size
    }

    @Test
    fun aDownloadPickedUpFromAnotherFileIsNotGoneOnWith() {
        web.body(url, pkg)
        web.cuts += 70_000
        onSleep = { web.body(url, pkg + ByteArray(100_000)) } // replaced on the server meanwhile
        val installer = TestInstaller()
        assertEquals(StoreFailure.DownloadBroke, failureOf { install(app.copy(md5 = ""), installer) })
        assertEquals(emptyList<String>(), installer.calls)
        assertEquals(listOf("70000-"), web.ranges) // over at once, with none of the other file sent on
    }

    @Test
    fun aDownloadThatBreaksIsPickedUpWhereItStopped() {
        web.body(url, pkg)
        web.cuts += listOf(70_000, 6_000)
        install()
        assertEquals(listOf("70000-", "76000-"), web.ranges)

        web.cuts += List(5) { 0 } // nothing more comes
        val before = clock
        assertEquals(StoreFailure.DownloadBroke, failureOf { install() })
        assertTrue(clock > before)
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
    }

    @Test
    fun theInstalledVersionGoesOnlyOnceTheNewOneIsVerifiedAndTheUserAgreed() {
        console.file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to "00.90"))
        console.folder("/user/app/LAPY00000")
        web.body(url, pkg)
        val rpi = TestInstaller(uninstalls = true)
        assertEquals(StoreFailure.AlreadyInstalled, failureOf { install(installer = rpi) }) // not confirmed
        web.body(url, pkg.copyOf().also { it[9] = 9 })
        assertEquals(StoreFailure.PackageHash, failureOf { install(installer = rpi, agreed = true) })
        assertEquals(emptyList<String>(), rpi.calls)
        assertTrue("/user/app/LAPY00000" in console.folders)

        web.body(url, pkg)
        install(installer = rpi, agreed = true)
        assertEquals(listOf("uninstall LAPY00000, staged ${pkg.size}", "install"), rpi.calls)

        // This TV cannot serve the file (its address went away): said while the installed one is still there.
        console.folder("/user/app/LAPY00000")
        val unserved = TestInstaller(takesPath = false, uninstalls = true).apply { local = InetAddress.getByName("192.0.2.10") }
        assertEquals(StoreFailure.NotFetched, failureOf { install(installer = unserved, agreed = true) })
        assertEquals(emptyList<String>(), unserved.calls)

        // An installer that cannot uninstall: said before anything is downloaded.
        console.folder("/user/app/LAPY00000")
        web.asked.clear()
        assertEquals(StoreFailure.DeleteFirst, failureOf { install(installer = TestInstaller(), agreed = true) })
        assertEquals(emptyList<String>(), web.asked)
    }

    private fun installed() {
        web.body(url, pkg)
        console.file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to "00.90")).folder("/user/app/LAPY00000")
    }

    // The PC may have updated it while this TV was downloading.
    @Test
    fun aVersionAnotherDevicePutsThereDuringTheDownloadIsNotRemoved() {
        for ((there, failure) in listOf("1.5" to StoreFailure.NewerInstalled, "1.0" to StoreFailure.AlreadyInstalled, "" to StoreFailure.AlreadyInstalled, "0.95" to null, null to null)) {
            installed()
            control.cancelAt = { stage, _ ->
                if (stage == Stage.Sending) if (there == null) console.folders -= "/user/app/LAPY00000" else console.file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to there))
                false
            }
            val rpi = TestInstaller(uninstalls = true)
            val end = runCatching { install(installer = rpi, agreed = true) }
            assertEquals("$there: $end", failure, (end.exceptionOrNull() as StoreException?)?.failure)
            assertEquals("$there", if (failure != null) emptyList<String>() else listOfNotNull("uninstall LAPY00000, staged ${pkg.size}".takeIf { there != null }, "install"), rpi.calls)
            assertEquals("$there", failure != null, "/user/app/LAPY00000" in console.folders)
            assertEquals(emptyList<String>(), unfinished.replacing())
            assertEquals(emptySet<String>(), console.under(STAGING_DIR))
        }
        // Nor is it installed over, by an installer that would, when nothing was there.
        console.folders -= "/user/app/LAPY00000"
        control.cancelAt = { stage, _ -> if (stage == Stage.Sending) console.folder("/user/app/LAPY00000").file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to "1.5")); false }
        val dpi = TestInstaller(uninstalls = true)
        assertEquals(StoreFailure.NewerInstalled, failureOf { install(installer = dpi) })
        assertEquals(emptyList<String>(), dpi.calls)
    }

    // Regression: a list refused after the download was read as "nothing there", and the new one was installed without the old one's removal.
    @Test
    fun aListThatWasReadAndIsRefusedAfterTheDownloadStopsTheInstall() {
        for (there in listOf(true, false)) {
            installed()
            if (!there) console.folders -= "/user/app/LAPY00000"
            var sent = false
            control.cancelAt = { stage, _ -> if (stage == Stage.Sending) sent = true; false }
            console.refuses = { sent && it == "list /user/app" }
            val rpi = TestInstaller(uninstalls = true)
            assertEquals("$there", StoreFailure.ConsoleWouldNotRead, runCatching { install(installer = rpi, agreed = there) }.exceptionOrNull().let { (it as StoreException?)?.failure })
            assertEquals(emptyList<String>(), rpi.calls)
            assertEquals(there, "/user/app/LAPY00000" in console.folders)
            assertEquals(emptyList<String>(), unfinished.replacing())
            assertEquals(emptySet<String>(), console.under(STAGING_DIR))
        }
        // One that never let it be read is installed to as before.
        console.refuses = { it == "list /user/app" }
        val dpi = TestInstaller(uninstalls = true)
        install(installer = dpi)
        assertEquals(listOf("install"), dpi.calls)
    }

    @Test
    fun aStopIsTakenUntilTheInstalledVersionGoesAndAfterThatItIsSaidThatItIsGone() {
        installed()
        control.cancelAt = { stage, _ -> stage == Stage.Replacing } // at the very last moment
        val untouched = TestInstaller(uninstalls = true)
        assertThrows(StoreCancelled::class.java) { install(installer = untouched, agreed = true) }
        assertEquals(emptyList<String>(), untouched.calls)
        assertTrue("/user/app/LAPY00000" in console.folders)

        control.reset()
        control.cancelAt = { stage, _ -> stage == Stage.Installing }
        var stoppable = true
        val rpi = TestInstaller(uninstalls = true, steps = ArrayDeque(listOf(InstallStep(false))), onUninstall = { stoppable = control.stoppable })
        val e = assertThrows(StoreException::class.java) { install(installer = rpi, agreed = true) }
        assertEquals(StoreFailure.Stopped to true, e.failure to e.oldRemoved)
        assertFalse(stoppable) // while it was being removed
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))

        // Nor does what nobody foresaw hide it.
        control.reset()
        control.cancelAt = { _, _ -> false }
        console.folder("/user/app/LAPY00000")
        val broken = TestInstaller(uninstalls = true, onInstall = { throw IllegalStateException() })
        assertTrue(assertThrows(StoreException::class.java) { install(installer = broken, agreed = true) }.oldRemoved)
    }

    @Test
    fun aRemovalWhoseAnswerIsLostIsLookedForOnTheConsole() {
        for (removed in listOf(true, false)) {
            installed()
            FakeInstallerPort { call, _ ->
                if (call == "POST /api/uninstall_game" && removed) console.folders -= "/user/app/LAPY00000"
                200 to """{ "status": "success", "exists": "true", "task_id": 7 }"""
            }.use { port ->
                port.missing = { if (it == "POST /api/uninstall_game") 5 else 0 }
                val e = assertThrows(StoreException::class.java) { install(installer = RpiInstaller(ConsoleHttp("127.0.0.1", port.port)), agreed = true) }
                assertEquals(StoreFailure.RpiClosed to removed, e.failure to e.oldRemoved)
            }
        }
    }

    /** One call may be many requests, each a connection of its own: another console may get the address between any two. */
    @Test
    fun noRequestOfAnInstallersCallIsForAnotherConsole() {
        web.body(url, pkg)
        val rpi = listOf("is_exists", "is_exists", "uninstall_patch", "uninstall_game", "install", "get_task_progress", "stop_task", "unregister_task").map { "POST /api/$it" }
        val nexhen = listOf("GET /state", "POST /api/install", "GET /state", "POST /cancel?id=7", "POST /remove?id=7")
        control.cancelAt = { stage, done -> stage == Stage.Installing && done > 0 }
        for ((kind, all) in listOf(PackageInstaller.Rpi to rpi, PackageInstaller.NexhenPs4 to nexhen)) for (before in 0..all.size) {
            if (kind == PackageInstaller.Rpi) installed() else console.folders -= "/user/app/LAPY00000"
            FakeInstallerPort { call, _ ->
                val item = if (call.startsWith("POST /remove")) "" else """{"id":7,"target":"$OWN/$jobs/LAPY00000.pkg","state":"installing","pct":50.0}"""
                200 to """{ "status": "success", "exists": "true", "task_id": 7, "error": 0, "length_total": 100, "transferred_total": 50, "items": [$item] }"""
            }.use { port ->
                control.still = { port.asked.size < before || before == all.size }
                val end = runCatching { install(installer = Installer.of(kind, ConsoleHttp("127.0.0.1", port.port)), agreed = true) }.exceptionOrNull()
                assertEquals("$end", all.take(before), port.asked.map { it.first })
            }
            control.reset()
        }
    }

    @Test
    fun anInstallerThatTakesAddressesGetsTheStagedFileFromThisTv() {
        web.body(url, pkg)
        var got: ByteArray? = null
        val port = FakeInstallerPort { _, _ -> 200 to """{ "status": "success", "exists": "false", "task_id": 0x7, "error": 0, "length_total": ${pkg.size}, "transferred_total": ${pkg.size} }""" }
        val rpi = object : Installer(ConsoleHttp("127.0.0.1", port.port), StoreFailure.RpiClosed) {
            private val real = RpiInstaller(http)
            override val takesPath = false
            override fun check() { ask { postJson("/api/is_exists", "{}") } }
            override fun install(target: String): String { got = URL(target).readBytes(); return real.install(target) }
            override fun progress(task: String) = real.progress(task)
        }
        port.use { install(installer = rpi) }
        assertTrue(got!!.contentEquals(pkg))
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
    }

    @Test
    fun aConsoleThatNeverFetchesIsToldApartFromOneThatIsGone() {
        web.body(url, pkg)
        val port = FakeInstallerPort { _, _ -> 200 to "{}" }
        class Idle(val leaves: Boolean) : Installer(ConsoleHttp("127.0.0.1", port.port), StoreFailure.RpiClosed) {
            var stopped = false
            override val takesPath = false
            override fun check() { ask { postJson("/", "{}") } }
            override fun install(target: String) = "7"
            override fun progress(task: String): InstallStep {
                if (leaves) console.gone = true
                return if (console.gone) throw StoreException(silent) else InstallStep(false)
            }
            override fun stop(task: String): Boolean { stopped = true; return true }
        }
        port.use {
            val idle = Idle(leaves = false)
            assertEquals(StoreFailure.NotFetched, failureOf { install(installer = idle) })
            assertTrue(idle.stopped)
            val switchedOff = Idle(leaves = true)
            assertEquals(StoreFailure.ConsoleLost, failureOf { install(installer = switchedOff) })
            assertTrue(switchedOff.stopped)
        }
    }

    // etaHEN says nothing after "SUCCESS": the console's own copy tells, and a file it may still be reading stays.
    /** The files in staging, whoever's folder they are in. */
    private fun staged() = console.under(STAGING_DIR).map { it.substringAfterLast('/') }

    @Test
    fun anInstallNobodyCountsIsFollowedByTheConsolesCopy() {
        web.body(url, pkg)
        val copy = "/user/app/LAPY00000/app.pkg"
        val dpi = TestInstaller(stops = false, steps = ArrayDeque(listOf(null)), onInstall = { console.file(copy, pkg) })
        assertEquals(R.string.hbstore_installed, install(installer = dpi).message)
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))

        console.files -= copy
        console.folders -= "/user/app/LAPY00000"
        val quiet = TestInstaller(stops = false, steps = ArrayDeque(listOf(null)))
        assertEquals(R.string.hbstore_install_followed, install(installer = quiet).message)
        assertEquals(listOf("LAPY00000.pkg"), staged())
    }

    @Test
    fun aClosedInstallerIsSaidBeforeTheDownload() {
        web.body(url, pkg)
        assertEquals(StoreFailure.NexhenSilent, failureOf { install(installer = TestInstaller().apply { closed = true }) })
        assertEquals(emptyList<String>(), web.asked)
        // The console itself gone: that, and not "turn the installer on".
        console.gone = true
        assertEquals(StoreFailure.ConsoleLost, failureOf { install(installer = TestInstaller().apply { closed = true }) })
    }

    @Test
    fun cancellingLeavesNothingBehind() {
        web.body(url, pkg)
        control.cancelAt = { stage, done -> stage == Stage.Sending && done > 60_000 }
        val installer = TestInstaller()
        assertThrows(StoreCancelled::class.java) { install(installer = installer) }
        assertEquals(emptyList<String>(), installer.calls)
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
    }

    /** etaHEN's installer cannot be stopped once it has it. */
    @Test
    fun aStopDuringTheLookAfterTheDownloadIsTakenBeforeTheInstall() {
        web.body(url, pkg)
        console.loses = { if (it == "list /user/app" && Stage.Sending in control.stages) control.cancel(); false }
        val dpi = TestInstaller(stops = false)
        assertThrows(StoreCancelled::class.java) { install(installer = dpi) }
        assertEquals(emptyList<String>(), dpi.calls)
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
    }

    @Test
    fun aStalledDownloadIsCancelledBetweenItsTries() {
        web.cuts += List(8) { 0 }
        onSleep = { control.cancel() }
        web.body(url, pkg)
        assertThrows(StoreCancelled::class.java) { install() }
        assertEquals(1_000, clock)
        control.reset()
        web.cuts.clear()
        console.loses = { if (it == "mkdir $OWN") web.cuts += List(8) { 0 }; false } // the archive itself, not its list
        assertThrows(StoreCancelled::class.java) { installFolder() }
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
    }

    @Test
    fun cancellingAnInstallStopsTheConsolesTask() {
        web.body(url, pkg)
        control.cancelAt = { stage, _ -> stage == Stage.Installing }
        val installer = TestInstaller(steps = ArrayDeque(listOf(InstallStep(false))))
        assertThrows(StoreCancelled::class.java) { install(installer = installer) }
        assertEquals(listOf("install", "stop"), installer.calls)
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
    }

    /** nexHEN's package server with its queue; [answers] false: a call whose answer it does not give. */
    private inner class Nexhen(val cancels: Boolean = true, val answers: (Int, String) -> Boolean = { _, _ -> true }) : AutoCloseable {
        private var listed = false
        private val port = FakeInstallerPort { call, _ -> reply(call) }
        val asked get() = port.asked.map { it.first }
        val installer = NexhenInstaller(ConsoleHttp("127.0.0.1", port.port))

        private fun reply(call: String): Pair<Int, String> {
            if (!answers(asked.size, call)) return 500 to "busy"
            if (call == "POST /api/install") return (200 to """{"status":"success","message":"Queued","already_queued":false}""").also { listed = true }
            if (call == "POST /remove?id=7" && cancels) listed = false
            val item = if (listed) """,{"id":7,"target":"$OWN/$jobs/LAPY00000.pkg","state":"installing","pct":1.0}""" else ""
            return 200 to """{"deleteAfter":false,"items":[{"id":6,"target":"$OWN/$jobs/LAPY00000.pkg","state":"done","pct":100.0}$item]}"""
        }

        override fun close() = port.close()
    }

    @Test
    fun cancellingInTheFirstSecondTakesTheItemOffNexhensQueue() {
        web.body(url, pkg)
        control.cancelAt = { stage, _ -> stage == Stage.Installing }
        // Also when the first look for its id is not answered.
        for (answers in listOf<(Int, String) -> Boolean>({ _, _ -> true }, { n, _ -> n != 3 })) {
            Nexhen(answers = answers).use { nexhen ->
                assertThrows(StoreCancelled::class.java) { install(installer = nexhen.installer) }
                assertEquals(listOf("GET /state", "POST /api/install", "GET /state"), nexhen.asked.take(3))
                assertEquals(listOf("POST /cancel?id=7", "POST /remove?id=7"), nexhen.asked.takeLast(2))
            }
            assertEquals(emptySet<String>(), console.under(STAGING_DIR))
            control.reset()
        }
    }

    @Test
    fun aCancelNexhenDoesNotTakeIsNotSaidToHaveWorked() {
        web.body(url, pkg)
        control.cancelAt = { stage, _ -> stage == Stage.Installing }
        Nexhen(cancels = false).use { nexhen ->
            assertEquals(R.string.hbstore_install_followed, install(installer = nexhen.installer).message)
            assertEquals(3, nexhen.asked.count { it == "POST /remove?id=7" })
        }
        assertEquals(listOf("LAPY00000.pkg"), staged()) // it is still reading it
    }

    /** The real client; the console copies a fifth of the package between two polls. */
    private fun etahen(install: (Installer) -> Unit) {
        val copy = "/user/app/LAPY00000/app.pkg"
        FakeInstallerPort { call, _ -> 200 to if (call == "GET /") "etaHEN DPIv2" else "SUCCESS: Direct install console Task started".also { console.file(copy, ByteArray(0)) } }.use { port ->
            install(EtahenInstaller(ConsoleHttp("127.0.0.1", port.port)))
        }
    }

    private fun grow(call: String) {
        if (call.startsWith("size /user/app")) console.files.computeIfPresent(call.removePrefix("size ")) { _, had -> pkg.copyOf(minOf(pkg.size, had.size + pkg.size / 5 + 1)) }
    }

    @Test
    fun aPollOrTwoWithoutAnAnswerIsNotALostConsole() {
        web.body(url, pkg)
        for ((lost, timeout) in listOf(setOf(3) to 0L, setOf(3, 4) to 35_000L, setOf(2, 4, 6) to 35_000L)) {
            var polls = 0
            console.loses = { call -> grow(call); (call.startsWith("size /user/app") && ++polls in lost).also { if (it) clock += timeout } }
            etahen { assertEquals(R.string.hbstore_installed, install(installer = it).message) }
            assertTrue(polls > lost.last())
            assertEquals(emptySet<String>(), console.under(STAGING_DIR))
            console.folders -= "/user/app/LAPY00000"
        }
    }

    @Test
    fun aPackageAnInstallerIsReadingStaysWhenTheConsoleIsLost() {
        web.body(url, pkg)
        var lost = 0L
        console.loses = { call -> grow(call); (call.startsWith("size /user/app") || lost > 0).also { if (it && lost == 0L) lost = clock } }
        etahen { assertEquals(StoreFailure.ConsoleLost, failureOf { install(installer = it) }) }
        assertEquals(30_000, clock - lost)
        // The next connection works: the file is there all the same, DPI v2 cannot be told to let it go.
        assertEquals(listOf("LAPY00000.pkg"), staged())

        // Lost as the three minutes without news end: that, and not "the console is installing it".
        console.folders -= "/user/app/LAPY00000"
        val start = clock
        console.loses = { clock > start + 170_000 }
        etahen { assertEquals(StoreFailure.ConsoleLost, failureOf { install(installer = it) }) }
    }

    @Test
    fun anInstallerAndAListingSilentNowAndThenDoNotEndTheInstall() {
        web.body(url, pkg)
        for (path in listOf(true, false)) {
            var polls = 0
            val installer = object : Installer(ConsoleHttp("127.0.0.1", 1), StoreFailure.RpiClosed) {
                var stopped = false
                override val takesPath = path
                override fun check() { local = loopback }
                override fun install(target: String) = "7"
                override fun progress(task: String): InstallStep {
                    if (++polls in setOf(2, 4, 6)) throw StoreException(silent).also { clock += 35_000 }
                    return InstallStep(finished = polls == 8, doneBytes = polls.toLong())
                }
                override fun stop(task: String): Boolean { stopped = true; return true }
            }
            console.loses = { polls in setOf(2, 4, 6) }
            assertEquals(R.string.hbstore_installed, install(installer = installer).message)
            assertFalse(installer.stopped)
            assertEquals(emptySet<String>(), console.under(STAGING_DIR))
        }
    }

    // One poll of hundreds says as little as one that is lost; half a minute of them, or the console's own error, ends it.
    @Test
    fun aPollThatIsNotUnderstoodDoesNotEndTheInstallButAnErrorDoes() {
        web.body(url, pkg)
        fun rpi(progress: (Int) -> Pair<Int, String>): Pair<Result<StoreOutcome>, Int> {
            var polls = 0
            val end = FakeInstallerPort { call, _ ->
                if (call == "POST /api/get_task_progress") progress(++polls) else 200 to """{ "status": "success", "exists": "false", "task_id": 7 }"""
            }.use { port -> runCatching { install(installer = RpiInstaller(ConsoleHttp("127.0.0.1", port.port))) } }
            return end to polls
        }
        fun step(done: Int, error: String = "0") = 200 to """{ "status": "success", "error": $error, "length_total": ${pkg.size}, "transferred_total": $done }"""
        assertEquals(R.string.hbstore_installed, rpi { if (it in listOf(2, 3, 5)) 500 to "busy" else step(if (it < 7) it else pkg.size) }.first.getOrThrow().message)
        val (never, polls) = rpi { if (it == 1) step(1) else 500 to "busy" }
        assertEquals(StoreFailure.InstallerChanged, (never.exceptionOrNull() as StoreException).failure)
        assertEquals(32, polls)
        val (refused, asked) = rpi { step(1, "0x80990086") }
        assertEquals(StoreFailure.AlreadyDownloading to 1, (refused.exceptionOrNull() as StoreException).failure to asked)
    }

    // It counts what it downloaded a little behind what this TV sent. Silent then, a console that is still there has it all;
    // of one that went silent too nothing is known.
    @Test
    fun aConsoleSilentOnceItWasSentEverythingIsNotSaidToHaveInstalledIt() {
        web.body(url, pkg)
        fun end(silent: (Int) -> Boolean): Result<StoreOutcome> {
            var closed = 0
            return FakeInstallerPort { call, body ->
                if (call == "POST /api/install") URL(Regex("http[^\"]+").find(body)!!.value).readBytes()
                200 to """{ "status": "success", "exists": "false", "task_id": 7, "error": 0, "length_total": ${pkg.size}, "transferred_total": ${pkg.size - 1} }"""
            }.use { port ->
                onSleep = { if (port.asked.last().first == "POST /api/get_task_progress") { port.close(); console.gone = silent(++closed) } }
                runCatching { install(installer = RpiInstaller(ConsoleHttp("127.0.0.1", port.port))) }.also { onSleep = {}; console.gone = false }
            }
        }
        assertEquals(StoreFailure.ConsoleLost, (end { true }.exceptionOrNull() as? StoreException)?.failure)
        assertEquals(R.string.hbstore_installed, end { false }.getOrThrow().message) // only the installer was closed
        assertEquals(R.string.hbstore_installed, end { it % 2 == 0 }.getOrThrow().message) // and an answer is lost now and then
    }

    // Taken off the queue there, or nexHEN started again: not seen done, it is installed only if the console has it.
    @Test
    fun anItemThatLeavesNexhensQueueIsInstalledOnlyIfTheConsoleHasIt() {
        web.body(url, pkg)
        for (whole in listOf(false, true)) {
            var states = 0
            FakeInstallerPort { call, _ ->
                val item = if (call == "GET /state" && ++states == 2) """{"id":7,"target":"$OWN/$jobs/LAPY00000.pkg","state":"installing","pct":10.0}""" else ""
                if (whole && states > 2) console.file("/user/app/LAPY00000/app.pkg", pkg)
                200 to if (call == "POST /api/install") """{"status":"success"}""" else """{"items":[$item]}"""
            }.use { port ->
                val end = install(installer = NexhenInstaller(ConsoleHttp("127.0.0.1", port.port))).message
                assertEquals(if (whole) R.string.hbstore_installed else R.string.hbstore_install_followed, end)
            }
            assertEquals(if (whole) emptyList() else listOf("LAPY00000.pkg"), staged())
            console.files.clear()
        }
    }

    @Test
    fun anInstallWhoseAnswerIsLostMayHaveBegun() {
        web.body(url, pkg)
        val lost: (String) -> Unit = { throw StoreException(StoreFailure.NexhenSilent) }
        val nexhen = TestInstaller(onInstall = lost)
        assertEquals(StoreFailure.NexhenSilent, failureOf { install(installer = nexhen) })
        assertEquals(listOf("install", "stop"), nexhen.calls)
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
        assertEquals(StoreFailure.NexhenSilent, failureOf { install(installer = TestInstaller(stops = false, onInstall = lost)) })
        assertEquals(listOf("LAPY00000.pkg"), staged())
        // Refused: it has not begun.
        console.files.clear()
        assertEquals(StoreFailure.NoSpace, failureOf { install(installer = TestInstaller(stops = false, onInstall = { throw StoreException(StoreFailure.NoSpace) })) })
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
    }

    /** A package installed with Prospero Manager, which says [answer] to each call. */
    private fun withProspero(answer: (String) -> Pair<Int, String>): Result<Int> = FakeInstallerPort { call, _ -> answer(call) }.use { port ->
        runCatching { install(installer = ProsperoInstaller(ConsoleHttp("127.0.0.1", port.port), sleep = { clock += it }, now = { clock })).message }
    }

    // Its refusal comes after it took the request, and is as certain; what it says nothing more of may go on there.
    @Test
    fun whatProsperoManagerRefusesLeavesNothingBehindAndWhatItTookStays() {
        web.body(url, pkg)
        val taken = 200 to """{"ok":true,"started":true}"""
        fun said(phase: String) = withProspero { if (it == "POST /api/pkg/install") taken else 200 to """{"phase":"$phase","error":"error:install:0x80990015"}""" }
        assertEquals(StoreFailure.TaskLeft, (said("error").exceptionOrNull() as StoreException).failure)
        assertEquals(emptyList<String>(), staged())
        assertEquals(R.string.hbstore_install_followed, said("queued").getOrThrow())
        assertEquals(listOf("LAPY00000.pkg"), staged())

        // Nobody could tell who was at the address, once, just after it took it.
        console.files.clear()
        var took = false
        control.still = { !took.also { took = false } }
        assertEquals(R.string.hbstore_install_followed, withProspero { if (it == "POST /api/pkg/install") taken.also { took = true } else 200 to """{"phase":"queued"}""" }.getOrThrow())
        assertEquals(listOf("LAPY00000.pkg"), staged())
        assertTrue(unfinished.isHanded("$OWN/$jobs")) // so the next install does not delete it either
    }

    // Another's install is being handed over: nothing of this one has begun, so it waits its turn and can be stopped.
    @Test
    fun aBusyProsperoManagerIsWaitedForAndTheWaitCanBeStopped() {
        web.body(url, pkg)
        var asked = 0
        val stoppable = mutableListOf<Boolean>()
        val handed = mutableListOf<Boolean>()
        fun busy(free: Int) = withProspero { call ->
            stoppable += control.stoppable
            if (call != "POST /api/pkg/install") 200 to """{"phase":"queued"}"""
            else if (++asked < free) 409 to "{}" else 200 to """{"ok":true}"""
        }
        onSleep = { handed += unfinished.isHanded("$OWN/$jobs") }
        assertEquals(R.string.hbstore_install_followed, busy(4).getOrThrow())
        assertEquals(4, asked)
        // The look before the upload, four requests and, once it is taken, the one that follows it. The button does not come and go between tries.
        assertEquals(listOf(true, false, true, true, true, false), stoppable)
        // Closed while it waits, the app leaves a file that the next install deletes.
        assertEquals(listOf(false, false, false, true), handed.take(4))

        console.files.clear()
        asked = 0
        assertEquals(StoreFailure.InstallerBusy, (busy(Int.MAX_VALUE).exceptionOrNull() as StoreException).failure)
        assertTrue("$asked", asked in 100..130) // two minutes
        assertEquals(emptyList<String>(), staged())

        asked = 0
        onSleep = { if (asked == 3) control.cancel() }
        assertTrue(busy(Int.MAX_VALUE).exceptionOrNull() is StoreCancelled)
        assertEquals(3, asked)
        assertEquals(emptyList<String>(), staged())
    }

    // Cut short, "FAILED" says as little as nothing at all; nor does an answer that is neither yes nor no.
    @Test
    fun anInstallWhoseAnswerIsCutShortIsNotARefusal() {
        web.body(url, pkg)
        for ((answer, missing) in listOf("FAILED: Install failed with error (0x8099" to 20, "OK" to 0)) {
            FakeInstallerPort { call, _ -> 200 to if (call == "GET /") "DPIv2" else answer }.use { port ->
                port.missing = { call -> if (call == "POST /") missing else 0 }
                val expected = if (missing > 0) StoreFailure.DpiOff else StoreFailure.InstallerChanged
                assertEquals(expected, failureOf { install(installer = EtahenInstaller(ConsoleHttp("127.0.0.1", port.port))) })
            }
            assertEquals(listOf("LAPY00000.pkg"), staged())
            console.files.clear()
        }
    }

    // Regression: another run of the app knew nothing of it, and its first install deleted a file the console was reading.
    @Test
    fun aPackageAnInstallerMayBeReadingStaysUntilTheUserDeletesIt() {
        web.body(url, pkg)
        fun follow(app: PackageApp) = install(app, TestInstaller(stops = false, steps = ArrayDeque(listOf(null))))
        follow(app)
        installFolder()
        follow(app)
        install()
        assertEquals(setOf("0a1b2c3d/1/LAPY00000.pkg", "0a1b2c3d/3/LAPY00000.pkg"), console.under(STAGING_DIR))
        assertEquals(emptySet<String>(), unfinished.all())

        // The app ends while the console installs: the same.
        console.files.clear()
        assertThrows(Killed::class.java) { install(installer = TestInstaller(onInstall = { throw Killed() }, stops = false)) }
        install()
        assertEquals(listOf("LAPY00000.pkg"), staged())
    }

    // Regression: the TV deleted loose files there, and the PC a folder named after the app, whoever was sending them.
    @Test
    fun nothingOfAnotherDeviceIsDeletedNorWrittenOver() {
        web.body(url, pkg)
        val theirs = listOf("LAPY00000.pkg", "LAPY00001.pkg", "PPSA99999/eboot.bin", "ffffffff/1/LAPY00000.pkg", "ffffffff/2/eboot.bin")
        for (path in theirs) console.file("$STAGING_DIR/$path", "another's")
        // Also what this list of an earlier version of the app says was its own: it had not said which were being installed.
        unfinished += "$STAGING_DIR/LAPY00001.pkg"
        var given = ""
        assertEquals(R.string.hbstore_installed, install(installer = TestInstaller(onInstall = { given = it })).message)
        assertEquals("$OWN/1/LAPY00000.pkg", given)
        installFolder()
        assertEquals(theirs.toSet(), console.under(STAGING_DIR))
        for (path in theirs) assertEquals("another's", console.files["$STAGING_DIR/$path"]!!.decodeToString())
        assertEquals(emptySet<String>(), unfinished.all())
    }

    @Test
    fun followingAnInstallNobodyCanStopEndsWithTheApp() {
        web.body(url, pkg)
        control.cancelAt = { stage, _ -> stage == Stage.Installing }
        assertEquals(R.string.hbstore_install_followed, install(installer = TestInstaller(stops = false, steps = ArrayDeque(listOf(null)))).message)
        assertEquals(1_000, clock)
        assertEquals(listOf("LAPY00000.pkg"), staged())
    }

    @Test
    fun aConsoleLostInTheMiddleIsSaidAndItsLeftoverGoesNextTime() {
        web.body(url, pkg)
        console.diesAfter = 90_000
        assertEquals(StoreFailure.ConsoleLost, failureOf { install() })
        console.gone = false
        console.diesAfter = Long.MAX_VALUE
        assertEquals(listOf("LAPY00000.pkg"), staged())
        install()
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
    }

    // ── catalogue apps ──────────────────────────────────────────────────────────

    private val zipUrl = "https://files.example.com/app.zip"
    private val eboot = ByteArray(150_000) { (it * 31 % 256).toByte() }
    private fun param(id: String = "PPSA99999") = """{"titleId":"$id","contentVersion":"01.000.002"}""".toByteArray()

    /** Stored and deflated entries, as `zip` writes them. */
    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            files.forEachIndexed { i, (name, content) ->
                zip.putNextEntry(ZipEntry(name).apply { if (i % 2 == 1) { method = ZipEntry.STORED; size = content.size.toLong(); crc = CRC32().apply { update(content) }.value } })
                zip.write(content)
                zip.closeEntry()
            }
        }
    }.toByteArray()

    private val good = zip("LICENCE.txt" to "x".toByteArray(), "rel/PPSA99999/eboot.bin" to eboot, "rel/PPSA99999/sce_sys/param.json" to param(), "rel/PPSA99999/data/levels/1.dat" to byteArrayOf(1, 2, 3), "rel/other.bin" to eboot)
    private val folderApp = CatalogueApp("PPSA99999", "Jogo de Exemplo", "app", "", "1.0", "01.000.002", true, true, good.size.toLong(), "")

    /** An update each time: newer than the archive's own param.json says. */
    private val folderUpdate = folderApp.copy(contentVersion = "01.000.003")
    private fun installFolder(zip: ByteArray = good, sha256: String = hexOf("SHA-256", zip), app: CatalogueApp = folderUpdate, agreed: Boolean = false): StoreOutcome {
        web.body(zipUrl, zip)
        return work.installFolder(app, CatalogueDetail("", "", "", zipUrl, sha256, ""), web.downloader, agreed)
    }

    private fun repair(zip: ByteArray = good, app: CatalogueApp = folderApp): StoreOutcome {
        web.body(zipUrl, zip)
        return work.installFolder(app, CatalogueDetail("", "", "", zipUrl, hexOf("SHA-256", zip), ""), web.downloader, agreedToReplace = false, repairs = true)
    }

    /** The app whole on the console, with a save of the user's; nothing done yet, and nothing asked for. */
    private fun whole() {
        clean()
        jobs = 0
        console.file("$APP/eboot.bin", eboot).file("$APP/sce_sys/param.json", param()).file("$APP/data/levels/1.dat", byteArrayOf(1, 2, 3)).file(SAVE, "mine")
    }

    /** What is on the console, by path. */
    private fun disk() = console.files.mapValues { it.value.toList() } to console.folders.toSet()

    @Test
    fun aWholeAppIsNotTouchedByARepair() {
        whole()
        console.closed = mutableSetOf()
        val before = disk()
        val outcome = repair()
        assertEquals(StoreOutcome(R.string.hbstore_repair_nothing), outcome)
        assertEquals(before, disk())
        assertEquals(emptyList<String>(), console.log + console.opened)
        assertEquals(web.asked.size, web.ranges.size)
        assertEquals(listOf(Stage.Looking), control.stages)
        for (said in words { outcome.text(it, "Jogo de Exemplo") }) assertTrue(said, "Jogo de Exemplo" in said && '%' !in said)
    }

    // A server that does not say who may open a file is asked to open them all: it does no harm.
    @Test
    fun aRepairOfPermissionsDownloadsNothing() {
        val all = setOf("", "/data", "/data/levels", "/data/levels/1.dat", "/eboot.bin", "/sce_sys", "/sce_sys/param.json").map { APP + it }.toSet()
        for (closed in listOf(setOf("$APP/data/levels"), setOf("$APP/eboot.bin"), setOf(APP), null)) {
            whole()
            console.closed = closed?.toMutableSet()
            console.chmod = true
            val before = disk()
            assertEquals(StoreOutcome(R.string.hbstore_repair_permissions), repair())
            assertEquals(closed ?: all, console.opened.toSet())
            assertEquals(listOf(Stage.Looking, Stage.Repairing), control.stages)
            console.closed = closed?.toMutableSet()
            console.chmod = false
            val refused = repair()
            assertEquals(StoreOutcome(R.string.hbstore_installed_app_closed), refused)
            for ((said, button) in words { refused.text(it, "Jogo de Exemplo") }.zip(words { it.getString(R.string.hbstore_repair) })) assertTrue(said, button in said)
            assertEquals(before, disk())
            assertEquals(web.asked.size, web.ranges.size)
        }
    }

    // What the user or the app put there goes on into the whole one; a file of the app they changed looks like a broken one, and stays in the copy.
    @Test
    fun whatAnAppLacksComesBackAndNothingOfTheUsersGoes() {
        val damages = mapOf<String, () -> Unit>(
            "a file" to { console.files -= "$APP/data/levels/1.dat" },
            "a file's size" to { console.file("$APP/data/levels/1.dat", "changed") },
            "a folder" to { console.files -= "$APP/data/levels/1.dat"; console.folders -= listOf("$APP/data/levels", "$APP/data") },
            "a file that is a folder" to { console.files -= "$APP/data/levels/1.dat"; console.folder("$APP/data/levels/1.dat") },
        )
        for ((what, damage) in damages) {
            whole()
            damage()
            val outcome = repair()
            val left = if (what == "a file that is a folder") listOf("$KEPT-1/data/levels/1.dat") else emptyList()
            assertEquals(what, StoreOutcome(R.string.hbstore_repaired, left = left, copies = listOf("PPSA99999-1")), outcome)
            assertEquals(what, setOf("eboot.bin", "sce_sys/param.json", "data/levels/1.dat", "save.dat"), console.under(APP))
            assertEquals(what, listOf<Byte>(1, 2, 3), console.files["$APP/data/levels/1.dat"]!!.toList())
            assertEquals("mine", saves())
            assertTrue(what, "$KEPT-1/eboot.bin" in console.files)
            if (what == "a file's size") assertEquals("changed", console.files["$KEPT-1/data/levels/1.dat"]!!.decodeToString())
            assertEquals(what, listOf(Stage.Looking, Stage.Sending, Stage.Repairing), control.stages)
            for (said in words { outcome.text(it, "Jogo de Exemplo") }) assertTrue(said, "${StoreWork.PREVIOUS} (PPSA99999-1)" in said && '%' !in said)
            console.closed = mutableSetOf()
            assertEquals(what, R.string.hbstore_repair_nothing, repair().message)
            console.closed = null
        }
    }

    // A list read before, another device meanwhile, or an archive of another version than its store says.
    @Test
    fun aRepairNeverPutsAnotherVersionThere() {
        for ((there, app) in listOf("01.000.001" to folderApp, "01.000.003" to folderApp, "" to folderApp, null to folderApp, "01.000.002" to folderApp.copy(sharesId = true))) {
            whole()
            if (there == null) clean() else console.file("$APP/sce_sys/param.json", """{"titleId":"PPSA99999","contentVersion":"$there"}""")
            val before = disk()
            assertEquals(there, StoreFailure.NotSameVersion, failureOf { repair(app = app) })
            assertEquals(there, before, disk())
            assertEquals(there, emptyList<String>(), web.asked + console.log)
        }
        whole()
        console.folder(MOVING)
        assertEquals(StoreFailure.NotSameVersion, failureOf { repair(app = folderApp.copy(sharesId = true)) })
        whole()
        console.file("$APP/sce_sys/param.json", """{"titleId":"PPSA99999","contentVersion":"01.000.003"}""")
        assertEquals(StoreFailure.NotSameVersion, failureOf { repair(zip("PPSA99999/eboot.bin" to eboot, "PPSA99999/sce_sys/param.json" to param(), "PPSA99999/new.bin" to eboot), folderUpdate) })
        assertTrue(console.log.none { it.startsWith("rename ") })
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
        // Removed between two looks: it is not put back.
        whole()
        console.loses = { call -> if (call == "list /data/homebrew") clean(); false }
        assertEquals(StoreFailure.NotSameVersion, failureOf { repair() })
        assertEquals(emptySet<String>(), console.under("/data/homebrew"))
    }

    /** Another device's app, on the same console. */
    private fun another(files: ConsoleFiles = console) = StoreWork(files, FakeControl(), Unfinished(File.createTempFile("staged", null).apply { deleteOnExit() }), "ffffffff")

    // Whenever it lands, down to the last look; the one request after it, the rename itself, is all that is left.
    @Test
    fun aNewerVersionAnotherDevicePutsThereMeanwhileStays() {
        fun of(version: String) = param().decodeToString().replace("01.000.002", version).toByteArray()
        val newer = zip("eboot.bin" to byteArrayOf(8, 8), "sce_sys/param.json" to of("01.000.003"), "data/1.dat" to byteArrayOf(1))
        for (repairs in listOf(true, false)) for (lacks in if (repairs) listOf(true, false) else listOf(true)) {
            var at = 0
            while (true) {
                clean()
                console.file("$APP/eboot.bin", byteArrayOf(7)).file("$APP/sce_sys/param.json", if (repairs) param() else of("01.000.001"))
                if (!lacks) console.file("$APP/data/1.dat", byteArrayOf(1))
                var asked = 0
                var hit = ""
                console.loses = { call ->
                    if (asked++ == at) {
                        hit = call
                        console.loses.let { mine -> console.loses = { false }; web.body(NEWER_URL, newer); another().installFolder(folderUpdate, CatalogueDetail("", "", "", NEWER_URL, hexOf("SHA-256", newer), ""), web.downloader, false); console.loses = mine }
                    }
                    false
                }
                val end = runCatching { if (repairs) repair(small) else installFolder(small, app = folderApp) }
                console.loses = { false }
                if (asked <= at) break
                val run = "repairs $repairs, lacks $lacks, request $at '$hit': $end"
                if (!hit.startsWith("rename $APP ")) assertTrue(run, console.files["$APP/sce_sys/param.json"]!!.decodeToString().contains("01.000.003"))
                at++
            }
            assertTrue("$at", at > 10)
        }
    }

    // Asked for in the look's last request, the stop is taken too: nothing is opened after it.
    @Test
    fun aStopDuringTheLookIsTakenAtOnce() {
        val folders = (1..40).map { "data/$it/x" to byteArrayOf(1) }
        val zip = zip("eboot.bin" to byteArrayOf(7), "sce_sys/param.json" to param(), *folders.toTypedArray())
        var at = 0
        while (true) {
            clean()
            console.file("$APP/eboot.bin", byteArrayOf(7)).file("$APP/sce_sys/param.json", param())
            for ((path, bytes) in folders) console.file("$APP/$path", bytes)
            console.closed = mutableSetOf("$APP/eboot.bin")
            var asked = 0
            console.loses = { if (asked++ == at) control.cancel(); false }
            val end = runCatching { repair(zip) }
            console.loses = { false }
            control.reset()
            if (asked <= at || console.opened.isNotEmpty() && asked == at + 1) break // that one was the CHMOD
            assertTrue("$at: $end", end.exceptionOrNull() is StoreCancelled && console.opened.isEmpty())
            assertTrue("$at: ${asked - at}", asked - at < 10)
            at++
        }
        assertTrue("$at", at > 80) // the listing of what is there, and the look at it
    }

    // Of the same size, nothing at all: only what it is tells them apart.
    @Test
    fun aFolderInAnEmptyFilesPlaceIsNotTheFile() {
        val zip = zip("eboot.bin" to eboot, "sce_sys/param.json" to param(), "empty.bin" to byteArrayOf())
        clean()
        console.file("$APP/eboot.bin", eboot).file("$APP/sce_sys/param.json", param()).folder("$APP/empty.bin")
        assertEquals(R.string.hbstore_repaired, repair(zip).message)
        assertTrue("$APP/empty.bin" in console.files)
    }

    // The folder it is in has just listed it: a passing 550 says nothing of what is in it.
    @Test
    fun aFolderThatIsListedAndDoesNotOpenIsNotMissing() {
        for (folder in listOf(APP, "$APP/data", "$APP/data/levels")) {
            whole()
            val before = disk()
            var seen = 0
            val once = object : ConsoleFiles by console {
                override fun listAll(dir: String) = if (dir == folder && seen++ == 1) throw FtpException("no such folder", final = true, missing = true) else console.listAll(dir)
            }
            web.body(zipUrl, good)
            assertEquals(folder, StoreFailure.ConsoleWouldNotRead, failureOf { another(once).installFolder(folderApp, CatalogueDetail("", "", "", zipUrl, hexOf("SHA-256", good), ""), web.downloader, false, repairs = true) })
            assertEquals(before, disk())
            assertEquals(web.asked.size, web.ranges.size)
        }
    }

    @Test
    fun aRepairWithoutAnAnswerSaysNothingIsMissingAndDownloadsNothing() {
        for (at in listOf("list $APP", "list $APP/data/levels", "size $APP/data/levels/1.dat")) for ((refused, failure) in listOf(true to StoreFailure.ConsoleWouldNotRead, false to StoreFailure.ConsoleLost)) for (times in if (at.startsWith("size")) 0..0 else 0..1) {
            whole()
            console.file("$APP/data/levels/1.dat", "changed")
            val before = disk()
            var seen = 0
            val fails = { call: String -> call == at && seen++ >= times }
            console.refuses = { refused && fails(it) }
            console.loses = { !refused && fails(it) }
            assertEquals("$at $times", failure, failureOf { repair() })
            assertEquals(before, disk())
            assertEquals(web.asked.size, web.ranges.size)
        }
    }

    @Test
    fun aRepairStopsWhenTheAppWritesMeanwhileOrTheUserSaysSo() {
        whole()
        console.files -= "$APP/data/levels/1.dat"
        control.cancelAt = { stage, _ -> if (stage == Stage.Sending) console.file(SAVE, "a longer save"); false }
        assertEquals(StoreFailure.AppChanged, failureOf { repair() })
        for (at in listOf(Stage.Looking, Stage.Sending)) {
            control.cancelAt = { stage, _ -> stage == at }
            val before = disk()
            assertThrows(StoreCancelled::class.java) { repair() }
            control.reset()
            assertEquals(before.first, disk().first)
        }
        assertEquals("a longer save", saves())
    }

    // Try again asks for the same repair, with the app in its place by then or not.
    @Test
    fun aRepairThatWasCutIsEndedByTryingAgain() {
        for (moved in listOf(true, false)) {
            whole()
            console.files -= "$APP/data/levels/1.dat"
            val cuts = { call: String -> call.startsWith("rename $STAGING_DIR").also { if (it) console.gone = true } }
            if (moved) console.mutes = cuts else console.loses = cuts
            assertEquals(StoreFailure.UpdateCut, failureOf { repair() })
            console.gone = false
            console.mutes = { false }
            console.loses = { false }
            assertEquals(moved, APP in console.folders)
            assertNull(saves())
            assertEquals(StoreOutcome(R.string.hbstore_repaired, copies = if (moved) listOf("PPSA99999-1", "PPSA99999-2") else listOf("PPSA99999-1")), repair())
            assertEquals("mine", saves())
            assertTrue("$APP/data/levels/1.dat" in console.files)
        }
        // Still only this version: one that another device put there meanwhile stays.
        console.folder(MOVING).file("$APP/sce_sys/param.json", """{"titleId":"PPSA99999","contentVersion":"01.000.001"}""")
        assertEquals(StoreFailure.NotSameVersion, failureOf { repair() })
    }

    @Test
    fun anAppFolderIsUnpackedOnTheWayAndGoesLiveOnlyThen() {
        assertEquals(R.string.hbstore_installed_app, installFolder().message)
        assertEquals(setOf("eboot.bin", "sce_sys/param.json", "data/levels/1.dat"), console.under("/data/homebrew/PPSA99999"))
        assertTrue(console.files["/data/homebrew/PPSA99999/eboot.bin"]!!.contentEquals(eboot))
        assertTrue(console.log.takeWhile { !it.startsWith("rename") }.none { "/data/homebrew" in it })
        // Everything open to everyone before it moves: the console does not start it otherwise.
        assertEquals(setOf("", "/data", "/data/levels", "/data/levels/1.dat", "/eboot.bin", "/sce_sys", "/sce_sys/param.json"), console.opened.map { it.removePrefix("$OWN/1") }.toSet())
        assertFalse(control.stoppable)
    }

    // The catalogue's second list: an ID with the app's own prefix is an app like any other.
    @Test
    fun anAppWhoseIdHasItsOwnPrefixIsInstalledFoundAndRemovedLikeTheOthers() {
        val zip = zip("ANDL00000/eboot.bin" to eboot, "ANDL00000/sce_sys/param.json" to param("ANDL00000"))
        web.body(zipUrl, zip)
        assertEquals(R.string.hbstore_installed_app, work.installFolder(folderApp.copy(titleId = "ANDL00000"), CatalogueDetail("", "", "", zipUrl, hexOf("SHA-256", zip), ""), web.downloader, false).message)
        assertEquals(mapOf("ANDL00000" to "01.000.002"), readInstalled(console, isPs5 = true, emptySet())!!.folders)
        assertEquals("/data/orbislink/removed/ANDL00000", work.remove("ANDL00000").detail)
        assertEquals(emptyMap<String, String>(), readInstalled(console, isPs5 = true, emptySet())!!.folders)
    }

    @Test
    fun anArchiveThatIsNotTheSignedOneNeverGoesLive() {
        console.file("/data/homebrew/PPSA99999/eboot.bin", "the installed one")
        assertEquals(StoreFailure.ArchiveHash, failureOf { installFolder(sha256 = "0".repeat(64)) })
        assertEquals(StoreFailure.ArchiveOtherApp, failureOf { installFolder(zip("PPSA99999/eboot.bin" to eboot, "PPSA99999/sce_sys/param.json" to param("PPSA99998"))) })
        assertEquals("the installed one", console.files["/data/homebrew/PPSA99999/eboot.bin"]!!.decodeToString())
        assertFalse(OWN in console.folders)
        assertTrue(console.log.none { it.startsWith("rename") })
    }

    // The files were chosen by a list read before: an archive with another list, even the signed one, is not unpacked by it.
    @Test
    fun anArchiveSwappedAfterItsListWasReadIsRefused() {
        val at = String(good, Charsets.ISO_8859_1).lastIndexOf("LICENCE.txt")
        val signed = good.copyOf().also { it[at] = 'l'.code.toByte() }
        console.loses = { if (it == "mkdir $OWN") web.body(zipUrl, signed); false }
        assertEquals(StoreFailure.ArchiveDamaged, failureOf { installFolder(sha256 = hexOf("SHA-256", signed)) })
        assertEquals(emptySet<String>(), console.under("/data/homebrew"))
    }

    @Test
    fun aNewVersionKeepsTheOldCopyAndTheUsersFiles() {
        console.file("/data/homebrew/PPSA99999/eboot.bin", "old").file("/data/homebrew/PPSA99999/data/save.dat", "mine").file("/data/homebrew/PPSA99999/roms/a.rom", "mine too")
            .file("$OLD/eboot.bin", "older").file("$OLD/levels/1.dat", "older").file("$OWN/cut/OLD000000.pkg", "left over")
        unfinished += "$OWN/cut"
        assertEquals(emptyList<String>(), installFolder().left)
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
        assertEquals(setOf("eboot.bin", "sce_sys/param.json", "data/levels/1.dat", "data/save.dat", "roms/a.rom"), console.under("/data/homebrew/PPSA99999"))
        assertEquals(setOf("PPSA99999-replaced", "PPSA99999-1"), copies())
        assertEquals(setOf("eboot.bin", "levels/1.dat"), console.under(OLD))
        assertEquals("old", console.files["$KEPT-1/eboot.bin"]!!.decodeToString())
        assertEquals("mine", console.files["/data/homebrew/PPSA99999/data/save.dat"]!!.decodeToString())
    }

    // Regression: a file that came with the app and that the user changed went, without a word, with the update after the next.
    @Test
    fun noUpdateDeletesAnEarlierCopy() {
        for (times in 1..4) {
            console.file("$APP/eboot.bin", "version $times").file("$APP/sce_sys/param.json", "settings $times")
            val outcome = installFolder()
            assertEquals((1..times).map { "PPSA99999-$it" }, outcome.copies)
            for (kept in 1..times) assertEquals("settings $kept", console.files["$KEPT-$kept/sce_sys/param.json"]!!.decodeToString())
            for (said in words { outcome.text(it, "Jogo de Exemplo") }) assertTrue(said, "/data/orbislink/previous (PPSA99999-1" in said && '%' !in said)
        }
    }

    // Open on the console, the app writes a file of its own while the new version goes up, folders down.
    @Test
    fun anAppThatChangedMeanwhileIsNotReplaced() {
        val deep = "$APP/data/a/b/old.sav"
        val changes = listOf<() -> Unit>(
            { console.file("$APP/data/a/b/new.sav", "new") }, { console.file(deep, "longer than it was") }, { console.dates[deep] = "later" },
            { console.files -= deep }, { console.folder("$APP/data/a/b/c") },
        )
        for ((n, change) in changes.withIndex()) {
            clean()
            console.file("$APP/eboot.bin", "old").file(deep, "old save")
            var changed = false
            control.cancelAt = { stage, _ -> if (stage == Stage.Sending && !changed) { changed = true; change() }; false }
            assertEquals("$n", StoreFailure.AppChanged, failureOf { installFolder() })
            assertEquals("old", console.files["$APP/eboot.bin"]!!.decodeToString())
            assertEquals(emptySet<String>(), copies() + console.under(STAGING_DIR))
            installFolder() // closed by now
            assertTrue(console.files["$APP/eboot.bin"]!!.contentEquals(eboot))
        }
        // Another device put it there, or took it away.
        for (there in listOf(true, false)) {
            clean()
            if (there) console.file("$APP/eboot.bin", "old")
            control.cancelAt = { stage, _ -> if (stage == Stage.Sending) { if (there) console.files -= "$APP/eboot.bin" else console.file("$APP/eboot.bin", "another's") }; false }
            assertEquals(StoreFailure.AppChanged, failureOf { installFolder() })
        }
    }

    /** Does [what] in what this TV has sent, all of it there and open to everyone: right before the last look at it. */
    private fun onceSent(what: () -> Unit) {
        var over = false
        console.loses = { call -> if (!over && call == "mkdir /data/homebrew") { over = true; what() }; false }
    }

    // Deleted in another device's Storage, whose question says that the sending fails; or a disk that kept less than it said.
    @Test
    fun aFolderThatIsNoLongerWholeNeverTakesTheAppsPlace() {
        val sent = "$OWN/1"
        val changes = mapOf<String, () -> Unit>(
            "a file" to { console.files -= "$sent/data/levels/1.dat" },
            "a file's size" to { console.file("$sent/data/levels/1.dat", "12") },
            "a folder" to { console.files -= "$sent/data/levels/1.dat"; console.folders -= listOf("$sent/data/levels", "$sent/data") },
            "a folder that is a file now" to { console.files -= "$sent/data/levels/1.dat"; console.folders -= "$sent/data/levels"; console.file("$sent/data/levels", "x") },
            "a file that is a folder now" to { console.files -= "$sent/data/levels/1.dat"; console.folder("$sent/data/levels/1.dat") },
            "an empty folder" to { console.folders -= "$sent/data/none" },
            "all of it" to { work.leftovers().items.single { it.path == sent }.let { one -> StoreWork(console, FakeControl(), Unfinished(File.createTempFile("staged", null).apply { deleteOnExit() }), "ffffffff").removeLeftover(one) } },
        )
        val zip = zip("PPSA99999/eboot.bin" to eboot, "PPSA99999/sce_sys/param.json" to param(), "PPSA99999/data/levels/1.dat" to byteArrayOf(1, 2, 3), "PPSA99999/data/none/" to byteArrayOf())
        for (there in listOf(true, false)) for ((what, change) in changes) {
            clean()
            jobs = 0
            if (there) console.file("$APP/eboot.bin", "old").file(SAVE, "mine")
            onceSent(change)
            val e = assertThrows(what, StoreException::class.java) { installFolder(zip) }
            assertEquals(what, StoreFailure.SentNotWhole, e.failure)
            assertEquals(what, if (there) setOf("eboot.bin", "save.dat") else emptySet(), console.under(APP))
            assertTrue(what, console.log.none { it.startsWith("rename ") })
            assertEquals(what, emptySet<String>(), copies() + console.under(STAGING_DIR))
            for (said in words { e.text(it, "Jogo de Exemplo") }) assertTrue(said, "Jogo de Exemplo" in said && '%' !in said)
        }
        console.loses = { false }
        installFolder(zip)
        assertTrue(console.files["$APP/eboot.bin"]!!.contentEquals(eboot))
        clean()
        console.keeps = 100_000
        assertEquals(StoreFailure.SentNotWhole, failureOf { installFolder(zip) })
    }

    // Another device's deletion goes on after the last look, until the folder has its new name; trying again ends it, and nothing in the app's place is deleted.
    @Test
    fun anAppThatLostFilesOnItsWayInIsNotSaidToBeInstalled() {
        for (start in listOf("installed", "nothing", "cut")) for (repairs in if (start == "installed") listOf(true, false) else listOf(false)) {
            clean()
            if (start == "installed") console.file("$APP/eboot.bin", "old").file("$APP/sce_sys/param.json", param()).file(SAVE, "mine")
            if (start == "cut") console.file("$MOVING/eboot.bin", "old").file("$MOVING/save.dat", "mine")
            val sent = "$OWN/${jobs + 1}"
            var over = false
            console.loses = {
                if (!over && it.startsWith("rename ")) { over = true; console.files -= "$sent/sce_sys/param.json" }
                if (over && it == "list $APP") console.file("$APP/new.dat", "new")
                false
            }
            val run = "$start, repairs $repairs"
            val e = assertThrows(run, StoreException::class.java) { if (repairs) repair(small) else installFolder(small) }
            console.loses = { false }
            assertEquals(run, if (start == "nothing") StoreFailure.AppNotWhole to "" else StoreFailure.UpdateCut to MOVING, e.failure to e.detail)
            assertEquals(run, if (repairs) R.string.hbstore_repaired else R.string.hbstore_installed_app, (if (repairs) repair(small) else installFolder(small)).message)
            assertEquals(run, "mine".takeIf { start != "nothing" }, saves())
            assertEquals(run, "new", console.files["$APP/new.dat"]?.decodeToString())
            assertTrue(run, "$APP/sce_sys/param.json" in console.files)
        }
    }

    // The new app is in its place by then, and what its page has for it depends on what it lost: the sentence is true of each.
    @Test
    fun aNewAppThatLostFilesOnItsWayInIsEndedByWhatItsPageOffers() {
        for ((lost, shared, offers) in listOf(
            Triple("data/1.dat", false, "Repair"), Triple("sce_sys/param.json", false, "Remove"),
            Triple("data/1.dat", true, "Install"), Triple("sce_sys/param.json", true, "Install"),
        )) {
            clean()
            val app = folderApp.copy(sharesId = shared)
            val sent = "$OWN/${jobs + 1}"
            var over = false
            console.loses = { if (!over && it.startsWith("rename ")) { over = true; console.files -= "$sent/$lost" }; false }
            val e = assertThrows(StoreException::class.java) { installFolder(small, app = app) }
            console.loses = { false }
            val run = "$lost, shared $shared"
            assertEquals(run, StoreFailure.AppNotWhole, e.failure)
            for (said in words { e.text(it, "Jogo de Exemplo") }) assertTrue(said, "Jogo de Exemplo" in said && '%' !in said)
            fun row() = storeRows(listOf(app), emptyList(), readInstalled(console, isPs5 = true, emptySet()), isPs5 = true).single()
            assertEquals(run, offers, if (row().repairable != null) "Repair" else if (row().ready(false).isNotEmpty()) "Install" else "Remove".takeIf { row().installedAs == InstalledAs.Folder })
            if (offers == "Remove") work.remove("PPSA99999")
            if (offers == "Repair") repair(small) else installFolder(small, app = app, agreed = row().mayReplaceAnother(row().ready(false).single()))
            assertEquals(run, setOf("eboot.bin", "sce_sys/param.json", "data/1.dat"), console.under(APP))
        }
    }

    // Without an answer nothing is known to be missing, and nothing moves either.
    @Test
    fun aLastLookWithoutAnAnswerStopsTheInstallAndSaysNothingIsMissing() {
        for (at in listOf("list $OWN/1", "list $OWN/1/data/levels", "size $OWN/1/eboot.bin")) for ((refused, failure) in listOf(true to StoreFailure.ConsoleWouldNotRead, false to StoreFailure.ConsoleLost)) {
            clean()
            jobs = 0
            console.file("$APP/eboot.bin", "old")
            var over = false
            onceSent { over = true; if (at.startsWith("size")) console.file("$OWN/1/eboot.bin", "cut") }
            console.refuses = { refused && over && it == at }
            val sent = console.loses
            console.loses = { sent(it) || !refused && over && it == at }
            assertEquals(at, failure, failureOf { installFolder() })
            assertEquals("old", console.files["$APP/eboot.bin"]!!.decodeToString())
            assertTrue(at, console.log.none { it.startsWith("rename ") })
        }
    }

    // A listing may cut the size of a large file short: SIZE has the whole of it.
    @Test
    fun aListingThatSaysAnotherSizeIsAskedAbout() {
        val cuts = object : ConsoleFiles by console {
            override fun listAll(dir: String) = console.listAll(dir).map { it.copy(size = it.size % 100_000) }
        }
        web.body(zipUrl, good)
        val outcome = StoreWork(cuts, control, unfinished, "0a1b2c3d").installFolder(folderApp, CatalogueDetail("", "", "", zipUrl, hexOf("SHA-256", good), ""), web.downloader, false)
        assertEquals(R.string.hbstore_installed_app, outcome.message)
    }

    // The new version is open already and writes its own save between two of the moves: some servers rename over it.
    @Test
    fun nothingMovesOntoAFileThatGotThereMeanwhile() {
        console.file("$APP/eboot.bin", "old").file("$APP/a.dat", "mine").file(SAVE, "100 hours")
        console.loses = { call -> if (call.startsWith("rename $MOVING/a.dat ")) console.file(SAVE, "a new game"); false }
        assertEquals(listOf("$KEPT-1/save.dat"), installFolder().left)
        assertEquals("a new game", saves())
        assertEquals("100 hours", console.files["$KEPT-1/save.dat"]!!.decodeToString())
    }

    // The newer copy's save went on, and the app has already put it elsewhere: its place is not the older one's.
    @Test
    fun aNameANewerCopyHadIsNeverFilledByAnOlderOne() {
        console.file("$APP/eboot.bin", "old").file(SAVE, "100 hours").file("$KEPT/save.dat", "first save")
        console.loses = { call -> if (call == "list $KEPT") console.file("$APP/profile/save.dat", console.files.remove(SAVE)!!); false }
        assertEquals(listOf("$KEPT-1/save.dat"), installFolder().left)
        assertNull(saves())
        assertEquals("first save", console.files["$KEPT-1/save.dat"]!!.decodeToString())
    }

    // Another device began an update meanwhile and takes from the same copies: they keep the names it knows.
    @Test
    fun copiesALaterUpdateIsTakingFromKeepTheirNames() {
        console.file("$APP/eboot.bin", "old").file("$APP/data", "a file")
        console.loses = { call -> if (call == "list $MOVING") console.folder("$KEPT-moving-2"); false }
        assertEquals(listOf("$MOVING/data"), installFolder().left)
        assertEquals(setOf("PPSA99999-moving-1", "PPSA99999-moving-2"), copies())
        console.loses = { false }
        assertEquals(listOf("$KEPT-1/data"), installFolder().left) // it never ended: the next one goes on with them
        assertEquals(setOf("PPSA99999-1", "PPSA99999-2", "PPSA99999-3"), copies())
    }

    // Asked for all the same (a list read before, another device meanwhile): refused before anything is downloaded.
    @Test
    fun neitherTheSameNorAnOlderVersionIsInstalledAgain() {
        for ((there, failure) in listOf("01.000.002" to StoreFailure.AlreadyInstalled, "01.000.003" to StoreFailure.NewerInstalled)) {
            clean()
            console.file("$APP/sce_sys/param.json", """{"titleId":"PPSA99999","contentVersion":"$there"}""")
            assertEquals(there, failure, failureOf { installFolder(app = folderApp) })
            assertEquals(emptyList<String>(), web.asked + console.log)
        }
        web.body(url, pkg)
        for ((there, failure) in listOf("1.0" to StoreFailure.AlreadyInstalled, "01.50" to StoreFailure.NewerInstalled, "" to StoreFailure.AlreadyInstalled)) {
            console.folder("/user/app/LAPY00000").file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to there))
            val rpi = TestInstaller(uninstalls = true)
            assertEquals(there, failure, failureOf { install(installer = rpi, agreed = true) })
            assertEquals(emptyList<String>(), web.asked + console.log + rpi.calls)
        }
    }

    // Nothing to remove, and nothing to delete first on the console, whose home screen has no such app.
    @Test
    fun anEmptyFolderAFailedInstallLeftStopsNoInstall() {
        web.body(url, pkg)
        console.folder("/user/app/LAPY00000").folder("/system_data/priv/appmeta/LAPY00001")
        for (uninstalls in listOf(true, false)) {
            val installer = TestInstaller(uninstalls = uninstalls)
            install(installer = installer)
            assertEquals(listOf("install"), installer.calls)
        }
    }

    // What is there may be the other app: its version says nothing, and it goes only when the user said so.
    @Test
    fun anAppWhoseIdAnotherOneUsesTakesItsPlaceOnlyOnceAgreedAndWhateverTheVersions() {
        val shared = folderApp.copy(sharesId = true)
        for (there in listOf("01.000.001", "01.000.002", "02.000.000", "")) {
            clean()
            console.file("$APP/eboot.bin", "theirs").file("$APP/sce_sys/param.json", """{"titleId":"PPSA99999","contentVersion":"$there"}""")
            assertEquals(there, StoreFailure.AlreadyInstalled, failureOf { installFolder(app = shared) })
            assertEquals("theirs", console.files["$APP/eboot.bin"]!!.decodeToString())
            assertEquals(R.string.hbstore_installed_app, installFolder(app = shared, agreed = true).message)
            assertTrue(there, console.files["$APP/eboot.bin"]!!.contentEquals(eboot))
        }
        clean()
        assertEquals(R.string.hbstore_installed_app, installFolder(app = shared).message) // nothing there to ask about
    }

    // Nothing was being written: none of these is a full disk.
    @Test
    fun aReadingThatIsRefusedIsNotADiskThatIsFull() {
        web.body(url, pkg)
        console.refuses = { it == "list /user/app" } // what it has is not known: its installer says if it is there
        assertEquals(R.string.hbstore_installed, install().message)
        console.refuses = { it.startsWith("size $OWN") }
        assertEquals(StoreFailure.ConsoleWouldNotRead, failureOf { install() })
        console.refuses = { it == "list $STAGING_DIR" } // refused is an answer: the console is there, its installer is not
        assertEquals(StoreFailure.NexhenSilent, failureOf { install(installer = TestInstaller().apply { closed = true }) })

        console.file("$APP/eboot.bin", "x").folder("/data/orbislink/removed").file("$KEPT-1/eboot.bin", "old")
        for (folder in listOf(APP, "/data/orbislink/removed")) {
            console.refuses = { it == "list $folder" }
            assertEquals(folder, StoreFailure.ConsoleWouldNotRead, failureOf { work.remove("PPSA99999") })
        }
        console.refuses = { false }
        val left = work.leftovers().items.single()
        console.refuses = { it == "list /data/orbislink/previous" }
        assertEquals(StoreFailure.ConsoleWouldNotRead, failureOf { work.removeLeftover(left) })
        console.refuses = { it == "list /data" }
        assertEquals(StoreFailure.ConsoleWouldNotRead, failureOf { work.putTool("/data", "tool.elf") { byteArrayOf(1) } })
        assertFalse(console.files.keys.any { "tool.elf" in it })
        // Its answer lost, and what is there not told: the console may be gone, and nothing says it is out of space.
        var lost = false
        console.loses = { call -> call.startsWith("rename $APP ").also { if (it) lost = true } }
        console.refuses = { lost && it == "list /data/orbislink/removed" }
        assertEquals(StoreFailure.ConsoleLost, failureOf { work.remove("PPSA99999") })
        assertTrue("$APP/eboot.bin" in console.files)
    }

    private fun saves() = console.files[SAVE]?.decodeToString()

    // Regression: the app's own new file made the user's look replaced, and the next update deleted it without a word.
    @Test
    fun aFileThatCouldNotGoOnIsSaidAndOutlivesTheOneTheAppWritesInItsPlace() {
        val failures = listOf<(String) -> Unit>({ console.refuses = failing(it) }, { console.loses = failing(it) })
        for (failed in failures) {
            clean()
            console.file("$APP/eboot.bin", "old").file(SAVE, "100 hours").file("$APP/zz.dat", "mine too")
            failed("rename $MOVING/save.dat ")
            val outcome = installFolder()
            assertEquals(listOf("$KEPT-1/save.dat"), outcome.left)
            assertTrue("$APP/zz.dat" in console.files) // one that fails does not hold the rest
            for (language in listOf("en", "pt-rPT")) {
                RuntimeEnvironment.setQualifiers(language)
                val said = outcome.text(RuntimeEnvironment.getApplication(), "Jogo de Exemplo")
                assertTrue(said, "$KEPT-1/save.dat" in said && '%' !in said)
            }

            console.loses = { false }
            console.refuses = { false }
            console.file(SAVE, "a new game")
            repeat(3) { times ->
                assertEquals(emptyList<String>(), installFolder().left) // said once
                assertEquals("a new game", saves())
                assertEquals("100 hours", console.files["$KEPT-1/save.dat"]!!.decodeToString())
                assertEquals((1..times + 2).map { "PPSA99999-$it" }.toSet(), copies())
            }
        }
    }

    // Regression: the same when the console went away with the new version in place and every file of the user's behind.
    @Test
    fun filesOfAnUpdateCutBeforeTheyWentOnOutliveWhatTheAppWrites() {
        console.file("$APP/eboot.bin", "old").file(SAVE, "100 hours")
        console.mutes = { call -> call.startsWith("rename $STAGING_DIR").also { if (it) console.gone = true } }
        val cut = assertThrows(StoreException::class.java) { installFolder() }
        assertEquals(StoreFailure.UpdateCut, cut.failure)
        assertEquals(MOVING, cut.detail)
        console.gone = false
        console.mutes = { false }
        assertTrue(console.files["$APP/eboot.bin"]!!.contentEquals(eboot))
        console.file(SAVE, "a new game")
        assertEquals(listOf("$KEPT-1/save.dat"), installFolder().left)
        repeat(3) {
            assertEquals("a new game", saves())
            assertEquals("100 hours", console.files["$KEPT-1/save.dat"]!!.decodeToString())
            assertEquals(emptyList<String>(), installFolder().left)
        }
    }

    // Regression: that next install is of the very version there, as an archive's own version is the catalogue's.
    @Test
    fun theVersionOfAnUpdateThatWasCutIsInstalledAgainUntilTheFilesAreBack() {
        console.file("$APP/eboot.bin", "old").file(SAVE, "mine").file("$APP/sce_sys/param.json", """{"titleId":"PPSA99999","contentVersion":"01.000.001"}""")
        console.mutes = { call -> call.startsWith("rename $STAGING_DIR").also { if (it) console.gone = true } }
        assertEquals(StoreFailure.UpdateCut, failureOf { installFolder(app = folderApp) })
        console.gone = false
        console.mutes = { false }
        fun offered(app: CatalogueApp = folderApp) = storeRows(listOf(app), emptyList(), readInstalled(console, isPs5 = true, emptySet()), isPs5 = true).single().ready(false).size
        assertEquals(1, offered())
        // A copy that could not be asked about says nothing, and an older version never goes over a newer one.
        console.refuses = { it == "list ${StoreWork.PREVIOUS}" }
        assertEquals(0, offered())
        assertEquals(StoreFailure.AlreadyInstalled, failureOf { installFolder(app = folderApp) })
        console.refuses = { false }
        val older = folderApp.copy(contentVersion = "01.000.001")
        assertEquals(0, offered(older))
        assertEquals(StoreFailure.NewerInstalled, failureOf { installFolder(app = older) })

        assertEquals(emptyList<String>(), installFolder(app = folderApp).left)
        assertEquals("mine", saves())
        // Back in the app: no more. Nor for another title's, or a name no install goes on with.
        for (other in listOf(null, "${StoreWork.PREVIOUS}/PPSA99998-moving-1", "$KEPT-moving-", "$KEPT-moving-01")) {
            other?.let { console.folder(it) }
            assertEquals(other, 0, offered())
            assertEquals(other, StoreFailure.AlreadyInstalled, failureOf { installFolder(app = folderApp) })
        }
    }

    // Its version was among what the cut left out: without Install the files would have no way back into the app.
    @Test
    fun anUpdateThatWasCutIsEndedAlsoWhenTheAppDoesNotSayItsVersion() {
        console.file("$APP/eboot.bin", "old").file(SAVE, "mine").file("$APP/sce_sys/param.json", """{"titleId":"PPSA99999","contentVersion":"01.000.001"}""")
        var over = false
        console.loses = { if (!over && it.startsWith("rename $STAGING_DIR")) { over = true; console.files -= "$OWN/1/sce_sys/param.json" }; false }
        assertEquals(StoreFailure.UpdateCut, failureOf { installFolder(app = folderApp) })
        console.loses = { false }
        assertNull(saves())
        fun row() = storeRows(listOf(folderApp), emptyList(), readInstalled(console, isPs5 = true, emptySet()), isPs5 = true).single()
        assertEquals(InstalledAs.Folder to "", row().installedAs to row().installedVersion)
        assertEquals(listOf(true), row().ready(false).map { it.finishes })
        assertEquals(emptyList<String>(), installFolder(app = folderApp).left)
        assertEquals("mine", saves())
        assertEquals(0, row().ready(false).size)
        // Not cut, a version nobody can read is no reason to offer it again.
        console.file("$APP/sce_sys/param.json", "{}")
        assertEquals(0, row().ready(false).size)
    }

    // The app is started while its files still go on: its file is not one the version shipped, and is not replaced.
    @Test
    fun aFileTheAppWritesDuringTheUpdateDoesNotPassForTheNewVersions() {
        // Before that name's turn, or as its move is lost on the way: a new name that is there is then not the user's.
        for (moment in listOf("list $APP", "rename $MOVING/save.dat $SAVE")) {
            clean()
            console.file("$APP/eboot.bin", "old").file(SAVE, "100 hours")
            console.loses = { call -> (call == moment && MOVING in console.folders).also { if (it) console.file(SAVE, "a new game") } && call.startsWith("rename") }
            assertEquals(moment, listOf("$KEPT-1/save.dat"), installFolder().left)
            assertEquals("100 hours", console.files["$KEPT-1/save.dat"]!!.decodeToString())
            assertEquals("a new game", saves())
        }
    }

    @Test
    fun aBreakInTheConnectionLeavesTheFilesForTheNextUpdate() {
        console.file("$APP/eboot.bin", "old").file(SAVE, "mine")
        var lost = 0
        console.loses = { call -> (call.startsWith("rename $MOVING/") || lost in 1..2).also { if (it) lost++ } }
        assertEquals(listOf(MOVING), installFolder().left)
        console.loses = { false }
        assertEquals(emptyList<String>(), installFolder().left)
        assertEquals("mine", saves())
    }

    // A number the console never gave would be a path where nothing is.
    @Test
    fun aConsoleGoneBeforeTheCopyGetsItsNumberIsSaidByTheNameItHas() {
        console.file("$APP/eboot.bin", "old").file("$APP/data", "mine")
        var over = false
        var seen = 0 // the first is the look at what went in
        console.loses = { call -> over.also { if (call == "list $APP" && MOVING in console.folders && ++seen == 2) over = true } }
        assertEquals(listOf("$MOVING/data"), installFolder().left)
        assertEquals("mine", console.files["$MOVING/data"]!!.decodeToString())
    }

    // The PC's Store may have made any of these, and been cut, on the same console.
    @Test
    fun anInstallGoesOnWithWhateverThePcLeft() {
        for (app in listOf(false, true)) {
            // Files on their way, or an older version's copy: brought in, and the copy gets its number.
            for (name in listOf(MOVING, "$KEPT-moving-12", KEPT)) {
                clean()
                console.file("$name/eboot.bin", "old").file("$name/data/save.dat", "mine").file("$name/roms/a.rom", "mine too")
                if (app) console.file("$APP/eboot.bin", "newer")
                assertEquals(name, emptyList<String>(), installFolder().left)
                assertEquals("mine", console.files["$APP/data/save.dat"]!!.decodeToString())
                assertEquals("mine too", console.files["$APP/roms/a.rom"]!!.decodeToString())
                assertTrue(console.files["$APP/eboot.bin"]!!.contentEquals(eboot))
                assertEquals(name, (1..if (app) 2 else 1).map { "PPSA99999-$it" }.toSet(), copies())
            }
            // Told before, or not one of ours: no update touches it, whatever is in it.
            for (name in listOf("$KEPT-1", "$KEPT-12", "$KEPT-moving-01", "$KEPT-2 backup", "$KEPT-moving-", "${KEPT}0")) {
                clean()
                console.file("$name/data/save.dat", "mine")
                if (app) console.file("$APP/eboot.bin", "old")
                repeat(2) { assertEquals(name, emptyList<String>(), installFolder().left) }
                assertEquals("mine", console.files["$name/data/save.dat"]!!.decodeToString())
                assertFalse("$APP/data/save.dat" in console.files)
            }
            // The TV's own of before, which its next update deleted.
            clean()
            console.file("$OLD/eboot.bin", "older").file("$OLD/data/save.dat", "not the user's")
            if (app) console.file("$APP/eboot.bin", "old")
            assertEquals(emptyList<String>(), installFolder().left)
            assertEquals(setOf("eboot.bin", "data/save.dat"), console.under(OLD))
        }
        // The number goes after the highest one there.
        clean()
        console.file("$APP/eboot.bin", "old").file("$APP/data", "mine").file("$KEPT-7/x", "said before").file("$KEPT-moving-9/data", "mine, older")
        assertEquals(listOf("$KEPT-8/data", "$KEPT-9/data"), installFolder().left)
        assertEquals("mine", console.files["$KEPT-9/data"]!!.decodeToString())
    }

    // Two copies with one name: the newer one is tried, and the older never takes the place it could not.
    @Test
    fun anOlderFileNeverTakesThePlaceOfANewerOne() {
        for (refused in listOf("list $MOVING", "list $MOVING/data", "rename $MOVING/data/save.dat ")) {
            clean()
            console.file("$APP/eboot.bin", "old").file("$APP/data/save.dat", "100 hours").file("$KEPT/data/save.dat", "first save")
            console.refuses = { it == refused || refused.startsWith("rename") && it.startsWith(refused) }
            assertEquals(2, installFolder().left.size)
            assertFalse(refused, "$APP/data/save.dat" in console.files)
            assertEquals("first save", console.files["$KEPT-1/data/save.dat"]!!.decodeToString())
            assertEquals("100 hours", console.files["$KEPT-2/data/save.dat"]!!.decodeToString())
            console.refuses = { false }
        }
    }

    // Nothing moves when what is there could not be read.
    @Test
    fun aListingRefusedBeforeTheAppMovesStopsTheUpdate() {
        for (folder in listOf("/data/homebrew", "/data/orbislink/previous", APP, "$APP/data/a")) {
            clean()
            console.file("$APP/eboot.bin", "old").file(SAVE, "mine").folder("$APP/data/a")
            val asked = mutableListOf<String>()
            console.refuses = { asked += it; it == "list $folder" }
            assertEquals(StoreFailure.ConsoleWouldNotRead, failureOf { installFolder() })
            assertTrue(folder, asked.none { it.startsWith("rename ") })
            assertEquals(setOf("eboot.bin", "save.dat"), console.under(APP))
            assertEquals(emptySet<String>(), copies())
            console.refuses = { false }
        }
        // The apps' folder is asked for several times: whichever is refused, up to the first rename.
        var time = 0
        do {
            clean()
            console.file("$APP/eboot.bin", "old").file(SAVE, "mine")
            var asked = 0
            console.refuses = { it == "list /data/homebrew" && MOVING !in console.folders && asked++ == time }
            val e = runCatching { installFolder() }.exceptionOrNull() as StoreException?
            if (asked > time) {
                assertEquals("$time", StoreFailure.ConsoleWouldNotRead, e?.failure)
                assertTrue("$time", console.log.none { it.startsWith("rename ") })
            }
        } while (asked > time++)
        assertTrue("$time", time > 3)
        console.refuses = { false }
    }

    private class Killed : Error()

    /**
     * An update whose request number [at] goes wrong, [how] of [FAULTS], from [start]; then the app writes its own save if
     * it has none ([plays]), and two good updates. The user's save must be in the app or where the user was told, never an
     * older one in its place, and none is ever deleted. False when the update had no such request. [repairs]: it is a repair.
     */
    private fun survives(start: Int, how: String, at: Int, plays: Boolean, repairs: Boolean = false): Boolean {
        val save = "data/save.dat"
        clean()
        val numbering = Regex("[0-9]+ $KEPT-[0-9]+")
        if (start !in listOf(2, 4, 8)) console.file("$APP/eboot.bin", "old")
        val at0 = when (start) { 2 -> KEPT; 4, 5, 9 -> MOVING; 8 -> "$KEPT-moving-10"; else -> APP }
        console.file("$at0/$save", "user save")
        when (start) {
            1 -> console.file("$OLD/eboot.bin", "older") // a copy already replaced
            2 -> console.file("$KEPT/eboot.bin", "old") // cut in half by an older version
            3 -> console.file("$KEPT/$save", "first save") // left behind by one, and the app has a newer one
            4 -> console.file("$MOVING/eboot.bin", "old") // cut between the two renames
            5 -> console.file("$MOVING/eboot.bin", "older") // cut with the new version in place
            6 -> console.file("$MOVING/$save", "first save").file("$OLD/eboot.bin", "older")
            7 -> console.file("$KEPT-1/$save", "first save") // told before
            8 -> console.file("$KEPT-moving-9/$save", "first save") // cut twice, the app gone
            9 -> console.file("$MOVING/eboot.bin", "older").file("$APP/$save", "a new game") // the same, and the app was started
        }
        if (repairs) console.file("$APP/sce_sys/param.json", param())
        val run = "start $start, $how, request $at, plays $plays, repairs $repairs"
        val user = { console.files.filterValues { it.decodeToString() == "user save" }.keys }
        var asked = 0
        var first = ""
        val broken = { n: Int -> n == at || n > at && how in listOf("refused from there on", "lost from there on", "done and lost", "killed") }
        console.loses = { call -> if (asked++ == at) first = call; if (how == "killed" && broken(asked - 1)) throw Killed(); broken(asked - 1) && (how.startsWith("lost") || how == "done and lost" && asked - 1 > at) }
        console.refuses = { how.startsWith("refused") && broken(asked - 1) }
        console.mutes = { how.startsWith("done") && asked - 1 == at }
        val told = mutableSetOf<String>()
        fun known() = user().any { file -> file.startsWith("$APP/") || told.any { file == it || file.startsWith("$it/") } }
        try {
            val outcome = if (repairs) repair(small) else installFolder(small)
            if (repairs) assertTrue(run, outcome.message in listOf(R.string.hbstore_repaired, R.string.hbstore_installed_app_closed) && "$APP/data/1.dat" in console.files)
            told += outcome.left
            // Said where it is now. Whether the copy got its number is not known when that very request and the console are lost.
            if (how != "lost from there on" || !first.substringAfter("$KEPT-moving-").matches(numbering)) assertTrue("$run: in ${user()}, said $told", known())
        } catch (_: Killed) {
        } catch (e: StoreException) {
            // An app or a file no longer in its place is said with where it is.
            if (how != "killed" && at0 == APP && "$APP/$save" !in console.files) assertTrue("$run: $e", e.failure == StoreFailure.UpdateCut && user().single().startsWith("${e.detail}/"))
        }
        if (how == "killed") told.clear() // nobody saw it; between the numbers of two copies, the next update names the copy and not the file
        console.loses = { false }
        console.refuses = { false }
        console.mutes = { false }
        if (asked <= at) return false
        if (plays && APP in console.folders && "$APP/$save" !in console.files) console.file("$APP/$save", "a new game")
        repeat(2) {
            val again = if (repairs && "$APP/sce_sys/param.json" !in console.files) repair(small) else installFolder(small)
            told += again.left
            if (how == "killed") told += again.copies.map { "${StoreWork.PREVIOUS}/$it" }
        }
        assertTrue("$run: in ${user()}, said $told", known())
        assertFalse(run, console.files["$APP/$save"]?.decodeToString() == "first save")
        if (start in listOf(3, 6, 7, 8)) assertTrue(run, console.files.values.any { it.decodeToString() == "first save" })
        assertTrue(run, console.files["$APP/eboot.bin"]!!.contentEquals(byteArrayOf(7)))
        return true
    }

    @Test
    fun noFailureDuringAnUpdateLosesOrHidesAFileOfTheUsers() {
        var runs = 0
        for (start in 0..9) for (how in FAULTS) for (plays in listOf(false, true)) {
            var at = 0
            while (survives(start, how, at, plays)) at++
            runs += at
            at = 0
            if (start == 0) while (survives(start, how, at, plays, repairs = true)) at++
        }
        assertTrue("$runs", runs > 3_000)
    }

    /** Whatever fails, and whatever the app writes in between: every file of the user's is on the console, and one that is not in the app is said. */
    @Test
    fun noSeriesOfUpdatesLosesAFileOrLeavesItUnsaid() {
        val versions = listOf(
            arrayOf("eboot.bin" to byteArrayOf(7), "sce_sys/param.json" to param(), "data/1.dat" to byteArrayOf(1)),
            arrayOf("eboot.bin" to byteArrayOf(7), "sce_sys/param.json" to param(), "roms" to byteArrayOf(2), "data/2.dat" to byteArrayOf(2)),
            arrayOf("eboot.bin" to byteArrayOf(7), "sce_sys/param.json" to param(), "roms/a..b/x" to byteArrayOf(3), "data" to byteArrayOf(3)),
        ).map { zip(*it) }
        val names = listOf("save.dat", "data/save.dat", "roms/a.rom", "roms/a..b/y", "z...z")
        repeat(SERIES) { seed ->
            val random = Random(seed)
            clean()
            // Every other console lists links as what they lead to; there the user's are to a folder outside the app's.
            console.statsLinks = seed % 2 == 1
            console.file("$USB/a.rom", "outside").file("$USB/b/c.rom", "outside")
            val mine = mutableSetOf<String>()
            val told = mutableSetOf<String>()
            fun play() {
                if (APP !in console.folders) return
                for (name in names.filter { random.nextInt(3) == 0 && "$APP/$it" !in console.files }) {
                    val above = generateSequence("$APP/$name".substringBeforeLast('/')) { it.substringBeforeLast('/') }.takeWhile { it != APP }
                    if (above.any { it in console.files }) continue
                    console.file("$APP/$name", "$seed ${mine.size}".also { mine += it })
                    if (!console.statsLinks && random.nextInt(5) == 0) console.links += "$APP/$name"
                }
                val link = "$APP/${listOf("roms", "data", "data/more").random(random)}"
                if (console.statsLinks && random.nextInt(3) == 0 && link !in console.folders && link !in console.files && link.substringBeforeLast('/') in console.folders) console.link(link, to = USB)
            }
            repeat(7) { step ->
                val last = step == 6
                var going = false
                val faults = if (last) 0 else random.nextInt(3) * 5
                fun fault(of: Int) = going && random.nextInt(100) < of
                console.loses = { call -> if (call == "list /data/orbislink/previous") going = true; if (fault(faults / 4)) console.gone = true; console.gone || fault(faults) }
                console.mutes = { fault(faults) }
                console.refuses = { fault(faults) }
                if (random.nextInt(3) == 0) console.folders -= USB else console.folder(USB) // its drive unplugged now and then
                val had = APP in console.folders
                var done = false
                try {
                    if (!last && random.nextInt(6) == 0) work.remove("PPSA99999") else {
                        told += installFolder(versions[random.nextInt(3)]).left
                        done = true
                    }
                } catch (_: StoreException) {
                }
                console.gone = false
                console.loses = { false }
                console.mutes = { false }
                console.refuses = { false }
                val at = console.files.entries.groupBy({ it.value.decodeToString() }, { it.key })
                for (file in mine) {
                    assertTrue("series $seed step $step: '$file' is gone", file in at)
                    // One whose copy may still have its first name is told again by the next update.
                    if (done) assertTrue("series $seed step $step: '$file' is in ${at[file]}, said $told", at[file]!!.any { path ->
                        path.startsWith("$APP/") || "/removed/" in path || told.any { path == it || path.startsWith("$it/") } || !last && "-moving-" in path
                    })
                }
                assertEquals("series $seed step $step", setOf("a.rom", "b/c.rom"), console.under(USB))
                assertTrue("series $seed step $step", !had || console.folders.any { it == APP || it.startsWith("/data/orbislink/previous/") || it.startsWith("/data/orbislink/removed/") })
                play()
            }
        }
    }

    /** An app as small as one gets, for the tests that install it thousands of times. */
    private val small = zip("eboot.bin" to byteArrayOf(7), "sce_sys/param.json" to param(), "data/1.dat" to byteArrayOf(1))

    /** Nothing of ours, or of the apps', on the console. */
    private fun clean() {
        console.files.clear()
        console.links.clear()
        console.folders.removeAll { it.startsWith("/data/") }
        console.opened.clear()
        console.dates.clear()
        console.log.clear()
        web.asked.clear()
        web.ranges.clear()
        control.stages.clear()
    }

    private fun failing(call: String): (String) -> Boolean = { it.startsWith(call) }

    /** The copies kept of earlier versions, by name. */
    private fun copies() = console.folders.filter { it.substringBeforeLast('/') == "/data/orbislink/previous" }.map { it.substringAfterLast('/') }.toSet()

    @Test
    fun anUpdateCutBetweenItsTwoRenamesIsPickedUpByTheNextInstall() {
        console.file("$APP/eboot.bin", "old").file(SAVE, "mine")
        console.loses = { call -> call.startsWith("rename $STAGING_DIR").also { if (it) console.gone = true } }
        val cut = assertThrows(StoreException::class.java) { installFolder() }
        assertEquals(StoreFailure.UpdateCut, cut.failure)
        assertEquals(MOVING, cut.detail)
        console.gone = false
        console.loses = { false }
        assertFalse(APP in console.folders)
        assertEquals("mine", console.files["$MOVING/save.dat"]!!.decodeToString())

        assertEquals(emptyList<String>(), installFolder().left)
        assertEquals("mine", saves())
        assertTrue(console.files["$APP/eboot.bin"]!!.contentEquals(eboot))
        assertEquals("old", console.files["$KEPT-1/eboot.bin"]!!.decodeToString())
    }

    @Test
    fun anAppThatCouldNotGoBackIsSaidWithItsPath() {
        console.file("$APP/eboot.bin", "old").file(SAVE, "mine")
        console.refuses = { it.startsWith("rename $STAGING_DIR") || it.startsWith("rename $MOVING ") }
        val cut = assertThrows(StoreException::class.java) { installFolder() }
        assertEquals(StoreFailure.UpdateCut, cut.failure)
        for (language in listOf("en", "pt-rPT")) {
            RuntimeEnvironment.setQualifiers(language)
            assertTrue(MOVING in cut.text(RuntimeEnvironment.getApplication(), "Jogo de Exemplo"))
        }
        console.refuses = { false }
        installFolder()
        assertEquals("mine", saves())
    }

    @Test
    fun aRenameDoneWhoseAnswerIsLostIsNotAFailure() {
        console.file("$APP/eboot.bin", "old").file(SAVE, "mine")
        console.mutes = failing("rename ")
        assertEquals(StoreOutcome(R.string.hbstore_installed_app, copies = listOf("PPSA99999-1")), installFolder())
        assertEquals("mine", saves())
    }

    // It was said to be installed, removed or put when it was not, and a save stayed out of the app without a word.
    @Test
    fun aRenameTheConsoleOnlySaysItDidIsNotDone() {
        val tools = "/data/etaHEN/payloads"
        for (there in listOf(false, true)) for (rename in listOf("$OWN/", "$APP ")) {
            clean()
            if (there) console.file("$APP/eboot.bin", "old").file(SAVE, "mine") else if (rename != "$OWN/") continue
            console.lies = failing("rename $rename")
            assertEquals("$there $rename", StoreFailure.ConsoleWouldNotWrite, failureOf { installFolder() })
            assertEquals("$there $rename", if (there) setOf("eboot.bin", "save.dat") else emptySet(), console.under(APP))
            assertEquals(emptySet<String>(), copies())
        }
        console.lies = failing("rename $MOVING/save.dat ")
        assertEquals(listOf("$KEPT-1/save.dat"), installFolder().left)
        assertEquals("mine", console.files["$KEPT-1/save.dat"]!!.decodeToString())

        // A copy without its number is still said by the name it has.
        clean()
        console.file("$APP/eboot.bin", "old").file("$APP/data", "mine")
        console.lies = failing("rename $MOVING $KEPT-1")
        assertEquals(StoreOutcome(R.string.hbstore_installed_app, left = listOf("$MOVING/data"), copies = listOf("PPSA99999-moving-1")), installFolder())

        console.lies = failing("rename $APP ")
        assertEquals(StoreFailure.ConsoleWouldNotWrite, failureOf { work.remove("PPSA99999") })
        assertTrue("$APP/eboot.bin" in console.files)

        for (before in listOf(null, "old")) {
            clean()
            console.folder(tools)
            before?.let { console.file("$tools/titan.elf", it) }
            console.lies = { it.startsWith("rename ") && it.endsWith(" $tools/titan.elf") && "-new " in it }
            assertEquals(StoreFailure.ConsoleWouldNotWrite, failureOf { work.putTool(tools, "titan.elf") { "new".toByteArray() } })
            assertEquals(before, console.files["$tools/titan.elf"]?.decodeToString())
        }
    }

    // The files of an update cut before are in its copy, not in the one this update was making.
    @Test
    fun anUpdateCutOverAnotherNamesTheFolderOfAllTheCopies() {
        console.file("$APP/eboot.bin", "new").file("$MOVING/eboot.bin", "old").file("$MOVING/save.dat", "mine")
        console.loses = { call -> call.startsWith("rename $APP ").also { if (it) console.gone = true } }
        val cut = assertThrows(StoreException::class.java) { installFolder() }
        assertEquals(StoreFailure.UpdateCut to StoreWork.PREVIOUS, cut.failure to cut.detail)
    }

    // Nothing was in its place, so nothing was asked, until the cut left the new folder there: it is this app's, and its files are still out of it.
    @Test
    fun anAppThatSharesItsIdEndsAnUpdateThatWasCutWithoutBeingAskedAbout() {
        console.file("$MOVING/eboot.bin", "old").file("$MOVING/save.dat", "mine")
        console.mutes = { call -> call.startsWith("rename $STAGING_DIR").also { if (it) console.gone = true } }
        val shared = folderApp.copy(sharesId = true)
        assertEquals(StoreFailure.UpdateCut, failureOf { installFolder(app = shared) })
        console.gone = false
        console.mutes = { false }
        assertTrue(APP in console.folders)
        assertEquals(R.string.hbstore_installed_app, installFolder(app = shared).message)
        assertEquals("mine", saves())
        assertEquals(StoreFailure.AlreadyInstalled, failureOf { installFolder(app = shared) }) // ended: from here on it is asked
    }

    @Test
    fun theInstalledAppGoesBackWhenTheNewOneCannotTakeItsPlace() {
        console.file("$APP/eboot.bin", "old").file(SAVE, "mine")
        console.refuses = failing("rename $STAGING_DIR")
        assertEquals(StoreFailure.ConsoleWouldNotWrite, failureOf { installFolder() })
        assertEquals(setOf("eboot.bin", "save.dat"), console.under(APP))
        assertEquals("old", console.files["$APP/eboot.bin"]!!.decodeToString())
    }

    // The user's file where the new version has a folder, a folder where it has a file, links where it has either.
    @Test
    fun aNameThatChangedItsKindStaysInTheCopyAndIsSaid() {
        val zip = zip("eboot.bin" to eboot, "sce_sys/param.json" to param(), "data/1.dat" to byteArrayOf(1), "extra" to byteArrayOf(2), "roms/readme.txt" to byteArrayOf(3), "cfg.ini" to byteArrayOf(4))
        console.file("$APP/eboot.bin", "old").file("$APP/data", "a file").file("$APP/extra/save.dat", "mine").link("$APP/roms").link("$APP/cfg.ini")
        assertEquals(setOf("$KEPT-1/data", "$KEPT-1/extra", "$KEPT-1/roms", "$KEPT-1/cfg.ini"), installFolder(zip).left.toSet())
        assertEquals(setOf("eboot.bin", "sce_sys/param.json", "data/1.dat", "extra", "roms/readme.txt", "cfg.ini"), console.under(APP))
        installFolder(zip)
        assertEquals("a file", console.files["$KEPT-1/data"]!!.decodeToString())
        assertEquals("mine", console.files["$KEPT-1/extra/save.dat"]!!.decodeToString())
        assertEquals(setOf("$KEPT-1/roms", "$KEPT-1/cfg.ini"), console.links)
    }

    @Test
    fun aFolderThatCannotBeReadIsSaidAndTheRestGoesOn() {
        console.file("$APP/eboot.bin", "old").file("$APP/data/save.dat", "mine").file("$APP/zz.dat", "mine too")
        console.refuses = failing("list $MOVING/data")
        assertEquals(listOf("$KEPT-1/data"), installFolder().left)
        assertTrue("$APP/zz.dat" in console.files)
        console.refuses = { false }
        installFolder()
        assertEquals("mine", console.files["$KEPT-1/data/save.dat"]!!.decodeToString())
    }

    @Test
    fun aConsoleGoneWhileFilesGoOnIsSaidAtOnce() {
        console.file("$APP/eboot.bin", "old")
        repeat(50) { console.file("$APP/save$it.dat", "mine") }
        var asked = 0
        console.loses = { call -> if (call.startsWith("rename $MOVING/")) console.gone = true; (console.gone).also { if (it) asked++ } }
        assertEquals(listOf(MOVING), installFolder().left) // and all that is in it
        assertTrue("$asked", asked < 5) // each one is a wait of many seconds
        console.gone = false
        console.loses = { false }
        installFolder()
        assertEquals(50, console.under(APP).count { it.startsWith("save") })
    }

    /** Each file that waits for an answer is up to 4 s: the first one that gets none ends the carrying over. */
    @Test
    fun aConsoleSilentWhileFilesGoOnIsNotAskedForEach() {
        console.file("$APP/eboot.bin", "old")
        repeat(20) { console.file("$APP/save$it.dat", "mine") }
        var asked = 0
        control.still = { sure -> val goesOn = sure && MOVING in console.folders && console.files.keys.any { it.startsWith("$APP/save") }; if (goesOn) asked++; !goesOn }
        assertEquals(listOf(MOVING), installFolder().left)
        assertTrue("$asked", asked in 1..4)
    }

    // Regression: names with ".." inside and links were not seen. They stayed behind, and then no update went through.
    @Test
    fun dottedNamesAndLinksGoOnUpdateAfterUpdate() {
        console.file("$APP/eboot.bin", "old").file("$APP/Jogo...rom", "mine").file("$APP/a..b/x", "mine").link("$APP/data/roms")
        repeat(4) {
            assertEquals(emptyList<String>(), installFolder().left)
            assertEquals("mine", console.files["$APP/Jogo...rom"]!!.decodeToString())
            assertEquals("mine", console.files["$APP/a..b/x"]!!.decodeToString())
            assertTrue("$APP/data/roms" in console.links)
        }
    }

    // The app's folder itself may be a link (its files on a USB disk): it moves as a link and nobody goes through it.
    @Test
    fun anAppFolderThatIsALinkIsNotGoneThrough() {
        console.link(APP).link(KEPT).link(CUT).link(OLD)
        unfinished += CUT
        val asked = mutableListOf<String>()
        console.loses = { asked += it; false }
        assertEquals(listOf("$KEPT-1", "$KEPT-2"), installFolder().left)
        assertEquals(setOf("$KEPT-1", "$KEPT-2", OLD), console.links)
        assertTrue(listOf(APP, KEPT, MOVING, OLD).none { "list $it" in asked.takeWhile { call -> !call.startsWith("rename $STAGING_DIR") } } && "list $MOVING" !in asked)
        installFolder()
        assertTrue(OLD in console.links && "list $OLD" !in asked)
    }

    // Regression: on a server that lists a link as what it leads to, the next update deleted every file of the folder there.
    @Test
    fun aLinkListedAsTheFolderItLeadsToIsNotGoneThrough() {
        console.statsLinks = true
        console.file("$APP/eboot.bin", "old").file("$USB/a.rom", "mine").link("$APP/roms", to = USB)
        console.folders -= USB // unplugged: the link is not listed
        assertEquals(emptyList<String>(), installFolder().left)
        assertTrue("$KEPT-1/roms" in console.links)
        console.folder(USB)
        console.link("$APP/more", to = USB).link(CUT, to = USB)
        unfinished += CUT
        assertEquals(emptyList<String>(), installFolder().left)
        assertTrue("delete $CUT" in console.log)
        assertEquals(setOf("$APP/more", "$KEPT-1/roms"), console.links) // it goes on as itself
        assertEquals(setOf("a.rom"), console.under(USB))
    }

    // Asked with RMD first, such a server says "not empty" of the folder there, and its files would go.
    @Test
    fun aLinkGoesAsItselfWhereRmdFollowsLinks() {
        console.statsLinks = true
        console.rmdFollowsLinks = true
        console.file("$APP/eboot.bin", "old").file("$CUT/a/b.bin", "cut").file("$USB/a.rom", "mine").folder("$USB/empty")
            .link("$CUT/roms", to = USB).link("$CUT/a/empty", to = "$USB/empty")
        unfinished += CUT
        assertEquals(StoreOutcome(R.string.hbstore_installed_app, copies = listOf("PPSA99999-1")), installFolder())
        assertEquals(setOf("a.rom"), console.under(USB))
        assertTrue("$USB/empty" in console.folders)
        assertEquals(emptySet<String>(), console.links)
        assertEquals(setOf("eboot.bin"), console.under("$KEPT-1"))
    }

    // Such a server's RMD says yes for an empty folder: asked before DELE, the user's folder goes and the link stays.
    @Test
    fun aLinkToAnEmptyFolderGoesAndTheFolderStays() {
        val empty = "/data/usb/empty"
        console.rmdFollowsLinks = true
        for (statsLinks in listOf(true, false)) {
            console.statsLinks = statsLinks
            for (whole in listOf(true, false)) {
                clean()
                console.folder(empty).file("$APP/eboot.bin", "old")
                if (whole) console.link(CUT, to = empty) else console.file("$CUT/a/b.bin", "cut").link("$CUT/a/empty", to = empty)
                unfinished += CUT
                assertEquals(StoreOutcome(R.string.hbstore_installed_app, copies = listOf("PPSA99999-1")), installFolder())
                assertEquals(emptySet<String>(), console.links)
                assertTrue("$statsLinks $whole", empty in console.folders)
            }
            // The app's own folder: it stays in the copy, and is said when it is seen as a link.
            clean()
            console.folder(empty).link(APP, to = empty)
            assertEquals(if (statsLinks) emptyList() else listOf("$KEPT-1"), installFolder().left)
            installFolder()
            assertEquals(setOf("$KEPT-1"), console.links)
            assertTrue("$statsLinks", empty in console.folders)
        }
    }

    // RMD there deletes the empty folder a link leads to, or the user's own: as on the PC it is only asked about one with something in it.
    @Test
    fun anEmptyFolderIsNotAskedAboutWhileFilesAreCarriedOver() {
        console.statsLinks = true
        console.rmdFollowsLinks = true
        console.file("$APP/eboot.bin", "old").folder("$USB/empty").link("$APP/data", to = "$USB/empty")
        assertEquals(StoreOutcome(R.string.hbstore_installed_app, copies = listOf("PPSA99999-1")), installFolder())
        assertTrue("$USB/empty" in console.folders)
        assertEquals(setOf("$KEPT-1/data"), console.links)

        // One listed with something in it that RMD takes all the same: what was in it is not known, and it is said.
        clean()
        console.file("$APP/eboot.bin", "old").file("$APP/data/save.dat", "mine")
        console.loses = { if (it == "rmdir $MOVING/data") console.files -= "$MOVING/data/save.dat"; false }
        assertEquals(listOf("$KEPT-1/data"), installFolder().left)
    }

    @Test
    fun aNameWithSpacesAroundItIsNotTheOneWithoutThem() {
        val zip = zip("eboot.bin" to eboot, "sce_sys/param.json" to param(), "roms/1.rom" to byteArrayOf(1))
        console.file("$APP/eboot.bin", "old").file("$APP/save.dat ", "after").file("$APP/ save.dat", "before").file("$APP/roms /a.rom", "mine")
            .file("$CUT/roms /b.rom", "cut").file("$CUT/ x", "cut").file("$CUT /keep", "not this job's")
        unfinished += CUT
        assertEquals(StoreOutcome(R.string.hbstore_installed_app, copies = listOf("PPSA99999-1")), installFolder(zip))
        assertEquals(setOf("eboot.bin", "sce_sys/param.json", "roms/1.rom", "save.dat ", " save.dat", "roms /a.rom"), console.under(APP))
        assertEquals(setOf("eboot.bin"), console.under("$KEPT-1"))
        assertEquals(setOf("cut /keep"), console.under(OWN))
    }

    /** What the user reads of [error] about Jogo de Exemplo, in each language. */
    private fun words(text: (Context) -> String) = listOf("en", "pt-rPT").map { language ->
        RuntimeEnvironment.setQualifiers(language)
        text(RuntimeEnvironment.getApplication())
    }

    /** What stops the deletion of what a job of this TV's left in [CUT]. */
    private fun stopped(): StoreException {
        val one = work.leftovers().items.single { it.path == CUT }
        return assertThrows(StoreException::class.java) { work.removeLeftover(one) }
    }

    @Test
    fun aDeletionThatStopsSaysItIsForSafetyAndWhetherAnythingWent() {
        val staging = CUT
        fun stop(folder: String, deleted: Boolean?, vararg words: String) {
            console.file("$staging/a/1.bin", "1").file("$staging/b/2.bin", "2")
            console.refuses = { it == "rmdir $folder" }
            val stop = stopped()
            assertEquals(StoreFailure.DeleteUnsure, stop.failure)
            assertEquals(folder, stop.detail)
            assertEquals(deleted, stop.deleted)
            assertEquals(words.toList(), words { stop.text(it, "Jogo de Exemplo") })
            assertEquals(deleted != true, "$staging/a/1.bin" in console.files)
            assertTrue("$staging/b/2.bin" in console.files)
        }
        fun english(folder: String) = "Stopped for safety: the console did not say for sure whether ${folder.removePrefix("/data/orbislink/")} is a folder or a link. Nothing in it was touched."
        fun portuguese(folder: String) = "Parou por segurança: a consola não disse com certeza se ${folder.removePrefix("/data/orbislink/")} é uma pasta ou um atalho. Não se tocou em nada do que lá está."
        stop(staging, null, english(staging), portuguese(staging))
        stop("$staging/a", false, "Nothing in Jogo de Exemplo was deleted. " + english("$staging/a"), "Não se apagou nada de Jogo de Exemplo. " + portuguese("$staging/a"))
        stop("$staging/b", true, "Part of Jogo de Exemplo was already deleted from what OrbisLink left on the console. " + english("$staging/b"), "Uma parte de Jogo de Exemplo já tinha sido apagada do que o OrbisLink deixou na consola. " + portuguese("$staging/b"))
        // The next install goes on all the same, and takes it.
        console.refuses = { false }
        unfinished += CUT
        installFolder()
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
    }

    @Test
    fun aDeletionThatIsRefusedOrLosesTheConsoleIsNotSaidToBeForSafety() {
        val staging = CUT
        console.file("$staging/a/1.bin", "1")
        console.refuses = { it == "delete $staging/a/1.bin" }
        stopped().let { assertEquals(listOf(StoreFailure.DeleteRefused, "$staging/a/1.bin", false), listOf(it.failure, it.detail, it.deleted)) }
        // Emptied, and then refused itself: something no listing shows may be in it.
        console.refuses = { it == "rmdir $staging/a" && "$staging/a/1.bin" !in console.files }
        val emptied = stopped()
        assertEquals(listOf(StoreFailure.DeleteRefused, "$staging/a", true), listOf(emptied.failure, emptied.detail, emptied.deleted))
        assertEquals(listOf("Part of X was already deleted from what OrbisLink left on the console. The console did not delete staging/0a1b2c3d/cut/a.", "Uma parte de X já tinha sido apagada do que o OrbisLink deixou na consola. A consola não apagou staging/0a1b2c3d/cut/a."), words { emptied.text(it, "X") })
        console.refuses = { false }
        // Its yes may be what got lost: nothing is said of what went.
        console.file("$staging/a/1.bin", "1")
        console.mutes = { it == "delete $staging/a/1.bin" }
        stopped().let { assertEquals(listOf(StoreFailure.ConsoleLost, null), listOf(it.failure, it.deleted)) }
    }

    // Regression: the first update emptied the folder the link leads to into the app, the second deleted what came there since.
    @Test
    fun aLinkListedAsAFolderStaysWhereTheNewVersionHasOne() {
        console.statsLinks = true
        console.file("$APP/eboot.bin", "old").file("$USB/a.rom", "mine").link("$APP/data", to = USB)
        assertEquals(listOf("$KEPT-1/data"), installFolder().left)
        console.file("$USB/new.rom", "mine too")
        repeat(2) { assertEquals(emptyList<String>(), installFolder().left) }
        assertEquals(setOf("a.rom", "new.rom"), console.under(USB))
        assertEquals(setOf("$KEPT-1/data"), console.links)

        // The app's whole folder, the same.
        clean()
        console.file("$USB/eboot.bin", "old").file("$USB/save.dat", "mine").link(APP, to = USB)
        assertEquals(listOf("$KEPT-1"), installFolder().left)
        installFolder()
        assertEquals(setOf("eboot.bin", "save.dat"), console.under(USB).filterTo(HashSet()) { !it.endsWith(".rom") })
        assertEquals(setOf("$KEPT-1"), console.links)
    }

    @Test
    fun stagingIsClearedOfDottedNamesAndLinks() {
        val zip = zip("eboot.bin" to eboot, "sce_sys/param.json" to param(), "a..b/c...d" to byteArrayOf(1))
        assertEquals(StoreFailure.ArchiveHash, failureOf { installFolder(zip, sha256 = "0".repeat(64)) })
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
        console.file("$CUT/x...y", "cut").link("$CUT/l").link("$STAGING_DIR/l").file("$OWN/a..b/c.pkg", "left over")
        unfinished += CUT
        unfinished += "$OWN/a..b"
        installFolder(zip)
        assertEquals(setOf("l"), console.under(STAGING_DIR)) // not this TV's
        assertTrue("$APP/a..b/c...d" in console.files)
    }

    @Test
    fun aServerWithoutPermissionChangesIsSaidNotFatal() {
        console.chmod = false
        assertEquals(R.string.hbstore_installed_app_closed, installFolder().message)
        assertTrue("/data/homebrew/PPSA99999" in console.folders)
    }

    @Test
    fun aLostConsoleOrACancelLeavesTheInstalledAppAlone() {
        console.file("/data/homebrew/PPSA99999/eboot.bin", "the installed one")
        control.cancelAt = { stage, done -> stage == Stage.Sending && done > 60_000 }
        assertThrows(StoreCancelled::class.java) { installFolder() }
        assertFalse(OWN in console.folders)

        val lost = StoreWork(console.apply { diesAfter = 100_000 }, FakeControl(), unfinished, "0a1b2c3d")
        web.body(zipUrl, good)
        assertEquals(StoreFailure.ConsoleLost, failureOf { lost.installFolder(folderApp, CatalogueDetail("", "", "", zipUrl, hexOf("SHA-256", good), ""), web.downloader, false) })
        console.gone = false
        assertEquals("the installed one", console.files["/data/homebrew/PPSA99999/eboot.bin"]!!.decodeToString())
    }

    @Test
    fun theAppFolderIsFoundAsOnThePc() {
        val app = param()
        assertEquals(StoreFailure.ArchiveNoApp, failureOf { installFolder(zip("eboot.bin" to eboot, "a/sce_sys/param.json" to app)) })
        assertEquals(StoreFailure.ArchiveNoApp, failureOf { installFolder(zip("a/b/c/d/eboot.bin" to eboot, "a/b/c/d/sce_sys/param.json" to app)) })
        assertEquals(StoreFailure.ArchiveSeveralApps, failureOf { installFolder(zip("a/eboot.bin" to eboot, "a/sce_sys/param.json" to app, "b/eboot.bin" to eboot, "b/sce_sys/param.json" to app)) })
        // Two at the same depth: the one named after the title.
        installFolder(zip("a/eboot.bin" to byteArrayOf(9), "a/sce_sys/param.json" to app, "PPSA99999/eboot.bin" to eboot, "PPSA99999/sce_sys/param.json" to app))
        assertTrue(console.files["/data/homebrew/PPSA99999/eboot.bin"]!!.contentEquals(eboot))
    }

    @Test
    fun anArchiveThatLeadsElsewhereOrIsDamagedIsRefused() {
        fun refused(zip: ByteArray) = assertEquals(StoreFailure.ArchiveDamaged, failureOf { installFolder(zip) })
        for (name in listOf("../evil.txt", "/etc/x", "a/../../x", "C:/x", "a//b", "a\r\nDELE x")) refused(zip("eboot.bin" to eboot, "sce_sys/param.json" to param(), name to byteArrayOf(1)))
        refused("not a zip at all, but long enough".toByteArray())
        // A byte of a stored file changed, with the hash of the changed archive: its own checksum tells.
        val at = String(good, Charsets.ISO_8859_1).indexOf("rel/PPSA99999/eboot.bin") + 50_000
        refused(good.copyOf().also { it[at] = (it[at] + 1).toByte() })
        assertEquals(emptySet<String>(), console.under("/data/homebrew"))
        assertNull(console.files["/data/evil.txt"])
    }

    // ── removal ─────────────────────────────────────────────────────────────────

    @Test
    fun aRemovedAppIsMovedAsideNeverOverAnEarlierOne() {
        console.file("/data/homebrew/PPSA99999/eboot.bin", "one")
        assertEquals(StoreOutcome(R.string.hbstore_removed_app, "/data/orbislink/removed/PPSA99999"), work.remove("PPSA99999"))
        assertFalse("/data/homebrew/PPSA99999" in console.folders)
        console.file("/data/homebrew/PPSA99999/eboot.bin", "two")
        assertEquals("/data/orbislink/removed/PPSA99999-2", work.remove("PPSA99999").detail)
        assertEquals("one", console.files["/data/orbislink/removed/PPSA99999/eboot.bin"]!!.decodeToString())
        assertEquals("two", console.files["/data/orbislink/removed/PPSA99999-2/eboot.bin"]!!.decodeToString())

        console.file("/data/homebrew/PPSA99999/eboot.bin", "three").renames = false
        assertEquals(StoreFailure.ConsoleWouldNotWrite, failureOf { work.remove("PPSA99999") })
        assertEquals("three", console.files["/data/homebrew/PPSA99999/eboot.bin"]!!.decodeToString())
    }

    // Regression: the console lost, or the check refused, after the move: the next try only said "not installed".
    @Test
    fun aRemovalWhoseAnswerIsLostSaysWhereTheFilesAre() {
        for (lost in listOf(true, false)) {
            clean()
            console.file(SAVE, "mine")
            var moved = false
            console.mutes = { call -> call.startsWith("rename $APP ").also { if (it) moved = true } }
            console.loses = { moved && lost }
            console.refuses = { moved }
            val cut = assertThrows(StoreException::class.java) { work.remove("PPSA99999") }
            assertEquals(StoreFailure.RemovalCut, cut.failure)
            assertEquals("mine", console.files["${cut.detail}/save.dat"]!!.decodeToString())
            for (language in listOf("en", "pt-rPT")) {
                RuntimeEnvironment.setQualifiers(language)
                val said = cut.text(RuntimeEnvironment.getApplication(), "Jogo de Exemplo")
                assertTrue(said, "/data/orbislink/removed/PPSA99999" in said && "Jogo de Exemplo" in said)
            }
            console.mutes = { false }
            console.loses = { false }
            console.refuses = { false }
        }
    }

    // ── what stayed ─────────────────────────────────────────────────────────────

    @Test
    fun whatWasLeftSaysWhoseItIsAndGoesOneAtATime() {
        web.body(url, pkg)
        install(installer = TestInstaller(stops = false, steps = ArrayDeque(listOf(null)))) // nobody knows whether it ended
        console.file("$CUT/PPSA99999/eboot.bin", "12345").file("$CUT/PPSA99999/data/1.dat", "678")
            .file("$STAGING_DIR/ffffffff/7/Jogo de Exemplo.exfat.orbislink-part", "1234")
            .file("$STAGING_DIR/0123456789abcdef/Outro Jogo.pkg.orbislink-part", "12").file("$STAGING_DIR/LAPY00001.pkg", "123").file("$STAGING_DIR/PPSA00001/eboot.bin", "1")
            .file("$KEPT-1/eboot.bin", "old").file("/data/orbislink/removed/PPSA00005-2/eboot.bin", "gone")
            .file("/mnt/usb1/orbislink/staging/ffffffff/8/PPSA00002/eboot.bin", "12").link("$STAGING_DIR/link")
        unfinished += CUT
        console.file("$APP/eboot.bin", "new")
        fun rows() = work.leftovers().items.associate { it.path to Triple(it.kind, it.name, it.size) }
        val expected = mapOf(
            "$OWN/1" to Triple(Leftover.Kind.Handed, "LAPY00000.pkg", pkg.size.toLong()),
            CUT to Triple(Leftover.Kind.Mine, "PPSA99999", 8L),
            "$STAGING_DIR/ffffffff/7" to Triple(Leftover.Kind.Other, "Jogo de Exemplo.exfat", 4L),
            "$STAGING_DIR/0123456789abcdef" to Triple(Leftover.Kind.OldNames, "Outro Jogo.pkg", 2L),
            "$STAGING_DIR/LAPY00001.pkg" to Triple(Leftover.Kind.OldNames, "LAPY00001.pkg", 3L),
            "$STAGING_DIR/PPSA00001" to Triple(Leftover.Kind.OldNames, "PPSA00001", 1L),
            "$KEPT-1" to Triple(Leftover.Kind.Previous, "PPSA99999", 3L),
            "/data/orbislink/removed/PPSA00005-2" to Triple(Leftover.Kind.Removed, "PPSA00005", 4L),
            "/mnt/usb1/orbislink/staging/ffffffff/8" to Triple(Leftover.Kind.Other, "PPSA00002", 2L),
        )
        assertEquals(expected, rows())
        assertTrue(work.leftovers().whole)

        // Still being written to: it is not what was listed.
        val listed = work.leftovers().items.associateBy { it.path }
        console.file("$STAGING_DIR/ffffffff/7/Jogo de Exemplo.exfat.orbislink-part", "12345678")
        assertEquals(StoreFailure.LeftoverChanged, failureOf { work.removeLeftover(listed.getValue("$STAGING_DIR/ffffffff/7")) })
        assertEquals(expected.keys, rows().keys)

        // One at a time, and only that one.
        var left = expected.keys
        for (path in listOf("$KEPT-1", CUT, "$STAGING_DIR/LAPY00001.pkg", "$OWN/1")) {
            assertEquals(R.string.storage_deleted, work.removeLeftover(listed.getValue(path)).message)
            left = left - path
            assertEquals(left, rows().keys)
        }
        assertFalse(OWN in console.folders)
        assertEquals(emptySet<String>(), unfinished.all())

        // A folder that could not be read is said: there may be more in it.
        console.refuses = { it == "list $STAGING_DIR/ffffffff" }
        assertEquals(left - "$STAGING_DIR/ffffffff/7", work.leftovers().let { assertFalse(it.whole); it.items.map { one -> one.path }.toSet() })
        clean()
        console.files.keys.removeAll { it.startsWith("/mnt/") }
        console.folders.removeAll { it.startsWith("/mnt/") }
        assertEquals(Leftovers(emptyList(), whole = true), work.leftovers())
    }

    @Test
    fun theOnlyCopyOfAnAppIsNotCalledItsEarlierVersion() {
        console.file("$APP/eboot.bin", "old").file(SAVE, "mine")
        console.loses = { call -> call.startsWith("rename $STAGING_DIR").also { if (it) console.gone = true } }
        assertEquals(StoreFailure.UpdateCut, failureOf { installFolder() })
        console.gone = false
        console.loses = { false }
        assertEquals(emptySet<String>(), console.under(APP))
        assertEquals(Leftover.Kind.Only, work.leftovers().items.single { it.path == MOVING }.kind)
        // Nor when the console does not say whether it is in its place.
        console.file("$APP/eboot.bin", "new")
        assertEquals(Leftover.Kind.Previous, work.leftovers().items.single { it.path == MOVING }.kind)
        console.refuses = { it == "list /data/homebrew" }
        assertEquals(Leftover.Kind.Only, work.leftovers().items.single { it.path == MOVING }.kind)
    }

    @Test
    fun oneDriveThatRefusesDoesNotHideTheOthers() {
        console.file("$KEPT-1/eboot.bin", "old")
        console.refuses = { it == "list /mnt/usb3/orbislink" }
        val got = work.leftovers()
        assertFalse(got.whole)
        assertEquals(1, got.items.size)
    }

    // Unplugged halfway or with a bad disk: its listing does not finish, or its folder is there and cannot be gone into.
    @Test
    fun aDriveWithAFaultHidesOnlyItselfAndIsSaid() {
        val usb = "/mnt/usb3/orbislink"
        fun set() { clean(); console.file("$KEPT-1/eboot.bin", "old").file("$usb/staging/ffffffff/7/a/b.pkg", "12").file("/mnt/usb5/orbislink/staging/ffffffff/8/c.pkg", "123") }
        for (at in listOf(usb, "$usb/staging", "$usb/staging/ffffffff", "$usb/staging/ffffffff/7", "$usb/staging/ffffffff/7/a")) {
            set()
            console.loses = { it == "list $at" }
            val got = work.leftovers()
            assertEquals(at, setOf("$KEPT-1", "/mnt/usb5/orbislink/staging/ffffffff/8"), got.items.map { it.path }.toSet())
            assertFalse(at, got.whole)
        }
        // The servers say the same 550 of a folder they could not open as of one that is not there.
        console.loses = { if (it == "list $usb") throw FtpException("no such folder", final = true, missing = true) else false }
        work.leftovers().let { assertEquals(2 to false, it.items.size to it.whole) }
        console.loses = { false }
        console.folder("/mnt/usb4") // plugged in, with nothing of ours
        work.leftovers().let { assertEquals(3 to true, it.items.size to it.whole) }
        // Gone for good, it is the console and not one folder.
        console.loses = { call -> (call == "list $usb/staging").also { if (it) console.gone = true } }
        assertEquals(StoreFailure.ConsoleLost, failureOf { work.leftovers() })
        console.gone = false
    }

    // Its question said that the app is there: a copy that is the only one by now has another.
    @Test
    fun aCopyThatBecameTheOnlyOneIsNotDeletedWithTheOldQuestion() {
        val goes = { console.files -= "$APP/eboot.bin"; console.folders -= APP; false }
        for (meanwhile in listOf(false, true)) {
            clean()
            console.file("$APP/eboot.bin", "new").file("$KEPT-1/save.dat", "mine")
            val one = work.leftovers().items.single()
            assertEquals(Leftover.Kind.Previous, one.kind)
            if (meanwhile) console.refuses = { if (it == "rmdir ${StoreWork.PREVIOUS}") goes() else false } else goes()
            assertEquals("$meanwhile", StoreFailure.LeftoverChanged, failureOf { work.removeLeftover(one) })
            console.refuses = { it == "list /data/homebrew" } // nor when it is not known
            assertEquals(StoreFailure.LeftoverChanged, failureOf { work.removeLeftover(one) })
            console.refuses = { false }
            assertEquals("mine", console.files["$KEPT-1/save.dat"]!!.decodeToString())
            assertEquals(R.string.storage_deleted, work.removeLeftover(work.leftovers().items.single()).message) // asked about as what it is
        }
    }

    // Nothing was being written: gone it is no longer what was listed, and unread it is not a disk that is full.
    @Test
    fun aLeftoverThatIsGoneOrCannotBeReadIsSaidAsThat() {
        val folder = "$STAGING_DIR/ffffffff/7"
        fun listed(): Leftover { clean(); console.file("$folder/a/Jogo.pkg", "1234"); return work.leftovers().items.single() }
        for (gone in listOf(folder, "$STAGING_DIR/ffffffff", STAGING_DIR)) {
            val one = listed()
            console.files.clear()
            console.folders.removeAll { it == gone || it.startsWith("$gone/") }
            assertEquals(gone, StoreFailure.LeftoverChanged, failureOf { work.removeLeftover(one) })
        }
        val one = listed()
        for (at in listOf("$STAGING_DIR/ffffffff", folder, "$folder/a")) {
            console.loses = { if (it == "list $at") throw FtpException("no such folder", final = true, missing = true) else false }
            assertEquals(at, StoreFailure.LeftoverChanged, failureOf { work.removeLeftover(one) })
            console.loses = { it == "list $at" }
            assertEquals(at, StoreFailure.ConsoleLost, failureOf { work.removeLeftover(one) })
            console.loses = { false }
            console.refuses = { it == "list $at" }
            assertEquals(at, StoreFailure.ConsoleWouldNotRead, failureOf { work.removeLeftover(one) })
            console.refuses = { false }
        }
        assertEquals(setOf("a/Jogo.pkg"), console.under(folder))
    }

    @Test
    fun aNameThatLeadsElsewhereIsNotListedAndALostAnswerIsNotTakenForALink() {
        console.folder("$STAGING_DIR/..")
        assertEquals(emptyList<Leftover>(), work.leftovers().items)
        console.file("$STAGING_DIR/LAPY00001.pkg", "123")
        val one = work.leftovers().items.single()
        console.loses = { it == "rmdir $STAGING_DIR" }
        assertEquals(StoreFailure.ConsoleLost, failureOf { work.removeLeftover(one) })
    }

    @Test
    fun aListThatCannotBeWrittenNamesNothingToDelete() {
        val file = File.createTempFile("staged", null).apply { deleteOnExit() }
        val list = Unfinished(file)
        list += CUT
        assertEquals(setOf(CUT), list.all())
        val inTheWay = File(file.path + ".part").apply { mkdir(); deleteOnExit() }
        list -= CUT
        assertEquals(emptySet<String>(), list.all())
        inTheWay.delete()
    }

    @Test
    fun aCutTransferIsNotSaidToBeGivenToTheConsoleWhenTheTvCouldNotNoteIt() {
        val file = File.createTempFile("staged", null).apply { deleteOnExit() }
        val inTheWay = File(file.path + ".part").apply { mkdir(); deleteOnExit() }
        val work = StoreWork(console, control, Unfinished(file), "0a1b2c3d", newJob = { "1" }, sleep = {})
        web.body(url, pkg)
        console.diesAfter = 90_000
        assertEquals(StoreFailure.ConsoleLost, failureOf { work.installPackage(app, web.downloader, TestInstaller(), loopback, false) })
        console.gone = false
        assertEquals(Leftover.Kind.Mine, work.leftovers().items.single().kind)
        inTheWay.delete()
    }

    @Test
    fun anotherFileOfTheSameSizeIsNotTheOneThatWasListed() {
        val path = "$STAGING_DIR/LAPY00001.pkg"
        console.file(path, "123")
        console.dates[path] = "20261224180000"
        val one = work.leftovers().items.single()
        console.file(path, "456")
        console.dates[path] = "20261225180000"
        assertEquals(StoreFailure.LeftoverChanged, failureOf { work.removeLeftover(one) })
        assertEquals("456", console.files[path]!!.decodeToString())
    }

    @Test
    fun aToolThatIsInPlaceIsNotSaidToHaveFailed() {
        val folder = "/data/etaHEN/payloads"
        for (before in listOf(null, "old")) {
            console.folder(folder)
            if (before != null) console.file("$folder/titan.elf", before)
            console.mutes = { it.startsWith("rename ") }
            assertEquals(R.string.hbstore_tool_put, work.putTool(folder, "titan.elf") { byteArrayOf(1) }.message)
            assertEquals(setOf("titan.elf"), console.under(folder))
            assertEquals(1, console.files["$folder/titan.elf"]!!.size)
        }
    }

    // The old one set aside, and the console gone: nothing else would say that the tool is not there.
    @Test
    fun aToolThatCouldNotGoBackIsSaidAndTheNextTryRepairsIt() {
        val folder = "/data/etaHEN/payloads"
        console.file("$folder/titan.elf", "old")
        console.loses = { call -> ("-new " in call).also { if (it) console.gone = true } }
        val cut = assertThrows(StoreException::class.java) { work.putTool(folder, "titan.elf") { "new".toByteArray() } }
        assertEquals(StoreFailure.ToolCut, cut.failure)
        for (said in words { cut.text(it, "Titan") }) assertTrue(said, "Titan" in said && '%' !in said)
        assertFalse("$folder/titan.elf" in console.files)
        console.gone = false
        console.loses = { false }
        work.putTool(folder, "titan.elf") { "new".toByteArray() }
        assertEquals(setOf("titan.elf"), console.under(folder))
        assertEquals("new", console.files["$folder/titan.elf"]!!.decodeToString())
    }

    // Between this one's two renames another device put its own there, and said so: the old one does not go over it.
    @Test
    fun anOlderToolDoesNotGoBackOverOneAnotherDevicePut() {
        val folder = "/data/etaHEN/payloads"
        console.file("$folder/titan.elf", "old")
        console.refuses = { call -> ("-new " in call).also { if (it) console.file("$folder/titan.elf", "another's") } }
        assertEquals(StoreFailure.ConsoleWouldNotWrite, failureOf { work.putTool(folder, "titan.elf") { "new".toByteArray() } })
        assertEquals("another's", console.files["$folder/titan.elf"]!!.decodeToString())
    }

    @Test
    fun aFolderWithTheToolsNameIsLeftAsItIs() {
        val folder = "/data/etaHEN/payloads"
        console.file("$folder/titan.elf/notes.txt", "mine")
        val e = assertThrows(StoreException::class.java) { work.putTool(folder, "titan.elf") { byteArrayOf(1) } }
        assertEquals(StoreFailure.ToolIsFolder to "$folder/titan.elf", e.failure to e.detail)
        assertEquals(setOf("titan.elf/notes.txt"), console.under(folder))
        assertEquals(emptyList<String>(), console.log)
    }

    // Whatever fails, on a server that renames over a file: an earlier run's "-old" neither takes the place of the tool in use nor brings back one the user deleted.
    @Test
    fun anOlderToolThatStayedAsideNeverComesBack() {
        val folder = "/data/etaHEN/payloads"
        val bad = ArrayList<String>()
        for (before in listOf(null, "now")) for (aside in listOf(null, "older")) for (how in listOf("lost", "refused", "done without an answer")) for (at in 0..9) {
            console.files.clear()
            console.folder(folder)
            before?.let { console.file("$folder/titan.elf", it) }
            aside?.let { console.file("$folder/titan.elf.orbislink-0a1b2c3d-old", it) }
            var calls = 0
            val fault = { call: String -> call.isNotEmpty() && calls++ == at }
            console.loses = if (how == "lost") fault else { _ -> false }
            console.refuses = if (how == "refused") fault else { _ -> false }
            console.mutes = if (how == "done without an answer") fault else { _ -> false }
            val done = runCatching { work.putTool(folder, "titan.elf") { "new".toByteArray() } }.isSuccess
            val now = console.files["$folder/titan.elf"]?.decodeToString()
            if (now != "new" && (done || now != before)) bad += "$before in place, $aside aside, $how at $at: $now"
        }
        assertEquals(emptyList<String>(), bad)
        // Nor does it stay, to come back after a later run that is cut.
        console.files.clear()
        console.refuses = { false }
        console.loses = { false }
        console.mutes = { false }
        console.file("$folder/titan.elf.orbislink-0a1b2c3d-old", "older")
        work.putTool(folder, "titan.elf") { "new".toByteArray() }
        assertEquals(setOf("titan.elf"), console.under(folder))
    }

    /** The PS5's servers list a link as the folder it leads to. */
    @Test
    fun aGameSeenThroughALinkInTheStagingIsNotDeleted() {
        console.statsLinks = true
        for (link in listOf("$STAGING_DIR/ffffffff", STAGING_DIR)) {
            clean()
            console.file("$APP/eboot.bin", "game").link(link, "/data/homebrew")
            val listed = work.leftovers().items.single()
            assertEquals("$link/PPSA99999", listed.path)
            assertEquals(StoreFailure.DeleteUnsure, failureOf { work.removeLeftover(listed) })
            assertEquals("game", console.files["$APP/eboot.bin"]!!.decodeToString())
        }
    }

    private companion object {
        const val STAGING_DIR = "/data/orbislink/staging"
        const val APP = "/data/homebrew/PPSA99999"
        const val KEPT = "/data/orbislink/previous/PPSA99999"
        const val MOVING = "$KEPT-moving-1"
        const val OLD = "$KEPT-replaced"
        const val SERIES = 2_000

        /** A folder of the user's outside the app's. */
        const val USB = "/data/usb/roms"
        const val SAVE = "$APP/save.dat"
        val FAULTS = listOf("refused", "refused from there on", "lost", "lost from there on", "done without an answer", "done and lost", "killed")
        const val OWN = "$STAGING_DIR/0a1b2c3d"
        const val CUT = "$OWN/cut"
        const val NEWER_URL = "https://files.example.com/newer.zip"
    }
}

/** Says yes to everything, until [cancelAt] says the user cancelled. */
class FakeControl(var cancelAt: (Stage, Long) -> Boolean = { _, _ -> false }) : JobControl {
    val stages = CopyOnWriteArrayList<Stage>()
    var stoppable = true
    var still: (sure: Boolean) -> Boolean = { true }
    private var cancelled = false
    fun reset() { cancelled = false }
    fun cancel() { cancelled = true }
    override fun check() { if (cancelled) throw StoreCancelled() }
    override fun isStill(sure: Boolean) = still(sure)
    override fun at(stage: Stage, done: Long, total: Long, stoppable: Boolean) {
        if (stages.lastOrNull() != stage) stages += stage
        this.stoppable = stoppable
        if (cancelAt(stage, done)) cancelled = true
    }
}
