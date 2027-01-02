// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.payloads

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.IntSize
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.LoaderResult
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.LoaderSender
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadItem
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.Activator
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.AutoStart
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadOutcome
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadTransport
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PendingAction
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps4
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun item(name: String, folderId: String, port: Int?, boot: AutoStart = AutoStart.NONE) = PayloadItem(
    name = name, path = "/data/$folderId/$name", folderId = folderId, size = 1, version = "", description = "",
    source = "", port = port, critical = false, bootMechanism = boot, configPath = "", onBoot = false,
)

private val Elf = item("kstuff.elf", "nexhen-payloads", 9021)
private val Bin = item("payload.bin", "nexhen-payloads", null)
private val Plugin = item("plugin.prx", "goldhen-plugins", null, AutoStart.INI)
// As PayloadCatalog makes them: the source is the known entry's, an official page or "" for one named only.
private val Linked = item("etaHEN-2.5B.bin", "nexhen-payloads", 9021).copy(source = PayloadLayout.knownPayload("etaHEN-2.5B.bin")!!.source)
private val NamedOnly = item("relapse.elf", "nexhen-payloads", 9021).copy(source = PayloadLayout.knownPayload("relapse.elf")!!.source)

/** The payload cards: OK opens a dialog with exactly that payload's actions, Back closes it onto its card. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PayloadsScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var pending by mutableStateOf<PendingAction?>(null)
    private var message by mutableStateOf<PayloadOutcome?>(null)
    private val boots = mutableListOf<Pair<String, Boolean>>()

    private fun string(@StringRes id: Int) = rule.activity.getString(id)

    private fun show(items: List<PayloadItem> = listOf(Elf, Bin, Plugin), size: UiSize = UiSize.Medium, ps5: String? = null) {
        rule.setContent {
            OrbisLinkTvTheme(size) {
                PayloadsScreen(
                    consoleName = "PS4",
                    state = PayloadsState.Ready(items, emptyList(), activator = Activator.NEXHEN),
                    pending = pending,
                    message = message,
                    onExecute = { pending = PendingAction.Execute(it) },
                    onBoot = { item, on -> boots += item.name to on },
                    onConfirm = {},
                    onCancel = { pending = null },
                    onRefresh = {},
                    onDone = {},
                    ps5 = ps5,
                )
            }
        }
    }

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    private fun dialogOpen() = rule.onAllNodesWithTag(PAYLOAD_DIALOG_TAG).fetchSemanticsNodes().isNotEmpty()

    private fun qrOpen() = rule.onAllNodesWithTag(PAYLOAD_QR_TAG).fetchSemanticsNodes().isNotEmpty()

    /** The labels of the dialog's buttons (semantics order follows the focused button's z-order, not the row). */
    private fun dialogButtons() = rule.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag(PAYLOAD_DIALOG_TAG)))
        .fetchSemanticsNodes().map { node -> node.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString() }.toSet()

    private fun assertCardFocused(item: PayloadItem) = rule.onNode(isFocused()).assert(hasText(item.name, substring = true))

    @Test
    fun okOpensTheDialogWithThatPayloadsActionsAndBackReturnsToTheCard() {
        show()
        assertCardFocused(Elf)
        press(Key.DirectionCenter)
        assertTrue(dialogOpen())
        rule.onNode(isFocused()).assertTextEquals(string(R.string.payloads_run))
        assertEquals(setOf(string(R.string.payloads_run), string(R.string.payloads_cancel)), dialogButtons())

        back()
        rule.waitForIdle()
        assertTrue(!dialogOpen())
        assertCardFocused(Elf)
    }

    /** Cut before the other jailbreak's name, it would read as if the payload started by itself: at the largest size that takes three lines. */
    @Test
    fun aPayloadThatStartsUnderAnotherJailbreakSaysWhich() {
        show(listOf(Elf, Elf.copy(path = "/data/x/other.elf", folderId = "onionhen-payloads", bootMechanism = AutoStart.MARKER, onBoot = true, leftOf = "OnionHEN")))
        rule.onNodeWithText(rule.activity.getString(R.string.payloads_left_switches, "nexHEN", "OnionHEN")).assertExists()
        fun lines(tag: String) = mutableListOf<TextLayoutResult>().also { rule.onNodeWithText(tag, substring = true, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single().layoutInput.maxLines
        assertEquals(3, lines(rule.activity.getString(R.string.payloads_on_boot_left, "OnionHEN")))
    }

    @Test
    fun aBootFolderPayloadOffersOnlyStartAtBoot() {
        show()
        press(Key.DirectionDown) // the next folder's card
        assertCardFocused(Plugin)
        press(Key.DirectionCenter)
        assertEquals(setOf(string(R.string.payloads_boot_on), string(R.string.payloads_cancel)), dialogButtons())
        rule.onNode(isFocused()).assertTextEquals(string(R.string.payloads_boot_on))
        press(Key.DirectionCenter)
        assertEquals(listOf("plugin.prx" to true), boots)
        assertTrue(!dialogOpen())
    }

    @Test
    fun aPayloadWithNoActionOffersCancelOnlyAndTheFocusStaysInTheDialog() {
        show()
        press(Key.DirectionRight)
        assertCardFocused(Bin)
        press(Key.DirectionCenter)
        assertEquals(setOf(string(R.string.payloads_cancel)), dialogButtons())
        rule.onNode(isFocused()).assertTextEquals(string(R.string.payloads_cancel))
        press(Key.DirectionLeft)
        press(Key.DirectionUp)
        rule.onNode(isFocused()).assertTextEquals(string(R.string.payloads_cancel))
        press(Key.DirectionCenter)
        assertTrue(!dialogOpen())
        assertCardFocused(Bin)
    }

    // Run keeps its confirmation (Cancel focused, Back cancels); after it the focus is back on the card.
    @Test
    fun runStillAsksFirstAndCancellingReturnsToTheCard() {
        show()
        press(Key.DirectionCenter)
        press(Key.DirectionCenter) // Run
        assertTrue(pending is PendingAction.Execute)
        // The owner's rule: any file may be run, with a neutral warning that it runs code at the user's own risk.
        rule.onNode(hasText(rule.activity.getString(R.string.payloads_confirm_run, Elf.name))).assertExists()
        assertTrue(string(R.string.payloads_confirm_run).endsWith("runs code on it, at your own risk."))
        rule.onNode(isFocused()).assertTextEquals(string(R.string.payloads_cancel))
        back()
        rule.waitForIdle()
        assertEquals(null, pending)
        assertCardFocused(Elf)
    }

    @Test
    @Config(qualifiers = "+pt-rPT")
    fun theRunWarningSaysAtYourOwnRiskInPortugueseToo() {
        assertTrue(string(R.string.payloads_confirm_run).endsWith("corre código nela, por tua conta e risco."))
    }

    // A payload with an official page: View on phone, after Run, opens its QR with Close focused; Back closes the QR
    // and the focus is back on View on phone; Close does the same.
    @Test
    fun viewOnPhoneShowsTheOfficialPageAsAQrAndBackReturnsToTheButton() {
        show(listOf(Linked))
        press(Key.DirectionCenter)
        assertEquals(setOf(string(R.string.payloads_run), string(R.string.payloads_view_on_phone), string(R.string.payloads_cancel)), dialogButtons())
        press(Key.DirectionRight)
        rule.onNode(isFocused()).assertTextEquals(string(R.string.payloads_view_on_phone))
        press(Key.DirectionCenter)
        rule.waitForIdle()
        assertTrue(qrOpen())
        assertTrue(!dialogOpen())
        rule.onNode(isFocused()).assertTextEquals(string(R.string.sheet_close))
        rule.onNode(hasText("github.com/etaHEN/etaHEN")).assertExists()
        rule.onNode(hasContentDescription(rule.activity.getString(R.string.payloads_qr_description, Linked.name))).assertExists()
        // The focus stays in the QR panel.
        press(Key.DirectionLeft)
        press(Key.DirectionUp)
        rule.onNode(isFocused()).assertTextEquals(string(R.string.sheet_close))

        back()
        rule.waitForIdle()
        assertTrue(!qrOpen())
        assertTrue(dialogOpen())
        rule.onNode(isFocused()).assertTextEquals(string(R.string.payloads_view_on_phone))

        press(Key.DirectionCenter)
        press(Key.DirectionCenter) // Close
        rule.waitForIdle()
        assertTrue(!qrOpen())
        rule.onNode(isFocused()).assertTextEquals(string(R.string.payloads_view_on_phone))

        back() // then Back closes the dialog onto its card, as before
        rule.waitForIdle()
        assertTrue(!dialogOpen())
        assertCardFocused(Linked)
    }

    // 8 dp is 13.6 px at Small: a module takes 13 px, and the QR has its 41 of them whole.
    @Test
    fun aQrModuleIsAWholeNumberOfPixelsAtEverySize() {
        show(listOf(Linked), UiSize.Small)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        val size = rule.onNode(hasContentDescription(rule.activity.getString(R.string.payloads_qr_description, Linked.name))).fetchSemanticsNode().size
        assertEquals(IntSize(41 * 13, 41 * 13), size)
    }

    // The focus is on the card when the result comes: TalkBack says it only as a change of a region that was there before.
    @Test
    fun theResultOfAPayloadIsSaidWhileTheFocusStaysOnItsCard() {
        show()
        val region = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        val before = rule.onNode(region, useUnmergedTree = true).fetchSemanticsNode().id
        message = PayloadOutcome.Executed(Elf.name)
        rule.onNode(region and hasAnyDescendant(hasText(rule.activity.getString(R.string.payloads_sent, Elf.name))), useUnmergedTree = true).assertExists() // a PS4, or not known
        assertEquals(before, rule.onNode(region, useUnmergedTree = true).fetchSemanticsNode().id)
        assertCardFocused(Elf)
    }

    // On a PS5 whose firmware a payload does not know, it is taken and never starts, and nothing says so.
    @Test
    fun aPayloadSentToAPs5SaysWhatItMayMeanWhenNothingHappens() {
        show(ps5 = "192.0.2.24")
        message = PayloadOutcome.Executed(Elf.name)
        rule.onNode(hasText(rule.activity.getString(R.string.payloads_sent_ps5, Elf.name))).assertExists()
    }

    // By the console itself, not by what this test tells the screen.
    @Test
    fun onlyAPs5IsToldWhatNothingMayMean() {
        val files = object : PayloadTransport {
            override fun list(dir: String, maxBytes: Int) = if (dir == "/data/payloads" || dir == "/data/ps5_autoloader") listOf(FtpEntry("x.elf", "$dir/x.elf", 5)) else emptyList()
            override fun fetch(path: String, maxBytes: Int) = ByteArray(5)
            override fun store(path: String, bytes: ByteArray) = Unit
            override fun delete(path: String) = Unit
            override fun rename(from: String, to: String) = Unit
        }
        val loader = object : LoaderSender { override fun send(host: String, port: Int, bytes: ByteArray) = LoaderResult(true) }
        val models = listOf(Ps4, Ps5).map { PayloadsViewModel(it, { _, _ -> true }, files, loader) }
        var model by mutableStateOf(models[0])
        rule.setContent { OrbisLinkTvTheme { key(model) { PayloadsRoute(model, "") {} } } }
        for ((shown, said) in models.zip(listOf(R.string.payloads_sent, R.string.payloads_sent_ps5))) {
            model = shown
            rule.waitUntil(5_000) { rule.waitForIdle(); shown.state.value is PayloadsState.Ready }
            rule.runOnUiThread { shown.askExecute((shown.state.value as PayloadsState.Ready).items.single()); shown.confirm() }
            rule.waitUntil(5_000) { rule.waitForIdle(); shown.message.value != null }
            rule.onNode(hasText(rule.activity.getString(said, "x.elf"))).assertExists() // the whole text: the PS4's is the start of the PS5's
        }
    }

    /** A console whose folders all have x.elf, which starts at boot where its folder can say so. */
    private val everywhere = object : PayloadTransport {
        override fun list(dir: String, maxBytes: Int) = if (dir.endsWith("/payloads")) listOf("x.elf", "x.elf.auto_start").map { FtpEntry(it, "$dir/$it", 5) } else emptyList()
        override fun fetch(path: String, maxBytes: Int) = ByteArray(5)
        override fun store(path: String, bytes: ByteArray) = Unit
        override fun delete(path: String) = Unit
        override fun rename(from: String, to: String) = Unit
    }

    // Another jailbreak's marks start nothing under the one that runs.
    @Test
    fun whatAnotherJailbreakLeftOnAPs5IsSaidAndComesAfterTheRunningOnes() {
        fun on(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size
        val model = PayloadsViewModel(Ps5, { _, _ -> true }, everywhere, hen = { "OnionHEN" })
        rule.setContent { OrbisLinkTvTheme { PayloadsRoute(model, "") {} } }
        fun items() = (model.state.value as? PayloadsState.Ready)?.items
        rule.waitUntil(5_000) { rule.waitForIdle(); items() != null }
        assertEquals("onionhen-payloads", items()!!.first().folderId)
        rule.onNode(isFocused()).assert(hasText(string(R.string.payloads_on_boot), substring = true))
        val note = "This console runs OnionHEN, not etaHEN: these switches count only when etaHEN loads."
        assertEquals(1, on(note))
        assertEquals(1, on("This console runs OnionHEN, not nexHEN: nothing here starts by itself until nexHEN loads."))
        assertEquals(1, on("Starts when etaHEN loads"))
        for (folder in listOf("etahen-payloads", "onionhen-payloads")) {
            val left = folder == "etahen-payloads"
            rule.runOnUiThread { model.askBoot(items()!!.first { it.folderId == folder }, true) }
            rule.waitForIdle()
            assertEquals(folder, if (left) 1 else 0, on(note))
            rule.runOnUiThread { model.confirm() }
            rule.waitUntil(5_000) { rule.waitForIdle(); model.message.value != null && items() != null }
            assertEquals(folder, if (left) 1 else 0, on("x.elf will now start when etaHEN loads."))
            assertEquals(folder, if (left) 0 else 1, on("x.elf will now start at boot."))
        }
    }

    // Its guide: every plugin there starts, marked or not. Only of that folder, and no "will no longer start at boot" after.
    @Test
    fun aPluginOfOnionhenIsNotSaidToStayOffAtBoot() {
        val files = object : PayloadTransport {
            override fun list(dir: String, maxBytes: Int) = when (dir) {
                "/data/OnionHEN/plugins" -> listOf("DPIV00002.elf", "DPIV00002.elf.auto_start")
                "/data/OnionHEN/payloads", "/data/etaHEN/plugins" -> listOf("x.elf", "x.elf.auto_start")
                else -> emptyList()
            }.map { FtpEntry(it, "$dir/$it", 5) }
            override fun fetch(path: String, maxBytes: Int) = ByteArray(5)
            override fun store(path: String, bytes: ByteArray) = Unit
            override fun delete(path: String) = Unit
            override fun rename(from: String, to: String) = Unit
        }
        val loader = object : LoaderSender { override fun send(host: String, port: Int, bytes: ByteArray) = LoaderResult(true) }
        val model = PayloadsViewModel(Ps5, { _, _ -> true }, files, loader)
        rule.setContent { OrbisLinkTvTheme { PayloadsRoute(model, "") {} } }
        fun items() = (model.state.value as? PayloadsState.Ready)?.items
        rule.waitUntil(5_000) { rule.waitForIdle(); items() != null }
        for (item in items()!!) {
            val plugin = item.folderId == "onionhen-plugins"
            val said = { rule.waitForIdle(); rule.onAllNodesWithText("OnionHEN's guide", substring = true).fetchSemanticsNodes().size }
            for (on in listOf(true, false)) {
                rule.runOnUiThread { model.askBoot(item, on) }
                assertEquals("${item.path} $on", if (plugin) 1 else 0, said())
                rule.runOnUiThread { model.confirm() }
                rule.waitUntil(5_000) { rule.waitForIdle(); model.message.value != null && items() != null }
                assertEquals("${item.path} $on", if (plugin && !on) 1 else 0, said())
                val off = rule.onAllNodesWithText(rule.activity.getString(R.string.payloads_boot_changed_off, item.name)).fetchSemanticsNodes().size
                assertEquals("${item.path} $on", if (plugin || on) 0 else 1, off)
            }
        }
        val card = hasText("DPIV00002.elf", substring = true) and hasClickAction()
        rule.runOnUiThread { model.askBoot(items()!!.first(), true); model.cancel() } // the message of before goes
        rule.onNode(card).performSemanticsAction(SemanticsActions.OnClick)
        rule.onNode(hasText("OnionHEN's guide", substring = true) and hasAnyAncestor(hasTestTag(PAYLOAD_DIALOG_TAG))).assertExists()
    }

    @Test
    fun aPayloadPayloadManagerKeepsSaysWhereItsStartAtBootIsChanged() {
        val kept = item("websrv.elf", PayloadLayout.PAYLOAD_MANAGER, 9021)
        show(listOf(kept, kept.copy(name = "old.elf", path = "/old.elf", bootMechanism = AutoStart.LIST), Elf), ps5 = "192.0.2.24")
        val said = hasText("http://192.0.2.24:8084", substring = true)
        for (shown in listOf(true, false, false)) {
            press(Key.DirectionCenter)
            assertTrue(dialogOpen())
            assertEquals(if (shown) 1 else 0, rule.onAllNodes(said).fetchSemanticsNodes().size)
            back()
            rule.waitForIdle()
            press(Key.DirectionRight)
            if (!shown) press(Key.DirectionDown)
        }
    }

    // Payloads named only (jailbreaks and the like) and unknown ones have no page: no View on phone, no QR.
    @Test
    fun aPayloadNamedOnlyHasNoViewOnPhone() {
        show(listOf(NamedOnly, Elf))
        for (card in listOf(NamedOnly, Elf)) {
            assertCardFocused(card)
            press(Key.DirectionCenter)
            assertEquals(setOf(string(R.string.payloads_run), string(R.string.payloads_cancel)), dialogButtons())
            back()
            rule.waitForIdle()
            press(Key.DirectionRight) // the next card
        }
        assertTrue(rule.onAllNodes(hasText(string(R.string.payloads_view_on_phone))).fetchSemanticsNodes().isEmpty())
        assertTrue(!qrOpen())
    }

    // The folder's heading above the first row takes no focus: back up on that row, the list shows it again.
    @Test
    fun backOnTheFirstRowTheListShowsItsHeadingAgain() {
        val many = (1..21).map { item("p$it.elf", "nexhen-payloads", 9000 + it) }
        show(many)
        val scroll = {
            rule.waitForIdle()
            rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange].value()
        }
        repeat(8) { press(Key.DirectionDown) }
        assertTrue("the list scrolls", scroll() > 0f)
        repeat(8) { press(Key.DirectionUp) }
        assertCardFocused(many.first())
        assertEquals(0f, scroll())
    }

    private val activatorNotes = listOf(R.string.payloads_note_offact, R.string.payloads_note_activator, R.string.payloads_note_fake_signin)

    /** The texts of the question that is there. */
    private fun asked(): List<String> {
        rule.waitForIdle()
        return rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString() }
    }

    // By the console itself: a PS5, one whose kind is not known, and never a PS4. Its own words for each, asked again after a run that failed.
    @Test
    fun anAccountActivatorSaysWhatItChangesInTheSameQuestionEachTime() {
        val names = mapOf(
            "offact_v0.1 (1).elf" to R.string.payloads_note_offact,
            "AIO-Activator.elf" to R.string.payloads_note_activator,
            "ps5-account-activator.prx" to R.string.payloads_note_activator,
            "np-fake-signin.prx" to R.string.payloads_note_fake_signin,
            "my-activator.elf" to null,
            "game_patch.prx" to null,
        )
        val files = object : PayloadTransport {
            // On a PS5 with a boot marker each; on a PS4 an ELF can be run, and a .prx started at boot.
            override fun list(dir: String, maxBytes: Int) = when (dir) {
                "/data/etaHEN/payloads", "/data/payloads" -> names.keys.filter { it.endsWith(".elf") }
                "/data/GoldHEN/plugins" -> names.keys.filter { it.endsWith(".prx") }
                else -> emptyList()
            }.map { FtpEntry(it, "$dir/$it", 5) }
            override fun fetch(path: String, maxBytes: Int) = ByteArray(5)
            override fun store(path: String, bytes: ByteArray) = Unit
            override fun delete(path: String) = Unit
            override fun rename(from: String, to: String) = Unit
        }
        val sent = mutableListOf<Int>()
        val loader = object : LoaderSender { override fun send(host: String, port: Int, bytes: ByteArray) = LoaderResult(false).also { sent += port } }
        val unknown = Ps4.copy(systemVersion = "")
        val models = listOf(Ps5, unknown, Ps4).associateWith { PayloadsViewModel(it, { _, _ -> true }, files, loader) }
        var console by mutableStateOf(Ps5)
        rule.setContent { OrbisLinkTvTheme { key(console) { PayloadsRoute(models.getValue(console), "") {} } } }
        for ((shown, model) in models) {
            console = shown
            fun items() = (model.state.value as? PayloadsState.Ready)?.items
            rule.waitUntil(5_000) { rule.waitForIdle(); items() != null }
            for (item in items()!!) {
                val case = "${item.name} on ${shown.name} '${shown.systemVersion}'"
                val note = names.getValue(item.name).takeIf { shown != Ps4 }
                val notes = listOfNotNull(note?.let(::string))
                fun check(question: Int, vararg after: String, confirm: Int) {
                    val texts = asked()
                    assertTrue("$case: $texts", rule.activity.getString(question, item.name) in texts)
                    assertEquals(case, notes, activatorNotes.map(::string).filter { it in texts })
                    assertEquals(case, after.toList(), listOf(string(R.string.payloads_note_boot)).filter { it in texts })
                    assertTrue("$case: $texts", string(confirm) in texts)
                    rule.onNode(isFocused()).assertTextEquals(string(R.string.payloads_cancel))
                    // TalkBack hears the question and what it says with the focus on Cancel.
                    val pane = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).fetchSemanticsNodes().map { it.config[SemanticsProperties.PaneTitle] }
                    assertEquals(case, if (note == null) emptyList() else listOf((listOf(rule.activity.getString(question, item.name)) + notes + after).joinToString(" ")), pane)
                }
                if (item.sendable) repeat(2) { // the loader refuses it: the second time is a try again
                    rule.runOnUiThread { model.askExecute(item) }
                    check(R.string.payloads_confirm_run, confirm = if (note == null) R.string.payloads_confirm else R.string.payloads_run_anyway)
                    val before = sent.size
                    rule.runOnUiThread { model.confirm() }
                    rule.waitUntil(5_000) { rule.waitForIdle(); model.message.value is PayloadOutcome.ExecutePortClosed }
                    assertEquals(case, before + 1, sent.size) // one question, not two
                }
                if (item.bootMechanism != AutoStart.NONE) {
                    rule.runOnUiThread { model.askBoot(item, true) }
                    if (note == null) check(R.string.payloads_confirm_boot_on, confirm = R.string.payloads_confirm)
                    else check(R.string.payloads_confirm_boot_on, string(R.string.payloads_note_boot), confirm = R.string.payloads_boot_on_anyway)
                    // Turning it off is asked as for any other.
                    rule.runOnUiThread { model.askBoot(item, false) }
                    val off = asked()
                    assertTrue("$case: $off", rule.activity.getString(R.string.payloads_confirm_boot_off, item.name) in off && string(R.string.payloads_confirm) in off)
                    assertTrue("$case: $off", (activatorNotes + R.string.payloads_note_boot).none { string(it) in off })
                }
                rule.runOnUiThread { model.cancel() }
            }
        }
        assertTrue(sent.isNotEmpty())
    }

    // Taller than the page: Down and Up move the text, all of it, and the focus stays on the answer it was on.
    @Test
    @Config(qualifiers = "w960dp-h120dp-land-television-xhdpi")
    fun aLongQuestionIsReadWithUpAndDownAndTheFocusStaysOnItsAnswer() {
        show(listOf(item("AIO-Activator.elf", "etahen-payloads", 9021, AutoStart.MARKER)), ps5 = "192.0.2.24")
        press(Key.DirectionCenter)
        press(Key.DirectionCenter) // Run
        val range = { rule.waitForIdle(); rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange] }
        val end = range().maxValue()
        assertTrue("it scrolls", end > 0f)
        for (answer in listOf(R.string.payloads_cancel, R.string.payloads_run_anyway)) {
            repeat(12) { press(Key.DirectionDown); rule.onNode(isFocused()).assertTextEquals(string(answer)) }
            assertEquals(end, range().value())
            repeat(12) { press(Key.DirectionUp); rule.onNode(isFocused()).assertTextEquals(string(answer)) }
            assertEquals(0f, range().value())
            press(Key.DirectionRight)
        }
    }

    // The table's names and the page's notes say the same, and none of the three has a page to open.
    @Test
    fun onlyTheAccountActivatorsHaveANote() {
        val noted = PayloadLayout.KNOWN.flatMap { known -> known.keys.split('|').filter { accountActivatorNote("$it.elf") != null } }
        assertEquals(setOf("offact", "aio-activator", "ps5-account-activator", "np-fake-signin"), noted.toSet())
        for (name in noted) assertEquals(name, "", PayloadLayout.knownPayload("$name.elf")!!.source)
        for (file in listOf("my-activator.elf", "", ".elf")) assertEquals(file, null, accountActivatorNote(file))
    }
}
