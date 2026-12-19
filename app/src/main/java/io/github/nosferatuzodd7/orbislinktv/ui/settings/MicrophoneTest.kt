// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.session.MicrophoneSetting
import io.github.nosferatuzodd7.orbislinktv.session.microphoneType
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisChip
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PillShape
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import kotlin.math.roundToInt

/**
 * Test microphone, under the Microphone option: OK records through the stream's own routing, with no console, and shows
 * which microphone and its level; it stops when the focus leaves it, the pane or the app. A bar shows only while frames
 * arrive; otherwise, words say what is happening or what went wrong.
 */
@Composable
fun MicrophoneTest(setting: MicrophoneSetting) {
    LifecycleStartEffect(setting) { onStopOrDispose { setting.test(false) } }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        OrbisChip(
            stringResource(R.string.microphone_test),
            setting.testing,
            { setting.test(!setting.testing) },
            Modifier.onFocusChanged { if (!it.hasFocus) setting.test(false) },
        )
        val device = setting.testDevice
        if (device != null) {
            Text(
                stringResource(R.string.microphone_in_use, device.productName, stringResource(microphoneType(device.type))),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!setting.testHearing) Text(stringResource(R.string.microphone_connecting), style = MaterialTheme.typography.bodySmall)
        }
        if (setting.testHearing) {
            val level = setting.testLevel
            val description = stringResource(R.string.microphone_level, (level * 100).roundToInt())
            Box(
                Modifier
                    .size(360.dp, 8.dp)
                    .background(OrbisTheme.colors.glass, PillShape)
                    .semantics {
                        contentDescription = description
                        progressBarRangeInfo = ProgressBarRangeInfo(level, 0f..1f)
                    },
            ) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(level).background(OrbisTheme.colors.accent, PillShape))
            }
        }
        val words = if (setting.testQuiet) R.string.microphone_quiet else setting.testNote
        if (words != null) Text(stringResource(words), Modifier.widthIn(max = 560.dp), style = MaterialTheme.typography.bodyMedium)
    }
}
