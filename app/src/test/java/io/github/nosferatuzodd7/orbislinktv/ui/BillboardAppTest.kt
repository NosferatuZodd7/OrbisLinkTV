package io.github.nosferatuzodd7.orbislinktv.ui

import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps4
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusShown
import org.junit.Assert.assertEquals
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
}
