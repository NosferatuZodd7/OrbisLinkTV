// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.RegisteredConsole
import java.io.InputStream
import java.io.OutputStream
import java.security.PrivateKey

/**
 * The TV side of an accepted orbislink-transfer/1 session (REGISTRATION_TRANSFER.md §6.1): the frame state
 * machine from TV_COMMIT to TV_RESULT. I/O and the user dialog are injected, so the test vectors replay in
 * plain JVM and a loopback socket drives the real path. Networking, the window and the per-step timeouts live
 * in the caller; this class is the protocol logic. Every session secret is zeroed on every exit path (§9).
 */
class TvReceiver internal constructor(
    private val tvPrivate: PrivateKey,
    private val tvPublicSec1: ByteArray,
    private val tvNonce: ByteArray,
    private val tvNameBytes: ByteArray,
) {
    /** The console/account to show in step 2, and the stored nickname when this would replace a registration. */
    data class SaveInfo(val consoleLabel: String, val accountName: String, val pcName: String, val replacesNickname: String?)

    /** What the TV already holds for a (host_id, account.id), for the step-2 replacement line. */
    data class Existing(val nickname: String, val isPs5: Boolean)

    interface Ui {
        /** After TV_REVEAL: the SAS to show and the pc_name. No payload text exists yet (§6.1 step 4, §10.2). */
        fun onReady(sas: String, pcName: String) {}

        /** Step 1: the next confirmation code the user types; null means Cancelar/Back/timeout. */
        fun confirmationCode(triesLeft: Int): String?

        /** Step 2 after a match: true to save, false to cancel/timeout. */
        fun saveDecision(info: SaveInfo): Boolean

        /** The peer aborted or disconnected with a dialog step open: dismiss it at once (§6.1 step 7). Default: no-op. */
        fun dialogInterrupted() {}
    }

    /** Arms the absolute per-phase read deadlines of §6.3 on the underlying socket. [NONE] is for byte-buffer replays. */
    interface Deadlines {
        fun armHello()
        fun armSealed()

        companion object {
            val NONE = object : Deadlines {
                override fun armHello() {}
                override fun armSealed() {}
            }
        }
    }

    interface Store {
        fun existing(hostId: String, accountId: String): Existing?
        /** Stores it; false means the save failed (`storage_failed`). */
        fun save(console: RegisteredConsole): Boolean
        /** After a successful [save]: the account the PC named, for the TV's account list. Best-effort. */
        fun accountSaved(accountId: String, accountName: String) {}
    }

    enum class Result { SAVED, DECLINED, ABORTED, PEER_ABORTED, ABORT_MALFORMED, PROTOCOL_CLOSED }

    /**
     * [deadlines] arms the §6.3 per-phase read deadlines (a real socket); [watchPeer] runs a reader during the dialog
     * that ends it if the peer aborts/closes (§6.1 step 7). Byte-buffer replays pass [Deadlines.NONE]/`watchPeer=false`.
     */
    fun run(
        input: InputStream,
        output: OutputStream,
        ui: Ui,
        store: Store,
        deadlines: Deadlines = Deadlines.NONE,
        watchPeer: Boolean = true,
    ): Result {
        var z: ByteArray? = null
        var prk: ByteArray? = null
        var kPc: ByteArray? = null
        var kTv: ByteArray? = null
        var sas8: ByteArray? = null
        var conf8: ByteArray? = null
        var plaintext: ByteArray? = null
        var payload: TransferPayload? = null
        try {
            val tvCommit = TransferFrame.encode(
                TransferFrame.TV_COMMIT,
                "OLTR".toByteArray(Charsets.US_ASCII) + byteArrayOf(0x01) +
                    TransferCrypto.commit(tvPublicSec1, tvNonce) + byteArrayOf(tvNameBytes.size.toByte()) + tvNameBytes,
            )
            output.write(tvCommit); output.flush()

            // PC_HELLO (§6.3: 30 s after accept)
            deadlines.armHello()
            val helloBody = when (val r = TransferFrame.read(input, TransferFrame.PC_HELLO)) {
                is TransferFrame.Read.Frame -> r.body
                is TransferFrame.Read.PeerAbort -> return Result.PEER_ABORTED
                TransferFrame.Read.AbortMalformed -> return Result.ABORT_MALFORMED
                TransferFrame.Read.Protocol -> return abort(output, TransferFrame.ABORT_PROTOCOL)
            }
            if (helloBody.size < 98) return abort(output, TransferFrame.ABORT_PROTOCOL)
            val nameLen = helloBody[97].toInt() and 0xFF
            if (nameLen !in 1..96 || helloBody.size != 98 + nameLen) return abort(output, TransferFrame.ABORT_PROTOCOL)
            val pcName = TransferName.validFromBytes(helloBody.copyOfRange(98, 98 + nameLen), TransferName.Kind.PC)
                ?: return abort(output, TransferFrame.ABORT_PROTOCOL)
            val pcPublic = TransferCrypto.validatePublicKey(helloBody.copyOfRange(0, 65))
                ?: return abort(output, TransferFrame.ABORT_INVALID_PUBLIC_KEY)

            val tvReveal = TransferFrame.encode(TransferFrame.TV_REVEAL, tvPublicSec1 + tvNonce)
            val th = TransferCrypto.transcriptHash(tvCommit, TransferFrame.encode(TransferFrame.PC_HELLO, helloBody), tvReveal)
            z = TransferCrypto.ecdh(tvPrivate, pcPublic)
            prk = TransferCrypto.hkdfExtract(th, z)
            kPc = TransferCrypto.hkdfExpand(prk, TransferCrypto.LABEL_PC_TV, 32)
            kTv = TransferCrypto.hkdfExpand(prk, TransferCrypto.LABEL_TV_PC, 32)
            sas8 = TransferCrypto.hkdfExpand(prk, TransferCrypto.LABEL_SAS, 8)
            conf8 = TransferCrypto.hkdfExpand(prk, TransferCrypto.LABEL_CONFIRM, 8)
            val sas = TransferCrypto.codeFrom(sas8, 1_000_000L, 6)
            val conf = TransferCrypto.codeFrom(conf8, 10_000L, 4)
            output.write(tvReveal); output.flush()
            ui.onReady(sas, pcName)

            // PC_SEALED (§6.3: the later of the window end and 60 s after TV_REVEAL)
            deadlines.armSealed()
            val sealedBody = when (val r = TransferFrame.read(input, TransferFrame.PC_SEALED)) {
                is TransferFrame.Read.Frame -> r.body
                is TransferFrame.Read.PeerAbort -> return Result.PEER_ABORTED
                TransferFrame.Read.AbortMalformed -> return Result.ABORT_MALFORMED
                TransferFrame.Read.Protocol -> return abort(output, TransferFrame.ABORT_PROTOCOL)
            }
            if (sealedBody.size != 2064) return abort(output, TransferFrame.ABORT_PROTOCOL)
            plaintext = TransferCrypto.open(kPc, th, TransferFrame.PC_SEALED.toByte(), sealedBody)
                ?: return abort(output, TransferFrame.ABORT_DECRYPTION_FAILED)
            payload = TransferPayload.parse(plaintext) ?: return abort(output, TransferFrame.ABORT_INVALID_PAYLOAD)

            // While the dialog is open the peer must stay silent until TV_RESULT (§4.2). The watcher records how it
            // ended the dialog: an ABORT or a disconnect (answer nothing), or a stray frame (`protocol`). Checked after
            // every answer, before anything is sealed or stored (§6.1 step 7).
            val peerEnd = java.util.concurrent.atomic.AtomicReference<Result?>(null)
            if (watchPeer) startPeerWatch(input, peerEnd, ui)

            // Dialog step 1: the confirmation code, at most three wrong tries (§5.6, §6.1). A peer abort or a user
            // cancel makes the ask return null here (the watcher/UI interrupt it); nothing is stored.
            var triesLeft = 3
            while (true) {
                val typed = ui.confirmationCode(triesLeft)
                peerEnd.get()?.let { return endedByPeer(output, it) }
                if (typed == null) return result(output, kTv, th, declined = true)
                when (TransferCodes.check(typed, conf, TransferCodes.CONF_DIGITS)) {
                    TransferCodes.Verdict.MATCH -> break
                    TransferCodes.Verdict.MALFORMED -> {} // not counted; ask again
                    TransferCodes.Verdict.WRONG -> {
                        triesLeft--
                        if (triesLeft == 0) return result(output, kTv, th, declined = true)
                    }
                }
            }

            // Dialog step 2: the names, Cancelar focused (§6.1).
            val existing = store.existing(payload.hostId, payload.accountId)
            val info = SaveInfo(
                consoleLabel = payload.consoleName.ifEmpty { if (payload.ps5) "PS5" else "PS4" },
                accountName = payload.accountName,
                pcName = pcName,
                replacesNickname = existing?.let { TransferName.sanitize(it.nickname).ifEmpty { if (it.isPs5) "PS5" else "PS4" } },
            )
            val save = ui.saveDecision(info)
            peerEnd.get()?.let { return endedByPeer(output, it) } // the peer left while step 2 was open: store nothing
            if (!save) return result(output, kTv, th, declined = true)

            val saved = store.save(
                RegisteredConsole(
                    hostId = payload.hostId, nickname = payload.consoleName, accountId = payload.accountId,
                    isPs5 = payload.ps5, target = payload.target, registKey = payload.registKey,
                    rpKey = payload.rpKey, rpKeyType = payload.rpKeyType, passcode = payload.passcode,
                ),
            )
            if (!saved) return abort(output, TransferFrame.ABORT_STORAGE_FAILED)
            runCatching { store.accountSaved(payload.accountId, payload.accountName) }
            return result(output, kTv, th, declined = false)
        } finally {
            TransferCrypto.zero(z, prk, kPc, kTv, sas8, conf8, plaintext, payload?.registKey, payload?.rpKey)
        }
    }

    private fun result(output: OutputStream, kTv: ByteArray?, th: ByteArray, declined: Boolean): Result {
        val status = if (declined) 0x02.toByte() else 0x01.toByte()
        val body = TransferCrypto.seal(kTv!!, th, TransferFrame.TV_RESULT.toByte(), byteArrayOf(status))
        writeBestEffort(output, TransferFrame.encode(TransferFrame.TV_RESULT, body))
        return if (declined) Result.DECLINED else Result.SAVED
    }

    private fun abort(output: OutputStream, reason: Int): Result {
        writeBestEffort(output, TransferFrame.abort(reason))
        return if (reason == TransferFrame.ABORT_PROTOCOL) Result.PROTOCOL_CLOSED else Result.ABORTED
    }

    // An ABORT or a disconnect gets no answer (§4.3); a stray frame is a `protocol` failure (§4.2 step 3).
    private fun endedByPeer(output: OutputStream, how: Result): Result =
        if (how == Result.PROTOCOL_CLOSED) abort(output, TransferFrame.ABORT_PROTOCOL) else how

    /**
     * A daemon reader for the span of the dialog: the peer is meant to wait silently for TV_RESULT. EOF or an ABORT
     * (type 0x7F, whatever its length) means it gave up; any other type is a frame while nothing is expected. Either
     * way it records [peerEnd] and asks the Ui to dismiss the open step. A read deadline (§6.3) just ends the watch:
     * the dialog enforces its own timeout.
     */
    private fun startPeerWatch(input: InputStream, peerEnd: java.util.concurrent.atomic.AtomicReference<Result?>, ui: Ui) {
        Thread {
            val first = try {
                input.read()
            } catch (_: java.net.SocketTimeoutException) {
                return@Thread // the phase deadline, not a disconnect
            } catch (_: java.io.IOException) {
                -1 // the socket was closed (by us on teardown, or the peer): treat as gone
            }
            val how = if (first == -1 || first == TransferFrame.ABORT) Result.PEER_ABORTED else Result.PROTOCOL_CLOSED
            peerEnd.compareAndSet(null, how)
            ui.dialogInterrupted()
        }.apply { isDaemon = true; name = "oltr-peer-watch"; start() }
    }

    private fun writeBestEffort(output: OutputStream, frame: ByteArray) {
        try {
            output.write(frame); output.flush()
        } catch (_: java.io.IOException) {
            // best effort: the peer may already be gone (§4.2)
        }
    }
}
