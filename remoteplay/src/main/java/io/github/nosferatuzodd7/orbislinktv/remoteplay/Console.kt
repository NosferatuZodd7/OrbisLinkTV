package io.github.nosferatuzodd7.orbislinktv.remoteplay

/** Console state as it answers discovery (chiaki `ChiakiDiscoveryHostState`). */
enum class ConsoleState { Unknown, Ready, Standby }

/** What a console says about itself when it answers discovery (OrbisLink `HostInfo`). */
data class Console(
    /** host-id: the console's MAC in hexadecimal, stable across IP changes. */
    val id: String,
    /** Name the user gave the console. */
    val name: String,
    val address: String,
    val state: ConsoleState,
    val isPs5: Boolean,
    /** e.g. "09000000"; tells chiaki which protocol version to speak. */
    val systemVersion: String,
    val runningAppName: String? = null,
)

/**
 * Remote Play entry point for the UI (docs/architecture.md §4). It grows sprint by sprint:
 * registration and session come with decision D9 (credential storage).
 *
 * Implementations never block the caller's thread and never throw: every failure comes back in the [Result].
 */
interface RemotePlayRepository {
    /** Broadcasts on the local network and returns every console that answers. */
    suspend fun discoverConsoles(): Result<List<Console>>

    /** Asks one address directly: consoles on another subnet, or networks that drop broadcast. */
    suspend fun addConsole(address: String): Result<Console>
}
