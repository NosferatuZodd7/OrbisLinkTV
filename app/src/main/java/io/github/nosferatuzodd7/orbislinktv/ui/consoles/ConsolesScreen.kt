package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.outlined
import io.github.nosferatuzodd7.orbislinktv.ui.theme.own
import io.github.nosferatuzodd7.orbislinktv.session.PreviewStore
import io.github.nosferatuzodd7.orbislinktv.session.StreamSettingsStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.StreamSettings
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopBar
import io.github.nosferatuzodd7.orbislinktv.ui.session.LoginPinPrompt
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.session.LastSession
import io.github.nosferatuzodd7.orbislinktv.session.LastSessionStore
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopInset
import io.github.nosferatuzodd7.orbislinktv.ui.theme.DotShape
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusBorderWidth
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.overscanPadding
import androidx.compose.ui.unit.LayoutDirection

/** What the Consoles screen asks for; [ConsolesViewModel] does it. Defaults do nothing, for previews. */
interface ConsolesEvents {
    fun searchAgain() {}
    /** The focus moved on: what came of a search that has ended is no longer told. */
    fun searchSeen() {}
    fun openAddForm() {}
    fun closeAddForm() {}
    fun submitAddress(input: String) {}
    fun openConsole(consoleId: String) {}
    /** Asks a console again which enabler it runs, unless that is already under way. */
    fun lookAgain(consoleId: String) {}
    /** Asks [console] once more, then [open]s its Store, or says on the hero that it is no longer unlocked. */
    fun openStore(console: Console, open: (Console) -> Unit) {}
    /** As [openStore], for its trophies. */
    fun openTrophies(console: Console, open: (Console) -> Unit) {}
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
    /** Play: Remote Play from the hero, which stays on screen; [from] is its tile's bounds in the window and [art] its picture, where the launch grows from. */
    fun connect(console: Console, from: Rect?, art: ImageBitmap?) {}
    /** Back while connecting. */
    fun cancelConnect() {}
    fun submitLoginPin(pin: CharArray) {}
}

/** The sheet's action that opened the level now closing: where Back from it lands. */
private enum class SheetOpener { Forget, Stream, Others }

/** A Remote Play launch from the billboard, from Play until it streams or ends. */
data class Launching(
    val consoleId: String,
    /** Back was pressed: the session is stopping. */
    val cancelling: Boolean = false,
    /** The console asks for its sign-in passcode (true: the last one was refused); null when it does not. */
    val pinRetry: Boolean? = null,
    /** The console is still waking, or it has just woken: nothing connects yet. */
    val waiting: Boolean = false,
)

@Composable
fun ConsolesRoute(
    viewModel: ConsolesViewModel,
    modifier: Modifier = Modifier,
    /** The Remote Play session's state: how it ended shows on its console's hero. */
    session: SessionState = SessionState.Idle,
    launching: Launching? = null,
    onPlay: (Console, Rect?, ImageBitmap?) -> Unit = { _, _, _ -> },
    onCancelPlay: () -> Unit = {},
    onSubmitLoginPin: (CharArray) -> Unit = {},
    hevcDecoderAvailable: () -> Boolean = { false },
    controllerConnected: Boolean = true,
    onReceiveFromPc: (() -> Unit)? = null,
    onOpenPayloads: (Console) -> Unit = {},
    onOpenNova: ((Console) -> Unit)? = null,
    onRemoveTip: (() -> Unit)? = null,
    onOpenStore: ((Console) -> Unit)? = null,
    onOpenTrophies: ((Console) -> Unit)? = null,
    onOpenOthers: ((Console) -> Unit)? = null,
) {
    val state by viewModel.state.collectAsState()
    val events = remember(viewModel, onPlay, onCancelPlay, onSubmitLoginPin) {
        object : ConsolesEvents by viewModel {
            override fun connect(console: Console, from: Rect?, art: ImageBitmap?) = onPlay(console, from, art)
            override fun cancelConnect() = onCancelPlay()
            override fun submitLoginPin(pin: CharArray) = onSubmitLoginPin(pin)
        }
    }
    // How a session ended is said once: not again after another tab, or after the app was away (Home, sleep). Taken only
    // while the billboard is resumed: an ending in the frame the stream opens over it is taken back here, not lost.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val resumed = lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(session, resumed) { if (resumed) viewModel.sessionChanged(session) }
    DisposableEffect(viewModel, lifecycle) {
        val stopped = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) viewModel.clearEnded() }
        lifecycle.addObserver(stopped)
        onDispose {
            lifecycle.removeObserver(stopped)
            viewModel.clearEnded()
        }
    }
    val context = LocalContext.current.applicationContext
    val lastSessions = remember { LastSessionStore.create(context) }
    val previews = remember { PreviewStore.create(context) }
    val streamStore = remember { StreamSettingsStore.create(context) }
    var settings by remember { mutableStateOf(streamStore.load()) }
    // A scan of the TV's codecs: once, when a PS5's sheet first needs it, not on every recomposition.
    val hevcDecoder = remember { lazy { hevcDecoderAvailable() } }
    ConsolesScreen(
        state, events, modifier, onReceiveFromPc, onOpenPayloads, onOpenNova, lastSessions::load, onRemoveTip, previews,
        launching = launching,
        streamSettings = settings,
        onStreamSettingsChange = { settings = it; streamStore.save(it) },
        hevcAllowed = { it.isPs5 && hevcDecoder.value },
        noController = !controllerConnected,
        onOpenStore = onOpenStore?.let { open -> { console -> viewModel.openStore(console, open) } },
        onOpenTrophies = onOpenTrophies?.let { open -> { console -> viewModel.openTrophies(console, open) } },
        onOpenOthers = onOpenOthers,
    )
}

/**
 * Home screen: the billboard (the hero console over the backdrop and the row of consoles under it), the registration
 * page of an unregistered console, or the add-by-address form. The VM's selected console is the hero: what Play, Wake,
 * Register and Forget act on. Consoles are never removed while the screen lives.
 */
@Composable
fun ConsolesScreen(
    state: ConsolesUiState,
    events: ConsolesEvents,
    modifier: Modifier = Modifier,
    onReceiveFromPc: (() -> Unit)? = null,
    onOpenPayloads: (Console) -> Unit = {},
    onOpenNova: ((Console) -> Unit)? = null,
    lastSession: (String) -> LastSession? = { null },
    /** Turns the tip about OrbisLink for PC off; null: no tip at all. */
    onRemoveTip: (() -> Unit)? = null,
    /** The consoles' last screens and game icons; null: the Orbit art only. */
    previews: PreviewStore? = null,
    launching: Launching? = null,
    /** The stream settings, app-wide, as stored; More > Stream settings changes them. */
    streamSettings: StreamSettings = StreamSettings(),
    onStreamSettingsChange: (StreamSettings) -> Unit = {},
    /** Whether HEVC can be chosen for this console: a PS5 and a TV with an HEVC decoder. */
    hevcAllowed: (Console) -> Boolean = { false },
    noController: Boolean = false,
    /** The Store of an unlocked console; null: never offered. */
    onOpenStore: ((Console) -> Unit)? = null,
    /** The trophies of a console; null, as in the app until they have their page: not offered. */
    onOpenTrophies: ((Console) -> Unit)? = null,
    /** What other devices do on a console; null: never offered. */
    onOpenOthers: ((Console) -> Unit)? = null,
) {
    val focus = remember { BillboardFocus() }
    val fieldFocus = remember { FocusRequester() }
    val receiveFocus = remember { FocusRequester() }
    // Tracks the current registration step's primary control, so a step change restores focus into the form.
    val formFocus = remember { FocusRequester() }
    val cancelForgetAllFocus = remember { FocusRequester() }
    val forgetAllFocus = remember { FocusRequester() }
    val form = state.addForm
    val selected = state.selected
    val hero = selected?.let { s -> state.consoles.firstOrNull { it.id == s.consoleId } }
    // Its FTP server is where they say it.
    val offersOthers = onOpenOthers != null && hero?.state == ConsoleState.Ready && (state.unlocks[hero.id] as? Unlock.Hen)?.ftpSilent == false
    var registering by rememberSaveable { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf(false) }
    var tipSheet by rememberSaveable { mutableStateOf(false) }
    // Back from the forget confirmation lands on Forget again, not on the sheet's first action; likewise from Stream
    // settings. One opener, the last one used: Forget then Stream settings returns to Stream settings.
    var sheetOpener by rememberSaveable { mutableStateOf<SheetOpener?>(null) }
    var streamLevel by rememberSaveable { mutableStateOf(false) }
    val showRegistration = registering && hero != null && !state.isRegistered(hero.id)
    // Where the focus goes back to when a page or the sheet closes; null: the primary slot.
    var returnTo by remember { mutableStateOf<FocusRequester?>(null) }
    // The address last submitted in the add form, until the form closes.
    var added by remember { mutableStateOf<String?>(null) }

    // The first hero: the console most likely to be played (ready and registered, else the last one played, else the first).
    LaunchedEffect(state.consoles, state.registeredIds, selected == null) {
        if (selected == null && state.consoles.isNotEmpty()) events.openConsole(launchHero(state, lastSession).id)
    }

    val openForm = { from: FocusRequester ->
        returnTo = from
        events.openAddForm()
    }
    val closeForm = {
        added = null
        events.closeAddForm()
    }
    // A successful add closes the form by itself: the console just added (or found again) becomes the hero.
    LaunchedEffect(form == null) {
        val address = added ?: return@LaunchedEffect
        if (form != null) return@LaunchedEffect
        added = null
        state.consoles.firstOrNull { it.address == address }?.let { events.openConsole(it.id) }
    }
    val openSheet = { consoleId: String, from: FocusRequester ->
        if (selected?.consoleId != consoleId) events.openConsole(consoleId)
        returnTo = from
        sheet = true
    }
    val closeSheet = {
        if (selected?.confirmingForget == true) events.cancelForget()
        sheet = false
        sheetOpener = null
        streamLevel = false
    }
    BackHandler(enabled = form != null, onBack = closeForm)
    BackHandler(enabled = showRegistration) {
        returnTo = hero?.let { focus.tile(it.id) }
        registering = false
    }
    // One level at a time: Stream settings and the confirmation go back to the sheet, the sheet to the billboard.
    BackHandler(enabled = sheet) {
        when {
            streamLevel -> streamLevel = false
            selected?.confirmingForget == true -> events.cancelForget()
            else -> closeSheet()
        }
    }
    val closeTip = {
        returnTo = focus.tip
        tipSheet = false
    }
    BackHandler(enabled = tipSheet, onBack = closeTip)

    val onBillboard = !state.confirmingForgetAll && !sheet && !tipSheet && !showRegistration && form == null
    val entry = when {
        state.confirmingForgetAll -> cancelForgetAllFocus
        tipSheet -> focus.tipClose
        sheet && selected?.confirmingForget == true -> focus.sheetCancel
        sheet && streamLevel -> focus.streamFirst
        sheet -> when (sheetOpener) {
            SheetOpener.Forget -> focus.sheetForget
            SheetOpener.Stream -> focus.sheetStream
            SheetOpener.Others -> if (offersOthers) focus.sheetOthers else focus.sheet
            null -> focus.sheet
        }
        showRegistration -> if (onReceiveFromPc != null) receiveFocus else formFocus
        form != null -> fieldFocus
        else -> returnTo ?: focus.primary
    }
    val pageKey = listOf(state.confirmingForgetAll, sheet, selected?.confirmingForget == true, showRegistration, form != null, tipSheet, streamLevel)
    var composedBefore by remember { mutableStateOf(false) }
    LaunchedEffect(pageKey) {
        if (!showRegistration) registering = false
        // Not on the first composition: coming back to the tab must leave the focus on the tabs.
        if (composedBefore) {
            // A request from outside the screen is sent to the restorer's fallback (the form), so step in first.
            if (entry == receiveFocus) formFocus.requestFocus()
            entry.requestFocus()
            if (onBillboard) returnTo = null
        }
        composedBefore = true
    }

    // The placeholders take no focus, so the launch focus stays on the top bar while they show: once the consoles have
    // answered it moves to the primary slot, as it does when they answer at once. Not if the focus is in the screen.
    var screenHasFocus by remember { mutableStateOf(false) }
    var waitedForLoad by remember { mutableStateOf(state.loading) }
    LaunchedEffect(state.loading) {
        if (state.loading || !waitedForLoad) return@LaunchedEffect
        waitedForLoad = false
        withFrameNanos {} // the primary slot is placed
        if (!screenHasFocus) focus.primary.requestFocus()
    }

    Box(modifier.fillMaxSize().onFocusChanged { screenHasFocus = it.hasFocus }.focusRestorer(if (showRegistration) formFocus else entry).focusGroup()) {
        when {
            form != null -> AddConsolePage(
                form,
                fieldFocus,
                onSubmit = {
                    added = it.trim()
                    events.submitAddress(it)
                },
                onCancel = closeForm,
            )
            showRegistration && hero != null -> RegistrationPage(
                console = hero,
                selected = selected,
                savedAccounts = state.savedAccounts,
                primaryFocus = receiveFocus,
                formFocus = formFocus,
                events = events,
                onReceiveFromPc = onReceiveFromPc,
            )
            else -> Billboard(
                state = state,
                hero = hero,
                focus = focus,
                events = events,
                lastSession = lastSession,
                storeBanner = state.storeError?.let { error ->
                    {
                        StoreBanner(
                            error, state.confirmingForgetAll, cancelForgetAllFocus, forgetAllFocus, events,
                            // Cancel goes back to the button that asked; once confirmed the banner goes, so the primary slot.
                            onAskForgetAll = { returnTo = forgetAllFocus; events.askForgetAll() },
                            onForgetAll = { returnTo = null; events.forgetAll() },
                        )
                    }
                },
                onRegister = { registering = true },
                onOpenForm = openForm,
                onOpenSheet = openSheet,
                onReceiveFromPc = onReceiveFromPc,
                onOpenPayloads = onOpenPayloads,
                onOpenNova = onOpenNova,
                onOpenTip = onRemoveTip?.let { { tipSheet = true } },
                onOpenStore = onOpenStore,
                onOpenTrophies = onOpenTrophies,
                previews = previews,
                launching = launching,
                noController = noController,
            )
        }
        if (tipSheet && form == null && !showRegistration) {
            PcTipSheet(
                closeFocus = focus.tipClose,
                onClose = closeTip,
                onDontShow = {
                    returnTo = focus.lastTile ?: focus.primary
                    tipSheet = false
                    onRemoveTip?.invoke()
                },
            )
        }
        if (sheet && hero != null && form == null && !showRegistration) {
            ConsoleSheet(
                console = hero,
                state = state,
                focus = focus,
                onWake = { events.wake(); closeSheet() },
                onRegister = { closeSheet(); registering = true },
                onAskForget = { sheetOpener = SheetOpener.Forget; events.askForget() },
                onCancelForget = events::cancelForget,
                onForget = { events.forget(); returnTo = focus.primary; sheet = false; sheetOpener = null },
                onClose = closeSheet,
                streamLevel = streamLevel,
                settings = streamSettings,
                hevcAllowed = hevcAllowed(hero),
                onOpenStream = { sheetOpener = SheetOpener.Stream; streamLevel = true },
                onCloseStream = { streamLevel = false },
                onSettingsChange = onStreamSettingsChange,
                onOpenOthers = if (offersOthers) ({ sheetOpener = SheetOpener.Others; onOpenOthers!!(hero) }) else null,
            )
        }
        // The console's sign-in passcode while connecting from the billboard, over it like a sheet; the focus kept inside.
        launching?.pinRetry?.let { retry ->
            PinOverlay { LoginPinPrompt(retry = retry, onSubmit = events::submitLoginPin, onCancel = events::cancelConnect) }
        }
    }
    // The passcode sent (or the launch over): back on the primary slot, which still shows the progress.
    val pin = launching?.pinRetry != null
    val pinShown = remember { booleanArrayOf(false) }
    LaunchedEffect(pin) {
        if (!pin && pinShown[0]) focus.primary.requestFocus()
        pinShown[0] = pin
    }
}

/** Keeps the focus inside [content], which covers the top bar too. */
@Composable
private fun PinOverlay(content: @Composable () -> Unit) {
    val bar = LocalTopBar.current
    DisposableEffect(bar) {
        bar.covered = true
        onDispose { bar.covered = false }
    }
    val overscan = overscanPadding()
    // To the screen's edges, past the overscan margins, as the sheet's dim does.
    Box(
        Modifier
            .bleed(overscan.calculateLeftPadding(LayoutDirection.Ltr), overscan.calculateBottomPadding(), overscan.calculateTopPadding())
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup(),
    ) { content() }
}

/** The console the billboard opens on: ready and registered, else the one played last, else the first found. */
internal fun launchHero(state: ConsolesUiState, lastSession: (String) -> LastSession?): Console =
    state.consoles.firstOrNull { it.state == ConsoleState.Ready && state.isRegistered(it.id) }
        ?: state.consoles.maxByOrNull { lastSession(it.id)?.endedAt ?: Long.MIN_VALUE }?.takeIf { lastSession(it.id) != null }
        ?: state.consoles.first()

/** Store failures: unreadable offers to forget every registration, after a confirmation; unavailable offers retry only. */
@Composable
private fun StoreBanner(
    error: ConsolesError,
    confirming: Boolean,
    cancelFocus: FocusRequester,
    forgetAllFocus: FocusRequester,
    events: ConsolesEvents,
    onAskForgetAll: () -> Unit,
    onForgetAll: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        ErrorText(stringResource(if (confirming) R.string.store_forget_all_question else error.messageRes()))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            when {
                confirming -> {
                    OrbisButton(onClick = events::cancelForgetAll, modifier = Modifier.focusRequester(cancelFocus)) {
                        Text(stringResource(R.string.consoles_add_cancel))
                    }
                    OrbisButton(onClick = onForgetAll) { Text(stringResource(R.string.store_forget_all_confirm)) }
                }
                error == ConsolesError.StoreUnreadable ->
                    OrbisButton(onClick = onAskForgetAll, modifier = Modifier.focusRequester(forgetAllFocus)) { Text(stringResource(R.string.store_forget_all)) }
                else -> OrbisButton(onClick = events::loadRegistrations) { Text(stringResource(R.string.store_retry)) }
            }
        }
    }
}

/** The add-by-address form, as a page of its own under the top bar. */
@Composable
private fun AddConsolePage(form: AddConsoleForm, fieldFocus: FocusRequester, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
    Column(Modifier.padding(top = LocalTopInset.current), verticalArrangement = Arrangement.spacedBy(Spacing.Large)) {
        PageTitle(stringResource(R.string.consoles_add_by_address), Sign.Consoles)
        AddConsoleFormContent(form, fieldFocus, onSubmit, onCancel)
    }
}

internal fun ConsoleState.labelRes() = when (this) {
    ConsoleState.Ready -> R.string.console_ready
    ConsoleState.Standby -> R.string.console_standby
    ConsoleState.Unknown -> R.string.console_unknown
}

internal val Console.kind get() = if (isPs5) "PS5" else "PS4"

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
        val label = stringResource(R.string.consoles_address_label)
        Text(label)
        RemoteTextField(
            address,
            keyboardType = KeyboardType.Uri,
            readOnly = form.isAdding,
            focusRequester = fieldFocus,
            onSubmit = submit,
            // Down from the wide field goes to Add, not to whichever button is nearer its centre.
            modifier = Modifier.focusProperties { down = confirmFocus }.semantics { contentDescription = label },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            // Stays enabled while adding: a disabled button would drop the focus; the view model ignores a second submit.
            OrbisButton(onClick = submit, modifier = Modifier.focusRequester(confirmFocus), main = true) { Text(stringResource(R.string.consoles_add_confirm)) }
            OrbisButton(onClick = onCancel) { Text(stringResource(R.string.consoles_add_cancel)) }
        }
        when {
            form.isAdding -> Text(stringResource(R.string.consoles_adding, form.address))
            form.error != null -> ErrorText(form.error.message(form.address))
        }
    }
}

/**
 * Single-line field for the remote: only OK (Center, a gamepad's A, or the Enter some remotes send) opens the system
 * keyboard, focus alone does not; Up and Down always leave the field, Left and Right move the cursor. The keyboard's Done
 * calls [onSubmit]; with no [onSubmit] it shows Next.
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
    val colors = OrbisTheme.colors
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    // Set by OK; the field starts its input session (and the keyboard) only once it is set, and focus loss clears it.
    var typing by remember { mutableStateOf(false) }
    // Whether the Enter now held is one that opens the keyboard: its repeats and its release are not Done.
    var opening by remember { mutableStateOf(false) }
    // The text last sent and still here: it was refused, so the next Enter opens the keyboard to correct it.
    var sent by remember { mutableStateOf<String?>(null) }
    val open = { if (typing) keyboard?.show() else typing = true }
    val shape = MaterialTheme.shapes.small
    BasicTextField(
        state = state,
        modifier = modifier
            .width(TextFieldWidth)
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused; if (!it.isFocused) typing = false }
            .onPreviewKeyEvent { event ->
                if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        opening = !typing || state.text.toString() == sent
                        if (!readOnly) sent = null // still being tried: it may yet be refused
                        if (opening) open()
                    }
                    return@onPreviewKeyEvent opening
                }
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
                    Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
                    Key.DirectionCenter -> true.also { open() }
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
            // Focus alone must not pop the system keyboard over the screen (seen on a TV): only OK opens it.
            showKeyboardOnFocus = typing,
        ),
        onKeyboardAction = onSubmit?.let { submit -> { sent = state.text.toString(); submit() } },
        decorator = { inner ->
            Box(
                Modifier
                    .background(colors.field, shape)
                    .then(if (colors.own) Modifier.border(FocusBorderWidth, if (focused) colors.ring else Color.Transparent, shape) else Modifier.outlined({ focused }, shape, colors.fieldEdge))
                    .padding(Spacing.Medium),
            ) { inner() }
        },
    )
}

private val TextFieldWidth = 360.dp

@Composable
internal fun Message(text: String, isError: Boolean = false) {
    if (isError) ToneText(text, OrbisTheme.colors.error, style = MaterialTheme.typography.titleMedium)
    else Text(text, style = MaterialTheme.typography.titleMedium)
}

/** A message whose words the app's own look writes in [tone]; in a theme they keep the normal ink, and only the mark before them has it. */
@Composable
internal fun ToneText(text: String, tone: Color, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, maxLines: Int = Int.MAX_VALUE) {
    if (OrbisTheme.colors.own) Text(text, modifier, style = style, color = tone, maxLines = maxLines) else MarkedText(text, tone, modifier, style, maxLines)
}

/** An error: a red dot and the message in white (a state colour marks the state, it does not carry the text). */
@Composable
internal fun ErrorText(text: String, modifier: Modifier = Modifier) = MarkedText(text, OrbisTheme.colors.error, modifier, LocalTextStyle.current)

@Composable
private fun MarkedText(text: String, tone: Color, modifier: Modifier, style: TextStyle, maxLines: Int = Int.MAX_VALUE) {
    Row(modifier, verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 8.dp).size(10.dp).background(tone, DotShape))
        Spacer(Modifier.width(10.dp))
        Text(text, style = style, maxLines = maxLines)
    }
}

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
    ConsolesError.NotReady -> R.string.error_not_ready
    ConsolesError.Rejected -> R.string.error_rejected
    ConsolesError.NotRegistered -> R.string.error_not_registered
    ConsolesError.RemotePlayUnavailable -> R.string.error_remote_play_unavailable
    ConsolesError.NeverWoke -> R.string.error_never_woke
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
private fun ConsolesRegisteredHeroPreview() =
    Preview(ConsolesUiState(consoles = SampleConsoles, registeredIds = setOf(SampleConsoles[0].id), selected = SelectedConsole(SampleConsoles[0].id)))

@Preview(device = Devices.TV_1080p)
@Composable
private fun ConsolesStandbyHeroPreview() = Preview(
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
