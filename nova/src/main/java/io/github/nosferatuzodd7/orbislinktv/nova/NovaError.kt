package io.github.nosferatuzodd7.orbislinktv.nova

/**
 * Error codes. The first block are the stable NOVA wire codes (PROTOCOL.md §3); the client-local ones below are
 * produced by this client and never sent on the wire. Unknown or minor-newer wire codes map to [UNKNOWN] (§9,
 * forward compatible).
 */
enum class NovaErrorCode {
    INVALID_REQUEST,
    UNSUPPORTED_VERSION,
    METHOD_NOT_FOUND,
    UNAUTHENTICATED,
    PERMISSION_DENIED,
    CAPABILITY_UNSUPPORTED,
    CAPABILITY_UNAVAILABLE,
    NOT_FOUND,
    CONFLICT,
    RATE_LIMITED,
    PAYLOAD_TOO_LARGE,
    DEADLINE_EXCEEDED,
    BACKEND_ERROR,
    INTERNAL,
    REPLAY_DETECTED,
    SESSION_EXPIRED,

    // Client-local, never on the wire.
    TRANSPORT_ERROR,
    PROTOCOL_ERROR,
    UNKNOWN;

    companion object {
        fun fromWire(code: String): NovaErrorCode = entries.firstOrNull { it.name == code } ?: UNKNOWN
    }
}

/**
 * The single exception type the client throws. [retryAfterMs] is set for [NovaErrorCode.RATE_LIMITED]
 * (from `error.details.retry_after_ms`) and for a full Bridge ([NovaErrorCode.TRANSPORT_ERROR] from an HTTP 503 with
 * `Retry-After`, PROTOCOL.md §1), an hour at most whatever the console says. Never carries secrets.
 */
class NovaException(
    val code: NovaErrorCode,
    message: String,
    val retryable: Boolean = false,
    val retryAfterMs: Long? = null,
    cause: Throwable? = null,
) : Exception("$code: $message", cause) {
    internal companion object {
        const val MAX_RETRY_AFTER_MS = 3_600_000L
    }
}
