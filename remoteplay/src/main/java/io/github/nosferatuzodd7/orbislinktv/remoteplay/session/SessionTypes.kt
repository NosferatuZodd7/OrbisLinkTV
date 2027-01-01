// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

import android.view.Surface
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerState

/** chiaki's resolution presets (`ChiakiVideoResolutionPreset`, values fixed) with its default bitrates (session.c). */
enum class Resolution(val chiakiPreset: Int, val width: Int, val height: Int, val defaultBitrateKbps: Int) {
    P360(1, 640, 360, 2000),
    P540(2, 960, 540, 6000),
    P720(3, 1280, 720, 10000),
    P1080(4, 1920, 1080, 15000),
}

/** `ChiakiCodec`. HEVC only when the TV has a hardware decoder for it ([StreamSettings.resolve]); a PS4 only sends H.264. */
enum class VideoCodec(val chiakiValue: Int, val mime: String) {
    H264(0, "video/avc"),
    H265(1, "video/hevc"),
}

/** What the user chose for the stream (Settings, persisted by the app). */
data class StreamSettings(
    val resolution: Resolution = Resolution.P720,
    /** 30 or 60 (`ChiakiVideoFPSPreset`). */
    val fps: Int = 60,
    /** null: the preset's bitrate. */
    val bitrateKbps: Int? = null,
    val codec: VideoCodec = VideoCodec.H264,
) {
    init {
        require(fps == 30 || fps == 60) { "chiaki only has 30 and 60 fps presets" }
        require(bitrateKbps == null || bitrateKbps in MIN_BITRATE_KBPS..MAX_BITRATE_KBPS) { "bitrate out of range" }
    }

    val effectiveBitrateKbps get() = bitrateKbps ?: resolution.defaultBitrateKbps

    /** What is actually requested: H.264 for a PS4, or when this TV's hardware cannot decode HEVC. */
    fun resolve(isPs5: Boolean, hevcDecoder: Boolean) =
        if (codec == VideoCodec.H265 && (!isPs5 || !hevcDecoder)) copy(codec = VideoCodec.H264) else this

    companion object {
        const val MIN_BITRATE_KBPS = 1000
        const val MAX_BITRATE_KBPS = 50000
    }
}

data class SessionRequest(val console: Console, val settings: StreamSettings)

/**
 * Why a session could not start or did not survive; the app shows a translated text for each. [retryable] errors are
 * retried only after a stream was established (reconnect); a session that never connected fails at once.
 */
enum class SessionError(val retryable: Boolean) {
    /** No stored registration for that console. */
    NotRegistered(false),

    /** The encrypted credential store cannot be read right now. */
    CredentialsUnavailable(false),

    /** The console answered and refused the session, for a reason that no other error here names. */
    SessionRefused(false),

    /** The console no longer knows this TV: only registering it again helps. */
    RegistrationUnknown(false),

    /** Remote Play is switched off in the console's settings. */
    RemotePlayOff(false),

    /**
     * Remote Play is in use. While reconnecting, or right after our own session on that console ended, it is retried all
     * the same (SessionCoordinator.retryable, ownSessionClosing).
     */
    InUse(false),
    ConsoleCrashed(false),
    VersionMismatch(false),

    /** The console asks for its sign-in passcode and no (correct) one is available: the user was asked and gave up. */
    LoginPinRequired(false),

    /** Nothing answered on the session ports (console off, asleep, or another network), or it closed them without a word. */
    Unreachable(true),
    ConnectTimeout(true),
    ConnectionLost(true),

    /** The video decoder could not start on this TV, or died twice in a short time. */
    DecoderUnavailable(false),

    /** The native library failed: missing for this ABI, or an unexpected chiaki error. */
    Internal(false),
}

/** chiaki's `ChiakiQuitReason` (session.h), in order: the values must not change. */
enum class QuitReason {
    None, Stopped, SessionRequestUnknown, SessionRequestConnectionRefused, SessionRequestInUse, SessionRequestCrash,
    SessionRequestVersionMismatch, CtrlUnknown, CtrlConnectFailed, CtrlConnectionRefused, StreamConnectionUnknown,
    StreamConnectionRemoteDisconnected, StreamConnectionRemoteShutdown, PsnRegistFailed;

    /**
     * The error behind this end of session; null for a clean end ([Stopped], [StreamConnectionRemoteShutdown]). chiaki has
     * one reason for a silence and for most refusals: only a refusal has the console's [code].
     */
    fun error(code: Int): SessionError? = when (this) {
        Stopped, StreamConnectionRemoteShutdown -> null
        SessionRequestUnknown -> when (code.toLong() and 0xffffffffL) {
            0L -> SessionError.Unreachable
            0x80108b12L -> SessionError.RemotePlayOff
            0x80108b26L, 0x80108b02L, 0x80108b09L -> SessionError.RegistrationUnknown
            else -> SessionError.SessionRefused
        }
        PsnRegistFailed -> SessionError.SessionRefused
        SessionRequestConnectionRefused, CtrlConnectFailed, CtrlConnectionRefused -> SessionError.Unreachable
        SessionRequestInUse -> SessionError.InUse
        SessionRequestCrash -> SessionError.ConsoleCrashed
        SessionRequestVersionMismatch -> SessionError.VersionMismatch
        None, CtrlUnknown, StreamConnectionUnknown, StreamConnectionRemoteDisconnected -> SessionError.ConnectionLost
    }

    companion object {
        fun of(value: Int) = entries.getOrElse(value) { None }
    }
}

/** Why a session ended without an error. */
enum class EndReason { UserStopped, ConsoleShutDown, AppBackgrounded, RestMode }

sealed interface SessionState {
    data object Idle : SessionState

    /** [waiting]: for the console to wake first; nothing was opened yet. */
    data class Connecting(val console: Console, val waiting: Boolean = false) : SessionState

    data class Streaming(val console: Console) : SessionState

    /** The stream was lost; trying again ([attempt] from 1) after a backoff. */
    data class Reconnecting(val console: Console, val attempt: Int, val error: SessionError) : SessionState

    data class Stopping(val console: Console) : SessionState

    /** The console asked for its sign-in passcode and none (or a wrong one) was stored: the user types it (§login-pin). */
    data class AwaitingLoginPin(val console: Console, val retry: Boolean) : SessionState

    data class Disconnected(val console: Console, val reason: EndReason) : SessionState

    data class Failed(val console: Console, val error: SessionError) : SessionState

    /** No session running: a new one may start. */
    val isOver get() = this is Idle || this is Disconnected || this is Failed
}

/**
 * What the overlay shows. Every number is measured on this TV or reported by chiaki; null means chiaki does not expose
 * it (or has not measured it yet) and the UI says "unavailable" rather than inventing one.
 */
data class StreamStats(
    val width: Int,
    val height: Int,
    /** Decoded frames per second over the last second. */
    val fps: Double?,
    /** chiaki's measured video bitrate (`stream_connection.measured_bitrate`). */
    val bitrateMbps: Double?,
    /** chiaki's congestion control loss ratio, 0..1. */
    val packetLoss: Double?,
    /** Round trip measured once when the session started (senkusha), not live latency. */
    val connectRttMs: Double?,
    /** The console says it cannot show the current screen remotely (protected content). */
    val contentBlocked: Boolean = false,
)

/** What a running native session reports; [framesDecoded] counts since it started. */
data class RawStats(val framesDecoded: Long, val bitrateMbps: Double?, val packetLoss: Double?, val connectRttMs: Double?)

/** Events from a running session. Called on chiaki's threads. */
interface SessionEvents {
    fun onConnected()

    /** [code] is the one the console refused with (`RP-Application-Reason`), 0 when it refused nothing. */
    fun onQuit(reason: QuitReason, code: Int = 0)

    fun onRumble(left: Int, right: Int)

    /** The console wants its sign-in passcode; [incorrect] when a passcode just sent was rejected. */
    fun onLoginPinRequested(incorrect: Boolean)

    fun onContentBlocked(blocked: Boolean)

    /** MediaCodec could not start on this TV, or died while it decoded this stream. */
    fun onDecoderFailed()
}

/** One running session. Thread-safe; [close] stops and frees it, blocking until chiaki's threads are gone. */
interface BackendSession {
    fun setSurface(surface: Surface?)

    fun setControllerState(state: ControllerState)

    fun stats(): RawStats

    fun setMuted(muted: Boolean)

    /**
     * Sends this TV's microphone to the console (on) or stops recording it (off). Called only while streaming; does
     * nothing when the TV cannot record.
     */
    fun setMicrophone(on: Boolean)

    /** Asks the console to enter rest mode; false when it could not be asked. */
    fun gotoBed(): Boolean

    /** The console's stored login passcode to try first, or null when none is stored; a fresh array the caller wipes. */
    fun storedPasscode(): CharArray?

    /** Answers chiaki's login-PIN request with [pin] (ASCII digits). The backend wipes its own copies. */
    fun submitLoginPin(pin: CharArray)

    fun close()
}

/** Thrown by [RemotePlaySessionBackend.open] when a session cannot even start. */
class SessionStartException(val error: SessionError, cause: Throwable? = null) : Exception(error.name, cause)

/** Starts sessions: chiaki in the app, a fake in tests. */
interface RemotePlaySessionBackend {
    /** Blocking: loads the console's registration, sets up decoders and starts chiaki. Throws [SessionStartException]. */
    fun open(request: SessionRequest, events: SessionEvents): BackendSession

    /** Whether this TV has a hardware HEVC decoder (MediaCodecList). */
    fun hevcDecoderAvailable(): Boolean
}
