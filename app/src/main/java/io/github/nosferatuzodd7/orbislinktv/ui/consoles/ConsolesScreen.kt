package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusBorderWidth
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing

/** What the Consoles screen asks for; [ConsolesViewModel] does it. Defaults do nothing, for previews. */
interface ConsolesEvents {
    fun searchAgain() {}
    fun openAddForm() {}
    fun closeAddForm() {}
    fun submitAddress(input: String) {}
    fun openConsole(consoleId: String) {}
    fun closeConsole() {}
    fun register(pin: String, accountId: String) {}
    fun wake() {}
    fun askForget() {}
    fun cancelForget() {}
    fun forget() {}
    fun loadRegistrations() {}
    fun askForgetAll() {}
    fun cancelForgetAll() {}
    fun forgetAll() {}
    fun connect(console: Console) {}
}

@Composable
fun ConsolesRoute(
    viewModel: ConsolesViewModel,
    modifier: Modifier = Modifier,
    onConnect: (Console) -> Unit = {},
    onReceiveFromPc: (() -> Unit)? = null,
    onOpenPayloads: (Console) -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    val events = remember(viewModel, onConnect) {
        object : ConsolesEvents by viewModel {
            override fun connect(console: Console) = onConnect(console)
        }
    }
    ConsolesScreen(state, events, modifier, onReceiveFromPc, onOpenPayloads)
}

/**
 * Home screen: the console list, the add-by-address form, or one console's page. On the list the actions row stays on
 * screen in every state, so focus always has somewhere to stay while the content changes. Consoles are never removed
 * while the screen lives.
 */
@Composable
fun ConsolesScreen(
    state: ConsolesUiState,
    events: ConsolesEvents,
    modifier: Modifier = Modifier,
    onReceiveFromPc: (() -> Unit)? = null,
    onOpenPayloads: (Console) -> Unit = {},
) {
    val searchFocus = remember { FocusRequester() }
    val addFocus = remember { FocusRequester() }
    val firstConsoleFocus = remember { FocusRequester() }
    val fieldFocus = remember { FocusRequester() }
    val consoleFocus = remember { FocusRequester() }
    // Tracks the current registration step's primary control, so a step change restores focus into the form.
    val consoleFormFocus = remember { FocusRequester() }
    val returnFocus = remember { FocusRequester() }
    val cancelForgetAllFocus = remember { FocusRequester() }
    val form = state.addForm
    val selected = state.selected
    val selectedConsole = selected?.let { s -> state.consoles.firstOrNull { it.id == s.consoleId } }
    // The console whose page was last closed: focus goes back to its row.
    var returnToId by remember { mutableStateOf<String?>(null) }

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
        events.closeAddForm()
    }
    val closeConsole = {
        returnToId = selected?.consoleId
        events.closeConsole()
    }
    BackHandler(enabled = form != null, onBack = closeForm)
    BackHandler(enabled = selected != null, onBack = closeConsole)

    // Where focus belongs now. Entering the screen with the D-pad lands here, and so does a request for a node whose
    // focused neighbour was just removed (the restorer redirects it), so each user-driven change below aims at it.
    val entry = when {
        state.confirmingForgetAll -> cancelForgetAllFocus
        // Without the "receive from PC" button, an unregistered console's page opens on its registration form.
        selectedConsole != null && onReceiveFromPc == null && !state.isRegistered(selectedConsole.id) -> consoleFormFocus
        selectedConsole != null -> consoleFocus
        form != null -> fieldFocus
        returnToId != null && state.consoles.any { it.id == returnToId } -> returnFocus
        state.consoles.isNotEmpty() -> firstConsoleFocus
        else -> searchFocus
    }
    // Restore fallback used when a focused node is removed. On an unregistered console a registration step change
    // removes the focused control; aim the fallback into the form (consoleFormFocus) so focus stays there instead of
    // jumping to the recommended "receive from PC" button (consoleFocus), which persists across steps.
    val restoreFallback =
        if (selectedConsole != null && !state.isRegistered(selectedConsole.id)) consoleFormFocus else entry
    val pageKey = listOf(
        state.confirmingForgetAll,
        selected?.consoleId,
        selected?.consoleId?.let { state.isRegistered(it) },
        selected?.confirmingForget,
        returnToId,
    )
    var composedBefore by remember { mutableStateOf(false) }
    LaunchedEffect(pageKey) {
        // Not on the first composition: coming back to the tab must leave the focus on the tabs.
        if (composedBefore) entry.requestFocus()
        composedBefore = true
    }

    Column(modifier.fillMaxSize().focusRestorer(restoreFallback).focusGroup(), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        state.storeError?.let { StoreBanner(it, state.confirmingForgetAll, cancelForgetAllFocus, events) }
        if (selectedConsole != null) {
            ConsolePage(
                console = selectedConsole,
                selected = selected,
                isRegistered = state.isRegistered(selectedConsole.id),
                savedAccounts = state.savedAccounts,
                primaryFocus = consoleFocus,
                formFocus = consoleFormFocus,
                events = events,
                onReceiveFromPc = onReceiveFromPc,
                onOpenPayloads = onOpenPayloads,
            )
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            OrbisButton(onClick = events::searchAgain, modifier = Modifier.focusRequester(searchFocus)) {
                Text(stringResource(R.string.consoles_search_again))
            }
            OrbisButton(
                onClick = {
                    focusFieldWhenOpen = true
                    events.openAddForm()
                },
                modifier = Modifier.focusRequester(addFocus),
            ) { Text(stringResource(R.string.consoles_add_by_address)) }
            if (onReceiveFromPc != null) OrbisButton(onClick = onReceiveFromPc) { Text(stringResource(R.string.receive_from_pc)) }
        }
        when {
            form != null -> AddConsoleFormContent(
                form = form,
                fieldFocus = fieldFocus,
                onSubmit = {
                    refocusWhenClosed = true
                    events.submitAddress(it)
                },
                onCancel = closeForm,
            )
            state.consoles.isNotEmpty() -> {
                if (state.isSearching) Text(stringResource(R.string.consoles_searching))
                state.searchError?.let { ErrorText(it.message(address = "")) }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                    itemsIndexed(state.consoles, key = { _, console -> console.id }) { index, console ->
                        ConsoleRow(
                            console,
                            isRegistered = state.isRegistered(console.id),
                            onClick = { events.openConsole(console.id) },
                            modifier = Modifier
                                .then(if (index == 0) Modifier.focusRequester(firstConsoleFocus) else Modifier)
                                .then(if (console.id == returnToId) Modifier.focusRequester(returnFocus) else Modifier),
                        )
                    }
                }
            }
            state.isSearching -> Message(stringResource(R.string.consoles_searching))
            state.searchError != null -> Message(state.searchError.message(address = ""), isError = true)
            else -> Message(stringResource(R.string.consoles_empty))
        }
    }
}

/** Store failures: unreadable offers to forget every registration, after a confirmation; unavailable offers retry only. */
@Composable
private fun StoreBanner(error: ConsolesError, confirming: Boolean, cancelFocus: FocusRequester, events: ConsolesEvents) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        ErrorText(stringResource(if (confirming) R.string.store_forget_all_question else error.messageRes()))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            when {
                confirming -> {
                    OrbisButton(onClick = events::cancelForgetAll, modifier = Modifier.focusRequester(cancelFocus)) {
                        Text(stringResource(R.string.consoles_add_cancel))
                    }
                    OrbisButton(onClick = events::forgetAll) { Text(stringResource(R.string.store_forget_all_confirm)) }
                }
                error == ConsolesError.StoreUnreadable ->
                    OrbisButton(onClick = events::askForgetAll) { Text(stringResource(R.string.store_forget_all)) }
                else -> OrbisButton(onClick = events::loadRegistrations) { Text(stringResource(R.string.store_retry)) }
            }
        }
    }
}

@Composable
private fun ConsoleRow(console: Console, isRegistered: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    // tv-material's clickable Surface: focusable whatever the input mode, with the theme's focus border.
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(MaterialTheme.shapes.medium),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surface,
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            focusedContentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(FocusBorderWidth, MaterialTheme.colorScheme.border)),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) { ConsoleRowContent(console, isRegistered) }
}

@Composable
private fun ConsoleRowContent(console: Console, isRegistered: Boolean) {
    Row(Modifier.padding(Spacing.Medium), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(console.name, style = MaterialTheme.typography.titleMedium)
            Text(
                console.details(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(stringResource(console.state.labelRes()), style = MaterialTheme.typography.titleSmall)
            if (isRegistered) Text(stringResource(R.string.console_registered), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

internal fun ConsoleState.labelRes() = when (this) {
    ConsoleState.Ready -> R.string.console_ready
    ConsoleState.Standby -> R.string.console_standby
    ConsoleState.Unknown -> R.string.console_unknown
}

internal fun Console.details() = "${if (isPs5) "PS5" else "PS4"} · $address"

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
        RemoteTextField(
            address,
            keyboardType = KeyboardType.Uri,
            readOnly = form.isAdding,
            focusRequester = fieldFocus,
            onSubmit = submit,
            // Down from the wide field goes to Add, not to whichever button is nearer its centre.
            modifier = Modifier.focusProperties { down = confirmFocus },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            // Stays enabled while adding: a disabled button would drop the focus; the view model ignores a second submit.
            OrbisButton(onClick = submit, modifier = Modifier.focusRequester(confirmFocus)) { Text(stringResource(R.string.consoles_add_confirm)) }
            OrbisButton(onClick = onCancel) { Text(stringResource(R.string.consoles_add_cancel)) }
        }
        when {
            form.isAdding -> Text(stringResource(R.string.consoles_adding, form.address))
            form.error != null -> ErrorText(form.error.message(form.address))
        }
    }
}

/**
 * Single-line field for the remote: Center (or a gamepad's A) opens the system keyboard, Up and Down always leave the
 * field, Left and Right move the cursor. The keyboard's Done calls [onSubmit]; with no [onSubmit] it shows Next.
 */
@Composable
internal fun RemoteTextField(
    state: TextFieldState,
    keyboardType: KeyboardType,
    readOnly: Boolean,
    focusRequester: FocusRequester,
    onSubmit: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.small
    BasicTextField(
        state = state,
        modifier = modifier
            .width(TextFieldWidth)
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
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = keyboardType,
            imeAction = if (onSubmit != null) ImeAction.Done else ImeAction.Next,
        ),
        onKeyboardAction = onSubmit?.let { submit -> { submit() } },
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

private val TextFieldWidth = 360.dp

@Composable
internal fun Message(text: String, isError: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall,
        color = if (isError) MaterialTheme.colorScheme.error else Color.Unspecified,
    )
}

@Composable
internal fun ErrorText(text: String) = Text(text, color = MaterialTheme.colorScheme.error)

@Composable
internal fun ConsolesError.message(address: String): String =
    if (this == ConsolesError.NoAnswer) stringResource(R.string.consoles_no_answer, address) else stringResource(messageRes())

internal fun ConsolesError.messageRes() = when (this) {
    ConsolesError.DiscoveryFailed -> R.string.consoles_error_discovery
    ConsolesError.InvalidAddress -> R.string.consoles_address_invalid
    ConsolesError.NoAnswer -> R.string.consoles_no_answer
    ConsolesError.InvalidPin -> R.string.error_invalid_pin
    ConsolesError.InvalidAccountId -> R.string.error_invalid_account_id
    ConsolesError.WrongPin -> R.string.error_wrong_pin
    ConsolesError.AccountNotRecognised -> R.string.error_account_not_recognised
    ConsolesError.ConsoleInUse -> R.string.error_console_in_use
    ConsolesError.ConsoleCrashed -> R.string.error_console_crashed
    ConsolesError.VersionMismatch -> R.string.error_version_mismatch
    ConsolesError.Rejected -> R.string.error_rejected
    ConsolesError.NotRegistered -> R.string.error_not_registered
    ConsolesError.RemotePlayUnavailable -> R.string.error_remote_play_unavailable
    ConsolesError.StoreUnreadable -> R.string.store_unreadable
    ConsolesError.StoreUnavailable -> R.string.store_unavailable
}

private val SampleConsoles = listOf(
    Console("A1B2C3D4E5F6", "Living room PS5", "192.0.2.20", ConsoleState.Ready, isPs5 = true, systemVersion = "09000000"),
    Console("0A1B2C3D4E5F", "Bedroom PS4", "192.0.2.31", ConsoleState.Standby, isPs5 = false, systemVersion = "08000000"),
)

@Composable
private fun Preview(state: ConsolesUiState) {
    OrbisLinkTvTheme { Surface { ConsolesScreen(state, object : ConsolesEvents {}) } }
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
    Preview(ConsolesUiState(addForm = AddConsoleForm(address = "192.0.2.40", error = ConsolesError.NoAnswer)))

@Preview(device = Devices.TV_1080p)
@Composable
private fun ConsolesRegisteredMarkPreview() = Preview(ConsolesUiState(consoles = SampleConsoles, registeredIds = setOf(SampleConsoles[0].id)))

@Preview(device = Devices.TV_1080p)
@Composable
private fun ConsolePageUnregisteredPreview() = Preview(
    ConsolesUiState(consoles = SampleConsoles, selected = SelectedConsole(SampleConsoles[0].id, error = ConsolesError.WrongPin)),
)

@Preview(device = Devices.TV_1080p)
@Composable
private fun ConsolePageRegisteredPreview() = Preview(
    ConsolesUiState(
        consoles = SampleConsoles,
        registeredIds = setOf(SampleConsoles[1].id),
        selected = SelectedConsole(SampleConsoles[1].id, wakeSent = true),
    ),
)

@Preview(device = Devices.TV_1080p)
@Composable
private fun ConsolesStoreUnreadablePreview() =
    Preview(ConsolesUiState(consoles = SampleConsoles, storeError = ConsolesError.StoreUnreadable, confirmingForgetAll = true))
