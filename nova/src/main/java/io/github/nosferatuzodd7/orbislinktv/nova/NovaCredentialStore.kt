package io.github.nosferatuzodd7.orbislinktv.nova

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Where the device credential (PROTOCOL.md §4.2) is kept. A fake backs the tests. */
interface NovaCredentialStore {
    /** The stored credential, or null when there is none (or it could not be read; a bad read never throws). */
    fun load(): DeviceCredential?
    fun save(credential: DeviceCredential)
    fun clear()
}

/**
 * The device credential, encrypted with AES-256-GCM under a key that lives in the Android Keystore (decision D9).
 * One file, `IV || ciphertext`, written atomically and synced; the file lives under `noBackupFilesDir` so the secret
 * is never backed up or exported. Modelled on the Remote Play `CredentialStore`.
 *
 * A credential that cannot be decrypted (tampered, or the key is gone) or whose secret fails validation is treated as
 * "none" — [load] returns null rather than throwing, so a bad value can never wedge login with an untyped exception;
 * the next successful pairing overwrites it. The secret is never logged.
 */
class EncryptedCredentialStore(private val file: File, private val key: () -> SecretKey) : NovaCredentialStore {

    override fun load(): DeviceCredential? = synchronized(LOCK) {
        val cred = read() ?: return null
        // Re-validate on load: a stored secret that is not 64 lowercase hex, or a blank id, is unusable — drop it.
        if (cred.deviceId.isBlank() || !DeviceCredential.SECRET.matches(cred.deviceSecret)) {
            deleteFile()
            return null
        }
        cred
    }

    override fun save(credential: DeviceCredential) = synchronized(LOCK) { write(credential) }

    override fun clear() = synchronized(LOCK) { deleteFile() }

    private fun read(): DeviceCredential? {
        if (!file.exists()) return null
        val plain = try {
            decrypt(file.readBytes())
        } catch (e: GeneralSecurityException) {
            return null // tampered, wrong/absent key, or the Keystore is unavailable: re-pairing recovers
        } catch (e: ProviderException) {
            return null
        } catch (e: IllegalArgumentException) {
            return null
        } catch (e: IOException) {
            return null // the file cannot be read
        }
        return try {
            decode(plain)
        } catch (e: IOException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun write(credential: DeviceCredential) {
        val blob = try {
            encrypt(encode(credential))
        } catch (e: GeneralSecurityException) {
            throw IOException("credential storage unavailable", e)
        } catch (e: ProviderException) {
            throw IOException("credential storage unavailable", e)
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

    private fun deleteFile() {
        if (file.exists()) file.delete()
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key()) // the cipher picks a fresh random IV; the Keystore requires it
        cipher.updateAAD(AAD)
        val iv = cipher.iv
        check(iv.size == IV_SIZE)
        return iv + cipher.doFinal(plain)
    }

    private fun decrypt(blob: ByteArray): ByteArray {
        require(blob.size >= IV_SIZE + TAG_BITS / 8) { "file too short" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, blob, 0, IV_SIZE))
        cipher.updateAAD(AAD)
        return cipher.doFinal(blob, IV_SIZE, blob.size - IV_SIZE)
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
        private const val TAG_BITS = 128
        private const val FORMAT_VERSION = 1
        private const val MAX_SCOPES = 64
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "orbislinktv-nova-credential"
        private const val LEGACY_PREFS = "nova_credential"
        private val AAD = "orbislinktv-nova-credential-v$FORMAT_VERSION".toByteArray()
        private val LOCK = Any()

        /**
         * The app's store: a file excluded from backups, under a Keystore key that never leaves the device. Deletes
         * any credential left by an earlier plaintext build on first use. [console], when set, keeps one credential per
         * console (its letters and digits name the file); every file is encrypted under the same Keystore key.
         */
        fun create(context: Context, console: String? = null): NovaCredentialStore {
            val app = context.applicationContext
            app.deleteSharedPreferences(LEGACY_PREFS)
            return EncryptedCredentialStore(File(app.noBackupFilesDir, fileName(console))) { keystoreKey() }
        }

        // The console id comes from the network: only its ASCII letters and digits reach the file name.
        internal fun fileName(console: String?): String {
            val id = console?.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }?.take(64).orEmpty()
            return if (id.isEmpty()) "nova_credential.bin" else "nova_credential_$id.bin"
        }

        // Under LOCK (callers hold it): two first uses must not both generate, the second would replace the first.
        private fun keystoreKey(): SecretKey = synchronized(LOCK) {
            val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
            val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
        }

        internal fun encode(c: DeviceCredential): ByteArray {
            val scopes = c.grantedScopes.toList()
            require(scopes.size <= MAX_SCOPES) { "too many scopes" }
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out ->
                out.writeInt(FORMAT_VERSION)
                out.writeUTF(c.deviceId)
                out.writeUTF(c.deviceSecret)
                out.writeInt(scopes.size)
                for (s in scopes) out.writeUTF(s.name)
            }
            return bytes.toByteArray()
        }

        internal fun decode(plain: ByteArray): DeviceCredential = DataInputStream(ByteArrayInputStream(plain)).use { input ->
            val version = input.readInt()
            if (version != FORMAT_VERSION) throw IOException("unknown credential format $version")
            val deviceId = input.readUTF()
            val secret = input.readUTF()
            val count = input.readInt().also { require(it in 0..MAX_SCOPES) }
            val scopes = (0 until count).mapNotNull { Scope.fromWire(input.readUTF()) }.toSet()
            if (input.read() != -1) throw IOException("trailing bytes")
            DeviceCredential(deviceId, secret, scopes)
        }
    }
}
