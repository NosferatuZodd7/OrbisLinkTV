package io.github.nosferatuzodd7.orbislinktv.ui.theme

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import io.github.nosferatuzodd7.orbislinktv.ui.settings.SettingsScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class AppearanceTest {
    @get:Rule val rule = createComposeRule()

    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("appearance-test", Context.MODE_PRIVATE)

    // Its choices show on the right while the row has the focus. The first request enters the list, which restores
    // its remembered row (the first); the second lands on Appearance.
    private fun focusAppearance() = repeat(2) {
        rule.onNodeWithText("Appearance").performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
    }

    @Test
    fun defaultsAreAuroraOnOrbitMedium() {
        assertEquals(Appearance(Accent.Aurora, Backdrop.Orbit, Intensity.Medium), AppearanceStore(prefs).load())
    }

    @Test
    fun savedValuesLoadAndUnknownOnesFallBack() {
        val store = AppearanceStore(prefs)
        val chosen = Appearance(Accent.Nova, Backdrop.Solid, Intensity.High)
        store.save(chosen)
        assertEquals(chosen, AppearanceStore(prefs).load())
        // One unknown value falls back alone; the others are kept.
        prefs.edit().putString("accent", "Rainbow").commit()
        assertEquals(chosen.copy(accent = Accent.Aurora), store.load())
        prefs.edit().putString("background", "Video").putString("background_intensity", "").commit()
        assertEquals(Appearance(), store.load())
    }

    @Test
    fun aThemeIsKeptByTheNameEveryOrbisLinkAppGivesItAndAnUnknownOneIsTheAppsOwnLook() {
        val store = AppearanceStore(prefs)
        assertEquals(Theme.Premiere, store.load().theme)
        for ((name, theme) in listOf("tactical" to Theme.Tactical, "ember" to Theme.Ember, "bloom" to Theme.Bloom)) {
            store.save(Appearance(accent = Accent.Nova, theme = theme, scene = false))
            assertEquals(name, prefs.getString("theme", null))
            assertEquals(Appearance(accent = Accent.Nova, theme = theme, scene = false), store.load())
        }
        prefs.edit().putString("theme", "Ember").commit()
        assertEquals(Theme.Premiere, store.load().theme)
    }

    @Test
    fun aThemeHidesTheChoicesItHasNoUseForAndKeepsThem() {
        var appearance by mutableStateOf(Appearance(Accent.Nova, Backdrop.Aurora, motion = Motion.Off))
        var colors = PremiereColors
        var shown = Appearance()
        rule.setContent { OrbisLinkTvTheme(appearance = appearance) { colors = OrbisTheme.colors; shown = OrbisTheme.appearance; SettingsScreen(appearance = appearance, onAppearanceChange = { appearance = it }) } }
        focusAppearance()
        val own = listOf("Colour", "Background", "Background intensity")
        own.forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithText("Scene on the Consoles page").assertDoesNotExist()
        rule.onNodeWithText("Ember").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        own.forEach { rule.onNodeWithText(it).assertDoesNotExist() }
        rule.onNodeWithText("Scene on the Consoles page").assertExists()
        assertEquals(Color(0xFFD88A32), colors.focus)
        assertEquals("a hidden choice does nothing", Backdrop.Solid to Motion.Video, shown.backdrop to shown.motion)
        rule.onNodeWithText("Tactical").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithText("Scene on the Consoles page").assertDoesNotExist()
        rule.onNodeWithText("OrbisLink TV").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(Appearance(Accent.Nova, Backdrop.Aurora, motion = Motion.Off), appearance)
        assertEquals(orbisColors(Accent.Nova), colors)
    }

    @Test
    fun theInterfaceSizeIsKeptBesideTheAppearance() {
        AppearanceStore(prefs).save(Appearance(Accent.Sdk))
        UiSizeStore(prefs).save(UiSize.Small)
        assertEquals(UiSize.Small, UiSizeStore(prefs).load())
        assertEquals(Accent.Sdk, AppearanceStore(prefs).load().accent)
    }

    @Test
    fun choosingAnAccentInSettingsAppliesAtOnce() {
        var appearance by mutableStateOf(Appearance())
        var accent = Color.Unspecified
        rule.setContent {
            OrbisLinkTvTheme(appearance = appearance) {
                accent = OrbisTheme.colors.accent
                SettingsScreen(appearance = appearance, onAppearanceChange = { appearance = it })
            }
        }
        assertEquals(Accent.Aurora.start, accent)
        focusAppearance()
        rule.onNodeWithText("NOVA").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(Accent.Nova, appearance.accent)
        assertEquals(Accent.Nova.start, accent)
        rule.onNodeWithText("Solid").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(Appearance(Accent.Nova, Backdrop.Solid), appearance)
    }

    @Test
    fun orbitPaletteAndMotionAreKeptAndFallBack() {
        val store = AppearanceStore(prefs)
        val chosen = Appearance(backdrop = Backdrop.Orbit, orbit = OrbitPalette.Indigo, motion = Motion.Still)
        store.save(chosen)
        assertEquals(chosen, AppearanceStore(prefs).load())
        prefs.edit().putString("orbit_palette", "Gold").putString("background_motion", "Fast").commit()
        assertEquals(chosen.copy(orbit = OrbitPalette.Graphite, motion = Motion.Video), store.load())
    }

    @Test
    fun theTransfersLookIsChosenInSettingsKeptAndLettersOtherwise() {
        val store = AppearanceStore(prefs)
        assertEquals(TransferLook.Letters, store.load().transfer)
        var appearance by mutableStateOf(store.load())
        rule.setContent { OrbisLinkTvTheme(appearance = appearance) { SettingsScreen(appearance = appearance, onAppearanceChange = { appearance = it; store.save(it) }) } }
        focusAppearance()
        for ((label, look) in listOf("Original" to TransferLook.Original, "Letters" to TransferLook.Letters, "Cover" to TransferLook.Cover)) {
            rule.onNodeWithText(label).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            rule.waitForIdle()
            assertEquals(Appearance(transfer = look), AppearanceStore(prefs).load())
            // The preview is a picture: nothing is on its way.
            rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertCountEquals(0)
        }
        prefs.edit().putString("transfer_look", "Reels").commit()
        assertEquals(TransferLook.Letters, store.load().transfer)
    }

    @Test
    fun theSiblingTipComesBackFromSettings() {
        var appearance by mutableStateOf(Appearance(siblingTip = false))
        rule.setContent { OrbisLinkTvTheme(appearance = appearance) { SettingsScreen(appearance = appearance, onAppearanceChange = { appearance = it }) } }
        focusAppearance()
        rule.onNodeWithText("Show").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(true, appearance.siblingTip)
    }

    @Test
    fun theSiblingTipIsOnUntilTurnedOffAndStaysOff() {
        val store = AppearanceStore(prefs)
        assertEquals(true, store.load().siblingTip)
        store.save(Appearance(siblingTip = false))
        assertEquals(false, AppearanceStore(prefs).load().siblingTip)
    }

    @Test
    fun theStillStandsInWheneverTheVideoMustNotOrCannotPlay() {
        assertEquals(OrbitLayer.Video, orbitLayer(Motion.Video, animationsOn = true, videoAllowed = true, failed = false))
        assertEquals(OrbitLayer.Still, orbitLayer(Motion.Still, animationsOn = true, videoAllowed = true, failed = false))
        assertEquals(OrbitLayer.Still, orbitLayer(Motion.Video, animationsOn = false, videoAllowed = true, failed = false))
        assertEquals(OrbitLayer.Still, orbitLayer(Motion.Video, animationsOn = true, videoAllowed = false, failed = false))
        assertEquals(OrbitLayer.Still, orbitLayer(Motion.Video, animationsOn = true, videoAllowed = true, failed = true))
        assertEquals(OrbitLayer.None, orbitLayer(Motion.Off, animationsOn = true, videoAllowed = true, failed = false))
        // A stronger intensity thins the veil, never under the floor that keeps text readable.
        assertEquals(true, orbitVeil(Intensity.Low) > orbitVeil(Intensity.Medium) && orbitVeil(Intensity.Medium) > orbitVeil(Intensity.High))
        assertEquals(true, Intensity.entries.all { orbitVeil(it) >= 0.7f })
    }

    @Test
    fun choosingOrbitShowsItsPaletteAndMotion() {
        var appearance by mutableStateOf(Appearance(backdrop = Backdrop.Aurora))
        rule.setContent {
            OrbisLinkTvTheme(appearance = appearance) {
                SettingsScreen(appearance = appearance, onAppearanceChange = { appearance = it })
            }
        }
        focusAppearance()
        rule.onNodeWithText("Indigo").assertDoesNotExist()
        rule.onAllNodesWithText("Orbit")[0].performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithText("Indigo").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithText("Still").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(Appearance(backdrop = Backdrop.Orbit, orbit = OrbitPalette.Indigo, motion = Motion.Still), appearance)
    }

    @Test
    fun theOrbitBackdropComposesInEveryMotion() {
        var appearance by mutableStateOf(Appearance(backdrop = Backdrop.Orbit))
        rule.setContent { OrbisLinkTvTheme(appearance = appearance) { OrbitBackground(appearance, videoAllowed = true) } }
        Motion.entries.forEach { appearance = appearance.copy(motion = it); rule.waitForIdle() }
        appearance = appearance.copy(orbit = OrbitPalette.Indigo, motion = Motion.Video)
        rule.waitForIdle()
    }
}
