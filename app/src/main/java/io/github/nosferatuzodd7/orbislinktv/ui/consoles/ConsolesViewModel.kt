package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import io.github.nosferatuzodd7.orbislinktv.session.PreviewStore
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.AccountId
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.UnlockDetect
import io.github.nosferatuzodd7.orbislinktv.store.storeOffered
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RejectReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RegistrationException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnavailableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnreadableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccountStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.EndReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionError
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

enum class ConsolesError {
    DiscoveryFailed, InvalidAddress, NoAnswer,

    // Registration and wake-up.
    InvalidPin, InvalidAccountId, WrongPin, AccountNotRecognised, ConsoleInUse, ConsoleCrashed, VersionMismatch,
    NotReady, Rejected, NotRegistered, RemotePlayUnavailable, NeverWoke,

    // The credential store: unreadable offers "Forget all registrations", unavailable offers retry only.
    StoreUnreadable, StoreUnavailable,
}

/** The console opened from the list. */
data class SelectedConsole(
    val consoleId: String,
    /** Registering, waking or forgetting: further presses are ignored. */
    val isBusy: Boolean = false,
    val error: ConsolesError? = null,
    val wakeSent: Boolean = false,
    /** A Play's wake-up went out, and nothing came of that Play yet: left now, the console stays on. */
    val wokenToPlay: Boolean = false,
    /** "Esquecer nesta TV" was pressed: the confirmation (Cancelar focused) is showing. */
    val confirmingForget: Boolean = false,
    /** How the last session of this console ended, when worth saying: [SessionState.Failed] or [SessionState.Disconnected]. */
    val ended: SessionState? = null,
    /** Its Store or its Trophies closed because it was no longer unlocked: what the hero says of it, once. */
    @param:StringRes val closed: Int? = null,
)

/** The add-by-address form; null in [ConsolesUiState] when it is closed. The text being typed stays in the field. */
data class AddConsoleForm(
    /** The address last submitted: the one being contacted, or the one that failed. */
    val address: String = "",
    val isAdding: Boolean = false,
    val error: ConsolesError? = null,
)

data class ConsolesUiState(
    /** Every console seen since the screen opened, one per id, in the order first seen. */
    val consoles: List<Console> = emptyList(),
    /** The first search, or one the person asked for: [ConsolesViewModel.lookQuietly] does not say that it searches. */
    val isSearching: Boolean = false,
    val searchError: ConsolesError? = null,
    /** The person asked for the last search and has not moved on since ([ConsolesEvents.searchSeen]): it is told, with how many consoles it [found]. */
    val searchTold: Boolean = false,
    val found: Int = 0,
    val addForm: AddConsoleForm? = null,
    /** [Console.id]s this TV is registered on, in whatever case the store and discovery give them (see [isRegistered]). */
    val registeredIds: Set<String> = emptySet(),
    /** The PSN account (base64) each registration was made with, by [Console.id] as the store gives it. */
    val accountIds: Map<String, String> = emptyMap(),
    /** The PSN accounts the user saved, offered in the registration form. */
    val savedAccounts: List<PsnAccount> = emptyList(),
    /** [ConsolesError.StoreUnreadable] or [ConsolesError.StoreUnavailable]. */
    val storeError: ConsolesError? = null,
    val confirmingForgetAll: Boolean = false,
    val selected: SelectedConsole? = null,
    /** What each console's FTP probe found, by [Console.id]; none yet (checking, or not probed) shows nothing. */
    val unlocks: Map<String, Unlock> = emptyMap(),
    /** The consoles whose trophies this build reads, as the last probe of each found; see [trophiesOffered]. */
    val trophies: Set<String> = emptySet(),
    /** The consoles where NOVA is known to run; on another the hero sends it. */
    val novaRuns: Set<String> = emptySet(),
    /** The first discovery or the stored registrations have not answered yet: the billboard shows placeholders. */
    val loading: Boolean = false,
    /** Only the stored registrations: the hero's text placeholders end then, while the row may still wait for discovery. */
    val heroLoading: Boolean = false,
    /** Goes up each time a stored preview picture (a game icon) is added or removed, so the tiles read them again. */
    val previews: Int = 0,
)

/** Item 6: a console's host ID comes from the store in one case and from discovery in another, so compare without case. */
internal fun ConsolesUiState.isRegistered(consoleId: String): Boolean = registeredIds.any { it.equals(consoleId, ignoreCase = true) }

/** [console]'s name where its address is not beside it: two of the same name are told apart by their addresses. */
internal fun ConsolesUiState.label(console: Console): String =
    if (consoles.count { it.name == console.name } < 2) console.name else "${console.name} (${console.address})"

/** Only while [console] is awake and unlocked by the last probe, as its Store. */
internal fun ConsolesUiState.trophiesOffered(console: Console): Boolean =
    trophiesReachable(console, unlocks[console.id]) && console.id in trophies

/** They are read over FTP: a package installer that answers alone is not enough. */
private fun trophiesReachable(console: Console, unlock: Unlock?) = console.state == ConsoleState.Ready && unlock is Unlock.Hen && !unlock.ftpSilent

/** What came of a job or a question of [consoleId]: only its own card says it, not one opened meanwhile. */
private fun ConsolesUiState.onCard(consoleId: String, change: (SelectedConsole) -> SelectedConsole) =
    if (selected?.consoleId == consoleId) copy(selected = change(selected)) else this

internal fun ConsolesUiState.accountOf(consoleId: String): String? = accountIds.entries.firstOrNull { it.key.equals(consoleId, ignoreCase = true) }?.value

/**
 * Discovers consoles once when created, again on [searchAgain], and quietly when one may have changed on its own
 * ([lookQuietly]); no polling, but of one just woken ([wake]).
 * Created once per Consoles back stack entry, so recomposition and configuration changes do not search again.
 */
class ConsolesViewModel(
    private val repository: RemotePlayRepository,
    // Discovery may block on the network or in native code; keep it off the main thread whatever the implementation does.
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    // The saved PSN accounts, for the registration form. Null in tests that do not exercise accounts.
    private val accounts: PsnAccountStore? = null,
    // The consoles' stored pictures (last screens, game icons). Null in tests that do not exercise them.
    private val previews: PreviewStore? = null,
    // Whether an unlocked console has trophies to read; null when that cannot be told now. Blocking.
    private val trophiesReadable: (Console) -> Boolean? = { false },
    // The consoles where NOVA is known to run, for the whole app.
    private val novaRuns: MutableStateFlow<Set<String>> = MutableStateFlow(emptySet()),
) : ViewModel(), ConsolesEvents {
    private val _state = MutableStateFlow(ConsolesUiState(loading = true, heroLoading = true))
    val state: StateFlow<ConsolesUiState> = _state.asStateFlow()

    private var search: Job? = null
    private var add: Job? = null
    private var probing: Job? = null
    /** Whether [probing] also asks the consoles already known to be unlocked; the person may ask for that while it runs. */
    private var askKnown = false
    private var opening: Job? = null
    private val oneProbe = Mutex()
    // The consoles being probed or in line for it: asking twice adds nothing.
    private val waiting = mutableSetOf<String>()
    // The consoles just woken, by id: while its wait runs, one may still answer as asleep, and its card keeps Play.
    private val waking = mutableMapOf<String, Job>()
    // Of those, the ones the person still wants up: only they are sent the wake-up again.
    private val wanted: MutableSet<String> = ConcurrentHashMap.newKeySet()
    // The wake-ups being sent, by console id: Play may be pressed before one is gone ([whenUp]).
    private val sending = mutableMapOf<String, Job>()
    // The consoles that answered as awake after a wake-up from here, by id: a session gives them a moment ([whenUp]).
    private val justUp = mutableMapOf<String, Job>()
    // Of those, the ones whose enabler may still be starting, by id: that nothing answers is not kept yet ([probe]).
    private val enablerDue = mutableMapOf<String, Job>()
    // What a console is once nobody answers for it, by id, as its last session ended: asleep, or not known.
    private val ifSilent = mutableMapOf<String, ConsoleState>()
    // The consoles being registered, woken or forgotten, by id: also while the card of another is open.
    private val busy = mutableSetOf<String>()
    // What went wrong on a console while the card of another was open, by id: its own says it when it is opened.
    private val untold = mutableMapOf<String, ConsolesError>()
    // Title ids whose icon was asked for already, this app start; declared before init, which may probe at once.
    private val iconsAsked = mutableSetOf<String>()
    private var discoveryAnswered = false
    /** The last discovery failed, or no console answered it. */
    private var nobody = false
    private var storeAnswered = false

    /** Done loading once both the first discovery and the stored registrations have answered, whatever they said. */
    private fun ConsolesUiState.answered() = copy(loading = !(discoveryAnswered && storeAnswered), heroLoading = !storeAnswered)

    init {
        _state.update { it.copy(isSearching = true) }
        search()
        loadRegistrations()
        loadAccounts()
        viewModelScope.launch { novaRuns.collect { runs -> _state.update { it.copy(novaRuns = runs) } } }
        // Only as one goes: a card may be older than what its NOVA page has just seen.
        viewModelScope.launch {
            _state.map { s -> s.consoles.filter { it.state != ConsoleState.Ready }.map { it.id }.toSet() }.distinctUntilChanged().collect { gone -> novaRuns.update { it - gone } }
        }
    }

    /** Reads the saved accounts; a store failure leaves the list empty, so a fresh account can still be entered. */
    private fun loadAccounts() {
        val store = accounts ?: return
        viewModelScope.launch {
            val list = runCatching { withContext(ioDispatcher) { store.all() } }.getOrNull() ?: return@launch
            _state.update { it.copy(savedAccounts = list) }
        }
    }

    /** Reads the registrations again: the retry for [ConsolesError.StoreUnavailable]. */
    override fun loadRegistrations() {
        viewModelScope.launch {
            val result = withContext(ioDispatcher) { repository.registrations() }
            storeAnswered = true
            _state.update { s ->
                result.fold(
                    onSuccess = { list ->
                        s.copy(registeredIds = list.map { it.consoleId }.toSet(), accountIds = list.associate { it.consoleId to it.accountId }, storeError = null)
                    },
                    onFailure = { s.copy(storeError = it.storeError() ?: s.storeError) },
                ).answered()
            }
        }
    }

    override fun openConsole(consoleId: String) {
        val error = untold.remove(consoleId)
        _state.update { it.copy(selected = SelectedConsole(consoleId, isBusy = consoleId in busy, error = error, wakeSent = consoleId in waking)) }
        loadAccounts() // the form shows saved accounts; refresh in case Settings changed them since the screen opened
        lookAgain(consoleId)
    }

    override fun closeConsole() = _state.update { it.copy(selected = null) }

    /**
     * Validates here, so a malformed PIN or account ID never reaches the repository. The PIN is only passed on: it is
     * not kept in the state, not logged.
     */
    override fun register(pin: String, accountId: String) {
        val console = selectedConsole() ?: return
        val error = when {
            !isValidPin(pin) -> ConsolesError.InvalidPin
            AccountId.parse(accountId).isFailure -> ConsolesError.InvalidAccountId
            else -> null
        }
        if (error != null) return _state.update { it.copy(selected = it.selected?.copy(error = error, wakeSent = false)) }
        runOnSelected(
            console,
            call = { onlyOn(console) { repository.registerConsole(console, pin, accountId) } },
            // A newly entered account is saved for next time (the base64 the registration stored); step 3 adds the name.
            onSuccessIo = { registration -> saveAccount(registration.accountId) },
        ) { s, registration ->
            s.copy(registeredIds = s.registeredIds + registration.consoleId, accountIds = s.accountIds + (registration.consoleId to registration.accountId))
        }
    }

    // Best-effort: the keys are already in the credential store, so a convenience-account save that fails must not
    // turn a successful registration into an error. Keeps a name a PC import may have set. Refreshes the list.
    private suspend fun saveAccount(accountIdBase64: String) {
        val store = accounts ?: return
        val list = runCatching {
            withContext(ioDispatcher) {
                val name = store.all().firstOrNull { it.accountId == accountIdBase64 }?.displayName
                store.save(PsnAccount(accountIdBase64, name))
                store.all()
            }
        }.getOrNull() ?: return
        _state.update { it.copy(savedAccounts = list) }
    }

    override fun wake() {
        selectedConsole()?.let { wake(it, toPlay = false) }
    }

    /** What a Play of [consoleId], the open console, does first when it sleeps and was not woken yet; its session then waits ([whenUp]). Null: no wake-up was needed. */
    fun wakeToPlay(consoleId: String): Job? {
        val console = selectedConsole()?.takeIf { it.id == consoleId && it.state == ConsoleState.Standby && it.id !in waking } ?: return null
        return wake(console, toPlay = true)
    }

    private fun wake(console: Console, toPlay: Boolean): Job {
        wanted += console.id // before the call: the person may leave while it lasts
        // A Play left before its wake-up went out sends none: null.
        val send = suspend { if (toPlay && console.id !in wanted) Result.success(null) else repository.wakeConsole(console) }
        return runOnSelected(console, call = { onlyOn(console, send) }, onSuccessIo = { waitForTheWake(console) }) { s, sent ->
            if (sent == null) s else s.onCard(console.id) { it.copy(wakeSent = true, wokenToPlay = toPlay && console.id in waking) }
        }.also { sending[console.id] = it }
    }

    /** [call], unless another console has [console]'s address by now: this one is then looked for. */
    private suspend fun <T> onlyOn(console: Console, call: suspend () -> Result<T>): Result<T> {
        if (repository.isStill(console)) return call()
        lookQuietly()
        return Result.failure(RegistrationException.NoAnswer(console.address))
    }

    private fun waitForTheWake(console: Console, pause: Long = WAKE_AGAIN_MS) {
        val first = console.id !in waking
        val wait = viewModelScope.launch(start = CoroutineStart.LAZY) {
            withTimeoutOrNull(WAKING_MS) {
                var turn = launch { delay(pause) }
                if (first && isUp(console, answerAt(console)) == true) { // it was on before
                    justUp.remove(console.id)?.cancel()
                    _state.update { s -> s.onCard(console.id) { it.copy(wokenToPlay = false) } }
                }
                while (true) {
                    turn.join()
                    turn = launch { delay(WAKE_AGAIN_MS) }
                    val last = _state.value.consoles.first { it.id == console.id } // at a new address, once a search found it there
                    val there = answerAt(last)
                    // One packet is easily lost: it goes again while the console sleeps or is silent.
                    if (isUp(last, there) == false && console.id in wanted) withContext(ioDispatcher) { repository.wakeConsole(last) }
                    // It may have come back at a new address: a search that finds it awake there ends this wait.
                    if (there?.id != console.id && console.id in wanted) look()
                }
            }
            waking -= console.id
            if (console.id in wanted) { // else it was not asked again: one packet may just have been lost
                if (_state.value.selected?.consoleId != console.id) untold[console.id] = ConsolesError.NeverWoke
                _state.update { s -> s.onCard(console.id) { it.copy(error = ConsolesError.NeverWoke) } }
            }
            lookQuietly() // awake by now, or it never woke and its card offers Wake again
        }
        waking.put(console.id, wait)?.cancel()
        wait.start()
    }

    /** Who answers at [console]'s address; null: nobody. */
    private suspend fun answerAt(console: Console) = withContext(ioDispatcher) { repository.addConsole(console.address).getOrNull() }

    /** Whether [console] answers as awake by [there], which ends its wait and shows on its card; null: another has its address. */
    private fun isUp(console: Console, there: Console?): Boolean? {
        if (there != null && there.id != console.id) return null
        if (there?.state != ConsoleState.Ready) return false
        found(there)
        _state.update { it.copy(consoles = merge(it.consoles, listOf(there))).withoutSleepers(waking.keys) }
        probeUnlocks(onlyUnknown = true)
        return true
    }

    /** The person left the app: a console that did not hear the wake-up is let sleep. */
    fun left() = wanted.clear()

    /**
     * What a session of [consoleId] waits for: a console just woken from here says it is ready before it takes one, so
     * until it answers as awake, or its wake's time is over, and [SETTLING_MS] more. It gives the console as it is by then,
     * with the name the pages say, or null when another has its address and it was not found elsewhere, or when the wake-up failed (its card says why). Null for any other: it goes at once.
     * [wake]: what [wakeToPlay] gave; it may have failed already.
     */
    fun whenUp(consoleId: String, wake: Job? = null): Deferred<Console?>? {
        if (wake == null && consoleId !in waking && justUp[consoleId]?.isActive != true && sending[consoleId]?.isActive != true) return null
        // The person had left, and nobody woke it since: its two minutes begin again.
        if (wanted.add(consoleId) && consoleId in waking) waitForTheWake(_state.value.consoles.first { it.id == consoleId }, pause = 0)
        return viewModelScope.async {
            sending[consoleId]?.join()
            if (consoleId !in waking && justUp[consoleId]?.isActive != true && _state.value.consoles.first { it.id == consoleId }.state != ConsoleState.Ready) return@async null
            waking[consoleId]?.join()
            justUp[consoleId]?.join()
            _state.value.run {
                val console = consoles.first { it.id == consoleId }
                val taken = console.state == ConsoleState.Unknown && consoles.any { it.address == console.address && it.state != ConsoleState.Unknown }
                if (taken) null else console.copy(name = label(console))
            }
        }
    }

    /** The console was up since: it answers as asleep only when it went to rest again. */
    private fun awake(consoleId: String) {
        waking.remove(consoleId)?.cancel()
    }

    private fun found(console: Console) {
        if (console.state != ConsoleState.Ready) return novaRuns.update { it - console.id } // also on a card that was already so
        untold.remove(console.id, ConsolesError.NeverWoke)
        _state.update { s -> s.onCard(console.id) { if (it.error == ConsolesError.NeverWoke) it.copy(error = null) else it } }
        if (console.id in waking) {
            justUp[console.id] = viewModelScope.launch { delay(SETTLING_MS) }
            enablerDue.put(console.id, viewModelScope.launch {
                for (wait in FTP_LOOKS_MS) {
                    delay(wait)
                    if (lastSession?.isOver != false && ftpNotSeen(console.id) && answerAt(console)?.state == ConsoleState.Ready) lookAgain(console.id)
                }
                delay(WAKING_MS - FTP_LOOKS_MS.sum())
                enablerDue -= console.id
                // Not while it streams: it is asked when that ends ([sessionChanged]).
                if (lastSession?.isOver != false) {
                    look() // it may have gone to rest again
                    if (ftpNotSeen(console.id)) lookAgain(console.id)
                }
            })?.cancel()
        }
        awake(console.id)
    }

    /** Nothing kept of its unlock, or only that its package installer answers: its enabler's FTP server may be up by now. */
    private fun ftpNotSeen(consoleId: String) = _state.value.unlocks[consoleId].let { it == null || it is Unlock.Hen && it.ftpSilent }

    override fun askForget() = _state.update { it.copy(selected = it.selected?.copy(confirmingForget = true, error = null, wakeSent = false, ended = null)) }

    private var lastSession: SessionState? = null

    /**
     * Called with every state of the Remote Play session: each ending is shown once, on its console's hero (by identity,
     * so the same state seen again when the screen composes anew is not). A new session clears it; the user's own stop
     * says nothing.
     */
    fun sessionChanged(session: SessionState) {
        if (session === lastSession) return
        val waited = (lastSession as? SessionState.Connecting)?.waiting == true
        lastSession = session
        wanted.retainAll { it == (session as? SessionState.Connecting)?.console?.id } // Back, or another console chosen
        val (ended, consoleId) = when (session) {
            is SessionState.Failed -> session to session.console.id
            is SessionState.Disconnected -> session.takeIf { it.reason != EndReason.UserStopped } to session.console.id
            else -> null to null
        }
        val wakeSent = _state.value.selected?.wakeSent == true // its card still says asleep, from before the wake-up
        when (session) {
            is SessionState.Streaming -> {
                awake(session.console.id)
                ifSilent -= session.console.id
            }
            is SessionState.Failed -> {
                if (session.error in MAY_BE_OFF) ifSilent[session.console.id] = ConsoleState.Unknown
                if (session.error in MAY_BE_OFF || wakeSent) lookQuietly() else if (ftpNotSeen(session.console.id)) lookAgain(session.console.id)
            }
            is SessionState.Disconnected -> if (session.reason == EndReason.RestMode || session.reason == EndReason.ConsoleShutDown) {
                awake(session.console.id)
                ifSilent[session.console.id] = ConsoleState.Standby
                lookQuietly(GOING_DOWN_MS)
            } else if (wakeSent) {
                lookQuietly()
            } else if (ftpNotSeen(session.console.id)) {
                lookAgain(session.console.id) // also when nobody answered for it before it streamed: its unlock was forgotten
            }
            else -> Unit
        }
        _state.update { s ->
            s.copy(
                // It streams, so it is on, also when no search finds it: its card would go on offering Wake.
                consoles = if (session is SessionState.Streaming) s.consoles.map { if (it.id == session.console.id) it.copy(state = ConsoleState.Ready) else it } else s.consoles,
                selected = s.selected?.let { selected ->
                    when {
                        // The card says more of why nobody answered: its wake-up failed, or it never woke.
                        (selected.error != null || waited && s.storeError != null) && session is SessionState.Failed && session.error in MAY_BE_OFF -> selected
                        // Its wake-up cleared the card when it began: what it says since is of this very session.
                        session is SessionState.Connecting && (session.waiting || waited) -> selected.copy(ended = null)
                        ended != null && selected.consoleId.equals(consoleId, ignoreCase = true) -> selected.copy(ended = ended)
                        // A new session: what an earlier action said is no longer news.
                        !session.isOver -> selected.copy(ended = null, error = null)
                        else -> selected
                    }.copy(wokenToPlay = selected.wokenToPlay && ended == null && session !is SessionState.Streaming)
                },
            )
        }
    }

    /** The screen went away (another tab, the app stopped): the ending was said; it does not come back later. */
    fun clearEnded() = _state.update { it.copy(selected = it.selected?.copy(ended = null, closed = null, wokenToPlay = false)) }

    override fun cancelForget() = _state.update { it.copy(selected = it.selected?.run { copy(confirmingForget = false, wakeSent = consoleId in waking) }) }

    override fun forget() {
        val console = selectedConsole() ?: return
        if (_state.value.selected?.confirmingForget != true) return // only from the confirmation
        _state.update { it.copy(selected = it.selected?.copy(confirmingForget = false)) }
        runOnSelected(
            console,
            call = { repository.forgetConsole(console.id) },
            onSuccessIo = {
                withContext(ioDispatcher) { previews?.deleteSnapshot(console.id) }
                if (console.id in waking) {
                    awake(console.id) // its card has nothing more to say of it
                    lookQuietly(WAKING_MS) // it is still starting: the look at the end of that wait is made all the same
                }
            },
        ) { s, _ ->
            s.copy(
                registeredIds = s.registeredIds.filterNot { it.equals(console.id, ignoreCase = true) }.toSet(),
                previews = s.previews + 1,
            )
        }
    }

    override fun askForgetAll() = _state.update { it.copy(confirmingForgetAll = it.storeError == ConsolesError.StoreUnreadable) }

    override fun cancelForgetAll() = _state.update { it.copy(confirmingForgetAll = false) }

    override fun forgetAll() {
        if (!_state.value.confirmingForgetAll) return
        _state.update { it.copy(confirmingForgetAll = false) }
        viewModelScope.launch {
            val result = withContext(ioDispatcher) { repository.forgetAllRegistrations() }
            _state.update { s ->
                result.fold(
                    onSuccess = { s.copy(registeredIds = emptySet(), storeError = null) },
                    onFailure = { s.copy(storeError = it.storeError() ?: ConsolesError.StoreUnavailable) },
                )
            }
        }
    }

    private fun selectedConsole(): Console? {
        val selected = _state.value.selected ?: return null
        if (selected.isBusy) return null
        return _state.value.consoles.firstOrNull { it.id == selected.consoleId }
    }

    /**
     * Runs [call] for the open console, [onSuccessIo] (off the main thread) and then [onSuccess]; failures go to the
     * store banner or to the console's own card.
     */
    private fun <T> runOnSelected(
        console: Console,
        call: suspend () -> Result<T>,
        onSuccessIo: (suspend (T) -> Unit)? = null,
        onSuccess: (ConsolesUiState, T) -> ConsolesUiState,
    ): Job {
        busy += console.id
        _state.update { it.copy(selected = it.selected?.copy(isBusy = true, error = null, wakeSent = false, wokenToPlay = false, closed = null, ended = null)) }
        return viewModelScope.launch {
            val result = withContext(ioDispatcher) { call() }
            result.getOrNull()?.let { onSuccessIo?.invoke(it) }
            busy -= console.id
            val error = result.exceptionOrNull()?.takeIf { it.storeError() == null }?.registrationError()
            if (error != null && _state.value.selected?.consoleId != console.id) untold[console.id] = error
            _state.update { s ->
                val done = s.onCard(console.id) { it.copy(isBusy = false) }
                result.fold(
                    onSuccess = { onSuccess(done, it) },
                    onFailure = { e ->
                        if (error == null) done.copy(storeError = e.storeError()) else done.copy(
                            // Our list was stale: show the registration form again.
                            registeredIds = if (error == ConsolesError.NotRegistered) done.registeredIds.filterNot { it.equals(console.id, ignoreCase = true) }.toSet() else done.registeredIds,
                        ).onCard(console.id) { it.copy(error = error) }
                    },
                )
            }
        }
    }

    override fun searchAgain() {
        // A failed search keeps its error until this one answers: the hero keeps Search again in its slot meanwhile.
        _state.update { it.copy(isSearching = true, searchTold = true) }
        search()
    }

    override fun searchSeen() = _state.update { it.copy(searchTold = it.searchTold && it.isSearching) }

    /**
     * One more discovery after [wait], with nothing said of it: a console was sent to rest, did not answer, or the app was
     * away. What it finds shows on the consoles' cards. When nobody answers, one more: the TV's network may not be up yet.
     */
    fun lookQuietly(wait: Long = 0) {
        viewModelScope.launch {
            delay(wait)
            look()
            if (nobody) {
                delay(NETWORK_UP_MS)
                look()
            }
        }
    }

    private suspend fun look() {
        search?.join() // it may have begun before the console changed
        search()
        search?.join()
    }

    private fun search() {
        if (search?.isActive == true) return
        search = viewModelScope.launch {
            val result = withContext(ioDispatcher) { repository.discoverConsoles() }
            val seen = result.getOrDefault(emptyList())
            // One added by its address may be where no search reaches: it is asked there.
            val answered = seen + _state.value.consoles.filter { c -> seen.none { it.id == c.id || it.address == c.address } }
                .map { async(ioDispatcher) { repository.addConsole(it.address).getOrNull() } }.awaitAll().filterNotNull()
            discoveryAnswered = true
            nobody = answered.isEmpty()
            val asked = _state.value.isSearching // by the person, meanwhile perhaps
            answered.forEach(::found)
            _state.update { s ->
                val consoles = merge(s.consoles, answered).map { c ->
                    val silent = ifSilent[c.id].takeIf { c.state == ConsoleState.Ready && answered.none { it.id == c.id } }
                    if (silent != null) c.copy(state = silent) else c
                }
                result.fold(
                    onSuccess = {
                        // One that nobody asked for leaves what the person's own is telling, but for a failure, now over.
                        s.copy(
                            consoles = consoles, isSearching = false, searchError = null,
                            searchTold = s.searchTold && (asked || s.searchError == null),
                            found = if (asked) consoles.size - s.consoles.size else s.found,
                        )
                    },
                    onFailure = { s.copy(consoles = consoles, isSearching = false, searchError = if (asked) ConsolesError.DiscoveryFailed else s.searchError) },
                ).withoutSleepers(waking.keys).answered()
            }
            if (result.isSuccess) probeUnlocks(onlyUnknown = !asked)
        }
    }

    /** An unlocked console running a game: its icon, from the console, once per title id; kept for next time. */
    private suspend fun fetchGameIcon(console: Console) {
        val store = previews ?: return
        val titleId = console.runningTitleId ?: return
        val file = store.icon(titleId) ?: return
        if (!iconsAsked.add(titleId)) return
        val saved = withContext(ioDispatcher) {
            if (file.exists()) return@withContext false
            repository.gameIcon(console, titleId).getOrNull()?.let { store.saveIcon(titleId, it) } != null
        }
        if (saved) _state.update { it.copy(previews = it.previews + 1) }
    }

    /**
     * Which enabler each ready console runs, and whether it has trophies: after a discovery, when a tile takes the focus
     * ([lookAgain]), before the Store or the trophies open ([openStore], [openTrophies]) and before Payloads reads its
     * list or runs a file ([answeringHen]). A console keeps what was found before while it is asked again, so its label
     * never flickers; one in standby is not asked. [onlyUnknown]: not those it knows, which a Store job may be sending to.
     */
    private fun probeUnlocks(onlyUnknown: Boolean = false) {
        val running = probing?.isActive == true
        askKnown = !onlyUnknown || (running && askKnown)
        if (running) return
        probing = viewModelScope.launch {
            val asked = mutableSetOf<String>()
            // Read the list each time round: a console added by address meanwhile is asked too.
            while (true) {
                val console = _state.value.consoles.firstOrNull { it.state == ConsoleState.Ready && it.id !in asked && (askKnown || it.id !in _state.value.unlocks) } ?: break
                asked += console.id
                if (console.id !in waiting) probe(console.id, justSearched = true)
            }
        }
    }

    /** One at a time, in the order asked, off the main thread: the HEN servers dislike parallel connections. */
    private suspend fun probe(consoleId: String, justSearched: Boolean = false) {
        waiting += consoleId
        try {
            oneProbe.withLock {
                val console = _state.value.consoles.firstOrNull { it.id == consoleId && it.state == ConsoleState.Ready } ?: return
                if (!withContext(ioDispatcher) { repository.isStill(console) }) {
                    _state.update { s -> s.copy(consoles = s.consoles.map { if (it == console) it.copy(state = ConsoleState.Unknown) else it }).withoutSleepers(waking.keys) }
                    if (!justSearched) lookQuietly() // for where it is now
                    return
                }
                val found = withContext(ioDispatcher) { repository.unlock(console) }.getOrNull() ?: return
                if (consoleId in enablerDue && ftpNotSeen(consoleId) && found !is Unlock.Hen) return
                if (found !is Unlock.Hen && _state.value.unlocks[consoleId] is Unlock.Hen) novaRuns.update { it - consoleId } // it restarted
                _state.update { it.copy(unlocks = it.unlocks + (consoleId to found), trophies = if (trophiesReachable(console, found)) it.trophies else it.trophies - consoleId) }
                if (!trophiesReachable(console, found)) return
                withContext(ioDispatcher) { trophiesReadable(console) }?.let { readable ->
                    _state.update { it.copy(trophies = if (readable) it.trophies + consoleId else it.trophies - consoleId) }
                }
                fetchGameIcon(console)
            }
        } finally {
            waiting -= consoleId
        }
    }

    override fun lookAgain(consoleId: String) {
        if (consoleId !in waiting) viewModelScope.launch { probe(consoleId) }
    }

    override fun openStore(console: Console, open: (Console) -> Unit) = openIf(::storeStillOffered, console, open)

    override fun openTrophies(console: Console, open: (Console) -> Unit) = openIf(::trophiesStillOffered, console, open)

    private fun openIf(stillOffered: suspend (Console) -> Boolean, console: Console, open: (Console) -> Unit) {
        if (opening?.isActive == true) return
        opening = viewModelScope.launch {
            if (stillOffered(console) && _state.value.selected?.consoleId == console.id) open(console) // else the user moved on meanwhile
        }
    }

    /** Asks the console once more, before its Store opens and when something went wrong in it; false: its hero says why it closed. */
    suspend fun storeStillOffered(console: Console): Boolean = stillOffered(console, R.string.hbstore_lost_unlock, ::storeOffered)

    /** As [storeStillOffered], for its trophies: a console still unlocked opens them, and they say what there is to read. */
    suspend fun trophiesStillOffered(console: Console): Boolean =
        stillOffered(console, R.string.trophies_lost_unlock, ::trophiesReachable)

    /**
     * Asks the console once more which jailbreak answers; null when none said its name (a folder in /data is not an answer).
     * On etaHEN's port, which OnionHEN uses too (and with DPI v2, by the same rule), OnionHEN's folder in /data tells which it is: a nexHEN folder left there does not decide the loaders.
     */
    suspend fun answeringHen(consoleId: String): String? {
        probe(consoleId)
        val hen = _state.value.unlocks[consoleId] as? Unlock.Hen ?: return null
        return when {
            hen.onionhenAlone -> "OnionHEN"
            hen.folderOnly -> null
            hen.name == UnlockDetect.OTHER && hen.etahenLeft && hen.port == 1337 -> "etaHEN"
            else -> hen.name
        }
    }

    /** Whether the last answer to [answeringHen] is known, and not only the likeliest. */
    fun isSureOfHen(consoleId: String): Boolean = (_state.value.unlocks[consoleId] as? Unlock.Hen)?.sure == true

    private suspend fun stillOffered(console: Console, @StringRes closed: Int, offered: (Console, Unlock?) -> Boolean): Boolean {
        val consoleId = console.id
        probe(consoleId)
        val now = _state.value
        // At the address its page talks to, which another console may have when it was found at a new one.
        val there = now.consoles.firstOrNull { it.id == consoleId && it.address == console.address }
        if (there != null && offered(there, now.unlocks[consoleId])) return true
        val why = when {
            there == null || there.state == ConsoleState.Unknown -> R.string.session_error_unreachable // nothing says that it lost its unlock
            (now.unlocks[consoleId] as? Unlock.Hen)?.ftpSilent == true -> R.string.console_ftp_silent
            else -> closed
        }
        _state.update { s -> s.onCard(consoleId) { it.copy(closed = why, wakeSent = false, error = null) } }
        return false
    }

    override fun openAddForm() = _state.update { it.copy(addForm = it.addForm ?: AddConsoleForm()) }

    override fun closeAddForm() {
        add?.cancel()
        _state.update { it.copy(addForm = null) }
    }

    override fun submitAddress(input: String) {
        val form = _state.value.addForm ?: return
        if (form.isAdding) return
        val address = input.trim()
        if (!isValidAddress(address)) {
            _state.update { it.copy(addForm = form.copy(address = address, error = ConsolesError.InvalidAddress)) }
            return
        }
        _state.update { it.copy(addForm = form.copy(address = address, isAdding = true, error = null)) }
        add = viewModelScope.launch {
            val result = withContext(ioDispatcher) { repository.addConsole(address) }
            result.onSuccess(::found)
            _state.update { s ->
                result.fold(
                    onSuccess = { s.copy(consoles = merge(s.consoles, listOf(it)), addForm = null).withoutSleepers(waking.keys) },
                    onFailure = { s.copy(addForm = s.addForm?.copy(isAdding = false, error = ConsolesError.NoAnswer)) },
                )
            }
            if (result.isSuccess) probeUnlocks()
        }
    }
}

// A console found again (rescan, or by address after a scan) replaces its old entry in place: same id, fresher data.
// One not found again, whose address another console has now, is not known to be on any more: nothing of it is offered.
// shortcut: consoles that stop answering stay listed until the app restarts; drop them when a rescan is authoritative.
private fun merge(old: List<Console>, new: List<Console>): List<Console> =
    (old.map { if (new.any { other -> other.address == it.address }) it.copy(state = ConsoleState.Unknown) else it } + new).associateBy { it.id }.values.toList()

/**
 * A console found in standby is not known to be unlocked any more, as it may wake without its enabler. One just woken can
 * be woken again once it is no longer [waking], even when it is not found.
 */
private fun ConsolesUiState.withoutSleepers(waking: Set<String>): ConsolesUiState {
    val ready = consoles.filter { it.state == ConsoleState.Ready }.map { it.id }.toSet()
    return copy(
        unlocks = unlocks.filterKeys { it in ready },
        trophies = trophies intersect ready,
        selected = selected?.copy(wakeSent = selected.wakeSent && selected.consoleId in waking),
    )
}

/** What a console that is off or asleep gives too. */
private val MAY_BE_OFF = setOf(SessionError.Unreachable, SessionError.ConnectTimeout, SessionError.ConnectionLost)

// shortcut: not measured on a console. One that takes longer to go down is offered as awake until the next look.
private const val GOING_DOWN_MS = 20_000L

// shortcut: not measured on a console. Two minutes is well over a start from rest, and short enough for one that never woke.
private const val WAKING_MS = 120_000L
private const val WAKE_AGAIN_MS = 5_000L

// shortcut: not measured on a console. When one just woken is asked again for its enabler's FTP server, before the last look at the end of the two minutes.
private val FTP_LOOKS_MS = listOf(20_000L, 40_000L)

// shortcut: not measured on a console. One that needs longer refuses the session, and Play is there to press again.
private const val SETTLING_MS = 5_000L

// shortcut: not measured on a TV. One whose network takes longer needs Search again, or a Play that finds nobody.
private const val NETWORK_UP_MS = 10_000L

private fun Throwable.storeError(): ConsolesError? = when (this) {
    is CredentialsUnreadableException -> ConsolesError.StoreUnreadable
    is CredentialsUnavailableException -> ConsolesError.StoreUnavailable
    else -> null
}

private fun Throwable.registrationError(): ConsolesError = when (this) {
    is RegistrationException.InvalidPin -> ConsolesError.InvalidPin
    is RegistrationException.InvalidAccountId -> ConsolesError.InvalidAccountId
    is RegistrationException.NoAnswer -> ConsolesError.NoAnswer
    is RegistrationException.NotRegistered -> ConsolesError.NotRegistered
    is RegistrationException.Rejected -> when (reason) {
        RejectReason.WrongPin -> ConsolesError.WrongPin
        RejectReason.AccountNotRecognised -> ConsolesError.AccountNotRecognised
        RejectReason.InUse -> ConsolesError.ConsoleInUse
        RejectReason.ConsoleCrashed -> ConsolesError.ConsoleCrashed
        RejectReason.VersionMismatch -> ConsolesError.VersionMismatch
        RejectReason.NotReady -> ConsolesError.NotReady
        RejectReason.Other -> ConsolesError.Rejected
    }
    else -> ConsolesError.RemotePlayUnavailable // RegistrationException.Unavailable, or anything unexpected
}

/** 8 digits; spaces allowed, as the console shows "1234 5678". */
internal fun isValidPin(input: String): Boolean = input.filterNot { it.isWhitespace() }.let { it.length == 8 && it.all { c -> c in '0'..'9' } }

private const val OCTET = "(25[0-5]|2[0-4][0-9]|1[0-9][0-9]|[1-9]?[0-9])"
private val IPV4 = Regex("$OCTET(\\.$OCTET){3}")
private val HOST_LABEL = Regex("[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?")

/** True for a dotted IPv4 address or an RFC 1123 hostname. A numeric last label must be IPv4, so "192.0.2.300" fails. */
internal fun isValidAddress(input: String): Boolean {
    val labels = input.split('.')
    if (labels.last().all { it in '0'..'9' }) return IPV4.matches(input)
    return input.length <= 253 && labels.all { HOST_LABEL.matches(it) }
}
