package io.github.nosferatuzodd7.orbislinktv.nova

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

/**
 * [NovaTransport] over an OkHttp WebSocket. v1 has no TLS (PROTOCOL.md §1), so [url] is normally
 * `ws://<console>:7710/nova/v1`; the host app must permit cleartext to the console (network-security config). This
 * module is the client only and does not change the app manifest. Not covered by unit tests (needs a live server);
 * the state machine is tested through a fake transport.
 *
 * OkHttp is an implementation detail: the public constructor takes only [url] so a consumer never needs okhttp on its
 * own classpath. The internal constructor injecting an [OkHttpClient] is for same-module tests.
 */
class OkHttpTransport internal constructor(
    private val url: String,
    private val client: OkHttpClient,
) : NovaTransport {
    constructor(url: String) : this(url, OkHttpClient())

    @Volatile private var socket: WebSocket? = null

    override fun connect(listener: NovaTransport.Listener) {
        socket?.close(1000, null) // one connection at a time: drop any previous socket before opening a new one
        // OkHttp routes WebSockets over http(s); ws:// / wss:// map to http:// / https://.
        val httpUrl = url.replaceFirst("ws://", "http://").replaceFirst("wss://", "https://")
        val request = Request.Builder().url(httpUrl).build()
        // Each callback is ignored unless it comes from the socket that is currently ours, so a superseded or
        // already-closed connection cannot deliver a stale hello, message or failure into the live session.
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (webSocket === socket) listener.onOpen()
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (webSocket === socket) listener.onMessage(text)
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, null) // complete the close handshake even for a superseded socket
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (webSocket === socket) listener.onClosed(code, reason)
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (webSocket === socket) listener.onFailure(t)
            }
        })
    }

    override fun send(text: String): Boolean = socket?.send(text) ?: false

    override fun close() {
        socket?.close(1000, null)
        socket = null
    }
}
