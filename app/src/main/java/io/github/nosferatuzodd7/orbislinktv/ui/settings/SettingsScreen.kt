package io.github.nosferatuzodd7.orbislinktv.ui.settings

import androidx.compose.foundation.layout.Column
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
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme

/** Settings. Stream settings live on the pre-session screen, next to Start, where they apply. */
@Composable
fun SettingsScreen(modifier: Modifier = Modifier, onOpenControllers: () -> Unit = {}, onOpenUpdates: () -> Unit = {}) {
    Column(modifier.fillMaxSize()) {
        ListItem(selected = false, onClick = onOpenControllers, headlineContent = { Text(stringResource(R.string.settings_controllers)) })
        ListItem(selected = false, onClick = onOpenUpdates, headlineContent = { Text(stringResource(R.string.settings_updates)) })
    }
}

@Preview(device = Devices.TV_1080p)
@Composable
private fun SettingsScreenPreview() {
    OrbisLinkTvTheme { Surface { SettingsScreen() } }
}
