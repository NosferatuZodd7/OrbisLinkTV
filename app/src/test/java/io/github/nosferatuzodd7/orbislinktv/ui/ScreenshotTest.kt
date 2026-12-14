// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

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
import androidx.compose.ui.graphics.Brush
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.tv.material3.SurfaceDefaults
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadItem
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.Activator
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.AutoStart
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadOutcome
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsState
import io.github.nosferatuzodd7.orbislinktv.transfer.ReceiveState
import io.github.nosferatuzodd7.orbislinktv.transfer.ReceiveTransferScreen
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.PayloadsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Accent
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Appearance
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Backdrop
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbitPalette
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.ambientBackground
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbitBackground
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Scrims
import io.github.nosferatuzodd7.orbislinktv.ui.theme.overscanPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import io.github.nosferatuzodd7.orbislinktv.nova.NovaState
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaEventLine
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaScreen
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaStatus
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaStep
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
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

    private fun shoot(name: String, content: @Composable () -> Unit) {
        rule.setContent {
            OrbisLinkTvTheme {
                Surface(Modifier.fillMaxSize().ambientBackground(OrbisTheme.colors, OrbisTheme.appearance), colors = SurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = OrbisTheme.colors.text)) {
                    // The backdrop as the app draws it (Orbit's still: no video decoder on the JVM) under the screen.
                    if (OrbisTheme.appearance.backdrop == Backdrop.Orbit) OrbitBackground(OrbisTheme.appearance, videoAllowed = false)
                    Scrims()
                    Box(Modifier.padding(overscanPadding())) { content() }
                }
            }
        }
        save(name)
    }

    private fun save(name: String) {
        rule.waitForIdle()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * The whole app on Consoles, with fictitious consoles, at each interface size: consoles-<size>-<resolution>.png, and
     * consoles-topbar-medium-<resolution>.png with the focus on the top bar. docs/screenshots keeps the 1080p ones only.
     */
    @OptIn(ExperimentalTestApi::class)
    private fun consoles(resolution: String) {
        val repository = FakeRemotePlayRepository(Result.success(SampleConsoles)).apply { registered += SampleConsoles[0].id }
        val previous = remotePlayRepositoryFactory
        remotePlayRepositoryFactory = { repository }
        try {
            var size by mutableStateOf(UiSize.Medium)
            var look by mutableStateOf(Appearance())
            rule.setContent { OrbisLinkTvTheme(size, look) { OrbisLinkTvApp(uiSize = size, appearance = look) } }
            rule.waitUntil(5_000) { rule.onAllNodesWithText(SampleConsoles[0].name).fetchSemanticsNodes().isNotEmpty() }
            // From the top bar into the screen; a key press also leaves touch mode, as a remote does, so the focus shows.
            rule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
            repeat(2) { if (rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString()?.contains(SampleConsoles[0].name) != true) rule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) } }
            for (each in UiSize.entries) {
                size = each
                save("consoles-${each.name.lowercase()}-$resolution")
            }
            size = UiSize.Medium
            // Two other looks from Settings > Appearance: another accent on the diagonal wash, and one on plain night.
            look = Appearance(Accent.Nova, Backdrop.Gradient)
            save("consoles-nova-gradient-medium-$resolution")
            look = Appearance(Accent.Orbis, Backdrop.Solid)
            save("consoles-orbis-solid-medium-$resolution")
            // Orbit in each palette: the first frame here (no video decoder on the JVM), under the veil.
            for (palette in OrbitPalette.entries) {
                look = Appearance(backdrop = Backdrop.Orbit, orbit = palette)
                save("consoles-orbit-${palette.name.lowercase()}-medium-$resolution")
            }
            look = Appearance()
            repeat(3) { rule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) } } // up onto the top bar
            rule.waitForIdle()
            save("consoles-topbar-medium-$resolution")
        } finally {
            remotePlayRepositoryFactory = previous
        }
    }

    /**
     * About in the whole app, at each interface size: about-<size>-<resolution>.png at the top with the focus on its
     * first button, about-channel-medium-<resolution>.png with it on the channel tag, about-credits-<size>-<resolution>.png
     * scrolled to the first credit card, and the foot of the page.
     */
    @OptIn(ExperimentalTestApi::class)
    private fun about(resolution: String) {
        var size by mutableStateOf(UiSize.Medium)
        rule.setContent { OrbisLinkTvTheme(size) { OrbisLinkTvApp(uiSize = size) } }
        val press = { key: Key -> rule.onNode(isFocused()).performKeyInput { pressKey(key) }; rule.waitForIdle() }
        val focused = { rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString() }
        // Along the top bar to About, then down into it: the focus lands on its first button.
        listOf(Key.DirectionRight, Key.DirectionRight, Key.DirectionDown).forEach(press)
        for (each in UiSize.entries) {
            size = each
            save("about-${each.name.lowercase()}-$resolution")
        }
        size = UiSize.Medium
        press(Key.DirectionUp) // the channel tag, a toggle, with its focus border
        save("about-channel-medium-$resolution")
        press(Key.DirectionDown)
        for (each in UiSize.entries) {
            size = each
            press(Key.DirectionUp) // back to the buttons; then down to the first card, which scrolls it into view
            repeat(8) { if (focused()?.startsWith("chiaki-ng") != true) press(Key.DirectionDown) }
            save("about-credits-${each.name.lowercase()}-$resolution")
        }
        size = UiSize.Medium
        repeat(12) { press(Key.DirectionDown) }
        save("about-footer-medium-$resolution")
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
            rule.waitUntil(5_000) { rule.onAllNodesWithText(SampleConsoles[1].name).fetchSemanticsNodes().isNotEmpty() }
            val press = { key: Key -> rule.onNode(isFocused()).performKeyInput { pressKey(key) }; rule.waitForIdle() }
            // From the top bar down to the first console, then the PS5 (unregistered), "Nova conta", a fictitious decimal
            // account id, OK: the PIN step, then two digits.
            press(Key.DirectionDown)
            val first = { rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString()?.contains(SampleConsoles[0].name) == true }
            repeat(2) { if (!first()) press(Key.DirectionDown) }
            listOf(Key.DirectionRight, Key.DirectionCenter, Key.DirectionCenter, Key.Five).forEach(press)
            listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionRight, Key.DirectionRight, Key.DirectionCenter).forEach(press)
            listOf(Key.One, Key.Two).forEach(press)
            for (each in UiSize.entries) {
                size = each
                save("register-pin-${each.name.lowercase()}-$resolution")
            }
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
        // Resume has the focus from the start, but the test's first frame does not draw it; over and back, as a remote would.
        listOf(Key.DirectionRight, Key.DirectionLeft).forEach { key -> rule.onNode(isFocused()).performKeyInput { pressKey(key) }; rule.waitForIdle() }
        for (each in UiSize.entries) {
            size = each
            save("stream-menu-${each.name.lowercase()}-$resolution")
        }
        pin = true
        for (each in UiSize.entries) {
            size = each
            save("login-pin-${each.name.lowercase()}-$resolution")
        }
    }

    /**
     * Settings scrolled to Appearance, in the whole app, with the focus on the Orbis accent next to the chosen Aurora:
     * settings-appearance-medium-<resolution>.png.
     */
    @OptIn(ExperimentalTestApi::class)
    private fun appearance(resolution: String) {
        rule.setContent { OrbisLinkTvTheme { OrbisLinkTvApp() } }
        val press = { key: Key -> rule.onNode(isFocused()).performKeyInput { pressKey(key) }; rule.waitForIdle() }
        val focused = { rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString() }
        listOf(Key.DirectionRight, Key.DirectionDown).forEach(press)
        // Down lands on the accent nearest the column it comes from, not always the first one.
        val accents = setOf("Aurora", "Orbis", "NOVA", "SDK", "Mono")
        repeat(12) { if (focused() !in accents) press(Key.DirectionDown) }
        repeat(4) { if (focused() != "Aurora") press(Key.DirectionLeft) }
        press(Key.DirectionRight)
        save("settings-appearance-medium-$resolution")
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

    private fun item(name: String, folder: String, port: Int?, description: String = "") = PayloadItem(
        name = name, path = "$folder/$name", folderId = "nexhen-payloads", size = 1, version = "", description = description,
        source = "", port = port, critical = false, bootMechanism = AutoStart.NONE, configPath = "", onBoot = false,
    )

    // nexHEN on a PS4 with GoldHEN's plugins too: grouped by folder, and OK on a card opens its dialog.
    @Test
    fun payloadsDialog() {
        val plugin = item("game_patch.prx", "/data/GoldHEN/plugins", null, "Applies game patches from the console's patch files.")
            .copy(folderId = "goldhen-plugins", bootMechanism = AutoStart.INI, onBoot = true)
        shoot("payloads-grouped") {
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
        save("payloads-dialog")
    }

    @Composable
    private fun Payloads(state: PayloadsState, message: PayloadOutcome? = null) = PayloadsScreen(
        consoleName = "PS5", state = state, pending = null, message = message,
        onExecute = {}, onBoot = { _, _ -> }, onConfirm = {}, onCancel = {}, onRefresh = {}, onDone = {},
    )

    // nexHEN on a PS5: the ELF goes to 9021, a .bin has no loader (9090 is nexHEN's package server there).
    @Test
    fun payloadsNexhenPs5() = shoot("payloads-nexhen-ps5") {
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
    fun payloadsPortDidNotAnswer() = shoot("payloads-port-did-not-answer") {
        Payloads(
            PayloadsState.Ready(listOf(item("kstuff.elf", "/data/nexHEN/payloads", 9021)), emptyList(), activator = Activator.NEXHEN),
            PayloadOutcome.ExecuteNotSupported("kstuff.elf", 9021),
        )
    }

    // No activator folder at all, nothing found: where the menu looked, and which folders do not exist.
    @Test
    fun payloadsNoFolders() = shoot("payloads-no-folders") {
        val searched = PayloadLayout.folders(PayloadLayout.Kind.PS5).map { it.path }
        Payloads(PayloadsState.Ready(emptyList(), emptyList(), searched, searched))
    }

    @Test
    fun payloadsConsoleDidNotAnswer() = shoot("payloads-console-did-not-answer") { Payloads(PayloadsState.Error) }

    // Settings > Controllers, as a TV with its remote, a second remote and a DualSense shows it: one card each.
    @Test @Config(qualifiers = "pt-rPT-w960dp-h540dp-land-television-xhdpi")
    fun controllersMedium1080p() = shoot("controllers-medium-1080p") {
        val sticks = listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ, MotionEvent.AXIS_RX, MotionEvent.AXIS_RY)
            .associateWith { AxisRange(-1f, 1f) }
        val pads = listOf(
            GamepadInfo(1, "virtual-search", ControllerProfile.detect(0x18D1, 0x0100), emptyMap(), hasRumble = false),
            GamepadInfo(2, "Xiaomi RC Consumer Control", ControllerProfile.detect(0x2717, 0x32B9), emptyMap(), hasRumble = false),
            GamepadInfo(3, "DualSense Wireless Controller", ControllerProfile.detect(0x054C, 0x0CE6), sticks, hasRumble = false, guessGeneric = true),
        )
        ControllersScreen(pads, mapOf(3 to ButtonLayout.Generic), onDone = {})
    }

    // NOVA (experimental, -dev.N only), logged in: what the Bridge reports and the latest events, focus on Refresh.
    @Test
    fun novaStatus() = shoot("nova-status") {
        val status = NovaStatus("11.00", "ps4", "1.2.3", "NOVA 0.1.1", "ok", 5_400_000, 2)
        val events = listOf(
            NovaEventLine("10:16:05", "system.health_changed", ""),
            NovaEventLine("10:15:42", "game.started", "TEST00001"),
            NovaEventLine("10:12:10", "device.connected", ""),
        )
        NovaScreen("Living room PS4", NovaUiState(NovaStep.Ready, status = status, events = events), NovaState.Ready(emptySet(), emptyList()), {}, {}, {}, {}, {})
    }

    // NOVA pairing: the 6-digit code the console shows, typed on the keypad.
    @Test
    fun novaPairCode() = shoot("nova-pair-code") {
        NovaScreen("Living room PS4", NovaUiState(NovaStep.EnterCode), NovaState.Pairing(awaitingCode = true), {}, {}, {}, {}, {})
    }

    // Receive from PC (experimental, off by default), step 2: the shared-registration warning above Cancel / Save.
    @Test
    fun receiveSaveStepSharedWarning() = shoot("receive-save-step-shared-warning") {
        ReceiveTransferScreen(ReceiveState.Confirm("PS5", "Player", "Desk PC", replacesNickname = null, sas = "969 544"), {}, {}, {}, {})
    }
}

private val SampleConsoles = listOf(
    Console("A1B2C3D4E5F6", "Sala PS4", "192.0.2.10", ConsoleState.Ready, isPs5 = false, systemVersion = "09000000"),
    Console("0A1B2C3D4E5F", "Quarto PS5", "192.0.2.24", ConsoleState.Standby, isPs5 = true, systemVersion = "08000000"),
    // A third console: Small fits it and the add card on the first row, Medium and Large move the add card down.
    Console("1A2B3C4D5E6F", "Escritório PS5", "192.0.2.31", ConsoleState.Unknown, isPs5 = true, systemVersion = "08000000"),
)
