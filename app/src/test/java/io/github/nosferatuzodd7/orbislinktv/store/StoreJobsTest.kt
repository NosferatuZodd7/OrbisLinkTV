package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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
        jobs.start("um", ::endless)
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
        val store = ConsoleStore(
            Ps5, Unlock.Hen("HEN", null), jobs, temp.root, console, web.downloader, web.downloader,
            packages = PackageStore(temp.root, web.downloader) { listOf(mapOf("id" to app[0].titleId, "package" to app[0].packageUrl)) },
        )
        val contents = store.refresh()
        assertEquals(StoreFailure.CatalogueSilent, contents.catalogue.error?.failure) // one store down, the other shows
        val source = contents.rows.single().sources.single()
        assertEquals(StoreNote.InstallerUnknown, source.note)
        store.install(source, agreedToReplace = false)
        assertEquals(StoreFailure.InstallerUnknown, ended(StoreJob.Failed::class.java).error.failure)
        jobs.dismiss()
        store.remove(contents.rows.single().copy(titleId = "PPSA99999"))
        assertEquals("/data/orbislink/removed/PPSA99999", ended(StoreJob.Done::class.java).outcome.detail)
    }
}
