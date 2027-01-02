// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.settings

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.store.ActivityJob
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleActivity
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleStore
import io.github.nosferatuzodd7.orbislinktv.store.FakeConsole
import io.github.nosferatuzodd7.orbislinktv.store.FakeStoreWeb
import io.github.nosferatuzodd7.orbislinktv.store.Leftover
import io.github.nosferatuzodd7.orbislinktv.store.Leftovers
import io.github.nosferatuzodd7.orbislinktv.store.OtherJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreFailure
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.store.StoreJobs
import io.github.nosferatuzodd7.orbislinktv.store.StoreOutcome
import io.github.nosferatuzodd7.orbislinktv.store.Told
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StorageScreenTest {
    @get:Rule(order = 0) val temp = TemporaryFolder()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()

    private val scope = CoroutineScope(Dispatchers.Default)
    @Volatile private var clock = 0L
    private val jobs = StoreJobs(scope, { _, _ -> true }, now = { clock })
    private val staging = "/data/orbislink/staging"
    private val first = FakeConsole().file("$staging/ffffffff/7/Jogo de Exemplo.exfat.orbislink-part", "1234").file("/data/orbislink/previous/PPSA99999-2/eboot.bin", "123")
    private val second = FakeConsole()
    private val other = Ps5.copy(id = "0A1B2C3D4E6F", name = "Quarto PS5")
    private lateinit var viewModel: StorageViewModel

    @After fun tearDown() { scope.cancel(); if (::viewModel.isInitialized) viewModel.viewModelScope.cancel() }

    /** All but what this TV says there of its own jobs. */
    private fun FakeConsole.left() = files.keys.filterTo(HashSet()) { "/activity/" !in it }

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun press(key: Key) { rule.onNode(isFocused()).performKeyInput { pressKey(key) }; rule.waitForIdle() }
    private fun assertFocused(text: String) = rule.onNode(isFocused()).assertTextEquals(text)
    /** Looking at the page is what lets the main thread go on. */
    private fun until(what: (StorageUiState) -> Boolean) { rule.waitUntil(10_000) { rule.onAllNodes(isRoot()).fetchSemanticsNodes(); what(viewModel.state.value) }; rule.waitForIdle() }
    private fun settled() = until { !it.busy }

    /** The consoles unlocked by the time it looks again; null, the same. */
    private var now: Map<io.github.nosferatuzodd7.orbislinktv.remoteplay.Console, ConsoleStore>? = null

    private fun store(console: io.github.nosferatuzodd7.orbislinktv.remoteplay.Console, port: Int = 1337, files: (Int) -> FakeConsole) =
        FakeStoreWeb().downloader.let { web -> ConsoleStore(console, Unlock.Hen("etaHEN", null, port = port), jobs, temp.root, "0a1b2c3d", files, web, web) }

    private fun page(vararg consoles: Pair<io.github.nosferatuzodd7.orbislinktv.remoteplay.Console, FakeConsole>) {
        val stores = consoles.associate { (console, files) -> console to store(console) { files } }
        viewModel = StorageViewModel(stores, jobs, { now ?: stores })
        rule.setContent {
            OrbisLinkTvTheme {
                Column {
                    OrbisButton(onClick = {}) { Text("Tab") } // where the window hands a focus that is lost
                    StorageRoute(viewModel)
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun whatIsLeftIsListedWithItsSizeAndGoesOnlyWhenAsked() {
        page(Ps5 to first)
        settled()
        assertFocused(string(R.string.storage_look_again))
        rule.onNodeWithText("2 items", substring = true).assertIsDisplayed()
        press(Key.DirectionDown)
        assertTrue(rule.onAllNodes(isFocused() and hasText("Jogo de Exemplo.exfat")).fetchSemanticsNodes().isNotEmpty())
        press(Key.DirectionCenter)
        assertFocused(string(R.string.consoles_add_cancel)) // the safe answer
        rule.onNodeWithText(string(R.string.storage_ask_left)).assertIsDisplayed()
        press(Key.DirectionCenter)
        assertTrue(rule.onAllNodes(isFocused() and hasText("Jogo de Exemplo.exfat")).fetchSemanticsNodes().isNotEmpty())
        assertEquals(2, first.left().size)

        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        assertFocused(string(R.string.accounts_delete))
        press(Key.DirectionCenter)
        settled()
        assertEquals(setOf("/data/orbislink/previous/PPSA99999-2/eboot.bin"), first.left())
        assertFocused(string(R.string.storage_look_again))
        rule.onNodeWithText(string(R.string.storage_deleted, "Jogo de Exemplo.exfat")).assertIsDisplayed()
        rule.onNodeWithText("1 item", substring = true).assertIsDisplayed()

        // What grew since it was listed is being written to: it stays, and the list is read again.
        first.file("/data/orbislink/previous/PPSA99999-2/more.bin", "1")
        press(Key.DirectionDown); press(Key.DirectionCenter); press(Key.DirectionRight); press(Key.DirectionCenter)
        settled()
        assertEquals(2, first.left().size)
        rule.onNodeWithText(string(R.string.storage_changed), substring = true).assertIsDisplayed()
    }

    @Test
    fun whatAnotherDeviceUsesIsNotDeletedAndOneThatGaveNoNewsIsAskedAboutWithTheFocusOnCancel() {
        val one = ActivityJob("8f2b7d1e5a904c63", "install_pkg", "pc", "sending", "Jogo de Exemplo.exfat", paths = listOf("$staging/ffffffff/7"))
        first.file("/data/orbislink/activity/ffffffff.json", ConsoleActivity.write("ffffffff", "c41b09e2", 1, listOf(one), emptyList()))
        fun delete() {
            rule.onNodeWithText(string(R.string.storage_look_again)).requestFocus() // it is there or on the row, as the list was quick to come or not
            listOf(Key.DirectionDown, Key.DirectionCenter, Key.DirectionRight, Key.DirectionCenter).forEach(::press)
        }
        page(Ps5 to first)
        settled()
        repeat(2) {
            delete()
            settled()
            rule.onNodeWithText("The PC is using this now.").assertIsDisplayed()
            clock += 25_000
        }
        delete()
        until { it.other != null }
        assertFocused(string(R.string.consoles_add_cancel))
        press(Key.DirectionCenter)
        settled()
        assertEquals(2, viewModel.state.value.left!!.items.size)
        delete()
        until { it.other != null }
        press(Key.DirectionRight)
        assertFocused(string(R.string.accounts_delete))
        press(Key.DirectionCenter)
        settled()
        rule.onNodeWithText(string(R.string.storage_deleted, "Jogo de Exemplo.exfat")).assertIsDisplayed()
        assertEquals(1, viewModel.state.value.left!!.items.size)
    }

    // The console may answer before the closed question is gone from the screen, and its Delete had the focus.
    @Test
    fun aQuestionThatTakesThePlaceOfAnotherHasTheFocusOnCancel() {
        val left = Leftover(Leftover.Kind.Previous, "/data/orbislink/previous/PPSA99999-2", "PPSA99999", true, 3, "")
        fun asks(id: String) = StoreJob.Asks(Ps5, left.name, StoreStep.Stage.Deleting, listOf(OtherJob(id, ActivityJob("8f2b7d1e5a904c63", "uninstall", "pc", "sending", "PPSA99999"), true)), Told()) { true }
        var state by mutableStateOf(StorageUiState(listOf(Ps5), left = Leftovers(listOf(left), whole = true), asked = left))
        rule.setContent { OrbisLinkTvTheme { StorageScreen(state) } }
        for (next in listOf(state.copy(asked = null, other = asks("0000000a")), state.copy(asked = null, other = asks("0000000b")))) {
            assertFocused(string(R.string.consoles_add_cancel))
            press(Key.DirectionRight)
            assertFocused(string(R.string.accounts_delete))
            state = next
            rule.waitForIdle()
        }
        assertFocused(string(R.string.consoles_add_cancel))
    }

    @Test
    fun eachConsoleHasItsOwnListAndOneThatIsGoneSaysSo() {
        page(Ps5 to first, other to second)
        settled()
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        settled()
        assertEquals(other, viewModel.state.value.chosen)
        rule.onNodeWithText(string(R.string.storage_nothing)).assertIsDisplayed()
        second.gone = true
        press(Key.DirectionDown); press(Key.DirectionCenter)
        settled()
        assertEquals(StoreFailure.ConsoleLost, viewModel.state.value.error!!.failure)
        rule.onAllNodesWithText(string(R.string.storage_nothing)).assertCountEquals(0)
    }

    /** A Store job holds the new look, the focus goes up to the second console's chip, and then the consoles are as in [now]. */
    private fun lookAgainWithTheFocusOnTheSecondChip() {
        settled()
        val gate = CountDownLatch(1)
        assertTrue(jobs.start(Ps5, "Jogo de Exemplo") { gate.await(); StoreOutcome(R.string.hbstore_installed) })
        press(Key.DirectionCenter)
        until { it.waits }
        press(Key.DirectionUp); press(Key.DirectionRight)
        gate.countDown()
        settled()
    }

    @Test
    fun aChipThatGoesWithTheFocusGivesItToLookAgain() {
        now = mapOf(Ps5 to store(Ps5) { first })
        page(Ps5 to first, other to second)
        lookAgainWithTheFocusOnTheSecondChip()
        assertEquals(listOf(Ps5), viewModel.state.value.consoles)
        assertFocused(string(R.string.storage_look_again))
    }

    @Test
    fun oneOfThreeConsolesThatGoesWithTheFocusGivesItToLookAgain() {
        val third = Ps5.copy(id = "0A1B2C3D4E70", name = "Sala PS5")
        now = mapOf(Ps5 to store(Ps5) { first }, third to store(third) { second })
        page(Ps5 to first, other to second, third to second)
        lookAgainWithTheFocusOnTheSecondChip()
        assertEquals(listOf(Ps5, third), viewModel.state.value.consoles)
        assertFocused(string(R.string.storage_look_again))
    }

    // The one looked at is no longer unlocked, and one more is by now.
    @Test
    fun theFocusStaysOnItsConsoleWhenTheOthersChange() {
        val third = Ps5.copy(id = "0A1B2C3D4E70", name = "Sala PS5")
        now = mapOf(other to store(other) { second }, third to store(third) { second })
        page(Ps5 to first, other to second)
        lookAgainWithTheFocusOnTheSecondChip()
        assertFocused(other.name)
        assertEquals(listOf(Ps5, other, third), viewModel.state.value.consoles)
        press(Key.DirectionCenter)
        settled()
        assertEquals(other, viewModel.state.value.chosen)
    }

    @Test
    fun theQuestionSaysOfWhichConsoleItIs() {
        page(Ps5 to first, other to second)
        settled()
        viewModel.ask(viewModel.state.value.left!!.items.first())
        rule.waitForIdle()
        rule.onAllNodesWithText(Ps5.name).assertCountEquals(2) // its chip, and the question
    }

    // Its own transfer would be in the list, and a console's FTP server does not take kindly to two at once.
    @Test
    fun whileTheStoreWorksTheListWaits() {
        val gate = CountDownLatch(1)
        assertTrue(jobs.start(Ps5, "Jogo de Exemplo") { gate.await(); StoreOutcome(R.string.hbstore_installed) })
        page(Ps5 to first)
        until { it.waits }
        rule.onNodeWithText(string(R.string.storage_waits)).assertIsDisplayed()
        assertEquals(null, viewModel.state.value.left)
        gate.countDown()
        settled()
        assertEquals(2, viewModel.state.value.left!!.items.size)
        assertFalse(jobs.state.value is StoreJob.Running)
    }

    // Only the Store's job says where it left the user's files, and a deletion here takes its place.
    @Test
    fun howTheStoresJobEndedIsSaidBeforeAnythingIsDeleted() {
        val gate = CountDownLatch(1)
        assertTrue(jobs.start(Ps5, "Jogo de Exemplo") { gate.await(); StoreOutcome(R.string.hbstore_installed_app, left = listOf("/data/orbislink/previous/PPSA99999-1/save.dat")) })
        page(Ps5 to first)
        until { it.waits }
        viewModel.ask(Leftover(Leftover.Kind.Other, "/x", "x", false, 1, "")) // nothing is asked while it is busy
        assertEquals(null, viewModel.state.value.asked)
        gate.countDown()
        settled()
        rule.onNodeWithText("save.dat", substring = true).assertIsDisplayed()
    }

    @Test
    fun howAJobEndedIsSaidOnlyOfItsOwnConsole() {
        assertTrue(jobs.start(other, "Jogo de Exemplo") { StoreOutcome(R.string.hbstore_installed_app, left = listOf("/data/orbislink/previous/PPSA99999-1/save.dat")) })
        page(Ps5 to first, other to second)
        settled()
        assertEquals(null, viewModel.state.value.note)
        // A deletion here meanwhile does not take its place, and it is said once.
        viewModel.ask(viewModel.state.value.left!!.items.first())
        viewModel.agree()
        settled()
        rule.onNodeWithText(string(R.string.storage_deleted, "Jogo de Exemplo.exfat")).assertIsDisplayed()
        viewModel.choose(other)
        settled()
        rule.onNodeWithText("save.dat", substring = true).assertIsDisplayed()
        viewModel.lookAgain()
        settled()
        assertEquals(null, viewModel.state.value.note)
        for (console in listOf(Ps5, other)) {
            viewModel.choose(console)
            settled()
            assertEquals(console to null, viewModel.state.value.let { it.chosen to it.note })
        }
    }

    @Test
    fun oneConsoleIsReadAfterTheOther() {
        val begun = CountDownLatch(1)
        val gate = CountDownLatch(1)
        first.loses = { begun.countDown(); gate.await(); false }
        var early = false
        second.loses = { if (gate.count > 0) early = true; false }
        page(Ps5 to first, other to second)
        until { begun.count == 0L } // one not begun yet is given up at once
        viewModel.choose(other)
        rule.waitForIdle()
        Thread.sleep(200)
        gate.countDown()
        settled()
        assertFalse(early)
        assertEquals(0, viewModel.state.value.left!!.items.size)
    }

    @Test
    fun howADeletionEndedIsNotSaidUnderAnotherConsole() {
        page(Ps5 to first, other to second)
        settled()
        val gate = CountDownLatch(1)
        first.loses = { if (it.startsWith("delete ")) gate.await(); false }
        viewModel.ask(viewModel.state.value.left!!.items.first())
        viewModel.agree()
        rule.waitForIdle()
        viewModel.choose(other)
        assertEquals(null, viewModel.state.value.left) // nor the other's list
        rule.waitForIdle()
        gate.countDown()
        settled()
        assertEquals(1, first.left().size)
        assertEquals(other to null, viewModel.state.value.let { it.chosen to it.note })
        viewModel.choose(Ps5) // but it is said under its own
        settled()
        rule.onNodeWithText(string(R.string.storage_deleted, "Jogo de Exemplo.exfat")).assertIsDisplayed()
    }

    @Test
    fun lookingAgainDuringADeletionIsDoneAfterIt() {
        page(Ps5 to first, other to second)
        settled()
        val gate = CountDownLatch(1)
        first.loses = { if (it.startsWith("delete ")) gate.await(); false }
        viewModel.ask(viewModel.state.value.left!!.items.first())
        viewModel.agree()
        now = mapOf(Ps5 to store(Ps5) { first })
        viewModel.lookAgain()
        rule.waitForIdle()
        gate.countDown()
        settled()
        assertEquals(listOf(Ps5), viewModel.state.value.consoles)
        assertEquals(1, viewModel.state.value.left!!.items.size)
        rule.onNodeWithText(string(R.string.storage_deleted, "Jogo de Exemplo.exfat")).assertIsDisplayed()
    }

    // A Store job that begins then would be a second one at the same FTP server.
    @Test
    fun closingThePageStopsItsReading() {
        val asked = CountDownLatch(1)
        val gate = CountDownLatch(1)
        val calls = AtomicInteger()
        first.loses = { if (it.startsWith("list ") && calls.incrementAndGet() == 2) { asked.countDown(); gate.await() }; false }
        page(Ps5 to first)
        assertTrue(asked.await(5, TimeUnit.SECONDS))
        viewModel.viewModelScope.cancel()
        gate.countDown()
        Thread.sleep(500)
        assertEquals(2, calls.get())
    }

    // Nor does it go on through the folders of what it was measuring.
    @Test
    fun closingThePageStopsTheCountingOfASize() {
        val item = "$staging/ffffffff/7"
        for (name in 'a'..'e') first.file("$item/$name/1.dat", "1")
        val asked = CountDownLatch(1)
        val gate = CountDownLatch(1)
        val inside = CopyOnWriteArrayList<String>()
        first.loses = { if (it.startsWith("list $item/")) { inside += it; asked.countDown(); gate.await() }; false }
        page(Ps5 to first)
        assertTrue(asked.await(5, TimeUnit.SECONDS))
        viewModel.viewModelScope.cancel()
        gate.countDown()
        Thread.sleep(500)
        assertEquals(1, inside.size)
    }

    // Another jailbreak since the page opened, with its FTP server on another port, and another console unlocked.
    @Test
    fun lookingAgainIsAtTheConsolesAsTheyAreNow() {
        val dead = FakeConsole().apply { gone = true }
        page(Ps5 to dead)
        settled()
        assertEquals(StoreFailure.ConsoleLost, viewModel.state.value.error!!.failure)
        val moved = Ps5.copy(address = "192.0.2.99")
        now = mapOf(moved to store(moved, port = 2121) { if (it == 2121) first else dead }, other to store(other) { second })
        press(Key.DirectionCenter)
        settled()
        assertEquals(null, viewModel.state.value.error)
        assertEquals(moved to 2, viewModel.state.value.let { it.chosen to it.left!!.items.size })
        assertEquals(listOf(moved, other), viewModel.state.value.consoles)
        // One no longer unlocked stays on the page, with what its reading says.
        first.gone = true
        now = mapOf(other to store(other) { second })
        press(Key.DirectionDown)
        viewModel.lookAgain()
        settled()
        assertEquals(moved to StoreFailure.ConsoleLost, viewModel.state.value.let { it.chosen to it.error?.failure })
    }

    @Test
    fun aYesThatFindsAnotherJobUnderWayIsAnswered() {
        page(Ps5 to first)
        settled()
        val one = viewModel.state.value.left!!.items.first()
        viewModel.ask(one)
        val gate = CountDownLatch(1)
        assertTrue(jobs.start(Ps5, "Jogo de Exemplo") { gate.await(); StoreOutcome(R.string.hbstore_installed) })
        viewModel.agree()
        until { it.waits }
        rule.onNodeWithText(string(R.string.hbstore_nothing_deleted, one.name)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.storage_waits)).assertIsDisplayed()
        gate.countDown()
        settled()
        assertEquals(2, viewModel.state.value.left!!.items.size)
    }

    // A question of the Store's is answered here too, once its page is closed.
    @Test
    fun aYesToAnInstallBeginsAfterAnotherConsolesJob() {
        page(Ps5 to first)
        settled()
        val theirs = ActivityJob("8f2b7d1e5a904c63", "store_app", "pc", "sending", "Outro", "PPSA99998")
        first.file("/data/orbislink/activity/3f9a1c07.json", ConsoleActivity.write("3f9a1c07", "c41b09e2", 1, listOf(theirs), emptyList()))
        val said = StoreJobs.Said(jobs.activity(Ps5, 1337, "0a1b2c3d") { first }) { ActivityJob(it, "store_app", "tv", "waiting", "Outro", "PPSA99998") }
        var installed = false
        jobs.start(Ps5, "Outro", titleId = "PPSA99998", said = said, several = true) { installed = true; StoreOutcome(R.string.hbstore_installed) }
        rule.waitUntil(10_000) { jobs.state.value is StoreJob.Asks }
        viewModel.lookAgain()
        until { it.other != null }
        val gate = CountDownLatch(1)
        assertTrue(jobs.start(other, "Segundo") { gate.await(); StoreOutcome(R.string.hbstore_installed) })
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        rule.onNodeWithText(string(R.string.storage_waits)).assertIsDisplayed()
        assertEquals(listOf(Triple("Outro", "PPSA99998", true)), jobs.waiting.value.map { Triple(it.name, it.titleId, it.several) })
        gate.countDown()
        settled()
        assertTrue(installed)
        assertEquals(R.string.hbstore_installed, (viewModel.state.value.note as StoreJob.Done).outcome.message)
        assertEquals(2, viewModel.state.value.left!!.items.size)
    }

    @Test
    fun aReadingThatBreaksInAnUnforeseenWayIsAnError() {
        first.loses = { throw IllegalStateException() }
        page(Ps5 to first)
        settled()
        assertEquals(StoreFailure.Unexpected, viewModel.state.value.error?.failure)
    }

    @Test
    fun withNoUnlockedConsoleItSaysWhatToDo() {
        page()
        rule.onNodeWithText(string(R.string.storage_none_unlocked)).assertIsDisplayed()
    }

    @Test
    fun theDateIsTheTvsOwnWhenTheServerSaysOneThatCanBeRead() {
        val year = Regex("Dec 2\\d, 2026")
        for (told in listOf("20261224183000", "20261224183000.123")) assertTrue(date(rule.activity, told), year.matches(date(rule.activity, told)))
        for (told in listOf("Dec 24 18:30", "12-24-26 06:30PM", "", "20269924183000")) assertEquals(told, date(rule.activity, told))
    }
}
