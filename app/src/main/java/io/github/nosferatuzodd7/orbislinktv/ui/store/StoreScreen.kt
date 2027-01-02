// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.store

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.ui.theme.ChipGap
import io.github.nosferatuzodd7.orbislinktv.ui.theme.addressed
import io.github.nosferatuzodd7.orbislinktv.ui.theme.copied
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asWritten
import io.github.nosferatuzodd7.orbislinktv.ui.theme.counting
import androidx.compose.ui.graphics.takeOrElse
import io.github.nosferatuzodd7.orbislinktv.ui.theme.own
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.store.Doubt
import io.github.nosferatuzodd7.orbislinktv.store.InstalledAs
import io.github.nosferatuzodd7.orbislinktv.store.OfficialTool
import io.github.nosferatuzodd7.orbislinktv.store.Origin
import io.github.nosferatuzodd7.orbislinktv.store.OtherDevices
import io.github.nosferatuzodd7.orbislinktv.store.StoreContents
import io.github.nosferatuzodd7.orbislinktv.store.StoreException
import io.github.nosferatuzodd7.orbislinktv.store.StoreFailure
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreList
import io.github.nosferatuzodd7.orbislinktv.store.StoreOutcome
import io.github.nosferatuzodd7.orbislinktv.store.StoreRow
import io.github.nosferatuzodd7.orbislinktv.store.StoreSource
import io.github.nosferatuzodd7.orbislinktv.store.StoreWork
import io.github.nosferatuzodd7.orbislinktv.store.ToolOffer
import io.github.nosferatuzodd7.orbislinktv.store.atWork
import io.github.nosferatuzodd7.orbislinktv.store.text
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.DetailLine
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ErrorText
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetAction
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetButton
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetLook
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SideSheet
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.sheetConfirm
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.FocusedButton
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.InfoCard
import io.github.nosferatuzodd7.orbislinktv.ui.showsPageTop
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisChip
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.TransferLook
import io.github.nosferatuzodd7.orbislinktv.ui.theme.TransferMeter
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asGroup
import io.github.nosferatuzodd7.orbislinktv.ui.theme.figures
import io.github.nosferatuzodd7.orbislinktv.ui.theme.largest
import io.github.nosferatuzodd7.orbislinktv.ui.theme.percent
import java.text.DecimalFormatSymbols
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class StoreUiState(
    /** Null until the lists and what is on the console were read. */
    val contents: StoreContents? = null,
    /** Why the console could not be read; without [contents] it is all there is to show, with them they may be out of date. */
    val error: StoreException? = null,
    val sheet: StoreSheet? = null,
    /** The lists and the console are being read; with [contents], again. */
    val reading: Boolean = false,
    val isPs5: Boolean = false,
    /** The console's installer removes an installed package itself, so one can be updated from here. */
    val replacesPackages: Boolean = false,
    /** The console's package installer does not answer: which, and how to turn it on. */
    val silent: StoreFailure? = null,
    val tools: List<OfficialTool> = emptyList(),
    /** Those of the tools that have one and that came; the others have a sign. */
    val toolPictures: Map<OfficialTool, ImageBitmap> = emptyMap(),
    /** Where a tool goes on this console. */
    val toolFolder: String = "",
    /** The job under way on another console: what is asked for here begins after it. */
    val elsewhere: StoreJob.Running? = null,
    /** The job on this console, with its sheet open or closed; [waits]: it has not begun. */
    val here: StoreJob.Running? = null,
    val waits: Boolean = false,
    /** An app asked for on several consoles, not only this one: how it goes on each, until the person was told. */
    val several: List<SeveralRow> = emptyList(),
    /** There are consoles to choose from. */
    val severalOffered: Boolean = false,
    /** What the other devices do on this console; null: it does not say. */
    val others: OtherDevices? = null,
    /** The console is no longer unlocked: the page closes, once a [sheet] that is still open was closed. */
    val lost: Boolean = false,
) {
    /** A job's line stands under the title. */
    val hasLine get() = here != null || several.isNotEmpty()
}

/** The side sheet open over the list. [row]: its app; null for a tool, or a job begun before the page opened. */
data class StoreSheet(
    val row: StoreRow? = null,
    val step: StoreStep = StoreStep.Details,
    /** Null while it is being read. */
    val description: String? = null,
)

sealed interface StoreStep {
    data object Details : StoreStep
    data class ConfirmInstall(val source: StoreSource) : StoreStep
    data object ConfirmRemove : StoreStep
    data class FindingTool(val tool: OfficialTool) : StoreStep
    data class ConfirmTool(val offer: ToolOffer) : StoreStep
    data class Working(val job: StoreJob.Running) : StoreStep
    /** The job goes on while this asks. [elsewhere]: the same app is on its way to other consoles. */
    data class ConfirmStop(val job: StoreJob.Running, val elsewhere: Boolean = false) : StoreStep
    /** Another device is on the same thing: nothing has begun. */
    data class ConfirmOther(val job: StoreJob.Asks) : StoreStep
    data class Done(val name: String, val outcome: StoreOutcome) : StoreStep
    data class Failed(val name: String, val error: StoreException, val canRetry: Boolean) : StoreStep

    /** One app, on those of the app's consoles that are [chosen], and how it goes on each. [over]: what is asked or told in the list's place. */
    data class Several(val name: String, val titleId: String, val rows: List<SeveralRow>, val chosen: Set<String> = emptySet(), val over: Over? = null) : StoreStep {
        sealed interface Over
        data object Install : Over
        data class Stop(val console: Console) : Over
        data class End(val job: StoreJob) : Over

        val picked get() = rows.filter { it.console.id in chosen && it.source != null }
    }

    enum class Stage(@param:StringRes val label: Int) {
        Checking(R.string.hbstore_stage_checking),
        Sending(R.string.hbstore_stage_sending),
        Replacing(R.string.hbstore_stage_replacing),
        Installing(R.string.hbstore_stage_installing),
        HomeScreen(R.string.hbstore_stage_home),
        Removing(R.string.hbstore_stage_removing),
        /** What OrbisLink left there, from Settings › Storage. */
        Deleting(R.string.hbstore_stage_deleting),
        Looking(R.string.hbstore_stage_looking),
        Repairing(R.string.hbstore_stage_repairing),
    }
}

interface StoreEvents {
    fun readAgain() {}
    fun open(row: StoreRow) {}
    fun openTool(tool: OfficialTool) {}
    fun askInstall(source: StoreSource) {}
    fun repair() {}
    fun askRemove() {}
    fun confirm() {}
    fun retry() {}
    /** The sheet of the job on this console, again, or the page of several consoles. */
    fun openJob() {}
    /** The app of the sheet, on several consoles. */
    fun openSeveral() {}
    /** OK on one of them: it is ticked or not, its job stopped, or how that ended told. */
    fun choose(console: Console) {}
    fun askSeveral() {}
    /** Of the job the sheet shows: one that has not begun is given up at once, else it is asked first. */
    fun stop() {}
    /** Of an app on its way to several consoles: on this one alone. [confirm] is on all. */
    fun stopHere() {}
    /** The safe way out of the sheet's step: Close, which leaves the job going on, Cancel, Keep installing and the remote's Back. */
    fun back() {}
}

@Composable
fun StoreRoute(viewModel: StoreViewModel, consoleName: String, onDone: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val closes = state.lost && state.sheet == null
    LaunchedEffect(closes) { if (closes) onDone() }
    ReadOthers(viewModel.store, viewModel::othersRead)
    StoreScreen(consoleName, state, viewModel, onDone)
}

/**
 * A console's Store, laid out as its Payloads page: the title with the console's name, one quiet line, the filters, then
 * both stores' apps together as Payloads' cards, three a row, in the PC's order. OK on a card opens its side
 * sheet, the console's sheet with the app's details, the confirmations, the progress, the errors and how it ended;
 * closed, the focus goes back to the card.
 */
@Composable
fun StoreScreen(consoleName: String, state: StoreUiState, events: StoreEvents, onDone: () -> Unit) {
    val sheet = state.sheet
    val contents = state.contents
    // The card or filter last focused ("": none yet), the one that was when the open sheet came, and once it closes the one to go back to.
    val lastCard = remember { arrayOf("") }
    val under = remember { arrayOfNulls<String>(1) }
    var returnTo by remember { mutableStateOf<String?>(null) }
    val line = remember { FocusRequester() }
    val fromLine = remember { booleanArrayOf(false) } // the open sheet is the job's, from its line
    LaunchedEffect(sheet == null) {
        val from = under[0]
        under[0] = if (sheet == null) null else lastCard[0]
        if (sheet != null) return@LaunchedEffect
        if (fromLine[0] && state.hasLine) {
            withFrameNanos {} // after the page's button, where there is no list
            line.requestFocus()
        } else if (from != null) returnTo = from
        fromLine[0] = false
    }
    BackHandler(enabled = sheet != null, onBack = events::back)
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                // A step of the sheet that goes takes its focused button with it: the focus does not fall on the page
                // under it, whose list would scroll to whatever got it.
                .focusProperties { onEnter = { if (under[0] != null) cancelFocusChange() } }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            // A device at work here is said beside the title: it comes and goes, and moves nothing under the focus.
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
                val atWork = state.others?.atWork(LocalContext.current)
                // One line, always: cut for the other's, it would move the page as that comes and goes. A name's end may be all that tells two consoles apart.
                Box(Modifier.atMost(if (atWork == null) 1f else 0.62f).alignByBaseline()) { PageTitle(stringResource(R.string.hbstore_title, consoleName), Sign.Store, name = consoleName, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) }
                atWork?.let {
                    val style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
                    Text(style.counting(it), Modifier.weight(1f).alignByBaseline(), style = style, color = OrbisTheme.colors.textMuted, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // An installer that does not answer matters again once something can be installed here.
            val silent = state.silent?.takeIf { !state.reading && state.elsewhere == null && !state.hasLine }
            val unread = contents?.unread == true && !state.reading
            // Where room is short the list says it, if there is any left.
            val onJob = remember { booleanArrayOf(false) }
            val hadJob = onJob[0] // read while composing the change, before it removes it
            LaunchedEffect(state.hasLine) { if (!state.hasLine && hadJob) returnTo = lastCard[0] }
            if (state.hasLine) OrbisButton({ fromLine[0] = true; events.openJob() }, Modifier.focusRequester(line).onFocusChanged { onJob[0] = it.hasFocus }) {
                if (state.several.isNotEmpty()) SeveralLine(state.several) else JobLine(state.here!!, state.waits)
            }
            else state.elsewhere?.takeUnless { tight() && contents?.rows?.isNotEmpty() == true }?.let { Text(MaterialTheme.typography.bodySmall.addressed(it.elsewhere()), style = MaterialTheme.typography.bodySmall, color = OrbisTheme.colors.textMuted) }
            // Every state keeps a focused control, also when the job's line goes with it: with none, focus falls to the tab row.
            val idle = !state.hasLine
            when {
                contents != null && contents.rows.isNotEmpty() -> {
                    // Its Try again asks the installer too: one line at a time.
                    if (state.error != null || unread || silent != null) {
                        // One line for all that was not read: with two of them the first card has no room at Large.
                        val stores = listOf(Origin.Catalogue to contents.catalogue, Origin.Packages to contents.packages)
                            .filter { (_, list) -> list.error != null && list.apps.isEmpty() || list.kept }.joinToString { it.first.label }
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Large), verticalAlignment = Alignment.CenterVertically) {
                            val line = when {
                                unread -> stringResource(R.string.hbstore_console_unread)
                                state.error == null -> stringResource(if (tight()) R.string.hbstore_silent_brief else silent!!.message)
                                stores.isEmpty() -> stringResource(R.string.hbstore_not_read_again)
                                else -> stringResource(R.string.hbstore_neither_read_again, stores)
                            }
                            ErrorText(line, Modifier.weight(1f, fill = false))
                            // Pressed, it goes: the focus goes back to the card or filter it came from.
                            OrbisButton({ returnTo = lastCard[0]; events.readAgain() }) { Text(stringResource(R.string.payloads_retry)) }
                        }
                    }
                    StoreList(
                        state,
                        contents,
                        consoleName,
                        returnTo,
                        lastCard,
                        takesFocus = sheet == null,
                        onReturned = { returnTo = null },
                        onOpen = { lastCard[0] = it.titleId; events.open(it) },
                        onOpenTool = { lastCard[0] = it.label; events.openTool(it) },
                    )
                }
                contents != null -> {
                    val errors = listOfNotNull(contents.packages.error?.let { Origin.Packages to it }, contents.catalogue.error?.let { Origin.Catalogue to it })
                    when {
                        errors.isEmpty() -> {
                            Text(stringResource(R.string.hbstore_empty))
                            FocusedButton(onDone, stringResource(R.string.payloads_back), contents to idle, takesFocus = sheet == null)
                        }
                        else -> {
                            if (errors.size == 2 && errors.all { it.second.silent }) ErrorText(stringResource(R.string.hbstore_unreachable))
                            else errors.forEach { (origin, error) -> ErrorText(error.ofSource(origin)) }
                            FocusedButton(events::readAgain, stringResource(R.string.payloads_retry), contents to idle, main = true, takesFocus = sheet == null)
                        }
                    }
                }
                state.error != null -> {
                    ErrorText(state.error.text(LocalContext.current, consoleName))
                    FocusedButton(events::readAgain, stringResource(R.string.payloads_retry), state.error to idle, main = true, takesFocus = sheet == null)
                }
                else -> {
                    if (state.here == null || state.reading) Text(stringResource(R.string.hbstore_reading)) // else it is read once the job here ends
                    FocusedButton(onDone, stringResource(R.string.payloads_back), idle, takesFocus = sheet == null)
                }
            }
        }
        if (sheet?.step is StoreStep.Several) SeveralSheet(sheet.step, events) else sheet?.let { StoreSheetPanel(it, consoleName, state, events) }
    }
}

/** As wide as it is, up to [part] of the room. */
private fun Modifier.atMost(part: Float) = layout { one, room ->
    val placed = one.measure(room.copy(maxWidth = (room.maxWidth * part).toInt()))
    layout(placed.width, placed.height) { placed.place(0, 0) }
}

/** The job on this console while its sheet is closed: how far it is, and OK opens the sheet again. */
@Composable
private fun RowScope.JobLine(job: StoreJob.Running, waits: Boolean) {
    val style = LocalTextStyle.current.asWritten()
    Text(job.name, Modifier.weight(1f, fill = false), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(style.counting(" · ${job.how(waits)}"), style = style.copy(fontFeatureSettings = "tnum"), maxLines = 1)
}

/** What the job is doing, and how far it is when that is known. */
@Composable
internal fun StoreJob.Running.how(waits: Boolean): String = stringResource(if (waits) R.string.hbstore_job_waits else if (cancelling) R.string.hbstore_stopping else stage.label) +
    if (waits || totalBytes <= 0) "" else " · ${percent(doneBytes.toFloat() / totalBytes)}%"

/** What another console's job is, for this one's page: its name comes told apart from another of the same name. */
@Composable
private fun StoreJob.Running.elsewhere(): String = stringResource(
    when {
        stage == StoreStep.Stage.Removing -> R.string.hbstore_elsewhere_removing
        stage == StoreStep.Stage.Deleting -> R.string.hbstore_elsewhere_deleting
        repairs -> R.string.hbstore_elsewhere_repairing
        else -> R.string.hbstore_elsewhere
    },
    name, console.name,
)

/** The same where something of this console comes after it. */
@Composable
private fun StoreJob.Running.waits() = elsewhere() + " " + stringResource(R.string.hbstore_elsewhere_waits)

/** At Large, or with the largest text, one card has room under one notice of two lines and one line of filters, not under more of either. */
@Composable
private fun tight() = OrbisTheme.uiSize == UiSize.Large || largest()

private val StoreException.silent get() = failure == StoreFailure.CatalogueSilent || failure == StoreFailure.PackagesSilent

/** Why nothing of a store is shown. */
@Composable
private fun StoreException.ofSource(origin: Origin): String = when (failure) {
    StoreFailure.CatalogueSilent, StoreFailure.PackagesSilent -> stringResource(R.string.hbstore_source_silent, origin.label)
    StoreFailure.CatalogueUnreadable, StoreFailure.PackagesUnreadable -> text(LocalContext.current, "")
    else -> stringResource(R.string.hbstore_source_refused, origin.label)
}

private const val ALL = "all"
private const val INSTALLED = "installed"
private const val UPDATES = "updates"
private const val PS4 = "PS4"
private const val PS5 = "PS5"
private const val KIND = "kind:"

private fun StoreRow.passes(filter: String) = when (filter) {
    ALL -> true
    INSTALLED -> installedAs != null
    UPDATES -> update
    PS4 -> sources.any { it.onPs4 }
    PS5 -> sources.any { it.onPs5 }
    else -> KIND + kind == filter
}

@Composable
private fun filterLabel(filter: String): String = when (filter) {
    ALL -> stringResource(R.string.hbstore_filter_all)
    INSTALLED -> stringResource(R.string.hbstore_filter_installed)
    UPDATES -> stringResource(R.string.hbstore_filter_updates)
    PS4, PS5 -> filter
    else -> kindLabel(filter.removePrefix(KIND))
}

/** The PC's names; a kind it has no name for is shown as the store writes it. */
@Composable
private fun kindLabel(kind: String): String = when (kind) {
    "app" -> R.string.hbstore_kind_app
    "game" -> R.string.hbstore_kind_game
    "tool" -> R.string.hbstore_kind_tool
    "emulator" -> R.string.hbstore_kind_emulator
    "media" -> R.string.hbstore_kind_media
    "theme" -> R.string.hbstore_kind_theme
    "mod" -> R.string.hbstore_kind_mod
    else -> null
}?.let { stringResource(it) } ?: kind.replaceFirstChar { it.titlecase() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoreList(
    state: StoreUiState,
    contents: StoreContents,
    consoleName: String,
    returnTo: String?,
    lastCard: Array<String>,
    takesFocus: Boolean,
    onReturned: () -> Unit,
    onOpen: (StoreRow) -> Unit,
    onOpenTool: (OfficialTool) -> Unit,
) {
    val muted = OrbisTheme.colors.textMuted
    val small = MaterialTheme.typography.bodySmall
    // The PC's filters, in its order, with this console's own of its two; the chosen one stays while an update or a removal leaves it empty.
    var filter by rememberSaveable { mutableStateOf(ALL) }
    // A store that could not be read says why above the other's apps, not among them, where a list already open would scroll it away.
    val refused = if (filter != ALL || state.error != null) emptyList() else listOf(Origin.Packages to contents.packages, Origin.Catalogue to contents.catalogue)
        .mapNotNull { (origin, list) -> list.error?.takeIf { list.apps.isEmpty() }?.ofSource(origin) }
    val kept = listOfNotNull(contents.packages.keptLine(Origin.Packages), contents.catalogue.keptLine(Origin.Catalogue))
    val tight = tight()
    val both = tight && state.error == null && kept.size + refused.size > 1
    val unread = when {
        tight && (state.hasLine || state.reading || state.silent != null || contents.unread) -> emptyList()
        both -> listOf(stringResource(R.string.hbstore_no_new_lists, Origin.Packages.label, Origin.Catalogue.label))
        else -> refused
    }
    when {
        state.hasLine && tight -> null // its line has the room
        // A notice, of the console or of a store, goes first.
        state.elsewhere != null && tight -> state.elsewhere.elsewhere().takeIf { unread.isEmpty() && state.error == null && (!contents.unread || state.reading) }
        state.reading -> stringResource(R.string.hbstore_reading)
        state.error != null || both || (state.silent != null || contents.unread) && (tight || kept.isEmpty()) -> null // the one line says it all, and the room is the cards'
        kept.isNotEmpty() -> kept.joinToString("\n")
        unread.isNotEmpty() -> null // their line says more
        else -> stringResource(R.string.hbstore_hint).takeIf { state.elsewhere == null }
    }?.let { Text(small.addressed(it), style = small, color = muted, maxLines = if (state.elsewhere != null && tight) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis) }

    val filters = buildList {
        add(ALL)
        add(if (state.isPs5) PS5 else PS4)
        contents.rows.mapTo(sortedSetOf()) { it.kind }.forEach { add(KIND + it) }
        add(INSTALLED)
        add(UPDATES)
    }.filter { each -> each == ALL || each == filter || contents.rows.any { it.passes(each) } }
    val chosen = remember { FocusRequester() }
    val cards = remember { HashMap<String, FocusRequester>() }
    val card = { id: String -> cards.getOrPut(id) { FocusRequester() } }
    val focusable = { modifier: Modifier, id: String -> modifier.focusRequester(card(id)).onFocusChanged { if (it.isFocused) lastCard[0] = id } }
    var onFilters by remember { mutableStateOf(false) }
    // Read while composing the change, before it removes the one with the focus: then the chosen one takes it.
    val hadFilter = onFilters
    LaunchedEffect(filters) { if (hadFilter && takesFocus && lastCard[0] !in filters) chosen.requestFocus() }
    val chips = @Composable {
        filters.forEach { each -> OrbisChip(filterLabel(each), each == filter, { filter = each }, focusable(if (each == filter) Modifier.focusRequester(chosen) else Modifier, each)) }
    }
    val chipLine = Modifier.onFocusChanged { onFilters = it.hasFocus }.focusRestorer(chosen).focusGroup()
    // One line of them scrolls, with room inside for a focused end, which grows. Never by what the page says: changing over drops the focus.
    if (tight || LocalDensity.current.fontScale > 1f) Row(chipLine.offset(x = if (OrbisTheme.colors.own) 0.dp else -ChipGrowth * 2).horizontalScroll(rememberScrollState()).padding(horizontal = if (OrbisTheme.colors.own) ChipGrowth else ChipGrowth * 2), horizontalArrangement = Arrangement.spacedBy(ChipGap)) { chips() }
    else FlowRow(chipLine, horizontalArrangement = Arrangement.spacedBy(ChipGap), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) { chips() }

    val rows = contents.rows.filter { it.passes(filter) }
    var focused by remember { mutableStateOf(false) }
    // Read while composing the change, before it removes anything.
    val hadFocus = focused
    val focusedCard = lastCard[0]
    if (rows.isEmpty()) {
        Text(stringResource(R.string.hbstore_empty_filter), style = MaterialTheme.typography.bodyMedium)
        // The focused card, or the one to go back to, went with the last of its filter: the filter takes the focus.
        LaunchedEffect(returnTo) {
            if (hadFocus || returnTo != null) chosen.requestFocus()
            focused = false
            if (returnTo != null) onReturned()
        }
        return
    }

    val listState = rememberLazyListState()
    val shownTools = if (filter == ALL) state.tools else emptyList()
    val first = rows.first().titleId
    // The focus on a card wherever it now is in the list, for only the lines near the screen are there to take it; gone, on the first.
    // (A filter is always there.)
    val toCard: suspend (String) -> Unit = { id ->
        // The list's items: the apps' lines, then the tools' heading and lines.
        val items = rows.map { it.titleId }.chunked(COLUMNS) +
            listOf(emptyList<String>()) + shownTools.map { it.label }.chunked(COLUMNS)
        val at = items.indexOfFirst { id in it }
        // Another scroll of the list may cancel this one: a few times, then the focus is asked for all the same.
        for (attempt in 1..3) {
            if (id in filters || at >= 0 && listState.layoutInfo.visibleItemsInfo.any { it.index == at }) break
            try {
                listState.scrollToItem(maxOf(at, 0))
                withFrameNanos {} // the card is placed
                if (at < 0) break
            } catch (_: CancellationException) {
                currentCoroutineContext().ensureActive()
            }
        }
        card(if (at < 0 && id !in filters) first else id).requestFocus()
    }
    LaunchedEffect(Unit) { if (takesFocus && returnTo == null) card(first).requestFocus() }
    LaunchedEffect(returnTo) {
        if (returnTo == null) return@LaunchedEffect
        toCard(returnTo)
        onReturned()
    }
    LaunchedEffect(filter) { listState.scrollToItem(0) }
    // A list read again: the focus stays on its card, moved by the new order or not.
    LaunchedEffect(rows) {
        if (!hadFocus || !takesFocus) return@LaunchedEffect
        withFrameNanos {} // the new list is placed
        toCard(focusedCard)
    }

    unread.forEach { ErrorText(it) }
    LazyColumn(
        Modifier.onFocusChanged { focused = it.hasFocus },
        state = listState,
        contentPadding = PaddingValues(top = Spacing.Medium, bottom = Spacing.Large), // the last card's ring too
        verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
    ) {
        items(rows.chunked(COLUMNS), key = { it.first().titleId }) { line ->
            CardRow(line, if (line.first().titleId == first) Modifier.showsPageTop(listState) else Modifier) { app, modifier ->
                StoreCard(app, { onOpen(app) }, focusable(modifier, app.titleId))
            }
        }
        if (shownTools.isNotEmpty()) {
            item(key = "tools") {
                Text(stringResource(R.string.hbstore_tools), Modifier.padding(top = Spacing.Small), style = MaterialTheme.typography.labelMedium.copy(color = muted).asGroup())
            }
            items(shownTools.chunked(COLUMNS), key = { it.first().label }) { line ->
                CardRow(line) { tool, modifier ->
                    InfoCard(tool.label, stringResource(R.string.hbstore_tool_card), listOf(tool.repository), muted, null, { onOpenTool(tool) }, focusable(modifier, tool.label), tagLines = 2, copied = tool.repository) { ToolPicture(state.toolPictures[tool]) }
                }
            }
        }
    }
}

private const val COLUMNS = 3

/** What a wide filter grows by at each end with the focus; a theme's ring takes as much again. */
private val ChipGrowth = 4.dp

/** Whether the list shown is the last good copy kept. */
private val StoreList<*>.kept get() = offline && apps.isNotEmpty()

/** For a store whose list shown is the last good copy kept: which, from when and why. */
@Composable
private fun StoreList<*>.keptLine(origin: Origin): String? {
    if (!kept) return null
    val date = DateFormat.getMediumDateFormat(LocalContext.current).format(Date(keptAt))
    return stringResource(if (error?.silent != false) R.string.hbstore_kept else R.string.hbstore_kept_refused, origin.label, date)
}

@Composable
private fun <T> CardRow(line: List<T>, modifier: Modifier = Modifier, card: @Composable (T, Modifier) -> Unit) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
        line.forEach { card(it, Modifier.weight(1f).fillMaxHeight()) }
        repeat(COLUMNS - line.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** Payloads' card: the name, two lines of description, and what the console has (a word, never a colour alone). */
@Composable
private fun StoreCard(row: StoreRow, onClick: () -> Unit, modifier: Modifier) {
    val colors = OrbisTheme.colors
    val note = row.briefNote()
    val (tags, tone, icon) = when {
        row.update -> Triple(listOf(stringResource(R.string.hbstore_update_to, row.sources.first { it.newer }.version)), colors.text, OrbisIcons.Refresh)
        row.doubt != null && row.doubt != Doubt.NotRead -> Triple(listOf(stringResource(row.doubt.brief), row.version), colors.textMuted, null)
        row.installedAs != null -> Triple(listOf(stringResource(R.string.hbstore_tag_installed), row.comparableVersion), colors.ok, OrbisIcons.Check)
        note != null -> Triple(listOf(stringResource(note), row.version), colors.textMuted, null)
        // The author last: a long one is cut, never the size.
        else -> Triple(listOf(row.version, row.sources.first().size(), row.author), colors.textMuted, null)
    }
    // The catalogue's own list has no descriptions (the sheet reads them): its kind, not a "No description" that is not so.
    val description = row.description.ifBlank { if (row.sources.any { it.folder != null }) kindLabel(row.kind) else stringResource(R.string.payloads_no_description) }
    InfoCard(row.name, description, tags.filter { it.isNotBlank() }, tone, icon, onClick, modifier)
}

/** What the console has, in the numbers its store shows; an app folder's own (01.000.000) are not the catalogue's (1.3). */
private val StoreRow.comparableVersion get() = if (installedAs == InstalledAs.Folder) "" else installedVersion

@Composable
private fun ToolPicture(picture: ImageBitmap?) = Box(Modifier.size(40.dp).clip(MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
    if (picture != null) Image(picture, contentDescription = null, Modifier.fillMaxSize())
    else Icon(OrbisIcons.themed(OrbisIcons.LockOpen), contentDescription = null, Modifier.size(24.dp), tint = OrbisTheme.colors.hen.takeOrElse { OrbisTheme.colors.textMuted })
}

/** Why none of its stores can put it on this console, in a word or two; null when one can. */
private fun StoreRow.briefNote(): Int? = sources.mapNotNull { it.note }.takeIf { it.size == sources.size }?.first()?.brief

/** Kept on one line inside a sentence. PKG-Zone writes its own with a dot ("4.2 MB"), whatever the viewer's language does. */
@Composable
internal fun StoreSource.size(): String = (pkg?.sizeText?.replace(Regex("(?<=[0-9])\\.(?=[0-9])"), DecimalFormatSymbols.getInstance(LocalConfiguration.current.locales[0]).decimalSeparator.toString()) ?: folder!!.sizeBytes.takeIf { it >= 0 }?.let { size(it) }.orEmpty()).replace(' ', '\u00A0')

/** The console's side sheet for one app; the first control of each step has the focus, never Remove nor Stop. */
@Composable
private fun StoreSheetPanel(sheet: StoreSheet, consoleName: String, state: StoreUiState, events: StoreEvents) {
    val type = MaterialTheme.typography
    val muted = OrbisTheme.colors.textMuted
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    val step = sheet.step
    val row = sheet.row
    // By the step, not its value (the progress changes with every block), and by what the buttons follow from.
    LaunchedEffect(step::class, row?.titleId, row?.installedAs, row?.ready(state.replacesPackages)?.size, row?.repairable == null, row?.doubt, (step as? StoreStep.Working)?.let { state.waits || it.job.canBeStopped }, (step as? StoreStep.ConfirmOther)?.job) { first.requestFocus() }
    SideSheet {
        when (step) {
            StoreStep.Details -> row?.let { details(it, sheet.description, state, consoleName, first, events) }.orEmpty()
            is StoreStep.ConfirmInstall -> {
                val name = row?.name.orEmpty()
                val source = step.source
                // Over what may be another app, its version says nothing of an update.
                val another = row?.mayReplaceAnother(source) == true
                val update = source.newer && source.version.isNotBlank() && !another
                val size = source.size()
                val explain = if (size.isBlank()) stringResource(R.string.hbstore_confirm_install_explain_no_size, consoleName, source.origin.label)
                else stringResource(R.string.hbstore_confirm_install_explain, consoleName, size, source.origin.label)
                sheetConfirm(
                    if (update) stringResource(R.string.hbstore_confirm_update, name, source.version) else stringResource(R.string.hbstore_confirm_install, name),
                    listOfNotNull(
                        explain,
                        if (source.pkg != null && row?.installedAs == InstalledAs.Package) stringResource(R.string.hbstore_confirm_replace_explain) else null,
                        if (source.folder != null && row?.installedAs == InstalledAs.Folder) stringResource(R.string.hbstore_confirm_close_first) else null,
                        if (another) stringResource(R.string.hbstore_confirm_shared_id, row.titleId) else null,
                    ).joinToString("\n"),
                    stringResource(if (update) R.string.hbstore_update else R.string.hbstore_install),
                    first,
                    events::back,
                    events::confirm,
                    danger = false,
                )
            }
            StoreStep.ConfirmRemove -> sheetConfirm(
                stringResource(R.string.hbstore_confirm_remove, row?.name.orEmpty()),
                stringResource(R.string.hbstore_confirm_remove_explain, consoleName, StoreWork.REMOVED),
                stringResource(R.string.hbstore_remove),
                first,
                events::back,
                events::confirm,
            )
            is StoreStep.FindingTool -> {
                Title(step.tool.label)
                Text(stringResource(R.string.hbstore_tool_finding), style = type.bodyLarge)
                listOf(SheetAction(stringResource(R.string.consoles_add_cancel), first, onClick = events::back))
            }
            is StoreStep.ConfirmTool -> {
                val tool = step.offer.tool
                val licence = if (tool.licence.isEmpty()) stringResource(R.string.hbstore_tool_no_licence) else stringResource(R.string.hbstore_tool_licence, tool.licence)
                sheetConfirm(
                    stringResource(R.string.hbstore_tool_confirm, tool.label, step.offer.tag),
                    listOf(
                        // First: at Large the text's end is under the buttons.
                        stringResource(tool.firmware) + if (tool.firmwareSaysAll) "" else " " + stringResource(R.string.hbstore_tool_one_kstuff),
                        stringResource(R.string.hbstore_tool_explain, step.offer.fileName, tool.repository, state.toolFolder),
                        licence,
                    ).joinToString("\n"),
                    stringResource(R.string.hbstore_tool_put_action),
                    first,
                    events::back,
                    events::confirm,
                    danger = false,
                )
            }
            is StoreStep.Working -> {
                val job = step.job
                Title(job.name)
                // With another console's under way this one only waits for it.
                Text(type.bodyLarge.addressed(state.elsewhere?.waits() ?: stringResource(if (job.cancelling) R.string.hbstore_stopping else job.stage.label)), style = type.bodyLarge)
                // How much is only known while bytes move.
                val known = job.totalBytes > 0 && (job.stage == StoreStep.Stage.Sending || job.doneBytes > 0)
                val look = OrbisTheme.appearance.transfer
                // A large figure in the width of the words over it needs more air than the other lines, as much as the page has room for.
                val air = if (!known || look != TransferLook.Letters) 0.dp else if (largest()) Spacing.Small else Spacing.Large
                // Nothing moves while it only waits, and the sentence that says so takes the drawing's room.
                if (state.elsewhere == null) Box(Modifier.padding(vertical = air)) {
                    TransferMeter(look, if (known) job.doneBytes.toFloat() / job.totalBytes else null, job.cancelling, job.name)
                }
                if (known) {
                    Text(
                        stringResource(R.string.hbstore_progress, size(job.doneBytes), size(job.totalBytes), size(job.bytesPerSecond)),
                        style = type.bodySmall.figures().copied(),
                        color = muted,
                    )
                }
                job.told.text(context).forEach { Text(it, style = type.bodyMedium, color = muted) }
                listOfNotNull(
                    SheetAction(stringResource(R.string.sheet_close), first, onClick = events::back),
                    when {
                        state.waits -> SheetAction(stringResource(R.string.consoles_add_cancel), onClick = events::stop)
                        job.canBeStopped -> SheetAction(stringResource(R.string.hbstore_stop), danger = true, changes = false, onClick = events::stop)
                        else -> null
                    },
                )
            }
            is StoreStep.ConfirmStop -> if (step.elsewhere) stopSeveral(step.job.name, consoleName, state.several, first, events) else sheetConfirm(
                stringResource(if (step.job.repairs) R.string.hbstore_confirm_stop_repair else R.string.hbstore_confirm_stop, step.job.name),
                when {
                    step.job.stage == StoreStep.Stage.Checking || step.job.stage == StoreStep.Stage.Looking -> "" // nothing downloaded yet
                    step.job.replaced -> stringResource(R.string.hbstore_confirm_stop_removed)
                    else -> stringResource(R.string.hbstore_confirm_stop_explain)
                },
                stringResource(R.string.hbstore_stop),
                first,
                events::back,
                events::confirm,
                cancel = stringResource(if (step.job.repairs) R.string.hbstore_keep_repairing else R.string.hbstore_keep_installing),
            )
            is StoreStep.ConfirmOther -> confirmOther(step.job, first, events::back, events::confirm)
            is StoreStep.Done -> {
                Title(step.name)
                Text(step.outcome.text(context, step.name), style = type.bodyLarge)
                listOf(SheetAction(stringResource(R.string.sheet_close), first, onClick = events::back))
            }
            is StoreStep.Failed -> {
                Title(step.name)
                ErrorText(step.error.text(context, step.name))
                listOfNotNull(
                    if (step.canRetry) SheetAction(stringResource(R.string.payloads_retry), first, main = true, onClick = events::retry) else null,
                    SheetAction(stringResource(R.string.sheet_close), first.takeUnless { step.canRetry }, onClick = events::back),
                )
            }
            is StoreStep.Several -> emptyList() // has its own, SeveralSheet
        }
    }
}

/** What another device does with the same thing, before this TV begins; the focus is on the answer that leaves it to end. */
@Composable
internal fun confirmOther(job: StoreJob.Asks, first: FocusRequester, onCancel: () -> Unit, onConfirm: () -> Unit): List<SheetAction> {
    val action = when (job.stage) {
        StoreStep.Stage.Removing -> R.string.hbstore_remove
        StoreStep.Stage.Deleting -> R.string.accounts_delete
        else -> null
    }
    return sheetConfirm(
        job.name, job.text(LocalContext.current), stringResource(action ?: R.string.activity_install_anyway), first, onCancel, onConfirm,
        danger = action != null, cancel = stringResource(if (action == null) R.string.activity_let_finish else R.string.consoles_add_cancel),
    )
}

@Composable
internal fun Title(name: String) = Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)

/** An app: what it is, its facts in a table, and what is asked for less often as lines (another store's, Repair, Remove). Back come the foot's actions. */
@Composable
private fun details(row: StoreRow, description: String?, state: StoreUiState, consoleName: String, first: FocusRequester, events: StoreEvents): List<SheetAction> {
    val type = MaterialTheme.typography
    val muted = OrbisTheme.colors.textMuted
    val ready = row.ready(state.replacesPackages)
    val source = ready.firstOrNull() ?: row.sources.firstOrNull { it.newer } ?: row.sources.first()
    Title(row.name)
    Text(description?.ifBlank { stringResource(R.string.payloads_no_description) }.orEmpty(), style = type.bodyMedium, color = muted, maxLines = 4, overflow = TextOverflow.Ellipsis)
    Column {
        if (row.author.isNotBlank()) DetailLine(R.string.hbstore_author, row.author)
        DetailLine(R.string.hbstore_source, row.sources.joinToString("\n") { it.origin.label })
        source.size().takeIf { it.isNotBlank() }?.let { DetailLine(R.string.hbstore_size, it, mono = !OrbisTheme.colors.own) }
        DetailLine(R.string.hbstore_version, source.version.ifBlank { row.version }, mono = !OrbisTheme.colors.own)
        val installed = when {
            row.doubt != null -> stringResource(row.doubt.brief)
            row.installedAs == null -> stringResource(R.string.hbstore_not_installed)
            else -> listOf(stringResource(R.string.hbstore_tag_installed), row.comparableVersion).filter { it.isNotBlank() }.joinToString(" · ")
        }
        DetailLine(R.string.hbstore_on_console, installed)
    }
    // What stands in the way: a package's silent installer, or that no store can put it on this console.
    val note = row.sources.firstOrNull { it.note != null }
    val why = when {
        row.doubt != null && row.doubt != Doubt.NotRead && ready.isEmpty() -> stringResource(row.doubt.text)
        // Over what may be another app, its version says nothing.
        row.sources.any { it.older && !row.mayReplaceAnother(it) } -> stringResource(R.string.hbstore_error_newer_installed, row.name)
        row.sources.any { it.finishes } -> stringResource(R.string.hbstore_error_update_cut, row.name, StoreWork.PREVIOUS)
        state.silent != null && row.sources.any { it.pkg != null && it.installable } -> stringResource(state.silent.message)
        ready.isNotEmpty() -> null
        row.update -> stringResource(R.string.hbstore_delete_to_update)
        row.installedAs == null && note != null -> stringResource(note.note!!.text, note.noteDetail)
        else -> null
    }
    val removes = row.installedAs == InstalledAs.Folder
    // One that no console takes is for none of them.
    val several = state.severalOffered && row.sources.any { it.folder?.installable != false }
    listOfNotNull(why, state.elsewhere?.takeIf { ready.isNotEmpty() || removes }?.waits()).forEach { Text(type.bodyMedium.addressed(it), style = type.bodyMedium, color = muted) }
    val installs = ready.map { each ->
        when {
            ready.size > 1 -> stringResource(R.string.hbstore_install_from, each.origin.label)
            each.newer -> stringResource(R.string.hbstore_update)
            else -> stringResource(R.string.hbstore_install)
        }
    }
    val others = ready.zip(installs).drop(1)
    val last = remember { FocusRequester() }
    Column {
        others.forEach { (each, label) -> SheetButton(label, { events.askInstall(each) }, if (removes || several || each != others.last().first) Modifier else Modifier.focusRequester(last), name = each.origin.label) }
        if (several) SheetButton(stringResource(R.string.hbstore_several), events::openSeveral, if (removes || row.repairable != null) Modifier else Modifier.focusRequester(last))
        if (row.repairable != null) SheetButton(stringResource(R.string.hbstore_repair), events::repair)
        if (removes) SheetButton(stringResource(R.string.hbstore_remove), events::askRemove, Modifier.focusRequester(last), look = SheetLook.DangerLine)
    }
    val up = last.takeIf { removes || several || others.isNotEmpty() }
    return listOfNotNull(
        ready.firstOrNull()?.let { SheetAction(installs.first(), first, main = true, name = it.origin.label, up = up) { events.askInstall(it) } },
        SheetAction(stringResource(R.string.sheet_close), first.takeIf { ready.isEmpty() }, up = up, onClick = events::back),
    )
}

@Composable
private fun size(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)
