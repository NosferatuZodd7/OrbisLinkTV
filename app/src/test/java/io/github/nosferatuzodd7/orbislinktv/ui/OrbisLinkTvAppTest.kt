package io.github.nosferatuzodd7.orbislinktv.ui

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Runs on the app's targetSdk (37), which Robolectric 4.18.1 supports.
// The qualifiers give a 1080p TV (960x540 dp at xhdpi, uiMode television).
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class OrbisLinkTvAppTest {
    // Before the rule below: the activity, and the repository with it, is created when the rule starts.
    init { remotePlayRepositoryFactory = { FakeRemotePlayRepository() } }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun string(@StringRes id: Int) = rule.activity.getString(id)

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun assertFocused(@StringRes id: Int) = rule.onNode(isFocused()).assertTextEquals(string(id))

    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    // Through the activity, as a controller's key arrives, not injected into Compose. On a device the window gives
    // view focus to the ComposeView, its only focusable view; Robolectric does not, so the test does it.
    private fun gamepad(keyCode: Int) = rule.runOnUiThread {
        rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).requestFocus()
        rule.activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        rule.activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    // Discovery runs off the main thread, so the empty state appears shortly after start.
    private fun assertConsolesEmptyShown() {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.consoles_empty)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(string(R.string.consoles_empty)).assertIsDisplayed()
    }

    @Test
    fun dpadMovesBetweenScreensAndBackReturnsHome() {
        assertFocused(R.string.nav_consoles)
        assertConsolesEmptyShown()

        press(Key.DirectionRight)
        assertFocused(R.string.nav_settings)
        rule.onNodeWithText(string(R.string.settings_controllers)).assertIsDisplayed()

        press(Key.DirectionRight)
        assertFocused(R.string.nav_about)
        press(Key.DirectionDown)
        assertFocused(R.string.about_full_license)
        press(Key.DirectionUp)
        assertFocused(R.string.nav_about)

        back()
        assertFocused(R.string.nav_consoles)
        assertConsolesEmptyShown()
        // Home screen: nothing in the app handles Back, so the system leaves the app.
        assertFalse(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
    }

    @Test
    fun aboutShowsVersionAndSourceLink() {
        press(Key.DirectionRight)
        press(Key.DirectionRight)

        rule.onNodeWithText(BuildConfig.VERSION_NAME, substring = true).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.source_url), substring = true).assertIsDisplayed()
    }

    @Test
    fun fullLicenseScrollsWithDpadAndBackReturnsToAbout() {
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        // The text comes from the LICENSE copied into the assets at build time.
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("GNU AFFERO GENERAL PUBLIC LICENSE", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        val scroll = { rule.onNode(isFocused()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() }
        assertEquals(0f, scroll())
        press(Key.DirectionDown)
        rule.waitForIdle()
        assertTrue(scroll() > 0f)

        back()
        assertFocused(R.string.nav_about)
    }

    @Test
    fun gamepadShouldersSwitchTabsAndBGoesBack() {
        gamepad(KeyEvent.KEYCODE_BUTTON_R1)
        assertFocused(R.string.nav_settings)
        rule.onNodeWithText(string(R.string.settings_controllers)).assertIsDisplayed()
        gamepad(KeyEvent.KEYCODE_BUTTON_R1)
        assertFocused(R.string.nav_about)
        gamepad(KeyEvent.KEYCODE_BUTTON_R1) // Last tab: no wrapping.
        assertFocused(R.string.nav_about)
        gamepad(KeyEvent.KEYCODE_BUTTON_L1)
        assertFocused(R.string.nav_settings)

        gamepad(KeyEvent.KEYCODE_BUTTON_B)
        assertFocused(R.string.nav_consoles)
        assertConsolesEmptyShown()
    }

    @Test
    fun gamepadAClicksTheFocusedButton() {
        gamepad(KeyEvent.KEYCODE_BUTTON_R1)
        gamepad(KeyEvent.KEYCODE_BUTTON_R1)
        press(Key.DirectionDown)
        assertFocused(R.string.about_full_license)

        gamepad(KeyEvent.KEYCODE_BUTTON_A)
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("GNU AFFERO GENERAL PUBLIC LICENSE", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    // The system turns an unhandled joystick move into D-pad keys (ViewRootImpl's synthetic joystick stage), which is
    // what makes the left stick move focus. This checks the precondition: the app leaves the motion unhandled.
    @Test
    fun leftStickMotionIsLeftForTheSystemToTurnIntoDpadKeys() {
        val motion = MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, 1f, 0f, 0).apply { source = InputDevice.SOURCE_JOYSTICK }
        rule.runOnUiThread { assertFalse(rule.activity.window.decorView.dispatchGenericMotionEvent(motion)) }
    }
}
