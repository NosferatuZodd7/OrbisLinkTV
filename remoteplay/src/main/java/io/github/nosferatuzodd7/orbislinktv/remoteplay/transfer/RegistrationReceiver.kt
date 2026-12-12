// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccountStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.RegisteredConsole
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.security.interfaces.ECPublicKey

/**
 * The app-facing entry to receiving a registration from a PC (REGISTRATION_TRANSFER.md §6.1). [openWindow]
 * generates the session's fresh ephemeral key pair and nonce (§5.2), opens the window, and returns a [Session]
 * carrying the address and port to show. [Session.awaitAndRun] accepts the first on-link connection and runs
 * the handshake, driving the two-step dialog through [TvReceiver.Ui].
 */
object RegistrationReceiver {
    // §6.3 per-phase read limits, enforced as absolute deadlines so a trickling peer cannot extend a phase.
    private const val HELLO_MILLIS = 30_000L
    private const val SEALED_MILLIS = 60_000L

    /** Whether a name is a valid `tv_name` (§7): valid UTF-8, no forbidden categories, no digits, 1..96 bytes. */
    fun isValidTvName(name: String): Boolean = TransferName.isValidDecoded(name, TransferName.Kind.TV)

    /** Opens the window; the generator failing (§5.2) throws and no window opens. @throws IllegalArgumentException for a bad tvName. */
    fun openWindow(tvName: String): Session {
        require(TransferName.isValidDecoded(tvName, TransferName.Kind.TV)) { "invalid TV name" }
        val nameBytes = tvName.toByteArray(StandardCharsets.UTF_8)
        val keyPair = TransferCrypto.generateKeyPair()
        val tvPublicSec1 = TransferCrypto.publicKeyToSec1(keyPair.public as ECPublicKey)
        val nonce = TransferCrypto.generateNonce()
        val window = TransferWindow(nameBytes).apply { startAnnouncing() }
        val receiver = TvReceiver(keyPair.private, tvPublicSec1, nonce, nameBytes)
        return Session(window, receiver, System.currentTimeMillis() + TransferWindow.WINDOW_MILLIS, tvName)
    }

    /**
     * Wraps a [CredentialStore] as the receiver's storage (§8.4): save, and the existing entry for the step-2 line.
     * The account also goes to [accounts], so it shows in Settings and in the registration form.
     */
    fun store(credentials: CredentialStore, accounts: PsnAccountStore? = null): TvReceiver.Store = object : TvReceiver.Store {
        override fun existing(hostId: String, accountId: String): TvReceiver.Existing? =
            runCatching { credentials.forHost(hostId).firstOrNull { it.accountId == accountId } }.getOrNull()
                ?.let { TvReceiver.Existing(it.nickname, it.isPs5) }

        override fun save(console: RegisteredConsole): Boolean =
            try {
                credentials.save(console); true
            } catch (_: IOException) {
                false // storage_failed (§4.3)
            }

        // A name the user gave the account on this TV wins over the PC's.
        override fun accountSaved(accountId: String, accountName: String) {
            val store = accounts ?: return
            val name = store.all().firstOrNull { it.accountId == accountId }?.displayName ?: accountName.ifEmpty { null }
            store.save(PsnAccount(accountId, name))
        }
    }

    class Session internal constructor(
        private val window: TransferWindow,
        private val receiver: TvReceiver,
        val deadlineMillis: Long,
        val tvName: String,
    ) : Closeable {
        val port: Int get() = window.port
        val addresses: List<String> get() = window.displayAddresses()

        @Volatile private var socket: Socket? = null
        @Volatile private var cancelled = false

        /** Accepts the first on-link connection and runs the handshake; null means the window ended with none (§6.1 step 2). */
        fun awaitAndRun(ui: TvReceiver.Ui, store: TvReceiver.Store): TvReceiver.Result? {
            val accepted = try {
                window.awaitOnLinkConnection(deadlineMillis)
            } catch (_: IOException) {
                return TvReceiver.Result.ABORTED // the on-link check failed (e.g. the interface snapshot threw)
            } ?: return null
            socket = accepted
            return accepted.use {
                // Absolute §6.3 deadlines: PC_HELLO within 30 s of accept; PC_SEALED by the later of the window end
                // and 60 s after TV_REVEAL. A trickling peer cannot extend a phase (the deadline is re-checked per read).
                val stream = DeadlineInputStream(it, it.getInputStream())
                val deadlines = object : TvReceiver.Deadlines {
                    override fun armHello() { stream.deadline = System.currentTimeMillis() + HELLO_MILLIS }
                    override fun armSealed() { stream.deadline = maxOf(deadlineMillis, System.currentTimeMillis() + SEALED_MILLIS) }
                }
                try {
                    receiver.run(stream, it.getOutputStream(), ui, store, deadlines, watchPeer = true)
                } catch (_: IOException) {
                    if (cancelled) {
                        TvReceiver.Result.DECLINED // we closed the socket on Cancelar; ABORT cancelled was already sent
                    } else {
                        runCatching { it.getOutputStream().write(TransferFrame.abort(TransferFrame.ABORT_TIMEOUT)); it.getOutputStream().flush() }
                        TvReceiver.Result.ABORTED
                    }
                }
            }
        }

        /** Cancelar/Back: tell the peer (ABORT cancelled) and drop the connection so a blocked read unblocks at once. */
        fun cancel() {
            cancelled = true
            socket?.let { s ->
                runCatching { s.getOutputStream().write(TransferFrame.abort(TransferFrame.ABORT_CANCELLED)); s.getOutputStream().flush() }
                runCatching { s.close() }
            }
            window.close()
        }

        override fun close() {
            runCatching { socket?.close() }
            window.close()
        }
    }

    /** Reads bounded by an absolute [deadline], re-armed per phase, so a trickling peer cannot extend a phase (§6.3). */
    internal class DeadlineInputStream(private val socket: Socket, private val raw: InputStream) : InputStream() {
        @Volatile var deadline = Long.MAX_VALUE
        override fun read(): Int { arm(); return raw.read() }
        override fun read(b: ByteArray, off: Int, len: Int): Int { arm(); return raw.read(b, off, len) }
        private fun arm() {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) throw SocketTimeoutException("phase deadline exceeded")
            socket.soTimeout = remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }
    }
}
