package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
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

// Same 1080p TV qualifiers as OrbisLinkTvAppTest. A button left of the screen stands in for the side rail.
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ConsolesScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun show(repository: FakeRemotePlayRepository, receive: Boolean = true) {
        val viewModel = ConsolesViewModel(repository, Dispatchers.Unconfined)
        val tab = FocusRequester()
        rule.setContent {
            OrbisLinkTvTheme {
                Row {
                    Button(onClick = {}, modifier = Modifier.focusRequester(tab)) { Text("Tab") }
                    ConsolesRoute(viewModel, onReceiveFromPc = if (receive) ({}) else null)
                }
            }
            LaunchedEffect(Unit) { tab.requestFocus() }
        }
        rule.onNode(isFocused()).assertTextEquals("Tab")
    }

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    // hasText, not assertTextEquals: the add card also carries a hint under its label.
    private fun assertFocused(@StringRes id: Int) = rule.onNode(isFocused()).assert(hasText(string(id)))

    // No consoles: entering lands on Search again; the add card is the only card, below it.
    private fun openAddForm() {
        press(Key.DirectionRight)
        assertFocused(R.string.consoles_search_again)
        press(Key.DirectionDown)
        assertFocused(R.string.consoles_add_by_address)
        press(Key.DirectionCenter)
        rule.onNode(isFocused()).assert(hasSetTextAction())
    }

    /** Types into the focused field and presses the form's Add button with the D-pad. */
    private fun submit(address: String) {
        rule.onNode(isFocused()).performTextReplacement(address)
        press(Key.DirectionDown)
        assertFocused(R.string.consoles_add_confirm)
        press(Key.DirectionCenter)
    }

    @Test
    fun listShowsEachConsoleAndDpadReachesTheListAndTheActions() {
        show(FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4))))
        rule.onNode(hasText("PS5") and hasText("192.0.2.20")).assertIsDisplayed()
        rule.onNode(hasText("PS4") and hasText("192.0.2.31")).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.console_ready)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.console_standby)).assertIsDisplayed()
        rule.onNodeWithText("2 consoles · 1 ready · 0 registered on this TV").assertIsDisplayed()

        // Entering the screen lands on the first console, not on the actions above it; the add card ends the row.
        press(Key.DirectionRight)
        rule.onNode(isFocused()).assert(hasText(Ps5.name))
        press(Key.DirectionRight)
        rule.onNode(isFocused()).assert(hasText(Ps4.name))
        press(Key.DirectionRight)
        assertFocused(R.string.consoles_add_by_address)
        // Up from the grid reaches the header's actions (here the nearer, Search again), right of the title.
        press(Key.DirectionUp)
        assertFocused(R.string.consoles_search_again)
        press(Key.DirectionRight)
        assertFocused(R.string.receive_from_pc)
        press(Key.DirectionLeft)
        assertFocused(R.string.consoles_search_again)
        press(Key.DirectionDown) // back to the card under it
        assertFocused(R.string.consoles_add_by_address)
    }

    @Test
    fun withoutTheExperimentalTransferTheActionsRowHasNoReceiveButton() {
        show(FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4))), receive = false)
        press(Key.DirectionRight)
        rule.onNode(isFocused()).assert(hasText(Ps5.name))
        press(Key.DirectionUp)
        assertFocused(R.string.consoles_search_again) // the only action now
        assertTrue(rule.onAllNodesWithText(string(R.string.receive_from_pc)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun loadingThenListKeepsTheFocus() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { discoveryGate = CompletableDeferred() }
        show(repository)
        rule.onNodeWithText(string(R.string.consoles_searching)).assertIsDisplayed()
        press(Key.DirectionRight)
        assertFocused(R.string.consoles_search_again)

        repository.discoveryGate!!.complete(Unit)
        rule.onNodeWithText(Ps5.name).assertIsDisplayed()
        assertFocused(R.string.consoles_search_again)
    }

    @Test
    fun emptyStateFocusesSearchAgainWhichSearchesAgain() {
        val repository = FakeRemotePlayRepository()
        show(repository)
        rule.onNodeWithText(string(R.string.consoles_empty)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.consoles_add_by_address)).assertIsDisplayed()

        press(Key.DirectionRight)
        assertFocused(R.string.consoles_search_again)
        press(Key.DirectionCenter)
        assertEquals(2, repository.discoverCalls)
        assertFocused(R.string.consoles_search_again)
    }

    @Test
    fun errorStateIsShown() {
        show(FakeRemotePlayRepository(Result.failure(IllegalStateException("no network"))))
        rule.onNodeWithText(string(R.string.consoles_error_discovery)).assertIsDisplayed()
        press(Key.DirectionRight)
        assertFocused(R.string.consoles_search_again)
    }

    @Test
    fun addByAddressRejectsInvalidInputThenShowsTheRepositoryFailure() {
        val repository = FakeRemotePlayRepository()
        show(repository)
        openAddForm()

        submit("192.0.2.300")
        rule.onNodeWithText(string(R.string.consoles_address_invalid)).assertIsDisplayed()
        assertTrue(repository.addCalls.isEmpty())

        // Up leaves the buttons for the field; the field never traps the D-pad.
        press(Key.DirectionUp)
        rule.onNode(isFocused()).assert(hasSetTextAction())
        submit("192.0.2.40")
        assertEquals(listOf("192.0.2.40"), repository.addCalls)
        rule.onNodeWithText(string(R.string.consoles_no_answer, "192.0.2.40")).assertIsDisplayed()

        press(Key.DirectionRight)
        assertFocused(R.string.consoles_add_cancel)
        press(Key.DirectionCenter)
        rule.onNodeWithText(string(R.string.consoles_empty)).assertIsDisplayed()
        assertFocused(R.string.consoles_add_by_address)
    }

    @Test
    fun fieldLetsTheDpadOutAndBackClosesTheForm() {
        show(FakeRemotePlayRepository())
        openAddForm()
        // Up leaves the field for the actions row and Down comes back: the field does not trap the remote.
        press(Key.DirectionUp)
        assertFocused(R.string.consoles_search_again)
        press(Key.DirectionDown)
        rule.onNode(isFocused()).assert(hasSetTextAction())

        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText(string(R.string.consoles_empty)).assertIsDisplayed()
        assertFocused(R.string.consoles_add_by_address)
    }

    private fun softInputVisible(): Boolean {
        val imm = rule.activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        rule.waitForIdle()
        return org.robolectric.Shadows.shadowOf(imm).isSoftInputVisible
    }

    // Regression (seen on a TV): focusing the field popped the system keyboard by itself. Only Center opens it, and it
    // is gone once a submit from its Done moves the focus on, so it never sits over the registration keypad.
    @Test
    fun theSystemKeyboardOpensOnlyOnCenterAndClosesOnSubmit() {
        show(FakeRemotePlayRepository(Result.success(listOf(Ps5)), answers = mapOf(Ps5.address to Ps5)))
        openAddFormFromList()
        assertEquals(false, softInputVisible())
        press(Key.DirectionCenter)
        assertEquals(true, softInputVisible())
        rule.onNode(isFocused()).performTextReplacement(Ps5.address)
        rule.onNode(isFocused()).performImeAction()
        rule.onNode(isFocused()).assert(hasText(Ps5.name))
        assertEquals(false, softInputVisible())
    }

    @Test
    fun consoleFoundByScanAndByAddressIsListedOnce() {
        val woken = Ps5.copy(state = ConsoleState.Standby)
        show(FakeRemotePlayRepository(Result.success(listOf(Ps5)), answers = mapOf(Ps5.address to woken)))
        openAddFormFromList()
        submit(Ps5.address)

        rule.onAllNodesWithText(Ps5.name, substring = true).assertCountEquals(1)
        // The form closed by itself; focus lands on the (updated) first console.
        rule.onNode(isFocused()).assert(hasText(Ps5.name)).assert(hasText(string(R.string.console_standby)))
    }

    private fun openAddFormFromList() {
        press(Key.DirectionRight)
        rule.onNode(isFocused()).assert(hasText(Ps5.name))
        press(Key.DirectionRight) // the add card follows the last console
        assertFocused(R.string.consoles_add_by_address)
        press(Key.DirectionCenter)
        rule.onNode(isFocused()).assert(hasSetTextAction())
    }
}
