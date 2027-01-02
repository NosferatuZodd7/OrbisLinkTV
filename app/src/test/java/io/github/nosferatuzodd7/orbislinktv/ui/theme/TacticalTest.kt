// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import io.github.nosferatuzodd7.orbislinktv.store.ActivityJob
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleActivity
import io.github.nosferatuzodd7.orbislinktv.store.OtherDevice
import io.github.nosferatuzodd7.orbislinktv.store.OtherDevices
import io.github.nosferatuzodd7.orbislinktv.store.OtherJob
import io.github.nosferatuzodd7.orbislinktv.store.Told
import io.github.nosferatuzodd7.orbislinktv.ui.session.StreamMenu
import io.github.nosferatuzodd7.orbislinktv.ui.store.OthersScreen
import io.github.nosferatuzodd7.orbislinktv.ui.store.OthersUiState
import io.github.nosferatuzodd7.orbislinktv.ui.store.SeveralRow
import io.github.nosferatuzodd7.orbislinktv.ui.store.read
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadItem
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.AutoStart
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PendingAction
import io.github.nosferatuzodd7.orbislinktv.store.Leftover
import io.github.nosferatuzodd7.orbislinktv.store.Leftovers
import io.github.nosferatuzodd7.orbislinktv.store.OfficialTool
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.store.ToolOffer
import io.github.nosferatuzodd7.orbislinktv.transfer.ReceiveState
import io.github.nosferatuzodd7.orbislinktv.transfer.ReceiveTransferScreen
import io.github.nosferatuzodd7.orbislinktv.updater.Channel
import io.github.nosferatuzodd7.orbislinktv.ui.about.AboutScreen
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.BillboardFocus
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsoleSheet
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesEvents
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesScreen
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesUiState
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SelectedConsole
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaEvents
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaExamples
import io.github.nosferatuzodd7.orbislinktv.ui.nova.NovaScreen
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.PayloadsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.settings.PsnAccountsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.settings.PsnAccountsUiState
import io.github.nosferatuzodd7.orbislinktv.ui.settings.SettingsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.settings.StorageScreen
import io.github.nosferatuzodd7.orbislinktv.ui.settings.StorageUiState
import io.github.nosferatuzodd7.orbislinktv.ui.settings.UpdatesUiState
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreEvents
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreScreen
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreSheet
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreUiState
import io.github.nosferatuzodd7.orbislinktv.ui.store.ps4Contents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Tactical over the app's screens: no name of a person's or of a file, and no row or label, goes through its capitals, and its caution band is only over a question that changes something, or a warning. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TacticalTest {
    @get:Rule val rule = createComposeRule()

    /** [asks]: whether the band is over it. [open]: pressed first. */
    private class Shown(val name: String, val asks: Boolean = false, val open: String? = null, val content: @Composable () -> Unit)

    private fun string(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private val ps4 = NovaExamples.ps4
    private val ps5 = NovaExamples.ps5
    private val resting = ps4.copy(id = "0A1B2C3D4E62", name = "Cave PS4", state = ConsoleState.Standby)
    private val account = PsnAccount("AQIDBAUGBwg=", "PlayerOne")
    private val app = ps4Contents().rows[0]
    private val job = StoreJob.Running(ps4, app.name, StoreStep.Stage.Sending, 12_897_485, 27_262_976, 3_355_443)
    private val theirs = ActivityJob("8f2b7d1e5a904c63", "store_app", "pc", "sending", app.name, app.titleId, percent = 42)
    private val asks = StoreJob.Asks(ps4, app.name, StoreStep.Stage.Checking, listOf(OtherJob("3f9a1c07", theirs, noNews = false)), Told()) { true }
    private val others = OtherDevices(listOf(OtherDevice("3f9a1c07", ConsoleActivity("c41b09e2", 1, 0, listOf(theirs, theirs.copy(id = "8f2b7d1e5a904c64", op = "install_pkg", title = "example.pkg")), emptyList()), noNews = false)), unknown = false, newer = false)
    /** One of two of the same name, told apart by its address. */
    private val named = ps4.copy(name = "${ps4.name} (${ps4.address})")
    private val several = StoreStep.Several(
        app.name, app.titleId,
        listOf(SeveralRow(named, job = job.copy(console = named)), SeveralRow(ps5, job = job.copy(console = ps5), waits = true), SeveralRow(resting, app, replaces = true)), setOf(resting.id),
    )
    private val left = Leftover(Leftover.Kind.Other, "/data/pkg/example.pkg", "example.pkg", false, 1_000, "")
    private val storage = StorageUiState(listOf(ps4, ps5), left = Leftovers(listOf(left), true))

    private fun payload(name: String, critical: Boolean = false) = PayloadItem(
        name = name, path = "/data/$name", folderId = "data", size = 1, version = "", description = "", source = "", port = 9021,
        critical = critical, bootMechanism = AutoStart.NONE, configPath = "", onBoot = false,
    )
    private val nexhens = payload("kstuff.elf").copy(folderId = "nexhen-payloads")
    private val files = PayloadsState.Ready(listOf(payload("ftpsrv.elf"), payload("loader.bin", critical = true), nexhens), emptyList())

    private fun consoles(selected: SelectedConsole, registered: Set<String> = setOf(ps4.id)) = ConsolesUiState(listOf(ps4, ps5, resting), registeredIds = registered, selected = selected)

    private fun store(step: StoreStep) = @Composable { StoreScreen(ps4.name, StoreUiState(ps4Contents(), sheet = StoreSheet(app, step, ""), replacesPackages = true, toolFolder = "/data"), object : StoreEvents {}, onDone = {}) }

    private fun payloads(pending: PendingAction? = null) = @Composable { PayloadsScreen(ps4.name, files, pending, null, {}, { _, _ -> }, {}, {}, {}, {}) }

    private val shown = listOf(
        Shown("consoles") { ConsolesScreen(consoles(SelectedConsole(ps4.id)), object : ConsolesEvents {}) },
        Shown("forget a console", asks = true) { Sheet(SelectedConsole(ps4.id, confirmingForget = true)) },
        Shown("a console's details") { Sheet(SelectedConsole(ps4.id)) },
        Shown("store") { StoreScreen(ps4.name, StoreUiState(ps4Contents()), object : StoreEvents {}, onDone = {}) },
        Shown("store details", content = store(StoreStep.Details)),
        Shown("store install", asks = true, content = store(StoreStep.ConfirmInstall(app.sources[0]))),
        Shown("store remove", asks = true, content = store(StoreStep.ConfirmRemove)),
        Shown("store tool", asks = true, content = store(StoreStep.ConfirmTool(ToolOffer(OfficialTool.EtaHen, "v1.0", "etaHEN.elf", "", "", "2026-12-01")))),
        Shown("store transfer", content = store(StoreStep.Working(job))),
        Shown("store stop", asks = true, content = store(StoreStep.ConfirmStop(job))),
        Shown("store, a job's line") { StoreScreen(ps4.name, StoreUiState(ps4Contents(), here = job, others = others), object : StoreEvents {}, onDone = {}) },
        Shown("store, several consoles' line") { StoreScreen(ps4.name, StoreUiState(ps4Contents(), several = several.rows.take(2)), object : StoreEvents {}, onDone = {}) },
        Shown("store, another device", asks = true, content = store(StoreStep.ConfirmOther(asks))),
        Shown("several consoles") { StoreScreen(ps4.name, StoreUiState(ps4Contents(), sheet = StoreSheet(app, several, "")), object : StoreEvents {}, onDone = {}) },
        Shown("several consoles, install", asks = true, content = store(several.copy(over = StoreStep.Several.Install))),
        Shown("several consoles, stop", asks = true, content = store(several.copy(over = StoreStep.Several.Stop(named)))),
        Shown("others") { OthersScreen(ps4.name, OthersUiState().read(others), onDone = {}) },
        Shown("one of the others", open = theirs.title) { OthersScreen(ps4.name, OthersUiState().read(others), onDone = {}) },
        Shown("storage, another device", asks = true) { StorageScreen(storage.copy(other = asks)) },
        Shown("payloads", content = payloads()),
        Shown("payload", open = "ftpsrv.elf", content = payloads()),
        Shown("payload that warns", asks = true, open = "loader.bin", content = payloads()),
        Shown("storage") { StorageScreen(storage) },
        Shown("storage question", asks = true) { StorageScreen(storage.copy(asked = left)) },
        Shown("accounts") { PsnAccountsScreen(PsnAccountsUiState(listOf(account))) },
        Shown("account delete") { PsnAccountsScreen(PsnAccountsUiState(listOf(account), confirmingDelete = account.accountId)) },
        Shown("settings", open = string(R.string.settings_appearance)) { SettingsScreen(appearance = Appearance(theme = Theme.Tactical)) },
        Shown("about") { AboutScreen("0.1.0", UpdatesUiState(enabled = true, channel = Channel.BETA), {}, {}, {}, {}) },
        Shown("nova") { NovaScreen(ps4, NovaExamples.connected, object : NovaEvents {}, onDone = {}) },
        Shown("nova, one of two") { NovaScreen(named, NovaExamples.connected, object : NovaEvents {}, onDone = {}) },
        Shown("nova details", open = string(R.string.nova_details)) { NovaScreen(ps4, NovaExamples.connected, object : NovaEvents {}, onDone = {}) },
        Shown("nova to send", asks = true) { NovaScreen(ps4, NovaExamples.confirms, object : NovaEvents {}, onDone = {}) },
        Shown("nova settings question", asks = true) { NovaScreen(ps4, NovaExamples.settingsDiffer, object : NovaEvents {}, onDone = {}) },
        Shown("transfer code") { ReceiveTransferScreen(ReceiveState.EnterCode("123 456", "Office-PC", 3, lastWrong = false), {}, {}, {}, {}) },
    )

    private val rest = Shown("rest mode", asks = true, open = string(R.string.stream_rest)) { StreamMenu(null, emptyList(), muted = false, {}, {}, {}, {}, {}, null, { true }) }

    @Composable
    private fun Sheet(selected: SelectedConsole) {
        val state = consoles(selected)
        ConsolesScreen(state, object : ConsolesEvents {})
        ConsoleSheet(ps4, state, remember { BillboardFocus() }, {}, {}, {}, {}, {})
    }

    /** Everything that is called something on these screens, and the app itself. */
    private val names = listOf(ps4.name, ps5.name, resting.name, "ftpsrv.elf", "loader.bin", "example.pkg", "etaHEN", "etaHEN.elf", "PlayerOne", "Office-PC", "OrbisLink", "PKG-Zone", "prosperostore.net") + ps4Contents().rows.map { it.name }

    /** The navigation, the rows of a list and the labels beside a value or a field: never in capitals either. */
    private val labels = listOf(R.string.settings_ui_size, R.string.session_settings, R.string.sheet_address, R.string.hbstore_size, R.string.nova_choice_space, R.string.nova_choice_notices, R.string.consoles_add_by_address).map(::string)

    private fun each(theme: Theme = Theme.Tactical, shown: List<Shown> = this.shown, check: (Shown) -> Unit) {
        var now by mutableStateOf(shown.first())
        rule.setContent {
            OrbisLinkTvTheme(appearance = Appearance(theme = theme)) { Box(Modifier.fillMaxSize().padding(top = 72.dp)) { key(now) { now.content() } } }
        }
        for (each in shown) {
            now = each
            rule.mainClock.advanceTimeBy(1_000)
            rule.waitForIdle()
            if (each.open != null) {
                val opens = rule.onNode((hasText(each.open, substring = true) or hasContentDescription(each.open)) and hasClickAction())
                opens.performSemanticsAction(SemanticsActions.RequestFocus)
                opens.performSemanticsAction(SemanticsActions.OnClick)
                rule.waitForIdle()
            }
            check(each)
        }
    }

    /** Every letter on the screen: its text, its place there and its face. */
    private fun faces(check: (String, Int, FontFamily?) -> Unit) {
        for (node in rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()) {
            val text = mutableListOf<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.firstOrNull()?.layoutInput ?: continue
            val spans = text.text.spanStyles.filter { it.item.fontFamily != null }
            for (i in text.text.text.indices) check(text.text.text, i, spans.lastOrNull { i >= it.start && i < it.end }?.item?.fontFamily ?: text.style.fontFamily)
        }
    }

    /** An address, a path or a file's name is copied or compared, so it is in the fixed-width type wherever it stands but in a page's title; Tactical's figures already are, Ember's are not. */
    @Test fun anAddressIsInTheFixedWidthType() = addresses(Theme.Tactical)
    @Test fun anAddressIsInTheFixedWidthTypeInEmberToo() = addresses(Theme.Ember)

    private fun addresses(theme: Theme) {
        val mono = typography(UiSize.Medium, theme).bodyMedium.mono().fontFamily
        val seen = mutableSetOf<String>()
        val failures = mutableSetOf<String>()
        each(theme) { on ->
            faces { text, at, face ->
                if (Regex("""192\.0\.2\.\d+|/data/nexHEN/payloads|^example\.pkg""").findAll(text).any { at in it.range }) { seen += on.name; if (face != mono) failures += "${on.name}: \"$text\"" }
            }
        }
        assertTrue("$seen", seen.containsAll(listOf("consoles", "a console's details", "several consoles", "several consoles, stop", "store, several consoles' line", "nova, one of two", "payloads", "others")))
        assertEquals(emptySet<String>(), failures)
    }

    @Test
    fun aNameNeverGoesThroughTheCapitals() {
        val capitals = typography(UiSize.Medium, Theme.Tactical).headlineMedium.fontFamily
        val failures = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        each { on ->
            faces { text, at, face ->
                if ((names + labels).any { name -> Regex.fromLiteral(name).findAll(text).any { at in it.range } }) {
                    seen += on.name
                    if (face == capitals) failures += "${on.name}: \"$text\""
                }
            }
        }
        assertEquals("with no name on them", emptyList<String>(), shown.map { it.name } - seen)
        assertEquals(emptyList<String>(), failures.distinct())
    }

    @Test
    fun theCautionBandIsOnlyOverAWarningOrAQuestionThatChangesSomething() {
        val wrong = mutableListOf<String>()
        each(shown = shown + rest) { on -> if (rule.onAllNodes(SemanticsMatcher.keyIsDefined(Cautioned), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() != on.asks) wrong += on.name }
        assertEquals(emptyList<String>(), wrong)
    }

    /** A page or a question has one filled button, and one that only asks first is not filled; a ticked console has the fill of what is chosen. */
    @Test
    fun noPageHasTwoFilledButtons() {
        val c = Theme.Tactical.colors!!
        val wrong = mutableListOf<String>()
        each { on ->
            val filled = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { it.config.getOrNull(Underlay)?.single() in listOf(c.main, c.delete) && !it.config.contains(SemanticsProperties.Selected) }
            // Under a question, at the right, the page keeps its own.
            val asking = filled.filter { !on.asks || it.boundsInRoot.left > 600 }
            if (on.name == "store transfer" && filled.any { it.config[Underlay] == listOf(c.delete) }) wrong += "stopping is asked about first"
            if (on.name == "several consoles") {
                if (asking.size != 1) wrong += "${asking.size} for the chosen consoles"
                if (rule.onNode(isOn()).fetchSemanticsNode().config[Underlay] != listOf(c.chosen)) wrong += "the ticked console"
            }
            if (asking.size > 1) wrong += "${on.name}: ${asking.map { it.config.getOrNull(SemanticsProperties.Text) }}"
        }
        assertEquals(emptyList<String>(), wrong)
    }

    /** What goes on past a sheet's edge fades into the sheet. */
    @Test
    fun aSheetsTextFadesIntoItsPanel() {
        val fades = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and SemanticsMatcher.keyIsDefined(Underlay)
        each(Theme.Ember, shown.filter { it.name == "a console's details" || it.name == "store details" }) { on ->
            assertEquals(on.name, listOf(listOf(Theme.Ember.colors!!.panel)), rule.onAllNodes(fades).fetchSemanticsNodes().map { it.config[Underlay] })
        }
    }

    /** Ember and Bloom are round, and so is the app's own look. */
    @Test
    fun nothingIsRoundInTacticalAndOnlyThere() {
        var theme by mutableStateOf(Theme.Premiere)
        val at = mutableMapOf<Theme, List<Any>>()
        rule.setContent { OrbisLinkTvTheme(appearance = Appearance(theme = theme)) { at[theme] = listOf(DotShape, PillShape, MaterialTheme.shapes.large, corner(12.dp), OrbisIcons.themed(OrbisIcons.Info) === OrbisIcons.Info, square) } }
        for (each in Theme.entries) { theme = each; rule.waitForIdle() }
        val own = at.getValue(Theme.Premiere)
        val none = RoundedCornerShape(0.dp)
        assertEquals(own, at[Theme.Ember])
        assertEquals(own, at[Theme.Bloom])
        assertEquals(listOf(none, none, none, 0.dp, false, true), at[Theme.Tactical])
    }

    /** A circle set in a screen would stay round in Tactical: [DotShape] is the theme's. */
    @Test
    fun noScreenSetsACircleOfItsOwn() {
        val main = java.io.File("src/main/java/io/github/nosferatuzodd7/orbislinktv")
        val files = main.walk().filter { it.extension == "kt" && it.name != "Theme.kt" }.toList()
        assertTrue("read ${files.size}", files.size > 60)
        assertEquals(emptyList<String>(), files.filter { "CircleShape" in it.readText() }.map { it.name })
    }
}
