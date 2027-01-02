// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.novasetup

import androidx.annotation.StringRes
import io.github.nosferatuzodd7.orbislinktv.NOVA_PORT
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.nova.NovaClient
import io.github.nosferatuzodd7.orbislinktv.nova.NovaCredentialStore
import io.github.nosferatuzodd7.orbislinktv.nova.NovaErrorCode
import io.github.nosferatuzodd7.orbislinktv.nova.NovaException
import io.github.nosferatuzodd7.orbislinktv.nova.NovaTransport
import io.github.nosferatuzodd7.orbislinktv.nova.NovaVersion
import io.github.nosferatuzodd7.orbislinktv.nova.Scope
import io.github.nosferatuzodd7.orbislinktv.nova.ServerHello
import io.github.nosferatuzodd7.orbislinktv.novaOffered
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.ConsoleFiles
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpClient
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.LoaderSession
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfig
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfigChoice
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfigException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfigFailure
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaSetting
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.UnlockProbe
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** The name this TV pairs under: the console shows it, and the pairing code is printed for it. */
const val NOVA_CLIENT_NAME = "OrbisLink TV"

enum class NovaStage(@param:StringRes val message: Int) {
    Checking(R.string.nova_stage_checking),
    Downloading(R.string.nova_stage_downloading),
    TurningOn(R.string.nova_stage_turning_on),
    Confirming(R.string.nova_stage_confirming),
    Sending(R.string.nova_stage_sending),
    Starting(R.string.nova_stage_starting),
    Pairing(R.string.nova_stage_pairing),
}

/** The job under way on a console, or how the last one ended, until [NovaSetup.dismiss]. */
sealed interface NovaJob {
    data class Running(val stage: NovaStage, val cancelling: Boolean = false) : NovaJob {
        /** Nothing on the console was touched yet. Past that it goes on to its end: stopping there would leave a NOVA nobody is paired with. */
        val cancellable get() = !cancelling && (stage == NovaStage.Checking || stage == NovaStage.Downloading)
    }

    /** [failure] null: it ended well. [settingsOnly]: NOVA's settings were what it was about, and [wrote] whether they changed. [kept]: the version this TV kept, sent because GitHub could not be reached. [reconnect]: it was that and not Connect, for the answer about the settings: the page that began it may be gone. */
    data class Ended(val failure: NovaSetupException? = null, val settingsOnly: Boolean = false, val wrote: Boolean = false, val kept: String? = null, val reconnect: Boolean = false) : NovaJob
}

/**
 * Puts NOVA on one console whose jailbreak runs, as OrbisLink's `nova_setup.cpp`: a Bridge that answers is used, never
 * sent a second one; else NOVA-HEN's verified file goes to the jailbreak's loader and this TV pairs over that same
 * connection, where the code comes. The code is used and dropped: no log, no state and no error has it. One job at a
 * time, on [io] in [scope], the app's: it goes on when its page is left. Logging in is the page's.
 */
class NovaSetup internal constructor(
    internal val releases: NovaReleases,
    private val store: NovaCredentialStore,
    private val scope: CoroutineScope,
    private val installation: String,
    private val transport: (Console) -> NovaTransport,
    /** The repository's. */
    internal val isStill: suspend (Console, sure: Boolean) -> Boolean,
    private val files: (Console) -> List<ConsoleFiles> = { console ->
        UnlockProbe.ports(console).map { FtpClient(FtpClient.Config(host = console.address, port = it)) }
    },
    private val listens: (Console) -> Boolean? = { listensAt(it.address, NOVA_PORT) },
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val loaderPort: Int = 9021,
    private val probeMs: Long = 1_500,
    private val sendingMs: Long = 120_000,
    private val bridgeWaitMs: Long = 20_000,
    private val codeWaitMs: Long = 10_000,
    private val settle: (Long) -> Unit = Thread::sleep,
    /** Told whether a NOVA runs on the console each time one is looked for, here or on its page. */
    internal val seen: (Console, Boolean) -> Unit = { _, _ -> },
) {
    private val _job = MutableStateFlow<NovaJob?>(null)
    val job: StateFlow<NovaJob?> = _job.asStateFlow()

    /**
     * Connect NOVA with the newest release (or, only when GitHub cannot be reached, the kept file), [turnOn] with the LAN
     * access. [lanAccepted]: the user said yes to NOVA on this console: its origin, its licence and that its traffic is not encrypted. [notices]: ask for their
     * permission, pairing again if this TV is paired; the pairing there is stays until the new one is complete.
     * [choice], here and below: which of NOVA's settings stay, once [NovaSetupFailure.SettingsDiffer] was answered.
     */
    fun connect(
        console: Console,
        lanAccepted: Boolean,
        turnOn: Set<NovaSetting> = emptySet(),
        notices: Boolean = false,
        choice: NovaConfigChoice = NovaConfigChoice.Ask,
    ): Boolean = start(console, NovaStage.Checking) {
        val type = typeOf(console) ?: fail(NovaSetupFailure.UnknownConsole)
        if (!lanAccepted) fail(NovaSetupFailure.LanNotConfirmed)
        bring(console, notices, settings = { change(console, turnOn + NovaSetting.LanAccess, choice) }) {
            at(NovaStage.Downloading)
            try {
                releases.newest(type, ::check)
            } catch (e: NovaSetupException) {
                if (e.failure != NovaSetupFailure.Unreachable || releases.keptTag(type) == null) throw e
                releases.kept(type)
            }
        }
    }

    /**
     * After the console restarted: the kept file again, without the internet nor a new pairing. With LAN access, which
     * "Remove NOVA" on a PC turns off: a NOVA without it starts for the console alone, and nobody here would see it.
     */
    fun reconnect(
        console: Console,
        lanAccepted: Boolean,
        turnOn: Set<NovaSetting> = emptySet(),
        choice: NovaConfigChoice = NovaConfigChoice.Ask,
    ): Boolean = start(console, NovaStage.Checking, reconnect = true) {
        val type = typeOf(console) ?: fail(NovaSetupFailure.UnknownConsole)
        if (!lanAccepted) fail(NovaSetupFailure.LanNotConfirmed)
        if (store.load() == null) fail(NovaSetupFailure.Pairing)
        var lan = true
        try {
            bring(console, notices = false, settings = {
                try {
                    change(console, turnOn + NovaSetting.LanAccess, choice)
                } catch (e: NovaSetupException) {
                    if (e.failure != NovaSetupFailure.JailbreakInactive) throw e // no FTP: they go on waiting
                    lan = false
                    false
                }
            }) { releases.kept(type) }.copy(kept = null) // what was asked for
        } catch (e: NovaSetupException) {
            throw if (!lan && (e.failure == NovaSetupFailure.WrongLoader || e.failure == NovaSetupFailure.NotStartedPs5)) NovaSetupException(NovaSetupFailure.LanUnsure) else e // it may run, for the console alone
        }
    }

    /** Turns NOVA's functions on in the console's settings. One that runs reads them only when it starts again. */
    fun turnOn(console: Console, settings: Set<NovaSetting>, choice: NovaConfigChoice = NovaConfigChoice.Ask): Boolean = start(console, NovaStage.TurningOn) {
        NovaJob.Ended(settingsOnly = true, wrote = change(console, settings, choice))
    }

    fun cancel() {
        while (true) {
            val running = _job.value as? NovaJob.Running ?: return
            if (!running.cancellable || _job.compareAndSet(running, running.copy(cancelling = true))) return
        }
    }

    /** The page has seen how it ended. */
    fun dismiss(ended: NovaJob.Ended) {
        _job.compareAndSet(ended, null)
    }

    private fun start(console: Console, stage: NovaStage, reconnect: Boolean = false, work: suspend () -> NovaJob.Ended): Boolean {
        check(novaOffered()) { "NOVA is for test builds" }
        while (true) {
            val current = _job.value
            if (current is NovaJob.Running) return false
            if (_job.compareAndSet(current, NovaJob.Running(stage))) break
        }
        scope.launch(io) {
            val ended = try {
                if (!isStill(console, false)) fail(NovaSetupFailure.ConsoleSilent)
                work()
            } catch (e: NovaSetupException) {
                NovaJob.Ended(e, settingsOnly = stage == NovaStage.TurningOn, reconnect = reconnect)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                NovaJob.Ended(NovaSetupException(NovaSetupFailure.Unexpected), settingsOnly = stage == NovaStage.TurningOn)
            }
            // Cancelled is not a failure of what it was at.
            _job.value = if ((_job.value as? NovaJob.Running)?.cancelling == true) CANCELLED else ended
        }.invokeOnCompletion { end -> if (end != null) _job.value = CANCELLED }
        return true
    }

    /** On to [stage], unless it was cancelled before. */
    private fun at(stage: NovaStage) {
        while (true) {
            check()
            val running = _job.value as NovaJob.Running
            if (!running.cancelling && _job.compareAndSet(running, running.copy(stage = stage))) return
        }
    }

    private fun check() {
        if ((_job.value as? NovaJob.Running)?.cancelling == true) fail(NovaSetupFailure.Cancelled)
    }

    private suspend fun bring(console: Console, notices: Boolean, settings: () -> Boolean, elf: () -> NovaElf): NovaJob.Ended {
        val client = NovaClient(transport(console), store, NOVA_CLIENT_NAME, requestTimeoutMs = probeMs)
        try {
            val paired = store.load() != null
            if (runs(console, client, paired, notices)) return NovaJob.Ended()
            val nova = elf()
            if (!isStill(console, true)) fail(NovaSetupFailure.ConsoleSilent) // the download may have taken long
            at(NovaStage.TurningOn) // from here on it is not cancelled
            val wrote = settings()
            // The download may have taken long, and another app may have sent one meanwhile.
            if (runs(console, client, paired, notices)) return NovaJob.Ended(wrote = wrote)
            if (!isStill(console, true)) fail(NovaSetupFailure.ConsoleSilent)
            at(NovaStage.Sending)
            val codes = Channel<String>(Channel.CONFLATED)
            val another = AtomicBoolean()
            LoaderSession(console.address, loaderPort, nova.bytes) { line -> if (ANOTHER_RUNS in line) another.set(true) else pairingCode(line)?.let(codes::trySend) }.use { loader ->
                awaitBridge(console, client, loader, nova, another::get)
                if (!paired || notices) pair(console, if (notices) NOTICE_SCOPES else emptyList(), codes)
            }
            return NovaJob.Ended(wrote = wrote, kept = nova.tag.takeIf { nova.kept })
        } finally {
            client.disconnect()
        }
    }

    /** True: one answers that this TV is paired with, and nothing is to be sent. */
    private suspend fun runs(console: Console, client: NovaClient, paired: Boolean, notices: Boolean): Boolean {
        try {
            client.connect()
            seen(console, true)
        } catch (e: NovaException) {
            // Only a port nobody listens on is no NOVA; anything else may be one that is full, slow, or not understood here.
            val there = if (e.code == NovaErrorCode.TRANSPORT_ERROR && e.retryAfterMs == null) listens(console) else true
            if (there == false) return false
            fail(if (there == null && !answersFtp(console)) NovaSetupFailure.JailbreakInactive else NovaSetupFailure.Occupied)
        }
        if (!paired) fail(NovaSetupFailure.StartedElsewhere)
        if (notices) fail(NovaSetupFailure.StillRunning)
        return true
    }

    private fun answersFtp(console: Console) = files(console).any {
        try {
            it.list("/")
            true
        } catch (e: FtpException) {
            e.final
        }
    }

    private suspend fun awaitBridge(console: Console, client: NovaClient, loader: LoaderSession, nova: NovaElf, another: () -> Boolean) {
        // A slow network takes its time: only what does not move at all is given up.
        withTimeoutOrNull(sendingMs) { while (!loader.sent && loader.error == null) delay(50) }
        at(NovaStage.Starting)
        var hello: ServerHello? = null
        withTimeoutOrNull(bridgeWaitMs) {
            while (hello == null) {
                if (loader.error != null) fail(NovaSetupFailure.PortClosed)
                val ended = another()
                if (ended) delay(1_000) // another app's, sent in the same second, may still be starting
                try {
                    hello = client.connect()
                } catch (_: NovaException) {
                    if (ended) return@withTimeoutOrNull
                    delay(300)
                }
            }
        }
        val answered = hello?.also { seen(console, true) } ?: fail(
            when {
                another() -> NovaSetupFailure.RunsUnseen
                !loader.sent -> NovaSetupFailure.PortClosed
                console.isPs5 -> NovaSetupFailure.NotStartedPs5
                else -> NovaSetupFailure.WrongLoader
            },
        )
        val sent = NovaReleases.version(nova.tag)?.copy(dev = null)
        val running = NovaVersion.parse(answered.bridgeVersion)?.copy(dev = null)
        if (sent != null && running != null && running < sent) fail(NovaSetupFailure.OldElf)
    }

    private suspend fun pair(console: Console, scopes: List<Scope>, codes: Channel<String>) {
        at(NovaStage.Pairing)
        // Of its own: the console takes longer to give a code than to say that it is there.
        val client = NovaClient(transport(console), store, NOVA_CLIENT_NAME)
        try {
            client.connect()
            codes.tryReceive() // one given before this was asked for
            // On the screen, only a person can read it: that is the page's Pair.
            if (client.beginPairing(scopes).codeOnScreen) fail(NovaSetupFailure.NoCode)
            client.completePairing(withTimeoutOrNull(codeWaitMs) { codes.receive() } ?: fail(NovaSetupFailure.NoCode))
        } catch (_: NovaException) {
            fail(NovaSetupFailure.Pairing)
        } catch (_: IOException) {
            fail(NovaSetupFailure.NotStored) // the Keystore or the disk
        } finally {
            client.disconnect()
        }
    }

    private fun change(console: Console, settings: Set<NovaSetting>, choice: NovaConfigChoice): Boolean {
        for (server in files(console)) {
            try {
                return NovaConfig(server, installation, isStill = { runBlocking { isStill(console, true) } }, confirming = { at(NovaStage.Confirming) }, pause = settle).turnOn(settings, choice)
            } catch (e: NovaConfigException) {
                when (e.failure) {
                    NovaConfigFailure.NoAnswer -> Unit // the next port
                    NovaConfigFailure.Refused -> fail(NovaSetupFailure.ConfigRefused)
                    NovaConfigFailure.Differs -> fail(NovaSetupFailure.SettingsDiffer)
                    NovaConfigFailure.NotKept -> fail(NovaSetupFailure.SettingsNotKept)
                    NovaConfigFailure.Failed -> fail(NovaSetupFailure.Files)
                }
            }
        }
        fail(NovaSetupFailure.JailbreakInactive)
    }

    companion object {
        private val CANCELLED = NovaJob.Ended(NovaSetupException(NovaSetupFailure.Cancelled))
        internal val NOTICE_SCOPES = Scope.TV_DEFAULTS + Scope.NOTIFY_CONSOLE
        private val CODE_LINE = Regex("NOVA pairing code for '${Regex.escape(NOVA_CLIENT_NAME)}': ([0-9]{6})\\s*$")

        /** What a second NOVA prints before it ends (NOVA-HEN's `runtime.cpp`). */
        private const val ANOTHER_RUNS = "NOVA is already running with this data directory"

        private fun fail(failure: NovaSetupFailure): Nothing = throw NovaSetupException(failure)

        /** Its type as the console itself said: one that never did gets nothing ([Console.isPs5] is then only a guess). */
        internal fun typeOf(console: Console): NovaConsole? = when {
            console.systemVersion.isBlank() -> null
            console.isPs5 -> NovaConsole.Ps5
            else -> NovaConsole.Ps4
        }

        /** Whether anything takes a connection there, whatever it says next; null when nobody even refused it: it is off, or too busy. */
        internal fun listensAt(host: String, port: Int): Boolean? = try {
            Socket().use { it.connect(InetSocketAddress(host, port), 1_500) }
            true
        } catch (_: SocketTimeoutException) {
            null
        } catch (_: IOException) {
            false
        }

        /** The code in a line of the loader's output, only one for this app's name. */
        internal fun pairingCode(line: String): String? = CODE_LINE.find(line)?.groupValues?.get(1)
    }
}
