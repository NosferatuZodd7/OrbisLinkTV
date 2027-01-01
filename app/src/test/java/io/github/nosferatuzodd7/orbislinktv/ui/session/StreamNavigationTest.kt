// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.session

import android.content.res.Configuration
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.RemotePlaySession
import io.github.nosferatuzodd7.orbislinktv.inputDevicesFactory
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RegistrationException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnavailableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.LayoutChoice
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.QuitReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.StreamSettings
import io.github.nosferatuzodd7.orbislinktv.session.LastSessionStore
import io.github.nosferatuzodd7.orbislinktv.session.PadLayouts
import io.github.nosferatuzodd7.orbislinktv.session.PreviewStore
import io.github.nosferatuzodd7.orbislinktv.session.StreamInput
import io.github.nosferatuzodd7.orbislinktv.sessionBackendFactory
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.focusedLabel
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

/** Into the stream screen and out again, with a fake session backend: no native code, no console (Robolectric). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StreamNavigationTest {
    private val backend = FakeBackend()
    private val answers = mutableMapOf<String, Console>()
    private val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5)), answers).apply { registered += Ps5.id }

    init {
        RemotePlaySession.reset()
        remotePlayRepositoryFactory = { repository }
        sessionBackendFactory = { backend }
        inputDevicesFactory = { OnePad() }
        // The AOSP Sony layout (Cross = BUTTON_A), chosen in Settings: no calibration is asked for.
        PadLayouts.create(RuntimeEnvironment.getApplication()).setChoice(LayoutChoice.Android)
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @After fun tearDown() = RemotePlaySession.reset()

    private fun string(@StringRes id: Int) = rule.activity.getString(id)

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    /** Right along the overlay's one row of actions to [id]. */
    private fun moveTo(@StringRes id: Int) {
        repeat(10) { if (rule.focusedLabel() != string(id)) press(Key.DirectionRight) }
        rule.onNode(isFocused()).assertTextEquals(string(id))
    }

    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    private fun waitForText(text: String) = rule.waitUntil(5_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForTag(tag: String, present: Boolean = true) =
        rule.waitUntil(5_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() == present }

    private fun key(keyCode: Int, action: Int, source: Int, deviceId: Int = PAD_ID) = rule.runOnUiThread {
        rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).requestFocus()
        rule.activity.window.decorView.dispatchKeyEvent(KeyEvent(0, 0, action, keyCode, 0, 0, deviceId, 0, 0, source))
    }

    private fun coordinatorState() = RemotePlaySession.coordinator(rule.activity).state.value

    /** Launch (focus on Play) → Play → connected: the tile grows into the stream. */
    private fun openStream() {
        openStreamConnecting()
        backend.sessions.last().events.onConnected()
        rule.waitUntil(5_000) { coordinatorState() is SessionState.Streaming }
        waitForTag(STREAM_SURFACE_TAG)
    }

    /** As [openStream], but the console has not answered yet (still CONNECTING): the billboard, Play showing the progress. */
    private fun openStreamConnecting() {
        waitForText(Ps5.name)
        // The app opens with the focus on the registered console's Play.
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { backend.sessions.isNotEmpty() }
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_connecting) }
        assertTrue(rule.onAllNodesWithTag(STREAM_SURFACE_TAG).fetchSemanticsNodes().isEmpty())
    }

    private val asleep = Result.success(listOf(Ps5.copy(state = ConsoleState.Standby)))

    private fun waitForWake(discoveries: Int) {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_wake_and_play) }
        assertEquals(discoveries, repository.discoverCalls)
    }

    // "Wake it again from its card", says the menu: the console is looked for once more when it has had time to go down.
    @Test
    fun afterRestModeTheCardOffersWake() {
        openStream()
        rule.runOnUiThread { assertTrue(RemotePlaySession.coordinator(rule.activity).gotoBed()) }
        waitForText(string(R.string.session_ended_rest))
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertEquals(1, repository.discoverCalls) // still going down: it would answer as awake
        repository.discovered = asleep
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        waitForWake(discoveries = 2)
        waitForText(string(R.string.session_ended_rest))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(10))
        assertEquals(2, repository.discoverCalls) // once, not on a timer
    }

    @Test
    fun afterAShutDownTheCardOffersWakeOnceItAnswersAsAsleep() {
        openStream()
        backend.sessions.last().events.onQuit(QuitReason.StreamConnectionRemoteShutdown)
        waitForText(string(R.string.session_ended_console))
        repository.discovered = asleep
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        waitForWake(discoveries = 2)
    }

    /** Asleep since the app was last in front: its card offers to wake it. */
    private fun sleep() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        repository.discovered = asleep
        awayAndBack()
        waitForWake(discoveries = 2)
    }

    /** Woken alone, from More. */
    private fun wake() {
        sleep()
        press(Key.Menu)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.console_wake) }
        press(Key.DirectionCenter)
        waitForText(string(R.string.console_wake_sent))
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
    }

    private fun awayAndBack() {
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    private fun idle(seconds: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
        rule.waitForIdle()
    }

    // A console that is starting still answers as asleep, or not at all, and refuses a session at first.
    @Test
    fun playRightAfterTheWakeConnectsOnceTheConsoleIsUp() {
        wake()
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_waking) }
        rule.waitUntil(5_000) { idle(5); repository.wakeCalls.size >= 3 }
        assertTrue(backend.sessions.isEmpty())
        answers[Ps5.address] = Ps5
        rule.waitUntil(5_000) { idle(5); backend.sessions.size == 1 }
        val sent = repository.wakeCalls.size
        backend.sessions.last().events.onConnected()
        waitForTag(STREAM_SURFACE_TAG)
        idle(60)
        assertEquals(sent to 1, repository.wakeCalls.size to backend.sessions.size)
    }

    @Test
    fun playOnAConsoleThatNeverWakesSaysSoAndItsCardOffersWakeAgain() {
        wake()
        press(Key.DirectionCenter)
        rule.waitUntil(20_000) { idle(5); backend.sessions.size == 1 }
        backend.sessions.last().events.onQuit(QuitReason.SessionRequestConnectionRefused)
        waitForText(string(R.string.error_never_woke))
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_wake_and_play) }
    }

    @Test
    fun backWhileItStartsCancelsThePlayAndTheWake() {
        wake()
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_waking) }
        back()
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        idle(120)
        assertEquals(1 to 0, repository.wakeCalls.size to backend.sessions.size)
        offersWakeAgainAndBlamesNoSetting(discoveries = 4)
    }

    /** The wake was called off: one packet may just have been lost. */
    private fun offersWakeAgainAndBlamesNoSetting(discoveries: Int) {
        waitForWake(discoveries)
        assertTrue(rule.onAllNodesWithText(string(R.string.error_never_woke)).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText(string(R.string.console_wake_sent)).fetchSemanticsNodes().isEmpty())
    }

    private fun shown(@StringRes id: Int) = rule.onAllNodesWithText(string(id)).fetchSemanticsNodes().isNotEmpty()

    private fun progress() = rule.onNode(isFocused()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    @Test
    fun onePressWakesTheConsoleWaitsForItAndPlaysSayingEachStep() {
        sleep()
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_waking) }
        assertEquals(rule.activity.getString(R.string.session_waking, Ps5.name), progress())
        rule.waitUntil(5_000) { repository.wakeCalls.size == 1 }
        rule.mainClock.advanceTimeBy(6_500)
        waitForText(string(R.string.session_still_waking))
        assertFalse(shown(R.string.session_still_connecting))
        assertTrue(backend.sessions.isEmpty())
        answers[Ps5.address] = Ps5
        rule.waitUntil(5_000) { idle(1); rule.focusedLabel() == string(R.string.hero_getting_ready) }
        assertEquals(rule.activity.getString(R.string.session_getting_ready, Ps5.name), progress())
        waitForText(string(R.string.session_still_getting_ready))
        assertTrue(backend.sessions.isEmpty())
        rule.waitUntil(5_000) { idle(1); backend.sessions.size == 1 }
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_connecting) }
        rule.mainClock.advanceTimeBy(3_000)
        assertFalse(shown(R.string.session_still_connecting)) // it has just begun: its own 6 s
        rule.waitUntil(5_000) { !shown(R.string.session_still_getting_ready) && !shown(R.string.session_still_waking) }
        backend.sessions.last().events.onConnected()
        waitForTag(STREAM_SURFACE_TAG)
        rule.runOnUiThread { RemotePlaySession.coordinator(rule.activity).stop() }
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        assertFalse(shown(R.string.session_left_on)) // it was played: nothing to say
    }

    // Its wake-up is not taken back: the console is on, or will be.
    @Test
    fun backAfterTheWakeSaysThatTheConsoleTurnsOnThenThatItIsOn() {
        sleep()
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_waking) && repository.wakeCalls.size == 1 }
        rule.waitForIdle()
        val left = rule.onNode(isFocused()).fetchSemanticsNode().boundsInRoot.left
        rule.mainClock.autoAdvance = false
        back()
        repeat(35) {
            Thread.sleep(2)
            rule.mainClock.advanceTimeBy(16)
            assertEquals(left, rule.onNode(isFocused()).fetchSemanticsNode().boundsInRoot.left) // nothing failed: no shake
        }
        rule.mainClock.autoAdvance = true
        waitForText(string(R.string.session_left_turning_on))
        assertFalse(shown(R.string.console_wake_sent))
        assertEquals(string(R.string.hero_play), rule.focusedLabel())
        answers[Ps5.address] = Ps5
        rule.waitUntil(5_000) { idle(5); shown(R.string.session_left_on) }
        assertFalse(shown(R.string.session_left_turning_on))
        assertEquals(1 to 0, repository.wakeCalls.size to backend.sessions.size)
    }

    @Test
    fun aWakeThatFailsStartsNoSessionAndSaysWhy() {
        sleep()
        repository.moved += Ps5.id
        press(Key.DirectionCenter)
        waitForText(rule.activity.getString(R.string.consoles_no_answer, Ps5.name))
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_wake_and_play) }
        repository.moved.clear()
        repository.wakeFailure = CredentialsUnavailableException(java.io.IOException("made up"))
        press(Key.DirectionCenter)
        waitForText(string(R.string.store_unavailable))
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_wake_and_play) }
        repository.wakeFailure = RegistrationException.NotRegistered(Ps5.id)
        press(Key.DirectionCenter)
        waitForText(string(R.string.error_not_registered))
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_register) }
        idle(10)
        assertFalse(shown(R.string.session_error_unreachable) || shown(R.string.session_left_turning_on))
        assertTrue(backend.sessions.isEmpty())
    }

    @Test
    fun onePressOnAConsoleThatNeverWakesSaysSo() {
        sleep()
        press(Key.DirectionCenter)
        rule.waitUntil(20_000) { idle(5); backend.sessions.size == 1 }
        backend.sessions.last().events.onQuit(QuitReason.SessionRequestConnectionRefused)
        waitForText(string(R.string.error_never_woke))
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_wake_and_play) }
    }

    @Test
    fun theWakeIsNotSentAgainOnceTheAppIsLeft() {
        wake()
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        val sent = repository.wakeCalls.size
        repeat(10) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5)); Thread.sleep(20) }
        assertEquals(sent, repository.wakeCalls.size)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    @Test
    fun wakeThenHomeAndBackKeepsPlayUntilItsTwoMinutesAreOver() {
        wake()
        awayAndBack()
        rule.waitUntil(5_000) { repository.discoverCalls == 3 }
        idle(60)
        assertEquals(string(R.string.hero_play), rule.focusedLabel())
        waitForText(string(R.string.console_wake_sent))
        idle(120)
        offersWakeAgainAndBlamesNoSetting(discoveries = 4)
    }

    @Test
    fun foundAwakeAtTheEndOfTheWaitTheCardNoLongerSaysThatItIsStarting() {
        wake()
        repository.discovered = Result.success(listOf(Ps5))
        idle(300)
        rule.waitUntil(5_000) { idle(1); repository.discoverCalls >= 3 } // the look after the enabler's two minutes may be in it too
        waitForText(string(R.string.console_ready))
        assertTrue(rule.onAllNodesWithText(string(R.string.console_wake_sent)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun wokenPlayedAndLeftTheCardSaysThatItIsReady() {
        wake()
        repository.discovered = Result.success(listOf(Ps5))
        answers[Ps5.address] = Ps5
        rule.waitUntil(5_000) { idle(5); string(R.string.console_ready).let { rule.onAllNodesWithText(it, substring = true).fetchSemanticsNodes().isNotEmpty() } }
        idle(5)
        openStream()
        rule.runOnUiThread { RemotePlaySession.coordinator(rule.activity).stop() }
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        idle(5)
        waitForText(string(R.string.console_ready))
        assertTrue(rule.onAllNodesWithText(string(R.string.console_wake_sent)).fetchSemanticsNodes().isEmpty())
    }

    // The TV wakes with the app in front and its network is not up yet.
    @Test
    fun theAppBackInFrontBeforeTheNetworkLooksOnceMore() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        repository.discovered = Result.failure(java.io.IOException("no network"))
        awayAndBack()
        rule.waitUntil(5_000) { repository.discoverCalls == 2 }
        idle(2)
        repository.discovered = asleep
        // The look that found nobody ends on a thread of its own, and only then its wait begins.
        rule.waitUntil(5_000) { idle(60); repository.discoverCalls == 3 }
        waitForWake(discoveries = 3)
    }

    @Test
    fun playThatFindsNobodyLooksForTheConsolesAgain() {
        openStreamConnecting()
        repository.discovered = asleep
        backend.sessions.last().events.onQuit(QuitReason.SessionRequestConnectionRefused)
        waitForText(string(R.string.session_error_unreachable))
        waitForWake(discoveries = 2)
    }

    // The next evening, with the app still in memory; on another tab too.
    @Test
    fun theAppBackInFrontLooksForTheConsolesAgain() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        rule.waitUntil(5_000) { rule.mainClock.advanceTimeBy(50); rule.onAllNodesWithText(string(R.string.settings_controllers)).fetchSemanticsNodes().isNotEmpty() }
        repository.discovered = asleep
        awayAndBack()
        rule.waitUntil(5_000) { repository.discoverCalls == 2 }
        press(Key.DirectionLeft)
        rule.waitUntil(5_000) { rule.mainClock.advanceTimeBy(50); rule.onAllNodesWithText(string(R.string.hero_wake_and_play)).fetchSemanticsNodes().isNotEmpty() }
    }

    // The console asks for its sign-in passcode: on the billboard (no stream yet), the keypad opens on "1", the digits are
    // masked, there is no "remember" control, and the typed passcode is only sent (BackendSession has no way to save
    // one, §8.3 of the transfer spec).
    @Test
    fun loginPinIsAskedOnTheBillboard() {
        openStreamConnecting()
        val session = backend.sessions.single()
        session.events.onLoginPinRequested(incorrect = false)
        waitForTag(LOGIN_PIN_TAG)
        assertTrue(rule.onAllNodesWithTag(STREAM_SURFACE_TAG).fetchSemanticsNodes().isEmpty())
        rule.onNode(isFocused()).assertTextEquals("1")
        assertTrue(rule.onAllNodes(hasText("Remember", substring = true, ignoreCase = true)).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodes(hasText("Memorizar", substring = true, ignoreCase = true)).fetchSemanticsNodes().isEmpty())

        repeat(4) { press(Key.DirectionCenter) } // 1111
        rule.onAllNodesWithText("••••").fetchSemanticsNodes().single()
        assertTrue(rule.onAllNodesWithText("1111", substring = true).fetchSemanticsNodes().isEmpty()) // never in clear

        // Below the keypad there is only Disconnect; back up to OK.
        repeat(4) { press(Key.DirectionDown) }
        rule.onNode(isFocused()).assertTextEquals(string(R.string.stream_disconnect))
        press(Key.DirectionUp)
        repeat(2) { press(Key.DirectionRight) }
        rule.onNode(isFocused()).assertTextEquals(string(R.string.keypad_ok))
        press(Key.DirectionCenter)

        rule.waitUntil(5_000) { session.submittedPins.isNotEmpty() }
        assertEquals(listOf("1111"), session.submittedPins.toList())
        waitForTag(LOGIN_PIN_TAG, present = false)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_connecting) } // back on the progress
        session.events.onConnected()
        rule.waitUntil(5_000) { coordinatorState() is SessionState.Streaming }
        waitForTag(STREAM_SURFACE_TAG)
    }

    @Test
    fun backOpensTheMenuResumeClosesItDisconnectLeaves() {
        openStream()
        rule.onNodeWithTag(STREAM_SURFACE_TAG).assertIsDisplayed()

        back()
        waitForTag(STREAM_MENU_TAG)
        rule.onNode(isFocused()).assertTextEquals(string(R.string.stream_resume))
        press(Key.DirectionCenter)
        waitForTag(STREAM_MENU_TAG, present = false)
        assertTrue(coordinatorState() is SessionState.Streaming)

        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_disconnect) // the row's last action
        press(Key.DirectionCenter)

        // Back on the billboard, on Play, with nothing to say: the user ended it.
        waitForTag(STREAM_SURFACE_TAG, present = false)
        assertTrue(backend.sessions.single().closed)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        assertTrue(rule.onAllNodes(hasText(string(R.string.session_ended_console))).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodes(hasText(string(R.string.session_ended_rest))).fetchSemanticsNodes().isEmpty())
    }

    // Where the SurfaceView's holder view really is: the SurfaceView puts the video by it. Semantics bounds are clipped
    // to the window and missed the bug, so this reads the view.
    private fun surfaceView(): SurfaceView {
        fun find(v: View): SurfaceView? = v as? SurfaceView ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        var found: SurfaceView? = null
        rule.runOnUiThread { found = find(rule.activity.window.decorView) }
        return found!!
    }

    private fun surfaceLeft(): Int {
        val at = IntArray(2)
        rule.runOnUiThread { surfaceView().getLocationInWindow(at) }
        return at[0]
    }

    // Regression (seen on TVs, PS4 and PS5 alike): the stream sat at the overscan margins' offset at full size.
    @Test
    fun theStreamFillsTheWindowFromItsCorner() {
        openStream()
        rule.waitForIdle()
        val at = IntArray(2)
        val window = IntArray(2)
        rule.runOnUiThread {
            surfaceView().getLocationInWindow(at)
            window[0] = rule.activity.window.decorView.width
            window[1] = surfaceView().width
        }
        assertEquals(listOf(0, 0), at.toList())
        assertEquals(window[0], window[1])
    }

    // The picture position (for a stream shown off the TV's frame): the arrows move the picture, it is kept, and Reset
    // puts it back. The stream itself starts at the window's left edge.
    @Test
    fun picturePositionMovesTheStreamAndIsKept() {
        rule.activity.getSharedPreferences("stream_settings", 0).edit().clear().commit()
        openStream()
        assertEquals(0, surfaceLeft())
        val width = rule.onNodeWithTag(STREAM_SURFACE_TAG).fetchSemanticsNode().size.width

        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_picture)
        press(Key.DirectionCenter)
        waitForTag(PICTURE_ADJUST_TAG)
        repeat(4) { press(Key.DirectionRight) } // 4 × 0.5 % of the width
        rule.waitForIdle()
        assertEquals(width * 20 / 1000, surfaceLeft())
        assertTrue(backend.sessions.single().input.none { it.buttons != 0 }) // the arrows never reach the console
        press(Key.DirectionCenter)
        waitForTag(PICTURE_ADJUST_TAG, present = false)
        assertEquals(20, rule.activity.getSharedPreferences("stream_settings", 0).getInt("picture_x", 0))

        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_picture_reset)
        press(Key.DirectionCenter)
        rule.waitForIdle()
        assertEquals(0, surfaceLeft())
    }

    // The picture size (for a TV that cuts the edges off): Down shrinks it, centred and still 16:9; it is kept.
    @Test
    fun pictureSizeShrinksTheStreamCentredAndIsKept() {
        rule.activity.getSharedPreferences("stream_settings", 0).edit().clear().commit()
        openStream()
        val full = rule.onNodeWithTag(STREAM_SURFACE_TAG).fetchSemanticsNode().size

        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_picture_size)
        press(Key.DirectionCenter)
        waitForTag(PICTURE_ADJUST_TAG)
        repeat(5) { press(Key.DirectionDown) } // 5 × 1 %: 95 %
        rule.waitForIdle()
        val small = rule.onNodeWithTag(STREAM_SURFACE_TAG).fetchSemanticsNode().size
        assertEquals(full.width * 950 / 1000, small.width)
        assertEquals(full.height * 950 / 1000, small.height)
        assertEquals((full.width - small.width) / 2, surfaceLeft())
        assertTrue(backend.sessions.single().input.none { it.buttons != 0 })
        press(Key.DirectionCenter)
        waitForTag(PICTURE_ADJUST_TAG, present = false)
        assertEquals(950, rule.activity.getSharedPreferences("stream_settings", 0).getInt("picture_size", 0))
    }

    @Test
    fun restModeAsksFirstWithCancelFocusedThenPutsTheConsoleToRest() {
        openStream()
        val session = backend.sessions.single()
        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_mute)
        moveTo(R.string.stream_rest)
        press(Key.DirectionCenter)

        // Cancel is focused; Back closes the question, the stream keeps running and focus returns to Rest mode.
        waitForTag(REST_CONFIRM_TAG)
        rule.onNode(isFocused()).assertTextEquals(string(R.string.stream_rest_cancel))
        rule.onNodeWithText(string(R.string.stream_rest_ps5)).assertExists()
        rule.onNodeWithText(string(R.string.stream_rest_ps5_14)).assertDoesNotExist()
        back()
        waitForTag(REST_CONFIRM_TAG, present = false)
        waitForTag(STREAM_MENU_TAG)
        rule.waitUntil(5_000) { rule.onAllNodes(isFocused() and hasText(string(R.string.stream_rest))).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, session.gotoBedCalls)
        assertTrue(coordinatorState() is SessionState.Streaming)

        press(Key.DirectionCenter)
        waitForTag(REST_CONFIRM_TAG)
        press(Key.DirectionRight)
        rule.onNode(isFocused()).assertTextEquals(string(R.string.stream_rest))
        press(Key.DirectionCenter)

        waitForText(string(R.string.session_ended_rest))
        assertEquals(1, session.gotoBedCalls)
        assertTrue(session.closed)
    }

    @Test
    fun onlyAPs5KnownToBeOnFirmware14OrNewerIsSaidToTurnItselfOffInRestMode() {
        waitForText(Ps5.name)
        repository.discovered = Result.success(listOf(Ps5.copy(name = "${Ps5.name}, on 14", systemVersion = "14000000")))
        awayAndBack()
        waitForText("on 14")
        openStream()
        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_rest)
        press(Key.DirectionCenter)
        waitForTag(REST_CONFIRM_TAG)
        rule.onNodeWithText(string(R.string.stream_rest_ps5_14)).assertExists()
        rule.onNode(isFocused()).assertTextEquals(string(R.string.stream_rest_cancel))
        for ((version, said) in mapOf("13999999" to false, "14420000" to true, "" to false, "14" to false, "unknown!" to false))
            assertEquals(version, said, restMayTurnOff(Ps5.copy(systemVersion = version)))
        assertFalse(restMayTurnOff(Ps5.copy(isPs5 = false, systemVersion = "14000000")))
    }

    @Test
    fun aPs4IsNotToldToCloseTheGameBeforeRestMode() {
        waitForText(Ps5.name)
        repository.discovered = Result.success(listOf(Ps5.copy(name = "${Ps5.name}, a PS4", isPs5 = false)))
        awayAndBack()
        waitForText("a PS4")
        openStream()
        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_rest)
        press(Key.DirectionCenter)
        waitForTag(REST_CONFIRM_TAG)
        rule.onNodeWithText(string(R.string.stream_rest_body)).assertExists()
        rule.onNodeWithText(string(R.string.stream_rest_ps5)).assertDoesNotExist()
    }

    @Test
    fun muteTogglesTheConsoleAudioAndStaysForTheNextSession() {
        openStream()
        val session = backend.sessions.single()
        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_mute)
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { session.muted.lastOrNull() == true }
        rule.onNode(isFocused()).assertTextEquals(string(R.string.stream_unmute))
        assertTrue(RemotePlaySession.coordinator(rule.activity).muted.value)
    }

    @Test
    fun gamepadDrivesTheConsoleAndTheTvRemoteDoesNot() {
        openStream()
        val session = backend.sessions.single()
        key(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_DOWN, GAMEPAD)
        rule.waitUntil(5_000) { session.input.lastOrNull() == ControllerState(buttons = ControllerState.CROSS) }
        key(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_UP, GAMEPAD)
        rule.waitUntil(5_000) { session.input.last().isIdle }

        // Circle on the gamepad is a game button, not Back: no menu.
        key(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_DOWN, GAMEPAD)
        key(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_UP, GAMEPAD)
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag(STREAM_MENU_TAG).fetchSemanticsNodes().isEmpty())

        // The TV remote's Center never reaches the console.
        val before = session.input.size
        key(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN, InputDevice.SOURCE_DPAD or InputDevice.SOURCE_KEYBOARD, deviceId = 3)
        key(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_UP, InputDevice.SOURCE_DPAD or InputDevice.SOURCE_KEYBOARD, deviceId = 3)
        rule.waitForIdle()
        assertEquals(before, session.input.size)
    }

    // The assistant or the TV's quick settings over the game: what the pad does from then on goes to that window.
    @Test
    fun anotherWindowOverTheStreamLetsGoOfWhatThePadHolds() {
        openStream()
        val input = backend.sessions.single().input
        fun stick(x: Float) = rule.runOnUiThread {
            val at = MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, 1, arrayOf(MotionEvent.PointerProperties()), arrayOf(MotionEvent.PointerCoords().apply { this.x = x }), 0, 0, 1f, 1f, PAD_ID, 0, InputDevice.SOURCE_JOYSTICK, 0)
            rule.activity.window.decorView.dispatchGenericMotionEvent(at)
        }
        stick(1f)
        key(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.ACTION_DOWN, GAMEPAD)
        val held = ControllerState(buttons = ControllerState.R1, leftX = Short.MAX_VALUE)
        assertEquals(held, input.last())
        rule.runOnUiThread { rule.activity.window.decorView.dispatchWindowFocusChanged(false) }
        assertTrue("${input.last()}", input.last().isIdle)
        rule.runOnUiThread { rule.activity.window.decorView.dispatchWindowFocusChanged(true) }
        assertTrue(input.last().isIdle)
        stick(1f)
        key(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.ACTION_DOWN, GAMEPAD)
        assertEquals(held, input.last())
    }

    @Test
    fun optionsPlusShareOpensTheMenuAndReleasesEverything() {
        openStream()
        val session = backend.sessions.single()
        key(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.ACTION_DOWN, GAMEPAD)
        key(KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.ACTION_DOWN, GAMEPAD)
        waitForTag(STREAM_MENU_TAG)
        assertTrue(session.input.last().isIdle)
    }

    @Test
    fun createThenOptionsIsATouchpadClickNotTheMenu() {
        openStream()
        val session = backend.sessions.single()
        key(KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.ACTION_DOWN, GAMEPAD)
        key(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.ACTION_DOWN, GAMEPAD)
        rule.waitForIdle()
        assertEquals(ControllerState.TOUCHPAD, session.input.last().buttons)
        assertTrue(rule.onAllNodesWithTag(STREAM_MENU_TAG).fetchSemanticsNodes().isEmpty())
        key(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.ACTION_UP, GAMEPAD)
        rule.waitForIdle()
        assertTrue(session.input.last().isIdle) // Create still held, kept back
    }

    private val ps = ControllerState(buttons = ControllerState.PS)

    /** What the console was told since [from], each change once. */
    private fun List<ControllerState>.changes(from: Int) = drop(from).fold(emptyList<ControllerState>()) { all, it -> if (it == all.lastOrNull()) all else all + it }

    private fun openMenuOnPs() {
        back()
        waitForTag(STREAM_MENU_TAG)
        moveTo(R.string.stream_ps)
    }

    private fun holdOk() = rule.onNode(isFocused()).performKeyInput { keyDown(Key.DirectionCenter); advanceEventTime(700); keyUp(Key.DirectionCenter) }

    private fun cross(action: Int, repeat: Int = 0, device: Int = PAD_ID) {
        rule.runOnUiThread { rule.activity.window.decorView.dispatchKeyEvent(KeyEvent(0, 0, action, KeyEvent.KEYCODE_BUTTON_A, repeat, 0, device, 0, 0, GAMEPAD)) }
        rule.waitForIdle()
    }

    @Test
    fun okOnThePsButtonClosesTheMenuAndPressesItForAMoment() {
        openStream()
        val input = backend.sessions.single().input
        openMenuOnPs()
        rule.onNodeWithText(string(R.string.stream_ps_hint)).assertIsDisplayed()
        press(Key.DirectionLeft)
        rule.onNodeWithText(string(R.string.stream_controller_hint)).assertIsDisplayed()
        press(Key.DirectionRight)
        val before = input.size
        rule.mainClock.autoAdvance = false
        press(Key.DirectionCenter)
        rule.mainClock.advanceTimeBy(100)
        assertTrue(rule.onAllNodesWithTag(STREAM_MENU_TAG).fetchSemanticsNodes().isEmpty())
        assertEquals(ps, input.last())
        // The pad is the game's already: what it does neither ends the press nor is lost in it.
        key(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.ACTION_DOWN, GAMEPAD)
        assertEquals(ControllerState(buttons = ControllerState.PS or ControllerState.R1), input.last())
        key(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.ACTION_UP, GAMEPAD)
        assertEquals(ps, input.last())
        // Still held when the press ends, it stays held.
        key(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.ACTION_DOWN, GAMEPAD)
        rule.mainClock.advanceTimeBy(5_000)
        val r1 = ControllerState(buttons = ControllerState.R1)
        val both = ControllerState(buttons = ControllerState.PS or ControllerState.R1)
        assertEquals(listOf(ps, both, ps, both, r1), input.changes(before))
        key(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.ACTION_UP, GAMEPAD)
        assertEquals(ControllerState.IDLE, input.last())
    }

    @Test
    fun okHeldOnThePsButtonHoldsItLikeALongPress() {
        openStream()
        val input = backend.sessions.single().input
        openMenuOnPs()
        val before = input.size
        rule.mainClock.autoAdvance = false
        holdOk()
        rule.mainClock.advanceTimeBy(700)
        assertTrue(rule.onAllNodesWithTag(STREAM_MENU_TAG).fetchSemanticsNodes().isEmpty())
        assertEquals(ps, input.last())
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf(ps, ControllerState.IDLE), input.changes(before))
    }

    // Cross is still down when the menu closes and the pad is the game's again: it only repeats, and is not the game's.
    @Test
    fun crossHeldOnThePsButtonIsNotHeldInTheGame() {
        openStream()
        val input = backend.sessions.single().input
        openMenuOnPs()
        val before = input.size
        cross(KeyEvent.ACTION_DOWN)
        cross(KeyEvent.ACTION_DOWN, repeat = 1)
        waitForTag(STREAM_MENU_TAG, present = false)
        for (repeat in 2..5) cross(KeyEvent.ACTION_DOWN, repeat)
        cross(KeyEvent.ACTION_UP)
        rule.mainClock.advanceTimeBy(2_000)
        assertEquals(listOf(ps, ControllerState.IDLE), input.changes(before))

        cross(KeyEvent.ACTION_DOWN) // and a new one is
        cross(KeyEvent.ACTION_DOWN, repeat = 1)
        assertEquals(ControllerState(buttons = ControllerState.CROSS), input.last())
        cross(KeyEvent.ACTION_UP)
        assertTrue(input.last().isIdle)

        openMenuOnPs()
        val again = input.size
        cross(KeyEvent.ACTION_DOWN)
        cross(KeyEvent.ACTION_UP)
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf(ps, ControllerState.IDLE), input.changes(again))
    }

    // Regression: only a Cross held since a screen is not the game's; one held in the game comes back with its next repeat.
    @Test
    fun crossHeldInTheGameIsBackAfterAnotherWindow() {
        openStream()
        val input = backend.sessions.single().input
        cross(KeyEvent.ACTION_DOWN)
        rule.runOnUiThread { RemotePlaySession.controllers(rule.activity).releaseAll() } // as when the window loses the focus
        assertTrue(input.last().isIdle)
        cross(KeyEvent.ACTION_DOWN, repeat = 1)
        assertEquals(ControllerState(buttons = ControllerState.CROSS), input.last())
        cross(KeyEvent.ACTION_UP)
        assertTrue(input.last().isIdle)
    }

    // Regression: the second pad's Cross let the first one's in.
    @Test
    fun crossHeldOnThePsButtonStaysOutWhenAnotherPadPressesIts() {
        openStream()
        val input = backend.sessions.single().input
        openMenuOnPs()
        cross(KeyEvent.ACTION_DOWN)
        cross(KeyEvent.ACTION_DOWN, repeat = 1)
        waitForTag(STREAM_MENU_TAG, present = false)
        rule.mainClock.advanceTimeBy(2_000)
        cross(KeyEvent.ACTION_DOWN, device = PAD_ID + 1)
        cross(KeyEvent.ACTION_DOWN, repeat = 2)
        assertEquals(ControllerState(buttons = ControllerState.CROSS), input.last())
        cross(KeyEvent.ACTION_UP, device = PAD_ID + 1)
        assertTrue(input.last().isIdle)
    }

    @Test
    fun theAOfARemoteStaysWithTheScreenWhileHeldToo() {
        openStream()
        assertFalse(StreamInput.active!!.onKey(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A, 1, 0, 1, 0, 0, InputDevice.SOURCE_KEYBOARD)))
    }

    // Two before the menu is gone: the first one's end is not the second's.
    @Test
    fun aSecondPsPressAtOnceIsWhole() {
        openStream()
        val input = backend.sessions.single().input
        openMenuOnPs()
        val node = rule.onNode(isFocused()).fetchSemanticsNode().config
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { node[SemanticsActions.OnClick].action!!(); node[SemanticsActions.OnLongClick].action!!() }
        rule.mainClock.advanceTimeBy(600)
        assertEquals(ps, input.last())
        rule.mainClock.advanceTimeBy(1_500)
        assertTrue(input.last().isIdle)
    }

    // Nor is it a press on the next screen: letting it go there does nothing.
    @Test
    fun crossHeldSinceThePsButtonPressesNothingInTheNextMenu() {
        openStream()
        openMenuOnPs()
        cross(KeyEvent.ACTION_DOWN)
        cross(KeyEvent.ACTION_DOWN, repeat = 1)
        waitForTag(STREAM_MENU_TAG, present = false)
        cross(KeyEvent.ACTION_DOWN, repeat = 2)
        key(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.ACTION_DOWN, GAMEPAD)
        key(KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.ACTION_DOWN, GAMEPAD)
        waitForTag(STREAM_MENU_TAG)
        cross(KeyEvent.ACTION_UP)
        rule.onNodeWithTag(STREAM_MENU_TAG).assertExists()
    }

    @Test
    fun talkBackCanDoBothPsPresses() {
        openStream()
        val input = backend.sessions.single().input
        for (action in listOf(SemanticsActions.OnClick, SemanticsActions.OnLongClick)) {
            openMenuOnPs()
            val node = rule.onNode(isFocused())
            assertEquals(string(R.string.stream_ps_long), node.fetchSemanticsNode().config[SemanticsActions.OnLongClick].label)
            val before = input.size
            node.performSemanticsAction(action)
            rule.waitUntil(5_000) { input.changes(before) == listOf(ps, ControllerState.IDLE) }
            assertTrue(rule.onAllNodesWithTag(STREAM_MENU_TAG).fetchSemanticsNodes().isEmpty())
        }
    }

    // Opening the menu releases everything, the PS button too: a new press is whole, whatever was left of the old one.
    @Test
    fun theMenuEndsAPsPressAndAnotherIsWhole() {
        openStream()
        val input = backend.sessions.single().input
        openMenuOnPs()
        val before = input.size
        rule.mainClock.autoAdvance = false
        holdOk()
        rule.mainClock.advanceTimeBy(200)
        assertEquals(ps, input.last())
        back()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(100)
        assertTrue(input.last().isIdle)
        rule.mainClock.autoAdvance = true
        moveTo(R.string.stream_ps)
        rule.mainClock.autoAdvance = false
        holdOk()
        rule.mainClock.advanceTimeBy(1_200) // the first would have ended by now
        assertEquals(ps, input.last())
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf(ps, ControllerState.IDLE, ps, ControllerState.IDLE), input.changes(before))
    }

    @Test
    fun aLostSessionNeverKeepsThePsButtonHeld() {
        openStream()
        openMenuOnPs()
        holdOk()
        rule.waitUntil(5_000) { backend.sessions.single().input.last() == ps }
        backend.sessions.single().events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        rule.waitUntil(10_000) { backend.sessions.size == 2 }
        assertTrue(backend.sessions.first().input.last().isIdle)
        backend.sessions.last().events.onConnected()
        rule.waitUntil(5_000) { coordinatorState() is SessionState.Streaming }
        rule.mainClock.advanceTimeBy(2_000)
        assertTrue(backend.sessions.last().input.last().isIdle)
    }

    @Test
    fun homeNeverKeepsThePsButtonHeld() {
        openStream()
        openMenuOnPs()
        holdOk()
        rule.waitUntil(5_000) { backend.sessions.single().input.last() == ps }
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        assertTrue(backend.sessions.single().input.last().isIdle)
        rule.mainClock.advanceTimeBy(2_000)
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { backend.sessions.size == 2 }
        backend.sessions.last().events.onConnected()
        waitForTag(STREAM_SURFACE_TAG)
        assertTrue(backend.sessions.last().input.none { it.isPressed(ControllerState.PS) })
    }

    // The console can ask for its passcode again after a drop: the prompt is then over the stream, and the pad drives it.
    @Test
    fun thePasscodePromptWhileReconnectingTakesTheController() {
        openStream()
        backend.sessions.single().events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        rule.waitUntil(10_000) { backend.sessions.size == 2 }
        val again = backend.sessions.last()
        rule.waitUntil(5_000) { coordinatorState() is SessionState.Reconnecting }
        again.events.onLoginPinRequested(incorrect = false)
        waitForTag(LOGIN_PIN_TAG)
        waitForTag(STREAM_SURFACE_TAG)
        rule.waitUntil(5_000) { rule.focusedLabel() == "1" }
        val sent = again.input.size
        fun tap(keyCode: Int) {
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) rule.runOnUiThread {
                rule.activity.window.decorView.dispatchKeyEvent(KeyEvent(0, 0, action, keyCode, 0, 0, PAD_ID, 0, 0, GAMEPAD))
            }
            rule.waitForIdle()
        }
        tap(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("2", rule.focusedLabel())
        tap(KeyEvent.KEYCODE_BUTTON_A) // Cross types
        waitForText("•")
        assertTrue(again.input.drop(sent).all { it.isIdle }) // nothing of it went to the console

        repeat(3) { tap(KeyEvent.KEYCODE_BUTTON_A) }
        repeat(3) { tap(KeyEvent.KEYCODE_DPAD_DOWN) }
        tap(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(string(R.string.keypad_ok), rule.focusedLabel())
        tap(KeyEvent.KEYCODE_BUTTON_A)
        rule.waitUntil(5_000) { again.submittedPins.toList() == listOf("2222") }
        again.events.onConnected()
        rule.waitUntil(5_000) { coordinatorState() is SessionState.Streaming }
        waitForTag(LOGIN_PIN_TAG, present = false)
        tap(KeyEvent.KEYCODE_BUTTON_B) // and the pad is the game's again
        assertTrue(again.input.any { it.buttons == ControllerState.MOON })
    }

    // The menu and the picture adjustment are drawn over the prompt, and hold its focus.
    @Test
    fun thePasscodePromptClosesWhatIsOpenOverTheStream() {
        openStream()
        for (open in listOf(STREAM_MENU_TAG, REST_CONFIRM_TAG, PICTURE_ADJUST_TAG)) {
            back()
            waitForTag(STREAM_MENU_TAG)
            if (open == REST_CONFIRM_TAG) moveTo(R.string.stream_rest)
            if (open == PICTURE_ADJUST_TAG) moveTo(R.string.stream_picture)
            if (open != STREAM_MENU_TAG) press(Key.DirectionCenter)
            waitForTag(open)
            val before = backend.sessions.size
            backend.sessions.last().events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
            rule.waitUntil(10_000) { backend.sessions.size > before }
            waitForTag(open) // a drop alone leaves it
            val again = backend.sessions.last()
            again.events.onLoginPinRequested(incorrect = false)
            waitForTag(LOGIN_PIN_TAG)
            rule.waitForIdle()
            assertTrue(open, rule.onAllNodesWithTag(open).fetchSemanticsNodes().isEmpty())
            assertEquals(open, "1", rule.focusedLabel())

            repeat(4) { press(Key.DirectionCenter) }
            repeat(3) { press(Key.DirectionDown) }
            press(Key.DirectionRight)
            press(Key.DirectionRight)
            press(Key.DirectionCenter)
            rule.waitUntil(5_000) { again.submittedPins.toList() == listOf("1111") }
            again.events.onConnected()
            rule.waitUntil(5_000) { coordinatorState() is SessionState.Streaming }
            waitForTag(LOGIN_PIN_TAG, present = false)
            assertTrue(open, rule.onAllNodesWithTag(open).fetchSemanticsNodes().isEmpty())
            key(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_DOWN, GAMEPAD) // the pad is the game's again
            key(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_UP, GAMEPAD)
            rule.waitUntil(5_000) { again.input.any { it.buttons == ControllerState.MOON } }
        }
    }

    // The pad repeats a held button and then lets it go: the prompt never saw it pressed.
    @Test
    fun aCrossHeldSinceTheGameTypesNothingInThePasscodePrompt() {
        openStream()
        fun drop() {
            val before = backend.sessions.size
            backend.sessions.last().events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
            rule.waitUntil(10_000) { backend.sessions.size > before }
            waitForTag(LOGIN_PIN_TAG, present = false)
            rule.waitForIdle()
        }
        fun prompt() {
            backend.sessions.last().events.onLoginPinRequested(incorrect = false)
            waitForTag(LOGIN_PIN_TAG)
            rule.waitUntil(5_000) { rule.focusedLabel() == "1" }
        }
        fun typed(dots: String) = assertEquals(dots, rule.onAllNodesWithText("•", substring = true).fetchSemanticsNodes().joinToString { it.config[SemanticsProperties.Text].single().text })

        cross(KeyEvent.ACTION_DOWN)
        drop()
        prompt()
        cross(KeyEvent.ACTION_DOWN, repeat = 1)
        cross(KeyEvent.ACTION_DOWN, repeat = 2)
        cross(KeyEvent.ACTION_UP)
        typed("")
        cross(KeyEvent.ACTION_DOWN)
        cross(KeyEvent.ACTION_UP)
        typed("•") // the first new press already types

        // Pressed in the prompt, let go in the game: the next one held in the game is still the game's.
        cross(KeyEvent.ACTION_DOWN)
        drop()
        cross(KeyEvent.ACTION_UP)
        cross(KeyEvent.ACTION_DOWN)
        prompt()
        cross(KeyEvent.ACTION_DOWN, repeat = 1)
        cross(KeyEvent.ACTION_UP)
        typed("")
    }

    private fun lastScreenKept() = PreviewStore.create(RuntimeEnvironment.getApplication()).snapshot(Ps5.id).exists()

    private fun showBlocked(blocked: Boolean) {
        backend.sessions.single().events.onContentBlocked(blocked)
        rule.waitUntil(5_000) { RemotePlaySession.coordinator(rule.activity).stats.value?.contentBlocked == blocked }
        rule.waitForIdle()
    }

    private fun showPicture() {
        rule.waitUntil(5_000) { backend.sessions.last().frames++; (RemotePlaySession.coordinator(rule.activity).stats.value?.fps ?: 0.0) > 0 }
        rule.waitForIdle()
    }

    private fun disconnect() {
        RemotePlaySession.coordinator(rule.activity).stop()
        waitForTag(STREAM_SURFACE_TAG, present = false)
    }

    // The console says it cannot show this and never the opposite, though pictures go on coming, until the user leaves.
    @Test
    @Config(shadows = [SurfaceThere::class, CopyWorks::class])
    fun protectedContentStillThereAtTheEndIsNotKept() {
        openStream()
        backend.sessions.single().frames = 100
        showBlocked(true)
        showPicture()
        ShadowSystemClock.advanceBy(Duration.ofMinutes(5))
        showPicture()
        disconnect()
        assertFalse(lastScreenKept())
    }

    // Told before the stream's first numbers are read, a second after it began.
    @Test
    @Config(shadows = [SurfaceThere::class, CopyWorks::class])
    fun protectedContentInTheFirstSecondIsNotKept() {
        openStream()
        assertEquals(null, RemotePlaySession.coordinator(rule.activity).stats.value)
        backend.sessions.single().events.onContentBlocked(true)
        disconnect()
        assertFalse(lastScreenKept())
    }

    @Test
    @Config(shadows = [SurfaceThere::class, CopyWorks::class])
    fun protectedContentThatBeginsDuringTheCopyIsNotKept() {
        openStream()
        showPicture()
        CopyWorks.during = { backend.sessions.single().events.onContentBlocked(true) }
        openMenuAndSave()
        CopyWorks.during = {}
        assertFalse(lastScreenKept())
    }

    private fun openMenuAndSave() {
        back()
        waitForTag(STREAM_MENU_TAG)
        letItSave()
    }

    private fun letItSave() = repeat(20) { // the copy is saved off the main thread
        rule.waitForIdle()
        Thread.sleep(10)
    }

    /** The picture on its way to the disk waits, in a pipe nobody reads, until what this returns is called. */
    private fun slowDisk(): () -> Unit {
        val file = PreviewStore.create(RuntimeEnvironment.getApplication()).snapshot(Ps5.id)
        file.parentFile!!.mkdirs()
        val pipe = File(file.parentFile, file.name + ".part")
        assertEquals(0, ProcessBuilder("mkfifo", pipe.path).start().waitFor())
        return {
            val reader = thread { pipe.inputStream().use { it.readBytes() } }
            reader.join(5_000)
            assertFalse("nothing was being saved", reader.isAlive)
            letItSave()
        }
    }

    // Back pressed before the stream's numbers are read again.
    @Test
    @Config(shadows = [SurfaceThere::class, CopyWorks::class])
    fun protectedContentThatJustBeganIsNotKeptWhenTheMenuOpens() {
        openStream()
        showPicture()
        backend.sessions.single().events.onContentBlocked(true)
        openMenuAndSave()
        assertFalse(lastScreenKept())
    }

    @Test
    @Config(shadows = [SurfaceThere::class, CopyWorks::class])
    fun justAfterProtectedContentEndsNothingIsKept() {
        openStream()
        backend.sessions.single().frames = 100
        showBlocked(true)
        ShadowSystemClock.advanceBy(Duration.ofMinutes(5))
        showBlocked(false)
        showPicture()
        disconnect()
        assertFalse(lastScreenKept())
    }

    // The picture comes before the console's word about it: one kept a moment earlier may be of that screen.
    @Test
    @Config(shadows = [SurfaceThere::class, CopyWorks::class])
    fun aPictureKeptJustBeforeTheWarningIsTakenBack() {
        openStream()
        showPicture()
        openMenuAndSave()
        assertTrue(lastScreenKept())
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        showBlocked(true)
        rule.waitUntil(5_000) { !lastScreenKept() }
    }

    // Back opens the menu, and Back again closes it before the picture is on the disk.
    @Test
    @Config(shadows = [SurfaceThere::class, CopyWorks::class])
    fun aPictureSavedAfterTheMenuClosedIsTakenBackToo() {
        openStream()
        showPicture()
        val save = slowDisk()
        openMenuAndSave()
        back()
        waitForTag(STREAM_MENU_TAG, present = false)
        save()
        assertTrue(lastScreenKept())
        ShadowSystemClock.advanceBy(Duration.ofMillis(500))
        showBlocked(true)
        letItSave()
        assertFalse(lastScreenKept())
    }

    private fun warnedWhileSaving(close: Boolean) {
        openStream()
        showPicture()
        val save = slowDisk()
        openMenuAndSave()
        if (close) back()
        waitForTag(STREAM_MENU_TAG, present = !close)
        showBlocked(true)
        save()
        assertFalse(lastScreenKept())
    }

    @Test
    @Config(shadows = [SurfaceThere::class, CopyWorks::class])
    fun aPictureWarnedAboutWhileItIsSavedIsNotKept() = warnedWhileSaving(close = false)

    @Test
    @Config(shadows = [SurfaceThere::class, CopyWorks::class])
    fun aPictureWarnedAboutWhileItIsSavedAfterTheMenuClosedIsNotKept() = warnedWhileSaving(close = true)

    @Test
    @Config(shadows = [SurfaceThere::class, CopyWorks::class])
    fun aPictureKeptLongBeforeTheWarningStays() {
        openStream()
        showPicture()
        openMenuAndSave()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        showBlocked(true)
        disconnect()
        assertTrue(lastScreenKept())
    }

    // Over, and the stream drops before anything new is drawn.
    @Test
    @Config(shadows = [SurfaceThere::class, CopyWorks::class])
    fun protectedContentToldOverJustBeforeTheStreamDropsIsNotKept() {
        openStream()
        showPicture()
        backend.sessions.single().events.onContentBlocked(true)
        showPicture()
        backend.sessions.single().events.onContentBlocked(false)
        backend.sessions.single().events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        rule.waitUntil(5_000) { coordinatorState() is SessionState.Reconnecting }
        rule.waitForIdle()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(12))
        openMenuAndSave()
        assertFalse(lastScreenKept())
    }

    // The surface goes on holding what it had while the stream is down.
    @Test
    @Config(shadows = [SurfaceThere::class, CopyWorks::class])
    fun protectedContentThereWhenTheStreamDroppedIsNotKept() {
        openStream()
        backend.sessions.single().frames = 100
        showBlocked(true)
        backend.sessions.single().events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        rule.waitUntil(5_000) { coordinatorState() is SessionState.Reconnecting }
        rule.waitForIdle()
        ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
        disconnect()
        assertFalse(lastScreenKept())
    }

    @Test
    @Config(shadows = [SurfaceThere::class, CopyWorks::class])
    fun protectedContentStaysUntilTheNextSessionShowsAPicture() {
        openStream()
        backend.sessions.single().frames = 100
        showBlocked(true)
        backend.sessions.single().events.onQuit(QuitReason.StreamConnectionRemoteDisconnected)
        rule.waitUntil(10_000) { backend.sessions.size == 2 }
        backend.sessions.last().events.onConnected() // and no frame
        rule.waitUntil(5_000) { RemotePlaySession.coordinator(rule.activity).stats.value?.contentBlocked == false }
        rule.waitForIdle()
        ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
        disconnect()
        assertFalse(lastScreenKept())
    }

    @Test
    @Config(shadows = [SurfaceThere::class, CopyWorks::class])
    fun protectedContentThatEndedLongAgoLetsTheLastScreenBeKept() {
        openStream()
        backend.sessions.single().frames = 100
        showBlocked(true)
        ShadowSystemClock.advanceBy(Duration.ofMinutes(5))
        showBlocked(false)
        rule.waitUntil(5_000) { backend.sessions.single().frames++; !RemotePlaySession.coordinator(rule.activity).pictureProtected }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(11))
        disconnect()
        assertTrue(lastScreenKept())
    }

    @Test
    fun theBillboardSaysThePictureTheLastSessionHad() {
        openStream()
        showPicture()
        disconnect()
        val last = LastSessionStore.create(RuntimeEnvironment.getApplication()).load(Ps5.id)!!
        assertEquals(StreamSettings().resolution.height, last.height)
        assertTrue("$last", last.fps > 0)
        waitForText(rule.activity.getString(R.string.picture_lines_fps, last.height, last.fps))
    }

    // A stream that stalls says 0 fps for some seconds before it is lost.
    @Test
    fun theFramesThatStoppedBeforeTheEndAreNotThePictureItHad() {
        openStream()
        showPicture()
        rule.waitUntil(5_000) { RemotePlaySession.coordinator(rule.activity).stats.value?.fps == 0.0 }
        rule.waitForIdle()
        disconnect()
        val last = LastSessionStore.create(RuntimeEnvironment.getApplication()).load(Ps5.id)!!
        assertTrue("$last", last.fps > 0)
    }

    // Lost in the middle of a second, its frames until then are not the picture either.
    @Test
    fun theSecondInWhichTheStreamWasLostIsNotThePictureItHad() {
        openStream()
        val stats = RemotePlaySession.coordinator(rule.activity).stats
        rule.waitUntil(5_000) { stats.value?.fps == 0.0 }
        for (frames in listOf(60, 59, 18, 0)) {
            backend.sessions.single().frames += frames
            rule.waitUntil(5_000) { stats.value?.fps == frames.toDouble() }
            rule.waitForIdle()
        }
        disconnect()
        assertEquals(59, LastSessionStore.create(RuntimeEnvironment.getApplication()).load(Ps5.id)!!.fps)
    }

    // The TV turned off mid-game ends the session at once, and the page says so only when it is seen again.
    @Test
    fun theHoursAwayAreNotHoursPlayed() {
        openStream()
        rule.mainClock.autoAdvance = false // no frames while the app is away
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.waitUntil(5_000) { rule.mainClock.scheduler.runCurrent(); coordinatorState().isOver }
        rule.mainClock.scheduler.runCurrent()
        val ended = System.currentTimeMillis()
        assertNotNull(LastSessionStore.create(RuntimeEnvironment.getApplication()).load(Ps5.id)) // Android may close the app before it is seen again
        Thread.sleep(50)
        rule.mainClock.autoAdvance = true
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitForTag(STREAM_SURFACE_TAG, present = false)
        val last = LastSessionStore.create(RuntimeEnvironment.getApplication()).load(Ps5.id)!!
        assertTrue("$last, ended at $ended", last.endedAt <= ended)
    }

    // Nor is the time it takes to close: the TV may sleep in it.
    @Test
    fun aSessionEndsWhenItIsLeftNotOnceItHasClosed() {
        val closing = CountDownLatch(1)
        backend.closing = closing
        openStream()
        rule.mainClock.autoAdvance = false
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.waitUntil(5_000) { rule.mainClock.scheduler.runCurrent(); coordinatorState() is SessionState.Stopping }
        rule.mainClock.scheduler.runCurrent()
        val left = System.currentTimeMillis()
        Thread.sleep(50)
        closing.countDown()
        rule.waitUntil(5_000) { rule.mainClock.scheduler.runCurrent(); coordinatorState().isOver }
        rule.mainClock.scheduler.runCurrent()
        rule.mainClock.autoAdvance = true
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitForTag(STREAM_SURFACE_TAG, present = false)
        val last = LastSessionStore.create(RuntimeEnvironment.getApplication()).load(Ps5.id)!!
        assertTrue("$last, left at $left", last.endedAt <= left)
    }

    @Test
    fun streamEndingShowsWhyOnTheBillboard() {
        openStream()
        backend.sessions.single().events.onQuit(QuitReason.StreamConnectionRemoteShutdown)
        waitForText(string(R.string.session_ended_console))
        waitForTag(STREAM_SURFACE_TAG, present = false)
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
    }
}

/** A keyboard or a remote that connects or drops mid-game: up to Android 16 an activity that does not handle it is recreated, which ends the session. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StreamDeviceChangeTest {
    @After fun tearDown() = RemotePlaySession.reset()

    @Test
    fun aKeyboardOrRemoteThatConnectsLeavesTheStreamAlone() {
        val backend = FakeBackend()
        RemotePlaySession.reset()
        remotePlayRepositoryFactory = { FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { registered += Ps5.id } }
        sessionBackendFactory = { backend }
        inputDevicesFactory = { NoPads }
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val coordinator = RemotePlaySession.coordinator(activity)
        fun until(what: () -> Boolean) {
            val end = System.nanoTime() + 5_000_000_000
            while (!what()) {
                assertTrue("timed out", System.nanoTime() < end)
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(10)
            }
        }
        coordinator.start(Ps5, StreamSettings())
        until { backend.sessions.isNotEmpty() }
        backend.sessions.single().events.onConnected()
        until { coordinator.state.value is SessionState.Streaming }

        val changes = mapOf<String, Configuration.() -> Unit>(
            "keyboard" to { keyboard = if (keyboard == Configuration.KEYBOARD_QWERTY) Configuration.KEYBOARD_NOKEYS else Configuration.KEYBOARD_QWERTY },
            "keyboardHidden" to { keyboardHidden = if (keyboardHidden == Configuration.KEYBOARDHIDDEN_YES) Configuration.KEYBOARDHIDDEN_NO else Configuration.KEYBOARDHIDDEN_YES },
            "navigation" to { navigation = if (navigation == Configuration.NAVIGATION_DPAD) Configuration.NAVIGATION_NONAV else Configuration.NAVIGATION_DPAD },
            "touchscreen" to { touchscreen = if (touchscreen == Configuration.TOUCHSCREEN_FINGER) Configuration.TOUCHSCREEN_NOTOUCH else Configuration.TOUCHSCREEN_FINGER },
        )
        for ((name, change) in changes) {
            controller.configurationChange(Configuration(activity.resources.configuration).apply(change))
            assertSame("$name recreated the activity", activity, controller.get())
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(SessionState.Streaming(Ps5), coordinator.state.value)
        assertFalse(backend.sessions.single().closed)
    }
}
