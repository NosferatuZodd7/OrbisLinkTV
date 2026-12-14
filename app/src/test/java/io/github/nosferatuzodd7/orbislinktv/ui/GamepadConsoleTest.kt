package io.github.nosferatuzodd7.orbislinktv.ui

import android.view.KeyEvent
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A console page reached and left with a gamepad alone, through the whole app. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class GamepadConsoleTest {
    // Before the rule below: the activity, and the repository with it, is created when the rule starts.
    init { remotePlayRepositoryFactory = { FakeRemotePlayRepository(Result.success(listOf(Ps5))) } }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun string(@StringRes id: Int) = rule.activity.getString(id)

    // As in OrbisLinkTvAppTest: through the activity, with the ComposeView given view focus as a device does.
    private fun gamepad(keyCode: Int) = rule.runOnUiThread {
        rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).requestFocus()
        rule.activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        rule.activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    @Test
    fun aOpensTheConsoleAndBReturnsToTheList() {
        // Discovery runs off the main thread; the unregistered console becomes the hero, its Register this TV focused.
        rule.waitUntil(5_000) { rule.onAllNodesWithText(Ps5.name).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_register) }

        gamepad(KeyEvent.KEYCODE_BUTTON_A)
        // The registration page: its form is the focused primary action (the experimental "receive from PC" button is
        // off by default).
        rule.onNode(isFocused()).assert(hasText(string(R.string.register_account_new)))

        gamepad(KeyEvent.KEYCODE_BUTTON_B)
        // Back on the billboard, on the console's tile.
        rule.onNode(isFocused()).assert(hasContentDescription(Ps5.name, substring = true))
    }

    // Receiving a registration from a PC is experimental: a default build offers it nowhere.
    @Test
    fun theExperimentalTransferIsNotOfferedByDefault() {
        assertFalse("this test build must not set -PexperimentalTransfer", BuildConfig.TRANSFER_ENABLED)
        rule.waitUntil(5_000) { rule.onAllNodesWithText(Ps5.name).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(rule.onAllNodesWithText(string(R.string.receive_from_pc)).fetchSemanticsNodes().isEmpty())

        rule.upToTopBar()
        rule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) }
        rule.onNode(isFocused()).assertTextEquals(string(R.string.nav_settings))
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.settings_accounts)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(rule.onAllNodesWithText(string(R.string.settings_tv_name)).fetchSemanticsNodes().isEmpty())
    }
}
