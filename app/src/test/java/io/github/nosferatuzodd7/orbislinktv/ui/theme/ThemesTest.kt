// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.theme

import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.Paint
import android.util.DisplayMetrics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.tv.material3.Text
import androidx.compose.ui.unit.sp
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetButton
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetLook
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.test.hasText
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsState
import io.github.nosferatuzodd7.orbislinktv.store.StoreException
import io.github.nosferatuzodd7.orbislinktv.store.StoreFailure
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyRead
import io.github.nosferatuzodd7.orbislinktv.ui.about.AboutScreen
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.PayloadsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.settings.PsnAccountsError
import io.github.nosferatuzodd7.orbislinktv.ui.settings.PsnAccountsScreen
import io.github.nosferatuzodd7.orbislinktv.ui.settings.PsnAccountsUiState
import io.github.nosferatuzodd7.orbislinktv.ui.settings.StorageScreen
import io.github.nosferatuzodd7.orbislinktv.ui.settings.StorageUiState
import io.github.nosferatuzodd7.orbislinktv.ui.settings.UpdatesUiState
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreEvents
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreScreen
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreSheet
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreUiState
import io.github.nosferatuzodd7.orbislinktv.ui.store.ps4Contents
import io.github.nosferatuzodd7.orbislinktv.ui.trophies.FakePictures
import io.github.nosferatuzodd7.orbislinktv.ui.trophies.TrophiesScreen
import io.github.nosferatuzodd7.orbislinktv.ui.trophies.TrophiesState
import org.robolectric.RuntimeEnvironment
import io.github.nosferatuzodd7.orbislinktv.updater.Channel
import org.junit.rules.TemporaryFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLegacyBitmap

/** Robolectric's bitmap has none of the kind an icon is drawn on, and a page could not be drawn past its first one. */
@Implements(Bitmap::class)
class IconBitmap : ShadowLegacyBitmap() {
    companion object {
        @JvmStatic @Implementation
        fun createBitmap(display: DisplayMetrics?, width: Int, height: Int, config: Bitmap.Config, alpha: Boolean, colors: ColorSpace?): Bitmap = Bitmap.createBitmap(width, height, config)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", shadows = [IconBitmap::class])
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
        assertEquals("the page's own word is not the name", listOf(7 to 11), type.headlineMedium.naming("Loja · Loja", "Loja").spanStyles.map { it.start to it.end })
        assertNotEquals(type.headlineMedium.fontFamily, type.headlineMedium.asWritten().fontFamily)
        assertEquals("the app's own look has one face for both", emptyList<Any>(), typography(UiSize.Medium).headlineMedium.naming("Payloads · Sala", "Sala").spanStyles)
    }

    @Test
    fun aThemeKeepsTheSizesOfTheApp() {
        for (size in UiSize.entries) for ((theme, _) in themes) {
            fun sizes(of: androidx.tv.material3.Typography) = with(of) {
                // A title's line is its own: [aTitleOfAThemeHasALineOfItsLetters].
                listOf(displayLarge, displayMedium, displaySmall, headlineLarge, headlineMedium).map { it.fontSize to null } +
                    listOf(headlineSmall, titleLarge, titleMedium, titleSmall, bodyLarge, bodyMedium, bodySmall, labelLarge, labelMedium, labelSmall).map { it.fontSize to it.lineHeight }
            }
            assertEquals(sizes(typography(size)), sizes(typography(size, theme)))
        }
    }

    /** Every box of a view's as it is drawn, its paint and its size: the graphics of these tests keep no pixels. */
    private class Ink : android.graphics.Canvas() {
        class Box(val color: Color, /** Its line's width, or 0: it is filled. */ val line: Float, val width: Float)

        val boxes = mutableListOf<Box>()
        private fun box(width: Float, paint: Paint) { boxes += Box(Color(android.graphics.Color.toArgb(paint.colorLong)), if (paint.style == Paint.Style.STROKE) paint.strokeWidth else 0f, width) }
        override fun drawRoundRect(left: Float, top: Float, right: Float, bottom: Float, rx: Float, ry: Float, paint: Paint) = box(right - left, paint)
        override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) = box(right - left, paint)
    }

    private fun ink(): List<Ink.Box> {
        rule.waitForIdle()
        return rule.runOnIdle { Ink().also { (rule.onRoot().fetchSemanticsNode().root as ViewRootForTest).view.draw(it) }.boxes }
    }

    /** In a theme the focus is its ring, outside the control and nowhere else, and the main button, the one that deletes and the chosen one have their fill with it and without. */
    @Test
    fun theRingIsDrawnAroundWhatHasTheFocusAndTheFillsAreTheThemes() {
        var theme by mutableStateOf(Theme.Tactical)
        var given by mutableStateOf(0)
        val controls = List(5) { FocusRequester() }
        rule.setContent {
            OrbisLinkTvTheme(appearance = Appearance(theme = theme)) {
                Column {
                    val wide = Modifier.width(300.dp)
                    OrbisButton({}, wide.focusRequester(controls[0]), main = true) {}
                    OrbisButton({}, wide.focusRequester(controls[1]), main = true, danger = true) {}
                    SheetButton("", {}, wide.focusRequester(controls[2]), SheetLook.Danger)
                    OrbisChip("", selected = true, {}, wide.focusRequester(controls[3]))
                    OrbisRow({}, wide.focusRequester(controls[4])) {}
                }
                LaunchedEffect(given) { controls[given].requestFocus() }
            }
        }
        for ((each, c) in themes) for (i in controls.indices) {
            theme = each
            given = i
            rule.mainClock.advanceTimeBy(300)
            val drawn = ink()
            val px = rule.density.density
            val rings = drawn.filter { it.color == c.ring && it.line > 0 }
            assertEquals("$each, $i", listOf(3 * px to (300 + 2 * 3.5f) * px), rings.map { it.line to it.width })
            val fills = listOf(c.main, c.delete, c.delete, c.pick)
            assertEquals("$each, $i", fills.sortedBy { it.toArgb() }, drawn.filter { it.line == 0f && it.width == 300 * px }.map { it.color }.filter { it in fills }.sortedBy { it.toArgb() })
            assertTrue("$each, $i: the chosen one's line", drawn.any { it.color == c.pickEdge && it.line == 2 * px })
        }
    }

    /** Where asking again is the one way on, its button is the page's main one on every page; where a button only leads away, none is. */
    @Test
    fun askingAgainLooksTheSameOnEveryPage() {
        val app = ps4Contents().rows[0]
        val lost = StoreException(StoreFailure.ConsoleLost)
        val pages = listOf<@Composable () -> Unit>(
            { PayloadsScreen("Sala PS4", PayloadsState.Error, null, null, {}, { _, _ -> }, {}, {}, {}, {}) },
            { StoreScreen("Sala PS4", StoreUiState(error = lost), object : StoreEvents {}, onDone = {}) },
            { StoreScreen("Sala PS4", StoreUiState(ps4Contents(), sheet = StoreSheet(app, StoreStep.Failed(app.name, lost, canRetry = true), "")), object : StoreEvents {}, onDone = {}) },
            { StorageScreen(StorageUiState(listOf(console), error = lost)) },
            { PsnAccountsScreen(PsnAccountsUiState(error = PsnAccountsError.Unavailable)) },
            { TrophiesScreen("Sala PS4", false, TrophiesState.Done(TrophyRead.Unread), FakePictures(), {}, {}) },
        )
        var page by mutableStateOf(0)
        rule.setContent { OrbisLinkTvTheme(appearance = Appearance(theme = Theme.Ember)) { key(page) { pages[page]() } } }
        val main = Theme.Ember.colors!!.main
        val again = listOf(R.string.payloads_retry, R.string.storage_look_again, R.string.store_retry).map { RuntimeEnvironment.getApplication().getString(it) }
        for (i in pages.indices) {
            page = i
            rule.mainClock.advanceTimeBy(1_000)
            rule.waitForIdle()
            val filled = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { it.config.getOrNull(Underlay) == listOf(main) }.map { it.config.getOrNull(SemanticsProperties.Text)?.single()?.text }
            assertEquals("page $i", 1, filled.size)
            assertTrue("page $i: $filled", filled.single() in again)
        }
    }

    /** The button beside a page's first one starts clear of it at its largest: 5% wider, and its ring. */
    @Test
    fun theRingOfAMainButtonIsClearOfItsNeighbour() {
        rule.setContent { OrbisLinkTvTheme(appearance = Appearance(theme = Theme.Ember)) { AboutScreen("0.1.0", UpdatesUiState(enabled = true, channel = Channel.BETA), {}, {}, {}, {}) } }
        val app = RuntimeEnvironment.getApplication()
        fun button(id: Int) = rule.onNode(hasText(app.getString(id)) and hasClickAction()).fetchSemanticsNode()
        val first = button(R.string.updates_check)
        val next = button(R.string.about_full_license)
        val ring = first.positionInRoot.x + first.size.width * 1.05f + with(rule.density) { (FocusRingGap + FocusBorderWidth).toPx() }
        assertEquals("on one line", first.positionInRoot.y, next.positionInRoot.y, 1f)
        assertTrue("$ring, ${next.positionInRoot.x}", ring < next.positionInRoot.x)
    }

    /** A console at rest is neither good nor wrong: its dot has the theme's own colour for that, and nothing on the page a warning's. */
    @Test
    fun aConsoleAtRestHasNothingOfAWarningsColour() {
        var theme by mutableStateOf(Theme.Tactical)
        val resting = found.copy(listOf(console.copy(state = ConsoleState.Standby)))
        rule.setContent { OrbisLinkTvTheme(appearance = Appearance(theme = theme)) { ConsolesScreen(resting, object : ConsolesEvents {}) } }
        for (each in Theme.entries) {
            theme = each
            val colours = ink().map { it.color.copy(alpha = 1f) }.toSet()
            val c = each.colors ?: orbisColors(Accent.Aurora)
            assertEquals("$each: a warning's, the theme's own", listOf(each == Theme.Premiere, each != Theme.Premiere), listOf(c.warn in colours, c.info in colours))
        }
    }

    /** Its face is its own, and taller than the app's: a title's line is as high as its letters, and only that keeps what is under it where it was. */
    @Test
    fun aTitleOfAThemeHasItsFaceAndALineOfItsLetters() {
        val plain = with(typography(UiSize.Medium)) { listOf(displayMedium, displaySmall, headlineLarge, headlineMedium, bodyMedium).map { it.fontFamily } }
        for ((theme, _) in themes) with(typography(UiSize.Medium, theme)) {
            val leading = if (theme == Theme.Tactical) 1.11f else 1.14f
            for (style in listOf(displayMedium, displaySmall, headlineLarge, headlineMedium)) {
                assertTrue("$theme", style.fontFamily !in plain)
                assertEquals("$theme", leading, style.lineHeight.value / style.fontSize.value, 0.001f)
                assertEquals("$theme", LineHeightStyle.Mode.Tight, style.lineHeightStyle?.mode)
            }
        }
        assertEquals(null, typography(UiSize.Medium).headlineMedium.lineHeightStyle)
    }

    /** Capitals are spaced, what is written is not: also in a button that is a row, whose own style is the capitals'. */
    @Test
    fun whatIsAsWrittenHasNoCapitalsSpacing() {
        val type = typography(UiSize.Medium, Theme.Tactical)
        rule.setContent { OrbisLinkTvTheme(appearance = Appearance(theme = Theme.Tactical)) { OrbisButton({}, row = true) { Text("Sala") } } }
        val drawn = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("Sala", useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(drawn) }
        assertEquals(0.sp, drawn.single().layoutInput.style.letterSpacing)
        assertEquals(listOf(0.sp), type.headlineMedium.naming("Store · Sala", "Sala").spanStyles.map { it.item.letterSpacing })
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
