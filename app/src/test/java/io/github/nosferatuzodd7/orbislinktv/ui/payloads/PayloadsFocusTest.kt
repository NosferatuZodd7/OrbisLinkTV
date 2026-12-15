// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.payloads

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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadItem
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.Activator
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.AutoStart
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadOutcome
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PendingAction
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The payload cards while the menu changes under them: a confirmed boot change reloads the list (as PayloadsCoordinator does). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PayloadsFocusTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun plugin(i: Int, onBoot: Boolean = false) = PayloadItem(
        name = "plugin$i.prx", path = "/data/goldhen/plugins/plugin$i.prx", folderId = "goldhen-plugins", size = 1, version = "", description = "",
        source = "", port = null, critical = false, bootMechanism = AutoStart.INI, configPath = "", onBoot = onBoot,
    )

    private fun ready(items: List<PayloadItem>) = PayloadsState.Ready(items, emptyList(), activator = Activator.GOLDHEN)

    private var state by mutableStateOf<PayloadsState>(PayloadsState.Loading)
    private var pending by mutableStateOf<PendingAction?>(null)
    private var message by mutableStateOf<PayloadOutcome?>(null)
    private var confirmed: PendingAction.Boot? = null

    /** As PayloadsCoordinator.confirm after a boot change: the list is read again (Loading), then the outcome shows. */
    private fun consoleAnswers(items: List<PayloadItem>) {
        val boot = confirmed!!
        rule.waitForIdle()
        state = PayloadsState.Loading
        rule.waitForIdle()
        state = ready(items.map { if (it.path == boot.item.path) it.copy(onBoot = boot.on) else it })
        message = PayloadOutcome.BootChanged(boot.item.name, boot.on)
    }

    private fun show(items: List<PayloadItem>) {
        state = ready(items)
        rule.setContent {
            OrbisLinkTvTheme {
                PayloadsScreen(
                    consoleName = "PS4 Sala",
                    state = state,
                    pending = pending,
                    message = message,
                    onExecute = { pending = PendingAction.Execute(it) },
                    onBoot = { item, on -> pending = PendingAction.Boot(item, on) },
                    onConfirm = { confirmed = pending as PendingAction.Boot; pending = null },
                    onCancel = { pending = null },
                    onRefresh = {},
                    onDone = {},
                )
            }
        }
        rule.waitForIdle()
    }

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun focused(): String {
        rule.waitForIdle()
        val node = rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull() ?: return "<nothing>"
        return node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "<unnamed>"
    }

    private fun string(id: Int) = rule.activity.getString(id)

    // Start at boot on the fifth card, confirmed: the list is read again, and the focus went to the first card.
    @Test
    fun aConfirmedBootChangeKeepsTheFocusOnItsCard() {
        show((1..6).map(::plugin))
        press(Key.DirectionDown)
        press(Key.DirectionRight) // plugin5, second row
        assertTrue(focused(), focused().startsWith("plugin5.prx"))
        press(Key.DirectionCenter)
        press(Key.DirectionCenter) // Start at boot
        press(Key.DirectionRight)
        assertTrue(focused(), focused() == string(R.string.payloads_confirm))
        press(Key.DirectionCenter)
        consoleAnswers((1..6).map(::plugin))
        assertTrue(focused(), focused().startsWith("plugin5.prx"))
    }

    // During the reload the old list stays on screen but is stale: OK on its card opens nothing until the new one is in.
    @Test
    fun okDuringTheReloadOpensNothing() {
        show((1..6).map(::plugin))
        press(Key.DirectionDown)
        press(Key.DirectionRight) // plugin5
        press(Key.DirectionCenter)
        press(Key.DirectionCenter) // Start at boot
        press(Key.DirectionRight)
        press(Key.DirectionCenter) // Confirm
        state = PayloadsState.Loading
        assertTrue(focused(), focused().startsWith("plugin5.prx"))
        // The cards show the boot label too: no dialog means no more of them.
        val labels = { rule.onAllNodesWithText(string(R.string.payloads_boot_on)).fetchSemanticsNodes().size }
        val before = labels()
        press(Key.DirectionCenter)
        rule.waitForIdle()
        assertEquals(before, labels())
        assertTrue(rule.onAllNodesWithText(string(R.string.payloads_boot_off)).fetchSemanticsNodes().isEmpty())
        assertTrue(focused(), focused().startsWith("plugin5.prx"))
        state = ready((1..6).map { plugin(it, onBoot = it == 5) })
        press(Key.DirectionCenter) // read again: the dialog shows the new value
        assertTrue(focused(), focused() == string(R.string.payloads_boot_off))
    }

    // A card far down the list (not composed while the confirmation hid the list): Cancel brings the focus back to it.
    @Test
    fun cancellingOnACardFarDownTheListReturnsToThatCard() {
        show((1..30).map(::plugin))
        repeat(9) { press(Key.DirectionDown) } // the tenth row
        val card = focused()
        assertTrue(card, card.startsWith("plugin28.prx"))
        press(Key.DirectionCenter)
        press(Key.DirectionCenter) // Start at boot: the confirmation, Cancel focused
        assertTrue(focused(), focused() == string(R.string.payloads_cancel))
        press(Key.DirectionCenter)
        assertTrue(focused(), focused().startsWith("plugin28.prx"))
    }
}
