// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A package installed by a PS5's nexHEN, which fetches it from this TV. Seen on a PS5: by its path on the console the
 * package is refused (0x80B2150F), from an address it is installed. Each end is told as it is, and the PS4's stays as it was.
 */
@RunWith(RobolectricTestRunner::class)
class NexhenPs5Test {
    private val pkg = byteArrayOf(0x7F) + "CNT".toByteArray() + ByteArray(200_000) { (it % 251).toByte() }
    private val url = "https://api.pkg-zone.com/download.php?tid=LAPY00000"
    private val app = PackageApp("LAPY00000", "Example", "", "", "1.0", "", "", "", hexOf("MD5", pkg), url, "", "", "", "")

    /** One install, with a nexHEN whose list holds its item in [state]; [each] is told every poll, by its number. */
    private inner class Install(kind: PackageInstaller = PackageInstaller.NexhenPs5) {
        val console = FakeConsole()
        val control = FakeControl()
        var state = "installing"
        var words = ""
        var percent = 0.0
        var listed = false
        var stops = true
        var answerLost = false
        var others = ""
        var target = ""
        var seconds = 0L
        var fetched: ByteArray? = null
        var detail = ""
        private val web = FakeStoreWeb().apply { body(url, pkg) }
        private var clock = 0L
        private val port = FakeInstallerPort { call, body ->
            if (call == "POST /api/install") { target = JSONObject(body).getString("target"); listed = true; seconds = clock }
            if (call == "POST /remove?id=7" && stops) listed = false
            val item = if (listed) """{"id":7,"target":"$target","state":"$state","pct":$percent,"msg":"$words"}""" else ""
            200 to if (call == "POST /api/install") """{"status":"success"}""" else """{"items":[${listOf(others, item).filter { it.isNotEmpty() }.joinToString()}]}"""
        }.also { it.missing = { call -> if (answerLost && call == "POST /api/install") 5 else 0 } }
        private val installer = Installer.of(kind, ConsoleHttp("127.0.0.1", port.port))
        val asked get() = port.asked.map { it.first }

        fun close() = port.close()

        fun fetch(range: String? = null) {
            fetched = (URL(target).openConnection() as HttpURLConnection).run { range?.let { setRequestProperty("Range", "bytes=$it") }; inputStream.use { it.readBytes() } }
        }

        /** The sentence it ends with, or why it fails; null when it was stopped. */
        fun run(each: Install.(Int) -> Unit): Any? {
            var polls = 0
            val file = File.createTempFile("unfinished", null).apply { deleteOnExit() }
            val work = StoreWork(console, control, Unfinished(file), "0a1b2c3d", newJob = { "1" }, now = { clock }, sleep = { clock += it; if (target.isNotEmpty()) each(this, ++polls) })
            return try {
                work.installPackage(app, web.downloader, installer, InetAddress.getByName("127.0.0.1"), false).message
            } catch (e: StoreException) {
                detail = e.detail
                e.failure
            } catch (_: StoreCancelled) {
                null
            } finally {
                port.close()
                seconds = (clock - seconds) / 1000
            }
        }
    }

    @Test
    fun itGetsThePackageFromThisTv() {
        val install = Install()
        assertEquals(R.string.hbstore_installed, install.run { if (it == 2) fetch(); if (it == 5) state = "done" })
        assertTrue(install.fetched.contentEquals(pkg))
        assertEquals(emptySet<String>(), install.console.under(StoreWork.STAGING))
    }

    // Others are before it in the queue, or the person paused it there: for longer than one that fetches nothing is waited for.
    @Test
    fun anItemThatWaitsOrIsPausedIsWaitedFor() {
        for (wait in listOf("waiting", "paused")) {
            val install = Install().apply { state = wait }
            assertEquals(wait, R.string.hbstore_installed, install.run { if (it == 200) { state = "installing"; fetch() }; if (it == 203) state = "done" })
        }
    }

    @Test
    fun aDownloadThatStallsHalfWayIsStoppedAndSaid() {
        val install = Install()
        assertEquals(StoreFailure.CouldNotFetch, install.run { if (it == 2) fetch("0-99999") })
        assertFalse(install.listed)
    }

    // nexHEN keeps the items that ended in its list: only it can say that one did.
    @Test
    fun aPackageFetchedWholeIsSaidToBeInstalledOnlyByNexhen() {
        val ends = listOf<Triple<String, Any, Install.() -> Unit>>(
            Triple("nothing more", R.string.hbstore_install_followed) {},
            Triple("off the list", R.string.hbstore_install_followed) { listed = false },
            Triple("nexHEN closed", R.string.hbstore_install_followed) { close() },
            Triple("console off", StoreFailure.ConsoleLost) { close(); console.gone = true },
            Triple("stopped", "stopped") { control.cancel() },
            Triple("a stop it does not take", R.string.hbstore_install_followed) { stops = false; control.cancel() },
        )
        for ((what, end, change) in ends) {
            val install = Install()
            assertEquals(what, end, install.run { if (it == 2) fetch(); if (it == 5) change() } ?: "stopped")
            if (what == "nothing more") assertTrue(install.asked.none { it.startsWith("POST /cancel") })
        }
    }

    @Test
    fun oneThatIsNotFetchedSaysWhatIsMissing() {
        for (half in listOf(false, true)) {
            fun end(change: Install.() -> Unit) = Install().run { if (it == 2 && half) fetch("0-99999"); if (it == 5) change() }
            assertEquals(StoreFailure.Stopped, end { listed = false })
            assertEquals(StoreFailure.NexhenSilent, end { close() })
        }
    }

    // Read twice, or slow to install what it has: the file stays there while anything moves.
    @Test
    fun aConsoleStillAtWorkOnThePackageIsNotCutOff() {
        assertEquals(R.string.hbstore_installed, Install().run { if (it == 2) fetch(); if (it == 150) fetch("5-9"); if (it == 250) state = "done" })
        assertEquals(R.string.hbstore_installed, Install().run { if (it == 2) fetch(); if (it == 150) percent = 80.0; if (it == 250) state = "done" })
    }

    @Test
    fun anInstallWhoseAnswerIsLostLeavesNoItemWithAnAddressThatIsGone() {
        val install = Install().apply { answerLost = true }
        assertEquals(StoreFailure.NexhenSilent, install.run {})
        assertFalse(install.listed)
    }

    // Its list says only that the install did not start; its log has the console's own code.
    @Test
    fun aPackageRefusedByAPs5IsSaidWithTheCodeInNexhensLog() {
        val log = "/data/nexHEN/logs/daemon.txt"
        fun refused(kind: PackageInstaller = PackageInstaller.NexhenPs5, said: String = "Install failed to start", code: String = "0x80990085", change: Install.() -> Unit = {}): Triple<Any?, String, Long> {
            val install = Install(kind)
            val end = install.run {
                if (it == 2) {
                    // The code of an earlier try, far more than is worth reading, and another package's after this one's.
                    val refusal = "[PKG] InstallByPackage failed for"
                    console.file(log, "$refusal $target: 0x80990015\n" + "x\n".repeat(200_000) + "$refusal $target: $code\n$refusal $target.2: 0x80990088\n")
                    change()
                    state = "error"
                    words = said
                }
            }
            return Triple(end, install.detail, install.console.read[log] ?: 0)
        }
        assertEquals(Triple(StoreFailure.NoSpace, "0x80990085", 64L * 1024), refused())
        assertEquals(StoreFailure.Refused to "0x80B21104", refused(code = "0x80B21104").let { it.first to it.second }) // one this app has no words for
        val asItIs = Triple(StoreFailure.Refused, "Install failed to start", 0L)
        assertEquals(asItIs, refused { console.files.remove(log) })
        assertEquals(asItIs, refused { console.refuses = { it == "size $log" } })
        assertEquals(asItIs, refused { console.loses = { it == "read $log" } })
        assertEquals(asItIs, refused(PackageInstaller.NexhenPs4))
        assertEquals(asItIs.copy(second = "Out of memory"), refused(said = "Out of memory"))
        assertEquals("Install failed to start", refused { console.file(log, "[PKG] Queued $target\n") }.second)
    }

    // Started again, nexHEN may count from the start: another's item with the same number is not this one.
    @Test
    fun anotherItemWithTheSameNumberIsNotTaken() {
        val install = Install().apply { state = "waiting" }
        assertEquals(StoreFailure.Stopped, install.run { if (it == 3) { listed = false; others = """{"id":7,"target":"/data/pkg/other.pkg","state":"done","pct":100.0}""" } })
        assertTrue(install.asked.none { it == "POST /remove?id=7" })
    }

    // It reads the file on its own disk, and needs nothing of this TV.
    @Test
    fun aPs4sItemThatWaitsDoesNotHoldTheTv() {
        val install = Install(PackageInstaller.NexhenPs4).apply { state = "waiting" }
        assertEquals(R.string.hbstore_install_followed, install.run { if (it == 250) control.cancel() })
        assertTrue("${install.seconds}", install.seconds < 200)
    }
}
