// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.transfer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ErrorText
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.RemoteTextField
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing

/** Edits the TV name used for PC transfers (§7). A name with digits or no visible character is refused and not saved. */
@Composable
fun TvNameScreen(store: TvNameStore, onDone: () -> Unit) {
    val text = rememberTextFieldState(store.load())
    var invalid by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { fieldFocus.requestFocus() }
    val save = {
        if (store.save(text.text.toString())) onDone() else invalid = true
    }
    Column(Modifier, verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        PageTitle(stringResource(R.string.tv_name_title), Sign.Settings)
        Text(stringResource(R.string.tv_name_help))
        Text(stringResource(R.string.tv_name_label))
        RemoteTextField(
            text,
            keyboardType = KeyboardType.Text,
            readOnly = false,
            focusRequester = fieldFocus,
            onSubmit = save,
        )
        if (invalid) ErrorText(stringResource(R.string.tv_name_invalid))
        OrbisButton(onClick = save, main = true) { Text(stringResource(R.string.tv_name_save)) }
    }
}
