// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** What the payload screen is showing. */
sealed interface PayloadsState {
    object Loading : PayloadsState
    data class Ready(
        val items: List<PayloadItem>,
        val unreachableFolders: List<String>,
        val searchedFolders: List<String> = emptyList(),
        val missingFolders: List<String> = emptyList(),
        val activator: PayloadLayout.Activator = PayloadLayout.Activator.UNKNOWN,
    ) : PayloadsState

    /** The whole scan failed (the console could not be reached at all). */
    object Error : PayloadsState
}

/** An action waiting for the user to confirm; nothing touches the console until [PayloadsCoordinator.confirm]. */
sealed interface PendingAction {
    val item: PayloadItem

    data class Execute(override val item: PayloadItem) : PendingAction
    data class Boot(override val item: PayloadItem, val on: Boolean) : PendingAction
}

/** The result of a confirmed action, for a one-off message to the user (no console address ever included). */
sealed interface PayloadOutcome {
    val name: String

    data class Executed(override val name: String) : PayloadOutcome
    /** No loader of the console's activator takes the file. */
    data class ExecuteNotSupported(override val name: String) : PayloadOutcome
    /** Nothing answered on [port]. */
    data class ExecutePortClosed(override val name: String, val port: Int) : PayloadOutcome
    /** What listens on [port] did not take the whole file. */
    data class ExecuteCut(override val name: String, val port: Int) : PayloadOutcome
    data class ExecuteFailed(override val name: String) : PayloadOutcome
    /** The console did not say who it is, or is another one: nothing was sent nor changed. */
    data class NoAnswer(override val name: String) : PayloadOutcome
    /** [startsAnyway]: in [PayloadLayout.ONIONHEN_PLUGINS], where being off promises nothing. [leftOf]: the item's. */
    data class BootChanged(override val name: String, val on: Boolean, val startsAnyway: Boolean = false, val leftOf: String? = null) : PayloadOutcome
    data class BootNotSupported(override val name: String) : PayloadOutcome
    data class BootFailed(override val name: String) : PayloadOutcome
}

/**
 * Drives the payload menu: loads the list, and runs "Executar" / "Arrancar no boot" only after the user confirms.
 * Nothing reaches the console on its own — [askExecute]/[askBoot] merely arm a [pending] action with a safe default
 * (the UI focuses Cancel), and [confirm] is what calls the [PayloadsEngine]. State lives in flows the UI observes; the
 * confirm/cancel/not-supported decisions are plain and tested on the JVM. One action at a time: arming clears any
 * earlier one, and confirm consumes it before any blocking work so a double tap cannot run it twice.
 */
class PayloadsCoordinator(
    private val engine: PayloadsEngine,
    /** As [PayloadsEngine]'s, which asks it again before each change. */
    private val isStill: suspend () -> Boolean,
    /** For the blocking FTP/loader calls. */
    private val blocking: CoroutineDispatcher = Dispatchers.IO,
    /** Whether what [hen] said last is known, and not only the likeliest. */
    private val sure: () -> Boolean = { true },
    /** Asks the console, before each reading and each run, which enabler runs: it may have restarted under another ([PayloadsEngine.loadCatalog]). */
    private val hen: suspend () -> String? = { null },
) {
    private val _state = MutableStateFlow<PayloadsState>(PayloadsState.Loading)
    val state: StateFlow<PayloadsState> = _state.asStateFlow()

    private val _pending = MutableStateFlow<PendingAction?>(null)
    val pending: StateFlow<PendingAction?> = _pending.asStateFlow()

    /** The enabler the list was last read under. */
    private var readUnder: String? = null

    /** (Re)reads the payloads on the console. */
    suspend fun refresh() = read(hen)

    private suspend fun read(ask: suspend () -> String?) {
        _state.value = PayloadsState.Loading
        _state.value = try {
            val name = ask()
            readUnder = name
            val catalog = withContext(blocking) { engine.loadCatalog(name, sure()) }
            // No folder answered: the console's FTP server is off or out of reach, not "no payloads".
            if (catalog.searchedFolders.isNotEmpty() && catalog.unreachableFolders.size == catalog.searchedFolders.size) PayloadsState.Error
            else PayloadsState.Ready(catalog.items, catalog.unreachableFolders, catalog.searchedFolders, catalog.missingFolders, catalog.activator)
        } catch (e: Exception) {
            PayloadsState.Error
        }
    }

    fun askExecute(item: PayloadItem) {
        _pending.value = PendingAction.Execute(item)
    }

    fun askBoot(item: PayloadItem, on: Boolean) {
        _pending.value = PendingAction.Boot(item, on)
    }

    /** The user backed out of the confirmation: nothing is sent. */
    fun cancel() {
        _pending.value = null
    }

    /**
     * Runs the pending action and returns its outcome for a one-off message, or null if nothing was pending (e.g. a
     * second confirm after the first already consumed it). The caller shows the message; the console address never
     * leaves this layer.
     */
    suspend fun confirm(): PayloadOutcome? {
        val action = _pending.value ?: return null
        _pending.value = null
        if (!isStill()) return PayloadOutcome.NoAnswer(action.item.name)
        return when (action) {
            is PendingAction.Execute -> {
                // The console may have restarted under another enabler since the list was read, and the port is that one's.
                val now = hen()
                if (now != readUnder) read { now }
                val item = (_state.value as? PayloadsState.Ready)?.items?.firstOrNull { it.path == action.item.path }
                    ?: return PayloadOutcome.ExecuteFailed(action.item.name)
                when (val result = withContext(blocking) { engine.execute(item) }) {
                    is ExecuteResult.Sent -> PayloadOutcome.Executed(item.name)
                    is ExecuteResult.Failed -> when (result.why) {
                        RunFailure.NOT_SUPPORTED -> PayloadOutcome.ExecuteNotSupported(item.name)
                        RunFailure.PORT_CLOSED -> PayloadOutcome.ExecutePortClosed(item.name, item.port!!)
                        RunFailure.CUT -> PayloadOutcome.ExecuteCut(item.name, item.port!!)
                        RunFailure.FETCH -> PayloadOutcome.ExecuteFailed(item.name)
                        RunFailure.NO_ANSWER -> PayloadOutcome.NoAnswer(item.name)
                    }
                }
            }
            is PendingAction.Boot -> {
                val result = withContext(blocking) { engine.setBoot(action.item, action.on) }
                // Also after a failure: the console may have made the change, or part of it, all the same.
                if (result !is BootResult.NotSupported) refresh()
                when (result) {
                    is BootResult.Changed -> PayloadOutcome.BootChanged(action.item.name, result.on, action.item.folderId == PayloadLayout.ONIONHEN_PLUGINS, action.item.leftOf)
                    is BootResult.NotSupported -> PayloadOutcome.BootNotSupported(action.item.name)
                    is BootResult.Failed -> PayloadOutcome.BootFailed(action.item.name)
                }
            }
        }
    }
}
