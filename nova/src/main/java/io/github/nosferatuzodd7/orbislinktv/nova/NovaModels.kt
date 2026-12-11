package io.github.nosferatuzodd7.orbislinktv.nova

import org.json.JSONObject

/** The ten NOVA scopes (PROTOCOL.md §4.1). */
enum class Scope {
    READ_SYSTEM,
    READ_LIBRARY,
    READ_TELEMETRY,
    READ_DIAGNOSTICS,
    MEDIA_STREAM,
    MEDIA_EXPORT,
    MANAGE_PLUGINS,
    MANAGE_PROFILES,
    MANAGE_JOBS,
    ADMIN_OPERATIONS;

    companion object {
        fun fromWire(name: String): Scope? = entries.firstOrNull { it.name == name }
    }
}

/** The client kinds the Bridge recognises (PROTOCOL.md §4.1, §4.2). OrbisLinkTV is [TV]. */
enum class ClientKind(val wire: String) { TV("tv"), DESKTOP("desktop") }

/** One capability from the manifest (PROTOCOL.md §5). */
data class Capability(
    val id: String,
    val supported: Boolean,
    val available: Boolean,
    val permissionRequired: Scope?,
    val granted: Boolean,
    val provider: String,
    val platforms: List<String>,
    val limitations: List<String>,
    val version: String,
    val deprecated: Boolean,
)

/**
 * The stored device credential (PROTOCOL.md §4.2). [deviceSecret] is sensitive: never log it. [toString] redacts it so
 * the secret cannot leak through a logged state, exception or data-class print.
 */
data class DeviceCredential(val deviceId: String, val deviceSecret: String, val grantedScopes: Set<Scope>) {
    override fun toString(): String = "DeviceCredential(deviceId=$deviceId, grantedScopes=$grantedScopes, deviceSecret=<redacted>)"

    companion object {
        /** A well-formed device secret: 64 lowercase hex chars (the 32 key bytes, §4.2). */
        val SECRET = Regex("^[0-9a-f]{64}$")
    }
}

/** The server `hello` event payload (PROTOCOL.md §4.3). */
data class ServerHello(
    val serverNonce: String,
    val bridgeVersion: String,
    val protocolVersions: List<String>,
    val provider: String,
)

/** A server→client event (PROTOCOL.md §2, §8). De-duplicate on [eventId]; [seq] is per-Bridge, not per-connection. */
data class NovaEvent(
    val event: String,
    val eventId: String,
    val ts: String,
    val seq: Long,
    val source: String,
    val correlationId: String?,
    val payload: JSONObject,
)

/** The client state machine (PROTOCOL.md §4). Typed failures are carried by [Failed]. */
sealed interface NovaState {
    data object Disconnected : NovaState
    data object Connecting : NovaState

    /** The hello was received and the version negotiated; not yet paired or logged in. */
    data object Connected : NovaState

    /** Pairing begun; [awaitingCode] is true while waiting for the 6-digit console code to be entered. */
    data class Pairing(val awaitingCode: Boolean) : NovaState

    /** A device credential was obtained and stored; not yet logged in. */
    data object Paired : NovaState
    data object LoggingIn : NovaState

    /** Logged in; the session is live with these granted scopes and capability manifest. */
    data class Ready(val grantedScopes: Set<Scope>, val capabilities: List<Capability>) : NovaState

    /** Terminal for the current connection; carries the typed cause. */
    data class Failed(val error: NovaException) : NovaState
}
