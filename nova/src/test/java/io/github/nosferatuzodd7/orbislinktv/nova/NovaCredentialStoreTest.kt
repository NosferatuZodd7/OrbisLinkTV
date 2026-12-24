package io.github.nosferatuzodd7.orbislinktv.nova

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

// The Android Keystore does not exist on the JVM: these tests use a software AES-256 key, exactly as the Remote Play
// CredentialStore tests do. The Keystore key itself is only exercised on a device.
class NovaCredentialStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = newKey()
    private fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun store(k: SecretKey = key) = EncryptedCredentialStore(tmp.root.resolve("nova_credential.bin")) { k }

    private val valid = DeviceCredential(
        "dev-1",
        "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff",
        setOf(Scope.READ_SYSTEM, Scope.MEDIA_STREAM),
    )

    @Test
    fun roundTripKeepsEveryField() {
        store().save(valid)
        assertEquals(valid, store().load())
    }

    @Test
    fun absentFileLoadsAsNull() {
        assertNull(store().load())
    }

    @Test
    fun fileHoldsNoPlaintextSecret() {
        store().save(valid)
        val raw = String(tmp.root.resolve("nova_credential.bin").readBytes(), Charsets.ISO_8859_1)
        assertFalse(raw.contains(valid.deviceSecret))
        assertFalse(raw.contains("dev-1"))
    }

    @Test
    fun tamperedOrWrongKeyReadsAsAbsentWithoutThrowing() {
        store().save(valid)
        assertNull(store(newKey()).load()) // a different key cannot decrypt: treated as "none", never a crash
        val file = tmp.root.resolve("nova_credential.bin")
        file.writeBytes(file.readBytes().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })
        assertNull(store().load())
    }

    @Test
    fun aFileThatCannotBeReadIsAbsentToo() {
        tmp.root.resolve("nova_credential.bin").mkdir()
        assertNull(store().load())
    }

    @Test
    fun malformedSecretIsDroppedOnLoad() {
        store().save(DeviceCredential("dev-1", "not-64-hex", setOf(Scope.READ_SYSTEM)))
        assertNull(store().load()) // decrypts fine but fails validation → dropped
        assertFalse(tmp.root.resolve("nova_credential.bin").exists())
    }

    @Test
    fun clearDeletesTheCredential() {
        store().save(valid)
        store().clear()
        assertNull(store().load())
        assertFalse(tmp.root.resolve("nova_credential.bin").exists())
    }

    @Test
    fun oneFilePerConsoleNamedOnlyByItsLettersAndDigits() {
        assertEquals("nova_credential.bin", EncryptedCredentialStore.fileName(null))
        assertEquals("nova_credential_A1B2C3.bin", EncryptedCredentialStore.fileName("A1B2C3"))
        assertEquals("nova_credential_etcpasswd.bin", EncryptedCredentialStore.fileName("../etc/passwd"))
        assertEquals("nova_credential.bin", EncryptedCredentialStore.fileName("/../"))
    }

    @Test
    fun toStringRedactsTheSecret() {
        assertFalse(valid.toString().contains(valid.deviceSecret))
        assertTrue(valid.toString().contains("<redacted>"))
    }
}
