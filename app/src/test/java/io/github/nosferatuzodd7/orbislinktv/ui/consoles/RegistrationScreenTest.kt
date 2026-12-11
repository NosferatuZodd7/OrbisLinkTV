package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.AnnotatedString
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RegistrationException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RejectReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnavailableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnreadableException
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

// Same harness as ConsolesScreenTest: a button above the screen stands in for the tab row.
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class RegistrationScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4)))

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun show() {
        val viewModel = ConsolesViewModel(repository, Dispatchers.Unconfined)
        val tab = FocusRequester()
        rule.setContent {
            OrbisLinkTvTheme {
                Column {
                    Button(onClick = {}, modifier = Modifier.focusRequester(tab)) { Text("Tab") }
                    ConsolesRoute(viewModel)
                }
            }
            LaunchedEffect(Unit) { tab.requestFocus() }
        }
        rule.onNode(isFocused()).assertTextEquals("Tab")
    }

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun assertFocused(@StringRes id: Int) = rule.onNode(isFocused()).assertTextEquals(string(id))

    private fun assertFieldFocused(@StringRes label: Int) =
        rule.onNode(isFocused()).assert(hasSetTextAction()).assert(hasContentDescription(string(label)))

    /** From the tab, D-pad down the list to the console at [index] and open it with Center. */
    private fun open(index: Int) {
        press(Key.DirectionDown)
        repeat(index) { press(Key.DirectionDown) }
        press(Key.DirectionCenter)
    }

    private fun type(text: String) = rule.onNode(isFocused()).performTextReplacement(text)

    @Test
    fun listMarksRegisteredConsoles() {
        repository.registered += Ps4.id
        show()
        rule.onAllNodesWithText(string(R.string.console_registered)).assertCountEquals(1)
        rule.onNode(hasText(Ps4.name) and hasText(string(R.string.console_registered))).assertIsDisplayed()
    }

    @Test
    fun unregisteredConsoleOpensTheFormAndTheDpadGoesThroughIt() {
        show()
        open(0)
        rule.onNodeWithText(string(R.string.register_pin_steps_ps5)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.register_account_help)).assertIsDisplayed()
        assertFieldFocused(R.string.register_pin_label)

        press(Key.DirectionDown)
        assertFieldFocused(R.string.register_account_label)
        press(Key.DirectionDown)
        assertFocused(R.string.register_confirm)
        press(Key.DirectionUp)
        assertFieldFocused(R.string.register_account_label)
        press(Key.DirectionUp)
        assertFieldFocused(R.string.register_pin_label)

        // Back returns to the list, on the console that was open.
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNode(isFocused()).assert(hasText(Ps5.name))
    }

    @Test
    fun ps4ShowsItsOwnPinSteps() {
        show()
        open(1)
        rule.onNodeWithText(string(R.string.register_pin_steps_ps4)).assertIsDisplayed()
    }

    @Test
    fun malformedPinIsRejectedWithoutCallingTheRepository() {
        show()
        open(0)
        type("1234")
        press(Key.DirectionDown)
        type("1234567890123456789")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        rule.onNodeWithText(string(R.string.error_invalid_pin)).assertIsDisplayed()
        assertTrue(repository.registerCalls.isEmpty())
        assertFocused(R.string.register_confirm)
    }

    @Test
    fun rejectionIsShownAndThePinIsNotKept() {
        repository.registerFailure = RegistrationException.Rejected(RejectReason.WrongPin)
        show()
        open(0)
        type("1234 5678")
        press(Key.DirectionDown)
        type("1234567890123456789")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        assertEquals(1, repository.registerCalls.size)
        rule.onNodeWithText(string(R.string.error_wrong_pin)).assertIsDisplayed()
        rule.onNodeWithContentDescription(string(R.string.register_pin_label)).assert(editableTextIs(""))
        rule.onNodeWithContentDescription(string(R.string.register_account_label)).assert(editableTextIs("1234567890123456789"))
    }

    @Test
    fun registeringShowsTheConsoleAsRegisteredWithConnectFocused() {
        show()
        open(0)
        type("12345678")
        press(Key.DirectionDown)
        type("1234567890123456789")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        rule.onNodeWithText(string(R.string.console_registered_info)).assertIsDisplayed()
        // The PS5 is Ready: no Wake.
        rule.onAllNodesWithText(string(R.string.console_wake)).assertCountEquals(0)
        // Connect is the primary action of a registered console; Forget is next to it.
        assertFocused(R.string.console_connect)
        press(Key.DirectionRight)
        assertFocused(R.string.console_forget)
    }

    @Test
    fun registeredConsoleInStandbyWakesAndForgets() {
        repository.registered += Ps4.id
        show()
        open(1)
        assertFocused(R.string.console_connect)
        press(Key.DirectionRight)
        assertFocused(R.string.console_wake)
        press(Key.DirectionCenter)
        assertEquals(listOf(Ps4.id), repository.wakeCalls)
        rule.onNodeWithText(string(R.string.console_wake_sent)).assertIsDisplayed()

        press(Key.DirectionRight)
        assertFocused(R.string.console_forget)
        press(Key.DirectionCenter)
        rule.onNodeWithText(string(R.string.register_pin_steps_ps4)).assertIsDisplayed()
        assertFieldFocused(R.string.register_pin_label)
    }

    @Test
    fun unreadableStoreAsksBeforeForgettingEverything() {
        repository.registrationsFailure = CredentialsUnreadableException(IOException("bad tag"))
        show()
        rule.onNodeWithText(string(R.string.store_unreadable)).assertIsDisplayed()

        // The banner sits above the actions row: Down enters the list, Up climbs to the banner.
        press(Key.DirectionDown)
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        assertFocused(R.string.store_forget_all)
        press(Key.DirectionCenter)
        rule.onNodeWithText(string(R.string.store_forget_all_question)).assertIsDisplayed()
        assertFocused(R.string.consoles_add_cancel)
        assertEquals(0, repository.forgetAllCalls)

        press(Key.DirectionCenter)
        assertEquals(0, repository.forgetAllCalls)
        rule.onNodeWithText(string(R.string.store_unreadable)).assertIsDisplayed()

        rule.onNodeWithText(string(R.string.store_forget_all)).assertIsDisplayed()
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        assertFocused(R.string.store_forget_all)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        assertFocused(R.string.store_forget_all_confirm)
        press(Key.DirectionCenter)
        assertEquals(1, repository.forgetAllCalls)
        rule.onAllNodesWithText(string(R.string.store_unreadable)).assertCountEquals(0)
    }

    @Test
    fun unavailableStoreOffersRetryOnly() {
        repository.registrationsFailure = CredentialsUnavailableException(IOException("keystore busy"))
        show()
        rule.onNodeWithText(string(R.string.store_unavailable)).assertIsDisplayed()
        rule.onAllNodesWithText(string(R.string.store_forget_all)).assertCountEquals(0)

        repository.registrationsFailure = null
        press(Key.DirectionDown)
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        assertFocused(R.string.store_retry)
        press(Key.DirectionCenter)
        rule.onAllNodesWithText(string(R.string.store_unavailable)).assertCountEquals(0)
    }

    private fun editableTextIs(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(text))
}
