package io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.InvalidKeyException
import javax.crypto.KeyGenerator
import kotlin.concurrent.thread
import javax.crypto.SecretKey

// The Android Keystore does not exist on the JVM: these tests use a software AES key.
// The Keystore key itself is only exercised on a device.
class CredentialStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = newKey()
    private fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun store(k: SecretKey = key) = CredentialStore(tmp.root.resolve("credentials.bin")) { k }

    private fun console(hostId: String = "aabbccddeeff", account: String = "AAAAAAAAAAE=", seed: Int = 1) =
        RegisteredConsole(hostId, "PS5-123", account, true, 1000100, ByteArray(16) { (it + seed).toByte() }, ByteArray(16) { (it * seed).toByte() }, 2)

    @Test
    fun roundTripKeepsEveryField() {
        store().save(console())
        val read = store().all().single()
        val expected = console()
        assertEquals(expected.hostId, read.hostId)
        assertEquals(expected.nickname, read.nickname)
        assertEquals(expected.accountId, read.accountId)
        assertTrue(read.isPs5)
        assertEquals(expected.target, read.target)
        assertEquals(expected.rpKeyType, read.rpKeyType)
        assertArrayEquals(expected.registKey, read.registKey)
        assertArrayEquals(expected.rpKey, read.rpKey)
    }

    @Test
    fun saveReplacesSameConsoleAndAccountOnly() {
        val s = store()
        s.save(console(seed = 1))
        s.save(console(account = "AAAAAAAAAAI=", seed = 2))
        s.save(console(seed = 3))
        assertEquals(2, s.forHost("aabbccddeeff").size)
        assertArrayEquals(console(seed = 3).registKey, s.all().single { it.accountId == "AAAAAAAAAAE=" }.registKey)

        s.forget("aabbccddeeff", "AAAAAAAAAAE=")
        assertEquals(listOf("AAAAAAAAAAI="), s.all().map { it.accountId })
        s.forget("aabbccddeeff")
        assertTrue(s.all().isEmpty())
    }

    @Test
    fun fileHoldsNoPlainKeys() {
        store().save(console())
        val raw = tmp.root.resolve("credentials.bin").readBytes()
        val needle = console().registKey
        assertFalse((0..raw.size - needle.size).any { i -> needle.indices.all { raw[i + it] == needle[it] } })
        assertFalse(String(raw, Charsets.ISO_8859_1).contains("aabbccddeeff"))
    }

    @Test
    fun tamperedOrWrongKeyIsReportedAndNotOverwritten() {
        store().save(console())
        val file = tmp.root.resolve("credentials.bin")
        val original = file.readBytes()

        assertThrows(CredentialsUnreadableException::class.java) { store(newKey()).all() }
        assertThrows(CredentialsUnreadableException::class.java) { store(newKey()).save(console(seed = 9)) }
        assertArrayEquals(original, file.readBytes())

        file.writeBytes(original.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })
        assertThrows(CredentialsUnreadableException::class.java) { store().all() }

        store().reset()
        assertTrue(store().all().isEmpty())
    }

    @Test
    fun forgetOnUnreadableFileDoesNotOverwrite() {
        store().save(console())
        val file = tmp.root.resolve("credentials.bin")
        val original = file.readBytes()
        assertThrows(CredentialsUnreadableException::class.java) { store(newKey()).forget("aabbccddeeff") }
        assertArrayEquals(original, file.readBytes())
    }

    @Test
    fun shortOrEmptyFileIsUnreadable() {
        val file = tmp.root.resolve("credentials.bin")
        for (size in listOf(0, 11, 27)) {
            file.writeBytes(ByteArray(size))
            assertThrows(CredentialsUnreadableException::class.java) { store().all() }
        }
    }

    @Test
    fun keystoreFailureIsUnavailableNotUnreadable() {
        store().save(console())
        val file = tmp.root.resolve("credentials.bin")
        val original = file.readBytes()
        val broken = CredentialStore(file) { throw InvalidKeyException("keystore busy") }
        assertThrows(CredentialsUnavailableException::class.java) { broken.all() }
        assertThrows(CredentialsUnavailableException::class.java) { broken.save(console(seed = 5)) }
        assertArrayEquals(original, file.readBytes())
    }

    @Test
    fun leftoverTempFileDoesNotBlockWrites() {
        tmp.root.resolve("credentials.bin.tmp").writeBytes(byteArrayOf(1, 2, 3))
        store().save(console())
        assertEquals(1, store().all().size)
    }

    @Test
    fun concurrentSavesFromSeveralInstancesKeepEveryRegistration() {
        val threads = (1..8).map { n ->
            thread { repeat(10) { i -> store().save(console(hostId = "host$n-$i", seed = n)) } }
        }
        threads.forEach { it.join() }
        assertEquals(80, store().all().size)
    }

    @Test
    fun toStringRedactsKeys() {
        assertFalse(console().toString().contains(console().registKey.joinToString()))
        assertTrue(console().toString().contains("<redacted>"))
    }
}
