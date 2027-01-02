// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

import io.github.nosferatuzodd7.orbislinktv.ui.settings.UpdatesUiState
import io.github.nosferatuzodd7.orbislinktv.updater.Channel
import io.github.nosferatuzodd7.orbislinktv.ui.about.AboutScreen
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.RegistrationPage
import android.view.MotionEvent
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.AxisRange
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ButtonLayout
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerProfile
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.GamepadInfo
import io.github.nosferatuzodd7.orbislinktv.ui.session.ControllersScreen
import io.github.nosferatuzodd7.orbislinktv.ui.session.LoginPinPrompt
import io.github.nosferatuzodd7.orbislinktv.ui.session.StreamMenu
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.StreamStats
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.graphics.Brush
import android.graphics.Bitmap
import io.github.nosferatuzodd7.orbislinktv.session.PreviewStore
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.tv.material3.Surface
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asPlace
import io.github.nosferatuzodd7.orbislinktv.ui.theme.mono
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import androidx.tv.material3.Text
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.width
import androidx.tv.material3.SurfaceDefaults
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadItem
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.Activator
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.AutoStart
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadOutcome
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PendingAction
import io.github.nosferatuzodd7.orbislinktv.transfer.ReceiveState
import io.github.nosferatuzodd7.orbislinktv.transfer.ReceiveTransferScreen
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.PayloadsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Accent
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Appearance
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Motion
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Backdrop
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbitPalette
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.ambientBackground
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbitBackground
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Scrims
import io.github.nosferatuzodd7.orbislinktv.ui.theme.overscanPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RegistrationException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RejectReason
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.novaContrast
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesError
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesEvents
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesScreen
import io.github.nosferatuzodd7.orbislinktv.ui.session.labelRes
import io.github.nosferatuzodd7.orbislinktv.ui.session.Status
import io.github.nosferatuzodd7.orbislinktv.ui.session.BlockedBanner
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesUiState
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Launching
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.light
import io.github.nosferatuzodd7.orbislinktv.ui.theme.LitBy
import io.github.nosferatuzodd7.orbislinktv.ui.theme.TransferLook
import io.github.nosferatuzodd7.orbislinktv.ui.theme.TransferMeter
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.PcTipSheet
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SelectedConsole
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.label
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreEvents
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreScreen
import io.github.nosferatuzodd7.orbislinktv.ui.store.ExampleFolders
import io.github.nosferatuzodd7.orbislinktv.ui.store.ExamplePackages
import io.github.nosferatuzodd7.orbislinktv.ui.store.OthersScreen
import io.github.nosferatuzodd7.orbislinktv.ui.store.OthersUiState
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreSheet
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreUiState
import io.github.nosferatuzodd7.orbislinktv.ui.store.failed
import io.github.nosferatuzodd7.orbislinktv.ui.store.ps4Contents
import io.github.nosferatuzodd7.orbislinktv.ui.store.ps5Contents
import io.github.nosferatuzodd7.orbislinktv.ui.store.SeveralRow
import io.github.nosferatuzodd7.orbislinktv.ui.store.severalRows
import io.github.nosferatuzodd7.orbislinktv.ui.store.read
import io.github.nosferatuzodd7.orbislinktv.consoleStoreFactory
import android.database.sqlite.SQLiteDatabase
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.store.ActivityJob
import io.github.nosferatuzodd7.orbislinktv.store.Catalogue
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleActivity
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleStore
import io.github.nosferatuzodd7.orbislinktv.store.FakeConsole
import io.github.nosferatuzodd7.orbislinktv.store.FakeStoreWeb
import io.github.nosferatuzodd7.orbislinktv.store.Installed
import io.github.nosferatuzodd7.orbislinktv.store.Leftover
import io.github.nosferatuzodd7.orbislinktv.store.Leftovers
import io.github.nosferatuzodd7.orbislinktv.store.OfficialTool
import io.github.nosferatuzodd7.orbislinktv.store.OtherDevice
import io.github.nosferatuzodd7.orbislinktv.store.OtherDevices
import io.github.nosferatuzodd7.orbislinktv.store.OtherJob
import io.github.nosferatuzodd7.orbislinktv.store.PackageStore
import io.github.nosferatuzodd7.orbislinktv.store.StoreContents
import io.github.nosferatuzodd7.orbislinktv.store.StoreException
import io.github.nosferatuzodd7.orbislinktv.store.StoreFailure
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreList
import io.github.nosferatuzodd7.orbislinktv.store.StoreOutcome
import io.github.nosferatuzodd7.orbislinktv.store.Told
import io.github.nosferatuzodd7.orbislinktv.store.ToolOffer
import io.github.nosferatuzodd7.orbislinktv.store.hexOf
import io.github.nosferatuzodd7.orbislinktv.store.storeRows
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import androidx.compose.ui.test.onAllNodesWithTag
import io.github.nosferatuzodd7.orbislinktv.ui.theme.ThemeBackdrop
import io.github.nosferatuzodd7.orbislinktv.ui.theme.SCENE_TAG
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Theme
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyRead
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyStep
import io.github.nosferatuzodd7.orbislinktv.trophies.Unsupported
import io.github.nosferatuzodd7.orbislinktv.trophyFtpFactory
import io.github.nosferatuzodd7.orbislinktv.ui.nova.LONG_NAME
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaEvents
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaExamples
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaScreen
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaUiState
import io.github.nosferatuzodd7.orbislinktv.ui.nova.assertNovaPage
import io.github.nosferatuzodd7.orbislinktv.ui.settings.PsnAccountsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.settings.PsnAccountsUiState
import io.github.nosferatuzodd7.orbislinktv.ui.settings.SavedPasscode
import io.github.nosferatuzodd7.orbislinktv.ui.trophies.FakePictures
import io.github.nosferatuzodd7.orbislinktv.ui.trophies.TrophiesScreen
import io.github.nosferatuzodd7.orbislinktv.ui.trophies.TrophiesState
import io.github.nosferatuzodd7.orbislinktv.ui.trophies.TrophiesViewModelTest
import io.github.nosferatuzodd7.orbislinktv.ui.trophies.TrophyArt
import io.github.nosferatuzodd7.orbislinktv.ui.trophies.TrophyExamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import io.github.nosferatuzodd7.orbislinktv.ui.settings.StorageScreen
import io.github.nosferatuzodd7.orbislinktv.ui.settings.StorageUiState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.UnlockDetect
import io.github.nosferatuzodd7.orbislinktv.session.LastSession
import io.github.nosferatuzodd7.orbislinktv.session.LastSessionStore
import org.robolectric.annotation.GraphicsMode
import io.github.nosferatuzodd7.orbislinktv.RemotePlaySession
import io.github.nosferatuzodd7.orbislinktv.inputDevicesFactory
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.QuitReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionError
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import io.github.nosferatuzodd7.orbislinktv.sessionBackendFactory
import io.github.nosferatuzodd7.orbislinktv.ui.session.FakeBackend
import io.github.nosferatuzodd7.orbislinktv.ui.session.NoPads
import io.github.nosferatuzodd7.orbislinktv.ui.session.OnePad
import org.junit.After
import java.io.File

/**
 * PNGs of screens for docs/screenshots, rendered by Robolectric's native graphics on the JVM (no TV, no emulator).
 * Opt-in: the build leaves it out unless it gets -PscreenshotDir and -PscreenshotRuntime (app/build.gradle.kts), so CI
 * never runs it. Each test is one screen in one state; the file name says which.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val dir: String = checkNotNull(System.getProperty("orbislinktv.screenshots")) { "run with -PscreenshotDir" }

    /** What [app] is drawn in. */
    private var look by mutableStateOf(Appearance())

    // A fake session behind Play, and one gamepad: the billboard as on a TV with a controller paired.
    private val backend = FakeBackend()

    init {
        RemotePlaySession.reset()
        sessionBackendFactory = { backend }
        inputDevicesFactory = { OnePad() }
        RemotePlaySession.controllers(RuntimeEnvironment.getApplication()).start() // what MainActivity's onResume does
        // A TV with a microphone: Settings shows Microphone in Remote Play off, as it starts, not unavailable.
        shadowOf(RuntimeEnvironment.getApplication().packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_MICROPHONE, true)
    }

    @After fun tearDown() = RemotePlaySession.reset()

    private fun shootFocused(name: String, title: String, content: @Composable () -> Unit) {
        shoot(name, title, content = content)
        assertEquals("$name: control-sized near-white regions", 1, whiteControls(save(name, title)))
    }

    private fun shoot(name: String, title: String, billboard: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent {
            OrbisLinkTvTheme {
                Surface(Modifier.fillMaxSize().ambientBackground(OrbisTheme.colors, OrbisTheme.appearance), colors = SurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = OrbisTheme.colors.text)) {
                    // The backdrop as the app draws it (Orbit's still: no video decoder on the JVM) under the screen.
                    if (OrbisTheme.appearance.backdrop == Backdrop.Orbit) OrbitBackground(OrbisTheme.appearance, videoAllowed = false, billboard = billboard)
                    Scrims()
                    Box(Modifier.padding(overscanPadding())) { content() }
                }
            }
        }
        save(name, title)
    }

    /** Saves the screen once it shows [title] (a substring of some text on it): a shot of the wrong screen fails here. */
    private fun save(name: String, title: String): Bitmap {
        rule.waitForIdle()
        // A name's dots are found on another thread.
        val names = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(LitBy)).fetchSemanticsNodes().map { it.config[LitBy] }
        if (names.isNotEmpty()) {
            rule.waitUntil(10_000) { names.all { it.shown != null } }
            Thread.sleep(200)
            rule.waitForIdle()
        }
        // And a scene on its own, which comes in late.
        if (rule.onAllNodesWithTag(SCENE_TAG).fetchSemanticsNodes().isNotEmpty()) repeat(5) { Thread.sleep(100); rule.mainClock.advanceTimeBy(200); rule.waitForIdle() }
        assertTrue("$name: no \"$title\" on screen", rule.onAllNodesWithText(title, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    /** Saves the screen and checks the focus shows: exactly one control-sized near-white region, the focused control (a theme's fill is not white). */
    private fun saveFocused(name: String, title: String) {
        val regions = whiteControls(save(name, title))
        if (look.theme != Theme.Premiere) return
        assertEquals("$name: control-sized near-white regions", 1, regions)
    }

    private fun press(key: Key) {
        rule.onNode(isFocused()).performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun string(id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().getString(id, *args)

    /** Waits for the launch focus on the hero, then goes up to the top bar and along it to [tab], which opens after its debounce. */
    private fun openTab(tab: Int) {
        rule.waitUntil(5_000) { focusedText() != null }
        press(Key.DirectionUp)
        repeat(3) { if (focusedText() != string(tab)) press(Key.DirectionRight) }
        assertEquals(string(tab), focusedText())
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
    }

    /** A fictitious last stream (yesterday, 72 min, 1080p60) and GoldHEN on the first console, so the hero shows both. */
    private fun seed(repository: FakeRemotePlayRepository) {
        repository.unlocks[SampleConsoles[0].id] = Unlock.Hen("GoldHEN", "2.4b18")
        LastSessionStore.create(RuntimeEnvironment.getApplication())
            .save(SampleConsoles[0].id, LastSession(System.currentTimeMillis() - 26 * 3_600_000L, 72 * 60_000L, 1080, 60))
    }

    private fun focusedText() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString()

    /** The whole app over [consoles], [registered] ones registered, once the first is listed and has the launch focus. */
    @OptIn(ExperimentalTestApi::class)
    private fun app(
        consoles: Result<List<Console>>,
        registered: Set<String> = emptySet(),
        size: UiSize = UiSize.Medium,
        gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null,
        /** What the first console's FTP probe answers, after [seed]'s GoldHEN. */
        unlock: Unlock? = null,
        answers: Map<String, Console> = emptyMap(),
        ready: () -> Boolean,
        shots: () -> Unit,
    ) {
        val repository = FakeRemotePlayRepository(consoles, answers).apply { this.registered += registered; discoveryGate = gate }
        seed(repository)
        unlock?.let { repository.unlocks[SampleConsoles[0].id] = it }
        val previous = remotePlayRepositoryFactory
        remotePlayRepositoryFactory = { repository }
        try {
            rule.setContent { OrbisLinkTvTheme(size, look) { OrbisLinkTvApp(uiSize = size, appearance = look, onAppearanceChange = { look = it }) } }
            rule.waitUntil(5_000) { ready() }
            rule.waitUntil(5_000) { rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
            shots()
        } finally {
            remotePlayRepositoryFactory = previous
        }
    }

    /** Tactical, Ember and Bloom on the app's main screens: theme-<theme>-<what>-<tag>.png, with its scene where this machine has it (-PscreenshotScenes). */
    private fun themeInApp(theme: Theme, size: UiSize, text: Float, tag: String) {
        RuntimeEnvironment.setFontScale(text)
        look = Appearance(theme = theme)
        val name = "theme-${theme.key}"
        app(Result.success(SampleConsoles), SampleConsoles.take(2).map { it.id }.toSet(), size, ready = listed(SampleConsoles[0].name)) {
            save("$name-play-$tag", SampleConsoles[0].name)
            // Here the top bar is over the page and the text has its real width: the scene touches none of it.
            val scene = rule.onAllNodesWithTag(SCENE_TAG).fetchSemanticsNodes().singleOrNull()?.boundsInRoot
            assertEquals(theme.scene != null, scene != null)
            if (scene != null) assertEquals(emptyList<Any>(), rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes().filter { it.boundsInRoot.overlaps(scene) }.map { it.config[SemanticsProperties.Text] })
            openTab(R.string.nav_settings)
            press(Key.DirectionDown)
            repeat(10) { if (focusedText()?.startsWith(string(R.string.settings_appearance)) != true) press(Key.DirectionDown) }
            press(Key.DirectionRight)
            save("$name-settings-$tag", string(R.string.appearance_theme))
            press(Key.DirectionLeft)
            repeat(12) { if (focusedText() != string(R.string.nav_settings)) press(Key.DirectionUp) }
            press(Key.DirectionLeft)
            rule.mainClock.advanceTimeBy(400)
            press(Key.DirectionDown)
            openTile(1)
            save("$name-rest-$tag", SampleConsoles[1].name)
            press(Key.DirectionDown)
            rule.mainClock.advanceTimeBy(400)
            save("$name-row-$tag", SampleConsoles[1].name)
            press(Key.DirectionUp)
            openTile(0)
            press(Key.Menu)
            rule.mainClock.advanceTimeBy(1_000)
            save("$name-sheet-$tag", string(R.string.session_settings))
        }
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun themeTactical1080p() = themeInApp(Theme.Tactical, UiSize.Medium, 1f, "medium")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun themeEmber1080p() = themeInApp(Theme.Ember, UiSize.Medium, 1f, "medium")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun themeBloom1080p() = themeInApp(Theme.Bloom, UiSize.Medium, 1f, "medium")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun themeTacticalLarge1080p() = themeInApp(Theme.Tactical, UiSize.Large, 1.3f, "large-text130")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun themeEmberLarge1080p() = themeInApp(Theme.Ember, UiSize.Large, 1.3f, "large-text130")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun themeBloomLarge1080p() = themeInApp(Theme.Bloom, UiSize.Large, 1.3f, "large-text130")

    /** The themes' other screens, each in the room the app gives it: the stream's menu and its question, the Store's list, a transfer under way, NOVA, Payloads and one of them, the PIN's page, Storage and About. */
    private fun themesElsewhere(size: UiSize, tag: String) {
        val app = ps4Contents().rows[0]
        val sending = StoreJob.Running(SampleConsoles[0], app.name, StoreStep.Stage.Sending, 12_897_485, 27_262_976, 3_355_443)
        val list = StoreUiState(ps4Contents(), replacesPackages = true)
        val video = Brush.linearGradient(listOf(Color(0xFF1F3B57), Color(0xFF3E5E4A)))
        val pad = GamepadInfo(3, "DualSense Wireless Controller", ControllerProfile.detect(0x054C, 0x0CE6), emptyMap(), hasRumble = true)
        var theme by mutableStateOf(Theme.Tactical)
        var store by mutableStateOf<StoreUiState?>(list)
        var page by mutableStateOf<(@Composable () -> Unit)?>(null)
        rule.setContent {
            OrbisLinkTvTheme(size, Appearance(theme = theme)) {
                Surface(Modifier.fillMaxSize().background(video), colors = SurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = OrbisTheme.colors.text)) {
                    val shown = store
                    val other = page
                    if (other != null) {
                        ThemeBackdrop(theme)
                        CompositionLocalProvider(LocalTopInset provides 72.dp) { Box(Modifier.padding(overscanPadding())) { other() } }
                    } else if (shown == null) StreamMenu(StreamStats(1920, 1080, fps = 59.6, bitrateMbps = 14.8, packetLoss = 0.002, connectRttMs = 6.0), listOf(pad), muted = false, {}, {}, {}, {}, onResizePicture = {}, onResetPicture = {}, onRest = { true })
                    else {
                        ThemeBackdrop(theme)
                        Box(Modifier.padding(overscanPadding()).padding(top = 72.dp)) { StoreScreen(SampleConsoles[0].name, shown, object : StoreEvents {}, onDone = {}) }
                    }
                }
            }
        }
        for (each in Theme.entries - Theme.Premiere) {
            store = null
            theme = each
            look = Appearance(theme = each)
            val name = "theme-${each.key}"
            save("$name-stream-menu-$tag", string(R.string.stream_resume))
            repeat(12) { if (focusedText() != string(R.string.stream_rest)) press(Key.DirectionRight) }
            press(Key.DirectionCenter)
            save("$name-question-$tag", string(R.string.stream_rest_title))
            store = list
            save("$name-store-$tag", "de Exemplo")
            store = list.copy(sheet = StoreSheet(app, StoreStep.ConfirmInstall(app.sources[0])))
            rule.mainClock.advanceTimeBy(1_000)
            save("$name-dialog-$tag", string(R.string.hbstore_confirm_replace_explain))
            store = list
            rule.waitForIdle()
            store = list.copy(sheet = StoreSheet(app, StoreStep.Working(sending)))
            rule.mainClock.advanceTimeBy(1_000)
            Thread.sleep(300)
            save("$name-transfer-$tag", string(R.string.hbstore_stage_sending))
            page = { NovaScreen(NovaExamples.ps4, NovaExamples.connected, object : NovaEvents {}, onDone = {}) }
            save("$name-nova-$tag", "NOVA")
            page = { Box(Modifier.padding(top = 72.dp)) { Payloads(examplePayloads) } }
            save("$name-payloads-$tag", "ftpsrv.elf")
            rule.onNode(androidx.compose.ui.test.hasText("ftpsrv.elf", substring = true) and androidx.compose.ui.test.hasClickAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            saveFocused("$name-payload-$tag", "ftpsrv.elf")
            page = { Box(Modifier.padding(top = 72.dp)) { RegistrationPage(SampleConsoles[0], SelectedConsole(SampleConsoles[0].id), listOf(PsnAccount("AQIDBAUGBwg=", "PlayerOne")), remember { FocusRequester() }, remember { FocusRequester() }, object : ConsolesEvents {}) } }
            save("$name-pin-$tag", "PlayerOne")
            page = { Box(Modifier.padding(top = 72.dp)) { StorageScreen(StorageUiState(SampleConsoles.take(2), left = Leftovers(listOf(Leftover(Leftover.Kind.Other, "/a", "Jogo de Exemplo.pkg", true, 18_400_000_000, "20261223213000")), whole = true))) } }
            save("$name-storage-$tag", "Jogo de Exemplo.pkg")
            page = { Box(Modifier.padding(top = 72.dp)) { AboutScreen("0.1.0", UpdatesUiState(enabled = true, channel = Channel.BETA), {}, {}, {}, {}) } }
            save("$name-about-$tag", "0.1.0")
            page = null
        }
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun themesElsewhere1080p() = themesElsewhere(UiSize.Medium, "medium")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun themesElsewhereLarge1080p() {
        RuntimeEnvironment.setFontScale(1.3f)
        themesElsewhere(UiSize.Large, "large-text130")
    }

    /** What the app gained after the themes, in each: one app on several consoles, what other devices do, the Store's job under way, the question before NOVA is sent, its button among six, rest mode's whole warning. theme-<theme>-<what>-<tag>.png. */
    private fun themesSince(size: UiSize, tag: String) {
        val rows = severalRows().let { all -> all.toMutableList().also { it[1] = all[1].copy(console = all[1].console.copy(name = "Quarto (192.0.2.32)")) } }
        val app = rows[1].app!!
        fun running(one: SeveralRow, waits: Boolean = false) = one.copy(job = StoreJob.Running(one.console, app.name, if (waits) StoreStep.Stage.Checking else StoreStep.Stage.Sending, 42, 100, titleId = app.titleId, several = true), waits = waits)
        val theirs = ActivityJob("8f2b7d1e5a904c63", "store_app", "pc", "sending", "Jogo de Exemplo", app.titleId, percent = 42)
        val asks = StoreJob.Asks(rows[2].console, app.name, StoreStep.Stage.Checking, listOf(OtherJob("3f9a1c07", theirs, noNews = false)), Told(), app.titleId) { true }
        val step = StoreStep.Several(app.name, app.titleId, rows, setOf(rows[1].console.id, rows[2].console.id))
        val jobs = step.copy(rows = listOf(rows[0].copy(job = StoreJob.Failed(rows[0].console, app.name, StoreException(StoreFailure.ConsoleLost), app.titleId, several = true)), rows[2].copy(job = asks), running(rows[1]), running(rows[6], waits = true)), chosen = emptySet())
        val others = OtherDevices(listOf(OtherDevice("3f9a1c07", ConsoleActivity("c41b09e2", 1, 0, listOf(theirs, theirs.copy(id = "8f2b7d1e5a904c64", op = "install_pkg", from = "phone-pc", state = "waiting", title = "exemplo.pkg", percent = -1)), listOf(theirs.copy(id = "8f2b7d1e5a904c65", op = "delete_pkg", state = "done", title = "extra.pkg"))), noNews = false)), unknown = false, newer = false)
        val sending = StoreJob.Running(SampleConsoles[0], app.name, StoreStep.Stage.Sending, 12_897_485, 27_262_976, 3_355_443, told = Told(unknown = true))
        val list = StoreUiState(ps5Contents(), isPs5 = true, severalOffered = true)
        fun store(state: StoreUiState) = @Composable { StoreScreen("Sala", state, object : StoreEvents {}, onDone = {}) }
        fun sheet(step: StoreStep) = store(list.copy(sheet = StoreSheet(app, step, "Instala outras apps.")))
        val card = SampleConsoles[0].let { ConsolesUiState(SampleConsoles, registeredIds = setOf(it.id), selected = SelectedConsole(it.id), unlocks = mapOf(it.id to Unlock.Hen("GoldHEN", null)), trophies = setOf(it.id)) }
        var theme by mutableStateOf(Theme.Tactical)
        var bare by mutableStateOf(false) // the billboard and the stream have the whole screen
        var page by mutableStateOf(store(list))
        rule.setContent {
            OrbisLinkTvTheme(size, Appearance(theme = theme)) {
                Surface(Modifier.fillMaxSize(), colors = SurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = OrbisTheme.colors.text)) {
                    ThemeBackdrop(theme)
                    CompositionLocalProvider(LocalBringIntoViewSpec provides PivotBringIntoView) { Box(if (bare) Modifier else Modifier.padding(overscanPadding()).padding(top = 72.dp)) { androidx.compose.runtime.key(page) { page() } } }
                }
            }
        }
        for (each in Theme.entries - Theme.Premiere) {
            theme = each
            look = Appearance(theme = each)
            fun shot(what: String, title: String, whole: Boolean = false, next: (@Composable () -> Unit)? = null) {
                if (next != null) { bare = whole; page = next }
                rule.waitForIdle()
                rule.mainClock.advanceTimeBy(1_000)
                save("theme-${each.key}-$what-$tag", title)
            }
            shot("store-app", app.name, next = sheet(StoreStep.Details))
            shot("several", string(R.string.hbstore_several_title), next = sheet(step))
            repeat(2) { press(Key.DirectionUp) }
            shot("several-top", "Sala")
            repeat(7) { press(Key.DirectionDown) }
            press(Key.DirectionRight)
            shot("several-end", string(R.string.sheet_close))
            shot("several-confirm", string(R.string.hbstore_confirm_install, app.name), next = sheet(step.copy(over = StoreStep.Several.Install)))
            shot("several-jobs", string(R.string.hbstore_several_title), next = sheet(jobs))
            shot("several-stop", string(R.string.hbstore_several_cancel_all), next = sheet(jobs.copy(over = StoreStep.Several.Stop(jobs.rows[2].console))))
            shot("several-line", app.name, next = store(list.copy(several = jobs.rows)))
            shot("job-line", app.name, next = store(list.copy(here = sending, others = others)))
            repeat(2) { press(Key.DirectionUp) }
            assertTrue("${focusedText()}", focusedText()!!.startsWith(app.name))
            shot("job-line-focused", app.name)
            shot("job-sheet", string(R.string.hbstore_stop), next = store(list.copy(here = sending, sheet = StoreSheet(app, StoreStep.Working(sending), ""))))
            shot("store-other", string(R.string.activity_install_anyway), next = sheet(StoreStep.ConfirmOther(asks)))
            shot("tools", "Jogo de Exemplo", next = store(list.copy(toolFolder = "/data/etaHEN/payloads", tools = OfficialTool.entries, toolPictures = listOf(OfficialTool.TitanCore, OfficialTool.NexHen).associateWith { drawnTrophyPicture(TrophyArt(it.label, 1))!! })))
            repeat(5) { press(Key.DirectionDown) }
            shot("tools", "GitHub")
            shot("others", "Jogo de Exemplo", next = { OthersScreen(SampleConsoles[0].name, OthersUiState().read(others), onDone = {}) })
            press(Key.DirectionCenter)
            shot("others-sheet", string(R.string.activity_where_it_was_started, string(R.string.activity_who_of_pc)))
            shot("others-none", string(R.string.others_none), next = { OthersScreen(SampleConsoles[0].name, OthersUiState().read(others.copy(devices = emptyList())), onDone = {}) })
            shot("storage-other", "42%", next = { StorageScreen(StorageUiState(SampleConsoles.take(2), left = Leftovers(listOf(Leftover(Leftover.Kind.Other, "/a", "Jogo de Exemplo.pkg", true, 18_400_000_000, "20261223213000")), whole = true), other = asks.copy(stage = StoreStep.Stage.Deleting))) })
            val left = PayloadItem("kstuff.elf", "/data/OnionHEN/payloads/kstuff.elf", "onionhen-payloads", 1, "", "", "", 9021, critical = false, AutoStart.MARKER, "", onBoot = true, leftOf = "OnionHEN")
            val own = left.copy(path = "/data/etaHEN/payloads/kstuff.elf", folderId = "etahen-payloads", leftOf = null)
            shot("payloads-left", "OnionHEN", next = { PayloadsScreen("Sala", PayloadsState.Ready(listOf(own, left, left.copy(name = "ftpsrv.elf", path = "/b", onBoot = false)), emptyList(), activator = Activator.ETAHEN), null, null, {}, { _, _ -> }, {}, {}, {}, {}) })
            press(Key.DirectionDown)
            shot("payloads-left-card", "OnionHEN")
            shot("nova-ask", string(R.string.nova_offer_question), next = { NovaScreen(NovaExamples.ps4, NovaExamples.confirms, object : NovaEvents {}, onDone = {}) })
            shot("nova-unseen", "NOVA", next = { NovaScreen(NovaExamples.ps4, NovaExamples.runsUnseen, object : NovaEvents {}, onDone = {}) })
            shot("nova-again", string(R.string.nova_check_again), next = { NovaScreen(NovaExamples.ps4, NovaExamples.waiting, object : NovaEvents {}, onDone = {}) })
            shot("send", string(R.string.nova_connect), next = { ConsolesScreen(card, object : ConsolesEvents {}, onOpenNova = {}, onOpenStore = {}, onOpenTrophies = {}, onOpenOthers = {}) })
            rule.onNodeWithContentDescription(string(R.string.hero_more_for, SampleConsoles[0].name)).performSemanticsAction(SemanticsActions.OnClick)
            shot("send-sheet", string(R.string.others_open))
            val asleep = SampleConsoles[0].copy(state = ConsoleState.Standby)
            val (wake, tries) = listOf(card.copy(consoles = listOf(asleep) + SampleConsoles.drop(1)), card.copy(selected = SelectedConsole(asleep.id, ended = SessionState.Failed(SampleConsoles[0], SessionError.entries.first { it.retryable }))))
            shot("wake", string(R.string.hero_wake_and_play), next = { ConsolesScreen(wake, object : ConsolesEvents {}) })
            shot("session-failed", string(tries.selected!!.ended.let { (it as SessionState.Failed).error.labelRes() }), next = { ConsolesScreen(tries, object : ConsolesEvents {}) })
            shot("session-connecting", string(R.string.session_connect_no_controller), next = { ConsolesScreen(card, object : ConsolesEvents {}, launching = Launching(asleep.id), noController = true) })
            shot("stream-lines", string(R.string.session_content_blocked), whole = true, next = { Status(string(R.string.session_reconnecting, 2)); BlockedBanner(true) })
            shot("stream-menu", string(R.string.stream_resume), whole = true, next = { StreamMenu(StreamStats(1920, 1080, fps = 59.6, bitrateMbps = 14.8, packetLoss = 0.002, connectRttMs = 6.0), emptyList(), muted = false, {}, {}, {}, {}, onResizePicture = {}, onResetPicture = {}, onRest = { true }, isPs5 = true, restMayTurnOff = true) })
            repeat(12) { if (focusedText() != string(R.string.stream_rest)) press(Key.DirectionRight) }
            press(Key.DirectionCenter)
            shot("rest-ps5", string(R.string.stream_rest_title))
        }
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun themesSince1080p() = themesSince(UiSize.Medium, "medium")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun themesSinceLarge1080p() = themesSince(UiSize.Large, "large-text130")

    private fun listed(name: String) = { rule.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }

    /** From the primary slot down to the row, to tile [index]; OK makes it the hero and focuses its primary slot. */
    private fun openTile(index: Int) {
        press(Key.DirectionDown)
        repeat(4) { press(Key.DirectionLeft) } // the first tile: the row does not wrap
        repeat(index) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
    }

    /**
     * The whole app on Consoles, with fictitious consoles, at each interface size: consoles-<size>-<resolution>.png, and
     * consoles-topbar-medium-<resolution>.png with the focus on the top bar. docs/screenshots keeps the 1080p ones only.
     */
    @OptIn(ExperimentalTestApi::class)
    private fun consoles(resolution: String) {
        val repository = FakeRemotePlayRepository(Result.success(SampleConsoles)).apply { registered += SampleConsoles[0].id }
        seed(repository)
        val previous = remotePlayRepositoryFactory
        remotePlayRepositoryFactory = { repository }
        val hero = SampleConsoles[0].name
        try {
            var size by mutableStateOf(UiSize.Medium)
            var look by mutableStateOf(Appearance())
            rule.setContent { OrbisLinkTvTheme(size, look) { OrbisLinkTvApp(uiSize = size, appearance = look) } }
            rule.waitUntil(5_000) { rule.onAllNodesWithText(SampleConsoles[0].name).fetchSemanticsNodes().isNotEmpty() }
            // The app opens with the focus on the hero's Play, white from the first frame it is drawn in.
            rule.waitUntil(5_000) { rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
            for (each in UiSize.entries) {
                size = each
                saveFocused("consoles-${each.name.lowercase()}-$resolution", hero)
            }
            size = UiSize.Medium
            // Two other looks from Settings > Appearance: another accent on the diagonal wash, and one on plain night.
            look = Appearance(Accent.Nova, Backdrop.Gradient)
            save("consoles-nova-gradient-medium-$resolution", hero)
            look = Appearance(Accent.Orbis, Backdrop.Solid)
            save("consoles-orbis-solid-medium-$resolution", hero)
            // Orbit in Indigo (Graphite is the default, above): the first frame here (no video decoder on the JVM).
            look = Appearance(backdrop = Backdrop.Orbit, orbit = OrbitPalette.Indigo)
            save("consoles-orbit-indigo-medium-$resolution", hero)
            look = Appearance()
            rule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) } // up onto the top bar
            rule.waitForIdle()
            save("consoles-topbar-medium-$resolution", string(R.string.nav_settings))
        } finally {
            remotePlayRepositoryFactory = previous
        }
    }

    /**
     * About in the whole app, at each interface size: about-<size>-<resolution>.png with the focus on its first button,
     * about-channel-medium-<resolution>.png with it on the channel tag; then its Credits page,
     * about-credits-<size>-<resolution>.png on the first credit card, and about-footer-medium-<resolution>.png at its foot.
     */
    @OptIn(ExperimentalTestApi::class)
    private fun about(resolution: String) {
        val repository = FakeRemotePlayRepository(Result.success(SampleConsoles))
        val previous = remotePlayRepositoryFactory
        remotePlayRepositoryFactory = { repository }
        try {
            var size by mutableStateOf(UiSize.Medium)
            rule.setContent { OrbisLinkTvTheme(size) { OrbisLinkTvApp(uiSize = size) } }
            openTab(R.string.nav_about)
            press(Key.DirectionDown) // into About: the focus lands on its first button
            val version = "v" + BuildConfig.VERSION_NAME
            for (each in UiSize.entries) {
                size = each
                saveFocused("about-${each.name.lowercase()}-$resolution", version)
            }
            size = UiSize.Medium
            press(Key.DirectionUp) // the channel tag, a toggle
            save("about-channel-medium-$resolution", version)
            press(Key.DirectionDown)
            repeat(4) { if (focusedText() != string(R.string.about_credits_open)) press(Key.DirectionRight) }
            press(Key.DirectionCenter) // the Credits page, the focus on its first card
            rule.waitUntil(5_000) { focusedText() != null && focusedText() != string(R.string.about_credits_open) }
            for (each in UiSize.entries) {
                size = each
                repeat(8) { if (focusedText()?.startsWith("chiaki-ng") != true) press(Key.DirectionDown) }
                save("about-credits-${each.name.lowercase()}-$resolution", string(R.string.about_credits_title))
            }
            size = UiSize.Medium
            repeat(12) { press(Key.DirectionDown) }
            save("about-footer-medium-$resolution", string(R.string.about_credits_title))
        } finally {
            remotePlayRepositoryFactory = previous
        }
    }

    /**
     * Registering a console, on the PIN step with two digits typed, at each interface size: register-pin-<size>-<resolution>.png.
     * The keypad is the app's own 3×4 grid; the system keyboard never opens on this step.
     */
    @OptIn(ExperimentalTestApi::class)
    private fun registerPin(resolution: String) {
        val repository = FakeRemotePlayRepository(Result.success(SampleConsoles))
        val previous = remotePlayRepositoryFactory
        remotePlayRepositoryFactory = { repository }
        try {
            var size by mutableStateOf(UiSize.Medium)
            rule.setContent { OrbisLinkTvTheme(size) { OrbisLinkTvApp(uiSize = size) } }
            rule.waitUntil(5_000) { rule.onAllNodesWithText(SampleConsoles[0].name).fetchSemanticsNodes().isNotEmpty() }
            rule.waitUntil(5_000) { rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
            // The launch hero (the first console, not registered) offers Register this TV: its page opens on step 1,
            // "Nova conta" focused; a fictitious decimal account id, OK: step 2, the PIN, then two digits.
            press(Key.DirectionCenter)
            if (resolution == "1080p") saveFocused("register-account-medium-$resolution", string(R.string.register_step, 1, 2))
            listOf(Key.DirectionCenter, Key.Five).forEach(::press)
            listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionRight, Key.DirectionRight, Key.DirectionCenter).forEach(::press)
            listOf(Key.One, Key.Two).forEach(::press)
            rule.onNodeWithText("Passo 2 de 2").assertExists()
            for (each in UiSize.entries) {
                size = each
                save("register-pin-${each.name.lowercase()}-$resolution", string(R.string.register_step, 2, 2))
            }
        } finally {
            remotePlayRepositoryFactory = previous
        }
    }

    @Test
    fun registrationMessagesFitThePinPageEn() = registrationMessages("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun registrationMessagesFitThePinPagePt() = registrationMessages("pt")

    /** What the PIN page says of a console that is not ready or does not answer is whole wherever a plain refusal is (the largest sizes have no room for either). */
    @OptIn(ExperimentalTestApi::class)
    private fun registrationMessages(language: String) {
        val console = SampleConsoles[1].copy(name = "PlayStation 5 da sala", state = ConsoleState.Ready)
        val repository = FakeRemotePlayRepository(Result.success(listOf(console)))
        val previous = remotePlayRepositoryFactory
        remotePlayRepositoryFactory = { repository }
        try {
            var case by mutableStateOf(UiSize.Medium to 1f)
            rule.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, case.second)) {
                    OrbisLinkTvTheme(case.first) { OrbisLinkTvApp(uiSize = case.first) }
                }
            }
            rule.waitUntil(5_000) { rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() && focusedText() == string(R.string.hero_register) }
            fun ok() = (List(3) { Key.DirectionDown } + List(2) { Key.DirectionRight } + Key.DirectionCenter).forEach(::press)
            listOf(Key.DirectionCenter, Key.DirectionCenter, Key.Five).forEach(::press)
            ok()
            val cut = mutableMapOf<Pair<UiSize, Float>, MutableList<String>>()
            for ((failure, message) in listOf(
                RegistrationException.Rejected(RejectReason.Other) to R.string.error_rejected,
                RegistrationException.Rejected(RejectReason.NotReady) to R.string.error_not_ready,
                RegistrationException.NoAnswer(console.address) to R.string.register_no_answer,
            )) {
                repository.registerFailure = failure
                listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight).forEach(::press)
                ok()
                for (size in UiSize.entries) for (scale in listOf(1f, 1.3f)) {
                    case = size to scale
                    val name = "${RuntimeEnvironment.getApplication().resources.getResourceEntryName(message)}-$language-${size.name.lowercase()}${if (scale > 1f) "-font130" else ""}"
                    save(name, string(message))
                    if (wholeLines(string(message)) == null) cut.getOrPut(case) { mutableListOf() } += name
                }
                case = UiSize.Medium to 1f
                rule.waitForIdle()
            }
            assertEquals(emptyList<String>(), cut.values.filter { "error_rejected" !in it.first() })
        } finally {
            remotePlayRepositoryFactory = previous
        }
    }

    /**
     * The stream's own screens over a stand-in for the video, at each interface size: stream-menu-<size>-<resolution>.png
     * (Back during Remote Play) and login-pin-<size>-<resolution>.png (the console's 4-digit sign-in passcode).
     */
    @OptIn(ExperimentalTestApi::class)
    private fun stream(resolution: String) {
        var size by mutableStateOf(UiSize.Medium)
        var pin by mutableStateOf(false)
        val stats = StreamStats(1920, 1080, fps = 59.6, bitrateMbps = 14.8, packetLoss = 0.002, connectRttMs = 6.0)
        val pad = GamepadInfo(3, "DualSense Wireless Controller", ControllerProfile.detect(0x054C, 0x0CE6), emptyMap(), hasRumble = true)
        rule.setContent {
            OrbisLinkTvTheme(size) {
                Surface(
                    Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF1F3B57), Color(0xFF3E5E4A)))),
                    colors = SurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = OrbisTheme.colors.text),
                ) {
                    if (pin) LoginPinPrompt(retry = false, onSubmit = {}, onCancel = {})
                    else StreamMenu(stats, listOf(pad), muted = false, {}, {}, {}, {}, onResizePicture = {}, onResetPicture = {}, onRest = { true })
                }
            }
        }
        // Resume has the focus from the start, drawn white from the first frame.
        for (each in UiSize.entries) {
            size = each
            saveFocused("stream-menu-${each.name.lowercase()}-$resolution", string(R.string.stream_resume))
        }
        size = UiSize.Medium
        // Stats, toggled on: the compact panel top right, over the same row.
        repeat(10) { if (focusedText() != string(R.string.stream_stats)) press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        save("stream-menu-stats-medium-$resolution", "1920")
        pin = true
        for (each in UiSize.entries) {
            size = each
            save("login-pin-${each.name.lowercase()}-$resolution", string(R.string.session_login_pin_title))
        }
    }

    /**
     * Settings in two panes, in the whole app: settings-medium-<resolution>.png with the focus on the first category, and
     * settings-controllers-medium-<resolution>.png with Controllers' pane, focus on Test controller,
     * settings-appearance-medium-<resolution>.png with Appearance's choices on the right, the focus on the Orbis accent
     * next to the chosen Aurora.
     */
    @OptIn(ExperimentalTestApi::class)
    private fun appearance(resolution: String) {
        val repository = FakeRemotePlayRepository(Result.success(SampleConsoles))
        val previous = remotePlayRepositoryFactory
        remotePlayRepositoryFactory = { repository }
        try {
            rule.setContent { OrbisLinkTvTheme { OrbisLinkTvApp() } }
            openTab(R.string.nav_settings)
            press(Key.DirectionDown)
            saveFocused("settings-medium-$resolution", string(R.string.settings_accounts_desc))
            // Controllers: the PlayStation buttons (Android checked), then its two rows, the focus on the test's.
            press(Key.DirectionDown)
            press(Key.DirectionCenter)
            assertEquals(string(R.string.pad_layout_auto), focusedText())
            repeat(4) { if (focusedText() != string(R.string.settings_controller_test)) press(Key.DirectionDown) } // the chips may wrap
            assertEquals(string(R.string.settings_controller_test), focusedText())
            saveFocused("settings-controllers-medium-$resolution", string(R.string.settings_controllers_list))
            press(Key.DirectionLeft)
            val look = string(R.string.settings_appearance)
            repeat(10) { if (focusedText()?.startsWith(look) != true) press(Key.DirectionDown) }
            press(Key.DirectionRight) // into its choices, on the first: the theme, then the chosen Aurora
            assertEquals(string(R.string.theme_own), focusedText())
            press(Key.DirectionDown)
            assertEquals("Aurora", focusedText())
            press(Key.DirectionRight)
            assertEquals("Orbis", focusedText())
            // A focused chip's pill with its swatch and word fills less than a button: no white-region count here.
            save("settings-appearance-medium-$resolution", string(R.string.settings_appearance_desc))
        } finally {
            remotePlayRepositoryFactory = previous
        }
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun appearance1080p() = appearance("1080p")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-tvdpi")
    fun stream720p() = stream("720p")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun stream1080p() = stream("1080p")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-tvdpi")
    fun registerPin720p() = registerPin("720p")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun registerPin1080p() = registerPin("1080p")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-tvdpi")
    fun about720p() = about("720p")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun about1080p() = about("1080p")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xxxhdpi")
    fun about4k() = about("4k")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-tvdpi")
    fun consoles720p() = consoles("720p")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun consoles1080p() = consoles("1080p")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xxxhdpi")
    fun consoles4k() = consoles("4k")

    // The billboard's other states, ⋯ sheet and forget confirmation (fictitious consoles, 1080p, Medium).
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun billboardStates1080p() {
        app(Result.success(SampleConsoles), SampleConsoles.take(2).map { it.id }.toSet(), ready = listed(SampleConsoles[0].name)) {
            // Ready is consoles-medium-1080p.
            openTile(1)
            saveFocused("consoles-standby-medium-1080p", SampleConsoles[1].name)
            openTile(2)
            saveFocused("consoles-unregistered-medium-1080p", string(R.string.hero_register))
            press(Key.DirectionDown) // the row in full, its words shown, the hero's tile focused
            rule.mainClock.advanceTimeBy(400)
            save("consoles-row-medium-1080p", SampleConsoles[2].name)
            press(Key.DirectionUp) // back to the hero: Down from the row would reach the tip about the PC app
            openTile(0)
            press(Key.Menu) // the ⋯ sheet of the hero: its details, Stream settings focused, Forget last
            saveFocused("consoles-sheet-medium-1080p", string(R.string.session_settings))
            press(Key.DirectionCenter) // its second level, Resolution focused; a PS4, so the codec says why it is H.264
            saveFocused("consoles-stream-settings-medium-1080p", string(R.string.setting_codec_ps4))
            repeat(6) { if (focusedText() != string(R.string.controllers_done)) press(Key.DirectionDown) }
            press(Key.DirectionCenter) // Done: back on Stream settings
            repeat(6) { if (focusedText() != string(R.string.console_forget)) press(Key.DirectionDown) }
            press(Key.DirectionCenter) // the confirmation, Cancel focused
            saveFocused("consoles-forget-confirm-medium-1080p", string(R.string.forget_question, SampleConsoles[0].name))
        }
    }

    /** Frame by frame on the held clock until the session's own thread reaches a state [test] accepts. */
    private fun awaitSession(test: (SessionState) -> Boolean) {
        val until = System.currentTimeMillis() + 5_000
        while (!test(RemotePlaySession.coordinator(RuntimeEnvironment.getApplication()).state.value)) {
            check(System.currentTimeMillis() < until) { "no such session state" }
            Thread.sleep(5)
        }
    }

    // Play on the billboard (a fake session): connecting in place with the bar mid-sweep; the console in use, its message
    // above the row and the focus back on Play; Play again, and the tile half-way through growing into the stream.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun launch1080p() {
        app(Result.success(SampleConsoles), SampleConsoles.take(2).map { it.id }.toSet(), ready = listed(SampleConsoles[0].name)) {
            press(Key.DirectionCenter)
            rule.waitUntil(5_000) { focusedText() == string(R.string.hero_connecting) }
            rule.mainClock.autoAdvance = false
            rule.mainClock.advanceTimeBy(300) // labels and bar cross-faded (tests hold the sweep at its first frame)
            saveFocused("consoles-connecting-medium-1080p", string(R.string.hero_connecting))
            backend.sessions.single().events.onQuit(QuitReason.SessionRequestInUse)
            awaitSession { it is SessionState.Failed }
            rule.mainClock.advanceTimeBy(600) // the shake and the message's 200 ms, at rest
            saveFocused("consoles-connect-error-medium-1080p", string(R.string.error_console_in_use))
            rule.mainClock.autoAdvance = true
            press(Key.DirectionCenter)
            rule.waitUntil(5_000) { backend.sessions.size == 2 }
            rule.mainClock.autoAdvance = false
            backend.sessions.last().events.onConnected()
            awaitSession { it is SessionState.Streaming }
            repeat(12) { rule.mainClock.advanceTimeBy(16) } // the frame it starts on, then ~176 ms of 500: about half-way along its curve
            save("consoles-launch-expand-medium-1080p", SampleConsoles[0].name)
        }
    }

    // At Large in pt-PT, the longest words of the slot ("A cancelar…") still fit Play's width: the slot does not grow.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun launchLarge1080p() {
        app(Result.success(SampleConsoles), setOf(SampleConsoles[0].id), UiSize.Large, ready = listed(SampleConsoles[0].name)) {
            val play = rule.onNode(isFocused()).fetchSemanticsNode().size.width
            press(Key.DirectionCenter)
            rule.waitUntil(5_000) { focusedText() == string(R.string.hero_connecting) }
            assertEquals(play, rule.onNode(isFocused()).fetchSemanticsNode().size.width)
            rule.mainClock.autoAdvance = false
            rule.mainClock.advanceTimeBy(300)
            saveFocused("consoles-connecting-large-1080p", string(R.string.hero_connecting))
        }
    }

    // Play on a console that sleeps: one press, and each step's word whole in the slot, which keeps one width asleep and one awake.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun onePlayPt() = onePlay("pt-medium", UiSize.Medium)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun onePlayLargeTextPt() = onePlay("pt-medium-130", UiSize.Medium)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun onePlayLargePt() = onePlay("pt-large", UiSize.Large)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun onePlayLargestPt() = onePlay("pt-large-130", UiSize.Large)

    @Test fun onePlayEn() = onePlay("en-medium", UiSize.Medium)

    @Test @Config(fontScale = 1.3f)
    fun onePlayLargeTextEn() = onePlay("en-medium-130", UiSize.Medium)

    @Test fun onePlayLargeEn() = onePlay("en-large", UiSize.Large)

    @Test @Config(fontScale = 1.3f)
    fun onePlayLargestEn() = onePlay("en-large-130", UiSize.Large)

    private fun onePlay(tag: String, size: UiSize) {
        val asleep = SampleConsoles[0].copy(state = ConsoleState.Standby)
        val answers = mutableMapOf<String, Console>()
        app(Result.success(listOf(asleep, SampleConsoles[1])), setOf(asleep.id), size, answers = answers, ready = { focusedText() == string(R.string.hero_wake_and_play) }) {
            val widths = mutableMapOf<Boolean, Int>()
            val tiles = setOf(string(R.string.console_standby), string(R.string.console_ready), "PS4") // on a tile, or left out of the hero's line
            fun shot(name: String, slot: Int, line: Int? = null) {
                rule.waitUntil(10_000) { shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200)); focusedText() == string(slot) }
                rule.mainClock.autoAdvance = false
                rule.mainClock.advanceTimeBy(if (line == null) 500 else 6_500)
                saveFocused("one-play-$name-$tag", string(line ?: slot))
                rule.mainClock.autoAdvance = true
                assertEquals(string(slot), focusedText())
                val width = rule.onNode(isFocused()).fetchSemanticsNode().size.width
                assertEquals("$name $tag", widths.getOrPut(answers.isEmpty()) { width }, width)
                assertTextFits("$name $tag", tiles)
                val bar = rule.onAllNodesWithText(string(R.string.nav_consoles)).fetchSemanticsNodes().first().boundsInRoot.bottom
                val top = rule.onAllNodesWithText(asleep.address, useUnmergedTree = true).fetchSemanticsNodes().minOf { it.positionInRoot.y }
                assertTrue("$name $tag: the line at $top, the bar down to $bar", top >= bar)
            }
            fun wait(seconds: Long) = shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(seconds))
            shot("rest", R.string.hero_wake_and_play)
            press(Key.DirectionCenter)
            shot("waking", R.string.hero_waking, R.string.session_still_waking)
            rule.runOnUiThread { RemotePlaySession.coordinator(RuntimeEnvironment.getApplication()).stop() }
            shot("left-turning-on", R.string.hero_play, R.string.session_left_turning_on)
            press(Key.DirectionCenter)
            answers[asleep.address] = asleep.copy(state = ConsoleState.Ready)
            shot("getting-ready", R.string.hero_getting_ready, R.string.session_still_getting_ready)
            rule.waitUntil(10_000) { wait(1); backend.sessions.isNotEmpty() }
            shot("connecting", R.string.hero_connecting)
            shot("connecting-long", R.string.hero_connecting, R.string.session_still_connecting)
            rule.runOnUiThread { RemotePlaySession.coordinator(RuntimeEnvironment.getApplication()).stop() }
            shot("left-on", R.string.hero_play, R.string.session_left_on)
        }
    }

    // No gamepad on the TV: while connecting, one muted line under the hero says the stream needs one.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun billboardNoController1080p() {
        RemotePlaySession.reset()
        inputDevicesFactory = { NoPads }
        RemotePlaySession.controllers(RuntimeEnvironment.getApplication()).start()
        app(Result.success(SampleConsoles), setOf(SampleConsoles[0].id), ready = listed(SampleConsoles[0].name)) {
            press(Key.DirectionCenter)
            rule.waitUntil(5_000) { focusedText() == string(R.string.hero_connecting) }
            rule.mainClock.autoAdvance = false
            rule.mainClock.advanceTimeBy(400) // the line's 80 ms wait and 200 ms of room
            saveFocused("consoles-no-controller-medium-1080p", string(R.string.session_connect_no_controller))
        }
    }

    // The tallest hero at Large: a 40-character name, a running game and the longest message (the decoder's), whose line
    // the game's gives up; the meta line stays clear of the top bar.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun launchLongNameLarge1080p() {
        val long = SampleConsoles[0].copy(name = "Consola da sala de estar ao pé da janela", runningTitleId = "CUSA00001", runningAppName = "Jogo de Exemplo")
        backend.failOpen = SessionError.DecoderUnavailable
        app(Result.success(listOf(long) + SampleConsoles.drop(1)), setOf(long.id), UiSize.Large, ready = listed(long.name)) {
            press(Key.DirectionCenter)
            rule.waitUntil(5_000) { rule.onAllNodesWithText(string(R.string.session_error_decoder)).fetchSemanticsNodes().isNotEmpty() }
            rule.waitUntil(5_000) { focusedText() == string(R.string.hero_play) }
            rule.mainClock.autoAdvance = false
            rule.mainClock.advanceTimeBy(600)
            saveFocused("consoles-connect-error-long-large-1080p", string(R.string.session_error_decoder))
        }
    }

    // A name of two lines in the largest face and a message under it (no picture is kept).
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun messagesKeepTheHeroUnderTheTopBarLarge1080p() = messagesUnderTheTopBar(UiSize.Large)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun messagesKeepTheHeroUnderTheTopBarLargerText1080p() = messagesUnderTheTopBar(UiSize.Large)

    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun messagesKeepTheHeroUnderTheTopBarEnglish1080p() = messagesUnderTheTopBar(UiSize.Large)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun messagesKeepTheHeroUnderTheTopBarMedium1080p() = messagesUnderTheTopBar(UiSize.Medium)

    private fun messagesUnderTheTopBar(size: UiSize) {
        val asleep = SampleConsoles[0].copy(name = "PlayStation 5 da sala", state = ConsoleState.Standby)
        val on = asleep.copy(id = "0A1B2C3D4E70", state = ConsoleState.Ready)
        backend.failOpen = SessionError.DecoderUnavailable
        app(Result.success(listOf(on, asleep)), setOf(on.id, asleep.id), size, ready = { focusedText() == string(R.string.hero_play) }) {
            fun check(message: Int, state: Int, press: Boolean = true) {
                if (press) press(Key.DirectionCenter)
                rule.waitUntil(5_000) { rule.onAllNodesWithText(string(message)).fetchSemanticsNodes().isNotEmpty() }
                rule.mainClock.advanceTimeBy(1_000)
                rule.waitForIdle()
                val bar = rule.onAllNodesWithText(string(R.string.nav_consoles)).fetchSemanticsNodes().first().boundsInRoot.bottom
                val top = rule.onAllNodesWithText(string(state), useUnmergedTree = true).fetchSemanticsNodes().minOf { it.positionInRoot.y }
                assertTrue("${string(message)}: the state at $top, the bar down to $bar", top >= bar)
            }
            check(R.string.session_error_decoder, R.string.console_ready)
            for ((error, message) in listOf(SessionError.ConnectTimeout to R.string.session_error_timeout, SessionError.RemotePlayOff to R.string.session_error_remote_play_off)) {
                backend.failOpen = error
                check(message, R.string.console_ready)
            }
            openTile(1)
            press(Key.Menu)
            check(R.string.console_wake_sent, R.string.console_standby)
            repeat(25) { shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(5)); Thread.sleep(20) }
            check(R.string.error_never_woke, R.string.console_standby, press = false)
        }
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun endedByAnUnlockedConsoleKeepsTheHeroUnderTheTopBar1080p() = endedUnderTheTopBar()

    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun endedByAnUnlockedConsoleKeepsTheHeroUnderTheTopBarEnglish1080p() = endedUnderTheTopBar()

    private fun endedUnderTheTopBar() {
        val on = SampleConsoles[0].copy(state = ConsoleState.Ready, runningTitleId = "CUSA00001", runningAppName = "Jogo de Exemplo")
        app(Result.success(listOf(on)), setOf(on.id), UiSize.Large, ready = { focusedText() == string(R.string.hero_play) }) {
            fun check(message: Int) {
                rule.waitUntil(5_000) { rule.onAllNodesWithText(string(message)).fetchSemanticsNodes().isNotEmpty() }
                rule.mainClock.advanceTimeBy(1_000)
                rule.waitForIdle()
                val bar = rule.onAllNodesWithText(string(R.string.nav_consoles)).fetchSemanticsNodes().first().boundsInRoot.bottom
                val top = rule.onAllNodesWithText(string(R.string.console_ready), useUnmergedTree = true).fetchSemanticsNodes().minOf { it.positionInRoot.y }
                assertTrue("${string(message)}: the state at $top, the bar down to $bar", top >= bar)
            }
            press(Key.DirectionCenter)
            rule.waitUntil(5_000) { backend.sessions.isNotEmpty() }
            backend.sessions.last().events.onQuit(QuitReason.StreamConnectionRemoteShutdown)
            check(R.string.session_ended_console)
            backend.failOpen = SessionError.ConnectTimeout
            press(Key.DirectionCenter)
            check(R.string.session_error_timeout)
        }
    }

    // The tip about OrbisLink for PC under the row (Down from a tile), then its details with Close focused.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun billboardTip1080p() {
        app(Result.success(SampleConsoles), SampleConsoles.take(2).map { it.id }.toSet(), ready = listed(SampleConsoles[0].name)) {
            press(Key.DirectionDown)
            press(Key.DirectionDown)
            rule.mainClock.advanceTimeBy(400)
            save("consoles-promo-medium-1080p", string(R.string.promo_pc_name))
            press(Key.DirectionCenter)
            saveFocused("consoles-promo-details-medium-1080p", string(R.string.promo_pc_url))
        }
    }

    // Pictures kept from before (synthetic gradients here, never a real game): the first console runs "Jogo de Exemplo" and
    // is unlocked, so its tile shows the game's icon, the hero has it beside the name, and its last screen is the backdrop;
    // the second console's tile shows its last screen.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun billboardPreviews1080p() {
        val previews = PreviewStore.create(RuntimeEnvironment.getApplication())
        previews.saveSnapshot(SampleConsoles[0].id, gradient(1280, 720, 0xFF1E3A8A.toInt(), 0xFFF97316.toInt()))
        previews.saveSnapshot(SampleConsoles[1].id, gradient(1280, 720, 0xFF065F46.toInt(), 0xFFA78BFA.toInt()))
        val icon = java.io.ByteArrayOutputStream().also { gradient(512, 512, 0xFFDB2777.toInt(), 0xFFFDE047.toInt()).compress(Bitmap.CompressFormat.PNG, 100, it) }
        // A first decode here: the native runtime's JNI classes then load on this thread, not on the app's IO thread.
        android.graphics.BitmapFactory.decodeFile(previews.snapshot(SampleConsoles[0].id).path)
        val playing = SampleConsoles[0].copy(runningTitleId = "CUSA00001", runningAppName = "Jogo de Exemplo")
        val consoles = listOf(playing) + SampleConsoles.drop(1)
        val repository = FakeRemotePlayRepository(Result.success(consoles)).apply {
            registered += consoles.take(2).map { it.id }
            icons["CUSA00001"] = icon.toByteArray()
        }
        seed(repository)
        val previous = remotePlayRepositoryFactory
        remotePlayRepositoryFactory = { repository }
        try {
            rule.setContent { OrbisLinkTvTheme(UiSize.Medium) { OrbisLinkTvApp(uiSize = UiSize.Medium) } }
            rule.waitUntil(5_000) { rule.onAllNodesWithText("Jogo de Exemplo").fetchSemanticsNodes().isNotEmpty() }
            rule.waitUntil(5_000) { rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
            press(Key.DirectionDown)
            // The pictures decode off the main thread.
            repeat(5) { Thread.sleep(100); rule.mainClock.advanceTimeBy(400); rule.waitForIdle() }
            save("consoles-previews-medium-1080p", "Jogo de Exemplo")
        } finally {
            remotePlayRepositoryFactory = previous
        }
    }

    private fun gradient(width: Int, height: Int, from: Int, to: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(bitmap).drawPaint(
            android.graphics.Paint().apply {
                shader = android.graphics.LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), from, to, android.graphics.Shader.TileMode.CLAMP)
            },
        )
        return bitmap
    }

    // Before discovery answers: the hero says it is searching, placeholders in the actions and the row, the focus on the top bar.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun billboardLoading1080p() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        app(Result.success(SampleConsoles), gate = gate, ready = { true }) {
            save("consoles-loading-medium-1080p", string(R.string.nav_consoles))
            gate.complete(Unit)
        }
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun billboardEmpty1080p() = app(Result.success(emptyList()), ready = { focusedText() != null }) {
        saveFocused("consoles-empty-medium-1080p", string(R.string.hero_empty_hint))
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun billboardSearchFailed1080p() = app(Result.failure(IllegalStateException("no network")), ready = { focusedText() != null }) {
        saveFocused("consoles-error-medium-1080p", string(R.string.hero_error_hint))
    }

    // A 40-character name at Large: the hero steps down and keeps two lines; the tiles ellipsize without overlap.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun billboardLongNameLarge1080p() {
        val long = SampleConsoles[0].copy(name = "Consola da sala de estar ao pé da janela")
        app(Result.success(listOf(long) + SampleConsoles.drop(1)), setOf(long.id), UiSize.Large, ready = listed(long.name)) {
            saveFocused("consoles-long-name-large-1080p", long.name)
            val hero = rule.onNode(androidx.compose.ui.test.isHeading()).fetchSemanticsNode()
            val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            hero.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(layout)
            assertTrue(layout.single().lineCount <= 2)
            assertTrue(!layout.single().hasVisualOverflow)
        }
    }

    // A name too long for two lines at 56 sp steps down (needs real text measuring, so here and not in ConsolesScreenTest).
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun heroNameStepsDown() {
        val long = SampleConsoles[0].copy(name = "Consola da sala de estar ao pé da janela grande, a do meio")
        rule.setContent {
            OrbisLinkTvTheme {
                ConsolesScreen(ConsolesUiState(listOf(long), registeredIds = setOf(long.id), selected = SelectedConsole(long.id)), object : ConsolesEvents {})
            }
        }
        val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        rule.onNode(androidx.compose.ui.test.isHeading()).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(layout)
        assertTrue("${layout.single().layoutInput.style.fontSize}", layout.single().layoutInput.style.fontSize.value < 56f)
        assertTrue(layout.single().lineCount <= 2)
    }

    /**
     * The hero's name in dots: in each state, at each interface size (accents, two lines, and in ordinary type at 36 sp or
     * with letters Archivo has not), while it connects, and half way to another console.
     */
    private fun heroInDots(tag: String) {
        val names = listOf("Sala PS4", "Quarto PS5", "Escritório PS5", "Consola da sala de estar ao pé da janela", "Avó Ângela: Função É", "リビングのPS5")
        val consoles = names.mapIndexed { i, name -> SampleConsoles[i % 3].copy(id = "A1B2C3D4E5F$i", name = name, state = ConsoleState.Ready) }
        var hero by mutableStateOf(consoles[0])
        var launching by mutableStateOf<Launching?>(null)
        var size by mutableStateOf(UiSize.Medium)
        rule.setContent {
            OrbisLinkTvTheme(size) {
                Surface(Modifier.fillMaxSize().ambientBackground(OrbisTheme.colors, OrbisTheme.appearance), colors = SurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = OrbisTheme.colors.text)) {
                    OrbitBackground(OrbisTheme.appearance, videoAllowed = false, billboard = true)
                    Scrims()
                    Box(Modifier.padding(overscanPadding())) {
                        ConsolesScreen(
                            ConsolesUiState(consoles.map { if (it.id == hero.id) hero else it }, registeredIds = consoles.map { it.id }.toSet(), selected = SelectedConsole(hero.id)),
                            object : ConsolesEvents {},
                            lastSession = { if (it == consoles[0].id) LastSession(System.currentTimeMillis() - 26 * 3_600_000L, 72 * 60_000L, 1080, 60) else null },
                            launching = launching,
                        )
                    }
                }
            }
        }
        fun lamp() = rule.onNode(androidx.compose.ui.test.isHeading()).fetchSemanticsNode().config.getOrNull(LitBy)
        // Each line has its dots, dark between them: with ordinary letters under them most of a line's light would be full.
        fun inDots(picture: Bitmap) {
            val at = rule.onNode(androidx.compose.ui.test.isHeading()).fetchSemanticsNode()
            val lines = mutableListOf<androidx.compose.ui.text.TextLayoutResult>().also { at.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()
            for (line in 0 until lines.lineCount) {
                val top = at.positionInRoot.y + lines.getLineBaseline(line)
                val light = buildList { for (y in (top - lines.getLineBaseline(0) * 0.6f).toInt() until top.toInt()) for (x in at.boundsInRoot.left.toInt() until (at.boundsInRoot.left + lines.getLineRight(line)).toInt()) add(picture.getPixel(x, y) shr 8 and 255) }
                val (full, dark) = light.count { it > 200 } to light.count { it < 120 }
                assertTrue("${hero.name}, line $line: $full full and $dark dark of ${light.size}", full > light.size * 0.1f && full < light.size * 0.45f)
            }
        }
        for (state in ConsoleState.entries) {
            hero = hero.copy(state = state)
            save("name-${state.name.lowercase()}$tag", hero.name)
            assertEquals("the light says the state", state.light(), lamp()!!.shown!!.to.max(), 0f)
        }
        for (each in UiSize.entries) for ((i, console) in consoles.withIndex()) {
            size = each
            hero = console
            val picture = save("name-$i-${each.name.lowercase()}$tag", console.name)
            val dots = !(i == 5 || i == 3 && each == UiSize.Large)
            assertEquals("${console.name} at $each in dots", dots, lamp() != null)
            if (dots) inDots(picture)
        }
        size = UiSize.Medium
        hero = consoles[0]
        save("name-before-connecting$tag", hero.name)
        rule.mainClock.autoAdvance = false
        launching = Launching(hero.id)
        rule.mainClock.advanceTimeBy(700)
        for (i in 0..5) {
            save("name-connecting-$i$tag", hero.name)
            assertTrue("the light crosses the name", lamp()!!.moving)
            assertEquals("a little weaker, for it to show", ConsoleState.Standby.light(), lamp()!!.shown!!.to.max(), 0f)
            assertTrue("and no dot goes out under it", lamp()!!.shown!!.run { now.indices.all { now[it] >= to[it] - 0.001f } })
            rule.mainClock.advanceTimeBy(300)
        }
        rule.mainClock.advanceTimeBy(4_000)
        assertTrue("and only once", !lamp()!!.moving)
        launching = null
        rule.mainClock.advanceTimeBy(1_000)
        hero = consoles[1]
        val lamp = rule.onAllNodes(androidx.compose.ui.test.isHeading()).fetchSemanticsNodes().first().config[LitBy] // two names while they cross-fade
        while (!lamp.moving) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(5) }
        assertTrue("dots of both names stay lit", lamp.shown!!.run { from.indices.count { from[it] > 0.3f && to[it] > 0.3f } } > 50)
        for (i in 0..7) {
            save("name-changing-$i$tag", hero.name)
            rule.mainClock.advanceTimeBy(64)
        }
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun heroInDots1080p() = heroInDots("")

    @Test @Config(qualifiers = "en-w960dp-h540dp-land-television-xhdpi")
    fun heroInDotsLargeText1080p() {
        RuntimeEnvironment.setFontScale(1.3f)
        heroInDots("-en-text130")
    }

    /**
     * The four looks of a transfer: in the Store's sheet (an amount, none, stopping), and chosen in Settings, whose page stands
     * still while the focus goes along them. transfer-<look>-<what>-<tag>.png.
     */
    private fun transfers(tag: String, size: UiSize = UiSize.Medium) {
        shadowOf(RuntimeEnvironment.getApplication().packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, true)
        val app = ps4Contents().rows[0]
        val sending = StoreJob.Running(SampleConsoles[0], app.name, StoreStep.Stage.Sending, 10_087_301, 27_262_976, 3_355_443)
        var look by mutableStateOf(Appearance())
        var job by mutableStateOf<StoreJob.Running?>(null)
        remotePlayRepositoryFactory = { FakeRemotePlayRepository(Result.success(SampleConsoles)) }
        rule.setContent {
            OrbisLinkTvTheme(size, look) {
                if (job == null) OrbisLinkTvApp(uiSize = size, appearance = look, onAppearanceChange = { look = it })
                else Surface(Modifier.fillMaxSize(), colors = SurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = OrbisTheme.colors.text)) {
                    OrbitBackground(look, videoAllowed = false)
                    Scrims()
                    Box(Modifier.padding(overscanPadding())) { StoreScreen(SampleConsoles[0].name, StoreUiState(ps4Contents(), sheet = StoreSheet(app, StoreStep.Working(job!!))), object : StoreEvents {}, onDone = {}) }
                }
            }
        }
        // Dots are found on another thread: some real time for each frame.
        fun later(seconds: Float): Bitmap {
            rule.mainClock.autoAdvance = false
            repeat((seconds * 60).toInt()) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle(); Thread.sleep(4) }
            return rule.onRoot().captureToImage().asAndroidBitmap()
        }
        fun stands(what: String) = assertTrue("$what stands still", later(0f).sameAs(later(0.5f)))
        fun shot(name: String, title: String): Bitmap { later(2.1f); return save("transfer-$name-$tag", title) }
        openTab(R.string.nav_settings)
        press(Key.DirectionDown)
        repeat(10) { if (focusedText()?.startsWith(string(R.string.settings_appearance)) != true) press(Key.DirectionDown) }
        press(Key.DirectionRight)
        fun onLooks() = rule.onNodeWithText(string(R.string.transfer_original)).fetchSemanticsNode().positionInRoot.y == rule.onNode(isFocused()).fetchSemanticsNode().positionInRoot.y
        repeat(12) { if (!onLooks()) press(Key.DirectionDown) }
        repeat(3) { if (focusedText() != string(R.string.transfer_original)) press(Key.DirectionLeft) }
        val tops = mutableSetOf<Float>()
        val previews = mutableListOf<Bitmap>()
        for ((next, label) in TransferLook.entries.zip(listOf(R.string.transfer_original, R.string.transfer_letters, R.string.transfer_orbit, R.string.transfer_cover))) {
            if (focusedText() != string(label)) press(Key.DirectionRight)
            // On the second line of chips, at Large.
            if (focusedText() != string(label)) press(Key.DirectionDown)
            if (focusedText() != string(label)) press(Key.DirectionLeft)
            assertEquals(string(label), focusedText())
            rule.mainClock.autoAdvance = false // a light that moves for ever stops for the clock that goes by itself
            press(Key.DirectionCenter)
            val page = shot("settings-${next.name.lowercase()}", string(R.string.appearance_transfers_desc))
            val under = rule.onNodeWithText(string(R.string.appearance_transfers_desc)).fetchSemanticsNode().positionInRoot
            previews += Bitmap.createBitmap(page, under.x.toInt(), (under.y - 100 * rule.density.density).toInt(), (300 * rule.density.density).toInt(), (60 * rule.density.density).toInt())
            assertEquals(next, look.transfer)
            tops += rule.onNodeWithText(string(R.string.appearance_transfers)).fetchSemanticsNode().positionInRoot.y
            rule.mainClock.autoAdvance = true
        }
        assertEquals("the page moved: $tops", 1, tops.size)
        assertTrue("each its own preview", previews.indices.all { i -> previews.drop(i + 1).none { it.sameAs(previews[i]) } })
        for (next in TransferLook.entries) {
            look = look.copy(transfer = next)
            job = sending
            shot("${next.name.lowercase()}-sending", string(R.string.hbstore_stage_sending))
            job = sending.copy(name = "Emulador de Exemplo de Consolas") // on two lines, and the amount is still seen
            shot("${next.name.lowercase()}-long-name", job!!.name)
            val amount = rule.onNodeWithText("/s", substring = true).fetchSemanticsNode()
            assertEquals("$next: the amount is cut", amount.size.height.toFloat(), amount.boundsInRoot.height, 1f)
            job = sending.copy(cancelling = true)
            shot("${next.name.lowercase()}-stopping", string(R.string.hbstore_stopping))
            stands("$next stopping")
            job = StoreJob.Running(SampleConsoles[0], app.name, StoreStep.Stage.Replacing)
            shot("${next.name.lowercase()}-unknown", string(R.string.hbstore_stage_replacing))
            if (next == TransferLook.Original) continue // its segment goes on with the app's motion off, as before
            assertTrue("$next moves", !later(0f).sameAs(later(0.5f)))
            look = look.copy(motion = Motion.Off)
            for (each in listOf(job!!, sending)) { job = each; later(1f); stands("$next with motion off") }
            look = look.copy(motion = Motion.Video)
        }
    }

    /** At rest a transfer looks as one opened now with the same amount, moving or not before; and stopping, no later amount brings its light back. */
    @Test
    fun aTransferAtRestSaysItsAmountWhateverCameBefore() {
        var look by mutableStateOf(TransferLook.Letters)
        var fraction by mutableStateOf<Float?>(null)
        var stopping by mutableStateOf(false)
        var moves by mutableStateOf(false)
        var fresh by mutableStateOf(0)
        rule.mainClock.autoAdvance = false
        rule.setContent { OrbisLinkTvTheme { Box(Modifier.fillMaxSize().background(Color.Black).padding(60.dp)) { key(look, fresh) { TransferMeter(look, fraction, stopping, "Jogo", moves) } } } }
        fun after(frames: Int): Bitmap {
            repeat(frames) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle(); Thread.sleep(3) }
            return rule.onRoot().captureToImage().asAndroidBitmap()
        }
        fun light(picture: Bitmap): Long { var sum = 0L; for (y in 0 until picture.height step 2) for (x in 0 until picture.width step 2) sum += picture.getPixel(x, y) and 255; return sum }
        for (next in TransferLook.entries.drop(1)) {
            look = next; stopping = false
            val now = listOf(0f, null, 0.37f, 0.9f).map { fraction = it; moves = false; fresh++; after(30) }
            assertTrue("$next: each amount, and none, its own picture", now.indices.all { i -> now.drop(i + 1).none { it.sameAs(now[i]) } })
            for (moved in listOf(false, true)) {
                fresh++; moves = moved
                for (each in listOf(0.37f, null, 0.2f, 0.9f)) { fraction = each; after(20) }
                moves = false
                assertTrue("$next, moving $moved", after(30).sameAs(now[3]))
            }
            fraction = 0.37f; moves = true
            after(120)
            stopping = true
            after(60)
            fraction = 0.38f
            val lights = List(30) { light(after(2)) }
            assertTrue("$next: ${lights.max()} on the way to ${lights.last()}", lights.max() <= lights.last() * 1.1f)
        }
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun transfers1080p() = transfers("pt")

    @Test fun transfersEn() = transfers("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-tvdpi")
    fun transfersSmall720p() = transfers("pt-small-720p", UiSize.Small)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun transfersLargest1080p() {
        RuntimeEnvironment.setFontScale(1.3f)
        transfers("pt-large-text130", UiSize.Large)
    }

    // Pseudo-locale (longer strings, accented glyphs) at Large.
    @Test @Config(qualifiers = "en-rXA-w960dp-h540dp-land-television-xhdpi")
    fun billboardPseudoLocaleLarge1080p() =
        app(Result.success(SampleConsoles), setOf(SampleConsoles[0].id), UiSize.Large, ready = listed(SampleConsoles[0].name)) {
            saveFocused("consoles-en-xa-large-1080p", SampleConsoles[0].name)
        }

    // The viewer's larger system text (font scale 1.15): the hero name keeps its size, the rest grows.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun billboardFontScale1080p() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.15f)
        app(Result.success(SampleConsoles), setOf(SampleConsoles[0].id), ready = listed(SampleConsoles[0].name)) {
            saveFocused("consoles-font-scale-115-medium-1080p", SampleConsoles[0].name)
        }
    }

    private fun item(name: String, folder: String, port: Int?, description: String = "") = PayloadItem(
        name = name, path = "$folder/$name", folderId = "nexhen-payloads", size = 1, version = "", description = description,
        source = "", port = port, critical = false, bootMechanism = AutoStart.NONE, configPath = "", onBoot = false,
    )

    // nexHEN on a PS4 with GoldHEN's plugins too: grouped by folder, and OK on a card opens its dialog.
    @Test
    fun payloadsDialog() {
        val plugin = item("game_patch.prx", "/data/GoldHEN/plugins", null, "Applies game patches from the console's patch files.")
            .copy(folderId = "goldhen-plugins", bootMechanism = AutoStart.INI, onBoot = true)
        shoot("payloads-grouped", "game_patch.prx") {
            Payloads(
                PayloadsState.Ready(
                    listOf(
                        item("kstuff.elf", "/data/nexHEN/payloads", 9021, "Kernel patches that let fake packages (fPKG) run."),
                        item("ftpsrv.elf", "/data/nexHEN/payloads", 9021),
                        item("payload.bin", "/data/nexHEN/payloads", 9090),
                        plugin,
                    ),
                    emptyList(),
                    activator = Activator.NEXHEN,
                ),
            )
        }
        // shoot()'s plain rule gives no window focus (no focus ring here either), so the card's click action stands in for OK.
        rule.onNode(androidx.compose.ui.test.hasText("game_patch.prx", substring = true) and androidx.compose.ui.test.hasClickAction())
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        saveFocused("payloads-dialog", "game_patch.prx")
    }

    // A payload with an official page: View on phone focused in its dialog, then its page as a QR, Close focused.
    @Test
    fun payloadsViewOnPhone() = payloadsQr("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun payloadsViewOnPhonePt() = payloadsQr("pt")

    private fun payloadsQr(language: String) {
        val file = "ps5debug-NG_v1.3.3.elf"
        val known = PayloadLayout.knownPayload(file)!!
        val linked = item(file, "/data/nexHEN/payloads", 9021, known.text).copy(version = "v1.3.3", source = known.source)
        shoot("payloads-view-on-phone-button-$language", "ps5debug-NG") {
            Payloads(
                PayloadsState.Ready(
                    listOf(item("kstuff.elf", "/data/nexHEN/payloads", 9021, "Kernel patches that let fake packages (fPKG) run."), linked),
                    emptyList(),
                    activator = Activator.NEXHEN,
                ),
            )
        }
        rule.onNode(androidx.compose.ui.test.hasText(file, substring = true) and androidx.compose.ui.test.hasClickAction())
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle()
        press(Key.DirectionRight) // Run, then View on phone
        assertEquals(string(R.string.payloads_view_on_phone), focusedText())
        saveFocused("payloads-view-on-phone-button-$language", string(R.string.payloads_view_on_phone))
        press(Key.DirectionCenter)
        assertEquals(string(R.string.sheet_close), focusedText())
        save("payloads-view-on-phone-qr-$language", "github.com/Pharaoh2k/ps5debug-NG")
    }

    /** [content] at the three interface sizes with the system's text at 1 and 1.3, each saved as [name]-<size>[-font130], then checked with [check]. */
    private fun atEverySize(name: String, content: @Composable () -> Unit, check: (String) -> Unit) {
        var case by mutableStateOf(UiSize.Medium to 1f)
        rule.setContent {
            key(case) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, case.second)) {
                    OrbisLinkTvTheme(case.first) { Surface { Box(Modifier.fillMaxSize().padding(overscanPadding())) { content() } } }
                }
            }
        }
        for (size in UiSize.entries) for (scale in listOf(1f, 1.3f)) {
            case = size to scale
            rule.waitForIdle()
            check("$name-${size.name.lowercase()}${if (scale > 1f) "-font130" else ""}")
        }
    }

    /** The lines [text] takes (on what is on top), or null when a part of it cannot be read: cut, squeezed or outside of what is shown. */
    private fun wholeLines(text: String): Int? {
        val node = rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().last()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(layouts)
        val seen = node.boundsInRoot
        val whole = node.size.height > 1 && node.size.width > 1 && layouts.none { it.hasVisualOverflow } &&
            seen.width >= node.size.width - 1 && seen.height >= node.size.height - 1
        return layouts[0].lineCount.takeIf { whole }
    }

    /** Whether the QR called [description] is square, whole on screen, and 41 modules of one same whole number of pixels, no fewer than [atLeast]. */
    private fun wholeQr(description: String, atLeast: Int): Boolean {
        val node = rule.onNodeWithContentDescription(description, useUnmergedTree = true).fetchSemanticsNode()
        val side = node.size.width
        return node.size.height == side && side % 41 == 0 && side >= 41 * atLeast && node.boundsInRoot.height == side.toFloat()
    }

    // All a payload can do, with the longest text of one that has a page: every button keeps its word on one line and the D-pad reaches it.
    // Then a long file name, both warnings and the longest text there is: only the text may be cut.
    @Test fun payloadActionsAtEverySizeEn() = payloadActionsAtEverySize("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun payloadActionsAtEverySizePt() = payloadActionsAtEverySize("pt")

    private fun payloadActionsAtEverySize(language: String) {
        val known = PayloadLayout.KNOWN.filter { it.source.isNotEmpty() }.maxBy { it.text.length }
        val all = item("${known.keys.substringBefore('|')}_v1.3.3.elf", "/data/ps5_autoloader", 9021, known.text)
            .copy(version = "v1.3.3", source = known.source, critical = true, bootMechanism = AutoStart.LIST, onBoot = true)
        val worst = all.copy(name = "titan-core_build_from_the_main_branch_with_symbols_v1.3.3.elf", port = null, description = PayloadLayout.KNOWN.maxBy { it.text.length }.text)
        var shown by mutableStateOf(all)
        val problems = mutableListOf<String>()
        fun check(case: String, buttons: List<Int>, texts: List<String>) {
            press(Key.DirectionCenter)
            save(case, string(R.string.payloads_view_on_phone))
            val reached = mutableSetOf(focusedText())
            for (key in List(4) { Key.DirectionRight } + Key.DirectionDown + List(4) { Key.DirectionLeft } + Key.DirectionDown) { press(key); reached += focusedText() }
            for (button in buttons.map { string(it) }) {
                if (wholeLines(button) != 1) problems += "$case: $button cannot be read"
                if (button !in reached) problems += "$case: $button cannot be reached"
            }
            for (text in texts) if (wholeLines(text) == null) problems += "$case: '$text' is cut"
        }
        atEverySize("payload-actions-$language", { key(shown) { Box(Modifier.padding(top = 72.dp)) { Payloads(PayloadsState.Ready(listOf(shown), emptyList(), activator = Activator.NEXHEN)) } } }) { case ->
            val buttons = listOf(R.string.payloads_run, R.string.payloads_boot_off, R.string.payloads_view_on_phone, R.string.payloads_cancel)
            check(case, buttons, listOf(known.text, string(R.string.payloads_critical)))
            shown = worst
            rule.waitForIdle()
            check("$case-worst", buttons - R.string.payloads_run, listOf(string(R.string.payloads_critical), string(R.string.payloads_no_loader)))
            shown = all
            rule.waitForIdle()
        }
        assertEquals(emptyList<String>(), problems)
    }

    @Test fun streamMenuAtEverySizeEn() = streamMenuAtEverySize("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun streamMenuAtEverySizePt() = streamMenuAtEverySize("pt")

    /** The stream menu's longest row: each button's word whole once the D-pad is on it, and what the PS button says of OK. */
    private fun streamMenuAtEverySize(language: String) {
        // Compose scrolls to the focus in its own way on a TV.
        shadowOf(RuntimeEnvironment.getApplication().packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, true)
        val video = Brush.linearGradient(listOf(Color(0xFF1F3B57), Color(0xFF3E5E4A)))
        val cut = mutableListOf<String>()
        atEverySize("stream-menu-row-$language", {
            val screen = with(LocalDensity.current) { DpSize(1920.toDp(), 1080.toDp()) } // all of it at every size, as on the TV
            Box(Modifier.requiredSize(screen).background(video)) { StreamMenu(null, emptyList(), muted = false, {}, {}, {}, {}, onResizePicture = {}, onResetPicture = {}, onRest = { true }) }
        }) { case ->
            save("$case-resume", string(R.string.stream_controller_hint))
            val reached = mutableListOf<String>()
            repeat(11) {
                val word = focusedText()!!
                reached += word
                if (wholeLines(word) != 1) cut += "$case: $word"
                if (word == string(R.string.stream_ps)) {
                    saveFocused("$case-ps", string(R.string.stream_ps_hint))
                    if (wholeLines(string(R.string.stream_ps_hint)) == null) cut += "$case: the PS button's hint"
                }
                press(Key.DirectionRight)
            }
            assertEquals("$case: $reached", 11, reached.toSet().size)
            save("$case-end", string(R.string.stream_disconnect))
        }
        assertEquals(emptyList<String>(), cut)
    }

    @Test fun ps5WarningsAtEverySizeEn() = ps5WarningsAtEverySize("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun ps5WarningsAtEverySizePt() = ps5WarningsAtEverySize("pt")

    /** What a PS5 alone is told of a payload, a tool and rest mode: all of it whole, with the buttons after it. */
    private fun ps5WarningsAtEverySize(language: String) {
        val kept = item("websrv.elf", PayloadLayout.PAYLOAD_MANAGER, 9021).copy(folderId = PayloadLayout.PAYLOAD_MANAGER)
        val message = "titan-core_build_from_the_main_branch_v1.3.3.elf"
        var page by mutableStateOf("payload")
        var tool by mutableStateOf(OfficialTool.TitanCore)
        val cut = mutableListOf<String>()
        atEverySize("ps5-warnings-$language", { key(page) {
            when (page) {
                "payload" -> Box(Modifier.padding(top = 72.dp)) { Payloads(PayloadsState.Ready(listOf(kept), emptyList()), PayloadOutcome.Executed(message), "192.0.2.200") }
                "plugin" -> Box(Modifier.padding(top = 72.dp)) { Payloads(PayloadsState.Ready(listOf(kept.copy(folderId = PayloadLayout.ONIONHEN_PLUGINS, bootMechanism = AutoStart.MARKER, onBoot = true)), emptyList()), ps5 = "192.0.2.200") }
                "tool" -> StoreScreen("PS5", StoreUiState(contents = ps5Contents(), sheet = StoreSheet(step = StoreStep.ConfirmTool(ToolOffer(tool, "v1.0", "exemplo.elf", "", "", "2026-12-01"))), toolFolder = "/data/ps5_autoloader"), object : StoreEvents {}, onDone = {})
                else -> Box(Modifier.requiredSize(with(LocalDensity.current) { DpSize(1920.toDp(), 1080.toDp()) })) { StreamMenu(null, emptyList(), muted = false, {}, {}, {}, {}, onResizePicture = {}, onResetPicture = {}, onRest = { true }, isPs5 = true, restMayTurnOff = true) } // over the whole screen at every size, as on the TV
            }
        } }) { case ->
            fun check(what: String, vararg texts: String) {
                save("$case-$what", texts[0])
                for (text in texts) if (wholeLines(text) == null) cut += "$case-$what: '$text'"
            }
            check("sent", string(R.string.payloads_sent_ps5, message))
            press(Key.DirectionCenter)
            check("boot", string(R.string.payloads_boot_elsewhere, "192.0.2.200"), string(R.string.payloads_run), string(R.string.payloads_cancel))
            page = "plugin"
            rule.waitForIdle()
            press(Key.DirectionCenter)
            check("plugin", string(R.string.payloads_boot_onionhen_plugins), string(R.string.payloads_run), string(R.string.payloads_boot_off), string(R.string.payloads_cancel))
            page = "tool"
            for (shown in OfficialTool.entries) {
                tool = shown
                val limit = string(shown.firmware) + if (shown.firmwareSaysAll) "" else " " + string(R.string.hbstore_tool_one_kstuff)
                save("$case-tool-${shown.name}", limit)
                if (wholeLines(string(R.string.hbstore_tool_put_action)) == null) cut += "$case-${shown.name}"
                // The rest of the text may take a Down, not the warning.
                val node = rule.onAllNodesWithText(limit, substring = true, useUnmergedTree = true).fetchSemanticsNodes().last()
                val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>().also { node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(it) }[0]
                val end = layout.layoutInput.text.indexOf(limit) + limit.length - 1
                if (layout.getLineBottom(layout.getLineForOffset(end)) > node.boundsInRoot.height) cut += "$case-${shown.name}: '$limit'"
            }
            page = "rest"
            rule.waitForIdle()
            rule.onNode(androidx.compose.ui.test.hasContentDescription(string(R.string.stream_rest)))
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            rule.waitForIdle()
            check("rest", string(R.string.stream_rest_title), string(R.string.stream_rest_cancel), string(R.string.stream_rest))
            val scroll = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes().lastOrNull()?.config?.get(SemanticsProperties.VerticalScrollAxisRange)
            if (scroll == null || scroll.maxValue() == 0f) check("rest", string(R.string.stream_rest_body), string(R.string.stream_rest_ps5), string(R.string.stream_rest_ps5_14)) else {
                var steps = 0
                while (scroll.value() < scroll.maxValue() && steps++ < 10) press(Key.DirectionDown)
                save("$case-rest-end", string(R.string.stream_rest_ps5_14))
                if (scroll.value() < scroll.maxValue()) cut += "$case-rest: its end is not reached"
                if (focusedText() != string(R.string.stream_rest_cancel)) cut += "$case-rest: the focus is on ${focusedText()}"
            }
            page = "payload"
            rule.waitForIdle()
        }
        assertEquals(emptyList<String>(), cut)
    }

    @Test fun activatorQuestionAtEverySizeEn() = activatorQuestionAtEverySize("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun activatorQuestionAtEverySizePt() = activatorQuestionAtEverySize("pt")

    /** What an account activator changes, in its question: both answers whole, and all the text whole or, where it scrolls, reached with Down and Up. */
    private fun activatorQuestionAtEverySize(language: String) {
        val notes = mapOf("AIO-Activator_v1.2 (1).elf" to R.string.payloads_note_activator, "np-fake-signin.elf" to R.string.payloads_note_fake_signin, "offact.elf" to R.string.payloads_note_offact)
        var shown by mutableStateOf<PendingAction>(PendingAction.Execute(item(notes.keys.first(), "/data/etaHEN/payloads", 9021)))
        val problems = mutableListOf<String>()
        atEverySize("activator-$language", { key(shown) { Box(Modifier.padding(top = 72.dp)) {
            PayloadsScreen("PS5 Sala", PayloadsState.Ready(listOf(shown.item), emptyList()), shown, null, {}, { _, _ -> }, {}, {}, {}, {}, ps5 = "192.0.2.200")
        } } }) { case ->
            for ((name, note) in notes) for (boot in listOf(false, true)) {
                val file = item(name, "/data/etaHEN/payloads", 9021)
                shown = if (boot) PendingAction.Boot(file, true) else PendingAction.Execute(file)
                rule.waitForIdle()
                val what = "$case-${PayloadLayout.payloadKey(name)}${if (boot) "-boot" else ""}"
                save(what, name)
                for (button in listOf(R.string.payloads_cancel, if (boot) R.string.payloads_boot_on_anyway else R.string.payloads_run_anyway)) if (wholeLines(string(button)) != 1) problems += "$what: ${string(button)}"
                val texts = listOfNotNull(string(if (boot) R.string.payloads_confirm_boot_on else R.string.payloads_confirm_run, name), string(note), string(R.string.payloads_note_boot).takeIf { boot })
                val range = rule.onNode(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
                if (range.maxValue() == 0f) for (text in texts) if (wholeLines(text) == null) problems += "$what: '$text'"
                if (range.maxValue() == 0f) continue
                var steps = 0
                while (range.value() < range.maxValue() && steps++ < 10) press(Key.DirectionDown)
                save("$what-end", texts.last())
                if (range.value() < range.maxValue()) problems += "$what: its end is not reached"
                repeat(steps) { press(Key.DirectionUp) }
                if (range.value() > 0f) problems += "$what: its start is not reached again"
                if (focusedText() != string(R.string.payloads_cancel)) problems += "$what: the focus is on ${focusedText()}"
            }
        }
        assertEquals(emptyList<String>(), problems)
    }

    @Test fun novaSettingsQuestionAtEverySizeEn() = novaSettingsQuestionAtEverySize("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun novaSettingsQuestionAtEverySizePt() = novaSettingsQuestionAtEverySize("pt")

    /** Which of NOVA's settings stay, and the way to say neither: all of it whole. */
    private fun novaSettingsQuestionAtEverySize(language: String) {
        val cut = mutableListOf<String>()
        atEverySize("nova-settings-question-$language", { NovaScreen(NovaExamples.ps4, NovaExamples.settingsDiffer, object : NovaEvents {}, onDone = {}) }) { case ->
            save(case, string(R.string.nova_settings_not_now))
            for (text in listOf(R.string.nova_settings_question, R.string.nova_settings_explain, R.string.nova_settings_not_now, R.string.nova_settings_keep, R.string.nova_settings_bring_back)) {
                if (wholeLines(string(text)) == null) cut += "$case: ${string(text)}"
            }
        }
        assertEquals(emptyList<String>(), cut)
    }

    // A QR keeps its address under it, and each of its modules is a whole number of pixels.
    @Test fun qrAddressesAtEverySizeEn() = qrAddressesAtEverySize("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun qrAddressesAtEverySizePt() = qrAddressesAtEverySize("pt")

    private fun qrAddressesAtEverySize(language: String) {
        val file = "ps5debug-NG_v1.3.3.elf"
        val linked = item(file, "/data/ps5_autoloader", 9021, "").copy(source = PayloadLayout.knownPayload(file)!!.source)
        var tip by mutableStateOf(false)
        val problems = mutableListOf<String>()
        atEverySize("payload-qr-$language", {
            val close = remember { FocusRequester() }
            if (tip) PcTipSheet(close, {}, {})
            else Box(Modifier.padding(top = 72.dp)) { Payloads(PayloadsState.Ready(listOf(linked), emptyList(), activator = Activator.NEXHEN)) }
        }) { case ->
            press(Key.DirectionCenter)
            rule.onNodeWithText(string(R.string.payloads_view_on_phone)).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            save(case, string(R.string.sheet_close))
            if (wholeLines(linked.source.removePrefix("https://")) == null) problems += "$case: the address cannot be read"
            if (!wholeQr(string(R.string.payloads_qr_description, file), atLeast = 12)) problems += "$case: the QR"
            tip = true
            save(case.replace("payload", "tip"), string(R.string.sheet_close))
            for (text in listOf(R.string.promo_pc_url, R.string.promo_pc_details)) if (wholeLines(string(text)) == null) problems += "$case: the tip's '${string(text)}' is cut"
            if (!wholeQr(string(R.string.promo_pc_qr_description), atLeast = 6)) problems += "$case: the tip's QR"
            tip = false
            rule.waitForIdle()
        }
        assertEquals(emptyList<String>(), problems)
    }

    @Composable
    private fun Payloads(state: PayloadsState, message: PayloadOutcome? = null, ps5: String? = null) = PayloadsScreen(
        consoleName = "PS5", state = state, pending = null, message = message,
        onExecute = {}, onBoot = { _, _ -> }, onConfirm = {}, onCancel = {}, onRefresh = {}, onDone = {}, ps5 = ps5,
    )

    // The Trophy Vault's screens and states (not reachable in the app yet), from made-up trophies and drawn pictures, under
    // the room the top bar takes: trophies-<screen>-<language>[-large][-130].png: the app's Large interface size,
    // the system's font scale 1.3.
    @Test fun trophiesEn() = trophies("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun trophiesPt() = trophies("pt")

    @Test
    fun trophiesLargeTextEn() {
        RuntimeEnvironment.setFontScale(1.3f)
        trophies("en-130")
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun trophiesLargeTextPt() {
        RuntimeEnvironment.setFontScale(1.3f)
        trophies("pt-130")
    }

    @Test fun trophiesLargeEn() = trophies("en-large", UiSize.Large)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun trophiesLargePt() = trophies("pt-large", UiSize.Large)

    @Test
    fun trophiesLargeAndLargeTextEn() {
        RuntimeEnvironment.setFontScale(1.3f)
        trophies("en-large-130", UiSize.Large)
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun trophiesLargeAndLargeTextPt() {
        RuntimeEnvironment.setFontScale(1.3f)
        trophies("pt-large-130", UiSize.Large)
    }

    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, ExperimentalTestApi::class)
    private fun trophies(language: String, size: UiSize = UiSize.Medium) {
        val game = TrophyExamples.exampleGame
        val none = TrophiesState.Done(TrophyRead.Users(emptyList()))
        var console by mutableStateOf("Sala PS4")
        var state by mutableStateOf<TrophiesState>(TrophiesState.Reading(TrophyStep(1, 2)))
        fun shot(name: String, title: String) {
            save("trophies-$name-$language", title)
            val focused = androidx.compose.ui.test.SemanticsMatcher.expectValue(io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusShown, true)
            assertEquals("trophies-$name-$language: controls drawn focused", 1, rule.onAllNodes(focused).fetchSemanticsNodes().size)
            assertTextFits("trophies-$name-$language")
        }
        fun tap(text: String) {
            val control = androidx.compose.ui.test.hasText(text, substring = true) and androidx.compose.ui.test.hasClickAction()
            // A large card leaves the list's other rows off the screen.
            if (rule.onAllNodes(control).fetchSemanticsNodes().isEmpty()) rule.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(control)
            rule.onAllNodes(control)[0]
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            rule.waitForIdle()
        }
        fun show(name: String, next: TrophiesState) {
            console = name
            state = next
            rule.waitForIdle()
        }
        shoot("trophies-reading-$language", string(R.string.trophies_reading)) {
            // The app's own pivot and the room its top bar takes.
            OrbisLinkTvTheme(size) { CompositionLocalProvider(LocalBringIntoViewSpec provides PivotBringIntoView) { Box(Modifier.padding(top = 72.dp)) {
                TrophiesScreen(console, isPs5 = console == "Quarto PS5", state, FakePictures(::drawnTrophyPicture), onRetry = {}, onDone = {})
            } } }
        }
        shot("reading", string(R.string.trophies_reading_user, 1, 2))
        show("Sala PS4", TrophyExamples.done(TrophyExamples.playerOne, TrophyExamples.playerTwo, TrophyExamples.playerThree))
        shot("users", "PlayerTwo")
        tap("PlayerOne")
        shot("games", "Aventura de Exemplo")
        tap("Jogo de Exemplo")
        shot("list", game.trophies[0].name)
        tap(TrophyExamples.longest.name)
        shot("trophy-longest", TrophyExamples.longest.name)
        tap(string(R.string.sheet_close))
        tap(game.trophies[1].name)
        shot("trophy", game.trophies[1].name)
        tap(string(R.string.sheet_close))
        tap(string(R.string.trophies_hidden))
        shot("hidden", string(R.string.trophies_show))
        tap(string(R.string.trophies_show))
        shot("hidden-shown", TrophyExamples.secret.name)
        // A game's name in two lines, a row down, then a description taller than the sheet, from its name to its end.
        show("Sala PS4", TrophyExamples.done(TrophyExamples.playerOne.copy(games = listOf(TrophyExamples.wordyGame))))
        tap(TrophyExamples.wordyGame.name)
        press(Key.DirectionDown)
        shot("list-down", string(R.string.trophies_hidden))
        val card = rule.onNode(isFocused()).fetchSemanticsNode()
        val list = rule.onNode(androidx.compose.ui.test.hasScrollAction()).fetchSemanticsNode().boundsInRoot
        assertTrue("$language: $list ${card.positionInRoot} ${card.size}", card.positionInRoot.y + card.size.height * 1.06f + 11 <= list.bottom) // grown (from its top left), and its ring
        assertTrue("$language: $list ${card.positionInRoot}", card.positionInRoot.y - 11 >= list.top)
        tap(TrophyExamples.wordy.name)
        shot("trophy-wordy", TrophyExamples.wordy.name)
        val name = rule.onNode(androidx.compose.ui.test.hasText(TrophyExamples.wordy.name) and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fetchSemanticsNode()
        assertTrue("$language: ${name.positionInRoot}", name.positionInRoot.y >= 0)
        repeat(3) { press(Key.DirectionDown) }
        shot("trophy-wordy-down", string(R.string.sheet_close))
        show("Sala PS4", none)
        shot("none", string(R.string.trophies_none))
        show("Sala PS4", TrophiesState.Done(TrophyRead.Unread))
        shot("users-unread", string(R.string.trophies_users_unread))
        show("Sala PS4", TrophyExamples.done(TrophyExamples.playerTwo))
        shot("unread", string(R.string.trophies_user_unread, "PlayerTwo"))
        show("Sala PS4", TrophyExamples.done(TrophyExamples.playerThree))
        shot("user-empty", string(R.string.trophies_user_empty))
        show("Sala PS4", TrophiesState.Done(TrophyRead.ConsoleLost))
        shot("lost", string(R.string.trophies_lost))
        show("Quarto PS5", TrophyExamples.done(TrophyExamples.ps5User, TrophyExamples.ps4OnlyUser))
        shot("ps5-users", string(R.string.trophies_card_ps4))
        show("Quarto PS5", TrophyExamples.done(TrophyExamples.ps5User))
        shot("ps5-games", string(R.string.trophies_ps5_test))
        val first = rule.onNode(isFocused()).fetchSemanticsNode()
        val page = rule.onNode(androidx.compose.ui.test.hasScrollAction()).fetchSemanticsNode().boundsInRoot
        assertTrue("$language: $page ${first.positionInRoot} ${first.size}", first.positionInRoot.y + first.size.height * 1.06f <= page.bottom) // under four lines, whole
        show("Quarto PS5", TrophiesState.Reading(TrophyStep(1, 2, 1, 2), kept = state as TrophiesState.Done))
        shot("ps5-again", string(R.string.trophies_reading))
        show("Quarto PS5", TrophyExamples.done(TrophyExamples.ps4OnlyUser))
        shot("ps4-games-on-ps5", string(R.string.trophies_ps4_on_ps5))
        show("Quarto PS5", TrophiesState.Reading(TrophyStep(2, 2, 12, 48)))
        shot("ps5-reading", string(R.string.trophies_reading_game, 2, 2, 12, 48))
        show("Quarto PS5", TrophiesState.Done(TrophyRead.NotSupported(Unsupported.PS5_NOT_IN_THIS_BUILD)))
        shot("ps5-not-in-this-build", string(R.string.trophies_ps5_build))
    }

    /** What tells two consoles of one name apart is never what is cut, by an ellipsis or in two lines. */
    private fun assertAddressesWhole(name: String) {
        val nodes = rule.onAllNodesWithText("(192.", substring = true, useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(name, nodes.isNotEmpty())
        fun layouts(node: androidx.compose.ui.semantics.SemanticsNode) = mutableListOf<androidx.compose.ui.text.TextLayoutResult>().also {
            node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(it)
        }
        fun shortened(l: androidx.compose.ui.text.TextLayoutResult) = l.hasVisualOverflow || (0 until l.lineCount).any(l::isLineEllipsized)
        // A title that gives up its middle may take the address with it: then another place has it.
        assertTrue("$name: whole nowhere", nodes.any { layouts(it).none(::shortened) })
        val cut = nodes.filter { node ->
            layouts(node).any { l ->
                val at = l.layoutInput.text.indexOf("(192.")
                l.layoutInput.overflow != TextOverflow.MiddleEllipsis && shortened(l) ||
                    l.getLineForOffset(at) != l.getLineForOffset(l.layoutInput.text.indexOf(")", at))
            }
        }
        assertEquals("$name: cut", emptyList<String>(), cut.map { "${it.config[SemanticsProperties.Text]} ${it.boundsInRoot} ${it.size}" })
    }

    /** No text on screen is cut, save the made-up long name and description a card gives two lines (its sheet has them whole). */
    private fun assertTextFits(name: String, known: Set<String> = emptySet()) {
        val cut = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("any text") { SemanticsProperties.Text in it.config }, useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { node ->
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            node.config[SemanticsProperties.Text].joinToString().takeIf { layouts.any { l -> l.hasVisualOverflow || (0 until l.lineCount).any(l::isLineEllipsized) } }
        }
        val long = setOf(TrophyExamples.longest.name, TrophyExamples.longest.detail, TrophyExamples.wordy.detail, TrophyExamples.exampleGame.trophies[8].detail, LONG_NAME, "NOVA · $LONG_NAME", "Crónicas do Arquipélago de Exemplo: Edição Completa de Aniversário")
        assertEquals("$name: cut text", emptyList<String>(), cut - long - known)
    }

    /** A picture of nobody's game: a sky in the art's own tone, a sun and an island. */
    private fun drawnTrophyPicture(art: TrophyArt): androidx.compose.ui.graphics.ImageBitmap? {
        if (art.set == "NPWR00002_00" || art.trophy == 6) return null // one game and one trophy without a picture
        val (w, h) = if (art.trophy == null) 320 to 176 else 240 to 240
        val hue = (art.set.hashCode() * 31 + (art.trophy ?: 0) * 47).mod(360).toFloat()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.45f)))
        paint.color = android.graphics.Color.HSVToColor(floatArrayOf((hue + 40) % 360, 0.5f, 0.8f))
        canvas.drawCircle(w * 0.68f, h * 0.36f, h * 0.17f, paint)
        paint.color = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.6f, 0.22f))
        canvas.drawOval(-w * 0.1f, h * 0.62f, w * 0.8f, h * 1.5f, paint)
        return bitmap.asImageBitmap()
    }

    // nexHEN on a PS5: the ELF goes to 9021, a .bin has no loader (9090 is nexHEN's package server there).
    @Test
    fun payloadsNexhenPs5() = shoot("payloads-nexhen-ps5", "payload.bin") {
        Payloads(
            PayloadsState.Ready(
                listOf(
                    item("kstuff.elf", "/data/nexHEN/payloads", 9021, "Kernel patches that let fake packages (fPKG) run."),
                    item("payload.bin", "/data/nexHEN/payloads", null),
                ),
                unreachableFolders = emptyList(),
                activator = Activator.NEXHEN,
            ),
        )
    }

    // A run whose loader port did not answer: the message names the port.
    @Test
    fun payloadsPortDidNotAnswer() = shoot("payloads-port-did-not-answer", "9021") {
        Payloads(
            PayloadsState.Ready(listOf(item("kstuff.elf", "/data/nexHEN/payloads", 9021)), emptyList(), activator = Activator.NEXHEN),
            PayloadOutcome.ExecutePortClosed("kstuff.elf", 9021),
        )
    }

    // No activator folder at all, nothing found: where the menu looked, and which folders do not exist.
    @Test
    fun payloadsNoFolders() = shoot("payloads-no-folders", "/data") {
        val searched = PayloadLayout.folders(PayloadLayout.Kind.PS5).map { it.path }
        Payloads(PayloadsState.Ready(emptyList(), emptyList(), searched, searched))
    }

    @Test
    fun payloadsConsoleDidNotAnswer() = shoot("payloads-console-did-not-answer", string(R.string.payloads_retry)) { Payloads(PayloadsState.Error) }

    // Settings > Controllers, as a TV with its remote, a second remote and a DualSense shows it: one card each.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun controllersMedium1080p() = shoot("controllers-medium-1080p", string(R.string.controllers_title)) {
        val sticks = listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ, MotionEvent.AXIS_RX, MotionEvent.AXIS_RY)
            .associateWith { AxisRange(-1f, 1f) }
        val pads = listOf(
            GamepadInfo(1, "virtual-search", ControllerProfile.detect(0x18D1, 0x0100), emptyMap(), hasRumble = false),
            GamepadInfo(2, "Xiaomi RC Consumer Control", ControllerProfile.detect(0x2717, 0x32B9), emptyMap(), hasRumble = false),
            GamepadInfo(3, "DualSense Wireless Controller", ControllerProfile.detect(0x054C, 0x0CE6), sticks, hasRumble = false, guessGeneric = true),
        )
        ControllersScreen(pads, mapOf(3 to ButtonLayout.Generic), onDone = {})
    }

    // Settings > PSN accounts with two fictitious accounts and a saved passcode: raised rows, focus on Add account.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun settingsPsnAccountsMedium1080p() = shootFocused("settings-psn-accounts-medium-1080p", string(R.string.account_id_ending, "6789")) {
        val accounts = listOf(PsnAccount("FYHpffQQIhE=", "PlayerOne"), PsnAccount("EDJUdpi63P4=", "Sala"))
        PsnAccountsScreen(PsnAccountsUiState(accounts = accounts, passcodes = listOf(SavedPasscode("aabbccddeeff", "FYHpffQQIhE=", "PS5 da sala"))))
    }

    // The NOVA page (test builds only) in its main states, with the room the app's top bar takes: nova-<state>-<language>.png.
    @Test fun novaEn() = nova("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun novaPt() = nova("pt")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun storagePt() = storage("pt")

    @Test
    fun storageEn() = storage("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun storageLargeTextPt() = storage("pt-130")

    private fun storage(language: String) {
        fun one(kind: Leftover.Kind, name: String, size: Long, modified: String) = Leftover(kind, "/$name", name, true, size, modified)
        val items = listOf(
            one(Leftover.Kind.Mine, "Jogo de Exemplo.exfat", 18_400_000_000, "20261223213000"),
            one(Leftover.Kind.Handed, "LAPY00000.pkg", 2_100_000_000, "20261222101500"),
            one(Leftover.Kind.Other, "Outro Jogo.pkg", 41_700_000_000, "20261219180000"),
            one(Leftover.Kind.Previous, "PPSA99999", 640_000_000, "20261130120000"),
            one(Leftover.Kind.Removed, "PPSA00000", 88_000_000, "20261102120000"),
        )
        val consoles = SampleConsoles.take(2)
        var state by mutableStateOf(StorageUiState(consoles, left = Leftovers(items, whole = true)))
        shoot("storage-list-$language", string(R.string.settings_storage)) { StorageScreen(state, onAsk = { state = state.copy(asked = it) }) }
        press(Key.DirectionDown)
        saveFocused("storage-list-$language", "Jogo de Exemplo.exfat")
        assertTextFits("storage-list-$language")
        for (kind in listOf(Leftover.Kind.Other, Leftover.Kind.Handed)) {
            state = state.copy(asked = items.first { it.kind == kind })
            saveFocused("storage-ask-${kind.name.lowercase()}-$language", string(R.string.storage_question))
            assertTextFits("storage-ask-${kind.name.lowercase()}-$language")
        }
        state = StorageUiState(consoles.take(1), left = Leftovers(emptyList(), whole = true))
        saveFocused("storage-empty-$language", string(R.string.storage_nothing))
        state = StorageUiState(emptyList())
        save("storage-locked-$language", string(R.string.storage_none_unlocked))
    }

    // What other devices do on a console (the page opened from its More sheet), and that sheet: others-<state>-<language>.png.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun othersPt() = others("pt", UiSize.Medium)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun othersLargestPt() = others("pt-large-font130", UiSize.Large)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-tvdpi", fontScale = 1.3f)
    fun othersLargest720pPt() = others("pt-large-font130-720p", UiSize.Large)

    @Test @Config(fontScale = 1.3f)
    fun othersLargestEn() = others("en-large-font130", UiSize.Large)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun severalPt() = several("pt", UiSize.Medium)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun severalLargestPt() = several("pt-large-font130", UiSize.Large)

    @Test @Config(fontScale = 1.3f)
    fun severalSmallEn() = several("en-small-font130", UiSize.Small)

    private fun several(language: String, size: UiSize) {
        val rows = severalRows()
        val app = rows[1].app!!
        val step = StoreStep.Several(app.name, app.titleId, rows)
        fun over(step: StoreStep) = StoreUiState(ps5Contents(), sheet = StoreSheet(app, step, "Instala outras apps."), severalOffered = true)
        var state by mutableStateOf(over(StoreStep.Details))
        shoot("several-app-$language", app.name) { OrbisLinkTvTheme(size) { CompositionLocalProvider(LocalBringIntoViewSpec provides PivotBringIntoView) { StoreScreen("Sala", state, object : StoreEvents {}, onDone = {}) } } }
        fun shot(what: String, title: String, next: StoreUiState = state) {
            state = next
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(500)
            saveFocused("several-$what-$language", title)
        }
        shot("states", string(R.string.hbstore_several_title), over(step))
        repeat(2) { press(Key.DirectionUp) }
        shot("states-top", "Sala")
        repeat(7) { press(Key.DirectionDown) }
        shot("states-end", string(R.string.hbstore_several_none))
        repeat(3) { press(Key.DirectionUp) }
        shot("states-up", string(R.string.hbstore_several_needs_ps5))
        val two = step.copy(chosen = setOf(rows[1].console.id, rows[2].console.id))
        shot("two", string(R.string.hbstore_several_title), over(two))
        shot("confirm", string(R.string.hbstore_confirm_install, app.name), over(two.copy(over = StoreStep.Several.Install)))
        state = over(StoreStep.Details)
        rule.waitForIdle()
        shot("none", string(R.string.hbstore_several_nowhere), over(step.copy(rows = rows.filter { it.source == null && !it.unseen })))
        state = over(StoreStep.Details)
        rule.waitForIdle()
        fun running(at: Int, waits: Boolean = false) = rows[at].copy(job = StoreJob.Running(rows[at].console, app.name, if (waits) StoreStep.Stage.Checking else StoreStep.Stage.Sending, 42, 100, titleId = app.titleId, several = true), waits = waits)
        val failed = StoreJob.Failed(rows[1].console, app.name, StoreException(StoreFailure.ConsoleLost), app.titleId, several = true)
        val theirs = ActivityJob("8f2b7d1e5a904c63", "store_app", "phone-tv", "sending", app.name, app.titleId, percent = 42)
        val asks = StoreJob.Asks(rows[2].console, app.name, StoreStep.Stage.Checking, listOf(OtherJob("3f9a1c07", theirs, noNews = false)), Told(), app.titleId, several = true) { true }
        val done = StoreJob.Done(rows[0].console, app.name, StoreOutcome(R.string.hbstore_installed_app), app.titleId, several = true)
        val jobs = step.copy(rows = listOf(rows[0].copy(job = done), rows[1].copy(job = failed), rows[2].copy(job = asks), running(5), running(6, waits = true)))
        shot("jobs", string(R.string.hbstore_several_title), over(jobs))
        repeat(4) { press(Key.DirectionDown) }
        shot("jobs-end", string(R.string.hbstore_job_waits))
        shot("stop", string(R.string.hbstore_several_cancel_all), over(jobs.copy(over = StoreStep.Several.Stop(rows[6].console))))
        shot("asks", "42%", over(jobs.copy(over = StoreStep.Several.End(asks))))
        shot("failed", app.name, over(jobs.copy(over = StoreStep.Several.End(failed))))
        state = over(jobs).copy(sheet = null, several = listOf(jobs.rows[2], jobs.rows[1], jobs.rows[3], jobs.rows[4], jobs.rows[0]))
        save("several-line-$language", app.name) // the focus is a card's ring
        val long = "Gestor de Ficheiros e Transferências para a Consola, Edição Completa com Temas"
        state = state.copy(several = listOf(jobs.rows[2].copy(job = asks.copy(name = long)), jobs.rows[3]))
        rule.waitForIdle()
        save("several-line-long-$language", long)
        val named = rows[5].console.copy(name = "Consola do quarto dos miúdos (192.0.2.33)")
        state = over(StoreStep.Details)
        rule.waitForIdle()
        state = over(jobs.copy(rows = listOf(running(5).run { copy(console = named, job = (job as StoreJob.Running).copy(stage = StoreStep.Stage.Installing, replaced = true)) }, running(6, waits = true)), over = StoreStep.Several.Stop(named)))
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        saveFocused("several-stop-removed-$language", string(R.string.hbstore_confirm_stop_removed))
        press(Key.DirectionUp)
        rule.mainClock.advanceTimeBy(500)
        assertEquals(string(R.string.hbstore_several_cancel_one, named.name), focusedText())
        save("several-stop-line-$language", named.name) // two lines of words leave too little white for saveFocused
    }

    private fun others(language: String, size: UiSize) {
        fun job(id: Int, op: String, from: String, state: String, title: String, percent: Int = -1) = ActivityJob("8f2b7d1e5a904c%02x".format(id), op, from, state, title, percent = percent)
        val long = "Um nome muito comprido ".repeat(5)
        fun device(id: String, jobs: List<ActivityJob>, history: List<ActivityJob>, noNews: Boolean = false) = OtherDevice(id, ConsoleActivity("c41b09e2", 1, 0, jobs, history), noNews)
        val ended = listOf(job(3, "delete_pkg", "pc", "done", "extra.pkg"), job(4, "store_app", "pc", "unconfirmed", "App de Exemplo"))
        val sending = device("3f9a1c07", listOf(job(1, "install_pkg", "pc", "sending", "Jogo de Exemplo", 42), job(2, "store_app", "phone-pc", "waiting", long)), ended)
        val quiet = device("3f9a1c08", listOf(job(5, "payload_boot_off", "phone-tv", "installing", "Outro Jogo de Exemplo", 7)), emptyList(), noNews = true)
        val two = OthersUiState().read(OtherDevices(listOf(sending, device("3f9a1c08", quiet.says.jobs, emptyList())), unknown = false, newer = false))
        var state by mutableStateOf(two)
        var screen by mutableStateOf<@Composable () -> Unit>({ Box(Modifier.padding(top = 72.dp)) { OthersScreen(SampleConsoles[0].name, state, onDone = {}) } })
        shoot("others-two-$language", "Jogo de Exemplo") { OrbisLinkTvTheme(size) { CompositionLocalProvider(LocalBringIntoViewSpec provides PivotBringIntoView) { screen() } } }
        fun shot(what: String, title: String) {
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(500)
            saveFocused("others-$what-$language", title)
        }
        shot("two", "Jogo de Exemplo")
        press(Key.DirectionCenter)
        shot("sheet", string(R.string.activity_where_it_was_started, string(R.string.activity_who_of_pc)))
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        shot("sheet-waiting", string(R.string.activity_who_of_phone_pc))
        press(Key.DirectionCenter)
        state = OthersUiState().read(OtherDevices(listOf(sending, quiet), unknown = true, newer = false))
        press(Key.DirectionDown)
        shot("no-news", "Outro Jogo de Exemplo")
        press(Key.DirectionCenter)
        shot("sheet-no-news", string(R.string.activity_who_of_phone_tv))
        press(Key.DirectionCenter)
        repeat(3) { press(Key.DirectionDown) }
        shot("end", string(R.string.activity_cannot_know_others))
        state = state.read(null)
        shot("off", string(R.string.console_ftp_silent))
        state = state.copy(elsewhere = true)
        shot("another-console", string(R.string.activity_another_console))
        state = OthersUiState().read(OtherDevices(emptyList(), unknown = false, newer = false))
        shot("empty", string(R.string.others_none))
        assertTextFits("others-empty-$language")
        state = OthersUiState()
        shot("reading", string(R.string.others_reading))
        assertTextFits("others-reading-$language")
        state = state.read(null)
        shot("silent", string(R.string.console_ftp_silent))
        assertTextFits("others-silent-$language")
        val console = SampleConsoles[0]
        val card = ConsolesUiState(SampleConsoles, registeredIds = setOf(console.id), selected = SelectedConsole(console.id), unlocks = mapOf(console.id to Unlock.Hen("GoldHEN", null)))
        screen = { ConsolesScreen(card, object : ConsolesEvents {}, onOpenOthers = {}) }
        rule.waitForIdle()
        rule.onNode(androidx.compose.ui.test.hasContentDescription(string(R.string.hero_more_for, console.name))).performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithText(string(R.string.others_open)).performSemanticsAction(SemanticsActions.RequestFocus)
        shot("more", string(R.string.others_open))
    }

    // Two consoles of one name, each named with its address: whole wherever it is said.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun twinsPt() = twins("pt", UiSize.Medium)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun twinsLargestPt() = twins("pt-largest", UiSize.Large)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun twinsLargeTextPt() = twins("pt-130", UiSize.Medium)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun twinsLargePt() = twins("pt-large", UiSize.Large)

    private fun twins(language: String, size: UiSize) {
        // Written out to 15 characters: no address is longer.
        val found = List(3) { SampleConsoles[2].copy(id = "1A2B3C4D5E6$it", address = "192.000.002.12$it") }
        val named = ConsolesUiState(found, registeredIds = found.map { it.id }.toSet(), selected = SelectedConsole(found[0].id))
        val twins = found.map { it.copy(name = named.label(it)) }
        val name = twins[0].name
        val address = "(${twins[0].address})"
        val left = Leftover(Leftover.Kind.Other, "/a", "Jogo de Exemplo.pkg", true, 18_400_000_000, "20261223213000")
        val storage = StorageUiState(twins, left = Leftovers(listOf(left), whole = true))
        var screen by mutableStateOf<@Composable () -> Unit>({ StorageScreen(storage) })
        shoot("twins-storage-$language", name) { OrbisLinkTvTheme(size) { CompositionLocalProvider(LocalTopInset provides 72.dp, LocalBringIntoViewSpec provides PivotBringIntoView) { screen() } } }
        fun shot(what: String, title: String = name, content: @Composable () -> Unit) {
            screen = content
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(500)
            save("twins-$what-$language", title)
            assertAddressesWhole("twins-$what-$language")
        }
        fun under(content: @Composable () -> Unit) = @Composable { Box(Modifier.padding(top = 72.dp)) { content() } }
        for (base in listOf(found[0].name, "PlayStation 5 da sala")) {
            val three = twins.map { it.copy(name = it.name.replace(found[0].name, base)) }
            shot("storage-${base.length}", three[0].name, content = under { StorageScreen(storage.copy(consoles = three)) })
            // To the last one and back.
            for ((i, each) in (three + three.reversed()).withIndex()) {
                val chip = rule.onNode(androidx.compose.ui.test.hasText(each.name) and androidx.compose.ui.test.hasClickAction())
                chip.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                rule.mainClock.advanceTimeBy(500)
                rule.waitForIdle()
                if (i == 2) save("twins-storage-${base.length}-last-$language", left.name)
                with(chip.fetchSemanticsNode()) { assertTrue("${each.name}: cut, $boundsInRoot of ${this.size}", boundsInRoot.width >= this.size.width * 1.045f) } // it grows 5%
            }
        }
        shot("storage-question", content = under { StorageScreen(storage.copy(asked = left)) })
        val store = StoreUiState(isPs5 = true, contents = ps5Contents())
        val app = ps5Contents().rows.first { it.titleId == "PPSA99999" }
        fun store(state: StoreUiState) = under { StoreScreen(name, state, object : StoreEvents {}, onDone = {}) }
        shot("store", content = store(store))
        shot("store-elsewhere", content = store(store.copy(elsewhere = StoreJob.Running(twins[1], app.name, StoreStep.Stage.Installing))))
        shot("store-elsewhere-details", twins[1].name, content = store(store.copy(elsewhere = StoreJob.Running(twins[1], app.name, StoreStep.Stage.Installing), sheet = StoreSheet(app, description = "A made-up app folder."))))
        shot("store-install", content = store(store.copy(sheet = StoreSheet(app, StoreStep.ConfirmInstall(app.sources[0])))))
        shot("store-remove", content = store(store.copy(sheet = StoreSheet(app, StoreStep.ConfirmRemove))))
        shot("payloads", content = under { PayloadsScreen(name, examplePayloads, null, null, {}, { _, _ -> }, {}, {}, {}, {}) })
        shot("trophies", content = under { TrophiesScreen(name, isPs5 = true, TrophyExamples.done(TrophyExamples.playerOne), FakePictures(::drawnTrophyPicture), onRetry = {}, onDone = {}) })
        shot("nova", address, content = { NovaScreen(twins[0], NovaExamples.connected, object : NovaEvents {}, onDone = {}) })
        shot("nova-long", address, content = { NovaScreen(twins[0].copy(name = "$LONG_NAME $address"), NovaExamples.notConnected, object : NovaEvents {}, onDone = {}) })
        shot("nova-code", address, content = { NovaScreen(twins[0], NovaExamples.code(), object : NovaEvents {}, onDone = {}) })
        shot("nova-code-long", address, content = { NovaScreen(twins[0].copy(name = "$LONG_NAME $address"), NovaExamples.code(), object : NovaEvents {}, onDone = {}) })
        var card by mutableStateOf(named.copy(selected = SelectedConsole(found[0].id, error = ConsolesError.NoAnswer)))
        shot("no-answer", content = { ConsolesScreen(card, object : ConsolesEvents {}) })
        rule.onNode(androidx.compose.ui.test.hasContentDescription(string(R.string.hero_more_for, name))).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        card = named.copy(selected = SelectedConsole(found[0].id, confirmingForget = true))
        save("twins-forget-$language", string(R.string.forget_question, name))
        assertAddressesWhole("twins-forget-$language")
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-tvdpi")
    fun nova720pPt() = nova("pt-720p")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xxxhdpi")
    fun nova4kPt() = nova("pt-4k", few = true)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun novaLargeTextPt() = nova("pt-130")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun novaSmallPt() = nova("pt-small", UiSize.Small)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun novaLargePt() = nova("pt-large", UiSize.Large)

    @Test fun novaLargeEn() = nova("en-large", UiSize.Large)

    @Test @Config(fontScale = 1.3f)
    fun novaLargeTextEn() = nova("en-130")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi", fontScale = 1.3f)
    fun novaLargestPt() = nova("pt-largest", UiSize.Large)

    @Test @Config(fontScale = 1.3f)
    fun novaLargestEn() = nova("en-largest", UiSize.Large)

    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, ExperimentalTestApi::class)
    private fun nova(language: String, size: UiSize = UiSize.Medium, few: Boolean = false) {
        shadowOf(RuntimeEnvironment.getApplication().packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, true)
        var state by mutableStateOf(NovaExamples.connected)
        var console by mutableStateOf(NovaExamples.ps4)
        shoot("nova-connected-$language", "NOVA", billboard = true) {
            // The light at rest: a picture has no movement.
            OrbisLinkTvTheme(size, Appearance(motion = Motion.Off)) { CompositionLocalProvider(LocalBringIntoViewSpec provides PivotBringIntoView, LocalTopInset provides 72.dp) {
                NovaScreen(console, state, object : NovaEvents {}, onDone = {})
            } }
        }
        fun shot(name: String, next: NovaUiState = state) {
            state = next
            rule.mainClock.advanceTimeBy(400)
            save("nova-$name-$language", "")
            val focused = androidx.compose.ui.test.SemanticsMatcher.expectValue(io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusShown, true)
            assertEquals("nova-$name-$language: controls drawn focused", 1, rule.onAllNodes(focused).fetchSemanticsNodes().size)
            assertTextFits("nova-$name-$language")
            with(rule.onNode(androidx.compose.ui.test.isFocused()).fetchSemanticsNode()) { assertTrue("nova-$name-$language: the focused control is cut", boundsInRoot.height >= this.size.height) } // a focused key grows
        }
        val fits = if (language in setOf("pt-130", "en-130", "pt-largest", "en-largest")) emptySet() else NovaExamples.pages.map { it.first }.toSet() - if (size == UiSize.Large) setOf("stillRunning") else emptySet()
        for ((name, each) in NovaExamples.pages) {
            if (few && name !in setOf("connected", "waiting", "sending")) continue
            state = NovaExamples.code() // as if the page opened in each: nothing is held from the last one
            console = if (name == "two") NovaExamples.ps5 else NovaExamples.ps4
            rule.waitForIdle()
            shot(name, each)
            // Real text, real heights: all of the page is on the screen, but where it is said to scroll.
            val hidden = rule.onNode(androidx.compose.ui.test.hasScrollAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].maxValue()
            if (hidden > 0) println("nova-$name-$language: $hidden px over")
            if (name in fits) assertEquals("nova-$name-$language: px that do not fit", 0f, hidden)
            rule.assertNovaPage("nova-$name-$language", RuntimeEnvironment.getApplication(), size, whole = hidden == 0f)
            assertEquals("nova-$name-$language", emptyList<String>(), rule.novaContrast(RuntimeEnvironment.getApplication(), size, each.panel.state, real = true))
        }
        if (few) return
        console = NovaExamples.ps4.copy(name = LONG_NAME)
        shot("long-name", NovaExamples.connected)
        rule.assertNovaPage("nova-long-name-$language", RuntimeEnvironment.getApplication(), size, whole = size == UiSize.Medium)
        console = NovaExamples.ps4
        shot("confirms", NovaExamples.confirms)
        shot("code", NovaExamples.code())
        if (!language.endsWith("largest")) assertEquals("nova-code-$language: px that do not fit", 0f, rule.onNode(androidx.compose.ui.test.hasScrollAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].maxValue())
        shot("wrong-code", NovaExamples.wrongCode())
        shot("checking-code", NovaExamples.checkingCode())
        shot("connected", NovaExamples.connected)
        press(Key.DirectionDown)
        shot("connected-choice")
        press(Key.DirectionDown)
        shot("connected-end")
        repeat(2) { press(Key.DirectionUp) }
        press(Key.DirectionCenter)
        shot("details")
        press(Key.DirectionUp)
        shot("details-forget")
        press(Key.DirectionDown)
        shot("details-end")
        press(Key.DirectionCenter) // Close
        shot("update", NovaExamples.update)
        rule.mainClock.advanceTimeBy(500) // an OK right after its label changed is ignored
        press(Key.DirectionCenter)
        shot("update-how")
    }

    // Today's screens the Store is compared with, in English and pt-PT at 1080p: existing-<screen>-<language>.png.
    @Test fun existingConsolesEn() = existingConsoles("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun existingConsolesPt() = existingConsoles("pt")

    @Test fun existingPayloadsEn() = existingPayloads("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun existingPayloadsPt() = existingPayloads("pt")

    @Test fun existingPayloadsConfirmEn() = existingPayloadsConfirm("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun existingPayloadsConfirmPt() = existingPayloadsConfirm("pt")

    @Test fun existingPayloadsErrorEn() = shoot("existing-payloads-error-en", string(R.string.payloads_retry)) { Payloads(PayloadsState.Error) }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun existingPayloadsErrorPt() = shoot("existing-payloads-error-pt", string(R.string.payloads_retry)) { Payloads(PayloadsState.Error) }

    @Test fun existingSettingsEn() = existingSettings("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun existingSettingsPt() = existingSettings("pt")

    /** The console card (GoldHEN on Sala PS4), the row, its ⋯ sheet and the forget confirmation. */
    private fun existingConsoles(language: String) {
        app(Result.success(SampleConsoles), SampleConsoles.take(2).map { it.id }.toSet(), ready = listed(SampleConsoles[0].name)) {
            saveFocused("existing-console-card-$language", SampleConsoles[0].name)
            press(Key.DirectionDown)
            rule.mainClock.advanceTimeBy(400)
            save("existing-billboard-row-$language", SampleConsoles[1].name)
            press(Key.DirectionUp)
            press(Key.Menu)
            saveFocused("existing-console-sheet-$language", string(R.string.session_settings))
            repeat(6) { if (focusedText() != string(R.string.console_forget)) press(Key.DirectionDown) }
            press(Key.DirectionCenter)
            saveFocused("existing-forget-confirm-$language", string(R.string.forget_question, SampleConsoles[0].name))
        }
    }

    private val examplePayloads = PayloadsState.Ready(
        listOf(
            item("kstuff.elf", "/data/nexHEN/payloads", 9021, "Kernel patches that let fake packages (fPKG) run."),
            item("ftpsrv.elf", "/data/nexHEN/payloads", 9021),
            item("payload.bin", "/data/nexHEN/payloads", 9090),
        ),
        emptyList(),
        activator = Activator.NEXHEN,
    )

    /** The Payloads page, then a card's dialog. */
    private fun existingPayloads(language: String) {
        shoot("existing-payloads-$language", "ftpsrv.elf") { Payloads(examplePayloads) }
        rule.onNode(androidx.compose.ui.test.hasText("ftpsrv.elf", substring = true) and androidx.compose.ui.test.hasClickAction())
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        saveFocused("existing-payloads-dialog-$language", "ftpsrv.elf")
    }

    /** A run waiting for its confirmation, Cancel focused. */
    private fun existingPayloadsConfirm(language: String) {
        val item = examplePayloads.items[1]
        shoot("existing-payloads-confirm-$language", "ftpsrv.elf") {
            PayloadsScreen("PS5", examplePayloads, PendingAction.Execute(item), null, {}, { _, _ -> }, {}, {}, {}, {})
        }
        saveFocused("existing-payloads-confirm-$language", "ftpsrv.elf")
    }

    /** Settings in the whole app, the focus on its first category. */
    private fun existingSettings(language: String) {
        val repository = FakeRemotePlayRepository(Result.success(SampleConsoles))
        val previous = remotePlayRepositoryFactory
        remotePlayRepositoryFactory = { repository }
        try {
            rule.setContent { OrbisLinkTvTheme { OrbisLinkTvApp() } }
            openTab(R.string.nav_settings)
            press(Key.DirectionDown)
            saveFocused("existing-settings-$language", string(R.string.settings_accounts_desc))
        } finally {
            remotePlayRepositoryFactory = previous
        }
    }

    // The Store, through its real rows, fed with example data: store-<state>-<language>.png.
    @Test fun storeCardsEn() = storeCard("en", locked = false)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun storeCardsPt() = storeCard("pt", locked = false)

    @Test fun storeCardLockedEn() = storeCard("en", locked = true)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun storeCardLockedPt() = storeCard("pt", locked = true)

    @Test fun storeInAppEn() = storeInApp("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun storeInAppPt() = storeInApp("pt")

    @Test fun trophiesInAppEn() = trophiesInApp("en")

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun trophiesInAppPt() = trophiesInApp("pt")

    @Test fun heroActionsEn() = heroActions("en", sends = false)

    @Test fun heroSendActionsEn() = heroActions("en", sends = true)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun heroActionsPt() = heroActions("pt", sends = false)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun heroSendActionsPt() = heroActions("pt", sends = true)

    @Test fun storeStatesEn() = storeStates("en")

    /** A theme's page has the room of the app's own: every ring stays whole above the bottom. */
    @Test fun storeStatesEmberEn() { look = Appearance(theme = Theme.Ember); storeStates("en-ember") }
    @Test fun storeStatesTacticalEn() { look = Appearance(theme = Theme.Tactical); storeStates("en-tactical") }

    /** With the fonts' real heights, which only this machine's graphics know: a page's title, a dialog's and a place's, in one line and in two, no more than 6% taller than the app's own. */
    @Test
    fun aTitleIsHardlyTallerInATheme() {
        var theme by mutableStateOf(Theme.Premiere)
        var size by mutableStateOf(UiSize.Medium)
        rule.setContent {
            OrbisLinkTvTheme(size, Appearance(theme = theme)) {
                androidx.compose.foundation.layout.Column(Modifier.width(400.dp)) {
                    val type = androidx.tv.material3.MaterialTheme.typography
                    for (text in listOf("Loja", "Loja\nSala")) {
                        Box(Modifier.testTag("title")) { PageTitle(text, Sign.Store) }
                        for (style in listOf(type.displaySmall, type.headlineSmall.asPlace(), type.titleMedium.asTitle())) Text(text, Modifier.testTag("title"), style = style)
                    }
                }
            }
        }
        fun heights() = rule.onAllNodesWithTag("title").fetchSemanticsNodes().map { it.size.height }
        for (each in UiSize.entries) {
            size = each
            theme = Theme.Premiere
            rule.waitForIdle()
            val own = heights()
            for (other in Theme.entries - Theme.Premiere) {
                theme = other
                rule.waitForIdle()
                assertTrue("$other, $each: $own, ${heights()}", own.zip(heights()).all { (a, b) -> b >= a - 2 && b <= a * 1.06f + 2 })
                // A page's name, the first of each four, is as tall as the app's own: what is under it fills the screen to its bottom.
                for (i in 0..4 step 4) assertEquals("$other, $each", own[i].toFloat(), heights()[i].toFloat(), 1f)
            }
        }
    }

    /** A text is cut at its edges, so a theme's short lines must still hold an accent over a capital and the tail of a letter. */
    @Test
    fun noLetterOfATitleIsCut() {
        var theme by mutableStateOf(Theme.Tactical)
        var size by mutableStateOf(UiSize.Medium)
        rule.setContent {
            OrbisLinkTvTheme(size, Appearance(theme = theme)) {
                androidx.compose.foundation.layout.Column(Modifier.background(Color.Black)) {
                    val type = androidx.tv.material3.MaterialTheme.typography
                    for (style in listOf(type.displayLarge, type.headlineMedium, type.displaySmall, type.headlineSmall, type.headlineSmall.asPlace(), type.headlineSmall.asTitle(), type.titleMedium.asTitle(), type.headlineSmall.asTitle().mono()))
                        for (whole in listOf(false, true)) Box(Modifier.testTag("line").padding(8.dp)) {
                            val roomy = if (whole) style.copy(lineHeight = style.fontSize * 2, lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.None)) else style
                            Text("ÁÊÕÇgjpqy(", style = roomy, color = Color.White, maxLines = 1)
                        }
                }
            }
        }
        val cut = mutableListOf<String>()
        for (each in UiSize.entries) for (other in Theme.entries - Theme.Premiere) {
            size = each
            theme = other
            rule.waitForIdle()
            val all = rule.onRoot().captureToImage().asAndroidBitmap()
            val ink = rule.onAllNodesWithTag("line").fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.bottom < all.height }.map { at ->
                (at.top.toInt() until at.bottom.toInt()).count { y -> (at.left.toInt() until minOf(at.right.toInt(), all.width)).any { x -> all.getPixel(x, y) and 255 > 100 } }
            }
            ink.chunked(2).filter { it.size == 2 }.forEachIndexed { i, (drawn, whole) -> if (drawn < whole - 1) cut += "$other, $each, $i: $drawn of $whole" }
        }
        assertEquals(emptyList<String>(), cut)
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun storeStatesPt() = storeStates("pt")

    // The viewer's larger system text, up to Android's 1.3.
    @Test fun storeStatesFontScaleEn() {
        RuntimeEnvironment.setFontScale(1.3f)
        storeStates("en-font130")
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun storeStatesFontScalePt() {
        RuntimeEnvironment.setFontScale(1.3f)
        storeStates("pt-font130")
    }

    // The large interface with the system's text as it comes, and one step up.
    @Test fun storeStatesLargeEn() = storeStates("en-large", UiSize.Large)

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun storeStatesLargePt() = storeStates("pt-large", UiSize.Large)

    @Test fun storeStatesLargeFontScaleEn() {
        RuntimeEnvironment.setFontScale(1.15f)
        storeStates("en-large-font115", UiSize.Large)
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun storeStatesLargeFontScalePt() {
        RuntimeEnvironment.setFontScale(1.15f)
        storeStates("pt-large-font115", UiSize.Large)
    }

    @Test fun storeStatesLargestEn() {
        RuntimeEnvironment.setFontScale(1.3f)
        storeStates("en-large-font130", UiSize.Large)
    }

    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun storeStatesLargestPt() {
        RuntimeEnvironment.setFontScale(1.3f)
        storeStates("pt-large-font130", UiSize.Large)
    }

    /** The console's card in the whole app: unlocked, Store after Payloads and focused; locked, no Store at all. */
    private fun storeCard(language: String, locked: Boolean) {
        val unlock = if (locked) Unlock.RemotePlayOnly else null
        app(Result.success(SampleConsoles), SampleConsoles.take(2).map { it.id }.toSet(), unlock = unlock, ready = listed(SampleConsoles[0].name)) {
            if (locked) {
                assertTrue(rule.onAllNodesWithText(string(R.string.console_store)).fetchSemanticsNodes().isEmpty())
                saveFocused("store-card-locked-$language", string(R.string.unlock_remote_play_only))
            } else {
                repeat(2) { press(Key.DirectionRight) }
                assertEquals(string(R.string.console_store), focusedText())
                saveFocused("store-card-unlocked-$language", string(R.string.console_store))
            }
        }
    }

    /** What the probe tells of a PS4 with GoldHEN's and nexHEN's folders, when [installer] answers. */
    private fun bothFolders(installer: PackageInstaller?) =
        UnlockDetect.detect("220 ftp", listOf("GoldHEN", "nexHEN").map { FtpEntry(it, "/data/$it", isDirectory = true) }, installer = installer)

    /**
     * The whole app, from the card into the Store of a PS4 with both folders: its installer silent and found by Try again,
     * the list, a sheet over it (no top bar) and, the console restarted meanwhile, the card again with its message, Play
     * focused and the top bar.
     */
    private fun storeInApp(language: String) {
        val web = FakeStoreWeb().body("${PackageStore.BASE}/store.db", "SQLite format 3\u0000")
        val files = FakeConsole()
        val previous = consoleStoreFactory
        val dir = java.nio.file.Files.createTempDirectory("store").toFile()
        // Both stores answer; prosperostore.net's list, signed here, has nothing for a PS4.
        val pair = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        val index = """{"schema":3,"apps":[{"titleid":"PPSA99999","status":"available","name":"Loja de Exemplo","kind":"tool","author":"Exemplo Dev","version":"1.3","format":"zip","size":9437184}]}"""
        val manifest = """{"files":{"index.json":"${hexOf("SHA-256", index.toByteArray())}"},"sequence":1}"""
        val base = Catalogue.BASES[0]
        web.body(base + "manifest.json", manifest).body(base + "index.json", index)
            .body(base + "manifest.sig", java.security.Signature.getInstance("Ed25519").run { initSign(pair.private); update(manifest.toByteArray()); sign() })
        val catalogue = Catalogue(dir, web.downloader, listOf(pair.public.encoded.takeLast(32).toByteArray()))
        consoleStoreFactory = { _, console, unlock, jobs ->
            val packages = PackageStore(dir, web.downloader) {
                ExamplePackages.map { mapOf("id" to it.titleId, "name" to it.name, "desc" to it.description, "author" to it.author, "version" to it.version, "size" to it.sizeText, "apptype" to it.type, "package" to it.packageUrl) }
            }
            ConsoleStore(console, unlock, jobs, dir, "0a1b2c3d", { files }, web.downloader, web.downloader, catalogue = catalogue, packages = packages)
        }
        val console = SampleConsoles[0]
        val repository = FakeRemotePlayRepository(Result.success(SampleConsoles)).apply { registered += SampleConsoles.take(2).map { it.id } }
        seed(repository)
        val previousRepository = remotePlayRepositoryFactory
        remotePlayRepositoryFactory = { repository }
        try {
            repository.unlocks[console.id] = bothFolders(null)
            rule.setContent { OrbisLinkTvTheme { OrbisLinkTvApp() } }
            rule.waitUntil(5_000) { focusedText() == string(R.string.hero_play) }
            repeat(2) { press(Key.DirectionRight) }
            press(Key.DirectionCenter)
            rule.waitUntil(10_000) { focusedText()?.startsWith("Emulador") == true } // no counts yet: by name
            save("store-app-silent-$language", string(R.string.hbstore_error_no_installer_ps4))
            repeat(3) { if (focusedText() != string(R.string.payloads_retry)) press(Key.DirectionUp) }
            saveFocused("store-app-silent-retry-$language", string(R.string.hbstore_error_no_installer_ps4))
            repository.unlocks[console.id] = bothFolders(PackageInstaller.NexhenPs4)
            press(Key.DirectionCenter)
            rule.waitUntil(10_000) { focusedText() == string(R.string.hbstore_filter_all) && !listed(string(R.string.hbstore_reading))() }
            press(Key.DirectionDown)
            save("store-app-list-$language", string(R.string.hbstore_title, console.name))
            press(Key.DirectionCenter)
            saveFocused("store-app-sheet-$language", string(R.string.hbstore_on_console))
            press(Key.DirectionCenter)
            press(Key.DirectionRight)
            files.gone = true
            repository.unlocks[console.id] = Unlock.RemotePlayOnly
            press(Key.DirectionCenter)
            rule.waitUntil(10_000) { focusedText() == string(R.string.hero_play) }
            rule.mainClock.advanceTimeBy(1_000)
            saveFocused("store-card-lost-$language", string(R.string.hbstore_lost_unlock))
        } finally {
            consoleStoreFactory = previous
            remotePlayRepositoryFactory = previousRepository
            dir.deleteRecursively()
        }
    }

    /** The whole app, from the card into the Trophy Vault, through a made-up list, and out when the console lost its unlock. */
    private fun trophiesInApp(language: String) {
        val db = File.createTempFile("trophies", ".db")
        SQLiteDatabase.openOrCreateDatabase(db, null).use {
            it.execSQL("CREATE TABLE tbl_trophy_title (id INTEGER, trophy_title_id TEXT, title TEXT, description TEXT, status INTEGER, progress INTEGER, platinum_num INTEGER, gold_num INTEGER, unlocked_gold_num INTEGER, bronze_num INTEGER, unlocked_bronze_num INTEGER)")
            it.execSQL("CREATE TABLE tbl_trophy_flag (title_id INTEGER, trophyid INTEGER, groupid INTEGER, title TEXT, description TEXT, grade INTEGER, unlocked INTEGER, visible INTEGER, time_unlocked TEXT)")
            it.execSQL("INSERT INTO tbl_trophy_title VALUES (1, 'NPWR00000_00', 'Jogo de Exemplo', '', 0, 60, 1, 1, 1, 2, 1), (2, 'NPWR00001_00', 'Puzzle de Exemplo', '', 0, 0, 0, 0, 0, 1, 0)")
            it.execSQL("INSERT INTO tbl_trophy_flag VALUES (1, 0, 0, 'Tudo feito', 'Conquista todos os troféus.', 1, 0, 1, NULL), (1, 1, 0, 'Primeira estrela', 'Apanha a primeira estrela.', 2, 1, 1, '2026-01-02T03:04:05Z'), (1, 2, 0, 'Bom começo', 'Acaba o primeiro nível.', 4, 1, 1, '2026-01-02T03:04:05Z'), (1, 3, 0, 'Segredo', 'Encontra a sala.', 4, 0, 0, NULL)")
        }
        val ftp = TrophiesViewModelTest.FakeFtp(mapOf("/user/home/10000001/username.dat" to "PlayerOne".toByteArray(), "/user/home/10000001/trophy/db/trophy_local.db" to db.readBytes()))
        SQLiteDatabase.deleteDatabase(db)
        val console = SampleConsoles[0]
        val repository = FakeRemotePlayRepository(Result.success(SampleConsoles)).apply { registered += SampleConsoles.take(2).map { it.id } }
        seed(repository)
        repository.unlocks[console.id] = bothFolders(PackageInstaller.NexhenPs4)
        val previousRepository = remotePlayRepositoryFactory
        val previousFtp = trophyFtpFactory
        remotePlayRepositoryFactory = { repository }
        trophyFtpFactory = { ftp }
        try {
            rule.setContent { OrbisLinkTvTheme { OrbisLinkTvApp() } }
            rule.waitUntil(5_000) { focusedText() == string(R.string.hero_play) }
            rule.waitUntil(5_000) { listed(string(R.string.console_trophies))() }
            repeat(3) { press(Key.DirectionRight) }
            assertEquals(string(R.string.console_trophies), focusedText())
            saveFocused("trophies-card-unlocked-$language", string(R.string.console_trophies))
            press(Key.DirectionCenter)
            rule.waitUntil(10_000) { focusedText()?.contains("Jogo de Exemplo") == true }
            save("trophies-app-games-$language", string(R.string.trophies_title, console.name))
            press(Key.DirectionCenter)
            press(Key.DirectionRight)
            save("trophies-app-list-$language", "Primeira estrela")
            press(Key.DirectionCenter)
            saveFocused("trophies-app-sheet-$language", string(R.string.trophies_game))
            repository.unlocks[console.id] = Unlock.RemotePlayOnly
            ftp.lost = Int.MAX_VALUE // it restarted: the next picture asked for, a hidden trophy's, says so
            for (key in listOf(Key.DirectionCenter, Key.DirectionLeft, Key.DirectionDown, Key.DirectionCenter)) press(key)
            assertEquals(string(R.string.trophies_show), focusedText())
            press(Key.DirectionCenter)
            rule.waitUntil(10_000) { focusedText() == string(R.string.hero_play) }
            rule.mainClock.advanceTimeBy(1_000)
            saveFocused("trophies-card-lost-$language", string(R.string.trophies_lost_unlock))
        } finally {
            trophyFtpFactory = previousFtp
            remotePlayRepositoryFactory = previousRepository
        }
    }

    /** Play, Payloads, NOVA or what sends it, Store, Trophies and More, each focused, at every size, the system's text at 1 and 1.3: none cut or past the screen's edge. */
    private fun heroActions(language: String, sends: Boolean) {
        val console = SampleConsoles[0]
        val unlocked = mapOf(console.id to Unlock.Hen("GoldHEN", "2.4b18"))
        val bare = ConsolesUiState(SampleConsoles, registeredIds = setOf(console.id), selected = SelectedConsole(console.id), novaRuns = if (sends) emptySet() else setOf(console.id))
        var state by mutableStateOf(bare)
        var size by mutableStateOf(UiSize.Medium)
        var text by mutableStateOf(1f)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, text)) {
                OrbisLinkTvTheme(size) {
                    Surface(Modifier.fillMaxSize().ambientBackground(OrbisTheme.colors, OrbisTheme.appearance), colors = SurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = OrbisTheme.colors.text)) {
                        OrbitBackground(OrbisTheme.appearance, videoAllowed = false)
                        Scrims()
                        Box(Modifier.padding(overscanPadding())) { ConsolesScreen(state, object : ConsolesEvents {}, onOpenNova = {}, onOpenStore = {}, onOpenTrophies = {}) }
                    }
                }
            }
        }
        val nova = if (sends) R.string.nova_connect else R.string.console_nova
        for ((each, scale) in UiSize.entries.flatMap { listOf(it to 1f, it to 1.3f) }) for ((set, next) in listOf("four" to bare, "five" to bare.copy(unlocks = unlocked), "six" to bare.copy(unlocks = unlocked, trophies = setOf(console.id)))) {
            size = each
            text = scale
            state = next
            rule.mainClock.advanceTimeBy(500)
            val labels = listOfNotNull(R.string.hero_play, R.string.console_payloads, nova, R.string.console_store.takeIf { set != "four" }, R.string.console_trophies.takeIf { set == "six" })
            val case = "${if (sends) "send" else "nova"}-$set-${each.name.lowercase()}${if (scale > 1f) "-font130" else ""}-$language"
            rule.onNodeWithText(string(R.string.hero_play)).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
            for ((i, label) in (labels + R.string.hero_more).withIndex()) {
                rule.mainClock.advanceTimeBy(500)
                val last = i == labels.size
                val more = rule.onNodeWithContentDescription(string(R.string.hero_more_for, console.name)).apply { if (last) assertIsFocused() else assertEquals(string(label), focusedText()) }.fetchSemanticsNode()
                assertTrue("$case $i: ${more.boundsInRoot}", more.boundsInRoot.run { right <= 912 * 2f && width > 0 })
                // Its 20 dp icon between 20 dp of padding, or a button's least width in a tight row: the last of the row, so what the others leave no room for comes off it.
                val icon = more.size.width / 2 / each.factor
                assertTrue("$case $i: $icon", icon >= if (sends) 57f else 59.5f)
                for (one in labels) {
                    val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    rule.onNodeWithText(string(one), useUnmergedTree = true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
                    assertTrue("$case $i: ${string(one)}", layouts.none { it.hasVisualOverflow })
                }
                if (i < labels.size) press(Key.DirectionRight)
            }
            save("hero-$case", string(nova))
        }
    }

    /** Every state of the Store page, with the room the app's top bar leaves it and its own pivot. */
    private fun storeStates(language: String, size: UiSize = UiSize.Medium) {
        // A TV: Compose brings what is focused up to a third of the way down, not just into view.
        org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication().packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, true)
        val console = SampleConsoles[0].name
        var name by mutableStateOf(console)
        var state by mutableStateOf(StoreUiState(replacesPackages = true))
        shoot("store-loading-$language", string(R.string.hbstore_reading)) {
            OrbisLinkTvTheme(size, look) { CompositionLocalProvider(LocalBringIntoViewSpec provides PivotBringIntoView) {
                Box(Modifier.padding(top = 72.dp)) { StoreScreen(name, state, object : StoreEvents {}, onDone = {}) }
            } }
        }
        val cut = mutableListOf<String>()
        fun shot(what: String, title: String, sheet: StoreSheet? = null, contents: StoreContents? = state.contents) {
            // Another app's sheet, or the same step again, opens from the list, as in the app.
            if (sheet != null && state.sheet?.let { it.step::class == sheet.step::class } == true) { state = state.copy(sheet = null); rule.waitForIdle() }
            // A description that is still being read comes under the focus.
            if (sheet?.step == StoreStep.Details) { state = state.copy(contents = contents, sheet = sheet.copy(description = null)); rule.waitForIdle() }
            state = state.copy(contents = contents, sheet = sheet)
            rule.mainClock.advanceTimeBy(500)
            save("store-$what-$language", title)
            val focused = rule.onAllNodes(isFocused()).fetchSemanticsNodes()
            assertTrue("$what: nothing focused", focused.isNotEmpty())
            // Whole in view: grown (a card from its top left), and its ring. In a sheet the control after it too: there is more to choose.
            val bottom = if (sheet != null) 1080f else rule.onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.bottom ?: 1080f
            val next = if (sheet == null) null else rule.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes().dropWhile { it.id != focused[0].id }.getOrNull(1)
            if (maxOf(focused[0].positionInRoot.y + focused[0].size.height * 1.06f + 11, next?.let { it.positionInRoot.y + it.size.height } ?: 0f) > bottom) cut += "$what: ${focused[0].positionInRoot} ${focused[0].size}"
        }
        val silent = StoreException(StoreFailure.PackagesSilent)
        shot("empty", string(R.string.hbstore_empty), contents = ps4Contents(packages = StoreList(emptyList())))
        shot("unreachable", string(R.string.hbstore_unreachable), contents = ps4Contents(packages = failed(StoreFailure.PackagesSilent), catalogue = failed(StoreFailure.CatalogueSilent)))
        shot("list", "Leitor de Exemplo", contents = ps4Contents())
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        shot("chips", "Leitor de Exemplo")
        repeat(9) { press(Key.DirectionRight) }
        shot("chips-end", "Leitor de Exemplo")
        while (focusedText()?.contains("de Exemplo") != true) press(Key.DirectionDown) // past the filters' second line
        state = state.copy(error = StoreException(StoreFailure.ConsoleLost))
        shot("not-read-again", string(R.string.hbstore_not_read_again))
        state = state.copy(error = null)
        val tight = size == UiSize.Large
        for (silent in listOf(StoreFailure.NoInstallerPs4, StoreFailure.NoInstallerPs5, StoreFailure.NexhenSilent, StoreFailure.OnionhenSilent, StoreFailure.OnionhenPage, StoreFailure.RpiClosed, StoreFailure.DpiOff, StoreFailure.ProsperoSilent)) {
            state = state.copy(silent = silent)
            shot("silent-${silent.name.lowercase()}", if (tight) string(R.string.hbstore_silent_brief) else string(silent.message), contents = ps4Contents())
        }
        state = state.copy(silent = StoreFailure.NoInstallerPs4)
        shot("silent-offline", if (tight) string(R.string.hbstore_silent_brief) else string(StoreFailure.NoInstallerPs4.message), contents = ps4Contents(packages = StoreList(ExamplePackages, offline = true, error = silent, keptAt = 1_765_000_000_000)))
        shot("silent-details", string(R.string.hbstore_install), StoreSheet(ps4Contents().rows[2], description = ps4Contents().rows[2].description))
        state = state.copy(silent = null)
        shot("offline", "PKG-Zone", contents = ps4Contents(packages = StoreList(ExamplePackages, offline = true, error = silent, keptAt = 1_765_000_000_000)))
        val app = ps4Contents().rows[0]
        val long = ps4Contents().rows[2]
        val source = app.sources[0]
        val running = StoreJob.Running(SampleConsoles[0], app.name, StoreStep.Stage.Sending, 12_897_485, 27_262_976, 3_355_443)
        shot("details", string(R.string.hbstore_update), StoreSheet(app, description = app.description), contents = ps4Contents())
        shot("details-long", string(R.string.hbstore_install), StoreSheet(long, description = long.description))
        shot("details-installed", string(R.string.hbstore_tag_installed) + " · 0.9", StoreSheet(ps4Contents().rows[1], description = ""))
        val row = { installed: Installed, onItsWay: Boolean -> storeRows(emptyList(), ExamplePackages.take(1), installed, isPs5 = false, onItsWay = { onItsWay }).single() }
        shot("details-newer-there", string(R.string.hbstore_error_newer_installed, app.name), StoreSheet(row(Installed(packages = mapOf(app.titleId to "1.3")), false), description = app.description))
        shot("details-on-its-way", string(R.string.hbstore_on_its_way_explain), StoreSheet(row(Installed(), true), description = app.description))
        shot("details-maybe-installed", string(R.string.hbstore_maybe_installed_explain), StoreSheet(row(Installed(packages = mapOf(app.titleId to "")), false), description = app.description))
        shot("not-known", string(R.string.hbstore_console_unread), contents = ps4Contents(installed = null))
        state = state.copy(elsewhere = StoreJob.Running(SampleConsoles[1], long.name, StoreStep.Stage.Installing))
        shot("not-known-elsewhere", string(R.string.hbstore_console_unread))
        shot("elsewhere", string(R.string.hbstore_elsewhere, long.name, SampleConsoles[1].name), contents = ps4Contents())
        shot("elsewhere-details", string(R.string.hbstore_elsewhere_waits), StoreSheet(app, description = app.description))
        state = state.copy(waits = true)
        shot("waits", string(R.string.hbstore_elsewhere_waits), StoreSheet(app, StoreStep.Working(StoreJob.Running(SampleConsoles[0], app.name))))
        state = state.copy(waits = false)
        state = state.copy(elsewhere = null)
        shot("confirm-install", string(R.string.hbstore_confirm_install, long.name), StoreSheet(long, StoreStep.ConfirmInstall(long.sources[0])))
        shot("confirm-update", string(R.string.hbstore_confirm_replace_explain), StoreSheet(app, StoreStep.ConfirmInstall(source)))
        shot("progress", string(R.string.hbstore_stage_sending), StoreSheet(app, StoreStep.Working(running)))
        shot("confirm-stop", string(R.string.hbstore_keep_installing), StoreSheet(app, StoreStep.ConfirmStop(running)))
        shot("progress-told", string(R.string.activity_cannot_know_others), StoreSheet(app, StoreStep.Working(running.copy(told = Told(unknown = true, newer = true, sending = "phone-tv")))))
        val theirs = ActivityJob("8f2b7d1e5a904c63", "store_app", "phone-tv", "sending", app.name, app.titleId, percent = 42)
        val same = StoreJob.Asks(SampleConsoles[0], app.name, StoreStep.Stage.Checking, listOf(OtherJob("3f9a1c07", theirs, noNews = false)), Told(), goOn = { true })
        shot("confirm-other", string(R.string.activity_let_finish), StoreSheet(app, StoreStep.ConfirmOther(same)))
        shot("confirm-other-no-news", string(R.string.consoles_add_cancel), StoreSheet(app, StoreStep.ConfirmOther(same.copy(stage = StoreStep.Stage.Removing, others = same.others.map { it.copy(noNews = true) }))))
        val wordy = theirs.copy(title = "Um nome muito comprido ".repeat(6))
        shot("confirm-other-most", string(R.string.activity_let_finish), StoreSheet(app, StoreStep.ConfirmOther(same.copy(others = listOf(OtherJob("3f9a1c07", wordy, false), OtherJob("3f9a1c08", wordy, true)), told = Told(unknown = true, newer = true)))))
        // Its sheet closed, over a console where another device is at work too.
        state = state.copy(here = running, others = OtherDevices(listOf(OtherDevice("3f9a1c07", ConsoleActivity("c41b09e2", 1, 0, listOf(theirs.copy(title = long.name)), emptyList()), noNews = false)), unknown = false, newer = false))
        shot("job-closed", string(R.string.hbstore_stage_sending), contents = ps4Contents())
        while (focusedText()?.contains(string(R.string.hbstore_stage_sending)) != true) press(Key.DirectionUp)
        shot("job-closed-focused", string(R.string.hbstore_stage_sending))
        while (focusedText()?.contains("de Exemplo,") != true) press(Key.DirectionDown)
        state = state.copy(waits = true, elsewhere = StoreJob.Running(SampleConsoles[1], long.name, StoreStep.Stage.Installing))
        shot("job-waits", string(R.string.hbstore_job_waits))
        state = state.copy(here = null, waits = false, elsewhere = null)
        shot("others", string(R.string.activity_op_store).drop(1))
        val short = name
        name = "PlayStation 5 da sala de estar (192.0.2.20)"
        shot("others-long-name", string(R.string.activity_op_store).drop(1))
        name = short
        state = state.copy(others = null)
        shot("done", string(R.string.hbstore_installed), StoreSheet(app, StoreStep.Done(app.name, StoreOutcome(R.string.hbstore_installed))))
        shot("error", "MD5", StoreSheet(app, StoreStep.Failed(app.name, StoreException(StoreFailure.PackageHash), canRetry = true)))
        shot("no-installer", "Remote Package Installer", StoreSheet(app, StoreStep.Failed(app.name, StoreException(StoreFailure.RpiClosed), canRetry = true)))
        shot("tool-no-folder", string(R.string.hbstore_error_tool_no_folder), StoreSheet(step = StoreStep.Failed("etaHEN", StoreException(StoreFailure.ToolNoFolder), canRetry = true)))
        shot("error-old-removed", string(R.string.hbstore_old_removed), StoreSheet(app, StoreStep.Failed(app.name, StoreException(StoreFailure.NoSpace, oldRemoved = true), canRetry = true)))
        // A PS5: both stores, an app folder that can be removed, and the official tools of a test build.
        name = SampleConsoles[1].name
        state = StoreUiState(isPs5 = true, toolFolder = "/data/etaHEN/payloads", tools = OfficialTool.entries, toolPictures = listOf(OfficialTool.TitanCore, OfficialTool.NexHen).associateWith { drawnTrophyPicture(TrophyArt(it.label, 1))!! })
        shot("ps5-list", "Loja de Exemplo", contents = ps5Contents())
        val kept = ps5Contents(
            StoreList(ps5Contents().packages.apps, offline = true, error = silent, keptAt = 1_765_000_000_000),
            StoreList(ps5Contents().catalogue.apps, offline = true, error = StoreException(StoreFailure.CatalogueSilent), keptAt = 1_765_000_000_000),
        )
        shot("ps5-both-kept", "PKG-Zone", contents = kept)
        state = state.copy(error = StoreException(StoreFailure.ConsoleLost))
        shot("ps5-both-kept-not-read-again", string(R.string.hbstore_neither_read_again, "prosperostore.net, PKG-Zone"))
        shot("ps5-one-silent-not-read-again", string(R.string.hbstore_neither_read_again, "prosperostore.net"), contents = ps5Contents(catalogue = failed(StoreFailure.CatalogueSilent)))
        state = state.copy(error = null)
        // Both stores with something to say, the console read.
        fun keptPackages(why: StoreFailure) = StoreList(ps5Contents().packages.apps, offline = true, error = StoreException(why), keptAt = 1_765_000_000_000)
        shot("ps5-kept-refused-and-refused", "prosperostore.net", contents = ps5Contents(keptPackages(StoreFailure.PackagesHash), failed(StoreFailure.CatalogueSignature)))
        shot("ps5-both-kept-refused", "prosperostore.net", contents = ps5Contents(keptPackages(StoreFailure.PackagesHash), kept.catalogue.copy(error = StoreException(StoreFailure.CatalogueSignature))))
        shot("ps5-kept-and-unreadable", "prosperostore.net", contents = ps5Contents(keptPackages(StoreFailure.PackagesSilent), failed(StoreFailure.CatalogueUnreadable)))
        state = state.copy(reading = true)
        shot("ps5-unreadable-reading", string(R.string.hbstore_reading), contents = ps5Contents(catalogue = failed(StoreFailure.CatalogueUnreadable)))
        state = state.copy(reading = false)
        shot("ps5-one-unreadable", "prosperostore.net")
        shot("ps5-one-refused", string(R.string.hbstore_source_refused, "prosperostore.net"), contents = ps5Contents(catalogue = failed(StoreFailure.CatalogueSignature)))
        shot("ps5-one-silent", string(R.string.hbstore_source_silent, "prosperostore.net"), contents = ps5Contents(catalogue = failed(StoreFailure.CatalogueSilent)))
        state = state.copy(elsewhere = StoreJob.Running(SampleConsoles[0], long.name, StoreStep.Stage.Installing))
        shot("ps5-elsewhere-refused", "prosperostore.net", contents = ps5Contents(catalogue = failed(StoreFailure.CatalogueSignature)))
        shot("ps5-elsewhere-both-kept", "PKG-Zone", contents = kept)
        shot("ps5-elsewhere-kept", console, contents = kept.copy(catalogue = ps5Contents().catalogue))
        state = state.copy(elsewhere = null, contents = ps5Contents(catalogue = failed(StoreFailure.CatalogueSilent)))
        repeat(2) { if (rule.onAllNodesWithText("TITAN-CORE", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) press(Key.DirectionDown) }
        shot("ps5-tools", "TITAN-CORE")
        val folder = ps5Contents().rows.first { it.titleId == "PPSA99999" }
        val coming = ps5Contents().rows.first { it.titleId == "PPSA99997" }
        shot("ps5-details", string(R.string.hbstore_remove), StoreSheet(folder, description = "A made-up app folder."), ps5Contents())
        val half = storeRows(ExampleFolders, emptyList(), Installed(folders = mapOf(folder.titleId to "01.000.001"), cutUpdates = setOf(folder.titleId)), isPs5 = true).first { it.titleId == folder.titleId }
        shot("ps5-details-update-cut", string(R.string.hbstore_error_update_cut, folder.name, "/data/orbislink/previous"), StoreSheet(half, description = "A made-up app folder."))
        val there = storeRows(ExampleFolders, emptyList(), Installed(folders = mapOf(folder.titleId to "01.000.001")), isPs5 = true).first { it.titleId == folder.titleId }
        shot("ps5-details-repair", string(R.string.hbstore_repair), StoreSheet(there, description = "A made-up app folder."))
        repeat(2) { press(Key.DirectionUp) }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText(string(R.string.hbstore_repair)).assertIsFocused()
        save("store-ps5-details-repair-focused-$language", folder.name)
        val looking = StoreJob.Running(SampleConsoles[1], folder.name, StoreStep.Stage.Looking)
        shot("ps5-repair-looking", string(R.string.hbstore_stage_looking), StoreSheet(there, StoreStep.Working(looking)))
        shot("ps5-repair-stop", string(R.string.hbstore_keep_repairing), StoreSheet(there, StoreStep.ConfirmStop(looking)))
        shot("ps5-repair-nothing", string(R.string.hbstore_repair_nothing, folder.name), StoreSheet(there, StoreStep.Done(folder.name, StoreOutcome(R.string.hbstore_repair_nothing))))
        shot("ps5-repair-permissions", string(R.string.hbstore_repair_permissions, folder.name), StoreSheet(there, StoreStep.Done(folder.name, StoreOutcome(R.string.hbstore_repair_permissions))))
        shot("ps5-repair-closed", "CHMOD", StoreSheet(there, StoreStep.Done(folder.name, StoreOutcome(R.string.hbstore_installed_app_closed))))
        shot("ps5-repaired", string(R.string.hbstore_repaired, folder.name), StoreSheet(there, StoreStep.Done(folder.name, StoreOutcome(R.string.hbstore_repaired, copies = listOf("PPSA99999-1")))))
        shot("ps5-repair-other-version", string(R.string.hbstore_error_not_same_version, folder.name), StoreSheet(there, StoreStep.Failed(folder.name, StoreException(StoreFailure.NotSameVersion), canRetry = true)))
        shot("ps5-app-not-whole", string(R.string.hbstore_error_app_not_whole, folder.name), StoreSheet(there, StoreStep.Failed(folder.name, StoreException(StoreFailure.AppNotWhole), canRetry = false)))
        shot("ps5-details-soon", string(R.string.hbstore_note_soon), StoreSheet(coming, description = ""))
        val shared = folder.copy(sources = folder.sources.map { it.copy(folder = it.folder!!.copy(sharesId = true)) })
        shot("ps5-confirm-shared-id", string(R.string.hbstore_confirm_shared_id, "PPSA99999"), StoreSheet(shared, StoreStep.ConfirmInstall(shared.sources[0])))
        shot("ps5-confirm-update", string(R.string.hbstore_confirm_close_first), StoreSheet(folder, StoreStep.ConfirmInstall(folder.sources[0])))
        shot("ps5-confirm-remove", "/data/orbislink/removed", StoreSheet(folder, StoreStep.ConfirmRemove))
        shot("ps5-removing", string(R.string.hbstore_stage_removing), StoreSheet(folder, StoreStep.Working(StoreJob.Running(SampleConsoles[1], folder.name, StoreStep.Stage.Removing))))
        shot("ps5-removed", "/data/orbislink/removed", StoreSheet(folder, StoreStep.Done(folder.name, StoreOutcome(R.string.hbstore_removed_app, "/data/orbislink/removed/PPSA99999"))))
        shot("ps5-done-files-left", "save.dat", StoreSheet(folder, StoreStep.Done(folder.name, StoreOutcome(R.string.hbstore_installed_app, left = listOf("/data/orbislink/previous/PPSA99999/save.dat", "/data/orbislink/previous/PPSA99999/config")))))
        val most = List(3) { "/data/orbislink/previous/PPSA99999-1/savedata/profile$it/save.dat" }
        shot("ps5-working", string(R.string.hbstore_stage_checking), StoreSheet(folder, StoreStep.Working(StoreJob.Running(SampleConsoles[1], folder.name))))
        shot("ps5-done-longest", "profile2", StoreSheet(folder, StoreStep.Done(folder.name, StoreOutcome(R.string.hbstore_installed_app_closed, left = most))))
        val stop = StoreException(StoreFailure.DeleteUnsure, "/data/orbislink/staging/PPSA99999/savedata/profile1", deleted = true)
        shot("ps5-delete-stopped", string(R.string.hbstore_part_deleted, folder.name), StoreSheet(folder, StoreStep.Failed(folder.name, stop, canRetry = true)))
        shot("ps5-done-copies", "/data/orbislink/previous (PPSA99999-1", StoreSheet(folder, StoreStep.Done(folder.name, StoreOutcome(R.string.hbstore_installed_app, left = listOf("/data/orbislink/previous/PPSA99999-1/save.dat"), copies = List(7) { "PPSA99999-${it + 1}" }))))
        press(Key.DirectionUp)
        rule.mainClock.advanceTimeBy(500)
        save("store-ps5-done-copies-start-$language", folder.name) // not shot(): it would open the sheet again
        shot("ps5-no-installer", "DPI v2", StoreSheet(ps5Contents().rows[0], StoreStep.Failed("Jogo de Exemplo", StoreException(StoreFailure.DpiOff), canRetry = true)))
        val offer = ToolOffer(OfficialTool.TitanCore, "v1.0", "exemplo.elf", "", "", "2026-12-01")
        shot("ps5-tool", string(R.string.hbstore_tool_put_action), StoreSheet(step = StoreStep.ConfirmTool(offer)))
        assertEquals("focused controls past the bottom edge", emptyList<String>(), cut)
    }

    // Receive from PC (experimental, off by default), step 2: the shared-registration warning above Cancel / Save.
    @Test
    fun receiveSaveStepSharedWarning() = shoot("receive-save-step-shared-warning", string(R.string.receive_save_question)) {
        ReceiveTransferScreen(ReceiveState.Confirm("PS5", "Player", "Desk PC", replacesNickname = null, sas = "969 544"), {}, {}, {}, {})
    }
}

private val SampleConsoles = listOf(
    Console("A1B2C3D4E5F6", "Sala PS4", "192.0.2.10", ConsoleState.Ready, isPs5 = false, systemVersion = "09000000"),
    Console("0A1B2C3D4E5F", "Quarto PS5", "192.0.2.24", ConsoleState.Standby, isPs5 = true, systemVersion = "08000000"),
    // A third console: Small fits it and the add card on the first row, Medium and Large move the add card down.
    Console("1A2B3C4D5E6F", "Escritório PS5", "192.0.2.31", ConsoleState.Unknown, isPs5 = true, systemVersion = "08000000"),
)

/**
 * Near-white regions (every channel at least 0xE0) big enough and solid enough to be a control's fill: a focused
 * button, chip or row is white; text, also near-white, is thin strokes and never fills its bounds.
 */
internal fun whiteControls(bitmap: Bitmap): Int {
    val w = bitmap.width
    val h = bitmap.height
    val px = IntArray(w * h).also { bitmap.getPixels(it, 0, w, 0, 0, w, h) }
    val white = BooleanArray(w * h) { px[it].let { c -> (c shr 16 and 255) >= 0xE0 && (c shr 8 and 255) >= 0xE0 && (c and 255) >= 0xE0 } }
    val dp = w / 960f
    val stack = IntArray(w * h)
    var count = 0
    for (start in 0 until w * h) {
        if (!white[start]) continue
        var top = 0
        stack[top++] = start
        white[start] = false
        var n = 0
        var x0 = w; var x1 = 0; var y0 = h; var y1 = 0
        while (top > 0) {
            val i = stack[--top]
            n++
            val x = i % w
            val y = i / w
            x0 = minOf(x0, x); x1 = maxOf(x1, x); y0 = minOf(y0, y); y1 = maxOf(y1, y)
            if (x > 0 && white[i - 1]) { white[i - 1] = false; stack[top++] = i - 1 }
            if (x < w - 1 && white[i + 1]) { white[i + 1] = false; stack[top++] = i + 1 }
            if (y > 0 && white[i - w]) { white[i - w] = false; stack[top++] = i - w }
            if (y < h - 1 && white[i + w]) { white[i + w] = false; stack[top++] = i + w }
        }
        val bw = x1 - x0 + 1
        val bh = y1 - y0 + 1
        if (bw >= 40 * dp && bh >= 18 * dp && n >= 0.8f * bw * bh) count++
    }
    return count
}
