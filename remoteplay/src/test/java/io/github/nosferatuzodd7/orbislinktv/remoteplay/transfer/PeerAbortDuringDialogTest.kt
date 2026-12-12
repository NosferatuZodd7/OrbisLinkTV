// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.RegisteredConsole
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import kotlin.concurrent.thread

/**
 * Regression for finding 2 (Medium): if the PC aborts or disconnects while the confirmation dialog is open, the TV
 * must dismiss and store nothing, even if the user then types the correct code and taps Guardar (§6.1 step 7).
 * Before the fix the receiver ignored the inbound ABORT and stored. Driven over a real loopback socket with the
 * `ps5-without-passcode` vector's frames (conf = 9509).
 */
class PeerAbortDuringDialogTest {
    private val top = VectorJson.load("/transfer/transfer-v1.json")

    /** The user answers correctly, but only after a delay — long enough that the PC's ABORT has already arrived. */
    private class LateAnswerUi(private val conf: String) : TvReceiver.Ui {
        override fun confirmationCode(triesLeft: Int): String? {
            Thread.sleep(1500)
            return conf
        }
        override fun saveDecision(info: TvReceiver.SaveInfo) = true
    }

    private class RecordingStore : TvReceiver.Store {
        @Volatile var saved: RegisteredConsole? = null
        override fun existing(hostId: String, accountId: String): TvReceiver.Existing? = null
        override fun save(console: RegisteredConsole): Boolean { saved = console; return true }
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun peerAbortDuringTheDialogStoresNothingEvenIfTheUserConfirms() {
        val v = (top["success"] as List<Map<String, Any?>>).first { it["name"] == "ps5-without-passcode" }
        fun hex(k: String) = VectorJson.hex(v[k] as String)

        val receiver = TvReceiver(
            TransferCrypto.privateKeyFromScalar(hex("tv_private_key")),
            hex("tv_public_key"),
            hex("tv_nonce"),
            (v["tv_name"] as String).toByteArray(StandardCharsets.UTF_8),
        )
        val store = RecordingStore()
        val loopback = InetAddress.getLoopbackAddress()
        val server = ServerSocket(0, 1, loopback)

        var result: TvReceiver.Result? = null
        val tv = thread {
            server.accept().use { s -> result = receiver.run(s.getInputStream(), s.getOutputStream(), LateAnswerUi("9509"), store) }
        }

        Socket(loopback, server.localPort).use { pc ->
            val input = pc.getInputStream()
            val output = pc.getOutputStream()
            readFrame(input, TransferFrame.TV_COMMIT)
            output.write(hex("pc_hello")); output.flush()
            readFrame(input, TransferFrame.TV_REVEAL)
            output.write(hex("pc_sealed")); output.flush()
            // The PC gives up on TV_RESULT and aborts while the TV user is still deciding.
            output.write(TransferFrame.abort(TransferFrame.ABORT_TIMEOUT)); output.flush()
            tv.join(10_000)
        }

        assertNull("the TV must store nothing once the peer has aborted", store.saved)
        assertNotEquals(TvReceiver.Result.SAVED, result)
        server.close()
    }

    private fun readFrame(input: java.io.InputStream, expected: Int) {
        val r = TransferFrame.read(input, expected)
        require(r is TransferFrame.Read.Frame && r.type == expected) { "expected frame $expected, got $r" }
    }
}
