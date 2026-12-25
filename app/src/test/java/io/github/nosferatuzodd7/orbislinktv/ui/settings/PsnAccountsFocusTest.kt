package io.github.nosferatuzodd7.orbislinktv.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.ui.PivotBringIntoView
import io.github.nosferatuzodd7.orbislinktv.ui.hideSoftInput
import io.github.nosferatuzodd7.orbislinktv.ui.softInputVisible
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import io.github.nosferatuzodd7.orbislinktv.ui.theme.overscanPadding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Settings > PSN accounts: where Delete's confirmation sends the focus back, and a form that is reached and seen whole. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PsnAccountsFocusTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(
        PsnAccountsUiState(accounts = listOf(PsnAccount("FYHpffQQIhE=", "PlayerOne"), PsnAccount("EDJUdpi63P4=", "Sala"))),
    )

    private fun show() {
        rule.setContent {
            OrbisLinkTvTheme {
                PsnAccountsScreen(
                    state,
                    onAskDelete = { state = state.copy(confirmingDelete = it) },
                    onCancelDelete = { state = state.copy(confirmingDelete = null) },
                )
            }
        }
        rule.waitForIdle()
    }

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun focused(): String {
        rule.waitForIdle()
        return rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "<nothing>"
    }

    private fun string(id: Int) = rule.activity.getString(id)

    // The second account's Delete → Cancel: back on that Delete, not on Add account at the top.
    @Test
    fun cancellingDeleteReturnsToTheRowsDelete() {
        show()
        assertEquals(string(R.string.accounts_add), focused())
        press(Key.DirectionDown)
        press(Key.DirectionDown) // Sala's row
        repeat(2) { if (focused() != string(R.string.accounts_delete)) press(Key.DirectionRight) }
        assertEquals(string(R.string.accounts_delete), focused())
        press(Key.DirectionCenter)
        assertEquals(string(R.string.consoles_add_cancel), focused())
        assertEquals("EDJUdpi63P4=", state.confirmingDelete)
        press(Key.DirectionCenter)
        assertEquals(string(R.string.accounts_delete), focused())
    }

    // At the largest size with the system's larger text, in what is left under the top bar; less here, as these tests' text
    // does not wrap as a TV's does.
    @Test
    fun theFormScrollsSoThatItsErrorAndItsButtonsAreSeen() {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f), LocalBringIntoViewSpec provides PivotBringIntoView) {
                OrbisLinkTvTheme(UiSize.Large) {
                    Box(Modifier.padding(overscanPadding()).height(200.dp).clipToBounds()) {
                        PsnAccountsScreen(state, onSubmit = { _, _ -> state = state.copy(form = AccountForm(accountError = AccountIdError.OpenPsid)) })
                    }
                }
            }
        }
        state = state.copy(form = AccountForm())
        rule.waitForIdle()
        press(Key.DirectionDown) // the account ID
        rule.onNode(isFocused()).performImeAction()
        rule.waitForIdle()
        assertWhole(rule.onNodeWithText(string(R.string.error_account_id_openpsid)))
        assertWhole(rule.onNode(isFocused())) // with the field it is about
        press(Key.DirectionDown)
        assertEquals(string(R.string.accounts_save), focused())
        assertWhole(rule.onNode(isFocused()))
        press(Key.DirectionRight)
        assertEquals(string(R.string.consoles_add_cancel), focused())
        assertWhole(rule.onNode(isFocused()))
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        assertWhole(rule.onNodeWithText(string(R.string.accounts_title)))
    }

    // A remote whose OK sends Enter: the refused ID is there to be corrected, not sent again.
    @Test
    fun afterARefusedIdOkOpensTheKeyboardAgain() {
        var sent = 0
        rule.setContent {
            OrbisLinkTvTheme { PsnAccountsScreen(state, onSubmit = { _, _ -> sent++; state = state.copy(form = AccountForm(accountError = AccountIdError.Invalid)) }) }
        }
        state = state.copy(form = AccountForm())
        rule.waitForIdle()
        press(Key.DirectionDown) // the account ID
        press(Key.Enter)
        assertTrue(rule.softInputVisible())
        rule.onNode(isFocused()).performImeAction()
        assertEquals(1, sent)
        rule.hideSoftInput()
        press(Key.Enter)
        assertTrue(rule.softInputVisible())
        assertEquals(1, sent)
    }

    /** None of it is cut off by the page's edges. */
    private fun assertWhole(node: SemanticsNodeInteraction) {
        rule.waitForIdle()
        val at = node.fetchSemanticsNode()
        assertTrue("${at.size.height} px tall", at.size.height > 1)
        assertTrue("${at.boundsInRoot.height} of ${at.size.height} px seen", at.boundsInRoot.height > at.size.height - 1) // a focused button grows
    }
}
