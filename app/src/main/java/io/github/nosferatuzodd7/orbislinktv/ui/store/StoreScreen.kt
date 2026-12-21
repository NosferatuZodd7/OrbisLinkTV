// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.store

import android.animation.ValueAnimator
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.DetailRow
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ErrorText
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetConfirm
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SideSheet
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.drawProgress
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.InfoCard
import io.github.nosferatuzodd7.orbislinktv.ui.showsPageTop
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing

/** One app as the Store lists it: from the catalogues later, example data in the screenshots for now. */
data class StoreItem(
    val id: String,
    val name: String,
    val author: String,
    val version: String,
    val sizeBytes: Long,
    /** The catalogue it comes from, by name (homebrew.page, PKG-Zone). */
    val source: String,
    val description: String,
    /** The version on the console, or null when it is not installed. */
    val installed: String? = null,
)

/** Where the open app's sheet is: its details, a confirmation, an install under way or how one failed. */
sealed interface StoreStep {
    data object Details : StoreStep
    data object ConfirmInstall : StoreStep
    data object ConfirmRemove : StoreStep
    data class Progress(val stage: Stage, val doneBytes: Long, val totalBytes: Long, val bytesPerSecond: Long) : StoreStep
    /** [message]: a plain-word failure that may name the app (%1$s). */
    data class Failed(@param:StringRes val message: Int) : StoreStep

    enum class Stage(@param:StringRes val label: Int) {
        Checking(R.string.hbstore_stage_checking),
        Sending(R.string.hbstore_stage_sending),
        Installing(R.string.hbstore_stage_installing),
        HomeScreen(R.string.hbstore_stage_home),
    }
}

interface StoreEvents {
    fun open(item: StoreItem) {}
    fun close() {}
    fun askInstall() {}
    fun askRemove() {}
    fun confirm() {}
    fun cancel() {}
}

/**
 * A console's Store, laid out as its Payloads page: the title with the console's name, one quiet line, then the apps as
 * Payloads' cards, three a row, under the name of the catalogue they come from. OK on a card opens its side sheet, the
 * console's sheet with the app's details, the confirmations, the progress and the errors.
 */
@Composable
fun StoreScreen(consoleName: String, items: List<StoreItem>, open: StoreItem?, step: StoreStep, events: StoreEvents) {
    BackHandler(enabled = open != null) { events.cancel() }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            Text(stringResource(R.string.hbstore_title, consoleName), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.hbstore_hint), style = MaterialTheme.typography.bodySmall, color = OrbisTheme.colors.textMuted)
            StoreList(items, events)
        }
        open?.let { StoreSheet(it, consoleName, step, events) }
    }
}

@Composable
private fun StoreList(items: List<StoreItem>, events: StoreEvents) {
    val listState = rememberLazyListState()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    val columns = 3
    LazyColumn(state = listState, contentPadding = PaddingValues(vertical = Spacing.Medium), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        items.groupBy { it.source }.forEach { (source, group) ->
            item(key = source) {
                Text(source, Modifier.padding(top = Spacing.Small), style = MaterialTheme.typography.labelMedium, color = OrbisTheme.colors.textMuted)
            }
            items(group.chunked(columns), key = { it.first().id }) { row ->
                val top = row.first() == items.first()
                Row((if (top) Modifier.showsPageTop(listState) else Modifier).fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
                    row.forEach { item ->
                        StoreCard(item, { events.open(item) }, Modifier.weight(1f).fillMaxHeight().then(if (item == items.first()) Modifier.focusRequester(first) else Modifier))
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Payloads' card: name and version, two lines of description, and what the console has (a word, never a colour alone). */
@Composable
private fun StoreCard(item: StoreItem, onClick: () -> Unit, modifier: Modifier) {
    val colors = OrbisTheme.colors
    val (tag, tone, icon) = when (item.installed) {
        null -> Triple(listOf(item.author, size(item.sizeBytes)), colors.textMuted, null)
        item.version -> Triple(listOf(stringResource(R.string.hbstore_installed)), colors.ok, OrbisIcons.Check)
        else -> Triple(listOf(stringResource(R.string.hbstore_update_to, item.version)), colors.text, OrbisIcons.Refresh)
    }
    InfoCard("${item.name} · ${item.version}", item.description, tag, tone, icon, onClick, modifier)
}

/** The console's side sheet for one app; the first control of each step has the focus, never Remove. */
@Composable
private fun StoreSheet(item: StoreItem, consoleName: String, step: StoreStep, events: StoreEvents) {
    val type = MaterialTheme.typography
    val muted = OrbisTheme.colors.textMuted
    val first = remember { FocusRequester() }
    LaunchedEffect(step) { first.requestFocus() }
    SideSheet {
        when (step) {
            StoreStep.Details -> {
                Text(item.name, Modifier.semantics { heading() }, style = type.displaySmall)
                Text(item.description, style = type.bodyMedium, color = muted)
                // Two short values side by side, as in the console's sheet, so it fits a 540 dp screen without scrolling.
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
                    DetailRow(R.string.hbstore_author, item.author, Modifier.weight(1f))
                    DetailRow(R.string.hbstore_source, item.source, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
                    DetailRow(R.string.hbstore_version, item.version, Modifier.weight(1f))
                    DetailRow(
                        R.string.hbstore_on_console,
                        item.installed?.let { stringResource(R.string.hbstore_installed_version, it) } ?: stringResource(R.string.hbstore_not_installed),
                        Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
                    DetailRow(R.string.hbstore_size, size(item.sizeBytes), Modifier.weight(1f))
                    DetailRow(R.string.hbstore_id, item.id, Modifier.weight(1f), mono = true)
                }
                if (item.installed != item.version) {
                    OrbisButton(onClick = events::askInstall, modifier = Modifier.focusRequester(first)) {
                        Text(stringResource(if (item.installed == null) R.string.hbstore_install else R.string.hbstore_update))
                    }
                }
                OrbisButton(onClick = events::close, modifier = if (item.installed == item.version) Modifier.focusRequester(first) else Modifier) {
                    Text(stringResource(R.string.sheet_close))
                }
                if (item.installed != null) {
                    Spacer(Modifier.height(Spacing.Medium)) // apart from the rest, last, as the console's Forget
                    OrbisButton(onClick = events::askRemove, danger = true) { Text(stringResource(R.string.hbstore_remove)) }
                }
            }
            StoreStep.ConfirmInstall -> SheetConfirm(
                stringResource(R.string.hbstore_confirm_install, item.name, consoleName),
                stringResource(R.string.hbstore_confirm_install_explain, size(item.sizeBytes), item.source),
                stringResource(R.string.hbstore_install),
                first,
                events::cancel,
                events::confirm,
                danger = false,
            )
            StoreStep.ConfirmRemove -> SheetConfirm(
                stringResource(R.string.hbstore_confirm_remove, item.name, consoleName),
                stringResource(R.string.hbstore_confirm_remove_explain),
                stringResource(R.string.hbstore_remove),
                first,
                events::cancel,
                events::confirm,
            )
            is StoreStep.Progress -> {
                Text(item.name, Modifier.semantics { heading() }, style = type.displaySmall)
                Text(stringResource(step.stage.label), style = type.bodyLarge)
                ProgressLine()
                Text(
                    stringResource(R.string.hbstore_progress, size(step.doneBytes), size(step.totalBytes), size(step.bytesPerSecond)),
                    style = type.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = muted,
                )
                OrbisButton(onClick = events::cancel, modifier = Modifier.focusRequester(first)) { Text(stringResource(R.string.consoles_add_cancel)) }
            }
            is StoreStep.Failed -> {
                Text(item.name, Modifier.semantics { heading() }, style = type.displaySmall)
                ErrorText(stringResource(step.message, item.name))
                OrbisButton(onClick = events::close, modifier = Modifier.focusRequester(first)) { Text(stringResource(R.string.sheet_close)) }
            }
        }
    }
}

/**
 * The launch's bar under Play ([drawProgress]: 3 dp, the track at 20%, one segment crossing), in the content colour: the
 * words under it carry the amounts. As on the billboard, only the system's "Remove animations" takes it away.
 */
@Composable
private fun ProgressLine() {
    if (!remember { ValueAnimator.areAnimatorsEnabled() }) return
    val color = OrbisTheme.colors.text
    val sweep = rememberInfiniteTransition(label = "store progress").animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "bar")
    Spacer(Modifier.fillMaxWidth().height(Spacing.Small).drawBehind { drawProgress(color, 0f, 0f, size.width, sweep.value) })
}

@Composable
private fun size(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)
