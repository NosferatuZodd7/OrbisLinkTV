// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * One file of bytes encrypted with AES-256-GCM under a key that lives in the Android Keystore (decision D9):
 * `IV || ciphertext`, written atomically and synced. [aad] binds the ciphertext to its purpose, so a blob
 * written for one store never decrypts as another's. A file that cannot be read is reported, never treated
 * as empty: a save after that would silently erase it. Callers serialize their own read-modify-write; this
 * class keeps no state and takes no lock.
 */
internal class KeystoreVault(private val file: File, private val key: () -> SecretKey, private val aad: ByteArray) {

    /** The stored plaintext, or null if nothing is stored. @throws CredentialsUnreadableException, CredentialsUnavailableException */
    fun read(): ByteArray? {
        if (!file.exists()) return null
        return try {
            decrypt(file.readBytes())
        } catch (e: AEADBadTagException) {
            throw CredentialsUnreadableException(e) // tampered, or encrypted with a key that no longer exists
        } catch (e: GeneralSecurityException) {
            throw CredentialsUnavailableException(e)
        } catch (e: ProviderException) {
            throw CredentialsUnavailableException(e)
        }
    }

    /** @throws CredentialsUnavailableException, IOException */
    fun write(plain: ByteArray) {
        val blob = try {
            encrypt(plain)
        } catch (e: GeneralSecurityException) {
            throw CredentialsUnavailableException(e)
        } catch (e: ProviderException) {
            throw CredentialsUnavailableException(e)
        }
        val tmp = File(file.parentFile, "${file.name}.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(blob)
            out.fd.sync() // TVs lose power by the plug: the data must be on disk before the rename
        }
        if (!tmp.renameTo(file)) {
            tmp.delete()
            throw IOException("cannot replace $file")
        }
    }

    /** @throws IOException */
    fun delete() {
        if (file.exists() && !file.delete()) throw IOException("cannot delete $file")
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key()) // the cipher picks a fresh random IV; the Keystore requires it
        cipher.updateAAD(aad)
        val iv = cipher.iv
        check(iv.size == IV_SIZE)
        return iv + cipher.doFinal(plain)
    }

    private fun decrypt(blob: ByteArray): ByteArray {
        if (blob.size < IV_SIZE + TAG_BITS / 8) throw AEADBadTagException("file too short")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, blob, 0, IV_SIZE))
        cipher.updateAAD(aad)
        return cipher.doFinal(blob, IV_SIZE, blob.size - IV_SIZE)
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
        private const val TAG_BITS = 128
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "orbislinktv-credentials"
        private val KEY_LOCK = Any()

        /**
         * The AES-256-GCM key the device's encrypted stores share; it never leaves the Keystore. Synchronized so two
         * stores' first uses cannot both generate (the second would replace the first, orphaning its ciphertext).
         */
        fun keystoreKey(): SecretKey = synchronized(KEY_LOCK) {
            val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
            val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
        }
    }
}
