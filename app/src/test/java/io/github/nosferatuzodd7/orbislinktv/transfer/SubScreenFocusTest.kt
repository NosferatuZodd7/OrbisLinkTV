// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.transfer

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsState
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.PayloadsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Regression: a sub-screen state with no focused control let focus fall to the tab row, and focusing a tab opens it,
// so "Receive from PC" closed as soon as it opened. The button above the screen stands in for the tab row.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SubScreenFocusTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun show(screen: @Composable () -> Unit) {
        val tab = FocusRequester()
        val shown = mutableStateOf(false)
        rule.setContent {
            OrbisLinkTvTheme {
                Column {
                    Button(onClick = {}, modifier = Modifier.focusRequester(tab)) { Text("Tab") }
                    if (shown.value) screen()
                }
            }
            // Focus is outside first, as when the button that opened the screen goes away; then the screen appears.
            LaunchedEffect(Unit) {
                tab.requestFocus()
                shown.value = true
            }
        }
        rule.waitForIdle()
    }

    private fun receive(state: ReceiveState) = show { ReceiveTransferScreen(state, {}, {}, {}, {}) }

    private fun payloads(state: PayloadsState) =
        show { PayloadsScreen("PS5", state, null, null, { }, { _, _ -> }, {}, {}, {}, {}) }

    private fun assertFocused(text: Int) = rule.onNodeWithText(rule.activity.getString(text)).assertIsFocused()

    @Test
    fun openingTheReceiveWindowFocusesCancel() {
        receive(ReceiveState.Opening)
        assertFocused(R.string.receive_cancel)
    }

    @Test
    fun showingTheCodeFocusesCancel() {
        receive(ReceiveState.ShowSas("969544", "Desk PC"))
        assertFocused(R.string.receive_cancel)
    }

    @Test
    fun theSaveStepWarnsTheRegistrationIsSharedAndFocusesCancel() {
        receive(ReceiveState.Confirm("PS5", "Player", "Desk PC", replacesNickname = null, sas = "969 544"))
        rule.onNodeWithText(rule.activity.getString(R.string.receive_shared_warning)).assertIsDisplayed()
        assertFocused(R.string.receive_cancel)
    }

    @Test
    fun loadingPayloadsFocusesBack() {
        payloads(PayloadsState.Loading)
        assertFocused(R.string.payloads_back)
    }

    @Test
    fun aPayloadErrorFocusesRetry() {
        payloads(PayloadsState.Error)
        assertFocused(R.string.payloads_retry)
    }
}
