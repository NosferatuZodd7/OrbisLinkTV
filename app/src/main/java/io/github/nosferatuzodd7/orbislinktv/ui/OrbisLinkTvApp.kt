package io.github.nosferatuzodd7.orbislinktv.ui

import androidx.annotation.StringRes
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.RemotePlaySession
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerManager
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.PadButton
import io.github.nosferatuzodd7.orbislinktv.session.PadLayouts
import io.github.nosferatuzodd7.orbislinktv.session.StreamSettingsStore
import io.github.nosferatuzodd7.orbislinktv.ui.settings.ControllerTestScreen
import io.github.nosferatuzodd7.orbislinktv.ui.session.ControllersScreen
import io.github.nosferatuzodd7.orbislinktv.ui.session.PreSessionRoute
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
import io.github.nosferatuzodd7.orbislinktv.novaOffered
import io.github.nosferatuzodd7.orbislinktv.novaStore
import io.github.nosferatuzodd7.orbislinktv.novaTransport
import io.github.nosferatuzodd7.orbislinktv.nova.NovaClient
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaRoute
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaViewModel
import io.github.nosferatuzodd7.orbislinktv.ui.about.AboutScreen
import io.github.nosferatuzodd7.orbislinktv.ui.about.credits
import io.github.nosferatuzodd7.orbislinktv.ui.about.noticesText
import io.github.nosferatuzodd7.orbislinktv.ui.about.LicenseScreen
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesRoute
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesViewModel
import io.github.nosferatuzodd7.orbislinktv.ui.settings.PsnAccountsRoute
import io.github.nosferatuzodd7.orbislinktv.ui.settings.PsnAccountsViewModel
import io.github.nosferatuzodd7.orbislinktv.ui.settings.SettingsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.PayloadsRoute
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.PayloadsViewModel
import io.github.nosferatuzodd7.orbislinktv.ui.settings.UpdatesScreen
import io.github.nosferatuzodd7.orbislinktv.ui.settings.UpdatesViewModel
import io.github.nosferatuzodd7.orbislinktv.updates.UpdateChannelStore
import io.github.nosferatuzodd7.orbislinktv.updates.updatesFactory
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Appearance
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusBorderWidth
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusTargetHeight
import io.github.nosferatuzodd7.orbislinktv.ui.theme.focusGlow
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.panel
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Backdrop
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbitBackground
import io.github.nosferatuzodd7.orbislinktv.ui.theme.ambientBackground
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
private const val SESSION_ROUTE = "consoles/session"
private const val STREAM_ROUTE = "consoles/stream"
private const val CONTROLLERS_ROUTE = "settings/controllers"
private const val CONTROLLER_TEST_ROUTE = "settings/controller-test"
private const val UPDATES_ROUTE = "settings/updates"
private const val ACCOUNTS_ROUTE = "settings/accounts"
private const val TV_NAME_ROUTE = "settings/tv-name"
private const val RECEIVE_ROUTE = "consoles/receive"
private const val PAYLOADS_ROUTE = "consoles/payloads"
private const val NOVA_ROUTE = "consoles/nova"

/**
 * Whether focusing the tab at [tabRoute] leaves [currentRoute]. Not for the tab the screen belongs to: when a
 * screen's focused control goes away (a button replaced by "Downloading…"), focus falls to that tab, and opening it
 * would close the screen and cancel its work. Back still leaves the screen.
 */
internal fun tabFocusNavigates(currentRoute: String?, tabRoute: String): Boolean = topLevelOf(currentRoute).route != tabRoute

private fun topLevelOf(route: String?) = when (route) {
    LICENSE_ROUTE, NOTICES_ROUTE -> TopLevel.About
    CONTROLLERS_ROUTE, CONTROLLER_TEST_ROUTE, UPDATES_ROUTE, ACCOUNTS_ROUTE, TV_NAME_ROUTE -> TopLevel.Settings
    else -> TopLevel.entries.firstOrNull { it.route == route } ?: TopLevel.Consoles
}

/** Routes below a tab: they put focus on their own first control, not on the tab. */
private val subRoutes =
    setOf(LICENSE_ROUTE, NOTICES_ROUTE, SESSION_ROUTE, STREAM_ROUTE, CONTROLLERS_ROUTE, CONTROLLER_TEST_ROUTE, UPDATES_ROUTE, ACCOUNTS_ROUTE, TV_NAME_ROUTE, RECEIVE_ROUTE, PAYLOADS_ROUTE, NOVA_ROUTE)

/**
 * App shell: the side rail plus the screen of the selected section. Focusing a rail item opens it (TV convention).
 * Top-level screens sit right above Consoles in the back stack. Back on a screen goes to the side menu; on the menu it
 * returns to Consoles and, from Consoles, goes to the system, which leaves the app.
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
    // Right from the rail goes into the screen at its first control (or where it was left), not the nearest one.
    val screenFocus = remember { FocusRequester() }

    var screenHasFocus by remember { mutableStateOf(false) }
    // Back from a page below a tab lands in that tab's screen, where it was left (the button that opened the page);
    // anything else that shows a tab's screen ends on the tab, so focus is never lost with a removed screen.
    val previousRoute = remember { arrayOfNulls<String>(1) }
    LaunchedEffect(route) {
        val backFromSubRoute = previousRoute[0] in subRoutes && topLevelOf(previousRoute[0]) == selected
        previousRoute[0] = route
        if (route !in subRoutes) {
            // A screen puts the focus back on the control that opened the page itself (rememberOpeners), a frame after
            // it is composed; one without (Consoles) is entered at its own entry point.
            if (backFromSubRoute) repeat(3) { withFrameNanos {} }
            if (!backFromSubRoute || !(screenHasFocus || screenFocus.requestFocus())) tabFocus[selected.ordinal].requestFocus()
        }
    }

    // On a tab's own screen Back goes to the side menu first; from the menu, the NavHost takes it back to Consoles,
    // and on Consoles the system leaves the app. Called inside each tab's destination: after the NavHost's handler, so
    // it comes first, and before the screen's own (a form, a console's page), which still come before it.
    @Composable
    fun BackToMenu(tab: TopLevel) = BackHandler(enabled = screenHasFocus) { tabFocus[tab.ordinal].requestFocus() }

    fun open(destination: TopLevel) {
        if (!tabFocusNavigates(navController.currentDestination?.route, destination.route)) return
        navController.navigate(destination.route) {
            popUpTo(navController.graph.startDestinationId)
            launchSingleTop = true
        }
    }

    val context = LocalContext.current.applicationContext
    val controllers = remember { RemotePlaySession.controllers(context) }
    val padLayouts = remember { RemotePlaySession.padLayouts(context) }

    // Gamepad shoulder buttons: L1/R1 open the previous/next tab, like Up and Down on the rail; read with the pad's
    // layout, as MainActivity reads Cross and Circle.
    val shoulderTabs = Modifier.onPreviewKeyEvent { event ->
        if (route == STREAM_ROUTE) return@onPreviewKeyEvent false // L1/R1 belong to the game there
        val step = when (controllers.buttonOf(event.nativeKeyEvent)) {
            PadButton.L1 -> -1
            PadButton.R1 -> 1
            else -> return@onPreviewKeyEvent false
        }
        // From the nav controller, not `selected`: a second press can come before the recomposition.
        val current = topLevelOf(navController.currentDestination?.route)
        if (event.type == KeyEventType.KeyDown) TopLevel.entries.getOrNull(current.ordinal + step)?.let(::open)
        true
    }

    Surface(
        Modifier.fillMaxSize().ambientBackground(OrbisTheme.colors, OrbisTheme.appearance).then(shoulderTabs),
        colors = SurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = OrbisTheme.colors.text),
    ) {
        // The stream is full screen: no rail, no overscan margins (the console's picture is already TV-safe).
        val fullScreen = route == STREAM_ROUTE
        // Orbit's video needs a decoder: it stops before a session starts and is not drawn under the stream at all.
        if (OrbisTheme.appearance.backdrop == Backdrop.Orbit && !fullScreen) OrbitBackground(OrbisTheme.appearance, videoAllowed = route != SESSION_ROUTE)
        // One padding modifier whose value changes, not a different modifier chain: swapping the chain left the stream
        // placed at the old margins' offset at full size, so the picture showed shifted right and down, cut off.
        Box(Modifier.fillMaxSize().padding(if (fullScreen) PaddingValues(0.dp) else overscanPadding())) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(start = if (fullScreen) 0.dp else RailWidth + Spacing.XLarge)
                    .onFocusChanged { screenHasFocus = it.hasFocus }
                    .focusRequester(screenFocus)
                    .focusRestorer()
                    .focusGroup(),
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
                        val consoles = viewModel { ConsolesViewModel(remotePlayRepository(context), accounts = psnAccountStore(context)) }
                        // Back from Receive from PC (or any screen above): the registrations may have changed.
                        LaunchedEffect(Unit) { consoles.loadRegistrations() }
                        ConsolesRoute(
                            consoles,
                            onConnect = { console ->
                                RemotePlaySession.target = console
                                navController.navigate(SESSION_ROUTE)
                            },
                            onReceiveFromPc = if (transfer) ({ navController.navigate(RECEIVE_ROUTE) }) else null,
                            onOpenPayloads = { console ->
                                RemotePlaySession.target = console
                                navController.navigate(PAYLOADS_ROUTE)
                            },
                            onOpenNova = if (nova) { console ->
                                RemotePlaySession.target = console
                                navController.navigate(NOVA_ROUTE)
                            } else null,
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
                                    NovaViewModel(NovaClient(novaTransport(console), store, clientName = "OrbisLink TV"), store)
                                },
                                consoleName = console.name,
                                onDone = { navController.popBackStack() },
                            )
                        }
                    }
                    composable(PAYLOADS_ROUTE) {
                        val console = RemotePlaySession.target
                        if (console == null) {
                            // shortcut: the target console is not kept across process death; the user picks it again.
                            LaunchedEffect(Unit) { navController.popBackStack() }
                        } else {
                            PayloadsRoute(
                                viewModel { PayloadsViewModel(console) },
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
                    composable(SESSION_ROUTE) {
                        val context = LocalContext.current.applicationContext
                        val console = RemotePlaySession.target
                        if (console == null) {
                            // shortcut: the target console is not kept across process death; the user picks it again.
                            LaunchedEffect(Unit) { navController.popBackStack() }
                        } else {
                            PreSessionRoute(
                                console = console,
                                coordinator = RemotePlaySession.coordinator(context),
                                controllers = RemotePlaySession.controllers(context),
                                store = remember { StreamSettingsStore.create(context) },
                                onStarted = { navController.navigate(STREAM_ROUTE) },
                                onOpenControllers = { navController.navigate(CONTROLLERS_ROUTE) },
                            )
                        }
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
                            onOpenTvName = if (transfer) ({ navController.navigate(TV_NAME_ROUTE) }) else null,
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
                            onBackToMenu = { tabFocus[TopLevel.About.ordinal].requestFocus() },
                        )
                    }
                    composable(LICENSE_ROUTE) { AssetText { it("LICENSE") } }
                    composable(NOTICES_ROUTE) {
                        val context = LocalContext.current
                        AssetText { read -> noticesText(credits, context::getString, read) }
                    }
                }
            }
            if (!fullScreen) SideRail(selected, tabFocus, screenFocus, ::open)
            CalibrationBanner(controllers, padLayouts, Modifier.align(Alignment.BottomCenter))
        }
    }
}

private val RailWidth = 56.dp

/**
 * The sections, as icons; while the rail has the focus it widens over the screen and shows their names. Entering it
 * lands on the open section (focusRestorer), so coming back from a screen never opens another one.
 */
@Composable
private fun SideRail(selected: TopLevel, itemFocus: List<FocusRequester>, screenFocus: FocusRequester, open: (TopLevel) -> Unit) {
    val colors = OrbisTheme.colors
    var expanded by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxHeight()
            .width(if (expanded) RailWidth * 3.6f else RailWidth)
            .onFocusChanged { expanded = it.hasFocus }
            // Opaque, so open over the screen's edge the names never mix with the text behind.
            .panel(colors, MaterialTheme.shapes.large, raised = expanded)
            .focusRestorer()
            .focusGroup()
            .padding(4.dp, 12.dp),
        horizontalAlignment = if (expanded) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // The About logo cropped round its symbols: whole, they were too small to read at this size.
        Image(
            painterResource(R.drawable.orbislinktv_rail_logo),
            contentDescription = "OrbisLink TV",
            Modifier
                .padding(start = if (expanded) 8.dp else 0.dp, bottom = 12.dp)
                .size(32.dp)
                .clip(CircleShape),
        )
        TopLevel.entries.forEach { destination ->
            val label = stringResource(destination.label)
            val isSelected = destination == selected
            Surface(
                onClick = { open(destination) },
                modifier = Modifier
                    .height(FocusTargetHeight)
                    .then(if (expanded) Modifier.fillMaxWidth() else Modifier.width(FocusTargetHeight))
                    .focusRequester(itemFocus[destination.ordinal])
                    .onFocusChanged { if (it.isFocused) open(destination) }
                    .focusProperties {
                        right = screenFocus
                        if (destination == TopLevel.entries.first()) up = FocusRequester.Cancel
                        if (destination == TopLevel.entries.last()) down = FocusRequester.Cancel
                    },
                shape = ClickableSurfaceDefaults.shape(CircleShape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (isSelected) colors.accent.copy(alpha = 0.16f) else Color.Transparent,
                    contentColor = if (isSelected) colors.accent else colors.textMuted,
                    focusedContainerColor = colors.accent.copy(alpha = 0.22f),
                    focusedContentColor = colors.text,
                ),
                border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(FocusBorderWidth, colors.accent))),
                glow = ClickableSurfaceDefaults.glow(focusedGlow = focusGlow()),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
            ) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = 13.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Folded, the icon is all there is: it carries the name for TalkBack.
                    Icon(destination.icon, contentDescription = if (expanded) null else label, Modifier.size(22.dp))
                    if (expanded) Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            "L1 R1",
            Modifier.align(Alignment.CenterHorizontally),
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
        )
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
