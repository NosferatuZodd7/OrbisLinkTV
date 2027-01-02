// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.store

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleStore
import io.github.nosferatuzodd7.orbislinktv.store.OfficialTool
import io.github.nosferatuzodd7.orbislinktv.store.OfficialTools
import io.github.nosferatuzodd7.orbislinktv.store.OtherDevices
import io.github.nosferatuzodd7.orbislinktv.store.StoreException
import io.github.nosferatuzodd7.orbislinktv.store.StoreFailure
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreJobs
import io.github.nosferatuzodd7.orbislinktv.store.StoreRow
import io.github.nosferatuzodd7.orbislinktv.store.StoreSource
import io.github.nosferatuzodd7.orbislinktv.store.foreseen
import io.github.nosferatuzodd7.orbislinktv.store.storeRows
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import io.github.nosferatuzodd7.orbislinktv.ui.trophies.decodePicture
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Store page of one unlocked console. The job under way is the app's ([StoreJobs]), not the page's: a page opened
 * while one runs shows it, or says so in a line when it is on another console, and leaves its end to that one's page. Whenever something goes wrong the console is asked first whether it is still unlocked
 * ([stillOffered], with what it now runs); when it is not (null), the page closes ([StoreUiState.lost]) instead of showing the error,
 * unless that says what became of the user's app: then it closes after it.
 */
class StoreViewModel(
    internal val store: ConsoleStore,
    private val jobs: StoreJobs,
    private val tools: OfficialTools,
    private val stillOffered: suspend () -> Unlock.Hen?,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** The consoles the app has, this one too, as they are known now. */
    private val saved: () -> List<Console> = { emptyList() },
    /** The Store of one of them, which is asked first; null: it is off, silent or not unlocked. */
    private val storeOf: suspend (Console) -> ConsoleStore? = { null },
) : ViewModel(), StoreEvents {
    private val _state = MutableStateFlow(StoreUiState(isPs5 = store.isPs5, tools = store.offered(tools)).asProbed())
    val state: StateFlow<StoreUiState> = _state.asStateFlow()

    private var reading: Job? = null
    private var counting: Job? = null
    // Work of the open sheet that is not a job of the console: an app's own file, a tool's release.
    private var asking: Job? = null
    private var again: (() -> Unit)? = null
    // The sheet, closed, of the job here: it goes on, and the sheet comes back when it ends or the user asks for it.
    private var hidden: StoreSheet? = null
    // The title whose installed version the open sheet says is gone: noted on this TV until the user has answered it, as the page may not be in view.
    private var telling: String? = null
    private val told = HashSet<String>()
    // Of the page of several consoles: the other ones' Stores, once looked at, and who looks at them.
    private val stores = HashMap<String, ConsoleStore>()
    private var looking: Job? = null

    init {
        viewModelScope.launch {
            merge(jobs.state, jobs.waiting, jobs.untold, _state.map { it.sheet?.step }.distinctUntilChanged().filter { it == null || it is StoreStep.Details }).collect {
                // A failure is looked into before it is taken, and the job is shown as it was until then: a page closed meanwhile leaves it to be said, and no other job is asked for here.
                val lost = !_state.value.sheet?.step.holds() && jobs.waiting.value.none(::isHere) && jobs.ended(store.console) is StoreJob.Failed && lost()
                // As they are now, not as they came: one given up meanwhile must not come back. In this order, as one that begins is for a moment in both.
                val waiting = jobs.waiting.value.firstOrNull(::isHere)
                val running = jobs.state.value as? StoreJob.Running
                val here = running?.takeIf(::isHere) ?: waiting
                _state.update { it.copy(elsewhere = running?.takeUnless(::isHere), here = here, waits = here != null && here === waiting, several = line(here)).followed() }
                forgetStopped()
                look()
                // One may end while it is still among those that wait: its end is said once it is not. Another console's may have begun by then.
                if (here != null) jobChanged(here) else if (!_state.value.sheet?.step.holds()) jobs.taken(store.console)?.let { jobEnded(it, lost) }
            }
        }
        // One by one: nobody waits for them, and a picture that does not come changes nothing.
        viewModelScope.launch {
            for (tool in store.offered(tools)) {
                val picture = withContext(io) { tools.picture(tool, ::decodePicture) } ?: continue
                _state.update { it.copy(toolPictures = it.toolPictures + (tool to picture)) }
            }
        }
        read()
    }

    /** One that the person has yet to answer or close: the next end waits for it. */
    private fun StoreStep?.holds() = this is StoreStep.Several || this is StoreStep.ConfirmOther || this is StoreStep.Done || this is StoreStep.Failed

    private fun isHere(job: StoreJob) = job.console.id == store.console.id

    /** By the user, who may have turned the installer on since. */
    override fun readAgain() = read(asks = true)

    /** What follows from the console's last probe. */
    private fun StoreUiState.asProbed() = copy(replacesPackages = store.replacesPackages, toolFolder = store.toolFolder.orEmpty(), silent = store.silent)

    /**
     * After the job under way and the reading before it: the console's FTP server does not take kindly to two at once.
     * [asks]: an installer that was silent is asked again first.
     */
    private fun read(asks: Boolean = false) {
        val before = reading
        reading = viewModelScope.launch {
            before?.join()
            jobs.state.first { it !is StoreJob.Running || !isHere(it) }
            _state.update { s -> s.copy(error = null, reading = true, contents = s.contents?.takeIf { it.rows.isNotEmpty() }).followed() }
            if (asks && store.silent != null && lost()) return@launch
            try {
                val contents = withContext(io) { store.refresh() }
                _state.update { s ->
                    s.copy(contents = contents, reading = false, sheet = s.sheet?.let { sheet -> sheet.copy(row = contents.rows.firstOrNull { it.titleId == sheet.row?.titleId } ?: sheet.row) }).followed()
                }
                // One told while this was being read is still among them.
                contents.cut.firstOrNull { it !in told }?.takeIf { _state.value.sheet == null }?.let { cut ->
                    telling = cut
                    show(StoreStep.Failed(contents.rows.firstOrNull { it.titleId == cut }?.name ?: cut, StoreException(StoreFailure.ReplaceCut), canRetry = false))
                }
                if (counting?.isActive != true) counting = viewModelScope.launch { store.count(contents) }
            } catch (e: StoreException) {
                if (!lost()) _state.update { it.copy(error = said(e), reading = false).followed() }
            }
        }.also { jobs.reads(store.console, it) }
    }

    private suspend fun lost(): Boolean {
        val now = stillOffered()
        now?.let { store.unlock = it }
        // How a job ended may be said nowhere else: it stays until the user closes it. Other consoles' page is not about this one.
        _state.update { if (now != null) it.asProbed() else it.copy(lost = true, sheet = it.sheet?.takeIf { s -> s.step is StoreStep.Done || s.step is StoreStep.Failed || s.step is StoreStep.Several }).followed() }
        return now == null
    }

    /** [e] after [lost] asked again: the console may have only lost its FTP server, or run another jailbreak than when the installer was asked. */
    private fun said(e: StoreException): StoreException {
        val now = when (e.failure) {
            StoreFailure.ConsoleLost -> StoreFailure.FtpSilent.takeIf { store.unlock.ftpSilent }
            in INSTALLER_SILENT -> store.silent
            else -> null
        }
        return if (now == null) e else StoreException(now, e.detail, e.oldRemoved, e.deleted)
    }

    private fun show(step: StoreStep) = _state.update { it.copy(sheet = (it.sheet ?: StoreSheet()).copy(step = step)) }

    private fun jobChanged(job: StoreJob.Running) {
        if (hidden != null || several() != null) return
        val asked = (_state.value.sheet?.step as? StoreStep.ConfirmStop)?.takeIf { it.job.titleId == job.titleId && job.canBeStopped }
        show(asked?.copy(job = job) ?: StoreStep.Working(job))
    }

    /** [lost]: of a failure, whether the console is no longer unlocked. */
    private fun jobEnded(job: StoreJob, lost: Boolean) {
        // As the user asked, or the page closes: there is nothing to say.
        val quiet = job is StoreJob.Cancelled || job is StoreJob.Failed && lost && !job.error.oldRemoved && job.error.failure !in CUT
        if (quiet) hidden = null else unhide()
        when (job) {
            is StoreJob.Done -> {
                show(StoreStep.Done(job.name, job.outcome))
                read(asks = true)
            }
            is StoreJob.Failed -> {
                if (quiet) return
                if (job.error.oldRemoved) telling = job.titleId
                show(StoreStep.Failed(job.name, said(job.error), canRetry = again != null && !lost && job.error.failure != StoreFailure.AppNotWhole)) // that one is installed by now
                if (!lost && (job.error.oldRemoved || job.error.failure in LIST_IS_OLD)) read()
            }
            is StoreJob.Asks -> show(StoreStep.ConfirmOther(job))
            else -> {
                read()
                stopped()
            }
        }
    }

    private fun unhide() {
        _state.update { it.copy(sheet = it.sheet ?: hidden) }
        hidden = null
    }

    private fun stopped() = _state.update { s -> s.copy(sheet = s.sheet?.takeIf { it.row != null }?.copy(step = StoreStep.Details)) }

    override fun open(row: StoreRow) {
        if (showRunning()) return
        again = null
        val folder = row.sources.firstNotNullOfOrNull { it.folder }.takeIf { row.description.isBlank() }
        _state.update { it.copy(sheet = StoreSheet(row, description = row.description.takeIf { folder == null }), severalOffered = saved().size > 1) }
        // The catalogue's list has no descriptions: each is in the app's own file.
        if (folder == null) return
        asking = viewModelScope.launch {
            val description = try {
                withContext(io) { store.detail(folder) }.description
            } catch (_: StoreException) {
                "" // only the words are missing: installing reads the file again and says what is wrong
            }
            _state.update { s -> if (s.sheet?.row?.titleId == row.titleId) s.copy(sheet = s.sheet.copy(description = description)) else s }
        }
    }

    private fun showRunning(): Boolean {
        val job = _state.value.here ?: return false
        unhide()
        show(StoreStep.Working(job))
        return true
    }

    internal fun othersRead(now: OtherDevices?) = _state.update { it.copy(others = now) }

    override fun openJob() {
        val one = _state.value.several.firstOrNull()?.job
        if (one == null) showRunning() else openSeveral(one.titleId, one.name, _state.value.contents?.rows?.firstOrNull { it.titleId == one.titleId })
    }

    override fun openTool(tool: OfficialTool) {
        if (showRunning()) return
        _state.update { it.copy(sheet = StoreSheet(step = StoreStep.FindingTool(tool))) }
        toolStep(tool) {
            // Where it goes follows what runs now.
            if (lost()) return@toolStep
            if (store.toolFolder == null) throw StoreException(StoreFailure.ToolNoFolder)
            show(StoreStep.ConfirmTool(withContext(io) { foreseen { tools.find(tool) } }))
        }
    }

    private fun toolStep(tool: OfficialTool, block: suspend () -> Unit) {
        asking = viewModelScope.launch {
            try {
                block()
            } catch (e: StoreException) {
                again = { openTool(tool) }
                show(StoreStep.Failed(tool.label, e, canRetry = true))
            }
        }
    }

    override fun askInstall(source: StoreSource) = show(StoreStep.ConfirmInstall(source))

    override fun repair() {
        _state.value.sheet?.row?.repairable?.let { app -> start(app.name, app.titleId, Stage.Looking) { store.repair(app) } }
    }

    override fun askRemove() = show(StoreStep.ConfirmRemove)

    override fun confirm() {
        val sheet = _state.value.sheet ?: return
        when (val step = sheet.step) {
            is StoreStep.ConfirmInstall -> {
                val agreed = sheet.row?.agreed(step.source) == true
                start(step.source.folder?.name ?: step.source.pkg!!.name, step.source.folder?.titleId ?: step.source.pkg!!.titleId) { store.install(step.source, agreed) }
            }
            StoreStep.ConfirmRemove -> sheet.row?.let { row -> start(row.name, row.titleId, Stage.Removing) { store.remove(row) } }
            is StoreStep.ConfirmTool -> toolStep(step.offer.tool) {
                withContext(io) { foreseen { tools.agree(step.offer) } }
                start(step.offer.tool.label) { store.putTool(tools, step.offer) }
            }
            is StoreStep.ConfirmOther -> start(step.job.name, step.job.titleId, step.job.stage, step.job.several, step.job.goOn)
            is StoreStep.ConfirmStop -> if (step.elsewhere) stopSame(step.job.titleId) else jobs.cancel(store.console)
            is StoreStep.Several -> agreeSeveral(step)
            else -> Unit
        }
    }

    /** What the question of [source] said: that the installed version goes, or that another app may. */
    private fun StoreRow.agreed(source: StoreSource) = if (source.pkg != null) source.newer else mayReplaceAnother(source)

    private fun start(name: String, titleId: String = "", stage: Stage = Stage.Checking, several: Boolean = false, job: () -> Boolean) {
        if (_state.value.sheet?.step is StoreStep.Working) return // a second press, before the first one was drawn
        again = { start(name, titleId, stage, several, job) }
        val begins = StoreJob.Running(store.console, name, stage, titleId = titleId, several = several)
        _state.update { it.copy(here = begins, waits = true) }
        show(StoreStep.Working(begins))
        jobs.queue(begins, job)
    }

    override fun stop() {
        val job = (_state.value.sheet?.step as? StoreStep.Working)?.job ?: return
        if (job.canBeStopped && job.withOthers) show(StoreStep.ConfirmStop(job, elsewhere = true))
        else if (jobs.giveUp(job)) stopped() else if (job.canBeStopped) show(StoreStep.ConfirmStop(job))
    }

    override fun stopHere() {
        when (val step = _state.value.sheet?.step) {
            is StoreStep.ConfirmStop -> stopSame(step.job.titleId, store.console)
            is StoreStep.Several -> (step.over as? StoreStep.Several.Stop)?.let { over ->
                several { it.copy(over = null) }
                jobs.stop(step.titleId, over.console)
            }
            else -> Unit
        }
    }

    private fun stopSame(titleId: String, console: Console? = null) {
        jobs.stop(titleId, console)
        if (jobs.all().none { it is StoreJob.Running && isHere(it) }) stopped() // it had not begun
    }

    /** Others asked for together with it go on or wait. */
    private val StoreJob.Running.withOthers get() = several && jobs.all().count { it is StoreJob.Running && it.several && it.titleId == titleId } > 1

    override fun retry() {
        answered()
        again?.invoke()
    }

    override fun back() {
        if (_state.value.here == null) again = null // what is said next may be another job's end
        when (val step = _state.value.sheet?.step) {
            is StoreStep.ConfirmInstall, StoreStep.ConfirmRemove -> show(StoreStep.Details)
            is StoreStep.ConfirmOther -> stopped()
            is StoreStep.ConfirmStop -> show(StoreStep.Working(step.job))
            is StoreStep.Several -> backSeveral(step)
            is StoreStep.Working -> {
                hidden = _state.value.sheet
                close()
            }
            else -> {
                asking?.cancel()
                close()
            }
        }
    }

    private fun close() {
        answered()
        _state.update { it.copy(sheet = null) }
    }

    private fun answered() {
        val titleId = telling ?: return
        telling = null
        told += titleId
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable + io) { store.told(titleId) } } // the page may close with its sheet
    }

    // --- An app on several consoles ---

    private fun several() = _state.value.sheet?.step as? StoreStep.Several
    private fun several(change: (StoreStep.Several) -> StoreStep.Several) =
        _state.update { s -> (s.sheet?.step as? StoreStep.Several)?.let { s.copy(sheet = s.sheet.copy(step = change(it))) } ?: s }

    /** What the page's line says of an app asked for on several consoles, when one of them is not this one: that of this console's job ([here]), which has the line first, or the one that asks. */
    private fun line(here: StoreJob.Running?): List<SeveralRow> {
        val apps = jobs.all().filter { it.several && it !is StoreJob.Cancelled }.groupBy { it.titleId }.values.filter { app -> app.any { !isHere(it) } }
        val first = if (here != null) apps.firstOrNull { here.several && it[0].titleId == here.titleId } else apps.firstOrNull { app -> app.any { it is StoreJob.Asks } } ?: apps.firstOrNull()
        return first.orEmpty().map { it.row() }
            .sortedBy { one -> when (one.job) { is StoreJob.Asks -> 0; is StoreJob.Failed -> 1; is StoreJob.Running -> if (one.waits) 3 else 2; else -> 4 } }
    }

    private fun StoreJob.row() = SeveralRow(console, job = this, waits = jobs.waiting.value.any { it === this })

    /** The page of several consoles with the jobs, and this console's list, as they are now. */
    private fun StoreUiState.followed(): StoreUiState {
        val step = sheet?.step as? StoreStep.Several ?: return this
        val all = jobs.all().filter { it.titleId == step.titleId }
        val rows = step.rows.map { one ->
            val job = all.lastOrNull { it.console.id == one.console.id }
            val there = if (one.console.id == store.console.id) one.copy(app = sheet.row.takeIf { !reading || lost }, replaces = replacesPackages, silent = silent != null) else one
            there.copy(job = job, waits = job?.row()?.waits == true)
        }.filter { sheet.row != null || it.job != null } // with no list there is no app to look for: what was told goes, and the page with the last one
        if (rows.isEmpty()) return copy(sheet = null)
        val now = step.copy(rows = rows, chosen = step.chosen.filterTo(HashSet()) { id -> rows.any { it.console.id == id && it.source != null } })
        // A question about what is no longer so goes. That to stop one that is past it stays while there are others to stop.
        val going = rows.filter { it.job is StoreJob.Running }
        val over = now.over.takeUnless { it is StoreStep.Several.Stop && going.none { one -> one.console.id == it.console.id && (going.size > 1 || (one.job as StoreJob.Running).canBeStopped) } || it == StoreStep.Several.Install && now.chosen.isEmpty() }
        return copy(sheet = sheet.copy(step = now.copy(over = over)))
    }

    override fun openSeveral() { _state.value.sheet?.row?.let { openSeveral(it.titleId, it.name, it) } }

    /** [row] null: this console's list is not there, and only what was asked for before is shown. */
    private fun openSeveral(titleId: String, name: String, row: StoreRow?) {
        val asked = jobs.all().filter { it.titleId == titleId }.map { it.console }
        val rows = (if (row == null) asked else saved() + asked).distinctBy { it.id }.map { SeveralRow(it) }
        _state.update { it.copy(sheet = StoreSheet(row, StoreStep.Several(name, titleId, rows), it.sheet?.description)).followed() }
        forgetStopped()
        look()
    }

    /** As the person asked: there is nothing to say of it, and it can be chosen again. */
    private fun forgetStopped() { several()?.rows?.mapNotNull { it.job as? StoreJob.Cancelled }?.forEach(::tell) }

    /** The consoles not looked at yet, one after another and each once, until the page closes. This one's own list says it of it; one at work is looked at when its job ends, which comes here again. */
    private fun look() {
        val row = _state.value.sheet?.row
        if (looking?.isActive == true || several() == null || row == null) return
        val before = looking
        looking = viewModelScope.launch {
            before?.join() // closed and opened again, one may still be read
            while (true) {
                val one = several()?.rows.orEmpty().firstOrNull { it.unseen && it.console.id != store.console.id && it.console.id != (jobs.state.value as? StoreJob.Running)?.console?.id } ?: return@launch
                val seen = async { seen(one.console, row) }
                jobs.reads(one.console, seen)
                seen.await().let { now -> several { step -> step.copy(rows = step.rows.map { if (it.console.id == now.console.id) now else it }) } }
                _state.update { it.followed() }
            }
        }
    }

    private suspend fun seen(one: Console, row: StoreRow): SeveralRow {
        val listed = storeRows(row.sources.mapNotNull { it.folder }, row.sources.mapNotNull { it.pkg }, null, one.isPs5).single()
        if (listed.sources.none { it.installable }) return SeveralRow(one, listed) // whatever it has: it is not asked
        if ((jobs.state.value as? StoreJob.Running)?.console?.id == one.id) return SeveralRow(one) // it began just now: the others do not wait for its end
        fun known() = saved().firstOrNull { it.id == one.id } ?: one
        val there = storeOf(known()) ?: return SeveralRow(one, why = if (known().state == ConsoleState.Ready) R.string.hbstore_several_locked else R.string.hbstore_several_off)
        if (there.unlock.ftpSilent) return SeveralRow(one, why = R.string.console_ftp_silent)
        stores[one.id] = there
        return try {
            SeveralRow(one, withContext(io) { there.look(row) }, replaces = there.replacesPackages, silent = there.silent != null)
        } catch (e: StoreException) {
            SeveralRow(one, why = if (e.failure == StoreFailure.ConsoleLost) R.string.hbstore_several_off else e.failure.message)
        }
    }

    override fun choose(console: Console) {
        val step = several()?.takeIf { it.over == null } ?: return
        val one = step.rows.firstOrNull { it.console.id == console.id } ?: return
        when (val job = one.job) {
            null -> if (one.source != null) several { it.copy(chosen = if (console.id in it.chosen) it.chosen - console.id else it.chosen + console.id) }
            is StoreJob.Running -> if (one.waits && !job.withOthers) jobs.stop(step.titleId, console) else if (job.withOthers || job.canBeStopped) several { it.copy(over = StoreStep.Several.Stop(console)) }
            else -> several { it.copy(over = StoreStep.Several.End(job)) }
        }
    }

    override fun askSeveral() = several { if (it.chosen.isEmpty()) it else it.copy(over = StoreStep.Several.Install) }

    private fun agreeSeveral(step: StoreStep.Several) {
        several { it.copy(chosen = if (step.over == StoreStep.Several.Install) emptySet() else it.chosen, over = null) }
        when (val over = step.over) {
            StoreStep.Several.Install -> step.picked.forEach { one ->
                val there = if (one.console.id == store.console.id) store else stores.getValue(one.console.id)
                val source = one.source!!
                val agreed = one.app!!.agreed(source)
                jobs.queue(StoreJob.Running(there.console, step.name, titleId = step.titleId, several = true)) { there.install(source, agreed, lists = store, several = true) }
            }
            is StoreStep.Several.Stop -> {
                jobs.stop(step.titleId)
                step.rows.forEach { if ((it.job as? StoreJob.Running)?.stoppable == true) jobs.stop(step.titleId, it.console) } // one begun alone is on the page too; a removal is not what was asked about
            }
            is StoreStep.Several.End -> (over.job as? StoreJob.Asks)?.takeIf(jobs::took)?.let { jobs.queue(StoreJob.Running(it.console, it.name, it.stage, titleId = it.titleId, several = it.several), it.goOn) }
            null -> Unit
        }
    }

    private fun backSeveral(step: StoreStep.Several) {
        if (step.over != null) {
            several { it.copy(over = null) }
            (step.over as? StoreStep.Several.End)?.let { tell(it.job) }
            return
        }
        looking?.cancel()
        // The app's own sheet, unless something of it goes on or ended: that is the list's to show.
        val from = _state.value.run { sheet?.takeIf { it.row != null && here == null && !lost && step.rows.all { one -> one.job == null } } }
        if (_state.value.here != null && hidden == null) hidden = _state.value.sheet?.copy(step = StoreStep.Details)
        _state.update { it.copy(sheet = from?.copy(step = StoreStep.Details)) }
        step.rows.mapNotNull { it.job }.filter { it is StoreJob.Done && !it.hasMore }.forEach(::tell) // their rows said it all
    }

    /** The person knows how [end] went: it is said nowhere else, and that console is looked at again. */
    private fun tell(end: StoreJob) {
        if (!jobs.took(end)) return
        val gone = (end as? StoreJob.Failed)?.takeIf { it.error.oldRemoved }?.titleId
        if (isHere(end)) {
            telling = gone ?: telling
            answered()
            read(asks = true)
        } else if (gone != null) {
            stores[end.console.id]?.let { there -> viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable + io) { there.told(gone) } } }
        }
        several { step -> step.copy(rows = step.rows.map { if (it.console.id == end.console.id) SeveralRow(it.console) else it }) }
        _state.update { it.followed() }
        look()
    }

    private companion object {
        /** The app or tool may be out of its place, or not whole there, and only the error says so. */
        val CUT = setOf(StoreFailure.UpdateCut, StoreFailure.AppNotWhole, StoreFailure.RemovalCut, StoreFailure.ToolCut)

        /** The console is not as the list shows it. */
        val LIST_IS_OLD = CUT + setOf(StoreFailure.AppChanged, StoreFailure.AlreadyInstalled, StoreFailure.NewerInstalled, StoreFailure.NotSameVersion)
        val INSTALLER_SILENT = setOf(StoreFailure.RpiClosed, StoreFailure.NexhenSilent, StoreFailure.DpiOff, StoreFailure.OnionhenSilent, StoreFailure.OnionhenPage, StoreFailure.ProsperoSilent,
            StoreFailure.NoInstallerPs4, StoreFailure.NoInstallerPs5)
    }
}
