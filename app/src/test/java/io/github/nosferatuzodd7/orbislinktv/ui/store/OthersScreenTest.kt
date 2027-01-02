// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.store

import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.RemotePlaySession
import io.github.nosferatuzodd7.orbislinktv.inputDevicesFactory
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.StreamSettings
import io.github.nosferatuzodd7.orbislinktv.sessionBackendFactory
import io.github.nosferatuzodd7.orbislinktv.store.ActivityJob
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleActivity
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleStore
import io.github.nosferatuzodd7.orbislinktv.store.FakeConsole
import io.github.nosferatuzodd7.orbislinktv.store.FakeStoreWeb
import io.github.nosferatuzodd7.orbislinktv.store.OtherDevice
import io.github.nosferatuzodd7.orbislinktv.store.OtherDevices
import io.github.nosferatuzodd7.orbislinktv.store.StoreJobs
import io.github.nosferatuzodd7.orbislinktv.store.StoreOutcome
import io.github.nosferatuzodd7.orbislinktv.ui.PivotBringIntoView
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.session.FakeBackend
import io.github.nosferatuzodd7.orbislinktv.ui.session.NoPads
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import io.github.nosferatuzodd7.orbislinktv.ui.theme.overscanPadding
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What other devices do on a console: the page with the remote, and when the console is read for it. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class OthersScreenTest {
    @get:Rule(order = 0) val temp = TemporaryFolder()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val jobs = StoreJobs(scope, { _, _ -> true })
    private val asked = CopyOnWriteArrayList<String>()
    private val console = FakeConsole().apply { loses = { asked += it; false } }
    private var state by mutableStateOf(OthersUiState())
    private var size by mutableStateOf(UiSize.Medium)
    private var fontScale by mutableStateOf(1f)
    private var done = 0
    private var onRow: String? = null

    init {
        RemotePlaySession.reset()
        sessionBackendFactory = { FakeBackend() }
        inputDevicesFactory = { NoPads }
    }

    @After fun tearDown() { scope.cancel(); RemotePlaySession.reset() }

    private fun string(id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun shown(text: String) = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun press(key: Key) { rule.onNode(isFocused()).performKeyInput { pressKey(key) }; rule.waitForIdle() }
    private fun node(): SemanticsNode { rule.waitForIdle(); return rule.onNode(isFocused()).fetchSemanticsNode() }
    private fun focused() = node().config.getOrNull(SemanticsProperties.Text)!!.first().text

    private fun show() = rule.setContent {
        OrbisLinkTvTheme(size) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale), LocalBringIntoViewSpec provides PivotBringIntoView) {
                Box(Modifier.padding(overscanPadding()).padding(top = 72.dp)) { OthersScreen("Sala PS5", state, onDone = { done++ }, onFocused = { onRow = it }) }
            }
        }
    }

    private fun job(title: String, state: String = "sending", from: String = "pc", percent: Int = -1) =
        ActivityJob(title.hashCode().toUInt().toString(16).padStart(16, '0'), "store_app", from, state, title, percent = percent)
    private fun device(id: String, jobs: List<ActivityJob>, history: List<ActivityJob> = emptyList(), noNews: Boolean = false) =
        OtherDevice(id, ConsoleActivity("0000000a", 1, 0, jobs, history), noNews)
    private fun others(vararg devices: OtherDevice, unknown: Boolean = false, newer: Boolean = false) = OtherDevices(devices.toList(), unknown, newer)
    private fun read(now: OtherDevices?) { state = state.read(now, onRow); rule.waitForIdle() }

    private fun OthersUiState.titles() = jobs!!.map { it.job.title }

    // First what is under way, then the ten newest of what ended; and no reading moves a job that was there.
    @Test
    fun eachJobKeepsItsPlaceFromOneReadingToTheNext() {
        fun ended(from: Char, count: Int) = List(count) { job("$from$it", "done") }
        val first = OthersUiState().read(others(device("00000001", listOf(job("A")), ended('a', 8)), device("00000002", listOf(job("B", "waiting")), ended('b', 8), noNews = true)))
        assertEquals(listOf("A", "B", "a0", "b0", "a1", "b1", "a2", "b2", "a3", "b3", "a4", "b4"), first.titles())
        assertEquals(listOf(false, false), first.jobs!!.take(2).map { it.noNews }) // nobody promised news of one that waits
        // A ended, and C began: what was there stays, the oldest leaves the ten.
        val next = first.read(others(device("00000001", listOf(job("C")), listOf(job("A", "done")) + ended('a', 8)), device("00000002", listOf(job("B", "waiting")), ended('b', 8))))
        assertEquals(listOf("A", "B", "C", "a0", "b0", "a1", "b1", "a2", "b2", "a3", "b3", "b4"), next.titles())
        val focused = next.jobs!!.single { it.job.title == "b0" }
        val later = next.read(others(device("00000001", listOf(job("D")), ended('a', 1)), device("00000002", emptyList(), ended('b', 2))), focused.device + focused.job.id)
        assertEquals(listOf("a0", "b0", "D", "b1"), later.titles())
        // No answer: what was known stays, and it says so.
        assertEquals(next.copy(silent = true), next.read(null))
        assertFalse(next.read(null).read(others()).silent)
    }

    @Test
    fun aReadingMovesNothingUnderTheFocusAndAJobThatGoesGivesItToTheNext() {
        show()
        assertTrue(shown(string(R.string.others_reading)))
        assertEquals(string(R.string.payloads_back), focused())
        read(others())
        assertTrue(shown(string(R.string.others_none)))
        assertEquals(string(R.string.payloads_back), focused())
        press(Key.DirectionCenter)
        assertEquals(1, done)
        val names = listOf("Um", "Dois", "Três")
        read(others(device("00000001", names.map { job(it, percent = 7) })))
        assertEquals("Um", focused())
        press(Key.DirectionDown)
        assertEquals("Dois", focused())
        val at = node().positionInRoot.y
        // Another begins, percentages go up, one has a long line, and the console stops answering.
        read(others(device("00000001", names.map { job(it, percent = 8) }), device("00000002", listOf(job("Quatro".repeat(20), "waiting", "phone-tv"))), newer = true))
        assertEquals("Dois", focused())
        assertEquals(at, node().positionInRoot.y, 1f)
        assertTrue(shown("8%"))
        read(null)
        assertEquals("Dois", focused())
        assertEquals(at, node().positionInRoot.y, 1f)
        assertTrue(shown(string(R.string.console_ftp_silent)))
        // The focused one goes: the one in its place, then the last, then the button.
        read(others(device("00000001", listOf(job("Um"), job("Três")))))
        assertEquals("Três", focused())
        read(others(device("00000001", listOf(job("Um")))))
        assertEquals("Um", focused())
        read(others())
        assertEquals(string(R.string.payloads_back), focused())
        assertTrue(shown(string(R.string.others_none)))
        read(others(unknown = true))
        assertTrue(shown(string(R.string.activity_cannot_know_others)))
        assertFalse(shown(string(R.string.others_none))) // that is not known
    }

    // Nothing of another device's can be stopped from here: its sheet says where, and has only Close.
    @Test
    fun aJobsSheetSaysWhereItCanBeStoppedAndHasNoButtonForIt() {
        show()
        read(others(device("00000001", listOf(job("Um"), job("Dois", percent = 41)))))
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(string(R.string.sheet_close), focused())
        assertTrue(shown(string(R.string.activity_where_it_was_started, string(R.string.activity_who_of_pc))))
        read(others(device("00000001", listOf(job("Um"), job("Dois", percent = 42)))))
        assertTrue(rule.onAllNodesWithText(string(R.string.activity_state_sending) + ", 42%").fetchSemanticsNodes().isNotEmpty())
        for (key in listOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)) { press(key); assertEquals(string(R.string.sheet_close), focused()) }
        press(Key.DirectionCenter)
        assertEquals("Dois", focused())
        // It goes while its sheet is open: what it says stays, and the focus is on the one left.
        press(Key.DirectionCenter)
        read(others(device("00000001", listOf(job("Um")))))
        assertEquals(string(R.string.sheet_close), focused())
        assertTrue(shown("Dois"))
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals("Um", focused())
        assertEquals(0, done)
    }

    // Written by anyone on the network: drawn as it comes, on one line, and no row is taller for it.
    @Test
    fun aHostileTitleIsOneLineOfPlainText() {
        show()
        val hostile = listOf("<b>Instalar</b> %1\$s &amp; https://example.com ".repeat(3).take(120), "W".repeat(120), "ก็็็็็็".repeat(17), "")
        read(others(device("00000001", (listOf("Um") + hostile).map { job(it, percent = 100) })))
        val high = node().size.height
        for (title in hostile) {
            press(Key.DirectionDown)
            assertEquals(title, focused())
            assertEquals(title, high, node().size.height)
            // Of each line in the row: the JVM's text is too narrow to wrap.
            val lines = rule.onAllNodes(hasAnyAncestor(isFocused()) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
            assertEquals(title, listOf(1, 1, 1), lines.map { line -> mutableListOf<TextLayoutResult>().also { line.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single().layoutInput.maxLines })
            press(Key.DirectionCenter)
            val heading = rule.onAllNodes(androidx.compose.ui.test.isHeading()).fetchSemanticsNodes().last()
            assertEquals(title, heading.config[SemanticsProperties.Text].single().text)
            press(Key.DirectionCenter)
        }
    }

    @Test fun everythingIsWholeEn() = whole()
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi") fun everythingIsWholePt() = whole()
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-tvdpi") fun everythingIsWholeAt720pPt() = whole()

    /** At each size, and with the largest text: each row with the focus inside the screen, and the sheet's button too. */
    private fun whole() {
        val states = listOf("sending", "waiting", "paused", "asking", "handed", "removing")
        val ended = listOf("done", "failed", "cancelled", "unconfirmed")
        state = OthersUiState().read(others(device("00000001", states.map { job("$it ".repeat(8), it, "phone-pc", 42) }, ended.map { job("$it ".repeat(8), it, "phone-tv") }), unknown = true))
        show()
        for (each in UiSize.entries) for (scale in listOf(1f, 1.3f)) {
            size = each
            fontScale = scale
            fun check(what: String) {
                val bounds = node().boundsInRoot
                val screen = rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().first().boundsInRoot
                assertEquals("$each $scale $what: cut", node().size.height.toFloat(), bounds.height, node().size.height * 0.06f)
                assertTrue("$each $scale $what: $bounds of $screen", bounds.top >= 0 && bounds.bottom <= screen.bottom && bounds.left >= 0 && bounds.right <= screen.right)
            }
            repeat(states.size + ended.size) { press(Key.DirectionUp) }
            for (i in 0 until states.size + ended.size) {
                check("row $i")
                press(Key.DirectionCenter)
                check("sheet $i")
                press(Key.DirectionCenter)
                press(Key.DirectionDown)
            }
        }
    }

    private fun store(unlock: Unlock.Hen = Unlock.Hen("etaHEN", null, port = 1337)) =
        ConsoleStore(Ps5, unlock, jobs, temp.root, "0a1b2c3d", { console }, FakeStoreWeb().downloader, FakeStoreWeb().downloader)

    private fun theirs(vararg said: ActivityJob) = console.file("/data/orbislink/activity/3f9a1c07.json", ConsoleActivity.write("3f9a1c07", "c41b09e2", 1, said.toList(), emptyList()))
    private fun readings() = asked.count { it == "list /data/orbislink/activity" }
    private fun later() { rule.mainClock.advanceTimeBy(5_000); rule.waitForIdle(); Thread.sleep(200); rule.waitForIdle() }

    // Every 5 s with the page in front; not in the background, nor during Remote Play, nor while another page reads that console.
    @Test
    fun theConsoleIsReadEveryFiveSecondsWhileThePageIsInFrontAndNothingIsWrittenThere() {
        theirs(job("Jogo de Exemplo"))
        val reading = CompletableDeferred<Unit>()
        jobs.reads(Ps5, reading)
        rule.setContent { OrbisLinkTvTheme { OthersRoute(store(), "Sala PS5", onDone = {}) } }
        later()
        assertEquals(0, readings())
        reading.complete(Unit)
        later()
        rule.waitUntil(5_000) { shown("Jogo de Exemplo") }
        assertEquals(1, readings())
        rule.mainClock.advanceTimeBy(3_000)
        rule.waitForIdle()
        assertEquals(1, readings())
        theirs(job("Outro Jogo"), job("Jogo de Exemplo"))
        later()
        rule.waitUntil(5_000) { shown("Outro Jogo") }
        assertEquals("Jogo de Exemplo", focused())
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        val inBack = readings()
        repeat(3) { later() }
        assertEquals(inBack, readings())
        rule.runOnUiThread { assertTrue(RemotePlaySession.coordinator(rule.activity).start(Ps5, StreamSettings())) }
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        repeat(3) { later() }
        assertEquals(inBack, readings())
        rule.runOnUiThread { RemotePlaySession.coordinator(rule.activity).stop() }
        rule.waitUntil(5_000) { later(); readings() > inBack }
        // Nor does a job of this TV's there stop it: its own files go over another connection.
        val gate = CountDownLatch(1)
        jobs.start(Ps5, "Jogo de Exemplo") { gate.await(); StoreOutcome(R.string.hbstore_installed) }
        val before = readings()
        rule.waitUntil(5_000) { later(); readings() > before }
        gate.countDown()
        assertEquals(emptyList<String>(), asked.filterNot { it.startsWith("list ") || it.startsWith("fetch ") })
        console.gone = true
        rule.waitUntil(5_000) { later(); shown(string(R.string.activity_cannot_know_others)) }
        assertTrue(shown("Outro Jogo"))
    }

    // With more jobs than fit, the page looked live over a console that was off.
    @Test
    fun whatIsWrongWithTheReadingIsInSightWhereverTheListIs() {
        for ((one, scale) in listOf(UiSize.Medium to 1f, UiSize.Large to 1.3f)) {
            size = one; fontScale = scale
            state = OthersUiState()
            if (one == UiSize.Medium) show()
            read(others(device("00000001", listOf(job("Um", percent = 42)), List(10) { job("fim$it", "done") })))
            read(null)
            fun seen() = rule.onAllNodesWithText(string(R.string.console_ftp_silent), useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot.run { height > 0 && width > 0 }
            assertTrue("$one", seen())
            repeat(10) { press(Key.DirectionDown) }
            assertEquals("fim9", focused())
            assertTrue("$one", seen())
            // It takes the list's room as it comes, and the focused row stays whole.
            read(others(device("00000001", emptyList(), listOf(job("Um", "done")) + List(9) { job("fim$it", "done") })))
            val last = focused()
            read(others(device("00000001", emptyList(), listOf(job("Um", "done")) + List(9) { job("fim$it", "done") }), unknown = true))
            read(null)
            rule.mainClock.advanceTimeBy(1_000)
            assertEquals(last, focused())
            assertTrue("$one: ${node().boundsInRoot} of ${node().size}", node().boundsInRoot.height >= node().size.height)
        }
    }

    @Test
    fun theFocusedJobStaysThoughItIsNoLongerOneOfTheNewest() {
        show()
        val ended = List(10) { job("fim$it", "done") }
        read(others(device("00000001", listOf(job("Um")), ended)))
        repeat(10) { press(Key.DirectionDown) }
        assertEquals("fim9", focused())
        read(others(device("00000001", emptyList(), listOf(job("Um", "done")) + ended)))
        assertEquals("fim9", focused())
    }

    @Test
    fun aConsoleSwitchedOffLeavesNoJobUnderWay() {
        theirs(job("Jogo de Exemplo", percent = 42))
        rule.setContent { OrbisLinkTvTheme { OthersRoute(store(), "Sala PS5", onDone = {}) } }
        rule.waitUntil(5_000) { later(); shown("42%") }
        console.gone = true
        repeat(4) { later(); org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(20)) }
        rule.waitUntil(5_000) { later(); shown(string(R.string.activity_state_no_news, string(R.string.activity_who_of_pc))) }
        assertFalse(shown("42%"))
        assertTrue(shown(string(R.string.activity_cannot_know_others)))
    }

    @Test
    fun anotherConsoleAtTheAddressIsNotASilentOne() {
        var still = true
        val jobs = StoreJobs(scope, { _, _ -> still })
        theirs(job("Jogo de Exemplo", percent = 42))
        val store = ConsoleStore(Ps5, Unlock.Hen("etaHEN", null, port = 1337), jobs, temp.root, "0a1b2c3d", { console }, FakeStoreWeb().downloader, FakeStoreWeb().downloader)
        rule.setContent { OrbisLinkTvTheme { OthersRoute(store, "Sala PS5", onDone = {}) } }
        rule.waitUntil(5_000) { later(); shown("42%") }
        still = false
        rule.waitUntil(5_000) { later(); shown(string(R.string.activity_another_console)) }
        assertFalse(shown(string(R.string.console_ftp_silent)))
        assertTrue(shown("Jogo de Exemplo"))
    }
}
