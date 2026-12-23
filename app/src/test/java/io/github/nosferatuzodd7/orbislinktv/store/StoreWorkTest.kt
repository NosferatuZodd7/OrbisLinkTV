package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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
    private val reading = mutableSetOf<String>()
    private var onSleep = {}
    private val work = StoreWork(console, control, reading, sleep = { clock += it; onSleep() }, now = { clock })
    private val loopback = InetAddress.getByName("127.0.0.1")

    /** Does what a console's installer does with the target it is given, as the test says. */
    private inner class TestInstaller(
        override val takesPath: Boolean = true,
        override val uninstalls: Boolean = false,
        override val stops: Boolean = true,
        val steps: ArrayDeque<InstallStep?> = ArrayDeque(listOf(InstallStep(true))),
        val onInstall: (String) -> Unit = {},
    ) : Installer(ConsoleHttp("127.0.0.1", 1), StoreFailure.NexhenSilent) {
        val calls = mutableListOf<String>()
        var closed = false

        override fun check() { if (closed) throw StoreException(silent) }
        override fun install(target: String): String { calls += "install"; onInstall(target); return "7" }
        override fun progress(task: String): InstallStep? = if (steps.size > 1) steps.removeFirst() else steps.first()
        override fun stop(task: String): Boolean { calls += "stop"; return stops }
        override fun uninstall(titleId: String) {
            calls += "uninstall $titleId, staged ${console.files[STAGED]?.size}"
            console.folders -= "/user/app/$titleId"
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
        console.file("$STAGING_DIR/OLD000000.pkg", "left over").folder("$STAGING_DIR/PPSA99998") // the folder is another app's
        var handed: ByteArray? = null
        val installer = TestInstaller(onInstall = { handed = console.files[it] })
        assertEquals(R.string.hbstore_installed, install(installer = installer).message)
        assertTrue(handed!!.contentEquals(pkg))
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
        assertTrue("$STAGING_DIR/PPSA99998" in console.folders)
        assertEquals("delete $STAGING_DIR/OLD000000.pkg", console.log.first())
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
        assertEquals(setOf("LAPY00000.pkg"), console.under(STAGING_DIR))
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

    @Test
    fun aStalledDownloadIsCancelledBetweenItsTries() {
        web.cuts += List(8) { 0 }
        onSleep = { control.cancel() }
        web.body(url, pkg)
        assertThrows(StoreCancelled::class.java) { install() }
        assertEquals(1_000, clock)
        control.reset()
        web.cuts.clear()
        console.loses = { if (it == "list $STAGING_DIR") web.cuts += List(8) { 0 }; false } // the archive itself, not its list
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
    private class Nexhen(val cancels: Boolean = true, val answers: (Int, String) -> Boolean = { _, _ -> true }) : AutoCloseable {
        private var listed = false
        private val port = FakeInstallerPort { call, _ -> reply(call) }
        val asked get() = port.asked.map { it.first }
        val installer = NexhenInstaller(ConsoleHttp("127.0.0.1", port.port))

        private fun reply(call: String): Pair<Int, String> {
            if (!answers(asked.size, call)) return 500 to "busy"
            if (call == "POST /api/install") return (200 to """{"status":"success","message":"Queued","already_queued":false}""").also { listed = true }
            if (call == "POST /remove?id=7" && cancels) listed = false
            val item = if (listed) """,{"id":7,"target":"$STAGED","state":"installing","pct":1.0}""" else ""
            return 200 to """{"deleteAfter":false,"items":[{"id":6,"target":"$STAGED","state":"done","pct":100.0}$item]}"""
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
        assertEquals(setOf("LAPY00000.pkg"), console.under(STAGING_DIR)) // it is still reading it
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
        assertEquals(setOf("LAPY00000.pkg"), console.under(STAGING_DIR))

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

    @Test
    fun anInstallWhoseAnswerIsLostMayHaveBegun() {
        web.body(url, pkg)
        val lost: (String) -> Unit = { throw StoreException(StoreFailure.NexhenSilent) }
        val nexhen = TestInstaller(onInstall = lost)
        assertEquals(StoreFailure.NexhenSilent, failureOf { install(installer = nexhen) })
        assertEquals(listOf("install", "stop"), nexhen.calls)
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
        assertEquals(StoreFailure.NexhenSilent, failureOf { install(installer = TestInstaller(stops = false, onInstall = lost)) })
        assertEquals(setOf("LAPY00000.pkg"), console.under(STAGING_DIR))
        // Refused: it has not begun.
        reading.clear()
        assertEquals(StoreFailure.NoSpace, failureOf { install(installer = TestInstaller(stops = false, onInstall = { throw StoreException(StoreFailure.NoSpace) })) })
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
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
            assertEquals(setOf("LAPY00000.pkg"), console.under(STAGING_DIR))
            reading.clear()
        }
    }

    @Test
    fun aPackageAnInstallerMayBeReadingStaysThroughTheNextInstallsOfThisRun() {
        web.body(url, pkg)
        fun follow(app: PackageApp) = install(app, TestInstaller(stops = false, steps = ArrayDeque(listOf(null))))
        follow(app)
        installFolder()
        // The same app again does not write over the file being read.
        console.log.clear()
        follow(app)
        assertEquals(setOf("LAPY00000.pkg", "LAPY00000-2.pkg"), console.under(STAGING_DIR))
        assertEquals(listOf("upload $STAGING_DIR/LAPY00000-2.pkg"), console.log.toList())
        // Another run of the app knows nothing of them.
        reading.clear()
        install()
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
    }

    @Test
    fun followingAnInstallNobodyCanStopEndsWithTheApp() {
        web.body(url, pkg)
        control.cancelAt = { stage, _ -> stage == Stage.Installing }
        assertEquals(R.string.hbstore_install_followed, install(installer = TestInstaller(stops = false, steps = ArrayDeque(listOf(null)))).message)
        assertEquals(1_000, clock)
        assertEquals(setOf("LAPY00000.pkg"), console.under(STAGING_DIR))
    }

    @Test
    fun aConsoleLostInTheMiddleIsSaidAndItsLeftoverGoesNextTime() {
        web.body(url, pkg)
        console.diesAfter = 90_000
        assertEquals(StoreFailure.ConsoleLost, failureOf { install() })
        console.gone = false
        console.diesAfter = Long.MAX_VALUE
        assertEquals(setOf("LAPY00000.pkg"), console.under(STAGING_DIR))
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
    private fun installFolder(zip: ByteArray = good, sha256: String = hexOf("SHA-256", zip)): StoreOutcome {
        web.body(zipUrl, zip)
        return work.installFolder(folderApp, CatalogueDetail("", "", "", zipUrl, sha256, ""), web.downloader)
    }

    @Test
    fun anAppFolderIsUnpackedOnTheWayAndGoesLiveOnlyThen() {
        assertEquals(R.string.hbstore_installed_app, installFolder().message)
        assertEquals(setOf("eboot.bin", "sce_sys/param.json", "data/levels/1.dat"), console.under("/data/homebrew/PPSA99999"))
        assertTrue(console.files["/data/homebrew/PPSA99999/eboot.bin"]!!.contentEquals(eboot))
        assertTrue(console.log.takeWhile { !it.startsWith("rename") }.none { "/data/homebrew" in it })
        // Everything open to everyone before it moves: the console does not start it otherwise.
        assertEquals(setOf("", "/data", "/data/levels", "/data/levels/1.dat", "/eboot.bin", "/sce_sys", "/sce_sys/param.json"), console.opened.map { it.removePrefix("$STAGING_DIR/PPSA99999") }.toSet())
        assertFalse(control.stoppable)
    }

    @Test
    fun anArchiveThatIsNotTheSignedOneNeverGoesLive() {
        console.file("/data/homebrew/PPSA99999/eboot.bin", "the installed one")
        assertEquals(StoreFailure.ArchiveHash, failureOf { installFolder(sha256 = "0".repeat(64)) })
        assertEquals(StoreFailure.ArchiveOtherApp, failureOf { installFolder(zip("PPSA99999/eboot.bin" to eboot, "PPSA99999/sce_sys/param.json" to param("PPSA99998"))) })
        assertEquals("the installed one", console.files["/data/homebrew/PPSA99999/eboot.bin"]!!.decodeToString())
        assertFalse("$STAGING_DIR/PPSA99999" in console.folders)
        assertTrue(console.log.none { it.startsWith("rename") })
    }

    // The files were chosen by a list read before: an archive with another list, even the signed one, is not unpacked by it.
    @Test
    fun anArchiveSwappedAfterItsListWasReadIsRefused() {
        val at = String(good, Charsets.ISO_8859_1).lastIndexOf("LICENCE.txt")
        val signed = good.copyOf().also { it[at] = 'l'.code.toByte() }
        console.loses = { if (it == "list $STAGING_DIR") web.body(zipUrl, signed); false }
        assertEquals(StoreFailure.ArchiveDamaged, failureOf { installFolder(sha256 = hexOf("SHA-256", signed)) })
        assertEquals(emptySet<String>(), console.under("/data/homebrew"))
    }

    @Test
    fun aNewVersionKeepsTheOldCopyAndTheUsersFiles() {
        console.file("/data/homebrew/PPSA99999/eboot.bin", "old").file("/data/homebrew/PPSA99999/data/save.dat", "mine").file("/data/homebrew/PPSA99999/roms/a.rom", "mine too")
            .file("/data/orbislink/previous/PPSA99999/eboot.bin", "older").file("$STAGING_DIR/OLD000000.pkg", "left over")
        installFolder()
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
        assertEquals(setOf("eboot.bin", "sce_sys/param.json", "data/levels/1.dat", "data/save.dat", "roms/a.rom"), console.under("/data/homebrew/PPSA99999"))
        assertEquals("old", console.files["/data/orbislink/previous/PPSA99999/eboot.bin"]!!.decodeToString())
        assertEquals("mine", console.files["/data/homebrew/PPSA99999/data/save.dat"]!!.decodeToString())
    }

    private fun saves() = console.files[SAVE]?.decodeToString()

    @Test
    fun aFileThatCouldNotGoOnIsSaidAndTheNextUpdateBringsIt() {
        val failures = listOf<(String) -> Unit>({ console.refuses = failing(it) }, { console.loses = failing(it) })
        for (failed in failures) {
            console.file("$APP/eboot.bin", "old").file(SAVE, "mine").file("$APP/zz.dat", "mine too")
            failed("rename $KEPT/save.dat ")
            val outcome = installFolder()
            assertEquals(listOf("$KEPT/save.dat"), outcome.left)
            assertTrue("$APP/zz.dat" in console.files) // one that fails does not hold the rest
            for (language in listOf("en", "pt-rPT")) {
                RuntimeEnvironment.setQualifiers(language)
                val said = outcome.text(RuntimeEnvironment.getApplication(), "Jogo de Exemplo")
                assertTrue(said, "$KEPT/save.dat" in said && "Jogo de Exemplo" in said && '%' !in said)
            }

            console.loses = { false }
            console.refuses = { false }
            assertEquals(emptyList<String>(), installFolder().left)
            assertEquals("mine", saves())
            assertEquals(setOf("PPSA99999"), copies())
            console.files.clear()
            console.folders.removeAll { "PPSA99999" in it }
        }
    }

    private fun failing(call: String): (String) -> Boolean = { it.startsWith(call) }

    /** The copies kept of earlier versions, by name. */
    private fun copies() = console.folders.filter { it.substringBeforeLast('/') == "/data/orbislink/previous" }.map { it.substringAfterLast('/') }.toSet()

    @Test
    fun aFileThatNeverGoesOnIsSetAsideAndNeverDeleted() {
        console.file("$APP/eboot.bin", "old").file(SAVE, "mine")
        console.refuses = failing("rename $KEPT/save.dat ")
        installFolder()
        assertEquals(listOf("$KEPT-2/save.dat"), installFolder().left)
        // Still said later, by its folder: the update that set it aside may have been cut before it said so.
        assertEquals(listOf("$KEPT-2"), installFolder().left)
        assertEquals("mine", console.files["$KEPT-2/save.dat"]!!.decodeToString())
    }

    @Test
    fun aCopyThatCannotBeEmptiedIsSetAsideAndDoesNotHoldTheUpdate() {
        console.file("$APP/eboot.bin", "old").file("$KEPT/eboot.bin", "older")
        console.refuses = failing("rmdir $KEPT") // something in it that no listing shows
        assertEquals(listOf("$KEPT-2"), installFolder().left)
        assertEquals("old", console.files["$KEPT/eboot.bin"]!!.decodeToString())
    }

    @Test
    fun anUpdateCutBetweenItsTwoRenamesIsPickedUpByTheNextInstall() {
        console.file("$APP/eboot.bin", "old").file(SAVE, "mine")
        console.loses = { call -> call.startsWith("rename $STAGING_DIR").also { if (it) console.gone = true } }
        assertEquals(StoreFailure.ConsoleLost, failureOf { installFolder() })
        console.gone = false
        console.loses = { false }
        assertFalse(APP in console.folders)
        assertEquals("mine", console.files["$KEPT/save.dat"]!!.decodeToString())

        assertEquals(emptyList<String>(), installFolder().left)
        assertEquals("mine", saves())
        assertTrue(console.files["$APP/eboot.bin"]!!.contentEquals(eboot))
        assertEquals("old", console.files["$KEPT/eboot.bin"]!!.decodeToString())
    }

    @Test
    fun aRenameDoneWhoseAnswerIsLostIsNotAFailure() {
        console.file("$APP/eboot.bin", "old").file(SAVE, "mine")
        console.mutes = failing("rename ")
        assertEquals(StoreOutcome(R.string.hbstore_installed_app), installFolder())
        assertEquals("mine", saves())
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
        assertEquals(setOf("$KEPT/data", "$KEPT/extra", "$KEPT/roms", "$KEPT/cfg.ini"), installFolder(zip).left.toSet())
        assertEquals(setOf("eboot.bin", "sce_sys/param.json", "data/1.dat", "extra", "roms/readme.txt", "cfg.ini"), console.under(APP))
        installFolder(zip)
        assertEquals("a file", console.files["$KEPT-2/data"]!!.decodeToString())
        assertEquals("mine", console.files["$KEPT-2/extra/save.dat"]!!.decodeToString())
        assertEquals(setOf("$KEPT-2/roms", "$KEPT-2/cfg.ini"), console.links)
    }

    @Test
    fun aFolderThatCannotBeReadIsSaidAndTheRestGoesOn() {
        console.file("$APP/eboot.bin", "old").file("$APP/data/save.dat", "mine").file("$APP/zz.dat", "mine too")
        console.refuses = failing("list $KEPT/data")
        assertEquals(listOf("$KEPT/data"), installFolder().left)
        assertTrue("$APP/zz.dat" in console.files)
        console.refuses = { false }
        installFolder()
        assertEquals("mine", console.files["$APP/data/save.dat"]!!.decodeToString())
    }

    @Test
    fun aConsoleGoneWhileFilesGoOnIsSaidAtOnce() {
        console.file("$APP/eboot.bin", "old")
        repeat(50) { console.file("$APP/save$it.dat", "mine") }
        var asked = 0
        console.loses = { call -> if (call.startsWith("rename $KEPT/")) console.gone = true; (console.gone).also { if (it) asked++ } }
        val left = installFolder().left
        assertEquals(KEPT, left.last()) // and all that is in it
        assertEquals(2, left.size)
        assertTrue("$asked", asked < 5) // each one is a wait of many seconds
        console.gone = false
        console.loses = { false }
        installFolder()
        assertEquals(50, console.under(APP).count { it.startsWith("save") })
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
        // The same link in both: the old copy's goes as itself.
        console.link("$KEPT/data/roms")
        assertEquals(emptyList<String>(), installFolder().left)
        assertTrue("delete $KEPT/data/roms" in console.log)
    }

    // The app's folder itself may be a link (its files on a USB disk): it moves as a link and nobody goes through it.
    @Test
    fun anAppFolderThatIsALinkIsNotGoneThrough() {
        console.file("$APP/eboot.bin", "old").link(KEPT)
        val asked = mutableListOf<String>()
        console.loses = { asked += it; false }
        assertEquals(listOf("$KEPT-2"), installFolder().left)
        assertTrue("list $KEPT" !in asked.takeWhile { it != "rename $KEPT $KEPT-2" })
        assertTrue("$KEPT-2" in console.links)
    }

    @Test
    fun stagingIsClearedOfDottedNamesAndLinks() {
        val zip = zip("eboot.bin" to eboot, "sce_sys/param.json" to param(), "a..b/c...d" to byteArrayOf(1))
        assertEquals(StoreFailure.ArchiveHash, failureOf { installFolder(zip, sha256 = "0".repeat(64)) })
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
        console.file("$STAGING_DIR/PPSA99999/x...y", "cut").link("$STAGING_DIR/PPSA99999/l").link("$STAGING_DIR/l").file("$STAGING_DIR/a..b.pkg", "left over")
        installFolder(zip)
        assertEquals(emptySet<String>(), console.under(STAGING_DIR))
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
        assertFalse("$STAGING_DIR/PPSA99999" in console.folders)

        val lost = StoreWork(console.apply { diesAfter = 100_000 }, FakeControl(), reading)
        web.body(zipUrl, good)
        assertEquals(StoreFailure.ConsoleLost, failureOf { lost.installFolder(folderApp, CatalogueDetail("", "", "", zipUrl, hexOf("SHA-256", good), ""), web.downloader) })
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

    private companion object {
        const val STAGING_DIR = "/data/orbislink/staging"
        const val APP = "/data/homebrew/PPSA99999"
        const val KEPT = "/data/orbislink/previous/PPSA99999"
        const val SAVE = "$APP/save.dat"
        const val STAGED = "$STAGING_DIR/LAPY00000.pkg"
    }
}

/** Says yes to everything, until [cancelAt] says the user cancelled. */
class FakeControl(var cancelAt: (Stage, Long) -> Boolean = { _, _ -> false }) : JobControl {
    val stages = CopyOnWriteArrayList<Stage>()
    var stoppable = true
    private var cancelled = false
    fun reset() { cancelled = false }
    fun cancel() { cancelled = true }
    override fun check() { if (cancelled) throw StoreCancelled() }
    override fun at(stage: Stage, done: Long, total: Long, stoppable: Boolean) {
        if (stages.lastOrNull() != stage) stages += stage
        this.stoppable = stoppable
        if (cancelAt(stage, done)) cancelled = true
    }
}
