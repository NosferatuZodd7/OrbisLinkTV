package io.github.nosferatuzodd7.orbislinktv.ui.nova

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.nova.NovaClient
import io.github.nosferatuzodd7.orbislinktv.nova.NovaCredentialStore
import io.github.nosferatuzodd7.orbislinktv.nova.NovaErrorCode
import io.github.nosferatuzodd7.orbislinktv.nova.NovaEvent
import io.github.nosferatuzodd7.orbislinktv.nova.NovaException
import io.github.nosferatuzodd7.orbislinktv.nova.NovaState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Where the NOVA page is: what it shows and which control has the focus. */
enum class NovaStep { Connecting, Unpaired, EnterCode, Ready, Failed }

/** What the Bridge reports (PROTOCOL.md §6): null when this pairing may not read it or the Bridge does not send it. */
data class NovaStatus(
    val firmware: String? = null,
    val platform: String? = null,
    val bridgeVersion: String? = null,
    val provider: String? = null,
    val health: String? = null,
    val uptimeMs: Long? = null,
    val connections: Int? = null,
)

/** One line of the events list: the time part of the event's timestamp, its name, and a short detail when it has one. */
data class NovaEventLine(val time: String, val name: String, val detail: String)

data class NovaUiState(
    val step: NovaStep = NovaStep.Connecting,
    val busy: Boolean = false,
    val error: NovaErrorCode? = null,
    val status: NovaStatus = NovaStatus(),
    val events: List<NovaEventLine> = emptyList(),
)

/**
 * The NOVA page of one console, read-only: connects to its Bridge, pairs once with the code the console shows (the
 * credential goes to [store] only, through [client]), logs in, reads info, status and health, and lists the latest
 * events. Nothing here changes the console.
 */
class NovaViewModel(
    private val client: NovaClient,
    private val store: NovaCredentialStore,
    // The credential store reads a file and the Keystore: off the main thread.
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _state = MutableStateFlow(NovaUiState())
    val state: StateFlow<NovaUiState> = _state.asStateFlow()

    /** The client's own connection state, for the page's state line. */
    val connection: StateFlow<NovaState> = client.state

    init {
        viewModelScope.launch { client.events.collect(::add) }
        viewModelScope.launch {
            // A connection that drops while the page shows a live session: say so and offer to reconnect.
            client.state.collect { s ->
                val lost = (s as? NovaState.Failed)?.error?.code ?: NovaErrorCode.TRANSPORT_ERROR.takeIf { s == NovaState.Disconnected }
                if (lost != null) _state.update { if (it.step == NovaStep.Ready) it.copy(step = NovaStep.Failed, error = lost) else it }
            }
        }
        start()
    }

    /** Connects; logs in when this TV is already paired, else asks to pair. Also the page's Try again. */
    fun start() = run(NovaStep.Connecting) {
        client.connect()
        if (store.load() == null) _state.update { it.copy(step = NovaStep.Unpaired) } else login()
    }

    /** Asks the console for a pairing code; it shows the code on its screen (and the loader's output). */
    fun pair() = run {
        client.beginPairing()
        _state.update { it.copy(step = NovaStep.EnterCode) }
    }

    fun submitCode(code: String) = run {
        try {
            client.completePairing(code)
        } catch (e: NovaException) {
            when (e.code) {
                // A wrong code (or not 6 digits): type it again. An expired pairing: ask for a new code.
                NovaErrorCode.UNAUTHENTICATED, NovaErrorCode.INVALID_REQUEST -> return@run fail(NovaStep.EnterCode, e)
                NovaErrorCode.NOT_FOUND -> return@run fail(NovaStep.Unpaired, e)
                else -> throw e
            }
        }
        login()
    }

    /** Reads info, status and health again. */
    fun refresh() = run { readStatus() }

    private suspend fun login() {
        try {
            client.login()
        } catch (e: NovaException) {
            // The console no longer accepts this TV (revoked, or paired again elsewhere): pair again.
            if (e.code == NovaErrorCode.UNAUTHENTICATED) return fail(NovaStep.Unpaired, e)
            throw e
        }
        client.subscribe(listOf("*"))
        readStatus()
        _state.update { it.copy(step = NovaStep.Ready, error = null) }
    }

    private suspend fun readStatus() {
        val info = read("system.getInfo")
        val status = read("system.getStatus")
        val health = read("system.getHealth")
        val provider = info?.optJSONObject("provider")
        _state.update {
            it.copy(
                status = NovaStatus(
                    firmware = info?.text("firmware"),
                    platform = info?.text("platform"),
                    bridgeVersion = info?.text("bridge_version") ?: client.serverHello()?.bridgeVersion,
                    provider = provider?.let { p -> listOfNotNull(p.text("name"), p.text("version")).joinToString(" ").ifEmpty { null } },
                    health = health?.text("status"),
                    uptimeMs = status?.takeIf { s -> s.has("uptime_ms") }?.optLong("uptime_ms"),
                    connections = status?.takeIf { s -> s.has("connections") }?.optInt("connections"),
                ),
            )
        }
    }

    // A field this pairing may not read, or this Bridge does not have, is left out rather than failing the page.
    private suspend fun read(method: String): JSONObject? = try {
        client.call(method)
    } catch (e: NovaException) {
        if (e.code == NovaErrorCode.SESSION_EXPIRED || e.code == NovaErrorCode.TRANSPORT_ERROR) throw e
        null
    }

    private fun add(event: NovaEvent) {
        val p = event.payload
        val detail = p.text("message") ?: p.text("name") ?: p.text("title_id") ?: ""
        val line = NovaEventLine(event.ts.substringAfter('T').take(8), event.event, detail)
        _state.update { it.copy(events = (listOf(line) + it.events).take(MAX_EVENTS)) }
    }

    private fun fail(step: NovaStep, e: NovaException) = _state.update { it.copy(step = step, error = e.code) }

    // One action at a time; a NovaException ends it on the Failed step with its code, which the page explains.
    private fun run(step: NovaStep? = null, block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, step = step ?: it.step) }
        viewModelScope.launch(io) {
            try {
                block()
            } catch (e: NovaException) {
                fail(NovaStep.Failed, e)
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    override fun onCleared() = client.disconnect()

    private companion object {
        const val MAX_EVENTS = 8

        fun JSONObject.text(key: String): String? = optString(key).takeIf { has(key) && !isNull(key) && it.isNotBlank() }?.take(64)
    }
}
