package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing

/** Home screen. Only the empty state exists until console discovery lands. */
@Composable
fun ConsolesScreen(onAddConsole: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(Spacing.Medium, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.consoles_empty), style = MaterialTheme.typography.headlineSmall)
        Button(onClick = onAddConsole) { Text(stringResource(R.string.consoles_add)) }
    }
}

@Preview(device = Devices.TV_1080p)
@Composable
private fun ConsolesScreenPreview() {
    OrbisLinkTvTheme { Surface { ConsolesScreen(onAddConsole = {}) } }
}
