package io.github.nosferatuzodd7.orbislinktv.ui.nova

import android.content.Context
import io.github.nosferatuzodd7.orbislinktv.nova.DeviceCredential
import io.github.nosferatuzodd7.orbislinktv.nova.NovaClient
import io.github.nosferatuzodd7.orbislinktv.nova.NovaCredentialStore
import io.github.nosferatuzodd7.orbislinktv.nova.NovaTransport
import io.github.nosferatuzodd7.orbislinktv.novasetup.NOVA_CLIENT_NAME
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaChoiceStore
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaReleases
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetup
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.store.FakeStoreWeb
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import org.json.JSONObject

/** A made-up test secret (64 lowercase hex), never a real one. */
val TEST_SECRET = "0123456789abcdef".repeat(4)

/**
 * A NOVA Bridge in memory: on connect it sends the hello, and it answers each request with [route] (by default the
 * happy path), from inside [send], so the client's calls complete at once. [deliver] pushes an event or a close.
 */
class FakeNovaTransport(var route: (method: String, id: String) -> String? = ::happyPath) : NovaTransport {
    private var listener: NovaTransport.Listener? = null
    val methods: MutableList<String> = CopyOnWriteArrayList()

    /** The requests' parameters, in the same order as [methods]. */
    val params: MutableList<JSONObject> = CopyOnWriteArrayList()

    /** Why nobody answers there; null while a Bridge runs. */
    @Volatile var down: Throwable? = null
    @Volatile var version = "1.2.3"
    @Volatile var release: String? = null
    @Volatile var connections = 0
    @Volatile var open = false

    override fun connect(listener: NovaTransport.Listener) {
        this.listener = listener
        connections++
        down?.let { return listener.onFailure(it) }
        open = true
        listener.onOpen()
        val says = release?.let { ""","bridge_release":"$it"""" }.orEmpty()
        listener.onMessage(event("hello", "e-hello", """{"server_nonce":"0f0e0d0c0b0a09080706050403020100","bridge_version":"$version","protocol_versions":["1.0"],"provider":"nova"$says}"""))
    }

    override fun send(text: String): Boolean {
        val req = JSONObject(text)
        val method = req.getString("method")
        methods += method
        params += req.optJSONObject("params") ?: JSONObject()
        route(method, req.getString("id"))?.let { listener!!.onMessage(it) }
        return true
    }

    override fun close() { open = false }

    fun deliver(text: String) = listener!!.onMessage(text)
    fun drop() = listener!!.onClosed(1006, "gone")
}

class FakeNovaStore(var credential: DeviceCredential? = null) : NovaCredentialStore {
    override fun load() = credential

    /** The TV has no room left. */
    var full = false
    override fun save(credential: DeviceCredential) { if (full) throw IOException("no room") else this.credential = credential }
    override fun clear() { credential = null }
}

/** The page's view model with a GitHub that has nothing, unless [setup] says otherwise. */
fun novaViewModel(
    context: Context,
    transport: NovaTransport,
    store: NovaCredentialStore,
    io: CoroutineDispatcher,
    setup: NovaSetup = NovaSetup(NovaReleases(File(context.cacheDir, "no-nova"), FakeStoreWeb().downloader), store, CoroutineScope(io), "0a1b2c3d", { transport }, { _, _ -> true }, { emptyList() }, { false }, io),
    console: Console = Ps5,
    now: () -> Long = { System.nanoTime() / 1_000_000 },
    send: Boolean = false,
) = NovaViewModel(NovaClient(transport, store, NOVA_CLIENT_NAME), store, console, setup, NovaChoiceStore.create(context), io, now, send)

fun event(name: String, id: String, payload: String = "{}") =
    """{"protocol":"nova.bridge","version":"1.0","type":"event","event":"$name","event_id":"$id","schema":"1.0","ts":"2026-12-13T10:15:42.000Z","seq":2,"source":"nova","payload":$payload}"""

fun success(id: String, result: String) = """{"protocol":"nova.bridge","version":"1.0","id":"$id","status":"success","result":$result}"""

fun error(id: String, code: String) =
    """{"protocol":"nova.bridge","version":"1.0","id":"$id","status":"error","error":{"code":"$code","message":"x","retryable":false}}"""

fun happyPath(method: String, id: String): String = when (method) {
    "auth.pair.begin" -> success(id, """{"pairing_id":"p-1","expires_in_ms":120000}""")
    "auth.pair.complete" -> success(id, """{"device_id":"dev-1","device_secret":"$TEST_SECRET","granted_scopes":["READ_SYSTEM"]}""")
    "auth.login" -> success(id, """{"session_expires_in_ms":3600000,"granted_scopes":["READ_SYSTEM"],"capabilities":[]}""")
    "events.subscribe" -> success(id, """{"subscribed":["*"]}""")
    "system.getInfo" -> success(id, """{"bridge_version":"1.2.3","protocol_version":"1.0","platform":"ps4","firmware":"11.00","provider":{"id":"nova","name":"NOVA","version":"0.1.1"}}""")
    "system.getStatus" -> success(id, """{"uptime_ms":5400000,"connections":2,"lan_enabled":true}""")
    "system.getHealth" -> success(id, """{"status":"degraded","checks":[]}""")
    else -> error(id, "METHOD_NOT_FOUND")
}
