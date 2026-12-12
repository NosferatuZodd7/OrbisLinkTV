// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.Socket

/**
 * Regression for finding 3 (Medium): when the 120 s window ends with no connection, the announcer must stop and
 * the TCP listener must close. Before the fix [TransferWindow.awaitOnLinkConnection] returned null and left both
 * running.
 */
class TransferWindowExpiryTest {
    private val loopback: InetAddress = InetAddress.getLoopbackAddress()

    private fun announcerThreads() = Thread.getAllStackTraces().keys.count { it.name == "oltr-announce" && it.isAlive }

    @Test
    fun anExpiredWindowStopsAnnouncingAndClosesTheListener() {
        val before = announcerThreads()
        val window = TransferWindow("OrbisLinkTV".toByteArray())
        try {
            window.startAnnouncing()
            val port = window.port

            // The window ends with no connection (deadline already past).
            assertNull(window.awaitOnLinkConnection(System.currentTimeMillis() - 1))

            // The listener must be closed: a loopback connect is refused.
            var refused = false
            try {
                Socket(loopback, port).use { }
            } catch (_: IOException) {
                refused = true
            }
            assertTrue("the TCP listener must be closed after the window expires", refused)

            // Announcing must have stopped (the daemon thread exits on interrupt).
            val deadline = System.currentTimeMillis() + 2000
            while (announcerThreads() > before && System.currentTimeMillis() < deadline) Thread.sleep(20)
            assertEquals("the announcer thread must stop when the window expires", before, announcerThreads())
        } finally {
            window.close()
        }
    }
}
