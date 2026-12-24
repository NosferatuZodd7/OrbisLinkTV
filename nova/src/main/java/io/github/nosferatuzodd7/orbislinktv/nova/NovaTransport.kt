package io.github.nosferatuzodd7.orbislinktv.nova

import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * The WebSocket behind the client, as an interface so tests drive a fake. One text-frame channel carries requests,
 * responses and events (PROTOCOL.md §1). Callbacks arrive on the transport's own thread.
 */
interface NovaTransport {
    /** Opens a fresh connection and delivers lifecycle and messages to [listener]. */
    fun connect(listener: Listener)

    /** Sends one text frame. Returns false if it could not be enqueued (the socket is null, closing or closed). */
    fun send(text: String): Boolean

    /** Closes the connection (no more callbacks expected after). */
    fun close()

    interface Listener {
        fun onOpen()
        fun onMessage(text: String)
        fun onClosed(code: Int, reason: String)
        fun onFailure(error: Throwable)
    }
}

/** The pings notice a console that is gone without closing the connection: its plug pulled, the network lost. */
internal fun novaHttp(pingMs: Long = 15_000): OkHttpClient =
    OkHttpClient.Builder().addInterceptor(::proceedWhateverRetryAfterSays).pingInterval(pingMs, TimeUnit.MILLISECONDS).build()

/**
 * [NovaTransport] over an OkHttp WebSocket. v1 has no TLS (PROTOCOL.md §1), so [url] is normally
 * `ws://<console>:7710/nova/v1`; the host app must permit cleartext to the console (network-security config). This
 * module is the client only and does not change the app manifest. OkHttp sends no `Origin` header (§1). Unit tests
 * drive the state machine through a fake transport; this class is exercised by the interop test against the SDK mock.
 *
 * OkHttp is an implementation detail: the public constructor takes only [url] so a consumer never needs okhttp on its
 * own classpath. The internal constructor injecting an [OkHttpClient] is for same-module tests.
 */
class OkHttpTransport internal constructor(
    private val url: String,
    private val client: OkHttpClient,
) : NovaTransport {
    constructor(url: String) : this(url, novaHttp())

    @Volatile private var socket: WebSocket? = null

    @Synchronized
    override fun connect(listener: NovaTransport.Listener) {
        socket?.close(1000, null) // one connection at a time: drop any previous socket before opening a new one
        // OkHttp routes WebSockets over http(s); ws:// / wss:// map to http:// / https://.
        val httpUrl = url.replaceFirst("ws://", "http://").replaceFirst("wss://", "https://")
        val request = Request.Builder().url(httpUrl).build()
        // Each callback is ignored unless it comes from the socket that is currently ours, so a superseded or
        // already-closed connection cannot deliver a stale hello, message or failure into the live session.
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                ifOurs(webSocket) { listener.onOpen() }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                ifOurs(webSocket) { listener.onMessage(text) }
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, null) // complete the close handshake even for a superseded socket
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                ifOurs(webSocket) { listener.onClosed(code, reason) }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                ifOurs(webSocket) { listener.onFailure(bridgeFull(response) ?: t) }
            }
        })
    }

    // Checked and delivered in one step, under the lock of connect() and close(): a close already past the check would
    // otherwise reach the client after it opened the next connection, and end that one.
    private inline fun ifOurs(webSocket: WebSocket, deliver: () -> Unit) = synchronized(this) {
        if (webSocket === socket) deliver()
    }

    override fun send(text: String): Boolean = socket?.send(text) ?: false

    // §1: a Bridge at its connection limit refuses the upgrade with HTTP 503 and Retry-After (seconds). That is "a
    // Bridge is there but full", so it is reported retryable with the wait, not as "no Bridge".
    private fun bridgeFull(response: Response?): NovaException? {
        if (response?.code != 503) return null
        val seconds = response.header("Retry-After")?.trim()?.toLongOrNull()?.takeIf { it >= 0 }?.coerceAtMost(NovaException.MAX_RETRY_AFTER_MS / 1000)
        return NovaException(
            NovaErrorCode.TRANSPORT_ERROR, "Bridge is full (HTTP 503)", retryable = true, retryAfterMs = seconds?.times(1000),
        )
    }

    @Synchronized
    override fun close() {
        socket?.close(1000, null)
        socket = null
    }
}

// OkHttp reads a 503's Retry-After as an Int by itself, and one that no Int holds is thrown on a thread of its own, which
// ends the app. As an IOException it is a connection that failed, like any other.
private fun proceedWhateverRetryAfterSays(chain: Interceptor.Chain): Response = try {
    chain.proceed(chain.request())
} catch (e: NumberFormatException) {
    throw IOException("HTTP 503 with a Retry-After that is no wait", e)
}
