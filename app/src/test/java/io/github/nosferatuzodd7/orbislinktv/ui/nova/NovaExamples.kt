package io.github.nosferatuzodd7.orbislinktv.ui.nova

import io.github.nosferatuzodd7.orbislinktv.nova.DiskSpace
import io.github.nosferatuzodd7.orbislinktv.nova.Scope
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaChoices
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaConsole
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaFunction
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaOffer
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelFacts
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetupFailure
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaStage
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaSetting

/** The NOVA page's states, all made up, as [NovaViewModel] would give them. */
internal object NovaExamples {
    val ps4 = Console("0A1B2C3D4E60", "Sala PS4", "192.0.2.10", ConsoleState.Ready, isPs5 = false, systemVersion = "11000000")
    val ps5 = Console("0A1B2C3D4E61", "Quarto PS5", "192.0.2.24", ConsoleState.Ready, isPs5 = true, systemVersion = "08000000")

    private val disks = listOf(
        NovaDisk("internal", DiskSpace(120_400_000_000, 395_200_000_000)),
        NovaDisk("external", null),
        NovaDisk("usb0", DiskSpace(41_700_000_000, 58_600_000_000)),
    )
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
    val justConnected = connected.copy(note = NovaNote(R.string.nova_connected, error = false, stays = true))
    val reading = connected.copy(disks = emptyList())
    val bothOff = connected.copy(choices = NovaChoices(lanAccepted = true), space = NovaFunction.Off, notices = NovaFunction.Off, disks = emptyList())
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
    val inexact = connected.copy(facts = session.copy(running = null, kept = null))
    val older = connected.copy(facts = session.copy(running = null, kept = null), space = NovaFunction.Missing, notices = NovaFunction.Missing, disks = emptyList(), choices = NovaChoices())
    val permission = connected.copy(granted = Scope.TV_DEFAULTS.toSet(), notices = NovaFunction.Refused)
    val silent = connected.copy(step = NovaStep.Failed, note = silence, facts = paired, disks = disks.map { it.copy(space = null, read = false) })
    val silentWaiting = silent.copy(choices = waiting.choices, disks = emptyList())
    val silentNewer = silent.copy(facts = paired.copy(kept = "v0.1.0-dev.4"))
    val notConnected = NovaUiState(NovaStep.Failed, note = silence, facts = NovaPanelFacts(newest = "v0.1.0-dev.5"))
    val unpaired = NovaUiState(NovaStep.Unpaired, facts = NovaPanelFacts(answers = true, running = "0.1.0-dev.5", runningBase = "0.1.0"))
    val noScreen = unpaired.copy(note = NovaNote(R.string.nova_pair_no_screen, stays = true))
    val refused = connected.copy(step = NovaStep.Unpaired, note = NovaNote(R.string.nova_error_unpaired), facts = session.copy(session = false, failed = true, refused = true), space = null, notices = null, disks = emptyList())
    val failed = silent.copy(note = NovaNote(NovaSetupFailure.PortClosed.message), facts = paired.copy(failed = true))
    val asking = connected.copy(acting = true)
    val opening = NovaUiState(acting = true)
    val downloading = notConnected.copy(note = null, stage = NovaStage.Downloading, cancellable = true)
    val cancelling = downloading.copy(cancellable = false, cancelling = true)
    val cancelled = silent.copy(note = NovaNote(NovaSetupFailure.Cancelled.message, error = false))
    val sending = notConnected.copy(note = null, stage = NovaStage.Sending)
    val offer = notConnected.copy(note = null, offer = NovaOffer(NovaConsole.Ps4, "v0.1.0-dev.5", "a".repeat(64), 1_840_000, "https://example.invalid/"))
    fun code(endsInMs: Long = 107_000) = unpaired.copy(step = NovaStep.EnterCode, code = NovaCode(endsAt = System.nanoTime() / 1_000_000 + endsInMs))
    fun wrongCode() = code().let { it.copy(note = NovaNote(R.string.nova_error_wrong_code), code = it.code.copy(triesLeft = 2)) }
    fun checkingCode() = code().copy(acting = true)

    /** Every state the page itself shows, with the label its main button has. */
    val pages = listOf(
        "connected" to connected to R.string.nova_check_again,
        "justConnected" to justConnected to R.string.nova_check_again,
        "reading" to reading to R.string.nova_check_again,
        "bothOff" to bothOff to R.string.nova_check_again,
        "waiting" to waiting to R.string.nova_check_again,
        "waitingUnwritten" to waitingUnwritten to R.string.nova_check_again,
        "waitingRefused" to waitingRefused to R.string.nova_pair,
        "stillRunning" to stillRunning to R.string.nova_pair,
        "update" to update to R.string.nova_check_again,
        "inexact" to inexact to R.string.nova_check_again,
        "older" to older to R.string.nova_check_again,
        "permission" to permission to R.string.nova_pair,
        "silent" to silent to R.string.nova_reconnect,
        "silentWaiting" to silentWaiting to R.string.nova_reconnect,
        "silentNewer" to silentNewer to R.string.nova_update,
        "notConnected" to notConnected to R.string.nova_connect,
        "unpaired" to unpaired to R.string.nova_pair,
        "noScreen" to noScreen to R.string.nova_pair,
        "refused" to refused to R.string.nova_pair,
        "failed" to failed to R.string.nova_reconnect,
        "opening" to opening to R.string.payloads_back,
        "downloading" to downloading to R.string.consoles_add_cancel,
        "cancelling" to cancelling to R.string.payloads_back,
        "cancelled" to cancelled to R.string.nova_reconnect,
        "sending" to sending to R.string.payloads_back,
    ).map { (named, label) -> Triple(named.first, named.second, label) }
}
