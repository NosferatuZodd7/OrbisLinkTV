// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.transfer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.ui.theme.copied
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ToneText
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ErrorText
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Message
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.NumericKeypad
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.mono
import io.github.nosferatuzodd7.orbislinktv.ui.theme.panel
import kotlinx.coroutines.delay

/** Owns the receive session and renders it; [onDone] returns to the Consoles screen. */
@Composable
fun ReceiveTransferRoute(viewModel: ReceiveTransferViewModel, onDone: () -> Unit) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(Unit) { viewModel.start() }
    BackHandler { if (state is ReceiveState.Done) onDone() else viewModel.cancel() }
    ReceiveTransferScreen(state, viewModel::submitCode, viewModel::save, viewModel::cancel, onDone)
}

@Composable
internal fun ReceiveTransferScreen(
    state: ReceiveState,
    onSubmitCode: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
) {
    Column(Modifier, verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        // In every step: this is not yet tested end to end with a real TV and console (debug builds only).
        ToneText(stringResource(R.string.receive_experimental), OrbisTheme.colors.warn, style = MaterialTheme.typography.labelMedium)
        when (state) {
            // Every state keeps a focused control: with none, focus falls to the tab row, which opens that tab.
            ReceiveState.Opening -> {
                Message(stringResource(R.string.receive_opening))
                FocusedCancel(onCancel, Unit)
            }
            is ReceiveState.Waiting -> Waiting(state, onCancel)
            is ReceiveState.ShowSas -> {
                OneLine(stringResource(R.string.receive_sas_from, iso(state.pcName)))
                Text(state.sas, style = MaterialTheme.typography.displayMedium.mono())
                Text(stringResource(R.string.receive_sas_title))
                FocusedCancel(onCancel, state)
            }
            is ReceiveState.EnterCode -> EnterCode(state, onSubmitCode, onCancel)
            is ReceiveState.Confirm -> Confirm(state, onSave, onCancel)
            is ReceiveState.Done -> {
                val doneFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) { doneFocus.requestFocus() }
                Message(stringResource(state.outcome.messageRes()))
                OrbisButton(onClick = onDone, modifier = Modifier.focusRequester(doneFocus)) { Text(stringResource(R.string.receive_done)) }
            }
        }
    }
}

@Composable
private fun Waiting(state: ReceiveState.Waiting, onCancel: () -> Unit) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { cancelFocus.requestFocus() }
    PageTitle(stringResource(R.string.receive_waiting_title), Sign.Transfers)
    OneLine(stringResource(R.string.receive_waiting_tv_name, iso(state.tvName)))
    Text(stringResource(R.string.receive_waiting_body))
    state.addresses.forEach { Text(stringResource(R.string.receive_address, it, state.port), style = MaterialTheme.typography.titleMedium.copied()) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val secondsLeft = ((state.deadlineMillis - now) / 1000).coerceAtLeast(0)
    Text(stringResource(R.string.receive_waiting_countdown, secondsLeft))
    CancelButton(onCancel, cancelFocus)
}

@Composable
private fun EnterCode(state: ReceiveState.EnterCode, onSubmitCode: (String) -> Unit, onCancel: () -> Unit) {
    val cancelFocus = remember { FocusRequester() }
    // A fresh EnterCode (a wrong or malformed re-ask makes a new one) clears the entry and re-focuses Cancelar (§6.1).
    val code = remember(state) { mutableStateOf("") }
    LaunchedEffect(state) { cancelFocus.requestFocus() }
    PageTitle(stringResource(R.string.receive_code_title, iso(state.pcName)), Sign.Transfers, name = iso(state.pcName), maxLines = 1)
    Text(stringResource(R.string.receive_code_warning))
    Text(stringResource(R.string.receive_code_hint))
    Text(state.sas, style = MaterialTheme.typography.headlineSmall.mono())
    if (state.lastWrong) ErrorText(stringResource(R.string.receive_code_wrong, state.triesLeft))
    NumericKeypad(
        value = code.value,
        onValueChange = { code.value = it },
        onConfirm = { onSubmitCode(code.value) },
        maxLength = 4,
        firstKeyFocus = remember { FocusRequester() },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        CancelButton(onCancel, cancelFocus)
        OrbisButton(onClick = { onSubmitCode(code.value) }, main = true) { Text(stringResource(R.string.receive_continue)) }
    }
}

@Composable
private fun Confirm(state: ReceiveState.Confirm, onSave: () -> Unit, onCancel: () -> Unit) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { cancelFocus.requestFocus() }
    // §7: each name on its own line, clipped and isolated, never wrapped into a sentence.
    val question = stringResource(R.string.receive_save_question)
    PageTitle(question, Sign.Transfers, name = question) // a question is as written
    Column(
        Modifier.widthIn(max = 960.dp).panel(OrbisTheme.colors, MaterialTheme.shapes.large).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.Small),
    ) {
        OneLine(stringResource(R.string.receive_save_console, iso(state.consoleLabel)))
        OneLine(stringResource(R.string.receive_save_account, iso(state.accountName)))
        OneLine(stringResource(R.string.receive_sas_from, iso(state.pcName)))
        state.replacesNickname?.let { OneLine(stringResource(R.string.receive_replaces, iso(it), iso(state.accountName))) }
        Text(state.sas, style = MaterialTheme.typography.titleMedium.mono())
    }
    // REGISTRATION_TRANSFER.md §10.3: the registration is shared, so revoking it on the console cuts both devices.
    Text(stringResource(R.string.receive_shared_warning), Modifier.widthIn(max = 960.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        CancelButton(onCancel, cancelFocus)
        OrbisButton(onClick = onSave, main = true) { Text(stringResource(R.string.receive_save)) }
    }
}

@Composable
private fun FocusedCancel(onCancel: () -> Unit, key: Any) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(key) { focus.requestFocus() }
    CancelButton(onCancel, focus)
}

@Composable
private fun CancelButton(onCancel: () -> Unit, focus: FocusRequester) {
    OrbisButton(onClick = onCancel, modifier = Modifier.focusRequester(focus)) { Text(stringResource(R.string.receive_cancel)) }
}

/** A single clipped line, so an over-long name from the peer cannot push the controls off-screen (§10.2). */
@Composable
private fun OneLine(text: String, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyLarge) {
    Text(text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

// FSI…PDI isolate a peer-supplied name so its bidi text cannot reorder the surrounding label. Built from code
// points (not a literal) so the source carries no invisible control characters and lint's BidiSpoofing stays clean.
private fun iso(name: String) = "${Char(0x2068)}$name${Char(0x2069)}"

private fun ReceiveState.Outcome.messageRes() = when (this) {
    ReceiveState.Outcome.Saved -> R.string.receive_done_saved
    ReceiveState.Outcome.Declined -> R.string.receive_done_declined
    ReceiveState.Outcome.TimedOut -> R.string.receive_done_timed_out
    ReceiveState.Outcome.Failed -> R.string.receive_done_failed
}
