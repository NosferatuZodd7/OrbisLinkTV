// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.theme

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import io.github.nosferatuzodd7.orbislinktv.session.PreviewStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesError
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesEvents
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesScreen
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesUiState
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SelectedConsole
import org.junit.rules.TemporaryFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ThemesTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val temp = TemporaryFolder()

    private val console = Console("A1B2C3D4E5F0", "Sala PS4", "192.0.2.10", ConsoleState.Ready, isPs5 = false, systemVersion = "09000000")
    private val found = ConsolesUiState(listOf(console), registeredIds = setOf(console.id), selected = SelectedConsole(console.id))

    private val themes = Theme.entries.mapNotNull { theme -> theme.colors?.let { theme to it } }

    private fun contrast(a: Color, b: Color): Float = (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)

    /** The brightest the backdrop gets ([ThemeBackdrop]): a hexagon's line at the top right, the light at its corner. */
    private fun brightest(theme: Theme, c: OrbisColors) = when (theme) {
        Theme.Tactical -> c.accent.copy(alpha = 0.59f * HexagonLight)
        Theme.Ember -> EmberLight
        else -> BloomLight
    }.compositeOver(c.background)

    @Test
    fun everyTextOfAThemeHoldsItsContrastOnEverySurface() {
        val failures = mutableListOf<String>()
        for ((theme, c) in themes) {
            fun check(what: String, text: Color, on: Color, least: Float = 4.5f) {
                val ratio = contrast(text.compositeOver(on), on)
                println("%-9s %-26s %.2f".format(theme, what, ratio))
                if (ratio < least) failures += "$theme: $what is %.2f:1, under $least".format(ratio)
            }
            val surfaces = mapOf("background" to c.background, "backdrop's brightest" to brightest(theme, c), "card" to c.panel, "dialog" to c.panelAlt, "button" to c.glass, "sheet's foot" to c.foot, "chosen" to c.chosen)
            val texts = mapOf("text" to c.text, "muted" to c.textMuted, "danger" to c.danger, "error" to c.error, "warning" to c.warn, "good" to c.ok, "button's words" to c.control)
            for ((on, surface) in surfaces) for ((name, text) in texts) check("$name on $on", text, surface)
            if (theme == Theme.Tactical) check("page title", c.title, brightest(theme, c))
            check("focused words", c.onFocus, c.focus)
            check("focused words' second line", c.onFocus.copy(alpha = c.second), c.focus)
            for ((on, surface) in surfaces) check("ring on $on", c.ring, surface, 3f)
            check("ring by its fill", c.ring, c.focus, 1.3f)
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun capitalsAreDrawnNeverWrittenAndANameIsAsItsOwnerWroteIt() {
        val type = typography(UiSize.Medium, Theme.Tactical)
        val title = type.headlineMedium.naming("Payloads · Sala", "Sala")
        assertEquals("Payloads · Sala", title.text)
        assertEquals(listOf(11 to 15), title.spanStyles.map { it.start to it.end })
        assertNotEquals(type.headlineMedium.fontFamily, type.headlineMedium.asWritten().fontFamily)
        assertEquals("the app's own look has one face for both", emptyList<Any>(), typography(UiSize.Medium).headlineMedium.naming("Payloads · Sala", "Sala").spanStyles)
    }

    @Test
    fun aThemeKeepsTheSizesOfTheApp() {
        for (size in UiSize.entries) for ((theme, _) in themes) {
            fun sizes(of: androidx.tv.material3.Typography) = with(of) {
                listOf(displayLarge, displayMedium, displaySmall, headlineMedium, headlineSmall, titleLarge, titleMedium, titleSmall, bodyLarge, bodyMedium, bodySmall, labelLarge, labelMedium, labelSmall).map { it.fontSize to it.lineHeight }
            }
            assertEquals(sizes(typography(size)), sizes(typography(size, theme)))
        }
    }

    @Test
    fun aTacticalSignIsNotReadAloud() {
        rule.setContent { OrbisLinkTvTheme(appearance = Appearance(theme = Theme.Tactical)) { PageTitle("Settings", Sign.Settings) } }
        rule.onNodeWithText("Settings").assertExists()
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).assertCountEquals(1)
    }

    /** The last thing shown is a scene that stands beside the hero, over no text and no control; its library does not load here, and nothing else changes. */
    @Test
    fun theSceneStandsWhereNothingIsReadOrPressed() {
        var size by mutableStateOf(UiSize.Medium)
        var state by mutableStateOf(found)
        rule.setContent { OrbisLinkTvTheme(size, Appearance(theme = Theme.Ember)) { ConsolesScreen(state, object : ConsolesEvents {}) } }
        for (each in UiSize.entries) for (next in listOf(found, ConsolesUiState(), ConsolesUiState(searchError = ConsolesError.entries.first()))) {
            size = each
            state = next
            rule.waitForIdle()
            val scene = rule.onNodeWithTag(SCENE_TAG).fetchSemanticsNode().boundsInRoot
            assertTrue("$each: $scene", scene.width > 0 && scene.height > 0)
            val others = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) or hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
            assertEquals("$each", emptyList<String>(), others.filter { it.boundsInRoot.overlaps(scene) }.map { "${it.config.getOrNull(SemanticsProperties.Text)} ${it.boundsInRoot}" })
        }
    }

    @Test
    fun theSceneGivesItsPlaceToALastScreenAndGoesWhenItIsOffOrTheThemeHasNone() {
        val previews = PreviewStore(temp.root)
        var look by mutableStateOf(Appearance(theme = Theme.Bloom))
        var state by mutableStateOf(found)
        rule.setContent { OrbisLinkTvTheme(appearance = look) { ConsolesScreen(state, object : ConsolesEvents {}, previews = previews) } }
        fun scenes() = rule.onAllNodesWithTag(SCENE_TAG).fetchSemanticsNodes().size
        assertEquals(1, scenes())
        for (without in listOf(look.copy(scene = false), Appearance(theme = Theme.Tactical), Appearance())) {
            look = without
            rule.waitForIdle()
            assertEquals("$without", 0, scenes())
        }
        look = Appearance(theme = Theme.Bloom)
        rule.waitForIdle()
        assertEquals(1, scenes())
        previews.saveSnapshot(console.id, Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888))
        state = found.copy(previews = 1)
        rule.waitUntil(5_000) { scenes() == 0 }
    }
}
