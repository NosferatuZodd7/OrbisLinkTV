package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Registration
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnavailableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnreadableException
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * The focus while the Consoles screen changes under it: a search that ends, a console that changes state, a banner or a
 * card that goes away, a busy registration, and keys pressed while the cross-fades run. Each test presses what the user
 * presses and checks the focus is on the control the user expects. "<nothing>" is a focus lost: on a TV the window
 * then hands it to the top bar (see OrbisLinkTvAppTest.ok).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class FocusUnderStateChangeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val sala = Console("C0FFEE000010", "PS4 Sala", "192.0.2.10", ConsoleState.Ready, isPs5 = false, systemVersion = "08000000")

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun show(repository: RemotePlayRepository, receive: Boolean = false, tip: Boolean = false) {
        val viewModel = ConsolesViewModel(repository, Dispatchers.Unconfined)
        val tab = FocusRequester()
        rule.setContent {
            OrbisLinkTvTheme {
                Row {
                    Button(onClick = {}, modifier = Modifier.focusRequester(tab)) { Text("Tab") }
                    ConsolesRoute(viewModel, onReceiveFromPc = if (receive) ({}) else null, onRemoveTip = if (tip) ({}) else null)
                }
            }
            LaunchedEffect(Unit) { tab.requestFocus() }
        }
        rule.waitForIdle()
    }

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    /** The focused node's text or, for a tile or a folded button, its description; "<nothing>" when no node has it. */
    private fun focused(): String {
        rule.waitForIdle()
        val node = rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull() ?: return "<nothing>"
        return node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString()
            ?: "<unnamed>"
    }

    private fun assertFocused(@StringRes id: Int, vararg args: Any) = assertEquals(string(id, *args), focused())

    private fun moveTo(key: Key, @StringRes id: Int) {
        repeat(6) { if (focused() != string(id)) press(key) }
        assertFocused(id)
    }

    private fun enter() = press(Key.DirectionRight)

    private val Digits = listOf(Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)

    // 1. The empty screen: Search again is the hero's second action; a failed search moves it to the primary slot, and
    // Add by address takes its place under the focus.
    @Test
    fun aFailedSearchKeepsTheFocusOnSearchAgain() {
        val repository = FakeRemotePlayRepository()
        show(repository)
        enter()
        assertFocused(R.string.consoles_add_by_address)
        press(Key.DirectionRight)
        assertFocused(R.string.consoles_search_again)
        repository.discovered = Result.failure(IOException("no network"))
        press(Key.DirectionCenter)
        assertFocused(R.string.consoles_search_again)
    }

    // 2. A search from the empty screen that finds a registered console: the button under the focus becomes Payloads,
    // so a second OK (the user presses again, as nothing seemed to happen) opens the payload menu.
    @Test
    fun aSearchThatFindsAConsoleLeavesTheFocusOnItsPrimarySlot() {
        val repository = FakeRemotePlayRepository().apply { registered += sala.id }
        show(repository)
        enter()
        press(Key.DirectionRight)
        assertFocused(R.string.consoles_search_again)
        repository.discovered = Result.success(listOf(sala))
        press(Key.DirectionCenter)
        assertEquals(sala.name, rule.onAllNodes(androidx.compose.ui.test.isHeading()).fetchSemanticsNodes().single().config[SemanticsProperties.Text].joinToString())
        assertFocused(R.string.hero_play)
    }

    // 3. Receive from PC is the empty hero's last action; a search that ends meanwhile with an unregistered console
    // leaves the hero ⋯ alone, and the focused button is gone.
    @Test
    fun aSearchThatRemovesTheFocusedReceiveButtonKeepsTheFocusInTheHero() {
        val repository = FakeRemotePlayRepository()
        show(repository, receive = true)
        enter()
        press(Key.DirectionRight)
        repository.discoveryGate = CompletableDeferred()
        press(Key.DirectionCenter) // Search again: the search waits
        press(Key.DirectionRight)
        assertFocused(R.string.receive_from_pc)
        repository.discovered = Result.success(listOf(sala))
        repository.discoveryGate!!.complete(Unit)
        assertFocused(R.string.hero_register)
    }

    // 4. The failed-search hero: Search again is the primary slot. Pressed, it says Add by address while it searches, so
    // a second OK opens the add form.
    @Test
    fun searchAgainInThePrimarySlotKeepsItsLabelWhileSearching() {
        val repository = FakeRemotePlayRepository(Result.failure(IOException("no network")))
        show(repository)
        enter()
        assertFocused(R.string.consoles_search_again)
        repository.discoveryGate = CompletableDeferred()
        press(Key.DirectionCenter)
        assertFocused(R.string.consoles_search_again)
        press(Key.DirectionCenter) // again, while it searches
        assertTrue("the add form opened", rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty())
        repository.discoveryGate!!.complete(Unit)
    }

    // 5. The tip card under the row hides on a search error; focused, the focus went with it.
    @Test
    fun aFailedSearchThatHidesTheFocusedTipCardSendsTheFocusBackToTheRow() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(sala))).apply { registered += sala.id }
        show(repository, tip = true)
        enter()
        press(Key.DirectionDown)
        moveTo(Key.DirectionRight, R.string.consoles_search_again) // the row's Search again tile
        repository.discoveryGate = CompletableDeferred()
        repository.discovered = Result.failure(IOException("no network"))
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        assertEquals(string(R.string.promo_pc_card_description), focused())
        repository.discoveryGate!!.complete(Unit)
        assertFocused(R.string.consoles_search_again)
    }

    // 6. A console that wakes while its sheet is open on Wake: the sheet loses Wake, and Stream settings is its first action.
    @Test
    fun aConsoleThatWakesWhileItsSheetIsOnWakeMovesTheFocusToItsFirstAction() {
        val standby = sala.copy(state = ConsoleState.Standby)
        val repository = FakeRemotePlayRepository(Result.success(listOf(standby))).apply { registered += sala.id }
        show(repository)
        enter()
        assertFocused(R.string.hero_wake_and_play)
        press(Key.DirectionDown)
        moveTo(Key.DirectionRight, R.string.consoles_search_again)
        repository.discoveryGate = CompletableDeferred()
        press(Key.DirectionCenter)
        repeat(2) { press(Key.DirectionLeft) } // back to the console's tile
        press(Key.Menu)
        assertFocused(R.string.console_wake)
        repository.discovered = Result.success(listOf(sala)) // now ready
        repository.discoveryGate!!.complete(Unit)
        assertEquals(string(R.string.session_settings) + ", 720p · 60 fps · Auto · H.264", focused()) // a ready console's first action
    }

    // 7. Registering: the keypad is disabled while the console answers. The focus stays in the form.
    @Test
    fun theFocusStaysOnTheKeypadWhileRegistering() {
        val fake = FakeRemotePlayRepository(Result.success(listOf(sala)))
        val gate = CompletableDeferred<Unit>()
        val repository = object : RemotePlayRepository by fake {
            override suspend fun registerConsole(console: Console, pin: String, accountId: String): Result<Registration> {
                gate.await()
                return fake.registerConsole(console, pin, accountId)
            }
        }
        show(repository)
        enter()
        assertFocused(R.string.hero_register)
        press(Key.DirectionCenter)
        assertFocused(R.string.register_account_new)
        press(Key.DirectionCenter)
        press(Key.Five)
        okKeypad()
        "12345678".forEach { press(Digits[it - '0']) }
        okKeypad() // the console is asked; the keypad waits
        rule.onNodeWithTextExists(string(R.string.register_in_progress))
        assertFocused(R.string.keypad_ok)
        gate.complete(Unit)
        assertFocused(R.string.hero_play)
    }

    private fun okKeypad() {
        repeat(3) { press(Key.DirectionDown) }
        repeat(2) { press(Key.DirectionRight) }
        assertFocused(R.string.keypad_ok)
        press(Key.DirectionCenter)
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onNodeWithTextExists(text: String) =
        assertTrue("\"$text\" shown", onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().isNotEmpty())

    // 8. The store banner's Retry: once the store answers the banner goes, and the focused Retry with it.
    @Test
    fun aRetryThatClearsTheStoreBannerKeepsTheFocusInTheHero() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(sala))).apply {
            registered += sala.id
            registrationsFailure = CredentialsUnavailableException(IOException("locked"))
        }
        show(repository)
        enter()
        moveTo(Key.DirectionUp, R.string.store_retry)
        repository.registrationsFailure = null
        press(Key.DirectionCenter)
        assertTrue("the banner is gone", rule.onAllNodes(androidx.compose.ui.test.hasText(string(R.string.store_retry))).fetchSemanticsNodes().isEmpty())
        assertFocused(R.string.hero_play)
    }

    // 9. Forget all registrations → Cancel: one level back, on the button that asked.
    @Test
    fun cancellingForgetAllReturnsToItsButton() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(sala))).apply {
            registrationsFailure = CredentialsUnreadableException(IOException("bad key"))
        }
        show(repository)
        enter()
        moveTo(Key.DirectionUp, R.string.store_forget_all)
        press(Key.DirectionCenter)
        assertFocused(R.string.consoles_add_cancel)
        press(Key.DirectionCenter)
        assertFocused(R.string.store_forget_all)
        // Confirmed, the banner goes: the primary slot.
        press(Key.DirectionCenter)
        moveTo(Key.DirectionRight, R.string.store_forget_all_confirm)
        repository.registrationsFailure = null
        press(Key.DirectionCenter)
        assertFocused(R.string.hero_register)
    }

    // Verified: a search that changes the focused tile's console (standby → ready) and adds one keeps the tile; one that
    // changes the hero's state keeps Payloads; the primary slot's label follows the state in place.
    @Test
    fun aSearchThatChangesConsolesKeepsTheFocusedTileAndAction() {
        val second = Console("C0FFEE000011", "PS5 Quarto", "192.0.2.11", ConsoleState.Standby, isPs5 = true, systemVersion = "09000000")
        val repository = FakeRemotePlayRepository(Result.success(listOf(sala.copy(state = ConsoleState.Standby)))).apply { registered += sala.id }
        show(repository)
        enter()
        assertFocused(R.string.hero_wake_and_play)
        press(Key.DirectionRight)
        assertFocused(R.string.console_payloads)
        // Search from the row, then back up onto Payloads while it runs.
        press(Key.DirectionDown)
        moveTo(Key.DirectionRight, R.string.consoles_search_again)
        repository.discoveryGate = CompletableDeferred()
        press(Key.DirectionCenter)
        press(Key.DirectionUp)
        moveTo(Key.DirectionRight, R.string.console_payloads)
        repository.discovered = Result.success(listOf(sala, second))
        repository.discoveryGate!!.complete(Unit)
        assertFocused(R.string.console_payloads)
        press(Key.DirectionLeft)
        assertFocused(R.string.hero_play) // the same slot, now Play

        // A tile focused while the search changes its console and the other one.
        press(Key.DirectionDown)
        assertFocused(R.string.consoles_search_again) // the tile focused last
        repository.discoveryGate = CompletableDeferred()
        repository.discovered = Result.success(listOf(sala.copy(state = ConsoleState.Standby), second.copy(state = ConsoleState.Ready)))
        press(Key.DirectionCenter)
        repeat(4) { if (!focused().startsWith(sala.name)) press(Key.DirectionLeft) }
        assertTrue(focused(), focused().startsWith(sala.name))
        repository.discoveryGate!!.complete(Unit)
        assertTrue(focused(), focused().startsWith(sala.name))
    }

    // Verified: keys pressed while the hero cross-fades (150 ms) and the debounce runs land where the D-pad says.
    @Test
    fun keysPressedDuringTheHeroCrossFadeLandWhereTheyShould() {
        val second = Console("C0FFEE000011", "PS5 Quarto", "192.0.2.11", ConsoleState.Ready, isPs5 = true, systemVersion = "09000000")
        val repository = FakeRemotePlayRepository(Result.success(listOf(sala, second))).apply { registered += sala.id; registered += second.id }
        show(repository)
        enter()
        rule.mainClock.autoAdvance = false
        press(Key.DirectionDown)
        press(Key.DirectionRight) // PS5 Quarto
        rule.mainClock.advanceTimeBy(HERO_DEBOUNCE_MS + 32) // the hero swaps: its cross-fade starts
        rule.mainClock.advanceTimeBy(48) // mid-fade
        press(Key.DirectionLeft) // PS4 Sala, a new debounce
        rule.mainClock.advanceTimeBy(HERO_DEBOUNCE_MS + 64)
        press(Key.DirectionUp) // mid-fade again
        rule.mainClock.advanceTimeBy(16)
        press(Key.DirectionRight) // twice fast
        press(Key.DirectionRight)
        rule.mainClock.autoAdvance = true
        assertEquals(string(R.string.hero_more_for, sala.name), focused())
    }

    // Verified: the placeholders end (the first discovery answers) while the user presses keys: the focus lands on the
    // primary slot in the first frame, and each Right pressed during the 150 ms cross-fade then moves it once.
    @Test
    fun keysPressedWhileThePlaceholdersEndLandOnThePrimarySlot() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(sala))).apply { registered += sala.id; discoveryGate = CompletableDeferred() }
        show(repository)
        rule.mainClock.autoAdvance = false
        press(Key.DirectionRight)
        assertEquals("Tab", focused())
        repository.discoveryGate!!.complete(Unit)
        rule.mainClock.advanceTimeBy(48)
        press(Key.DirectionRight)
        rule.mainClock.advanceTimeBy(48)
        press(Key.DirectionRight)
        rule.mainClock.autoAdvance = true
        assertEquals(string(R.string.hero_more_for, sala.name), focused())
    }
}
