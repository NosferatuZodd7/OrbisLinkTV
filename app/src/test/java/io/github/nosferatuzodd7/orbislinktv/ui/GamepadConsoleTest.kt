package io.github.nosferatuzodd7.orbislinktv.ui

import android.view.KeyEvent
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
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
        rule.onNode(isFocused()).assertTextEquals(string(R.string.nav_consoles))
        // Discovery runs off the main thread.
        rule.waitUntil(5_000) { rule.onAllNodesWithText(Ps5.name).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNode(isFocused()).assert(hasText(Ps5.name))

        gamepad(KeyEvent.KEYCODE_BUTTON_A)
        rule.onNode(isFocused()).assert(hasSetTextAction()).assert(hasContentDescription(string(R.string.register_pin_label)))

        gamepad(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNode(isFocused()).assert(hasText(Ps5.name))
    }
}
