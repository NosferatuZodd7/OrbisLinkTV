package io.github.nosferatuzodd7.orbislinktv.ui.nova

import android.content.Context
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.toSize
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.nova.DiskSpace
import io.github.nosferatuzodd7.orbislinktv.nova.Scope
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaChoices
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaFunction
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelFacts
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetupFailure
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaStage
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaSetting
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusTargetHeight
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlin.math.abs

/** The NOVA page's states, all made up, as [NovaViewModel] would give them. */
internal object NovaExamples {
    val ps4 = Console("0A1B2C3D4E60", "Sala PS4", "192.0.2.10", ConsoleState.Ready, isPs5 = false, systemVersion = "11000000")
    val ps5 = Console("0A1B2C3D4E61", "Quarto PS5", "192.0.2.24", ConsoleState.Ready, isPs5 = true, systemVersion = "08000000")

    private val disks = listOf(
        NovaDisk("internal", DiskSpace(120_400_000_000, 395_200_000_000)),
        NovaDisk("external", null),
    )
    private val external = NovaDisk("external", DiskSpace(3_904_100_000_000, 3_998_400_000_000))
    private val usb = NovaDisk("usb0", DiskSpace(41_700_000_000, 58_600_000_000))
    private val paired = NovaPanelFacts(paired = true, kept = "v0.1.0-dev.5", newest = "v0.1.0-dev.5")
    private val session = paired.copy(answers = true, session = true, running = "0.1.0-dev.5", runningBase = "0.1.0")
    private val bothOn = NovaChoices(lanAccepted = true, diskSpace = true, notices = true)
    private val silence = NovaNote(R.string.nova_error_unreachable)

    val connected = NovaUiState(
        NovaStep.Ready,
        status = NovaStatus("11.00", "ps4", "0.1.0", "NOVA 0.1.0", "ok", 5_400_000, 2),
        events = listOf(NovaEventLine("10:15:42", "game.started", "TEST00001"), NovaEventLine("10:12:10", "device.connected", "")),
        facts = session,
        granted = Scope.TV_DEFAULTS.toSet() + Scope.NOTIFY_CONSOLE,
        choices = bothOn,
        space = NovaFunction.Ready,
        notices = NovaFunction.Ready,
        disks = disks,
    )
    val two = connected.copy(disks = disks + usb)
    val three = connected.copy(disks = listOf(NovaDisk("internal", DiskSpace(1_120_400_000_000, 1_968_200_000_000)), external, usb))
    val twoLarge = connected.copy(disks = three.disks.take(2))
    val oneLost = connected.copy(disks = listOf(disks[0], external.copy(space = null, read = false), usb))
    val twoOneLost = connected.copy(disks = oneLost.disks.take(2))
    val justConnected = connected.copy(note = NovaNote(R.string.nova_connected, error = false, stays = true))
    val reading = connected.copy(disks = emptyList())
    val bothOff = connected.copy(choices = NovaChoices(lanAccepted = true), space = NovaFunction.Off, notices = NovaFunction.Off, disks = emptyList())
    // GitHub was out of reach: its sentence and the choices' share the page.
    val bothOffKept = bothOff.copy(note = NovaNote(R.string.nova_connected_kept, "0.1.0-dev.5", error = false, stays = true))
    val waiting = bothOff.copy(
        note = NovaNote(R.string.nova_settings_saved, error = false, stays = true),
        granted = Scope.TV_DEFAULTS.toSet(),
        choices = bothOn.copy(waiting = setOf(NovaSetting.DiskSpace, NovaSetting.Notices)),
    )
    val waitingUnwritten = waiting.copy(note = NovaNote(NovaSetupFailure.Files.message, stays = true), choices = bothOn.copy(waiting = setOf(NovaSetting.DiskSpace), notices = false))
    // The free space waits for the restart, and the notices for their permission.
    val waitingRefused = waiting.copy(choices = bothOn.copy(waiting = setOf(NovaSetting.DiskSpace)), notices = NovaFunction.Refused)
    val stillRunning = waitingRefused.copy(note = NovaNote(NovaSetupFailure.StillRunning.message, stays = true))
    val update = connected.copy(facts = session.copy(running = "0.1.0-dev.4", kept = "v0.1.0-dev.4"))
    val updateOff = bothOff.copy(note = NovaNote(R.string.nova_connected_kept, "0.1.0-dev.4", error = false, stays = true), facts = update.facts)
    val updateWaiting = waiting.copy(facts = update.facts)
    val inexact = connected.copy(facts = session.copy(running = null, kept = null))
    val older = connected.copy(facts = session.copy(running = null, kept = null), space = NovaFunction.Missing, notices = NovaFunction.Missing, disks = emptyList(), choices = NovaChoices())
    val permission = connected.copy(granted = Scope.TV_DEFAULTS.toSet(), notices = NovaFunction.Refused)
    val silent = connected.copy(step = NovaStep.Failed, note = silence, facts = paired, disks = listOf(disks[0].copy(space = null, read = false)))
    val silentWaiting = silent.copy(choices = waiting.choices, disks = emptyList())
    val silentNewer = silent.copy(facts = paired.copy(kept = "v0.1.0-dev.4"))
    val notConnected = NovaUiState(NovaStep.Failed, note = silence, facts = NovaPanelFacts(newest = "v0.1.0-dev.5"))
    val unpaired = NovaUiState(NovaStep.Unpaired, facts = NovaPanelFacts(answers = true, running = "0.1.0-dev.5", runningBase = "0.1.0"))
    val noScreen = unpaired.copy(note = NovaNote(R.string.nova_pair_no_screen, stays = true))
    val refused = connected.copy(step = NovaStep.Unpaired, note = NovaNote(R.string.nova_error_unpaired), facts = session.copy(session = false, failed = true, refused = true), space = null, notices = null, disks = emptyList())
    val failed = silent.copy(note = NovaNote(NovaSetupFailure.PortClosed.message), facts = paired.copy(failed = true))
    val notStarted = failed.copy(note = NovaNote(NovaSetupFailure.NotStartedPs5.message))
    val runsUnseen = failed.copy(note = NovaNote(NovaSetupFailure.RunsUnseen.message))
    val occupied = notConnected.copy(note = NovaNote(NovaSetupFailure.Occupied.message), facts = notConnected.facts.copy(failed = true, unsure = true))
    val full = silent.copy(note = NovaNote(R.string.nova_error_full, 60L), facts = silent.facts.copy(full = true), disks = emptyList())
    val fullUnpaired = notConnected.copy(note = full.note, facts = notConnected.facts.copy(full = true))
    val asking = connected.copy(acting = true)
    val opening = NovaUiState(acting = true)
    val writing = waiting.copy(note = null, stage = NovaStage.TurningOn)
    val noticeSent = connected.copy(noticeNote = NovaNote(R.string.nova_notice_sent, error = false))
    val noticeWaits = connected.copy(noticeNote = NovaNote(R.string.nova_notice_wait, 20L))
    val turnedOff = connected.copy(choices = NovaChoices(lanAccepted = true, diskSpace = false, notices = true), disks = emptyList())
    val downloading = notConnected.copy(note = null, stage = NovaStage.Downloading, cancellable = true)
    val cancelling = downloading.copy(cancellable = false, cancelling = true)
    val cancelled = silent.copy(note = NovaNote(NovaSetupFailure.Cancelled.message, error = false))
    val sending = notConnected.copy(note = null, stage = NovaStage.Sending)
    val settingsDiffer = waiting.copy(note = NovaNote(NovaSetupFailure.SettingsDiffer.message), settingsDiffer = true)
    val confirms = notConnected.copy(confirms = true)
    fun code(endsInMs: Long = 107_000) = unpaired.copy(step = NovaStep.EnterCode, code = NovaCode(endsAt = System.nanoTime() / 1_000_000 + endsInMs))
    fun wrongCode() = code().let { it.copy(note = NovaNote(R.string.nova_error_wrong_code), code = it.code.copy(triesLeft = 2)) }
    fun checkingCode() = code().copy(acting = true)

    /** Every state the page itself shows, with the labels of its row, the first one focused. */
    val pages: List<Triple<String, NovaUiState, List<Int>>> = run {
        val details = R.string.nova_details
        val again = R.string.nova_check_again
        val test = R.string.nova_send_test
        val newest = R.string.nova_install_newest
        val pair = R.string.nova_pair
        val reconnect = R.string.nova_reconnect
        listOf(
            Triple("connected", connected, listOf(details, test, again)),
            Triple("two", two, listOf(details, test, again)),
            Triple("twoLarge", twoLarge, listOf(details, test, again)),
            Triple("three", three, listOf(details, test, again)),
            Triple("oneLost", oneLost, listOf(details, test, again)),
            Triple("twoOneLost", twoOneLost, listOf(details, test, again)),
            Triple("justConnected", justConnected, listOf(details, test, again)),
            Triple("reading", reading, listOf(details, test, again)),
            Triple("turnedOff", turnedOff, listOf(details, test, again)),
            Triple("noticeSent", noticeSent, listOf(details, test, again)),
            Triple("noticeWaits", noticeWaits, listOf(details, test, again)),
            Triple("bothOff", bothOff, listOf(details, again)),
            Triple("bothOffKept", bothOffKept, listOf(details, again)),
            Triple("inexact", inexact, listOf(details, newest, test, again)),
            Triple("older", older, listOf(details, newest, again)),
            Triple("waiting", waiting, listOf(again, details)),
            Triple("waitingUnwritten", waitingUnwritten, listOf(again, details)),
            Triple("update", update, listOf(R.string.nova_update_how, details, test, again)),
            Triple("updateOff", updateOff, listOf(R.string.nova_update_how, details, again)),
            Triple("updateWaiting", updateWaiting, listOf(again, details)),
            Triple("waitingRefused", waitingRefused, listOf(pair, details)),
            Triple("stillRunning", stillRunning, listOf(pair, details)),
            Triple("permission", permission, listOf(pair, details)),
            Triple("unpaired", unpaired, listOf(pair, details)),
            Triple("noScreen", noScreen, listOf(pair, details)),
            Triple("refused", refused, listOf(pair, details)),
            Triple("silent", silent, listOf(reconnect, details)),
            Triple("silentWaiting", silentWaiting, listOf(reconnect, details)),
            Triple("silentNewer", silentNewer, listOf(R.string.nova_update, reconnect, details)),
            Triple("cancelled", cancelled, listOf(reconnect, details)),
            Triple("failed", failed, listOf(reconnect, details)),
            Triple("notStarted", notStarted, listOf(reconnect, details)),
            Triple("runsUnseen", runsUnseen, listOf(reconnect, details)),
            Triple("occupied", occupied, listOf(again, details)),
            Triple("full", full, listOf(again, details)),
            Triple("fullUnpaired", fullUnpaired, listOf(again, details)),
            Triple("notConnected", notConnected, listOf(R.string.nova_connect, details)),
            Triple("opening", opening, listOf(details)),
            Triple("downloading", downloading, listOf(R.string.consoles_add_cancel, details)),
            Triple("cancelling", cancelling, listOf(R.string.payloads_back, details)),
            Triple("sending", sending, listOf(R.string.payloads_back, details)),
            Triple("writing", writing, listOf(R.string.payloads_back, details)),
        )
    }
}

/** Longer than its end of the cable has room for. */
internal const val LONG_NAME = "Consola da sala de estar ao pé da janela grande"

/**
 * What holds of the NOVA page in every state and size: the row's buttons are one size, one gap apart; the cable's two
 * ends are level, each at its margin; the disks' lines are alike, and two side by side level; no text is cut (a long name has its ellipsis), on another, or past the safe area,
 * its lower edge too when the page is [whole] on the screen.
 */
internal fun SemanticsNodeInteractionsProvider.assertNovaPage(name: String, context: Context, size: UiSize, whole: Boolean) {
    val screen = onAllNodes(isRoot()).fetchSemanticsNodes().first().size
    val dp = context.resources.displayMetrics.density
    fun string(id: Int) = context.getString(id)
    val row = onNode(isFocused()).fetchSemanticsNode().boundsInRoot
    val buttons = onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { it.boundsInRoot.top == row.top }.sortedBy { it.boundsInRoot.left }
    val tall = FocusTargetHeight.value * dp * size.factor
    buttons.forEachIndexed { i, it ->
        val box = it.boundsInRoot
        assertEquals("$name: button $i's height", tall, box.height, 1.5f)
        assertEquals("$name: button $i's width", if (i == 3) tall else row.width, box.width, 1.5f)
        val before = if (i == 0) 48 * dp else buttons[i - 1].boundsInRoot.right + 16 * dp * size.factor
        assertEquals("$name: button $i's place", before, box.left, 2f)
        assertTrue("$name: button $i past the margin", box.right <= screen.width - 48 * dp + 1)
    }
    val cable = onNode(SemanticsMatcher.keyIsDefined(CableMoves)).fetchSemanticsNode()
    val (console, tv) = onAllNodes(hasAnyAncestor(SemanticsMatcher.keyIsDefined(CableMoves)) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes().let { it.first() to it.last() }
    assertEquals("$name: the console's name at its margin", 48 * dp, console.boundsInRoot.left, 1.5f)
    assertEquals("$name: this TV's name at its margin", screen.width - 48 * dp, tv.boundsInRoot.right, 1.5f)
    assertEquals("$name: the two ends level", console.positionInRoot.y + console.size.height / 2f, tv.positionInRoot.y + tv.size.height / 2f, 1.5f)
    assertTrue("$name: the cable's ends under the row", console.positionInRoot.y >= row.bottom)
    val texts = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced } // not the ones only measured
    val shown = texts.map { node ->
        val text = node.config[SemanticsProperties.Text].joinToString()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        if (LONG_NAME !in text) assertFalse("$name: cut: $text", layouts.any { l -> l.hasVisualOverflow || (0 until l.lineCount).any(l::isLineEllipsized) })
        text to Rect(node.positionInRoot, node.size.toSize())
    }
    for ((text, box) in shown) {
        assertTrue("$name: in the margins, $box: $text", box.left >= 48 * dp - 1 && box.right <= screen.width - 48 * dp + 1)
        if (whole) assertTrue("$name: over or under the safe area, $box: $text", box.top >= 27 * dp - 1 && box.bottom <= screen.height - 27 * dp + 1)
    }
    val disks = shown.filter { (text, _) -> text in listOf(R.string.nova_disk_internal, R.string.nova_disk_external, R.string.nova_disk_usb).map(::string) }.map { it.second }
    val totals = shown.filter { (text, _) -> string(R.string.nova_disk_of).substringBefore('%') in text || text == string(R.string.nova_disk_unread) }.map { it.second }
    if (disks.size == 2) {
        // Name, number and bar: one that lost its number is as high as the other.
        val halves = listOf(R.string.nova_disk_internal, R.string.nova_disk_external, R.string.nova_disk_usb).flatMap { onAllNodes(hasText(string(it))).fetchSemanticsNodes() }.map { it.boundsInRoot }
        assertTrue("$name: two disks level: $halves", halves.size == 2 && halves[0].top == halves[1].top && abs(halves[0].bottom - halves[1].bottom) <= 1)
        if (shown.none { (text, _) -> text == string(R.string.nova_disk_unread) }) assertTrue("$name: two disks level: $totals", totals.size == 2 && totals[0].top == totals[1].top && totals[0].height == totals[1].height)
    }
    if (disks.size == 3) {
        assertEquals("$name: a number each", 3, totals.size)
        for (i in 0..2) {
            assertEquals("$name: number $i ends where the others do", totals[0].right, totals[i].right, 1f)
            assertEquals("$name: number $i on its disk's line", disks[i].center.y, totals[i].center.y, disks[i].height / 4)
        }
        assertEquals("$name: the disks' lines equally high", disks[1].top - disks[0].top, disks[2].top - disks[1].top, 1f)
    }
    for ((i, a) in shown.withIndex()) for (b in shown.drop(i + 1)) {
        val over = a.second.intersect(b.second)
        assertFalse("$name: \"${a.first}\" on \"${b.first}\"", over.width > 1 && over.height > 6 * dp) // two lines' leading may touch
    }
    assertTrue(cable.size.width == screen.width)
}
