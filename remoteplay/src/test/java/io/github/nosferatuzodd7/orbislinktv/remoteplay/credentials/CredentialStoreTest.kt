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
import java.util.Base64
import javax.crypto.KeyGenerator
import kotlin.concurrent.thread
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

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

    @Test
    fun goldenBlobDecryptsWithTheFixedKey() {
        // A fixed IV||ciphertext||tag blob, AES-256-GCM under a fixed software key with the v1 credentials AAD,
        // must still decrypt to the known registration: this locks the on-disk crypto envelope and format.
        val key = SecretKeySpec(Base64.getDecoder().decode(GOLDEN_KEY_B64), "AES")
        val file = tmp.root.resolve("credentials.bin")
        file.writeBytes(Base64.getDecoder().decode(GOLDEN_CREDENTIALS_BLOB_B64))
        val read = CredentialStore(file) { key }.all().single()
        assertEquals("001122334455", read.hostId)
        assertEquals("Golden", read.nickname)
        assertEquals("FYHpffQQIhE=", read.accountId)
        assertTrue(read.isPs5)
        assertEquals(1000100, read.target)
        assertEquals(0, read.rpKeyType)
        assertArrayEquals(ByteArray(16) { it.toByte() }, read.registKey)
        assertArrayEquals(ByteArray(16) { (it + 16).toByte() }, read.rpKey)
        assertEquals(null, read.passcode) // a v1 file has no passcode field and still reads
    }

    @Test
    fun registrationsSavedBeforeOpenSsl35AreReadUnchanged() {
        // A file written by the last code that shipped OpenSSL 1.1.1w. The store never goes through OpenSSL; the native test
        // openssl_test.c opens a session with these same keys.
        val file = tmp.root.resolve("credentials.bin")
        val saved = Base64.getDecoder().decode(SAVED_REGISTRATIONS_BLOB_B64)
        file.writeBytes(saved)
        val read = store(SecretKeySpec(Base64.getDecoder().decode(GOLDEN_KEY_B64), "AES")).all()
        val registKey = "0a1b2c3d".toByteArray().copyOf(16)
        val rpKey = ByteArray(16) { (it + 16).toByte() }
        val expected = listOf(
            RegisteredConsole("001122334455", "Sala PS4", "FYHpffQQIhE=", false, 1000, registKey, rpKey, 2),
            RegisteredConsole("001122334466", "Quarto PS5", "FYHpffQQIhE=", true, 1000100, registKey, rpKey, 2, "0472"),
        )
        assertArrayEquals(CredentialStore.encode(expected), CredentialStore.encode(read)) // every field
        assertArrayEquals(saved, file.readBytes())
    }

    @Test
    fun passcodeRoundTripsAndIsRejectedWhenNotFourDigits() {
        store().save(console().let { RegisteredConsole(it.hostId, it.nickname, it.accountId, it.isPs5, it.target, it.registKey, it.rpKey, it.rpKeyType, "0472") })
        assertEquals("0472", store().all().single().passcode)
        assertThrows(IllegalArgumentException::class.java) {
            RegisteredConsole("aabbccddeeff", "n", "AAAAAAAAAAE=", true, 1000100, ByteArray(16), ByteArray(16), 0, "12a4")
        }
    }

    private fun withPasscode(c: RegisteredConsole, passcode: String) =
        RegisteredConsole(c.hostId, c.nickname, c.accountId, c.isPs5, c.target, c.registKey, c.rpKey, c.rpKeyType, passcode)

    @Test
    fun clearPasscodeRemovesOnlyThatPasscodeAndKeepsEveryOtherField() {
        val s = store()
        s.save(withPasscode(console(seed = 1), "0472"))
        s.save(withPasscode(console(account = "AAAAAAAAAAI=", seed = 2), "1395"))

        s.clearPasscode("aabbccddeeff", "AAAAAAAAAAE=")

        val cleared = store().all().single { it.accountId == "AAAAAAAAAAE=" }
        val expected = console(seed = 1)
        assertEquals(null, cleared.passcode)
        assertEquals(expected.hostId, cleared.hostId)
        assertEquals(expected.nickname, cleared.nickname)
        assertTrue(cleared.isPs5)
        assertEquals(expected.target, cleared.target)
        assertEquals(expected.rpKeyType, cleared.rpKeyType)
        assertArrayEquals(expected.registKey, cleared.registKey)
        assertArrayEquals(expected.rpKey, cleared.rpKey)
        // The other account on the same console keeps its passcode.
        assertEquals("1395", store().all().single { it.accountId == "AAAAAAAAAAI=" }.passcode)
    }

    @Test
    fun clearPasscodeOnAMissingRegistrationIsANoOp() {
        val s = store()
        s.save(withPasscode(console(), "0472"))
        val before = tmp.root.resolve("credentials.bin").readBytes()

        s.clearPasscode("001122334455", "AAAAAAAAAAE=") // unknown console
        s.clearPasscode("aabbccddeeff", "AAAAAAAAAAI=") // unknown account

        // Not even rewritten: a fresh write would carry a new IV.
        assertArrayEquals(before, tmp.root.resolve("credentials.bin").readBytes())
        assertEquals("0472", s.all().single().passcode)
        CredentialStore(tmp.root.resolve("empty.bin")) { key }.clearPasscode("aabbccddeeff", "AAAAAAAAAAE=")
        assertFalse(tmp.root.resolve("empty.bin").exists()) // nothing saved: nothing is written
    }

    @Test
    fun theEncryptedFileNeverHoldsThePasscodeDigits() {
        val s = store()
        s.save(withPasscode(console(), "0472"))
        assertFalse(String(tmp.root.resolve("credentials.bin").readBytes(), Charsets.ISO_8859_1).contains("0472"))
        s.clearPasscode("aabbccddeeff", "AAAAAAAAAAE=")
        assertFalse(String(tmp.root.resolve("credentials.bin").readBytes(), Charsets.ISO_8859_1).contains("0472"))
    }
}

// Shared golden vector (used by PsnAccountStoreTest too): fixed 256-bit AES key and a credentials blob encrypted
// under it with the v1 credentials AAD. Generated once offline; invented values only.
internal const val GOLDEN_KEY_B64 = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8="
internal const val GOLDEN_CREDENTIALS_BLOB_B64 =
    "AAECAwQFBgcICQoLRwLWGsXlwhqNTae7gNhKX7DlswDFTl96fwiJ4XgHAL5HSeaMyadDyT3MOtCJhyd6SllgjVrWotg8ky8fH+v85Pswy3TcwTdzD0C/ePiXF/IjltR8aRWfxAsUebG3EOiB/D8uxgc="

// Two registrations in the v2 format, written by CredentialStore at 97521c8 (OpenSSL 1.1.1w) under the same key.
// Invented values only.
internal const val SAVED_REGISTRATIONS_BLOB_B64 =
    "5Q8Cr64LFIsIvFUGrKw/EeIKYbipOrmwZa1fihyferES/TASmZwyUydXjrmajrDxqYHq0cQ430X2hYyzZmMlbU9CbhWVY6jRJ+6dGJUUcysbSOB6BwQj" +
        "Yo9UD9vT1Iz8C2f/pZPrl0Y8V0g8RDt0rlITtguLHIyI1mj7GYJ3hYdyYqZpKwiUZTejxw7Xac/B8OQMLm1km8Z1z0ws7BvS90U2LuXITOD4Gjwm5wxr" +
        "jcLU7HEHJshNXAwQVmLOkNcEIAXom3Rxr9iszKVV"
