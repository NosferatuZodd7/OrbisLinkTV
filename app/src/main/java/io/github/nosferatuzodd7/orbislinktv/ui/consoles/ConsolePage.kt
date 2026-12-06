package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing

/**
 * One console: its registration form, or, once registered, Wake (in standby) and Forget. [primaryFocus] goes on the
 * first control, where focus lands when the page opens or switches between the two.
 */
@Composable
internal fun ConsolePage(
    console: Console,
    selected: SelectedConsole,
    isRegistered: Boolean,
    primaryFocus: FocusRequester,
    events: ConsolesEvents,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(console.name, style = MaterialTheme.typography.headlineSmall)
            Text(
                "${console.details()} · ${stringResource(console.state.labelRes())}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isRegistered) {
                Text(stringResource(R.string.console_registered_info))
            } else {
                Text(stringResource(if (console.isPs5) R.string.register_pin_steps_ps5 else R.string.register_pin_steps_ps4))
                Text(stringResource(R.string.register_account_help))
            }
            when {
                selected.error != null -> ErrorText(selected.error.message(console.address))
                selected.wakeSent -> Text(stringResource(R.string.console_wake_sent))
                selected.isBusy && !isRegistered -> Text(stringResource(R.string.register_in_progress))
            }
        }
        if (isRegistered) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
                val canWake = console.state == ConsoleState.Standby
                if (canWake) {
                    Button(onClick = events::wake, modifier = Modifier.focusRequester(primaryFocus)) {
                        Text(stringResource(R.string.console_wake))
                    }
                }
                Button(onClick = events::forget, modifier = if (canWake) Modifier else Modifier.focusRequester(primaryFocus)) {
                    Text(stringResource(R.string.console_forget))
                }
            }
        } else {
            RegistrationForm(isBusy = selected.isBusy, pinFocus = primaryFocus, onRegister = events::register)
        }
    }
}

@Composable
private fun RegistrationForm(isBusy: Boolean, pinFocus: FocusRequester, onRegister: (pin: String, accountId: String) -> Unit) {
    val pin = rememberTextFieldState()
    val accountId = rememberTextFieldState()
    val registerFocus = remember { FocusRequester() }
    val register = {
        onRegister(pin.text.toString(), accountId.text.toString())
        // The PIN is single-use and short-lived: it does not stay on screen or in memory after the attempt.
        pin.clearText()
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        LabelledField(R.string.register_pin_label, pin, KeyboardType.NumberPassword, isBusy, pinFocus, onSubmit = null)
        LabelledField(
            R.string.register_account_label,
            accountId,
            KeyboardType.Number,
            isBusy,
            remember { FocusRequester() },
            onSubmit = register,
            // Down from the wide field goes to Register.
            modifier = Modifier.focusProperties { down = registerFocus },
        )
        // Stays enabled while registering: a disabled button would drop the focus; the view model ignores a second press.
        Button(onClick = register, modifier = Modifier.focusRequester(registerFocus)) {
            Text(stringResource(R.string.register_confirm))
        }
    }
}

@Composable
private fun LabelledField(
    label: Int,
    state: TextFieldState,
    keyboardType: KeyboardType,
    readOnly: Boolean,
    focusRequester: FocusRequester,
    onSubmit: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val text = stringResource(label)
    Text(text)
    RemoteTextField(
        state,
        keyboardType = keyboardType,
        readOnly = readOnly,
        focusRequester = focusRequester,
        onSubmit = onSubmit,
        modifier = modifier.semantics { contentDescription = text },
    )
}
