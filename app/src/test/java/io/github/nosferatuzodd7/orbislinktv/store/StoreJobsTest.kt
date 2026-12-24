package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyPairGenerator
import java.security.Signature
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

/** One job at a time, on real threads: the work blocks. */
@RunWith(RobolectricTestRunner::class)
class StoreJobsTest {
    @get:Rule val temp = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.Default)
    private var clock = 0L
    private val jobs = StoreJobs(scope, now = { clock })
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
        assertTrue(jobs.start("um") { started.countDown(); gate.await(); StoreOutcome(R.string.hbstore_installed) })
        assertFalse(jobs.start("dois") { throw AssertionError("two at once") })
        jobs.dismiss() // a running one stays
        assertTrue(jobs.state.value is StoreJob.Running)
        gate.countDown()
        assertEquals("um", ended(StoreJob.Done::class.java).name)
        assertTrue(jobs.start("dois") { throw StoreException(StoreFailure.ConsoleLost) })
        assertEquals(StoreFailure.ConsoleLost, ended(StoreJob.Failed::class.java).error.failure)
        jobs.dismiss()
        assertNull(jobs.state.value)
    }

    @Test
    fun cancellingOrTheScopesEndStopsTheWork() {
        jobs.start("um", work = ::endless)
        started.await(5, TimeUnit.SECONDS)
        jobs.cancel()
        ended(StoreJob.Cancelled::class.java)

        val running = CountDownLatch(1)
        jobs.start("dois") { running.countDown(); endless(it) }
        running.await(5, TimeUnit.SECONDS)
        scope.cancel()
        ended(StoreJob.Cancelled::class.java)
        jobs.start("tarde") { throw AssertionError("the scope is over") }
        ended(StoreJob.Cancelled::class.java) // never left "running"
    }

    @Test
    fun pastThePointOfNoReturnACancelIsNotTaken() {
        jobs.start("um") { it.at(Stage.HomeScreen, stoppable = false); started.countDown(); gate.await(); it.check(); StoreOutcome(R.string.hbstore_installed) }
        started.await(5, TimeUnit.SECONDS)
        jobs.cancel()
        assertFalse((jobs.state.value as StoreJob.Running).cancelling)
        gate.countDown()
        ended(StoreJob.Done::class.java)
    }

    @Test
    fun progressTellsTheStageTheBytesAndTheSpeedOfTheLastSeconds() {
        jobs.start("um") { control ->
            for (second in 0L..10L) { clock = second * 1_000; control.at(Stage.Sending, if (second < 5) 0 else (second - 5) * 1_000_000, 6_000_000) }
            clock += 10
            control.at(Stage.Sending, 5_100_000, 6_000_000) // too soon to be told
            started.countDown(); gate.await(); StoreOutcome(R.string.hbstore_installed)
        }
        started.await(5, TimeUnit.SECONDS)
        assertEquals(StoreJob.Running("um", Stage.Sending, 5_000_000, 6_000_000, bytesPerSecond = 1_000_000), jobs.state.value)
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
            Ps5.copy(address = "127.0.0.1"), Unlock.Hen("HEN", null), jobs, temp.root, { console }, web.downloader, web.downloader,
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
        jobs.dismiss()
        // What installs is what answers then, not what the probe found when the page opened.
        answering = PackageInstaller.EtahenDpi2
        store.install(source, agreedToReplace = false)
        assertEquals(StoreFailure.DpiOff, ended(StoreJob.Failed::class.java).error.failure) // nothing listens there in this test
        jobs.dismiss()
        store.remove(contents.rows.single().copy(titleId = "PPSA99999"))
        assertEquals("/data/orbislink/removed/PPSA99999", ended(StoreJob.Done::class.java).outcome.detail)
    }

    // Kept by the jobs, not by the page: the Store may have been closed and opened again since.
    @Test
    fun whatAnInstallerMayBeReadingOutlivesTheInstallThatPutItThere() {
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
        val console = FakeConsole().file("/data/orbislink/staging/LAPY00000.pkg", "being read").file("/data/orbislink/staging/LAPY00001.pkg", "left over")
        val store = ConsoleStore(
            Ps5, Unlock.Hen("HEN", null), jobs, temp.root, { console }, web.downloader, web.downloader,
            catalogue = Catalogue(temp.root, web.downloader, listOf(pair.public.encoded.takeLast(32).toByteArray())),
            installed = { told++ },
        )
        jobs.reading(Ps5.id) += "/data/orbislink/staging/LAPY00000.pkg"
        jobs.reading("another console") += "/data/orbislink/staging/LAPY00001.pkg"
        StagedPackages(File(temp.root, "staged-${Ps5.id}")).let { it += "/data/orbislink/staging/LAPY00000.pkg"; it += "/data/orbislink/staging/LAPY00001.pkg" }
        store.install(store.refresh().rows.single().sources.single(), agreedToReplace = false)
        ended(StoreJob.Done::class.java)
        assertEquals(setOf("LAPY00000.pkg"), console.under("/data/orbislink/staging"))
        assertEquals(1, told)
    }
}
