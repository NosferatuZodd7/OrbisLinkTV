// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.RegisteredConsole
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import kotlin.concurrent.thread

/**
 * The full TV session run over a real (loopback) TCP socket against a PC-side double built from the
 * `ps5-without-passcode` vector's frames: exercises the streaming I/O path end to end, not just byte buffers.
 */
class LoopbackTransferTest {
    private val top = VectorJson.load("/transfer/transfer-v1.json")

    private class ScriptedUi(private val codes: List<String>, private val save: Boolean) : TvReceiver.Ui {
        private var i = 0
        override fun confirmationCode(triesLeft: Int): String? = if (i < codes.size) codes[i++] else null
        override fun saveDecision(info: TvReceiver.SaveInfo) = save
    }

    private class RecordingStore : TvReceiver.Store {
        var saved: RegisteredConsole? = null
        override fun existing(hostId: String, accountId: String): TvReceiver.Existing? = null
        override fun save(console: RegisteredConsole): Boolean { saved = console; return true }
        var account: Pair<String, String>? = null
        override fun accountSaved(accountId: String, accountName: String) { account = accountId to accountName }
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun fullSessionOverLoopbackSavesAndReturnsTheExpectedResult() {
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
        var tvError: Throwable? = null
        val tv = thread {
            try {
                server.accept().use { s ->
                    result = receiver.run(s.getInputStream(), s.getOutputStream(), ScriptedUi(listOf("9509"), save = true), store)
                }
            } catch (t: Throwable) {
                tvError = t
            }
        }

        Socket(loopback, server.localPort).use { pc ->
            val input = pc.getInputStream()
            val output = pc.getOutputStream()
            readFrame(pc, TransferFrame.TV_COMMIT)
            output.write(hex("pc_hello")); output.flush()
            readFrame(pc, TransferFrame.TV_REVEAL)
            output.write(hex("pc_sealed")); output.flush()
            val tvResult = TransferFrame.read(input, TransferFrame.TV_RESULT) as TransferFrame.Read.Frame
            assertArrayEquals(hex("tv_result"), TransferFrame.encode(tvResult.type, tvResult.body))
        }

        tv.join(5000)
        assertEquals(null, tvError)
        assertEquals(TvReceiver.Result.SAVED, result)
        assertNotNull(store.saved)
        assertEquals("AABBCCDDEEFF", store.saved!!.hostId)
        // The account goes to the TV's list too, so Settings shows it (regression: it was only in the credential store).
        assertEquals(store.saved!!.accountId, store.account!!.first)
        server.close()
    }

    private fun readFrame(socket: Socket, expected: Int) {
        val r = TransferFrame.read(socket.getInputStream(), expected)
        require(r is TransferFrame.Read.Frame && r.type == expected) { "expected frame $expected, got $r" }
    }
}
