package io.github.nosferatuzodd7.orbislinktv.ui.nova

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.nova.DiskSpace
import io.github.nosferatuzodd7.orbislinktv.nova.NovaClient
import io.github.nosferatuzodd7.orbislinktv.nova.NovaCredentialStore
import io.github.nosferatuzodd7.orbislinktv.nova.NovaErrorCode
import io.github.nosferatuzodd7.orbislinktv.nova.NovaEvent
import io.github.nosferatuzodd7.orbislinktv.nova.NovaException
import io.github.nosferatuzodd7.orbislinktv.nova.NovaState
import io.github.nosferatuzodd7.orbislinktv.nova.Scope
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaChoiceStore
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaChoices
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaFunction
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaJob
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelFacts
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelView
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetup
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetupFailure
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaStage
import io.github.nosferatuzodd7.orbislinktv.novasetup.novaPanelView
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfigChoice
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaSetting
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Where the NOVA page is: what it shows and which control has the focus. */
enum class NovaStep { Connecting, Unpaired, EnterCode, Ready, Failed }

/** What the Bridge reports (PROTOCOL.md §6): null when this pairing may not read it or the Bridge does not send it. */
data class NovaStatus(
    val firmware: String? = null,
    val platform: String? = null,
    val bridgeVersion: String? = null,
    val provider: String? = null,
    val health: String? = null,
    val uptimeMs: Long? = null,
    val connections: Int? = null,
)

/** One line of the events list: the time part of the event's timestamp, its name, and a short detail when it has one. */
data class NovaEventLine(val time: String, val name: String, val detail: String)

/** The page's one sentence: [arg] is a version or a number of seconds. [stays]: still true once logged in. */
data class NovaNote(@param:StringRes val text: Int, val arg: Any = "", val error: Boolean = true, val stays: Boolean = false)

/** One of the console's disks. [space] null: absent when [read], else it could not be read. */
data class NovaDisk(val name: String, val space: DiskSpace?, val read: Boolean = true)

/** The code being asked for: whether the console shows it on its screen, when it stops being good (System.nanoTime's clock, in ms; null when the console did not say) and the tries left. */
data class NovaCode(val onScreen: Boolean = true, val endsAt: Long? = null, val triesLeft: Int = 3)

/** All the page shows. [panel] is its state, the one thing to do next and "or reconnect". */
data class NovaUiState(
    val step: NovaStep = NovaStep.Connecting,
    val note: NovaNote? = null,
    val status: NovaStatus = NovaStatus(),
    val events: List<NovaEventLine> = emptyList(),
    /** While [step] is EnterCode. */
    val code: NovaCode = NovaCode(),
    internal val facts: NovaPanelFacts = NovaPanelFacts(),
    /** The page itself is asking the console something. */
    internal val acting: Boolean = false,
    /** What the job on the console is at; null while none runs. */
    val stage: NovaStage? = null,
    val cancellable: Boolean = false,
    /** Cancelled, and only the step under way still has to end: nothing on the console is touched. */
    val cancelling: Boolean = false,
    /** Opened to send NOVA, and the one question before the first time on this console is not answered yet. */
    val confirms: Boolean = false,
    /** NOVA's settings on the console are not the ones last saved: which ones stay is asked ([NovaEvents.answer]). */
    val settingsDiffer: Boolean = false,
    /** What this TV's pairing may do. */
    val granted: Set<Scope> = emptySet(),
    val choices: NovaChoices = NovaChoices(),
    /** As the NOVA that runs says; null while not logged in. */
    val space: NovaFunction? = null,
    val notices: NovaFunction? = null,
    val disks: List<NovaDisk> = emptyList(),
    /** How many times the console has answered with them: equal numbers are an answer too. */
    val readings: Int = 0,
    /** What came of the test notice. */
    val noticeNote: NovaNote? = null,
) {
    val busy get() = acting || stage != null

    /** The NOVA that runs, as it says ("0.1.0-dev.3"); [NovaPanelView.upToDev2] tells one that does not. */
    val running get() = facts.running ?: facts.runningBase
    val newest get() = facts.newest

    /** Its switch: as chosen here, else as the console has it. */
    val spaceOn get() = choices.diskSpace ?: (space?.runs == true)

    /** Paired without the notices' permission, though they are on here and may be on there. */
    private val lacksPermission get() = facts.paired && choices.notices && Scope.NOTIFY_CONSOLE !in granted && (!facts.session || notices?.runs == true)

    val panel: NovaPanelView get() = novaPanelView(facts.copy(busy = busy, needsPermission = lacksPermission))
}

/**
 * The NOVA page of one console: logs in to the NOVA that runs (once each time one answers, never again by itself after
 * a refusal), pairs with it by the code on the console's screen, and has [setup] send one when none runs. The credential
 * goes to the store only, through [client]. The free space is the only thing asked for on a timer, and only while the
 * page is shown. [send]: opened by the press that sends NOVA, once it was looked for and none is there.
 */
class NovaViewModel(
    private val client: NovaClient,
    private val store: NovaCredentialStore,
    private val console: Console,
    private val setup: NovaSetup,
    private val choiceStore: NovaChoiceStore,
    // The credential store reads a file and the Keystore: off the main thread.
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    send: Boolean = false,
) : ViewModel(), NovaEvents {
    private val _state = MutableStateFlow(NovaUiState(choices = choiceStore.load(console.id)))
    val state: StateFlow<NovaUiState> = _state.asStateFlow()

    // One conversation with the console at a time: an action waits for the free space's own login to end.
    private val talking = Mutex()
    private val type = NovaSetup.typeOf(console)
    private var watching: Job? = null
    @Volatile private var codeTime: Job? = null
    @Volatile private var action: Job? = null
    @Volatile private var loggedInAt = 0L
    @Volatile private var again = false

    // Turned on here and sent to the console's settings since: once each time it is chosen.
    @Volatile private var written = emptySet<NovaSetting>()
    @Volatile private var writeFailed = false

    // The job that just ended, to be begun again with an answer about the settings.
    @Volatile private var begin: (NovaConfigChoice) -> Unit = {}

    init {
        // What an earlier press came to gives way to this one, unless its NOVA may run: the page says that, and sends nothing.
        val last = setup.job.value as? NovaJob.Ended
        val sends = send && last?.failure?.failure !in MAY_RUN
        if (sends) last?.let(setup::dismiss)
        val begun = setup.job.value != null
        viewModelScope.launch { client.events.collect(::add) }
        viewModelScope.launch { client.state.collect(::lost) }
        viewModelScope.launch { setup.job.collect(::follow) }
        // One from before ends in a look and a login of its own, also one that has ended: a second look would wipe what it says.
        if (!begun) {
            open()
            if (sends) viewModelScope.launch {
                action?.join()
                sendAsked()
            }
        }
        viewModelScope.launch { _state.collect { if (!it.busy && it.step != NovaStep.Connecting) setup.seen(console, it.facts.answers || it.facts.full) } }
        lookForNewest(again = false)
    }

    /** Looks again: for a NOVA on the console, and for a newer one on GitHub. */
    override fun start() {
        if (_state.value.busy) return // GitHub counts what it is asked
        if (writeFailed) written = emptySet() // its error says to try again: this is how
        open()
        lookForNewest(again = true)
    }

    /** Whether the page is on the screen. Back on it, a NOVA that came back meanwhile is logged in to. */
    fun shown(on: Boolean) {
        watching?.cancel()
        if (!on) return
        with(_state.value) { if (!busy && step != NovaStep.EnterCode && facts.paired && !facts.session && !facts.failed) open() }
        watching = viewModelScope.launch { watchDisks() }
    }

    // --- Putting NOVA on the console ---

    /** The press that opened the page, after the look: nothing goes beside a NOVA that runs, or that is there and does not say. */
    private fun sendAsked() {
        val s = _state.value
        if (s.facts.answers || s.facts.full || s.facts.failed || s.running != null) return // a version: one said hello just now
        if (s.choices.lanAccepted) connect() else _state.update { it.copy(confirms = true) }
    }

    /** Connect, Update and Install: the newest NOVA. [lanAccepted], also of [reconnect]: the user said yes, now, to the question of the first time. */
    override fun connect(lanAccepted: Boolean) {
        if (lanAccepted) choose { it.copy(lanAccepted = true) }
        if (!_state.value.confirms) return start(::sendNewest)
        _state.update { it.copy(confirms = false) }
        viewModelScope.launch {
            action?.join() // a page that was still looking for a NOVA
            start(::sendNewest)
        }
    }

    override fun reconnect(lanAccepted: Boolean) {
        if (lanAccepted) choose { it.copy(lanAccepted = true) }
        start(::sendKept)
    }

    // With the switches as they are when it begins, also with the answer to a question of an earlier try.
    private fun sendNewest(choice: NovaConfigChoice) {
        with(_state.value) { setup.connect(console, choices.lanAccepted, choices.waiting, choices.notices && Scope.NOTIFY_CONSOLE !in granted, choice) }
    }

    private fun sendKept(choice: NovaConfigChoice) {
        with(_state.value.choices) { setup.reconnect(console, lanAccepted, waiting, choice) }
    }

    private fun start(job: (NovaConfigChoice) -> Unit) {
        if (!_state.value.busy) job(NovaConfigChoice.Ask)
    }

    override fun answer(choice: NovaConfigChoice) {
        if (!_state.value.settingsDiffer) return
        _state.update { it.copy(settingsDiffer = false) }
        if (choice != NovaConfigChoice.Ask) viewModelScope.launch {
            action?.join() // a page that was still looking for a NOVA
            begin(choice)
        }
    }

    override fun decline() = _state.update { it.copy(confirms = false) }

    override fun cancel() = setup.cancel()

    private fun follow(job: NovaJob?) {
        when (job) {
            null -> Unit
            is NovaJob.Running -> _state.update { it.copy(stage = job.stage, cancellable = job.cancellable, cancelling = job.cancelling, note = null, noticeNote = null) }
            is NovaJob.Ended -> {
                setup.dismiss(job)
                ended(job)
            }
        }
    }

    private fun ended(job: NovaJob.Ended) {
        // Not asked for switches turned off again meanwhile: the answer would have nothing to write.
        val failure = job.failure?.failure?.takeUnless { it == NovaSetupFailure.SettingsDiffer && job.settingsOnly && _state.value.choices.waiting.isEmpty() }
        begin = if (job.settingsOnly) ::writeWaiting else if (job.reconnect) ::sendKept else ::sendNewest
        val unopened = _state.value.step == NovaStep.Connecting // opened while the job ran, it has not looked for a NOVA
        _state.update { it.copy(stage = null, cancellable = false, cancelling = false, settingsDiffer = failure == NovaSetupFailure.SettingsDiffer) }
        when {
            job.settingsOnly -> {
                writeFailed = failure != null
                if (failure == NovaSetupFailure.SettingsDiffer) written = _state.value.choices.waiting // its answer is for them all
                val waits = _state.value.choices.waiting.isNotEmpty() // else turned off again meanwhile
                val note = failure?.let { NovaNote(it.message, stays = true) }
                    ?: NovaNote(if (job.wrote) R.string.nova_settings_saved else R.string.nova_settings_already, error = false, stays = true).takeIf { waits }
                if (unopened) return open(note)
                _state.update { it.copy(note = note) }
                writeChoices()
            }
            // Not failures: questions.
            failure == NovaSetupFailure.LanNotConfirmed || failure == NovaSetupFailure.SettingsDiffer ->
                if (unopened) open(NovaNote(failure.message)) else _state.update { it.copy(note = NovaNote(failure.message)) }
            else -> open(
                note = when {
                    failure != null -> NovaNote(failure.message, error = failure != NovaSetupFailure.Cancelled, stays = failure in HOLDS_AFTER_LOGIN)
                    job.kept != null -> NovaNote(R.string.nova_connected_kept, job.kept, error = false, stays = true)
                    else -> NovaNote(R.string.nova_connected, error = false, stays = true)
                },
                failed = failure != null && failure != NovaSetupFailure.Cancelled,
            )
        }
    }

    // --- Pairing and logging in ---

    /** Pairs with the NOVA that runs: it shows a code on the console's screen, or its loader did. */
    override fun pair() = run {
        codeTime?.cancel()
        // Logged in, or given up before: a pairing begins on a fresh connection.
        if (client.state.value != NovaState.Connected) {
            _state.update { it.copy(facts = it.facts.copy(session = false)) }
            connected()
        }
        val scopes = if (_state.value.choices.notices) NovaSetup.NOTICE_SCOPES else emptyList()
        val begun = try {
            client.beginPairing(scopes)
        } catch (e: NovaException) {
            if (e.code in SILENT) {
                client.disconnect() // a console that restarted does not close it: the next try opens another
                throw e
            }
            return@run giveUp(
                when (e.code) {
                    // Before PROTOCOL.md §10.7 a NOVA gave a code only on the connection that loaded it.
                    NovaErrorCode.CAPABILITY_UNAVAILABLE -> NovaNote(R.string.nova_pair_no_screen, stays = true)
                    NovaErrorCode.RATE_LIMITED -> NovaNote(R.string.nova_pair_too_many_codes, e.seconds(), stays = true)
                    NovaErrorCode.CONFLICT -> NovaNote(R.string.nova_pair_conflict, e.seconds(), stays = true)
                    else -> NovaNote(R.string.nova_error_other, stays = true)
                },
            )
        }
        val note = NovaNote(R.string.nova_pair_code_elsewhere, error = false).takeUnless { begun.codeOnScreen }
        val time = begun.expiresInMs.coerceAtMost(3_600_000).takeIf { it > 0 }
        _state.update { it.copy(step = NovaStep.EnterCode, note = note, code = NovaCode(begun.codeOnScreen, time?.let { ms -> now() + ms }, CODE_TRIES)) }
        codeTime = time?.let { viewModelScope.launch { delay(it); late() } }
    }

    /** Nobody typed the code in its time. One sent at the last moment gets the console's own answer. */
    private fun late() {
        if (_state.value.step == NovaStep.EnterCode) run { giveUp(NovaNote(R.string.nova_error_expired, stays = true)) }
    }

    override fun submitCode(code: String) = run {
        // The console closed it meanwhile, and the pairing went with it.
        if (client.state.value !is NovaState.Pairing) throw NovaException(NovaErrorCode.TRANSPORT_ERROR, "the connection closed")
        try {
            client.completePairing(code)
        } catch (e: NovaException) {
            // A wrong code (or not 6 digits), or one typed too soon: again. The third wrong one ends it on the console.
            val left = _state.value.code.triesLeft - if (e.code == NovaErrorCode.UNAUTHENTICATED) 1 else 0
            if (left == 0) return@run giveUp(NovaNote(R.string.nova_pair_three_wrong, stays = true))
            _state.update { it.copy(code = it.code.copy(triesLeft = left)) }
            return@run when (e.code) {
                NovaErrorCode.UNAUTHENTICATED, NovaErrorCode.INVALID_REQUEST -> _state.update { it.copy(note = NovaNote(R.string.nova_error_wrong_code)) }
                NovaErrorCode.RATE_LIMITED -> _state.update { it.copy(note = NovaNote(R.string.nova_pair_wait, e.seconds())) }
                NovaErrorCode.NOT_FOUND -> giveUp(NovaNote(R.string.nova_error_expired, stays = true))
                else -> throw e
            }
        }
        val granted = store.load()?.grantedScopes.orEmpty()
        val refused = _state.value.choices.notices && Scope.NOTIFY_CONSOLE !in granted
        _state.update { it.copy(granted = granted, facts = it.facts.copy(paired = true, failed = false, refused = false), note = NovaNote(R.string.nova_pair_no_permission, stays = true).takeIf { refused }) }
        login()
    }

    /** Leaves the code, also one the console has not answered yet: the pairing there was goes on working. */
    override fun cancelPairing() {
        viewModelScope.launch {
            if (_state.value.step == NovaStep.EnterCode) action?.cancelAndJoin() // one it did take is kept by then, and used
            open()
        }
    }

    /** No pairing came of it: back to the one there was, if the console still takes it. */
    private suspend fun giveUp(note: NovaNote) {
        _state.update { it.copy(step = NovaStep.Unpaired, note = note) }
        if (with(_state.value.facts) { paired && !refused }) login()
    }

    /** Forgets NOVA on this TV only; nothing on the console changes. After what is under way, which may have begun by itself since it was asked. */
    override fun forget() {
        viewModelScope.launch {
            do state.first { !it.busy } while (!begin(null) { forgotten() })
        }
    }

    private fun forgotten() {
        _state.update { it.copy(facts = it.facts.copy(session = false)) }
        client.disconnect()
        store.clear()
        choose { NovaChoices() }
        _state.update {
            NovaUiState(if (it.facts.answers) NovaStep.Unpaired else NovaStep.Failed, NovaNote(R.string.nova_forgotten, error = false), acting = true, facts = NovaPanelFacts(answers = it.facts.answers, running = it.facts.running, runningBase = it.facts.runningBase, kept = it.facts.kept, newest = it.facts.newest))
        }
    }

    /** Looks for a NOVA on the console, and logs in when this TV is paired with it. [note] and [failed] are what came before. */
    private fun open(note: NovaNote? = null, failed: Boolean = false) = run(NovaStep.Connecting) {
        again = false
        _state.update { it.copy(note = note, noticeNote = null, facts = it.facts.copy(answers = false, session = false, failed = failed, refused = false, full = false, unsure = false)) }
        talk()
    }

    private suspend fun talk() {
        val pairing = store.load()
        val kept = type?.let(setup.releases::keptTag)
        _state.update { it.copy(granted = pairing?.grantedScopes.orEmpty(), facts = it.facts.copy(paired = pairing != null, kept = kept)) }
        val hello = connected()
        _state.update { it.copy(facts = it.facts.copy(answers = true, full = false, running = hello.bridgeRelease, runningBase = hello.bridgeVersion)) }
        if (pairing == null) _state.update { it.copy(step = NovaStep.Unpaired) } else login()
    }

    /** Neither another console's NOVA is shown as this one's, nor paired with in its place. */
    private suspend fun connected() =
        if (setup.isStill(console, false)) client.connect() else throw NovaException(NovaErrorCode.TRANSPORT_ERROR, "another console has its address")

    private suspend fun login() {
        val ready = try {
            client.login().also {
                loggedInAt = now()
                client.subscribe(listOf("*"))
                readStatus()
            }
        } catch (e: NovaException) {
            // The console no longer accepts this TV (revoked, or paired again elsewhere): pair again.
            if (e.code == NovaErrorCode.UNAUTHENTICATED) return refused()
            throw e
        }
        val space = NovaFunction.of(ready.capabilities, NovaFunction.SPACE)
        val notices = NovaFunction.of(ready.capabilities, NovaFunction.NOTICES)
        choose { it.seen(space, notices) }
        _state.update {
            it.copy(
                step = NovaStep.Ready, note = it.note?.takeIf(NovaNote::stays), granted = ready.grantedScopes, space = space, notices = notices,
                facts = it.facts.copy(session = true, failed = false, refused = false),
            )
        }
        lost(client.state.value) // it may have ended before there was a session to lose
    }

    private fun refused() = _state.update {
        it.copy(step = NovaStep.Unpaired, note = NovaNote(R.string.nova_error_unpaired), space = null, notices = null, disks = emptyList(), facts = it.facts.copy(session = false, failed = true, refused = true))
    }

    /** A connection that ends while the page shows a live session: say so and offer to reconnect. */
    private fun lost(connection: NovaState) {
        if (!_state.value.facts.session) return
        val code = when (connection) {
            is NovaState.Failed -> connection.error.code
            NovaState.Disconnected -> NovaErrorCode.TRANSPORT_ERROR
            else -> return
        }
        // Its time was up, and NOVA is still there: in again, unless that is all it ever does.
        val over = code == NovaErrorCode.SESSION_EXPIRED && now() - loggedInAt >= 60_000
        if (code == NovaErrorCode.UNAUTHENTICATED) return refused()
        _state.update { it.copy(step = NovaStep.Failed, note = NovaNote(R.string.nova_error_unreachable), facts = it.facts.copy(answers = false, session = false)) }
        again = over
        if (over) open() // or, while it is at something, right after that
    }

    // --- NOVA's functions ---

    override fun setDiskSpace(on: Boolean) = turn(NovaSetting.DiskSpace, on)

    /** The console's own notices from this app; on, this TV's pairing needs their permission too ([NovaUiState.panel] says so). */
    override fun setNotices(on: Boolean) = turn(NovaSetting.Notices, on)

    private fun turn(setting: NovaSetting, on: Boolean) {
        written -= setting
        choose { it.with(setting, on, if (setting == NovaSetting.DiskSpace) _state.value.space else _state.value.notices) }
        if (setting == NovaSetting.DiskSpace && !on) _state.update { it.copy(disks = emptyList()) }
        _state.update { it.copy(noticeNote = null) }
        writeChoices()
    }

    private fun choose(change: (NovaChoices) -> NovaChoices) {
        _state.update { it.copy(choices = change(it.choices)) }
        choiceStore.save(console.id, _state.value.choices)
    }

    /** What was turned on goes to the console's settings while a NOVA answers there; else with the next Connect or Reconnect. */
    private fun writeChoices() {
        val s = _state.value
        if (!s.busy && s.facts.answers && (s.choices.waiting - written).isNotEmpty()) writeWaiting(NovaConfigChoice.Ask)
    }

    private fun writeWaiting(choice: NovaConfigChoice) {
        val waiting = _state.value.choices.waiting
        if (setup.turnOn(console, waiting, choice)) written = waiting
    }

    /** [text]: the fixed sentence of a test, in the app's language. */
    override fun sendTestNotice(text: String) = run {
        _state.update { it.copy(noticeNote = null) }
        val note = try {
            client.sendNotice(text)
            NovaNote(R.string.nova_notice_sent, error = false)
        } catch (e: NovaException) {
            if (e.code == NovaErrorCode.RATE_LIMITED) NovaNote(R.string.nova_notice_wait, e.seconds()) else NovaNote(R.string.nova_notice_failed)
        }
        _state.update { it.copy(noticeNote = note) }
    }

    /**
     * The free space every 5 s while the page is shown and the console has it on. When it is not answered the next try
     * comes later and later, up to a minute, and logs in again if the connection was lost; no number older than 15 s stays.
     */
    private suspend fun watchDisks() = coroutineScope {
        val readAt = ConcurrentHashMap<String, Long>()
        var next = 0L
        var failures = 0
        var reading: Job? = null
        var had = false // a session with it on: only such a one is worth looking for again
        while (true) {
            val time = now()
            _state.update { s -> if (s.disks.any { it.stale(readAt, time) }) s.copy(disks = s.disks.map { if (it.stale(readAt, time)) it.copy(space = null, read = false) else it }) else s }
            val s = _state.value
            if (s.facts.session) had = s.space == NovaFunction.Ready && s.spaceOn
            if (!had || !s.facts.paired || s.facts.failed || !s.spaceOn) next = 0
            // The code's connection is the pairing's: a login on another would throw it away.
            else if (!s.busy && s.step != NovaStep.EnterCode && time >= next && reading?.isActive != true) reading = launch(io) {
                val failure = readDisks(readAt)
                failures = if (failure == null) 0 else failures + 1
                next = when {
                    failure == null -> time + DISKS_EVERY_MS // from its start: with a disk that is slow to fail, the others would grow too old
                    failure.code in SILENT -> now() + maxOf(minOf(DISKS_EVERY_MS shl minOf(failures - 1, 4), DISKS_LONGEST_MS), failure.retryAfterMs ?: 0)
                    else -> now() + maxOf(DISKS_LONGEST_MS, failure.retryAfterMs ?: 0) // a refusal is not taken back in seconds
                }
            }
            delay(DISKS_TICK_MS)
        }
    }

    private fun NovaDisk.stale(readAt: Map<String, Long>, time: Long) = space != null && time - (readAt[name] ?: 0) > DISKS_OLDEST_MS - DISKS_TICK_MS

    /** Null when the console answered, whatever each disk came to. Each is shown as it answers. */
    private suspend fun readDisks(readAt: MutableMap<String, Long>): NovaException? = talking.withLock {
        if (_state.value.step == NovaStep.EnterCode) return null // the pairing began while this waited for its turn
        try {
            if (!_state.value.facts.session) {
                talk()
                writeChoices()
            }
            if (!_state.value.facts.session) return null // refused: said, and not asked again
            val time = now()
            val answered = AtomicBoolean()
            val errors = coroutineScope {
                NovaClient.DISKS.map { name ->
                    async {
                        val answer = try {
                            Result.success(client.diskSpace(name)).also { readAt[name] = time }
                        } catch (e: NovaException) {
                            Result.failure(e)
                        }
                        show(name, answer, first = answer.isSuccess && answered.compareAndSet(false, true))
                        answer.exceptionOrNull() as NovaException?
                    }
                }.awaitAll().filterNotNull()
            }
            // The connection's end is every disk's; else one that fails is only its own, as long as another answers.
            errors.firstOrNull { it.code == NovaErrorCode.TRANSPORT_ERROR || it.code == NovaErrorCode.SESSION_EXPIRED }
                ?: errors.takeIf { !answered.get() }?.firstOrNull { it.code in SILENT || it.code in REFUSALS }
        } catch (e: NovaException) {
            _state.update { it.copy(facts = it.facts.copy(answers = it.facts.answers && it.facts.session, full = e.full)) }
            e
        }
    }

    /** What one disk came to, in its place among the others. [first]: the console's first answer of this reading. */
    private fun show(name: String, answer: Result<DiskSpace?>, first: Boolean) = _state.update { s ->
        // One failure is not worth a flicker: what it said stays for its 15 s. A USB place that is empty, or got no answer at all, is no news.
        val disk = if (answer.isFailure) s.disks.firstOrNull { it.name == name } ?: NovaDisk(name, null, read = false).takeUnless { "usb" in name && (answer.exceptionOrNull() as NovaException).code in SILENT }
        else NovaDisk(name, answer.getOrNull()).takeUnless { it.space == null && "usb" in name }
        s.copy(
            readings = s.readings + if (first) 1 else 0,
            disks = if (!s.spaceOn) emptyList() else (s.disks.filter { it.name != name } + listOfNotNull(disk)).sortedBy { NovaClient.DISKS.indexOf(it.name) },
        )
    }

    /** What the Details say of the console, as it is now: they are being opened. */
    override fun readDetails() {
        if (!_state.value.facts.session) return
        viewModelScope.launch(io) {
            try {
                readStatus()
            } catch (_: NovaException) {
                // The connection ended, and [lost] says so.
            }
        }
    }

    // --- Shared ---

    private fun lookForNewest(again: Boolean) {
        if (type == null) return
        viewModelScope.launch(io) {
            val tag = setup.releases.newestTag(type, again)
            _state.update { it.copy(facts = it.facts.copy(newest = tag)) }
        }
    }

    private suspend fun readStatus() {
        val info = read("system.getInfo")
        val status = read("system.getStatus")
        val health = read("system.getHealth")
        val provider = info?.optJSONObject("provider")
        _state.update {
            it.copy(
                status = NovaStatus(
                    firmware = info?.text("firmware"),
                    platform = info?.text("platform"),
                    bridgeVersion = info?.text("bridge_version") ?: client.serverHello()?.bridgeVersion,
                    provider = provider?.let { p -> listOfNotNull(p.text("name"), p.text("version")).joinToString(" ").ifEmpty { null } },
                    health = health?.text("status"),
                    uptimeMs = status?.takeIf { s -> s.has("uptime_ms") }?.optLong("uptime_ms"),
                    connections = status?.takeIf { s -> s.has("connections") }?.optInt("connections"),
                ),
            )
        }
    }

    // A field this pairing may not read, or this Bridge does not have, is left out rather than failing the page.
    private suspend fun read(method: String): JSONObject? = try {
        client.call(method)
    } catch (e: NovaException) {
        if (e.code == NovaErrorCode.SESSION_EXPIRED || e.code == NovaErrorCode.TRANSPORT_ERROR || e.code == NovaErrorCode.UNAUTHENTICATED) throw e
        null
    }

    private fun add(event: NovaEvent) {
        val p = event.payload
        val detail = p.text("message") ?: p.text("name") ?: p.text("title_id") ?: ""
        val line = NovaEventLine(event.ts.substringAfter('T').take(8), event.event, detail)
        _state.update { it.copy(events = (listOf(line) + it.events).take(MAX_EVENTS)) }
    }

    /** An action that ended without its answer. A connection refused or closed is no failure of the login: no NOVA is there. */
    private fun fail(e: NovaException) = _state.update {
        val silent = e.code == NovaErrorCode.TRANSPORT_ERROR
        val note = it.note?.takeIf { note -> note.error && it.facts.failed || note.text == NovaSetupFailure.Cancelled.message } ?: when {
            e.code == NovaErrorCode.UNSUPPORTED_VERSION -> NovaNote(R.string.nova_error_version)
            e.full -> NovaNote(R.string.nova_error_full, e.seconds())
            e.code in SILENT -> NovaNote(R.string.nova_error_unreachable)
            else -> NovaNote(R.string.nova_error_other)
        }
        val answers = it.facts.answers && !silent
        val unsure = !answers && (!silent || note.text == NovaSetupFailure.Occupied.message)
        it.copy(step = NovaStep.Failed, note = note, facts = it.facts.copy(answers = answers, unsure = unsure, session = false, failed = it.facts.failed || !silent, full = e.full))
    }

    // One action at a time; a NovaException ends it on the Failed step with what it means, which the page shows.
    private fun run(step: NovaStep? = null, block: suspend () -> Unit) { begin(step, block) }

    /** False, and nothing done, while the page is at something. */
    private fun begin(step: NovaStep?, block: suspend () -> Unit): Boolean {
        if (_state.value.busy) return false
        _state.update { it.copy(acting = true, note = null, step = step ?: it.step) }
        action = viewModelScope.launch(io) {
            try {
                talking.withLock { block() }
            } catch (e: NovaException) {
                fail(e)
            } catch (_: IOException) { // the credential store's: the disk or the Keystore
                _state.update { it.copy(step = NovaStep.Failed, note = NovaNote(NovaSetupFailure.NotStored.message)) }
            } finally {
                _state.update { it.copy(acting = false) }
            }
            if (again) open() else writeChoices()
        }
        return true
    }

    override fun onCleared() = client.disconnect()

    private companion object {
        const val MAX_EVENTS = 8

        // The console cancels a pairing after this many wrong codes (PROTOCOL.md §4.2).
        const val CODE_TRIES = 3
        const val DISKS_EVERY_MS = 5_000L
        const val DISKS_LONGEST_MS = 60_000L
        const val DISKS_OLDEST_MS = 15_000L
        const val DISKS_TICK_MS = 500L
        val SILENT = setOf(NovaErrorCode.TRANSPORT_ERROR, NovaErrorCode.DEADLINE_EXCEEDED, NovaErrorCode.SESSION_EXPIRED)
        val REFUSALS = setOf(NovaErrorCode.PERMISSION_DENIED, NovaErrorCode.RATE_LIMITED, NovaErrorCode.CAPABILITY_UNAVAILABLE, NovaErrorCode.CAPABILITY_UNSUPPORTED, NovaErrorCode.METHOD_NOT_FOUND)

        /** In these a NOVA runs, and what they say to do holds after a login with the pairing there was. */
        val HOLDS_AFTER_LOGIN = setOf(NovaSetupFailure.StillRunning, NovaSetupFailure.OldElf, NovaSetupFailure.NoCode, NovaSetupFailure.Pairing)

        /** The console took the file, and this TV does not see the NOVA, or another was there: a second one could go beside it. */
        val MAY_RUN = setOf(NovaSetupFailure.LanUnsure, NovaSetupFailure.WrongLoader, NovaSetupFailure.NotStartedPs5, NovaSetupFailure.RunsUnseen)

        /** One is there and has no connection left for this TV. */
        val NovaException.full get() = code == NovaErrorCode.TRANSPORT_ERROR && retryAfterMs != null

        fun NovaException.seconds() = maxOf(1, ((retryAfterMs ?: 0) + 999) / 1_000)

        fun JSONObject.text(key: String): String? = optString(key).takeIf { has(key) && !isNull(key) && it.isNotBlank() }?.take(64)
    }
}
