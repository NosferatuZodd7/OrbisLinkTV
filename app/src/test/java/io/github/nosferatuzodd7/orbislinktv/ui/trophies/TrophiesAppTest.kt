// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.trophies

import android.view.KeyEvent
import android.view.ViewGroup
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.RemotePlaySession
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.trophyFtpFactory
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Where the Trophy Vault is in the whole app: on an unlocked console's card, after the Store, and nowhere else. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TrophiesAppTest {
    private val console = Ps4.copy(state = ConsoleState.Ready)
    private val repository = FakeRemotePlayRepository(Result.success(listOf(console))).apply { registered += console.id; unlocks[console.id] = Unlock.Hen("GoldHEN", "2.4b18") }
    private val defaultFtp = trophyFtpFactory

    // A list that does not read: these tests have no SQLite of Android's.
    private val ftp = TrophiesViewModelTest.FakeFtp(mapOf("/user/home/10000001/username.dat" to "PlayerOne".toByteArray(), "/user/home/10000001/trophy/db/trophy_local.db" to ByteArray(64)))

    // Before the rule below: the activity is created when the rule starts.
    init {
        RemotePlaySession.reset()
        remotePlayRepositoryFactory = { repository }
        trophyFtpFactory = { ftp }
    }

    @After fun tearDown() {
        trophyFtpFactory = defaultFtp
        RemotePlaySession.reset()
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun string(id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun shown(text: String) = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString()
    private fun waitForFocus(text: String) = try {
        rule.waitUntil(10_000) { focused() == text }
    } catch (e: Throwable) {
        throw AssertionError("the focus is on ${focused()}, not $text", e)
    }
    private fun press(key: Key) { rule.onNode(isFocused()).performKeyInput { pressKey(key) }; rule.waitForIdle() }

    // OK through the window, as the remote sends it (see OrbisLinkTvAppTest.ok).
    private fun ok() = rule.runOnUiThread {
        val decor = rule.activity.window.decorView
        val attachInfo = android.view.View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).requestFocus()
        decor.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        decor.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
    }

    private fun openVault() {
        waitForFocus(string(R.string.hero_play))
        rule.waitUntil(5_000) { shown(string(R.string.console_trophies)) }
        val passed = List(3) { press(Key.DirectionRight); focused() }
        assertEquals(listOf(string(R.string.console_payloads), string(R.string.console_store), string(R.string.console_trophies)), passed)
        ok()
        waitForFocus(string(R.string.payloads_retry))
    }

    @Test
    fun anUnlockedConsoleHasItsTrophiesAndBackReturnsToTheirButton() {
        openVault()
        assertTrue(shown(string(R.string.trophies_title, console.name)))
        assertTrue(shown(string(R.string.trophies_user_unread, "PlayerOne")))
        rule.mainClock.advanceTimeBy(2_000) // it stays open: the focus did not fall to the Consoles tab
        assertEquals(string(R.string.payloads_retry), focused())
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitForFocus(string(R.string.console_trophies))
        assertFalse(shown(string(R.string.trophies_lost_unlock)))
    }

    @Test
    fun aConsoleThatLosesItsUnlockIsLeftForItsCardWithOneMessage() {
        openVault()
        ftp.lost = 1 // it restarted
        repository.unlocks[console.id] = Unlock.RemotePlayOnly
        ok()
        waitForFocus(string(R.string.hero_play))
        rule.mainClock.advanceTimeBy(2_000)
        assertTrue(shown(string(R.string.trophies_lost_unlock)))
        assertFalse(shown(string(R.string.trophies_lost)))
        assertFalse(shown(string(R.string.console_store)))
        assertTrue(rule.onAllNodesWithText(string(R.string.console_trophies), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    // One connection lost, the console still unlocked: the vault stays and offers to read again.
    @Test
    fun aConsoleStillUnlockedKeepsTheVaultOpen() {
        openVault()
        ftp.lost = 1
        ok()
        rule.waitUntil(10_000) { shown(string(R.string.trophies_lost)) }
        waitForFocus(string(R.string.payloads_retry))
        ok()
        rule.waitUntil(10_000) { shown(string(R.string.trophies_user_unread, "PlayerOne")) }
    }
}
