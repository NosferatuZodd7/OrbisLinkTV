package io.github.nosferatuzodd7.orbislinktv.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.AccountId
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ErrorText
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.RemoteTextField
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import androidx.compose.foundation.text.input.rememberTextFieldState

@Composable
fun PsnAccountsRoute(viewModel: PsnAccountsViewModel, onDone: () -> Unit = {}, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsState()
    PsnAccountsScreen(
        state = state,
        onAdd = viewModel::openAdd,
        onEdit = viewModel::openEdit,
        onSubmit = viewModel::submit,
        onCloseForm = viewModel::closeForm,
        onAskDelete = viewModel::askDelete,
        onCancelDelete = viewModel::cancelDelete,
        onDelete = viewModel::delete,
        onRetry = viewModel::load,
        onAskClear = viewModel::askClear,
        onCancelClear = viewModel::cancelClear,
        onClear = viewModel::clear,
        onAskForgetPasscode = viewModel::askForgetPasscode,
        onCancelForgetPasscode = viewModel::cancelForgetPasscode,
        onForgetPasscode = viewModel::forgetPasscode,
        onBack = onDone,
        modifier = modifier,
    )
}

@Composable
fun PsnAccountsScreen(
    state: PsnAccountsUiState,
    onAdd: () -> Unit = {},
    onEdit: (String) -> Unit = {},
    onSubmit: (name: String, accountId: String) -> Unit = { _, _ -> },
    onCloseForm: () -> Unit = {},
    onAskDelete: (String) -> Unit = {},
    onCancelDelete: () -> Unit = {},
    onDelete: () -> Unit = {},
    onRetry: () -> Unit = {},
    onAskClear: () -> Unit = {},
    onCancelClear: () -> Unit = {},
    onClear: () -> Unit = {},
    onAskForgetPasscode: (SavedPasscode) -> Unit = {},
    onCancelForgetPasscode: () -> Unit = {},
    onForgetPasscode: () -> Unit = {},
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val entry = remember { FocusRequester() }
    // Back leaves a confirmation or the form first, so focus never sits on a removed node; from the list it exits.
    BackHandler(enabled = state.confirmingReset, onBack = onCancelClear)
    BackHandler(enabled = !state.confirmingReset && state.confirmingDelete != null, onBack = onCancelDelete)
    val confirming = state.confirmingReset || state.confirmingDelete != null || state.confirmingForgetPasscode != null
    BackHandler(enabled = !state.confirmingReset && state.confirmingDelete == null && state.confirmingForgetPasscode != null, onBack = onCancelForgetPasscode)
    BackHandler(enabled = !confirming && state.form != null, onBack = onCloseForm)
    BackHandler(enabled = !confirming && state.form == null, onBack = onBack)
    // state.error and confirmingReset change which control is focused, so they belong in the key.
    val mode = listOf(state.error, state.confirmingReset, state.confirmingDelete, state.confirmingForgetPasscode, state.form?.editingId, state.form != null)
    LaunchedEffect(mode) { entry.requestFocus() }

    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        Text(stringResource(R.string.accounts_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.accounts_help), color = MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            state.confirmingReset -> ConfirmReset(entry, onCancelClear, onClear)
            state.error != null -> Banner(state.error, entry, onRetry, onAskClear)
            state.confirmingDelete != null -> DeleteConfirm(entry, onCancelDelete, onDelete)
            state.confirmingForgetPasscode != null -> ForgetPasscodeConfirm(entry, onCancelForgetPasscode, onForgetPasscode)
            state.form != null -> AccountFormView(state, entry, onSubmit, onCloseForm)
            else -> AccountList(state, entry, onAdd, onEdit, onAskDelete, onAskForgetPasscode)
        }
    }
}

@Composable
private fun Banner(error: PsnAccountsError, retryFocus: FocusRequester, onRetry: () -> Unit, onAskClear: () -> Unit) {
    val message = when (error) {
        PsnAccountsError.Unreadable -> R.string.accounts_error_unreadable
        PsnAccountsError.Unavailable -> R.string.accounts_error_unavailable
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        ErrorText(stringResource(message))
        OrbisButton(onClick = onRetry, modifier = Modifier.focusRequester(retryFocus)) { Text(stringResource(R.string.store_retry)) }
        // Only an unreadable store can be reset; an unavailable one may recover on retry.
        if (error == PsnAccountsError.Unreadable) {
            OrbisButton(onClick = onAskClear) { Text(stringResource(R.string.accounts_clear)) }
        }
    }
}

@Composable
private fun ConfirmReset(cancelFocus: FocusRequester, onCancel: () -> Unit, onClear: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        Text(stringResource(R.string.accounts_clear_question))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            OrbisButton(onClick = onCancel, modifier = Modifier.focusRequester(cancelFocus)) { Text(stringResource(R.string.consoles_add_cancel)) }
            OrbisButton(onClick = onClear) { Text(stringResource(R.string.accounts_clear)) }
        }
    }
}

@Composable
private fun AccountList(
    state: PsnAccountsUiState,
    addFocus: FocusRequester,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onAskDelete: (String) -> Unit,
    onAskForgetPasscode: (SavedPasscode) -> Unit,
) {
    val accounts = state.accounts
    OrbisButton(onClick = onAdd, modifier = Modifier.focusRequester(addFocus)) { Text(stringResource(R.string.accounts_add)) }
    state.passcodeResult?.let {
        val message = when (it) {
            PasscodeResult.Forgotten -> R.string.accounts_passcode_forgotten
            PasscodeResult.Failed -> R.string.accounts_passcode_forget_failed
        }
        if (it == PasscodeResult.Failed) ErrorText(stringResource(message)) else Text(stringResource(message))
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        if (accounts.isEmpty()) item { Text(stringResource(R.string.accounts_empty)) }
        items(accounts, key = { it.accountId }) { account ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
                val label = accountLabel(account)
                Text(label, Modifier.semantics { contentDescription = label })
                OrbisButton(onClick = { onEdit(account.accountId) }) { Text(stringResource(R.string.accounts_edit)) }
                OrbisButton(onClick = { onAskDelete(account.accountId) }) { Text(stringResource(R.string.accounts_delete)) }
            }
        }
        // Only registrations that hold a passcode get a row, so the control is hidden otherwise. The passcode is never shown.
        if (state.passcodes.isNotEmpty()) {
            item { Text(stringResource(R.string.accounts_passcodes_title), style = MaterialTheme.typography.titleMedium) }
        }
        items(state.passcodes, key = { "passcode:" + it.hostId + "/" + it.accountId }) { saved ->
            val account = accountLabel(accounts.firstOrNull { it.accountId == saved.accountId } ?: PsnAccount(saved.accountId))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
                Text(stringResource(R.string.accounts_passcode_for, saved.consoleName, account))
                OrbisButton(onClick = { onAskForgetPasscode(saved) }) { Text(stringResource(R.string.accounts_passcode_forget)) }
            }
        }
    }
}

@Composable
private fun ForgetPasscodeConfirm(cancelFocus: FocusRequester, onCancel: () -> Unit, onForget: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        Text(stringResource(R.string.accounts_passcode_forget_question))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            OrbisButton(onClick = onCancel, modifier = Modifier.focusRequester(cancelFocus)) { Text(stringResource(R.string.consoles_add_cancel)) }
            OrbisButton(onClick = onForget) { Text(stringResource(R.string.accounts_passcode_forget)) }
        }
    }
}

@Composable
private fun AccountFormView(
    state: PsnAccountsUiState,
    firstFocus: FocusRequester,
    onSubmit: (String, String) -> Unit,
    onCancel: () -> Unit,
) {
    val form = state.form ?: return
    val editing = form.editingId != null
    val currentName = state.accounts.firstOrNull { it.accountId == form.editingId }?.displayName.orEmpty()
    val name = rememberTextFieldState(currentName)
    val accountId = rememberTextFieldState()
    val nameLabel = stringResource(R.string.accounts_name_label)
    val idLabel = stringResource(R.string.register_account_label)
    val submit = { onSubmit(name.text.toString(), accountId.text.toString()) }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        Text(nameLabel)
        RemoteTextField(
            name,
            keyboardType = KeyboardType.Text,
            readOnly = false,
            focusRequester = firstFocus,
            onSubmit = if (editing) submit else null,
            modifier = Modifier.semantics { contentDescription = nameLabel },
        )
        if (editing) {
            Text(stringResource(R.string.accounts_editing_id, accountLabel(PsnAccount(form.editingId!!))))
        } else {
            Text(idLabel)
            RemoteTextField(
                accountId,
                keyboardType = KeyboardType.Ascii,
                readOnly = false,
                focusRequester = remember { FocusRequester() },
                onSubmit = submit,
                modifier = Modifier.semantics { contentDescription = idLabel },
            )
        }
        form.accountError?.let { ErrorText(stringResource(it.messageRes())) }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            OrbisButton(onClick = submit) { Text(stringResource(R.string.accounts_save)) }
            OrbisButton(onClick = onCancel) { Text(stringResource(R.string.consoles_add_cancel)) }
        }
    }
}

@Composable
private fun DeleteConfirm(cancelFocus: FocusRequester, onCancel: () -> Unit, onDelete: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        Text(stringResource(R.string.accounts_delete_question))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            OrbisButton(onClick = onCancel, modifier = Modifier.focusRequester(cancelFocus)) { Text(stringResource(R.string.consoles_add_cancel)) }
            OrbisButton(onClick = onDelete) { Text(stringResource(R.string.accounts_delete)) }
        }
    }
}

/** A saved account reads as its name, or the decimal account number, never the opaque base64 stored form. */
/** The account's name; without one, "ID ending in 7201": the account ID is never shown in full. */
@Composable
internal fun accountLabel(account: PsnAccount): String =
    account.displayName ?: stringResource(R.string.account_id_ending, (AccountId.parse(account.accountId).getOrNull()?.decimal ?: account.accountId).takeLast(4))

/** The localized message for a refused account ID; the OpenPSID case keeps its own guidance (item-1 requirement). */
@androidx.annotation.StringRes
internal fun AccountIdError.messageRes(): Int = when (this) {
    AccountIdError.Invalid -> R.string.error_invalid_account_id
    AccountIdError.OpenPsid -> R.string.error_account_id_openpsid
}

@Preview(device = Devices.TV_1080p)
@Composable
private fun PsnAccountsPreview() {
    OrbisLinkTvTheme {
        Surface {
            PsnAccountsScreen(
                PsnAccountsUiState(
                    accounts = listOf(PsnAccount("FYHpffQQIhE=", "Sala"), PsnAccount("EDJUdpi63P4=")),
                ),
            )
        }
    }
}
