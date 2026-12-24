// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.SECONDS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The loader's connection held open: the payload whole on one side, what it prints on the other. */
class LoaderSessionTest {
    private val lines = LinkedBlockingQueue<String>()

    @Test
    fun thePayloadGoesWholeAndItsLinesComeBackUntilItIsClosed() {
        val payload = ByteArray(300_000) { (it % 251).toByte() }
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { loader ->
            val session = LoaderSession("127.0.0.1", loader.localPort, payload) { lines += it }
            loader.accept().use { console ->
                console.soTimeout = 5_000
                assertTrue(payload.contentEquals(console.getInputStream().readNBytes(payload.size)))
                console.getOutputStream().write(("one\r\nt" + "\u0000\n" + "x".repeat(10_000) + "\n\nlast\n").toByteArray())
                assertEquals("one", lines.poll(5, SECONDS))
                assertEquals("t", lines.poll(5, SECONDS))
                assertEquals(4096, lines.poll(5, SECONDS)?.length) // never without end
                assertEquals("last", lines.poll(5, SECONDS))
                assertNull(session.error)
                session.close()
                assertEquals(-1, console.getInputStream().read())
            }
        }
    }

    @Test
    fun aClosedPortIsSaid() {
        val port = ServerSocket(0).use { it.localPort }
        val session = LoaderSession("127.0.0.1", port, ByteArray(1)) { lines += it }
        val end = System.nanoTime() + 5_000_000_000
        while (session.error == null && System.nanoTime() < end) Thread.sleep(10)
        assertTrue(!session.error.isNullOrEmpty())
    }
}
