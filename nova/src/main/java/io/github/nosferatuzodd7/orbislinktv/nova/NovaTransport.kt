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

    /** Sends one text frame. */
    fun send(text: String)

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
 */
class OkHttpTransport(
    private val url: String,
    private val client: OkHttpClient = OkHttpClient(),
) : NovaTransport {
    @Volatile private var socket: WebSocket? = null

    override fun connect(listener: NovaTransport.Listener) {
        // OkHttp routes WebSockets over http(s); ws:// / wss:// map to http:// / https://.
        val httpUrl = url.replaceFirst("ws://", "http://").replaceFirst("wss://", "https://")
        val request = Request.Builder().url(httpUrl).build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = listener.onOpen()
            override fun onMessage(webSocket: WebSocket, text: String) = listener.onMessage(text)
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, null)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = listener.onClosed(code, reason)
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = listener.onFailure(t)
        })
    }

    override fun send(text: String) {
        socket?.send(text)
    }

    override fun close() {
        socket?.close(1000, null)
        socket = null
    }
}
