package io.github.nosferatuzodd7.orbislinktv.ui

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
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun string(@StringRes id: Int) = rule.activity.getString(id)

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun assertFocused(@StringRes id: Int) = rule.onNode(isFocused()).assertTextEquals(string(id))

    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun dpadMovesBetweenScreensAndBackReturnsHome() {
        assertFocused(R.string.nav_consoles)
        rule.onNodeWithText(string(R.string.consoles_empty)).assertIsDisplayed()

        press(Key.DirectionRight)
        assertFocused(R.string.nav_settings)
        rule.onNodeWithText(string(R.string.settings_placeholder)).assertIsDisplayed()

        press(Key.DirectionRight)
        assertFocused(R.string.nav_about)
        press(Key.DirectionDown)
        assertFocused(R.string.about_full_license)
        press(Key.DirectionUp)
        assertFocused(R.string.nav_about)

        back()
        assertFocused(R.string.nav_consoles)
        rule.onNodeWithText(string(R.string.consoles_empty)).assertIsDisplayed()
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
}
