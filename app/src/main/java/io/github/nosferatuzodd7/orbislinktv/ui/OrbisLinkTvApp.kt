package io.github.nosferatuzodd7.orbislinktv.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.annotation.StringRes
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.tv.material3.Glow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.SemanticsPropertyKey
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageSign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.own
import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.RemotePlaySession
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerManager
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.PadButton
import io.github.nosferatuzodd7.orbislinktv.session.PadLayouts
import io.github.nosferatuzodd7.orbislinktv.session.PreviewStore
import io.github.nosferatuzodd7.orbislinktv.session.StreamSettingsStore
import io.github.nosferatuzodd7.orbislinktv.session.rememberMicrophoneSetting
import io.github.nosferatuzodd7.orbislinktv.ui.settings.MicrophoneTest
import io.github.nosferatuzodd7.orbislinktv.ui.settings.ControllerTestScreen
import io.github.nosferatuzodd7.orbislinktv.ui.session.ControllersScreen
import io.github.nosferatuzodd7.orbislinktv.ui.session.StreamRoute
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.psnAccountStore
import io.github.nosferatuzodd7.orbislinktv.credentialStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer.RegistrationReceiver
import io.github.nosferatuzodd7.orbislinktv.transfer.ReceiveTransferRoute
import io.github.nosferatuzodd7.orbislinktv.transfer.ReceiveTransferViewModel
import io.github.nosferatuzodd7.orbislinktv.transfer.TvNameScreen
import io.github.nosferatuzodd7.orbislinktv.transfer.TvNameStore
import io.github.nosferatuzodd7.orbislinktv.transferOffered
import io.github.nosferatuzodd7.orbislinktv.novaChoices
import io.github.nosferatuzodd7.orbislinktv.novaOffered
import io.github.nosferatuzodd7.orbislinktv.novaStore
import io.github.nosferatuzodd7.orbislinktv.novaTransport
import io.github.nosferatuzodd7.orbislinktv.nova.NovaClient
import io.github.nosferatuzodd7.orbislinktv.novasetup.NOVA_CLIENT_NAME
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaRoute
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaViewModel
import io.github.nosferatuzodd7.orbislinktv.ui.about.AboutScreen
import io.github.nosferatuzodd7.orbislinktv.ui.about.CreditsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.about.credits
import io.github.nosferatuzodd7.orbislinktv.ui.about.noticesText
import io.github.nosferatuzodd7.orbislinktv.ui.about.LicenseScreen
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesRoute
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Launching
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.label
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesViewModel
import io.github.nosferatuzodd7.orbislinktv.ui.settings.PsnAccountsRoute
import io.github.nosferatuzodd7.orbislinktv.ui.settings.PsnAccountsViewModel
import io.github.nosferatuzodd7.orbislinktv.ui.settings.SettingsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.settings.StorageRoute
import io.github.nosferatuzodd7.orbislinktv.ui.settings.StorageViewModel
import io.github.nosferatuzodd7.orbislinktv.consoleStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.store.OfficialTools
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreJobs
import io.github.nosferatuzodd7.orbislinktv.store.storeOffered
import io.github.nosferatuzodd7.orbislinktv.storeDir
import io.github.nosferatuzodd7.orbislinktv.ui.store.OthersRoute
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreRoute
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreViewModel
import io.github.nosferatuzodd7.orbislinktv.trophiesReadable
import io.github.nosferatuzodd7.orbislinktv.trophyFtpFactory
import io.github.nosferatuzodd7.orbislinktv.ui.trophies.TrophiesRoute
import io.github.nosferatuzodd7.orbislinktv.ui.trophies.TrophiesViewModel
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.PayloadsRoute
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.PayloadsViewModel
import io.github.nosferatuzodd7.orbislinktv.ui.settings.UpdatesScreen
import io.github.nosferatuzodd7.orbislinktv.ui.settings.UpdatesViewModel
import io.github.nosferatuzodd7.orbislinktv.updates.UpdateChannelStore
import io.github.nosferatuzodd7.orbislinktv.updates.updatesFactory
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Appearance
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PillShape
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Scrims
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Theme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.ThemeBackdrop
import io.github.nosferatuzodd7.orbislinktv.ui.theme.display
import io.github.nosferatuzodd7.orbislinktv.ui.theme.focusLook
import androidx.compose.ui.unit.sp
import io.github.nosferatuzodd7.orbislinktv.ui.theme.outlined
import io.github.nosferatuzodd7.orbislinktv.ui.theme.rememberFocused
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.panel
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Backdrop
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbitBackground
import io.github.nosferatuzodd7.orbislinktv.ui.theme.ambientBackground
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asWritten
import io.github.nosferatuzodd7.orbislinktv.ui.theme.overscanPadding
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class TopLevel(val route: String, @param:StringRes val label: Int, val icon: ImageVector) {
    Consoles("consoles", R.string.nav_consoles, OrbisIcons.Gamepad),
    Settings("settings", R.string.nav_settings, OrbisIcons.Settings),
    About("about", R.string.nav_about, OrbisIcons.Info),
}

private const val LICENSE_ROUTE = "about/license"
private const val NOTICES_ROUTE = "about/notices"
private const val CREDITS_ROUTE = "about/credits"
private const val STREAM_ROUTE = "consoles/stream"
private const val CONTROLLERS_ROUTE = "settings/controllers"
private const val CONTROLLER_TEST_ROUTE = "settings/controller-test"
private const val UPDATES_ROUTE = "settings/updates"
private const val ACCOUNTS_ROUTE = "settings/accounts"
private const val STORAGE_ROUTE = "settings/storage"
private const val TV_NAME_ROUTE = "settings/tv-name"
private const val RECEIVE_ROUTE = "consoles/receive"
private const val PAYLOADS_ROUTE = "consoles/payloads"
private const val NOVA_ROUTE = "consoles/nova"
private const val STORE_ROUTE = "consoles/store"
private const val TROPHIES_ROUTE = "consoles/trophies"
private const val OTHERS_ROUTE = "consoles/others"

/**
 * Whether focusing the tab at [tabRoute] leaves [currentRoute]. Not for the tab the screen belongs to: when a
 * screen's focused control goes away (a button replaced by "Downloading…"), focus falls to that tab, and opening it
 * would close the screen and cancel its work. Back still leaves the screen.
 */
internal fun tabFocusNavigates(currentRoute: String?, tabRoute: String): Boolean = topLevelOf(currentRoute).route != tabRoute

private fun topLevelOf(route: String?) = when (route) {
    LICENSE_ROUTE, NOTICES_ROUTE, CREDITS_ROUTE -> TopLevel.About
    CONTROLLERS_ROUTE, CONTROLLER_TEST_ROUTE, UPDATES_ROUTE, ACCOUNTS_ROUTE, STORAGE_ROUTE, TV_NAME_ROUTE -> TopLevel.Settings
    else -> TopLevel.entries.firstOrNull { it.route == route } ?: TopLevel.Consoles
}

/** Routes below a tab: they put focus on their own first control, not on the tab. */
private val subRoutes =
    setOf(LICENSE_ROUTE, NOTICES_ROUTE, CREDITS_ROUTE, STREAM_ROUTE, CONTROLLERS_ROUTE, CONTROLLER_TEST_ROUTE, UPDATES_ROUTE, ACCOUNTS_ROUTE, STORAGE_ROUTE, TV_NAME_ROUTE, RECEIVE_ROUTE, PAYLOADS_ROUTE, NOVA_ROUTE, STORE_ROUTE, TROPHIES_ROUTE, OTHERS_ROUTE)

/** How long a tab keeps the focus before its section is built: passing over a tab builds nothing. */
internal const val TAB_DEBOUNCE_MS = 250L

/**
 * App shell: the top bar plus the screen of the selected section. A tab that keeps the focus for [TAB_DEBOUNCE_MS] opens
 * (TV convention); Down on it opens it at once and enters the screen. Top-level screens sit right above Consoles in the
 * back stack. Back on a screen goes to the top bar; on the bar it returns to Consoles and, from Consoles, goes to the
 * system, which leaves the app.
 */
@Composable
fun OrbisLinkTvApp(
    uiSize: UiSize = UiSize.Medium,
    onUiSizeChange: (UiSize) -> Unit = {},
    appearance: Appearance = Appearance(),
    onAppearanceChange: (Appearance) -> Unit = {},
) {
    val navController = rememberNavController()
    // Experimental and off by default: without it no button, Settings item or route reaches the transfer receiver.
    // Read directly (not remembered) so R8 can see it is false in a release build without the receiver and drop it.
    val transfer = transferOffered()
    // Likewise the experimental NOVA page: without it no button or route reaches the NOVA client.
    val nova = novaOffered()
    val route = navController.currentBackStackEntryAsState().value?.destination?.route
    val selected = topLevelOf(route)
    val tabFocus = remember { TopLevel.entries.map { FocusRequester() } }
    // Down from the bar goes into the screen at its first control (or where it was left), not the nearest one.
    val screenFocus = remember { FocusRequester() }

    var screenHasFocus by remember { mutableStateOf(false) }
    // The bar steps aside on a full-height screen (one that scrolls under it) when that screen is scrolled or its focus
    // is below a line: from where the focus is now, never from where it has been, so the same control always gives
    // the same bar.
    var focusedTop by remember { mutableFloatStateOf(0f) }
    val topBar = remember { TopBarState() }
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val fullHeight = route in fullHeightRoutes
    val barHidden = screenHasFocus && (topBar.covered || topBar.steps ?: (fullHeight && (topBar.scrolled || focusedTop > (topBar.hideBelow ?: (windowHeight * 0.35f)))))
    val focusedTopReader = remember { FocusedTop() }
    val frames = rememberCoroutineScope()
    // After the frame that placed it: a control focused by a request (a page opening, Back) may not be placed yet.
    fun readFocusedTop() {
        frames.launch {
            withFrameNanos {}
            focusedTop = focusedTopReader.read() ?: return@launch
        }
    }
    // Down on a tab whose section is not built yet: build it now, then enter it.
    val enterAfterOpen = remember { booleanArrayOf(false) }
    // Back from a page below a tab lands in that tab's screen, where it was left (the button that opened the page);
    // anything else that shows a tab's screen ends on the tab, so focus is never lost with a removed screen.
    val previousRoute = remember { arrayOfNulls<String>(1) }
    // Whether the screen now shown was reached by Back from a page above it (rememberOpeners): not from a tab.
    val backFromPage = remember { booleanArrayOf(false) }
    LaunchedEffect(route) {
        val backFromSubRoute = previousRoute[0] in subRoutes && topLevelOf(previousRoute[0]) == selected
        backFromPage[0] = backFromSubRoute || route in subRoutes
        val launch = previousRoute[0] == null && route == TopLevel.Consoles.route
        previousRoute[0] = route
        // At launch the focus is on the billboard's primary slot (Play), one press from the game.
        if (launch || (enterAfterOpen[0] && route !in subRoutes)) {
            enterAfterOpen[0] = false
            // The new screen replaces the old one and places its controls over the next frames.
            repeat(3) { withFrameNanos {} }
            screenFocus.requestFocus()
            withFrameNanos {}
            if (screenHasFocus) return@LaunchedEffect
        }
        if (route !in subRoutes) {
            // A screen puts the focus back on the control that opened the page itself (rememberOpeners), a frame after
            // it is composed; one without (Consoles) is entered at its own entry point.
            if (backFromSubRoute) repeat(3) { withFrameNanos {} }
            // Twice: from the page, the bar gives the first one to the tab it remembers, which would open that tab again.
            if (!backFromSubRoute || !(screenHasFocus || screenFocus.requestFocus())) repeat(2) { tabFocus[selected.ordinal].requestFocus() }
        }
    }

    // On a tab's own screen Back goes to the top bar first; from the bar, the NavHost takes it back to Consoles,
    // and on Consoles the system leaves the app. Called inside each tab's destination: after the NavHost's handler, so
    // it comes first, and before the screen's own (a form, a console's page), which still come before it.
    @Composable
    fun BackToMenu(tab: TopLevel) = BackHandler(enabled = screenHasFocus) { tabFocus[tab.ordinal].requestFocus() }

    val scope = rememberCoroutineScope()
    val pendingTab = remember { arrayOfNulls<Job>(1) }

    fun open(destination: TopLevel) {
        pendingTab[0]?.cancel()
        if (!tabFocusNavigates(navController.currentDestination?.route, destination.route)) return
        navController.navigate(destination.route) {
            popUpTo(navController.graph.startDestinationId)
            launchSingleTop = true
        }
    }

    fun focusTab(destination: TopLevel) {
        pendingTab[0]?.cancel()
        if (!tabFocusNavigates(navController.currentDestination?.route, destination.route)) return
        // Counted in frames, not with delay(): the wait is the frame clock's, like every other motion on screen.
        pendingTab[0] = scope.launch {
            delay(TAB_DEBOUNCE_MS)
            open(destination)
        }
    }

    // Down before the tab's section was built: build it at once, and the screen takes the focus when it is there.
    fun enterTab(destination: TopLevel): Boolean {
        if (pendingTab[0]?.isActive != true) return false
        enterAfterOpen[0] = true
        open(destination)
        return true
    }

    val context = LocalContext.current.applicationContext
    val controllers = remember { RemotePlaySession.controllers(context) }
    val padLayouts = remember { RemotePlaySession.padLayouts(context) }
    val coordinator = remember { RemotePlaySession.coordinator(context) }
    val session by coordinator.state.collectAsState()
    val streamSettings = remember { StreamSettingsStore.create(context) }
    val microphone = rememberMicrophoneSetting(streamSettings)
    // A launch from the billboard: from Play until the stream shows, or the session ends first.
    var launch by remember { mutableStateOf<Launch?>(null) }
    // A key pressed on the stream while the launch's cover still hides it (Back opens the menu): the cover goes at once.
    val keyDuringReveal = remember { BooleanArray(1) }

    // Back in front (Home, sleep), a console may have gone to rest or changed its address: they are looked for again.
    val consolesInApp = remember { arrayOfNulls<ConsolesViewModel>(1) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        var away = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START && away) consolesInApp[0]?.lookQuietly()
            away = event == Lifecycle.Event.ON_STOP
            if (away) consolesInApp[0]?.left()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // Gamepad shoulder buttons: L1/R1 open the previous/next tab at once; read with the pad's layout, as MainActivity
    // reads Cross and Circle. Never printed on screen.
    val shoulderTabs = Modifier.onPreviewKeyEvent { event ->
        if (route == STREAM_ROUTE) {
            if (launch != null) keyDuringReveal[0] = true
            return@onPreviewKeyEvent false // L1/R1 belong to the game there
        }
        val step = when (controllers.buttonOf(event.nativeKeyEvent)) {
            PadButton.L1 -> -1
            PadButton.R1 -> 1
            else -> return@onPreviewKeyEvent false
        }
        if (launch != null) return@onPreviewKeyEvent true // the launch grows from the hero's tile: no other tab meanwhile
        // The next page would open under the sheet, with no focus; and an app going to the console asks before it is stopped.
        if (topBar.covered) return@onPreviewKeyEvent true
        // From the nav controller, not `selected`: a second press can come before the recomposition.
        val current = topLevelOf(navController.currentDestination?.route)
        if (event.type == KeyEventType.KeyDown) TopLevel.entries.getOrNull(current.ordinal + step)?.let(::open)
        true
    }

    Surface(
        Modifier.fillMaxSize().ambientBackground(OrbisTheme.colors, OrbisTheme.appearance).then(shoulderTabs),
        colors = SurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = OrbisTheme.colors.text),
    ) {
        // The stream is full screen: no bar, no overscan margins (the console's picture is already TV-safe).
        val fullScreen = route == STREAM_ROUTE
        // Orbit's video needs a decoder: it plays on while connecting and through a cancel or a failure (nothing changes
        // behind the user), and stops once the session streams, before the stream's surface attaches. Over the launch's
        // cover it stays still, so the cover's edge never crosses a frozen frame; it is not drawn under the stream at all.
        // Nor under a last screen played, which covers it whole.
        val videoAllowed = (!(session is SessionState.Streaming || session is SessionState.Reconnecting) || launch != null) && !topBar.hidesBackdrop
        if (OrbisTheme.appearance.backdrop == Backdrop.Orbit && !fullScreen) OrbitBackground(OrbisTheme.appearance, videoAllowed = videoAllowed, billboard = route == TopLevel.Consoles.route || route == NOVA_ROUTE)
        val theme = OrbisTheme.appearance.theme
        if (!fullScreen) { if (theme == Theme.Premiere) Scrims() else ThemeBackdrop(theme) }
        // One padding modifier whose value changes, not a different modifier chain: swapping the chain left the stream
        // placed at the old margins' offset at full size, so the picture showed shifted right and down, cut off.
        Box(Modifier.fillMaxSize().padding(if (fullScreen) PaddingValues(0.dp) else overscanPadding())) {
            Box(
                Modifier
                    .fillMaxSize()
                    // A full-height screen puts this room into its own scrolling content instead (LocalTopInset).
                    .padding(top = if (fullScreen || fullHeight) 0.dp else TopBarInset)
                    // The bar is above the screen: only Up reaches it. Left or Right at a page's edge stays put instead
                    // of jumping to the nearest tab (which then opened its section). Outside the restorer's group, so
                    // that group still remembers where the focus was left.
                    .focusProperties {
                        onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
                    }
                    .focusGroup()
                    .onFocusChanged { screenHasFocus = it.hasFocus; readFocusedTop() }
                    // A D-pad move is done by the time its key comes up.
                    .onPreviewKeyEvent { if (it.type == KeyEventType.KeyUp) readFocusedTop(); false }
                    .focusRequester(screenFocus)
                    .focusRestorer()
                    .focusGroupReading(focusedTopReader),
            ) {
                // A focused control that would land in the bottom fifth of a scrolling screen comes up to about a third.
                CompositionLocalProvider(
                    LocalBringIntoViewSpec provides PivotBringIntoView,
                    LocalTopBar provides topBar,
                    LocalTopInset provides if (fullHeight) TopBarInset else 0.dp,
                    LocalBackFromPage provides { backFromPage[0] },
                ) {
                NavHost(
                    navController,
                    startDestination = TopLevel.Consoles.route,
                    enterTransition = { EnterTransition.None },
                    exitTransition = { ExitTransition.None },
                ) {
                    composable(TopLevel.Consoles.route) {
                        BackToMenu(TopLevel.Consoles)
                        val context = LocalContext.current.applicationContext
                        // Scoped to the Consoles back stack entry, which stays at the bottom of the stack: one discovery per app start.
                        val consoles = viewModel { ConsolesViewModel(remotePlayRepository(context), accounts = psnAccountStore(context), previews = PreviewStore.create(context), trophiesReadable = ::trophiesReadable, novaRuns = RemotePlaySession.novaRuns) }
                        SideEffect { consolesInApp[0] = consoles }
                        // Back from Receive from PC (or any screen above): the registrations may have changed.
                        LaunchedEffect(Unit) { consoles.loadRegistrations() }
                        // The pages say the console's name without its address.
                        fun Console.named() = copy(name = consoles.state.value.label(this))
                        ConsolesRoute(
                            consoles,
                            session = session,
                            // A session that ended under the cover is over at once here: its message, no "Connecting…".
                            launching = launch?.takeIf { !session.isOver }?.let { l ->
                                Launching(l.console.id, l.cancelled, (session as? SessionState.AwaitingLoginPin)?.retry?.takeIf { !l.cancelled }, waiting = (session as? SessionState.Connecting)?.waiting == true)
                            },
                            // The settings as stored: the backend resolves the codec for the console. The microphone only
                            // when it is on and still allowed (asked again first if the permission was revoked).
                            onPlay = { console, from, art ->
                                val wakes = console.state == ConsoleState.Standby
                                microphone.beforeStream(wakes) { mic ->
                                    coordinator.setMicrophone(mic)
                                    val wake = if (wakes && coordinator.state.value.isOver) consoles.wakeToPlay(console.id) else null
                                    if (coordinator.start(console.named(), streamSettings.load(), after = consoles.whenUp(console.id, wake))) {
                                        keyDuringReveal[0] = false
                                        launch = Launch(console, from, art)
                                    }
                                }
                            },
                            onCancelPlay = {
                                launch = launch?.copy(cancelled = true)
                                coordinator.stop()
                            },
                            onSubmitLoginPin = coordinator::submitLoginPin,
                            hevcDecoderAvailable = coordinator::hevcDecoderAvailable,
                            controllerConnected = controllers.controllers.collectAsState().value.isNotEmpty(),
                            onReceiveFromPc = if (transfer) ({ navController.navigate(RECEIVE_ROUTE) }) else null,
                            onOpenPayloads = { console ->
                                RemotePlaySession.target = console.named()
                                navController.navigate(PAYLOADS_ROUTE)
                            },
                            onOpenNova = if (nova) { console ->
                                RemotePlaySession.target = console.named()
                                RemotePlaySession.sendsNova = console.id !in consoles.state.value.novaRuns
                                navController.navigate(NOVA_ROUTE)
                            } else null,
                            onRemoveTip = { onAppearanceChange(appearance.copy(siblingTip = false)) },
                            onOpenStore = { console ->
                                RemotePlaySession.target = console.named()
                                navController.navigate(STORE_ROUTE)
                            },
                            onOpenTrophies = { console ->
                                RemotePlaySession.target = console.named()
                                navController.navigate(TROPHIES_ROUTE)
                            },
                            onOpenOthers = { console ->
                                RemotePlaySession.target = console.named()
                                navController.navigate(OTHERS_ROUTE)
                            },
                        )
                    }
                    if (nova) composable(NOVA_ROUTE) {
                        val context = LocalContext.current.applicationContext
                        val console = RemotePlaySession.target
                        if (console == null) {
                            // shortcut: the target console is not kept across process death; the user picks it again.
                            LaunchedEffect(Unit) { navController.popBackStack() }
                        } else {
                            NovaRoute(
                                viewModel {
                                    val store = novaStore(context, console)
                                    NovaViewModel(NovaClient(novaTransport(console), store, NOVA_CLIENT_NAME), store, console, RemotePlaySession.novaSetup(context, console), novaChoices(context), send = RemotePlaySession.sendsNova.also { RemotePlaySession.sendsNova = false })
                                },
                                console,
                                onDone = { navController.popBackStack() },
                            )
                        }
                    }
                    composable(PAYLOADS_ROUTE) { entry ->
                        val context = LocalContext.current.applicationContext
                        val console = RemotePlaySession.target
                        if (console == null) {
                            // shortcut: the target console is not kept across process death; the user picks it again.
                            LaunchedEffect(Unit) { navController.popBackStack() }
                        } else {
                            // The billboard's, below this page: it asks which jailbreak answers, for the card's name and the loader rules.
                            val consoles = viewModel<ConsolesViewModel>(remember(entry) { navController.getBackStackEntry(TopLevel.Consoles.route) })
                            PayloadsRoute(
                                viewModel { PayloadsViewModel(console, remotePlayRepository(context)::isStill, hen = { consoles.answeringHen(console.id) }, sure = { (consoles.state.value.unlocks[console.id] as? Unlock.Hen)?.sure == true }) },
                                consoleName = console.name,
                                onDone = { navController.popBackStack() },
                            )
                        }
                    }
                    composable(STORE_ROUTE) { entry ->
                        val context = LocalContext.current.applicationContext
                        val console = RemotePlaySession.target
                        // The billboard's, below this page: it probes the consoles, one at a time, and says on the
                        // console's card why the Store closed. With no target (a new process) it does not exist yet.
                        val consoles = if (console == null) null else viewModel<ConsolesViewModel>(remember(entry) { navController.getBackStackEntry(TopLevel.Consoles.route) })
                        // Read once: what the page does when it changes is the view model's.
                        val unlock = remember { consoles?.state?.value?.unlocks?.get(console?.id) as? Unlock.Hen }
                        if (console == null || consoles == null || unlock == null) {
                            // shortcut: the target console is not kept across process death; the user picks it again.
                            LaunchedEffect(Unit) { navController.popBackStack() }
                        } else {
                            StoreRoute(
                                viewModel {
                                    val stillOffered: suspend (Console) -> Unlock.Hen? = { if (consoles.storeStillOffered(it)) consoles.state.value.unlocks[it.id] as? Unlock.Hen else null }
                                    StoreViewModel(
                                        consoleStore(context, console, unlock), RemotePlaySession.storeJobs(context), OfficialTools(storeDir(context)), { stillOffered(console) },
                                        saved = { consoles.state.value.run { this.consoles.map { it.copy(name = label(it)) } } },
                                        storeOf = { other ->
                                            RemotePlaySession.coordinator(context).state.first { it.isOver }
                                            stillOffered(other)?.let { consoleStore(context, other, it) }
                                        },
                                    )
                                },
                                consoleName = console.name,
                                onDone = { navController.popBackStack() },
                            )
                        }
                    }
                    composable(OTHERS_ROUTE) { entry ->
                        val context = LocalContext.current.applicationContext
                        val console = RemotePlaySession.target
                        val consoles = if (console == null) null else viewModel<ConsolesViewModel>(remember(entry) { navController.getBackStackEntry(TopLevel.Consoles.route) })
                        val store = remember { (consoles?.state?.value?.unlocks?.get(console?.id) as? Unlock.Hen)?.let { consoleStore(context, console!!, it) } }
                        // shortcut: the target console is not kept across process death; the user picks it again.
                        if (console == null || store == null) LaunchedEffect(Unit) { navController.popBackStack() }
                        else OthersRoute(store, console.name, onDone = { navController.popBackStack() })
                    }
                    composable(TROPHIES_ROUTE) { entry ->
                        val context = LocalContext.current.applicationContext
                        val console = RemotePlaySession.target
                        if (console == null) {
                            // shortcut: the target console is not kept across process death; the user picks it again.
                            LaunchedEffect(Unit) { navController.popBackStack() }
                        } else {
                            // As the Store: the billboard's probes the console and says on its card why the vault closed.
                            val consoles = viewModel<ConsolesViewModel>(remember(entry) { navController.getBackStackEntry(TopLevel.Consoles.route) })
                            TrophiesRoute(
                                viewModel { TrophiesViewModel(console, context.cacheDir, trophyFtpFactory(console), stillUnlocked = { consoles.trophiesStillOffered(console) }) },
                                consoleName = console.name,
                                onDone = { navController.popBackStack() },
                            )
                        }
                    }
                    if (transfer) composable(RECEIVE_ROUTE) {
                        val context = LocalContext.current.applicationContext
                        ReceiveTransferRoute(
                            viewModel {
                                ReceiveTransferViewModel(
                                    sessionFactory = { RegistrationReceiver.openWindow(TvNameStore.create(context).load()) },
                                    store = RegistrationReceiver.store(credentialStore(context), psnAccountStore(context)),
                                )
                            },
                            onDone = { navController.popBackStack() },
                        )
                    }
                    composable(STREAM_ROUTE) {
                        val context = LocalContext.current.applicationContext
                        StreamRoute(
                            coordinator = RemotePlaySession.coordinator(context),
                            controllers = RemotePlaySession.controllers(context),
                            onEnded = { navController.popBackStack(STREAM_ROUTE, inclusive = true) },
                        )
                    }
                    composable(CONTROLLERS_ROUTE) {
                        val pads by controllers.controllers.collectAsState()
                        padLayouts.state.collectAsState().value // a new choice or calibration shows at once
                        ControllersScreen(pads, pads.associate { it.id to controllers.layoutOf(it) }, onDone = { navController.popBackStack() })
                    }
                    composable(CONTROLLER_TEST_ROUTE) {
                        ControllerTestScreen(controllers, onDone = { navController.popBackStack() })
                    }
                    composable(UPDATES_ROUTE) {
                        val context = LocalContext.current.applicationContext
                        val updates = remember { updatesFactory(context) }
                        val store = remember { UpdateChannelStore.create(context) }
                        UpdatesScreen(viewModel { UpdatesViewModel(updates, store.load(), store::save) }, updates)
                    }
                    composable(TopLevel.Settings.route) {
                        BackToMenu(TopLevel.Settings)
                        LaunchedEffect(Unit) { microphone.refresh() } // a USB or Bluetooth microphone may have come or gone
                        val layouts by padLayouts.state.collectAsState()
                        SettingsScreen(
                            padLayout = layouts.choice,
                            onPadLayoutChange = padLayouts::setChoice,
                            onOpenControllerTest = { navController.navigate(CONTROLLER_TEST_ROUTE) },
                            uiSize = uiSize,
                            onUiSizeChange = onUiSizeChange,
                            appearance = appearance,
                            onAppearanceChange = onAppearanceChange,
                            onOpenControllers = { navController.navigate(CONTROLLERS_ROUTE) },
                            onOpenUpdates = { navController.navigate(UPDATES_ROUTE) },
                            onOpenAccounts = { navController.navigate(ACCOUNTS_ROUTE) },
                            onOpenStorage = { navController.navigate(STORAGE_ROUTE) },
                            onOpenTvName = if (transfer) ({ navController.navigate(TV_NAME_ROUTE) }) else null,
                            microphoneAvailable = microphone.available,
                            microphone = microphone.on,
                            microphoneNote = microphone.note,
                            onMicrophoneChange = { on ->
                                microphone.set(on)
                                if (!on) coordinator.setMicrophone(false) // a running stream stops recording at once
                            },
                            microphoneTest = { MicrophoneTest(microphone) },
                        )
                    }
                    if (transfer) composable(TV_NAME_ROUTE) {
                        val context = LocalContext.current.applicationContext
                        TvNameScreen(remember { TvNameStore.create(context) }, onDone = { navController.popBackStack() })
                    }
                    composable(ACCOUNTS_ROUTE) {
                        val context = LocalContext.current.applicationContext
                        PsnAccountsRoute(
                            viewModel { PsnAccountsViewModel(psnAccountStore(context), registrations = credentialStore(context)) },
                            onDone = { navController.popBackStack() },
                        )
                    }
                    composable(STORAGE_ROUTE) { entry ->
                        val context = LocalContext.current.applicationContext
                        // The billboard's: only a console it found unlocked can be read.
                        val consoles = viewModel<ConsolesViewModel>(remember(entry) { navController.getBackStackEntry(TopLevel.Consoles.route) })
                        StorageRoute(
                            viewModel {
                                val stores = {
                                    val now = consoles.state.value
                                    now.consoles.filter { storeOffered(it, now.unlocks[it.id]) }.map { it.copy(name = now.label(it)) }.associateWith { consoleStore(context, it, now.unlocks.getValue(it.id) as Unlock.Hen) }
                                }
                                StorageViewModel(stores(), RemotePlaySession.storeJobs(context), now = { console -> consoles.answeringHen(console.id); stores() })
                            },
                        )
                    }
                    composable(TopLevel.About.route) {
                        BackToMenu(TopLevel.About)
                        val context = LocalContext.current.applicationContext
                        val updates = remember { updatesFactory(context) }
                        val store = remember { UpdateChannelStore.create(context) }
                        val viewModel = viewModel { UpdatesViewModel(updates, store.load(), store::save) }
                        val state by viewModel.state.collectAsState()
                        AboutScreen(
                            version = BuildConfig.VERSION_NAME,
                            updates = state,
                            onCheckForUpdates = viewModel::check,
                            onToggleChannel = viewModel::toggleChannel,
                            onOpenLicense = { navController.navigate(LICENSE_ROUTE) },
                            onOpenNotices = { navController.navigate(NOTICES_ROUTE) },
                            onOpenCredits = { navController.navigate(CREDITS_ROUTE) },
                            onBackToMenu = { tabFocus[TopLevel.About.ordinal].requestFocus() },
                        )
                    }
                    composable(LICENSE_ROUTE) { AssetText { it("LICENSE") } }
                    composable(CREDITS_ROUTE) { CreditsScreen() }
                    composable(NOTICES_ROUTE) {
                        val context = LocalContext.current
                        AssetText { read -> noticesText(credits, context::getString, read) }
                    }
                }
                }
            }
            if (!fullScreen) TopBar(selected, tabFocus, screenFocus, barHidden, ::focusTab, ::enterTab, ::open)
            CalibrationBanner(controllers, padLayouts, Modifier.align(Alignment.BottomCenter))
        }
        AwakeWhileAJobRuns(remember { RemotePlaySession.storeJobs(context) })
        // Last: above the bar and every page.
        LaunchLayer(
            launch,
            coordinator,
            route,
            STREAM_ROUTE,
            keyPressed = { keyDuringReveal[0] },
            // Read now, not from the effect's launch: a Back in the growth's last frame is seen before it recomposes.
            onExpanded = { if (launch?.cancelled == false) navController.navigate(STREAM_ROUTE) },
            onDone = { launch = null },
        )
    }
}

/** A TV that goes to sleep takes the Store's download with it, whatever page is open. On its own: a job tells its progress all the time. */
@Composable
private fun AwakeWhileAJobRuns(jobs: StoreJobs) {
    val job by jobs.state.collectAsState()
    val waiting by jobs.waiting.collectAsState()
    if (job is StoreJob.Running || waiting.isNotEmpty()) Box(Modifier.keepScreenOn())
}

private val TopBarHeight = 48.dp

/** The room the top bar takes above a screen: its height and the gap under it. */
private val TopBarInset = TopBarHeight + Spacing.XLarge

/** Screens that run the window's full height and scroll under the bar; only on these does the bar step aside. */
private val fullHeightRoutes = setOf(TopLevel.Consoles.route, TopLevel.Settings.route, TopLevel.About.route, NOVA_ROUTE)

/**
 * Scrolls a focused control that would sit above the view or in its bottom fifth (the overscan) up to 30% from the
 * top, the TV pivot, or as far up as shows all of it with room for its focus growth and ring (10%: a card grows 6%),
 * or in the middle when it hardly fits; one that fits elsewhere does not move the page. Taller than the view: its top edge.
 */
@OptIn(ExperimentalFoundationApi::class)
internal object PivotBringIntoView : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
        size >= containerSize -> offset
        offset < 0 || offset + size > containerSize * 0.8f -> offset - minOf(containerSize * 0.3f, maxOf(containerSize - size * 1.1f, (containerSize - size * 1.06f) / 2, 0f))
        else -> 0f
    }
}
private val TabHeight = 44.dp

/**
 * The logo and the sections across the top: Consoles and Settings as words, About as an icon at the right that shows
 * its name while focused. The focused tab is the white fill, or has a theme's ring; the open one, unfocused, has white text over a short bar
 * in the accent; the others are muted. Entering the bar lands on the open section (focusRestorer). While [hidden] it
 * slides up and fades out, and its tabs still take the focus from Up and Back.
 */
@Composable
private fun TopBar(
    selected: TopLevel,
    tabFocus: List<FocusRequester>,
    screenFocus: FocusRequester,
    hidden: Boolean,
    onFocusTab: (TopLevel) -> Unit,
    onEnterTab: (TopLevel) -> Boolean,
    onOpen: (TopLevel) -> Unit,
) {
    val shown by animateFloatAsState(if (hidden) 0f else 1f, tween(200), label = "top bar")
    Row(
        Modifier
            .fillMaxWidth()
            .height(TopBarHeight)
            .graphicsLayer { alpha = shown; translationY = -(1 - shown) * size.height }
            .semantics { this[TopBarHidden] = hidden }
            .focusRestorer(tabFocus[selected.ordinal])
            .focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            // The whole orb, one native PNG per density for 36 dp (branding/logo), so it is never shrunk.
            painterResource(R.drawable.orbislinktv_logo_36dp),
            contentDescription = "OrbisLink TV",
            Modifier.size(36.dp),
        )
        // The wordmark in the display face, well clear of the first tab, so it never reads as one.
        Text(
            "OrbisLink",
            Modifier.padding(start = Spacing.Medium, end = 64.dp),
            style = MaterialTheme.typography.titleMedium.display().copy(fontSize = 20.sp),
        )
        TopLevel.entries.forEach { destination ->
            if (destination == TopLevel.About) Spacer(Modifier.weight(1f)) else Spacer(Modifier.width(Spacing.Small))
            TopTab(
                destination,
                current = destination == selected,
                modifier = Modifier
                    .focusRequester(tabFocus[destination.ordinal])
                    .onFocusChanged { if (it.isFocused) onFocusTab(destination) }
                    .onPreviewKeyEvent { it.key == Key.DirectionDown && it.type == KeyEventType.KeyDown && onEnterTab(destination) }
                    .focusProperties {
                        down = screenFocus
                        up = FocusRequester.Cancel
                        if (destination == TopLevel.entries.first()) left = FocusRequester.Cancel
                        if (destination == TopLevel.entries.last()) right = FocusRequester.Cancel
                    },
                onClick = { onOpen(destination) },
            )
        }
    }
}

/** Whether the top bar has stepped aside, for tests. */
internal val TopBarHidden = SemanticsPropertyKey<Boolean>("TopBarHidden")

@Composable
private fun TopTab(destination: TopLevel, current: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = OrbisTheme.colors
    val label = stringResource(destination.label)
    val focusedState = rememberFocused()
    val focused = focusedState.value
    val iconOnly = destination == TopLevel.About
    val fill = colors.focus.takeOrElse { Color.Transparent }
    val ink = colors.onFocus.takeOrElse { colors.text }
    Surface(
        onClick = onClick,
        modifier = modifier.height(TabHeight).focusLook(focusedState, 1.05f).outlined({ focusedState.value }, PillShape, Color.Transparent),
        shape = ClickableSurfaceDefaults.shape(PillShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (focused) fill else Color.Transparent,
            contentColor = if (focused) ink else if (current) colors.text else colors.textMuted,
            focusedContainerColor = fill,
            focusedContentColor = ink,
            pressedContainerColor = fill,
            pressedContentColor = ink,
        ),
        scale = ClickableSurfaceDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 1f),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None, pressedGlow = Glow.None),
    ) {
        Row(
            Modifier.fillMaxHeight().padding(horizontal = if (iconOnly && !focused) 10.dp else 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Folded, the icon is all there is: it carries the name for TalkBack.
            if (iconOnly) Icon(OrbisIcons.themed(destination.icon), contentDescription = if (focused) null else label, Modifier.size(28.dp))
            if (!iconOnly || focused) Text(label, style = MaterialTheme.typography.labelLarge.asWritten(), maxLines = 1)
            if (!iconOnly) PageSign(if (destination == TopLevel.Settings) Sign.Settings else Sign.Consoles, MaterialTheme.typography.labelLarge)
        }
        if (current && !(focused && colors.own)) {
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(16.dp, 3.dp).background(colors.accent, PillShape))
        }
    }
}

/**
 * While a PlayStation controller in Automatic has not been calibrated, asks for Cross then Circle (PadLayouts reads
 * the presses). Never focusable: the screen keeps its focus, and the TV remote works as before.
 */
@Composable
private fun CalibrationBanner(controllers: ControllerManager, padLayouts: PadLayouts, modifier: Modifier) {
    val pads by controllers.controllers.collectAsState()
    val state = padLayouts.state.collectAsState().value // read before needsCalibration, so a new choice recomposes
    val pad = pads.firstOrNull(padLayouts::needsCalibration) ?: return
    val text = when {
        state.first != null -> stringResource(R.string.calibration_circle)
        state.notRecognised -> stringResource(R.string.calibration_not_recognised)
        else -> stringResource(R.string.calibration_cross, pad.name)
    }
    Text(
        text,
        modifier
            .padding(bottom = Spacing.Large)
            .panel(OrbisTheme.colors, MaterialTheme.shapes.large, raised = true)
            .padding(horizontal = Spacing.Large, vertical = Spacing.Medium)
            .testTag(CALIBRATION_BANNER_TAG),
        style = MaterialTheme.typography.titleSmall,
    )
}

internal const val CALIBRATION_BANNER_TAG = "calibration_banner"

/** Licence texts from the APK's assets (app/build.gradle.kts copies them in), put together by [text], on the license screen. */
@Composable
private fun AssetText(text: ((String) -> String) -> String) {
    val assets = LocalContext.current.assets
    val shown by produceState<String?>(null) {
        value = withContext(Dispatchers.IO) { text { name -> assets.open(name).bufferedReader().use { it.readText() } } }
    }
    LicenseScreen(shown)
}
