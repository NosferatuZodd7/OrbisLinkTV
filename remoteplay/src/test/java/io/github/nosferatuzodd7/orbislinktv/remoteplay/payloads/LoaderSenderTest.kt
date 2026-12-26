// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.FutureTask
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A payload to a loader port that is closed, or that takes the connection and then nothing more. */
class LoaderSenderTest {
    private val sender = TcpLoaderSender(writeTimeoutMs = 400)

    @Test(timeout = 20_000)
    fun aLoaderThatStopsTakingThePayloadIsGivenUpAndIsNotAClosedPort() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { silent ->
            assertEquals(false to true, sender.send("127.0.0.1", silent.localPort, ByteArray(16 shl 20)).run { sent to opened })
        }
        val closed = ServerSocket(0).use { it.localPort }
        assertEquals(false to false, sender.send("127.0.0.1", closed, ByteArray(1)).run { sent to opened })
    }

    @Test(timeout = 20_000)
    fun aPayloadArrivesWhole() {
        val payload = ByteArray(16 shl 20) { (it % 251).toByte() }
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { loader ->
            val got = FutureTask { loader.accept().use { it.getInputStream().readBytes() } }
            thread(isDaemon = true) { got.run() }
            assertTrue(TcpLoaderSender().send("127.0.0.1", loader.localPort, payload).sent)
            assertTrue(payload.contentEquals(got.get()))
        }
    }
}
