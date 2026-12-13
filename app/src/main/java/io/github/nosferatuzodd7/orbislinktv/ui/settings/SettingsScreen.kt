package io.github.nosferatuzodd7.orbislinktv.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.ListItem
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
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
    uiSize: UiSize = UiSize.Medium,
    onUiSizeChange: (UiSize) -> Unit = {},
) {
    Column(modifier.fillMaxSize()) {
        ListItem(selected = false, onClick = onOpenAccounts, headlineContent = { Text(stringResource(R.string.settings_accounts)) })
        ListItem(selected = false, onClick = onOpenControllers, headlineContent = { Text(stringResource(R.string.settings_controllers)) })
        ListItem(selected = false, onClick = onOpenUpdates, headlineContent = { Text(stringResource(R.string.settings_updates)) })
        if (onOpenTvName != null) {
            ListItem(selected = false, onClick = onOpenTvName, headlineContent = { Text(stringResource(R.string.settings_tv_name)) })
        }
        // The whole interface takes the new size at once; the chosen one is the screen's solid button.
        Text(stringResource(R.string.settings_ui_size), Modifier.padding(top = Spacing.Large, bottom = Spacing.Small))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            UiSize.entries.forEach { size ->
                OrbisButton(onClick = { onUiSizeChange(size) }, primary = size == uiSize) { Text(stringResource(size.labelRes())) }
            }
        }
    }
}

private fun UiSize.labelRes() = when (this) {
    UiSize.Small -> R.string.ui_size_small
    UiSize.Medium -> R.string.ui_size_medium
    UiSize.Large -> R.string.ui_size_large
}

@Preview(device = Devices.TV_1080p)
@Composable
private fun SettingsScreenPreview() {
    OrbisLinkTvTheme { Surface { SettingsScreen() } }
}
