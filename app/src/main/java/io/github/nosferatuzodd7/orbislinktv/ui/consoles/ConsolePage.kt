package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.AccountId
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RegistrationException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopInset
import io.github.nosferatuzodd7.orbislinktv.ui.ReportScroll
import io.github.nosferatuzodd7.orbislinktv.ui.showsPageTop
import io.github.nosferatuzodd7.orbislinktv.ui.settings.accountLabel
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asWritten
import io.github.nosferatuzodd7.orbislinktv.ui.theme.fadeBottomEdge
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing

private enum class RegStep { Account, Pin }

/** How the account ID is being entered on the account step: the decimal keypad, or the system keyboard for other forms. */
private enum class AccountEntry { Decimal, Other }

/**
 * Registering this TV on an unregistered console: the console on the left, as in the billboard, and the two steps
 * (account, then PIN) in a raised glass panel on the right. [primaryFocus] goes on the recommended "receive from PC"
 * button when it is offered; [formFocus] follows the current step's primary control, so the screen can restore focus
 * into the form when a step change removes the focused node.
 */
@Composable
internal fun RegistrationPage(
    console: Console,
    selected: SelectedConsole,
    savedAccounts: List<PsnAccount>,
    primaryFocus: FocusRequester,
    formFocus: FocusRequester,
    events: ConsolesEvents,
    modifier: Modifier = Modifier,
    onReceiveFromPc: (() -> Unit)? = null,
) {
    val colors = OrbisTheme.colors
    // The keypad's last row can fall below a 1080p screen at the larger sizes: the page scrolls, under the top bar.
    val scroll = rememberScrollState()
    ReportScroll(scroll)
    Row(
        // The whole page, so the bottom fade sits at the screen's edge, not as a dark box under the panel.
        modifier
            .fillMaxSize()
            .fadeBottomEdge()
            .verticalScroll(scroll)
            .padding(top = LocalTopInset.current, bottom = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(Spacing.XLarge),
    ) {
        Column(Modifier.weight(1f).padding(top = 96.dp), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            HeroMeta(console, isRegistered = false, unlock = null)
            PageTitle(console.name, Sign.Consoles, Modifier.semantics { heading() }, name = console.name, maxLines = 3)
            Text(stringResource(R.string.register_title), style = MaterialTheme.typography.titleMedium, color = colors.textMuted)
            when {
                selected.error == ConsolesError.NoAnswer -> ErrorText(stringResource(R.string.register_no_answer))
                selected.error != null -> ErrorText(stringResource(selected.error.messageRes()))
                selected.isBusy -> Text(stringResource(R.string.register_in_progress))
            }
        }
        Column(
            Modifier
                .weight(1.4f)
                .raisedPanel(MaterialTheme.shapes.large)
                .padding(Spacing.XLarge),
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            // When offered (experimental, off by default), receiving from the PC is the easy path, so it is the
            // recommended action at the top; the PIN form sits below.
            if (onReceiveFromPc != null) {
                OrbisButton(onClick = onReceiveFromPc, modifier = Modifier.focusRequester(primaryFocus).showsPageTop(scroll)) {
                    Text(stringResource(R.string.receive_recommended))
                }
            }
            // The name, the step and its help above the first controls take no focus: back on those, the page shows its top.
            RegistrationFlow(console, selected, savedAccounts, formFocus, events, scroll)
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
    page: ScrollState,
) {
    // Reset when the open console changes (the page is reused across consoles). Pre-select a lone saved account.
    var step by remember(selected.consoleId) { mutableStateOf(RegStep.Account) }
    var chosen by remember(selected.consoleId) { mutableStateOf(savedAccounts.singleOrNull()?.accountId) }
    var entry by remember(selected.consoleId) { mutableStateOf<AccountEntry?>(null) }
    var accountError by remember(selected.consoleId) { mutableStateOf<String?>(null) }

    // What was typed outlives the step: Back from the PIN finds it as it was.
    var digits by remember(selected.consoleId) { mutableStateOf("") }
    val otherText = remember(selected.consoleId) { TextFieldState() }
    var returned by remember(selected.consoleId) { mutableStateOf(false) }

    val proceed = { id: String -> chosen = id; accountError = null; step = RegStep.Pin }
    BackHandler(enabled = step == RegStep.Pin && !selected.isBusy) { returned = true; step = RegStep.Account }
    // The localized messages, resolved here (a Composable) so the lambda below can pick without stringResource.
    val invalidMessage = stringResource(R.string.error_invalid_account_id)
    val openPsidMessage = stringResource(R.string.error_account_id_openpsid)
    val tryParse = { text: String ->
        AccountId.parse(text).fold(
            onSuccess = { proceed(it.base64) },
            onFailure = { e -> accountError = if ((e as? RegistrationException.InvalidAccountId)?.openPsid == true) openPsidMessage else invalidMessage },
        )
    }

    Text(stringResource(R.string.register_step, step.ordinal + 1, RegStep.entries.size), style = MaterialTheme.typography.labelMedium, color = OrbisTheme.colors.textMuted)
    when (step) {
        RegStep.Account -> {
            // Back on a saved account; a typed one brings the focus to its own control (AccountStep).
            LaunchedEffect(Unit) { if (returned && entry == null) primaryFocus.requestFocus() }
            AccountStep(
                savedAccounts = savedAccounts,
                entry = entry,
                accountError = accountError,
                isBusy = selected.isBusy,
                primaryFocus = primaryFocus,
                digits = digits,
                onDigits = { digits = it },
                otherText = otherText,
                onUse = { id -> entry = null; proceed(id) },
                onNewAccount = { accountError = null; entry = AccountEntry.Decimal },
                onOtherFormat = { accountError = null; entry = AccountEntry.Other },
                onEnter = tryParse,
                page = page,
            )
        }
        RegStep.Pin -> PinStep(console, selected.isBusy, primaryFocus, page) { pin -> chosen?.let { events.register(pin, it) } }
    }
}

@Composable
private fun AccountStep(
    savedAccounts: List<PsnAccount>,
    entry: AccountEntry?,
    digits: String,
    onDigits: (String) -> Unit,
    otherText: TextFieldState,
    accountError: String?,
    isBusy: Boolean,
    primaryFocus: FocusRequester,
    onUse: (String) -> Unit,
    onNewAccount: () -> Unit,
    onOtherFormat: () -> Unit,
    onEnter: (String) -> Unit,
    page: ScrollState,
) {
    val keypadFocus = remember { FocusRequester() }
    val otherFieldFocus = remember { FocusRequester() }
    LaunchedEffect(entry) {
        val control = when (entry) {
            AccountEntry.Decimal -> keypadFocus
            AccountEntry.Other -> otherFieldFocus
            null -> return@LaunchedEffect
        }
        repeat(2) { control.requestFocus() } // back from the PIN step, the page gives the first one to its first control
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        Text(stringResource(R.string.register_account_help))
        Spacer(Modifier.height(16.dp)) // 24 dp from the paragraph to its buttons
        // The first control the page opens on: a lone saved account, else the first, else "Nova conta".
        savedAccounts.forEachIndexed { i, account ->
            OrbisButton(
                onClick = { onUse(account.accountId) },
                enabled = !isBusy,
                modifier = if (i == 0) Modifier.focusRequester(primaryFocus).showsPageTop(page) else Modifier,
            ) { Text(accountLabel(account), style = LocalTextStyle.current.asWritten()) }
        }
        Row(if (savedAccounts.isEmpty()) Modifier.showsPageTop(page) else Modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            OrbisButton(
                onClick = onNewAccount,
                enabled = !isBusy,
                modifier = if (savedAccounts.isEmpty()) Modifier.focusRequester(primaryFocus) else Modifier,
            ) { Text(stringResource(R.string.register_account_new)) }
            OrbisButton(onClick = onOtherFormat, enabled = !isBusy) { Text(stringResource(R.string.register_account_other)) }
        }
        when (entry) {
            AccountEntry.Decimal -> {
                Text(stringResource(R.string.register_account_decimal_hint))
                NumericKeypad(digits, onDigits, { onEnter(digits) }, maxLength = 20, firstKeyFocus = keypadFocus, enabled = !isBusy)
            }
            AccountEntry.Other -> {
                Text(stringResource(R.string.register_account_other_hint))
                val label = stringResource(R.string.register_account_label)
                RemoteTextField(
                    otherText,
                    keyboardType = KeyboardType.Ascii,
                    readOnly = isBusy,
                    focusRequester = otherFieldFocus,
                    onSubmit = { onEnter(otherText.text.toString()) },
                    modifier = Modifier.semantics { contentDescription = label },
                )
            }
            null -> Unit
        }
        if (accountError != null) ErrorText(accountError)
    }
}

@Composable
private fun PinStep(console: Console, isBusy: Boolean, keypadFocus: FocusRequester, page: ScrollState, onRegister: (String) -> Unit) {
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
            slots = true,
            topRow = Modifier.showsPageTop(page),
        )
    }
}
