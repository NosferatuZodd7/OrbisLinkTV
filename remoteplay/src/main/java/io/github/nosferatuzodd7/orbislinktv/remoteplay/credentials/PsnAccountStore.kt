// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import javax.crypto.SecretKey

/** A PSN account the user saved on this TV: its account ID (base64, 8 bytes) and an optional display name. */
data class PsnAccount(
    /** The account ID in base64, as [io.github.nosferatuzodd7.orbislinktv.remoteplay.AccountId.base64] gives it. */
    val accountId: String,
    val displayName: String? = null,
) {
    // Personal data, like AccountId: the ID never reaches a toString that could be logged.
    override fun toString() = "PsnAccount(hasName=${displayName != null}, accountId=<redacted>)"
}

/**
 * The PSN accounts the user saved, so the next registration can pick one instead of retyping the ID. Encrypted
 * exactly like [CredentialStore] (the same Keystore key, its own purpose tag), so the account IDs are never on
 * disk in the clear. They are personal data, not secrets. One process-wide lock; order is kept for the UI list.
 */
class PsnAccountStore(file: File, key: () -> SecretKey) {
    private val vault = KeystoreVault(file, key, AAD)

    /** @throws CredentialsUnreadableException, CredentialsUnavailableException */
    fun all(): List<PsnAccount> = synchronized(LOCK) { read() }

    /**
     * Adds [account], or updates the one with the same ID in place (step 3 updates a saved ID with the PC's name).
     * The record is replaced as given; a caller that must keep an existing name reads it first and passes it back.
     */
    fun save(account: PsnAccount) = synchronized(LOCK) {
        val current = read()
        write(if (current.none { it.accountId == account.accountId }) current + account
            else current.map { if (it.accountId == account.accountId) account else it })
    }

    fun delete(accountId: String) = synchronized(LOCK) {
        write(read().filterNot { it.accountId == accountId })
    }

    /** Deletes every saved account: the only way out of [CredentialsUnreadableException]. */
    fun reset() = synchronized(LOCK) { vault.delete() }

    private fun read(): List<PsnAccount> {
        val plain = vault.read() ?: return emptyList()
        return try {
            decode(plain)
        } catch (e: IOException) {
            throw CredentialsUnreadableException(e)
        } catch (e: IllegalArgumentException) {
            throw CredentialsUnreadableException(e)
        }
    }

    private fun write(accounts: List<PsnAccount>) = vault.write(encode(accounts))

    companion object {
        private const val FORMAT_VERSION = 1
        private const val MAX_ACCOUNTS = 1000
        private val AAD = "orbislinktv-psn-accounts-v$FORMAT_VERSION".toByteArray()
        private val LOCK = Any()

        /** The app's store: a file excluded from backups, under the shared Keystore key. */
        fun create(context: Context) =
            PsnAccountStore(File(context.noBackupFilesDir, "psn-accounts.bin")) { KeystoreVault.keystoreKey() }

        internal fun encode(accounts: List<PsnAccount>): ByteArray {
            require(accounts.size <= MAX_ACCOUNTS) { "too many accounts" }
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out ->
                out.writeInt(FORMAT_VERSION)
                out.writeInt(accounts.size)
                for (a in accounts) {
                    out.writeUTF(a.accountId)
                    out.writeBoolean(a.displayName != null)
                    out.writeUTF(a.displayName ?: "")
                }
            }
            return bytes.toByteArray()
        }

        internal fun decode(plain: ByteArray): List<PsnAccount> = DataInputStream(ByteArrayInputStream(plain)).use { input ->
            val version = input.readInt()
            if (version != FORMAT_VERSION) throw IOException("unknown accounts format $version")
            List(input.readInt().also { require(it in 0..MAX_ACCOUNTS) }) {
                val accountId = input.readUTF()
                val hasName = input.readBoolean()
                val name = input.readUTF()
                PsnAccount(accountId, if (hasName) name else null)
            }.also { if (input.read() != -1) throw IOException("trailing bytes") }
        }
    }
}
