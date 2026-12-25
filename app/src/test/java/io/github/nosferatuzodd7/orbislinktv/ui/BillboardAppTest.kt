package io.github.nosferatuzodd7.orbislinktv.ui

import android.graphics.Bitmap
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.core.view.children
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.session.PreviewStore
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps4
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusShown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The app as it starts: on the billboard's primary slot, focused and shown as focused, with a top bar that behaves the same however a control is reached. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class BillboardAppTest {
    init {
        remotePlayRepositoryFactory = { FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4))).apply { registered += Ps5.id } }
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun string(@StringRes id: Int) = rule.activity.getString(id)

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun barHidden() = rule.onNode(SemanticsMatcher.keyIsDefined(TopBarHidden)).fetchSemanticsNode().config.getOrNull(TopBarHidden)

    private fun assertFocusShown() = rule.onNode(isFocused()).assert(SemanticsMatcher.expectValue(FocusShown, true))

    private fun tileOf(name: String) = rule.onAllNodes(isFocused() and hasContentDescription("$name, ", substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun theAppStartsOnPlayShownAsFocusedAndDownFromTheBarComesBackToIt() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        assertFocusShown()
        val atLaunch = barHidden()

        press(Key.DirectionUp)
        assertEquals(string(R.string.nav_consoles), rule.focusedLabel())
        assertEquals(false, barHidden())
        press(Key.DirectionDown)
        assertEquals(string(R.string.hero_play), rule.focusedLabel())
        assertFocusShown()
        assertEquals(atLaunch, barHidden())
    }

    @Test
    fun theBarIsInTheSameStateOnTheFirstTileWhetherReachedDirectlyOrBackFromSearchAgain() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        press(Key.DirectionDown)
        assertEquals(true, tileOf(Ps5.name))
        rule.waitForIdle()
        val direct = barHidden()

        repeat(6) { if (rule.focusedLabel() != string(R.string.consoles_search_again)) press(Key.DirectionRight) }
        assertEquals(string(R.string.consoles_search_again), rule.focusedLabel())
        press(Key.DirectionCenter)
        rule.waitForIdle()
        repeat(6) { if (!tileOf(Ps5.name)) press(Key.DirectionLeft) }
        assertEquals(true, tileOf(Ps5.name))
        rule.waitForIdle()
        assertEquals(direct, barHidden())
        assertEquals(true, direct) // the row sits below the actions: the bar makes way for it
    }

    /** Through the activity, as a device sends it. */
    private fun shoulder(keyCode: Int) {
        rule.runOnUiThread {
            rule.activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            rule.activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
        rule.mainClock.advanceTimeBy(1_000)
    }

    private fun settingsShown() = rule.onAllNodesWithText(string(R.string.settings_controllers)).fetchSemanticsNodes().isNotEmpty()

    // The next page would open under the sheet, with no focus.
    @Test
    fun theShoulderButtonsDoNothingWhileASheetCoversThePage() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        repeat(6) { if (rule.focusedLabel() != string(R.string.hero_more)) press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        val first = rule.focusedLabel()
        shoulder(KeyEvent.KEYCODE_BUTTON_R1)
        assertEquals(first, rule.focusedLabel())
        repeat(8) { if (rule.focusedLabel() != string(R.string.console_forget)) press(Key.DirectionDown) }
        press(Key.DirectionCenter)
        shoulder(KeyEvent.KEYCODE_BUTTON_R1)
        assertEquals(string(R.string.consoles_add_cancel), rule.focusedLabel())
        assertFalse(settingsShown())
    }

    // After the launch, or a visit to the bar, the bar remembers its Consoles tab: the focus was sent there, and that opened it again.
    @Test
    fun aShoulderButtonFromThePageOpensTheNextTabForGood() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        rule.upToTopBar()
        press(Key.DirectionDown)
        assertEquals(string(R.string.hero_play), rule.focusedLabel())
        shoulder(KeyEvent.KEYCODE_BUTTON_R1)
        assertTrue(settingsShown())
        assertEquals(string(R.string.nav_settings), rule.focusedLabel())
    }

    private fun videos(view: View = rule.activity.window.decorView): Int =
        if (view is SurfaceView) 1 else (view as? ViewGroup)?.children?.sumOf { videos(it) } ?: 0

    private fun waitForVideos(count: Int) = rule.waitUntil(5_000) { rule.mainClock.advanceTimeBy(100); videos() == count }

    // It would hold a decoder for a picture that nobody sees.
    @Test
    fun theOrbitVideoStopsWhileTheLastScreenPlayedCoversIt() {
        rule.waitUntil(5_000) { rule.focusedLabel() == string(R.string.hero_play) }
        waitForVideos(1)
        PreviewStore.create(rule.activity).saveSnapshot(Ps5.id, Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888))
        shoulder(KeyEvent.KEYCODE_BUTTON_R1)
        shoulder(KeyEvent.KEYCODE_BUTTON_L1)
        waitForVideos(0)
        shoulder(KeyEvent.KEYCODE_BUTTON_R1)
        waitForVideos(1)
    }
}
