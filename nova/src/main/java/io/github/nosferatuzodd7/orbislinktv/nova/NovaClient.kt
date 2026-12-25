package io.github.nosferatuzodd7.orbislinktv.nova

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * The NOVA protocol client (PROTOCOL.md v1.0). Drives the state machine
 * Disconnected → Connecting → Connected → Pairing → Paired → LoggingIn → Ready, over a [NovaTransport]. Suspend
 * functions bridge the transport's callback thread with coroutines; failures surface as [NovaException] with a typed
 * [NovaErrorCode], and no untyped exception driven by server data crosses the public API.
 *
 * Flow: [connect] (awaits the server hello, negotiates the version). Then either [beginPairing] + [completePairing]
 * for a new device, or [login] with a stored credential. Once [NovaState.Ready], use [call], [subscribe],
 * [unsubscribe]; events arrive on [events]. The secret is never logged.
 *
 * One connection is one generation: every [connect] invalidates any earlier connection, and a close, failure or
 * timeout clears the hello, session key and manifest so stale state can never be mistaken for a live session.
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

    // Connection-scoped de-dup, bounded to the last DEDUP_WINDOW ids (the Bridge's ids are unique per start, so only a
    // short window can collide). Cleared on connect and close. Guarded by seenLock; LinkedHashMap is not thread-safe.
    private val seenLock = Any()
    private val seenEventIds = object : LinkedHashMap<String, Boolean>(16, 0.75f, false) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > DEDUP_WINDOW
    }

    // Serializes "take seq → sign → register pending → send" so the wire seq order matches the send order (§4.3);
    // also the barrier that publishes the session key, so a concurrent call() never signs with a half-set key.
    private val sendLock = Any()
    private val generation = AtomicLong(0)

    @Volatile private var helloDeferred: CompletableDeferred<ServerHello>? = null
    @Volatile private var hello: ServerHello? = null
    @Volatile private var sessionKey: ByteArray? = null
    @Volatile private var manifest: List<Capability>? = null
    @Volatile private var pairingId: String? = null
    @Volatile private var pairingNonce: String? = null

    // Set when the Bridge ends the session (SESSION_EXPIRED): the connection is spent and must be re-established.
    @Volatile private var spent = false

    /** The server hello of the live connection, else null. */
    fun serverHello(): ServerHello? = hello

    /** The capability manifest from the last successful login, else null once the session ends. */
    fun capabilityManifest(): List<Capability>? = manifest

    /** Whether the connection is established and not closed or failed (so cached hello/manifest reflect reality). */
    fun isLive(): Boolean {
        if (hello == null) return false
        return when (_state.value) {
            is NovaState.Failed, NovaState.Disconnected -> false
            else -> true
        }
    }

    /**
     * Opens the connection, waits for the `hello` event and checks the server offers a 1.x protocol (§2, §4.3). Any
     * earlier connection is closed and invalidated first. On timeout, a malformed hello or an unsupported version the
     * socket is closed and the state left [NovaState.Failed].
     * @throws NovaException [NovaErrorCode.TRANSPORT_ERROR] if the connection fails, [NovaErrorCode.PROTOCOL_ERROR] on
     *   a malformed hello, [NovaErrorCode.UNSUPPORTED_VERSION] if no compatible protocol is offered.
     */
    suspend fun connect(): ServerHello {
        transport.close()
        generation.incrementAndGet()
        failAllPending(NovaException(NovaErrorCode.TRANSPORT_ERROR, "reconnecting", retryable = true))
        clearSession()
        spent = false
        seq.set(0)
        val gen = generation.get()
        val d = CompletableDeferred<ServerHello>()
        helloDeferred = d
        _state.value = NovaState.Connecting
        transport.connect(this)
        val h: ServerHello = try {
            withTimeoutOrNull(requestTimeoutMs) { d.await() }
        } catch (e: NovaException) {
            transport.close(); fail(e); throw e
        } catch (e: CancellationException) { // whoever wanted it is gone, perhaps before it was opened
            if (generation.get() == gen) transport.close()
            throw e
        } ?: run {
            val ex = NovaException(NovaErrorCode.TRANSPORT_ERROR, "no hello before timeout", retryable = true)
            transport.close(); fail(ex); throw ex
        }
        if (h.protocolVersions.none { it.startsWith("1.") }) {
            val ex = NovaException(NovaErrorCode.UNSUPPORTED_VERSION, "server offers ${h.protocolVersions}")
            transport.close(); fail(ex); throw ex
        }
        if (generation.get() != gen) {
            throw NovaException(NovaErrorCode.TRANSPORT_ERROR, "connection changed during connect", retryable = true)
        }
        hello = h
        _state.value = NovaState.Connected
        return h
    }

    /**
     * Sends `auth.pair.begin`; the console then shows a 6-digit code. Moves to [NovaState.Pairing] (awaitingCode).
     */
    suspend fun beginPairing(requestedScopes: List<Scope> = emptyList()): PairingBegun {
        requireNotLoggedIn()
        val nonce = NovaCrypto.randomNonce()
        val params = JSONObject()
            .put("client_name", clientName)
            .put("client_kind", clientKind.wire)
            .put("client_nonce", nonce)
        if (requestedScopes.isNotEmpty()) params.put("requested_scopes", JSONArray(requestedScopes.map { it.name }))
        val (id, text) = buildUnsigned("auth.pair.begin", params)
        val result = sendAndAwait(id, text)
        pairingId = parsed { result.getString("pairing_id") }
        pairingNonce = nonce
        _state.value = NovaState.Pairing(awaitingCode = true)
        return PairingBegun(result.optLong("expires_in_ms"), codeOnScreen = result.optString("code_shown_on") == "screen")
    }

    /**
     * Completes pairing with the [code] shown on the console, validates and stores the returned credential and moves
     * to [NovaState.Paired]. An unknown or expired pairing is [NovaErrorCode.NOT_FOUND]; a wrong code is
     * [NovaErrorCode.UNAUTHENTICATED] (§4.2). The device secret is stored but never returned to the caller.
     * @return the granted scopes.
     */
    suspend fun completePairing(code: String): Set<Scope> {
        requireNotLoggedIn()
        if (!CODE6.matches(code)) throw NovaException(NovaErrorCode.INVALID_REQUEST, "pairing code must be 6 digits")
        val id0 = pairingId ?: throw NovaException(NovaErrorCode.PROTOCOL_ERROR, "pairing not begun")
        val nonce = pairingNonce ?: throw NovaException(NovaErrorCode.PROTOCOL_ERROR, "pairing not begun")
        val proof = NovaCrypto.pairingProof(code, id0, nonce)
        val (id, text) = buildUnsigned("auth.pair.complete", JSONObject().put("pairing_id", id0).put("proof", proof))
        val result = sendAndAwait(id, text)
        // The Bridge has now registered the device. Store the credential under NonCancellable so a caller cancelled
        // right after the response cannot lose the one-time secret (which would orphan the registration).
        return withContext(NonCancellable) {
            val credential = parsed {
                val deviceId = result.getString("device_id")
                val secret = result.getString("device_secret")
                if (deviceId.isBlank() || deviceId.length > 128) {
                    throw NovaException(NovaErrorCode.PROTOCOL_ERROR, "implausible device_id")
                }
                if (!DeviceCredential.SECRET.matches(secret)) {
                    throw NovaException(NovaErrorCode.PROTOCOL_ERROR, "device_secret is not 64 lowercase hex chars")
                }
                DeviceCredential(deviceId, secret, NovaMessages.scopeSet(result, "granted_scopes"))
            }
            store.save(credential)
            pairingId = null
            pairingNonce = null
            _state.value = NovaState.Paired
            credential.grantedScopes
        }
    }

    /**
     * Logs in with the stored credential and the hello's `server_nonce`, derives the session key and moves to
     * [NovaState.Ready] with the granted scopes and capability manifest (§4.3). A wrong or revoked credential is
     * [NovaErrorCode.UNAUTHENTICATED]; a stored credential that fails validation is cleared and reported
     * [NovaErrorCode.PROTOCOL_ERROR]. On failure the state returns to what it was before the attempt.
     */
    suspend fun login(): NovaState.Ready {
        requireNotLoggedIn()
        val credential = store.load() ?: throw NovaException(NovaErrorCode.UNAUTHENTICATED, "no stored credential")
        if (!DeviceCredential.SECRET.matches(credential.deviceSecret) || credential.deviceId.isBlank()) {
            store.clear()
            val ex = NovaException(NovaErrorCode.PROTOCOL_ERROR, "stored credential is malformed")
            _state.value = NovaState.Failed(ex)
            throw ex
        }
        val h = hello ?: throw NovaException(NovaErrorCode.TRANSPORT_ERROR, "not connected")
        val gen = generation.get()
        val prev = _state.value
        _state.value = NovaState.LoggingIn
        val nonce = NovaCrypto.randomNonce()
        val proof = NovaCrypto.loginProof(credential.deviceSecret, h.serverNonce, nonce)
        val params = JSONObject()
            .put("device_id", credential.deviceId)
            .put("client_nonce", nonce)
            .put("proof", proof)
        val (id, text) = buildUnsigned("auth.login", params)
        val result = try {
            sendAndAwait(id, text)
        } catch (e: NovaException) {
            if (_state.value == NovaState.LoggingIn) _state.value = prev
            throw e
        }
        if (generation.get() != gen) {
            throw NovaException(NovaErrorCode.TRANSPORT_ERROR, "connection changed during login", retryable = true)
        }
        val caps = parsed { result.optJSONArray("capabilities")?.let { NovaMessages.parseCapabilities(it) } ?: emptyList() }
        val scopes = NovaMessages.scopeSet(result, "granted_scopes")
        synchronized(sendLock) {
            seq.set(0) // the Bridge resets the per-connection seq at login; publish the key only after
            sessionKey = NovaCrypto.sessionKey(credential.deviceSecret, h.serverNonce, nonce)
        }
        manifest = caps
        val ready = NovaState.Ready(scopes, caps)
        _state.value = ready
        return ready
    }

    /**
     * A signed request (seq + mac, §4.3); requires [NovaState.Ready]. Returns the response `result` object.
     * shortcut: a non-object result (e.g. the `null` of games.getActive) comes back as an empty object; add a raw
     * variant when a scalar/null-returning method is needed.
     * @throws NovaException [NovaErrorCode.SESSION_EXPIRED] without sending if the session is spent,
     *   [NovaErrorCode.UNAUTHENTICATED] if not logged in.
     */
    suspend fun call(method: String, params: JSONObject = JSONObject()): JSONObject {
        val id = nextId()
        val d = CompletableDeferred<JSONObject>()
        synchronized(sendLock) {
            if (spent) throw NovaException(NovaErrorCode.SESSION_EXPIRED, "session expired; reconnect to continue")
            val key = sessionKey ?: throw NovaException(NovaErrorCode.UNAUTHENTICATED, "not logged in")
            val text = NovaMessages.signed(id, method, params, seq.incrementAndGet(), key)
            pending[id] = d
            sendOrFail(id, text)
        }
        return awaitResponse(id, d)
    }

    /** `system.getCapabilities` (§5), parsed. */
    suspend fun getCapabilities(): List<Capability> {
        val result = call("system.getCapabilities")
        val caps = parsed { NovaMessages.parseCapabilities(result.getJSONArray("capabilities")) }
        manifest = caps
        return caps
    }

    /** `storage.getSpace` (§10.6) of one of [DISKS]; null when the console says that disk is not there. */
    suspend fun diskSpace(disk: String): DiskSpace? {
        val result = call("storage.getSpace", JSONObject().put("disk", disk))
        fun bytes(key: String) = (result.opt(key) as? Number)?.takeIf { it is Int || it is Long }?.toLong() ?: -1
        val space = DiskSpace(bytes("free_bytes"), bytes("total_bytes"))
        // Every console has its internal disk: absent is no answer for that one.
        val sound = result.opt("disk") == disk && when (result.opt("available")) {
            true -> space.freeBytes in 0..space.totalBytes
            false -> disk != DISKS.first()
            else -> false
        }
        if (!sound) throw NovaException(NovaErrorCode.PROTOCOL_ERROR, "malformed storage.getSpace answer")
        return space.takeIf { result.getBoolean("available") }
    }

    /** `console.notify` (§10.3): a short plain sentence on the console's screen; needs [Scope.NOTIFY_CONSOLE]. Never anything private. */
    suspend fun sendNotice(text: String) {
        call("console.notify", JSONObject().put("text", text))
    }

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

    /**
     * Unpairs this device: revokes it on the Bridge with `auth.devices.revoke` for its own id (no ADMIN_OPERATIONS
     * needed, §4.2) and only after the Bridge confirms deletes the stored credential (L2). The Bridge then ends the
     * session (unsolicited UNAUTHENTICATED and close). Requires [NovaState.Ready].
     */
    suspend fun unpair() {
        val deviceId = store.load()?.deviceId ?: throw NovaException(NovaErrorCode.UNAUTHENTICATED, "no stored credential")
        val result = call("auth.devices.revoke", JSONObject().put("device_id", deviceId))
        if (parsed { result.getString("revoked") } != deviceId) {
            throw NovaException(NovaErrorCode.PROTOCOL_ERROR, "revoke answered for another device")
        }
        store.clear()
    }

    /** Closes the connection and resets to [NovaState.Disconnected]. */
    fun disconnect() {
        transport.close()
        generation.incrementAndGet()
        spent = false
        val ex = NovaException(NovaErrorCode.TRANSPORT_ERROR, "client disconnected", retryable = true)
        helloDeferred?.let { if (!it.isCompleted) it.completeExceptionally(ex) }
        failAllPending(ex)
        clearSession()
        _state.value = NovaState.Disconnected
    }

    // --- transport callbacks (transport thread) ---

    override fun onOpen() {
        // Readiness is driven by the hello event, not by the socket opening.
    }

    override fun onMessage(text: String) {
        // Trust boundary: bound size and nesting before org.json so a hostile or buggy peer cannot exhaust memory or
        // the stack. The StackOverflowError catch is a last guard behind the depth check.
        if (text.length > MAX_FRAME_CHARS) return
        if (jsonDepthExceeds(text, MAX_JSON_DEPTH)) return
        val o = try {
            JSONObject(text)
        } catch (e: JSONException) {
            return // unparseable, or an id:null error we cannot correlate
        } catch (e: StackOverflowError) {
            return
        }
        if (o.optString("type") == "event") {
            handleEvent(o)
            return
        }
        if (o.isNull("id")) {
            onUncorrelatedError(o)
            return
        }
        val id = o.optString("id")
        if (id.isEmpty()) return
        val d = pending.remove(id) ?: return
        when (o.optString("status")) {
            "success" -> d.complete(o.optJSONObject("result") ?: JSONObject())
            "error" -> {
                val ex = NovaMessages.parseError(o.optJSONObject("error") ?: JSONObject())
                // Mark the session spent and move to Failed before resuming the caller, so it observes the terminal
                // state rather than racing it.
                if (ex.code == NovaErrorCode.SESSION_EXPIRED) {
                    spent = true
                    sessionKey = null
                    _state.value = NovaState.Failed(ex)
                }
                d.completeExceptionally(ex)
            }
            else -> d.completeExceptionally(NovaException(NovaErrorCode.PROTOCOL_ERROR, "response without status"))
        }
    }

    override fun onClosed(code: Int, reason: String) {
        generation.incrementAndGet()
        val ex = NovaException(NovaErrorCode.TRANSPORT_ERROR, "connection closed ($code)", retryable = true)
        helloDeferred?.let { if (!it.isCompleted) it.completeExceptionally(ex) }
        failAllPending(ex)
        clearSession()
        if (_state.value !is NovaState.Failed) _state.value = NovaState.Disconnected
    }

    override fun onFailure(error: Throwable) {
        // A transport that already typed the failure (the Bridge is full: HTTP 503 + Retry-After) passes it through.
        if (error is NovaException) return fail(error)
        fail(NovaException(NovaErrorCode.TRANSPORT_ERROR, error.message ?: "transport failure", retryable = true, cause = error))
    }

    // §2: just before closing, the Bridge sends SESSION_EXPIRED (session over, §4.3) or UNAUTHENTICATED (this device was
    // revoked, §4.2) with "id":null. Either ends the session at once. The stored credential is kept: an error alone can
    // be forged (L2), so only unpair() or a user action deletes it. Other id-less errors are left to the close.
    private fun onUncorrelatedError(o: JSONObject) {
        if (o.optString("status") != "error") return
        val ex = NovaMessages.parseError(o.optJSONObject("error") ?: JSONObject())
        when (ex.code) {
            NovaErrorCode.SESSION_EXPIRED -> { spent = true; fail(ex) }
            NovaErrorCode.UNAUTHENTICATED -> fail(ex)
            else -> Unit
        }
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
        if (markSeen(event.eventId)) _events.tryEmit(event)
    }

    // True if this id has not been seen on this connection. An over-long id is emitted but not retained, so a flood of
    // junk ids cannot grow the window.
    private fun markSeen(id: String): Boolean = synchronized(seenLock) {
        if (id.length > MAX_EVENT_ID_CHARS) true else seenEventIds.put(id, true) == null
    }

    private fun requireNotLoggedIn() {
        if (sessionKey != null || _state.value is NovaState.Ready) {
            throw NovaException(NovaErrorCode.PROTOCOL_ERROR, "already logged in; reconnect first")
        }
    }

    private fun fail(ex: NovaException) {
        generation.incrementAndGet()
        helloDeferred?.let { if (!it.isCompleted) it.completeExceptionally(ex) }
        failAllPending(ex)
        clearSession()
        _state.value = NovaState.Failed(ex)
    }

    private fun failAllPending(ex: NovaException) {
        pending.keys.toList().forEach { pending.remove(it)?.completeExceptionally(ex) }
    }

    private fun clearSession() {
        hello = null
        helloDeferred = null
        sessionKey = null
        manifest = null
        pairingId = null
        pairingNonce = null
        synchronized(seenLock) { seenEventIds.clear() }
    }

    private fun nextId(): String = "c-${idSeq.incrementAndGet()}"

    private fun buildUnsigned(method: String, params: JSONObject): Pair<String, String> {
        val id = nextId()
        return id to NovaMessages.unsigned(id, method, params)
    }

    private suspend fun sendAndAwait(id: String, text: String): JSONObject {
        val d = CompletableDeferred<JSONObject>()
        synchronized(sendLock) {
            pending[id] = d
            sendOrFail(id, text)
        }
        return awaitResponse(id, d)
    }

    // A send that the transport could not even deliver (socket gone/closing) fails the request at once with
    // TRANSPORT_ERROR, rather than waiting out the full request timeout for a response that will never come.
    private fun sendOrFail(id: String, text: String) {
        if (!transport.send(text)) {
            pending.remove(id)
            throw NovaException(NovaErrorCode.TRANSPORT_ERROR, "frame could not be sent", retryable = true)
        }
    }

    // withTimeoutOrNull (not withTimeout) so an enclosing timeout or cancellation of the caller is never rewritten
    // into a DEADLINE_EXCEEDED protocol error; only our own timeout produces one.
    private suspend fun awaitResponse(id: String, d: CompletableDeferred<JSONObject>): JSONObject = try {
        withTimeoutOrNull(requestTimeoutMs) { d.await() }
            ?: throw NovaException(NovaErrorCode.DEADLINE_EXCEEDED, "no response for $id", retryable = true)
    } finally {
        pending.remove(id)
    }

    private inline fun <T> parsed(block: () -> T): T = try {
        block()
    } catch (e: JSONException) {
        throw NovaException(NovaErrorCode.PROTOCOL_ERROR, "malformed response")
    }

    companion object {
        /** The disks [diskSpace] may be asked about (§10.6), the console's own first. */
        val DISKS = listOf("internal", "external") + (0..7).map { "usb$it" }

        private const val MAX_FRAME_CHARS = 256 * 1024
        private const val MAX_JSON_DEPTH = 64
        private const val DEDUP_WINDOW = 1024
        private const val MAX_EVENT_ID_CHARS = 256
        private val CODE6 = Regex("^[0-9]{6}$")

        /** True if the JSON object/array nesting in [text] exceeds [max], scanned without parsing (string-aware). */
        private fun jsonDepthExceeds(text: String, max: Int): Boolean {
            var depth = 0
            var inStr = false
            var esc = false
            for (ch in text) {
                if (inStr) {
                    when {
                        esc -> esc = false
                        ch == '\\' -> esc = true
                        ch == '"' -> inStr = false
                    }
                } else {
                    when (ch) {
                        '"' -> inStr = true
                        '{', '[' -> if (++depth > max) return true
                        '}', ']' -> if (depth > 0) depth--
                    }
                }
            }
            return false
        }
    }
}
