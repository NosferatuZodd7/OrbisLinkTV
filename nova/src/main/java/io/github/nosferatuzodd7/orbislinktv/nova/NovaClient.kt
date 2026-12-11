package io.github.nosferatuzodd7.orbislinktv.nova

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * The NOVA protocol client (PROTOCOL.md v1.0). Drives the state machine
 * Disconnected → Connecting → Pairing → Paired → LoggingIn → Ready, over a [NovaTransport]. Suspend functions bridge
 * the transport's callback thread with coroutines; failures surface as [NovaException] with a typed [NovaErrorCode].
 *
 * Flow: [connect] (awaits the server hello, negotiates the version). Then either [beginPairing] + [completePairing]
 * for a new device, or [login] with a stored credential. Once [NovaState.Ready], use [call], [subscribe],
 * [unsubscribe]; events arrive on [events]. The secret is never logged.
 */
class NovaClient(
    private val transport: NovaTransport,
    private val store: NovaCredentialStore,
    private val clientName: String,
    private val clientKind: ClientKind = ClientKind.TV,
    private val requestTimeoutMs: Long = 10_000,
) : NovaTransport.Listener {

    private val _state = MutableStateFlow<NovaState>(NovaState.Disconnected)
    val state: StateFlow<NovaState> = _state.asStateFlow()

    // At-most-once per connection (§2); drop oldest rather than block the transport thread.
    private val _events = MutableSharedFlow<NovaEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<NovaEvent> = _events.asSharedFlow()

    private val pending = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val idSeq = AtomicInteger(0)
    private val seq = AtomicLong(0)
    private val seenEventIds = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    @Volatile private var helloDeferred: CompletableDeferred<ServerHello>? = null
    @Volatile private var hello: ServerHello? = null
    @Volatile private var sessionKey: ByteArray? = null
    @Volatile private var manifest: List<Capability>? = null
    @Volatile private var pairingId: String? = null
    @Volatile private var pairingNonce: String? = null

    /** The server hello once connected, else null. */
    fun serverHello(): ServerHello? = hello

    /** The capability manifest from the last successful login, else null. */
    fun capabilityManifest(): List<Capability>? = manifest

    /**
     * Opens the connection, waits for the `hello` event and checks the server offers a 1.x protocol (§2, §4.3).
     * @throws NovaException [NovaErrorCode.TRANSPORT_ERROR] if the connection fails, [NovaErrorCode.UNSUPPORTED_VERSION]
     *   if no compatible protocol is offered.
     */
    suspend fun connect(): ServerHello {
        val d = CompletableDeferred<ServerHello>()
        helloDeferred = d
        _state.value = NovaState.Connecting
        transport.connect(this)
        val h = try {
            withTimeout(requestTimeoutMs) { d.await() }
        } catch (e: TimeoutCancellationException) {
            fail(NovaException(NovaErrorCode.TRANSPORT_ERROR, "no hello before timeout", retryable = true))
            throw NovaException(NovaErrorCode.TRANSPORT_ERROR, "no hello before timeout", retryable = true)
        }
        if (h.protocolVersions.none { it.startsWith("1.") }) {
            val ex = NovaException(NovaErrorCode.UNSUPPORTED_VERSION, "server offers ${h.protocolVersions}")
            _state.value = NovaState.Failed(ex)
            throw ex
        }
        hello = h
        return h
    }

    /**
     * Sends `auth.pair.begin`; the console then shows a 6-digit code. Moves to [NovaState.Pairing] (awaitingCode).
     * @return `expires_in_ms` for the pairing.
     */
    suspend fun beginPairing(requestedScopes: List<Scope> = emptyList()): Long {
        val nonce = NovaCrypto.randomNonce()
        val params = JSONObject()
            .put("client_name", clientName)
            .put("client_kind", clientKind.wire)
            .put("client_nonce", nonce)
        if (requestedScopes.isNotEmpty()) params.put("requested_scopes", JSONArray(requestedScopes.map { it.name }))
        val result = sendAndAwait(unsigned("auth.pair.begin", params))
        pairingId = result.getString("pairing_id")
        pairingNonce = nonce
        _state.value = NovaState.Pairing(awaitingCode = true)
        return result.optLong("expires_in_ms")
    }

    /**
     * Completes pairing with the [code] shown on the console, stores the returned credential and moves to
     * [NovaState.Paired]. An unknown or expired pairing is [NovaErrorCode.NOT_FOUND]; a wrong code is
     * [NovaErrorCode.UNAUTHENTICATED] (§4.2).
     */
    suspend fun completePairing(code: String): DeviceCredential {
        val id = pairingId ?: throw NovaException(NovaErrorCode.PROTOCOL_ERROR, "pairing not begun")
        val nonce = pairingNonce ?: throw NovaException(NovaErrorCode.PROTOCOL_ERROR, "pairing not begun")
        val proof = NovaCrypto.pairingProof(code, id, nonce)
        val result = sendAndAwait(unsigned("auth.pair.complete", JSONObject().put("pairing_id", id).put("proof", proof)))
        val credential = DeviceCredential(
            deviceId = result.getString("device_id"),
            deviceSecret = result.getString("device_secret"),
            grantedScopes = NovaMessages.scopeSet(result, "granted_scopes"),
        )
        store.save(credential)
        pairingId = null
        pairingNonce = null
        _state.value = NovaState.Paired
        return credential
    }

    /**
     * Logs in with the stored credential and the hello's `server_nonce`, derives the session key and moves to
     * [NovaState.Ready] with the granted scopes and capability manifest (§4.3). A wrong or revoked credential is
     * [NovaErrorCode.UNAUTHENTICATED].
     */
    suspend fun login(): NovaState.Ready {
        val credential = store.load() ?: throw NovaException(NovaErrorCode.UNAUTHENTICATED, "no stored credential")
        val h = hello ?: throw NovaException(NovaErrorCode.TRANSPORT_ERROR, "not connected")
        _state.value = NovaState.LoggingIn
        val nonce = NovaCrypto.randomNonce()
        val proof = NovaCrypto.loginProof(credential.deviceSecret, h.serverNonce, nonce)
        val params = JSONObject()
            .put("device_id", credential.deviceId)
            .put("client_nonce", nonce)
            .put("proof", proof)
        val result = sendAndAwait(unsigned("auth.login", params))
        sessionKey = NovaCrypto.sessionKey(credential.deviceSecret, h.serverNonce, nonce)
        seq.set(0)
        val caps = result.optJSONArray("capabilities")?.let { NovaMessages.parseCapabilities(it) } ?: emptyList()
        manifest = caps
        val ready = NovaState.Ready(NovaMessages.scopeSet(result, "granted_scopes"), caps)
        _state.value = ready
        return ready
    }

    /**
     * A signed request (seq + mac, §4.3); requires [NovaState.Ready]. Returns the response `result` object.
     * shortcut: a non-object result (e.g. the `null` of games.getActive) comes back as an empty object; add a raw
     * variant when a scalar/null-returning method is needed.
     */
    suspend fun call(method: String, params: JSONObject = JSONObject()): JSONObject {
        val key = sessionKey ?: throw NovaException(NovaErrorCode.UNAUTHENTICATED, "not logged in")
        val id = nextId()
        return sendAndAwait(NovaMessages.signed(id, method, params, seq.incrementAndGet(), key), id)
    }

    /** `system.getCapabilities` (§5), parsed. */
    suspend fun getCapabilities(): List<Capability> =
        NovaMessages.parseCapabilities(call("system.getCapabilities").getJSONArray("capabilities")).also { manifest = it }

    /** Adds event [patterns] to this connection's subscription set (§8); returns the full set after the call. */
    suspend fun subscribe(patterns: List<String>): Set<String> {
        require(patterns.size in 1..32) { "subscribe takes 1..32 patterns" }
        return NovaMessages.stringSet(call("events.subscribe", JSONObject().put("events", JSONArray(patterns))), "subscribed")
    }

    /** Removes event [patterns] (or all, when null) from this connection's set (§8); returns the remaining set. */
    suspend fun unsubscribe(patterns: List<String>? = null): Set<String> {
        val params = JSONObject()
        if (patterns != null) {
            require(patterns.size in 1..32) { "unsubscribe takes 1..32 patterns" }
            params.put("events", JSONArray(patterns))
        }
        return NovaMessages.stringSet(call("events.unsubscribe", params), "subscribed")
    }

    /** Closes the connection and resets to [NovaState.Disconnected]. */
    fun disconnect() {
        transport.close()
        failAllPending(NovaException(NovaErrorCode.TRANSPORT_ERROR, "client disconnected"))
        sessionKey = null
        hello = null
        helloDeferred = null
        seenEventIds.clear()
        _state.value = NovaState.Disconnected
    }

    // --- transport callbacks (transport thread) ---

    override fun onOpen() {
        // Readiness is driven by the hello event, not by the socket opening.
    }

    override fun onMessage(text: String) {
        val o = try {
            JSONObject(text)
        } catch (e: JSONException) {
            return // unparseable, or an id:null error we cannot correlate
        }
        if (o.optString("type") == "event") {
            handleEvent(o)
            return
        }
        if (o.isNull("id")) return
        val id = o.optString("id")
        if (id.isEmpty()) return
        val d = pending.remove(id) ?: return
        when (o.optString("status")) {
            "success" -> d.complete(o.optJSONObject("result") ?: JSONObject())
            "error" -> {
                val ex = NovaMessages.parseError(o.optJSONObject("error") ?: JSONObject())
                d.completeExceptionally(ex)
                if (ex.code == NovaErrorCode.SESSION_EXPIRED) _state.value = NovaState.Failed(ex)
            }
            else -> d.completeExceptionally(NovaException(NovaErrorCode.PROTOCOL_ERROR, "response without status"))
        }
    }

    override fun onClosed(code: Int, reason: String) {
        failAllPending(NovaException(NovaErrorCode.TRANSPORT_ERROR, "connection closed ($code)"))
        sessionKey = null
        if (_state.value !is NovaState.Failed) _state.value = NovaState.Disconnected
    }

    override fun onFailure(error: Throwable) {
        fail(NovaException(NovaErrorCode.TRANSPORT_ERROR, error.message ?: "transport failure", retryable = true, cause = error))
    }

    private fun handleEvent(o: JSONObject) {
        if (o.optString("event") == "hello") {
            val d = helloDeferred ?: return
            try {
                d.complete(NovaMessages.parseHello(o))
            } catch (e: JSONException) {
                d.completeExceptionally(NovaException(NovaErrorCode.PROTOCOL_ERROR, "malformed hello"))
            }
            return
        }
        val event = try {
            NovaMessages.parseEvent(o)
        } catch (e: JSONException) {
            return
        }
        if (seenEventIds.add(event.eventId)) _events.tryEmit(event)
    }

    private fun fail(ex: NovaException) {
        helloDeferred?.let { if (!it.isCompleted) it.completeExceptionally(ex) }
        failAllPending(ex)
        sessionKey = null
        _state.value = NovaState.Failed(ex)
    }

    private fun failAllPending(ex: NovaException) {
        pending.keys.toList().forEach { pending.remove(it)?.completeExceptionally(ex) }
    }

    private fun nextId(): String = "c-${idSeq.incrementAndGet()}"

    private fun unsigned(method: String, params: JSONObject): Pair<String, String> {
        val id = nextId()
        return id to NovaMessages.unsigned(id, method, params)
    }

    private suspend fun sendAndAwait(request: Pair<String, String>): JSONObject = sendAndAwait(request.second, request.first)

    private suspend fun sendAndAwait(text: String, id: String): JSONObject {
        val d = CompletableDeferred<JSONObject>()
        pending[id] = d
        return try {
            transport.send(text)
            withTimeout(requestTimeoutMs) { d.await() }
        } catch (e: TimeoutCancellationException) {
            throw NovaException(NovaErrorCode.DEADLINE_EXCEEDED, "no response for $id", retryable = true)
        } finally {
            pending.remove(id)
        }
    }
}
