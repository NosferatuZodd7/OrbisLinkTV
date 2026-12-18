// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.settings

import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.upToTopBar
import io.github.nosferatuzodd7.orbislinktv.updater.Channel
import io.github.nosferatuzodd7.orbislinktv.updates.AndroidUpdates
import io.github.nosferatuzodd7.orbislinktv.updates.UpdateChannelStore
import io.github.nosferatuzodd7.orbislinktv.updates.updatesFactory
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Settings → Updates with the D-pad, a check, and Back (Robolectric; fake updater, no network). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class UpdatesScreenTest {
    private val updates = FakeUpdates().apply { offer = offer("v0.2.0") }

    init {
        remotePlayRepositoryFactory = { FakeRemotePlayRepository(Result.success(emptyList())) }
        updatesFactory = { updates }
        // Saved, not the build's default: a -dev.N release build starts on Beta (UpdateChannelStoreTest covers both).
        UpdateChannelStore.create(RuntimeEnvironment.getApplication()).save(Channel.STABLE)
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @After fun tearDown() {
        updatesFactory = ::AndroidUpdates
    }

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun assertFocused(text: String) = rule.onNode(isFocused()).assertTextEquals(text)

    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun dpadReachesUpdatesChecksAndBackReturnsToSettings() {
        rule.upToTopBar()
        assertFocused(string(R.string.nav_consoles))
        press(Key.DirectionRight)
        assertFocused(string(R.string.nav_settings))
        // Settings list: Accounts, Controllers, Microphone, Updates. Down enters from the top bar onto Accounts.
        press(Key.DirectionDown)
        repeat(3) { press(Key.DirectionDown) }
        assertFocused(string(R.string.settings_updates))
        press(Key.DirectionCenter)

        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.updates_check)).fetchSemanticsNodes().isNotEmpty() }
        assertFocused(string(R.string.updates_channel, string(R.string.updates_channel_stable)))
        press(Key.DirectionDown)
        assertFocused(string(R.string.updates_check))
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.updates_found, "0.2.0")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(string(R.string.updates_install)).assertIsDisplayed()
        // Found is not installed: only the button does that.
        assertTrue(updates.prepared.isEmpty() && updates.installed.isEmpty())

        back()
        rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.settings_updates)).fetchSemanticsNodes().isNotEmpty() }
    }
}
