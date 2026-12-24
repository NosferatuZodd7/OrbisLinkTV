// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.trophies

import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyRead
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyStep
import io.github.nosferatuzodd7.orbislinktv.trophies.Unsupported
import io.github.nosferatuzodd7.orbislinktv.trophies.UserTrophies
import io.github.nosferatuzodd7.orbislinktv.ui.PivotBringIntoView
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetDim
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Underlay
import io.github.nosferatuzodd7.orbislinktv.ui.trophies.TrophyExamples.done
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The vault's screens with example data and only the remote: where the focus goes, what Back does, and every state. */
@OptIn(ExperimentalTestApi::class, ExperimentalFoundationApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TrophiesScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf<TrophiesState>(TrophiesState.Reading())
    private val pictures = FakePictures()
    private var retries = 0
    private var left = 0

    /** [state] in the vault, under the top bar's room, as in the app. */
    private fun show(shown: TrophiesState, isPs5: Boolean = false) {
        state = shown
        rule.setContent {
            OrbisLinkTvTheme {
                CompositionLocalProvider(LocalBringIntoViewSpec provides PivotBringIntoView) {
                    Box(Modifier.padding(start = 48.dp, end = 48.dp, top = 99.dp, bottom = 27.dp)) {
                        TrophiesScreen("Sala PS4", isPs5, state, pictures, onRetry = { retries++ }, onDone = { left++ })
                    }
                }
            }
        }
    }

    private fun press(key: Key) {
        rule.onNode(isFocused()).performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun focused(): String {
        rule.waitForIdle()
        val node = rule.onAllNodes(isFocused()).fetchSemanticsNodes().singleOrNull() ?: return "<nothing>"
        return node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "<unnamed>"
    }

    private fun string(id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun shown(text: String) = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun assertFocused(start: String) = focused().let { assertTrue(it, it.startsWith(start)) }

    @Test
    fun oneUserGoesStraightToTheirGamesInTheirOrder() {
        show(done(TrophyExamples.playerOne))
        assertTrue(shown(string(R.string.trophies_title, "Sala PS4")))
        assertTrue(shown("PlayerOne"))
        assertFocused("Aventura de Exemplo")
        press(Key.DirectionRight)
        assertFocused("Corrida de Exemplo")
        press(Key.DirectionDown)
        assertFocused("Quebra-Cabeças de Exemplo")
        // Nothing of the vault's own to go back to: the page's Back is the app's.
        assertFalse(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
    }

    @Test
    fun severalUsersAreChosenFromAndBackLandsOnTheOneLeft() {
        show(done(TrophyExamples.playerTwo, TrophyExamples.playerOne, TrophyExamples.playerThree))
        assertFocused("PlayerTwo")
        press(Key.DirectionRight)
        assertFocused("PlayerOne")
        press(Key.DirectionCenter)
        assertFocused("Aventura de Exemplo")
        back()
        assertFocused("PlayerOne")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertTrue(shown(string(R.string.trophies_user_empty)))
        assertEquals(string(R.string.payloads_back), focused())
        press(Key.DirectionCenter)
        assertFocused("PlayerThree")
        assertEquals(0, left)
    }

    @Test
    fun aUserWhoseListCouldNotBeReadIsNamedAsSkippedNotDropped() {
        show(done(TrophyExamples.playerOne, TrophyExamples.playerTwo))
        press(Key.DirectionRight)
        assertFocused("PlayerTwo")
        assertTrue(focused(), focused().contains(string(R.string.trophies_unread)))
        press(Key.DirectionCenter)
        assertTrue(shown(string(R.string.trophies_user_unread, "PlayerTwo")))
        assertEquals(string(R.string.payloads_retry), focused())
        press(Key.DirectionCenter)
        assertEquals(1, retries)
        back()
        assertFocused("PlayerTwo")
    }

    @Test
    fun theOnlyUserUnreadSaysSoAndBackLeaves() {
        show(done(TrophyExamples.playerTwo))
        assertTrue(shown(string(R.string.trophies_user_unread, "PlayerTwo")))
        assertEquals(string(R.string.payloads_retry), focused())
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(1, left)
    }

    @Test
    fun backGoesFromATrophyToItsCardToItsGame() {
        show(done(TrophyExamples.playerOne))
        repeat(3) { press(Key.DirectionRight) }
        press(Key.DirectionDown)
        press(Key.DirectionLeft)
        assertFocused("Jogo de Exemplo")
        press(Key.DirectionCenter)
        assertFocused("Tudo de Exemplo")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(string(R.string.sheet_close), focused())
        for (key in listOf(Key.DirectionLeft, Key.DirectionUp, Key.DirectionDown, Key.DirectionRight)) press(key) // it stays in the sheet
        assertEquals(string(R.string.sheet_close), focused())
        press(Key.DirectionCenter)
        assertFocused("Primeiros Passos")
        press(Key.DirectionCenter)
        back()
        assertFocused("Primeiros Passos")
        back()
        assertFocused("Jogo de Exemplo")
    }

    @Test
    fun farDownALongListBackFindsItsCardAndOnlyWhatIsShownIsAskedFor() {
        show(done(TrophyExamples.playerOne.copy(games = listOf(TrophyExamples.many(300)))))
        press(Key.DirectionCenter)
        val before = pictures.asked.size
        assertTrue("$before pictures asked for", before < 30)
        repeat(9) { press(Key.DirectionDown) }
        assertFocused("Troféu 27")
        press(Key.DirectionCenter)
        back()
        assertFocused("Troféu 27")
        press(Key.DirectionDown) // the focus is not pulled back to the card it returned to
        assertFocused("Troféu 30")
        assertTrue("${pictures.asked.size} pictures asked for", pictures.asked.size < 60)
    }

    @Test
    fun aHiddenTrophyStaysHiddenUntilAsked() {
        val secret = TrophyExamples.secret
        val art = TrophyArt(TrophyExamples.exampleGame.npCommId, secret.id)
        fun revealed() = shown(secret.name) || shown(secret.detail) || art in pictures.asked
        show(done(TrophyExamples.playerOne.copy(games = listOf(TrophyExamples.exampleGame))))
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        assertFocused(string(R.string.trophies_hidden))
        assertTrue(focused(), focused().contains(string(R.string.trophies_silver))) // its grade is no secret
        assertFalse(revealed())
        press(Key.DirectionCenter)
        assertEquals(string(R.string.trophies_show), focused())
        assertFalse(revealed())
        press(Key.DirectionCenter)
        assertTrue(shown(secret.name) && shown(secret.detail) && art in pictures.asked)
        assertEquals(string(R.string.sheet_close), focused())
        press(Key.DirectionCenter)
        assertFocused(string(R.string.trophies_hidden))
        assertFalse(shown(secret.name))
        // One already earned is no longer hidden.
        repeat(2) { press(Key.DirectionDown) }
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        assertFocused("Noite Clara")
    }

    @Test
    fun gradesAndEarnedAreInWords() {
        show(done(TrophyExamples.playerOne.copy(games = listOf(TrophyExamples.exampleGame))))
        val words = listOf(R.string.trophies_platinum to "0 of 1", R.string.trophies_gold to "1 of 2", R.string.trophies_silver to "1 of 3", R.string.trophies_bronze to "3 of 4")
            .map { (grade, count) -> "${string(grade)} $count" }
        for (text in words) assertEquals(text, 1, rule.onAllNodesWithContentDescription(text, useUnmergedTree = true).fetchSemanticsNodes().size)
        press(Key.DirectionCenter)
        for (text in words) assertTrue(text, shown(text))
        assertTrue(focused(), focused().endsWith("${string(R.string.trophies_platinum)}  ·  ${string(R.string.trophies_not_earned)}"))
        press(Key.DirectionRight)
        assertTrue(focused(), focused().endsWith("${string(R.string.trophies_bronze)}  ·  May 3, 2026"))
        press(Key.DirectionRight) // earned, the console gives no date
        assertTrue(focused(), focused().endsWith("${string(R.string.trophies_bronze)}  ·  ${string(R.string.trophies_earned)}"))
    }

    @Test
    fun whileReadingItSaysWhatIsReadAndBackIsFocused() {
        show(TrophiesState.Reading())
        assertTrue(shown(string(R.string.trophies_reading)))
        assertTrue(shown(string(R.string.trophies_reading_start))) // also while the last read stops
        assertEquals(string(R.string.payloads_back), focused())
        state = TrophiesState.Reading(TrophyStep(1, 2))
        assertEquals(string(R.string.payloads_back), focused())
        assertTrue(shown("User 1 of 2"))
        state = TrophiesState.Reading(TrophyStep(2, 2, 12, 48))
        rule.waitForIdle()
        assertTrue(shown("User 2 of 2  ·  game 12 of 48"))
        press(Key.DirectionCenter)
        assertEquals(1, left)
        state = done(TrophyExamples.playerOne)
        assertFocused("Aventura de Exemplo")
    }

    @Test
    fun aConsoleWithNoListSaysSo() {
        show(done())
        assertTrue(shown(string(R.string.trophies_none)))
        assertEquals(string(R.string.payloads_back), focused())
        press(Key.DirectionCenter)
        assertEquals(1, left)
    }

    // A read so quick that "Reading" was never drawn: what was open belongs to the last read's lists.
    @Test
    fun anotherReadStartsAgainFromItsOwnFirstList() {
        show(done(TrophyExamples.playerThree, TrophyExamples.playerOne))
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        state = done(TrophyExamples.playerThree)
        assertEquals(string(R.string.payloads_back), focused())
        assertTrue(shown(string(R.string.trophies_user_empty)))
        state = done(TrophyExamples.playerTwo)
        assertEquals(string(R.string.payloads_retry), focused())
    }

    @Test
    fun aConsoleLostWithATrophyOpenShowsTheMessageAndThenGoesBack() {
        show(done(TrophyExamples.playerOne))
        press(Key.DirectionCenter)
        press(Key.DirectionCenter)
        state = TrophiesState.Done(TrophyRead.ConsoleLost)
        assertEquals(string(R.string.payloads_retry), focused())
        assertTrue(shown(string(R.string.trophies_lost)))
        assertFalse(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
        press(Key.DirectionCenter)
        assertEquals(1, retries)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(1, left)
    }

    @Test
    fun aPs5SaysItIsNotTriedYetAndThatPs4GamesAreNotSupported() {
        show(done(TrophyExamples.ps5User, TrophyExamples.ps4OnlyUser), isPs5 = true)
        assertTrue(shown(string(R.string.trophies_ps5_test)))
        press(Key.DirectionCenter)
        assertTrue(shown(string(R.string.trophies_ps5_test)))
        assertTrue(shown(string(R.string.trophies_ps4_on_ps5)))
        assertTrue(shown("2 games could not be read"))
        back()
        press(Key.DirectionRight)
        assertTrue(focused(), focused().contains(string(R.string.trophies_card_ps4))) // short: a card cuts the whole sentence
        press(Key.DirectionCenter)
        assertTrue(shown(string(R.string.trophies_ps4_on_ps5)))
        assertFalse(shown(string(R.string.trophies_user_empty)))
        assertEquals(string(R.string.payloads_back), focused())
    }

    @Test
    fun aUserWithSomeGamesUnreadCanBeReadAgainFromTheirPage() {
        show(done(TrophyExamples.ps5User), isPs5 = true)
        assertFocused("Aventura de Exemplo") // the games first
        press(Key.DirectionUp)
        assertEquals(string(R.string.payloads_retry), focused())
        press(Key.DirectionCenter)
        assertEquals(1, retries)
        press(Key.DirectionDown)
        assertTrue(focused(), focused().contains("de Exemplo"))
        state = done(TrophyExamples.playerOne)
        rule.waitForIdle()
        assertFalse(shown(string(R.string.payloads_retry)))
    }

    /** What Try again shows of [kept] while it reads, and [users] as what came of it. */
    private fun again(kept: TrophiesState.Done, step: TrophyStep? = null) = TrophiesState.Reading(step, kept)
    private fun came(kept: TrophiesState.Done, vararg users: UserTrophies) = kept.copy(read = TrophyRead.Users(users.toList()))

    // The list stays, with the focus on the card it came from, and on the same game when more come before it.
    @Test
    fun tryAgainKeepsTheListAndTheFocusOnItsGame() {
        val kept = done(TrophyExamples.ps5User)
        show(kept, isPs5 = true)
        press(Key.DirectionRight)
        press(Key.DirectionUp)
        assertEquals(string(R.string.payloads_retry), focused())
        press(Key.DirectionCenter)
        assertEquals(1, retries)
        state = again(kept, TrophyStep(1, 1, 1, 2))
        assertFocused("Corrida de Exemplo")
        assertFalse(shown(string(R.string.payloads_retry)))
        assertFalse(shown("2 games could not be read"))
        assertTrue(shown(string(R.string.trophies_reading)) && shown("game 1 of 2"))

        // It failed again: the same list, its message and its button, and nothing pressed by itself.
        state = kept
        assertFocused("Corrida de Exemplo")
        assertTrue(shown(string(R.string.payloads_retry)) && shown("2 games could not be read"))
        assertEquals(1, retries)

        state = again(kept)
        rule.waitForIdle()
        val more = (1..12).map { TrophyExamples.game("NPWR0010${it}_00", "Aaa $it", emptyList()) }
        state = came(kept, TrophyExamples.ps5User.copy(games = more + TrophyExamples.ps5User.games, skipped = 0))
        assertFocused("Corrida de Exemplo")
        assertFalse(shown(string(R.string.payloads_retry)))
        press(Key.DirectionLeft)
        assertFocused("Aventura de Exemplo")
    }

    @Test
    fun aGameOpenedDuringTryAgainStaysOpenAndBackLandsOnIt() {
        val kept = done(TrophyExamples.playerThree, TrophyExamples.ps5User)
        show(kept, isPs5 = true)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        state = again(kept)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        assertFocused("Primeiros Passos")
        state = came(kept, TrophyExamples.playerThree, TrophyExamples.ps5User.copy(games = listOf(TrophyExamples.many(3)) + TrophyExamples.ps5User.games, skipped = 1))
        assertFocused("Primeiros Passos")
        back()
        assertFocused("Corrida de Exemplo")
        back()
        assertFocused("PlayerOne")
    }

    @Test
    fun aUserWithNothingReadIsReadAgainInPlace() {
        val kept = done(TrophyExamples.playerOne, TrophyExamples.playerTwo)
        show(kept)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionCenter)
        assertEquals(1, retries)
        state = again(kept, TrophyStep(2, 2))
        assertEquals(string(R.string.payloads_back), focused())
        assertTrue(shown("User 2 of 2") && !shown(string(R.string.trophies_user_unread, "PlayerTwo")))
        state = kept
        assertEquals(string(R.string.payloads_retry), focused())
        state = again(kept)
        rule.waitForIdle()
        state = came(kept, TrophyExamples.playerOne, TrophyExamples.playerTwo.copy(games = listOf(TrophyExamples.exampleGame), skipped = 0))
        assertFocused("Jogo de Exemplo")
        back()
        assertFocused("PlayerTwo")
    }

    @Test
    fun leavingTheUserDuringTryAgainDoesNotPullTheFocusBack() {
        val kept = done(TrophyExamples.ps5User, TrophyExamples.playerThree)
        show(kept, isPs5 = true)
        press(Key.DirectionCenter)
        state = again(kept)
        back()
        assertFocused("PlayerOne")
        press(Key.DirectionRight)
        state = came(kept, TrophyExamples.ps5User.copy(skipped = 0), TrophyExamples.playerThree)
        assertFocused("PlayerThree")
    }

    @Test
    fun aBuildWithoutThePs5ReaderSaysSo() {
        show(TrophiesState.Done(TrophyRead.NotSupported(Unsupported.PS5_NOT_IN_THIS_BUILD)), isPs5 = true)
        assertTrue(shown(string(R.string.trophies_ps5_build)))
        assertFalse(shown(string(R.string.trophies_ps5_test)))
        assertEquals(string(R.string.payloads_back), focused())
    }

    @Test
    fun aGameWithNoTrophiesListedStillHasAWayBack() {
        show(done(TrophyExamples.playerOne.copy(games = listOf(TrophyExamples.game("NPWR00006_00", "", emptyList())))))
        assertFocused("NPWR00006_00") // no name on the console: the set's ID
        press(Key.DirectionCenter)
        assertEquals(string(R.string.payloads_back), focused())
        press(Key.DirectionCenter)
        assertFocused("NPWR00006_00")
    }

    // Not what a console without lists says: this one was not seen.
    @Test
    fun usersThatCouldNotBeListedAreSaidToBeUnread() {
        show(TrophiesState.Done(TrophyRead.Unread))
        assertTrue(shown(string(R.string.trophies_users_unread)))
        assertFalse(shown(string(R.string.trophies_none)))
        assertEquals(string(R.string.payloads_retry), focused())
        press(Key.DirectionCenter)
        assertEquals(1, retries)
    }

    // Text has no width in these tests (no native graphics), so the lines it wraps to on a TV are put in.
    private val wrappedGame = TrophyExamples.wordyGame.run {
        copy(name = name.chunked(40).joinToString("\n"), trophies = trophies.map { it.copy(name = it.name.chunked(18).joinToString("\n"), detail = it.detail.chunked(30).joinToString("\n")) })
    }

    // It opens on the trophy's name with Close under it; the text takes no focus, so Up and Down scroll it.
    @Test
    fun aSheetTallerThanTheScreenScrollsWithUpAndDown() {
        RuntimeEnvironment.setFontScale(1.3f)
        show(done(TrophyExamples.playerOne.copy(games = listOf(wrappedGame))))
        repeat(2) { press(Key.DirectionCenter) }
        assertEquals(string(R.string.sheet_close), focused())
        fun whole(what: SemanticsMatcher) = rule.onNode(what, useUnmergedTree = true).fetchSemanticsNode().let { it.boundsInRoot.height >= it.size.height } // not clipped
        val name = hasText(wrappedGame.trophies[0].name) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        val end = hasText(string(R.string.trophies_earned))
        assertTrue(whole(name) && whole(isFocused()))
        assertFalse("the example no longer overflows", whole(end))
        repeat(6) { press(Key.DirectionDown) }
        assertTrue(whole(end) && whole(isFocused()))
        assertFalse(whole(name))
        repeat(6) { press(Key.DirectionUp) }
        assertTrue(whole(name) && whole(isFocused()))
        assertEquals(string(R.string.sheet_close), focused())
        press(Key.DirectionCenter)
        assertFocused(wrappedGame.trophies[0].name)
    }

    // A control that fits is shown whole, with room for its growth and ring; a small one still goes to 30%.
    // 355 px in 487: a trophy's card under a two-line name with text at 1.3, which ScreenshotTest checks on the screen itself.
    @Test
    fun thePivotNeverCutsAControlThatFits() {
        fun top(offset: Float, size: Float, view: Float) = offset - PivotBringIntoView.calculateScrollDistance(offset, size, view)
        assertEquals(300f, top(offset = 900f, size = 100f, view = 1000f), 0.01f)
        val large = top(offset = 400f, size = 355f, view = 487f)
        assertTrue("$large", large > 355 * 0.03f + 10 && large + 355 * 1.03f + 10 < 487)
        assertEquals(large, top(large, 355f, 487f), 0.01f) // and there it stays
        assertEquals(11.5f, top(offset = 100f, size = 450f, view = 500f), 0.01f) // hardly fits: grown, the same room above and below
        assertEquals(0f, top(offset = 50f, size = 600f, view = 487f), 0.01f)
    }

    // The sheet dims the whole window, not only the page's part of it under the top bar.
    @Test
    fun theSheetCoversTheWholeWindow() {
        show(done(TrophyExamples.playerOne))
        repeat(2) { press(Key.DirectionCenter) }
        val dimmed = SemanticsMatcher("the sheet's dim") { it.config.getOrNull(Underlay) == listOf<Color>(SheetDim) }
        val window = rule.activity.window.decorView
        assertEquals(Rect(0f, 0f, window.width.toFloat(), window.height.toFloat()), rule.onNode(dimmed, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot)
    }
}
