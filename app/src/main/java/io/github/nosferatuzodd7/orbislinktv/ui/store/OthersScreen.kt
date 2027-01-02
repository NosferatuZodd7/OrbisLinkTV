// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.store

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.RemotePlaySession
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleStore
import io.github.nosferatuzodd7.orbislinktv.store.OtherDevices
import io.github.nosferatuzodd7.orbislinktv.store.OtherJob
import io.github.nosferatuzodd7.orbislinktv.store.capitalized
import io.github.nosferatuzodd7.orbislinktv.store.doing
import io.github.nosferatuzodd7.orbislinktv.store.how
import io.github.nosferatuzodd7.orbislinktv.store.whoOf
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ErrorText
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetAction
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SideSheet
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.bleed
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisRow
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.TransferLook
import io.github.nosferatuzodd7.orbislinktv.ui.theme.TransferMeter
import io.github.nosferatuzodd7.orbislinktv.ui.theme.copied
import io.github.nosferatuzodd7.orbislinktv.ui.theme.counting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** [jobs] null: not read yet. */
data class OthersUiState(
    val jobs: List<OtherJob>? = null,
    /** The console did not answer the last time: [jobs] are of before. */
    val silent: Boolean = false,
    /** Someone may be doing what is not here; [newer]: with a newer app. */
    val unknown: Boolean = false,
    val newer: Boolean = false,
    /** Another console has its address now. */
    val elsewhere: Boolean = false,
)

private val OtherJob.key get() = device + job.id

/**
 * After one more reading, null when the console did not answer. At first what is under way, then the newest that ended; from then on each job keeps
 * its place, and a new one goes after those under way, never over the [focused] one, which would move; known only as ended, it goes last.
 */
internal fun OthersUiState.read(now: OtherDevices?, focused: String? = null): OthersUiState {
    if (now == null) return copy(silent = true)
    val under = now.devices.flatMap { other -> other.says.jobs.map { OtherJob(other.id, it, other.noNews && it.running) } }
    // They say no date: each device's newest first, in turn.
    val ended = now.devices.flatMap { other -> other.says.history.mapIndexed { at, job -> at to OtherJob(other.id, job, noNews = false) } }.sortedBy { it.first }.map { it.second }
        .filterIndexed { at, job -> at < ENDED_SHOWN || job.key == focused }
    val all = (under + ended).associateBy { it.key }
    val before = jobs.orEmpty().mapNotNull { all[it.key] }
    val kept = before.mapTo(HashSet()) { it.key }
    val goOn = under.mapTo(HashSet()) { it.key }
    val at = maxOf(before.indexOfLast { it.key in goOn }, before.indexOfFirst { it.key == focused }) + 1
    return OthersUiState(before.take(at) + under.filter { it.key !in kept } + before.drop(at) + ended.filter { it.key !in kept }, unknown = now.unknown, newer = now.newer, elsewhere = now.elsewhere)
}

private const val ENDED_SHOWN = 10

/** [onRead] gets what the other devices do on [store]'s console, every 5 s while the page is in front of the person and no other page reads that console. */
@Composable
internal fun ReadOthers(store: ConsoleStore, onRead: (OtherDevices?) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current.applicationContext
    val read by rememberUpdatedState(onRead)
    LaunchedEffect(store, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                if (!store.isRead && RemotePlaySession.coordinator(context).state.value.isOver) read(withContext(Dispatchers.IO) { store.others() })
                delay(READ_EVERY_MS)
            }
        }
    }
}

private const val READ_EVERY_MS = 5_000L

@Composable
fun OthersRoute(store: ConsoleStore, consoleName: String, onDone: () -> Unit) {
    var state by remember { mutableStateOf(OthersUiState()) }
    val focused = remember { arrayOfNulls<String>(1) }
    ReadOthers(store) { state = state.read(it, focused[0]) }
    OthersScreen(consoleName, state, onDone, onFocused = { focused[0] = it })
}

/** What other devices do on a console, and what ended there: only to be seen, as it is theirs to stop. Laid out as Storage's page. */
@Composable
fun OthersScreen(consoleName: String, state: OthersUiState, onDone: () -> Unit, onFocused: (String) -> Unit = {}) {
    val context = LocalContext.current
    val jobs = state.jobs.orEmpty()
    val back = remember { FocusRequester() }
    val rows = remember { HashMap<String, FocusRequester>() }
    val listState = rememberLazyListState()
    var open by remember { mutableStateOf<OtherJob?>(null) }
    var focused by remember { mutableStateOf<String?>(null) } // the row with the focus, or the one whose sheet is open
    val at = remember { intArrayOf(0) } // where it was
    val gone = focused != null && jobs.none { it.key == focused }
    if (!gone) at[0] = jobs.indexOfFirst { it.key == focused }.coerceAtLeast(0)
    // Always on something: the page's button, the first row once there is one, and the one in a row's place when it goes.
    LaunchedEffect(jobs.isEmpty(), gone, open == null) {
        if (open != null) return@LaunchedEffect
        val key = focused.takeIf { !gone } ?: jobs.getOrNull(at[0].coerceAtMost(jobs.lastIndex))?.key
        if (key == null) { back.requestFocus(); return@LaunchedEffect }
        if (key !in rows) withFrameNanos {} // the list is placed
        rows[key]?.requestFocus()
    }
    // What is said under the list takes its room: the focused row stays whole.
    LaunchedEffect(state.silent, state.newer, state.unknown, state.elsewhere) {
        withFrameNanos {}
        val list = listState.layoutInfo
        val row = list.visibleItemsInfo.firstOrNull { it.key == focused } ?: return@LaunchedEffect
        listState.scrollBy((row.offset + row.size + list.afterContentPadding - list.viewportEndOffset).coerceAtLeast(0).toFloat())
    }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().focusProperties { onEnter = { if (open != null) cancelFocusChange() } }.focusGroup(),
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            PageTitle(stringResource(R.string.others_title, consoleName), Sign.Consoles, Modifier.semantics { heading() }, name = consoleName)
            // Said under the rows when there are any: what comes and goes over them would move them.
            val notices = @Composable {
                if (state.elsewhere) ErrorText(stringResource(R.string.activity_another_console))
                else {
                    if (state.silent) ErrorText(stringResource(R.string.console_ftp_silent))
                    if (state.newer) Text(stringResource(R.string.activity_newer), Modifier.widthIn(max = TextWidth))
                    else if (state.unknown) Text(stringResource(R.string.activity_cannot_know_others), Modifier.widthIn(max = TextWidth))
                }
            }
            if (jobs.isEmpty()) {
                when {
                    state.silent || state.unknown || state.newer -> notices()
                    else -> Text(stringResource(if (state.jobs == null) R.string.others_reading else R.string.others_none))
                }
                OrbisButton(onDone, Modifier.focusRequester(back)) { Text(stringResource(R.string.payloads_back)) }
            } else LazyColumn(
                Modifier.weight(1f, fill = false).bleed(RowGrows, 0.dp, top = Spacing.Small), // the rows line up with the page, and grow past it
                listState,
                contentPadding = PaddingValues(vertical = Spacing.Small),
                verticalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                items(jobs, key = { it.key }) { one ->
                    val focus = remember(one.key) { rows.getOrPut(one.key) { FocusRequester() } }
                    OrbisRow(
                        onClick = { open = one },
                        modifier = Modifier.widthIn(max = 720.dp + RowGrows * 2).fillMaxWidth().padding(horizontal = RowGrows)
                            .focusRequester(focus).onFocusChanged { if (it.isFocused) { focused = one.key; onFocused(one.key) } },
                    ) {
                        // Every line is one line, or a reading would move the rows under it.
                        Column(Modifier.padding(horizontal = Spacing.Large, vertical = Spacing.Medium)) {
                            Text(one.job.name, style = MaterialTheme.typography.titleSmall.let { if (FileName.containsMatchIn(one.job.name)) it.copied() else it }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(one.what(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(MaterialTheme.typography.bodyMedium.counting(one.how(context)), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (jobs.isNotEmpty()) notices() // in sight wherever the list is
        }
        open?.let { opened ->
            // As it is now; one that is gone from the console's files stays as it was.
            val one = jobs.firstOrNull { it.key == opened.key } ?: opened
            val close = remember { FocusRequester() }
            LaunchedEffect(Unit) { close.requestFocus() }
            BackHandler { open = null }
            SideSheet {
                Text(one.job.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(one.what(), style = MaterialTheme.typography.bodyLarge)
                Text(MaterialTheme.typography.bodyLarge.counting(one.how(context)), style = MaterialTheme.typography.bodyLarge)
                if (one.moves) TransferMeter(TransferLook.Original, one.job.percent / 100f, stopping = false, one.job.name)
                Text(stringResource(R.string.activity_where_it_was_started, whoOf(context, one.job.from)), style = MaterialTheme.typography.bodyMedium, color = OrbisTheme.colors.textMuted)
                listOf(SheetAction(stringResource(R.string.sheet_close), close) { open = null })
            }
        }
    }
}

private val OtherJob.moves get() = job.running && !noNews && job.percent >= 0

/** "Installing from the Store · from the PC" */
@Composable
private fun OtherJob.what(): String {
    val context = LocalContext.current
    return doing(context, job.op).capitalized(context) + " · " + whoOf(context, job.from)
}

/** A job on a file is called by its name, not by a game's. */
private val FileName = Regex("""\.[A-Za-z][A-Za-z0-9]{1,3}$""")

private val TextWidth = 640.dp
private val RowGrows = 18.dp // a focused row grows 5%
