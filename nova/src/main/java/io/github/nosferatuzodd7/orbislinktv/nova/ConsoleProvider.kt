package io.github.nosferatuzodd7.orbislinktv.nova

/**
 * The ecosystem seam: a console payload behind one interface, so other payloads can be added later without the app
 * depending on any one of them (see the provider-adapter model in the ecosystem notes). NOVA is the only provider for
 * now ([NovaProvider]); this mirrors the language-neutral interface the SDK is defining — kept in Kotlin here, not
 * copied. Provisional until protocol v1 is frozen.
 */
interface ConsoleProvider {
    val id: String
    val displayName: String

    /** Whether a console speaking this provider is reachable. */
    suspend fun detect(): ProviderOutcome<Boolean>

    /** The provider/bridge version once detected. */
    suspend fun version(): ProviderOutcome<String>

    /** Tri-state support for every capability in the shared vocabulary. */
    suspend fun capabilities(): ProviderOutcome<Map<ConsoleCapability, CapabilitySupport>>
}

/** The capability vocabulary shared by all console providers (not NOVA-specific). */
enum class ConsoleCapability {
    INSTALL,
    UNINSTALL,
    INSTALL_QUEUE,
    STATUS,
    EVENTS,
    REST_MODE,
    KLOG,
    SAVES,
    FILES,
    NOTIFY,
}

/** Tri-state support for a capability: usable, definitely not offered, or offered-but-not-verified. */
enum class CapabilitySupport { SUPPORTED, UNSUPPORTED, UNTESTED }

/** Typed provider errors; no raw exceptions cross the interface. */
sealed interface ProviderError {
    data object NotSupported : ProviderError
    data object VersionUntested : ProviderError
    data object Unreachable : ProviderError
    data object AuthRequired : ProviderError
    data object ProviderChanged : ProviderError
    data class Failed(val detail: String) : ProviderError

    companion object {
        /** Maps a client [NovaException] onto the provider vocabulary. */
        fun from(e: NovaException): ProviderError = when (e.code) {
            NovaErrorCode.UNAUTHENTICATED, NovaErrorCode.PERMISSION_DENIED -> AuthRequired
            // A session that ended is retried by logging in again (PROVIDER.md §6.4), not by pairing again.
            NovaErrorCode.TRANSPORT_ERROR, NovaErrorCode.DEADLINE_EXCEEDED, NovaErrorCode.SESSION_EXPIRED -> Unreachable
            NovaErrorCode.CAPABILITY_UNSUPPORTED, NovaErrorCode.METHOD_NOT_FOUND -> NotSupported
            NovaErrorCode.UNSUPPORTED_VERSION -> VersionUntested
            else -> Failed(e.message ?: e.code.name)
        }
    }
}

/** A provider result that carries a value or a typed [ProviderError]. */
sealed interface ProviderOutcome<out T> {
    data class Ok<T>(val value: T) : ProviderOutcome<T>
    data class Err(val error: ProviderError) : ProviderOutcome<Nothing>
}
