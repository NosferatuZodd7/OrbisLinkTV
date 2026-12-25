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
        "1122334455AA", "Sala", "", "ready", "1", "09000000", null, null,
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
        val console = discoveryRepository(native).addConsole(" 192.0.2.20 ").getOrThrow()
        assertEquals("192.0.2.20", native.probed)
        assertEquals("192.0.2.20", console.address)
        assertEquals("Sala", console.name)
    }

    @Test
    fun `addConsole fails clearly when nobody answers`() = runBlocking {
        val error = discoveryRepository(FakeNative()).addConsole("192.0.2.99").exceptionOrNull()
        assertTrue(error is DiscoveryException.NoAnswer)
        assertTrue(error!!.message!!.contains("192.0.2.99"))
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
        assertTrue(noLibrary.addConsole("192.0.2.20").exceptionOrNull() is DiscoveryException.Unavailable)
    }

    @Test
    fun `discoverConsoles returns what answered, or an empty list`() = runBlocking {
        assertEquals(listOf("Sala"), discoveryRepository(FakeNative(scan = { ps5 })).discoverConsoles().getOrThrow().map { it.name })
        assertEquals(emptyList<Console>(), discoveryRepository(FakeNative()).discoverConsoles().getOrThrow())
    }

    // Before a step that cannot be undone a silent console is asked once more, and then it is a no.
    @Test
    fun `a silent console is still itself, unless it must be sure`() = runBlocking {
        val console = Console("1122334455aa", "Sala", "192.0.2.20", ConsoleState.Ready, isPs5 = true, systemVersion = "09000000")
        val other = console.copy(id = "000000000001")
        fun repository(vararg answers: Array<ByteArray?>) = answers.toMutableList().let { left -> discoveryRepository(FakeNative(probe = { left.removeAt(0) })) to left }
        val silence = emptyArray<ByteArray?>()
        for ((answers, one, sure, expected) in listOf(
            Case(listOf(silence), console, false, true), Case(listOf(silence, silence), console, true, false), Case(listOf(silence, ps5), console, true, true),
            Case(listOf(ps5), console, false, true), Case(listOf(ps5), console, true, true),
            Case(listOf(ps5), other, false, false), Case(listOf(ps5), other, true, false), Case(listOf(silence, ps5), other, true, false),
        )) {
            val (repository, left) = repository(*answers.toTypedArray())
            assertEquals(expected to 0, repository.isStill(one, sure) to left.size)
        }
        // Never remembered: the next one is asked anew.
        for (sure in listOf(true, false)) {
            val (repository, left) = repository(ps5, ps5, silence, silence, ps5)
            assertEquals(listOf(true, false), listOf(console, other).map { repository.isStill(it, sure) })
            assertEquals(!sure, repository.isStill(console, sure))
            if (sure) assertEquals(true to 0, repository.isStill(console, sure) to left.size)
        }
    }

    private data class Case(val answers: List<Array<ByteArray?>>, val console: Console, val sure: Boolean, val expected: Boolean)

    @Test
    fun `native calls never run on the caller's thread`() = runBlocking {
        val native = FakeNative()
        discoveryRepository(native).discoverConsoles()
        assertNotEquals(Thread.currentThread(), native.thread)
        discoveryRepository(native).addConsole("192.0.2.20")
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
