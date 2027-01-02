// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.store

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewResponder
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.store.Doubt
import io.github.nosferatuzodd7.orbislinktv.store.InstalledAs
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreNote
import io.github.nosferatuzodd7.orbislinktv.store.StoreRow
import io.github.nosferatuzodd7.orbislinktv.store.StoreWork
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ErrorText
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetAction
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetButton
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SideSheet
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.sheetConfirm
import io.github.nosferatuzodd7.orbislinktv.ui.theme.ChosenBar
import io.github.nosferatuzodd7.orbislinktv.ui.theme.EdgeWidth
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisRow
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asWritten
import io.github.nosferatuzodd7.orbislinktv.ui.theme.addressed
import io.github.nosferatuzodd7.orbislinktv.ui.theme.corner
import io.github.nosferatuzodd7.orbislinktv.ui.theme.counting
import io.github.nosferatuzodd7.orbislinktv.ui.theme.own

/** One console of the page that installs an app on several. */
data class SeveralRow(
    val console: Console,
    /** The app as that console has it; null until it is looked at. */
    val app: StoreRow? = null,
    /** Its installer takes an installed package's place; [silent]: none answers there. */
    val replaces: Boolean = false,
    val silent: Boolean = false,
    /** Nothing can be told of it, and why. */
    @param:StringRes val why: Int? = null,
    /** The app's job there, until the person was told how it ended; [waits]: it has not begun. */
    val job: StoreJob? = null,
    val waits: Boolean = false,
) {
    val unseen get() = app == null && why == null && job == null

    /** What would go there; null: it cannot be chosen. */
    val source get() = if (job == null) app?.ready(replaces)?.firstOrNull() else null
}

/** Its row says only how it ended, and there is more to know. */
internal val StoreJob.hasMore
    get() = this is StoreJob.Failed || this is StoreJob.Asks || this is StoreJob.Done && (outcome.left.isNotEmpty() || outcome.copies.isNotEmpty() || outcome.message !in SAID_BY_THE_ROW)
private val SAID_BY_THE_ROW = setOf(R.string.hbstore_installed, R.string.hbstore_installed_app, R.string.hbstore_install_followed)

/** How the app is, goes or went on that console. */
@Composable
private fun SeveralRow.says(): String = when (job) {
    is StoreJob.Running -> job.how(waits)
    is StoreJob.Done -> stringResource(if (job.outcome.message == R.string.hbstore_install_followed) R.string.activity_state_handed else R.string.activity_state_done)
    is StoreJob.Failed -> stringResource(R.string.activity_state_failed)
    is StoreJob.Cancelled -> stringResource(R.string.activity_state_cancelled)
    is StoreJob.Asks -> stringResource(R.string.activity_state_asking)
    null -> if (why != null) stringResource(why) else app?.saysOn(this) ?: stringResource(R.string.hbstore_several_looking)
}

@Composable
private fun StoreRow.saysOn(one: SeveralRow): String {
    val source = one.source
    val note = sources.firstNotNullOfOrNull { each -> each.note?.let { it to each.noteDetail } }
    return when {
        doubt == Doubt.NotRead && source != null -> stringResource(R.string.hbstore_several_unread)
        doubt == Doubt.OnItsWay -> stringResource(R.string.hbstore_several_queued)
        doubt == Doubt.NoVersion -> stringResource(if (source == null) Doubt.NoVersion.text else Doubt.NoVersion.brief)
        source != null && installedAs == InstalledAs.Package && installedVersion.isNotBlank() -> stringResource(R.string.hbstore_several_installed, installedVersion)
        source != null && installedAs != null -> stringResource(if (source.newer && !mayReplaceAnother(source)) R.string.hbstore_several_older else R.string.hbstore_tag_installed)
        source != null -> stringResource(if (source.pkg != null && one.silent) R.string.hbstore_several_silent else R.string.hbstore_not_installed)
        update -> stringResource(R.string.hbstore_delete_to_update)
        sources.any { it.older } -> stringResource(R.string.hbstore_several_newer)
        installedAs != null -> stringResource(R.string.hbstore_several_there)
        else -> when (note?.first) {
            StoreNote.Ps5Only, StoreNote.Ps5Folder -> stringResource(R.string.hbstore_several_needs_ps5)
            StoreNote.Ps4Only -> stringResource(R.string.hbstore_several_needs_ps4)
            else -> note?.let { (why, detail) -> stringResource(why.text, detail) }.orEmpty()
        }
    }
}

/** The app on its way to several consoles, on one line: what asks or failed first, as the end is what is cut, and never for the sake of a long name. */
@Composable
internal fun RowScope.SeveralLine(rows: List<SeveralRow>) {
    val style = LocalTextStyle.current.asWritten()
    Text(rows.first().job!!.name, Modifier.widthIn(max = 280.dp), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(
        style.addressed(style.counting(rows.map { " · ${it.console.name}: ${it.says()}" }.joinToString(""))),
        Modifier.weight(1f, fill = false), style = style.copy(fontFeatureSettings = "tnum"), maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

/** The app's sheet with the consoles to choose from, and then how it goes on each. What it asks or tells of them takes the list's place, and gives it back. */
@Composable
internal fun SeveralSheet(step: StoreStep.Several, events: StoreEvents) {
    val at = remember { arrayOfNulls<String>(1) } // the row with the focus, and the one to go back to
    val first = remember { FocusRequester() }
    key(step.over?.let { it::class }) { // each opens at its top
        val focused = remember { BooleanArray(1) }
        SideSheet(Modifier.onFocusChanged { focused[0] = it.hasFocus }) {
            when (val over = step.over) {
                null -> consoles(step, at, focused, events)
                StoreStep.Several.Install -> confirmSeveral(step, first, events)
                is StoreStep.Several.Stop -> step.rows.first { it.console.id == over.console.id }.job.let { job ->
                    if (step.rows.count { it.job is StoreJob.Running } > 1) stopSeveral(step.name, over.console.name.takeIf { job !is StoreJob.Running || job.canBeStopped }, step.rows, first, events)
                    else sheetConfirm(
                        stringResource(R.string.hbstore_confirm_stop, step.name),
                        stringResource(if ((job as? StoreJob.Running)?.replaced == true) R.string.hbstore_confirm_stop_removed else R.string.hbstore_confirm_stop_explain),
                        stringResource(R.string.hbstore_stop), first, events::back, events::confirm, cancel = stringResource(R.string.hbstore_keep_installing),
                    )
                }
                is StoreStep.Several.End -> end(over.job, first, events)
            }
        }
        // Also when what has the focus goes, or changes its words, under the question.
        if (step.over != null) LaunchedEffect(step.over, step.rows) { withFrameNanos {}; if (!focused[0]) first.requestFocus() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun consoles(step: StoreStep.Several, at: Array<String?>, focused: BooleanArray, events: StoreEvents): List<SheetAction> {
    val type = MaterialTheme.typography
    val muted = OrbisTheme.colors.textMuted
    val ids = step.rows.map { it.console.id }
    val rows = remember(ids) { ids.associateWith { FocusRequester() } }
    val views = remember(ids) { ids.associateWith { BringIntoViewRequester() } }
    val fade = with(LocalDensity.current) { 52.dp.toPx() }
    val below = remember(fade) { Below(fade) }
    Title(stringResource(R.string.hbstore_several_title))
    Text(step.name, style = type.bodyLarge)
    val goes = step.rows.any { it.job is StoreJob.Running }
    Text(
        listOfNotNull(stringResource(R.string.hbstore_several_order), if (goes) stringResource(R.string.hbstore_several_stop) else null).joinToString(" "),
        style = type.bodyMedium, color = muted,
    )
    val says = step.rows.map { one -> one.says().let { if (one.job?.hasMore == true) stringResource(R.string.hbstore_several_more, it) else it } }
    step.rows.forEachIndexed { i, one ->
        val id = one.console.id
        key(id) {
            ConsoleRow(
                one, id in step.chosen, says[i], { events.choose(one.console) },
                Modifier.bringIntoViewResponder(below).bringIntoViewRequester(views.getValue(id)).focusRequester(rows.getValue(id)).onFocusChanged { if (it.isFocused) at[0] = id },
            )
        }
    }
    val can = step.rows.any { it.source != null }
    val count = step.picked.size
    val asks = can || step.rows.any { it.unseen }
    // The install button's label is its key: changed or gone, it takes the focus with it, as a row does.
    LaunchedEffect(count, asks, ids) {
        withFrameNanos {}
        if (focused[0]) return@LaunchedEffect
        // Back to where it was; at first on one that can be chosen, or may yet.
        val to = step.rows.firstOrNull { it.console.id == at[0] } ?: step.rows.firstOrNull { it.source != null } ?: step.rows.firstOrNull { it.unseen } ?: step.rows.first()
        rows.getValue(to.console.id).requestFocus()
    }
    // A row over the focused one may take more lines than before, and would push it out of sight.
    val lengths = says.map { it.length }
    val opened = remember { lengths }
    LaunchedEffect(lengths) {
        if (lengths === opened) return@LaunchedEffect // the focus brings it
        withFrameNanos {}
        if (at[0] != null) views[at[0]]?.bringIntoView()
    }
    val nowhere = !can && step.rows.none { it.unseen || it.job != null }
    if (nowhere) Text(stringResource(R.string.hbstore_several_nowhere), style = type.bodyMedium)
    val last = rows[step.rows.last().console.id]
    return listOfNotNull(
        if (asks) SheetAction(
            if (count == 0) stringResource(R.string.hbstore_several_none) else pluralStringResource(R.plurals.hbstore_several_install, count, count), main = true, up = last, enabled = count > 0, onClick = events::askSeveral,
        ) else null,
        SheetAction(stringResource(R.string.sheet_close), up = last, onClick = events::back),
    )
}

@OptIn(ExperimentalFoundationApi::class)
/** Brings a row with [room] over it, for the sheet's fade (see fadeCutText) not to be on its name. */
private class Below(private val room: Float) : BringIntoViewResponder {
    override fun calculateRectForParent(localRect: Rect) = localRect.copy(top = localRect.top - room)
    override suspend fun bringChildIntoView(localRect: () -> Rect?) = Unit
}

/** Every row can have the focus, to be heard; OK does nothing on one that cannot be chosen. */
@Composable
private fun ConsoleRow(one: SeveralRow, ticked: Boolean, says: String, onClick: () -> Unit, modifier: Modifier) {
    val can = one.source != null
    val usable = can || one.job != null
    OrbisRow(
        onClick,
        modifier.fillMaxWidth().semantics {
            if (can) { role = Role.Checkbox; toggleableState = ToggleableState(ticked) } else if (!usable) disabled()
        },
        chosen = ticked,
        usable = usable,
    ) {
        val ink = LocalContentColor.current
        val quiet = ink.copy(alpha = OrbisTheme.colors.second)
        val name = MaterialTheme.typography.titleSmall
        val line = MaterialTheme.typography.bodyMedium
        if (ticked && !OrbisTheme.colors.own) ChosenBar()
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (can) TickBox(ticked)
            Column(Modifier.weight(1f)) {
                // Its type first to keep its room: two of one name are told apart by the address at the name's end.
                Text(name.addressed("${one.console.name} · ${if (one.console.isPs5) "PS5" else "PS4"}"), style = name, color = if (usable) ink else quiet)
                Text(line.counting(says), style = line.copy(fontFeatureSettings = "tnum"), color = quiet)
            }
        }
    }
}

/** In a theme, what is chosen has the main button's fill and what is not a grey line, as a switch's. */
@Composable
private fun TickBox(ticked: Boolean) {
    val c = OrbisTheme.colors
    val ink = LocalContentColor.current
    val shape = RoundedCornerShape(corner(5.dp))
    val box = if (c.own) Modifier.border(2.dp, ink, shape) else if (ticked) Modifier.background(c.main, shape) else Modifier.border(EdgeWidth, c.textMuted, shape)
    Box(Modifier.size(22.dp).then(box), contentAlignment = Alignment.Center) {
        if (ticked) Icon(OrbisIcons.Check, contentDescription = null, Modifier.size(16.dp), tint = if (c.own) ink else c.onMain)
    }
}

/** One question for all those chosen: what goes where, then each thing to know with the consoles it is about. */
@Composable
private fun confirmSeveral(step: StoreStep.Several, first: FocusRequester, events: StoreEvents): List<SheetAction> {
    val picked = step.picked
    fun List<SeveralRow>.names() = joinToString { it.console.name }
    val goes = picked.groupBy { it.source!! }.map { it.key to it.value }.groupBy({ it.first.origin to it.first.size() }, { it.second }).map { (from, to) ->
        val (origin, size) = from
        val names = to.flatten().names()
        if (size.isBlank()) stringResource(R.string.hbstore_several_goes_no_size, names, origin.label) else stringResource(R.string.hbstore_several_goes, names, size, origin.label)
    }
    val questions = picked.flatMap { one -> one.questions(step.name).map { it to one } }.groupBy({ it.first }, { it.second }).map { (text, where) -> "${where.names()}: $text" }
    return sheetConfirm(
        stringResource(R.string.hbstore_confirm_install, step.name),
        // The questions before what is always so: at Large the text's end is under the buttons.
        (goes + questions + (stringResource(R.string.hbstore_several_order) + " " + stringResource(R.string.hbstore_several_keep))).joinToString("\n"),
        pluralStringResource(R.plurals.hbstore_several_install, picked.size, picked.size), first, events::back, events::confirm, danger = false,
    )
}

/** As the question for one console has them. */
@Composable
private fun SeveralRow.questions(name: String): List<String> {
    val app = app!!
    val source = source!!
    return listOfNotNull(
        if (source.pkg != null && app.installedAs == InstalledAs.Package) stringResource(R.string.hbstore_confirm_replace_explain) else null,
        if (source.folder != null && app.installedAs == InstalledAs.Folder) stringResource(R.string.hbstore_confirm_close_first) else null,
        if (app.mayReplaceAnother(source)) stringResource(R.string.hbstore_confirm_shared_id, app.titleId) else null,
        if (source.finishes) stringResource(R.string.hbstore_error_update_cut, name, StoreWork.PREVIOUS) else null,
        if (app.doubt == Doubt.NotRead) stringResource(R.string.hbstore_several_unread) else null,
        if (source.pkg != null && silent) stringResource(R.string.hbstore_several_silent) else null,
    )
}

/** Of an app on its way to several consoles, as [rows] have it: on all of them, or as a line [only] on that one; null, that one is past stopping. */
@Composable
internal fun stopSeveral(name: String, only: String?, rows: List<SeveralRow>, first: FocusRequester, events: StoreEvents): List<SheetAction> {
    val gone = rows.filter { (it.job as? StoreJob.Running)?.run { replaced && stoppable } == true }.map { "${it.console.name}: ${stringResource(R.string.hbstore_confirm_stop_removed)}" }
    val actions = sheetConfirm(
        stringResource(R.string.hbstore_confirm_stop, name), (listOf(stringResource(R.string.hbstore_several_cancel)) + gone).joinToString("\n"), stringResource(R.string.hbstore_several_cancel_all),
        first, events::back, events::confirm, cancel = stringResource(R.string.hbstore_keep_installing),
    )
    val line = remember { FocusRequester() }
    if (only == null) return actions
    SheetButton(stringResource(R.string.hbstore_several_cancel_one, only), events::stopHere, Modifier.focusRequester(line), name = only)
    return actions.map { it.copy(up = line) }
}

/** How it ended on one console, in full, or what it asks. */
@Composable
private fun end(job: StoreJob, first: FocusRequester, events: StoreEvents): List<SheetAction> {
    val context = LocalContext.current
    val title = "${job.name} · ${job.console.name}"
    if (job is StoreJob.Asks) return confirmOther(job.copy(name = title), first, events::back, events::confirm)
    Title(title)
    if (job is StoreJob.Done) Text(job.outcome.text(context, job.name), style = MaterialTheme.typography.bodyLarge)
    if (job is StoreJob.Failed) ErrorText(job.error.text(context, job.name))
    return listOf(SheetAction(stringResource(R.string.sheet_close), first, onClick = events::back))
}
