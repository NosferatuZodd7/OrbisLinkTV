package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusBorderWidth
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing

@Composable
fun ConsolesRoute(viewModel: ConsolesViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsState()
    ConsolesScreen(
        state = state,
        onSearchAgain = viewModel::searchAgain,
        onOpenAddForm = viewModel::openAddForm,
        onSubmitAddress = viewModel::submitAddress,
        onCloseAddForm = viewModel::closeAddForm,
        modifier = modifier,
    )
}

/**
 * Home screen: the actions row stays on screen in every state, so focus always has somewhere to stay while the
 * content below changes (loading, list, empty, error, add form). Consoles are never removed while the screen lives.
 */
@Composable
fun ConsolesScreen(
    state: ConsolesUiState,
    onSearchAgain: () -> Unit,
    onOpenAddForm: () -> Unit,
    onSubmitAddress: (String) -> Unit,
    onCloseAddForm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val searchFocus = remember { FocusRequester() }
    val addFocus = remember { FocusRequester() }
    val firstConsoleFocus = remember { FocusRequester() }
    val fieldFocus = remember { FocusRequester() }
    val form = state.addForm
    // Both set only by the user's own action, so coming back to the tab with the form open does not pull focus off the tabs.
    var focusFieldWhenOpen by remember { mutableStateOf(false) }
    var refocusWhenClosed by remember { mutableStateOf(false) }
    LaunchedEffect(form != null, focusFieldWhenOpen, refocusWhenClosed) {
        if (form != null && focusFieldWhenOpen) {
            fieldFocus.requestFocus()
            focusFieldWhenOpen = false
        }
        // A successful add closes the form by itself, under the focus: move it to the console that was just added or found.
        if (form == null && refocusWhenClosed) {
            if (state.consoles.isNotEmpty()) firstConsoleFocus.requestFocus() else addFocus.requestFocus()
            refocusWhenClosed = false
        }
    }
    // Cancel and Back move the focus before the form goes, so it never sits on a removed node.
    val closeForm = {
        addFocus.requestFocus()
        onCloseAddForm()
    }
    BackHandler(enabled = form != null, onBack = closeForm)

    // Entering the screen with the D-pad lands on the form, else the first console, else "Search again".
    val entry = when {
        form != null -> fieldFocus
        state.consoles.isNotEmpty() -> firstConsoleFocus
        else -> searchFocus
    }
    Column(modifier.fillMaxSize().focusRestorer(entry).focusGroup(), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            Button(onClick = onSearchAgain, modifier = Modifier.focusRequester(searchFocus)) {
                Text(stringResource(R.string.consoles_search_again))
            }
            Button(
                onClick = {
                    focusFieldWhenOpen = true
                    onOpenAddForm()
                },
                modifier = Modifier.focusRequester(addFocus),
            ) { Text(stringResource(R.string.consoles_add_by_address)) }
        }
        when {
            form != null -> AddConsoleFormContent(
                form = form,
                fieldFocus = fieldFocus,
                onSubmit = {
                    refocusWhenClosed = true
                    onSubmitAddress(it)
                },
                onCancel = closeForm,
            )
            state.consoles.isNotEmpty() -> {
                if (state.isSearching) Text(stringResource(R.string.consoles_searching))
                state.searchError?.let { ErrorText(it.message(address = "")) }
                ConsoleList(state.consoles, firstConsoleFocus)
            }
            state.isSearching -> Message(stringResource(R.string.consoles_searching))
            state.searchError != null -> Message(state.searchError.message(address = ""), isError = true)
            else -> Message(stringResource(R.string.consoles_empty))
        }
    }
}

@Composable
private fun ConsoleList(consoles: List<Console>, firstConsoleFocus: FocusRequester) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        itemsIndexed(consoles, key = { _, console -> console.id }) { index, console ->
            ConsoleRow(console, if (index == 0) Modifier.focusRequester(firstConsoleFocus) else Modifier)
        }
    }
}

/** Focusable so the remote can scroll the list, but not clickable: selecting a console does nothing yet. */
@Composable
private fun ConsoleRow(console: Console, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.medium
    Row(
        modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            // Read as one item by accessibility services, like a list row.
            .semantics(mergeDescendants = true) {}
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(FocusBorderWidth, if (focused) MaterialTheme.colorScheme.border else Color.Transparent, shape)
            .padding(Spacing.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(console.name, style = MaterialTheme.typography.titleMedium)
            Text(
                "${if (console.isPs5) "PS5" else "PS4"} · ${console.address}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            stringResource(
                when (console.state) {
                    ConsoleState.Ready -> R.string.console_ready
                    ConsoleState.Standby -> R.string.console_standby
                    ConsoleState.Unknown -> R.string.console_unknown
                },
            ),
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

@Composable
private fun AddConsoleFormContent(
    form: AddConsoleForm,
    fieldFocus: FocusRequester,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val confirmFocus = remember { FocusRequester() }
    // What is being typed is the field's own state, like a scroll position; the view model sees it when submitted.
    val address = rememberTextFieldState(form.address)
    val submit = { onSubmit(address.text.toString()) }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        Text(stringResource(R.string.consoles_address_label))
        AddressField(
            address,
            readOnly = form.isAdding,
            focusRequester = fieldFocus,
            onSubmit = submit,
            // Down from the wide field goes to Add, not to whichever button is nearer its centre.
            modifier = Modifier.focusProperties { down = confirmFocus },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            // Stays enabled while adding: a disabled button would drop the focus; the view model ignores a second submit.
            Button(onClick = submit, modifier = Modifier.focusRequester(confirmFocus)) { Text(stringResource(R.string.consoles_add_confirm)) }
            Button(onClick = onCancel) { Text(stringResource(R.string.consoles_add_cancel)) }
        }
        when {
            form.isAdding -> Text(stringResource(R.string.consoles_adding, form.address))
            form.error != null -> ErrorText(form.error.message(form.address))
        }
    }
}

/**
 * Single-line field for the remote: Center (or a gamepad's A) opens the system keyboard, Up and Down always leave the
 * field, Left and Right move the cursor, the keyboard's Done submits.
 */
@Composable
private fun AddressField(
    state: TextFieldState,
    readOnly: Boolean,
    focusRequester: FocusRequester,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.small
    BasicTextField(
        state = state,
        modifier = modifier
            .width(AddressFieldWidth)
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
                    Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
                    Key.DirectionCenter -> true.also { keyboard?.show() }
                    else -> false
                }
            },
        readOnly = readOnly,
        textStyle = MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        onKeyboardAction = { onSubmit() },
        decorator = { inner ->
            Box(
                Modifier
                    .background(MaterialTheme.colorScheme.surfaceVariant, shape)
                    .border(FocusBorderWidth, if (focused) MaterialTheme.colorScheme.border else Color.Transparent, shape)
                    .padding(Spacing.Medium),
            ) { inner() }
        },
    )
}

private val AddressFieldWidth = 360.dp

@Composable
private fun Message(text: String, isError: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall,
        color = if (isError) MaterialTheme.colorScheme.error else Color.Unspecified,
    )
}

@Composable
private fun ErrorText(text: String) = Text(text, color = MaterialTheme.colorScheme.error)

@Composable
private fun ConsolesError.message(address: String): String = when (this) {
    ConsolesError.DiscoveryFailed -> stringResource(R.string.consoles_error_discovery)
    ConsolesError.InvalidAddress -> stringResource(R.string.consoles_address_invalid)
    ConsolesError.NoAnswer -> stringResource(R.string.consoles_no_answer, address)
}

private val SampleConsoles = listOf(
    Console("A1B2C3D4E5F6", "Living room PS5", "192.168.1.20", ConsoleState.Ready, isPs5 = true, systemVersion = "09000000"),
    Console("0A1B2C3D4E5F", "Bedroom PS4", "192.168.1.31", ConsoleState.Standby, isPs5 = false, systemVersion = "08000000"),
)

@Composable
private fun Preview(state: ConsolesUiState) {
    OrbisLinkTvTheme { Surface { ConsolesScreen(state, {}, {}, {}, {}) } }
}

@Preview(device = Devices.TV_1080p)
@Composable
private fun ConsolesListPreview() = Preview(ConsolesUiState(consoles = SampleConsoles))

@Preview(device = Devices.TV_1080p)
@Composable
private fun ConsolesLoadingPreview() = Preview(ConsolesUiState(isSearching = true))

@Preview(device = Devices.TV_1080p)
@Composable
private fun ConsolesEmptyPreview() = Preview(ConsolesUiState())

@Preview(device = Devices.TV_1080p)
@Composable
private fun ConsolesErrorPreview() = Preview(ConsolesUiState(searchError = ConsolesError.DiscoveryFailed))

@Preview(device = Devices.TV_1080p)
@Composable
private fun ConsolesAddFormPreview() =
    Preview(ConsolesUiState(addForm = AddConsoleForm(address = "192.168.2.40", error = ConsolesError.NoAnswer)))
