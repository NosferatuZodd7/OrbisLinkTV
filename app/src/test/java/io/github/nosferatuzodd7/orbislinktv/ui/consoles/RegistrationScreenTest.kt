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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.AccountId
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RegistrationException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RejectReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccountStore
import io.github.nosferatuzodd7.orbislinktv.ui.hideSoftInput
import io.github.nosferatuzodd7.orbislinktv.ui.softInputVisible
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.crypto.KeyGenerator

// A button left of the screen stands in for the top bar, as in ConsolesScreenTest.
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class RegistrationScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val tmp = TemporaryFolder()

    private val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4)))
    private val base64Of = { decimal: String -> AccountId.parse(decimal).getOrThrow().base64 }

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun accountStore(vararg accounts: PsnAccount): PsnAccountStore {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        return PsnAccountStore(tmp.root.resolve("accounts.bin")) { key }.apply { accounts.forEach(::save) }
    }

    private fun show(accounts: PsnAccountStore? = null, receive: Boolean = false) {
        val viewModel = ConsolesViewModel(repository, Dispatchers.Unconfined, accounts)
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

    private fun assertFocused(@StringRes id: Int) = rule.onNode(isFocused()).assertTextEquals(string(id))

    /** From the sheet's foot, where Wake has the focus, to the red line above it. */
    private fun upToForget() {
        repeat(3) { if (rule.onAllNodes(isFocused() and hasText(string(R.string.console_forget))).fetchSemanticsNodes().isEmpty()) press(Key.DirectionUp) }
        assertFocused(R.string.console_forget)
    }

    private fun typeDigits(digits: String) = digits.forEach { press(digitKey(it)) }

    private fun digitKey(c: Char) = listOf(
        Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine,
    )[c - '0']

    /** From the stand-in bar onto the billboard, down to the row, to the console at [index]: OK makes it the hero. */
    private fun open(index: Int) {
        press(Key.DirectionRight)
        press(Key.DirectionDown) // the first hero's tile, the first one
        repeat(index) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
    }

    /** Open an unregistered console and its registration page: with the experimental transfer off it opens on the form. */
    private fun openForRegistration(index: Int) {
        open(index)
        assertFocused(R.string.hero_register)
        press(Key.DirectionCenter)
        rule.onNodeWithText(string(R.string.register_step, 1, 2)).assertIsDisplayed()
    }

    private fun assertMoreFocused(name: String) = rule.onNode(isFocused()).assert(hasContentDescription(string(R.string.hero_more_for, name)))

    /** Confirm the keypad from its "1" key (where focus lands when a step opens): move to OK and press it.
     *  No climbing up first — above the keypad sit the account buttons, so Up would leave the grid. */
    private fun okKeypad() {
        repeat(3) { press(Key.DirectionDown) }
        repeat(2) { press(Key.DirectionRight) }
        rule.onNode(isFocused()).assertTextEquals(string(R.string.keypad_ok))
        press(Key.DirectionCenter)
    }

    @Test
    fun withTheExperimentalTransferTheRecommendedReceiveButtonIsFocusedFirstAndTheFormIsBelow() {
        show(receive = true)
        open(0)
        press(Key.DirectionCenter) // Register this TV
        assertFocused(R.string.receive_recommended)
        press(Key.DirectionDown)
        assertFocused(R.string.register_account_new)
        // A step change keeps the focus in the form, not on the recommended button.
        press(Key.DirectionCenter)
        rule.onNode(isFocused()).assertTextEquals("1")
        typeDigits("5")
        okKeypad()
        rule.onNode(isFocused()).assertTextEquals("1") // the PIN keypad
    }

    @Test
    fun theRowMarksTheConsolesThisTvIsNotRegisteredOn() {
        repository.registered += Ps4.id
        show()
        rule.onNode(hasContentDescription("${Ps4.name}, PS4, ${string(R.string.console_standby)}, ${Ps4.address}")).assertExists()
        rule.onNode(hasContentDescription("${Ps5.name}, PS5, ${string(R.string.console_ready)}, not registered, ${Ps5.address}")).assertExists()
    }

    @Test
    fun theAccountStepOffersANewAccountInDecimalThenRegistersOnThePinStep() {
        show()
        openForRegistration(0)
        rule.onNodeWithText(string(R.string.register_account_help)).assertIsDisplayed()
        assertFocused(R.string.register_account_new)

        press(Key.DirectionCenter) // Nova conta -> decimal keypad
        rule.onNode(isFocused()).assertTextEquals("1") // the keypad's first key
        typeDigits("1234567890123456789")
        okKeypad() // account entered -> PIN step

        rule.onNodeWithText(string(R.string.register_pin_steps_ps5)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.register_step, 2, 2)).assertIsDisplayed()
        rule.onNode(isFocused()).assertTextEquals("1") // the PIN keypad's first key
        typeDigits("12345678")
        okKeypad()

        assertEquals(listOf(Triple(Ps5.id, "12345678", base64Of("1234567890123456789"))), repository.registerCalls)
        // Back on the billboard: the same primary slot now plays; then Payloads and ⋯.
        rule.onNode(hasContentDescription("${Ps5.name}, PS5, ${string(R.string.console_ready)}, ${Ps5.address}")).assertExists()
        assertFocused(R.string.hero_play)
        press(Key.DirectionRight)
        assertFocused(R.string.console_payloads)
        press(Key.DirectionRight)
        assertMoreFocused(Ps5.name)
    }

    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun backOnThePinStepGoesToTheAccountStepWithItsNumberKept() {
        show()
        openForRegistration(0)
        press(Key.DirectionCenter)
        typeDigits("1234567890123456789")
        okKeypad()
        rule.onNodeWithText(string(R.string.register_step, 2, 2)).assertExists()
        back()
        rule.onNodeWithText(string(R.string.register_step, 1, 2)).assertExists()
        rule.onNodeWithText("1234567890123456789").assertExists()
        rule.onNode(isFocused()).assertTextEquals("1")
        okKeypad() // as it is
        rule.onNodeWithText(string(R.string.register_step, 2, 2)).assertExists()
        typeDigits("12345678")
        okKeypad()
        assertEquals(listOf(Triple(Ps5.id, "12345678", base64Of("1234567890123456789"))), repository.registerCalls)
    }

    @Test
    fun backOnThePinStepOfASavedAccountGoesToTheAccountsAndThenLeaves() {
        show(accountStore(PsnAccount(base64Of("5"), "PlayerOne")))
        openForRegistration(0)
        press(Key.DirectionCenter)
        rule.onNodeWithText(string(R.string.register_step, 2, 2)).assertExists()
        back()
        rule.onNodeWithText(string(R.string.register_step, 1, 2)).assertExists()
        rule.onNode(isFocused()).assertTextEquals("PlayerOne")
        back()
        rule.onNodeWithText(string(R.string.register_step, 1, 2)).assertDoesNotExist()
    }

    @Test
    fun otherFormatUsesTheSystemKeyboardAndTheSharedParser() {
        show()
        openForRegistration(0)
        press(Key.DirectionRight) // Nova conta -> Outro formato
        assertFocused(R.string.register_account_other)
        press(Key.DirectionCenter)
        rule.onNode(isFocused()).assert(hasSetTextAction()) // a real text field (system keyboard), not the keypad
        rule.onNode(isFocused()).performTextReplacement("0x112210F47DE98115")
        rule.onNode(isFocused()).performImeAction()

        rule.onNode(isFocused()).assertTextEquals("1") // moved to the PIN keypad
        back() // the field again, with its text
        rule.onNode(isFocused()).assert(hasText("0x112210F47DE98115"))
        rule.onNode(isFocused()).performImeAction()
        typeDigits("12345678")
        okKeypad()
        assertEquals(listOf(Triple(Ps5.id, "12345678", base64Of("1234567890123456789"))), repository.registerCalls)
    }

    @Test
    fun a32HexEntryIsRefusedAsAnOpenPsid() {
        show()
        openForRegistration(0)
        press(Key.DirectionRight)
        press(Key.DirectionCenter) // Outro formato
        press(Key.Enter)
        rule.onNode(isFocused()).performTextReplacement("0123456789ABCDEF0123456789ABCDEF")
        rule.onNode(isFocused()).performImeAction()
        rule.onNodeWithText("OpenPSID", substring = true).assertIsDisplayed()
        assert(repository.registerCalls.isEmpty())

        // On a remote whose OK sends Enter: the keyboard again, not the same text.
        rule.hideSoftInput()
        press(Key.Enter)
        assert(rule.softInputVisible())
    }

    @Test
    fun aSavedAccountCanBePickedWithoutRetyping() {
        show(accountStore(PsnAccount(base64Of("1234567890123456789"), "Sala")))
        openForRegistration(0)
        rule.onNode(isFocused()).assertTextEquals("Sala") // the lone saved account is pre-selected (focused)
        press(Key.DirectionCenter) // pick it -> PIN step
        rule.onNode(isFocused()).assertTextEquals("1")
        typeDigits("12345678")
        okKeypad()
        assertEquals(listOf(Triple(Ps5.id, "12345678", base64Of("1234567890123456789"))), repository.registerCalls)
    }

    @Test
    fun ps4ShowsItsOwnPinSteps() {
        show()
        openForRegistration(1)
        press(Key.DirectionCenter) // Nova conta
        typeDigits("5")
        okKeypad()
        rule.onNodeWithText(string(R.string.register_pin_steps_ps4)).assertIsDisplayed()
    }

    @Test
    fun aRejectionIsShownAndThePinIsCleared() {
        repository.registerFailure = RegistrationException.Rejected(RejectReason.WrongPin)
        show()
        openForRegistration(0)
        press(Key.DirectionCenter)
        typeDigits("5")
        okKeypad()
        typeDigits("12345678")
        okKeypad()

        assertEquals(1, repository.registerCalls.size)
        rule.onNodeWithText(string(R.string.error_wrong_pin)).assertIsDisplayed()
        // The PIN was cleared: confirming again with nothing typed is rejected as an invalid PIN, not re-sent.
        okKeypad()
        assertEquals(1, repository.registerCalls.size)
        rule.onNodeWithText(string(R.string.error_invalid_pin)).assertIsDisplayed()
    }

    // Nobody answered where a PIN was typed: the two usual causes are on the console, not in its address.
    @Test
    fun aConsoleThatDoesNotAnswerARegistrationSaysWhatItNeeds() {
        repository.registerFailure = RegistrationException.NoAnswer(Ps5.address)
        show()
        openForRegistration(0)
        press(Key.DirectionCenter)
        typeDigits("5")
        okKeypad()
        typeDigits("12345678")
        okKeypad()
        rule.onNodeWithText(string(R.string.register_no_answer)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.consoles_no_answer, Ps5.name)).assertDoesNotExist()
    }

    @Test
    fun aStandbyConsoleWakesThenForgetsWithAConfirmation() {
        repository.registered += Ps4.id
        show()
        open(1)
        // The primary slot wakes it and plays; to wake it alone is in More.
        assertFocused(R.string.hero_wake_and_play)
        press(Key.Menu)
        assertFocused(R.string.console_wake)
        press(Key.DirectionCenter)
        assertEquals(listOf(Ps4.id), repository.wakeCalls)
        rule.onNodeWithText(string(R.string.console_wake_sent)).assertIsDisplayed()
        assertFocused(R.string.hero_play)

        press(Key.DirectionRight)
        assertFocused(R.string.console_payloads)
        press(Key.DirectionRight)
        assertMoreFocused(Ps4.name)
        press(Key.DirectionCenter) // the ⋯ sheet
        upToForget()
        press(Key.DirectionCenter) // ask to forget
        rule.onNodeWithText(string(R.string.forget_question, Ps4.name)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.console_forget_explain)).assertIsDisplayed()
        assertFocused(R.string.consoles_add_cancel)
        assertEquals(true, Ps4.id in repository.registered)

        press(Key.DirectionRight)
        assertFocused(R.string.console_forget)
        press(Key.DirectionCenter) // confirm
        assertFalse(Ps4.id in repository.registered)
        assertFocused(R.string.hero_register) // the same slot, now offering to register again
    }

    @Test
    fun cancellingForgetReturnsToTheSheetThenToTheActions() {
        repository.registered += Ps4.id
        show()
        open(1)
        press(Key.DirectionRight)
        press(Key.DirectionRight) // Wake and play → Payloads → ⋯
        press(Key.DirectionCenter)
        upToForget()
        press(Key.DirectionCenter)
        assertFocused(R.string.consoles_add_cancel)
        press(Key.DirectionCenter) // Cancel: one level up, the sheet, back on Forget
        rule.onNodeWithText(string(R.string.sheet_address)).assertIsDisplayed()
        assertFocused(R.string.console_forget)
        rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        assertMoreFocused(Ps4.name)
        assertEquals(true, Ps4.id in repository.registered)
    }
}
