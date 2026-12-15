package io.github.nosferatuzodd7.orbislinktv.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Settings > PSN accounts: where Delete's confirmation sends the focus back. */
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
}
