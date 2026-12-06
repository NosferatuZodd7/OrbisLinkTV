package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RemotePlayRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ConsolesError { DiscoveryFailed, InvalidAddress, NoAnswer }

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
)

/**
 * Discovers consoles once when created and again on [searchAgain]; no polling.
 * Created once per Consoles back stack entry, so recomposition and configuration changes do not search again.
 */
class ConsolesViewModel(
    private val repository: RemotePlayRepository,
    // Discovery may block on the network or in native code; keep it off the main thread whatever the implementation does.
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _state = MutableStateFlow(ConsolesUiState())
    val state: StateFlow<ConsolesUiState> = _state.asStateFlow()

    private var search: Job? = null
    private var add: Job? = null

    init {
        searchAgain()
    }

    fun searchAgain() {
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

    fun openAddForm() = _state.update { it.copy(addForm = it.addForm ?: AddConsoleForm()) }

    fun closeAddForm() {
        add?.cancel()
        _state.update { it.copy(addForm = null) }
    }

    fun submitAddress(input: String) {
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

private const val OCTET = "(25[0-5]|2[0-4][0-9]|1[0-9][0-9]|[1-9]?[0-9])"
private val IPV4 = Regex("$OCTET(\\.$OCTET){3}")
private val HOST_LABEL = Regex("[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?")

/** True for a dotted IPv4 address or an RFC 1123 hostname. A numeric last label must be IPv4, so "192.168.1.300" fails. */
internal fun isValidAddress(input: String): Boolean {
    val labels = input.split('.')
    if (labels.last().all { it in '0'..'9' }) return IPV4.matches(input)
    return input.length <= 253 && labels.all { HOST_LABEL.matches(it) }
}
