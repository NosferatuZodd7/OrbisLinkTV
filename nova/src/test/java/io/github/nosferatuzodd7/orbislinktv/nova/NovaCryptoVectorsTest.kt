package io.github.nosferatuzodd7.orbislinktv.nova

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The frozen crypto driven by every vector in `protocol/testvectors/crypto-v1.json` (nova-sdk d9161ae, byte-identical
 * at 127d6fb), loaded as a test resource so new vectors are exercised automatically. The negative request_mac vectors (`valid: false`) are
 * receiver-side acceptance rules, not signer behaviour, so they are not asserted here. Robolectric for a real org.json.
 */
@RunWith(RobolectricTestRunner::class)
class NovaCryptoVectorsTest {
    private val root = JSONObject(
        javaClass.getResourceAsStream("/crypto-v1.json")!!.bufferedReader().use { it.readText() },
    )

    private fun each(group: String, body: (JSONObject) -> Unit) {
        val arr = root.getJSONArray(group)
        for (i in 0 until arr.length()) body(arr.getJSONObject(i))
    }

    @Test
    fun pairingProofVectors() = each("pairing_proof") { v ->
        assertEquals(
            v.getString("name"),
            v.getString("proof"),
            NovaCrypto.pairingProof(v.getString("code"), v.getString("pairing_id"), v.getString("client_nonce")),
        )
    }

    @Test
    fun loginProofAndSessionKeyVectors() = each("login") { v ->
        val secret = v.getString("device_secret")
        val server = v.getString("server_nonce")
        val client = v.getString("client_nonce")
        assertEquals("${v.getString("name")} proof", v.getString("proof"), NovaCrypto.loginProof(secret, server, client))
        assertEquals(
            "${v.getString("name")} session_key",
            v.getString("session_key"),
            NovaCrypto.hex(NovaCrypto.sessionKey(secret, server, client)),
        )
    }

    @Test
    fun requestMacVectors() = each("request_mac") { v ->
        if (!v.getBoolean("valid") || !v.has("mac_input")) return@each // negatives are receiver-side
        assertEquals(
            v.getString("name"),
            v.getString("mac"),
            NovaCrypto.computeMac(NovaCrypto.hexToBytes(v.getString("session_key")), v.getString("mac_input")),
        )
    }

    @Test
    fun signerEmitsRawUtf8ByteForByte() {
        // The utf8-params vector is the only check that the signer sends raw UTF-8 and MACs those same bytes; a
        // serializer that escaped non-ASCII would produce the different utf8-params-escaped text and fail here.
        val v = (0 until root.getJSONArray("request_mac").length())
            .map { root.getJSONArray("request_mac").getJSONObject(it) }
            .first { it.getString("name") == "utf8-params" }
        val params = JSONObject().put("id", "café-☃")
        assertEquals(
            v.getString("wire"),
            NovaMessages.signed("c-4", "profiles.get", params, 4, NovaCrypto.hexToBytes(v.getString("session_key"))),
        )
    }
}
