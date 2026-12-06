package io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials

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
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * What registration on a console returned. These keys authenticate the TV on the console:
 * they never go to logs, backups or exports (docs/security-review.md SEC-02, SEC-03).
 */
class RegisteredConsole(
    /** host-id: the console's MAC in hexadecimal, as `Console.id`. */
    val hostId: String,
    val nickname: String,
    /** PSN account ID (base64) the registration was made with; each account registers on its own. */
    val accountId: String,
    val isPs5: Boolean,
    /** chiaki `ChiakiTarget`. */
    val target: Int,
    /** `rp_regist_key`, 16 bytes. */
    val registKey: ByteArray,
    /** `rp_key`, 16 bytes. */
    val rpKey: ByteArray,
    val rpKeyType: Int,
) {
    init {
        require(registKey.size == KEY_SIZE && rpKey.size == KEY_SIZE) { "registration keys are $KEY_SIZE bytes" }
    }

    override fun toString() = "RegisteredConsole(hostId=$hostId, nickname=$nickname, isPs5=$isPs5, keys=<redacted>)"

    internal companion object {
        const val KEY_SIZE = 16
    }
}

/** The credentials file is corrupt or was encrypted with a key that is gone. Nothing is overwritten until [CredentialStore.reset]. */
class CredentialsUnreadableException(cause: Throwable) : IOException("stored credentials cannot be read", cause)

/** The Keystore failed for a reason that may pass (busy, system error): retry; never offer [CredentialStore.reset] for this. */
class CredentialsUnavailableException(cause: Throwable) : IOException("credential storage unavailable", cause)

/**
 * Registrations, encrypted with AES-256-GCM under a key that lives in the Android Keystore (decision D9).
 * One file, `IV || ciphertext`, written atomically and synced. A file that cannot be read is reported,
 * never treated as empty: a save after that would silently erase every registration.
 * One process-wide lock: several instances may point at the same file.
 */
class CredentialStore(private val file: File, private val key: () -> SecretKey) {

    /** @throws CredentialsUnreadableException, CredentialsUnavailableException */
    fun all(): List<RegisteredConsole> = synchronized(LOCK) { read() }

    fun forHost(hostId: String) = all().filter { it.hostId == hostId }

    /** Stores it, replacing the registration for the same console and account. */
    fun save(console: RegisteredConsole) = synchronized(LOCK) {
        write(read().filterNot { it.hostId == console.hostId && it.accountId == console.accountId } + console)
    }

    /** Forgets that account's registration on the console; with no account, every registration on it. */
    fun forget(hostId: String, accountId: String? = null) = synchronized(LOCK) {
        write(read().filterNot { it.hostId == hostId && (accountId == null || it.accountId == accountId) })
    }

    /** Deletes every registration: the only way out of [CredentialsUnreadableException]. */
    fun reset() = synchronized(LOCK) {
        if (file.exists() && !file.delete()) throw IOException("cannot delete $file")
    }

    private fun read(): List<RegisteredConsole> {
        if (!file.exists()) return emptyList()
        val plain = try {
            decrypt(file.readBytes())
        } catch (e: AEADBadTagException) {
            throw CredentialsUnreadableException(e) // tampered, or encrypted with a key that no longer exists
        } catch (e: GeneralSecurityException) {
            throw CredentialsUnavailableException(e)
        } catch (e: ProviderException) {
            throw CredentialsUnavailableException(e)
        }
        return try {
            decode(plain)
        } catch (e: IOException) {
            throw CredentialsUnreadableException(e)
        } catch (e: IllegalArgumentException) {
            throw CredentialsUnreadableException(e)
        }
    }

    private fun write(consoles: List<RegisteredConsole>) {
        val blob = try {
            encrypt(encode(consoles))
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

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key()) // the cipher picks a fresh random IV; the Keystore requires it
        cipher.updateAAD(AAD)
        val iv = cipher.iv
        check(iv.size == IV_SIZE)
        return iv + cipher.doFinal(plain)
    }

    private fun decrypt(blob: ByteArray): ByteArray {
        if (blob.size < IV_SIZE + TAG_BITS / 8) throw AEADBadTagException("file too short")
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
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "orbislinktv-credentials"
        private const val MAX_CONSOLES = 1000
        private val AAD = "orbislinktv-credentials-v$FORMAT_VERSION".toByteArray()
        private val LOCK = Any()

        /** The app's store: a file excluded from backups, under a Keystore key that never leaves the device. */
        fun create(context: Context) =
            CredentialStore(File(context.noBackupFilesDir, "credentials.bin")) { keystoreKey() }

        // Under LOCK (callers hold it): two first uses must not both generate, the second would replace the first.
        private fun keystoreKey(): SecretKey {
            val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
            val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
        }

        internal fun encode(consoles: List<RegisteredConsole>): ByteArray {
            require(consoles.size <= MAX_CONSOLES) { "too many registrations" }
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out ->
                out.writeInt(FORMAT_VERSION)
                out.writeInt(consoles.size)
                for (c in consoles) {
                    out.writeUTF(c.hostId); out.writeUTF(c.nickname); out.writeUTF(c.accountId)
                    out.writeBoolean(c.isPs5); out.writeInt(c.target); out.writeInt(c.rpKeyType)
                    out.write(c.registKey); out.write(c.rpKey)
                }
            }
            return bytes.toByteArray()
        }

        internal fun decode(plain: ByteArray): List<RegisteredConsole> = DataInputStream(ByteArrayInputStream(plain)).use { input ->
            val version = input.readInt()
            if (version != FORMAT_VERSION) throw IOException("unknown credentials format $version")
            List(input.readInt().also { require(it in 0..MAX_CONSOLES) }) {
                val hostId = input.readUTF(); val nickname = input.readUTF(); val accountId = input.readUTF()
                val ps5 = input.readBoolean(); val target = input.readInt(); val rpKeyType = input.readInt()
                val registKey = ByteArray(RegisteredConsole.KEY_SIZE).also(input::readFully)
                val rpKey = ByteArray(RegisteredConsole.KEY_SIZE).also(input::readFully)
                RegisteredConsole(hostId, nickname, accountId, ps5, target, registKey, rpKey, rpKeyType)
            }.also { if (input.read() != -1) throw IOException("trailing bytes") }
        }
    }
}
