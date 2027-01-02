// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.store

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import io.github.nosferatuzodd7.orbislinktv.ui.trophies.decodePicture
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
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

    init {
        viewModelScope.launch {
            merge(jobs.state, jobs.waiting, _state.map { it.sheet?.step }.distinctUntilChanged().filter { it == null || it is StoreStep.Details }).collect {
                // A failure is looked into before it is taken, and the job is shown as it was until then: a page closed meanwhile leaves it to be said, and no other job is asked for here.
                val lost = !_state.value.sheet?.step.holds() && jobs.waiting.value.none(::isHere) && jobs.ended(store.console) is StoreJob.Failed && lost()
                // As they are now, not as they came: one given up meanwhile must not come back. In this order, as one that begins is for a moment in both.
                val waiting = jobs.waiting.value.firstOrNull(::isHere)
                val running = jobs.state.value as? StoreJob.Running
                val here = running?.takeIf(::isHere) ?: waiting
                _state.update { it.copy(elsewhere = running?.takeUnless(::isHere), here = here, waits = here != null && here === waiting) }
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
    private fun StoreStep?.holds() = this is StoreStep.ConfirmOther || this is StoreStep.Done || this is StoreStep.Failed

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
            _state.update { s -> s.copy(error = null, reading = true, contents = s.contents?.takeIf { it.rows.isNotEmpty() }) }
            if (asks && store.silent != null && lost()) return@launch
            try {
                val contents = withContext(io) { store.refresh() }
                _state.update { s ->
                    s.copy(contents = contents, reading = false, sheet = s.sheet?.let { sheet -> sheet.copy(row = contents.rows.firstOrNull { it.titleId == sheet.row?.titleId } ?: sheet.row) })
                }
                // One told while this was being read is still among them.
                contents.cut.firstOrNull { it !in told }?.takeIf { _state.value.sheet == null }?.let { cut ->
                    telling = cut
                    show(StoreStep.Failed(contents.rows.firstOrNull { it.titleId == cut }?.name ?: cut, StoreException(StoreFailure.ReplaceCut), canRetry = false))
                }
                if (counting?.isActive != true) counting = viewModelScope.launch { store.count(contents) }
            } catch (e: StoreException) {
                if (!lost()) _state.update { it.copy(error = said(e), reading = false) }
            }
        }.also { jobs.reads(store.console, it) }
    }

    private suspend fun lost(): Boolean {
        val now = stillOffered()
        now?.let { store.unlock = it }
        // How a job ended may be said nowhere else: it stays until the user closes it.
        _state.update { if (now != null) it.asProbed() else it.copy(lost = true, sheet = it.sheet?.takeIf { s -> s.step is StoreStep.Done || s.step is StoreStep.Failed }) }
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
        if (hidden != null) return
        val asked = _state.value.sheet?.step is StoreStep.ConfirmStop && job.canBeStopped
        show(if (asked) StoreStep.ConfirmStop(job) else StoreStep.Working(job))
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
        _state.update { it.copy(sheet = StoreSheet(row, description = row.description.takeIf { folder == null })) }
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

    override fun openJob() { showRunning() }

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
        _state.value.sheet?.row?.repairable?.let { app -> start(app.name, Stage.Looking) { store.repair(app) } }
    }

    override fun askRemove() = show(StoreStep.ConfirmRemove)

    override fun confirm() {
        val sheet = _state.value.sheet ?: return
        when (val step = sheet.step) {
            is StoreStep.ConfirmInstall -> {
                // What the question said.
                val agreed = if (step.source.pkg != null) step.source.newer else sheet.row?.mayReplaceAnother(step.source) == true
                start(step.source.folder?.name ?: step.source.pkg!!.name) { store.install(step.source, agreed) }
            }
            StoreStep.ConfirmRemove -> sheet.row?.let { row -> start(row.name, Stage.Removing) { store.remove(row) } }
            is StoreStep.ConfirmTool -> toolStep(step.offer.tool) {
                withContext(io) { foreseen { tools.agree(step.offer) } }
                start(step.offer.tool.label) { store.putTool(tools, step.offer) }
            }
            is StoreStep.ConfirmOther -> start(step.job.name, step.job.stage, step.job.goOn)
            is StoreStep.ConfirmStop -> jobs.cancel(store.console)
            else -> Unit
        }
    }

    private fun start(name: String, stage: Stage = Stage.Checking, job: () -> Boolean) {
        if (_state.value.sheet?.step is StoreStep.Working) return // a second press, before the first one was drawn
        again = { start(name, stage, job) }
        val begins = StoreJob.Running(store.console, name, stage)
        _state.update { it.copy(here = begins, waits = true) }
        show(StoreStep.Working(begins))
        jobs.queue(begins, job)
    }

    override fun stop() {
        val job = (_state.value.sheet?.step as? StoreStep.Working)?.job ?: return
        if (jobs.giveUp(store.console)) stopped() else if (job.canBeStopped) show(StoreStep.ConfirmStop(job))
    }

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

    private companion object {
        /** The app or tool may be out of its place, or not whole there, and only the error says so. */
        val CUT = setOf(StoreFailure.UpdateCut, StoreFailure.AppNotWhole, StoreFailure.RemovalCut, StoreFailure.ToolCut)

        /** The console is not as the list shows it. */
        val LIST_IS_OLD = CUT + setOf(StoreFailure.AppChanged, StoreFailure.AlreadyInstalled, StoreFailure.NewerInstalled, StoreFailure.NotSameVersion)
        val INSTALLER_SILENT = setOf(StoreFailure.RpiClosed, StoreFailure.NexhenSilent, StoreFailure.DpiOff, StoreFailure.OnionhenSilent, StoreFailure.NoInstallerPs4, StoreFailure.NoInstallerPs5)
    }
}
