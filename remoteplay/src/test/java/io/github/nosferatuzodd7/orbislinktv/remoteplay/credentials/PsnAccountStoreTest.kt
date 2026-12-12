// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.InvalidKeyException
import java.util.Base64
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

// The Android Keystore does not exist on the JVM: these tests use a software AES key, like CredentialStoreTest.
class PsnAccountStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = newKey()
    private fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun store(k: SecretKey = key) = PsnAccountStore(tmp.root.resolve("psn-accounts.bin")) { k }

    @Test
    fun roundTripKeepsIdAndName() {
        store().save(PsnAccount("AQIDBAUGBwg=", "Living room"))
        store().save(PsnAccount("CAcGBQQDAgE=", null))
        val read = store().all()
        assertEquals(listOf("AQIDBAUGBwg=", "CAcGBQQDAgE="), read.map { it.accountId })
        assertEquals("Living room", read[0].displayName)
        assertNull(read[1].displayName)
    }

    @Test
    fun saveAddsOrUpdatesByIdAndKeepsOrder() {
        val s = store()
        s.save(PsnAccount("AQIDBAUGBwg=", "First"))
        s.save(PsnAccount("CAcGBQQDAgE=", "Second"))
        s.save(PsnAccount("AQIDBAUGBwg=", "Renamed"))
        assertEquals(listOf("AQIDBAUGBwg=" to "Renamed", "CAcGBQQDAgE=" to "Second"), s.all().map { it.accountId to it.displayName })
    }

    @Test
    fun saveReplacesTheRecordForThatId() {
        // Plain add-or-update by ID: the caller that must keep a name reads it first and passes it back.
        val s = store()
        s.save(PsnAccount("AQIDBAUGBwg=", "From PC"))
        s.save(PsnAccount("AQIDBAUGBwg=", null))
        assertNull(s.all().single().displayName)
    }

    @Test
    fun deleteRemovesOnlyThatId() {
        val s = store()
        s.save(PsnAccount("AQIDBAUGBwg=", "a"))
        s.save(PsnAccount("CAcGBQQDAgE=", "b"))
        s.delete("AQIDBAUGBwg=")
        assertEquals(listOf("CAcGBQQDAgE="), s.all().map { it.accountId })
    }

    @Test
    fun fileHoldsNoPlainAccountIdOrName() {
        store().save(PsnAccount("AQIDBAUGBwg=", "Living room"))
        val raw = tmp.root.resolve("psn-accounts.bin").readBytes()
        val text = String(raw, Charsets.ISO_8859_1)
        assertFalse(text.contains("AQIDBAUGBwg="))
        assertFalse(text.contains("Living room"))
    }

    @Test
    fun tamperedOrWrongKeyIsReportedAndNotOverwritten() {
        store().save(PsnAccount("AQIDBAUGBwg=", "a"))
        val file = tmp.root.resolve("psn-accounts.bin")
        val original = file.readBytes()
        assertThrows(CredentialsUnreadableException::class.java) { store(newKey()).all() }
        assertThrows(CredentialsUnreadableException::class.java) { store(newKey()).save(PsnAccount("CAcGBQQDAgE=", "b")) }
        org.junit.Assert.assertArrayEquals(original, file.readBytes())
    }

    @Test
    fun keystoreFailureIsUnavailableNotUnreadable() {
        store().save(PsnAccount("AQIDBAUGBwg=", "a"))
        val broken = PsnAccountStore(tmp.root.resolve("psn-accounts.bin")) { throw InvalidKeyException("keystore busy") }
        assertThrows(CredentialsUnavailableException::class.java) { broken.all() }
    }

    @Test
    fun resetDeletesEverySavedAccount() {
        val s = store()
        s.save(PsnAccount("AQIDBAUGBwg=", "a"))
        s.save(PsnAccount("CAcGBQQDAgE=", "b"))
        s.reset()
        assertTrue(store().all().isEmpty())
    }

    @Test
    fun aCredentialsBlobIsUnreadableHere() {
        // AAD binding: a blob written by CredentialStore (its own purpose tag) must not decrypt as PSN accounts.
        // The fixed golden blob is the same one CredentialStoreTest.goldenBlobDecryptsWithTheFixedKey reads.
        val key = SecretKeySpec(Base64.getDecoder().decode(GOLDEN_KEY_B64), "AES")
        val file = tmp.root.resolve("psn-accounts.bin")
        file.writeBytes(Base64.getDecoder().decode(GOLDEN_CREDENTIALS_BLOB_B64))
        assertThrows(CredentialsUnreadableException::class.java) { PsnAccountStore(file) { key }.all() }
    }

    @Test
    fun concurrentSavesFromSeveralInstancesKeepEveryAccount() {
        val threads = (1..8).map { n ->
            thread { repeat(10) { i -> store().save(PsnAccount("id-$n-$i")) } }
        }
        threads.forEach { it.join() }
        assertEquals(80, store().all().size)
    }
}
