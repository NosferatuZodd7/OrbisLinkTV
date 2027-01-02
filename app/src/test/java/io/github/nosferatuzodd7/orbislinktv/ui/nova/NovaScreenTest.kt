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
import androidx.compose.ui.platform.LocalLayoutDirection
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
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.nova.DeviceCredential
import io.github.nosferatuzodd7.orbislinktv.nova.DiskSpace
import io.github.nosferatuzodd7.orbislinktv.nova.Scope
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaChoices
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaStage
import io.github.nosferatuzodd7.orbislinktv.novasetup.withNova
import io.github.nosferatuzodd7.orbislinktv.novasetup.withoutNova
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfigChoice
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopInset
import io.github.nosferatuzodd7.orbislinktv.ui.PivotBringIntoView
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Appearance
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Motion
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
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

    private fun show(direction: LayoutDirection = LayoutDirection.Ltr): NovaViewModel {
        val viewModel = novaViewModel(rule.activity, transport, store, Dispatchers.Main.immediate, console = NovaExamples.ps4)
        rule.setContent { OrbisLinkTvTheme { CompositionLocalProvider(LocalLayoutDirection provides direction) { NovaRoute(viewModel, NovaExamples.ps4) {} } } }
        rule.waitForIdle()
        return viewModel
    }

    private var state by mutableStateOf(NovaExamples.connected)
    private var away by mutableStateOf(false)
    private val asked = mutableListOf<String>()
    private val events = object : NovaEvents {
        override fun start() { asked += "start" }
        override fun connect(lanAccepted: Boolean) { asked += "connect $lanAccepted"; state = state.copy(confirms = false) }
        override fun reconnect(lanAccepted: Boolean) { asked += "reconnect $lanAccepted" }
        override fun decline() { asked += "decline"; state = state.copy(confirms = false) }
        override fun answer(choice: NovaConfigChoice) { asked += "$choice"; state = state.copy(settingsDiffer = false) }
        override fun cancel() { asked += "cancel" }
        override fun readDetails() { asked += "details" }
        override fun pair() { asked += "pair" }
        override fun cancelPairing() { asked += "cancelPairing" }
        override fun forget() { asked += "forget" }
        override fun setDiskSpace(on: Boolean) { asked += "space $on" }
        override fun setNotices(on: Boolean) { asked += "notices $on" }
        override fun sendTestNotice(text: String) { asked += text }
    }

    /** The page alone, in [state], which a test changes, with the room it has under the app's top bar. */
    private fun page(first: NovaUiState, console: Console = NovaExamples.ps4, appearance: Appearance = Appearance(), size: UiSize = UiSize.Medium) {
        state = first
        rule.setContent {
            OrbisLinkTvTheme(size, appearance) {
                CompositionLocalProvider(LocalBringIntoViewSpec provides PivotBringIntoView) {
                    CompositionLocalProvider(LocalTopInset provides 72.dp) {
                        Box(Modifier.padding(overscanPadding())) { if (!away) NovaScreen(console, state, events, onDone = { asked += "done" }) }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun turnTo(next: NovaUiState) { state = next; rule.waitForIdle() }
    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().single()
    private fun focusedText() = focused().config[SemanticsProperties.Text].joinToString()
    /** A second press at once is ignored on a first button that has just become another. */
    private fun passPressAgain() { rule.mainClock.advanceTimeBy(600); rule.waitForIdle() }
    private fun absent(@StringRes id: Int) = rule.onAllNodesWithText(string(id)).assertCountEquals(0)

    /** From the row to its button [id]. */
    private fun rightTo(@StringRes id: Int) {
        repeat(3) { if (focusedText() != string(id)) press(Key.DirectionRight) }
        assertFocused(id)
    }

    private fun openDetails() {
        rightTo(R.string.nova_details)
        passPressAgain()
        press(Key.DirectionCenter)
        assertFocused(R.string.sheet_close)
    }

    private fun assertOnChoice(@StringRes id: Int) = assertTrue(focusedText(), focusedText().startsWith(string(id)))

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
        assertFocused(R.string.nova_details)
        shown(string(R.string.nova_state_on))
        shown(string(R.string.nova_connected))
        shown("1.2.3")

        transport.deliver(event("game.started", "e-1", """{"title_id":"TEST00001"}"""))
        rule.waitForIdle()
        press(Key.DirectionCenter) // the keypad's OK pressed twice opens nothing
        assertFocused(R.string.nova_details)
        openDetails()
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
        openDetails()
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
        passPressAgain()

        // The first time, what connecting does is asked, on the safe answer; Back is a no and gives the focus back.
        press(Key.DirectionCenter)
        shown(string(R.string.nova_offer_question))
        assertFocused(R.string.consoles_add_cancel)
        back()
        absent(R.string.nova_offer_question)
        assertFocused(R.string.nova_connect)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.nova_state_on)).fetchSemanticsNodes().isNotEmpty() }
        assertFocused(R.string.nova_details)
    }

    // Every state: its row in its order, the first with the focus, no text cut, and the remote's way through it.
    private fun everyState(size: UiSize = UiSize.Medium, whole: Boolean = true) {
        page(NovaExamples.opening, size = size)
        for ((name, next, labels) in NovaExamples.pages) {
            // Opened in that state: another page meanwhile, so nothing is held from the last one.
            turnTo(NovaExamples.code())
            turnTo(next)
            rule.assertNovaPage(name, rule.activity, size, whole)
            val row = labels.mapIndexed { i, label -> if (i == 3) "[${string(label)}]" else string(label) }
            fun at() = focused().config.let { c -> c.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "[${c[SemanticsProperties.ContentDescription].joinToString()}]" }
            for (label in row) {
                assertEquals(name, label, at())
                press(Key.DirectionRight)
            }
            assertEquals("$name: past its end", row.last(), at())
            val choices = listOf(R.string.nova_choice_space, R.string.nova_choice_notices).map(::string).takeUnless { next === NovaExamples.older }.orEmpty()
            for (choice in choices) {
                press(Key.DirectionDown)
                assertTrue("$name: ${at()}", at().startsWith(choice))
                press(Key.DirectionLeft)
                press(Key.DirectionRight)
                assertTrue("$name: ${at()}", at().startsWith(choice))
            }
            press(Key.DirectionDown)
            assertTrue("$name: ${at()}", at().startsWith(choices.lastOrNull() ?: row.last()))
            repeat(choices.size) { press(Key.DirectionUp) }
            assertEquals("$name: back where the row was left", row.last(), at())
            repeat(row.size) { press(Key.DirectionLeft) }
            assertEquals("$name: before its start", row.first(), at())
        }
        assertEquals("$asked", emptyList<String>(), asked)
    }

    @Test fun everyStateHasItsRowInOrderAndIsWalked() = everyState()

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun everyStateHasItsRowInOrderAndIsWalkedInPortuguese() = everyState()

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun everyStateHasItsRowInOrderAndIsWalkedAtLarge() = everyState(UiSize.Large, whole = false)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun everyStateHasItsRowInOrderAndIsWalkedAtSmall() = everyState(UiSize.Small)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun everyStateHasItsRowInOrderAndIsWalkedWithLargeText() = everyState(whole = false)

    // Text that does not fit scrolls: only as far as shows the focused button whole, and back to the top with less of it.
    // On a low screen, as text has no real size here; ScreenshotTest checks it with the real one, large, in every state.
    @Test @Config(qualifiers = "w960dp-h280dp-land-television-xhdpi")
    fun theFirstButtonStaysWholeWhenTheTextOverItGrows() {
        page(NovaExamples.connected)
        val scrolled = { rule.onNode(hasScrollAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() }
        assertEquals(0f, scrolled())
        turnTo(NovaExamples.stillRunning)
        assertFocused(R.string.nova_pair)
        with(focused()) { assertEquals(size.height, boundsInRoot.height.roundToInt()) }
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        with(focused()) { assertEquals(size.height, boundsInRoot.height.roundToInt()) }
        assertTrue("${scrolled()}", scrolled() > 0)
        repeat(2) { press(Key.DirectionUp) }
        turnTo(NovaExamples.connected)
        assertEquals(0f, scrolled())
    }

    // The word, the row and what is under it stay where they are from one state to the next.
    @Test
    fun nothingMovesBetweenStatesOfTwoLines() {
        page(NovaExamples.connected)
        val row = focused().boundsInRoot.top
        val choice = { rule.onNode(hasText(string(R.string.nova_choice_space))).fetchSemanticsNode().boundsInRoot.top }
        val word = { id: Int -> rule.onNode(hasText(string(id))).fetchSemanticsNode().boundsInRoot.top }
        val under = choice()
        val over = word(R.string.nova_state_on)
        for ((state, id) in listOf(NovaExamples.silent to R.string.nova_state_silent, NovaExamples.failed to R.string.nova_state_failed, NovaExamples.notConnected to R.string.nova_state_off, NovaExamples.sending to R.string.nova_state_connecting)) {
            turnTo(state)
            assertEquals(listOf(row, under), listOf(focused().boundsInRoot.top, choice()))
            assertEquals(over, word(id), 1f)
        }
        turnTo(NovaExamples.waiting) // its text grows upward
        assertEquals(listOf(row, under), listOf(focused().boundsInRoot.top, choice()))
    }

    @Test
    fun aSecondPressAtOnceNeitherCancelsNorLeavesNorDoesWhatTheNewLabelSays() {
        page(NovaExamples.silent, appearance = Appearance(motion = Motion.Off)) // the cable's passages take the test's time
        press(Key.DirectionCenter)
        turnTo(NovaExamples.silent.copy(note = null, stage = NovaStage.Checking, cancellable = true))
        assertFocused(R.string.consoles_add_cancel)
        press(Key.DirectionCenter)
        assertEquals(listOf("reconnect false"), asked)
        passPressAgain()
        press(Key.DirectionCenter)
        assertEquals(listOf("reconnect false", "cancel"), asked)
        turnTo(NovaExamples.sending)
        assertFocused(R.string.payloads_back)
        press(Key.DirectionCenter)
        assertEquals(listOf("reconnect false", "cancel"), asked)
        passPressAgain()
        press(Key.DirectionCenter)
        assertEquals("done", asked.last())
        // Details becomes Reconnect under the focus.
        turnTo(NovaExamples.connected)
        assertFocused(R.string.nova_details)
        turnTo(NovaExamples.silent)
        asked.clear()
        press(Key.DirectionCenter)
        assertEquals(emptyList<String>(), asked)
        passPressAgain()
        press(Key.DirectionCenter)
        assertEquals(listOf("reconnect false"), asked)
        // The keypad's OK pressed twice does not ask for another code.
        turnTo(NovaExamples.code())
        turnTo(NovaExamples.noScreen)
        assertFocused(R.string.nova_pair)
        asked.clear()
        press(Key.DirectionCenter)
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun eachButtonAsksForItsOwnThing() {
        page(NovaExamples.connected)
        fun asks(next: NovaUiState, what: String, press: () -> Unit = {}) {
            turnTo(next)
            repeat(3) { press(Key.DirectionLeft) } // to the first, from where the last one left it
            passPressAgain()
            asked.clear()
            press()
            press(Key.DirectionCenter)
            rule.waitForIdle()
            assertEquals(listOf(what), asked)
        }
        asks(NovaExamples.connected, "start") { rightTo(R.string.nova_check_again) }
        asks(NovaExamples.connected, string(R.string.nova_notice_test)) { rightTo(R.string.nova_send_test) }
        asks(NovaExamples.update, "start") { repeat(3) { press(Key.DirectionRight) } } // the update is for after the restart
        asks(NovaExamples.silent, "reconnect false")
        asks(NovaExamples.silentNewer, "connect false")
        asks(NovaExamples.silentNewer, "reconnect false") { rightTo(R.string.nova_reconnect) }
        asks(NovaExamples.unpaired, "pair")
        asks(NovaExamples.permission, "pair")
        asks(NovaExamples.downloading, "cancel")
        asks(NovaExamples.sending, "done")

        // Not told about the network on this console yet: the question first, as for Connect.
        turnTo(NovaExamples.silent.copy(choices = NovaChoices()))
        assertFocused(R.string.nova_reconnect)
        asked.clear()
        press(Key.DirectionCenter)
        rule.waitForIdle()
        assertEquals(emptyList<String>(), asked)
        rule.onNodeWithText(string(R.string.nova_offer_question)).assertIsDisplayed()
    }

    // Regression: Reconnect's yes connected, with the internet and the newest version, which is what it is there to avoid.
    @Test
    fun theYesAboutTheNetworkDoesWhatTheButtonThatAskedSays() {
        page(NovaExamples.silentNewer.copy(choices = NovaChoices())) // Update and Reconnect side by side
        fun ask(@StringRes button: Int) {
            repeat(3) { press(Key.DirectionLeft) }
            passPressAgain()
            rightTo(button)
            press(Key.DirectionCenter)
            shown(string(R.string.nova_offer_question))
        }
        fun yes(@StringRes button: Int): List<String> {
            ask(button)
            press(Key.DirectionRight)
            press(Key.DirectionCenter)
            return asked.toList().also { asked.clear() }
        }
        assertEquals(listOf("reconnect true"), yes(R.string.nova_reconnect))
        assertEquals(listOf("connect true"), yes(R.string.nova_update))
        // A no leaves nothing behind for the next one, nor does a page left with the question open.
        ask(R.string.nova_reconnect)
        back()
        assertEquals(listOf("connect true"), yes(R.string.nova_update))
        for ((left, next, what) in listOf(Triple(R.string.nova_reconnect, R.string.nova_update, "connect true"), Triple(R.string.nova_update, R.string.nova_reconnect, "reconnect true"))) {
            ask(left)
            away = true; rule.waitForIdle()
            away = false; rule.waitForIdle()
            absent(R.string.nova_offer_question)
            assertEquals(emptyList<String>(), asked)
            assertEquals(listOf(what), yes(next))
        }
        // The page changed under the question: it is still about what was pressed.
        ask(R.string.nova_reconnect)
        turnTo(NovaExamples.notConnected)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("reconnect true"), asked)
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
        assertFocused(R.string.nova_details)
        turnTo(NovaExamples.asking)
        assertFocused(R.string.nova_details)
        turnTo(NovaExamples.connected)

        rightTo(R.string.nova_send_test)
        press(Key.DirectionCenter)
        assertEquals(string(R.string.nova_notice_test), asked.last())
        turnTo(NovaExamples.asking)
        assertFocused(R.string.nova_send_test) // it is only being sent
        turnTo(NovaExamples.silent)
        assertFocused(R.string.nova_reconnect)

        // Details keeps it, also as it becomes the first; and so does a choice, whatever happens over it.
        rightTo(R.string.nova_details)
        turnTo(NovaExamples.connected)
        assertFocused(R.string.nova_details)
        press(Key.DirectionDown)
        turnTo(NovaExamples.failed)
        assertOnChoice(R.string.nova_choice_space)
        // One this NOVA does not have gives it to the first place, and Up from the other goes to a button that is still there.
        turnTo(NovaExamples.connected)
        turnTo(NovaExamples.older)
        assertFocused(R.string.nova_details)
        turnTo(NovaExamples.connected)
        rightTo(R.string.nova_check_again)
        press(Key.DirectionDown)
        turnTo(NovaExamples.silent)
        press(Key.DirectionUp)
        assertFocused(R.string.nova_reconnect)

        // The newest version is asked for: the button gives way to the steps.
        turnTo(NovaExamples.inexact)
        rightTo(R.string.nova_install_newest)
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

    // The press that opened the page, bounced, does not open the Details of the NOVA it found.
    @Test
    fun theFirstButtonWaitsAMomentAfterThePageOpens() {
        rule.mainClock.autoAdvance = false // the page's own animations would pass that moment
        page(NovaExamples.opening)
        turnTo(NovaExamples.connected)
        rule.mainClock.advanceTimeBy(100)
        assertFocused(R.string.nova_details)
        press(Key.DirectionCenter)
        rule.mainClock.advanceTimeBy(100)
        assertFocused(R.string.nova_details)
        rule.mainClock.autoAdvance = true
        passPressAgain()
        press(Key.DirectionCenter)
        assertFocused(R.string.sheet_close)
    }

    @Test
    fun theOneQuestionSaysItAllOnTheSafeAnswer() {
        page(NovaExamples.confirms)
        press(Key.DirectionCenter) // the press that opened the page, bounced: no answer
        passPressAgain()
        assertEquals(emptyList<String>(), asked)
        for (text in listOf("github.com/NosferatuZodd7/NOVA-HEN", "GPL-3.0-or-later", string(R.string.nova_lan_explain), string(R.string.nova_offer_explain))) rule.onNodeWithText(text).assertExists()
        assertFocused(R.string.consoles_add_cancel)
        back()
        assertEquals(listOf("decline"), asked)
        assertFocused(R.string.nova_connect)
        turnTo(NovaExamples.confirms)
        passPressAgain()
        press(Key.DirectionCenter)
        assertEquals(listOf("decline", "decline"), asked)
        turnTo(NovaExamples.confirms)
        press(Key.DirectionRight)
        assertFocused(R.string.nova_lan_accept)
        press(Key.DirectionCenter)
        rule.waitForIdle()
        assertEquals(listOf("decline", "decline", "connect true"), asked)
        assertFocused(R.string.nova_connect)
    }

    @Test
    fun whichOfNovasSettingsStayIsAskedAndBackIsNeither() {
        page(NovaExamples.settingsDiffer)
        assertFocused(R.string.nova_settings_keep)
        press(Key.DirectionRight)
        assertFocused(R.string.nova_settings_bring_back)
        press(Key.DirectionCenter)
        rule.waitForIdle()
        turnTo(NovaExamples.settingsDiffer)
        press(Key.DirectionCenter)
        rule.waitForIdle()
        turnTo(NovaExamples.settingsDiffer)
        back()
        // The same with a button, from either answer.
        for (way in listOf(listOf(Key.DirectionUp), listOf(Key.DirectionRight, Key.DirectionUp))) {
            turnTo(NovaExamples.settingsDiffer)
            way.forEach(::press)
            assertFocused(R.string.nova_settings_not_now)
            press(Key.DirectionCenter)
            rule.waitForIdle()
        }
        assertEquals(listOf("BringBack", "KeepThere", "Ask", "Ask", "Ask"), asked)
        absent(R.string.nova_settings_question)
    }

    @Test
    fun forgettingAsksFirstAndIsOnlyInTheDetails() {
        page(NovaExamples.connected)
        openDetails()
        press(Key.DirectionUp)
        assertFocused(R.string.nova_forget)
        press(Key.DirectionDown)
        assertFocused(R.string.sheet_close) // the way there and back
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertFocused(R.string.consoles_add_cancel)
        press(Key.DirectionCenter)
        assertFocused(R.string.nova_forget)
        press(Key.DirectionCenter)
        assertFocused(R.string.consoles_add_cancel)
        back() // a no as well, to what asked it, and again to what opened that
        assertFocused(R.string.nova_forget)
        back()
        assertFocused(R.string.nova_details)
        openDetails()
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        rule.waitForIdle()
        assertEquals(listOf("details", "details", "forget"), asked)
        turnTo(NovaExamples.unpaired)
        assertFocused(R.string.nova_pair)
        openDetails()
        absent(R.string.nova_forget)
    }

    @Test
    fun theDetailsAreReadAgainEachTimeTheyAreOpened() {
        page(NovaExamples.connected)
        repeat(2) {
            assertEquals(it, asked.size)
            openDetails()
            back()
            assertFocused(R.string.nova_details)
        }
        assertEquals(listOf("details", "details"), asked)
    }

    // Regression: the code came under the details, and closing them left nothing with the focus.
    @Test
    fun theCodeThatCameUnderTheDetailsGetsTheFocus() {
        page(NovaExamples.unpaired)
        turnTo(NovaExamples.unpaired.copy(acting = true))
        openDetails()
        turnTo(NovaExamples.unpaired.copy(step = NovaStep.EnterCode))
        back()
        typeCode("1")
        okKeypad()
    }

    // The picture has the console at the left and this TV at the right, and the texts say so: no language turns them round.
    @Test
    fun aRightToLeftLanguageLeavesThePageAsItIs() {
        store.credential = DeviceCredential("dev-1", TEST_SECRET, setOf(Scope.READ_SYSTEM))
        show(LayoutDirection.Rtl)
        val middle = rule.onAllNodes(isRoot()).fetchSemanticsNodes().first().size.width / 2
        assertTrue(rule.onNodeWithText(string(R.string.nova_disk_internal)).fetchSemanticsNode().boundsInRoot.right < middle)
        assertTrue(rule.onNodeWithText(string(R.string.nova_details)).fetchSemanticsNode().boundsInRoot.right < middle)
    }

    // While the page asks the console something its row is the one from before: Details is still what opened them.
    @Test
    fun theDetailsGiveTheFocusBackAlsoWhileThePageIsAsking() {
        page(NovaExamples.unpaired)
        turnTo(NovaExamples.unpaired.copy(acting = true))
        openDetails()
        back()
        assertFocused(R.string.nova_details)
        turnTo(NovaExamples.unpaired)
        openDetails()
        turnTo(NovaExamples.unpaired.copy(acting = true)) // under the sheet
        back()
        assertFocused(R.string.nova_details)
    }

    @Test
    fun theDetailsSayWhetherThisTvIsPairedAndWhatTheAppCanDo() {
        page(NovaExamples.opening)
        openDetails()
        absent(R.string.nova_not_paired) // not known yet
        turnTo(NovaExamples.unpaired)
        rule.onNode(hasText(string(R.string.nova_this_tv)) and hasText(string(R.string.nova_not_paired))).assertExists()
        rule.onNodeWithText(string(R.string.nova_details_none)).assertExists()
        turnTo(NovaExamples.connected)
        rule.onNode(hasText(string(R.string.nova_this_tv)) and hasText(string(R.string.nova_paired))).assertExists()
        for (id in listOf(R.string.nova_can_see, R.string.nova_can_notify, R.string.nova_cannot_files, R.string.nova_not_encrypted, R.string.nova_tried, R.string.nova_on_the_pc)) rule.onNodeWithText(string(id)).assertExists()
        // A disk that is not there is said here, and has no place on the page.
        rule.onNode(hasText(string(R.string.nova_disk_external)) and hasText(string(R.string.nova_disk_absent))).assertExists()
        back()
        absent(R.string.nova_disk_external)
    }

    // Before the first connection, what NOVA is and what to know before it, without a press.
    @Test
    fun beforeTheFirstConnectionThePageSaysWhatNovaIs() {
        page(NovaExamples.notConnected)
        for (id in listOf(R.string.nova_what, R.string.nova_cannot_files, R.string.nova_not_encrypted, R.string.nova_tried)) shown(string(id))
        turnTo(NovaExamples.silent)
        absent(R.string.nova_what)
    }

    @Test
    fun talkBackHearsTheStateAsAHeadingAndWhatChangesAndNotTheCable() {
        page(NovaExamples.inexact)
        val heading = rule.onNode(hasText(string(R.string.nova_title, "Sala PS4")) and hasText(string(R.string.nova_state_on))).fetchSemanticsNode().config
        assertTrue(SemanticsProperties.Heading in heading && SemanticsProperties.LiveRegion in heading)
        assertTrue(SemanticsProperties.LiveRegion in rule.onNodeWithText(string(R.string.nova_say_inexact)).fetchSemanticsNode().config)
        for (id in listOf(R.string.nova_space, R.string.nova_choices)) assertTrue(SemanticsProperties.Heading in rule.onNodeWithContentDescription(string(id)).fetchSemanticsNode().config)
        assertTrue(SemanticsProperties.HideFromAccessibility in rule.onNode(SemanticsMatcher.keyIsDefined(CableMoves)).fetchSemanticsNode().config)
        rule.onNodeWithContentDescription(string(R.string.nova_check_again)).assertIsDisplayed() // an icon alone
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
        shown(string(R.string.nova_say_waiting))
        shown(string(R.string.nova_step_action, string(R.string.nova_connect))) // the notices need their permission too
        absent(R.string.nova_send_test)
        turnTo(NovaExamples.waiting.copy(acting = true))
        shown(string(R.string.nova_step_restart))
        // None runs there: nothing to restart, it goes along with the NOVA that is sent.
        for (silent in listOf(NovaExamples.silentWaiting, NovaExamples.silentWaiting.copy(note = NovaExamples.failed.note, facts = NovaExamples.failed.facts))) {
            turnTo(silent)
            absent(R.string.nova_step_restart)
            absent(R.string.nova_space_waiting)
            shown(string(R.string.nova_disk_waiting))
            shown(string(R.string.nova_space_not_yet))
            assertFocused(R.string.nova_reconnect)
        }
        turnTo(NovaExamples.connected)
        absent(R.string.nova_step_restart)
    }

    @Test
    fun aChoiceThatNovaDidNotStartWithSaysThatItNeedsARestart() {
        page(NovaExamples.bothOff)
        shown(string(R.string.nova_choice_restart))
        for (other in listOf(NovaExamples.connected, NovaExamples.turnedOff, NovaExamples.waiting, NovaExamples.silent)) { // its NOVA has it on, or it is said already
            turnTo(other)
            rule.onAllNodesWithText(string(R.string.nova_choice_restart), substring = true).assertCountEquals(0)
        }
        // Also beside other good news, where the general sentence gives it its place.
        turnTo(NovaExamples.bothOffKept)
        shown(string(R.string.nova_connected_kept, "0.1.0-dev.5"))
        shown(string(R.string.nova_choice_restart))
        rule.onAllNodesWithText(string(R.string.nova_connected), substring = true).assertCountEquals(0)
    }

    @Test
    fun theTestNoticesResultGoesWithTheConnection() {
        page(NovaExamples.noticeSent)
        shown(string(R.string.nova_notice_sent))
        turnTo(NovaExamples.silent.copy(noticeNote = NovaExamples.noticeSent.noticeNote))
        shown(string(R.string.nova_say_silent))
        rule.onAllNodesWithText(string(R.string.nova_notice_sent), substring = true).assertCountEquals(0)
    }

    @Test
    fun theStepsAreIntroducedAlsoUnderAnError() {
        page(NovaExamples.waitingUnwritten)
        shown(string(R.string.nova_setup_files))
        shown(string(R.string.nova_say_to_work))
        rule.onAllNodesWithText(string(R.string.nova_say_waiting), substring = true).assertCountEquals(0) // it was not saved
        turnTo(NovaExamples.inexact.copy(note = NovaExamples.waitingUnwritten.note))
        shown(string(R.string.nova_setup_files))
        rule.onAllNodesWithText(string(R.string.nova_say_to_update), substring = true).assertCountEquals(0)
        rightTo(R.string.nova_install_newest)
        press(Key.DirectionCenter)
        shown(string(R.string.nova_say_to_update))
    }

    @Test
    fun aCancelledJobSaysThatItIsStopping() {
        page(NovaExamples.downloading)
        shown(string(R.string.nova_say_untouched))
        turnTo(NovaExamples.cancelling)
        shown(string(R.string.nova_say_cancelling))
        shown(string(R.string.nova_state_working))
        absent(R.string.nova_state_connecting)
        rule.onAllNodesWithText(string(R.string.nova_say_goes_on), substring = true).assertCountEquals(0)
        turnTo(NovaExamples.sending)
        shown(string(R.string.nova_say_goes_on))
    }

    @Test
    fun theDisksKeepTheirPlaces() {
        page(NovaExamples.reading)
        val internal = { rule.onNode(hasText(string(R.string.nova_disk_internal))).fetchSemanticsNode().boundsInRoot }
        shown(string(R.string.nova_disk_reading))
        val at = internal()
        // The external one was quicker to say that it is not there.
        turnTo(NovaExamples.connected.copy(disks = listOf(NovaDisk("external", null))))
        rule.onNode(hasText(string(R.string.nova_disk_internal)) and hasText(string(R.string.nova_disk_reading))).assertIsDisplayed()
        turnTo(NovaExamples.connected)
        assertEquals(at, internal())
        rule.onNode(hasText(string(R.string.nova_disk_internal)) and hasText("120.4\u00A0GB") and hasText("free of 395.2\u00A0GB")).assertIsDisplayed()
        shown(string(R.string.nova_disk_ps4))
        shown(string(R.string.nova_space_live))
        // No answer for a while: the number goes, the disk does not.
        turnTo(NovaExamples.silent)
        assertEquals(at, internal())
        rule.onNode(hasText(string(R.string.nova_disk_internal)) and hasText(string(R.string.nova_disk_unread)) and hasText(string(R.string.nova_space_back))).assertIsDisplayed()
        turnTo(NovaExamples.oneLost)
        rule.onNode(hasText(string(R.string.nova_disk_external)) and hasText(string(R.string.nova_disk_unread))).assertIsDisplayed()
        rule.onNode(hasText(string(R.string.nova_disk_usb)) and hasText("41.7\u00A0GB free of 58.6\u00A0GB")).assertIsDisplayed()
        turnTo(NovaExamples.turnedOff)
        shown(string(R.string.nova_disk_off))
        shown(string(R.string.nova_space_off))
    }

    // NOVA answered and refused this TV: pairing brings the number back, not an answer to wait for.
    @Test
    fun theNoteBesideTheDiskPromisesOnlyWhatIsStillToCome() {
        page(NovaExamples.refused)
        shown(string(R.string.nova_disk_unread))
        fun none(vararg ids: Int) = ids.forEach { rule.onAllNodesWithText(string(it), substring = true).assertCountEquals(0) }
        none(R.string.nova_space_back)
        // Its last number, for the seconds it still holds: nothing updates it.
        turnTo(NovaExamples.silent.copy(disks = NovaExamples.connected.disks))
        shown(string(R.string.nova_space_back))
        none(R.string.nova_space_live)
        turnTo(NovaExamples.waitingRefused)
        none(R.string.nova_space_not_yet)
        turnTo(NovaExamples.waiting)
        shown(string(R.string.nova_space_waiting))
        // The steps are not on the page while the settings are written.
        turnTo(NovaExamples.writing)
        shown(string(R.string.nova_disk_waiting))
        none(R.string.nova_step_restart, R.string.nova_space_waiting, R.string.nova_space_not_yet)
    }

    // More disks than the page has room for: it scrolls, and nothing is lost from it.
    @Test
    fun aConsoleWithManyDisksScrollsToTheLast() {
        page(NovaExamples.connected.copy(disks = NovaExamples.three.disks + (1..6).map { NovaDisk("usb$it", DiskSpace(41_700_000_000, 58_600_000_000)) }))
        val last = rule.onNode(hasText(string(R.string.nova_disk_usb_n, 7)))
        repeat(2) { press(Key.DirectionDown) }
        last.assertIsDisplayed()
        repeat(2) { press(Key.DirectionUp) }
        shown(string(R.string.nova_state_on))
        assertFocused(R.string.nova_details)
    }

    // A long name goes as far as its end of the cable lets it, on two lines, and both ends stay level.
    @Test
    fun aLongConsoleNameLeavesTheCableLevel() {
        page(NovaExamples.connected, NovaExamples.ps4.copy(name = LONG_NAME))
        rule.assertNovaPage("long name", rule.activity, UiSize.Medium, whole = true)
    }

    @Test
    fun aPs5HasNoSentenceAboutThePs4() {
        page(NovaExamples.connected, NovaExamples.ps5)
        rule.onNodeWithText("PS5", useUnmergedTree = true).assertIsDisplayed()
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

    // Without the test's clock running by itself: a wave goes along the cable for each answer, and then nothing asks for a frame.
    @Test
    fun aWaveGoesAlongTheCableForEachAnswerOnly() {
        page(NovaExamples.connected)
        assertFalse(moves())
        rule.mainClock.autoAdvance = false
        fun after(ms: Long) = rule.mainClock.advanceTimeBy(ms).let { moves() }
        assertFalse(after(10_000))
        turnTo(NovaExamples.connected.copy(readings = 1)) // with the same numbers
        assertTrue(after(100))
        assertTrue(after(1_500))
        assertFalse(after(500))
        assertFalse(after(10_000))
    }

    @Test
    fun underASheetTheCableKeepsStill() {
        page(NovaExamples.sending)
        assertTrue(moves())
        rightTo(R.string.nova_details)
        press(Key.DirectionCenter)
        assertFocused(R.string.sheet_close)
        assertFalse(moves())
        back()
        assertTrue(moves())
    }

    // The offer is no headline: the state stays, and the steps are a press away.
    @Test
    fun aNewerVersionIsALineAndItsStepsAreInASheet() {
        page(NovaExamples.update)
        shown(string(R.string.nova_state_on))
        shown(rule.activity.getString(R.string.nova_update_available, "0.1.0-dev.5"))
        shown(string(R.string.nova_update_no_hurry))
        absent(R.string.nova_step_restart)
        assertFocused(R.string.nova_update_how)
        passPressAgain()
        press(Key.DirectionCenter)
        assertFocused(R.string.sheet_close)
        assertTrue(asked.isEmpty())
        shown(string(R.string.nova_update_title))
        rule.onAllNodesWithText("0.1.0-dev.4").assertCountEquals(2) // over the state, and in the sheet
        shown(string(R.string.nova_step_restart))
        shown(rule.activity.getString(R.string.nova_update_step, string(R.string.nova_update)))
        press(Key.DirectionCenter)
        assertFocused(R.string.nova_update_how)
        // Once the console has restarted nothing answers, and the button the steps name is there.
        turnTo(NovaExamples.silentNewer)
        shown(rule.activity.getString(R.string.nova_say_silent_newer, "0.1.0-dev.5"))
        assertFocused(R.string.nova_update)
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
    fun theCodesTwoPanelsEndAtOneHeight() {
        page(NovaExamples.code())
        fun bottom(@StringRes id: Int) = rule.onNodeWithText(string(id)).fetchSemanticsNode().boundsInRoot.bottom
        assertEquals(bottom(R.string.keypad_ok), bottom(R.string.consoles_add_cancel), 1f)
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun theCodesPageIsWholeAtEverySize() {
        var size by mutableStateOf(UiSize.Small)
        rule.setContent {
            OrbisLinkTvTheme(size, Appearance()) { CompositionLocalProvider(LocalTopInset provides 72.dp) {
                Box(Modifier.padding(overscanPadding())) { NovaScreen(NovaExamples.ps4, NovaExamples.code(), events, onDone = {}) }
            } }
        }
        for (each in UiSize.entries) {
            size = each
            rule.waitForIdle()
            assertEquals("$each", 0f, rule.onNode(hasScrollAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].maxValue())
        }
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
