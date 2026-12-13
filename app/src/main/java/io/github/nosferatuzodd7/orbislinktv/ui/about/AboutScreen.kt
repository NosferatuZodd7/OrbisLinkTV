package io.github.nosferatuzodd7.orbislinktv.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing

/** About/licenses (ADR-0002). The source link is plain text because a TV may have no browser. */
@Composable
fun AboutScreen(version: String, onOpenLicense: () -> Unit, modifier: Modifier = Modifier, onOpenNotices: () -> Unit = {}) {
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.about_version, version))
        Text(stringResource(R.string.about_copyright))
        Text(stringResource(R.string.about_license))
        Text(stringResource(R.string.about_no_warranty))
        Text(stringResource(R.string.about_source, stringResource(R.string.source_url)))
        Text(stringResource(R.string.about_trademarks), style = MaterialTheme.typography.bodySmall)
        OrbisButton(onClick = onOpenLicense) { Text(stringResource(R.string.about_full_license)) }
        OrbisButton(onClick = onOpenNotices) { Text(stringResource(R.string.about_notices)) }
    }
}

@Preview(device = Devices.TV_1080p)
@Composable
private fun AboutScreenPreview() {
    OrbisLinkTvTheme { Surface { AboutScreen(version = "0.1.0", onOpenLicense = {}) } }
}
