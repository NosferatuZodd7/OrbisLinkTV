package io.github.nosferatuzodd7.orbislinktv.nova

import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Signing against the Appendix A wire vectors, and response/event parsing. Robolectric for a real org.json. */
@RunWith(RobolectricTestRunner::class)
class NovaMessagesTest {
    private val sessionKey = NovaCrypto.hexToBytes("efe40f15a47b610223f7fead6ee4fcc36ca8b05411c76a7db6884483fe345b6a")

    @Test
    fun signedRequestMatchesAppendixAWireText() {
        assertEquals(
            """{"id":"c-1","method":"system.getInfo","params":{},"protocol":"nova.bridge","seq":1,"version":"1.0","mac":"aa70ea742b2edd983baf27de1dbd067df4ba9e1d3fb99fbe4176d3a96d798580"}""",
            NovaMessages.signed("c-1", "system.getInfo", JSONObject(), 1, sessionKey),
        )
    }

    @Test
    fun signedRequestWithNestedMacInParamsMatchesVector() {
        // The nested `mac` is ordinary data and must survive; only the top-level `mac` is blanked.
        val params = JSONObject().put("note", JSONObject().put("mac", "a".repeat(64)))
        assertEquals(
            """{"id":"c-2","method":"system.getStatus","params":{"note":{"mac":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}},"protocol":"nova.bridge","seq":2,"version":"1.0","mac":"571243fabc9e7f7ec6511d2aefde99607cdc947e77203fd1f6643dd699690691"}""",
            NovaMessages.signed("c-2", "system.getStatus", params, 2, sessionKey),
        )
    }

    @Test
    fun rateLimitedErrorCarriesRetryAfter() {
        val ex = NovaMessages.parseError(
            JSONObject("""{"code":"RATE_LIMITED","message":"slow down","retryable":true,"details":{"retry_after_ms":5000}}"""),
        )
        assertEquals(NovaErrorCode.RATE_LIMITED, ex.code)
        assertTrue(ex.retryable)
        assertEquals(5000L, ex.retryAfterMs)
    }

    /** What the console asks for is added to a clock: it must neither overflow it nor go back in it. */
    @Test
    fun theWaitAConsoleAsksForIsBounded() {
        fun wait(ms: String) = NovaMessages.parseError(JSONObject("""{"code":"RATE_LIMITED","message":"","details":{"retry_after_ms":$ms}}""")).retryAfterMs
        assertEquals(listOf(3_600_000L, 3_600_000L, 3_600_000L, 0L), listOf("3600000", "3600001", "9223372036854775807", "-1").map(::wait))
    }

    /** The same for a full Bridge's `Retry-After`, in seconds. One that no Int holds ended the app from OkHttp's own thread. */
    @Test
    fun theWaitAFullBridgeAsksForIsBounded() {
        for ((header, ms) in listOf("5" to 5_000L, "2147483647" to 3_600_000L, "+9223372036854775807" to 3_600_000L, "2147483648" to null)) ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            thread {
                server.accept().use {
                    val request = it.getInputStream().bufferedReader()
                    while (request.readLine().isNotEmpty()) continue
                    it.getOutputStream().write("HTTP/1.1 503 Service Unavailable\r\nRetry-After: $header\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                }
            }
            val failure = CompletableFuture<Throwable>()
            OkHttpTransport("ws://127.0.0.1:${server.localPort}/nova/v1").connect(object : NovaTransport.Listener {
                override fun onOpen() = Unit
                override fun onMessage(text: String) = Unit
                override fun onClosed(code: Int, reason: String) = Unit
                override fun onFailure(error: Throwable) { failure.complete(error) }
            })
            val error = failure.get(10, TimeUnit.SECONDS)
            assertEquals(header, ms, (error as? NovaException)?.retryAfterMs)
            assertTrue("$error", error is NovaException || error.cause is NumberFormatException) // caught here, not thrown on
        }
    }

    @Test
    fun unknownWireCodeMapsToUnknown() {
        assertEquals(NovaErrorCode.UNKNOWN, NovaMessages.parseError(JSONObject("""{"code":"FUTURE_CODE","message":"","retryable":false}""")).code)
    }

    @Test
    fun parsesHelloPayload() {
        val hello = NovaMessages.parseHello(JSONObject(helloText()))
        assertEquals(SERVER_NONCE, hello.serverNonce)
        assertEquals("1.2.3", hello.bridgeVersion)
        assertEquals(listOf("1.0"), hello.protocolVersions)
        assertEquals("nova", hello.provider)
    }

    @Test
    fun parsesEventWithNullCorrelationId() {
        val event = NovaMessages.parseEvent(JSONObject(eventText("game.started", "e-7")))
        assertEquals("game.started", event.event)
        assertEquals("e-7", event.eventId)
        assertNull(event.correlationId)
    }

    @Test
    fun parsesCapabilityFlagsAndNullPermission() {
        val caps = NovaMessages.parseCapabilities(JSONArray(MANIFEST))
        val status = caps.first { it.id == "system.status" }
        assertEquals(Scope.READ_SYSTEM, status.permissionRequired)
        assertTrue(status.supported && status.available && status.granted)
        assertEquals(false, caps.first { it.id == "diagnostics" }.supported)
    }

    @Test
    fun capabilityWithAnUnknownScopeIsSkippedNotTreatedAsOpen() {
        val manifest = JSONArray(MANIFEST).put(
            JSONObject("""{"id":"files.read","supported":true,"available":true,"permission_required":"READ_FILES","granted":true,"provider":"nova","platforms":["ps4"],"limitations":[],"version":"1.2"}"""),
        ).put(
            JSONObject("""{"id":"system.ping","supported":true,"available":true,"permission_required":null,"granted":true,"provider":"nova","platforms":["ps4"],"limitations":[],"version":"1.0"}"""),
        )
        val caps = NovaMessages.parseCapabilities(manifest)
        assertTrue(caps.none { it.id == "files.read" }) // §9: a scope from a newer minor makes it unusable here
        assertEquals(null, caps.first { it.id == "system.ping" }.permissionRequired) // null still means "no scope"
        assertEquals(5, caps.size)
    }
}
