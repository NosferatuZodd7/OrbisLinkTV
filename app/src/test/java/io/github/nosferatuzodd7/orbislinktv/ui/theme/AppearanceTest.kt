package io.github.nosferatuzodd7.orbislinktv.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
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

    @Test
    fun defaultsAreAuroraAuroraMedium() {
        assertEquals(Appearance(Accent.Aurora, Backdrop.Aurora, Intensity.Medium), AppearanceStore(prefs).load())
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
        rule.onNodeWithText("NOVA").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(Accent.Nova, appearance.accent)
        assertEquals(Accent.Nova.start, accent)
        rule.onNodeWithText("Solid").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(Appearance(Accent.Nova, Backdrop.Solid), appearance)
    }
}
