package io.github.nosferatuzodd7.orbislinktv.ui

import android.view.KeyEvent
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.transferEnabled
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The whole app, driven as a TV remote drives it (not in touch mode): where the focus goes when the screen changes
 * under it. A focused control that goes away hands the focus to the window, which gives it to the top bar.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class FocusStateAppTest {
    private val repository = FakeRemotePlayRepository()
    private val sala = Console("C0FFEE000010", "PS4 Sala", "192.0.2.10", ConsoleState.Ready, isPs5 = false, systemVersion = "08000000")

    init {
        remotePlayRepositoryFactory = { repository }
        transferEnabled = true
    }

    @After fun tearDown() {
        transferEnabled = BuildConfig.TRANSFER_ENABLED
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun focused(): String {
        rule.waitForIdle()
        val node = rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull() ?: return "<nothing>"
        return node.config.getOrNull(SemanticsProperties.Text)?.joinToString()
            ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "<unnamed>"
    }

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    /** As a remote: out of touch mode (the window re-homes a lost focus only then), OK through the window. */
    private fun remote() = rule.runOnUiThread {
        val decor = rule.activity.window.decorView
        val attachInfo = android.view.View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun ok() {
        rule.runOnUiThread {
            rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).requestFocus()
            rule.activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
            rule.activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        }
        rule.waitForIdle()
    }

    private val tabs get() = listOf(R.string.nav_consoles, R.string.nav_settings, R.string.nav_about).map(::string)

    // On a TV: the empty billboard's Receive from PC goes away when a search finds a console; the focus fell to the
    // top bar's Consoles tab, a control the user never moved to.
    @Test
    fun aSearchThatRemovesTheFocusedButtonDoesNotSendTheFocusToTheTopBar() {
        rule.waitUntil(5_000) { focused() == string(R.string.consoles_add_by_address) }
        remote()
        press(Key.DirectionRight)
        assertEquals(string(R.string.consoles_search_again), focused())
        repository.discoveryGate = CompletableDeferred()
        repository.discovered = Result.success(listOf(sala))
        ok() // Search again: the search waits
        press(Key.DirectionRight)
        assertEquals(string(R.string.receive_from_pc), focused())
        repository.discoveryGate!!.complete(Unit)
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasText(string(R.string.hero_register))).fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeBy(1_000)
        assertFalse("focus fell to the tab ${focused()}", focused() in tabs)
        assertEquals(string(R.string.hero_register), focused())
    }

    /** Settings, then Down through the categories to [category]'s row, then Right into its choices. */
    private fun openChoices(@StringRes category: Int) {
        rule.waitUntil(5_000) { focused() in PrimaryLabels.map(::string) }
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        rule.mainClock.advanceTimeBy(TAB_DEBOUNCE_MS)
        press(Key.DirectionDown)
        repeat(8) { if (!focused().startsWith(string(category))) press(Key.DirectionDown) }
        assertEquals(true, focused().startsWith(string(category)))
        press(Key.DirectionRight)
    }

    /** Along a row of chips: Right to its end, then Left. */
    private fun moveTo(label: String) {
        repeat(6) { if (focused() != label) press(Key.DirectionRight) }
        repeat(6) { if (focused() != label) press(Key.DirectionLeft) }
        assertEquals(label, focused())
    }

    // Verified: a new interface size lays the whole app out again at once; the chip pressed keeps the focus.
    @Test
    fun choosingAnInterfaceSizeKeepsTheFocusOnTheChip() {
        openChoices(R.string.settings_ui_size)
        remote()
        moveTo(string(R.string.ui_size_large))
        ok()
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(string(R.string.ui_size_large), focused())
        moveTo(string(R.string.ui_size_small))
        ok()
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(string(R.string.ui_size_small), focused())
    }

    // Verified: the background chips add and remove the choice groups below them; the accent recolours everything.
    @Test
    fun appearanceChoicesThatAddOrRemoveGroupsKeepTheFocusOnTheChip() {
        openChoices(R.string.settings_appearance)
        remote()
        press(Key.DirectionDown) // the theme is over them
        moveTo(string(R.string.accent_nova))
        ok()
        assertEquals(string(R.string.accent_nova), focused())
        press(Key.DirectionDown)
        moveTo(string(R.string.background_solid))
        ok() // the Orbit palette, motion and intensity groups go
        assertEquals(string(R.string.background_solid), focused())
        moveTo(string(R.string.background_orbit))
        ok() // and come back
        assertEquals(string(R.string.background_orbit), focused())
    }
}
