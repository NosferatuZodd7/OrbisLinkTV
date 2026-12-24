package io.github.nosferatuzodd7.orbislinktv.nova

import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds request text and parses responses/events (PROTOCOL.md §2). org.json is only real under Robolectric, so the
 * tests that touch this class run with it. Signing matches the Appendix A wire vectors exactly.
 */
object NovaMessages {
    const val PROTOCOL = "nova.bridge"
    const val VERSION = "1.0"

    /** A pre-login request: no `seq`/`mac` (only auth.* and reduced system.getInfo are allowed before login). */
    fun unsigned(id: String, method: String, params: JSONObject): String =
        JSONObject()
            .put("protocol", PROTOCOL)
            .put("version", VERSION)
            .put("id", id)
            .put("method", method)
            .put("params", params)
            .toString()

    /**
     * A signed request in canonical form (PROTOCOL.md §4.3): the top-level members are written with `mac` last and
     * blanked, the MAC is computed over those exact bytes, then the 64 hex digits are inserted between the last two
     * quotes. The members are emitted in sorted order (then `mac`) so the output matches the Appendix A wire vectors;
     * any order would verify, since the MAC covers exactly the bytes sent.
     */
    fun signed(id: String, method: String, params: JSONObject, seq: Long, sessionKey: ByteArray): String {
        val o = JSONObject()
        o.put("id", id)
        o.put("method", method)
        o.put("params", params)
        o.put("protocol", PROTOCOL)
        o.put("seq", seq)
        o.put("version", VERSION)
        o.put("mac", "")
        val maced = o.toString()
        check(maced.endsWith("\"mac\":\"\"}")) { "mac must be the last member" }
        return maced.dropLast(2) + NovaCrypto.computeMac(sessionKey, maced) + "\"}"
    }

    fun parseError(error: JSONObject): NovaException {
        val code = NovaErrorCode.fromWire(error.optString("code"))
        val details = error.optJSONObject("details")
        val retryAfter = details?.takeIf { it.has("retry_after_ms") }?.optLong("retry_after_ms")?.coerceIn(0, NovaException.MAX_RETRY_AFTER_MS)
        return NovaException(code, error.optString("message"), error.optBoolean("retryable", false), retryAfter)
    }

    /** @param event the whole `hello` event object. */
    fun parseHello(event: JSONObject): ServerHello {
        val p = event.getJSONObject("payload")
        return ServerHello(
            serverNonce = p.getString("server_nonce"),
            bridgeVersion = p.getString("bridge_version"),
            protocolVersions = p.getJSONArray("protocol_versions").toStringList(),
            provider = p.getString("provider"),
            bridgeRelease = (p.opt("bridge_release") as? String)?.takeIf(NovaVersion::isBridgeRelease),
        )
    }

    fun parseEvent(o: JSONObject): NovaEvent = NovaEvent(
        event = o.getString("event"),
        eventId = o.getString("event_id"),
        ts = o.optString("ts"),
        seq = o.optLong("seq"),
        source = o.optString("source"),
        correlationId = if (o.isNull("correlation_id")) null else o.optString("correlation_id"),
        payload = o.optJSONObject("payload") ?: JSONObject(),
    )

    /** The manifest, without a capability whose `permission_required` names a scope this client does not know (§9). */
    fun parseCapabilities(capabilities: JSONArray): List<Capability> =
        (0 until capabilities.length()).mapNotNull { parseCapability(capabilities.getJSONObject(it)) }

    // A scope from a newer minor (READ_FILES, ...) cannot be told apart from "no scope needed" once dropped, so the whole
    // capability is skipped: this client cannot use it anyway.
    private fun parseCapability(o: JSONObject): Capability? = Capability(
        id = o.getString("id"),
        supported = o.getBoolean("supported"),
        available = o.getBoolean("available"),
        permissionRequired = if (o.isNull("permission_required")) null else Scope.fromWire(o.getString("permission_required")) ?: return null,
        granted = o.getBoolean("granted"),
        provider = o.optString("provider"),
        platforms = o.optJSONArray("platforms").toStringList(),
        limitations = o.optJSONArray("limitations").toStringList(),
        version = o.optString("version"),
        deprecated = o.optBoolean("deprecated", false),
    )

    fun scopeSet(result: JSONObject, key: String): Set<Scope> =
        result.optJSONArray(key).toStringList().mapNotNull { Scope.fromWire(it) }.toSet()

    fun stringSet(result: JSONObject, key: String): Set<String> =
        result.optJSONArray(key).toStringList().toSet()

    private fun JSONArray?.toStringList(): List<String> =
        if (this == null) emptyList() else (0 until length()).map { getString(it) }
}
