package io.github.nosferatuzodd7.orbislinktv.nova

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

/** The state machine and message handling against a fake transport. Robolectric for a real org.json. */
@RunWith(RobolectricTestRunner::class)
class NovaClientTest {

    private fun nova(transport: FakeTransport, store: FakeCredentialStore = FakeCredentialStore()) =
        NovaClient(transport, store, clientName = "OrbisLinkTV")

    private fun asNova(e: Throwable?): NovaException = e as NovaException

    @Test
    fun pairsLogsInSignsAndSubscribes() = runTest {
        val transport = FakeTransport().apply { responder = ::defaultRoute }
        val store = FakeCredentialStore()
        val client = nova(transport, store)

        assertEquals("1.2.3", client.connect().bridgeVersion)

        assertEquals(120_000L, client.beginPairing(listOf(Scope.READ_SYSTEM)))
        assertEquals(NovaState.Pairing(awaitingCode = true), client.state.value)
        val pairNonce = transport.request("auth.pair.begin").getJSONObject("params").getString("client_nonce")

        val credential = client.completePairing("123456")
        assertEquals(NovaState.Paired, client.state.value)
        assertEquals(DEVICE_SECRET, credential.deviceSecret)
        assertEquals(DEVICE_SECRET, store.credential!!.deviceSecret)
        // The proof the client sent is HMAC(code) over the pairing id and the nonce it chose itself.
        assertEquals(
            NovaCrypto.pairingProof("123456", "p-0001", pairNonce),
            transport.request("auth.pair.complete").getJSONObject("params").getString("proof"),
        )

        val ready = client.login()
        assertTrue(client.state.value is NovaState.Ready)
        assertTrue(Scope.MEDIA_STREAM in ready.grantedScopes)
        assertEquals(4, ready.capabilities.size)
        val loginNonce = transport.request("auth.login").getJSONObject("params").getString("client_nonce")
        assertEquals(
            NovaCrypto.loginProof(DEVICE_SECRET, SERVER_NONCE, loginNonce),
            transport.request("auth.login").getJSONObject("params").getString("proof"),
        )

        // The first signed request carries seq 1 and a mac over the exact bytes, keyed by the derived session key.
        client.call("system.getInfo")
        val text = transport.sent.last()
        assertEquals(1, JSONObject(text).getInt("seq"))
        val sessionKey = NovaCrypto.sessionKey(DEVICE_SECRET, SERVER_NONCE, loginNonce)
        assertEquals(
            NovaMessages.signed(JSONObject(text).getString("id"), "system.getInfo", JSONObject(), 1, sessionKey),
            text,
        )

        assertEquals(setOf("job.*"), client.subscribe(listOf("job.*")))
        assertEquals(emptySet<String>(), client.unsubscribe())
    }

    @Test
    fun signedRequestSeqStrictlyIncreases() = runTest {
        val transport = FakeTransport().apply { responder = ::defaultRoute }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val client = nova(transport, store)
        client.connect(); client.login()
        client.call("system.getInfo")
        client.call("system.getStatus")
        val seqs = transport.sent.map { JSONObject(it) }.filter { it.has("seq") }.map { it.getInt("seq") }
        assertEquals(listOf(1, 2), seqs)
    }

    @Test
    fun rateLimitedSurfacesRetryAfter() = runTest {
        val transport = FakeTransport().apply {
            responder = { errorText(it.getString("id"), "RATE_LIMITED", retryable = true, details = """{"retry_after_ms":7500}""") }
        }
        val client = nova(transport)
        client.connect()
        val ex = asNova(runCatching { client.beginPairing() }.exceptionOrNull())
        assertEquals(NovaErrorCode.RATE_LIMITED, ex.code)
        assertEquals(7500L, ex.retryAfterMs)
        assertTrue(ex.retryable)
    }

    @Test
    fun expiredPairingIsNotFound() = runTest {
        val transport = FakeTransport().apply {
            responder = { req ->
                val id = req.getString("id")
                if (req.getString("method") == "auth.pair.begin") successText(id, """{"pairing_id":"p-0001","expires_in_ms":120000}""")
                else errorText(id, "NOT_FOUND", "pairing expired")
            }
        }
        val client = nova(transport)
        client.connect(); client.beginPairing()
        assertEquals(NovaErrorCode.NOT_FOUND, asNova(runCatching { client.completePairing("000000") }.exceptionOrNull()).code)
    }

    @Test
    fun wrongCredentialIsUnauthenticated() = runTest {
        val transport = FakeTransport().apply { responder = { errorText(it.getString("id"), "UNAUTHENTICATED", "bad proof") } }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val client = nova(transport, store)
        client.connect()
        assertEquals(NovaErrorCode.UNAUTHENTICATED, asNova(runCatching { client.login() }.exceptionOrNull()).code)
    }

    @Test
    fun sessionExpiredFailsCallAndState() = runTest {
        val transport = FakeTransport().apply {
            responder = { req ->
                val id = req.getString("id")
                if (req.getString("method") == "auth.login") successText(id, """{"session_expires_in_ms":3600000,"granted_scopes":["READ_SYSTEM"],"capabilities":[]}""")
                else errorText(id, "SESSION_EXPIRED", "session over")
            }
        }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val client = nova(transport, store)
        client.connect(); client.login()
        assertEquals(NovaErrorCode.SESSION_EXPIRED, asNova(runCatching { client.call("system.getStatus") }.exceptionOrNull()).code)
        assertEquals(NovaErrorCode.SESSION_EXPIRED, (client.state.value as NovaState.Failed).error.code)
    }

    @Test
    fun transportFailureMovesToFailed() = runTest {
        val transport = FakeTransport().apply { responder = ::defaultRoute }
        val client = nova(transport)
        client.connect()
        transport.failWith(IOException("connection reset"))
        val failed = client.state.value as NovaState.Failed
        assertEquals(NovaErrorCode.TRANSPORT_ERROR, failed.error.code)
        assertTrue(failed.error.retryable)
    }

    @Test
    fun connectWithoutHelloTimesOut() = runTest {
        val client = NovaClient(FakeTransport(hello = null), FakeCredentialStore(), "tv", requestTimeoutMs = 1_000)
        assertEquals(NovaErrorCode.TRANSPORT_ERROR, asNova(runCatching { client.connect() }.exceptionOrNull()).code)
    }

    @Test
    fun noCompatibleProtocolIsUnsupportedVersion() = runTest {
        val client = nova(FakeTransport(hello = helloText(protocolVersions = """["2.0"]""")))
        assertEquals(NovaErrorCode.UNSUPPORTED_VERSION, asNova(runCatching { client.connect() }.exceptionOrNull()).code)
        assertTrue(client.state.value is NovaState.Failed)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun eventsAreDedupedByEventId() = runTest {
        val transport = FakeTransport().apply { responder = ::defaultRoute }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val client = nova(transport, store)
        client.connect(); client.login()

        val received = mutableListOf<NovaEvent>()
        val collector = launch(UnconfinedTestDispatcher(testScheduler)) { client.events.collect { received += it } }
        transport.deliver(eventText("job.progress", "e-1"))
        transport.deliver(eventText("job.progress", "e-1")) // duplicate id
        transport.deliver(eventText("game.started", "e-2"))
        collector.cancel()

        assertEquals(listOf("e-1", "e-2"), received.map { it.eventId })
    }
}
