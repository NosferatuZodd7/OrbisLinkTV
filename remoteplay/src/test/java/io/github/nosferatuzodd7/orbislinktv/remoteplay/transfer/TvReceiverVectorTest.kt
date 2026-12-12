// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.RegisteredConsole
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * The TV receiver replayed against the vectors (§11): the five success exchanges byte-for-byte end to end, and
 * every TV-side negative, which must fail at its frame with its ABORT reason (or close silently) and store nothing.
 */
class TvReceiverVectorTest {
    private val top = VectorJson.load("/transfer/transfer-v1.json")

    private class ScriptedUi(private val codes: List<String>, private val save: Boolean) : TvReceiver.Ui {
        private var i = 0
        var saveAsked = false
        override fun confirmationCode(triesLeft: Int): String? = if (i < codes.size) codes[i++] else null
        override fun saveDecision(info: TvReceiver.SaveInfo): Boolean { saveAsked = true; return save }
    }

    private class RecordingStore(private val existing: TvReceiver.Existing? = null, private val ok: Boolean = true) : TvReceiver.Store {
        var saved: RegisteredConsole? = null
        var savedRegistKey: ByteArray? = null
        var savedRpKey: ByteArray? = null
        override fun existing(hostId: String, accountId: String) = existing
        override fun save(console: RegisteredConsole): Boolean {
            // A real store serializes here; snapshot the key bytes before the receiver zeroes them (§9).
            saved = console
            savedRegistKey = console.registKey.copyOf()
            savedRpKey = console.rpKey.copyOf()
            return ok
        }
    }

    private fun Map<String, Any?>.bytes(k: String) = VectorJson.hex(this[k] as String)

    private fun receiverFrom(v: Map<String, Any?>) = TvReceiver(
        tvPrivate = TransferCrypto.privateKeyFromScalar(v.bytes("tv_private_key")),
        tvPublicSec1 = v.bytes("tv_public_key"),
        tvNonce = v.bytes("tv_nonce"),
        tvNameBytes = (v["tv_name"] as String).toByteArray(StandardCharsets.UTF_8),
    )

    @Test
    @Suppress("UNCHECKED_CAST")
    fun everySuccessVectorReproducesTheTvFramesByteForByte() {
        for (v in top["success"] as List<Map<String, Any?>>) {
            @Suppress("UNCHECKED_CAST") val codes = v["tv_typed_codes"] as List<String>
            val save = v["tv_step2"] == "Guardar"
            val ui = ScriptedUi(codes, save)
            val store = RecordingStore()
            val input = ByteArrayInputStream(v.bytes("pc_hello") + v.bytes("pc_sealed"))
            val output = ByteArrayOutputStream()

            val result = receiverFrom(v).run(input, output, ui, store, watchPeer = false) // byte-buffer replay: no socket to watch

            val expected = v.bytes("tv_commit") + v.bytes("tv_reveal") + v.bytes("tv_result")
            assertArrayEquals("frames for ${v["name"]}", expected, output.toByteArray())
            if ((v["status"] as Long) == 1L) {
                assertEquals("saved for ${v["name"]}", TvReceiver.Result.SAVED, result)
                assertTrue("stored for ${v["name"]}", store.saved != null)
            } else {
                assertEquals("declined for ${v["name"]}", TvReceiver.Result.DECLINED, result)
                assertNull("nothing stored for ${v["name"]}", store.saved)
            }
        }
    }

    @Test
    fun ps5VectorStoresTheExactRegistration() {
        @Suppress("UNCHECKED_CAST")
        val v = (top["success"] as List<Map<String, Any?>>).first { it["name"] == "ps5-without-passcode" }
        val store = RecordingStore()
        receiverFrom(v).run(
            ByteArrayInputStream(v.bytes("pc_hello") + v.bytes("pc_sealed")),
            ByteArrayOutputStream(),
            ScriptedUi(listOf("9509"), save = true),
            store,
            watchPeer = false,
        )
        val c = store.saved!!
        assertEquals("AABBCCDDEEFF", c.hostId)
        assertEquals("Test PS5", c.nickname)
        assertEquals("CAcGBQQDAgE=", c.accountId)
        assertTrue(c.isPs5)
        assertEquals(1000100, c.target)
        assertEquals(2, c.rpKeyType)
        assertNull(c.passcode) // this vector sends none
        assertArrayEquals(VectorJson.hex("00112233445566778899aabbccddeeff"), store.savedRpKey)
        // regist_key: the 16-byte field (text "a1b2c3d4" then zero padding).
        assertArrayEquals(VectorJson.hex("61316232633364340000000000000000"), store.savedRegistKey)
    }

    @Test
    fun ps4VectorStoresThePasscode() {
        @Suppress("UNCHECKED_CAST")
        val v = (top["success"] as List<Map<String, Any?>>).first { it["name"] == "ps4-with-passcode" }
        val store = RecordingStore()
        receiverFrom(v).run(
            ByteArrayInputStream(v.bytes("pc_hello") + v.bytes("pc_sealed")),
            ByteArrayOutputStream(),
            ScriptedUi(listOf(v["conf"] as String), save = true),
            store,
            watchPeer = false,
        )
        assertEquals(4, store.saved!!.passcode!!.length)
        assertTrue(store.saved!!.passcode!!.all { it in '0'..'9' })
        assertTrue("ps4 target", store.saved!!.target < 1_000_000)
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun everyTvNegativeFailsAtItsFrameAndStoresNothing() {
        val negatives = (top["negative"] as List<Map<String, Any?>>).filter { it["receiver"] == "tv" }
        assertEquals(31, negatives.size)
        for (v in negatives) {
            val frames = (v["frames_in"] as List<String>).fold(ByteArray(0)) { acc, f -> acc + VectorJson.hex(f) }
            val store = RecordingStore()
            val output = ByteArrayOutputStream()
            receiverFrom(v).run(ByteArrayInputStream(frames), output, ScriptedUi(emptyList(), save = false), store, watchPeer = false)

            val tvCommit = TransferFrame.encode(
                TransferFrame.TV_COMMIT,
                "OLTR".toByteArray(StandardCharsets.US_ASCII) + byteArrayOf(0x01) +
                    TransferCrypto.commit(v.bytes("tv_public_key"), v.bytes("tv_nonce")) +
                    byteArrayOf((v["tv_name"] as String).toByteArray(StandardCharsets.UTF_8).size.toByte()) +
                    (v["tv_name"] as String).toByteArray(StandardCharsets.UTF_8),
            )
            // A valid PC_HELLO (every fail_at == 1 case) means the TV already sent TV_REVEAL before the bad frame.
            val reveal = if ((v["fail_at"] as Long) >= 1L) {
                TransferFrame.encode(TransferFrame.TV_REVEAL, v.bytes("tv_public_key") + v.bytes("tv_nonce"))
            } else {
                ByteArray(0)
            }
            val tail = (v["abort_sent"] as String?)?.let { VectorJson.hex(it) } ?: ByteArray(0)
            assertArrayEquals("output for ${v["name"]}", tvCommit + reveal + tail, output.toByteArray())
            assertNull("nothing stored for ${v["name"]}", store.saved)
        }
    }
}
