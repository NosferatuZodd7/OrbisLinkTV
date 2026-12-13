package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.AccountId
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RegistrationException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.ui.rememberOpeners
import io.github.nosferatuzodd7.orbislinktv.ui.settings.accountLabel
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing

private enum class RegStep { Account, Pin }

/** How the account ID is being entered on the account step: the decimal keypad, or the system keyboard for other forms. */
private enum class AccountEntry { Decimal, Other }

/**
 * One console: once registered, Connect/Wake/Forget; otherwise the two-step registration form (account, then PIN).
 * [primaryFocus] goes on the first control (where focus lands when the page opens); [formFocus] follows the current
 * registration step's primary control, so the screen can restore focus into the form when a step change removes a node.
 */
@Composable
internal fun ConsolePage(
    console: Console,
    selected: SelectedConsole,
    isRegistered: Boolean,
    savedAccounts: List<PsnAccount>,
    primaryFocus: FocusRequester,
    formFocus: FocusRequester,
    events: ConsolesEvents,
    onReceiveFromPc: (() -> Unit)? = null,
    onOpenPayloads: (Console) -> Unit = {},
    onOpenNova: ((Console) -> Unit)? = null,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(console.name, style = MaterialTheme.typography.headlineSmall)
            Text(
                "${console.details()} · ${stringResource(console.state.labelRes())}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isRegistered) Text(stringResource(R.string.console_registered_info))
            when {
                selected.error != null -> ErrorText(selected.error.message(console.address))
                selected.wakeSent -> Text(stringResource(R.string.console_wake_sent))
                selected.isBusy && !isRegistered -> Text(stringResource(R.string.register_in_progress))
            }
        }
        if (isRegistered) {
            RegisteredActions(console, selected, primaryFocus, events, onOpenPayloads, onOpenNova)
        } else {
            // When offered (experimental, off by default), receiving from the PC is the easy path, so it is the focused,
            // recommended action; the PIN form sits below. The screen restores focus into the form (formFocus) when a
            // step change removes the focused node, which also makes the form the landing spot on open; a one-shot
            // request puts the opening focus on the recommended button instead. It is keyed on the console so a later
            // step change does not pull focus back.
            // Weighted too: unweighted, its long step text took the whole row and left the console's name no width.
            Column(Modifier.weight(2f), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
                if (onReceiveFromPc != null) {
                    LaunchedEffect(selected.consoleId) { primaryFocus.requestFocus() }
                    OrbisButton(onClick = onReceiveFromPc, modifier = Modifier.focusRequester(primaryFocus)) {
                        Text(stringResource(R.string.receive_recommended))
                    }
                }
                RegistrationFlow(console, selected, savedAccounts, formFocus, events)
            }
        }
    }
}

/**
 * Connect (focused), Wake in standby, Payloads, NOVA (experimental, only when offered) and "Esquecer nesta TV", which
 * first asks to confirm with Cancelar focused. Back from Payloads or NOVA puts the focus back on its button.
 */
@Composable
private fun RegisteredActions(
    console: Console,
    selected: SelectedConsole,
    primaryFocus: FocusRequester,
    events: ConsolesEvents,
    onOpenPayloads: (Console) -> Unit = {},
    onOpenNova: ((Console) -> Unit)? = null,
) {
    val openers = rememberOpeners(2)
    if (selected.confirmingForget) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(stringResource(R.string.console_forget_explain))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
                OrbisButton(onClick = events::cancelForget, modifier = Modifier.focusRequester(primaryFocus)) {
                    Text(stringResource(R.string.consoles_add_cancel))
                }
                OrbisButton(onClick = events::forget) { Text(stringResource(R.string.console_forget)) }
            }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            OrbisButton(onClick = { events.connect(console) }, modifier = Modifier.focusRequester(primaryFocus), primary = true) {
                Text(stringResource(R.string.console_connect))
            }
            if (console.state == ConsoleState.Standby) {
                OrbisButton(onClick = events::wake) { Text(stringResource(R.string.console_wake)) }
            }
            OrbisButton(onClick = openers.open(0) { onOpenPayloads(console) }, modifier = Modifier.focusRequester(openers.requester(0))) {
                Text(stringResource(R.string.console_payloads))
            }
            if (onOpenNova != null) {
                OrbisButton(onClick = openers.open(1) { onOpenNova(console) }, modifier = Modifier.focusRequester(openers.requester(1))) {
                    Text(stringResource(R.string.console_nova))
                }
            }
            OrbisButton(onClick = events::askForget) { Text(stringResource(R.string.console_forget)) }
        }
    }
}

/** Account step (pick a saved account, enter a new one in decimal, or in another format), then the PIN step. */
@Composable
private fun RegistrationFlow(
    console: Console,
    selected: SelectedConsole,
    savedAccounts: List<PsnAccount>,
    primaryFocus: FocusRequester,
    events: ConsolesEvents,
) {
    // Reset when the open console changes (the page is reused across consoles). Pre-select a lone saved account.
    var step by remember(selected.consoleId) { mutableStateOf(RegStep.Account) }
    var chosen by remember(selected.consoleId) { mutableStateOf(savedAccounts.singleOrNull()?.accountId) }
    var entry by remember(selected.consoleId) { mutableStateOf<AccountEntry?>(null) }
    var accountError by remember(selected.consoleId) { mutableStateOf<String?>(null) }

    val proceed = { id: String -> chosen = id; accountError = null; entry = null; step = RegStep.Pin }
    // The localized messages, resolved here (a Composable) so the lambda below can pick without stringResource.
    val invalidMessage = stringResource(R.string.error_invalid_account_id)
    val openPsidMessage = stringResource(R.string.error_account_id_openpsid)
    val tryParse = { text: String ->
        AccountId.parse(text).fold(
            onSuccess = { proceed(it.base64) },
            onFailure = { e -> accountError = if ((e as? RegistrationException.InvalidAccountId)?.openPsid == true) openPsidMessage else invalidMessage },
        )
    }

    when (step) {
        RegStep.Account -> AccountStep(
            savedAccounts = savedAccounts,
            entry = entry,
            accountError = accountError,
            isBusy = selected.isBusy,
            primaryFocus = primaryFocus,
            onUse = { id -> proceed(id) },
            onNewAccount = { accountError = null; entry = AccountEntry.Decimal },
            onOtherFormat = { accountError = null; entry = AccountEntry.Other },
            onEnter = tryParse,
        )
        RegStep.Pin -> PinStep(console, selected.isBusy, primaryFocus) { pin -> chosen?.let { events.register(pin, it) } }
    }
}

@Composable
private fun AccountStep(
    savedAccounts: List<PsnAccount>,
    entry: AccountEntry?,
    accountError: String?,
    isBusy: Boolean,
    primaryFocus: FocusRequester,
    onUse: (String) -> Unit,
    onNewAccount: () -> Unit,
    onOtherFormat: () -> Unit,
    onEnter: (String) -> Unit,
) {
    val keypadFocus = remember { FocusRequester() }
    val otherFieldFocus = remember { FocusRequester() }
    LaunchedEffect(entry) {
        when (entry) {
            AccountEntry.Decimal -> keypadFocus.requestFocus()
            AccountEntry.Other -> otherFieldFocus.requestFocus()
            null -> Unit
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        Text(stringResource(R.string.register_account_help))
        // The first control the page opens on: a lone saved account, else the first, else "Nova conta".
        savedAccounts.forEachIndexed { i, account ->
            OrbisButton(
                onClick = { onUse(account.accountId) },
                enabled = !isBusy,
                modifier = if (i == 0) Modifier.focusRequester(primaryFocus) else Modifier,
            ) { Text(accountLabel(account)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            OrbisButton(
                onClick = onNewAccount,
                enabled = !isBusy,
                modifier = if (savedAccounts.isEmpty()) Modifier.focusRequester(primaryFocus) else Modifier,
            ) { Text(stringResource(R.string.register_account_new)) }
            OrbisButton(onClick = onOtherFormat, enabled = !isBusy) { Text(stringResource(R.string.register_account_other)) }
        }
        when (entry) {
            AccountEntry.Decimal -> {
                var digits by remember { mutableStateOf("") }
                Text(stringResource(R.string.register_account_decimal_hint))
                NumericKeypad(digits, { digits = it }, { onEnter(digits) }, maxLength = 20, firstKeyFocus = keypadFocus, enabled = !isBusy)
            }
            AccountEntry.Other -> {
                val text = rememberTextFieldState()
                Text(stringResource(R.string.register_account_other_hint))
                val label = stringResource(R.string.register_account_label)
                RemoteTextField(
                    text,
                    keyboardType = KeyboardType.Ascii,
                    readOnly = isBusy,
                    focusRequester = otherFieldFocus,
                    onSubmit = { onEnter(text.text.toString()) },
                    modifier = Modifier.semantics { contentDescription = label },
                )
            }
            null -> Unit
        }
        if (accountError != null) ErrorText(accountError)
    }
}

@Composable
private fun PinStep(console: Console, isBusy: Boolean, keypadFocus: FocusRequester, onRegister: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    // Focus the keypad when the step opens and again when a registration attempt finishes (the keys were disabled while busy).
    LaunchedEffect(isBusy) { if (!isBusy) keypadFocus.requestFocus() }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        Text(stringResource(if (console.isPs5) R.string.register_pin_steps_ps5 else R.string.register_pin_steps_ps4))
        Text(stringResource(R.string.register_pin_label))
        NumericKeypad(
            value = pin,
            onValueChange = { pin = it },
            // The PIN is single-use and short-lived: it does not stay on the keypad after the attempt.
            onConfirm = { onRegister(pin); pin = "" },
            maxLength = 8,
            firstKeyFocus = keypadFocus,
            enabled = !isBusy,
            mask = true, // a PIN is shown as dots, like the old NumberPassword field
        )
    }
}
