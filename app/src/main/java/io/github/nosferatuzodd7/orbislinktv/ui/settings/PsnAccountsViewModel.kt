package io.github.nosferatuzodd7.orbislinktv.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.remoteplay.AccountId
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RegistrationException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnavailableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnreadableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccountStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PsnAccountsError { Unreadable, Unavailable }

/** Why a typed account ID was refused; the screen turns it into a localized message (no raw English in the UI). */
enum class AccountIdError { Invalid, OpenPsid }

/** The add/edit form; null when closed. [editingId] null means adding (the account ID is typed and parsed). */
data class AccountForm(val editingId: String? = null, val accountError: AccountIdError? = null) {
    // editingId is a base64 account ID (personal data): keep it out of any logged toString.
    override fun toString() = "AccountForm(adding=${editingId == null}, accountError=$accountError)"
}

/** A registration (console + account) that holds a saved login passcode. The passcode itself never enters UI state. */
data class SavedPasscode(val hostId: String, val accountId: String, val consoleName: String) {
    override fun toString() = "SavedPasscode(<redacted>)"
}

enum class PasscodeResult { Forgotten, Failed }

data class PsnAccountsUiState(
    val accounts: List<PsnAccount> = emptyList(),
    val error: PsnAccountsError? = null,
    val form: AccountForm? = null,
    /** The account ID pending deletion: its confirmation (Cancelar focused) is showing. */
    val confirmingDelete: String? = null,
    /** The "delete all saved accounts" confirmation (Cancelar focused) is showing. */
    val confirmingReset: Boolean = false,
    /** Registrations with a saved passcode: only these offer "Forget the saved passcode". */
    val passcodes: List<SavedPasscode> = emptyList(),
    /** The registration whose passcode is about to be forgotten: its confirmation (Cancelar focused) is showing. */
    val confirmingForgetPasscode: SavedPasscode? = null,
    val passcodeResult: PasscodeResult? = null,
)

/** Settings → "Contas PSN": list, add, edit and delete the saved PSN accounts. Validation stays here; the parser is shared. */
class PsnAccountsViewModel(
    private val store: PsnAccountStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val registrations: CredentialStore? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(PsnAccountsUiState())
    val state: StateFlow<PsnAccountsUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            val result = runCatching { withContext(ioDispatcher) { store.all() } }
            _state.update { s ->
                result.fold(
                    onSuccess = { s.copy(accounts = it, error = null) },
                    onFailure = { s.copy(error = it.storeError()) },
                )
            }
        }
        loadPasscodes()
    }

    // A registrations file that cannot be read shows no rows here; the Consoles page reports and resolves that state.
    private fun loadPasscodes() {
        val store = registrations ?: return
        viewModelScope.launch {
            val list = runCatching { withContext(ioDispatcher) { store.all() } }.getOrDefault(emptyList())
                .filter { it.passcode != null }
                .map { SavedPasscode(it.hostId, it.accountId, it.nickname) }
            _state.update { it.copy(passcodes = list) }
        }
    }

    fun askForgetPasscode(passcode: SavedPasscode) =
        _state.update { it.copy(confirmingForgetPasscode = passcode, passcodeResult = null) }

    fun cancelForgetPasscode() = _state.update { it.copy(confirmingForgetPasscode = null) }

    /** Removes only the passcode from the encrypted store; the registration stays. */
    fun forgetPasscode() {
        val target = _state.value.confirmingForgetPasscode ?: return
        val store = registrations ?: return
        _state.update { it.copy(confirmingForgetPasscode = null) }
        viewModelScope.launch {
            val result = runCatching { withContext(ioDispatcher) { store.clearPasscode(target.hostId, target.accountId) } }
            _state.update { it.copy(passcodeResult = if (result.isSuccess) PasscodeResult.Forgotten else PasscodeResult.Failed) }
            loadPasscodes()
        }
    }

    fun openAdd() = _state.update { it.copy(form = AccountForm()) }

    fun openEdit(accountId: String) = _state.update { it.copy(form = AccountForm(editingId = accountId)) }

    fun closeForm() = _state.update { it.copy(form = null) }

    /**
     * Saves the form. When editing, [accountIdText] is ignored and only the name changes; when adding, the text is
     * parsed in any of the account-ID forms. A parse error stays on the form; a store error goes to the banner.
     */
    fun submit(name: String, accountIdText: String) {
        val form = _state.value.form ?: return
        val editing = form.editingId != null
        val displayName = name.trim().ifBlank { null }
        val accountId = form.editingId ?: AccountId.parse(accountIdText).fold(
            onSuccess = { it.base64 },
            onFailure = { e -> return _state.update { it.copy(form = form.copy(accountError = e.accountIdError())) } },
        )
        viewModelScope.launch {
            val result = runCatching {
                withContext(ioDispatcher) {
                    // Adding an ID that already exists keeps its name unless a new one was typed; editing sets the name as given.
                    val name = if (!editing && displayName == null) store.all().firstOrNull { it.accountId == accountId }?.displayName else displayName
                    store.save(PsnAccount(accountId, name))
                    store.all()
                }
            }
            _state.update { s ->
                result.fold(
                    onSuccess = { s.copy(accounts = it, form = null, error = null) },
                    onFailure = { s.copy(error = it.storeError()) },
                )
            }
        }
    }

    fun askDelete(accountId: String) = _state.update { it.copy(confirmingDelete = accountId) }

    fun cancelDelete() = _state.update { it.copy(confirmingDelete = null) }

    /** Offered only on the Unreadable banner: the one way past a store that no longer decrypts. */
    fun askClear() = _state.update { it.copy(confirmingReset = it.error == PsnAccountsError.Unreadable) }

    fun cancelClear() = _state.update { it.copy(confirmingReset = false) }

    fun clear() {
        if (!_state.value.confirmingReset) return
        _state.update { it.copy(confirmingReset = false) }
        viewModelScope.launch {
            val result = runCatching { withContext(ioDispatcher) { store.reset(); store.all() } }
            _state.update { s ->
                result.fold(
                    onSuccess = { s.copy(accounts = it, error = null) },
                    onFailure = { s.copy(error = it.storeError()) },
                )
            }
        }
    }

    fun delete() {
        val accountId = _state.value.confirmingDelete ?: return
        _state.update { it.copy(confirmingDelete = null) }
        viewModelScope.launch {
            val result = runCatching { withContext(ioDispatcher) { store.delete(accountId); store.all() } }
            _state.update { s ->
                result.fold(
                    onSuccess = { s.copy(accounts = it, error = null) },
                    onFailure = { s.copy(error = it.storeError()) },
                )
            }
        }
    }
}

private fun Throwable.storeError(): PsnAccountsError = when (this) {
    is CredentialsUnreadableException -> PsnAccountsError.Unreadable
    is CredentialsUnavailableException -> PsnAccountsError.Unavailable
    else -> PsnAccountsError.Unavailable
}

private fun Throwable.accountIdError(): AccountIdError =
    if ((this as? RegistrationException.InvalidAccountId)?.openPsid == true) AccountIdError.OpenPsid else AccountIdError.Invalid
