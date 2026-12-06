package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.remoteplay.AccountId
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RejectReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RegistrationException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnavailableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnreadableException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ConsolesError {
    DiscoveryFailed, InvalidAddress, NoAnswer,

    // Registration and wake-up.
    InvalidPin, InvalidAccountId, WrongPin, AccountNotRecognised, ConsoleInUse, ConsoleCrashed, VersionMismatch,
    Rejected, NotRegistered, RemotePlayUnavailable,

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
    val isSearching: Boolean = false,
    val searchError: ConsolesError? = null,
    val addForm: AddConsoleForm? = null,
    /** [Console.id]s this TV is registered on. */
    val registeredIds: Set<String> = emptySet(),
    /** [ConsolesError.StoreUnreadable] or [ConsolesError.StoreUnavailable]. */
    val storeError: ConsolesError? = null,
    val confirmingForgetAll: Boolean = false,
    val selected: SelectedConsole? = null,
)

/**
 * Discovers consoles once when created and again on [searchAgain]; no polling.
 * Created once per Consoles back stack entry, so recomposition and configuration changes do not search again.
 */
class ConsolesViewModel(
    private val repository: RemotePlayRepository,
    // Discovery may block on the network or in native code; keep it off the main thread whatever the implementation does.
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel(), ConsolesEvents {
    private val _state = MutableStateFlow(ConsolesUiState())
    val state: StateFlow<ConsolesUiState> = _state.asStateFlow()

    private var search: Job? = null
    private var add: Job? = null

    init {
        searchAgain()
        loadRegistrations()
    }

    /** Reads the registrations again: the retry for [ConsolesError.StoreUnavailable]. */
    override fun loadRegistrations() {
        viewModelScope.launch {
            val result = withContext(ioDispatcher) { repository.registrations() }
            _state.update { s ->
                result.fold(
                    onSuccess = { list -> s.copy(registeredIds = list.map { it.consoleId }.toSet(), storeError = null) },
                    onFailure = { s.copy(storeError = it.storeError() ?: s.storeError) },
                )
            }
        }
    }

    override fun openConsole(consoleId: String) = _state.update { it.copy(selected = SelectedConsole(consoleId)) }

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
        runOnSelected(console, call = { repository.registerConsole(console, pin, accountId) }) { s, registration ->
            s.copy(registeredIds = s.registeredIds + registration.consoleId)
        }
    }

    override fun wake() {
        val console = selectedConsole() ?: return
        runOnSelected(console, call = { repository.wakeConsole(console) }) { s, _ ->
            s.copy(selected = s.selected?.copy(wakeSent = true))
        }
    }

    override fun forget() {
        val console = selectedConsole() ?: return
        runOnSelected(console, call = { repository.forgetConsole(console.id) }) { s, _ ->
            s.copy(registeredIds = s.registeredIds - console.id)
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

    /** Runs [call] for the open console, then [onSuccess]; failures go to the store banner or to the console's error. */
    private fun <T> runOnSelected(
        console: Console,
        call: suspend () -> Result<T>,
        onSuccess: (ConsolesUiState, T) -> ConsolesUiState,
    ) {
        _state.update { it.copy(selected = it.selected?.copy(isBusy = true, error = null, wakeSent = false)) }
        viewModelScope.launch {
            val result = withContext(ioDispatcher) { call() }
            _state.update { s ->
                val done = s.copy(selected = s.selected?.copy(isBusy = false))
                result.fold(
                    onSuccess = { onSuccess(done, it) },
                    onFailure = { e ->
                        val storeError = e.storeError()
                        when {
                            storeError != null -> done.copy(storeError = storeError)
                            // Our list was stale: show the registration form again.
                            e is RegistrationException.NotRegistered -> done.copy(
                                registeredIds = done.registeredIds - console.id,
                                selected = done.selected?.copy(error = ConsolesError.NotRegistered),
                            )
                            else -> done.copy(selected = done.selected?.copy(error = e.registrationError()))
                        }
                    },
                )
            }
        }
    }

    override fun searchAgain() {
        if (search?.isActive == true) return
        _state.update { it.copy(isSearching = true, searchError = null) }
        search = viewModelScope.launch {
            val result = withContext(ioDispatcher) { repository.discoverConsoles() }
            _state.update { s ->
                result.fold(
                    onSuccess = { s.copy(consoles = merge(s.consoles, it), isSearching = false) },
                    onFailure = { s.copy(isSearching = false, searchError = ConsolesError.DiscoveryFailed) },
                )
            }
        }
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
            _state.update { s ->
                result.fold(
                    onSuccess = { s.copy(consoles = merge(s.consoles, listOf(it)), addForm = null) },
                    onFailure = { s.copy(addForm = s.addForm?.copy(isAdding = false, error = ConsolesError.NoAnswer)) },
                )
            }
        }
    }
}

// A console found again (rescan, or by address after a scan) replaces its old entry in place: same id, fresher data.
// shortcut: consoles that stop answering stay listed until the app restarts; drop them when a rescan is authoritative.
private fun merge(old: List<Console>, new: List<Console>): List<Console> = (old + new).associateBy { it.id }.values.toList()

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
        RejectReason.Other -> ConsolesError.Rejected
    }
    else -> ConsolesError.RemotePlayUnavailable // RegistrationException.Unavailable, or anything unexpected
}

/** 8 digits; spaces allowed, as the console shows "1234 5678". */
internal fun isValidPin(input: String): Boolean = input.filterNot { it.isWhitespace() }.let { it.length == 8 && it.all { c -> c in '0'..'9' } }

private const val OCTET = "(25[0-5]|2[0-4][0-9]|1[0-9][0-9]|[1-9]?[0-9])"
private val IPV4 = Regex("$OCTET(\\.$OCTET){3}")
private val HOST_LABEL = Regex("[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?")

/** True for a dotted IPv4 address or an RFC 1123 hostname. A numeric last label must be IPv4, so "192.168.1.300" fails. */
internal fun isValidAddress(input: String): Boolean {
    val labels = input.split('.')
    if (labels.last().all { it in '0'..'9' }) return IPV4.matches(input)
    return input.length <= 253 && labels.all { HOST_LABEL.matches(it) }
}
