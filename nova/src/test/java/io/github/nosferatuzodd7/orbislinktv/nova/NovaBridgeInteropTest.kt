package io.github.nosferatuzodd7.orbislinktv.nova

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Cross-implementation interop: the pure-Kotlin [NovaClient] against the real C++ `nova-mock-bridge` from NOVA-SDK at
 * the pinned contract commit. Opt-in — skipped unless the env var `NOVA_MOCK_BRIDGE` points at the built binary. The CI
 * job (`.github/workflows/nova-interop.yml`) checks nova-sdk out at the pin, builds the mock and sets that var.
 *
 * Robolectric gives a real org.json (NovaClient parses with it); the transport is a real OkHttp WebSocket to the
 * bridge process each test launches. The mock's `--session-ttl-ms` and `--max-connections` (NOVA-SDK 127d6fb) force
 * session expiry and a full Bridge (HTTP 503).
 */
@RunWith(RobolectricTestRunner::class)
class NovaBridgeInteropTest {
    private lateinit var binary: String
    private val bridges = mutableListOf<MockBridgeProcess>()

    @Before
    fun setUp() {
        val path = System.getenv(ENV_BINARY)
        assumeTrue("set $ENV_BINARY to the nova-mock-bridge binary to run interop tests", path != null)
        binary = path!!
    }

    @After
    fun tearDown() {
        bridges.forEach { it.stop() }
    }

    private fun bridge(vararg extraArgs: String) = MockBridgeProcess(binary, extraArgs.toList()).also { bridges += it }

    private suspend fun NovaClient.awaitFailure(timeoutMs: Long = 10_000): NovaException =
        withTimeout(timeoutMs) { (state.first { it is NovaState.Failed } as NovaState.Failed).error }

    @Test
    fun fullClientFlowAgainstRealBridge() = runBlocking {
        val b = bridge()
        val client = NovaClient(OkHttpTransport(b.url), FakeCredentialStore(), "OrbisLinkTV-interop", ClientKind.TV)

        val hello = client.connect()
        assertTrue("server offers a 1.x protocol", hello.protocolVersions.any { it.startsWith("1.") })

        client.beginPairing(listOf(Scope.READ_SYSTEM))
        // completePairing returns the granted scopes; the client validates and stores the secret itself (a bad secret
        // would fail the login below), and never hands it back.
        assertTrue("pairing grants READ_SYSTEM", Scope.READ_SYSTEM in client.completePairing(PAIRING_CODE))

        val ready = client.login()
        assertTrue(Scope.READ_SYSTEM in ready.grantedScopes)
        assertTrue("login returns a non-empty manifest", ready.capabilities.isNotEmpty())

        // Signed calls (seq + mac verified by the real C++ bridge).
        assertTrue(client.call("system.getInfo").has("bridge_version"))
        assertTrue(client.call("system.getStatus").has("uptime_ms"))
        assertTrue(client.getCapabilities().any { it.id == "system.status" })

        // Events: the {"subscribed":[...]} result is the connection's full set after each call (§8).
        assertEquals(setOf("job.*"), client.subscribe(listOf("job.*")))
        assertEquals(setOf("job.*", "game.*"), client.subscribe(listOf("game.*")))
        assertEquals(setOf("game.*"), client.unsubscribe(listOf("job.*")))
        assertEquals(emptySet<String>(), client.unsubscribe())

        // The ConsoleProvider seam over the live manifest and provider identity.
        val provider = NovaProvider(client)
        assertTrue(provider.verifyIdentity() is ProviderOutcome.Ok)
        val map = (provider.capabilities() as ProviderOutcome.Ok).value
        assertEquals(CapabilitySupport.SUPPORTED, map[ConsoleCapability.STATUS])
        assertEquals(CapabilitySupport.SUPPORTED, map[ConsoleCapability.EVENTS])

        client.disconnect()
    }

    @Test
    fun badMacIsRejectedWithReplayDetected() {
        val b = bridge()
        val (deviceId, deviceSecret) = b.provisionedCredential
        val raw = RawWebSocket(b.url)
        try {
            val serverNonce = raw.next().getJSONObject("payload").getString("server_nonce")
            val clientNonce = NovaCrypto.randomNonce()
            val loginProof = NovaCrypto.loginProof(deviceSecret, serverNonce, clientNonce)
            raw.send(
                NovaMessages.unsigned(
                    "r-1", "auth.login",
                    JSONObject().put("device_id", deviceId).put("client_nonce", clientNonce).put("proof", loginProof),
                ),
            )
            assertEquals("success", raw.next().getString("status"))

            val sessionKey = NovaCrypto.sessionKey(deviceSecret, serverNonce, clientNonce)
            // A correctly signed request is accepted by the real verifier (confirms the MAC interop end-to-end).
            raw.send(NovaMessages.signed("r-2", "system.getInfo", JSONObject(), 1, sessionKey))
            assertEquals("success", raw.next().getString("status"))

            // Flip one hex digit of the mac: the bridge answers REPLAY_DETECTED and closes the connection.
            raw.send(corruptMac(NovaMessages.signed("r-3", "system.getStatus", JSONObject(), 2, sessionKey)))
            val error = raw.next()
            assertEquals("error", error.getString("status"))
            assertEquals("REPLAY_DETECTED", error.getJSONObject("error").getString("code"))
        } finally {
            raw.close()
        }
    }

    @Test
    fun sessionExpiryEndsTheSessionKeepsTheCredentialAndLoginWorksAgain() = runBlocking {
        // Long enough for a busy runner to log in within it (1.5 s was not, in CI); the end is waited for, not slept to.
        val b = bridge("--session-ttl-ms", "10000")
        val (deviceId, deviceSecret) = b.provisionedCredential
        val store = FakeCredentialStore(DeviceCredential(deviceId, deviceSecret, setOf(Scope.READ_SYSTEM)))
        val client = NovaClient(OkHttpTransport(b.url), store, "OrbisLinkTV-interop")
        client.connect()
        client.login()
        assertTrue("logged in before it expires", client.state.value is NovaState.Ready)

        // The Bridge sends {"id":null, SESSION_EXPIRED} and closes; the client must not need a request to notice.
        assertEquals(NovaErrorCode.SESSION_EXPIRED, client.awaitFailure(60_000).code)
        assertEquals(ProviderError.Unreachable, ProviderError.from(NovaException(NovaErrorCode.SESSION_EXPIRED, "x")))
        assertEquals(deviceId, store.credential?.deviceId) // L2: kept

        // Logging in again on a new connection works.
        client.connect()
        assertTrue(client.login().grantedScopes.isNotEmpty())
        client.disconnect()
    }

    @Test
    fun unpairRevokesItsOwnDeviceWithoutAdminScope() = runBlocking {
        val b = bridge()
        val store = FakeCredentialStore()
        val client = NovaClient(OkHttpTransport(b.url), store, "OrbisLinkTV-interop")
        client.connect()
        client.beginPairing(listOf(Scope.READ_SYSTEM))
        assertTrue(Scope.ADMIN_OPERATIONS !in client.completePairing(PAIRING_CODE))
        val credential = store.credential!!
        client.login()

        client.unpair()

        assertEquals(null, store.credential)
        assertEquals(NovaErrorCode.UNAUTHENTICATED, client.awaitFailure().code) // the Bridge ends this session too
        // The old credential no longer logs in.
        val stale = NovaClient(OkHttpTransport(b.url), FakeCredentialStore(credential), "OrbisLinkTV-interop")
        stale.connect()
        val e = runCatching { stale.login() }.exceptionOrNull() as NovaException
        assertEquals(NovaErrorCode.UNAUTHENTICATED, e.code)
        stale.disconnect()
    }

    @Test
    fun aFullBridgeAnswers503AndIsReportedRetryableNotAbsent() = runBlocking {
        val b = bridge("--max-connections", "8", "--no-rate-limits")
        val held = (1..8).map { RawWebSocket(b.url).also { ws -> ws.next() } } // each got its hello: all 8 slots taken
        try {
            val client = NovaClient(OkHttpTransport(b.url), FakeCredentialStore(), "OrbisLinkTV-interop")
            val e = runCatching { client.connect() }.exceptionOrNull() as NovaException
            assertEquals(NovaErrorCode.TRANSPORT_ERROR, e.code)
            assertTrue(e.retryable)
            assertTrue("Retry-After is carried", (e.retryAfterMs ?: -1) >= 0)
            assertEquals(
                ProviderOutcome.Err(ProviderError.Unreachable),
                NovaProvider(NovaClient(OkHttpTransport(b.url), FakeCredentialStore(), "OrbisLinkTV-interop")).detect(),
            )
        } finally {
            held.forEach { it.close() }
        }
    }

    /** Flips the last hex digit of the trailing `"mac":"<64hex>"}` so the value is wrong but still well-formed. */
    private fun corruptMac(signed: String): String {
        val i = signed.length - 3
        val replacement = if (signed[i] == '0') '1' else '0'
        return signed.substring(0, i) + replacement + signed.substring(i + 1)
    }

    private companion object {
        const val ENV_BINARY = "NOVA_MOCK_BRIDGE"
        const val PAIRING_CODE = "123456"
    }
}

/**
 * Launches `nova-mock-bridge` on an ephemeral port with a fixed pairing code and a pre-provisioned tv device, reading
 * its stdout for the port and the provisioned credential.
 */
private class MockBridgeProcess(binary: String, extraArgs: List<String>) {
    val url: String
    val provisionedCredential: Pair<String, String>
    private val process: Process = ProcessBuilder(
        listOf(binary, "--host", "127.0.0.1", "--port", "0", "--pairing-code", "123456", "--provision-device", "tv", "--quiet") +
            extraArgs,
    ).start()

    init {
        val reader = process.inputStream.bufferedReader()
        var port: Int? = null
        var credential: Pair<String, String>? = null
        val portPattern = Regex("""ws://127\.0\.0\.1:(\d+)/nova/v1""")
        val deadline = System.currentTimeMillis() + 20_000
        while ((port == null || credential == null) && System.currentTimeMillis() < deadline) {
            val line = reader.readLine() ?: break
            if (line.startsWith("{")) {
                val o = JSONObject(line)
                if (o.has("device_id")) credential = o.getString("device_id") to o.getString("device_secret")
            }
            portPattern.find(line)?.let { port = it.groupValues[1].toInt() }
        }
        url = "ws://127.0.0.1:${checkNotNull(port) { "mock bridge did not report a port" }}/nova/v1"
        provisionedCredential = checkNotNull(credential) { "mock bridge did not report provisioned credentials" }
    }

    fun stop() {
        process.destroy()
        if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroyForcibly()
    }
}

/** A minimal raw WebSocket client for the bad-mac negative test (no NovaClient, so a corrupt frame can be sent). */
private class RawWebSocket(wsUrl: String) : WebSocketListener() {
    private val messages = LinkedBlockingQueue<String>()
    private val socket: WebSocket

    init {
        val httpUrl = wsUrl.replaceFirst("ws://", "http://").replaceFirst("wss://", "https://")
        socket = OkHttpClient().newWebSocket(Request.Builder().url(httpUrl).build(), this)
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        messages.add(text)
    }

    fun next(timeoutMs: Long = 5_000): JSONObject =
        JSONObject(messages.poll(timeoutMs, TimeUnit.MILLISECONDS) ?: error("no message within ${timeoutMs}ms"))

    fun send(text: String) {
        socket.send(text)
    }

    fun close() {
        socket.close(1000, null)
    }
}
