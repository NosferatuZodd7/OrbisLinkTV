package io.github.nosferatuzodd7.orbislinktv.ui

import androidx.annotation.StringRes
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Tab
import androidx.tv.material3.TabRow
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.about.AboutScreen
import io.github.nosferatuzodd7.orbislinktv.ui.about.LicenseScreen
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesRoute
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesViewModel
import io.github.nosferatuzodd7.orbislinktv.ui.settings.SettingsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OverscanPadding
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class TopLevel(val route: String, @param:StringRes val label: Int) {
    Consoles("consoles", R.string.nav_consoles),
    Settings("settings", R.string.nav_settings),
    About("about", R.string.nav_about),
}

private const val LICENSE_ROUTE = "about/license"

private fun topLevelOf(route: String?) =
    if (route == LICENSE_ROUTE) TopLevel.About else TopLevel.entries.firstOrNull { it.route == route } ?: TopLevel.Consoles

/**
 * App shell: top tabs plus the screen of the selected tab. Focusing a tab opens it (TV convention).
 * Top-level screens sit right above Consoles in the back stack, so Back returns to Consoles and,
 * from Consoles, goes to the system, which leaves the app.
 */
@Composable
fun OrbisLinkTvApp() {
    val navController = rememberNavController()
    val route = navController.currentBackStackEntryAsState().value?.destination?.route
    val selected = topLevelOf(route)
    val tabFocus = remember { TopLevel.entries.map { FocusRequester() } }

    // Start, D-pad and Back all end with focus on the visible tab, so focus is never lost with a removed screen.
    LaunchedEffect(route) { if (route != LICENSE_ROUTE) tabFocus[selected.ordinal].requestFocus() }

    fun open(destination: TopLevel) {
        if (navController.currentDestination?.route == destination.route) return
        navController.navigate(destination.route) {
            popUpTo(navController.graph.startDestinationId)
            launchSingleTop = true
        }
    }

    // Gamepad shoulder buttons: L1/R1 open the previous/next tab, like the D-pad on the tab row. A and B are in MainActivity.
    val shoulderTabs = Modifier.onPreviewKeyEvent { event ->
        val step = when (event.key) {
            Key.ButtonL1 -> -1
            Key.ButtonR1 -> 1
            else -> return@onPreviewKeyEvent false
        }
        // From the nav controller, not `selected`: a second press can come before the recomposition.
        val current = topLevelOf(navController.currentDestination?.route)
        if (event.type == KeyEventType.KeyDown) TopLevel.entries.getOrNull(current.ordinal + step)?.let(::open)
        true
    }

    Surface(Modifier.fillMaxSize().then(shoulderTabs), colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.background)) {
        Column(Modifier.padding(OverscanPadding), verticalArrangement = Arrangement.spacedBy(Spacing.Large)) {
            // focusRestorer: coming back up from a screen lands on the selected tab, not the nearest one.
            TabRow(selectedTabIndex = selected.ordinal, modifier = Modifier.focusRestorer()) {
                TopLevel.entries.forEach { destination ->
                    Tab(
                        selected = destination == selected,
                        onFocus = { open(destination) },
                        modifier = Modifier.focusRequester(tabFocus[destination.ordinal]),
                    ) {
                        Text(
                            stringResource(destination.label),
                            Modifier.padding(horizontal = Spacing.Medium, vertical = Spacing.Small),
                        )
                    }
                }
            }
            NavHost(
                navController,
                startDestination = TopLevel.Consoles.route,
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
            ) {
                composable(TopLevel.Consoles.route) {
                    val context = LocalContext.current.applicationContext
                    // Scoped to the Consoles back stack entry, which stays at the bottom of the stack: one discovery per app start.
                    ConsolesRoute(viewModel { ConsolesViewModel(remotePlayRepository(context)) })
                }
                composable(TopLevel.Settings.route) { SettingsScreen() }
                composable(TopLevel.About.route) {
                    AboutScreen(version = BuildConfig.VERSION_NAME, onOpenLicense = { navController.navigate(LICENSE_ROUTE) })
                }
                composable(LICENSE_ROUTE) {
                    val assets = LocalContext.current.assets
                    val text by produceState<String?>(null) {
                        value = withContext(Dispatchers.IO) { assets.open("LICENSE").bufferedReader().use { it.readText() } }
                    }
                    LicenseScreen(text)
                }
            }
        }
    }
}
