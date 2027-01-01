// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

import android.os.SystemClock
import android.view.Surface
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/** Every bound of the state machine, in milliseconds. */
data class SessionTimeouts(
    /** CONNECTING and each RECONNECTING attempt: until chiaki reports the session connected. */
    val connectMs: Long = 20_000,
    /** STREAMING: no decoded frame for this long counts as a lost stream. */
    val stallMs: Long = 15_000,
    /** STOPPING: chiaki's threads are waited for this long, then abandoned. */
    val stopMs: Long = 5_000,
    val backoffBaseMs: Long = 1_000,
    val backoffMaxMs: Long = 16_000,
    /** ±fraction of each backoff, so TVs that lost the same console do not all come back at once. */
    val backoffJitter: Double = 0.2,
    val maxReconnectAttempts: Int = 5,
    /** A new decoder whose picture has run this long is a good one: when it dies in its turn, it is made again too. */
    val decoderProvenMs: Long = 60_000,
    /** After a session that the console had let in ends, "in use" from that console counts as that session still closing this long. */
    val ownSessionGraceMs: Long = 40_000,
    /** How often stats are read (and the stall watchdog runs). */
    val statsIntervalMs: Long = 1_000,
)

/**
 * The Remote Play session state machine: IDLE → CONNECTING → STREAMING ⇄ RECONNECTING, ending in DISCONNECTED or
 * FAILED through STOPPING. Discovery and registration happen before, in [io.github.nosferatuzodd7.orbislinktv
 * .remoteplay.RemotePlayRepository]. One session at a time. Every transition runs on one coroutine, fed by a channel
 * (public calls and chiaki's callbacks alike), so no two transitions ever race; each opened session has a generation
 * and late events from an older one are dropped.
 *
 * Bounded: CONNECTING (once what [start] waits for is over) and each reconnect attempt by [SessionTimeouts.connectMs],
 * STREAMING by the stall watchdog, RECONNECTING by [SessionTimeouts.maxReconnectAttempts] with exponential backoff and
 * jitter (counted from zero again only once a picture has run, not at each connect), STOPPING by
 * [SessionTimeouts.stopMs]. A decoder that dies has one more session, with a new decoder; when that one dies too before
 * it has run for [SessionTimeouts.decoderProvenMs], the session fails. IDLE, DISCONNECTED and FAILED are at rest. Refusals (credentials, version) are never
 * retried; "in use" only while reconnecting, see [retryable], or while our own last session is still closing, see
 * [ownSessionClosing].
 */
class SessionCoordinator(
    private val backend: RemotePlaySessionBackend,
    private val scope: CoroutineScope,
    /** For the blocking native calls. */
    private val blocking: CoroutineDispatcher = Dispatchers.IO,
    private val timeouts: SessionTimeouts = SessionTimeouts(),
    private val random: Random = Random.Default,
    /** Monotonic milliseconds, for [SessionTimeouts.ownSessionGraceMs]. */
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.Idle)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _stats = MutableStateFlow<StreamStats?>(null)

    /** Live numbers while streaming; null otherwise. */
    val stats: StateFlow<StreamStats?> = _stats.asStateFlow()

    private val _muted = MutableStateFlow(false)

    /** Whether the console's audio is muted on this TV; kept across reconnects and sessions. */
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

    private val _microphone = MutableStateFlow(false)

    /**
     * Whether this TV's microphone goes to the console: off until the app turns it on (Settings, with RECORD_AUDIO
     * granted). It is recorded only while STREAMING; every other state has no session or closes it.
     */
    val microphone: StateFlow<Boolean> = _microphone.asStateFlow()

    /** Rumble from the console (low, high), on chiaki's thread. */
    @Volatile var onRumble: ((Int, Int) -> Unit)? = null

    private val events = Channel<Event>(Channel.UNLIMITED)
    private val lock = Any()
    private var session: BackendSession? = null // guarded by lock
    private var surface: Surface? = null // guarded by lock
    private var pad: ControllerState? = null // guarded by lock; the last input since start(), which a new session begins with
    @Volatile private var generation = 0
    private var request: SessionRequest? = null

    /** Whether [start] waited for the console to wake, and it did: it refuses, or does not answer, for some seconds more. */
    private var justWoken = false
    private var attempt = 0

    /** Whether this session is there because the last one's decoder died, and has not run for [SessionTimeouts.decoderProvenMs] yet. */
    private var decoderOnTrial = false
    private var timer: Job? = null
    private var watchdog: Job? = null
    @Volatile private var contentBlocked = false

    /** A protected picture the console said is over, or of a session that is: the surface goes on holding it until a new one runs. */
    @Volatile private var protectedLeft = false

    /** Whether the picture on the surface is one the console said cannot be shown; told at once, before any [stats]. */
    val pictureProtected: Boolean get() = contentBlocked || protectedLeft

    /** When [pictureProtected] last ended, by the coordinator's clock (elapsedRealtime); null when it never did. */
    @Volatile var lastProtectedAt: Long? = null
        private set

    /** Whether a stream was established since the last [start]. */
    private var connected = false

    /** Whether the console may have let the open session in: from when it opens, as only a refusal or a silence says no. */
    private var letIn = false

    /** The last end of a session that the console may have let in: whose, when by [clock], and whether it may be [silent] while it closes it. */
    private data class OwnEnd(val consoleId: String, val at: Long, val silent: Boolean)
    private var ownEnd: OwnEnd? = null

    /** Which login passcode this session has tried, so a rejection is answered once and never loops (§login-pin). */
    private enum class PinAttempt { None, Stored, User }
    private var pinAttempt = PinAttempt.None

    init {
        scope.launch { for (event in events) handle(event) }
    }

    /** Starts a session unless one is running; false when one is. It connects once [after] is over, to the console it gives: one just woken. None, and it fails as unreachable. */
    fun start(console: Console, settings: StreamSettings, after: Deferred<Console?>? = null): Boolean {
        if (!_state.value.isOver) return false
        // Claimed here, synchronously, so a second start() before the loop runs is refused too.
        _state.value = SessionState.Connecting(console, waiting = after != null)
        synchronized(lock) { pad = null }
        events.trySend(Event.Start(SessionRequest(console, settings), after))
        return true
    }

    /** Ends the session (user, app in background, TV asleep). Safe in any state. */
    fun stop(reason: EndReason = EndReason.UserStopped) {
        events.trySend(Event.Stop(reason))
    }

    /**
     * Puts the console in rest mode, then ends the session. Only while streaming; false (and the session keeps
     * running) when the console could not be asked.
     */
    fun gotoBed(): Boolean {
        if (_state.value !is SessionState.Streaming) return false
        if (synchronized(lock) { session?.gotoBed() } != true) return false
        stop(EndReason.RestMode)
        return true
    }

    /** The video surface, or null when it is destroyed: the decoder lets go of it before this returns. */
    fun setSurface(surface: Surface?) = synchronized(lock) {
        this.surface = surface
        session?.setSurface(surface)
    }

    fun setMuted(muted: Boolean) = synchronized(lock) {
        _muted.value = muted
        session?.setMuted(muted)
    }

    /** At once while streaming, and for every stream from now on. */
    fun setMicrophone(on: Boolean) = synchronized(lock) {
        if (_microphone.value == on) return@synchronized
        _microphone.value = on
        if (_state.value is SessionState.Streaming) session?.setMicrophone(on)
    }

    /** Input for the console; ignored when nothing is streaming, but for what is held when the stream comes back. */
    fun setControllerState(state: ControllerState) = synchronized(lock) {
        pad = state
        session?.setControllerState(state)
    }

    fun hevcDecoderAvailable() = backend.hevcDecoderAvailable()

    /** Frames rendered on the surface since this session opened; 0 with none (or no session). Takes the session's lock. */
    fun framesShown(): Long = synchronized(lock) { session?.stats()?.framesDecoded } ?: 0

    /**
     * The user typed a login passcode (only meaningful while [SessionState.AwaitingLoginPin]); [pin] is wiped here. It is
     * sent to the console and never saved (REGISTRATION_TRANSFER.md §8.3).
     */
    fun submitLoginPin(pin: CharArray) {
        events.trySend(Event.SubmitPin(generation, pin))
    }

    /** The user backed out of the login-passcode prompt: end the session. */
    fun cancelLoginPin() = stop()

    private sealed interface Event {
        data class Start(val request: SessionRequest, val after: Deferred<Console?>?) : Event
        data class Stop(val reason: EndReason) : Event
        data class Connected(val generation: Int) : Event
        data class Quit(val generation: Int, val reason: QuitReason, val code: Int) : Event
        data class LoginPin(val generation: Int, val incorrect: Boolean) : Event
        data class SubmitPin(val generation: Int, val pin: CharArray) : Event
        data class DecoderFailed(val generation: Int) : Event
        data class ConnectTimeout(val generation: Int) : Event
        data class Stalled(val generation: Int) : Event
        data class PictureRuns(val generation: Int, val forMs: Long) : Event
        data class Open(val generation: Int, val console: Console? = null) : Event
        data class Gone(val generation: Int) : Event
    }

    private suspend fun handle(event: Event) {
        when (event) {
            is Event.Start -> {
                request = event.request
                attempt = 0
                justWoken = false
                decoderOnTrial = false
                if (event.after == null) return open()
                val gen = ++generation
                timer = scope.launch {
                    event.after.join()
                    val console = if (event.after.isCancelled) event.request.console else event.after.await()
                    events.send(if (console != null) Event.Open(gen, console) else Event.Gone(gen))
                }
            }
            is Event.Stop -> stopSession(event.reason)
            is Event.Connected -> if (event.generation == generation) onConnected()
            is Event.Quit -> if (event.generation == generation) onQuit(event.reason, event.code)
            is Event.LoginPin -> if (event.generation == generation) onLoginPin(event.incorrect) else Unit
            is Event.SubmitPin -> onPinSubmitted(event)
            is Event.DecoderFailed -> if (event.generation == generation) {
                val again = !decoderOnTrial
                decoderOnTrial = true
                lost(SessionError.DecoderUnavailable, again)
            }
            is Event.ConnectTimeout -> if (event.generation == generation) lost(SessionError.ConnectTimeout)
            is Event.Stalled -> if (event.generation == generation) lost(SessionError.ConnectionLost)
            is Event.PictureRuns -> if (event.generation == generation) {
                attempt = 0
                if (event.forMs >= timeouts.decoderProvenMs) decoderOnTrial = false
            }
            is Event.Gone -> if (event.generation == generation) fail(SessionError.Unreachable)
            is Event.Open -> if (event.generation == generation) {
                event.console?.let {
                    request = request?.copy(console = it)
                    justWoken = it.state == ConsoleState.Ready
                }
                open()
            }
        }
    }

    private suspend fun open() {
        val request = request ?: return
        pinAttempt = PinAttempt.None // each opened session answers login-PIN requests from scratch
        val gen = ++generation
        protectedLeft = pictureProtected // the last one may have told it while it closed
        contentBlocked = false
        _state.value = if (attempt == 0) SessionState.Connecting(request.console) else
            (_state.value as? SessionState.Reconnecting ?: SessionState.Reconnecting(request.console, attempt, SessionError.ConnectionLost))
        val opened = try {
            withContext(blocking) { backend.open(request, Listener(gen)) }
        } catch (e: SessionStartException) {
            return lost(e.error) // fails at once unless the error is retryable here
        } catch (e: RuntimeException) {
            return finish(SessionState.Failed(request.console, SessionError.Internal))
        } catch (e: LinkageError) { // libchiakijni.so missing for this ABI
            return finish(SessionState.Failed(request.console, SessionError.Internal))
        }
        if (gen != generation) { // stopped while opening
            withContext(blocking) { opened.close() }
            return
        }
        letIn = true
        synchronized(lock) {
            session = opened
            opened.setSurface(surface)
            opened.setMuted(_muted.value)
            pad?.let(opened::setControllerState)
        }
        armConnectTimer(gen)
    }

    /** CONNECTING is bounded by [SessionTimeouts.connectMs]; paused while the user types a login passcode, then re-armed. */
    private fun armConnectTimer(gen: Int) {
        timer = scope.launch {
            delay(timeouts.connectMs)
            events.send(Event.ConnectTimeout(gen))
        }
    }

    /**
     * The console wants its sign-in passcode. The stored one is tried first (once); after that, or when none is stored,
     * the user is asked. A passcode the user typed and the console rejected is not retried: the session fails rather
     * than loop (§login-pin). The connect timer is paused while the user is asked so typing cannot time the session out.
     */
    private suspend fun onLoginPin(incorrect: Boolean) {
        val console = request?.console ?: return
        if (incorrect && pinAttempt == PinAttempt.User) return fail(SessionError.LoginPinRequired)
        val stored = if (!incorrect && pinAttempt == PinAttempt.None) synchronized(lock) { session?.storedPasscode() } else null
        timer?.cancel()
        if (stored != null) {
            pinAttempt = PinAttempt.Stored
            synchronized(lock) { session?.submitLoginPin(stored) }
            stored.fill('\u0000')
            armConnectTimer(generation)
        } else {
            _state.value = SessionState.AwaitingLoginPin(console, retry = incorrect)
        }
    }

    private fun onPinSubmitted(event: Event.SubmitPin) {
        val console = request?.console
        if (event.generation != generation || _state.value !is SessionState.AwaitingLoginPin || console == null) {
            return event.pin.fill('\u0000') // stale or unexpected: drop it, never keep the user's digits around
        }
        pinAttempt = PinAttempt.User
        synchronized(lock) { session?.submitLoginPin(event.pin) }
        event.pin.fill('\u0000')
        _state.value = SessionState.Connecting(console)
        armConnectTimer(generation)
    }

    private fun onConnected() {
        val console = request?.console ?: return
        if (_state.value !is SessionState.Connecting && _state.value !is SessionState.Reconnecting) return
        timer?.cancel()
        connected = true
        synchronized(lock) {
            // Mic first: whoever sees Streaming also sees the mic already on.
            if (_microphone.value) session?.setMicrophone(true)
            _state.value = SessionState.Streaming(console)
        }
        startWatchdog(generation)
    }

    private suspend fun onQuit(reason: QuitReason, code: Int) {
        if (reason in QuitReason.SessionRequestUnknown..QuitReason.SessionRequestVersionMismatch) letIn = false
        val error = reason.error(code)
        when {
            error != null -> lost(error)
            reason == QuitReason.StreamConnectionRemoteShutdown -> close(SessionState.Disconnected(request!!.console, EndReason.ConsoleShutDown))
            else -> close(SessionState.Disconnected(request!!.console, EndReason.UserStopped))
        }
    }

    /**
     * The session ended with [error]. Retried with backoff only if a stream had been established (whatever the state
     * now: a passcode may be asked for while reconnecting) and the error allows it, or before one if
     * [ownSessionClosing] or, for what a console still starting says, [justWoken], or for a [newDecoder]; otherwise FAILED.
     */
    private suspend fun lost(error: SessionError, newDecoder: Boolean = false) {
        val console = request?.console ?: return
        releaseSession()
        val retry = newDecoder || if (connected) retryable(error) else ownSessionClosing(error) || justWoken && (error == SessionError.Unreachable || error == SessionError.SessionRefused)
        if (!retry || attempt >= timeouts.maxReconnectAttempts) {
            return finish(SessionState.Failed(console, error))
        }
        attempt++
        val gen = ++generation
        _state.value = SessionState.Reconnecting(console, attempt, error)
        timer = scope.launch {
            delay(backoffMs(attempt))
            events.send(Event.Open(gen))
        }
    }

    /**
     * "In use" while reconnecting is almost always our own dropped session, which the console has not let go of yet: it
     * is retried within the attempts left (and is the error if they run out). On a first connect it is final, unless
     * [ownSessionClosing].
     */
    private fun retryable(error: SessionError) =
        error.retryable || (error == SessionError.InUse && _state.value is SessionState.Reconnecting)

    /**
     * "In use" before connecting, from the console that had let in the session we ended under
     * [SessionTimeouts.ownSessionGraceMs] ago, streamed or not (a passcode, a stop, a timeout): the console takes a few
     * seconds to close it after our Disconnect, more when it was not told, so it is
     * retried like a reconnect (attempts and backoff) until the window is over. So is no answer after a session that had
     * streamed: a console may close the connection without a word meanwhile. Any other error, another console, or no
     * recent session of ours: another device really is using Remote Play, and it fails at once.
     */
    private fun ownSessionClosing(error: SessionError): Boolean {
        val end = ownEnd ?: return false
        return (error == SessionError.InUse || error == SessionError.Unreachable && end.silent) &&
            request?.console?.id == end.consoleId && clock() - end.at < timeouts.ownSessionGraceMs
    }

    private suspend fun fail(error: SessionError) {
        releaseSession()
        finish(SessionState.Failed(request?.console ?: return, error))
    }

    private suspend fun stopSession(reason: EndReason) {
        val console = request?.console
        if (_state.value.isOver || console == null) return
        _state.value = SessionState.Stopping(console)
        close(SessionState.Disconnected(console, reason))
    }

    private suspend fun close(end: SessionState.Disconnected) {
        releaseSession()
        // On its way to rest: it is silent for that.
        if (end.reason == EndReason.RestMode || end.reason == EndReason.ConsoleShutDown) ownEnd = ownEnd?.copy(silent = false)
        finish(end)
    }

    private fun finish(end: SessionState) {
        generation++ // anything still in flight for the old session is now stale
        timer?.cancel()
        connected = false
        _state.value = end
    }

    /** Stops timers and the native session; bounded by [SessionTimeouts.stopMs] (a hung join is abandoned, not waited). */
    private suspend fun releaseSession() {
        timer?.cancel()
        watchdog?.cancel()
        _stats.value = null
        val closing = synchronized(lock) { session.also { session = null } } ?: return
        closing.setControllerState(ControllerState.IDLE) // nothing stays pressed on the console
        val job = scope.async(blocking) { closing.close() }
        withTimeoutOrNull(timeouts.stopMs) { job.await() }
        if (letIn) ownEnd = request?.console?.id?.let { id ->
            // One that never streamed leaves the console as it was: still closing the one before, maybe.
            val closingStill = ownEnd?.let { it.silent && it.consoleId == id && clock() - it.at < timeouts.ownSessionGraceMs } == true
            OwnEnd(id, clock(), silent = connected || closingStill)
        }
        onRumble?.invoke(0, 0) // the console's own stop can no longer come
    }

    internal fun backoffMs(attempt: Int): Long {
        val base = min(timeouts.backoffMaxMs.toDouble(), timeouts.backoffBaseMs * 2.0.pow(attempt - 1))
        val jitter = 1 + timeouts.backoffJitter * (random.nextDouble() * 2 - 1)
        return (base * jitter).toLong()
    }

    private fun startWatchdog(gen: Int) {
        val settings = request?.settings ?: return
        watchdog = scope.launch {
            var lastFrames = -1L
            var stalledMs = 0L
            var ranMs = 0L
            var protectedAtLastRead = lastProtectedAt
            while (true) {
                delay(timeouts.statsIntervalMs)
                val protectedAt = lastProtectedAt
                val raw = synchronized(lock) { session?.stats() } ?: return@launch
                val fps = if (lastFrames < 0) null else (raw.framesDecoded - lastFrames) * 1000.0 / timeouts.statsIntervalMs
                stalledMs = if (raw.framesDecoded == lastFrames) stalledMs + timeouts.statsIntervalMs else 0
                if (fps != null && fps > 0) { // between two reads: one frame alone is not a picture
                    ranMs += timeouts.statsIntervalMs
                    events.send(Event.PictureRuns(gen, ranMs))
                    // Over since the last read, they may be of the protected screen still.
                    if (protectedLeft && lastProtectedAt == protectedAtLastRead) {
                        lastProtectedAt = clock()
                        protectedLeft = false
                    }
                }
                protectedAtLastRead = protectedAt
                lastFrames = raw.framesDecoded
                _stats.update { // reads the flag again when onContentBlocked changed it meanwhile
                    StreamStats(
                        settings.resolution.width, settings.resolution.height, fps,
                        raw.bitrateMbps, raw.packetLoss, raw.connectRttMs, contentBlocked,
                    )
                }
                if (stalledMs >= timeouts.stallMs) {
                    events.send(Event.Stalled(gen))
                    return@launch
                }
            }
        }
    }

    private inner class Listener(private val gen: Int) : SessionEvents {
        override fun onConnected() {
            events.trySend(Event.Connected(gen))
        }

        override fun onQuit(reason: QuitReason, code: Int) {
            events.trySend(Event.Quit(gen, reason, code))
        }

        override fun onRumble(left: Int, right: Int) {
            if (gen == generation) onRumble?.invoke(left, right)
        }

        override fun onLoginPinRequested(incorrect: Boolean) {
            events.trySend(Event.LoginPin(gen, incorrect))
        }

        override fun onDecoderFailed() {
            events.trySend(Event.DecoderFailed(gen))
        }

        override fun onContentBlocked(blocked: Boolean) {
            if (gen != generation) return
            if (contentBlocked && !blocked) {
                lastProtectedAt = clock()
                protectedLeft = true // nothing new is drawn yet
            }
            contentBlocked = blocked
            _stats.update { it?.copy(contentBlocked = blocked) } // at once: the screen may be about to keep the picture
        }
    }
}
