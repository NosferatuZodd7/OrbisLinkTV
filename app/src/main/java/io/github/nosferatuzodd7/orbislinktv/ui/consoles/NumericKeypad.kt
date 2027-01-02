package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.ui.theme.edged
import io.github.nosferatuzodd7.orbislinktv.ui.theme.own
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing

/**
 * On-screen numeric keypad for the remote: a compact 3×4 D-pad grid of 0–9, backspace and OK, with the clear focus ring the
 * tv-material [Button] draws. It is only buttons and text, so it never opens the system keyboard. A physical
 * keyboard's digits and backspace work too; a gamepad's A/Center presses the focused key and its B/Back is left to
 * the screen. A remote whose OK sends Enter presses the focused key as well: Enter on a digit or backspace key acts
 * on that key, and only confirms when the focus is on OK (or off the grid). [firstKeyFocus] lands on "1" when the
 * step opens; [mask] shows the value as dots, for a PIN; [slots] shows one box per digit of [maxLength]; [large] makes
 * the keys and those boxes larger, for a page with nothing else to do.
 */
@Composable
internal fun NumericKeypad(
    value: String,
    onValueChange: (String) -> Unit,
    onConfirm: () -> Unit,
    maxLength: Int,
    firstKeyFocus: FocusRequester,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    mask: Boolean = false,
    slots: Boolean = false,
    large: Boolean = false,
    topRow: Modifier = Modifier,
) {
    // The focused key's action is kept from when it got the focus: it reads what there is when it is pressed.
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val confirmed by rememberUpdatedState(onConfirm)
    val append = { c: Char -> if (current.length < maxLength) change(current + c) }
    val backspace = { if (current.isNotEmpty()) change(current.dropLast(1)) }
    val confirm = { confirmed() }
    // What the focused key does, so a remote's OK (Enter) presses that key instead of always confirming.
    var focusedAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    Column(
        modifier.onPreviewKeyEvent { event ->
            if (!enabled) return@onPreviewKeyEvent false
            // A remote's OK can arrive as Enter: act on the focused key, like Center does. Consume both the down
            // and the up so the focused Button does not also fire its own Enter-click (which would act twice).
            if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) (focusedAction ?: confirm)() // held down it is still one press
                return@onPreviewKeyEvent true
            }
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val digit = digitOf(event)
            when {
                digit != null -> true.also { append(digit) }
                event.key == Key.Backspace || event.key == Key.Delete -> true.also { backspace() }
                else -> false // the D-pad keys must still move focus between the keys
            }
        },
        verticalArrangement = Arrangement.spacedBy(Spacing.Small),
    ) {
        val shown = when {
            value.isEmpty() -> "—"
            mask -> "•".repeat(value.length)
            else -> value
        }
        if (slots) Slots(value.length, maxLength, mask, value, large) else Text(shown, style = MaterialTheme.typography.headlineSmall)
        val rows = listOf("123", "456", "789")
        rows.forEachIndexed { r, row ->
            Row(if (r == 0) topRow else Modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                row.forEach { d ->
                    val act = { append(d) }
                    Key(d.toString(), enabled, large, onClick = act, onFocusGained = { focusedAction = act },
                        modifier = if (r == 0 && d == '1') Modifier.focusRequester(firstKeyFocus) else Modifier)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Key("⌫", enabled, large, onClick = backspace, onFocusGained = { focusedAction = backspace },
                contentDescription = stringResource(R.string.keypad_backspace))
            val zero = { append('0') }
            Key("0", enabled, large, onClick = zero, onFocusGained = { focusedAction = zero })
            Key(stringResource(R.string.keypad_ok), enabled, large, onClick = confirm, onFocusGained = { focusedAction = confirm })
        }
    }
}

/** One box per digit: filled boxes show a dot (or the digit), so how many are left is plain. Read out as the masked value. */
@Composable
private fun Slots(filled: Int, count: Int, mask: Boolean, value: String, large: Boolean) {
    val colors = OrbisTheme.colors
    val spoken = if (mask) "•".repeat(filled) else value
    Row(
        Modifier.clearAndSetSemantics { contentDescription = spoken.ifEmpty { "—" } },
        horizontalArrangement = Arrangement.spacedBy(5.6.dp), // six are as wide as three keys with their gaps
    ) {
        repeat(count) { i ->
            Box(
                (if (large) Modifier.size(40.dp, 52.dp) else Modifier.size(28.dp, 40.dp))
                    .background(if (!colors.own) colors.field else if (i < filled) colors.glassRaised else colors.glass, MaterialTheme.shapes.extraSmall)
                    .edged(colors, MaterialTheme.shapes.extraSmall, colors.fieldEdge),
                contentAlignment = Alignment.Center,
            ) {
                if (i < filled) Text(if (mask) "•" else value[i].toString(), style = if (large) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun Key(
    label: String,
    enabled: Boolean,
    large: Boolean,
    onClick: () -> Unit,
    onFocusGained: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    OrbisButton(
        onClick = onClick,
        enabled = enabled,
        // Compact: at the full size's side padding a narrow key left "OK" 28 dp, and it broke into a column of letters.
        compact = !large,
        modifier = modifier
            .width(if (large) LargeKeyWidth else KeyWidth)
            .onFocusChanged { if (it.isFocused) onFocusGained() }
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Text(label, maxLines = 1) }
    }
}

private val KeyWidth = 60.dp
private val LargeKeyWidth = 84.dp

private val DigitKeys = listOf(Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)
private val NumPadKeys =
    listOf(Key.NumPad0, Key.NumPad1, Key.NumPad2, Key.NumPad3, Key.NumPad4, Key.NumPad5, Key.NumPad6, Key.NumPad7, Key.NumPad8, Key.NumPad9)

/** A digit from a physical keyboard: by number-row or keypad key code, or by the typed character for other layouts. */
private fun digitOf(event: androidx.compose.ui.input.key.KeyEvent): Char? {
    DigitKeys.indexOf(event.key).let { if (it >= 0) return '0' + it }
    NumPadKeys.indexOf(event.key).let { if (it >= 0) return '0' + it }
    return event.utf16CodePoint.takeIf { it in '0'.code..'9'.code }?.toChar()
}
