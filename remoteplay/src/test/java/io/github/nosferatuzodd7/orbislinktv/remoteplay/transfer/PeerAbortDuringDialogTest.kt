// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.RegisteredConsole
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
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

    /** Like the app's view model: the open step ends (null) as soon as the receiver reports the peer is gone. */
    private class DismissingUi : TvReceiver.Ui {
        private val interrupted = java.util.concurrent.CountDownLatch(1)
        override fun confirmationCode(triesLeft: Int): String? {
            interrupted.await(5, java.util.concurrent.TimeUnit.SECONDS)
            return null
        }
        override fun saveDecision(info: TvReceiver.SaveInfo) = false
        override fun dialogInterrupted() = interrupted.countDown()
    }

    private class Outcome(val result: TvReceiver.Result?, val saved: RegisteredConsole?, val tvWroteAfter: ByteArray)

    /**
     * Runs the vector session up to the open dialog, lets [pcDuringDialog] act as the PC, then returns what the TV
     * wrote after that point (read to EOF: the TV closes when it is done).
     */
    @Suppress("UNCHECKED_CAST")
    private fun dialog(ui: TvReceiver.Ui, pcDuringDialog: (Socket) -> Unit): Outcome {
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
            server.accept().use { s -> result = receiver.run(s.getInputStream(), s.getOutputStream(), ui, store) }
        }

        val after = Socket(loopback, server.localPort).use { pc ->
            pc.soTimeout = 10_000
            val input = pc.getInputStream()
            val output = pc.getOutputStream()
            readFrame(input, TransferFrame.TV_COMMIT)
            output.write(hex("pc_hello")); output.flush()
            readFrame(input, TransferFrame.TV_REVEAL)
            output.write(hex("pc_sealed")); output.flush()
            pcDuringDialog(pc)
            val bytes = input.readBytes()
            tv.join(10_000)
            bytes
        }
        server.close()
        return Outcome(result, store.saved, after)
    }

    @Test
    fun peerAbortDuringTheDialogStoresNothingEvenIfTheUserConfirms() {
        // The PC gives up on TV_RESULT and aborts while the TV user is still deciding; the user then confirms.
        val o = dialog(LateAnswerUi("9509")) { pc ->
            pc.getOutputStream().write(TransferFrame.abort(TransferFrame.ABORT_TIMEOUT)); pc.getOutputStream().flush()
        }
        assertNull("the TV must store nothing once the peer has aborted", o.saved)
        assertNotEquals(TvReceiver.Result.SAVED, o.result)
        assertEquals("the TV answers an ABORT with nothing (§4.3)", 0, o.tvWroteAfter.size)
    }

    @Test
    fun peerAbortDismissesTheDialogAndTheTvSendsNoResult() {
        val o = dialog(DismissingUi()) { pc ->
            pc.getOutputStream().write(TransferFrame.abort(TransferFrame.ABORT_CANCELLED)); pc.getOutputStream().flush()
        }
        assertEquals(TvReceiver.Result.PEER_ABORTED, o.result)
        assertNull(o.saved)
        assertEquals("no TV_RESULT is sealed after a peer ABORT (§6.1 step 7)", 0, o.tvWroteAfter.size)
    }

    @Test
    fun peerDisconnectDismissesTheDialogAndTheTvSendsNothing() {
        val o = dialog(DismissingUi()) { pc -> pc.shutdownOutput() }
        assertEquals(TvReceiver.Result.PEER_ABORTED, o.result)
        assertNull(o.saved)
        assertEquals(0, o.tvWroteAfter.size)
    }

    @Test
    fun aStrayFrameDuringTheDialogIsAProtocolFailureNotAPeerAbort() {
        val o = dialog(DismissingUi()) { pc -> pc.getOutputStream().write(byteArrayOf(TransferFrame.PC_HELLO.toByte())); pc.getOutputStream().flush() }
        assertEquals(TvReceiver.Result.PROTOCOL_CLOSED, o.result)
        assertNull(o.saved)
        assertArrayEquals("only ABORT protocol (§4.2 step 3)", TransferFrame.abort(TransferFrame.ABORT_PROTOCOL), o.tvWroteAfter)
    }

    private fun readFrame(input: java.io.InputStream, expected: Int) {
        val r = TransferFrame.read(input, expected)
        require(r is TransferFrame.Read.Frame && r.type == expected) { "expected frame $expected, got $r" }
    }
}
