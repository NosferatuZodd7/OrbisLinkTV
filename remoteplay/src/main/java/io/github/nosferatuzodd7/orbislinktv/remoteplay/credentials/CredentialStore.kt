package io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import javax.crypto.SecretKey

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
    /** The console's Remote Play login passcode (exactly 4 ASCII digits), when one was transferred; a session secret. */
    val passcode: String? = null,
) {
    init {
        require(registKey.size == KEY_SIZE && rpKey.size == KEY_SIZE) { "registration keys are $KEY_SIZE bytes" }
        require(passcode == null || (passcode.length == 4 && passcode.all { it in '0'..'9' })) { "passcode is 4 digits" }
    }

    override fun toString() =
        "RegisteredConsole(hostId=$hostId, nickname=$nickname, isPs5=$isPs5, hasPasscode=${passcode != null}, keys=<redacted>)"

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
class CredentialStore(file: File, key: () -> SecretKey) {
    private val vault = KeystoreVault(file, key, AAD)

    /** @throws CredentialsUnreadableException, CredentialsUnavailableException */
    fun all(): List<RegisteredConsole> = synchronized(LOCK) { read() }

    fun forHost(hostId: String) = all().filter { it.hostId == hostId }

    /** Stores it, replacing the registration for the same console and account. */
    fun save(console: RegisteredConsole) = synchronized(LOCK) {
        write(read().filterNot { it.hostId == console.hostId && it.accountId == console.accountId } + console)
    }

    /** Sets (or clears, with null) the stored login passcode for a console+account, keeping its registration. No-op when it is gone. */
    fun setPasscode(hostId: String, accountId: String, passcode: String?) = synchronized(LOCK) {
        val all = read()
        val c = all.firstOrNull { it.hostId == hostId && it.accountId == accountId } ?: return@synchronized
        write(all.filterNot { it === c } +
            RegisteredConsole(c.hostId, c.nickname, c.accountId, c.isPs5, c.target, c.registKey, c.rpKey, c.rpKeyType, passcode))
    }

    /** Forgets that account's registration on the console; with no account, every registration on it. */
    fun forget(hostId: String, accountId: String? = null) = synchronized(LOCK) {
        write(read().filterNot { it.hostId == hostId && (accountId == null || it.accountId == accountId) })
    }

    /** Deletes every registration: the only way out of [CredentialsUnreadableException]. */
    fun reset() = synchronized(LOCK) { vault.delete() }

    private fun read(): List<RegisteredConsole> {
        val plain = vault.read() ?: return emptyList()
        return try {
            decode(plain)
        } catch (e: IOException) {
            throw CredentialsUnreadableException(e)
        } catch (e: IllegalArgumentException) {
            throw CredentialsUnreadableException(e)
        }
    }

    private fun write(consoles: List<RegisteredConsole>) = vault.write(encode(consoles))

    companion object {
        // v1: no passcode. v2 adds a per-console optional passcode; v1 files stay readable (§8.3).
        private const val FORMAT_VERSION = 2
        private const val MAX_CONSOLES = 1000
        // The store's crypto identity, independent of the inner FORMAT_VERSION; must not change or old files stop decrypting.
        private val AAD = "orbislinktv-credentials-v1".toByteArray()
        private val LOCK = Any()

        /** The app's store: a file excluded from backups, under a Keystore key that never leaves the device. */
        fun create(context: Context) =
            CredentialStore(File(context.noBackupFilesDir, "credentials.bin")) { KeystoreVault.keystoreKey() }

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
                    out.writeBoolean(c.passcode != null)
                    if (c.passcode != null) out.writeUTF(c.passcode)
                }
            }
            return bytes.toByteArray()
        }

        internal fun decode(plain: ByteArray): List<RegisteredConsole> = DataInputStream(ByteArrayInputStream(plain)).use { input ->
            val version = input.readInt()
            if (version !in 1..FORMAT_VERSION) throw IOException("unknown credentials format $version")
            List(input.readInt().also { require(it in 0..MAX_CONSOLES) }) {
                val hostId = input.readUTF(); val nickname = input.readUTF(); val accountId = input.readUTF()
                val ps5 = input.readBoolean(); val target = input.readInt(); val rpKeyType = input.readInt()
                val registKey = ByteArray(RegisteredConsole.KEY_SIZE).also(input::readFully)
                val rpKey = ByteArray(RegisteredConsole.KEY_SIZE).also(input::readFully)
                val passcode = if (version >= 2 && input.readBoolean()) input.readUTF() else null
                RegisteredConsole(hostId, nickname, accountId, ps5, target, registKey, rpKey, rpKeyType, passcode)
            }.also { if (input.read() != -1) throw IOException("trailing bytes") }
        }
    }
}
