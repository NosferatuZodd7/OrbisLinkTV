// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.about

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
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
import io.github.nosferatuzodd7.orbislinktv.ui.theme.MonoFamily
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import io.github.nosferatuzodd7.orbislinktv.ui.theme.glass
import io.github.nosferatuzodd7.orbislinktv.updater.Channel
import java.util.Locale
import kotlinx.coroutines.launch

private val Pill = RoundedCornerShape(percent = 50)

/**
 * About (ADR-0002), laid out like the PC app's About page without its links: a TV may have no browser, so nothing here
 * opens anything outside the app. The credit cards take the focus only so the D-pad can scroll through them.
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
) {
    var hasFocus by remember { mutableStateOf(false) }
    val openers = rememberOpeners(2)
    // Back from anywhere on the page goes to the side menu, as Left does from its first column.
    BackHandler(enabled = hasFocus, onBack = onBackToMenu)
    // A focused card grows 6% and glows: scrolled to with a margin, so its edge is not cut off at the top or bottom.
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
    val scope = rememberCoroutineScope()
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        Column(
            modifier
                .fillMaxSize()
                .onFocusChanged { hasFocus = it.hasFocus }
                .verticalScroll(scroll)
                .padding(top = 28.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            // The spec scrolls only enough to show the focused control, which would leave the logo, title and tags above
            // it out of view: focus anywhere in the hero shows the page from the top.
            Hero(
                version, updates, onCheckForUpdates, onToggleChannel, openers,
                openers.open(0, onOpenLicense), openers.open(1, onOpenNotices),
                Modifier.onFocusChanged { if (it.hasFocus) scope.launch { scroll.animateScrollTo(0) } },
            )
            EngravedRule()
            MadeBy()
            Credits()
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
    onOpenLicense: () -> Unit,
    onOpenNotices: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
        Image(
            painterResource(R.drawable.orbislinktv_logo),
            contentDescription = null,
            Modifier
                .size(104.dp)
                .drawBehind {
                    drawCircle(
                        Brush.radialGradient(listOf(colors.brass.copy(alpha = 0.30f), Color.Transparent), center, size.minDimension * 0.75f),
                        radius = size.minDimension * 0.75f,
                    )
                },
        )
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Eyebrow(stringResource(R.string.nav_about))
            Text(stringResource(R.string.app_name), style = type.headlineMedium, color = colors.ink)
            Text(stringResource(R.string.about_tagline), style = type.bodyMedium, color = colors.textMuted)
            // A debug or locally built APK has no updater: its buttons still answer, with why.
            var askedWhileDisabled by rememberSaveable { mutableStateOf(false) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Small), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                Tag("v$version", colors.accent, mono = true)
                // The channel tag switches it, as Settings > Updates does: Up from the buttons below reaches it.
                Surface(
                    onClick = { if (updates.enabled) onToggleChannel() else askedWhileDisabled = true },
                    shape = ClickableSurfaceDefaults.shape(Pill),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        pressedContainerColor = Color.Transparent,
                    ),
                    border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(FocusBorderWidth, colors.brass), shape = Pill)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                ) {
                    if (updates.channel == Channel.BETA) {
                        Tag(stringResource(R.string.about_channel_beta), colors.warn)
                    } else {
                        Tag(stringResource(R.string.about_channel_stable), colors.textMuted)
                    }
                }
                Tag("AGPL-3.0-or-later", colors.textMuted, mono = true)
            }
            FlowRow(
                Modifier.padding(top = Spacing.Small),
                horizontalArrangement = Arrangement.spacedBy(Spacing.Medium),
                verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
            ) {
                OrbisButton(onClick = { if (updates.enabled) onCheck() else askedWhileDisabled = true }, primary = true) {
                    Text(stringResource(R.string.updates_check))
                }
                OrbisButton(onClick = onOpenLicense, modifier = Modifier.focusRequester(openers.requester(0))) { Text(stringResource(R.string.about_full_license)) }
                OrbisButton(onClick = onOpenNotices, modifier = Modifier.focusRequester(openers.requester(1))) { Text(stringResource(R.string.about_notices)) }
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
            status?.let { (text, color) -> Text(text, style = type.bodySmall, color = color) }
        }
    }
}

/** A fine groove across the page: a dark line under a light one. */
@Composable
private fun EngravedRule() {
    val fade = { c: Color -> Brush.horizontalGradient(listOf(Color.Transparent, c, Color.Transparent)) }
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(fade(Color.Black.copy(alpha = 0.45f))))
        Box(Modifier.fillMaxWidth().height(1.dp).background(fade(Color.White.copy(alpha = 0.14f))))
    }
}

@Composable
private fun MadeBy() {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    val shape = MaterialTheme.shapes.large
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 720.dp)
                .glass(colors, shape)
                .border(1.dp, colors.brass.copy(alpha = 0.45f), shape)
                .padding(horizontal = 32.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Hairline(colors.brass, towardsText = true)
                Eyebrow(stringResource(R.string.about_made_by), Modifier.padding(horizontal = Spacing.Medium))
                Hairline(colors.brass, towardsText = false)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painterResource(R.drawable.creator_wordmark),
                        contentDescription = "NosferatuZodd7",
                        Modifier.size(width = 260.dp, height = 120.dp),
                        contentScale = ContentScale.Fit,
                    )
                    Text(stringResource(R.string.about_creator_role), style = type.bodySmall, color = colors.textMuted)
                }
                Text("×", style = type.displaySmall.copy(fontWeight = FontWeight.Normal), color = colors.brass)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // Claude in words only: Anthropic's logo is theirs to place.
                    Text("Claude", style = type.displaySmall.copy(fontSize = 44.sp), color = colors.ink)
                    Eyebrow("Anthropic")
                    Text(stringResource(R.string.about_claude_role), Modifier.padding(top = 6.dp), style = type.bodySmall, color = colors.textMuted)
                }
            }
        }
    }
}

@Composable
private fun Hairline(color: Color, towardsText: Boolean) {
    val stops = if (towardsText) listOf(Color.Transparent, color) else listOf(color, Color.Transparent)
    Box(Modifier.width(96.dp).height(1.dp).background(Brush.horizontalGradient(stops)))
}

@Composable
private fun Credits() {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    // Three a row at the smallest interface size, where they still fit; two otherwise.
    val columns = if (OrbisTheme.uiSize == UiSize.Small) 3 else 2
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        Column {
            Eyebrow(stringResource(R.string.about_credits))
            Text(stringResource(R.string.about_credits_title), style = type.headlineSmall, color = colors.ink)
        }
        credits.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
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
    val shape = MaterialTheme.shapes.medium
    Surface(
        onClick = {}, // focusable so the D-pad reaches and scrolls to it; there is nothing to open
        modifier = modifier.heightIn(min = 56.dp),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            pressedContainerColor = Color.Transparent,
            contentColor = colors.text,
            focusedContentColor = colors.text,
            pressedContentColor = colors.text,
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(FocusBorderWidth, colors.brass))),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(colors.brass.copy(alpha = 0.25f), 8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
    ) {
        Column(Modifier.fillMaxSize().glass(colors, shape).padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text(credit.name, style = type.titleSmall, color = colors.ink)
            Text("${stringResource(credit.what)} · ${credit.license}", style = type.bodySmall, color = colors.textMuted)
            if (credit.version.isNotEmpty()) {
                Text(credit.version, Modifier.padding(top = 4.dp), style = type.labelMedium.copy(fontFamily = MonoFamily, fontWeight = FontWeight.Normal), color = colors.accent)
            }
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
            .border(FocusBorderWidth, if (focused) colors.brass.copy(alpha = 0.6f) else Color.Transparent, shape)
            .padding(horizontal = Spacing.Large, vertical = Spacing.Medium),
        verticalArrangement = Arrangement.spacedBy(Spacing.Small),
    ) {
        listOf(
            stringResource(R.string.about_license),
            stringResource(R.string.about_copyright) + " · " + stringResource(R.string.about_no_warranty),
            stringResource(R.string.about_trademarks),
            stringResource(R.string.about_source, source),
        ).forEach { Text(it, Modifier.fillMaxWidth(), style = style, color = colors.textMuted) }
    }
}

@Composable
private fun Eyebrow(text: String, modifier: Modifier = Modifier) = Text(
    text.uppercase(Locale.ROOT),
    modifier,
    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp),
    color = OrbisTheme.colors.brass,
)

@Composable
private fun Tag(text: String, tone: Color, mono: Boolean = false) = Text(
    text,
    Modifier
        .background(tone.copy(alpha = 0.12f), Pill)
        .border(1.dp, tone.copy(alpha = 0.38f), Pill)
        .padding(horizontal = 12.dp, vertical = 4.dp),
    style = MaterialTheme.typography.labelSmall.let { if (mono) it.copy(fontFamily = MonoFamily) else it },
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
