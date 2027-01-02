// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.theme

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesEvents
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesScreen
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ConsolesUiState
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SelectedConsole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

/** The scene's library, without the library: it counts its pictures, and each takes [takes] ms. */
@Implements(className = "io.github.nosferatuzodd7.orbislinktv.remoteplay.scene.SceneNative")
class CountedScenes {
    @Implementation fun getLoaded() = true
    @Implementation fun create(name: String, columns: Int, rows: Int, letters: ByteArray, cellWidth: Int, cellHeight: Int): Long = open.incrementAndGet().toLong()
    @Implementation fun draw(handle: Long, seconds: Double, pixels: ByteBuffer): Boolean { Thread.sleep(takes); pictures.incrementAndGet(); return true }
    @Implementation fun stillSecond(name: String) = 1.5
    @Implementation fun destroy(handle: Long) { open.decrementAndGet() }

    companion object {
        val open = AtomicInteger()
        val pictures = AtomicInteger()
        @Volatile var takes = 0L
    }
}

/** What a scene costs: no picture while nobody sees it, nothing left of it once it goes, and a slow TV draws it slower. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", shadows = [CountedScenes::class])
class SceneViewTest {
    @get:Rule val rule = createComposeRule()

    private val console = Console("A1B2C3D4E5F0", "Sala PS4", "192.0.2.10", ConsoleState.Ready, isPs5 = false, systemVersion = "09000000")
    private val found = ConsolesUiState(listOf(console), registeredIds = setOf(console.id), selected = SelectedConsole(console.id))

    private val front = object : LifecycleOwner { override val lifecycle = LifecycleRegistry(this) }
    private var theme by mutableStateOf(Theme.Ember)
    private var here by mutableStateOf(true)

    @Before
    fun page() {
        CountedScenes.pictures.set(0)
        CountedScenes.takes = 0
        front.lifecycle.currentState = Lifecycle.State.RESUMED
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides front) {
                OrbisLinkTvTheme(appearance = Appearance(theme = theme)) { if (here) ConsolesScreen(found, object : ConsolesEvents {}) }
            }
        }
    }

    /** How many pictures it makes in a second of the app's. */
    private fun aSecond(): Int {
        rule.waitForIdle()
        fun pass(ms: Long) = repeat((ms / 20).toInt()) { rule.mainClock.advanceTimeBy(20); Thread.sleep(2) }
        pass(200) // the one under way is shown
        val before = CountedScenes.pictures.get()
        pass(1_000)
        return CountedScenes.pictures.get() - before
    }

    @Test
    fun nothingIsDrawnWhileNobodySeesIt() {
        assertTrue(aSecond() > 10)
        val app = RuntimeEnvironment.getApplication()
        rule.onNodeWithContentDescription(app.getString(R.string.hero_more_for, console.name)).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("under a sheet", 0, aSecond())
        rule.onNodeWithText(app.getString(R.string.sheet_close)).performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(aSecond() > 10)
        rule.runOnIdle { front.lifecycle.currentState = Lifecycle.State.STARTED }
        assertEquals("behind another app", 0, aSecond())
        rule.runOnIdle { front.lifecycle.currentState = Lifecycle.State.RESUMED }
        assertTrue(aSecond() > 10)
    }

    @Test
    fun nothingIsLeftOfItOnceItsPageGoes() {
        fun threads() = Thread.getAllStackTraces().keys.count { it.name == "scene" && it.isAlive }
        aSecond()
        assertEquals(listOf(1, 1), listOf(CountedScenes.open.get(), threads()))
        here = false
        assertEquals(0, aSecond())
        rule.waitUntil(5_000) { CountedScenes.open.get() == 0 && threads() == 0 }
    }

    /** Three times 40 pictures that are too slow at every pace, then its still one and no more. Bloom's alone: a pace is kept for as long as the app runs. */
    @Test(timeout = 60_000)
    fun aSlowTvEndsWithTheStillPicture() {
        CountedScenes.takes = 30
        theme = Theme.Bloom
        while (CountedScenes.pictures.get() < 121) { rule.mainClock.advanceTimeBy(50); Thread.sleep(1) }
        rule.waitUntil(5_000) { aSecond() == 0 }
        assertTrue("${CountedScenes.pictures}", CountedScenes.pictures.get() < 130)
    }
}
