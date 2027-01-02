// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.settings

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.ui.theme.ChipGap
import io.github.nosferatuzodd7.orbislinktv.ui.theme.own
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleStore
import io.github.nosferatuzodd7.orbislinktv.store.Leftover
import io.github.nosferatuzodd7.orbislinktv.store.Leftovers
import io.github.nosferatuzodd7.orbislinktv.store.StoreException
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreJobs
import io.github.nosferatuzodd7.orbislinktv.store.StoreOutcome
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.DetailLine
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ErrorText
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.MarginBringIntoView
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetAction
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SideSheet
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.bleed
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import io.github.nosferatuzodd7.orbislinktv.ui.store.confirmOther
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisChip
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisRow
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.copied
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [left] null: not read yet. [note]: how the last job on [chosen] ended. */
data class StorageUiState(
    val consoles: List<Console>,
    val chosen: Console? = consoles.firstOrNull(),
    val busy: Boolean = false,
    /** A Store job runs: the list is read after it. */
    val waits: Boolean = false,
    val left: Leftovers? = null,
    val asked: Leftover? = null,
    /** Another device is on the same as the last job asked for: the list waits for the answer. */
    val other: StoreJob.Asks? = null,
    val note: StoreJob? = null,
    val error: StoreException? = null,
)

/**
 * What OrbisLink left on the unlocked consoles: read when the page opens, deleted one at a time and only when asked. [now]:
 * the consoles unlocked by then, the one given asked again first.
 */
class StorageViewModel(
    private var stores: Map<Console, ConsoleStore>,
    private val jobs: StoreJobs,
    private val now: suspend (Console) -> Map<Console, ConsoleStore>,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _state = MutableStateFlow(StorageUiState(stores.keys.toList()))
    val state: StateFlow<StorageUiState> = _state.asStateFlow()
    private var reading: Job? = null

    init { look() }

    fun choose(console: Console) {
        if (console == _state.value.chosen) return
        _state.update { it.copy(chosen = console, left = null, note = null) }
        look()
    }

    fun lookAgain() {
        _state.update { it.copy(note = null) }
        look(again = true)
    }

    /** After the job under way and the reading before it: a console's FTP server does not take kindly to two at once. */
    private fun look(again: Boolean = false) {
        val chosen = _state.value.chosen ?: return
        val before = reading
        before?.cancel()
        _state.update { it.copy(busy = true, error = null) }
        reading = viewModelScope.launch {
            before?.join()
            if (jobs.state.value is StoreJob.Running) _state.update { it.copy(waits = true) }
            jobs.state.first { it !is StoreJob.Running }
            // How a job of the Store's ended may say where files of the user's are. Another console's is left to be said there.
            val end = jobs.taken(chosen)
            if (end is StoreJob.Asks) return@launch _state.update { it.copy(waits = false, other = end) }
            _state.update { it.copy(waits = false, note = end ?: it.note) }
            if (again) {
                // One no longer unlocked stays: its reading says what is wrong. Each keeps its place, the new ones after them.
                val order = stores.keys.map { it.id }
                stores = now(chosen).let { found -> if (found.keys.any { it.id == chosen.id }) found else found + (chosen to stores.getValue(chosen)) }
                    .toList().sortedBy { (one) -> order.indexOf(one.id).let { if (it < 0) order.size else it } }.toMap()
                _state.update { it.copy(consoles = stores.keys.toList(), chosen = stores.keys.first { one -> one.id == chosen.id }) }
            }
            val store = stores.entries.first { it.key.id == chosen.id }.value
            val found = withContext(io) { runCatching { store.leftovers { isActive } } }
            val error = found.exceptionOrNull()
            if (error != null && error !is StoreException) throw error
            _state.update { it.copy(busy = false, left = found.getOrNull(), error = error as StoreException?) }
        }.also { jobs.reads(chosen, it) }
    }

    fun ask(one: Leftover) = _state.update { if (it.busy) it else it.copy(asked = one) }

    fun decline() {
        val waited = _state.value.other != null
        _state.update { it.copy(asked = null, other = null) }
        if (waited) look()
    }

    fun agree() {
        val s = _state.value
        val name = s.other?.name ?: s.asked?.name ?: return
        _state.update { it.copy(asked = null, other = null, note = null) }
        // A question of the Store's has its yes as there: it begins after another console's job, which may have begun meanwhile.
        val queued = s.other?.takeIf { it.stage != Stage.Deleting }?.let { StoreJob.Running(it.console, name, it.stage, titleId = it.titleId, several = it.several) }
        if (queued != null) {
            jobs.queue(queued, s.other.goOn)
        } else if (!(s.other?.goOn?.invoke() ?: stores.getValue(s.chosen!!).removeLeftover(s.asked!!))) {
            // A job began meanwhile: the list says so, and comes after it.
            _state.update { it.copy(note = StoreJob.Done(s.chosen!!, name, StoreOutcome(R.string.hbstore_nothing_deleted))) }
            return look()
        }
        _state.update { it.copy(busy = true, waits = queued != null) }
        reading = viewModelScope.launch { // given up for a look that is asked for meanwhile, which waits for it too
            jobs.waiting.first { all -> all.none { it === queued } }
            jobs.state.first { it !is StoreJob.Running }
            look()
        }
    }
}

@Composable
fun StorageRoute(viewModel: StorageViewModel) {
    val state by viewModel.state.collectAsState()
    StorageScreen(state, viewModel::choose, viewModel::lookAgain, viewModel::ask, viewModel::decline, viewModel::agree)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StorageScreen(
    state: StorageUiState,
    onChoose: (Console) -> Unit = {},
    onLookAgain: () -> Unit = {},
    onAsk: (Leftover) -> Unit = {},
    onDecline: () -> Unit = {},
    onAgree: () -> Unit = {},
) {
    val context = LocalContext.current
    val muted = OrbisTheme.colors.textMuted
    val again = remember { FocusRequester() }
    val rows = remember { HashMap<String, FocusRequester>() }
    val from = remember { arrayOf<String?>(null) } // the row whose question is or was open
    val asked = state.asked
    val asks = asked != null || state.other != null
    LaunchedEffect(asks) {
        if (asks) return@LaunchedEffect
        val row = from[0]?.takeIf { path -> state.left?.items.orEmpty().any { it.path == path } }
        // The one deleted is gone from the list, or is about to be: its place is the button over it.
        if (row == null || state.busy || !rows.getValue(row).requestFocus()) again.requestFocus()
    }
    // The console whose chip has the focus: a new look can take the chip away, and the focus then goes to the button under it.
    val chips = state.consoles.takeIf { it.size > 1 }.orEmpty()
    var focusedChip by remember { mutableStateOf<String?>(null) }
    val hadFocus = focusedChip // read while composing the change, before it removes anything
    LaunchedEffect(chips) { if (hadFocus != null && chips.none { it.id == hadFocus }) again.requestFocus() }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().focusProperties { onEnter = { if (asks) cancelFocusChange() } }.focusGroup(),
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            PageTitle(stringResource(R.string.settings_storage), Sign.Settings, Modifier.semantics { heading() })
            Text(stringResource(R.string.storage_explain), Modifier.widthIn(max = TextWidth), style = MaterialTheme.typography.bodyMedium, color = muted)
            if (state.consoles.isEmpty()) {
                Text(stringResource(R.string.storage_none_unlocked), Modifier.widthIn(max = TextWidth).focusRequester(again), style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            // One line, which scrolls: a second one would take the list's room. A focused chip grows past the page.
            // Scrolled to with room for that: twice at the right, as Compose takes its size at rest from its grown left edge.
            val grows = with(LocalDensity.current) { RowGrows.toPx() }
            if (chips.isNotEmpty()) CompositionLocalProvider(LocalBringIntoViewSpec provides remember(grows) { MarginBringIntoView(grows, grows * 2) }) {
                Row(Modifier.offset(x = -RowGrows).horizontalScroll(rememberScrollState()).padding(horizontal = RowGrows), horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
                    chips.forEach { console ->
                        key(console.id) {
                            OrbisChip(
                                console.name, console == state.chosen, { onChoose(console) },
                                Modifier.onFocusChanged { if (it.isFocused) focusedChip = console.id else if (focusedChip == console.id) focusedChip = null },
                                name = console.name,
                            )
                        }
                    }
                }
            }
            OrbisButton(onClick = onLookAgain, modifier = Modifier.focusRequester(again), main = true) { Text(stringResource(R.string.storage_look_again)) }
            Column(Modifier.widthIn(max = TextWidth).semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                when (val end = state.note) {
                    is StoreJob.Done -> Text(end.outcome.text(context, end.name), style = MaterialTheme.typography.bodyMedium)
                    is StoreJob.Failed -> ErrorText(end.error.text(context, end.name))
                    else -> Unit
                }
                val left = state.left
                if (state.error != null) ErrorText(state.error.text(context, ""))
                else Text(
                    when {
                        state.waits -> stringResource(R.string.storage_waits)
                        state.busy -> stringResource(R.string.storage_looking)
                        left == null || left.items.isEmpty() -> stringResource(R.string.storage_nothing)
                        else -> pluralStringResource(R.plurals.storage_total, left.items.size, left.items.size, size(context, left.items.sumOf { it.size }))
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                if (!state.busy && left?.whole == false) ErrorText(stringResource(R.string.storage_not_whole))
            }
            if (!state.busy && state.left != null) LazyColumn(
                Modifier.bleed(RowGrows, 0.dp, top = Spacing.Small), // the rows line up with the page, and grow past it
                contentPadding = PaddingValues(vertical = Spacing.Small),
                verticalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                items(state.left.items, key = { it.path }) { one ->
                    val focus = remember(one.path) { rows.getOrPut(one.path) { FocusRequester() } }
                    OrbisRow(
                        onClick = { from[0] = one.path; onAsk(one) },
                        modifier = Modifier.widthIn(max = 720.dp + RowGrows * 2).fillMaxWidth().padding(horizontal = RowGrows).focusRequester(focus),
                    ) {
                        Column(Modifier.padding(horizontal = Spacing.Large, vertical = Spacing.Medium)) {
                            Text(one.name, style = MaterialTheme.typography.titleSmall.copied(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(one.kind.row, size(context, one.size), date(context, one.modified)).removeSuffix(" · "), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        if (asks) {
            BackHandler(onBack = onDecline)
            val cancel = remember { FocusRequester() }
            LaunchedEffect(state.other) { cancel.requestFocus() } // one question may take another's place at once
            SideSheet {
                if (asked == null) return@SideSheet confirmOther(state.other!!, cancel, onDecline, onAgree)
                Text(stringResource(R.string.storage_question), Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
                Column {
                    DetailLine(R.string.storage_name, asked.name, mono = !OrbisTheme.colors.own)
                    state.chosen?.let { DetailLine(R.string.storage_console, it.name) }
                    DetailLine(R.string.storage_size, size(context, asked.size), mono = !OrbisTheme.colors.own)
                    date(context, asked.modified).takeIf(String::isNotEmpty)?.let { DetailLine(R.string.storage_date, it) }
                }
                Text(stringResource(asked.kind.question), style = MaterialTheme.typography.bodyMedium, color = muted)
                listOf(
                    SheetAction(stringResource(R.string.consoles_add_cancel), cancel, onClick = onDecline),
                    SheetAction(stringResource(R.string.accounts_delete), danger = true, onClick = onAgree),
                )
            }
        }
    }
}

private fun size(context: Context, bytes: Long) = Formatter.formatShortFileSize(context, bytes)

/** MLSD's time (UTC) in the TV's own way; what a LIST says ("Dec 24 18:30") as it comes. */
internal fun date(context: Context, modified: String): String {
    val at = SimpleDateFormat("yyyyMMddHHmmss", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC"); isLenient = false }
        .takeIf { modified.length >= 14 }?.parse(modified, ParsePosition(0)) ?: return modified
    return DateUtils.formatDateTime(context, at.time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH)
}

private val TextWidth = 640.dp
private val RowGrows = 18.dp // a focused row grows 5%
