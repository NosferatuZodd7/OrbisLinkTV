// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.about

import io.github.nosferatuzodd7.orbislinktv.ui.theme.ChipGap
import io.github.nosferatuzodd7.orbislinktv.ui.theme.copying
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ToneText
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asGroup
import io.github.nosferatuzodd7.orbislinktv.ui.theme.outlined
import io.github.nosferatuzodd7.orbislinktv.ui.theme.own
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asWritten
import io.github.nosferatuzodd7.orbislinktv.ui.theme.display
import io.github.nosferatuzodd7.orbislinktv.ui.theme.fadeBottomEdge
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopInset
import io.github.nosferatuzodd7.orbislinktv.ui.ReportScroll
import io.github.nosferatuzodd7.orbislinktv.ui.showsPageTop
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.ui.Openers
import io.github.nosferatuzodd7.orbislinktv.ui.rememberOpeners
import io.github.nosferatuzodd7.orbislinktv.ui.settings.UpdateStatus
import io.github.nosferatuzodd7.orbislinktv.ui.settings.UpdatesUiState
import io.github.nosferatuzodd7.orbislinktv.ui.settings.labelRes
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusBorderWidth
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PillShape
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusTargetHeight
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisCard
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PrimaryRoom
import io.github.nosferatuzodd7.orbislinktv.ui.theme.focusLook
import io.github.nosferatuzodd7.orbislinktv.ui.theme.mono
import io.github.nosferatuzodd7.orbislinktv.ui.theme.rememberFocused
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Theme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.panel
import io.github.nosferatuzodd7.orbislinktv.updater.Channel


/**
 * About (ADR-0002), lean: the logo, the name, the version, the channel, Check for updates in the first slot, the
 * licences, and Credits, a page of its own. Nothing here opens anything outside the app: a TV may have no browser.
 */
@Composable
fun AboutScreen(
    version: String,
    updates: UpdatesUiState,
    onCheckForUpdates: () -> Unit,
    onOpenLicense: () -> Unit,
    onOpenNotices: () -> Unit,
    onBackToMenu: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleChannel: () -> Unit = {},
    onOpenCredits: () -> Unit = {},
) {
    var hasFocus by remember { mutableStateOf(false) }
    val openers = rememberOpeners(3)
    // Back from anywhere on the page goes to the top bar.
    BackHandler(enabled = hasFocus, onBack = onBackToMenu)
    // Entering the page from the top bar lands on its main action, not on the channel tag above it.
    val checkFocus = remember { FocusRequester() }
    Column(
        modifier
            .fillMaxSize()
            .onFocusChanged { hasFocus = it.hasFocus }
            .focusRestorer(checkFocus)
            .focusGroup()
            .padding(top = LocalTopInset.current + 48.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.XLarge),
    ) {
        Hero(
            version, updates, onCheckForUpdates, onToggleChannel, openers, checkFocus,
            openers.open(0, onOpenLicense), openers.open(1, onOpenNotices), openers.open(2, onOpenCredits),
        )
    }
}

/** Credits, under About: who made the app and what it is built on (one card each), then the legal text. */
@Composable
fun CreditsScreen(modifier: Modifier = Modifier) {
    // A focused card grows 6%: scrolled to with a margin, so its edge is not cut off at the top or bottom.
    val margin = with(LocalDensity.current) { 24.dp.toPx() }
    val spec = remember(margin) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val start = offset - margin
                val end = offset + size + margin
                return when {
                    start < 0 || end - start > containerSize -> start
                    end > containerSize -> end - containerSize
                    else -> 0f
                }
            }
        }
    }
    val scroll = rememberScrollState()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() } // the page opens on its first card
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        Column(
            modifier.fillMaxSize().focusRequester(first).focusGroup().fadeBottomEdge().verticalScroll(scroll).padding(bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.XLarge),
        ) {
            Text(stringResource(R.string.about_credits_open), style = MaterialTheme.typography.headlineMedium)
            MadeBy()
            // The title, Made by and the heading take no focus: back up in the first row of cards shows them again, so Up
            // from there never leaves for the top bar with the page still scrolled.
            Credits(Modifier.showsPageTop(scroll))
            Footer()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hero(
    version: String,
    updates: UpdatesUiState,
    onCheck: () -> Unit,
    onToggleChannel: () -> Unit,
    openers: Openers,
    checkFocus: FocusRequester,
    onOpenLicense: () -> Unit,
    onOpenNotices: () -> Unit,
    onOpenCredits: () -> Unit,
) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.XLarge)) {
        Image(
            painterResource(R.drawable.orbislinktv_logo_80dp),
            contentDescription = null,
            Modifier.size(80.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(stringResource(R.string.app_name), style = type.displayMedium.asWritten(), color = colors.title.takeOrElse { colors.text })
            Text(stringResource(R.string.about_tagline), Modifier.widthIn(max = 560.dp), style = type.bodyMedium, color = colors.textMuted)
            // A debug or locally built APK has no updater: its buttons still answer, with why.
            var askedWhileDisabled by rememberSaveable { mutableStateOf(false) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(ChipGap), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                Tag("v$version", colors.textMuted, mono = true)
                // The channel tag switches it, as Settings > Updates does: Up from the buttons below reaches it.
                val tagFocused = rememberFocused()
                Surface(
                    onClick = { if (updates.enabled) onToggleChannel() else askedWhileDisabled = true },
                    // Alone on its line: Left and Right stay, never down a line to the buttons.
                    modifier = Modifier.focusLook(tagFocused, 1.05f).outlined({ tagFocused.value }, PillShape, colors.outlineSmall).focusProperties { left = FocusRequester.Cancel; right = FocusRequester.Cancel },
                    shape = ClickableSurfaceDefaults.shape(PillShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (tagFocused.value) colors.focus.takeOrElse { Color.Transparent } else Color.Transparent,
                        focusedContainerColor = colors.focus.takeOrElse { Color.Transparent },
                        pressedContainerColor = colors.focus.takeOrElse { Color.Transparent },
                    ),
                    glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None, pressedGlow = Glow.None),
                    scale = ClickableSurfaceDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 1f),
                ) {
                    val beta = updates.channel == Channel.BETA
                    Tag(
                        stringResource(if (beta) R.string.about_channel_beta else R.string.about_channel_stable),
                        if (!colors.own) colors.control else if (tagFocused.value) colors.onFocus else if (beta) colors.warn else colors.textMuted,
                        pill = true,
                    )
                }
                Tag("AGPL-3.0-or-later", colors.textMuted)
            }
            FlowRow(
                Modifier.padding(top = Spacing.Small),
                horizontalArrangement = Arrangement.spacedBy(Spacing.Medium),
                verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
            ) {
                OrbisButton(onClick = { if (updates.enabled) onCheck() else askedWhileDisabled = true }, Modifier.focusRequester(checkFocus), primary = true) {
                    Text(stringResource(R.string.updates_check))
                }
                if (!colors.own) PrimaryRoom()
                OrbisButton(onClick = onOpenLicense, modifier = Modifier.focusRequester(openers.requester(0))) { Text(stringResource(R.string.about_full_license)) }
                OrbisButton(onClick = onOpenNotices, modifier = Modifier.focusRequester(openers.requester(1))) { Text(stringResource(R.string.about_notices)) }
                OrbisButton(onClick = onOpenCredits, modifier = Modifier.focusRequester(openers.requester(2))) { Text(stringResource(R.string.about_credits_open)) }
            }
            val status: Pair<String, Color>? = when {
                !updates.enabled -> if (askedWhileDisabled) stringResource(R.string.updates_disabled) to colors.textMuted else null
                else -> when (val s = updates.status) {
                    UpdateStatus.Checking -> stringResource(R.string.updates_checking) to colors.textMuted
                    UpdateStatus.UpToDate -> stringResource(R.string.updates_up_to_date) to colors.ok
                    is UpdateStatus.Found ->
                        stringResource(R.string.updates_found, s.version) + " " + stringResource(R.string.about_update_where) to colors.warn
                    is UpdateStatus.Failed -> stringResource(s.failure?.labelRes() ?: R.string.update_failure_network) to colors.error
                    else -> null
                }
            }
            status?.let { (text, tone) -> ToneText(text, tone, style = type.bodySmall) }
            val source = stringResource(R.string.source_url).removePrefix("https://")
            Text(
                type.bodySmall.copying(stringResource(R.string.about_source, source), source),
                Modifier.padding(top = Spacing.Small),
                style = type.bodySmall,
                color = colors.textMuted,
            )
        }
    }
}

@Composable
private fun MadeBy() {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    val shape = MaterialTheme.shapes.large
    Column(
        Modifier
            .widthIn(max = 640.dp)
            .panel(colors, shape)
            .padding(horizontal = Spacing.XLarge, vertical = Spacing.Large),
        verticalArrangement = Arrangement.spacedBy(Spacing.Small),
    ) {
        Text(stringResource(R.string.about_made_by), style = type.labelLarge.copy(color = colors.textMuted).asGroup())
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.XLarge)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painterResource(R.drawable.creator_wordmark),
                    contentDescription = "NosferatuZodd7",
                    Modifier.size(width = 200.dp, height = 92.dp),
                    contentScale = ContentScale.Fit,
                    // Its cream graded to the cool white of the text: black stays black, light turns blue-white; a theme keeps the cream.
                    colorFilter = CoolWhite.takeIf { OrbisTheme.appearance.theme == Theme.Premiere },
                )
                Text(stringResource(R.string.about_creator_role), style = type.bodySmall, color = colors.textMuted)
            }
            Text("×", style = type.headlineMedium.copy(fontWeight = FontWeight.Normal), color = colors.textMuted)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Claude in words only: Anthropic's logo is theirs to place.
                Text("Claude", style = type.displaySmall.display(), color = colors.text)
                Text("Anthropic", style = type.labelMedium, color = colors.textMuted)
                Text(stringResource(R.string.about_claude_role), Modifier.padding(top = 4.dp), style = type.bodySmall, color = colors.textMuted)
            }
        }
    }
}

@Composable
private fun Credits(firstRow: Modifier = Modifier) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    // Each card spans 4 of the 12 columns: three a row at every interface size.
    val columns = 3
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        Text(stringResource(R.string.about_credits_title), style = type.headlineSmall.asGroup())
        credits.chunked(columns).forEachIndexed { i, row ->
            Row((if (i == 0) firstRow else Modifier).fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
                row.forEach { CreditCard(it, Modifier.weight(1f).fillMaxHeight()) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CreditCard(credit: Credit, modifier: Modifier = Modifier) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    // Focusable so the D-pad reaches and scrolls to it; there is nothing to open.
    OrbisCard(onClick = {}, modifier = modifier.heightIn(min = FocusTargetHeight)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(credit.name, style = type.titleSmall, color = colors.text)
            Text(stringResource(credit.what), style = type.bodySmall, color = colors.textMuted)
            // Only the version is mono: it is what gets compared.
            Text(
                buildAnnotatedString {
                    append(credit.license)
                    if (credit.version.isNotEmpty()) withStyle(SpanStyle(fontFamily = type.bodySmall.mono().fontFamily)) { append("  " + credit.version) }
                },
                Modifier.padding(top = 4.dp),
                style = type.labelSmall,
                color = colors.textMuted,
            )
        }
    }
}

@Composable
private fun Footer() {
    val colors = OrbisTheme.colors
    val style = MaterialTheme.typography.bodySmall.copy(textAlign = TextAlign.Center)
    val source = stringResource(R.string.source_url).removePrefix("https://")
    var focused by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.medium
    // The last focus target, so the D-pad scrolls down to the legal text too; it marks the focus with its edge only.
    Column(
        Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .border(FocusBorderWidth, if (focused) colors.ring else Color.Transparent, shape)
            .padding(horizontal = Spacing.Large, vertical = Spacing.Medium),
        verticalArrangement = Arrangement.spacedBy(Spacing.Small),
    ) {
        listOf(
            stringResource(R.string.about_license),
            stringResource(R.string.about_copyright) + " · " + stringResource(R.string.about_no_warranty),
            stringResource(R.string.about_trademarks),
            stringResource(R.string.about_source, source),
        ).forEach { Text(style.copying(it, source), Modifier.fillMaxWidth(), style = style, color = colors.textMuted) }
    }
}

private val CoolWhite = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0.20f, 0.66f, 0.07f, 0f, 0f,
            0.20f, 0.67f, 0.07f, 0f, 0f,
            0.21f, 0.71f, 0.08f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/** A short fact under the title: plain text, or a tinted [pill] when it is the one that can be switched. */
@Composable
private fun Tag(text: String, tone: Color, mono: Boolean = false, pill: Boolean = false) = Text(
    text,
    Modifier
        .then(if (pill) Modifier.background(OrbisTheme.colors.tag.takeOrElse { tone.copy(alpha = 0.14f) }, PillShape) else Modifier)
        .padding(horizontal = if (pill) 12.dp else 0.dp, vertical = 4.dp),
    style = MaterialTheme.typography.labelMedium.let { if (mono) it.mono() else it },
    color = tone,
)

@Preview(device = Devices.TV_1080p)
@Composable
private fun AboutScreenPreview() {
    OrbisLinkTvTheme {
        Surface {
            AboutScreen("0.1.0", UpdatesUiState(enabled = true, channel = Channel.BETA), {}, {}, {}, {})
        }
    }
}
