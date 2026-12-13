package io.github.nosferatuzodd7.orbislinktv.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.ListItem
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.ui.rememberOpeners
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.LayoutChoice
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize

/** Settings. Stream settings live on the pre-session screen, next to Start, where they apply. */
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    onOpenControllers: () -> Unit = {},
    onOpenUpdates: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    onOpenTvName: (() -> Unit)? = null,
    onOpenControllerTest: () -> Unit = {},
    uiSize: UiSize = UiSize.Medium,
    onUiSizeChange: (UiSize) -> Unit = {},
    padLayout: LayoutChoice = LayoutChoice.Auto,
    onPadLayoutChange: (LayoutChoice) -> Unit = {},
) {
    val openers = rememberOpeners(5)
    // Scrolls with the focus: at the largest interface size the last row is below the screen.
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ListItem(selected = false, onClick = openers.open(0, onOpenAccounts), modifier = Modifier.focusRequester(openers.requester(0)), headlineContent = { Text(stringResource(R.string.settings_accounts)) })
        ListItem(selected = false, onClick = openers.open(1, onOpenControllers), modifier = Modifier.focusRequester(openers.requester(1)), headlineContent = { Text(stringResource(R.string.settings_controllers)) })
        ListItem(selected = false, onClick = openers.open(2, onOpenControllerTest), modifier = Modifier.focusRequester(openers.requester(2)), headlineContent = { Text(stringResource(R.string.settings_controller_test)) })
        ListItem(selected = false, onClick = openers.open(3, onOpenUpdates), modifier = Modifier.focusRequester(openers.requester(3)), headlineContent = { Text(stringResource(R.string.settings_updates)) })
        if (onOpenTvName != null) {
            ListItem(selected = false, onClick = openers.open(4, onOpenTvName), modifier = Modifier.focusRequester(openers.requester(4)), headlineContent = { Text(stringResource(R.string.settings_tv_name)) })
        }
        // The whole interface takes the new size at once; the chosen one is the screen's solid button.
        Text(stringResource(R.string.settings_ui_size), Modifier.padding(top = Spacing.Large, bottom = Spacing.Small))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            UiSize.entries.forEach { size ->
                OrbisButton(onClick = { onUiSizeChange(size) }, primary = size == uiSize) { Text(stringResource(size.labelRes())) }
            }
        }
        // How a PlayStation controller's buttons arrive depends on the TV's system (Settings > Controllers shows it).
        Text(stringResource(R.string.settings_pad_layout), Modifier.padding(top = Spacing.Large, bottom = Spacing.Small))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            LayoutChoice.entries.forEach { choice ->
                OrbisButton(onClick = { onPadLayoutChange(choice) }, primary = choice == padLayout) { Text(stringResource(choice.labelRes())) }
            }
        }
    }
}

private fun UiSize.labelRes() = when (this) {
    UiSize.Small -> R.string.ui_size_small
    UiSize.Medium -> R.string.ui_size_medium
    UiSize.Large -> R.string.ui_size_large
}

private fun LayoutChoice.labelRes() = when (this) {
    LayoutChoice.Auto -> R.string.pad_layout_auto
    LayoutChoice.Android -> R.string.pad_layout_android
    LayoutChoice.Generic -> R.string.pad_layout_generic
}

@Preview(device = Devices.TV_1080p)
@Composable
private fun SettingsScreenPreview() {
    OrbisLinkTvTheme { Surface { SettingsScreen() } }
}
