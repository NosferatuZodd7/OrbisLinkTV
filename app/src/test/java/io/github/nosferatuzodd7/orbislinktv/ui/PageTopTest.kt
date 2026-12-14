// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

import android.hardware.input.InputManager
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.RemotePlaySession
import io.github.nosferatuzodd7.orbislinktv.inputDevicesFactory
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerProfile
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.GamepadInfo
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.InputDeviceSource
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSizeStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Three pads, so the controllers list is longer than the screen. */
private class ThreePads : InputDeviceSource {
    private val pads = (1..3).map { GamepadInfo(it, "Pad $it", ControllerProfile.detect(0x054C, 0x0CE6), emptyMap(), hasRumble = false) }

    override fun deviceIds() = pads.map { it.id }.toIntArray()

    override fun gamepad(id: Int) = pads.firstOrNull { it.id == id }

    override fun setListener(listener: InputManager.InputDeviceListener?) = Unit

    override fun rumble(id: Int, left: Int, right: Int) = Unit
}

/**
 * Scrolling pages whose top (a title, a description) takes no focus: down to the end, then back up until Up leaves for
 * the top bar, the page shows its top again (seen on a TV: the bar took the focus with the title still out of view).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PageTopTest {
    init {
        RemotePlaySession.reset()
        remotePlayRepositoryFactory = { FakeRemotePlayRepository(Result.success(listOf(Ps5))) } // not registered here
        inputDevicesFactory = { ThreePads() }
        // The largest interface: the most a page can scroll (the categories only scroll at this size).
        UiSizeStore.create(ApplicationProvider.getApplicationContext()).save(UiSize.Large)
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Before fun startOnTheTopBar() = rule.upToTopBar()

    @After fun tearDown() = RemotePlaySession.reset()

    private fun string(@StringRes id: Int) = rule.activity.getString(id)

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun focused() = rule.focusedLabel().orEmpty()

    /** How far the scrolling page holding [text] is scrolled. */
    private fun scrollOf(text: String): Float {
        rule.waitForIdle()
        val page = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasAnyDescendant(hasText(text))
        return rule.onNode(page).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
    }

    private fun openSettingsOn(@StringRes category: Int) {
        press(Key.DirectionRight)
        rule.mainClock.advanceTimeBy(TAB_DEBOUNCE_MS)
        press(Key.DirectionDown)
        repeat(8) { if (!focused().startsWith(string(category))) press(Key.DirectionDown) }
        assertTrue(focused(), focused().startsWith(string(category)))
    }

    /** Up until the focus is on the top bar's [tab], as the owner did; at most [max] presses. */
    private fun upToTheBar(@StringRes tab: Int = R.string.nav_settings, max: Int = 16) {
        repeat(max) { if (focused() != string(tab)) press(Key.DirectionUp) }
        assertEquals(string(tab), focused())
    }

    /** From the top bar to the console's registration page, on its account step's keypad. */
    private fun openTheAccountKeypad() {
        press(Key.DirectionDown)
        assertEquals(string(R.string.hero_register), focused())
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { focused() == string(R.string.register_account_new) }
        press(Key.DirectionCenter)
        assertEquals("1", focused())
    }

    @Test
    fun theControllersListShowsItsDescriptionAgainBeforeUpLeavesForTheTopBar() {
        openSettingsOn(R.string.settings_controllers)
        press(Key.DirectionRight) // into the pane, on the layout choices
        repeat(6) { if (focused() != string(R.string.settings_controllers_list)) press(Key.DirectionDown) }
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { focused().startsWith("Pad 1") }
        val hint = string(R.string.controllers_menu_hint)
        repeat(6) { if (focused() != string(R.string.controllers_done)) press(Key.DirectionDown) }
        assertEquals(string(R.string.controllers_done), focused())
        assertTrue("the list scrolls", scrollOf(hint) > 0f)

        upToTheBar()
        assertEquals(0f, scrollOf(hint))
    }

    @Test
    fun theAppearancePaneShowsItsHeadingAgainBeforeUpLeavesForTheTopBar() {
        openSettingsOn(R.string.settings_appearance)
        press(Key.DirectionRight) // into the pane, on the accents
        val description = string(R.string.settings_appearance_desc)
        repeat(12) { press(Key.DirectionDown) }
        assertTrue("the pane scrolls", scrollOf(description) > 0f)
        upToTheBar()
        assertEquals(0f, scrollOf(description))
    }

    @Test
    fun theCategoriesShowTheTitleAgainBeforeUpLeavesForTheTopBar() {
        openSettingsOn(R.string.settings_appearance) // the last category
        val title = string(R.string.nav_settings) // the list's own, above its rows; the tab is not in it
        assertTrue("the list scrolls", scrollOf(title) > 0f)
        upToTheBar()
        assertEquals(0f, scrollOf(title))
    }

    @Test
    fun theRegistrationPageShowsTheConsoleAgainBackOnTheAccountButtons() {
        openTheAccountKeypad()
        repeat(3) { press(Key.DirectionDown) } // the keypad's last row
        val title = string(R.string.register_title)
        assertTrue("the page scrolls", scrollOf(title) > 0f)
        repeat(4) { press(Key.DirectionUp) }
        assertEquals(string(R.string.register_account_new), focused())
        assertEquals(0f, scrollOf(title))
        upToTheBar(R.string.nav_consoles)
        assertEquals(0f, scrollOf(title))
    }

    @Test
    fun theRegistrationPageShowsThePinStepsAgainBackOnTheKeypadsTopRow() {
        openTheAccountKeypad()
        press(Key.Five)
        repeat(3) { press(Key.DirectionDown) }
        repeat(2) { press(Key.DirectionRight) }
        assertEquals(string(R.string.keypad_ok), focused())
        press(Key.DirectionCenter) // the PIN step, on its "1"
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(string(R.string.register_pin_steps_ps5))).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("1", focused())
        repeat(3) { press(Key.DirectionDown) }
        val steps = string(R.string.register_pin_steps_ps5)
        assertTrue("the page scrolls", scrollOf(steps) > 0f)
        repeat(3) { press(Key.DirectionUp) }
        assertEquals("1", focused())
        assertEquals(0f, scrollOf(steps))
        upToTheBar(R.string.nav_consoles)
        assertEquals(0f, scrollOf(steps))
    }
}
