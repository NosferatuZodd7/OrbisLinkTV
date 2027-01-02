package io.github.nosferatuzodd7.orbislinktv.ui.store

import android.view.KeyEvent
import android.view.ViewGroup
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.RemotePlaySession
import io.github.nosferatuzodd7.orbislinktv.consoleStoreFactory
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.StreamSettings
import io.github.nosferatuzodd7.orbislinktv.sessionBackendFactory
import io.github.nosferatuzodd7.orbislinktv.store.ActivityJob
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleActivity
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleStore
import io.github.nosferatuzodd7.orbislinktv.store.FakeConsole
import io.github.nosferatuzodd7.orbislinktv.store.FakeStoreWeb
import io.github.nosferatuzodd7.orbislinktv.store.PackageStore
import io.github.nosferatuzodd7.orbislinktv.store.StoreJob
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.session.FakeBackend
import java.util.concurrent.CountDownLatch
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

/** Where the Store is in the whole app: on an unlocked console's card, and nowhere else. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StoreAppTest {
    private val defaultStore = consoleStoreFactory
    private val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { registered += Ps5.id; unlocks[Ps5.id] = Unlock.Hen("etaHEN", null, port = 1337, installer = PackageInstaller.EtahenDpi2) }
    private val console = FakeConsole()
    private val web = FakeStoreWeb().body("${PackageStore.BASE}/store.db", "SQLite format 3\u0000")

    @get:Rule(order = 0) val temp = TemporaryFolder()

    // Before the rule below: the activity is created when the rule starts.
    init {
        RemotePlaySession.reset()
        remotePlayRepositoryFactory = { repository }
        sessionBackendFactory = { FakeBackend() }
        consoleStoreFactory = { _, at, unlock, jobs ->
            val packages = PackageStore(temp.root, web.downloader) {
                (0..59).map { mapOf("id" to "LAPY000${it + 10}", "name" to "Exemplo $it", "package" to "https://api.pkg-zone.com/$it", "pv" to "ps5") }
            }
            ConsoleStore(at, unlock, jobs, temp.root, "0a1b2c3d", { console }, web.downloader, web.downloader, packages = packages)
        }
    }

    @After fun tearDown() {
        consoleStoreFactory = defaultStore
        RemotePlaySession.reset()
    }

    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    private fun string(id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun shown(text: String) = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString()
    private fun waitForFocus(text: String) = try {
        rule.waitUntil(10_000) { focused()?.startsWith(text) == true }
    } catch (e: Throwable) {
        throw AssertionError("the focus is on ${focused()}, not $text", e)
    }
    private fun press(key: Key) { rule.onNode(isFocused()).performKeyInput { pressKey(key) }; rule.waitForIdle() }
    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    // OK through the window, as the remote sends it (see OrbisLinkTvAppTest.ok).
    private fun ok() = rule.runOnUiThread {
        val decor = rule.activity.window.decorView
        val attachInfo = android.view.View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).requestFocus()
        decor.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        decor.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
    }

    private fun openStore() {
        waitForFocus(string(R.string.hero_play))
        rule.waitUntil(5_000) { shown(string(R.string.console_store)) }
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        assertEquals(string(R.string.console_store), focused())
        ok()
        waitForFocus("Exemplo 0")
    }

    @Test
    fun anUnlockedConsoleHasAStoreAndBackReturnsToItsButton() {
        openStore()
        assertTrue(shown(string(R.string.hbstore_title, Ps5.name)))
        rule.mainClock.advanceTimeBy(2_000) // it stays open: the focus did not fall to the Consoles tab
        press(Key.DirectionRight)
        ok()
        waitForFocus(string(R.string.hbstore_install))
        press(Key.DirectionUp) // the sheet keeps the focus from the top bar
        press(Key.ButtonR1) // nor does a shoulder button leave for another tab
        assertEquals(string(R.string.hbstore_install), focused())
        back()
        waitForFocus("Exemplo 1")
        back()
        waitForFocus(string(R.string.console_store))
        assertFalse(shown(string(R.string.hbstore_lost_unlock)))
    }

    @Test
    fun aPageOfOneOfTwoConsolesWithOneNameSaysWhichItIs() {
        findTwin()
        val name = "${Ps5.name} (192.0.2.20)"
        openStore()
        assertTrue(shown(string(R.string.hbstore_title, name)))
        back()
        waitForFocus(string(R.string.console_store))
        press(Key.DirectionLeft)
        assertEquals(string(R.string.console_payloads), focused())
        ok()
        rule.waitUntil(5_000) { shown(string(R.string.payloads_title, name)) }
        back()
        waitForFocus(string(R.string.console_payloads))
        openStorage()
        assertTrue(shown(name) && shown("${Ps5.name} (192.0.2.24)")) // both unlocked: a choice of two
    }

    /** Each by its name as the app tells them apart, and both looked at, with nothing ticked or written. */
    @Test
    fun anAppIsOfferedOnEveryConsoleTheAppHas() {
        findTwin()
        openStore()
        ok()
        waitForFocus(string(R.string.hbstore_install))
        press(Key.DirectionUp)
        assertEquals(string(R.string.hbstore_several), focused())
        ok()
        rule.waitUntil(5_000) { rule.mainClock.advanceTimeBy(50); shown(string(R.string.hbstore_several_title)) && !shown(string(R.string.hbstore_several_looking)) }
        assertTrue(shown("${Ps5.name} (192.0.2.20) · PS5") && shown("${Ps5.name} (192.0.2.24) · PS5"))
        assertEquals(2, rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off)).fetchSemanticsNodes().size)
        assertEquals(emptyList<String>(), console.log.toList())
        back()
        waitForFocus(string(R.string.hbstore_install))
    }

    /** The console in Remote Play is left alone, and so are the others: one begun with the page open holds the looks until it ends. */
    @Test
    fun noConsoleIsLookedAtDuringRemotePlay() {
        findTwin()
        openStore()
        ok()
        waitForFocus(string(R.string.hbstore_install))
        press(Key.DirectionUp)
        assertEquals(string(R.string.hbstore_several), focused())
        val coordinator = RemotePlaySession.coordinator(rule.activity)
        assertTrue(coordinator.start(Ps5, StreamSettings()))
        val asked = repository.unlockCalls.toList()
        ok()
        rule.waitUntil(5_000) { rule.mainClock.advanceTimeBy(50); shown(string(R.string.hbstore_several_title)) }
        Thread.sleep(300)
        rule.waitForIdle()
        assertTrue(shown(string(R.string.hbstore_several_looking)))
        assertEquals(asked, repository.unlockCalls.toList())
        coordinator.stop()
        rule.waitUntil(5_000) { rule.mainClock.advanceTimeBy(50); !shown(string(R.string.hbstore_several_looking)) }
        assertEquals("0A1B2C3D4E6F", repository.unlockCalls.last())
    }

    /** A second console of the same name, unlocked too. */
    private fun findTwin() {
        waitForFocus(string(R.string.hero_play))
        val twin = Ps5.copy(id = "0A1B2C3D4E6F", address = "192.0.2.24")
        repository.unlocks[twin.id] = repository.unlocks.getValue(Ps5.id)
        repository.discovered = Result.success(listOf(Ps5, twin))
        rule.onNodeWithText(string(R.string.consoles_search_again)).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("192.0.2.24", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun openStorage() {
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        rule.waitUntil(5_000) { rule.mainClock.advanceTimeBy(50); shown(string(R.string.settings_storage)) }
        rule.onNodeWithText(string(R.string.settings_storage)).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(5_000) { shown(string(R.string.storage_look_again)) }
    }

    // Begun in Storage, which has the consoles by name: the other one's Store says which of the two it is on.
    @Test
    fun aDeletionOnOneOfTwoConsolesWithOneNameSaysWhichInTheOthersStore() {
        findTwin()
        console.file("/data/orbislink/previous/PPSA99999-1/eboot.bin", "old")
        val gate = CountDownLatch(1)
        console.refuses = { if (it.startsWith("delete ")) gate.await(); false }
        openStorage()
        val copy = string(R.string.storage_row_only, "3 B", "").removeSuffix(" · ")
        rule.waitUntil(5_000) { shown(copy) }
        rule.onNodeWithText(copy, substring = true).performSemanticsAction(SemanticsActions.OnClick)
        waitForFocus(string(R.string.consoles_add_cancel))
        press(Key.DirectionRight)
        ok()
        rule.waitUntil(5_000) { RemotePlaySession.storeJobs(rule.activity).state.value is StoreJob.Running }
        repeat(3) { if (focused() != string(R.string.nav_settings)) { back(); rule.mainClock.advanceTimeBy(500); rule.waitForIdle() } }
        press(Key.DirectionLeft)
        rule.mainClock.advanceTimeBy(500)
        repeat(2) { press(Key.DirectionDown) } // the hero, then its tile
        press(Key.DirectionRight)
        rule.mainClock.advanceTimeBy(1_000)
        press(Key.DirectionUp)
        repeat(4) { if (focused() != string(R.string.console_store)) press(Key.DirectionRight) }
        ok()
        waitForFocus("Exemplo 0")
        assertTrue(shown(string(R.string.hbstore_title, "${Ps5.name} (192.0.2.24)")))
        assertTrue(shown(string(R.string.hbstore_elsewhere_deleting, "PPSA99999", "${Ps5.name} (192.0.2.20)")))
        gate.countDown()
    }

    // Shown on its card all the same, it says how to turn the installer on; Try again finds it, and the card has its name.
    @Test
    fun aSilentInstallerIsSaidInTheStoreAndGoneOnceItAnswers() {
        repository.unlocks[Ps5.id] = Unlock.Hen("HEN", null)
        openStore()
        val how = string(R.string.hbstore_error_no_installer_ps5)
        assertTrue(shown(how))
        repeat(2) { press(Key.DirectionUp) }
        assertEquals(string(R.string.payloads_retry), focused())
        repository.unlocks[Ps5.id] = Unlock.Hen("nexHEN", null, installer = PackageInstaller.NexhenPs5)
        ok()
        waitForFocus(string(R.string.hbstore_filter_all)) // where it came from
        rule.waitUntil(10_000) { !shown(how) && !shown(string(R.string.hbstore_reading)) }
        assertEquals(string(R.string.hbstore_filter_all), focused())
        back()
        waitForFocus(string(R.string.console_store))
        assertTrue(shown("nexHEN"))
    }

    // The page goes on talking to the address it was opened at, which may be another console's by now.
    @Test
    fun aStoreWhoseConsoleIsFoundAtANewAddressCloses() {
        repository.unlocks[Ps5.id] = Unlock.Hen("HEN", null)
        openStore()
        repository.discovered = Result.success(listOf(Ps5.copy(address = "192.0.2.77")))
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitUntil(5_000) { repository.discoverCalls == 2 }
        repeat(2) { press(Key.DirectionUp) }
        assertEquals(string(R.string.payloads_retry), focused())
        ok()
        rule.waitUntil(10_000) { shown(string(R.string.session_error_unreachable)) }
        assertTrue(shown("192.0.2.77"))
    }

    // It restarted under another jailbreak while its card was on screen: opening Payloads asks, and the card follows.
    @Test
    fun openingPayloadsAsksTheConsoleAgain() {
        waitForFocus(string(R.string.hero_play))
        rule.waitUntil(5_000) { shown("etaHEN") }
        press(Key.DirectionRight)
        assertEquals(string(R.string.console_payloads), focused())
        repository.unlocks[Ps5.id] = Unlock.Hen("nexHEN", null, installer = PackageInstaller.NexhenPs5)
        val asked = repository.unlockCalls.size
        ok()
        rule.waitUntil(5_000) { !shown(string(R.string.console_store)) }
        rule.waitUntil(5_000) { repository.unlockCalls.size == asked + 1 }
        back()
        rule.waitUntil(10_000) { shown("nexHEN") && !shown("etaHEN") }
    }

    private fun awake() = (rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup).getChildAt(0).keepScreenOn

    private fun removeExample10() {
        repeat(2) { press(Key.DirectionRight) }
        removeFocused()
    }

    private fun removeFocused() {
        ok()
        waitForFocus(string(R.string.sheet_close))
        press(Key.DirectionUp)
        assertEquals(string(R.string.hbstore_remove), focused())
        ok()
        waitForFocus(string(R.string.consoles_add_cancel))
        press(Key.DirectionRight)
        ok()
        waitForFocus(string(R.string.sheet_close))
    }

    // PKG-Zone's counts, learnt while the page is open, order the list read after the job.
    @Test
    fun theFocusGoesBackToACardThatTheNewOrderMovedOffTheScreen() {
        console.file("/data/homebrew/LAPY00020/eboot.bin", "x")
        openStore()
        java.io.File(temp.root, "downloads.json").writeText((10..69).filter { it != 20 }.joinToString(",", "{", "}") { "\"LAPY000$it\":[9,0]" })
        removeExample10()
        rule.waitUntil(10_000) { shown(string(R.string.hbstore_removed_app, "Exemplo 10", "").trim()) }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Exemplo 10", useUnmergedTree = true).fetchSemanticsNodes().size == 1 } // the sheet's title
        ok()
        waitForFocus("Exemplo 10")
    }

    @Test
    fun aJobThatEndsWithItsSheetClosedGivesTheFocusBackWhereItWas() {
        console.file("/data/homebrew/LAPY00020/eboot.bin", "x")
        val gate = CountDownLatch(1)
        console.refuses = { if (it.startsWith("rename")) gate.await(); false }
        openStore()
        removeExample10()
        ok()
        waitForFocus("Exemplo 10")
        assertTrue(awake())
        repeat(12) { press(Key.DirectionDown) }
        val card = focused()!!
        assertTrue(card, card.startsWith("Exemplo") && rule.onAllNodesWithText("Exemplo 10", useUnmergedTree = true).fetchSemanticsNodes().size == 1) // its job's line
        gate.countDown()
        waitForFocus(string(R.string.sheet_close))
        rule.waitUntil(5_000) { !awake() }
        ok()
        waitForFocus(card)
    }

    // Left going on with Back alone: coming back finds it, and its end is said there once.
    @Test
    fun aJobLeftRunningIsThereOnComingBackAndItsEndIsSaidOnce() {
        console.file("/data/homebrew/LAPY00020/eboot.bin", "x")
        val gate = CountDownLatch(1)
        console.refuses = { if (it.startsWith("rename")) gate.await(); false }
        openStore()
        removeExample10()
        back() // the sheet
        waitForFocus("Exemplo 10")
        back() // the page
        waitForFocus(string(R.string.console_store))
        ok()
        rule.waitUntil(10_000) { rule.mainClock.advanceTimeBy(50); shown(string(R.string.hbstore_stage_removing)) }
        waitForFocus(string(R.string.sheet_close))
        back()
        waitForFocus(string(R.string.payloads_back)) // its list comes after the job
        back()
        waitForFocus(string(R.string.console_store))
        gate.countDown()
        rule.waitUntil(10_000) { !awake() }
        ok()
        rule.waitUntil(10_000) { rule.mainClock.advanceTimeBy(50); shown(string(R.string.hbstore_removed_app, "Exemplo 10", "").trim()) }
        waitForFocus(string(R.string.sheet_close))
        back()
        waitForFocus("Exemplo 0")
        back()
        waitForFocus(string(R.string.console_store))
        ok()
        waitForFocus("Exemplo 0")
        assertFalse(shown(string(R.string.hbstore_removed_app, "Exemplo 10", "").trim()))
    }

    // From the console's More, and back to it: the same page whatever happened meanwhile. In the Store it is one line beside the title.
    @Test
    fun whatAnotherDeviceDoesIsInTheConsolesMoreAndInItsStore() {
        val one = ActivityJob("8f2b7d1e5a904c63", "store_app", "pc", "sending", "Jogo de Exemplo", percent = 42)
        console.file("/data/orbislink/activity/3f9a1c07.json", ConsoleActivity.write("3f9a1c07", "c41b09e2", 1, listOf(one), emptyList()))
        waitForFocus(string(R.string.hero_play))
        rule.waitUntil(5_000) { shown(string(R.string.console_store)) }
        rule.onNodeWithContentDescription(string(R.string.hero_more_for, Ps5.name)).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(5_000) { shown(string(R.string.others_open)) }
        rule.onNodeWithText(string(R.string.others_open)).performSemanticsAction(SemanticsActions.OnClick)
        waitForFocus("Jogo de Exemplo")
        assertTrue(shown(string(R.string.others_title, Ps5.name)))
        back()
        waitForFocus(string(R.string.others_open))
        back()
        rule.waitUntil(5_000) { !shown(string(R.string.others_open)) }
        waitForFocus("") // More has no words: it is an icon, or not, by the room there is
        rule.onNodeWithText(string(R.string.console_store)).performSemanticsAction(SemanticsActions.OnClick)
        waitForFocus("Exemplo 0")
        rule.waitUntil(10_000) { rule.mainClock.advanceTimeBy(1_000); shown(string(R.string.activity_at_work, string(R.string.activity_op_store).replaceFirstChar(Char::titlecase) + ", 42%", "Jogo de Exemplo")) }
        assertTrue(focused(), focused()!!.startsWith("Exemplo 0"))
    }

    // Regression: the job goes on when its page is left, and the TV went to sleep under it.
    @Test
    fun theTvStaysAwakeWhileAJobRunsWhereverThePersonIs() {
        console.file("/data/homebrew/LAPY00020/eboot.bin", "x")
        val gate = CountDownLatch(1)
        console.refuses = { if (it.startsWith("rename")) gate.await(); false }
        openStore()
        assertFalse(awake())
        removeExample10()
        ok()
        waitForFocus("Exemplo 10")
        back()
        waitForFocus(string(R.string.console_store))
        assertTrue(awake())
        press(Key.DirectionUp)
        press(Key.ButtonR1)
        rule.waitUntil(5_000) { rule.mainClock.advanceTimeBy(50); shown(string(R.string.settings_storage)) }
        assertTrue(awake())
        gate.countDown()
        rule.waitUntil(10_000) { !awake() }
    }

    // Confirmed while the console is still being read after the last one: its sheet shows progress already.
    @Test
    fun theTvStaysAwakeWhileAJobWaitsForAReadingToEnd() {
        console.file("/data/homebrew/LAPY00020/eboot.bin", "x")
        val gate = CountDownLatch(1)
        var removed = false
        console.refuses = { if (removed && it == "list /user/app") gate.await(); if (it.startsWith("rename")) removed = true; false }
        openStore()
        removeExample10()
        rule.waitUntil(10_000) { shown(string(R.string.hbstore_removed_app, "Exemplo 10", "").trim()) }
        rule.waitUntil(5_000) { !awake() }
        ok()
        waitForFocus("Exemplo 10")
        removeFocused()
        assertTrue(awake())
        gate.countDown()
        rule.waitUntil(10_000) { !awake() }
    }

    // What the job knew of the user's files is said before the page closes.
    @Test
    fun aRemovalCutByTheConsoleGoingAwaySaysWhereTheFilesAreBeforeThePageCloses() {
        console.file("/data/homebrew/LAPY00020/eboot.bin", "x")
        console.loses = { call -> (call.startsWith("rename ") && "/activity/" !in call).also { if (it) { console.gone = true; repository.unlocks[Ps5.id] = Unlock.RemotePlayOnly } } }
        openStore()
        removeExample10()
        rule.waitUntil(10_000) { shown("/data/orbislink/removed/LAPY00020") }
        ok()
        waitForFocus(string(R.string.hero_play))
        assertTrue(shown(string(R.string.hbstore_lost_unlock)))
    }

    @Test
    fun aConsoleThatLosesItsUnlockIsLeftForItsCardWithOneMessage() {
        openStore()
        ok()
        waitForFocus(string(R.string.hbstore_install))
        ok()
        waitForFocus(string(R.string.consoles_add_cancel))
        press(Key.DirectionRight)
        console.gone = true // it restarted
        repository.unlocks[Ps5.id] = Unlock.RemotePlayOnly
        ok()
        waitForFocus(string(R.string.hero_play))
        rule.mainClock.advanceTimeBy(2_000)
        assertTrue(shown(string(R.string.hbstore_lost_unlock)))
        assertFalse(shown(string(R.string.session_error_unreachable)))
        assertTrue(rule.onAllNodesWithText(string(R.string.console_store), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertEquals(string(R.string.hero_play), focused())
    }
}

/** No console is unlocked: neither the Store nor the trophies are anywhere. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NoStoreAppTest {
    init {
        remotePlayRepositoryFactory = { FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { registered += Ps5.id; unlocks[Ps5.id] = Unlock.RemotePlayOnly } }
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun aConsoleThatIsNotUnlockedHasNeither() {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(rule.activity.getString(R.string.unlock_remote_play_only)).fetchSemanticsNodes().isNotEmpty() }
        for (page in listOf(R.string.console_store, R.string.console_trophies)) assertTrue(rule.onAllNodesWithText(rule.activity.getString(page), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }
}

/** An unlocked console whose FTP server was silent from the first answer. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SilentFtpAppTest {
    init {
        remotePlayRepositoryFactory = {
            FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply {
                registered += Ps5.id
                unlocks[Ps5.id] = Unlock.Hen("etaHEN", null, port = 1337, installer = PackageInstaller.EtahenDpi2, ftpSilent = true)
            }
        }
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun shown(id: Int) = rule.onAllNodesWithText(rule.activity.getString(id), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    // The devices say on it what they do: without it there is nothing to open.
    @Test
    fun whatOtherDevicesDoIsNotOffered() {
        rule.waitUntil(5_000) { shown(R.string.console_store) }
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.hero_more_for, Ps5.name)).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(5_000) { shown(R.string.console_forget) }
        assertFalse(shown(R.string.others_open))
    }
}
