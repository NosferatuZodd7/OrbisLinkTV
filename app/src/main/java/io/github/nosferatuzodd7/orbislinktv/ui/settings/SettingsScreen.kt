package io.github.nosferatuzodd7.orbislinktv.ui.settings

import io.github.nosferatuzodd7.orbislinktv.ui.theme.fadeBottomEdge
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopInset
import io.github.nosferatuzodd7.orbislinktv.ui.ReportScroll
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.LayoutChoice
import io.github.nosferatuzodd7.orbislinktv.ui.rememberOpeners
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Accent
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Appearance
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Backdrop
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusTargetHeight
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Intensity
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Motion
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbitPalette
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisRow
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisChip
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize

/**
 * Settings. Stream settings live on the pre-session screen, next to Start, where they apply. The interface size and the
 * appearance apply to the whole app at once.
 */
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
    appearance: Appearance = Appearance(),
    onAppearanceChange: (Appearance) -> Unit = {},
) {
    val openers = rememberOpeners(5)
    val scroll = rememberScrollState()
    ReportScroll(scroll)
    // Scrolls with the focus, under the top bar: the appearance choices are below the screen at every size.
    Column(
        modifier.fillMaxSize().fadeBottomEdge().verticalScroll(scroll).padding(top = LocalTopInset.current + 8.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.Small),
    ) {
        Text(stringResource(R.string.nav_settings), Modifier.padding(bottom = Spacing.Small), style = MaterialTheme.typography.headlineMedium)
        PageRow(R.string.settings_accounts, openers.requester(0), openers.open(0, onOpenAccounts))
        PageRow(R.string.settings_controllers, openers.requester(1), openers.open(1, onOpenControllers))
        PageRow(R.string.settings_controller_test, openers.requester(2), openers.open(2, onOpenControllerTest))
        PageRow(R.string.settings_updates, openers.requester(3), openers.open(3, onOpenUpdates))
        if (onOpenTvName != null) PageRow(R.string.settings_tv_name, openers.requester(4), openers.open(4, onOpenTvName))

        Choices(R.string.settings_ui_size) {
            UiSize.entries.forEach { size -> OrbisChip(stringResource(size.labelRes()), size == uiSize, { onUiSizeChange(size) }) }
        }
        // How a PlayStation controller's buttons arrive depends on the TV's system (Settings > Controllers shows it).
        Choices(R.string.settings_pad_layout) {
            LayoutChoice.entries.forEach { choice -> OrbisChip(stringResource(choice.labelRes()), choice == padLayout, { onPadLayoutChange(choice) }) }
        }

        Text(
            stringResource(R.string.settings_appearance),
            Modifier.padding(top = Spacing.XLarge),
            style = MaterialTheme.typography.headlineSmall,
        )
        Choices(R.string.appearance_accent) {
            Accent.entries.forEach { accent ->
                OrbisChip(
                    stringResource(accent.labelRes()),
                    accent == appearance.accent,
                    { onAppearanceChange(appearance.copy(accent = accent)) },
                    swatch = Brush.linearGradient(listOf(accent.start, accent.end)),
                )
            }
        }
        Choices(R.string.appearance_background) {
            Backdrop.entries.forEach { backdrop ->
                OrbisChip(stringResource(backdrop.labelRes()), backdrop == appearance.backdrop, { onAppearanceChange(appearance.copy(backdrop = backdrop)) })
            }
        }
        if (appearance.backdrop == Backdrop.Orbit) {
            Choices(R.string.appearance_orbit_palette) {
                OrbitPalette.entries.forEach { palette ->
                    OrbisChip(
                        stringResource(palette.labelRes()),
                        palette == appearance.orbit,
                        { onAppearanceChange(appearance.copy(orbit = palette)) },
                        swatch = Brush.linearGradient(listOf(palette.swatchStart, palette.swatchEnd)),
                    )
                }
            }
            Choices(R.string.appearance_motion) {
                Motion.entries.forEach { motion ->
                    OrbisChip(stringResource(motion.labelRes()), motion == appearance.motion, { onAppearanceChange(appearance.copy(motion = motion)) })
                }
            }
        }
        // With a plain background there is nothing to make stronger.
        if (appearance.backdrop != Backdrop.Solid) Choices(R.string.appearance_intensity) {
            Intensity.entries.forEach { intensity ->
                OrbisChip(stringResource(intensity.labelRes()), intensity == appearance.intensity, { onAppearanceChange(appearance.copy(intensity = intensity)) })
            }
        }
    }
}

/** A row that opens a page: 8 of the 12 columns, left-aligned. */
@Composable
private fun PageRow(@StringRes label: Int, focus: FocusRequester, onClick: () -> Unit) {
    OrbisRow(onClick, Modifier.fillMaxWidth(RowWidth).heightIn(min = FocusTargetHeight).focusRequester(focus)) {
        Text(stringResource(label), Modifier.align(Alignment.CenterStart).padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(@StringRes label: Int, chips: @Composable () -> Unit) {
    Column(Modifier.padding(top = Spacing.Medium), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = OrbisTheme.colors.textMuted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Small), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) { chips() }
    }
}

private const val RowWidth = 8f / 12f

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

private fun Accent.labelRes() = when (this) {
    Accent.Aurora -> R.string.accent_aurora
    Accent.Orbis -> R.string.accent_orbis
    Accent.Nova -> R.string.accent_nova
    Accent.Sdk -> R.string.accent_sdk
    Accent.Mono -> R.string.accent_mono
}

private fun Backdrop.labelRes() = when (this) {
    Backdrop.Aurora -> R.string.background_aurora
    Backdrop.Gradient -> R.string.background_gradient
    Backdrop.Solid -> R.string.background_solid
    Backdrop.Orbit -> R.string.background_orbit
}

private fun OrbitPalette.labelRes() = when (this) {
    OrbitPalette.Graphite -> R.string.orbit_graphite
    OrbitPalette.Indigo -> R.string.orbit_indigo
}

private fun Motion.labelRes() = when (this) {
    Motion.Video -> R.string.motion_video
    Motion.Still -> R.string.motion_still
    Motion.Off -> R.string.motion_off
}

private fun Intensity.labelRes() = when (this) {
    Intensity.Low -> R.string.intensity_low
    Intensity.Medium -> R.string.intensity_medium
    Intensity.High -> R.string.intensity_high
}

@Preview(device = Devices.TV_1080p)
@Composable
private fun SettingsScreenPreview() {
    OrbisLinkTvTheme { Surface { SettingsScreen() } }
}
