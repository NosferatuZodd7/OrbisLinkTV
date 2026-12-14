package io.github.nosferatuzodd7.orbislinktv.ui

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.isNotFocusable
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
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
import io.github.nosferatuzodd7.orbislinktv.transferEnabled
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.settings.FakeUpdates
import io.github.nosferatuzodd7.orbislinktv.ui.settings.offer
import io.github.nosferatuzodd7.orbislinktv.updater.Channel
import io.github.nosferatuzodd7.orbislinktv.updates.AndroidUpdates
import io.github.nosferatuzodd7.orbislinktv.updates.UpdateChannelStore
import io.github.nosferatuzodd7.orbislinktv.updates.updatesFactory
import org.junit.After
import org.junit.Before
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
    private val repository = FakeRemotePlayRepository()

    init {
        remotePlayRepositoryFactory = { repository }
        transferEnabled = true // the receive tests below; TransferOffByDefaultTest covers the default
    }

    @After fun tearDown() {
        transferEnabled = BuildConfig.TRANSFER_ENABLED
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    // The app opens on the billboard's primary slot (BillboardAppTest); these tests start from the top bar, one Up away.
    @Before fun startOnTheTopBar() = rule.upToTopBar()

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun assertFocused(@StringRes id: Int) = rule.onNode(isFocused()).assertTextEquals(string(id))

    // A tab opens its section once it has kept the focus for TAB_DEBOUNCE_MS (a delay, which waitForIdle does not wait out).
    private fun settle() = rule.mainClock.advanceTimeBy(TAB_DEBOUNCE_MS)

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
        // The logo above the sections is shown and never takes the focus.
        rule.onNodeWithContentDescription("OrbisLink TV").assertIsDisplayed().assert(isNotFocusable())
        press(Key.DirectionUp)
        assertFocused(R.string.nav_consoles)

        press(Key.DirectionRight)
        assertFocused(R.string.nav_settings)
        settle()
        rule.onNodeWithText(string(R.string.settings_controllers)).assertIsDisplayed()

        press(Key.DirectionRight)
        assertFocused(R.string.nav_about)
        press(Key.DirectionRight) // the last section: Right stays on the bar
        assertFocused(R.string.nav_about)
        press(Key.DirectionDown)
        assertFocused(R.string.updates_check)
        // Up from the page's top row goes back to the bar, onto the open section.
        repeat(3) { if (focusedText() != string(R.string.nav_about)) press(Key.DirectionUp) }
        assertFocused(R.string.nav_about)
        press(Key.DirectionDown)
        back() // from the About page: to the top bar, still on About
        assertFocused(R.string.nav_about)
        rule.onNodeWithText(string(R.string.about_credits_open)).assertExists()

        back()
        assertFocused(R.string.nav_consoles)
        assertConsolesEmptyShown()
        // Home screen: nothing in the app handles Back, so the system leaves the app.
        assertFalse(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
    }

    // Passing over a tab builds nothing: only the one that keeps the focus for TAB_DEBOUNCE_MS opens its section.
    @Test
    fun passingOverATabDoesNotBuildItsSection() {
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        val settingsShown = { rule.onAllNodesWithText(string(R.string.settings_controllers)).fetchSemanticsNodes().isNotEmpty() }
        press(Key.DirectionRight) // Settings
        rule.mainClock.advanceTimeBy(TAB_DEBOUNCE_MS / 2)
        assertFalse(settingsShown())
        press(Key.DirectionRight) // About, before Settings was built
        repeat(4) {
            rule.mainClock.advanceTimeBy(TAB_DEBOUNCE_MS / 2)
            assertFalse("Settings was built while passing over it", settingsShown())
        }
        rule.mainClock.autoAdvance = true
        rule.onNodeWithText(string(R.string.updates_check)).assertExists()
        assertFocused(R.string.nav_about)
    }

    // Down on a tab whose section is not built yet builds it at once and enters it.
    @Test
    fun downOnAFreshTabEntersItsSection() {
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        press(Key.DirectionRight) // Settings
        press(Key.DirectionDown)
        rule.mainClock.autoAdvance = true
        rule.waitUntil(5_000) { focusedText() == string(R.string.settings_accounts) }
    }

    // The shoulder buttons switch sections, but the bar never prints them.
    @Test
    fun shoulderButtonsAreNeverPrinted() {
        assertConsolesEmptyShown()
        assertTrue(rule.onAllNodesWithText("L1", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("R1", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun aboutShowsVersionAndSourceLink() {
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        settle()

        rule.onNodeWithText("v" + BuildConfig.VERSION_NAME).assertIsDisplayed()
        // On the page, as plain text: a TV may have no browser.
        rule.onNodeWithText(string(R.string.source_url).removePrefix("https://"), substring = true).assertIsDisplayed()
    }

    // About is lean: Credits is a page of its own, its cards take the focus in view, and Back returns to its button.
    @Test
    fun creditsIsAPageWhoseCardsTakeTheFocusInViewAndBackReturnsToAbout() {
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        assertFocused(R.string.updates_check)
        repeat(3) { if (focusedText() != string(R.string.about_credits_open)) press(Key.DirectionRight) }
        assertFocused(R.string.about_credits_open)
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.about_credits_title)).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5_000) { focusedText() != null && focusedText() != string(R.string.about_credits_open) }
        repeat(8) { if (focusedText()?.startsWith("chiaki-ng") != true) press(Key.DirectionDown) }
        assertTrue("focus: ${focusedText()}", focusedText()!!.startsWith("chiaki-ng"))
        rule.onNode(isFocused()).assertIsDisplayed()
        // Down again goes on through the cards, the page scrolling with it, to the foot.
        repeat(12) { press(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNode(isFocused()).assertIsDisplayed()
        press(Key.DirectionCenter) // a card opens nothing
        // Regression (seen on a TV): back up from the foot, focus left for the top bar with the page still scrolled.
        repeat(12) { if (focusedText()?.startsWith("chiaki-ng") != true) press(Key.DirectionUp) }
        rule.waitForIdle()
        rule.onNodeWithText(string(R.string.about_credits_title)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.about_made_by)).assertIsDisplayed()

        back() // to About, on Credits, the whole page in view
        rule.waitUntil(5_000) { focusedText() == string(R.string.about_credits_open) }
        rule.onNodeWithText(string(R.string.about_tagline)).assertIsDisplayed()
        rule.onNodeWithText("v" + BuildConfig.VERSION_NAME).assertIsDisplayed()
        back()
        assertFocused(R.string.nav_about)
    }

    @Test
    fun fullLicenseScrollsWithDpadAndBackReturnsToAbout() {
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        assertFocused(R.string.about_full_license)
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

        back() // to the About page, on the button that opened the licence
        assertFocused(R.string.about_full_license)
        back()
        assertFocused(R.string.nav_about)
    }

    // Seen on a TV: Back from a page below a tab went straight to the side menu. Back now goes one page up, to the
    // button that opened it; only on the tab's own screen does it open the menu.
    @Test
    fun backGoesOnePageUpAndOpensTheMenuOnlyFromTheTabsScreen() {
        press(Key.DirectionRight)
        settle()
        // Settings > Controllers: OK enters its choices, then down to the row that opens the list.
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        assertTrue(focusedText()!!.startsWith(string(R.string.settings_controllers)))
        press(Key.DirectionCenter)
        rule.waitForIdle()
        repeat(3) { if (focusedText() != string(R.string.settings_controllers_list)) press(Key.DirectionDown) } // the chips may wrap
        assertFocused(R.string.settings_controllers_list)
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.controllers_title)).fetchSemanticsNodes().isNotEmpty() }

        back()
        rule.waitUntil(5_000) { focusedText() == string(R.string.settings_controllers_list) }
        back()
        assertFocused(R.string.nav_settings)
        back()
        assertFocused(R.string.nav_consoles)

        // Consoles' own screen: Back opens the menu too, and from the menu the system leaves the app.
        press(Key.DirectionDown)
        assertFalse(focusedText() == string(R.string.nav_consoles))
        back()
        assertFocused(R.string.nav_consoles)
        assertFalse(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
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
        press(Key.DirectionRight)
        assertFocused(R.string.about_full_license)

        gamepad(KeyEvent.KEYCODE_BUTTON_A)
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("GNU AFFERO GENERAL PUBLIC LICENSE", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun focusedText() =
        rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString()

    // Moves focus with the D-pad to the button, as the user does, and presses OK through the window. Never Up, and
    // Down first: on the top bar, Left and Right open other sections.
    private fun pressButton(@StringRes id: Int) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(id)).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        for (key in listOf(Key.DirectionDown, Key.DirectionRight, Key.DirectionDown, Key.DirectionRight)) {
            repeat(6) {
                if (focusedText() == string(id)) return@repeat
                press(key)
                rule.waitForIdle()
            }
        }
        ok(id)
    }

    // Presses OK on the focused button [id] through the window, as the remote does.
    private fun ok(@StringRes id: Int) {
        assertEquals(string(id), focusedText())
        // A TV driven by a remote is not in touch mode. Only then does Android give focus back to the ComposeView when
        // the focused button goes away, and Compose hands it to a tab. Robolectric starts in touch mode.
        rule.runOnUiThread {
            val decor = rule.activity.window.decorView
            val attachInfo = android.view.View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
            attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
            assertFalse("touch mode", decor.isInTouchMode)
        }
        gamepad(KeyEvent.KEYCODE_DPAD_CENTER)
        rule.waitForIdle()
    }

    // Regression (seen on a TV): the sub-screen showed for a moment and closed, because focus fell to its own tab
    // and focusing a tab opened it.
    private fun assertStaysOn(@StringRes id: Int) {
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        rule.onNodeWithText(string(id)).assertIsDisplayed()
        val tabs = listOf(R.string.nav_consoles, R.string.nav_settings, R.string.nav_about).map(::string)
        assertFalse("focus is on the tab ${focusedText()}", focusedText() in tabs)
    }

    @Test
    fun receiveFromPcStaysOpen() {
        assertConsolesEmptyShown()
        pressButton(R.string.receive_from_pc)
        assertStaysOn(R.string.receive_cancel)
    }

    @Test
    fun addingAPsnAccountStaysOnTheForm() {
        press(Key.DirectionRight)
        pressButton(R.string.settings_accounts)
        pressButton(R.string.accounts_add)
        assertStaysOn(R.string.accounts_name_label)
    }

    // Regression (seen on a TV): a registration received from a PC was saved, but Consoles kept asking to register,
    // because its list of registrations was read once, at start.
    @Test
    fun consolesShowARegistrationSavedWhileAwayAsRegistered() {
        assertConsolesEmptyShown()
        repository.discovered = Result.success(listOf(Ps5))
        pressButton(R.string.consoles_search_again)
        rule.waitUntil(5_000) { rule.onAllNodesWithText(Ps5.name, substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(string(R.string.hero_register)).assertExists() // not registered yet

        // The button under the focus became the console's More; Receive from PC ends the row of tiles below (one Down:
        // a second would reach the tip about the PC app under the row).
        press(Key.DirectionDown)
        rule.waitForIdle()
        repeat(6) { if (focusedText() != string(R.string.receive_from_pc)) press(Key.DirectionRight).also { rule.waitForIdle() } }
        ok(R.string.receive_from_pc)
        repository.registered += Ps5.id // what Receive from PC saves in the credential store
        // Leave as the user does once the window ends: Cancel, or Done on the last step.
        back()
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.receive_done)).fetchSemanticsNodes().isNotEmpty() }
        ok(R.string.receive_done)
        // Registered now: the primary slot offers Play.
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.hero_play)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun installingAnUpdateStaysOnUpdates() {
        val updates = FakeUpdates().apply { offer = offer("v0.2.0") }
        updatesFactory = { updates }
        try {
            press(Key.DirectionRight)
            pressButton(R.string.settings_updates)
            pressButton(R.string.updates_check)
            pressButton(R.string.updates_install)
            assertStaysOn(R.string.updates_check)
            rule.waitUntil(5_000) { updates.installed.size == 1 } // the download and install run off the main thread
        } finally {
            updatesFactory = ::AndroidUpdates
        }
    }

    // OK through the window, as the remote sends it, on the channel button in Settings > Updates and on the channel tag in
    // About: both switch the same saved channel.
    @Test
    fun channelSwitchesInUpdatesAndInAboutAndIsKept() {
        updatesFactory = { FakeUpdates() }
        try {
            val prefs = rule.activity.getSharedPreferences("updates", 0)
            // Saved, not the build's default: a -dev.N release build starts on Beta (UpdateChannelStoreTest covers both).
            UpdateChannelStore.create(rule.activity).save(Channel.STABLE)
            press(Key.DirectionRight)
            pressButton(R.string.settings_updates)
            val beta = string(R.string.updates_channel, string(R.string.updates_channel_beta))
            rule.waitUntil(5_000) { focusedText() == string(R.string.updates_channel, string(R.string.updates_channel_stable)) }
            gamepad(KeyEvent.KEYCODE_DPAD_CENTER)
            rule.waitUntil(5_000) { focusedText() == beta }
            assertEquals("BETA", prefs.getString("channel", null))

            back() // to Settings, on Updates
            rule.waitUntil(5_000) { focusedText() == string(R.string.settings_updates) }
            repeat(6) { if (focusedText() != string(R.string.nav_settings)) press(Key.DirectionUp) }
            assertFocused(R.string.nav_settings)
            press(Key.DirectionRight)
            press(Key.DirectionDown)
            assertFocused(R.string.updates_check)
            press(Key.DirectionUp)
            assertFocused(R.string.about_channel_beta)
            gamepad(KeyEvent.KEYCODE_DPAD_CENTER)
            rule.waitUntil(5_000) { focusedText() == string(R.string.about_channel_stable) }
            assertEquals("STABLE", prefs.getString("channel", null))
            // Back still goes to the top bar from there.
            back()
            assertFocused(R.string.nav_about)
        } finally {
            updatesFactory = ::AndroidUpdates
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
