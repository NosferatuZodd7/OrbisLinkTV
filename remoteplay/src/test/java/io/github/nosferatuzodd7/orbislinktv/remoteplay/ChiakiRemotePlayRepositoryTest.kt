// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ChiakiRemotePlayRepositoryTest {
    private val ps5 = arrayOf<String?>(
        "1122334455AA", "Sala", "", "ready", "1", "09000000", null,
    ).map { it?.toByteArray() }.toTypedArray()

    private class FakeNative(
        val probe: (String) -> Array<ByteArray?> = { emptyArray() },
        val scan: () -> Array<ByteArray?> = { emptyArray() },
    ) : DiscoveryNative {
        var thread: Thread? = null
        var probed: String? = null

        override fun probe(address: String, timeoutMs: Int): Array<ByteArray?> {
            thread = Thread.currentThread()
            probed = address
            return probe(address)
        }

        override fun scan(timeoutMs: Int): Array<ByteArray?> {
            thread = Thread.currentThread()
            return scan()
        }
    }

    @Test
    fun `addConsole returns the console and fills in the address it asked`() = runBlocking {
        val native = FakeNative(probe = { ps5 })
        val console = discoveryRepository(native).addConsole(" 192.168.1.20 ").getOrThrow()
        assertEquals("192.168.1.20", native.probed)
        assertEquals("192.168.1.20", console.address)
        assertEquals("Sala", console.name)
    }

    @Test
    fun `addConsole fails clearly when nobody answers`() = runBlocking {
        val error = discoveryRepository(FakeNative()).addConsole("192.168.1.99").exceptionOrNull()
        assertTrue(error is DiscoveryException.NoAnswer)
        assertTrue(error!!.message!!.contains("192.168.1.99"))
    }

    @Test
    fun `addConsole refuses blank and unresolvable addresses`() = runBlocking {
        val native = FakeNative(probe = { throw IllegalArgumentException("Failed to parse address") })
        val repository = discoveryRepository(native)
        assertTrue(repository.addConsole("   ").exceptionOrNull() is DiscoveryException.InvalidAddress)
        assertTrue(repository.addConsole("no such host").exceptionOrNull() is DiscoveryException.InvalidAddress)
    }

    @Test
    fun `socket and library failures become Unavailable instead of crashing`() = runBlocking {
        val noSocket = discoveryRepository(FakeNative(scan = { throw IOException("Network error") }))
        assertTrue(noSocket.discoverConsoles().exceptionOrNull() is DiscoveryException.Unavailable)
        val noLibrary = discoveryRepository(FakeNative(probe = { throw UnsatisfiedLinkError("no chiakijni") }))
        assertTrue(noLibrary.addConsole("192.168.1.20").exceptionOrNull() is DiscoveryException.Unavailable)
    }

    @Test
    fun `discoverConsoles returns what answered, or an empty list`() = runBlocking {
        assertEquals(listOf("Sala"), discoveryRepository(FakeNative(scan = { ps5 })).discoverConsoles().getOrThrow().map { it.name })
        assertEquals(emptyList<Console>(), discoveryRepository(FakeNative()).discoverConsoles().getOrThrow())
    }

    @Test
    fun `native calls never run on the caller's thread`() = runBlocking {
        val native = FakeNative()
        discoveryRepository(native).discoverConsoles()
        assertNotEquals(Thread.currentThread(), native.thread)
        discoveryRepository(native).addConsole("192.168.1.20")
        assertNotEquals(Thread.currentThread(), native.thread)
    }
}

// Discovery never touches registration or the store.
private fun discoveryRepository(native: DiscoveryNative) = ChiakiRemotePlayRepository(
    native,
    object : RegistrationNative {
        override fun register(address: String, ps5: Boolean, systemVersion: String, accountId: ByteArray, pin: Int, timeoutMs: Int) =
            error("not used")

        override fun wakeup(address: String, registKey: ByteArray, ps5: Boolean) = error("not used")
    },
    io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialStore(java.io.File("/nonexistent/credentials.bin")) { error("not used") },
)
