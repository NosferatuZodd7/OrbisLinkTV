// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * Finding 4 (§6.3): a phase's read limit is an ABSOLUTE deadline, so a peer that keeps trickling bytes cannot
 * keep a phase alive forever. The pre-fix code set a fixed per-read socket timeout that every arriving frame
 * reset, which the interop stall harness showed let PC_HELLO run to 60/90/150 s instead of the spec's 30 s.
 */
class DeadlineInputStreamTest {
    private val sockets = mutableListOf<Socket>()
    private var server: ServerSocket? = null

    @After fun tearDown() {
        sockets.forEach { runCatching { it.close() } }
        server?.let { runCatching { it.close() } }
    }

    /** A loopback pair: raw sockets work in plain JVM tests (only OnLink rejects loopback, not TCP itself). */
    private fun pair(): Pair<Socket, Socket> {
        val srv = ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress()).also { server = it }
        val client = Socket(srv.inetAddress, srv.localPort).also { sockets += it }
        val accepted = srv.accept().also { sockets += it }
        return client to accepted
    }

    @Test fun readsBeforeTheDeadlinePassButReadsAfterItFailImmediately() {
        val (client, accepted) = pair()
        val stream = RegistrationReceiver.DeadlineInputStream(accepted, accepted.getInputStream())
        stream.deadline = System.currentTimeMillis() + 300

        client.getOutputStream().write(0x42)
        client.getOutputStream().flush()
        assertEquals(0x42, stream.read()) // within the deadline: fine

        // The deadline passes while the peer sends nothing more.
        Thread.sleep(350)
        try {
            stream.read() // the peer is still "connected" and could trickle, but the absolute deadline is spent
            fail("a read past the absolute phase deadline must time out, not wait for the peer")
        } catch (_: SocketTimeoutException) {
            // expected
        }
    }

    @Test fun aTricklingPeerCannotExtendThePhasePastTheDeadline() {
        val (client, accepted) = pair()
        val stream = RegistrationReceiver.DeadlineInputStream(accepted, accepted.getInputStream())
        stream.deadline = System.currentTimeMillis() + 400

        // Peer trickles one byte, then stalls. A per-read (reset) timeout would ride each byte and never expire;
        // the absolute deadline fires regardless, within a bounded time of being set.
        client.getOutputStream().write(0x01)
        client.getOutputStream().flush()
        assertEquals(0x01, stream.read())

        val start = System.currentTimeMillis()
        try {
            stream.read()
            fail("the stalled phase must end at the absolute deadline")
        } catch (_: SocketTimeoutException) {
            val elapsed = System.currentTimeMillis() - start
            if (elapsed > 1_000) fail("the deadline fired $elapsed ms after the last read, not promptly")
        }
    }
}
