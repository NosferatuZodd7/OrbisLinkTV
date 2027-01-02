package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import org.junit.Assert.assertNull
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Lifecycle
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopBar
import io.github.nosferatuzodd7.orbislinktv.ui.TopBarState
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Appearance
import io.github.nosferatuzodd7.orbislinktv.ui.theme.AppearanceStore
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.UnlockDetect
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.Resolution
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.StreamSettings
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.VideoCodec
import io.github.nosferatuzodd7.orbislinktv.session.LastSession
import io.github.nosferatuzodd7.orbislinktv.session.LastSessionStore
import io.github.nosferatuzodd7.orbislinktv.ui.hideSoftInput
import io.github.nosferatuzodd7.orbislinktv.ui.softInputVisible
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusShown
import io.github.nosferatuzodd7.orbislinktv.ui.theme.LitBy
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Motion
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Same 1080p TV qualifiers as OrbisLinkTvAppTest. A button left of the screen stands in for the top bar.
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ConsolesScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val office = Ps5.copy(id = "1A2B3C4D5E6F", name = "Office PS5", address = "192.0.2.40", state = ConsoleState.Unknown)

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    // The tip about OrbisLink for PC, kept as MainActivity keeps it: in the appearance, saved at once.
    private val tipPrefs by lazy { rule.activity.getSharedPreferences("tip-test", android.content.Context.MODE_PRIVATE).apply { edit().clear().commit() } }
    private var appearance by mutableStateOf(Appearance())

    private fun show(repository: FakeRemotePlayRepository, receive: Boolean = true, tip: Boolean = false) {
        val viewModel = ConsolesViewModel(repository, Dispatchers.Unconfined)
        val tab = FocusRequester()
        val store = AppearanceStore(tipPrefs)
        appearance = store.load()
        rule.setContent {
            OrbisLinkTvTheme(appearance = appearance) {
                Row {
                    Button(onClick = {}, modifier = Modifier.focusRequester(tab)) { Text("Tab") }
                    ConsolesRoute(
                        viewModel,
                        onReceiveFromPc = if (receive) ({}) else null,
                        onRemoveTip = if (tip) ({ appearance = appearance.copy(siblingTip = false).also(store::save) }) else null,
                    )
                }
            }
            LaunchedEffect(Unit) { tab.requestFocus() }
        }
        rule.onNode(isFocused()).assertTextEquals("Tab")
    }

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun assertFocused(@StringRes id: Int) = rule.onNode(isFocused()).assert(hasText(string(id)))

    private fun assertTileFocused(name: String) = rule.onNode(isFocused()).assert(hasContentDescription("$name, ", substring = true))

    // The hero follows a focused tile after a pause (a delay, which waitForIdle does not wait out).
    private fun settle() = rule.mainClock.advanceTimeBy(HERO_DEBOUNCE_MS + 200)

    private fun hero() = rule.onNode(isHeading()).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    /** Enters the screen from the stand-in top bar: the focus lands on the hero's primary slot. */
    private fun enter() {
        press(Key.DirectionRight)
        rule.onNode(isFocused()).assert(SemanticsMatcher.expectValue(FocusShown, true))
    }

    private val registeredThree get() = FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4, office))).apply { registered += Ps5.id; registered += Ps4.id }

    @Test
    fun theHeroIsTheReadyRegisteredConsoleAndTheRowListsEveryConsoleWithItsAddressLast() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4, Ps5))).apply { registered += Ps5.id }
        show(repository)
        assertEquals(Ps5.name, hero()) // ready and registered, though found second
        rule.onNodeWithText(string(R.string.consoles_title)).assertIsDisplayed()
        // Tiles read out as name, kind, state and, last, the address.
        rule.onNode(hasContentDescription("${Ps5.name}, PS5, ${string(R.string.console_ready)}, ${Ps5.address}")).assertExists()
        rule.onNode(hasContentDescription("${Ps4.name}, PS4, ${string(R.string.console_standby)}, not registered, ${Ps4.address}")).assertExists()
        // The hero's meta line: state, kind, then the address, read in that order.
        val meta = rule.onNode(hasText(Ps5.address) and hasText("PS5")).fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
        assertEquals(listOf(string(R.string.console_ready), "PS5", Ps5.address), meta)

        enter()
        assertFocused(R.string.hero_play)
        press(Key.DirectionRight)
        assertFocused(R.string.console_payloads)
        press(Key.DirectionRight)
        rule.onNode(isFocused()).assert(hasContentDescription(string(R.string.hero_more_for, Ps5.name)))
        // Down to the row, onto the hero's own tile; the row ends with Add by address, Search again and Receive.
        press(Key.DirectionDown)
        assertTileFocused(Ps5.name)
        press(Key.DirectionLeft)
        assertTileFocused(Ps4.name)
        repeat(4) { press(Key.DirectionRight) }
        assertFocused(R.string.receive_from_pc)
        press(Key.DirectionRight) // the last tile: the row does not wrap
        assertFocused(R.string.receive_from_pc)
    }

    @Test
    fun thePrimarySlotKeepsItsPlaceAndSizeInEveryState() {
        var state by mutableStateOf(ConsolesUiState(listOf(Ps5, Ps4, office), registeredIds = setOf(Ps5.id, Ps4.id), selected = SelectedConsole(Ps5.id)))
        rule.setContent { OrbisLinkTvTheme { ConsolesScreen(state, object : ConsolesEvents {}) } }
        val primaryBounds = {
            val labels = PrimaryOf.map(::string)
            rule.onAllNodes(SemanticsMatcher("primary") { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString() in labels })
                .fetchSemanticsNodes().single().boundsInRoot
        }
        val ready = primaryBounds()
        rule.onNodeWithText(string(R.string.hero_play)).assertExists()
        val others = mutableListOf<Rect>()
        state = state.copy(selected = SelectedConsole(Ps4.id)) // standby: the words say that it turns the console on
        rule.onNodeWithText(string(R.string.hero_wake_and_play)).assertExists()
        others += primaryBounds()
        state = state.copy(selected = SelectedConsole(office.id)) // not registered
        rule.onNodeWithText(string(R.string.hero_register)).assertExists()
        others += primaryBounds()
        state = state.copy(registeredIds = state.registeredIds + office.id) // unknown, registered: Play
        others += primaryBounds()
        // Play and Wake and play share one place and size; Register (another kind of action) keeps the place only.
        assertEquals(ready, others[0])
        assertEquals(ready, others[2])
        assertEquals(ready.topLeft, others[1].topLeft)
    }

    @Test
    fun theRowAndTheHeroRememberTheirFocusBothWays() {
        show(registeredThree)
        enter()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        assertTileFocused(office.name) // tile 3
        settle()
        press(Key.DirectionUp)
        press(Key.DirectionDown)
        assertTileFocused(office.name)

        // Payloads → Down → Up → Payloads, on a registered hero.
        press(Key.DirectionLeft)
        settle()
        assertEquals(Ps4.name, hero())
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        assertFocused(R.string.console_payloads)
        press(Key.DirectionDown)
        press(Key.DirectionUp)
        assertFocused(R.string.console_payloads)
    }

    @Test
    fun theHeroFollowsTheFocusedTileAndTheTileKeepsTheFocus() {
        show(registeredThree)
        enter()
        assertEquals(Ps5.name, hero())
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        assertTileFocused(Ps4.name)
        assertEquals(Ps5.name, hero()) // not before the pause: passing over tiles swaps nothing
        settle()
        assertEquals(Ps4.name, hero())
        assertTileFocused(Ps4.name)
        rule.onNode(isFocused()).assert(SemanticsMatcher.expectValue(FocusShown, true))
        // OK on a tile makes it the hero at once and puts the focus on its primary slot.
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(office.name, hero())
        assertFocused(R.string.hero_register) // not registered
    }

    @Test
    fun forgetIsOnlyInTheSheetAndBackLeavesOneLevelAtATime() {
        val repository = registeredThree
        show(repository)
        enter()
        assertTrue(rule.onAllNodesWithText(string(R.string.console_forget)).fetchSemanticsNodes().isEmpty())
        press(Key.DirectionRight)
        press(Key.DirectionRight) // ⋯ More
        press(Key.DirectionCenter)
        // The sheet: its details, and the focus on Stream settings, never on Forget, on a ready console; Close is at the foot, alone.
        rule.onNodeWithText(string(R.string.sheet_address)).assertExists()
        assertFocused(R.string.session_settings)
        press(Key.DirectionDown)
        assertFocused(R.string.console_forget)
        press(Key.DirectionDown)
        assertFocused(R.string.sheet_close)
        press(Key.DirectionDown) // the focus stays in the sheet
        assertFocused(R.string.sheet_close)
        press(Key.DirectionLeft)
        assertFocused(R.string.sheet_close)
        press(Key.DirectionUp)
        assertFocused(R.string.console_forget)

        press(Key.DirectionCenter)
        rule.onNodeWithText(string(R.string.forget_question, Ps5.name)).assertExists()
        assertFocused(R.string.consoles_add_cancel)
        rule.onNode(isFocused()).assert(SemanticsMatcher.expectValue(FocusShown, true))
        assertTrue(Ps5.id in repository.registered)

        back() // the confirmation → the sheet
        assertFocused(R.string.console_forget)
        back() // the sheet → the billboard, on ⋯
        rule.onNode(isFocused()).assert(hasContentDescription(string(R.string.hero_more_for, Ps5.name)))
        assertTrue(rule.onAllNodesWithText(string(R.string.sheet_address)).fetchSemanticsNodes().isEmpty())

        // Forget for real: the hero is not registered any more, and its primary slot offers to register.
        press(Key.DirectionCenter)
        press(Key.DirectionDown) // Stream settings → Forget
        press(Key.DirectionCenter)
        press(Key.DirectionRight) // Cancel → Forget
        assertFocused(R.string.console_forget)
        press(Key.DirectionCenter)
        assertFalse(Ps5.id in repository.registered)
        assertFocused(R.string.hero_register)
    }

    // The hero and the tiles show the address; a question, a progress or a spoken name does not.
    @Test
    fun oneOfTwoConsolesWithOneNameIsNamedWithItsAddress() {
        val twin = Ps5.copy(id = "0A1B2C3D4E6F", address = "192.0.2.24")
        val name = "${Ps5.name} (192.0.2.20)"
        show(FakeRemotePlayRepository(Result.success(listOf(Ps5, twin))).apply { registered += Ps5.id })
        enter()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        rule.onNode(isFocused()).assert(hasContentDescription(string(R.string.hero_more_for, name)))
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        rule.onNodeWithText(string(R.string.forget_question, name)).assertExists()
    }

    @Test
    fun connectingToOneOfTwoConsolesWithOneNameSaysWhich() {
        val twin = Ps5.copy(id = "0A1B2C3D4E6F", address = "192.0.2.24")
        rule.setContent {
            OrbisLinkTvTheme {
                ConsolesScreen(
                    ConsolesUiState(listOf(Ps5, twin), registeredIds = setOf(Ps5.id), selected = SelectedConsole(Ps5.id)), object : ConsolesEvents {},
                    launching = Launching(Ps5.id),
                )
            }
        }
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, string(R.string.session_connecting, "${Ps5.name} (192.0.2.20)"))).assertExists()
    }

    @Test
    fun whatIsSaidOfOneOfTwoConsolesWithOneNameSaysWhich() {
        val twin = Ps5.copy(id = "0A1B2C3D4E6F", address = "192.0.2.24")
        val name = "${Ps5.name} (192.0.2.20)"
        var state by mutableStateOf(ConsolesUiState(listOf(Ps5, twin), selected = SelectedConsole(Ps5.id, error = ConsolesError.NoAnswer)))
        rule.setContent { OrbisLinkTvTheme { ConsolesScreen(state, object : ConsolesEvents {}) } }
        rule.onNodeWithText(string(R.string.consoles_no_answer, name)).assertExists()
        state = state.copy(consoles = listOf(Ps5.copy(state = ConsoleState.Standby), twin))
        rule.waitForIdle()
        rule.onNode(SemanticsMatcher.expectValue(StateAnnouncement, "$name, ${string(R.string.console_standby)}")).assertExists()
    }

    @Test
    fun startOrMenuOpensTheSheetOfTheFocusedConsole() {
        show(registeredThree)
        enter()
        press(Key.DirectionDown)
        press(Key.DirectionRight) // Ps4's tile, in standby
        press(Key.ButtonStart)
        rule.onNodeWithText(string(R.string.sheet_address)).assertExists()
        assertFocused(R.string.console_wake) // in standby, Wake comes first
        back()
        assertTileFocused(Ps4.name)
        press(Key.Menu)
        rule.onNodeWithText(string(R.string.sheet_address)).assertExists()
    }

    // Nobody said whether it sleeps: its card has both, Play in its slot and Wake in More.
    @Test
    fun aConsoleNotKnownToBeOnCanBePlayedAndWoken() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5.copy(state = ConsoleState.Unknown)))).apply { registered += Ps5.id }
        show(repository)
        enter()
        assertFocused(R.string.hero_play)
        press(Key.Menu)
        assertFocused(R.string.console_wake)
        press(Key.DirectionCenter)
        assertEquals(listOf(Ps5.id), repository.wakeCalls)
        rule.onNodeWithText(string(R.string.console_wake_sent)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.hero_play)).assertExists()
    }

    // The step down to 44 and 36 sp needs real text measuring: ScreenshotTest (native graphics) checks it.
    @Test
    fun aLongNameIsAHeadingOfAtMostTwoLinesReadInFull() {
        val long = Ps5.copy(name = "The living room console under the big TV by the window in the hall")
        rule.setContent {
            OrbisLinkTvTheme { ConsolesScreen(ConsolesUiState(listOf(long), registeredIds = setOf(long.id), selected = SelectedConsole(long.id)), object : ConsolesEvents {}) }
        }
        val results = mutableListOf<TextLayoutResult>()
        rule.onNode(isHeading()).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        assertEquals(long.name, hero())
        assertTrue(results.single().lineCount <= 2)
    }

    // Legacy graphics draw no letters, so here only when the lamp moves; ScreenshotTest sees the dots.
    @Test
    fun theLightOfANameMovesOnlyForAChangeOrOnceWhileConnecting() {
        val ps5 = Ps5.copy(state = ConsoleState.Ready)
        var hero by mutableStateOf(ps5)
        var launching by mutableStateOf<Launching?>(null)
        var look by mutableStateOf(Appearance())
        val bar = TopBarState()
        val page = object : LifecycleOwner { override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED } }
        rule.setContent {
            OrbisLinkTvTheme(appearance = look) {
                CompositionLocalProvider(LocalTopBar provides bar, LocalLifecycleOwner provides page) {
                    ConsolesScreen(ConsolesUiState(listOf(hero), registeredIds = setOf(hero.id), selected = SelectedConsole(hero.id)), object : ConsolesEvents {}, launching = launching)
                }
            }
        }
        val lamp = rule.onNode(isHeading()).fetchSemanticsNode().config[LitBy]
        assertEquals(ps5.name, hero())
        fun frames(until: () -> Boolean): Int {
            var frames = 0
            while (!until()) { assertTrue("still waiting after $frames frames", frames++ < 1_000); rule.mainClock.advanceTimeByFrame(); rule.waitForIdle(); Thread.sleep(1) }
            return frames
        }
        rule.mainClock.autoAdvance = false
        frames { lamp.shown != null }
        assertFalse("the first name is there at once", lamp.moving)

        fun becomes(next: ConsoleState) { val was = lamp.shown; hero = hero.copy(state = next); frames { lamp.shown !== was } }
        becomes(ConsoleState.Standby)
        assertTrue(lamp.moving)
        frames { !lamp.moving }

        launching = Launching(hero.id)
        frames { lamp.moving }
        assertEquals("1.9 s", 1_900 / 16f, frames { !lamp.moving }.toFloat(), 3f)
        rule.mainClock.advanceTimeBy(6_000)
        assertFalse("only once", lamp.moving)
        launching = null
        rule.mainClock.advanceTimeBy(1_000)
        launching = Launching(hero.id, cancelling = true)
        repeat(120) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle(); assertFalse("no light once Cancel was pressed", lamp.moving) }
        launching = null
        rule.mainClock.advanceTimeBy(1_000)

        // Under a sheet, on a page that is not in front, or with the app's motion off, the change is there and nothing moves.
        for (still in listOf({ bar.covered = true }, { bar.covered = false; page.lifecycle.currentState = Lifecycle.State.STARTED }, { page.lifecycle.currentState = Lifecycle.State.RESUMED; look = look.copy(motion = Motion.Off) })) {
            still()
            becomes(if (hero.state == ConsoleState.Ready) ConsoleState.Unknown else ConsoleState.Ready)
            rule.waitForIdle()
            rule.mainClock.advanceTimeByFrame()
            assertFalse(lamp.moving)
        }
    }

    // Two names while they cross-fade: only the one that comes speaks to the lamp, here one in ordinary type, with no dots.
    @Test
    fun aNameThatLeavesLeavesNoDots() {
        val rooms = listOf(Ps4, Ps5.copy(name = "リビングのPS5"))
        var hero by mutableStateOf(rooms[0])
        rule.setContent { OrbisLinkTvTheme { ConsolesScreen(ConsolesUiState(rooms, registeredIds = rooms.map { it.id }.toSet(), selected = SelectedConsole(hero.id)), object : ConsolesEvents {}) } }
        val lamp = rule.onNode(isHeading()).fetchSemanticsNode().config[LitBy]
        rule.waitUntil(5_000) { lamp.shown != null }
        hero = rooms[1]
        repeat(40) { Thread.sleep(5); rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() }
        assertNull(lamp.shown)
    }

    // A message is no name: ordinary type, and no light.
    @Test
    fun onlyANameArchivoHasIsInDots() {
        var state by mutableStateOf(ConsolesUiState())
        rule.setContent { OrbisLinkTvTheme { ConsolesScreen(state, object : ConsolesEvents {}) } }
        fun lit() = rule.onNode(isHeading()).fetchSemanticsNode().config.getOrNull(LitBy) != null
        assertFalse(lit())
        for ((name, dots) in listOf("Sala PS4" to true, "Avó Ângela" to true, "リビングのPS5" to false, "غرفة" to false, "Sala 🎮" to false)) {
            val console = Ps5.copy(name = name)
            state = ConsolesUiState(listOf(console), registeredIds = setOf(console.id), selected = SelectedConsole(console.id))
            rule.waitForIdle()
            assertEquals(name, hero())
            assertEquals(name, dots, lit())
        }
    }

    // The settings are every console's: a step made from a PS4's sheet keeps the HEVC stored for a PS5.
    @Test
    fun aStepFromAPs4SheetKeepsTheStoredHevc() {
        val ps4 = Ps4.copy(state = ConsoleState.Ready)
        var stored by mutableStateOf(StreamSettings(codec = VideoCodec.H265))
        rule.setContent {
            OrbisLinkTvTheme {
                ConsolesScreen(
                    ConsolesUiState(listOf(ps4), registeredIds = setOf(ps4.id), selected = SelectedConsole(ps4.id)),
                    object : ConsolesEvents {},
                    streamSettings = stored,
                    onStreamSettingsChange = { stored = it },
                )
            }
        }
        // Into the screen: the focus goes to the hero's primary slot, Play; Menu opens the hero's sheet.
        rule.onNode(hasContentDescription(string(R.string.hero_more_for, ps4.name))).performSemanticsAction(SemanticsActions.RequestFocus)
        assertFocused(R.string.hero_play)
        press(Key.Menu)
        assertFocused(R.string.session_settings)
        rule.onNode(isFocused()).assert(hasText("720p · 60 fps · Auto · HEVC")) // the values as stored
        press(Key.DirectionCenter)
        assertFocused(R.string.setting_resolution)
        press(Key.DirectionRight)
        assertEquals(StreamSettings(Resolution.P1080, codec = VideoCodec.H265), stored)
        // The codec row keeps HEVC and says what this console streams instead, and why.
        repeat(3) { press(Key.DirectionDown) }
        assertFocused(R.string.setting_codec)
        rule.onNode(isFocused()).assert(hasText("HEVC"))
        val spoken = string(R.string.setting_codec_fallback, "HEVC") + ". " + string(R.string.setting_codec_ps4)
        rule.onNode(isFocused()).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, spoken))
        rule.onNodeWithText(string(R.string.setting_codec_ps4)).assertIsDisplayed()
        press(Key.DirectionCenter) // nothing to choose on a PS4
        assertEquals(VideoCodec.H265, stored.codec)
    }

    @Test
    fun theHeroSaysWhenItWasLastPlayedFromTheSavedSession() {
        val store = LastSessionStore.create(rule.activity)
        store.save(Ps5.id.uppercase(), LastSession(System.currentTimeMillis(), 72 * 60_000L, 1080, 60))
        rule.setContent {
            OrbisLinkTvTheme {
                ConsolesScreen(ConsolesUiState(listOf(Ps5, Ps4), registeredIds = setOf(Ps5.id), selected = SelectedConsole(Ps5.id)), object : ConsolesEvents {}, lastSession = store::load)
            }
        }
        rule.onNodeWithText(string(R.string.hero_last_played, "today, 1 h 12 min, 1080p 60 fps")).assertIsDisplayed()
        assertEquals(null, store.load(Ps4.id)) // never streamed: no line
    }

    @Test
    fun withoutTheExperimentalTransferTheRowHasNoReceiveTile() {
        show(FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4))), receive = false)
        assertTrue(rule.onAllNodesWithText(string(R.string.receive_from_pc)).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText(string(R.string.consoles_search_again)).assertExists()
    }

    @Test
    fun placeholdersShowUntilTheConsolesAnswerThenTheFocusLandsOnThePrimarySlot() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { discoveryGate = CompletableDeferred() }
        show(repository)
        // The stored registrations answered: the hero's text is real, only the primary slot and the row wait for discovery.
        assertEquals(2, rule.onAllNodesWithTag(LOADING_TAG).fetchSemanticsNodes().size)
        rule.onNodeWithText(string(R.string.hero_searching)).assertIsDisplayed()
        press(Key.DirectionRight) // nothing there takes the focus: it stays where it was
        rule.onNode(isFocused()).assertTextEquals("Tab")

        repository.discoveryGate!!.complete(Unit)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag(LOADING_TAG).fetchSemanticsNodes().isEmpty() }
        assertEquals(Ps5.name, hero())
        assertFocused(R.string.hero_register)
    }

    @Test
    fun aLaterSearchWithNoConsolesKeepsTheRealHeroAndItsFocus() {
        val repository = FakeRemotePlayRepository()
        show(repository)
        enter()
        repository.discoveryGate = CompletableDeferred()
        rule.onNodeWithText(string(R.string.consoles_search_again)).performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithText(string(R.string.hero_searching)).assertIsDisplayed()
        assertTrue(rule.onAllNodesWithTag(LOADING_TAG).fetchSemanticsNodes().isEmpty())
        repository.discoveryGate!!.complete(Unit)
    }

    // At the largest size with the system's larger text both do not fit under the top bar.
    @Test
    fun theLastSessionGivesRoomToTheWakeUp() {
        LastSessionStore.create(rule.activity).save(Ps4.id, LastSession(System.currentTimeMillis(), 72 * 60_000L, 1080, 60))
        val played = string(R.string.hero_last_played, "").trim()
        show(FakeRemotePlayRepository(Result.success(listOf(Ps4))).apply { registered += Ps4.id })
        enter()
        rule.onNodeWithText(played, substring = true).assertIsDisplayed()
        assertFocused(R.string.hero_wake_and_play)
        press(Key.Menu)
        press(Key.DirectionCenter)
        rule.onNodeWithText(string(R.string.console_wake_sent)).assertIsDisplayed()
        rule.onNodeWithText(played, substring = true).assertDoesNotExist()
    }

    // With a console on screen the hero says nothing of a search: its tile does, and TalkBack hears it.
    @Test
    fun theSearchAgainTileSaysThatItSearchesThenWhatCameOfIt() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5)))
        show(repository)
        enter()
        press(Key.DirectionDown)
        repeat(4) { if (rule.onAllNodes(isFocused() and hasText(string(R.string.consoles_search_again))).fetchSemanticsNodes().isEmpty()) press(Key.DirectionRight) }
        val announced = { rule.onNode(SemanticsMatcher.keyIsDefined(SearchAnnouncement)).fetchSemanticsNode().config[SearchAnnouncement] }
        assertEquals("", announced()) // nobody asked for the first one

        fun search(answer: Result<List<Console>>, outcome: String) {
            repository.discovered = answer
            repository.discoveryGate = CompletableDeferred()
            press(Key.DirectionCenter)
            assertFocused(R.string.search_running)
            assertEquals(string(R.string.search_running), announced())
            repository.discoveryGate!!.complete(Unit)
            rule.waitForIdle()
            rule.onNode(isFocused()).assert(hasText(outcome))
            assertEquals(outcome, announced())
        }
        fun alerts() = rule.onAllNodes(SemanticsMatcher.expectValue(TileIcon, OrbisIcons.Alert), useUnmergedTree = true).fetchSemanticsNodes().size
        search(Result.failure(IllegalStateException("no network")), string(R.string.search_failed))
        assertEquals(1, alerts())
        search(Result.success(listOf(Ps5)), string(R.string.search_nothing_new))
        assertEquals(0, alerts())
        search(Result.success(listOf(Ps5, Ps4, office)), rule.activity.resources.getQuantityString(R.plurals.search_found, 2, 2))
        // The new consoles come before it in the row: it is brought back whole.
        val tile = rule.onNode(isFocused()).fetchSemanticsNode()
        assertTrue("${tile.boundsInRoot} of ${tile.size}", tile.boundsInRoot.width >= tile.size.width)

        press(Key.DirectionLeft) // read, and left behind
        press(Key.DirectionRight)
        assertFocused(R.string.consoles_search_again)
        assertEquals("", announced())
    }

    // "Procurar novamente", at the largest size with the system's larger text: these tests' text does not wrap as a TV's does.
    @Test
    fun theRowsOwnTilesHaveRoomForTwoLines() {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                OrbisLinkTvTheme(UiSize.Large) { ConsolesScreen(ConsolesUiState(listOf(Ps5)), object : ConsolesEvents {}) }
            }
        }
        val layout = mutableListOf<TextLayoutResult>()
        rule.onNode(hasText(string(R.string.consoles_search_again)) and hasAnySibling(SemanticsMatcher.keyIsDefined(TileIcon)), useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
        val (style, density, room) = layout.single().layoutInput.let { Triple(it.style, it.density, it.constraints.maxHeight) }
        val lines = with(density) { 2 * style.lineHeight.toPx() }
        assertTrue("$room px for $lines", room >= lines)
    }

    private fun tipCard() = rule.onAllNodes(hasContentDescription(string(R.string.promo_pc_card_description))).fetchSemanticsNodes()

    @Test
    fun downFromATileReachesTheTipCardAndUpOrBackReturnsToThatTile() {
        show(FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4))).apply { registered += Ps5.id }, tip = true)
        enter()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        assertTileFocused(Ps4.name)
        press(Key.DirectionDown)
        rule.onNode(isFocused()).assert(hasContentDescription(string(R.string.promo_pc_card_description)))
        press(Key.DirectionLeft) // nothing beside it
        rule.onNode(isFocused()).assert(hasContentDescription(string(R.string.promo_pc_card_description)))
        press(Key.DirectionUp)
        assertTileFocused(Ps4.name)
        press(Key.DirectionDown)
        back()
        rule.waitForIdle()
        assertTileFocused(Ps4.name)
    }

    @Test
    fun theTipOpensItsDetailsAndDontShowAgainRemovesItUntilTheToggleIsOn() {
        show(FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4))).apply { registered += Ps5.id }, tip = true)
        enter()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        rule.waitForIdle()
        assertFocused(R.string.sheet_close) // the details, Close first
        rule.onNodeWithText(string(R.string.promo_pc_url)).assertIsDisplayed()
        back()
        rule.waitForIdle()
        rule.onNode(isFocused()).assert(hasContentDescription(string(R.string.promo_pc_card_description)))

        press(Key.DirectionCenter)
        rule.waitForIdle()
        press(Key.DirectionRight)
        assertFocused(R.string.promo_dont_show)
        press(Key.DirectionCenter)
        rule.waitForIdle()
        assertTrue(tipCard().isEmpty())
        assertTileFocused(Ps5.name)
        assertFalse(AppearanceStore(tipPrefs).load().siblingTip) // kept off after a restart

        appearance = appearance.copy(siblingTip = true) // Settings > Appearance > Show
        rule.waitForIdle()
        assertEquals(1, tipCard().size)
    }

    @Test
    fun noTipWithoutAConsole() {
        show(FakeRemotePlayRepository(), tip = true)
        assertTrue(tipCard().isEmpty())
        rule.onNodeWithText(string(R.string.consoles_empty)).assertIsDisplayed()
    }

    @Test
    fun theEmptyStateOffersAddByAddressThenSearchAgain() {
        val repository = FakeRemotePlayRepository()
        show(repository)
        rule.onNodeWithText(string(R.string.consoles_empty)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.hero_empty_hint)).assertIsDisplayed()
        enter()
        assertFocused(R.string.consoles_add_by_address)
        press(Key.DirectionRight)
        assertFocused(R.string.consoles_search_again)
        press(Key.DirectionCenter)
        assertEquals(2, repository.discoverCalls)
        assertFocused(R.string.consoles_search_again)
    }

    @Test
    fun aFailedSearchSaysWhyAndWhatToDo() {
        show(FakeRemotePlayRepository(Result.failure(IllegalStateException("no network"))))
        rule.onNodeWithText(string(R.string.consoles_error_discovery)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.hero_error_hint)).assertIsDisplayed()
        enter()
        assertFocused(R.string.consoles_search_again) // the fix first, adding by address second
        press(Key.DirectionRight)
        assertFocused(R.string.consoles_add_by_address)
    }

    // The unlock label and the hero's live region: an answer from the probe shows; TalkBack hears a state change of the
    // same console, never a hero swap.
    @Test
    fun theMetaLineShowsTheUnlockAndOnlyTheSameConsolesStateChangeIsAnnounced() {
        var state by mutableStateOf(
            ConsolesUiState(listOf(Ps5, Ps4), registeredIds = setOf(Ps5.id, Ps4.id), selected = SelectedConsole(Ps5.id), unlocks = mapOf(Ps5.id to Unlock.Hen("GoldHEN", "2.4b18"))),
        )
        rule.setContent { OrbisLinkTvTheme { ConsolesScreen(state, object : ConsolesEvents {}) } }
        rule.onNodeWithText("GoldHEN 2.4b18", useUnmergedTree = true).assertExists()
        val announced = { rule.onNode(SemanticsMatcher.keyIsDefined(StateAnnouncement)).fetchSemanticsNode().config[StateAnnouncement] }
        state = state.copy(selected = SelectedConsole(Ps4.id)) // a hero swap: nothing said
        rule.mainClock.advanceTimeBy(500)
        assertEquals("", announced())
        rule.onNodeWithText(string(R.string.unlock_remote_play_only), useUnmergedTree = true).assertDoesNotExist() // not probed: nothing
        state = state.copy(consoles = listOf(Ps5, Ps4.copy(state = ConsoleState.Ready)), unlocks = state.unlocks + (Ps4.id to Unlock.RemotePlayOnly))
        rule.mainClock.advanceTimeBy(500)
        assertEquals("${Ps4.name}, ${string(R.string.console_ready)}", announced())
        rule.onNodeWithText(string(R.string.unlock_remote_play_only), useUnmergedTree = true).assertExists()
        // and no other live region has anything to say
        assertEquals(1, rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)).fetchSemanticsNodes().size)
    }

    // The card's name and the sheet's follow the one decision, with both folders left on the PS4.
    @Test
    fun theCardNamesWhoAnsweredAndTheSheetSaysWhenNobodyDid() {
        val ps4 = Ps4.copy(state = ConsoleState.Ready)
        val both = listOf("GoldHEN", "nexHEN").map { FtpEntry(it, "/data/$it", isDirectory = true) }
        fun found(installer: PackageInstaller?, data: List<FtpEntry> = both, greeting: String = "220 ftp") = mapOf(ps4.id to UnlockDetect.detect(greeting, data, installer = installer))
        var state by mutableStateOf(ConsolesUiState(listOf(ps4), registeredIds = setOf(ps4.id), selected = SelectedConsole(ps4.id), unlocks = found(PackageInstaller.NexhenPs4)))
        rule.setContent { OrbisLinkTvTheme { ConsolesScreen(state, object : ConsolesEvents {}, onOpenStore = {}) } }
        fun named(name: String) = rule.onAllNodesWithText(name, useUnmergedTree = true).fetchSemanticsNodes().size
        for ((name, unlocks) in listOf("nexHEN" to found(PackageInstaller.NexhenPs4), "HEN" to found(PackageInstaller.Rpi), "GoldHEN" to found(PackageInstaller.Rpi, greeting = "220 GoldHEN FTP Server"), "HEN" to found(null))) {
            state = state.copy(unlocks = unlocks)
            rule.mainClock.advanceTimeBy(500)
            assertEquals(name, 2, named(name)) // the hero's line and the tile's pill
            rule.onNodeWithText(string(R.string.console_store), useUnmergedTree = true).assertExists()
        }
        rule.onNode(hasContentDescription(string(R.string.hero_more_for, ps4.name))).performSemanticsAction(SemanticsActions.RequestFocus)
        press(Key.Menu)
        rule.mainClock.advanceTimeBy(500)
        assertEquals(1, named(string(R.string.unlock_unknown)))
        state = state.copy(unlocks = found(null, both.take(1)))
        rule.mainClock.advanceTimeBy(500)
        assertEquals(1, named(string(R.string.unlock_by_folder, "GoldHEN")))
    }

    // The Store's and the trophies' buttons follow the probe: there while the console is unlocked, gone once it is not.
    @Test
    fun theStoreAndTheTrophiesAreThereOnlyWhileTheConsoleIsUnlocked() {
        val state = ConsolesUiState(listOf(Ps5), registeredIds = setOf(Ps5.id), selected = SelectedConsole(Ps5.id))
        var unlocks by mutableStateOf(mapOf<String, Unlock>(Ps5.id to Unlock.Hen("etaHEN", null, port = 1337)))
        var trophies by mutableStateOf(emptySet<String>())
        rule.setContent { OrbisLinkTvTheme { ConsolesScreen(state.copy(unlocks = unlocks, trophies = trophies), object : ConsolesEvents {}, onOpenStore = {}, onOpenTrophies = {}) } }
        rule.onNodeWithText(string(R.string.console_store), useUnmergedTree = true).assertExists()
        rule.onNodeWithText(string(R.string.console_trophies), useUnmergedTree = true).assertDoesNotExist() // none to read there
        trophies = setOf(Ps5.id)
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText(string(R.string.console_trophies), useUnmergedTree = true).assertExists()
        for (lost in listOf(mapOf(Ps5.id to Unlock.RemotePlayOnly), emptyMap())) {
            unlocks = lost
            rule.mainClock.advanceTimeBy(500)
            rule.onNodeWithText(string(R.string.console_store), useUnmergedTree = true).assertDoesNotExist()
            rule.onNodeWithText(string(R.string.console_trophies), useUnmergedTree = true).assertDoesNotExist()
        }
    }

    // It was being sent when its page was left: the button turns into the other under the focus, which stays on it.
    @Test
    fun theButtonThatSendsNovaKeepsTheFocusWhenItIsThere() {
        val runs = MutableStateFlow(emptySet<String>())
        val viewModel = ConsolesViewModel(registeredThree, Dispatchers.Unconfined, novaRuns = runs)
        rule.setContent { OrbisLinkTvTheme { ConsolesRoute(viewModel, onOpenNova = {}) } }
        rule.onNodeWithText(string(R.string.nova_connect)).performSemanticsAction(SemanticsActions.RequestFocus) // from outside it lands on Play
        repeat(2) { press(Key.DirectionRight) }
        assertFocused(R.string.nova_connect)
        for ((known, name) in listOf(setOf(Ps5.id) to R.string.console_nova, setOf(Ps4.id) to R.string.nova_connect)) {
            runs.value = known
            rule.waitForIdle()
            assertFocused(name)
        }
    }

    @Test
    fun addByAddressRejectsInvalidInputThenShowsTheRepositoryFailure() {
        val repository = FakeRemotePlayRepository()
        show(repository)
        enter()
        press(Key.DirectionCenter) // Add by IP address, the primary slot while there is no console
        rule.onNode(isFocused()).assert(hasSetTextAction())

        submit("192.0.2.300")
        rule.onNodeWithText(string(R.string.consoles_address_invalid)).assertIsDisplayed()
        assertTrue(repository.addCalls.isEmpty())

        // Up leaves the buttons for the field; the field never traps the D-pad.
        press(Key.DirectionUp)
        rule.onNode(isFocused()).assert(hasSetTextAction())
        submit("192.0.2.40")
        assertEquals(listOf("192.0.2.40"), repository.addCalls)
        rule.onNodeWithText(string(R.string.consoles_no_answer, "192.0.2.40")).assertIsDisplayed()

        press(Key.DirectionRight)
        assertFocused(R.string.consoles_add_cancel)
        press(Key.DirectionCenter)
        rule.onNodeWithText(string(R.string.consoles_empty)).assertIsDisplayed()
        assertFocused(R.string.consoles_add_by_address)
    }

    @Test
    fun backClosesTheFormOntoTheTileThatOpenedIt() {
        show(FakeRemotePlayRepository(Result.success(listOf(Ps5))))
        openAddFormFromTheRow()
        back()
        rule.onNodeWithText(string(R.string.consoles_title)).assertIsDisplayed()
        assertFocused(R.string.consoles_add_by_address)
    }

    // Regression (seen on a TV): focusing the field popped the system keyboard by itself. Only Center opens it, and it
    // is gone once a submit from its Done moves the focus on, so it never sits over the registration keypad.
    @Test
    fun theSystemKeyboardOpensOnlyOnCenterAndClosesOnSubmit() {
        show(FakeRemotePlayRepository(Result.success(listOf(Ps5)), answers = mapOf(Ps5.address to Ps5)))
        openAddFormFromTheRow()
        assertEquals(false, rule.softInputVisible())
        press(Key.DirectionCenter)
        assertEquals(true, rule.softInputVisible())
        rule.onNode(isFocused()).performTextReplacement(Ps5.address)
        rule.onNode(isFocused()).performImeAction()
        assertFocused(R.string.consoles_add_by_address) // back on the tile that opened the form
        assertEquals(false, rule.softInputVisible())
    }

    // A remote whose OK sends Enter, as in NumericKeypadTest: in a field that is Done, and it sent the empty address.
    @Test
    fun okThatArrivesAsEnterOpensTheKeyboardAndTheNextEnterSubmits() {
        show(FakeRemotePlayRepository(Result.success(listOf(Ps5))))
        openAddFormFromTheRow()
        val invalid = string(R.string.consoles_address_invalid)
        rule.onNode(isFocused()).performKeyInput { keyDown(Key.Enter); advanceEventTime(2_000); keyUp(Key.Enter) } // held: it repeats
        assertEquals(true, rule.softInputVisible())
        rule.onNodeWithText(invalid).assertDoesNotExist()
        press(Key.Enter)
        rule.onNodeWithText(invalid).assertExists()
    }

    // Refused, the address is there to be corrected: OK opens the keyboard again, it does not send the same one.
    @Test
    fun afterARefusedAddressOkOpensTheKeyboardAgain() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5)))
        show(repository)
        openAddFormFromTheRow()
        for ((i, ok) in listOf(Key.Enter, Key.DirectionCenter, Key.Enter).withIndex()) {
            press(ok)
            assertEquals("$ok", true, rule.softInputVisible())
            assertEquals(i, repository.addCalls.size)
            rule.onNode(isFocused()).performTextReplacement("192.0.2.9$i")
            rule.onNode(isFocused()).performImeAction()
            rule.onNodeWithText(string(R.string.consoles_no_answer, "192.0.2.9$i")).assertExists()
            rule.hideSoftInput()
        }
        // Left as it is, the same address goes again: the console may be on by now.
        press(Key.Enter)
        assertEquals(true to 3, rule.softInputVisible() to repository.addCalls.size)
        rule.hideSoftInput()
        press(Key.Enter)
        assertEquals(listOf("192.0.2.92", "192.0.2.92"), repository.addCalls.drop(2))
        // Corrected, Enter sends it at once.
        rule.onNode(isFocused()).performTextReplacement("192.0.2.93")
        press(Key.Enter)
        assertEquals("192.0.2.93", repository.addCalls.last())
    }

    @Test
    fun okWhileAnAddressIsBeingTriedDoesNotMakeTheNextOneSendItAgain() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { addGate = CompletableDeferred() }
        show(repository)
        openAddFormFromTheRow()
        press(Key.Enter)
        rule.onNode(isFocused()).performTextReplacement("192.0.2.99")
        rule.onNode(isFocused()).performImeAction()
        if (rule.softInputVisible()) rule.hideSoftInput()
        press(Key.Enter)
        repository.addGate!!.complete(Unit)
        rule.onNodeWithText(string(R.string.consoles_no_answer, "192.0.2.99")).assertExists()
        if (rule.softInputVisible()) rule.hideSoftInput()
        press(Key.Enter)
        assertEquals(true to 1, rule.softInputVisible() to repository.addCalls.size)
    }

    @Test
    fun theAddressFieldHasANameForTalkBack() {
        show(FakeRemotePlayRepository(Result.success(listOf(Ps5))))
        openAddFormFromTheRow()
        rule.onNode(isFocused()).assertContentDescriptionEquals(string(R.string.consoles_address_label))
    }

    @Test
    fun aConsoleFoundByScanAndByAddressIsListedOnceAndBecomesTheHero() {
        val woken = Ps5.copy(state = ConsoleState.Standby)
        show(FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4)), answers = mapOf(Ps4.address to Ps4, Ps5.address to woken)))
        assertEquals(Ps5.name, hero())
        openAddFormFromTheRow()
        submit(Ps5.address)

        rule.onAllNodes(hasContentDescription("${Ps5.name}, ", substring = true)).assertCountEquals(1)
        rule.onNode(hasContentDescription("${Ps5.name}, PS5, ${string(R.string.console_standby)}", substring = true)).assertExists()
        assertEquals(Ps5.name, hero())
    }

    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    /** Types into the focused field and presses the form's Add button with the D-pad. */
    private fun submit(address: String) {
        rule.onNode(isFocused()).performTextReplacement(address)
        press(Key.DirectionDown)
        assertFocused(R.string.consoles_add_confirm)
        press(Key.DirectionCenter)
    }

    private fun openAddFormFromTheRow() {
        enter()
        press(Key.DirectionDown)
        repeat(6) { if (rule.onAllNodes(isFocused() and hasText(string(R.string.consoles_add_by_address))).fetchSemanticsNodes().isEmpty()) press(Key.DirectionRight) }
        assertFocused(R.string.consoles_add_by_address)
        press(Key.DirectionCenter)
        rule.onNode(isFocused()).assert(hasSetTextAction())
    }

    private companion object {
        val PrimaryOf = listOf(R.string.hero_play, R.string.hero_wake_and_play, R.string.hero_register)
    }
}
