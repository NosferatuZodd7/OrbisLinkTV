package io.github.nosferatuzodd7.orbislinktv.ui.settings

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Underlay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import io.github.nosferatuzodd7.orbislinktv.ui.showsPageTop
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.RemoteTextField
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asSection
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asWritten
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
    // Cancel on Delete's confirmation goes back to that Delete (as Consoles' Forget does), not up to Add account.
    val deleteFocus = remember { mutableMapOf<String, FocusRequester>() }
    var cancelledDelete by remember { mutableStateOf<String?>(null) }
    val cancelDelete = { cancelledDelete = state.confirmingDelete; onCancelDelete() }
    // Back leaves a confirmation or the form first, so focus never sits on a removed node; from the list it exits.
    BackHandler(enabled = state.confirmingReset, onBack = onCancelClear)
    BackHandler(enabled = !state.confirmingReset && state.confirmingDelete != null, onBack = { cancelDelete() })
    val confirming = state.confirmingReset || state.confirmingDelete != null || state.confirmingForgetPasscode != null
    BackHandler(enabled = !state.confirmingReset && state.confirmingDelete == null && state.confirmingForgetPasscode != null, onBack = onCancelForgetPasscode)
    BackHandler(enabled = !confirming && state.form != null, onBack = onCloseForm)
    BackHandler(enabled = !confirming && state.form == null, onBack = onBack)
    // state.error and confirmingReset change which control is focused, so they belong in the key.
    val mode = listOf(state.error, state.confirmingReset, state.confirmingDelete, state.confirmingForgetPasscode, state.form?.editingId, state.form != null)
    LaunchedEffect(mode) {
        (cancelledDelete?.let(deleteFocus::get) ?: entry).requestFocus()
        cancelledDelete = null
    }

    // With the form open the whole page scrolls: at the larger sizes it is taller than the screen. The list scrolls by itself.
    val scroll = rememberScrollState()
    val formOpen = !confirming && state.error == null && state.form != null
    Column(modifier.fillMaxSize().then(if (formOpen) Modifier.verticalScroll(scroll) else Modifier), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        PageTitle(stringResource(R.string.accounts_title), Sign.Settings)
        // About 64 characters a line at 17 sp.
        Text(stringResource(R.string.accounts_help), Modifier.widthIn(max = 560.dp), style = MaterialTheme.typography.bodyLarge, color = OrbisTheme.colors.textMuted)
        when {
            state.confirmingReset -> Confirm(R.string.accounts_clear_question, R.string.accounts_clear, entry, onCancelClear, onClear)
            state.error != null -> Banner(state.error, entry, onRetry, onAskClear)
            state.confirmingDelete != null -> Confirm(R.string.accounts_delete_question, R.string.accounts_delete, entry, { cancelDelete() }, onDelete)
            state.confirmingForgetPasscode != null ->
                Confirm(R.string.accounts_passcode_forget_question, R.string.accounts_passcode_forget, entry, onCancelForgetPasscode, onForgetPasscode)
            state.form != null -> AccountFormView(state, entry, scroll, onSubmit, onCloseForm)
            else -> AccountList(state, entry, { deleteFocus.getOrPut(it) { FocusRequester() } }, onAdd, onEdit, onAskDelete, onAskForgetPasscode)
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

/** A destructive step's confirmation, as the Consoles sheet's Forget: the question, Cancel focused, the action in red. */
@Composable
private fun Confirm(question: Int, action: Int, cancelFocus: FocusRequester, onCancel: () -> Unit, onConfirm: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        Text(stringResource(question), Modifier.widthIn(max = 560.dp), style = MaterialTheme.typography.bodyLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            OrbisButton(onClick = onCancel, modifier = Modifier.focusRequester(cancelFocus)) { Text(stringResource(R.string.consoles_add_cancel)) }
            OrbisButton(onClick = onConfirm, danger = true) { Text(stringResource(action)) }
        }
    }
}

@Composable
private fun AccountList(
    state: PsnAccountsUiState,
    addFocus: FocusRequester,
    deleteFocus: (String) -> FocusRequester,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onAskDelete: (String) -> Unit,
    onAskForgetPasscode: (SavedPasscode) -> Unit,
) {
    val accounts = state.accounts
    OrbisButton(onClick = onAdd, modifier = Modifier.focusRequester(addFocus), primary = true) { Text(stringResource(R.string.accounts_add)) }
    state.passcodeResult?.let {
        val message = when (it) {
            PasscodeResult.Forgotten -> R.string.accounts_passcode_forgotten
            PasscodeResult.Failed -> R.string.accounts_passcode_forget_failed
        }
        if (it == PasscodeResult.Failed) ErrorText(stringResource(message)) else Text(stringResource(message))
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        if (accounts.isEmpty()) item { Text(stringResource(R.string.accounts_empty), color = OrbisTheme.colors.textMuted) }
        items(accounts, key = { it.accountId }) { account ->
            // Named: the name over "ID ending in 7201". Unnamed: that line is the name.
            PanelRow(accountLabel(account), if (account.displayName != null) accountIdEnding(account) else null) {
                OrbisButton(onClick = { onEdit(account.accountId) }) { Text(stringResource(R.string.accounts_edit)) }
                OrbisButton(onClick = { onAskDelete(account.accountId) }, Modifier.focusRequester(deleteFocus(account.accountId)), danger = true) {
                    Text(stringResource(R.string.accounts_delete))
                }
            }
        }
        // Only registrations that hold a passcode get a row, so the control is hidden otherwise. The passcode is never shown.
        if (state.passcodes.isNotEmpty()) {
            item { Text(stringResource(R.string.accounts_passcodes_title), Modifier.padding(top = Spacing.Medium), style = MaterialTheme.typography.titleMedium.asSection()) }
        }
        items(state.passcodes, key = { "passcode:" + it.hostId + "/" + it.accountId }) { saved ->
            val account = accountLabel(accounts.firstOrNull { it.accountId == saved.accountId } ?: PsnAccount(saved.accountId))
            PanelRow(stringResource(R.string.accounts_passcode_for, saved.consoleName, account), null) {
                OrbisButton(onClick = { onAskForgetPasscode(saved) }, danger = true) { Text(stringResource(R.string.accounts_passcode_forget)) }
            }
        }
    }
}

/** A saved item: an opaque panel row (its red actions need 7:1 whatever the backdrop) with its name (18 sp), a 72% line under it, and its actions on the right. */
@Composable
private fun PanelRow(title: String, detail: String?, actions: @Composable RowScope.() -> Unit) {
    val colors = OrbisTheme.colors
    val shape = MaterialTheme.shapes.medium
    Row(
        Modifier.widthIn(max = 720.dp).fillMaxWidth()
            .semantics { this[Underlay] = listOf(colors.panel) }
            .background(colors.panel, shape)
            .padding(horizontal = Spacing.Large, vertical = Spacing.Medium),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(title, style = MaterialTheme.typography.titleSmall.asWritten(), color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
        }
        actions()
    }
}

@Composable
private fun AccountFormView(
    state: PsnAccountsUiState,
    firstFocus: FocusRequester,
    page: ScrollState,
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
            modifier = Modifier.showsPageTop(page).semantics { contentDescription = nameLabel },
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
        form.accountError?.let {
            val shown = remember { BringIntoViewRequester() }
            LaunchedEffect(form) { shown.bringIntoView() } // the focus stays on the field, over it
            ErrorText(stringResource(it.messageRes()), Modifier.bringIntoViewRequester(shown))
        }
        Row(Modifier.padding(bottom = Spacing.Small), horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) { // room for a focused one to grow
            OrbisButton(onClick = submit, main = true) { Text(stringResource(R.string.accounts_save)) }
            OrbisButton(onClick = onCancel) { Text(stringResource(R.string.consoles_add_cancel)) }
        }
    }
}

/** The account's name; without one, "ID ending in 7201": the account ID is never shown in full. */
@Composable
internal fun accountLabel(account: PsnAccount): String = account.displayName ?: accountIdEnding(account)

/** "ID ending in 7201": the last four digits of the decimal account number, never the opaque base64 stored form. */
@Composable
internal fun accountIdEnding(account: PsnAccount): String =
    stringResource(R.string.account_id_ending, (AccountId.parse(account.accountId).getOrNull()?.decimal ?: account.accountId).takeLast(4))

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
                    accounts = listOf(PsnAccount("FYHpffQQIhE=", "PlayerOne"), PsnAccount("EDJUdpi63P4=", "Sala"), PsnAccount("AAECAwQFBgc=")),
                ),
            )
        }
    }
}
