package io.github.nosferatuzodd7.orbislinktv.nova

import org.json.JSONArray
import org.json.JSONObject

/** Appendix A values reused across the client tests. */
const val SERVER_NONCE = "0f0e0d0c0b0a09080706050403020100"
const val DEVICE_SECRET = "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff"

/** A capability manifest that exercises each tri-state branch of [NovaProvider.map]. */
const val MANIFEST = """[
  {"id":"system.status","supported":true,"available":true,"permission_required":"READ_SYSTEM","granted":true,"provider":"nova","platforms":["ps4"],"limitations":[],"version":"1.0"},
  {"id":"events","supported":true,"available":true,"permission_required":"READ_SYSTEM","granted":true,"provider":"nova","platforms":["ps4"],"limitations":[],"version":"1.0"},
  {"id":"notifications","supported":true,"available":false,"permission_required":"READ_SYSTEM","granted":true,"provider":"nova","platforms":["ps4"],"limitations":["boot only"],"version":"1.0"},
  {"id":"diagnostics","supported":false,"available":false,"permission_required":"READ_DIAGNOSTICS","granted":false,"provider":"nova","platforms":["ps4"],"limitations":[],"version":"1.0"}
]"""

/**
 * A scriptable [NovaTransport]. On [connect] it reports the socket open and (unless [failOnConnect] is set) delivers
 * [hello]; on [send] it records the request text and delivers whatever [responder] returns for it. Because responses
 * come back inside [send], the client's suspend calls complete synchronously under `runTest`.
 */
class FakeTransport(
    private val hello: String? = helloText(),
    private val failOnConnect: Throwable? = null,
) : NovaTransport {
    private var listener: NovaTransport.Listener? = null
    val sent = mutableListOf<String>()
    var responder: (JSONObject) -> String? = { null }

    /** When false, [send] reports the frame could not be delivered (and does not record or answer it). */
    var sendSucceeds = true

    override fun connect(listener: NovaTransport.Listener) {
        this.listener = listener
        listener.onOpen()
        if (failOnConnect != null) listener.onFailure(failOnConnect) else hello?.let { listener.onMessage(it) }
    }

    override fun send(text: String): Boolean {
        if (!sendSucceeds) return false
        sent += text
        responder(JSONObject(text))?.let { listener!!.onMessage(it) }
        return true
    }

    var closed = 0
    override fun close() { closed++ }

    fun deliver(text: String) = listener!!.onMessage(text)
    fun closeWith(code: Int, reason: String) = listener!!.onClosed(code, reason)
    fun failWith(t: Throwable) = listener!!.onFailure(t)

    /** The last request whose method is [method], parsed. */
    fun request(method: String): JSONObject =
        sent.map { JSONObject(it) }.last { it.getString("method") == method }
}

class FakeCredentialStore(var credential: DeviceCredential? = null) : NovaCredentialStore {
    override fun load() = credential
    override fun save(credential: DeviceCredential) { this.credential = credential }
    override fun clear() { credential = null }
}

fun helloText(
    serverNonce: String = SERVER_NONCE,
    protocolVersions: String = """["1.0"]""",
    provider: String = "nova",
    bridgeVersion: String = "1.2.3",
): String =
    """{"protocol":"nova.bridge","version":"1.0","type":"event","event":"hello","event_id":"e-hello","schema":"1.0","ts":"2026-12-11T10:00:00.000Z","seq":1,"source":"nova","payload":{"server_nonce":"$serverNonce","bridge_version":"$bridgeVersion","protocol_versions":$protocolVersions,"provider":"$provider"}}"""

fun eventText(event: String, eventId: String, payload: String = "{}"): String =
    """{"protocol":"nova.bridge","version":"1.0","type":"event","event":"$event","event_id":"$eventId","schema":"1.0","ts":"2026-12-11T10:00:00.000Z","seq":2,"source":"nova","payload":$payload}"""

fun successText(id: String, result: String): String =
    """{"protocol":"nova.bridge","version":"1.0","id":"$id","status":"success","result":$result}"""

fun errorText(
    id: String,
    code: String,
    message: String = "x",
    retryable: Boolean = false,
    details: String? = null,
): String {
    val d = if (details != null) ""","details":$details""" else ""
    return """{"protocol":"nova.bridge","version":"1.0","id":"$id","status":"error","error":{"code":"$code","message":"$message","retryable":$retryable$d}}"""
}

/**
 * A responder that drives a successful pair → login → signed-call → events happy path. It reads the request params
 * (rather than echoing fixed values) so a wrong key or shape shows up as a failed assertion: subscribe reflects the
 * exact patterns the client sent, and unsubscribe reflects whatever remains (empty when the client omitted `events`).
 */
fun defaultRoute(req: JSONObject): String {
    val id = req.getString("id")
    val params = req.optJSONObject("params") ?: JSONObject()
    return when (req.getString("method")) {
        "auth.pair.begin" -> successText(id, """{"pairing_id":"p-0001","expires_in_ms":120000}""")
        "auth.pair.complete" -> successText(id, """{"device_id":"dev-1","device_secret":"$DEVICE_SECRET","granted_scopes":["READ_SYSTEM","MEDIA_STREAM"]}""")
        "auth.login" -> successText(id, """{"session_expires_in_ms":3600000,"granted_scopes":["READ_SYSTEM","MEDIA_STREAM"],"capabilities":$MANIFEST}""")
        "system.getInfo" -> successText(id, """{"bridge_version":"1.2.3","protocol_version":"1.0","platform":"host","provider":{"id":"nova","name":"NOVA","version":"0.1.1"}}""")
        "system.getStatus" -> successText(id, """{"uptime_ms":1000,"connections":1,"lan_enabled":true}""")
        "system.getCapabilities" -> successText(id, """{"capabilities":$MANIFEST}""")
        "events.subscribe" -> successText(id, """{"subscribed":${params.optJSONArray("events") ?: JSONArray()}}""")
        "events.unsubscribe" -> successText(id, """{"subscribed":[]}""")
        else -> errorText(id, "METHOD_NOT_FOUND")
    }
}
