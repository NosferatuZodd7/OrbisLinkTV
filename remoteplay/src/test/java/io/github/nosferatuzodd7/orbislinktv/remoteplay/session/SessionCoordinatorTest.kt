// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

import android.view.Surface
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

val TestConsole = Console("A1B2C3D4E5F6", "Test PS5", "192.0.2.20", ConsoleState.Ready, isPs5 = true, systemVersion = "09000000")

class FakeSession(val events: SessionEvents) : BackendSession {
    var closed = false
    var frames = 0L
    val controller = mutableListOf<ControllerState>()
    var surfaceCalls = 0
    var gotoBedCalls = 0
    var gotoBedAccepted = true
    val muted = mutableListOf<Boolean>()
    /** Each microphone change the coordinator made: true starts recording on a real backend. */
    val microphone = mutableListOf<Boolean>()

    /** The passcode this console has stored (null = none); the coordinator reads it to answer a login-PIN request. */
    var storedPin: String? = null
    /** Each answer the coordinator sent to the console. */
    val submittedPins = mutableListOf<String>()
    /** What the console still says while the session closes. */
    var onClose: () -> Unit = {}

    override fun storedPasscode(): CharArray? = storedPin?.toCharArray()

    override fun submitLoginPin(pin: CharArray) {
        submittedPins += String(pin)
    }

    override fun setMuted(muted: Boolean) {
        this.muted += muted
    }

    override fun setMicrophone(on: Boolean) {
        microphone += on
    }

    override fun setSurface(surface: Surface?) {
        surfaceCalls++
    }

    override fun setControllerState(state: ControllerState) {
        controller += state
    }

    override fun stats() = RawStats(frames, bitrateMbps = 9.5, packetLoss = 0.01, connectRttMs = null)

    override fun gotoBed(): Boolean {
        gotoBedCalls++
        return gotoBedAccepted
    }

    override fun close() {
        onClose()
        closed = true
    }
}

/** Each [open] returns a new [FakeSession]; [failOpen] makes the next ones throw. */
class FakeBackend : RemotePlaySessionBackend {
    val sessions = mutableListOf<FakeSession>()
    val requests = mutableListOf<SessionRequest>()
    var failOpen: SessionError? = null
    var hevc = false

    val last get() = sessions.last()

    override fun open(request: SessionRequest, events: SessionEvents): BackendSession {
        requests += request
        failOpen?.let { throw SessionStartException(it) }
        return FakeSession(events).also { sessions += it }
    }

    override fun hevcDecoderAvailable() = hevc
}

@OptIn(ExperimentalCoroutinesApi::class)
class SessionCoordinatorTest {
    private val timeouts = SessionTimeouts(
        connectMs = 10_000, stallMs = 5_000, stopMs = 2_000, backoffBaseMs = 1_000, backoffMaxMs = 8_000,
        backoffJitter = 0.2, maxReconnectAttempts = 3, statsIntervalMs = 1_000, ownSessionGraceMs = 5_000,
    )

    private fun TestScope.coordinator(backend: FakeBackend, random: Random = Random(1), t: SessionTimeouts = timeouts) =
        SessionCoordinator(backend, backgroundScope, StandardTestDispatcher(testScheduler), t, random) { testScheduler.currentTime }

    private fun TestScope.streaming(backend: FakeBackend, t: SessionTimeouts = timeouts): SessionCoordinator {
        val c = coordinator(backend, t = t)
        assertTrue(c.start(TestConsole, StreamSettings()))
        runCurrent()
        backend.last.events.onConnected()
        runCurrent()
        assertEquals(SessionState.Streaming(TestConsole), c.state.value)
        return c
    }

    @Test
    fun idleConnectingStreamingThenUserStop() = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        assertEquals(SessionState.Idle, c.state.value)
        assertTrue(c.start(TestConsole, StreamSettings()))
        assertEquals(SessionState.Connecting(TestConsole), c.state.value)
        runCurrent()
        assertEquals(1, backend.sessions.size)
        backend.last.events.onConnected()
        runCurrent()
        assertEquals(SessionState.Streaming(TestConsole), c.state.value)

        c.stop()
        runCurrent()
        assertEquals(SessionState.Disconnected(TestConsole, EndReason.UserStopped), c.state.value)
        assertTrue(backend.last.closed)
        assertEquals(ControllerState.IDLE, backend.last.controller.last()) // released before closing
    }

    // A console just woken: its wait has a time of its own, longer than a connection's.
    @Test
    fun aSessionConnectsOnceWhatItWaitsForIsOverAndNotAfterAStop() = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        for (stopped in listOf(false, true)) {
            val after = CompletableDeferred<Console?>()
            assertTrue(c.start(TestConsole, StreamSettings(), after))
            advanceTimeBy(60_000)
            assertEquals(SessionState.Connecting(TestConsole, waiting = true), c.state.value)
            assertTrue(backend.sessions.isEmpty())
            if (stopped) c.stop()
            runCurrent()
            after.complete(TestConsole)
            runCurrent()
            if (stopped) break
            assertEquals(SessionState.Connecting(TestConsole), c.state.value)
            backend.last.events.onConnected()
            runCurrent()
            assertEquals(SessionState.Streaming(TestConsole), c.state.value)
            c.stop()
            runCurrent()
            backend.sessions.clear()
        }
        assertTrue(backend.sessions.isEmpty())
        assertEquals(SessionState.Disconnected(TestConsole, EndReason.UserStopped), c.state.value)
    }

    // Another console has its address, and it was not found elsewhere.
    @Test
    fun aSessionWhoseWaitFindsNoConsoleOpensNothing() = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        assertTrue(c.start(TestConsole, StreamSettings(), CompletableDeferred<Console?>().apply { complete(null) }))
        runCurrent()
        assertTrue(backend.sessions.isEmpty())
        assertEquals(SessionState.Failed(TestConsole, SessionError.Unreachable), c.state.value)
    }

    // The router may have given it another address as it started.
    @Test
    fun aSessionConnectsToTheConsoleAsItsWaitFoundIt() = runTest {
        val moved = TestConsole.copy(address = "192.0.2.71")
        for ((after, console) in listOf(CompletableDeferred<Console?>(moved) to moved, CompletableDeferred<Console?>().apply { cancel() } to TestConsole)) {
            val backend = FakeBackend()
            val c = coordinator(backend)
            assertTrue(c.start(TestConsole, StreamSettings(), after))
            runCurrent()
            assertEquals(console, backend.requests.single().console)
            backend.last.events.onConnected()
            runCurrent()
            assertEquals(SessionState.Streaming(console), c.state.value)
        }
    }

    // It says that it is ready some seconds before it takes a session: the first ones are refused, or closed.
    @Test
    fun aConsoleJustWokenIsAskedAgainWhenItRefusesAtFirst() = runTest {
        val noAnswer = { s: FakeSession -> s.events.onQuit(QuitReason.CtrlConnectFailed) }
        val refused = { s: FakeSession -> s.events.onQuit(QuitReason.SessionRequestUnknown, 0x80108bff.toInt()) }
        val backend = FakeBackend()
        val c = coordinator(backend)
        c.start(TestConsole, StreamSettings(), CompletableDeferred<Console?>(TestConsole))
        runCurrent()
        for ((i, early) in listOf(noAnswer, refused, noAnswer).withIndex()) {
            assertEquals(i + 1, backend.sessions.size)
            early(backend.last)
            runCurrent()
            assertEquals(i + 1, (c.state.value as SessionState.Reconnecting).attempt)
            advanceTimeBy(9_700) // past the longest jittered backoff, before the attempt's connect timeout
        }
        refused(backend.last)
        runCurrent()
        assertEquals(SessionState.Failed(TestConsole, SessionError.SessionRefused), c.state.value) // the tries are over
        c.start(TestConsole, StreamSettings()) // it was woken for the last one
        runCurrent()
        refused(backend.last)
        runCurrent()
        assertEquals(SessionState.Failed(TestConsole, SessionError.SessionRefused), c.state.value)
    }

    @Test
    fun aConsoleJustWokenIsNotAskedAgainForWhatWaitingDoesNotCure() = runTest {
        val asleep = TestConsole.copy(state = ConsoleState.Standby)
        for ((console, error) in listOf(TestConsole to SessionError.InUse, TestConsole to SessionError.RemotePlayOff, TestConsole to SessionError.RegistrationUnknown, asleep to SessionError.Unreachable)) {
            val backend = FakeBackend().apply { failOpen = error }
            val c = coordinator(backend)
            c.start(TestConsole, StreamSettings(), CompletableDeferred<Console?>(console))
            runCurrent()
            assertEquals(SessionState.Failed(console, error), c.state.value)
        }
    }

    // The launch from the billboard holds its cover until the first frame is on the surface.
    @Test
    fun framesShownCountsRenderedFrames() = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        assertEquals(0L, c.framesShown()) // no session
        c.start(TestConsole, StreamSettings())
        runCurrent()
        backend.last.frames = 3
        assertEquals(3L, c.framesShown())
        c.stop()
        runCurrent()
        assertEquals(0L, c.framesShown())
    }

    @Test
    fun restModeAsksTheConsoleThenStops() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        assertTrue(c.gotoBed())
        assertEquals(1, backend.last.gotoBedCalls)
        runCurrent()
        assertEquals(SessionState.Disconnected(TestConsole, EndReason.RestMode), c.state.value)
        assertTrue(backend.last.closed)
    }

    @Test
    fun restModeOnlyWhileStreamingAndAFailedRequestKeepsTheSession() = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        c.start(TestConsole, StreamSettings())
        runCurrent()
        assertFalse(c.gotoBed()) // still connecting: nothing to carry the request
        assertEquals(0, backend.last.gotoBedCalls)

        backend.last.events.onConnected()
        runCurrent()
        backend.last.gotoBedAccepted = false
        assertFalse(c.gotoBed())
        runCurrent()
        assertEquals(SessionState.Streaming(TestConsole), c.state.value)
        assertFalse(backend.last.closed)
    }

    @Test
    fun muteReachesTheSessionAndCarriesOverToTheNextOne() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        assertEquals(listOf(false), backend.last.muted) // applied when the session opens
        c.setMuted(true)
        assertEquals(listOf(false, true), backend.last.muted)
        c.stop()
        runCurrent()
        c.start(TestConsole, StreamSettings())
        runCurrent()
        assertEquals(listOf(true), backend.last.muted)
        assertTrue(c.muted.value)
    }

    @Test
    fun microphoneIsOffByDefaultAndNeverTurnedOn() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        assertFalse(c.microphone.value)
        c.setMicrophone(false)
        c.stop()
        runCurrent()
        assertEquals(emptyList<Boolean>(), backend.last.microphone)
    }

    @Test
    fun microphoneStartsOnlyOnceStreamingAndOnEachReconnect() = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        c.setMicrophone(true)
        c.start(TestConsole, StreamSettings())
        runCurrent()
        assertEquals(emptyList<Boolean>(), backend.last.microphone) // connecting: nothing recorded yet
        backend.last.events.onConnected()
        runCurrent()
        assertEquals(listOf(true), backend.last.microphone)

        backend.last.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected) // lost: closed, so recording stops
        runCurrent()
        assertTrue(backend.sessions[0].closed)
        advanceTimeBy(1_300)
        runCurrent()
        assertEquals(emptyList<Boolean>(), backend.last.microphone) // reconnecting
        backend.last.events.onConnected()
        runCurrent()
        assertEquals(listOf(true), backend.last.microphone)
    }

    @Test
    fun turningTheMicrophoneOffAndOnReachesTheRunningStream() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        c.setMicrophone(true)
        c.setMicrophone(true) // no change, nothing sent
        c.setMicrophone(false)
        assertEquals(listOf(true, false), backend.last.microphone)
        assertFalse(c.microphone.value)
    }

    @Test
    fun singleActiveSession() = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        assertTrue(c.start(TestConsole, StreamSettings()))
        assertFalse(c.start(TestConsole, StreamSettings()))
        runCurrent()
        assertEquals(1, backend.requests.size)
        c.stop()
        runCurrent()
        assertTrue(c.start(TestConsole, StreamSettings())) // after it ended, a new one may start
    }

    @Test
    fun connectTimeoutFailsWithoutRetry() = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        c.start(TestConsole, StreamSettings())
        runCurrent()
        advanceTimeBy(timeouts.connectMs - 1)
        runCurrent()
        assertEquals(SessionState.Connecting(TestConsole), c.state.value)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(SessionState.Failed(TestConsole, SessionError.ConnectTimeout), c.state.value)
        assertTrue(backend.last.closed)
        assertEquals(1, backend.sessions.size)
    }

    @Test
    fun refusalsDuringConnectFailWithTheirOwnError() = runTest {
        for ((reason, code, error) in listOf(
            Triple(QuitReason.SessionRequestInUse, 0x80108b10, SessionError.InUse),
            Triple(QuitReason.SessionRequestVersionMismatch, 0x80108b11, SessionError.VersionMismatch),
            Triple(QuitReason.SessionRequestCrash, 0x80108b15, SessionError.ConsoleCrashed),
            Triple(QuitReason.PsnRegistFailed, 0L, SessionError.SessionRefused),
            Triple(QuitReason.SessionRequestUnknown, 0x80108b12, SessionError.RemotePlayOff),
            Triple(QuitReason.SessionRequestUnknown, 0x80108b26, SessionError.RegistrationUnknown),
            Triple(QuitReason.SessionRequestUnknown, 0x80108b02, SessionError.RegistrationUnknown),
            Triple(QuitReason.SessionRequestUnknown, 0x80108b09, SessionError.RegistrationUnknown),
            Triple(QuitReason.SessionRequestUnknown, 0x80108bff, SessionError.SessionRefused),
            Triple(QuitReason.SessionRequestUnknown, 0x80108b03, SessionError.SessionRefused),
            Triple(QuitReason.SessionRequestUnknown, 0L, SessionError.Unreachable), // silence, or no network
            Triple(QuitReason.SessionRequestConnectionRefused, 0L, SessionError.Unreachable),
        )) {
            val backend = FakeBackend()
            val c = coordinator(backend)
            c.start(TestConsole, StreamSettings())
            runCurrent()
            backend.last.events.onQuit(reason, code.toInt())
            runCurrent()
            assertEquals(SessionState.Failed(TestConsole, error), c.state.value)
            assertTrue(backend.last.closed)
        }
    }

    @Test
    fun missingRegistrationFailsAtOnce() = runTest {
        val backend = FakeBackend().apply { failOpen = SessionError.NotRegistered }
        val c = coordinator(backend)
        c.start(TestConsole, StreamSettings())
        runCurrent()
        assertEquals(SessionState.Failed(TestConsole, SessionError.NotRegistered), c.state.value)
    }

    @Test
    fun loginPinUsesTheStoredPasscodeWithoutAsking() = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        c.start(TestConsole, StreamSettings())
        runCurrent()
        backend.last.storedPin = "4821"
        backend.last.events.onLoginPinRequested(incorrect = false)
        runCurrent()
        assertEquals(listOf("4821"), backend.last.submittedPins)
        assertEquals(SessionState.Connecting(TestConsole), c.state.value) // still connecting, user not asked
        backend.last.events.onConnected()
        runCurrent()
        assertEquals(SessionState.Streaming(TestConsole), c.state.value)
    }

    @Test
    fun loginPinWithNothingStoredAsksTheUserAndSendsWhatIsTyped() = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        c.start(TestConsole, StreamSettings())
        runCurrent()
        backend.last.events.onLoginPinRequested(incorrect = false) // no stored passcode
        runCurrent()
        assertEquals(SessionState.AwaitingLoginPin(TestConsole, retry = false), c.state.value)
        assertTrue(backend.last.submittedPins.isEmpty()) // nothing sent until the user answers

        c.submitLoginPin("1357".toCharArray())
        runCurrent()
        assertEquals(listOf("1357"), backend.last.submittedPins)
        assertEquals(SessionState.Connecting(TestConsole), c.state.value)
        backend.last.events.onConnected()
        runCurrent()
        // A typed passcode is only sent: BackendSession has no way to save one (REGISTRATION_TRANSFER.md §8.3).
        assertEquals(SessionState.Streaming(TestConsole), c.state.value)
    }

    @Test
    fun aRejectedStoredPasscodeAsksTheUserOnceThenGivesUp() = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        c.start(TestConsole, StreamSettings())
        runCurrent()
        backend.last.storedPin = "0000"
        backend.last.events.onLoginPinRequested(incorrect = false)
        runCurrent()
        assertEquals(listOf("0000"), backend.last.submittedPins)

        // The console rejects the stored passcode: the user is asked once.
        backend.last.events.onLoginPinRequested(incorrect = true)
        runCurrent()
        assertEquals(SessionState.AwaitingLoginPin(TestConsole, retry = true), c.state.value)
        c.submitLoginPin("1234".toCharArray())
        runCurrent()
        assertEquals(listOf("0000", "1234"), backend.last.submittedPins)

        // That one is rejected too: the session fails rather than loop.
        backend.last.events.onLoginPinRequested(incorrect = true)
        runCurrent()
        assertEquals(SessionState.Failed(TestConsole, SessionError.LoginPinRequired), c.state.value)
        assertTrue(backend.last.closed)
    }

    @Test
    fun theUserCanCancelTheLoginPinPromptAndTheSessionEnds() = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        c.start(TestConsole, StreamSettings())
        runCurrent()
        backend.last.events.onLoginPinRequested(incorrect = false)
        runCurrent()
        assertEquals(SessionState.AwaitingLoginPin(TestConsole, retry = false), c.state.value)
        c.cancelLoginPin()
        runCurrent()
        assertEquals(SessionState.Disconnected(TestConsole, EndReason.UserStopped), c.state.value)
        assertTrue(backend.last.closed)
    }

    @Test
    fun awaitingLoginPinDoesNotTimeOutWhileTheUserTypes() = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        c.start(TestConsole, StreamSettings())
        runCurrent()
        backend.last.events.onLoginPinRequested(incorrect = false)
        runCurrent()
        advanceTimeBy(timeouts.connectMs * 3) // the user takes a long time
        runCurrent()
        assertEquals(SessionState.AwaitingLoginPin(TestConsole, retry = false), c.state.value) // still waiting, not failed
        c.submitLoginPin("1111".toCharArray())
        runCurrent()
        // After answering, the connect timer runs again and still bounds the connection.
        advanceTimeBy(timeouts.connectMs + 1)
        runCurrent()
        assertEquals(SessionState.Failed(TestConsole, SessionError.ConnectTimeout), c.state.value)
    }

    @Test
    fun lostStreamReconnectsWithBackoffAndStreamsAgain() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        backend.last.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        runCurrent()
        assertEquals(SessionState.Reconnecting(TestConsole, 1, SessionError.ConnectionLost), c.state.value)
        assertTrue(backend.sessions[0].closed)
        val delay = c.backoffMs(1).also { assertTrue(it in 800..1200) }
        advanceTimeBy(1_300)
        runCurrent()
        assertEquals(2, backend.sessions.size)
        assertTrue(delay > 0)
        backend.last.events.onConnected()
        runCurrent()
        assertEquals(SessionState.Streaming(TestConsole), c.state.value)
    }

    @Test
    fun reconnectGivesUpAfterMaxAttempts() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        backend.last.events.onQuit(QuitReason.StreamConnectionUnknown)
        runCurrent()
        repeat(timeouts.maxReconnectAttempts) { i ->
            assertEquals(i + 1, (c.state.value as SessionState.Reconnecting).attempt)
            advanceTimeBy(9_700) // past the longest jittered backoff, before the attempt's connect timeout
            runCurrent()
            backend.last.events.onQuit(QuitReason.CtrlConnectFailed) // the console is not back yet
            runCurrent()
        }
        assertEquals(SessionState.Failed(TestConsole, SessionError.Unreachable), c.state.value)
        assertEquals(1 + timeouts.maxReconnectAttempts, backend.sessions.size)
        assertTrue(backend.sessions.all { it.closed })
    }

    @Test
    fun reconnectAttemptTimesOutAndCountsAsAFailedAttempt() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        backend.last.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        runCurrent()
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(2, backend.sessions.size)
        advanceTimeBy(timeouts.connectMs + 1)
        runCurrent()
        assertEquals(SessionState.Reconnecting(TestConsole, 2, SessionError.ConnectTimeout), c.state.value)
        assertTrue(backend.sessions[1].closed)
    }

    @Test
    fun credentialRefusalWhileStreamingIsNotRetried() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        backend.last.events.onQuit(QuitReason.PsnRegistFailed)
        runCurrent()
        assertEquals(SessionState.Failed(TestConsole, SessionError.SessionRefused), c.state.value)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(1, backend.sessions.size)
    }

    @Test
    fun refusalDuringReconnectStopsRetrying() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        backend.last.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        runCurrent()
        backend.failOpen = SessionError.NotRegistered // registration forgotten meanwhile
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(SessionState.Failed(TestConsole, SessionError.NotRegistered), c.state.value)
    }

    // The console has not let go of our own dropped session yet: "in use" during a reconnect is retried.
    @Test
    fun inUseWhileReconnectingAfterAStallIsRetriedUntilTheConsoleLetsGo() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        advanceTimeBy(timeouts.stallMs + 1_000) // no frame ever decoded: the watchdog drops the stream
        runCurrent()
        assertEquals(SessionState.Reconnecting(TestConsole, 1, SessionError.ConnectionLost), c.state.value)
        repeat(2) { i ->
            advanceTimeBy(9_700) // past the longest jittered backoff, before the attempt's connect timeout
            runCurrent()
            assertEquals(i + 2, backend.sessions.size)
            backend.last.events.onQuit(QuitReason.SessionRequestInUse)
            runCurrent()
            assertEquals(SessionState.Reconnecting(TestConsole, i + 2, SessionError.InUse), c.state.value)
        }
        advanceTimeBy(9_700)
        runCurrent()
        backend.last.events.onConnected()
        runCurrent()
        assertEquals(SessionState.Streaming(TestConsole), c.state.value)
        assertEquals(4, backend.sessions.size)
    }

    @Test
    fun inUseOnTheFirstConnectFailsAtOnce() = runTest {
        for (thrown in listOf(false, true)) {
            val backend = FakeBackend()
            if (thrown) backend.failOpen = SessionError.InUse
            val c = coordinator(backend)
            c.start(TestConsole, StreamSettings())
            runCurrent()
            if (!thrown) backend.last.events.onQuit(QuitReason.SessionRequestInUse)
            runCurrent()
            assertEquals(SessionState.Failed(TestConsole, SessionError.InUse), c.state.value)
            advanceTimeBy(60_000)
            runCurrent()
            assertEquals(1, backend.requests.size) // never retried
        }
    }

    /** Streams, then the user ends it (Back): our own session, which the console takes a few seconds to close. */
    private fun TestScope.endedStreaming(backend: FakeBackend, t: SessionTimeouts = timeouts) =
        streaming(backend, t).also {
            it.stop()
            runCurrent()
            assertEquals(SessionState.Disconnected(TestConsole, EndReason.UserStopped), it.state.value)
        }

    // The user picks the same console again right after ending: "in use" is our own session still closing.
    @Test
    fun inUseRightAfterOurOwnSessionEndedIsRetriedUntilTheConsoleLetsGo() = runTest {
        for (thrown in listOf(false, true)) {
            val backend = FakeBackend()
            val c = endedStreaming(backend)
            advanceTimeBy(1_000)
            if (thrown) backend.failOpen = SessionError.InUse
            assertTrue(c.start(TestConsole, StreamSettings()))
            runCurrent()
            if (!thrown) backend.last.events.onQuit(QuitReason.SessionRequestInUse)
            runCurrent()
            assertEquals(SessionState.Reconnecting(TestConsole, 1, SessionError.InUse), c.state.value)
            backend.failOpen = null // the console has let go
            advanceTimeBy(1_300) // past the first backoff
            runCurrent()
            assertEquals(3, backend.requests.size)
            backend.last.events.onConnected()
            runCurrent()
            assertEquals(SessionState.Streaming(TestConsole), c.state.value)
        }
    }

    @Test
    fun inUseRightAfterOurOwnSessionEndedFailsOnceTheWindowIsOverOrTheAttemptsRunOut() = runTest {
        // A 2 s window is over first: opens at 0, ~1 s and ~3 s; the third answer fails with an attempt still left.
        val short = timeouts.copy(ownSessionGraceMs = 2_000)
        val backend = FakeBackend()
        val c = endedStreaming(backend, short)
        backend.failOpen = SessionError.InUse
        c.start(TestConsole, StreamSettings())
        runCurrent()
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(SessionState.Failed(TestConsole, SessionError.InUse), c.state.value)
        assertEquals(1 + 3, backend.requests.size)

        // A long window: the attempts run out first.
        val long = timeouts.copy(ownSessionGraceMs = 600_000)
        val other = FakeBackend()
        val d = endedStreaming(other, long)
        other.failOpen = SessionError.InUse
        d.start(TestConsole, StreamSettings())
        runCurrent()
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(SessionState.Failed(TestConsole, SessionError.InUse), d.state.value)
        assertEquals(1 + 1 + long.maxReconnectAttempts, other.requests.size)
    }

    // Another device, or a refusal: no retry even right after our own session ended.
    @Test
    fun inUseFromAnotherConsoleAfterTheWindowOrARefusalFailsAtOnce() = runTest {
        val otherConsole = TestConsole.copy(id = "0A1B2C3D4E5F", name = "Sala PS4", address = "192.0.2.10")
        for ((console, wait, error) in listOf(
            Triple(otherConsole, 1_000L, SessionError.InUse),
            Triple(TestConsole, timeouts.ownSessionGraceMs, SessionError.InUse),
            Triple(TestConsole, 1_000L, SessionError.VersionMismatch),
        )) {
            val backend = FakeBackend()
            val c = endedStreaming(backend)
            advanceTimeBy(wait)
            backend.failOpen = error
            c.start(console, StreamSettings())
            runCurrent()
            assertEquals(SessionState.Failed(console, error), c.state.value)
            advanceTimeBy(60_000)
            runCurrent()
            assertEquals(2, backend.requests.size) // never retried
        }
    }

    /** Our session holds the console from when it lets it in, streamed or not: how each of these ends it. */
    private fun TestScope.endedBeforeStreaming(backend: FakeBackend, how: Int): SessionCoordinator {
        val c = coordinator(backend)
        c.start(TestConsole, StreamSettings())
        runCurrent()
        if (how < 2) backend.last.events.onLoginPinRequested(incorrect = false)
        runCurrent()
        when (how) {
            0 -> {
                c.submitLoginPin("1234".toCharArray())
                runCurrent()
                backend.last.events.onLoginPinRequested(incorrect = true)
            }
            1 -> c.cancelLoginPin()
            2 -> c.stop()
            3 -> advanceTimeBy(timeouts.connectMs + 1)
        }
        runCurrent()
        assertTrue("$how", c.state.value.isOver)
        return c
    }

    // Regression: "in use by another device", when the only other one was this TV a moment before.
    @Test
    fun inUseRightAfterASessionThatNeverStreamedIsStillOurs() = runTest {
        for (how in 0..3) {
            val backend = FakeBackend()
            val c = endedBeforeStreaming(backend, how)
            advanceTimeBy(1_000)
            backend.failOpen = SessionError.InUse
            c.start(TestConsole, StreamSettings())
            runCurrent()
            assertEquals("$how", SessionState.Reconnecting(TestConsole, 1, SessionError.InUse), c.state.value)
        }
    }

    // The console never let us in, so whoever holds it is another device: said at once, however soon Play is pressed again.
    @Test
    fun inUseIsNeverTakenForOursWhenOurSessionWasNotLetIn() = runTest {
        val ends = listOf<(SessionCoordinator, FakeBackend) -> Unit>(
            { c, backend -> c.start(TestConsole, StreamSettings()); runCurrent(); backend.last.events.onQuit(QuitReason.SessionRequestInUse) },
            { c, backend -> c.start(TestConsole, StreamSettings()); runCurrent(); backend.last.events.onQuit(QuitReason.SessionRequestUnknown, 0x80108b12.toInt()) },
            { c, _ -> c.start(TestConsole, StreamSettings(), CompletableDeferred()); runCurrent(); c.stop() }, // Back, while it woke
        )
        for ((i, end) in ends.withIndex()) {
            val backend = FakeBackend()
            val c = coordinator(backend)
            end(c, backend)
            runCurrent()
            assertTrue("$i", c.state.value.isOver)
            backend.failOpen = SessionError.InUse
            c.start(TestConsole, StreamSettings())
            runCurrent()
            assertEquals("$i", SessionState.Failed(TestConsole, SessionError.InUse), c.state.value)
        }
    }

    // The tries to get the stream back do not make our session any younger.
    @Test
    fun inUseLongAfterOurStreamWasLostIsAnotherDeviceHoweverLateWeGaveUp() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        backend.failOpen = SessionError.InUse
        backend.last.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        advanceTimeBy(9_000) // three tries, over 5.6 to 8.4 s
        assertEquals(SessionState.Failed(TestConsole, SessionError.InUse), c.state.value)
        c.start(TestConsole, StreamSettings())
        runCurrent()
        assertEquals(SessionState.Failed(TestConsole, SessionError.InUse), c.state.value)
    }

    // A console that lost us, and was not told, may hold the session for half a minute.
    @Test
    fun theWaitForOurOwnSessionCoversOneThatWasDropped() = runTest {
        val backend = FakeBackend()
        val c = endedStreaming(backend, SessionTimeouts())
        advanceTimeBy(25_000)
        backend.failOpen = SessionError.InUse
        c.start(TestConsole, StreamSettings())
        advanceTimeBy(5_000)
        backend.failOpen = null // let go 30 s after the end
        advanceTimeBy(6_000)
        backend.last.events.onConnected()
        runCurrent()
        assertEquals(SessionState.Streaming(TestConsole), c.state.value)
    }

    // A console may also close the connection without a word while it still holds our last session.
    @Test
    fun aSilenceRightAfterOurOwnStreamIsRetriedUnlessTheConsoleWentToRest() = runTest {
        for (reason in listOf(EndReason.UserStopped, EndReason.RestMode, EndReason.ConsoleShutDown, null)) {
            val backend = FakeBackend()
            val c = if (reason == null) endedBeforeStreaming(backend, 2) else streaming(backend) // null: a start stopped before anything answered
            if (reason == EndReason.ConsoleShutDown) backend.last.events.onQuit(QuitReason.StreamConnectionRemoteShutdown) else if (reason != null) c.stop(reason)
            runCurrent()
            c.start(TestConsole, StreamSettings())
            runCurrent()
            backend.last.events.onQuit(QuitReason.SessionRequestUnknown)
            runCurrent()
            val expected = if (reason == EndReason.UserStopped) SessionState.Reconnecting(TestConsole, 1, SessionError.Unreachable) else SessionState.Failed(TestConsole, SessionError.Unreachable)
            assertEquals("$reason", expected, c.state.value)
        }
    }

    // It may let the next one in and go silent only then: that one never streamed, and the one before is still closing.
    @Test
    fun aSessionLetInAndDroppedRightAfterOurOwnStreamIsRetriedToo() = runTest {
        for ((reason, retried) in listOf(EndReason.UserStopped to true, EndReason.RestMode to false)) {
            val backend = FakeBackend()
            val c = streaming(backend)
            c.stop(reason)
            runCurrent()
            c.start(TestConsole, StreamSettings())
            runCurrent()
            backend.last.events.onQuit(QuitReason.CtrlConnectFailed)
            runCurrent()
            assertEquals("$reason", if (retried) SessionState.Reconnecting(TestConsole, 1, SessionError.Unreachable) else SessionState.Failed(TestConsole, SessionError.Unreachable), c.state.value)
            if (!retried) continue
            while (c.state.value is SessionState.Reconnecting) {
                advanceTimeBy(1_000)
                if (backend.last.closed) continue
                backend.last.events.onQuit(QuitReason.CtrlConnectFailed)
                runCurrent()
            }
            assertEquals(SessionState.Failed(TestConsole, SessionError.Unreachable), c.state.value)
            assertTrue("${backend.requests.size}", backend.requests.size in 3..7)
        }
    }

    @Test
    fun stopWhileWaitingForOurOwnSessionToCloseEndsCleanly() = runTest {
        val backend = FakeBackend()
        val c = endedStreaming(backend)
        backend.failOpen = SessionError.InUse
        c.start(TestConsole, StreamSettings())
        runCurrent()
        assertEquals(SessionState.Reconnecting(TestConsole, 1, SessionError.InUse), c.state.value)
        c.stop()
        runCurrent()
        assertEquals(SessionState.Disconnected(TestConsole, EndReason.UserStopped), c.state.value)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(2, backend.requests.size) // no further open after the stop
    }

    @Test
    fun inUseOnEveryReconnectFailsAsInUseAfterTheLastAttempt() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        backend.last.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        runCurrent()
        repeat(timeouts.maxReconnectAttempts) { i ->
            assertEquals(i + 1, (c.state.value as SessionState.Reconnecting).attempt)
            advanceTimeBy(9_700) // past the longest jittered backoff, before the attempt's connect timeout
            runCurrent()
            backend.last.events.onQuit(QuitReason.SessionRequestInUse)
            runCurrent()
        }
        assertEquals(SessionState.Failed(TestConsole, SessionError.InUse), c.state.value)
        assertEquals(1 + timeouts.maxReconnectAttempts, backend.sessions.size)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(1 + timeouts.maxReconnectAttempts, backend.sessions.size)
    }

    // The same refusal thrown by open() takes the same path.
    @Test
    fun inUseThrownByOpenWhileReconnectingIsRetriedToo() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        backend.last.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        runCurrent()
        backend.failOpen = SessionError.InUse
        advanceTimeBy(1_300) // past the first backoff only
        runCurrent()
        assertEquals(SessionState.Reconnecting(TestConsole, 2, SessionError.InUse), c.state.value)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(SessionState.Failed(TestConsole, SessionError.InUse), c.state.value)
        assertEquals(1 + timeouts.maxReconnectAttempts, backend.requests.size)
    }

    @Test
    fun stopDuringReconnectBackoffCancelsIt() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        backend.last.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        runCurrent()
        c.stop(EndReason.AppBackgrounded)
        runCurrent()
        assertEquals(SessionState.Disconnected(TestConsole, EndReason.AppBackgrounded), c.state.value)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(1, backend.sessions.size) // no reconnect after the stop
    }

    @Test
    fun consoleShutdownIsACleanEnd() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        backend.last.events.onQuit(QuitReason.StreamConnectionRemoteShutdown)
        runCurrent()
        assertEquals(SessionState.Disconnected(TestConsole, EndReason.ConsoleShutDown), c.state.value)
    }

    @Test
    fun stallWatchdogTreatsFrozenVideoAsLost() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        backend.last.frames = 100
        advanceTimeBy(1_001)
        runCurrent()
        backend.last.frames = 160
        advanceTimeBy(1_000)
        runCurrent()
        val stats = c.stats.value!!
        assertEquals(60.0, stats.fps!!, 0.01)
        assertEquals(9.5, stats.bitrateMbps!!, 0.0)
        assertNull(stats.connectRttMs) // not measured: shown as unavailable
        advanceTimeBy(timeouts.stallMs + 1_000) // frames stop advancing
        runCurrent()
        assertEquals(SessionState.Reconnecting(TestConsole, 1, SessionError.ConnectionLost), c.state.value)
        assertNull(c.stats.value)
    }

    // The last screen is refused by it, so it does not wait for the next read; one from a session that is over says nothing.
    @Test
    fun protectedContentIsToldAtOnceAndOnlyByTheSessionThatRuns() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        val first = backend.last
        first.events.onContentBlocked(false)
        assertNull(c.stats.value) // no numbers yet
        advanceTimeBy(1_001)
        first.events.onContentBlocked(true)
        assertTrue(c.stats.value!!.contentBlocked)
        advanceTimeBy(1_000)
        assertTrue(c.stats.value!!.contentBlocked)
        first.events.onContentBlocked(false)
        assertFalse(c.stats.value!!.contentBlocked)

        first.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        advanceTimeBy(5_000)
        backend.last.events.onConnected()
        advanceTimeBy(1_001)
        first.events.onContentBlocked(true)
        advanceTimeBy(1_000)
        assertFalse(c.stats.value!!.contentBlocked)
    }

    @Test
    fun protectedContentToldWhileASessionClosesDoesNotReachTheNext() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        val first = backend.last
        first.onClose = { first.events.onContentBlocked(true) }
        c.stop()
        runCurrent()
        assertTrue(first.closed)
        c.start(TestConsole, StreamSettings())
        runCurrent()
        backend.last.events.onConnected()
        advanceTimeBy(1_001)
        assertFalse(c.stats.value!!.contentBlocked)
    }

    // The last screen is refused by these two at the moment it would be kept, whatever the numbers say.
    @Test
    fun aProtectedPictureIsKnownFromTheFirstMomentUntilThePictureOfAnotherSession() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        assertFalse(c.pictureProtected)
        backend.last.events.onContentBlocked(true)
        assertNull(c.stats.value)
        assertTrue(c.pictureProtected)
        assertNull(c.lastProtectedAt)
        advanceTimeBy(500)
        backend.last.events.onContentBlocked(false)
        assertTrue(c.pictureProtected) // told that it is over, and nothing new drawn yet
        assertEquals(500L, c.lastProtectedAt)
        repeat(3) { backend.last.frames += 60; advanceTimeBy(1_000) }
        assertFalse(c.pictureProtected)
        val over = c.lastProtectedAt!!
        assertTrue(over > 500)

        // The surface goes on holding what the session left there, even told while it closed, until the next one's runs.
        val dropped = backend.last
        dropped.onClose = { dropped.events.onContentBlocked(true) }
        dropped.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        runCurrent()
        assertTrue(c.pictureProtected)
        advanceTimeBy(2_000)
        backend.last.events.onConnected()
        backend.last.events.onContentBlocked(false)
        advanceTimeBy(1_001)
        assertTrue(c.pictureProtected) // connected, and no picture yet
        repeat(2) { backend.last.frames += 60; advanceTimeBy(1_000) }
        assertFalse(c.pictureProtected)
        assertTrue(c.lastProtectedAt!! >= over + 3_000)

        backend.last.events.onContentBlocked(true)
        c.stop()
        runCurrent()
        assertTrue(c.state.value.isOver)
        assertTrue(c.pictureProtected)
    }

    // The frames counted since the last read may all be of the protected screen: the console says it is over before it draws.
    @Test
    fun aStreamThatStandsStillAfterAProtectedScreenStillShowsIt() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend, timeouts.copy(stallMs = 15_000))
        repeat(3) { backend.last.frames += 60; advanceTimeBy(1_000) }
        repeat(2) {
            backend.last.events.onContentBlocked(true)
            backend.last.frames += 60
            backend.last.events.onContentBlocked(false)
            advanceTimeBy(1_000)
        }
        advanceTimeBy(12_000)
        assertTrue(c.state.value is SessionState.Streaming)
        assertTrue(c.pictureProtected)
        repeat(2) { backend.last.frames += 60; advanceTimeBy(1_000) }
        assertFalse(c.pictureProtected)
    }

    /** What one session does before it ends, from the moment it was opened. */
    private enum class Fate { NoAnswer, Silent, Refused, DropBeforePicture, StallBeforePicture, DropAfterOneFrame, DropAfterPicture, DropAtPasscode, PasscodeNoAnswer, PasscodeRefused, PasscodeDropBeforePicture, PasscodeDropAfterPicture }

    private fun TestScope.live(c: SessionCoordinator, s: FakeSession, fate: Fate) {
        if ("Passcode" in fate.name) {
            s.events.onLoginPinRequested(incorrect = false)
            runCurrent()
            assertTrue(c.state.value is SessionState.AwaitingLoginPin)
            if (fate != Fate.DropAtPasscode) c.submitLoginPin("1234".toCharArray())
            runCurrent()
        }
        if ("Before" in fate.name || "After" in fate.name) {
            s.events.onConnected()
            runCurrent()
            assertEquals(SessionState.Streaming(TestConsole), c.state.value)
        }
        if ("After" in fate.name) repeat(3) {
            s.frames += if (fate == Fate.DropAfterOneFrame) (if (it == 0) 1 else 0) else 60
            advanceTimeBy(timeouts.statsIntervalMs)
            runCurrent()
        }
        when (fate) {
            Fate.StallBeforePicture -> advanceTimeBy(timeouts.stallMs + 1_000)
            Fate.NoAnswer, Fate.PasscodeNoAnswer -> s.events.onQuit(QuitReason.CtrlConnectFailed)
            Fate.Silent -> s.events.onQuit(QuitReason.SessionRequestUnknown)
            Fate.Refused, Fate.PasscodeRefused -> s.events.onQuit(QuitReason.SessionRequestUnknown, 0x80108bff.toInt())
            else -> s.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        }
        runCurrent()
    }

    /** Each session meets its fate in turn; after each, the attempt that follows, or the [error] it all ends with. */
    private fun story(error: SessionError?, vararg fates: Pair<Fate, Int?>) = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        c.start(TestConsole, StreamSettings())
        runCurrent()
        fates.forEachIndexed { i, (fate, attempt) ->
            val at = "${fates.map { it.first }}, session ${i + 1}"
            assertEquals(at, i + 1, backend.sessions.size)
            live(c, backend.last, fate)
            assertEquals(at, attempt, (c.state.value as? SessionState.Reconnecting)?.attempt)
            if (attempt == null) assertEquals(at, SessionState.Failed(TestConsole, error!!), c.state.value)
            advanceTimeBy(9_700) // past the longest jittered backoff, before the attempt's connect timeout
            runCurrent()
        }
        if (error == null) return@runTest
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(fates.size, backend.sessions.size) // over for good
    }

    // Connecting is not enough for the attempts to start over: a picture has to have run.
    @Test
    fun onlyAPictureStartsTheAttemptsOver() {
        for (fate in listOf(Fate.DropBeforePicture, Fate.StallBeforePicture, Fate.DropAfterOneFrame)) {
            story(SessionError.ConnectionLost, fate to 1, fate to 2, fate to 3, fate to null)
        }
        story(null, *Array(8) { Fate.DropAfterPicture to 1 })
        story(
            SessionError.Unreachable, Fate.DropBeforePicture to 1, Fate.NoAnswer to 2, Fate.DropAfterPicture to 1,
            Fate.DropBeforePicture to 2, Fate.NoAnswer to 3, Fate.NoAnswer to null,
        )
    }

    /** A session whose picture runs for [seconds] and whose decoder then dies. */
    private fun TestScope.decoderDies(backend: FakeBackend, seconds: Int) {
        repeat(seconds) {
            backend.last.frames += 60
            advanceTimeBy(1_000)
        }
        runCurrent()
        backend.last.events.onDecoderFailed()
        runCurrent()
    }

    private fun TestScope.connectAgain(backend: FakeBackend, sessions: Int) {
        advanceTimeBy(1_300) // past the first backoff
        runCurrent()
        assertEquals(sessions, backend.sessions.size)
        backend.last.events.onConnected()
        runCurrent()
    }

    // One more session has a new decoder; when that one dies too before its picture has run for a while, the person is told.
    @Test
    fun aDecoderThatDiesIsMadeAgainOnceAndThenTold() = runTest {
        for (runs in listOf(0, 5, 50)) {
            val backend = FakeBackend()
            val c = streaming(backend)
            decoderDies(backend, 600) // however long it had run
            assertEquals(SessionState.Reconnecting(TestConsole, 1, SessionError.DecoderUnavailable), c.state.value)
            assertTrue(backend.last.closed)
            connectAgain(backend, 2)
            assertEquals(SessionState.Streaming(TestConsole), c.state.value)
            decoderDies(backend, runs)
            assertEquals("$runs s", SessionState.Failed(TestConsole, SessionError.DecoderUnavailable), c.state.value)
            advanceTimeBy(60_000)
            assertEquals(2, backend.sessions.size)

            // Play again is the person's: it starts over.
            assertTrue(c.start(TestConsole, StreamSettings()))
            connectAgain(backend, 3)
            decoderDies(backend, runs)
            assertEquals(SessionState.Reconnecting(TestConsole, 1, SessionError.DecoderUnavailable), c.state.value)
            c.stop()
            runCurrent()
        }
    }

    @Test
    fun aDecoderThatRanForAWhileMayDieAgain() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        repeat(3) {
            decoderDies(backend, 70)
            assertEquals(SessionState.Reconnecting(TestConsole, 1, SessionError.DecoderUnavailable), c.state.value)
            connectAgain(backend, it + 2)
        }
        // A lost connection between two deaths proves nothing of the decoder.
        decoderDies(backend, 70)
        connectAgain(backend, 5)
        backend.last.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        runCurrent()
        advanceTimeBy(2_500)
        runCurrent()
        assertEquals(6, backend.sessions.size)
        backend.last.events.onConnected()
        runCurrent()
        decoderDies(backend, 5)
        assertEquals(SessionState.Failed(TestConsole, SessionError.DecoderUnavailable), c.state.value)
    }

    // No decoder at all for this stream: another session would not find one.
    @Test
    fun aTvWithoutADecoderIsToldAtOnce() = runTest {
        val backend = FakeBackend().apply { failOpen = SessionError.DecoderUnavailable }
        val c = coordinator(backend)
        c.start(TestConsole, StreamSettings())
        runCurrent()
        assertEquals(SessionState.Failed(TestConsole, SessionError.DecoderUnavailable), c.state.value)
        assertEquals(1, backend.requests.size)
    }

    // A passcode typed (or still asked for) while reconnecting changes nothing in what the next drop does.
    @Test
    fun aPasscodeWhileReconnectingKeepsTheAttemptsLeft() {
        story(
            SessionError.Unreachable, Fate.DropAfterPicture to 1, Fate.PasscodeNoAnswer to 2, Fate.DropAtPasscode to 3,
            Fate.PasscodeDropAfterPicture to 1, Fate.PasscodeDropBeforePicture to 2, Fate.NoAnswer to 3, Fate.PasscodeNoAnswer to null,
        )
        // Before any stream it is final, as without a passcode.
        story(SessionError.Unreachable, Fate.PasscodeNoAnswer to null)
        story(SessionError.ConnectionLost, Fate.DropAtPasscode to null)
    }

    // Regression: the first try that met a console or a network not back yet was taken for a refusal, and ended it.
    @Test
    fun aSilenceWhileReconnectingIsWaitedOut() {
        story(null, Fate.DropAfterPicture to 1, Fate.Silent to 2, Fate.Silent to 3, Fate.DropAfterPicture to 1)
        story(SessionError.Unreachable, Fate.DropAfterPicture to 1, Fate.Silent to 2, Fate.Silent to 3, Fate.Silent to null)
        story(SessionError.Unreachable, Fate.Silent to null) // before any stream it is final
    }

    @Test
    fun aRefusalWhileReconnectingIsFinal() {
        for (fate in listOf(Fate.Refused, Fate.PasscodeRefused)) {
            story(SessionError.SessionRefused, Fate.DropAfterPicture to 1, fate to null)
            story(SessionError.SessionRefused, Fate.DropBeforePicture to 1, Fate.NoAnswer to 2, fate to null)
        }
    }

    @Test
    fun staleEventsFromAClosedSessionAreIgnored() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        val old = backend.last
        c.stop()
        runCurrent()
        old.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        old.events.onConnected()
        runCurrent()
        assertEquals(SessionState.Disconnected(TestConsole, EndReason.UserStopped), c.state.value)
    }

    @Test
    fun surfaceAndInputReachTheRunningSessionOnly() = runTest {
        val backend = FakeBackend()
        val c = coordinator(backend)
        c.setControllerState(ControllerState(buttons = ControllerState.CROSS)) // nothing running: dropped
        c.start(TestConsole, StreamSettings())
        runCurrent()
        assertEquals(1, backend.last.surfaceCalls) // the current surface is handed to each new session
        c.setControllerState(ControllerState(buttons = ControllerState.CROSS))
        assertEquals(ControllerState(buttons = ControllerState.CROSS), backend.last.controller.single())
    }

    // Regression: a trigger held over a drop did nothing in the game until it, or anything else on the pad, moved.
    @Test
    fun whatIsHeldOnThePadReachesTheSessionThatComesBack() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        val accelerating = ControllerState(r2 = 255)
        fun drop() {
            backend.last.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
            runCurrent()
        }
        c.setControllerState(accelerating)
        drop()
        advanceTimeBy(1_300)
        assertEquals(listOf(accelerating), backend.last.controller)
        backend.last.events.onConnected()
        runCurrent()
        drop()
        c.setControllerState(ControllerState.IDLE) // let go with no session to tell
        advanceTimeBy(2_500)
        assertEquals(3, backend.sessions.size)
        assertTrue(backend.last.controller.none { it != ControllerState.IDLE })

        c.setControllerState(accelerating)
        c.stop()
        runCurrent()
        c.start(TestConsole, StreamSettings()) // another play
        runCurrent()
        assertEquals(emptyList<ControllerState>(), backend.last.controller)
    }

    @Test
    fun rumbleIsForwardedFromTheCurrentSession() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        val got = mutableListOf<Pair<Int, Int>>()
        c.onRumble = { l, r -> got += l to r }
        backend.last.events.onRumble(10, 20)
        assertEquals(listOf(10 to 20), got)
    }

    // The console's own stop cannot come once the stream is lost.
    @Test
    fun aLostStreamStopsTheRumble() = runTest {
        val backend = FakeBackend()
        val c = streaming(backend)
        val got = mutableListOf<Pair<Int, Int>>()
        c.onRumble = { l, r -> got += l to r }
        backend.last.events.onRumble(255, 255)
        backend.last.events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        runCurrent()
        assertTrue(c.state.value is SessionState.Reconnecting)
        assertEquals(listOf(255 to 255, 0 to 0), got)
    }

    @Test
    fun backoffIsExponentialBoundedAndJittered() = runTest {
        val c = coordinator(FakeBackend(), Random(7))
        for (attempt in 1..10) {
            val nominal = minOf(timeouts.backoffMaxMs, timeouts.backoffBaseMs shl (attempt - 1))
            val d = c.backoffMs(attempt)
            assertTrue("attempt $attempt: $d", d >= (nominal * 0.8).toLong() && d <= (nominal * 1.2).toLong())
        }
    }

    @Test
    fun settingsResolveHevcOnlyForPs5WithADecoder() {
        val hevc = StreamSettings(codec = VideoCodec.H265)
        assertEquals(VideoCodec.H265, hevc.resolve(isPs5 = true, hevcDecoder = true).codec)
        assertEquals(VideoCodec.H264, hevc.resolve(isPs5 = false, hevcDecoder = true).codec)
        assertEquals(VideoCodec.H264, hevc.resolve(isPs5 = true, hevcDecoder = false).codec)
        assertEquals(15000, StreamSettings(Resolution.P1080).effectiveBitrateKbps)
        assertEquals(QuitReason.PsnRegistFailed, QuitReason.of(13))
        assertEquals(QuitReason.None, QuitReason.of(99))
    }
}
