// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.transferEnabled
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps4
import io.github.nosferatuzodd7.orbislinktv.updater.Channel
import io.github.nosferatuzodd7.orbislinktv.updates.UpdateChannelStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Navigation lens on "the selected button jumps to an unrelated one": the real app driven with D-pad keys, and after
 * each step the focus is on the control a user expects, never in another region.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class FocusNavigationTest {
    private val sala = Ps4.copy(id = "0A0B0C0D0E0F", name = "PS4 Sala", address = "192.0.2.10", state = ConsoleState.Ready)
    private val quarto = Ps4.copy(id = "0F0E0D0C0B0A", name = "PS4 Quarto", address = "192.0.2.11", state = ConsoleState.Standby)
    private val repository = FakeRemotePlayRepository(Result.success(listOf(sala, quarto))).apply { registered += sala.id }

    init {
        remotePlayRepositoryFactory = { repository }
        transferEnabled = true // Receive from PC and Settings > TV name are reachable
    }

    @After fun tearDown() {
        transferEnabled = BuildConfig.TRANSFER_ENABLED
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    // The app opens on Play; every test starts one Up away, on the Consoles tab. A TV driven by a remote is not in
    // touch mode (see OrbisLinkTvAppTest.ok); Robolectric starts in it.
    @Before fun startOnTheTopBar() {
        rule.upToTopBar()
        rule.runOnUiThread {
            val decor = rule.activity.window.decorView
            val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
            attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        }
        expect(R.string.nav_consoles)
    }

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    // The build's own channel: a -dev.N release build starts on Beta.
    private fun channelTag() =
        if (UpdateChannelStore.create(rule.activity).load() == Channel.BETA) R.string.about_channel_beta else R.string.about_channel_stable

    private fun focusedConfig() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config

    private fun text() = focusedConfig()?.getOrNull(SemanticsProperties.Text)?.joinToString()

    private fun description() = focusedConfig()?.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()

    private fun where() = "text=${text()}, description=${description()}"

    private fun keyOf(c: Char) = when (c) {
        'U' -> Key.DirectionUp
        'D' -> Key.DirectionDown
        'L' -> Key.DirectionLeft
        'R' -> Key.DirectionRight
        else -> error("key $c")
    }

    /** OK through the window, as the remote sends it. */
    private fun ok() = rule.runOnUiThread {
        rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).requestFocus()
        val decor = rule.activity.window.decorView
        decor.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        decor.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
    }

    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    /**
     * Presses [keys] one at a time (U, D, L, R; O for OK, B for Back), each followed by idle and the tab's delay, as a
     * user who looks at the screen between presses.
     */
    private fun go(keys: String) = keys.forEach { c ->
        when (c) {
            'O' -> ok()
            'B' -> back()
            else -> rule.onNode(isFocused()).performKeyInput { pressKey(keyOf(c)) }
        }
        settle()
    }

    /** Presses [keys] in one burst, as a held key repeats: no frame or idle in between. */
    private fun burst(keys: String) {
        rule.onNode(isFocused()).performKeyInput { keys.forEach { pressKey(keyOf(it)) } }
        settle()
    }

    private fun settle() {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(TAB_DEBOUNCE_MS + 50) // the tab's and the hero's delays, which waitForIdle does not wait out
        rule.waitForIdle()
    }

    private fun expect(@StringRes id: Int, vararg args: Any) = expectText(string(id, *args))

    private fun expectText(expected: String) {
        settle()
        assertEquals("focus (${where()})", expected, text())
    }

    private fun expectTile(name: String) {
        settle()
        assertTrue("focus on the tile of $name (${where()})", description()?.startsWith("$name, ") == true)
    }

    private fun expectShown(@StringRes id: Int) =
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(id)).fetchSemanticsNodes().isNotEmpty() }

    private val accents get() = listOf(R.string.accent_aurora, R.string.accent_orbis, R.string.accent_nova, R.string.accent_sdk, R.string.accent_mono).map(::string)

    private val tipCard get() = string(R.string.promo_pc_name) + ", " + string(R.string.promo_pc_card_line)

    // ---- Top bar ----

    @Test
    fun tabsMoveAlongTheBarAndDownEntersEachPageWhereTheDesignSays() {
        go("L"); expect(R.string.nav_consoles) // the first tab: Left stays
        go("U"); expect(R.string.nav_consoles)
        go("D"); expect(R.string.hero_play) // Consoles: the primary slot
        go("U"); expect(R.string.nav_consoles)
        go("R"); expect(R.string.nav_settings)
        go("D"); expect(R.string.settings_accounts) // Settings: the first category
        go("U"); expect(R.string.nav_settings)
        go("R"); expect(R.string.nav_about)
        go("R"); expect(R.string.nav_about) // the last tab: Right stays
        go("D"); expect(R.string.updates_check) // About: its main action
        go("U"); expect(channelTag()) // the channel tag above it
        go("U"); expect(R.string.nav_about)
        go("L"); expect(R.string.nav_settings)
        go("L"); expect(R.string.nav_consoles)
        go("D"); expect(R.string.hero_play)
    }

    @Test
    fun fastTabSwitchingEndsOnTheLastTabWithItsPageOpen() {
        rule.mainClock.autoAdvance = false
        burst("RRLRLL")
        rule.mainClock.autoAdvance = true
        expect(R.string.nav_consoles)
        go("D"); expect(R.string.hero_play)
        go("U")
        burst("RR")
        expect(R.string.nav_about)
        go("LL"); expect(R.string.nav_consoles)
        burst("RRD") // Down before About's delay ran out: built at once and entered
        expect(R.string.updates_check)
        burst("UUUUL") // up to the bar and on
        expect(R.string.nav_settings)
        go("D"); expect(R.string.settings_accounts)
    }

    @Test
    fun backOnATopLevelPageGoesToItsTab() {
        go("DB"); expect(R.string.nav_consoles)
        go("RDDB"); expect(R.string.nav_settings)
        go("RDRB"); expect(R.string.nav_about)
        go("B"); expect(R.string.nav_consoles) // Back on the bar: to Consoles
    }

    // ---- Settings ----

    // Finding: Right on a category that opens a page (PSN accounts, Updates, TV name) has no choices to enter, and the
    // focus jumped up into the top bar (the Settings tab), the nearest control to the right.
    @Test
    fun rightOnASettingsCategoryWithoutChoicesStaysOnIt() {
        go("RD"); expect(R.string.settings_accounts)
        go("R"); expect(R.string.settings_accounts)
        // Robolectric's TV has no microphone: the category shows Unavailable and has no choices either.
        go("DD"); assertTrue(where(), text()!!.startsWith(string(R.string.settings_microphone)))
        go("R"); assertTrue(where(), text()!!.startsWith(string(R.string.settings_microphone)))
        go("D"); expect(R.string.settings_updates)
        go("R"); expect(R.string.settings_updates)
        go("D"); expect(R.string.settings_storage)
        go("R"); expect(R.string.settings_storage)
        go("D"); expect(R.string.settings_tv_name)
        go("R"); expect(R.string.settings_tv_name)
    }

    // Finding: holding Right in the category list walked out of Settings, across the bar, and opened About.
    @Test
    fun holdingRightInSettingsNeverLeavesTheSettingsPage() {
        go("RD"); expect(R.string.settings_accounts)
        burst("RRRRRRRRRR")
        expect(R.string.settings_accounts)
        expectShown(R.string.settings_controllers)
    }

    @Test
    fun theCategoryListAndItsChoicesHoldTheFocus() {
        go("RDD"); assertTrue(where(), text()!!.startsWith(string(R.string.settings_controllers)))
        val controllers = text()!!
        go("R"); expect(R.string.pad_layout_auto) // the first choice, not the chosen one
        go("R"); expect(R.string.pad_layout_android)
        go("L"); expect(R.string.pad_layout_auto)
        go("L"); expectText(controllers) // Left from the first choice: back to the open category
        go("R"); expect(R.string.pad_layout_auto)
        go("D"); expect(R.string.settings_controllers_list)
        go("D"); expect(R.string.settings_controller_test)
        go("D"); expect(R.string.settings_controller_test) // the pane's last control: Down stays
        go("R"); expect(R.string.settings_controller_test)
        go("L"); expectText(controllers)
        burst("DDDDDDDDDDDD") // held: to the last category, never out of the list
        assertTrue(where(), text()!!.startsWith(string(R.string.settings_appearance)))
        go("R"); expect(R.string.theme_own)
        go("D"); expect(R.string.accent_aurora)
        burst("RRRRRRRRRRRR") // held along the colours: stays in the pane
        assertTrue(where(), text() in accents)
        burst("LLLLLLLLLLLL")
        assertTrue(where(), text()!!.startsWith(string(R.string.settings_appearance)))
        burst("UUUUUUUUUUUU") // held: up the list and onto the Settings tab
        expect(R.string.nav_settings)
    }

    @Test
    fun backFromEachSettingsPageReturnsToTheRowThatOpenedIt() {
        go("RD"); expect(R.string.settings_accounts)
        go("O"); expectShown(R.string.accounts_add)
        go("B"); expect(R.string.settings_accounts)
        go("DRD"); expect(R.string.settings_controllers_list)
        go("O"); expectShown(R.string.controllers_title)
        go("B"); expect(R.string.settings_controllers_list)
        go("D"); expect(R.string.settings_controller_test)
        go("O"); expect(R.string.controllers_done)
        go("B"); expect(R.string.settings_controller_test)
        go("LDD"); expect(R.string.settings_updates) // past Microphone
        go("O"); expectShown(R.string.updates_title)
        go("B"); expect(R.string.settings_updates)
        go("D"); expect(R.string.settings_storage)
        go("O"); expectShown(R.string.storage_explain)
        go("B"); expect(R.string.settings_storage)
        go("D"); expect(R.string.settings_tv_name)
        go("O"); expectShown(R.string.tv_name_save)
        go("B"); expect(R.string.settings_tv_name)
        go("B"); expect(R.string.nav_settings)
    }

    // ---- About ----

    @Test
    fun aboutButtonsAndTheirPagesReturnToTheOpener() {
        go("RRD"); expect(R.string.updates_check)
        go("L"); expect(R.string.updates_check)
        go("R"); expect(R.string.about_full_license)
        go("O"); go("B"); expect(R.string.about_full_license)
        go("R"); expect(R.string.about_notices)
        go("O"); go("B"); expect(R.string.about_notices)
        go("R"); expect(R.string.about_credits_open)
        go("R"); expect(R.string.about_credits_open) // the last button: Right stays
        go("O"); expectShown(R.string.about_credits_title)
        go("B"); expect(R.string.about_credits_open)
        go("B"); expect(R.string.nav_about)
    }

    // Finding: the channel tag sits alone on its line; Right from it went down-right to Full license.
    @Test
    fun rightOnTheChannelTagStaysOnIt() {
        go("RRD"); expect(R.string.updates_check)
        go("U"); expect(channelTag())
        go("R"); expect(channelTag())
        go("L"); expect(channelTag())
    }

    // ---- Consoles ----

    @Test
    fun heroActionsAndTilesHoldTheFocusInTheirRows() {
        go("D"); expect(R.string.hero_play)
        go("L"); expect(R.string.hero_play)
        go("R"); expect(R.string.console_payloads)
        go("R"); expect(R.string.hero_more)
        burst("RRRRRRRR"); expect(R.string.hero_more) // held: never up into the bar
        go("L"); expect(R.string.console_payloads)
        go("D"); expectTile(sala.name)
        go("R"); expectTile(quarto.name)
        burst("RRRRRRRRRR"); expect(R.string.receive_from_pc) // held: the row's end
        burst("LLLLLLLLLLLL"); expectTile(sala.name)
        go("D"); expectText(tipCard)
        burst("DDDDLLRR"); expectText(tipCard)
        go("U"); expectTile(sala.name)
        go("U"); expect(R.string.console_payloads) // the hero action focused last
        go("U"); expect(R.string.nav_consoles)
    }

    // Finding: OK on a tile makes it the hero and must focus the primary slot (design), but the focus went to the hero
    // action focused last (More).
    @Test
    fun okOnATileFocusesThePrimarySlotEvenAfterMoreWasFocused() {
        go("DRR"); expect(R.string.hero_more)
        go("D"); expectTile(sala.name)
        go("O"); expect(R.string.hero_play)
        go("RR"); expect(R.string.hero_more)
        go("DR"); expectTile(quarto.name)
        go("O"); expect(R.string.hero_register) // the new hero's primary slot
    }

    @Test
    fun consolePagesAndSheetsReturnToTheirOpener() {
        go("D"); expect(R.string.hero_play)
        go("R"); expect(R.string.console_payloads)
        go("O"); expect(R.string.payloads_back)
        go("B"); expect(R.string.console_payloads)
        go("R"); expect(R.string.hero_more)
        val streamSettings = string(R.string.session_settings) + ", 720p · 60 fps · Auto · H.264" // its title over its values
        go("O"); expectText(streamSettings) // the sheet opens on Stream settings for a ready console
        go("O"); expectText(string(R.string.setting_resolution) + ", 720p") // its second level
        go("B"); expectText(streamSettings)
        go("B"); expect(R.string.hero_more)
        go("DD"); expectText(tipCard)
        go("O"); expect(R.string.sheet_close)
        go("B"); expectText(tipCard)
        go("URR"); expect(R.string.consoles_add_by_address)
        go("O"); expectShown(R.string.consoles_address_label)
        go("B"); expect(R.string.consoles_add_by_address)
        go("R"); expect(R.string.consoles_search_again)
        go("O"); expect(R.string.search_nothing_new) // the same tile
        go("R"); expect(R.string.receive_from_pc)
        go("O"); expectShown(R.string.receive_cancel)
        go("B"); expectShown(R.string.receive_done) // Back cancels the window first, then Done leaves
        expect(R.string.receive_done)
        go("O"); expect(R.string.receive_from_pc)
        go("B"); expect(R.string.nav_consoles)
    }

    // Finding: holding Right from the hero's tile past another console onto Add by IP made that console the hero 250 ms
    // later, though it never kept the focus: Up then found "Register this TV" where Play was.
    @Test
    fun passingOverATileOntoAUtilityTileKeepsTheHero() {
        go("D"); go("D"); expectTile(sala.name)
        burst("RR"); expect(R.string.consoles_add_by_address)
        go("U"); expect(R.string.hero_play)
    }

    // Finding: a page's control with nothing to its right (Payloads' Back here) sent the focus up into the top bar.
    @Test
    fun rightOnAPageControlWithNothingToItsRightStaysOnThePage() {
        go("DRO"); expect(R.string.payloads_back)
        go("R"); expect(R.string.payloads_back)
        go("L"); expect(R.string.payloads_back)
    }

    // Finding: leaving Consoles' page for another tab, then Back from the bar, put the focus back on that page's opener
    // (Payloads, in the billboard below) instead of on the Consoles tab.
    @Test
    fun backFromTheBarAfterLeavingAPageByATabLandsOnTheConsolesTab() {
        go("DRO"); expect(R.string.payloads_back)
        go("U"); expect(R.string.nav_consoles)
        go("R"); expect(R.string.nav_settings)
        expectShown(R.string.settings_controllers)
        go("B"); expect(R.string.nav_consoles)
    }
}

/** While the first discovery is still out, the focus is on the top bar; its answer must not pull the focus off a tab the user moved to. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class FocusWhileConsolesLoadTest {
    private val sala = Ps4.copy(id = "0A0B0C0D0E0F", name = "PS4 Sala", address = "192.0.2.10", state = ConsoleState.Ready)
    private val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
    private val repository = FakeRemotePlayRepository(Result.success(listOf(sala))).apply { registered += sala.id; discoveryGate = gate }

    init {
        remotePlayRepositoryFactory = { repository }
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun string(@StringRes id: Int) = rule.activity.getString(id)

    @Test
    fun consolesAnsweringWhileTheFocusIsOnAnotherTabLeaveItThere() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.nav_consoles) } // placeholders: the focus waits on the bar
        rule.mainClock.autoAdvance = false
        rule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) }
        rule.mainClock.advanceTimeBy(TAB_DEBOUNCE_MS / 2) // Settings is focused, not opened yet
        gate.complete(Unit)
        rule.mainClock.autoAdvance = true
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.settings_controllers)).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        assertEquals(string(R.string.nav_settings), rule.focusedLabel())
    }

    @Test
    fun consolesAnsweringWhileTheFocusIsOnTheConsolesTabMoveItToThePrimarySlot() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.nav_consoles) }
        gate.complete(Unit)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) } // design: once the consoles answer
    }
}
