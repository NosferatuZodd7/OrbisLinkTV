// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import android.content.Context
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelState
import io.github.nosferatuzodd7.orbislinktv.ui.nova.AirStops
import io.github.nosferatuzodd7.orbislinktv.ui.nova.Bell
import io.github.nosferatuzodd7.orbislinktv.ui.nova.Cable
import io.github.nosferatuzodd7.orbislinktv.ui.nova.Glint
import io.github.nosferatuzodd7.orbislinktv.ui.nova.SentAir
import io.github.nosferatuzodd7.orbislinktv.ui.nova.WaveAir
import io.github.nosferatuzodd7.orbislinktv.ui.nova.reading
import io.github.nosferatuzodd7.orbislinktv.ui.nova.turn
import io.github.nosferatuzodd7.orbislinktv.ui.nova.Arc
import io.github.nosferatuzodd7.orbislinktv.ui.nova.CableMoves
import io.github.nosferatuzodd7.orbislinktv.ui.nova.GroundDeep
import io.github.nosferatuzodd7.orbislinktv.ui.nova.GroundDepth
import io.github.nosferatuzodd7.orbislinktv.ui.nova.GroundTop
import io.github.nosferatuzodd7.orbislinktv.ui.nova.HorizonPeak
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaEvents
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaExamples
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaScreen
import io.github.nosferatuzodd7.orbislinktv.ui.nova.TextShadeStops
import io.github.nosferatuzodd7.orbislinktv.ui.nova.VEIL
import io.github.nosferatuzodd7.orbislinktv.ui.nova.airAlong
import io.github.nosferatuzodd7.orbislinktv.ui.nova.tint
import org.robolectric.RuntimeEnvironment
import kotlin.math.hypot
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.EndReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionError
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import io.github.nosferatuzodd7.orbislinktv.session.LastSession
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreList
import io.github.nosferatuzodd7.orbislinktv.ui.settings.PsnAccountsError
import io.github.nosferatuzodd7.orbislinktv.ui.settings.PsnAccountsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.settings.PsnAccountsUiState
import io.github.nosferatuzodd7.orbislinktv.ui.settings.SavedPasscode
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreEvents
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreScreen
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreSheet
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreUiState
import io.github.nosferatuzodd7.orbislinktv.ui.store.examplePackage
import io.github.nosferatuzodd7.orbislinktv.ui.store.ps5Contents
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopInset
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Appearance
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Backdrop
import io.github.nosferatuzodd7.orbislinktv.ui.theme.DangerText
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusShown
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Intensity
import io.github.nosferatuzodd7.orbislinktv.ui.theme.LitBy
import io.github.nosferatuzodd7.orbislinktv.ui.theme.dotStamps
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbitPalette
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PremiereColors
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Underlay
import io.github.nosferatuzodd7.orbislinktv.ui.theme.orbitVeil
import io.github.nosferatuzodd7.orbislinktv.ui.theme.overscanPadding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Every text of the Consoles screen, in each of its states, against the brightest its backdrop can be under it: the
 * fixtures (scripts/make-contrast-fixtures.py) hold each screen cell's brightest value over all of Orbit's frames, or
 * the Aurora and Gradient formulas at High over every accent, with the baked scrims composited. The Orbit veil is the
 * app's own, at its thinnest (High). A resting control's fill and a panel are composited under their text
 * ([Underlay]); a focused control is black on white, and a tile's text is over its own art ([OverArt]): neither is
 * checked there. The red actions are, on every page that has one, at rest and focused. At least 4.5:1, and 7:1 up to
 * 20 sp.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ContrastTest {
    @get:Rule val rule = createComposeRule()

    private class Scene(val name: String, val size: UiSize = UiSize.Medium, val content: @Composable () -> Unit)

    private val events = object : ConsolesEvents {}
    private val unknown = Ps5.copy(id = "1A2B3C4D5E6F", name = "Office PS5", address = "192.0.2.40", state = ConsoleState.Unknown)
    private val consoles = listOf(Ps5, Ps4, unknown)
    private val registered = setOf(Ps5.id, Ps4.id)
    // The meta line's unlock label and the tiles' badges: unlocked, Remote Play only, not told yet.
    private val unlocks = mapOf(Ps5.id to Unlock.Hen("GoldHEN", "2.4b18"), Ps4.id to Unlock.RemotePlayOnly)
    private val long = Ps5.copy(name = "Consola da sala de estar ao pé da janela grande")
    private val played = { id: String -> if (id == Ps5.id) LastSession(System.currentTimeMillis() - 86_400_000, 4_320_000, 1080, 60) else null }

    private fun screen(state: ConsolesUiState, launching: Launching? = null, noController: Boolean = false) =
        Scene("") { ConsolesScreen(state.copy(unlocks = unlocks), events, lastSession = played, launching = launching, noController = noController) }

    private fun store(selected: SelectedConsole, size: UiSize = UiSize.Medium, more: ((Console) -> Unit)? = {}) = Scene("", size) {
        ConsolesScreen(ConsolesUiState(consoles, registeredIds = registered, selected = selected, unlocks = unlocks, trophies = setOf(Ps5.id)), events, lastSession = played, onOpenNova = more, onOpenStore = {}, onOpenTrophies = more)
    }

    private val scenes = listOf(
        "ready" to screen(ConsolesUiState(consoles, registeredIds = registered, selected = SelectedConsole(Ps5.id))),
        "standby" to screen(ConsolesUiState(consoles, registeredIds = registered, selected = SelectedConsole(Ps4.id, wakeSent = true))),
        "error" to screen(ConsolesUiState(consoles, registeredIds = registered, selected = SelectedConsole(Ps4.id, error = ConsolesError.NoAnswer))),
        "unregistered" to screen(ConsolesUiState(consoles, selected = SelectedConsole(unknown.id))),
        "searching" to screen(ConsolesUiState(isSearching = true)),
        "empty" to screen(ConsolesUiState()),
        "search failed" to screen(ConsolesUiState(searchError = ConsolesError.DiscoveryFailed)),
        "store unreadable" to screen(ConsolesUiState(consoles, registeredIds = registered, selected = SelectedConsole(Ps5.id), storeError = ConsolesError.StoreUnreadable)),
        "connecting" to screen(ConsolesUiState(consoles, registeredIds = registered, selected = SelectedConsole(Ps5.id)), Launching(Ps5.id)),
        "ended in use" to screen(ConsolesUiState(consoles, registeredIds = registered, selected = SelectedConsole(Ps5.id, ended = SessionState.Failed(Ps5, SessionError.InUse)))),
        "no controller" to screen(ConsolesUiState(consoles, registeredIds = registered, selected = SelectedConsole(Ps5.id)), Launching(Ps5.id), noController = true),
        "ended console" to screen(ConsolesUiState(consoles, registeredIds = registered, selected = SelectedConsole(Ps5.id, ended = SessionState.Disconnected(Ps5, EndReason.ConsoleShutDown)))),
        // The Store and Trophies past the text column, where the left scrim fades; the message of a Store that closed.
        "six actions" to store(SelectedConsole(Ps5.id)),
        "six actions large" to store(SelectedConsole(Ps5.id), UiSize.Large),
        "store" to store(SelectedConsole(Ps5.id), more = null),
        "store large" to store(SelectedConsole(Ps5.id), UiSize.Large, more = null),
        "store closed" to store(SelectedConsole(Ps5.id, closed = R.string.hbstore_lost_unlock)),
        "store closed large" to store(SelectedConsole(Ps5.id, closed = R.string.hbstore_lost_unlock), UiSize.Large),
        "sheet" to Scene("") { Sheet(SelectedConsole(Ps4.id)) },
        "stream settings" to Scene("") { Sheet(SelectedConsole(Ps5.id), Ps5, streamLevel = true) },
        "sheet ready" to Scene("") { Sheet(SelectedConsole(Ps5.id), Ps5) },
        "forget confirm" to Scene("") { Sheet(SelectedConsole(Ps4.id, confirmingForget = true)) },
        "registration" to Scene("") {
            RegistrationPage(unknown, SelectedConsole(unknown.id, error = ConsolesError.WrongPin), emptyList(), remember { FocusRequester() }, remember { FocusRequester() }, events)
        },
        "long name large" to screen(ConsolesUiState(listOf(long, Ps4), registeredIds = setOf(long.id), selected = SelectedConsole(long.id))).let { Scene("", UiSize.Large, it.content) },
        "error large" to screen(ConsolesUiState(consoles, registeredIds = registered, selected = SelectedConsole(Ps4.id, error = ConsolesError.NoAnswer))).let { Scene("", UiSize.Large, it.content) },
        "search failed large" to screen(ConsolesUiState(searchError = ConsolesError.DiscoveryFailed)).let { Scene("", UiSize.Large, it.content) },
    ).map { (name, scene) -> Scene(name, scene.size, scene.content) }

    @Composable
    private fun Sheet(selected: SelectedConsole, console: Console = Ps4, streamLevel: Boolean = false) {
        val state = ConsolesUiState(consoles, registeredIds = registered, selected = selected, accountIds = mapOf(Ps4.id to "AQIDBAUGBwg="), unlocks = unlocks)
        ConsolesScreen(state, events, lastSession = played)
        ConsoleSheet(console, state, remember { BillboardFocus() }, {}, {}, {}, {}, {}, streamLevel = streamLevel)
    }

    private val folderApp = ps5Contents(StoreList(listOf(examplePackage("PPSA99999", "Loja de Exemplo", firmware = "ps5_supported")))).let { contents ->
        fun(step: StoreStep) = StoreUiState(contents, sheet = StoreSheet(contents.rows.single { it.titleId == "PPSA99999" }, step, description = ""))
    }
    private val account = PsnAccount("AQIDBAUGBwg=", "PlayerOne")
    private val passcode = SavedPasscode(Ps5.id, account.accountId, "Quarto PS5")
    private val saved = PsnAccountsUiState(listOf(account), passcodes = listOf(passcode))

    @Composable
    private fun Store(step: StoreStep) = StoreScreen("Quarto PS5", folderApp(step), object : StoreEvents {}, onDone = {})

    /** Everywhere a red "Delete", "Forget", "Remove" or "Stop" is drawn: on a sheet as a line and at its foot, and on the PSN accounts page. */
    private val redActions = listOf<Triple<String, Int, @Composable () -> Unit>>(
        Triple("console sheet", 1) { Sheet(SelectedConsole(Ps4.id)) },
        Triple("console forget", 1) { Sheet(SelectedConsole(Ps4.id, confirmingForget = true)) },
        Triple("store details", 1) { Store(StoreStep.Details) },
        Triple("store remove", 1) { Store(StoreStep.ConfirmRemove) },
        Triple("store stop", 1) { Store(StoreStep.ConfirmStop(StoreJob.Running(Ps4, "Loja de Exemplo", StoreStep.Stage.Installing))) },
        Triple("accounts", 2) { PsnAccountsScreen(saved) },
        Triple("account delete", 1) { PsnAccountsScreen(saved.copy(confirmingDelete = account.accountId)) },
        Triple("accounts reset", 1) { PsnAccountsScreen(PsnAccountsUiState(error = PsnAccountsError.Unreadable, confirmingReset = true)) },
        Triple("passcode forget", 1) { PsnAccountsScreen(saved.copy(confirmingForgetPasscode = passcode)) },
    )

    // At rest over every backdrop, and focused on the white fill: 7:1, at each interface size (it moves them).
    @Test
    fun everyRedActionHoldsItsContrastAtRestAndFocused() {
        var shown by mutableStateOf(redActions.first())
        var size by mutableStateOf(UiSize.Medium)
        rule.setContent {
            OrbisLinkTvTheme(size = size) {
                Surface(colors = SurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = OrbisTheme.colors.text)) {
                    Box(Modifier.fillMaxSize().padding(overscanPadding()).padding(top = 72.dp)) { key(shown, size) { shown.third() } }
                }
            }
        }
        // The pages' veil; the billboard's is thinner, and nothing of a sheet lets it through but its dim.
        val backdrops = listOf(true, false).flatMap { billboard -> listOf("graphite", "indigo").map { fixture(it, orbitVeil(Intensity.High, billboard)) } } +
            listOf(fixture("aurora"), fixture("gradient"), Fixture("solid", null, 0f))
        val failures = mutableListOf<String>()
        for (scene in redActions) for (each in UiSize.entries) {
            shown = scene
            size = each
            rule.mainClock.advanceTimeBy(1_000)
            rule.waitForIdle()
            val billboard = scene.first.startsWith("console")
            val over = backdrops.filterIndexed { i, _ -> i > 3 || (i < 2) == billboard }
            val red = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().filter { style(it)?.color == DangerText }
            assertEquals("${scene.first} at $each: red texts", scene.second, red.size)
            for (id in red.map { it.id }) {
                val node = { rule.onNode(SemanticsMatcher("node $id") { it.id == id }, useUnmergedTree = true).fetchSemanticsNode() }
                over.forEach { check(node(), it)?.takeIf(String::isNotEmpty)?.let { f -> failures += "${scene.first} at $each over ${it.name}: $f" } }
                var control: SemanticsNode = node()
                while (SemanticsActions.RequestFocus !in control.config) control = control.parent!!
                rule.runOnUiThread { control.config[SemanticsActions.RequestFocus].action!!() }
                rule.waitForIdle()
                assertNull("focused, it is not checked as at rest", check(node(), over[0]))
                check(node(), over[0], focusFill = PremiereColors.focus)!!.takeIf(String::isNotEmpty)?.let { failures += "${scene.first} at $each focused: $it" }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun everyTextOnTheConsolesScreenHoldsItsContrastOverEachBackdrop() {
        val billboardVeil = orbitVeil(Intensity.High, billboard = true)
        val backdrops = listOf(
            Backdrop.Orbit to fixture("graphite", billboardVeil),
            Backdrop.Orbit to fixture("indigo", billboardVeil),
            Backdrop.Aurora to fixture("aurora"),
            Backdrop.Gradient to fixture("gradient"),
            Backdrop.Solid to Fixture("solid", null, 0f),
        )
        var scene by mutableStateOf(scenes.first())
        rule.setContent {
            OrbisLinkTvTheme(size = scene.size, appearance = Appearance(backdrop = Backdrop.Orbit, orbit = OrbitPalette.Graphite, intensity = Intensity.High)) {
                // As the app shell: white content on a transparent surface, inside the overscan margins.
                Surface(colors = SurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = OrbisTheme.colors.text)) {
                    CompositionLocalProvider(LocalTopInset provides 72.dp) {
                        Box(Modifier.fillMaxSize().padding(overscanPadding())) { scene.content() }
                    }
                }
            }
        }
        val failures = mutableListOf<String>()
        var checked = 0
        for (each in scenes) {
            scene = each
            rule.mainClock.advanceTimeBy(1_000)
            rule.waitForIdle()
            val texts = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
            for (node in texts) for ((_, backdrop) in backdrops) {
                val result = check(node, backdrop) ?: continue
                checked++
                if (result.isNotEmpty()) failures += "${each.name} over ${backdrop.name}: $result"
            }
        }
        assertTrue("nothing was checked", checked > 100)
        assertTrue(failures.distinct().joinToString("\n"), failures.isEmpty())
    }

    // The NOVA page over the same veil, in every state: the bright right of the picture is behind its steps and the TV's
    // name, and the cable's glow over it. ScreenshotTest checks the same with real fonts, in both languages.
    @Test
    fun everyTextOnTheNovaPageHoldsItsContrastWithTheCablesGlow() {
        var state by mutableStateOf(NovaExamples.connected)
        var size by mutableStateOf(UiSize.Medium)
        rule.setContent {
            OrbisLinkTvTheme(size = size) {
                Surface(colors = SurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = OrbisTheme.colors.text)) {
                    Box(Modifier.fillMaxSize().padding(overscanPadding())) { key(state, size) { NovaScreen(NovaExamples.ps4, state, object : NovaEvents {}, onDone = {}) } }
                }
            }
        }
        val failures = mutableListOf<String>()
        for (each in UiSize.entries) for ((name, next) in NovaExamples.pages.map { it.first to it.second }) {
            size = each
            state = next
            rule.mainClock.advanceTimeBy(300)
            rule.waitForIdle()
            failures += rule.novaContrast(RuntimeEnvironment.getApplication(), each, next.panel.state, real = false).map { "$name at $each $it" }
        }
        assertTrue(failures.distinct().joinToString("\n"), failures.isEmpty())
    }
}

internal class Fixture(val name: String, val pixels: IntArray?, val veil: Float)

internal fun fixture(name: String, veil: Float = 0f): Fixture {
    val image = ImageIO.read(checkNotNull(ContrastTest::class.java.getResourceAsStream("/contrast/$name.png")) { "missing fixture $name" })
    check(image.width == W && image.height == H)
    return Fixture(name, image.getRGB(0, 0, W, H, null, 0, W), veil)
}

private fun style(node: SemanticsNode): TextStyle? {
    val results = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
    return results.firstOrNull()?.layoutInput?.style
}

/** Null when the node is not checked (off screen, or in a focused control unless [focusFill] is what that is filled with); else "" or what failed. */
internal fun check(node: SemanticsNode, backdrop: Fixture, focusFill: Color? = null, page: NovaLight? = null, passing: Boolean = false): String? {
    val layers = mutableListOf<Color>()
    var parent: SemanticsNode? = node
    val chain = mutableListOf<SemanticsNode>()
    while (parent != null) { chain += parent; parent = parent.parent }
    for (each in chain.asReversed()) {
        if (each.config.getOrNull(OverArt) == true) return null
        if (each.config.getOrNull(FocusShown) == true) layers += focusFill ?: return null
        else each.config.getOrNull(Underlay)?.let(layers::addAll)
    }
    val style = style(node) ?: return null
    val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString().orEmpty()
    if (text.isBlank()) return null
    val bounds = node.boundsInRoot
    val cell = chain.last().size.width / W.toFloat()
    val x0 = max(0, (bounds.left / cell).toInt())
    val y0 = max(0, (bounds.top / cell).toInt())
    val x1 = min(W - 1, (((page?.right(node, text, style) ?: bounds.right) - 1) / cell).toInt())
    val y1 = min(H - 1, ((bounds.bottom - 1) / cell).toInt())
    if (x1 < x0 || y1 < y0) return null
    val need = if (style.fontSize.value <= 20f && !passing) 7.0 else 4.5 // a light goes by in a moment
    // A name in dots: what a letter's stroke gives on the whole, dark between the dots, in the weakest light and at the
    // weakest size of a dot (3 px at 720p to 12 at 4K).
    val dots = if (LitBy in node.config) ConsoleState.entries.minOf { it.light() }.let { light ->
        (3..12).map { pitch -> dotStamps(pitch)[(light * 32).roundToInt()].map { Color(0xFFF4F3F0).copy(alpha = it / 255f * light) } }.minBy { stroke -> stroke.map { luminance(over(listOf(0f, 0f, 0f), it)) }.average() }
    } else null
    var worst = Double.MAX_VALUE
    for (y in y0..y1) for (x in x0..x1) {
        var bg = backdrop.pixels?.get(y * W + x)?.let { rgb(it).map { c -> c * (1 - backdrop.veil) } } ?: listOf(0f, 0f, 0f)
        if (page != null) for (layer in page.at((x + 0.5f) * cell, (y + 0.5f) * cell, passing)) bg = over(bg, layer)
        for (layer in layers) bg = over(bg, layer)
        val fg = dots?.map { luminance(over(bg, it)) }?.average() ?: luminance(over(bg, style.color))
        worst = min(worst, contrast(fg, luminance(bg)))
    }
    return if (worst >= need) "" else "\"$text\" ${"%.2f".format(worst)}:1 < $need:1 (${style.fontSize})"
}

private fun rgb(argb: Int) = listOf((argb shr 16 and 255).toFloat(), (argb shr 8 and 255).toFloat(), (argb and 255).toFloat())

// Blending as the screen does it: in sRGB values, 0–255.
private fun over(bg: List<Float>, color: Color) = listOf(color.red, color.green, color.blue).mapIndexed { i, c -> bg[i] * (1 - color.alpha) + c * 255 * color.alpha }

private fun luminance(c: List<Float>): Double {
    fun lin(v: Float) = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
    return 0.2126 * lin(c[0]) + 0.7152 * lin(c[1]) + 0.0722 * lin(c[2])
}

private fun contrast(a: Double, b: Double) = (max(a, b) + 0.05) / (min(a, b) + 0.05)

/**
 * What the NOVA page paints itself under its text, on the screen as it is now: its veil and the shade at the left, the
 * dark under the cable's line, and the glow, at the console's end and all along.
 */
internal class NovaLight(rule: SemanticsNodeInteractionsProvider, context: Context, size: UiSize, state: NovaPanelState, private val real: Boolean) {
    private val dp = context.resources.displayMetrics.density
    private val scaled = dp * size.factor
    private val sp = scaled * context.resources.configuration.fontScale
    private val cable = rule.onNode(SemanticsMatcher.keyIsDefined(CableMoves)).fetchSemanticsNode()
    private val width = cable.size.width.toFloat()
    private val peak = cable.positionInRoot.y + HorizonPeak.value * scaled
    private val arc = Arc(width, 28 * scaled)
    private val from = rule.onNode(hasAnyAncestor(SemanticsMatcher.keyIsDefined(CableMoves)) and (hasText("PS4") or hasText("PS5")), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.x + 19 * scaled
    private val along = state.airAlong(from, width - from, width, scaled)

    /** The strongest that the glow of what moves gets, along the cable. */
    private val passing = Cable.entries.filter { it.state == state }.flatMap { listOfNotNull(turn(it)?.first, reading(it).takeIf { _ -> state == NovaPanelState.Connected }) }.flatMap { it.lights }.filter { it.lasts > 0 }
    private fun passing(x: Float) = passing.maxOfOrNull { light ->
        (0..light.lasts step 20).maxOf { t ->
            val (half, most) = if (light.glint == Glint.Sending) SentAir else WaveAir
            light.alpha(t.toFloat()) * most * Bell.between((x - from - (width - 2 * from) * light.place(t.toFloat()).share) / (half.value * scaled))
        }
    } ?: 0f
    private val tint = state.tint(PremiereColors)

    /** Without real fonts a text is a pixel a letter wide: about what it takes then, as far as the margin. */
    fun right(node: SemanticsNode, text: String, style: TextStyle) =
        if (real) node.boundsInRoot.right else min(node.boundsInRoot.left + text.length * style.fontSize.value * sp * 0.55f, width - 48 * dp)

    fun at(x: Float, y: Float, moving: Boolean): List<Color> = listOfNotNull(
        Color.Black.copy(alpha = VEIL),
        Color.Black.copy(alpha = TextShadeStops.map { it.first to it.second.alpha }.between(x / width)),
        if (y > peak + arc.drop(x)) lerp(GroundTop, GroundDeep, ((y - peak) / (GroundDepth.value * scaled)).coerceIn(0f, 1f)) else Color.Transparent,
        tint.copy(alpha = air(x, y) * along.between(x)),
        if (moving) tint.copy(alpha = air(x, y) * passing(x)) else null,
    )

    private fun air(x: Float, y: Float) = AirStops.between((hypot(x - width / 2, y - peak - arc.radius) - arc.radius) / scaled)

    private fun List<Pair<Float, Float>>.between(at: Float): Float {
        val next = indexOfFirst { it.first >= at }
        if (next <= 0) return if (next == 0) first().second else last().second
        val (a, b) = this[next - 1] to this[next]
        return a.second + (b.second - a.second) * (at - a.first) / (b.first - a.first)
    }
}

/** Every text of the NOVA page now on the screen, over the brightest of each backdrop, its own light included. */
internal fun SemanticsNodeInteractionsProvider.novaContrast(context: Context, size: UiSize, state: NovaPanelState, real: Boolean): List<String> {
    val light = NovaLight(this, context, size, state, real)
    val texts = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
    val results = novaBackdrops.flatMap { over -> texts.flatMap { node -> listOf(false, true).mapNotNull { check(node, over, page = light, passing = it)?.let { failed -> failed to over.name } } } }
    check(results.size > 10) { "nothing was checked" }
    return results.filter { it.first.isNotEmpty() }.map { (failed, name) -> "over $name: $failed" }
}

private val novaBackdrops by lazy {
    listOf("graphite", "indigo").map { fixture(it, orbitVeil(Intensity.High, billboard = true)) } + fixture("aurora") + fixture("gradient")
}

private const val W = 240
private const val H = 135
