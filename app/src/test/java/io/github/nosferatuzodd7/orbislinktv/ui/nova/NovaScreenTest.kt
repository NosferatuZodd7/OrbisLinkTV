package io.github.nosferatuzodd7.orbislinktv.ui.nova

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.nova.DeviceCredential
import io.github.nosferatuzodd7.orbislinktv.nova.Scope
import io.github.nosferatuzodd7.orbislinktv.novasetup.withNova
import io.github.nosferatuzodd7.orbislinktv.novasetup.withoutNova
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The NOVA page with its real view model and client over an in-memory Bridge: pairing, status, events, focus. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NovaScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val transport = FakeNovaTransport()
    private val store = FakeNovaStore()

    @Before fun setUp() = withNova()
    @After fun tearDown() = withoutNova()

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }
    private fun assertFocused(@StringRes id: Int) = rule.onNode(isFocused()).assertTextEquals(string(id))
    private fun shown(text: String) = rule.onNodeWithText(text, substring = true).assertIsDisplayed()

    private fun show(): NovaViewModel {
        val viewModel = novaViewModel(rule.activity, transport, store, Dispatchers.Main.immediate)
        rule.setContent { OrbisLinkTvTheme { NovaRoute(viewModel, "Living room PS4") {} } }
        rule.waitForIdle()
        return viewModel
    }

    private fun typeCode(code: String) = code.forEach {
        press(listOf(Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)[it - '0'])
    }

    // From the keypad's "1" key to OK and press it.
    private fun okKeypad() {
        repeat(3) { press(Key.DirectionDown) }
        repeat(2) { press(Key.DirectionRight) }
        rule.onNode(isFocused()).assertTextEquals(string(R.string.keypad_ok))
        press(Key.DirectionCenter)
    }

    @Test
    fun pairingWithTheCodeOnTheKeypadShowsTheStatusAndTheEvents() {
        show()
        shown(string(R.string.nova_title, "Living room PS4"))
        shown(string(R.string.nova_experimental))
        shown(string(R.string.nova_state_connected))
        assertFocused(R.string.nova_pair)

        press(Key.DirectionCenter)
        rule.onNode(isFocused()).assertTextEquals("1") // the keypad's first key
        shown(string(R.string.nova_code_help))
        typeCode("123456")
        shown("123456")
        okKeypad()

        // Paired: the credential went to the store only, then login, the subscription and the three reads.
        assertEquals("dev-1", store.credential?.deviceId)
        assertEquals(
            listOf("auth.pair.begin", "auth.pair.complete", "auth.login", "events.subscribe", "system.getInfo", "system.getStatus", "system.getHealth"),
            transport.methods,
        )
        assertFocused(R.string.nova_refresh)
        shown(string(R.string.nova_state_ready))
        shown("11.00")
        shown("ps4")
        shown("1.2.3")
        shown("NOVA 0.1.1")
        shown(string(R.string.nova_health_degraded))
        shown(string(R.string.nova_uptime_value, 1, 30))
        shown(string(R.string.nova_events_empty))

        transport.deliver(event("game.started", "e-1", """{"title_id":"TEST00001"}"""))
        transport.deliver(event("system.warning", "e-2", """{"message":"Storage low"}"""))
        rule.waitForIdle()
        shown("game.started")
        shown("TEST00001")
        shown("system.warning")
        shown("Storage low")
        rule.onAllNodesWithText("10:15:42").assertCountEquals(2)
    }

    @Test
    fun aWrongCodeIsSaidAndTheKeypadStaysWithNothingStored() {
        transport.route = { method, id -> if (method == "auth.pair.complete") error(id, "UNAUTHENTICATED") else happyPath(method, id) }
        show()
        press(Key.DirectionCenter)
        typeCode("000000")
        okKeypad()

        shown(string(R.string.nova_error_wrong_code))
        assertNull(store.credential)
        assertFalse("auth.login" in transport.methods)
        // The code was cleared, and the keypad is still there for the next try.
        shown(string(R.string.nova_code_help))
        rule.onNode(isFocused()).assertTextEquals(string(R.string.keypad_ok))
    }

    @Test
    fun anExpiredPairingAsksToPairAgain() {
        transport.route = { method, id -> if (method == "auth.pair.complete") error(id, "NOT_FOUND") else happyPath(method, id) }
        show()
        press(Key.DirectionCenter)
        typeCode("123456")
        okKeypad()
        shown(string(R.string.nova_error_expired))
        assertFocused(R.string.nova_pair)
    }

    @Test
    fun aPairedTvLogsInStraightAway() {
        store.credential = DeviceCredential("dev-1", TEST_SECRET, setOf(Scope.READ_SYSTEM))
        show()
        assertFalse("auth.pair.begin" in transport.methods)
        assertFocused(R.string.nova_refresh)
        shown("11.00")
    }

    @Test
    fun aPairingTheConsoleDroppedAsksToPairAgain() {
        store.credential = DeviceCredential("dev-1", TEST_SECRET, setOf(Scope.READ_SYSTEM))
        transport.route = { method, id -> if (method == "auth.login") error(id, "UNAUTHENTICATED") else happyPath(method, id) }
        show()
        shown(string(R.string.nova_error_unpaired))
        assertFocused(R.string.nova_pair)
    }

    @Test
    fun fieldsThisPairingMayNotReadSayNotAvailable() {
        store.credential = DeviceCredential("dev-1", TEST_SECRET, setOf(Scope.READ_SYSTEM))
        transport.route = { method, id -> if (method.startsWith("system.")) error(id, "PERMISSION_DENIED") else happyPath(method, id) }
        show()
        assertFocused(R.string.nova_refresh)
        shown("1.2.3") // the Bridge version still comes from the hello
        rule.onNodeWithText(string(R.string.nova_firmware)).assertIsDisplayed()
    }

    @Test
    fun aLostConnectionOffersToTryAgainAndReconnects() {
        store.credential = DeviceCredential("dev-1", TEST_SECRET, setOf(Scope.READ_SYSTEM))
        show()
        assertFocused(R.string.nova_refresh)
        transport.drop()
        rule.waitForIdle()
        shown(string(R.string.nova_error_unreachable))
        assertFocused(R.string.payloads_retry)

        press(Key.DirectionCenter)
        rule.waitForIdle()
        assertFocused(R.string.nova_refresh)
        shown(string(R.string.nova_state_ready))
    }
}
