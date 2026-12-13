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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusBorderWidth
import io.github.nosferatuzodd7.orbislinktv.ui.theme.MonoFamily
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisColors
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.glass
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import java.util.Locale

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
 * Home screen: the consoles as a grid of cards ending in the add-by-address card, the add-by-address form, or one
 * console's page. The header's Search again stays on screen in every state but the page, so focus always has somewhere to
 * stay while the content changes. Consoles are never removed while the screen lives.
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
    var focusAddWhenClosed by remember { mutableStateOf(false) }
    LaunchedEffect(form != null, focusFieldWhenOpen, refocusWhenClosed, focusAddWhenClosed) {
        if (form != null && focusFieldWhenOpen) {
            fieldFocus.requestFocus()
            focusFieldWhenOpen = false
        }
        // A successful add closes the form by itself, under the focus: move it to the console that was just added or found.
        if (form == null && refocusWhenClosed) {
            if (state.consoles.isNotEmpty()) firstConsoleFocus.requestFocus() else addFocus.requestFocus()
            refocusWhenClosed = false
        }
        if (form == null && focusAddWhenClosed) {
            addFocus.requestFocus()
            focusAddWhenClosed = false
        }
    }
    // Opening and closing the form swap the grid and the form under the focus: hold it on Search again (on screen in
    // both) until the new content is there, so it never sits on a removed node.
    val openForm = {
        searchFocus.requestFocus()
        focusFieldWhenOpen = true
        events.openAddForm()
    }
    val closeForm = {
        searchFocus.requestFocus()
        focusAddWhenClosed = true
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
        ConsolesHeader(state, searchFocus, events::searchAgain, onReceiveFromPc)
        if (form != null) {
            AddConsoleFormContent(
                form = form,
                fieldFocus = fieldFocus,
                onSubmit = {
                    refocusWhenClosed = true
                    events.submitAddress(it)
                },
                onCancel = closeForm,
            )
            return@Column
        }
        when {
            state.consoles.isNotEmpty() -> {
                if (state.isSearching) Text(stringResource(R.string.consoles_searching))
                state.searchError?.let { ErrorText(it.message(address = "")) }
            }
            state.isSearching -> Message(stringResource(R.string.consoles_searching))
            state.searchError != null -> Message(state.searchError.message(address = ""), isError = true)
            else -> Message(stringResource(R.string.consoles_empty))
        }
        // Adaptive: as many columns of at least CardMinWidth as fit, so a smaller interface size shows more cards.
        LazyVerticalGrid(
            columns = GridCells.Adaptive(CardMinWidth),
            modifier = Modifier.weight(1f),
            // Room above and below for a focused card's growth: the grid clips only along its scroll axis.
            contentPadding = PaddingValues(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Large),
            verticalArrangement = Arrangement.spacedBy(Spacing.Large),
        ) {
            itemsIndexed(state.consoles, key = { _, console -> console.id }) { index, console ->
                ConsoleCard(
                    console,
                    isRegistered = state.isRegistered(console.id),
                    onClick = { events.openConsole(console.id) },
                    modifier = Modifier
                        .then(if (index == 0) Modifier.focusRequester(firstConsoleFocus) else Modifier)
                        .then(if (console.id == returnToId) Modifier.focusRequester(returnFocus) else Modifier),
                )
            }
            // No key: the grid keeps its first visible item's key at the top, and the add card is first while nothing is
            // found yet, so with a key the consoles found later landed above the view (seen in the screenshots).
            item { AddCard(onClick = openForm, modifier = Modifier.focusRequester(addFocus)) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val muted = OrbisTheme.colors.textMuted
            if (state.consoles.isNotEmpty()) {
                Icon(OrbisIcons.Info, contentDescription = null, Modifier.size(16.dp), tint = muted)
                Text(stringResource(R.string.consoles_footer), style = MaterialTheme.typography.labelSmall, color = muted)
            }
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.consoles_keys), style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFamily), color = muted)
        }
    }
}

/** Eyebrow, title and a one-line summary; the actions sit at its right, or under it when they do not fit beside. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConsolesHeader(state: ConsolesUiState, searchFocus: FocusRequester, onSearch: () -> Unit, onReceiveFromPc: (() -> Unit)?) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(Spacing.Small),
        itemVerticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.padding(end = Spacing.Medium)) {
            Text(
                stringResource(R.string.app_name).uppercase(Locale.ROOT),
                style = type.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp),
                color = colors.brass,
            )
            Text(stringResource(R.string.consoles_title), style = type.headlineMedium, color = colors.ink)
            if (state.consoles.isNotEmpty()) {
                val ready = state.consoles.count { it.state == ConsoleState.Ready }
                val registered = state.consoles.count { state.isRegistered(it.id) }
                Text(
                    listOf(
                        pluralStringResource(R.plurals.consoles_count, state.consoles.size, state.consoles.size),
                        pluralStringResource(R.plurals.consoles_ready_count, ready, ready),
                        pluralStringResource(R.plurals.consoles_registered_count, registered, registered),
                    ).joinToString(" · "),
                    style = type.bodySmall,
                    color = colors.textMuted,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OrbisButton(onClick = onSearch, modifier = Modifier.focusRequester(searchFocus)) {
                HeaderAction(OrbisIcons.Refresh, stringResource(R.string.consoles_search_again))
            }
            if (onReceiveFromPc != null) OrbisButton(onClick = onReceiveFromPc) {
                HeaderAction(OrbisIcons.Laptop, stringResource(R.string.receive_from_pc))
            }
        }
    }
}

@Composable
private fun HeaderAction(icon: ImageVector, label: String) {
    Icon(icon, contentDescription = null, Modifier.size(20.dp))
    Spacer(Modifier.width(10.dp))
    Text(label, style = MaterialTheme.typography.labelMedium)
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

/** One focus target: the console's kind, state, name, address and whether this TV is registered on it. OK opens its page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConsoleCard(console: Console, isRegistered: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    val shape = MaterialTheme.shapes.medium
    Surface(
        onClick = onClick,
        modifier = modifier.height(CardHeight),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = cardColors(),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(FocusBorderWidth, colors.brass))),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(colors.brass.copy(alpha = 0.25f), 8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
    ) {
        Column(Modifier.fillMaxSize().glass(colors, shape).padding(20.dp)) {
            // A long state ("Desconhecido") goes under the kind when the card is narrow, instead of squeezing it.
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (console.isPs5) "PS5" else "PS4",
                    Modifier.padding(end = Spacing.Small),
                    style = type.headlineSmall.copy(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
                    color = colors.ink,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(console.state.dotColor(colors), CircleShape))
                    Spacer(Modifier.width(7.dp))
                    Text(stringResource(console.state.labelRes()), style = type.labelSmall, color = colors.textMuted)
                }
            }
            Text(console.name, Modifier.padding(top = 4.dp), style = type.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(console.address, style = AddressStyle, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            RegistrationChip(isRegistered)
        }
    }
}

@Composable
private fun RegistrationChip(isRegistered: Boolean) {
    val colors = OrbisTheme.colors
    val tint = if (isRegistered) colors.accent else colors.textMuted
    Row(
        Modifier
            .heightIn(min = 28.dp)
            .background(if (isRegistered) colors.accent.copy(alpha = 0.12f) else Color.Transparent, Pill)
            .border(1.dp, if (isRegistered) colors.accent.copy(alpha = 0.38f) else Color.White.copy(alpha = 0.14f), Pill)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isRegistered) Icon(OrbisIcons.Link, contentDescription = null, Modifier.size(16.dp), tint = tint)
        Text(
            stringResource(if (isRegistered) R.string.console_registered else R.string.console_unregistered),
            style = MaterialTheme.typography.labelSmall,
            color = tint,
        )
    }
}

/** The last card of the grid, dashed until focused: for a console the search did not find. */
@Composable
private fun AddCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OrbisTheme.colors
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = modifier
            .height(CardHeight)
            .onFocusChanged { focused = it.isFocused }
            .drawBehind {
                if (!focused) drawRoundRect(
                    Color.White.copy(alpha = 0.22f),
                    cornerRadius = CornerRadius(20.dp.toPx()),
                    style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))),
                )
            },
        shape = ClickableSurfaceDefaults.shape(MaterialTheme.shapes.medium),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.panel.copy(alpha = 0.14f),
            focusedContainerColor = colors.panel.copy(alpha = colors.panelOpacity),
            contentColor = colors.text,
            focusedContentColor = colors.text,
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(FocusBorderWidth, colors.brass))),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(colors.brass.copy(alpha = 0.25f), 8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
    ) {
        Column(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .background(colors.panel.copy(alpha = 0.7f), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(OrbisIcons.Plus, contentDescription = null, Modifier.size(24.dp)) }
            Text(stringResource(R.string.consoles_add_by_address), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            Text(
                stringResource(R.string.consoles_add_hint),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun cardColors() = ClickableSurfaceDefaults.colors(
    containerColor = Color.Transparent,
    focusedContainerColor = Color.Transparent,
    pressedContainerColor = Color.Transparent,
    contentColor = OrbisTheme.colors.text,
    focusedContentColor = OrbisTheme.colors.text,
    pressedContentColor = OrbisTheme.colors.text,
)

private fun ConsoleState.dotColor(c: OrbisColors) = when (this) {
    ConsoleState.Ready -> c.ok
    ConsoleState.Standby -> c.warn
    ConsoleState.Unknown -> c.textMuted
}

// Fits the add card's three lines at every interface size; the cards' buttons (next phase) will need more.
private val CardHeight = 220.dp
// 3 columns at Large and Medium, 4 at Small on a 1080p or 4K TV (docs/design.md).
private val CardMinWidth = 200.dp
private val Pill = RoundedCornerShape(50)
private val AddressStyle = TextStyle(fontFamily = MonoFamily, fontSize = 18.sp)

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
 * Single-line field for the remote: only Center (or a gamepad's A) opens the system keyboard, focus alone does not; Up
 * and Down always leave the field, Left and Right move the cursor. The keyboard's Done calls [onSubmit]; with no [onSubmit] it shows Next.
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
    // Set by Center; the field starts its input session (and the keyboard) only once it is set, and focus loss clears it.
    var typing by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.small
    BasicTextField(
        state = state,
        modifier = modifier
            .width(TextFieldWidth)
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused; if (!it.isFocused) typing = false }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
                    Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
                    Key.DirectionCenter -> true.also { if (typing) keyboard?.show() else typing = true }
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
            // Focus alone must not pop the system keyboard over the screen (seen on a TV): only Center opens it.
            showKeyboardOnFocus = typing,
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
