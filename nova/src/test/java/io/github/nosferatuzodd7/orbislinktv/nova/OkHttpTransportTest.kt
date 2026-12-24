package io.github.nosferatuzodd7.orbislinktv.nova

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OkHttpTransportTest {
    private class FakeSocket(private val request: Request) : WebSocket {
        override fun request() = request
        override fun queueSize() = 0L
        override fun send(text: String) = true
        override fun send(bytes: ByteString) = true
        override fun close(code: Int, reason: String?) = true
        override fun cancel() = Unit
    }

    private class FakeClient : OkHttpClient() {
        val opened = ArrayList<Pair<WebSocket, WebSocketListener>>()
        override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket =
            FakeSocket(request).also { opened += it to listener }
    }

    /** The Bridge ends a session with a notice and then a close; an app that logs in again at the notice races the close. */
    @Test
    fun theOldConnectionsCloseNeverReachesTheNextOne() {
        val http = FakeClient()
        val transport = OkHttpTransport("ws://192.0.2.10:7710/nova/v1", http)
        val delivering = CountDownLatch(1)
        val delivered = CountDownLatch(1)
        val closes = AtomicInteger()
        val listener = object : NovaTransport.Listener {
            override fun onOpen() = Unit
            override fun onMessage(text: String) = Unit
            override fun onFailure(error: Throwable) = Unit
            override fun onClosed(code: Int, reason: String) {
                closes.incrementAndGet()
                delivering.countDown()
                delivered.await(10, TimeUnit.SECONDS)
            }
        }
        transport.connect(listener)
        val (old, callbacks) = http.opened.single()

        val closing = thread { callbacks.onClosed(old, 1008, "") }
        assertTrue(delivering.await(10, TimeUnit.SECONDS))
        val again = thread { transport.close(); transport.connect(listener) }
        again.join(300)
        assertEquals("a new connection waits for the old one's close to be told", 1, http.opened.size)

        delivered.countDown()
        again.join(10_000)
        closing.join(10_000)
        assertEquals(2, http.opened.size)
        callbacks.onClosed(old, 1008, "")
        assertEquals("the old one is not heard any more", 1, closes.get())
    }
}
