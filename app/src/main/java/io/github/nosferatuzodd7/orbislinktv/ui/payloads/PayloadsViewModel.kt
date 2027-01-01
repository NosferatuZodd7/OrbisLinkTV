package io.github.nosferatuzodd7.orbislinktv.ui.payloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaConsole
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetup
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FirstAnsweringTransport
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpClient
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.LoaderSender
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadItem
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadOutcome
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadTransport
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsCoordinator
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsEngine
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PendingAction
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.TcpLoaderSender
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * The payload menu for one console. Builds a [PayloadsEngine] over the console's FTP server (2121 on a PS4; on a PS5
 * etaHEN's 1337, else nexHEN's 2121) and loader ports, and exposes the [PayloadsCoordinator]'s state. The transport/loader can be
 * swapped in a preview; the running app uses the real socket clients. Nothing reaches the console until [confirm].
 */
class PayloadsViewModel(
    private val console: Console,
    /** The repository's. */
    isStill: suspend (Console, sure: Boolean) -> Boolean,
    transport: PayloadTransport = if (console.isPs5) {
        // etaHEN serves FTP on 1337, nexHEN on 2121: the first that answers is used.
        FirstAnsweringTransport(listOf(1337, 2121).map { FtpClient(FtpClient.Config(host = console.address, port = it)) })
    } else {
        FtpClient(FtpClient.Config(host = console.address, port = 2121))
    },
    loader: LoaderSender = TcpLoaderSender(),
    /** The enabler that answers now, asked before each reading of the list and each run; null when none said its name. */
    hen: suspend () -> String? = { null },
) : ViewModel() {
    private val coordinator = PayloadsCoordinator(
        PayloadsEngine(
            kind = if (console.isPs5) PayloadLayout.Kind.PS5 else PayloadLayout.Kind.PS4,
            host = console.address,
            transport = transport,
            loader = loader,
            isStill = { runBlocking { isStill(console, true) } },
        ),
        isStill = { isStill(console, true) },
        hen = hen,
    )

    /** Its address when it is a PS5. */
    val ps5: String? = console.address.takeIf { console.isPs5 }

    /** The console itself said that it is a PS4. */
    val knownPs4 = NovaSetup.typeOf(console) == NovaConsole.Ps4

    val state: StateFlow<PayloadsState> = coordinator.state
    val pending: StateFlow<PendingAction?> = coordinator.pending

    private val _message = MutableStateFlow<PayloadOutcome?>(null)

    /** The result of the last confirmed action, for a one-off line; cleared when a new action starts. */
    val message: StateFlow<PayloadOutcome?> = _message.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _message.value = null
        viewModelScope.launch { coordinator.refresh() }
    }

    fun askExecute(item: PayloadItem) {
        _message.value = null
        coordinator.askExecute(item)
    }

    fun askBoot(item: PayloadItem, on: Boolean) {
        _message.value = null
        coordinator.askBoot(item, on)
    }

    fun cancel() = coordinator.cancel()

    fun confirm() {
        viewModelScope.launch { _message.value = coordinator.confirm() }
    }
}
