package io.github.nosferatuzodd7.orbislinktv.ui.nova

import android.animation.ValueAnimator
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.nova.DeviceCredential
import io.github.nosferatuzodd7.orbislinktv.nova.Scope
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaStage
import io.github.nosferatuzodd7.orbislinktv.novasetup.withNova
import io.github.nosferatuzodd7.orbislinktv.novasetup.withoutNova
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.ui.PivotBringIntoView
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Appearance
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Motion
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.overscanPadding
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The NOVA page with its real view model and client over an in-memory Bridge, and every state of it on its own: what it says, its buttons and the focus. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NovaScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val transport = FakeNovaTransport()
    private val store = FakeNovaStore()

    @Before fun setUp() = withNova()
    @After fun tearDown() = withoutNova()

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }
    private fun assertFocused(@StringRes id: Int) = rule.onNode(isFocused()).assertTextEquals(string(id))
    private fun shown(text: String) = rule.onNodeWithText(text, substring = true).assertIsDisplayed()

    private fun show(): NovaViewModel {
        val viewModel = novaViewModel(rule.activity, transport, store, Dispatchers.Main.immediate, console = NovaExamples.ps4)
        rule.setContent { OrbisLinkTvTheme { NovaRoute(viewModel, NovaExamples.ps4) {} } }
        rule.waitForIdle()
        return viewModel
    }

    private var state by mutableStateOf(NovaExamples.connected)
    private val asked = mutableListOf<String>()
    private val events = object : NovaEvents {
        override fun start() { asked += "start" }
        override fun connect(lanAccepted: Boolean) { asked += "connect $lanAccepted" }
        override fun reconnect() { asked += "reconnect" }
        override fun agree() { asked += "agree"; state = state.copy(offer = null) }
        override fun decline() { asked += "decline"; state = state.copy(offer = null) }
        override fun cancel() { asked += "cancel" }
        override fun pair() { asked += "pair" }
        override fun cancelPairing() { asked += "cancelPairing" }
        override fun forget() { asked += "forget" }
        override fun setDiskSpace(on: Boolean) { asked += "space $on" }
        override fun setNotices(on: Boolean) { asked += "notices $on" }
        override fun sendTestNotice(text: String) { asked += text }
    }

    /** The page alone, in [state], which a test changes, with the room it has under the app's top bar. */
    private fun page(first: NovaUiState, console: Console = NovaExamples.ps4, appearance: Appearance = Appearance()) {
        state = first
        rule.setContent {
            OrbisLinkTvTheme(appearance = appearance) {
                CompositionLocalProvider(LocalBringIntoViewSpec provides PivotBringIntoView) {
                    Box(Modifier.padding(overscanPadding()).padding(top = 72.dp)) { NovaScreen(console, state, events, onDone = { asked += "done" }) }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun turnTo(next: NovaUiState) { state = next; rule.waitForIdle() }
    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().single()
    private fun focusedText() = focused().config[SemanticsProperties.Text].joinToString()
    /** A second press at once is ignored on a button that has just become Cancel or Back. */
    private fun passPressAgain() { rule.mainClock.advanceTimeBy(600); rule.waitForIdle() }
    private fun absent(@StringRes id: Int) = rule.onAllNodesWithText(string(id)).assertCountEquals(0)

    /** Down to [id] from wherever the focus is. */
    private fun downTo(@StringRes id: Int) {
        repeat(6) { if (focusedText() != string(id)) press(Key.DirectionDown) }
        assertFocused(id)
    }

    private fun typeCode(code: String) = code.forEach {
        press(listOf(Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)[it - '0'])
    }

    // From the keypad's "1" key to OK and press it.
    private fun okKeypad() {
        repeat(3) { press(Key.DirectionDown) }
        repeat(2) { press(Key.DirectionRight) }
        rule.onNode(isFocused()).assertTextEquals(string(R.string.keypad_ok))
        press(Key.DirectionCenter)
    }

    @Test
    fun pairingWithTheCodeOnTheKeypadShowsTheStateAndTheDetails() {
        show()
        shown(string(R.string.nova_title, "Sala PS4"))
        shown(string(R.string.nova_experimental))
        shown(string(R.string.nova_state_off))
        assertFocused(R.string.nova_pair)

        press(Key.DirectionCenter)
        assertFocusedKey("1") // the keypad's first key
        shown(string(R.string.nova_code_help)) // it said nothing of its screen
        shown(string(R.string.nova_code_time))
        typeCode("123456")
        rule.onNodeWithContentDescription("123456").assertIsDisplayed()
        okKeypad()

        // Paired: the credential went to the store only, then login, the subscription and the three reads.
        assertEquals("dev-1", store.credential?.deviceId)
        assertEquals(
            listOf("auth.pair.begin", "auth.pair.complete", "auth.login", "events.subscribe", "system.getInfo", "system.getStatus", "system.getHealth"),
            transport.methods,
        )
        assertFocused(R.string.nova_check_again)
        shown(string(R.string.nova_state_on))
        shown(string(R.string.nova_say_on, "1.2.3"))

        transport.deliver(event("game.started", "e-1", """{"title_id":"TEST00001"}"""))
        rule.waitForIdle()
        repeat(3) { press(Key.DirectionDown) }
        assertFocused(R.string.nova_details)
        press(Key.DirectionCenter)
        assertFocused(R.string.sheet_close)
        for (text in listOf("READ_SYSTEM", "11.00", "ps4", "NOVA 0.1.1", string(R.string.nova_health_degraded), string(R.string.nova_uptime_value, 1, 30), "game.started · TEST00001")) {
            rule.onNodeWithText(text, substring = true).assertExists()
        }
        back()
        assertFocused(R.string.nova_details)
    }

    private fun assertFocusedKey(label: String) = rule.onNode(isFocused()).assertTextEquals(label)

    @Test
    fun aWrongCodeIsSaidWithTheTriesLeftAndTheKeypadStaysWithNothingStored() {
        transport.route = { method, id -> if (method == "auth.pair.complete") error(id, "UNAUTHENTICATED") else happyPath(method, id) }
        show()
        press(Key.DirectionCenter)
        typeCode("000000")
        okKeypad()

        shown(string(R.string.nova_error_wrong_code))
        rule.onNode(hasText(string(R.string.nova_code_tries)) and hasText("2")).assertIsDisplayed()
        assertNull(store.credential)
        assertFalse("auth.login" in transport.methods)
        // The code was cleared, and the keypad is still there for the next try.
        rule.onNodeWithContentDescription("—").assertIsDisplayed()
        assertFocused(R.string.keypad_ok)
        // Back is one step up, not out, and the console page's focus is not touched.
        back()
        assertFocused(R.string.nova_pair)
    }

    @Test
    fun anExpiredPairingAsksToPairAgain() {
        transport.route = { method, id -> if (method == "auth.pair.complete") error(id, "NOT_FOUND") else happyPath(method, id) }
        show()
        press(Key.DirectionCenter)
        typeCode("123456")
        okKeypad()
        shown(string(R.string.nova_error_expired))
        assertFocused(R.string.nova_pair)
    }

    @Test
    fun aPairedTvLogsInStraightAway() {
        store.credential = DeviceCredential("dev-1", TEST_SECRET, setOf(Scope.READ_SYSTEM))
        show()
        assertFalse("auth.pair.begin" in transport.methods)
        assertFocused(R.string.nova_check_again)
        shown(string(R.string.nova_paired))
    }

    @Test
    fun aPairingTheConsoleDroppedAsksToPairAgain() {
        store.credential = DeviceCredential("dev-1", TEST_SECRET, setOf(Scope.READ_SYSTEM))
        transport.route = { method, id -> if (method == "auth.login") error(id, "UNAUTHENTICATED") else happyPath(method, id) }
        show()
        shown(string(R.string.nova_state_failed))
        shown(string(R.string.nova_error_unpaired))
        assertFocused(R.string.nova_pair)
    }

    @Test
    fun aLostConnectionOffersToConnectAndTheNovaThatIsBackIsUsed() {
        store.credential = DeviceCredential("dev-1", TEST_SECRET, setOf(Scope.READ_SYSTEM))
        show()
        transport.drop()
        rule.waitForIdle()
        shown(string(R.string.nova_state_silent))
        assertFocused(R.string.nova_connect)

        // The first time, what connecting does is asked, on the safe answer; Back is a no and gives the focus back.
        press(Key.DirectionCenter)
        shown(string(R.string.nova_lan_question))
        assertFocused(R.string.consoles_add_cancel)
        back()
        absent(R.string.nova_lan_question)
        assertFocused(R.string.nova_connect)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.nova_state_on)).fetchSemanticsNodes().isNotEmpty() }
        assertFocused(R.string.nova_check_again)
    }

    // Every state, on a PS4 and a PS5: its main button has the focus, no text is cut, and the remote goes down to the last control and back up to the first.
    private fun everyState() {
        page(NovaExamples.opening)
        for ((name, next, label) in NovaExamples.pages) {
            // Opened in that state: another page meanwhile, so nothing is held from the last one.
            turnTo(NovaExamples.code())
            turnTo(next)
            assertEquals(name, string(label), focusedText())
            val cut = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes().filter { node ->
                val layouts = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                layouts.any { l -> l.hasVisualOverflow || (0 until l.lineCount).any(l::isLineEllipsized) }
            }.map { it.config[SemanticsProperties.Text].joinToString() }
            assertEquals(name, emptyList<String>(), cut)
            repeat(6) { press(Key.DirectionDown) }
            assertEquals(name, string(R.string.nova_details), focusedText())
            repeat(6) { press(Key.DirectionUp) }
            assertTrue("$name: ${focusedText()}", focusedText() in listOf(string(label), string(R.string.nova_install_newest), string(R.string.nova_reconnect)))
        }
        assertEquals("$asked", emptyList<String>(), asked)
    }

    @Test fun everyStateHasItsMainButtonFocusedAndIsWalked() = everyState()

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun everyStateHasItsMainButtonFocusedAndIsWalkedInPortuguese() = everyState()

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun everyStateHasItsMainButtonFocusedAndIsWalkedWithLargeText() = everyState()

    // The text over the button grows and shrinks while it has the focus: it stays whole, and the page goes back to its top.
    // On a low screen, as text has no real size here; ScreenshotTest checks it with the real one, large, in every state.
    @Test @Config(qualifiers = "w960dp-h360dp-land-television-xhdpi")
    fun theMainButtonStaysWholeWhenTheTextOverItGrows() {
        page(NovaExamples.connected)
        val title = { rule.onNodeWithText(string(R.string.nova_title, "Sala PS4")).fetchSemanticsNode().positionInRoot.y }
        val top = title()
        turnTo(NovaExamples.stillRunning)
        assertFocused(R.string.nova_pair)
        with(focused()) { assertEquals(size.height, boundsInRoot.height.roundToInt()) }
        assertTrue("${title()} $top", title() < top)
        turnTo(NovaExamples.connected)
        assertEquals(top, title())
    }

    @Test
    fun aSecondPressAtOnceNeitherCancelsNorLeaves() {
        page(NovaExamples.silent)
        press(Key.DirectionCenter)
        turnTo(NovaExamples.silent.copy(note = null, stage = NovaStage.Checking, cancellable = true))
        assertFocused(R.string.consoles_add_cancel)
        press(Key.DirectionCenter)
        assertEquals(listOf("reconnect"), asked)
        passPressAgain()
        press(Key.DirectionCenter)
        assertEquals(listOf("reconnect", "cancel"), asked)
        turnTo(NovaExamples.code())
        turnTo(NovaExamples.opening)
        assertFocused(R.string.payloads_back)
        press(Key.DirectionCenter)
        assertEquals(listOf("reconnect", "cancel"), asked)
        passPressAgain()
        press(Key.DirectionCenter)
        assertEquals("done", asked.last())
    }

    @Test
    fun eachButtonAsksForItsOwnThing() {
        page(NovaExamples.connected)
        fun asks(next: NovaUiState, what: String, press: () -> Unit = {}) {
            turnTo(next)
            passPressAgain()
            asked.clear()
            press()
            press(Key.DirectionCenter)
            rule.waitForIdle()
            assertEquals(listOf(what), asked)
        }
        asks(NovaExamples.connected, "start")
        asks(NovaExamples.update, "start") // the update is for after the restart
        asks(NovaExamples.silent, "reconnect")
        asks(NovaExamples.silentNewer, "connect false")
        asks(NovaExamples.silentNewer, "reconnect") { press(Key.DirectionRight) }
        asks(NovaExamples.unpaired, "pair")
        asks(NovaExamples.downloading, "cancel")
        asks(NovaExamples.sending, "done")
    }

    // What had the focus goes, and the focus is never lost nor on another page's control.
    @Test
    fun theFocusStaysOnThePageWhenItsControlGoes() {
        page(NovaExamples.silentNewer)
        press(Key.DirectionRight)
        assertFocused(R.string.nova_reconnect)
        turnTo(NovaExamples.silentNewer.copy(stage = NovaStage.Sending)) // pressed
        assertFocused(R.string.payloads_back)
        turnTo(NovaExamples.connected)
        assertFocused(R.string.nova_check_again)
        turnTo(NovaExamples.asking)
        assertFocused(R.string.nova_check_again)
        turnTo(NovaExamples.connected)

        downTo(R.string.nova_send_test)
        press(Key.DirectionCenter)
        assertEquals(string(R.string.nova_notice_test), asked.last())
        turnTo(NovaExamples.asking)
        assertFocused(R.string.nova_send_test) // it is only being sent
        turnTo(NovaExamples.silent)
        assertFocused(R.string.nova_reconnect)

        // One that stays keeps it, whatever happens above it.
        downTo(R.string.nova_details)
        turnTo(NovaExamples.connected)
        turnTo(NovaExamples.failed)
        assertFocused(R.string.nova_details)

        // The newest version is asked for: the button gives way to the steps.
        turnTo(NovaExamples.inexact)
        repeat(6) { press(Key.DirectionUp) }
        while (focusedText() != string(R.string.nova_install_newest)) press(Key.DirectionRight)
        press(Key.DirectionCenter)
        rule.waitForIdle()
        assertFocused(R.string.nova_check_again)
        shown(string(R.string.nova_step_restart))
        shown(string(R.string.nova_say_install_newest, string(R.string.nova_version_up_to_dev2, "0.1.0"), "0.1.0-dev.5"))
        // Asked for once: what waits for a restart later says so again.
        turnTo(NovaExamples.silent)
        turnTo(NovaExamples.waiting)
        shown(string(R.string.nova_state_waiting))
    }

    @Test
    fun theVersionIsAskedAboutWithItsFactsOnTheSafeAnswer() {
        page(NovaExamples.offer)
        for (text in listOf("0.1.0-dev.5", "1.8 MB", "github.com/NosferatuZodd7/NOVA-HEN", "GPL-3.0-or-later")) rule.onAllNodesWithText(text).onFirst().assertExists()
        assertFocused(R.string.consoles_add_cancel)
        back()
        assertEquals(listOf("decline"), asked)
        assertFocused(R.string.nova_connect)
        turnTo(NovaExamples.offer)
        press(Key.DirectionRight)
        assertFocused(R.string.nova_download)
        press(Key.DirectionCenter)
        rule.waitForIdle()
        assertEquals(listOf("decline", "agree"), asked)
        assertFocused(R.string.nova_connect)
    }

    @Test
    fun forgettingAsksFirstAndIsOnlyThere() {
        page(NovaExamples.connected)
        downTo(R.string.nova_details)
        press(Key.DirectionRight)
        assertFocused(R.string.nova_forget)
        press(Key.DirectionCenter)
        assertFocused(R.string.consoles_add_cancel)
        press(Key.DirectionCenter)
        assertFocused(R.string.nova_forget)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        rule.waitForIdle()
        assertEquals(listOf("forget"), asked)
        turnTo(NovaExamples.unpaired)
        assertFocused(R.string.nova_pair)
        absent(R.string.nova_forget)
    }

    @Test
    fun theSwitchesSayWhichWayTheyAre() {
        page(NovaExamples.connected)
        val space = hasText(string(R.string.nova_choice_space)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        rule.onNode(space).assertIsOn()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("space false", "notices false"), asked)
        turnTo(NovaExamples.bothOff)
        rule.onNode(space).assertIsOff()
        // Off, there is no test to send; one this NOVA does not have is no switch at all.
        absent(R.string.nova_send_test)
        turnTo(NovaExamples.older)
        rule.onNode(space).assertDoesNotExist()
    }

    @Test
    fun theWaitingStateKeepsItsThreeStepsUntilNovaRunsWithThem() {
        page(NovaExamples.waiting)
        shown(string(R.string.nova_state_waiting))
        shown(string(R.string.nova_step_action, string(R.string.nova_connect))) // the notices need their permission too
        absent(R.string.nova_send_test)
        turnTo(NovaExamples.waiting.copy(acting = true))
        shown(string(R.string.nova_step_restart))
        // None runs there: nothing to restart, it goes along with the NOVA that is sent.
        for (silent in listOf(NovaExamples.silentWaiting, NovaExamples.silentWaiting.copy(note = NovaExamples.failed.note, facts = NovaExamples.failed.facts))) {
            turnTo(silent)
            absent(R.string.nova_step_restart)
            absent(R.string.nova_space_waiting)
            rule.onNodeWithText(string(R.string.nova_choice_goes_along)).assertExists()
            rule.onNodeWithText(string(R.string.nova_space_not_yet)).assertExists()
            assertFocused(R.string.nova_reconnect)
        }
        turnTo(NovaExamples.connected)
        absent(R.string.nova_step_restart)
    }

    @Test
    fun theStepsAreIntroducedAlsoUnderAnError() {
        page(NovaExamples.waitingUnwritten)
        shown(string(R.string.nova_setup_files))
        shown(string(R.string.nova_say_waiting))
        turnTo(NovaExamples.update.copy(note = NovaExamples.waitingUnwritten.note))
        shown(string(R.string.nova_setup_files))
        shown(string(R.string.nova_say_newer, "0.1.0-dev.4", "0.1.0-dev.5"))
    }

    @Test
    fun aCancelledJobSaysThatItIsStopping() {
        page(NovaExamples.downloading)
        shown(string(R.string.nova_say_untouched))
        turnTo(NovaExamples.cancelling)
        shown(string(R.string.nova_say_cancelling))
        rule.onAllNodesWithText(string(R.string.nova_say_goes_on), substring = true).assertCountEquals(0)
        turnTo(NovaExamples.sending)
        shown(string(R.string.nova_say_goes_on))
    }

    @Test
    fun theDisksAreASkeletonOnlyOnceAndTheirRowsStay() {
        page(NovaExamples.reading)
        val reading = rule.onNodeWithContentDescription(string(R.string.nova_space_reading))
        val height = reading.fetchSemanticsNode().size.height
        turnTo(NovaExamples.connected.copy(disks = NovaExamples.connected.disks.take(2)))
        reading.assertDoesNotExist()
        rule.onNode(hasText(string(R.string.nova_disk_internal)) and hasText("120.4\u00A0GB free of 395.2\u00A0GB")).assertIsDisplayed()
        shown(string(R.string.nova_disk_ps4))
        val top = { rule.onNodeWithText(string(R.string.nova_disk_external)).fetchSemanticsNode().positionInRoot.y }
        val at = top()
        val internal = rule.onNodeWithText(string(R.string.nova_disk_internal)).fetchSemanticsNode().positionInRoot.y
        assertTrue("$height ${at - internal}", at + rule.onNodeWithText(string(R.string.nova_disk_external)).fetchSemanticsNode().size.height - internal == height.toFloat())
        // No answer for a while: the numbers go, the rows do not.
        turnTo(NovaExamples.asking.copy(disks = NovaExamples.silent.disks))
        reading.assertDoesNotExist()
        assertEquals(at, top())
        rule.onAllNodesWithText(string(R.string.nova_disk_unread)).assertCountEquals(3)
    }

    @Test
    fun aPs5HasNoSentenceAboutThePs4() {
        page(NovaExamples.connected, NovaExamples.ps5)
        rule.onNodeWithText("PS5").assertIsDisplayed()
        absent(R.string.nova_disk_ps4)
    }

    private fun moves() = rule.onNode(SemanticsMatcher.keyIsDefined(CableMoves), useUnmergedTree = true).fetchSemanticsNode().config[CableMoves]

    @Test
    fun theCableMovesOnlyWhileSomethingIsDoneOnAPageInFront() {
        state = NovaExamples.sending
        val front = object : LifecycleOwner { override val lifecycle = LifecycleRegistry(this) }
        rule.runOnUiThread { front.lifecycle.currentState = Lifecycle.State.RESUMED }
        rule.setContent { CompositionLocalProvider(LocalLifecycleOwner provides front) { OrbisLinkTvTheme { NovaScreen(NovaExamples.ps4, state, events, onDone = {}) } } }
        rule.waitForIdle()
        assertTrue(moves())
        rule.runOnUiThread { front.lifecycle.currentState = Lifecycle.State.STARTED }
        rule.waitForIdle()
        assertFalse(moves())
        rule.runOnUiThread { front.lifecycle.currentState = Lifecycle.State.RESUMED }
        rule.waitForIdle()
        assertTrue(moves())
        for (still in listOf(NovaExamples.connected, NovaExamples.silent, NovaExamples.notConnected, NovaExamples.failed)) {
            turnTo(still)
            assertFalse(moves())
        }
    }

    @Test
    fun theCableKeepsStillWithTheAppsMotionOff() {
        page(NovaExamples.sending, appearance = Appearance(motion = Motion.Off))
        assertFalse(moves())
    }

    private fun durationScale(scale: Float) = ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, scale)

    @Test
    fun theCableKeepsStillWithTheSystemsAnimationsRemoved() {
        durationScale(0f)
        try {
            page(NovaExamples.sending)
            assertFalse(moves())
        } finally {
            durationScale(1f)
        }
    }

    @Test
    fun anUnfinishedCodeIsKeptAndOneSentSaysItIsBeingChecked() {
        transport.route = { method, id -> if (method == "auth.pair.complete") null else happyPath(method, id) }
        show()
        press(Key.DirectionCenter)
        typeCode("123")
        okKeypad()
        shown(string(R.string.nova_code_short))
        rule.onNodeWithContentDescription("123").assertIsDisplayed()
        assertFalse("auth.pair.complete" in transport.methods)
        typeCode("456")
        absent(R.string.nova_code_short)
        press(Key.DirectionCenter)
        shown(string(R.string.nova_code_checking))
        // Not a second time, and nothing is typed meanwhile.
        typeCode("7")
        press(Key.DirectionCenter)
        assertEquals(1, transport.methods.count { it == "auth.pair.complete" })
        rule.onNodeWithContentDescription("—").assertIsDisplayed()
        back() // at once, without the console's answer
        rule.waitForIdle()
        assertFocused(R.string.nova_pair)
        assertNull(store.credential)
    }

    @Test
    fun theTimeLeftCountsDown() {
        page(NovaExamples.code())
        shown("1 min 4")
        assertFocusedKey("1")
        turnTo(NovaExamples.code(endsInMs = -1_000))
        shown(string(R.string.nova_code_time_value, 0, 0))
    }
}
