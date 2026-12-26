// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay

import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnavailableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnreadableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.RegisteredConsole
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import javax.crypto.KeyGenerator

class RegistrationTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val store by lazy { CredentialStore(tmp.root.resolve("credentials.bin")) { key } }

    private val ps5 = Console("AABBCCDDEEFF", "Sala", "192.0.2.20", ConsoleState.Standby, true, "09000000")
    private val registKey = "0a1b2c3d".toByteArray().copyOf(16) // as chiaki pads it with \0
    private val rpKey = ByteArray(16) { (it * 7).toByte() }

    private fun blob(outcome: Int, detail: Int = 0): ByteArray {
        val buffer = ByteBuffer.allocate(RegistBlob.SIZE).putInt(outcome).putInt(detail)
        if (outcome == RegistBlob.OK) {
            buffer.putInt(1000100).putInt(2)
            buffer.put(byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte(), 0xEE.toByte(), 0xFF.toByte()))
            buffer.put("PS5-Sala 🎮".toByteArray().copyOf(0x20)).put(registKey).put(rpKey)
        }
        return buffer.array()
    }

    private class FakeNative(var result: () -> ByteArray = { error("unexpected") }) : RegistrationNative {
        var pin: Int? = null
        var accountId: ByteArray? = null
        var returned: ByteArray? = null
        var woke: Triple<String, ByteArray, Boolean>? = null
        var wakeResult = 0

        override fun register(address: String, ps5: Boolean, systemVersion: String, accountId: ByteArray, pin: Int, timeoutMs: Int): ByteArray {
            this.pin = pin
            this.accountId = accountId.copyOf()
            return result().also { returned = it }
        }

        override fun wakeup(address: String, registKey: ByteArray, ps5: Boolean): Int {
            woke = Triple(address, registKey.copyOf(), ps5)
            return wakeResult
        }
    }

    private fun repository(native: RegistrationNative) = ChiakiRemotePlayRepository(
        object : DiscoveryNative {
            override fun probe(address: String, timeoutMs: Int) = error("not used")
            override fun scan(timeoutMs: Int) = error("not used")
        },
        native,
        store,
    )

    @Test
    fun `a registration is stored with its keys and returned without them`() = runBlocking {
        val native = FakeNative { blob(RegistBlob.OK) }
        val registration = repository(native).registerConsole(ps5, "1234 5678", "1234567890123456789").getOrThrow()

        assertEquals(Registration("AABBCCDDEEFF", "PS5-Sala 🎮", "FYHpffQQIhE=", true), registration)
        assertEquals(12345678, native.pin)
        assertArrayEquals(AccountId.parse("FYHpffQQIhE=").getOrThrow().bytes(), native.accountId)
        val stored = store.all().single()
        assertArrayEquals(registKey, stored.registKey)
        assertArrayEquals(rpKey, stored.rpKey)
        assertEquals(1000100, stored.target)
        assertEquals(2, stored.rpKeyType)
        // The native result held the keys: it is wiped once read.
        assertTrue(native.returned!!.all { it == 0.toByte() })
        assertEquals(listOf(registration), repository(native).registrations().getOrThrow())
    }

    @Test
    fun `bad PIN or account ID never reach the console`() = runBlocking {
        val native = FakeNative()
        val repository = repository(native)
        for (pin in listOf("", "1234567", "123456789", "1234567a")) {
            assertTrue(pin, repository.registerConsole(ps5, pin, "1234567890123456789").exceptionOrNull() is RegistrationException.InvalidPin)
        }
        assertTrue(repository.registerConsole(ps5, "12345678", "nope").exceptionOrNull() is RegistrationException.InvalidAccountId)
        assertNull(native.pin)
    }

    @Test
    fun `refusals map to their reason and store nothing`() = runBlocking {
        val cases = mapOf(
            0x80108b09.toInt() to RejectReason.WrongPin,
            0x80108b02.toInt() to RejectReason.AccountNotRecognised,
            0x80108b10.toInt() to RejectReason.InUse,
            0x80108b15.toInt() to RejectReason.ConsoleCrashed,
            0x80108b11.toInt() to RejectReason.VersionMismatch,
            0x80108b03.toInt() to RejectReason.NotReady,
            0x80108b12.toInt() to RejectReason.NotReady,
            0x80108bff.toInt() to RejectReason.Other,
        )
        for ((code, reason) in cases) {
            val error = repository(FakeNative { blob(RegistBlob.REJECTED, code) }).registerConsole(ps5, "12345678", "1").exceptionOrNull()
            assertEquals(reason, (error as RegistrationException.Rejected).reason)
        }
        assertTrue(repository(FakeNative { blob(RegistBlob.TIMEOUT) }).registerConsole(ps5, "12345678", "1").exceptionOrNull() is RegistrationException.NoAnswer)
        assertTrue(repository(FakeNative { blob(RegistBlob.START_FAILED, 6) }).registerConsole(ps5, "12345678", "1").exceptionOrNull() is RegistrationException.Unavailable)
        assertTrue(repository(FakeNative { throw UnsatisfiedLinkError("no .so") }).registerConsole(ps5, "12345678", "1").exceptionOrNull() is RegistrationException.Unavailable)
        assertFalse(tmp.root.resolve("credentials.bin").exists())
    }

    @Test
    fun `an unreadable store reaches the caller typed, and forgetting all clears it`() = runBlocking {
        tmp.root.resolve("credentials.bin").writeBytes(ByteArray(40) { 1 })
        val native = FakeNative { blob(RegistBlob.OK) }
        val repository = repository(native)
        assertTrue(repository.registrations().exceptionOrNull() is CredentialsUnreadableException)
        assertTrue(repository.registerConsole(ps5, "12345678", "1").exceptionOrNull() is CredentialsUnreadableException)
        assertEquals("the console is not asked when the keys could not be saved", null, native.pin)
        assertTrue(repository.wakeConsole(ps5).exceptionOrNull() is CredentialsUnreadableException)

        repository.forgetAllRegistrations().getOrThrow()
        assertEquals(emptyList<Registration>(), repository.registrations().getOrThrow())
    }

    @Test
    fun `a Keystore that fails for now reaches the caller as retryable, and nothing is deleted`() = runBlocking {
        repository(FakeNative { blob(RegistBlob.OK) }).registerConsole(ps5, "12345678", "1").ok()
        val broken = ChiakiRemotePlayRepository(
            object : DiscoveryNative {
                override fun probe(address: String, timeoutMs: Int) = error("not used")
                override fun scan(timeoutMs: Int) = error("not used")
            },
            FakeNative { blob(RegistBlob.OK) },
            CredentialStore(tmp.root.resolve("credentials.bin")) { throw java.security.ProviderException("keystore busy") },
        )
        assertTrue(broken.registrations().exceptionOrNull() is CredentialsUnavailableException)
        assertTrue(broken.registerConsole(ps5, "12345678", "1").exceptionOrNull() is CredentialsUnavailableException)
        assertTrue(broken.wakeConsole(ps5).exceptionOrNull() is CredentialsUnavailableException)
        assertEquals(1, repository(FakeNative()).registrations().getOrThrow().size)
    }

    @Test
    fun `wake sends the stored key, and needs a registration`() = runBlocking {
        val native = FakeNative { blob(RegistBlob.OK) }
        val repository = repository(native)
        assertTrue(repository.wakeConsole(ps5).exceptionOrNull() is RegistrationException.NotRegistered)

        repository.registerConsole(ps5, "12345678", "1").ok()
        repository.wakeConsole(ps5.copy(id = "aabbccddeeff")).getOrThrow()
        assertEquals("192.0.2.20", native.woke!!.first)
        assertArrayEquals(registKey, native.woke!!.second)
        assertTrue(native.woke!!.third)

        native.wakeResult = 11
        assertTrue(repository.wakeConsole(ps5).exceptionOrNull() is RegistrationException.Unavailable)
    }

    @Test
    fun `with two accounts on a console, wake sends the newest one's key`() = runBlocking {
        val native = FakeNative { blob(RegistBlob.OK) }
        val repository = repository(native)
        repository.registerConsole(ps5, "12345678", "1").ok()
        val newest = "99887766".toByteArray().copyOf(16)
        store.save(RegisteredConsole(ps5.id, "Sala", "AQIDBAUGBwg=", true, 1000100, newest, rpKey, 2))
        repository.wakeConsole(ps5).getOrThrow()
        assertArrayEquals(newest, native.woke!!.second)
    }

    @Test
    fun `forgetting a console removes only its registrations`() = runBlocking {
        val repository = repository(FakeNative { blob(RegistBlob.OK) })
        repository.registerConsole(ps5, "12345678", "1").ok()
        repository.registerConsole(ps5, "12345678", "2").ok()
        assertEquals(2, repository.registrations().getOrThrow().size)
        repository.forgetConsole("aabbccddeeff").getOrThrow()
        assertEquals(emptyList<Registration>(), repository.registrations().getOrThrow())
    }

    @Test
    fun `exception messages never carry the keys`() = runBlocking {
        for (outcome in listOf(RegistBlob.REJECTED, RegistBlob.TIMEOUT, RegistBlob.START_FAILED)) {
            val error = repository(FakeNative { blob(outcome) }).registerConsole(ps5, "12345678", "1").exceptionOrNull()!!
            assertFalse(error.toString().contains("0a1b2c3d"))
        }
    }
}

private fun <T> Result<T>.ok() {
    exceptionOrNull()?.let { throw it }
}
