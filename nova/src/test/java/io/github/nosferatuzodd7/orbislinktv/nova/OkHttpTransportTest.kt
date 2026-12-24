package io.github.nosferatuzodd7.orbislinktv.nova

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private val http = FakeClient()
    private val transport = OkHttpTransport("ws://192.0.2.10:7710/nova/v1", http)
    private val closes = AtomicInteger()
    private var telling: () -> Unit = {}
    private val listener = object : NovaTransport.Listener {
        override fun onOpen() = Unit
        override fun onMessage(text: String) = Unit
        override fun onFailure(error: Throwable) = Unit
        override fun onClosed(code: Int, reason: String) {
            closes.incrementAndGet()
            telling()
        }
    }

    private fun assertWaitsForTheTransport(thread: Thread) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (thread.isAlive && thread.state != Thread.State.BLOCKED && System.nanoTime() < deadline) Thread.sleep(1)
        assertEquals(Thread.State.BLOCKED, thread.state)
    }

    // The Bridge ends a session with a notice and then a close; an app that logs in again at the notice races the close.

    @Test
    fun theNextConnectionWaitsForTheOldOnesCloseToBeTold() {
        val delivering = CountDownLatch(1)
        val delivered = CountDownLatch(1)
        telling = { delivering.countDown(); delivered.await(10, TimeUnit.SECONDS) }
        transport.connect(listener)
        val (old, callbacks) = http.opened.single()

        val closing = thread { callbacks.onClosed(old, 1008, "") }
        assertTrue(delivering.await(10, TimeUnit.SECONDS))
        val closed = AtomicBoolean()
        val again = thread { transport.close(); closed.set(true); transport.connect(listener) }
        assertWaitsForTheTransport(again)
        assertFalse("it already waits in close()", closed.get())

        delivered.countDown()
        again.join(10_000)
        closing.join(10_000)
        assertEquals(2, http.opened.size)
        callbacks.onClosed(old, 1008, "")
        assertEquals("the old one is not heard any more", 1, closes.get())
    }

    @Test
    fun aCloseThatWasWaitingIsNotToldToTheNextConnection() {
        transport.connect(listener)
        val (old, callbacks) = http.opened.single()
        val closing = synchronized(transport) {
            thread { callbacks.onClosed(old, 1008, "") }.also {
                assertWaitsForTheTransport(it)
                transport.close()
                transport.connect(listener)
            }
        }
        closing.join(10_000)
        assertEquals(0, closes.get())
    }
}
