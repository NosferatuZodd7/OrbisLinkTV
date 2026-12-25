package io.github.nosferatuzodd7.orbislinktv.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class UiSizeTest {
    @get:Rule val rule = createComposeRule()

    private val tv = Density(density = 2f, fontScale = 1.3f) // a 1080p TV whose viewer chose larger text

    @Test
    fun everyDpAndSpScalesOnceAndTheSystemTextSizeIsKept() {
        var size by mutableStateOf(UiSize.Medium)
        var density: Density? = null
        var boxPx = 0
        var overscanPx = 0f
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides tv) {
                OrbisLinkTvTheme(size) {
                    OrbisLinkTvTheme(size) { // nested on purpose: it must not scale twice
                        density = LocalDensity.current
                        overscanPx = with(LocalDensity.current) { overscanPadding().calculateLeftPadding(LayoutDirection.Ltr).toPx() }
                        Box(Modifier.size(100.dp).onSizeChanged { boxPx = it.width })
                    }
                }
            }
        }
        UiSize.entries.forEach {
            size = it
            rule.waitForIdle()
            assertEquals(2f * it.factor, density!!.density, 1e-4f)
            assertEquals(1.3f, density!!.fontScale, 1e-4f)
            assertEquals(Math.round(200f * it.factor), boxPx)
            assertEquals("overscan does not scale", 96f, overscanPx, 0.01f)
        }
    }

    @Test
    fun noTextUnder12spAndFocusTargetsAtLeast40dpOnScreen() {
        UiSize.entries.forEach { size ->
            val t = typography(size)
            listOf(t.labelSmall, t.bodySmall, t.labelMedium, t.bodyMedium).forEach {
                assertTrue("$size ${it.fontSize}", it.fontSize.value * size.factor >= MIN_TEXT_SP - 1e-3f)
            }
            assertTrue("$size", FocusTargetHeight.value * size.factor >= 40f)
        }
        assertEquals(14f, typography(UiSize.Medium).labelSmall.fontSize.value, 0f) // the caption floor, unchanged at Medium
        // Medium, the default, is smaller than Large on screen: body text and targets grow with it.
        assertTrue(typography(UiSize.Medium).bodyMedium.fontSize.value * UiSize.Medium.factor < typography(UiSize.Large).bodyMedium.fontSize.value * UiSize.Large.factor)
    }

    @Test
    fun compactTargetsAre40dpOnScreenAtEverySize() {
        var size by mutableStateOf(UiSize.Medium)
        var height = 0f
        rule.setContent { OrbisLinkTvTheme(size) { height = CompactTargetHeight.value } }
        UiSize.entries.forEach {
            size = it
            rule.waitForIdle()
            assertTrue("$it $height", height * it.factor >= 40f - 1e-3f)
        }
    }

    @Test
    fun theChosenSizeIsKeptAndAnUnknownOneIsMedium() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("ui-size-test", android.content.Context.MODE_PRIVATE)
        val store = UiSizeStore(prefs)
        assertEquals(UiSize.Medium, store.load())
        store.save(UiSize.Small)
        assertEquals(UiSize.Small, UiSizeStore(prefs).load())
        prefs.edit().putString("ui_size", "Huge").commit()
        assertEquals(UiSize.Medium, store.load())
    }

    @Test
    fun theChosenChipSaysThatItIsForTalkBack() {
        rule.setContent { OrbisLinkTvTheme { Row { UiSize.entries.forEach { OrbisChip(it.name, it == UiSize.Large, {}) } } } }
        UiSize.entries.forEach { rule.onNodeWithText(it.name).assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, it == UiSize.Large)) }
    }
}
