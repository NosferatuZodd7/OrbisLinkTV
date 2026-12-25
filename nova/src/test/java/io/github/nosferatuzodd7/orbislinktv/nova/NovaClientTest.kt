package io.github.nosferatuzodd7.orbislinktv.nova

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

        assertEquals(PairingBegun(120_000L, codeOnScreen = false), client.beginPairing(listOf(Scope.READ_SYSTEM)))
        assertEquals(NovaState.Pairing(awaitingCode = true), client.state.value)
        val beginParams = transport.request("auth.pair.begin").getJSONObject("params")
        val pairNonce = beginParams.getString("client_nonce")
        // The request actually carries the client kind, a 32-hex nonce and the requested scopes (not an echoed stub).
        assertEquals("tv", beginParams.getString("client_kind"))
        assertTrue(Regex("^[0-9a-f]{32}$").matches(pairNonce))
        assertEquals("READ_SYSTEM", beginParams.getJSONArray("requested_scopes").getString(0))

        val grantedScopes = client.completePairing("123456")
        assertEquals(NovaState.Paired, client.state.value)
        assertTrue(Scope.READ_SYSTEM in grantedScopes) // the scopes are returned; the secret is not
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
        val subEvents = transport.request("events.subscribe").getJSONObject("params").getJSONArray("events")
        assertEquals(1, subEvents.length())
        assertEquals("job.*", subEvents.getString(0))
        assertEquals(emptySet<String>(), client.unsubscribe())
        // The no-argument unsubscribe omits `events` entirely (remove all, §8), rather than sending an empty array.
        assertFalse(transport.request("events.unsubscribe").getJSONObject("params").has("events"))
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
        // A failed login does not leave the client stuck in LoggingIn; it returns to the pre-login state.
        assertEquals(NovaState.Connected, client.state.value)
    }

    @Test
    fun loginWhenAlreadyLoggedInIsProtocolError() = runTest {
        val transport = FakeTransport().apply { responder = ::defaultRoute }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val client = nova(transport, store)
        client.connect(); client.login()
        assertEquals(NovaErrorCode.PROTOCOL_ERROR, asNova(runCatching { client.login() }.exceptionOrNull()).code)
    }

    @Test
    fun reconnectResetsSeq() = runTest {
        val transport = FakeTransport().apply { responder = ::defaultRoute }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val client = nova(transport, store)
        client.connect(); client.login(); client.call("system.getStatus")
        client.connect(); client.login() // a fresh connection restarts the per-connection seq
        client.call("system.getStatus")
        assertEquals(1, JSONObject(transport.sent.last()).getInt("seq"))
    }

    @Test
    fun concurrentCallsSendStrictlyIncreasingSeq() = runBlocking {
        val transport = FakeTransport().apply { responder = ::defaultRoute }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val client = nova(transport, store)
        client.connect(); client.login()
        val n = 50
        coroutineScope { repeat(n) { launch(Dispatchers.Default) { client.call("system.getStatus") } } }
        val seqs = transport.sent.map { JSONObject(it) }.filter { it.has("seq") }.map { it.getInt("seq") }
        assertEquals((1..n).toList(), seqs) // seq → sign → send is atomic, so send order equals seq order
    }

    @Test
    fun callOnSpentSessionFailsFastWithoutSending() = runTest {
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
        try { client.call("system.getStatus") } catch (e: NovaException) { /* ends the session */ }
        val before = transport.sent.size
        assertEquals(NovaErrorCode.SESSION_EXPIRED, asNova(runCatching { client.call("system.getStatus") }.exceptionOrNull()).code)
        assertEquals(before, transport.sent.size) // nothing new went on the wire
    }

    @Test
    fun malformedDeviceSecretIsProtocolErrorAndNothingStored() = runTest {
        val transport = FakeTransport().apply {
            responder = { req ->
                val id = req.getString("id")
                when (req.getString("method")) {
                    "auth.pair.begin" -> successText(id, """{"pairing_id":"p-0001","expires_in_ms":120000}""")
                    "auth.pair.complete" -> successText(id, """{"device_id":"dev-1","device_secret":"nothex","granted_scopes":["READ_SYSTEM"]}""")
                    else -> errorText(id, "METHOD_NOT_FOUND")
                }
            }
        }
        val store = FakeCredentialStore()
        val client = nova(transport, store)
        client.connect(); client.beginPairing()
        assertEquals(NovaErrorCode.PROTOCOL_ERROR, asNova(runCatching { client.completePairing("123456") }.exceptionOrNull()).code)
        assertNull(store.credential)
    }

    @Test
    fun malformedStoredCredentialIsClearedAndFailsLogin() = runTest {
        val store = FakeCredentialStore(DeviceCredential("dev-1", "not-64-hex", setOf(Scope.READ_SYSTEM)))
        val client = nova(FakeTransport().apply { responder = ::defaultRoute }, store)
        client.connect()
        assertEquals(NovaErrorCode.PROTOCOL_ERROR, asNova(runCatching { client.login() }.exceptionOrNull()).code)
        assertNull(store.credential) // the unusable credential is dropped
        assertTrue(client.state.value is NovaState.Failed)
    }

    @Test
    fun badPairingCodeIsRejectedBeforeAnyRequest() = runTest {
        val transport = FakeTransport().apply { responder = ::defaultRoute }
        val client = nova(transport)
        client.connect(); client.beginPairing()
        val before = transport.sent.size
        assertEquals(NovaErrorCode.INVALID_REQUEST, asNova(runCatching { client.completePairing("12ab") }.exceptionOrNull()).code)
        assertEquals(before, transport.sent.size) // a malformed code never reaches the wire
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun oversizedAndDeeplyNestedFramesAreDroppedNotCrash() = runTest {
        val transport = FakeTransport().apply { responder = ::defaultRoute }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val client = nova(transport, store)
        client.connect(); client.login()

        val received = mutableListOf<NovaEvent>()
        val collector = launch(UnconfinedTestDispatcher(testScheduler)) { client.events.collect { received += it } }
        transport.deliver(" ".repeat(300_000)) // over 256 KiB
        val deep = "{".repeat(100) + "}".repeat(100)
        transport.deliver("""{"protocol":"nova.bridge","version":"1.0","type":"event","event":"x","event_id":"deep","seq":1,"source":"nova","payload":$deep}""")
        transport.deliver(eventText("job.progress", "e-ok"))
        collector.cancel()

        assertEquals(listOf("e-ok"), received.map { it.eventId }) // only the well-formed frame survived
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

    // Nobody refused this device: the connection ended, or this app closed it.
    @Test
    fun aCallAfterTheConnectionEndedIsATransportError() = runTest {
        for (end in listOf<(FakeTransport, NovaClient) -> Unit>({ t, _ -> t.closeWith(1006, "gone") }, { _, c -> c.disconnect() })) {
            val transport = FakeTransport().apply { responder = ::defaultRoute }
            val client = nova(transport, FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM))))
            client.connect()
            assertEquals(NovaErrorCode.UNAUTHENTICATED, asNova(runCatching { client.call("system.getStatus") }.exceptionOrNull()).code) // not logged in yet
            client.login()
            end(transport, client)
            assertEquals(NovaErrorCode.TRANSPORT_ERROR, asNova(runCatching { client.call("system.getStatus") }.exceptionOrNull()).code)
        }
    }

    @Test
    fun unsolicitedSessionExpiredEndsTheSessionButKeepsTheCredential() = runTest {
        val transport = FakeTransport().apply { responder = ::defaultRoute }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val client = nova(transport, store)
        client.connect(); client.login()
        val sentBefore = transport.sent.size

        transport.deliver(errorText("x", "SESSION_EXPIRED").replace("\"id\":\"x\"", "\"id\":null"))

        assertEquals(NovaErrorCode.SESSION_EXPIRED, (client.state.value as NovaState.Failed).error.code)
        assertFalse(client.isLive())
        assertEquals(NovaErrorCode.SESSION_EXPIRED, asNova(runCatching { client.call("system.getStatus") }.exceptionOrNull()).code)
        assertEquals(sentBefore, transport.sent.size) // nothing sent on the spent session
        assertEquals("dev-1", store.credential?.deviceId) // L2: an error alone never deletes the credential
        // The close that follows keeps the terminal state; reconnecting and logging in again works.
        transport.closeWith(1008, "expired")
        assertTrue(client.state.value is NovaState.Failed)
        client.connect(); client.login()
        assertTrue(client.state.value is NovaState.Ready)
    }

    @Test
    fun unsolicitedUnauthenticatedEndsTheSessionButKeepsTheCredential() = runTest {
        val transport = FakeTransport().apply { responder = ::defaultRoute }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val client = nova(transport, store)
        client.connect(); client.login()

        transport.deliver(errorText("x", "UNAUTHENTICATED").replace("\"id\":\"x\"", "\"id\":null"))

        assertEquals(NovaErrorCode.UNAUTHENTICATED, (client.state.value as NovaState.Failed).error.code)
        assertEquals(NovaErrorCode.UNAUTHENTICATED, asNova(runCatching { client.call("system.getStatus") }.exceptionOrNull()).code)
        assertEquals("dev-1", store.credential?.deviceId)
    }

    @Test
    fun otherIdlessErrorsLeaveTheSessionAlone() = runTest {
        val transport = FakeTransport().apply { responder = ::defaultRoute }
        val client = nova(transport, FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM))))
        client.connect(); client.login()
        transport.deliver(errorText("x", "INVALID_REQUEST").replace("\"id\":\"x\"", "\"id\":null"))
        assertTrue(client.state.value is NovaState.Ready)
    }

    @Test
    fun unpairRevokesItsOwnDeviceThenDeletesTheCredential() = runTest {
        val transport = FakeTransport().apply {
            responder = { req ->
                if (req.getString("method") == "auth.devices.revoke") {
                    successText(req.getString("id"), """{"revoked":"${req.getJSONObject("params").getString("device_id")}"}""")
                } else defaultRoute(req)
            }
        }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val client = nova(transport, store)
        client.connect(); client.login()

        client.unpair()

        assertEquals("dev-1", transport.request("auth.devices.revoke").getJSONObject("params").getString("device_id"))
        assertNull(store.credential)
    }

    @Test
    fun aFailedOrMismatchedRevokeKeepsTheCredential() = runTest {
        var answer = "denied"
        val transport = FakeTransport().apply {
            responder = { req ->
                val id = req.getString("id")
                when {
                    req.getString("method") != "auth.devices.revoke" -> defaultRoute(req)
                    answer == "denied" -> errorText(id, "PERMISSION_DENIED")
                    else -> successText(id, """{"revoked":"dev-other"}""")
                }
            }
        }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val client = nova(transport, store)
        client.connect(); client.login()

        assertEquals(NovaErrorCode.PERMISSION_DENIED, asNova(runCatching { client.unpair() }.exceptionOrNull()).code)
        assertEquals("dev-1", store.credential?.deviceId)
        answer = "other"
        assertEquals(NovaErrorCode.PROTOCOL_ERROR, asNova(runCatching { client.unpair() }.exceptionOrNull()).code)
        assertEquals("dev-1", store.credential?.deviceId)
    }

    @Test
    fun aFullBridgeIsRetryableWithItsWaitNotNoBridge() = runTest {
        val full = NovaException(NovaErrorCode.TRANSPORT_ERROR, "Bridge is full (HTTP 503)", retryable = true, retryAfterMs = 5_000)
        val client = nova(FakeTransport(hello = null, failOnConnect = full))
        val e = asNova(runCatching { client.connect() }.exceptionOrNull())
        assertEquals(NovaErrorCode.TRANSPORT_ERROR, e.code)
        assertTrue(e.retryable)
        assertEquals(5_000L, e.retryAfterMs)
        assertEquals(5_000L, (client.state.value as NovaState.Failed).error.retryAfterMs)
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

    // NOVA has few places: one that nobody waits for is given back.
    @Test
    fun aConnectionNobodyWaitsForIsClosed() = runTest {
        val transport = FakeTransport(hello = null)
        val connecting = launch { nova(transport).connect() }
        testScheduler.runCurrent()
        val before = transport.closed
        connecting.cancel()
        testScheduler.runCurrent()
        assertEquals(before + 1, transport.closed)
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

    @Test
    fun sendFailureIsImmediateTransportErrorNotTimeout() = runTest {
        val transport = FakeTransport().apply { responder = ::defaultRoute }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val client = nova(transport, store)
        client.connect(); client.login()
        transport.sendSucceeds = false
        // A frame that cannot be enqueued fails at once with TRANSPORT_ERROR, not after the request timeout.
        assertEquals(NovaErrorCode.TRANSPORT_ERROR, asNova(runCatching { client.call("system.getStatus") }.exceptionOrNull()).code)
    }

    @Test
    fun unansweredRequestTimesOutDeadlineExceeded() = runTest {
        val transport = FakeTransport().apply { responder = { null } } // never answers a request
        val client = NovaClient(transport, FakeCredentialStore(), "tv", requestTimeoutMs = 1_000)
        client.connect()
        assertEquals(NovaErrorCode.DEADLINE_EXCEEDED, asNova(runCatching { client.beginPairing() }.exceptionOrNull()).code)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun closeWhileRequestPendingFailsItWithTransportError() = runTest {
        val transport = FakeTransport().apply { responder = { null } }
        val client = NovaClient(transport, FakeCredentialStore(), "tv")
        client.connect()
        // Unconfined runs beginPairing up to its await, so the request is registered as pending before the close.
        // runCatching inside the coroutine keeps the failure from cancelling the test's own scope.
        val call = async(UnconfinedTestDispatcher(testScheduler)) { runCatching { client.beginPairing() } }
        transport.closeWith(1000, "bye")
        assertEquals(NovaErrorCode.TRANSPORT_ERROR, asNova(call.await().exceptionOrNull()).code)
    }

    @Test
    fun malformedHelloFailsConnectWithProtocolError() = runTest {
        val noPayload = """{"protocol":"nova.bridge","version":"1.0","type":"event","event":"hello","event_id":"e","seq":1,"source":"nova"}"""
        val client = NovaClient(FakeTransport(hello = noPayload), FakeCredentialStore(), "tv", requestTimeoutMs = 1_000)
        assertEquals(NovaErrorCode.PROTOCOL_ERROR, asNova(runCatching { client.connect() }.exceptionOrNull()).code)
        assertTrue(client.state.value is NovaState.Failed)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun eventDedupIsBoundedSoEvictedIdsReappear() = runTest {
        val transport = FakeTransport().apply { responder = ::defaultRoute }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val client = nova(transport, store)
        client.connect(); client.login()

        val received = mutableListOf<String>()
        val collector = launch(UnconfinedTestDispatcher(testScheduler)) { client.events.collect { received += it.eventId } }
        // Fill past the dedup window; the earliest id is then evicted and a repeat of it is emitted again, while a
        // recent id is still suppressed. (Window is 1024.)
        for (i in 0..1024) transport.deliver(eventText("job.progress", "e-$i"))
        transport.deliver(eventText("job.progress", "e-0")) // evicted → re-emitted
        transport.deliver(eventText("job.progress", "e-1024")) // still in window → suppressed
        collector.cancel()

        assertEquals(1026, received.size) // 1025 unique + the one re-emitted eviction
        assertEquals("e-0", received.last())
    }

    @Test
    fun theConsoleSaysWhereItsCodeIsAndWhichBuildRuns() = runTest {
        fun hello(release: String) = helloText().replace("\"bridge_version\"", "\"bridge_release\":$release,\"bridge_version\"")
        for (release in listOf("0.1.0", "0.1.0-dev.3", "0.1.0-local"))
            assertEquals(release, nova(FakeTransport(hello("\"$release\""))).connect().bridgeRelease)
        // It only informs: absent (dev.2 or earlier) or of any other form, the connection is as good.
        val odd = listOf("\"v0.1.0-dev.3\"", "\"0.1.0-dev.0\"", "\"0.1.0-dev.3-local\"", "\"0.01.0\"", "\"0.1\"", "\"0.1.0-rc.1\"", "\"\"", "3", "null", "{}")
        for (release in odd) assertNull(release, nova(FakeTransport(hello(release))).connect().bridgeRelease)
        assertNull(nova(FakeTransport()).connect().bridgeRelease)

        for ((shown, onScreen) in listOf("\"screen\"" to true, "\"output\"" to false, "\"elsewhere\"" to false)) {
            val transport = FakeTransport().apply {
                responder = { successText(it.getString("id"), """{"pairing_id":"p-1","expires_in_ms":120000,"code_shown_on":$shown}""") }
            }
            val client = nova(transport).also { it.connect() }
            assertEquals(onScreen, client.beginPairing(Scope.TV_DEFAULTS + Scope.NOTIFY_CONSOLE).codeOnScreen)
            assertTrue("\"NOTIFY_CONSOLE\"" in transport.sent.last())
        }
    }

    @Test
    fun aDiskIsItsNumbersOrNotThereAndAnythingElseIsAnError() = runTest {
        var answer = ""
        val transport = FakeTransport().apply {
            responder = { if (it.getString("method") in listOf("storage.getSpace", "console.notify")) successText(it.getString("id"), answer) else defaultRoute(it) }
        }
        val client = nova(transport, FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, emptySet())))
        client.connect(); client.login()

        answer = """{"disk":"usb0","available":true,"free_bytes":0,"total_bytes":9007199254740993,"later":[]}"""
        assertEquals(DiskSpace(0, 9007199254740993), client.diskSpace("usb0"))
        assertEquals("""{"disk":"usb0"}""", transport.request("storage.getSpace").getJSONObject("params").toString())
        answer = """{"disk":"usb0","available":false}"""
        assertNull(client.diskSpace("usb0"))
        for (bad in listOf(
            """{"disk":"usb1","available":true,"free_bytes":1,"total_bytes":2}""", // another disk's
            """{"disk":"usb0","available":true,"free_bytes":3,"total_bytes":2}""",
            """{"disk":"usb0","available":true,"free_bytes":-1,"total_bytes":2}""",
            """{"disk":"usb0","available":true,"free_bytes":1.0,"total_bytes":2}""",
            """{"disk":"usb0","available":true,"free_bytes":1}""",
            """{"disk":"usb0","available":"false"}""",
            """{"disk":"usb0"}""",
        )) {
            answer = bad
            assertEquals(bad, NovaErrorCode.PROTOCOL_ERROR, asNova(runCatching { client.diskSpace("usb0") }.exceptionOrNull()).code)
        }
        answer = """{"disk":"internal","available":false}""" // no console is without it
        assertEquals(NovaErrorCode.PROTOCOL_ERROR, asNova(runCatching { client.diskSpace("internal") }.exceptionOrNull()).code)
        assertEquals(10, NovaClient.DISKS.size)

        answer = "{}"
        client.sendNotice("Install finished.")
        assertEquals("""{"text":"Install finished."}""", transport.request("console.notify").getJSONObject("params").toString())
    }

    @Test
    fun releasesAreInOrder() {
        val inOrder = listOf("0.1.0-dev.2", "0.1.0-dev.10", "0.1.0", "0.1.1-dev.1", "0.2.0-dev.1", "1.0.0").map { NovaVersion.parse(it)!! }
        assertEquals(inOrder, inOrder.shuffled().sorted())
        for (odd in listOf("v0.1.0", "0.1.0-dev.0", "0.1.0-dev.01", " 0.1.0", "0.1.0-local", "0.1.0\n", "100000.0.0", "0.1.0-dev.1000000000")) assertNull(odd, NovaVersion.parse(odd))
    }
}
