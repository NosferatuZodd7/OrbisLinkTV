// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.theme

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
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
                if (ratio < least) failures += "$theme: $what is %.2f:1, under $least".format(ratio)
            }
            val surfaces = mapOf("background" to c.background, "backdrop's brightest" to brightest(theme, c), "card" to c.panel, "dialog" to c.panelAlt, "button" to c.glass, "sheet's foot" to c.foot, "chosen" to c.chosen)
            val texts = mapOf("text" to c.text, "its second line" to c.text.copy(alpha = c.second), "muted" to c.textMuted, "danger" to c.danger, "warning" to c.warn, "good" to c.ok, "button's words" to c.control, "a group's name" to c.accent2)
            for ((on, surface) in surfaces) for ((name, text) in texts) check("$name on $on", text, surface)
            if (theme == Theme.Tactical) check("page title", c.title, brightest(theme, c))
            check("main button's words", c.onMain, c.main)
            check("chosen one's words", c.onPick, c.pick)
            check("words that delete", c.onDelete, c.delete)
            check("what is typed", c.text, c.field)
            check("a tag's words", c.control, c.tag.compositeOver(c.panelAlt))
            // What is not a word: signs, marks and the lines a control is known by.
            val signs = mapOf("ring" to c.ring, "error's mark" to c.error, "information" to c.info, "padlock" to c.hen, "progress" to c.accent, "chosen one's line" to c.pickEdge)
            for ((on, surface) in surfaces - "backdrop's brightest") for ((name, sign) in signs) check("$name on $on", sign, surface, 3f)
            check("field's line", c.fieldEdge, c.panelAlt, 3f)
            check("ring by a filled button", c.ring, c.main, 1.3f)
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** The shared table (docs/design.md, "Themes"): what OrbisLink has on every device. Only its colour under a mouse is not here. */
    @Test
    fun theThreePalettesAreTheSharedTable() {
        val table = """
            background    060405 0B0A09 0B090B
            panel         0F0809 181614 181417
            panelAlt      12090A 211E1B 201A1E
            glass         0B0607 2A2622 282126
            field         060405 0D0B0A 0C0A0C
            text          F4E8DC E8E2D8 EFE4E8
            textMuted     B9ADA3 AAA39A B3A4AB
            accent        F08724 FF9B38 F2789F
            accent2       F59A3E F0A457 F48FB0
            main          F08724 D88A32 E8729A
            onMain        060405 160C04 1D060E
            chosen        2B1607 291E14 2B1720
            pickEdge      F08724 D88A32 E0668E
            ring          FFF3E4 FFD9A0 FFD3E1
            edge          73F08724 26E9BD72 26F2B8CB
            fieldEdge     B86A22 85766A 96768A
            divider       3DF08724 21E9BD72 21F2B8CB
            ok            5EE39B 7DBB87 7FBF88
            warn          F2C230 E6CB5A E6CB5A
            error         F0382E DE7466 F0564A
            danger        FF7A70 EDA79B FF9A8F
            delete        E3352B C2402B C73A24
            onDelete      0A0102 FFF4F0 FFF4F0
            info          4C96FF 8FA9BC A5A3D2
            hen           C2B5A8 C9BBA6 CDB6C0
            tag           24F08724 14FFE9C8 14FFD9E4
        """.trimIndent().lines().map { it.split(Regex(" +")) }
        fun OrbisColors.of(role: String) = mapOf(
            "background" to background, "panel" to panel, "panelAlt" to panelAlt, "glass" to glass, "field" to field, "text" to text, "textMuted" to textMuted, "accent" to accent, "accent2" to accent2,
            "main" to main, "onMain" to onMain, "chosen" to chosen, "pickEdge" to pickEdge, "ring" to ring, "edge" to edge, "fieldEdge" to fieldEdge, "divider" to divider, "ok" to ok, "warn" to warn,
            "error" to error, "danger" to danger, "delete" to delete, "onDelete" to onDelete, "info" to info, "hen" to hen, "tag" to tag,
        ).getValue(role)
        themes.forEachIndexed { i, (theme, c) ->
            assertEquals("$theme", table.map { row -> "${row[0]} ${row[i + 1].padStart(8, 'F')}" }, table.map { row -> "${row[0]} ${"%08X".format(c.of(row[0]).toArgb())}" })
        }
        assertEquals(3, themes.size)
    }

    /** The ring alone is the focus, so that it is never taken for what is chosen; in Tactical a small control's line is a field's, and the chosen one of a few is filled as the main button. */
    @Test
    fun theFocusFillsNothingAndWhatIsChosenDoes() {
        for ((theme, c) in themes) {
            assertEquals("$theme", listOf(Color.Unspecified, Color.Unspecified), listOf(c.focus, c.onFocus))
            assertTrue("$theme", c.pick != c.glass && c.chosen != c.glass && c.ring != c.pickEdge)
        }
        val tactical = Theme.Tactical.colors!!
        assertEquals(listOf(tactical.main, tactical.onMain, tactical.fieldEdge), listOf(tactical.pick, tactical.onPick, tactical.outlineSmall))
        assertEquals("1 dp for a frame; what is chosen has twice that", 1.dp, EdgeWidth)
        for (theme in listOf(Theme.Ember, Theme.Bloom)) assertEquals("$theme", theme.colors!!.chosen, theme.colors!!.pick)
    }

    /** A group's name is in the accent in every theme; a place's in the accent only where its letters are capitals, and the name in it in the text's. */
    @Test
    fun aGroupIsInTheAccentAndANameIsNot() {
        val group = mutableMapOf<Theme, Color>()
        var theme by mutableStateOf(Theme.Premiere)
        rule.setContent { OrbisLinkTvTheme(appearance = Appearance(theme = theme)) { group[theme] = MaterialTheme.typography.headlineSmall.asGroup().color } }
        for (each in Theme.entries) { theme = each; rule.waitForIdle() }
        assertEquals(Theme.entries.associateWith { it.colors?.accent2 ?: Color.Unspecified }, group)
        for ((each, c) in themes) assertEquals("$each", c.title, typography(UiSize.Medium, each, c.title).headlineMedium.color)
        val c = Theme.Tactical.colors!!
        assertEquals(listOf(c.text), typography(UiSize.Medium, Theme.Tactical, c.title).headlineMedium.naming("Store · Sala", "Sala").spanStyles.map { it.item.color })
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
        for (each in UiSize.entries) for (next in listOf(found, ConsolesUiState())) {
            size = each
            state = next
            rule.waitForIdle()
            val scene = rule.onNodeWithTag(SCENE_TAG).fetchSemanticsNode().boundsInRoot
            assertTrue("$each: $scene", scene.width > 0 && scene.height >= with(rule.density) { 200.dp.toPx() })
            val others = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) or hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
            assertEquals("$each", emptyList<String>(), others.filter { it.boundsInRoot.overlaps(scene) }.map { "${it.config.getOrNull(SemanticsProperties.Text)} ${it.boundsInRoot}" })
        }
    }

    @Test
    fun theSceneIsNotBesideAFailure() {
        var state by mutableStateOf(found)
        rule.setContent { OrbisLinkTvTheme(appearance = Appearance(theme = Theme.Ember)) { ConsolesScreen(state, object : ConsolesEvents {}) } }
        for (failed in listOf(ConsolesUiState(searchError = ConsolesError.DiscoveryFailed), found.copy(selected = SelectedConsole(console.id, error = ConsolesError.NoAnswer)))) {
            state = failed
            rule.waitForIdle()
            rule.onAllNodesWithTag(SCENE_TAG).assertCountEquals(0)
            state = found
            rule.waitForIdle()
            rule.onAllNodesWithTag(SCENE_TAG).assertCountEquals(1)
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
