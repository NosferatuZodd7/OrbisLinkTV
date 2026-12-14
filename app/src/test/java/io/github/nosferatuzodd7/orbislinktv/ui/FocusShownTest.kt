// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import io.github.nosferatuzodd7.orbislinktv.nova.NovaState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadItem
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.AutoStart
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsState
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaScreen
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaStatus
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaStep
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaUiState
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.PayloadsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.session.StreamMenu
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusShown
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A screen that opens with its focus on a control draws that control focused (white) from the start, with no key
 * pressed: the focus requested in the first composition used to be held but drawn as unfocused.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class FocusShownTest {
    @get:Rule val rule = createComposeRule()

    private fun open(content: @Composable () -> Unit) {
        rule.setContent { OrbisLinkTvTheme { content() } }
        rule.waitForIdle()
    }

    private fun assertFocusShownOn(text: String) {
        rule.onNode(isFocused()).assert(hasText(text)).assert(SemanticsMatcher.expectValue(FocusShown, true))
        // Exactly one control draws the focus.
        rule.onAllNodes(SemanticsMatcher.expectValue(FocusShown, true)).assertCountEquals(1)
    }

    @Test
    fun streamMenuOpensOnAVisibleResume() {
        open { StreamMenu(null, emptyList(), muted = false, {}, {}, {}, {}, onResizePicture = {}, onResetPicture = {}, onRest = { true }) }
        assertFocusShownOn("Resume")
    }

    @Test
    fun novaOpensOnAVisibleRefresh() {
        val status = NovaStatus("11.00", "ps4", "1.2.3", "NOVA 0.1.1", "ok", 5_400_000, 2)
        open { NovaScreen("Living room PS4", NovaUiState(NovaStep.Ready, status = status), NovaState.Ready(emptySet(), emptyList()), {}, {}, {}, {}, {}) }
        assertFocusShownOn("Refresh")
    }

    @Test
    fun payloadDialogOpensOnAVisibleAction() {
        val item = PayloadItem(
            name = "game_patch.prx", path = "/data/GoldHEN/plugins/game_patch.prx", folderId = "goldhen-plugins", size = 1, version = "",
            description = "", source = "", port = null, critical = false, bootMechanism = AutoStart.INI, configPath = "", onBoot = true,
        )
        open {
            PayloadsScreen(
                consoleName = "PS5", state = PayloadsState.Ready(listOf(item), emptyList()), pending = null, message = null,
                onExecute = {}, onBoot = { _, _ -> }, onConfirm = {}, onCancel = {}, onRefresh = {}, onDone = {},
            )
        }
        rule.onNode(hasText("game_patch.prx", substring = true) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertFocusShownOn("Stop starting at boot")
    }
}
