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

/** Placeholder: one focusable entry so the screen is reachable by D-pad until real settings exist. */
@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        ListItem(selected = false, onClick = {}, headlineContent = { Text(stringResource(R.string.settings_placeholder)) })
    }
}

@Preview(device = Devices.TV_1080p)
@Composable
private fun SettingsScreenPreview() {
    OrbisLinkTvTheme { Surface { SettingsScreen() } }
}
