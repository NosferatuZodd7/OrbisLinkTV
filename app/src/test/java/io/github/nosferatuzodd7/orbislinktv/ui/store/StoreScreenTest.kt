package io.github.nosferatuzodd7.orbislinktv.ui.store

import android.animation.ValueAnimator
import android.content.pm.PackageManager
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.store.ActivityJob
import io.github.nosferatuzodd7.orbislinktv.store.CatalogueApp
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleActivity
import io.github.nosferatuzodd7.orbislinktv.store.Installed
import io.github.nosferatuzodd7.orbislinktv.store.InstalledAs
import io.github.nosferatuzodd7.orbislinktv.store.OfficialTool
import io.github.nosferatuzodd7.orbislinktv.store.OtherDevice
import io.github.nosferatuzodd7.orbislinktv.store.OtherDevices
import androidx.compose.ui.state.ToggleableState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.store.OtherJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreContents
import io.github.nosferatuzodd7.orbislinktv.store.StoreException
import io.github.nosferatuzodd7.orbislinktv.store.StoreFailure
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreJobs
import io.github.nosferatuzodd7.orbislinktv.store.StoreList
import io.github.nosferatuzodd7.orbislinktv.store.StoreOutcome
import io.github.nosferatuzodd7.orbislinktv.store.StoreRow
import io.github.nosferatuzodd7.orbislinktv.store.StoreSource
import io.github.nosferatuzodd7.orbislinktv.store.Told
import io.github.nosferatuzodd7.orbislinktv.store.ToolOffer
import io.github.nosferatuzodd7.orbislinktv.store.storeRows
import io.github.nosferatuzodd7.orbislinktv.store.text
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps4
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetAction
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetButton
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SideSheet
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Appearance
import io.github.nosferatuzodd7.orbislinktv.ui.theme.LitBy
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.TransferLook
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The Store page with the remote: where the focus is in each state, and which answers it offers. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StoreScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    // Compose brings what is focused into view another way on a TV.
    @Before fun onATv() = shadowOf(RuntimeEnvironment.getApplication().packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)

    private var state by mutableStateOf(StoreUiState())
    private val calls = mutableListOf<String>()

    // The sheet's own steps, as the view model takes them.
    private val events = object : StoreEvents {
        override fun open(row: StoreRow) { state = state.copy(sheet = StoreSheet(row, description = row.description)) }
        override fun askInstall(source: StoreSource) = step(StoreStep.ConfirmInstall(source))
        override fun repair() { calls += "repair" }
        override fun askRemove() = step(StoreStep.ConfirmRemove)
        override fun back() { calls += "back"; state = state.copy(sheet = null) }
        override fun retry() { calls += "retry" }
        override fun readAgain() { calls += "read" }
        override fun confirm() { calls += "confirm" }
        override fun openJob() { calls += "job"; state = state.copy(sheet = StoreSheet(step = StoreStep.Working(state.here!!))) }
        override fun stop() { calls += "stop" }
        override fun openSeveral() { calls += "several" }
        override fun choose(console: Console) { several { it.copy(chosen = it.chosen + console.id) } }
        override fun askSeveral() { several { it.copy(over = StoreStep.Several.Install) } }
        override fun stopHere() { calls += "here" }
    }

    private fun several(change: (StoreStep.Several) -> StoreStep.Several) = step(change(state.sheet!!.step as StoreStep.Several))

    private fun step(step: StoreStep) { state = state.copy(sheet = (state.sheet ?: StoreSheet()).copy(step = step)) }

    private fun show(contents: StoreContents?, replaces: Boolean = true) {
        state = StoreUiState(contents, replacesPackages = replaces)
        rule.setContent { OrbisLinkTvTheme { StoreScreen("Sala PS4", state, events, onDone = { calls += "done" }) } }
        rule.waitForIdle()
    }

    private fun press(key: Key) { rule.onNode(isFocused()).performKeyInput { pressKey(key) }; rule.waitForIdle() }

    private fun focused(): String {
        rule.waitForIdle()
        return rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "<nothing>"
    }

    private fun string(id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun shown(text: String) = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun focusedOn(text: String) = assertTrue(focused(), focused().startsWith(text))

    private fun meter() = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).fetchSemanticsNode()

    // Letters gives its figure air, over it and under its bar; the others, and a stage with no figure, are where they were.
    @Test
    fun theChosenLookIsDrawnWithNoNumberWhenNobodyKnowsTheAmount() {
        var look by mutableStateOf(TransferLook.Original)
        rule.setContent { OrbisLinkTvTheme(appearance = Appearance(transfer = look)) { StoreScreen("Sala PS4", state, events, onDone = {}) } }
        val sending = StoreJob.Running(Ps4, "Jogo de Exemplo", StoreStep.Stage.Sending, 37, 100, 10)
        fun show(job: StoreJob.Running) { state = StoreUiState(sheet = StoreSheet(step = StoreStep.Working(job))); rule.waitForIdle() }
        fun text(part: String) = rule.onNodeWithText(part, substring = true).fetchSemanticsNode().boundsInRoot
        val tall = mutableSetOf<Int>()
        for (next in TransferLook.entries) {
            look = next
            show(sending)
            tall += meter().size.height
            val air = if (next == TransferLook.Letters) 56f else 24f
            assertEquals("$next, over", air, meter().boundsInRoot.top - text(string(StoreStep.Stage.Sending.label)).bottom, 1f)
            assertEquals("$next, under", air, text("/s").top - meter().boundsInRoot.bottom, 1f)
            val dots = next == TransferLook.Orbit || next == TransferLook.Cover
            assertEquals("$next: a number", dots, LitBy in meter().config)
            show(StoreJob.Running(Ps4, "Jogo de Exemplo"))
            assertFalse("$next: no number", LitBy in meter().config || next == TransferLook.Letters && meter().size.height > 16)
            assertEquals("$next, over", 24f, meter().boundsInRoot.top - text(string(StoreStep.Stage.Checking.label)).bottom, 1f)
        }
        assertEquals("each its own size: $tall", 4, tall.size)
    }

    // The system's "Remove animations": the next amount is there, and nothing moves.
    @Test
    fun aTransferStandsStillWithTheSystemsAnimationsRemoved() {
        fun durationScale(scale: Float) = ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, scale)
        durationScale(0f)
        try {
            val sending = StoreJob.Running(Ps4, "Jogo de Exemplo", StoreStep.Stage.Sending, 37, 100, 10)
            fun show(job: StoreJob.Running) { state = StoreUiState(sheet = StoreSheet(step = StoreStep.Working(job))) }
            show(sending)
            rule.setContent { OrbisLinkTvTheme(appearance = Appearance(transfer = TransferLook.Orbit)) { StoreScreen("Sala PS4", state, events, onDone = {}) } }
            val lamp = meter().config[LitBy]
            rule.waitUntil(5_000) { lamp.shown != null }
            rule.mainClock.autoAdvance = false
            val was = lamp.shown
            show(sending.copy(doneBytes = 38))
            repeat(1_000) { if (lamp.shown === was) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle(); Thread.sleep(1) } }
            assertTrue("the amount changed", lamp.shown !== was)
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
            assertFalse(lamp.moving)
        } finally {
            durationScale(1f)
        }
    }

    // The look chosen in Settings changes the drawing alone: same words, same amount for TalkBack, once, and same button.
    @Test
    fun aTransferSaysTheSameInItsFourLooks() {
        var look by mutableStateOf(TransferLook.Original)
        rule.setContent { OrbisLinkTvTheme(appearance = Appearance(transfer = look)) { StoreScreen("Sala PS4", state, events, onDone = {}) } }
        val sending = StoreJob.Running(Ps4, "Jogo de Exemplo", StoreStep.Stage.Sending, 37, 100, 10)
        fun said(job: StoreJob.Running): List<Any?> {
            state = StoreUiState(sheet = StoreSheet(step = StoreStep.Working(job)))
            assertEquals(string(R.string.sheet_close), focused())
            val stops = (rule.onRoot().fetchSemanticsNode().root as ViewRootForTest).view.accessibilityNodeProvider.createAccessibilityNodeInfo(meter().id)!!.isScreenReaderFocusable
            return rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString() } + stops + meter().config[SemanticsProperties.ProgressBarRangeInfo]
        }
        val jobs = listOf(sending, sending.copy(cancelling = true), StoreJob.Running(Ps4, "Jogo de Exemplo"), StoreJob.Running(Ps4, "Jogo de Exemplo", cancelling = true))
        val today = jobs.map(::said)
        assertEquals(listOf(ProgressBarRangeInfo(0.37f, 0f..1f), ProgressBarRangeInfo(0.37f, 0f..1f), ProgressBarRangeInfo.Indeterminate, ProgressBarRangeInfo.Indeterminate), today.map { it.last() })
        for (next in TransferLook.entries) { look = next; assertEquals("$next", today, jobs.map(::said)) }
    }

    @Test
    fun aToolSaysWhichFirmwareItIsForBeforeItIsPutThere() {
        show(ps5Contents())
        for ((tool, firmware) in listOf(OfficialTool.TitanCore to "up to 13.60", OfficialTool.KstuffLite to "not for firmware 14.10 or newer", OfficialTool.KstuffNg to "From 14.00 on, take kstuff-14xx", OfficialTool.Kstuff14 to "Only for firmware 14.00", OfficialTool.KstuffNgP2k to "1.00 to 14.42", OfficialTool.NexHen to "up to 14.42", OfficialTool.EtaHen to "stay on 2.5B")) {
            step(StoreStep.ConfirmTool(ToolOffer(tool, "v1.0", "example.elf", "", "", "2026-12-01")))
            rule.waitForIdle()
            assertTrue(shown(string(R.string.hbstore_tool_confirm, tool.label, "v1.0")))
            assertTrue(tool.label, shown(firmware))
            assertEquals(tool.label, !tool.firmwareSaysAll, shown(string(R.string.hbstore_tool_one_kstuff)))
            val text = rule.onNodeWithText(firmware, substring = true, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
            assertTrue(text, text.startsWith(string(tool.firmware)))
        }
    }

    @Test
    fun theFocusGoesBackToTheCardWhoseSheetClosed() {
        show(ps4Contents())
        focusedOn("Jogo de Exemplo")
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(string(R.string.hbstore_install), focused())
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        focusedOn("Emulador de Exemplo")
    }

    // Newer there by now: the line that repairs goes with the focus on it.
    @Test
    fun theFocusIsNotLostWithTheRepairLine() {
        fun row(there: String) = storeRows(listOf(ExampleFolders[0]), emptyList(), Installed(folders = mapOf("PPSA99999" to there)), isPs5 = true).single()
        show(ps5Contents())
        state = state.copy(sheet = StoreSheet(row("01.000.001"), description = ""))
        rule.waitForIdle()
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        assertEquals(string(R.string.hbstore_repair), focused())
        state = state.copy(sheet = StoreSheet(row("01.000.002"), description = ""))
        assertEquals(string(R.string.sheet_close), focused())
    }

    private fun severalOn(rows: List<SeveralRow>) {
        show(ps5Contents())
        step(StoreStep.Several("Loja de Exemplo", "PPSA99999", rows))
    }

    @Test
    fun severalConsolesAreOfferedWhenThereAreSome() {
        show(ps5Contents())
        press(Key.DirectionCenter)
        assertFalse(shown(string(R.string.hbstore_several)))
        state = state.copy(severalOffered = true)
        rule.waitForIdle()
        press(Key.DirectionUp)
        assertEquals(string(R.string.hbstore_several), focused())
        press(Key.DirectionCenter)
        assertEquals(listOf("several"), calls)
    }

    @Test
    fun aConsoleIsTickedOnlyByThePersonAndEachRowSaysWhyItCannot() {
        severalOn(severalRows())
        focusedOn("Quarto · PS5") // the first that can be chosen
        fun ticks() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)).fetchSemanticsNodes().map { it.config[SemanticsProperties.ToggleableState] }
        assertEquals(List(3) { ToggleableState.Off }, ticks())
        val says = listOf(
            "Sala" to string(R.string.hbstore_several_there), "Quarto" to string(R.string.hbstore_not_installed), "Sótão" to string(R.string.hbstore_several_older), "Cave" to string(R.string.hbstore_several_needs_ps5),
            "Garagem" to string(R.string.hbstore_several_off), "Escritório" to string(R.string.hbstore_several_unread), "Cozinha" to string(R.string.hbstore_several_looking),
        )
        val disabled = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Disabled)).fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.first()?.text }
        assertEquals(listOf("Sala · PS5", "Cave · PS4", "Garagem · PS5", "Cozinha · PS5", string(R.string.hbstore_several_none)), disabled)
        press(Key.DirectionUp)
        for ((name, why) in says) {
            focusedOn(name)
            assertTrue(focused(), focused().endsWith(why))
            press(Key.DirectionDown)
        }
        assertEquals(string(R.string.hbstore_several_none), focused())
        press(Key.DirectionCenter)
        assertTrue("nothing to ask yet", (state.sheet!!.step as StoreStep.Several).over == null)
        press(Key.DirectionUp)
        focusedOn("Cozinha")
        // What it has arrives under the focus, which stays.
        several { s -> s.copy(rows = s.rows.map { if (it.unseen) it.copy(app = severalRows()[1].app) else it }) }
        focusedOn("Cozinha")
        press(Key.DirectionCenter)
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertEquals(listOf(ToggleableState.Off, ToggleableState.Off, ToggleableState.On, ToggleableState.On), ticks())
        repeat(2) { press(Key.DirectionDown) }
        assertEquals("Install on 2 consoles", focused())
        press(Key.DirectionCenter)
        assertEquals(string(R.string.consoles_add_cancel), focused())
        assertTrue(shown("Escritório, Cozinha: 9.4\u00A0MB from "))
        assertTrue(shown("Escritório: " + string(R.string.hbstore_several_unread)))
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("confirm"), calls)
        several { it.copy(over = null) }
        focusedOn("Cozinha") // where it was
    }

    @Test
    fun whenNoConsoleCanTakeItThePageSaysSo() {
        severalOn(severalRows().filter { it.source == null && !it.unseen })
        focusedOn("Sala")
        assertTrue(shown(string(R.string.hbstore_several_nowhere)))
        assertFalse(shown(string(R.string.hbstore_several_none)))
        repeat(3) { press(Key.DirectionDown) }
        assertEquals(string(R.string.sheet_close), focused())
    }

    /** Each row of one line becomes of two over the focus; then none can be chosen, and the button goes with the focus on it. */
    @Test
    fun whatArrivesNeitherHidesNorLosesTheFocus() {
        val all = severalRows()
        severalOn(all.map { SeveralRow(it.console) })
        repeat(6) { press(Key.DirectionDown) }
        focusedOn("Cozinha")
        fun bottom() = rule.onNode(isFocused()).fetchSemanticsNode().boundsInRoot.bottom
        several { s -> s.copy(rows = all.map { if (it.unseen) it else it.copy(app = all[0].app, why = null) }) }
        focusedOn("Cozinha")
        val foot = rule.onNode(hasText(string(R.string.hbstore_several_none))).fetchSemanticsNode().boundsInRoot.top
        assertTrue("${bottom()} over $foot", bottom() > 0 && bottom() < foot)
        press(Key.DirectionDown)
        assertEquals(string(R.string.hbstore_several_none), focused())
        several { s -> s.copy(rows = s.rows.map { it.copy(app = all[0].app) }) }
        focusedOn("Cozinha")
    }

    @Test
    fun whatGoesOnInSeveralConsolesIsStoppedInOneOrInAll() {
        val rows = severalRows().take(3)
        severalOn(rows.mapIndexed { i, one -> one.goes(waits = i > 0) })
        focusedOn("Sala")
        assertTrue(focused(), focused().endsWith(string(StoreStep.Stage.Sending.label) + " · 42%"))
        assertTrue(shown(string(R.string.hbstore_job_waits)))
        several { it.copy(over = StoreStep.Several.Stop(rows[1].console)) }
        assertEquals(string(R.string.hbstore_keep_installing), focused())
        press(Key.DirectionRight)
        assertEquals(string(R.string.hbstore_several_cancel_all), focused())
        press(Key.DirectionUp)
        assertEquals(string(R.string.hbstore_several_cancel_one, "Quarto"), focused())
        press(Key.DirectionCenter)
        assertEquals(listOf("here"), calls)
    }

    private fun SeveralRow.goes(waits: Boolean = false, replaced: Boolean = false, stoppable: Boolean = true) =
        copy(job = StoreJob.Running(console, "Loja de Exemplo", StoreStep.Stage.Sending, 42, 100, stoppable = stoppable, replaced = replaced, titleId = "PPSA99999", several = true), waits = waits)

    /** The button or line with the focus goes or changes its words while the person decides: OK and the arrows must still do something. */
    @Test
    fun whatArrivesUnderAQuestionLeavesTheFocusInIt() {
        val rows = severalRows()
        severalOn(rows)
        val two = listOf(rows[0].goes(), rows[1].goes(waits = true))
        val ended = rows[0].copy(job = StoreJob.Done(rows[0].console, "Loja de Exemplo", StoreOutcome(R.string.hbstore_installed_app), "PPSA99999", several = true))
        fun asked(question: StoreStep.Several, at: Key, on: String, then: List<SeveralRow>, next: String) {
            step(StoreStep.Several("Loja de Exemplo", "PPSA99999", rows))
            rule.waitForIdle()
            step(question)
            rule.waitForIdle()
            press(at)
            assertEquals(on, focused())
            step(question.copy(rows = then))
            assertEquals(next, focused())
        }
        val stop = StoreStep.Several("Loja de Exemplo", "PPSA99999", two, over = StoreStep.Several.Stop(rows[1].console))
        val keep = string(R.string.hbstore_keep_installing)
        asked(stop, Key.DirectionRight, string(R.string.hbstore_several_cancel_all), listOf(ended, two[1]), keep)
        asked(stop, Key.DirectionUp, string(R.string.hbstore_several_cancel_one, "Quarto"), listOf(ended, two[1]), keep)
        asked(stop, Key.DirectionUp, string(R.string.hbstore_several_cancel_one, "Quarto"), listOf(two[0], rows[1].goes(stoppable = false)), keep)
        val install = StoreStep.Several("Loja de Exemplo", "PPSA99999", rows, setOf(rows[1].console.id, rows[2].console.id), StoreStep.Several.Install)
        asked(install, Key.DirectionRight, "Install on 2 consoles", rows.map { if (it === rows[1]) it.copy(app = rows[0].app) else it }, string(R.string.consoles_add_cancel))
    }

    /** As with one console: stopped, the app is gone from there. */
    @Test
    fun theQuestionToStopSaysWhereTheInstalledVersionIsAlreadyGone() {
        val rows = severalRows()
        val two = listOf(rows[0].goes(replaced = true), rows[1].goes(waits = true))
        val gone = "Sala: " + string(R.string.hbstore_confirm_stop_removed)
        severalOn(two)
        several { it.copy(over = StoreStep.Several.Stop(rows[1].console)) }
        rule.waitForIdle()
        assertTrue(shown(gone))
        // Past stopping, it gets the new one.
        several { it.copy(rows = listOf(rows[0].goes(replaced = true, stoppable = false), two[1])) }
        rule.waitForIdle()
        assertFalse(shown(gone))
        // From its own sheet, over the line that has them all.
        state = StoreUiState(ps5Contents(), several = two, sheet = StoreSheet(step = StoreStep.ConfirmStop(two[0].job as StoreJob.Running, elsewhere = true)))
        rule.waitForIdle()
        assertTrue(shown(gone))
        state = state.copy(several = listOf(rows[0].goes(), two[1]))
        rule.waitForIdle()
        assertFalse(shown(gone))
    }

    @Test
    fun oneConfirmationSaysWhereNoInstallerAnswers() {
        val app = storeRows(emptyList(), listOf(examplePackage("LAPY00000", "Pacote", type = "Homebrew")), Installed(), isPs5 = false).single()
        val rows = severalRows().take(2).map { it.copy(app = app) }
        severalOn(listOf(rows[0], rows[1].copy(silent = true)))
        several { it.copy(chosen = rows.map { one -> one.console.id }.toSet(), over = StoreStep.Several.Install) }
        rule.waitForIdle()
        assertTrue(shown("Quarto: " + string(R.string.hbstore_several_silent)))
        assertFalse(shown("Sala: " + string(R.string.hbstore_several_silent)))
    }

    /** The console lists it with no version, and a folder can still go there: its own sheet says the same. */
    @Test
    fun anAppThatMayBeInstalledIsNotSaidNotToBe() {
        val app = storeRows(listOf(ExampleFolders[0]), listOf(examplePackage("PPSA99999", "Loja de Exemplo", type = "Homebrew")), Installed(packages = mapOf("PPSA99999" to "")), isPs5 = true).single()
        severalOn(listOf(severalRows()[0].copy(app = app)))
        focusedOn("Sala")
        assertTrue(focused(), focused().endsWith(string(R.string.hbstore_maybe_installed)))
    }

    /** With the page closed the Store's line says it, what needs the person first, and OK opens it again. */
    @Test
    fun theStoresLineSaysHowItGoesOnEachConsole() {
        val rows = severalRows()
        show(ps5Contents())
        state = state.copy(several = listOf(rows[1].copy(job = asks(StoreStep.Stage.Checking)), rows[2].copy(job = StoreJob.Done(rows[2].console, "Jogo de Exemplo", StoreOutcome(R.string.hbstore_installed_app)))))
        rule.waitForIdle()
        press(Key.DirectionUp)
        repeat(3) { if (!focused().startsWith("Jogo de Exemplo,  · ")) press(Key.DirectionUp) }
        assertEquals("Jogo de Exemplo,  · Quarto: " + string(R.string.activity_state_asking) + " · Sótão: " + string(R.string.activity_state_done), focused())
    }

    private fun asks(stage: StoreStep.Stage, title: String = "Jogo de Exemplo", noNews: Boolean = false) = StoreJob.Asks(
        Ps4, "Jogo de Exemplo", stage, listOf(OtherJob("3f9a1c07", ActivityJob("8f2b7d1e5a904c63", "store_app", "pc", "sending", title, percent = 42), noNews)), Told(), goOn = { true },
    )

    // The PC app's sentences, word for word, and the focus on what spoils nothing.
    @Test
    fun theQuestionAboutAnotherDeviceHasTheSafeAnswerFocused() {
        show(ps4Contents())
        step(StoreStep.ConfirmOther(asks(StoreStep.Stage.Checking)))
        assertEquals("Let it finish", focused())
        assertTrue(shown("The PC is working on «Jogo de Exemplo» on this console: installing from the Store, 42%. If you go on, one can spoil the other's work."))
        press(Key.DirectionRight)
        assertEquals("Install anyway", focused())
        step(StoreStep.ConfirmOther(asks(StoreStep.Stage.Checking, noNews = true))) // asked anew before the work was drawn
        assertEquals("Let it finish", focused())
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("confirm"), calls)
        for ((stage, action) in listOf(StoreStep.Stage.Removing to R.string.hbstore_remove, StoreStep.Stage.Deleting to R.string.accounts_delete)) {
            step(StoreStep.Details)
            rule.waitForIdle()
            step(StoreStep.ConfirmOther(asks(stage, noNews = true)))
            assertEquals(string(R.string.consoles_add_cancel), focused())
            assertTrue(shown("The PC was working on «Jogo de Exemplo» here and has given no news. It may have stopped halfway."))
            press(Key.DirectionRight)
            assertEquals(string(action), focused())
        }
    }

    @Test
    fun theQuestionSaysEachDeviceOnceAndCutsATitleThatWouldHideTheWarning() {
        val context = RuntimeEnvironment.getApplication()
        val hostile = "%1\$s \uD83C\uDFAE" + "\uD83C\uDFAE".repeat(115)
        val one = asks(StoreStep.Stage.Checking, hostile).others.single()
        val text = asks(StoreStep.Stage.Checking).copy(
            others = listOf(one.copy(device = "0000000a", noNews = true), one, one.copy(job = one.job.copy(id = "1", title = "DLC")), one.copy(device = "0000000b", job = one.job.copy(from = "phone-tv", percent = -1))),
            told = Told(unknown = true, newer = true, sending = "tv"),
        ).text(context).lines()
        assertEquals(5, text.size)
        assertTrue(text[0], text[0].startsWith("The PC is working on «%1\$s \uD83C\uDFAE") && "\uD83C\uDFAE…» on this console: installing from the Store, 42%." in text[0] && text[0].length < 200)
        assertTrue(text[1], text[1].startsWith("The phone, through the TV, is working on «") && "installing from the Store. If" in text[1])
        assertEquals(listOf("Another device has a newer version. What it is doing here cannot be shown.", "It is not possible to know whether another device is using this.", "Another TV is also sending to this console. It may be slower."), text.drop(2))
    }

    // A handed job may stay there for ever, and one that waits goes on only when its app is open: nobody is working on it now.
    @Test
    fun theQuestionDoesNotSayAtWorkOfAJobThatIsNot() {
        val context = RuntimeEnvironment.getApplication()
        val one = asks(StoreStep.Stage.Checking).others.single()
        fun said(state: String) = asks(StoreStep.Stage.Checking).copy(others = listOf(one.copy(job = one.job.copy(state = state)))).text(context)
        assertEquals("«Jogo de Exemplo» · from the PC. Handed to the console. It does not say when it ends.", said("handed"))
        assertEquals("«Jogo de Exemplo» · from the PC. Waiting from the PC: it goes on when OrbisLink is open there.", said("waiting"))
        assertEquals("«Jogo de Exemplo» · from the PC. Paused.", said("paused"))
        assertEquals("«Jogo de Exemplo» · from the PC. Waiting for an answer.", said("asking"))
        for (state in listOf("sending", "installing", "removing")) assertTrue(state, said(state).startsWith("The PC is working on"))
    }

    @Test
    fun whatIsToldOfTheOthersIsInTheSheetOfTheWork() {
        show(ps5Contents())
        step(StoreStep.Working(StoreJob.Running(Ps5, "Jogo de Exemplo", told = Told(unknown = true, sending = "pc"))))
        assertEquals(string(R.string.sheet_close), focused())
        assertTrue(shown(string(R.string.activity_cannot_know_others)))
        assertTrue(shown("The PC is also sending to this console. It may be slower."))
    }

    // It may be a while before that one ends, and nothing is being checked meanwhile.
    @Test
    fun aJobThatWaitsForAnotherConsolesSaysSo() {
        show(ps5Contents())
        state = state.copy(elsewhere = StoreJob.Running(Ps4, "Jogo de Exemplo", StoreStep.Stage.Installing))
        state = state.copy(waits = true)
        step(StoreStep.Working(StoreJob.Running(Ps5, "ferramenta", StoreStep.Stage.Removing))) // not begun, one of any kind can be given up
        assertEquals(string(R.string.sheet_close), focused())
        press(Key.DirectionRight)
        assertEquals(string(R.string.consoles_add_cancel), focused())
        press(Key.DirectionCenter)
        assertEquals(listOf("stop"), calls)
        assertTrue(shown(string(R.string.hbstore_elsewhere, "Jogo de Exemplo", "Bedroom PS4")))
        assertFalse(shown(string(R.string.hbstore_stage_removing)))
        state = state.copy(elsewhere = null, waits = false)
        rule.waitForIdle()
        assertTrue(shown(string(R.string.hbstore_stage_removing)))
        assertEquals(string(R.string.sheet_close), focused()) // Cancel went with the focus
    }

    // The page was closed and opened again since: it knows of no app, and the job does.
    @Test
    fun aStopSaysThatTheOldVersionIsGoneAlsoOnAPageOpenedAgain() {
        val scope = CoroutineScope(Dispatchers.Default)
        show(ps4Contents())
        for (replaces in listOf(true, false)) {
            val jobs = StoreJobs(scope, { _, _ -> true })
            jobs.start(Ps4, "Jogo de Exemplo") {
                if (replaces) it.at(StoreStep.Stage.Replacing, stoppable = false)
                it.at(StoreStep.Stage.Installing, 1, 10)
                while (true) { it.check(); Thread.sleep(5) }
                @Suppress("UNREACHABLE_CODE") StoreOutcome(R.string.hbstore_installed)
            }
            val running = runBlocking { withTimeout(5_000) { jobs.state.first { (it as? StoreJob.Running)?.stage == StoreStep.Stage.Installing } } } as StoreJob.Running
            step(StoreStep.ConfirmStop(running))
            rule.waitForIdle()
            assertEquals("$replaces", replaces, shown(string(R.string.hbstore_confirm_stop_removed)))
            jobs.cancel(Ps4)
        }
        scope.cancel()
    }

    // In both languages, at the page's top and in the sheet of a package, which app folders (and what is not for it) do not need.
    private fun silentInstaller(how: String) {
        show(ps5Contents())
        val message = string(StoreFailure.NoInstallerPs5.message)
        assertTrue(message, message.contains(how) && message.contains("9090"))
        assertFalse(shown(message))
        state = state.copy(isPs5 = true, silent = StoreFailure.NoInstallerPs5)
        assertTrue(shown(message))
        val rows = state.contents!!.rows
        val folder = rows.first { row -> row.sources.all { it.folder != null && it.installable } }
        val pkg = rows.first { row -> row.sources.any { it.pkg != null && it.installable } }
        for ((row, said) in listOf(folder to 1, pkg to 2)) {
            state = state.copy(sheet = StoreSheet(row, description = ""))
            rule.waitForIdle()
            assertEquals(row.name, said, rule.onAllNodesWithText(message, useUnmergedTree = true).fetchSemanticsNodes().size)
        }
        state = state.copy(sheet = null)
        repeat(3) { if (focused() != string(R.string.payloads_retry)) press(Key.DirectionUp) }
        press(Key.DirectionCenter)
        assertEquals("read", calls.last())
        state = state.copy(reading = true)
        assertFalse(shown(message))
        assertEquals(string(R.string.hbstore_filter_all), focused()) // back on the filter it came from
    }

    @Test fun aSilentInstallerIsSaidWithHowToTurnItOn() = silentInstaller("does not answer")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun aSilentInstallerIsSaidWithHowToTurnItOnPt() = silentInstaller("não responde")

    @Test
    fun upFromTheFirstRowGoesToTheChosenFilterAndAFilterWithNothingKeepsIt() {
        show(ps4Contents())
        press(Key.DirectionUp)
        assertEquals(string(R.string.hbstore_filter_all), focused())
        val filters = mutableListOf(focused())
        repeat(9) { press(Key.DirectionRight); if (focused() != filters.last()) filters += focused() }
        val names = listOf(R.string.hbstore_kind_emulator, R.string.hbstore_kind_game, R.string.hbstore_kind_media, R.string.hbstore_kind_theme, R.string.hbstore_kind_tool, R.string.hbstore_filter_installed, R.string.hbstore_filter_updates)
        assertEquals(listOf(string(R.string.hbstore_filter_all), "PS4") + names.map { string(it) }, filters)

        press(Key.DirectionCenter) // Updates
        assertEquals(string(R.string.hbstore_filter_updates), focused())
        assertFalse(shown("Leitor de Exemplo"))
        press(Key.DirectionDown)
        focusedOn("Jogo de Exemplo")
        press(Key.DirectionUp)
        assertEquals(string(R.string.hbstore_filter_updates), focused())
        press(Key.DirectionDown)
        state = state.copy(contents = ps4Contents(Installed(packages = mapOf("LAPY00000" to "1.2")))) // updated
        assertTrue(shown(string(R.string.hbstore_empty_filter)))
        assertEquals(string(R.string.hbstore_filter_updates), focused())
    }

    // Narrower than a TV: the tests' letters are, too.
    @Test
    @Config(qualifiers = "pt-rPT-w280dp-h540dp-port-television-xhdpi")
    fun filtersThatDoNotFitOnOneLineGoOnTheNextWholeAndWithinReach() {
        show(ps4Contents())
        val names = listOf(string(R.string.hbstore_filter_all), "PS4") +
            listOf(R.string.hbstore_kind_emulator, R.string.hbstore_kind_game, R.string.hbstore_kind_media, R.string.hbstore_kind_theme, R.string.hbstore_kind_tool, R.string.hbstore_filter_installed, R.string.hbstore_filter_updates).map { string(it) }
        val chips = names.map { rule.onAllNodesWithText(it).fetchSemanticsNodes().first() }
        chips.forEach { assertEquals(it.size.width.toFloat(), it.boundsInRoot.width, 0.5f) }
        assertTrue(chips.last().positionInRoot.y > chips.first().positionInRoot.y)

        press(Key.DirectionUp)
        assertEquals(string(R.string.hbstore_filter_all), focused())
        val seen = mutableListOf(focused())
        repeat(4) { press(Key.DirectionRight); seen += focused() }
        press(Key.DirectionDown)
        repeat(3) { press(Key.DirectionLeft) }
        seen += focused()
        repeat(3) { press(Key.DirectionRight); seen += focused() }
        assertEquals(names, seen)
        press(Key.DirectionDown)
        focusedOn("Leitor de Exemplo")
    }

    // Two lines of them and a notice left the first card less room than it takes; at either end the focused one grows.
    private fun filtersAreOneLineAtLarge() {
        state = StoreUiState(ps4Contents())
        rule.setContent { OrbisLinkTvTheme(UiSize.Large) { StoreScreen("Sala PS4", state, events, onDone = {}) } }
        press(Key.DirectionUp)
        val names = listOf(string(R.string.hbstore_filter_all), "PS4", string(R.string.hbstore_kind_emulator), string(R.string.hbstore_kind_game), string(R.string.hbstore_filter_updates))
        fun chip(name: String) = rule.onAllNodesWithText(name).fetchSemanticsNodes().first()
        names.forEach { assertEquals(it, chip("PS4").positionInRoot.y, chip(it).positionInRoot.y, chip("PS4").size.height / 2f) } // the focused one is a little higher
        val line = rule.onNodeWithText(string(R.string.hbstore_title, "Sala PS4")).fetchSemanticsNode().positionInRoot.x
        assertTrue(chip(names.first()).positionInRoot.x > line)
        repeat(9) { press(Key.DirectionRight) }
        assertEquals(names.last(), focused())
        rule.onNode(isFocused()).assertIsDisplayed()
        assertTrue(chip(names.last()).let { it.positionInRoot.x + it.size.width } < rule.onRoot().fetchSemanticsNode().size.width)
    }

    @Test
    @Config(qualifiers = "w280dp-h540dp-port-television-xhdpi")
    fun theFiltersAreOneLineThatScrollsAtLarge() = filtersAreOneLineAtLarge()

    @Test
    @Config(qualifiers = "w280dp-h540dp-port-television-xhdpi")
    fun theFiltersAreOneLineThatScrollsAtLargeWithLargerText() {
        RuntimeEnvironment.setFontScale(1.15f)
        filtersAreOneLineAtLarge()
    }

    // Each on a line of its own, they left the first card less room than it takes at Large.
    @Test
    fun aStoreAndTheConsoleThatWereNotReadAreSaidInOneLine() {
        val silent = StoreException(StoreFailure.CatalogueSilent)
        show(ps5Contents(catalogue = failed(StoreFailure.CatalogueSilent)))
        for ((contents, stores) in listOf(
            state.contents!! to "prosperostore.net",
            ps5Contents(catalogue = failed(StoreFailure.CatalogueSignature)) to "prosperostore.net",
            ps5Contents(StoreList(ExamplePs5Packages, offline = true, error = silent), StoreList(ExampleFolders, offline = true, error = silent)) to "prosperostore.net, PKG-Zone",
        )) {
            state = StoreUiState(contents, error = StoreException(StoreFailure.ConsoleLost))
            rule.waitForIdle()
            assertTrue(shown(string(R.string.hbstore_neither_read_again, stores)))
            assertEquals(1, rule.onAllNodesWithText("prosperostore.net", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
            assertFalse(shown(string(R.string.hbstore_not_read_again)))
        }
        state = state.copy(error = null)
        assertFalse(shown(string(R.string.hbstore_neither_read_again, "prosperostore.net, PKG-Zone")))
        assertTrue(shown("PKG-Zone") && shown("prosperostore.net"))
    }

    // The same with both stores and the console read: one line at Large, each store's own reason where there is room.
    @Test
    fun bothStoresWithANoticeAreSaidInOneLineAtLarge() {
        val hash = StoreException(StoreFailure.PackagesHash)
        val signature = StoreException(StoreFailure.CatalogueSignature)
        val packages = StoreList(ExamplePs5Packages, offline = true, error = hash)
        val both = string(R.string.hbstore_no_new_lists, "PKG-Zone", "prosperostore.net")
        fun notices() = rule.onAllNodesWithText("prosperostore.net", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size +
            rule.onAllNodesWithText("PKG-Zone", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size
        var size by mutableStateOf(UiSize.Large)
        state = StoreUiState(ps5Contents())
        rule.setContent { OrbisLinkTvTheme(size) { StoreScreen("Quarto PS5", state, events, onDone = {}) } }
        for (contents in listOf(
            ps5Contents(packages, failed(StoreFailure.CatalogueSignature)),
            ps5Contents(packages, StoreList(ExampleFolders, offline = true, error = signature)),
            ps5Contents(packages.copy(error = StoreException(StoreFailure.PackagesSilent)), failed(StoreFailure.CatalogueUnreadable)),
        )) {
            size = UiSize.Large
            state = StoreUiState(contents)
            rule.waitForIdle()
            assertTrue(shown(both))
            assertEquals(2, notices()) // the one line names both
            state = StoreUiState(contents, reading = true)
            rule.waitForIdle()
            assertTrue(shown(string(R.string.hbstore_reading)))
            assertEquals(0, notices())
            size = UiSize.Medium
            state = StoreUiState(contents)
            rule.waitForIdle()
            assertFalse(shown(both))
            assertEquals(2, notices())
        }
        // One store alone keeps its own reason at Large.
        size = UiSize.Large
        state = StoreUiState(ps5Contents(catalogue = failed(StoreFailure.CatalogueSignature)))
        rule.waitForIdle()
        assertTrue(shown(string(R.string.hbstore_source_refused, "prosperostore.net")))
    }

    @Test
    fun everyStateWithoutAListHasItsWordsAndAFocusedControl() {
        show(null)
        assertTrue(shown(string(R.string.hbstore_reading)))
        assertEquals(string(R.string.payloads_back), focused())

        state = state.copy(contents = ps4Contents(packages = StoreList(emptyList())))
        assertTrue(shown(string(R.string.hbstore_empty)))
        assertEquals(string(R.string.payloads_back), focused())

        state = state.copy(contents = ps4Contents(packages = failed(StoreFailure.PackagesSilent), catalogue = failed(StoreFailure.CatalogueSilent)))
        assertTrue(shown(string(R.string.hbstore_unreachable)))
        assertEquals(string(R.string.payloads_retry), focused())
        press(Key.DirectionCenter)
        assertEquals("read", calls.last())

        state = state.copy(contents = ps5Contents(catalogue = failed(StoreFailure.CatalogueSignature)))
        assertTrue(shown(string(R.string.hbstore_source_refused, "prosperostore.net")))
        focusedOn("Jogo de Exemplo")

        state = state.copy(contents = ps4Contents(packages = StoreList(ExamplePackages, offline = true, error = StoreException(StoreFailure.PackagesSilent), keptAt = 1_700_000_000_000)))
        assertFalse(shown(string(R.string.hbstore_hint)))
        assertTrue(shown("PKG-Zone") && shown("2023"))
    }

    // A job nobody can stop, met on the way in and closed before the list is read.
    @Test
    fun aSheetClosedOverAPageWithoutAListLeavesItsButtonFocused() {
        state = StoreUiState(sheet = StoreSheet(step = StoreStep.Working(StoreJob.Running(Ps4, "Jogo de Exemplo", StoreStep.Stage.Removing))))
        rule.setContent { OrbisLinkTvTheme { StoreScreen("Sala PS4", state, events, onDone = {}) } }
        for ((page, button) in listOf(
            StoreUiState() to R.string.payloads_back,
            StoreUiState(ps4Contents(packages = StoreList(emptyList()))) to R.string.payloads_back,
            StoreUiState(ps4Contents(packages = failed(StoreFailure.PackagesSilent))) to R.string.payloads_retry,
            StoreUiState(error = StoreException(StoreFailure.ConsoleLost)) to R.string.payloads_retry,
        )) {
            state = page.copy(sheet = StoreSheet(step = StoreStep.Working(StoreJob.Running(Ps4, "Jogo de Exemplo", StoreStep.Stage.Removing))))
            assertEquals(string(R.string.sheet_close), focused())
            press(Key.DirectionCenter)
            assertEquals(string(button), focused())
        }
    }

    @Test
    fun aListThatCouldNotBeReadAgainSaysSo() {
        show(ps4Contents())
        assertFalse(shown(string(R.string.hbstore_not_read_again)))
        state = state.copy(error = StoreException(StoreFailure.ConsoleLost))
        assertTrue(shown(string(R.string.hbstore_not_read_again)))
        focusedOn("Jogo de Exemplo")
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        val filter = focused()
        press(Key.DirectionUp)
        assertEquals(string(R.string.payloads_retry), focused())
        press(Key.DirectionCenter)
        assertEquals("read", calls.last())
        state = state.copy(error = null)
        assertEquals(filter, focused())
    }

    // The error's line takes the hint's place, and the reading's own says that the press was heard.
    @Test
    fun theQuietLineGivesWayToTheErrorAndSaysWhenTheListIsReadAgain() {
        show(ps4Contents())
        assertTrue(shown(string(R.string.hbstore_hint)))
        state = state.copy(error = StoreException(StoreFailure.ConsoleLost))
        assertFalse(shown(string(R.string.hbstore_hint)))
        state = state.copy(error = null, reading = true)
        assertTrue(shown(string(R.string.hbstore_reading)))
        assertFalse(shown(string(R.string.hbstore_hint)))
        focusedOn("Jogo de Exemplo")
    }

    // As the PC's own two, in words that the PC's rows go by: what runs on it, installed or not.
    @Test
    fun aConsolesOwnFilterShowsOnlyWhatRunsOnIt() {
        val packages = StoreList(listOf(examplePackage("LAPY00001", "Leitor de Exemplo"), examplePackage("PPSA99995", "Bola de Exemplo", firmware = "ps5_supported")))
        show(ps4Contents(packages = packages))
        assertTrue(shown("Bola de Exemplo"))
        fun choose(name: String) { press(Key.DirectionUp); press(Key.DirectionRight); assertEquals(name, focused()); press(Key.DirectionCenter) }
        choose("PS4")
        assertTrue(shown("Leitor de Exemplo"))
        assertFalse(shown("Bola de Exemplo"))
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        state = state.copy(contents = ps5Contents(packages), isPs5 = true)
        rule.waitForIdle()
        choose("PS5")
        assertFalse(shown("Leitor de Exemplo"))
        assertTrue(shown("Bola de Exemplo"))
        assertTrue(shown("Mapa de Exemplo")) // the catalogue's are all for it
    }

    // PKG-Zone writes its sizes with a dot, and the catalogue's are formatted here: one page, one way.
    @Test
    @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun aSizeIsWrittenAsTheViewersLanguageDoes() {
        show(ps4Contents(packages = StoreList(listOf(examplePackage("LAPY00005", "Jogo de Exemplo", size = "4.2 MB")))))
        assertTrue(shown("4,2\u00A0MB"))
        press(Key.DirectionCenter)
        assertFalse(shown("4.2"))
    }

    // The last installed app is gone once the console is read again, and with it the filter the user had just reached.
    @Test
    fun aFilterThatGoesWhileFocusedLeavesTheFocusOnTheChosenOne() {
        show(ps4Contents())
        press(Key.DirectionUp)
        repeat(7) { press(Key.DirectionRight) }
        assertEquals(string(R.string.hbstore_filter_installed), focused())
        state = state.copy(contents = ps4Contents(Installed()))
        assertEquals(string(R.string.hbstore_filter_all), focused())
    }

    // The end of a job closed while it ran brings its sheet back wherever the user is by then.
    @Test
    fun aSheetThatCameOverAFilterGivesTheFocusBackToIt() {
        show(ps4Contents())
        press(Key.DirectionUp)
        repeat(2) { press(Key.DirectionRight) }
        val filter = focused()
        assertEquals(string(R.string.hbstore_kind_emulator), filter)
        state = state.copy(sheet = StoreSheet(step = StoreStep.Done("Jogo de Exemplo", StoreOutcome(R.string.hbstore_removed_app))))
        assertEquals(string(R.string.sheet_close), focused())
        press(Key.DirectionCenter)
        assertEquals(filter, focused())
    }

    // 60 apps at a height that leaves the list's first line in view cut, and with a remote: a focus lost then falls on it.
    private fun showSixtyCut() {
        state = StoreUiState(ps4Contents(packages = StoreList((10..69).map { examplePackage("LAPY000$it", "Exemplo $it") })))
        rule.setContent { OrbisLinkTvTheme { Box(Modifier.padding(top = 140.dp)) { StoreScreen("Sala PS4", state, events, onDone = {}) } } }
        rule.waitForIdle()
        rule.runOnUiThread {
            val decor = rule.activity.window.decorView
            val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
            attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
            rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).requestFocus()
        }
    }

    // Read again after a job, far down the list: the other store's silence is said where the user is looking.
    @Test
    fun aStoreThatDoesNotAnswerIsSaidInViewWhereverTheListIs() {
        showSixtyCut()
        repeat(6) { press(Key.DirectionDown) }
        state = state.copy(contents = state.contents!!.copy(catalogue = failed(StoreFailure.CatalogueSilent)))
        rule.onNodeWithText(string(R.string.hbstore_source_silent, "prosperostore.net"), useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun theListStaysStillUnderASheetThatChangesStep() {
        showSixtyCut()
        val cards = {
            rule.onAllNodesWithText("Exemplo ", substring = true, useUnmergedTree = true).fetchSemanticsNodes()
                .associate { it.config[SemanticsProperties.Text].joinToString() to it.positionInRoot }.filterKeys { it.startsWith("Exemplo ") }
        }
        for (row in 1..6) {
            press(Key.DirectionDown)
            val name = focused().substringBefore(",")
            val before = cards() - name // it grows with the focus, and the sheet's title is its name too
            press(Key.DirectionCenter)
            rule.runOnUiThread { step(StoreStep.ConfirmRemove) }
            assertEquals(string(R.string.consoles_add_cancel), focused())
            rule.runOnUiThread { step(StoreStep.Details) }
            assertEquals(string(R.string.hbstore_install), focused())
            val after = cards() // a line just off the screen may be gone by now
            assertTrue(after.keys.intersect(before.keys).size > 6)
            assertEquals("row $row", before.filterKeys { it in after }, after.filterKeys { it in before })
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            focusedOn(name)
        }
    }

    // The focus falls for a moment on the first card, which scrolls the list to its top: against the scroll to the card.
    @Test
    fun anotherScrollOfTheListDoesNotKeepTheFocusFromItsCard() {
        showSixtyCut()
        repeat(3) { press(Key.DirectionDown) }
        val name = focused().substringBefore(",")
        val contents = state.contents!!
        val (moved, rest) = contents.rows.partition { it.name == name }
        state = state.copy(contents = contents.copy(rows = rest + moved))
        focusedOn(name)
        rule.onNode(isFocused()).assertIsDisplayed()
    }

    @Test
    fun aListReadAgainInAnotherOrderKeepsTheFocusOnItsCard() {
        val apps = (10..69).map { examplePackage("LAPY000$it", "Exemplo $it") }
        show(ps4Contents(packages = StoreList(apps)))
        press(Key.DirectionRight)
        focusedOn("Exemplo 11")
        val contents = state.contents!!
        state = state.copy(contents = contents.copy(rows = contents.rows.filter { it.name != "Exemplo 11" } + contents.rows[1]))
        focusedOn("Exemplo 11")
        rule.onNode(isFocused()).assertIsDisplayed()
        state = state.copy(contents = contents) // and back near the top
        focusedOn("Exemplo 11")
        rule.onNode(isFocused()).assertIsDisplayed()
    }

    @Test
    fun confirmationsStartOnTheSafeAnswerAndSayWhenTheOldVersionGoes() {
        show(ps4Contents())
        press(Key.DirectionCenter)
        assertEquals(string(R.string.hbstore_update), focused())
        press(Key.DirectionCenter)
        assertEquals(string(R.string.consoles_add_cancel), focused())
        assertTrue(shown(string(R.string.hbstore_confirm_update, "Jogo de Exemplo", "1.2")))
        assertTrue(shown(string(R.string.hbstore_confirm_replace_explain)))

        step(StoreStep.ConfirmStop(StoreJob.Running(Ps4, "Jogo de Exemplo", StoreStep.Stage.Installing, replaced = true)))
        assertEquals(string(R.string.hbstore_keep_installing), focused())
        assertTrue(shown(string(R.string.hbstore_confirm_stop_removed)))
        step(StoreStep.Failed("Jogo de Exemplo", StoreException(StoreFailure.NoSpace, oldRemoved = true), canRetry = true))
        assertEquals(string(R.string.payloads_retry), focused())
        assertTrue(shown(string(R.string.hbstore_old_removed)))
        step(StoreStep.Done("Jogo de Exemplo", StoreOutcome(R.string.hbstore_installed_app, left = listOf("/data/orbislink/previous/PPSA99999/save.dat"))))
        assertEquals(string(R.string.sheet_close), focused())
        assertTrue(shown("/data/orbislink/previous/PPSA99999/save.dat"))
    }

    // The console holds one app per ID: over an installed one that may be the other, the question says so and is no update.
    @Test
    fun anAppThatSharesItsIdAsksBeforeItTakesAnotherOnesPlace() {
        val app = exampleFolder("PPSA99999", "Loja de Exemplo", "1.3", contentVersion = "01.000.001", sharesId = true)
        for ((contents, warned) in listOf(
            ps5Contents(catalogue = StoreList(listOf(app))) to true, // PPSA99999 is installed
            ps5Contents(catalogue = StoreList(listOf(app.copy(sharesId = false)))) to false,
            ps5Contents(catalogue = StoreList(listOf(app.copy(titleId = "PPSA99998")))) to false,
        )) {
            if (state.contents == null) show(contents) else state = StoreUiState(contents)
            val row = contents.rows.first { it.name == "Loja de Exemplo" }
            state = state.copy(sheet = StoreSheet(row, StoreStep.ConfirmInstall(row.sources.first { it.folder != null })))
            assertEquals(string(R.string.consoles_add_cancel), focused())
            assertEquals(warned, shown(string(R.string.hbstore_confirm_shared_id, "PPSA99999")))
            assertEquals(warned || row.installedAs == null, shown(string(R.string.hbstore_confirm_install, row.name)))
            assertEquals(row.installedAs == InstalledAs.Folder, shown(string(R.string.hbstore_confirm_close_first)))
        }
        // The other one's version is higher: this one is offered all the same, and nothing says that the console has a newer one.
        val row = storeRows(listOf(app), emptyList(), Installed(folders = mapOf("PPSA99999" to "02.000.000")), isPs5 = true).single()
        state = state.copy(sheet = StoreSheet(row, description = ""))
        assertEquals(string(R.string.hbstore_install), focused())
        assertFalse(shown(string(R.string.hbstore_error_newer_installed, row.name)))
    }

    // The files the message speaks of come back with an install of the version that is there: only then is that one offered.
    @Test
    fun anUpdateThatWasCutIsSaidAndItsVersionOfferedAsAnInstall() {
        fun row(cut: Set<String>) = storeRows(ExampleFolders, emptyList(), Installed(folders = mapOf("PPSA99999" to "01.000.001"), cutUpdates = cut), isPs5 = true).first { it.titleId == "PPSA99999" }
        show(ps5Contents())
        val said = string(R.string.hbstore_error_update_cut, "Loja de Exemplo", "/data/orbislink/previous")
        state = state.copy(sheet = StoreSheet(row(setOf("PPSA99999")), description = ""))
        assertEquals(string(R.string.hbstore_install), focused())
        assertTrue(shown(said))
        press(Key.DirectionCenter)
        assertTrue(shown(string(R.string.hbstore_confirm_install, "Loja de Exemplo")) && shown(string(R.string.hbstore_confirm_close_first)))
        // Under the open sheet the files came back: the button goes, and the focus is not lost with it.
        step(StoreStep.Details)
        assertEquals(string(R.string.hbstore_install), focused())
        state = state.copy(sheet = StoreSheet(row(emptySet()), description = ""))
        assertEquals(string(R.string.sheet_close), focused())
        assertFalse(shown(said))
    }

    // A quiet line between the table and Remove: never the first focus, and only for the very version that is there.
    @Test
    fun aRepairIsALineUnderTheTableOfAnAppThatIsThere() {
        fun row(there: String, app: CatalogueApp = ExampleFolders[0], cut: Set<String> = emptySet()) = storeRows(listOf(app), emptyList(), Installed(folders = mapOf("PPSA99999" to there), cutUpdates = cut), isPs5 = true).single()
        fun offered() = rule.onAllNodesWithText(string(R.string.hbstore_repair)).fetchSemanticsNodes().isNotEmpty()
        show(ps5Contents())
        state = state.copy(sheet = StoreSheet(row("01.000.001"), description = ""))
        assertEquals(string(R.string.sheet_close), focused())
        press(Key.DirectionUp)
        assertEquals(string(R.string.hbstore_remove), focused())
        press(Key.DirectionUp)
        assertEquals(string(R.string.hbstore_repair), focused())
        press(Key.DirectionCenter)
        assertEquals(listOf("repair"), calls)
        for (other in listOf(row("01.000.000"), row("01.000.002"), row(""), row("01.000.001", cut = setOf("PPSA99999")), row("01.000.001", ExampleFolders[0].copy(sharesId = true)))) {
            state = state.copy(sheet = StoreSheet(other, description = ""))
            rule.waitForIdle()
            assertFalse("$other", offered())
        }
        state = state.copy(sheet = StoreSheet(row("01.000.001"), description = ""))
        rule.waitForIdle()
        assertTrue(offered())
        state = state.copy(elsewhere = StoreJob.Running(Ps4, "Jogo de Exemplo", StoreStep.Stage.Looking))
        rule.waitForIdle()
        assertTrue(offered())
        assertTrue(shown(string(R.string.hbstore_elsewhere_repairing, "Jogo de Exemplo", "Bedroom PS4")))
        // Also while it sends, a repair is not called an install.
        step(StoreStep.ConfirmStop(StoreJob.Running(Ps4, "Loja de Exemplo", StoreStep.Stage.Looking).copy(stage = StoreStep.Stage.Sending)))
        assertEquals(string(R.string.hbstore_keep_repairing), focused())
        assertTrue(shown(string(R.string.hbstore_confirm_stop_repair, "Loja de Exemplo")))
        assertFalse(shown(string(R.string.hbstore_confirm_stop, "Loja de Exemplo")))
    }

    // Regression: a look's drawing was cut by the sheet's foot under the sentence of a job that waits for another console's.
    @Test
    fun aJobThatOnlyWaitsForAnotherConsolesHasNothingDrawnThatMoves() {
        show(ps5Contents())
        val moving = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        state = state.copy(elsewhere = StoreJob.Running(Ps4, "Jogo de Exemplo", StoreStep.Stage.Installing))
        step(StoreStep.Working(StoreJob.Running(Ps5, "Loja de Exemplo", StoreStep.Stage.Looking)))
        rule.waitForIdle()
        assertTrue(shown(string(R.string.hbstore_elsewhere_waits)))
        assertEquals(string(R.string.sheet_close), focused())
        assertEquals(0, rule.onAllNodes(moving).fetchSemanticsNodes().size)
        state = state.copy(elsewhere = null)
        rule.waitForIdle()
        assertEquals(1, rule.onAllNodes(moving).fetchSemanticsNodes().size)
    }

    // Stop goes with the focus on it: the remote must still have something to press.
    @Test
    fun theFocusIsOnCloseOnceAJobCanNoLongerBeStopped() {
        show(ps5Contents())
        val job = StoreJob.Running(Ps5, "Loja de Exemplo", StoreStep.Stage.Looking)
        for (last in listOf(job.copy(stage = StoreStep.Stage.Repairing, stoppable = false), job.copy(cancelling = true))) {
            step(StoreStep.Working(job))
            assertEquals(string(R.string.sheet_close), focused())
            press(Key.DirectionRight)
            assertEquals(string(R.string.hbstore_stop), focused())
            step(StoreStep.Working(last))
            assertEquals(string(R.string.sheet_close), focused())
            assertEquals(0, rule.onAllNodesWithText(string(R.string.hbstore_stop)).fetchSemanticsNodes().size)
        }
    }

    @Test
    fun aStopSpeaksOfADownloadOnlyOnceThereIsOne() {
        show(ps5Contents())
        val job = StoreJob.Running(Ps5, "Loja de Exemplo", StoreStep.Stage.Looking)
        for (stage in listOf(StoreStep.Stage.Looking, StoreStep.Stage.Checking, StoreStep.Stage.Sending, StoreStep.Stage.Installing)) {
            step(StoreStep.ConfirmStop(job.copy(stage = stage)))
            assertEquals("$stage", stage == StoreStep.Stage.Sending || stage == StoreStep.Stage.Installing, shown(string(R.string.hbstore_confirm_stop_explain)))
        }
    }

    // Under a text longer than the sheet: one press of OK there starts work, so what has the focus is always in view.
    private fun linesUnderALongText() {
        RuntimeEnvironment.setFontScale(1.3f)
        fun row(cut: Set<String> = emptySet(), folders: Map<String, String> = mapOf("PPSA99999" to "01.000.001")) =
            storeRows(ExampleFolders.take(1), listOf(examplePackage("PPSA99999", "Loja de Exemplo", "1.2", firmware = "ps5")), Installed(folders = folders, cutUpdates = cut), isPs5 = true).single()
        state = StoreUiState(ps5Contents())
        rule.setContent { OrbisLinkTvTheme(UiSize.Large) { StoreScreen("Sala PS5", state, events, onDone = {}) } }
        val close = string(R.string.sheet_close)
        val install = string(R.string.hbstore_install)
        val remove = string(R.string.hbstore_remove)
        fun up(button: String) {
            press(Key.DirectionUp)
            assertEquals(button, focused())
            val node = rule.onNode(isFocused()).fetchSemanticsNode()
            assertEquals("$button in view", node.size.height.toFloat(), node.boundsInRoot.height, 1f)
        }
        for ((shown, first, lines) in listOf(
            Triple(row(), close, listOf(remove, string(R.string.hbstore_repair))),
            Triple(row(cut = setOf("PPSA99999")), install, listOf(remove)),
            Triple(row(folders = emptyMap()), string(R.string.hbstore_install_from, "prosperostore.net"), listOf(string(R.string.hbstore_install_from, "PKG-Zone"))),
        )) {
            state = state.copy(sheet = StoreSheet(shown, description = "Uma pasta de app inventada, com palavras para ocupar o lugar de uma descrição verdadeira. ".repeat(4)))
            assertEquals(first, focused())
            for (down in listOf(0, 3)) {
                repeat(down) { press(Key.DirectionDown) }
                assertEquals(first, focused())
                lines.forEach { up(it) }
                up(first) // no line above: the text's start, and the focus on what stays in view
                assertTrue("${titleTop("Loja de Exemplo")}", titleTop("Loja de Exemplo") > 0)
            }
            press(Key.DirectionRight)
            press(Key.DirectionUp)
            assertEquals(lines.first(), focused())
        }
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    @Config(qualifiers = "w960dp-h270dp-land-television-xhdpi")
    fun theLinesUnderALongTextAreReachedAndSeen() = linesUnderALongText()

    @Test
    @Config(qualifiers = "pt-rPT-w960dp-h270dp-land-television-xhdpi")
    fun theLinesUnderALongTextAreReachedAndSeenInPortuguese() = linesUnderALongText()

    // Near the text's top there is nothing to leave: the line stays whole while the text above it comes back.
    @Test
    fun aLineThatStaysInViewKeepsTheFocusWhileTheTextScrolls() {
        val foot = FocusRequester()
        rule.setContent { OrbisLinkTvTheme { SideSheet {
            LaunchedEffect(Unit) { foot.requestFocus() }
            Text("Início")
            Text("Texto\n".repeat(8))
            SheetButton("Linha", {})
            Text("Texto\n".repeat(60))
            listOf(SheetAction("Fechar", foot) {})
        } } }
        press(Key.DirectionDown)
        assertEquals("Fechar", focused())
        press(Key.DirectionUp)
        assertEquals("Linha", focused())
        assertTrue("${titleTop("Início")}", titleTop("Início") < 0)
        press(Key.DirectionUp)
        assertEquals("Linha", focused())
        assertTrue("${titleTop("Início")}", titleTop("Início") > 0)
        rule.onNode(isFocused()).assertIsDisplayed()
    }

    // Its line and a store's own left the first card less room than it takes at Large.
    @Test
    fun aJobOnAnotherConsoleGivesWayToAStoresNoticeAtLarge() {
        var size by mutableStateOf(UiSize.Large)
        val elsewhere = StoreJob.Running(Ps4, "Jogo de Exemplo", StoreStep.Stage.Installing)
        val line = string(R.string.hbstore_elsewhere, "Jogo de Exemplo", "Bedroom PS4")
        val silent = StoreException(StoreFailure.PackagesSilent)
        val kept = StoreList(ExamplePs5Packages, offline = true, error = silent, keptAt = 1_700_000_000_000)
        state = StoreUiState(ps5Contents(), elsewhere = elsewhere)
        rule.setContent { OrbisLinkTvTheme(size) { StoreScreen("Quarto PS5", state, events, onDone = {}) } }
        val refused = string(R.string.hbstore_source_refused, "prosperostore.net")
        for ((contents, notice) in listOf(
            ps5Contents(catalogue = failed(StoreFailure.CatalogueSignature)) to refused,
            ps5Contents(kept, StoreList(ExampleFolders, offline = true, error = silent)) to string(R.string.hbstore_no_new_lists, "PKG-Zone", "prosperostore.net"),
            ps5Contents(kept) to null, // the quiet line's place is the job's
            ps5Contents() to null,
        )) {
            size = UiSize.Large
            state = state.copy(contents = contents)
            rule.waitForIdle()
            assertEquals(notice == null, shown(line))
            notice?.let { assertTrue(shown(it)) }
            size = UiSize.Medium
            rule.waitForIdle()
            assertTrue(shown(line))
        }
        // Nothing of a store is said while it is read, or while the installer is silent: then the job is.
        size = UiSize.Large
        for (page in listOf(state.copy(reading = true), state.copy(silent = StoreFailure.NoInstallerPs5))) {
            state = page.copy(contents = ps5Contents(catalogue = failed(StoreFailure.CatalogueSignature)))
            rule.waitForIdle()
            assertFalse(shown(refused))
            assertTrue(shown(line))
        }
    }

    /** Where the sheet's title is, above its top when the sheet has scrolled past it; the page's card has the name too. */
    private fun titleTop(name: String) = rule.onAllNodesWithText(name).fetchSemanticsNodes().last().positionInRoot.y

    /** Why a deletion stopped, before and after the new version went in, at the largest interface size and system text. */
    private fun deletionStopped() {
        RuntimeEnvironment.setFontScale(1.3f)
        val stop = StoreException(StoreFailure.DeleteUnsure, "/data/orbislink/staging/PPSA99999/savedata/profile1", deleted = true)
        state = StoreUiState(ps5Contents())
        rule.setContent { OrbisLinkTvTheme(UiSize.Large) { StoreScreen("Sala PS5", state, events, onDone = {}) } }
        val done = StoreOutcome(R.string.hbstore_installed_app_closed, left = (1..5).map { "/data/orbislink/previous/PPSA99999-$it" }, copies = (1..7).map { "PPSA99999-$it" })
        val refused = string(R.string.hbstore_part_deleted, "Loja de Exemplo") + " " + string(R.string.hbstore_error_delete_unsure, "", "staging/PPSA99999/savedata/profile1")
        val copies = string(R.string.hbstore_copies_kept, "/data/orbislink/previous", (1..5).joinToString(", ") { "PPSA99999-$it" } + " (+2)")
        for ((step, button, end) in listOf(
            Triple(StoreStep.Failed("Loja de Exemplo", stop, canRetry = true), R.string.payloads_retry, refused),
            Triple(StoreStep.Done("Loja de Exemplo", done), R.string.sheet_close, copies),
        )) {
            step(step)
            assertEquals(string(button), focused())
            rule.onNode(isFocused()).assertIsDisplayed()
            val text = rule.onAllNodesWithText(end, substring = true, useUnmergedTree = true)[0]
            val layouts = mutableListOf<TextLayoutResult>()
            text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse(layouts.single().hasVisualOverflow)
            assertTrue(layouts.single().layoutInput.text.endsWith(end))
            assertTrue("it opens at its top", titleTop("Loja de Exemplo") > 0)
            repeat(2) { press(Key.DirectionDown) }
            if (step is StoreStep.Done) assertTrue("longer than the sheet", titleTop("Loja de Exemplo") < 0)
            rule.onNode(isFocused()).assertIsDisplayed()
            repeat(2) { press(Key.DirectionUp) }
            assertTrue("${titleTop("Loja de Exemplo")}", titleTop("Loja de Exemplo") > 0)
        }
    }

    // Half a TV's height: the tests' letters are narrow, and the text must be longer than the sheet.
    @Test
    @Config(qualifiers = "w960dp-h270dp-land-television-xhdpi")
    fun aDeletionThatStoppedIsReadWholeAtTheLargestText() = deletionStopped()

    @Test
    @Config(qualifiers = "pt-rPT-w960dp-h270dp-land-television-xhdpi")
    fun aDeletionThatStoppedIsReadWholeAtTheLargestTextInPortuguese() = deletionStopped()

    // Text takes no focus: longer than the sheet, Down and Up on its only button, always in view, are what goes through it.
    @Test
    fun aLongTextOpensAtItsTopAndDownAndUpGoThroughIt() {
        show(ps4Contents())
        step(StoreStep.Working(StoreJob.Running(Ps4, "Jogo de Exemplo")))
        rule.waitForIdle()
        step(StoreStep.Done("Jogo de Exemplo", StoreOutcome(R.string.hbstore_installed_app, left = listOf("/data/orbislink/previous/PPSA99999\n".repeat(60)))))
        assertEquals(string(R.string.sheet_close), focused())
        val tops = mutableListOf(titleTop("Jogo de Exemplo"))
        assertTrue("$tops", tops.last() > 0)
        repeat(6) { press(Key.DirectionDown); tops += titleTop("Jogo de Exemplo") }
        assertTrue("$tops", tops.last() < 0)
        assertEquals("its end was reached", tops[tops.size - 2], tops.last(), 1f)
        // No line is passed over: never more than the room above the foot at a time.
        val room = rule.onNode(isFocused()).fetchSemanticsNode().positionInRoot.y
        assertTrue("$tops", tops.zipWithNext().all { (from, to) -> from - to < room })
        assertEquals(string(R.string.sheet_close), focused())
        repeat(6) { press(Key.DirectionUp) }
        assertEquals(tops.first(), titleTop("Jogo de Exemplo"), 1f)
        rule.onNode(isFocused()).assertIsDisplayed()
    }

    // The owner's norm: the foot has at most two buttons, side by side and the same size; the rest are lines above it.
    @Test
    fun theFootHasTwoEqualButtonsAndTheRestAreLinesAboveThem() {
        show(ps5Contents(StoreList(listOf(examplePackage("PPSA99998", "Mapa de Exemplo", firmware = "ps5_supported")))))
        val row = state.contents!!.rows.single { it.titleId == "PPSA99998" }
        assertEquals(2, row.sources.size)
        state = state.copy(sheet = StoreSheet(row, description = ""))
        val (one, other) = row.sources.map { string(R.string.hbstore_install_from, it.origin.label) }
        assertEquals(one, focused())
        fun box(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
        val foot = box(one)
        val close = box(string(R.string.sheet_close))
        assertEquals(foot.top to foot.bottom, close.top to close.bottom)
        assertEquals(foot.width, close.width, 1f)
        assertTrue(box(other).let { it.bottom < foot.top && it.width > foot.width + close.width })
        press(Key.DirectionRight)
        assertEquals(string(R.string.sheet_close), focused())
        press(Key.DirectionUp)
        assertEquals(other, focused())
    }

    // The owner's rule: what the console has is not offered, and it says what it has.
    @Test
    fun whatTheConsoleHasIsSaidAndNotOffered() {
        fun offers() = listOf(R.string.hbstore_install, R.string.hbstore_update).sumOf { rule.onAllNodesWithText(string(it)).fetchSemanticsNodes().size }
        show(ps4Contents())
        state = state.copy(sheet = StoreSheet(state.contents!!.rows.first { it.titleId == "LAPY00001" }, description = "")) // 0.9 there, 0.9 listed
        assertEquals(string(R.string.sheet_close), focused())
        assertTrue(shown(string(R.string.hbstore_tag_installed) + " · 0.9"))
        assertEquals(0, offers())
        val newer = string(R.string.hbstore_error_newer_installed, "Loja de Exemplo")
        for ((there, older) in listOf("01.000.001" to false, "01.000.002" to true)) {
            val rows = storeRows(ExampleFolders, emptyList(), Installed(folders = mapOf("PPSA99999" to there)), isPs5 = true)
            state = state.copy(sheet = StoreSheet(rows.first { it.titleId == "PPSA99999" }, description = ""))
            assertEquals(string(R.string.sheet_close), focused())
            assertEquals(older, shown(newer))
            assertEquals(0, offers())
        }
    }

    @Test
    fun whatIsOnItsWayOrMayBeInstalledSaysSoWithoutAButton() {
        val rows = { installed: Installed, onItsWay: Boolean -> ps4Contents().copy(rows = storeRows(emptyList(), ExamplePackages.take(1), installed, isPs5 = false, onItsWay = { onItsWay })) }
        for ((contents, brief, text) in listOf(
            Triple(rows(Installed(), true), R.string.hbstore_on_its_way, R.string.hbstore_on_its_way_explain),
            Triple(rows(Installed(packages = mapOf("LAPY00000" to "")), false), R.string.hbstore_maybe_installed, R.string.hbstore_maybe_installed_explain),
        )) {
            if (state.contents == null) show(contents) else state = StoreUiState(contents, replacesPackages = true)
            assertTrue(shown(string(brief)))
            assertFalse(shown(string(R.string.hbstore_tag_installed)))
            state = state.copy(sheet = StoreSheet(contents.rows.single(), description = ""))
            assertEquals(string(R.string.sheet_close), focused())
            assertTrue(shown(string(text)))
            assertEquals(0, rule.onAllNodesWithText(string(R.string.hbstore_install)).fetchSemanticsNodes().size)
        }
    }

    @Test
    fun aConsoleNotReadIsSaidInOneLineAndNothingIsCalledInstalledOrNot() {
        val contents = ps4Contents(installed = null)
        var size by mutableStateOf(UiSize.Medium)
        state = StoreUiState(contents, silent = StoreFailure.NoInstallerPs4)
        rule.setContent { OrbisLinkTvTheme(size) { StoreScreen("Sala PS4", state, events, onDone = {}) } }
        for (each in listOf(UiSize.Medium, UiSize.Large)) {
            size = each
            state = state.copy(sheet = null)
            rule.waitForIdle()
            assertEquals(1, rule.onAllNodesWithText(string(R.string.hbstore_console_unread), useUnmergedTree = true).fetchSemanticsNodes().size)
            assertFalse(shown(string(R.string.hbstore_silent_brief)) || shown(string(StoreFailure.NoInstallerPs4.message)))
            assertFalse(shown(string(R.string.hbstore_hint)))
            assertTrue(shown(string(R.string.payloads_retry)))
            assertFalse(shown(string(R.string.hbstore_tag_installed)))
            state = state.copy(sheet = StoreSheet(contents.rows.first(), description = ""))
            assertEquals(string(R.string.hbstore_install), focused())
            assertTrue(shown(string(R.string.hbstore_not_known)))
            assertFalse(shown(string(R.string.hbstore_not_installed)) || shown(string(R.string.hbstore_tag_installed)))
        }
    }

    // One job at a time: what runs on another console is said, by the name its page has, and that what is asked for here comes after it.
    @Test
    fun aJobOnAnotherConsoleIsSaidAndWhatIsOfferedWaitsForIt() {
        show(ps5Contents())
        val line = string(R.string.hbstore_elsewhere, "Jogo de Exemplo", "Bedroom PS4")
        for (page in listOf(state, state.copy(contents = null), state.copy(silent = StoreFailure.NoInstallerPs5))) {
            state = page.copy(elsewhere = StoreJob.Running(Ps4, "Jogo de Exemplo", StoreStep.Stage.Installing))
            assertTrue(shown(line))
            assertFalse(shown(string(StoreFailure.NoInstallerPs5.message))) // one line at a time
        }
        state = state.copy(elsewhere = StoreJob.Running(Ps4.copy(name = "Sala PS4 (192.0.2.31)"), "Jogo de Exemplo", StoreStep.Stage.Removing))
        assertTrue(shown(string(R.string.hbstore_elsewhere_removing, "Jogo de Exemplo", "Sala PS4 (192.0.2.31)")))
        state = state.copy(silent = null, sheet = StoreSheet(state.contents!!.rows.first { it.titleId == "PPSA99999" }, description = ""))
        assertEquals(string(R.string.hbstore_update), focused())
        assertTrue(shown(string(R.string.hbstore_elsewhere_waits)))
        state = state.copy(elsewhere = null)
        assertEquals(string(R.string.hbstore_update), focused())
        assertFalse(shown(string(R.string.hbstore_elsewhere_waits)))
        // With nothing newer, or something older, there is Remove.
        for (there in listOf("01.000.001", "01.000.002")) {
            val row = storeRows(ExampleFolders, emptyList(), Installed(folders = mapOf("PPSA99999" to there)), isPs5 = true).first { it.titleId == "PPSA99999" }
            state = state.copy(elsewhere = StoreJob.Running(Ps4, "Jogo de Exemplo", StoreStep.Stage.Installing), sheet = StoreSheet(row, description = ""))
            assertTrue(there, shown(string(R.string.hbstore_elsewhere_waits)))
            assertTrue(there, shown(string(R.string.hbstore_remove)))
        }
    }

    // Its sheet closed, the job is a line at the top: how far it is, and OK opens the sheet. What changes in it, or its end, leaves the focus where it was.
    @Test
    fun aJobWithItsSheetClosedIsAtTheTopAndOpensAgain() {
        show(ps4Contents())
        val card = focused()
        val job = StoreJob.Running(Ps4, "Jogo de Exemplo", StoreStep.Stage.Sending, 42, 100)
        state = state.copy(here = job)
        rule.waitForIdle()
        assertEquals(card, focused())
        assertTrue(shown(string(R.string.hbstore_stage_sending) + " · 42%"))
        repeat(2) { press(Key.DirectionUp) }
        focusedOn("Jogo de Exemplo")
        state = state.copy(here = job.copy(stage = StoreStep.Stage.Installing, doneBytes = 43))
        rule.waitForIdle()
        focusedOn("Jogo de Exemplo")
        assertTrue(shown(" · 43%"))
        press(Key.DirectionCenter)
        assertEquals(string(R.string.sheet_close), focused())
        press(Key.DirectionRight)
        assertEquals(string(R.string.hbstore_stop), focused())
        press(Key.DirectionCenter)
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        assertEquals(listOf("job", "stop", "back"), calls)
        state = state.copy(waits = true, sheet = null)
        rule.waitForIdle()
        assertTrue(shown(string(R.string.hbstore_job_waits)))
        while (!focused().startsWith("Jogo de Exemplo")) press(Key.DirectionUp)
        state = state.copy(here = null, waits = false) // stopped there: nothing else opens
        rule.waitForIdle()
        assertTrue(focused(), focused().isNotEmpty() && !focused().startsWith("Jogo de Exemplo"))
        // A page opened meanwhile has no list yet.
        state = StoreUiState(here = job)
        rule.waitForIdle()
        press(Key.DirectionUp)
        focusedOn("Jogo de Exemplo")
        state = StoreUiState()
        rule.waitForIdle()
        assertEquals(string(R.string.payloads_back), focused())
    }

    // Beside the title, where it comes and goes without moving the cards; one that gave no news, or only ended, is not at work.
    @Test
    fun aDeviceAtWorkIsOneLineAtTheTopAndMovesNothing() {
        show(ps5Contents())
        val at = rule.onNode(isFocused()).fetchSemanticsNode().positionInRoot
        val one = ActivityJob("8f2b7d1e5a904c63", "store_app", "pc", "sending", "Um nome muito comprido ".repeat(5), percent = 42)
        fun others(jobs: List<ActivityJob>, noNews: Boolean = false) = OtherDevices(listOf(OtherDevice("3f9a1c07", ConsoleActivity("c41b09e2", 1, 0, jobs, listOf(one.copy(state = "done"))), noNews)), unknown = false, newer = false)
        val line = string(R.string.activity_at_work, string(R.string.activity_op_store).replaceFirstChar(Char::titlecase) + ", 42%", one.title)
        for ((others, said) in listOf(others(listOf(one)) to true, others(listOf(one), noNews = true) to false, others(emptyList()) to false, others(listOf(one.copy(state = "waiting"))) to false, null to false)) {
            state = state.copy(others = others)
            rule.waitForIdle()
            assertEquals("$others", said, shown(line))
            assertEquals(at, rule.onNode(isFocused()).fetchSemanticsNode().positionInRoot)
        }
    }

    // The other store's version is not newer than what is there: the card and the question say the newer one's, or nothing.
    @Test
    fun anUpdateIsPromisedOnlyInTheVersionOfTheStoreThatHasIt() {
        val rows = storeRows(
            listOf(exampleFolder("PPSA99999", "Loja de Exemplo", "1.0")), listOf(examplePackage("PPSA99999", "Loja de Exemplo", "2.0", firmware = "ps5")),
            Installed(packages = mapOf("PPSA99999" to "1.0")), isPs5 = true,
        )
        show(ps5Contents().copy(rows = rows), replaces = false)
        focusedOn("Loja de Exemplo")
        assertTrue(shown(string(R.string.hbstore_update_to, "2.0")))
        assertFalse(shown(string(R.string.hbstore_update_to, "1.0")))
        press(Key.DirectionCenter)
        assertEquals(string(R.string.sheet_close), focused())
        assertTrue(shown(string(R.string.hbstore_delete_to_update)))
        assertEquals(1, rule.onAllNodesWithText("2.0", useUnmergedTree = true).fetchSemanticsNodes().size) // the version in the table
        state = state.copy(replacesPackages = true)
        rule.waitForIdle()
        press(Key.DirectionLeft)
        assertEquals(string(R.string.hbstore_update), focused())
        press(Key.DirectionCenter)
        assertTrue(shown(string(R.string.hbstore_confirm_update, "Loja de Exemplo", "2.0")))
    }

    @Test
    fun whatThisConsolesInstallerCannotDoIsNotOffered() {
        show(ps4Contents(), replaces = false) // an update of a package it cannot take off
        press(Key.DirectionCenter)
        assertEquals(string(R.string.sheet_close), focused())
        assertTrue(shown(string(R.string.hbstore_delete_to_update)))
        assertFalse(shown(string(R.string.hbstore_remove)))

        state = StoreUiState(ps5Contents())
        rule.waitForIdle()
        state = state.copy(sheet = StoreSheet(state.contents!!.rows.first { it.titleId == "PPSA99999" }, description = ""))
        assertEquals(string(R.string.hbstore_update), focused())
        assertTrue(shown(string(R.string.hbstore_remove))) // an app folder can
        assertFalse(shown("01.000.000")) // not in the numbers of the version beside it
        state = state.copy(sheet = StoreSheet(state.contents!!.rows.first { it.titleId == "LAPY00001" }))
        assertTrue(shown(string(R.string.hbstore_note_ps4)))
        assertTrue(rule.onAllNodesWithText(string(R.string.hbstore_install), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun theSheetOpenedFromTheJobsLineGivesItTheFocusBack() {
        val job = StoreJob.Running(Ps4, "Trabalho", StoreStep.Stage.Sending, 42, 100)
        for (contents in listOf(ps4Contents(), null)) {
            if (contents != null) show(contents) else state = StoreUiState()
            state = state.copy(here = job)
            rule.waitForIdle()
            while (!focused().startsWith("Trabalho")) press(Key.DirectionUp)
            press(Key.DirectionCenter)
            assertEquals(string(R.string.sheet_close), focused())
            press(Key.DirectionCenter)
            focusedOn("Trabalho")
        }
    }

    // The list comes once the job ends; until then nothing is being read.
    @Test
    fun aPageWithoutItsListDoesNotSayThatItReadsWhileItsJobRuns() {
        show(null)
        assertTrue(shown(string(R.string.hbstore_reading)))
        state = StoreUiState(here = StoreJob.Running(Ps4, "Trabalho", StoreStep.Stage.Sending, 42, 100))
        rule.waitForIdle()
        assertFalse(shown(string(R.string.hbstore_reading)))
        assertEquals(string(R.string.payloads_back), focused())
    }
}
