package io.github.nosferatuzodd7.orbislinktv.ui.settings

import io.github.nosferatuzodd7.orbislinktv.ui.theme.ChipGap
import io.github.nosferatuzodd7.orbislinktv.ui.theme.own
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asPlace
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Theme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.corner
import io.github.nosferatuzodd7.orbislinktv.ui.theme.fadeBottomEdge
import io.github.nosferatuzodd7.orbislinktv.ui.theme.fadeTopEdge
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PillShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopInset
import io.github.nosferatuzodd7.orbislinktv.ui.ReportScroll
import androidx.annotation.StringRes
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.LayoutChoice
import io.github.nosferatuzodd7.orbislinktv.ui.rememberOpeners
import io.github.nosferatuzodd7.orbislinktv.ui.showsPageTop
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Accent
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Appearance
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Backdrop
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Intensity
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Motion
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbitPalette
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisChip
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisRow
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.TransferLook
import io.github.nosferatuzodd7.orbislinktv.ui.theme.TransferMeter
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import kotlin.math.roundToInt

/**
 * The categories of the left pane. Accounts, Updates, Storage and TV name open a page; the others show their choices on the
 * right: Controllers the PlayStation buttons, then rows to the controllers list and the controller test; Microphone
 * on or off and Test microphone (or why it is unavailable).
 */
private enum class Category(@param:StringRes val label: Int, @param:StringRes val description: Int) {
    Accounts(R.string.settings_accounts, R.string.settings_accounts_desc),
    Controllers(R.string.settings_controllers, R.string.settings_controllers_desc),
    Microphone(R.string.settings_microphone, R.string.settings_microphone_desc),
    Updates(R.string.settings_updates, R.string.settings_updates_desc),
    Storage(R.string.settings_storage, R.string.settings_storage_desc),
    TvName(R.string.settings_tv_name, R.string.settings_tv_name_desc),
    Size(R.string.settings_ui_size, R.string.settings_ui_size_desc),
    Look(R.string.settings_appearance, R.string.settings_appearance_desc),
}

// Openers past the categories': the Controllers pane's two rows.
private val ControllersListOpener = Category.entries.size
private val ControllerTestOpener = Category.entries.size + 1

/**
 * Settings in two panes: the categories on the left (rows without outlines, the focused one the white fill; a choice
 * shows its value under its name), and on the right the focused category's one plain description and, for a choice,
 * its options (the chosen one with a check mark). Right enters the options, Left comes back to the category. Stream
 * settings live on the pre-session screen, next to Start, where they apply. The interface size and the appearance
 * apply to the whole app at once.
 */
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    onOpenControllers: () -> Unit = {},
    onOpenUpdates: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    onOpenTvName: (() -> Unit)? = null,
    onOpenStorage: () -> Unit = {},
    onOpenControllerTest: () -> Unit = {},
    uiSize: UiSize = UiSize.Medium,
    onUiSizeChange: (UiSize) -> Unit = {},
    padLayout: LayoutChoice = LayoutChoice.Android,
    onPadLayoutChange: (LayoutChoice) -> Unit = {},
    appearance: Appearance = Appearance(),
    onAppearanceChange: (Appearance) -> Unit = {},
    microphoneAvailable: Boolean = true,
    microphone: Boolean = false,
    @StringRes microphoneNote: Int? = null,
    onMicrophoneChange: (Boolean) -> Unit = {},
    /** Test microphone, under the choices while a microphone is there. */
    microphoneTest: @Composable () -> Unit = {},
) {
    val openers = rememberOpeners(Category.entries.size + 2)
    val focusManager = LocalFocusManager.current
    var current by rememberSaveable { mutableStateOf(Category.Accounts) }
    val rows = remember { Category.entries.associateWith { FocusRequester() } }
    val listScroll = rememberScrollState()
    ReportScroll(listScroll)
    val pages = mapOf(
        Category.Accounts to onOpenAccounts,
        Category.Updates to onOpenUpdates,
        Category.Storage to onOpenStorage,
    ) + (onOpenTvName?.let { mapOf(Category.TvName to it) } ?: emptyMap())
    Row(modifier.fillMaxSize().padding(top = LocalTopInset.current + 8.dp), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        Column(
            Modifier
                .width(ListWidth)
                .fillMaxHeight()
                .fadeBottomEdge()
                .fadeTopEdge { listScroll.value > 0 } // no row shows cut at the top
                .focusRestorer(rows.getValue(current))
                .focusGroup()
                .verticalScroll(listScroll)
                .padding(bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.Small),
        ) {
            PageTitle(stringResource(R.string.nav_settings), Sign.Settings, Modifier.padding(bottom = Spacing.Small))
            Category.entries.forEach { category ->
                val page = pages[category]
                if (category == Category.TvName && page == null) return@forEach
                val value = when (category) {
                    Category.Size -> stringResource(uiSize.labelRes())
                    Category.Controllers -> stringResource(padLayout.labelRes())
                    Category.Look -> stringResource(if (appearance.theme == Theme.Premiere) appearance.accent.labelRes() else appearance.theme.labelRes())
                    Category.Microphone -> stringResource(
                        if (!microphoneAvailable) R.string.microphone_unavailable else if (microphone) R.string.choice_on else R.string.choice_off,
                    )
                    else -> null
                }
                val opener = category.ordinal.takeIf { page != null }
                CategoryRow(
                    label = category.label,
                    value = value,
                    open = category == current,
                    focus = rows.getValue(category),
                    opener = opener?.let(openers::requester),
                    onFocused = { current = category },
                    // A page opens; a choice sends the focus into its options on the right.
                    onClick = if (page != null) openers.open(category.ordinal, page) else ({ current = category; focusManager.moveFocus(FocusDirection.Right); Unit }),
                    modifier = if (category.ordinal == 0) Modifier.showsPageTop(listScroll) else Modifier,
                )
            }
        }
        val paneScroll = rememberScrollState()
        val firstChoice = remember { FocusRequester() }
        Column(
            // Right enters on the first choice (then the last one focused), not the one level with the row.
            Modifier.weight(1f).fillMaxHeight().fadeBottomEdge().focusRestorer(firstChoice).focusGroup().verticalScroll(paneScroll).padding(top = PaneTop, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.Large),
        ) {
            Text(stringResource(current.label), style = MaterialTheme.typography.headlineSmall.asPlace())
            Text(stringResource(current.description), Modifier.widthIn(max = 560.dp), style = MaterialTheme.typography.bodyLarge, color = OrbisTheme.colors.textMuted)
            when (current) {
                Category.Size -> Choices(null, firstChoice, paneScroll) {
                    UiSize.entries.forEach { size -> OrbisChip(stringResource(size.labelRes()), size == uiSize, { onUiSizeChange(size) }) }
                }
                Category.Controllers -> {
                    // How a PlayStation controller's buttons arrive depends on the TV's system (the controllers list shows it).
                    Choices(R.string.settings_pad_layout, firstChoice, paneScroll) {
                        LayoutChoice.entries.forEach { choice -> OrbisChip(stringResource(choice.labelRes()), choice == padLayout, { onPadLayoutChange(choice) }) }
                    }
                    Text(stringResource(R.string.settings_pad_layout_desc), Modifier.widthIn(max = 560.dp), style = MaterialTheme.typography.bodySmall, color = OrbisTheme.colors.textMuted)
                    // The list is a card of seven lines per controller: too long to sit here, so a row opens it.
                    listOf(
                        Triple(R.string.settings_controllers_list, ControllersListOpener, onOpenControllers),
                        Triple(R.string.settings_controller_test, ControllerTestOpener, onOpenControllerTest),
                    ).forEach { (label, index, page) ->
                        CategoryRow(label, null, false, openers.requester(index), null, {}, openers.open(index, page), Modifier.widthIn(max = 560.dp))
                    }
                }
                Category.Look -> AppearanceChoices(appearance, onAppearanceChange, firstChoice, paneScroll)
                Category.Microphone -> {
                    if (microphoneAvailable) Choices(null, firstChoice, paneScroll) {
                        listOf(true to R.string.choice_on, false to R.string.choice_off).forEach { (on, label) ->
                            OrbisChip(stringResource(label), microphone == on, { onMicrophoneChange(on) })
                        }
                    }
                    val note = if (microphoneAvailable) microphoneNote else R.string.microphone_none
                    if (note != null) Text(stringResource(note), Modifier.widthIn(max = 560.dp), style = MaterialTheme.typography.bodyMedium)
                    if (microphoneAvailable) {
                        // A platform trade-off, not ours to hide: a Bluetooth headset's microphone needs its call profile.
                        Text(stringResource(R.string.microphone_call_mode), Modifier.widthIn(max = 560.dp), style = MaterialTheme.typography.bodySmall, color = OrbisTheme.colors.textMuted)
                        microphoneTest()
                    }
                }
                else -> Unit
            }
        }
    }
}

/** A category: its name and, for a choice, its value under it in the second tier; a page shows a chevron. */
@Composable
private fun CategoryRow(
    @StringRes label: Int,
    value: String?,
    open: Boolean,
    focus: FocusRequester,
    opener: FocusRequester?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    OrbisRow(
        onClick,
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .focusRequester(focus)
            .then(if (opener != null) Modifier.focusRequester(opener) else Modifier)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() },
        chosen = open,
    ) {
        // The open category while the focus is on its choices: a short accent bar, as the top bar marks its open tab. In a theme always: the focus is outside it.
        if (open && !(focused && OrbisTheme.colors.own)) Box(Modifier.align(Alignment.CenterStart).padding(start = 6.dp).size(3.dp, 20.dp).background(OrbisTheme.colors.accent, PillShape))
        Row(Modifier.align(Alignment.CenterStart).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
                if (value != null) Text(value, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = OrbisTheme.colors.second))
            }
            if (value == null) Icon(OrbisIcons.Chevron, contentDescription = null, Modifier.size(20.dp))
        }
    }
}

@Composable
private fun AppearanceChoices(appearance: Appearance, onAppearanceChange: (Appearance) -> Unit, first: FocusRequester, page: ScrollState) {
    Choices(R.string.appearance_theme, first, page) {
        Theme.entries.forEach { theme -> OrbisChip(stringResource(theme.labelRes()), theme == appearance.theme, { onAppearanceChange(appearance.copy(theme = theme)) }, name = stringResource(R.string.theme_own)) }
    }
    if (appearance.theme == Theme.Premiere) OwnLookChoices(appearance, onAppearanceChange)
    if (appearance.theme.scene != null) Choices(R.string.appearance_scene) {
        listOf(true to R.string.choice_on, false to R.string.choice_off).forEach { (on, label) ->
            OrbisChip(stringResource(label), appearance.scene == on, { onAppearanceChange(appearance.copy(scene = on)) })
        }
    }
    TransferChoices(appearance, onAppearanceChange, page)
    // The tiles' pictures: off deletes every console's last screen (MainActivity, PreviewStore).
    Choices(R.string.appearance_last_screen) {
        listOf(true to R.string.choice_on, false to R.string.choice_off).forEach { (on, label) ->
            OrbisChip(stringResource(label), appearance.saveLastScreen == on, { onAppearanceChange(appearance.copy(saveLastScreen = on)) })
        }
    }
    // The Consoles card about the PC app: "Don't show again" turns it off, this is the one way back.
    Choices(R.string.appearance_sibling_tip) {
        listOf(true to R.string.sibling_tip_show, false to R.string.sibling_tip_hide).forEach { (on, label) ->
            OrbisChip(stringResource(label), appearance.siblingTip == on, { onAppearanceChange(appearance.copy(siblingTip = on)) })
        }
    }
}

/** The colours and the background of the app's own look: a theme brings its own, so these are not there with one. */
@Composable
private fun OwnLookChoices(appearance: Appearance, onAppearanceChange: (Appearance) -> Unit) {
    Choices(R.string.appearance_accent, group = true) { // Right from the last background does not go up into the colours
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

/** The transfers' looks and, under them, the chosen one at work: the focus coming in brings all of it into view, and going along the chips moves nothing. */
@Composable
private fun TransferChoices(appearance: Appearance, onAppearanceChange: (Appearance) -> Unit, page: ScrollState) {
    var top by remember { mutableIntStateOf(0) }
    // Where the page stops: at the group's label, with a little air over it.
    val above = with(LocalDensity.current) { (PaneTop - Spacing.Medium).roundToPx() }
    Column(
        Modifier
            .onPlaced { top = it.positionInParent().y.roundToInt() + above }
            .showsPageTop(page) { top }
            // On two lines, Right at the end of the first would go to the end of another group's.
            .focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Right) cancelFocusChange() } }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(Spacing.Large),
    ) {
        Choices(R.string.appearance_transfers) {
            TransferLook.entries.forEach { look -> OrbisChip(stringResource(look.labelRes()), look == appearance.transfer, { onAppearanceChange(appearance.copy(transfer = look)) }) }
        }
        // Only a picture: nothing is on its way. Lower at Large, whose two lines of chips leave it less room over the page's end.
        val tall = if (OrbisTheme.uiSize == UiSize.Large) 140.dp else 200.dp
        Box(Modifier.widthIn(max = 420.dp).fillMaxWidth().height(tall).background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(corner(12.dp))).padding(horizontal = Spacing.XLarge, vertical = Spacing.Small).clearAndSetSemantics {}, Alignment.Center) {
            TransferMeter(appearance.transfer, 0.62f, stopping = false, "E") // a letter that is itself with its right side unlit
        }
        Text(stringResource(R.string.appearance_transfers_desc), Modifier.widthIn(max = 420.dp), style = MaterialTheme.typography.bodySmall, color = OrbisTheme.colors.textMuted)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(@StringRes label: Int?, first: FocusRequester? = null, page: ScrollState? = null, group: Boolean = first != null, chips: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        if (label != null) Text(stringResource(label), style = MaterialTheme.typography.bodySmall, color = OrbisTheme.colors.textMuted)
        // [first]: the pane's first choices, under its heading and description, so they bring [page] back to its top.
        val top = (if (first != null) Modifier.focusRequester(first).then(if (page != null) Modifier.showsPageTop(page) else Modifier) else Modifier).then(if (group) Modifier.focusGroup() else Modifier)
        FlowRow(top, horizontalArrangement = Arrangement.spacedBy(ChipGap), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) { chips() }
    }
}

private val ListWidth = 360.dp
private val PaneTop = 64.dp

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

private fun Theme.labelRes() = when (this) {
    Theme.Premiere -> R.string.theme_own
    Theme.Tactical -> R.string.theme_tactical
    Theme.Ember -> R.string.theme_ember
    Theme.Bloom -> R.string.theme_bloom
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

private fun TransferLook.labelRes() = when (this) {
    TransferLook.Original -> R.string.transfer_original
    TransferLook.Letters -> R.string.transfer_letters
    TransferLook.Orbit -> R.string.transfer_orbit
    TransferLook.Cover -> R.string.transfer_cover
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
