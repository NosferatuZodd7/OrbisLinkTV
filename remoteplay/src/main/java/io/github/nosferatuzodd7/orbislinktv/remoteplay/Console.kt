package io.github.nosferatuzodd7.orbislinktv.remoteplay

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.UnlockProbe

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
    /** The running game's title id (e.g. CUSA00001, PPSA01325), when the console says. */
    val runningTitleId: String? = null,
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

    /**
     * False only when another console answers at [console]'s address now, as after the router gave it away: asked before
     * anything is done on a console, so that it is the one on the screen. With no answer, what is done says so itself.
     */
    suspend fun isStill(console: Console): Boolean = addConsole(console.address).getOrNull()?.id?.equals(console.id, ignoreCase = true) != false

    // Registration and wake-up (decision D9). Defaults keep existing fakes compiling. Besides
    // RegistrationException, these fail with the store's typed errors: CredentialsUnreadableException
    // (offer forgetAllRegistrations) and CredentialsUnavailableException (offer retry, never reset).

    /**
     * Registers this TV on [console] with the 8-digit [pin] the console shows (Settings > System > Remote Play >
     * Link Device) and the PSN [accountId] in any form [AccountId.parse] reads. The PIN is not stored. Fails as above.
     */
    suspend fun registerConsole(console: Console, pin: String, accountId: String): Result<Registration> = unsupported()

    /** Every stored registration. */
    suspend fun registrations(): Result<List<Registration>> = unsupported()

    /** Forgets every registration on the console with this [Console.id]. */
    suspend fun forgetConsole(consoleId: String): Result<Unit> = unsupported()

    /** Deletes every registration: the way out of an unreadable store (e.g. after a Keystore reset). */
    suspend fun forgetAllRegistrations(): Result<Unit> = unsupported()

    /** Wakes [console] from rest mode; it must be registered. Success means the packet was sent, not that it woke. */
    suspend fun wakeConsole(console: Console): Result<Unit> = unsupported()

    /**
     * Which homebrew enabler [console] runs, from its FTP server ([UnlockProbe]): short timeouts, never on the
     * caller's thread. A failure means it could not be told (show nothing), not that the console is not unlocked.
     */
    suspend fun unlock(console: Console): Result<Unlock> = unsupported()

    /**
     * The icon (PNG bytes) of the game [titleId] running on an unlocked [console], from its own FTP server
     * ([io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.GameIcon]): short timeouts, never the internet.
     */
    suspend fun gameIcon(console: Console, titleId: String): Result<ByteArray> = unsupported()
}

private fun <T> unsupported(): Result<T> = Result.failure(UnsupportedOperationException("not implemented by this repository"))
