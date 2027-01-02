package io.github.nosferatuzodd7.orbislinktv.ui.nova

import android.content.pm.ApplicationInfo
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.rules.ActivityScenarioRule
import io.github.nosferatuzodd7.orbislinktv.ui.TopBarHidden
import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.RemotePlaySession
import io.github.nosferatuzodd7.orbislinktv.nova.DeviceCredential
import io.github.nosferatuzodd7.orbislinktv.novaChoices
import io.github.nosferatuzodd7.orbislinktv.novaEnabled
import io.github.nosferatuzodd7.orbislinktv.novaReleasesFactory
import io.github.nosferatuzodd7.orbislinktv.novaStoreFactory
import io.github.nosferatuzodd7.orbislinktv.novaTransportFactory
import io.github.nosferatuzodd7.orbislinktv.novasetup.FakeNovaHen
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaChoices
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaReleases
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetupFailure
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.sayInstalled
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSizeStore
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private typealias AppRule = AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>

private fun AppRule.string(@StringRes id: Int) = activity.getString(id)

private fun AppRule.focusedText() =
    onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString()

private fun AppRule.press(key: Key) = onNode(isFocused()).performKeyInput { pressKey(key) }

/** The registered console is the billboard's hero, its Play focused at launch. */
private fun AppRule.openConsolePage() {
    waitUntil(5_000) { onAllNodesWithText(Ps5.name).fetchSemanticsNodes().isNotEmpty() }
    waitUntil(5_000) { focusedText() == string(R.string.hero_play) }
}

/** The NOVA page is experimental: a default build offers it nowhere and keeps cleartext traffic off. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NovaOffByDefaultTest {
    init {
        remotePlayRepositoryFactory = { FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { registered += Ps5.id } }
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun aDefaultBuildHasNoNovaButtonAndNoCleartext() {
        assertFalse("this test build must not set -PexperimentalTransfer", BuildConfig.NOVA_ENABLED)
        assertEquals(0, rule.activity.applicationInfo.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC)
        rule.openConsolePage()
        assertTrue(rule.onAllNodesWithText(rule.string(R.string.console_payloads)).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText(rule.string(R.string.console_nova)).fetchSemanticsNodes().isEmpty())
    }
}

/** With the NOVA page on: reached from the console page with the D-pad, and Back puts the focus back on NOVA. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NovaAppTest {
    private val defaultTransport = novaTransportFactory
    private val defaultStore = novaStoreFactory
    private val defaultReleases = novaReleasesFactory
    private val transport = FakeNovaTransport()
    private val hen = FakeNovaHen()
    private val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5.copy(address = "127.0.0.1")))).apply { registered += Ps5.id }

    // Before the rule below: the activity is created when the rule starts.
    init {
        remotePlayRepositoryFactory = { repository }
        novaEnabled = true
        novaTransportFactory = { transport }
        novaStoreFactory = { _, _ -> FakeNovaStore() }
        novaReleasesFactory = { NovaReleases(it.cacheDir, hen.web.downloader) }
    }

    @After fun tearDown() {
        novaEnabled = BuildConfig.NOVA_ENABLED
        novaTransportFactory = defaultTransport
        novaStoreFactory = defaultStore
        novaReleasesFactory = defaultReleases
        RemotePlaySession.reset()
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    // OK through the window, as the remote sends it (see OrbisLinkTvAppTest.ok).
    private fun ok() = rule.runOnUiThread {
        val decor = rule.activity.window.decorView
        val attachInfo = android.view.View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).requestFocus()
        decor.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        decor.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
    }

    private fun barHidden() = rule.onNode(SemanticsMatcher.keyIsDefined(TopBarHidden)).fetchSemanticsNode().config.getOrNull(TopBarHidden)

    // At Large the row is where the bar's own rule would show it, over the page's text.
    @Test
    fun atLargeTheBarStaysAwayFromThePagesTextAndIsThereOverTheCode() {
        rule.runOnUiThread { UiSizeStore.create(rule.activity).save(UiSize.Large); rule.activity.recreate() }
        rule.openConsolePage()
        rule.press(Key.DirectionRight)
        rule.press(Key.DirectionRight)
        ok()
        fun settle() { rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle() }
        rule.waitUntil(5_000) { rule.focusedText() == rule.string(R.string.nova_pair) }
        settle()
        assertEquals(true, barHidden())
        for (key in listOf(Key.DirectionDown, Key.DirectionUp)) {
            rule.press(key)
            settle()
            assertEquals("$key", true, barHidden())
        }
        assertEquals(rule.string(R.string.nova_pair), rule.focusedText())
        // The code's page leaves the bar its room, wherever its focus is.
        ok()
        rule.waitUntil(5_000) { rule.focusedText() == "1" }
        repeat(3) { rule.press(Key.DirectionDown) }
        settle()
        assertEquals(false, barHidden())
    }

    @Test
    fun novaOpensFromTheConsolePageAndBackReturnsToItsButton() {
        rule.openConsolePage()
        // Play → Payloads → NOVA.
        rule.press(Key.DirectionRight)
        rule.press(Key.DirectionRight)
        assertEquals(rule.string(R.string.nova_connect), rule.focusedText())
        ok()

        rule.waitUntil(5_000) { rule.focusedText() == rule.string(R.string.nova_pair) }
        assertTrue(rule.onAllNodesWithText(rule.string(R.string.nova_experimental)).fetchSemanticsNodes().isNotEmpty())
        rule.mainClock.advanceTimeBy(2_000) // it stays open: the focus did not fall to the Consoles tab
        rule.waitForIdle()
        assertEquals(rule.string(R.string.nova_pair), rule.focusedText())

        // The page has the whole screen: the bar is there only with the focus on it, and Down leaves it for the row.
        assertEquals(true, barHidden())
        rule.press(Key.DirectionUp)
        rule.waitUntil(5_000) { barHidden() == false }
        rule.press(Key.DirectionDown)
        rule.waitUntil(5_000) { rule.focusedText() == rule.string(R.string.nova_pair) }
        rule.waitUntil(5_000) { barHidden() == true }

        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitUntil(5_000) { rule.focusedText() == rule.string(R.string.console_nova) }
        assertTrue("auth.pair.begin" !in transport.methods) // nothing was paired: nothing happens until the user asks
    }

    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    private fun shows(text: Int) = rule.onAllNodesWithText(rule.string(text), substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun ended() = rule.waitUntil(10_000) { shows(NovaSetupFailure.JailbreakInactive.message) }

    // On this computer nothing listens where the console's FTP server would: the file is ready, and the jailbreak is off.
    @Test
    fun oneOkSendsAskedOnceAndNeverByItself() {
        hen.publish("0.1.0", 3)
        transport.down = IOException("connection refused")
        rule.openConsolePage()
        repeat(2) { rule.press(Key.DirectionRight) }
        assertEquals(rule.string(R.string.nova_connect), rule.focusedText())
        ok()
        // The first time it asks, on the safe answer; a no sends nothing, and stays a no on the way back.
        rule.waitUntil(5_000) { shows(R.string.nova_offer_question) }
        rule.waitUntil(5_000) { rule.focusedText() == rule.string(R.string.consoles_add_cancel) }
        rule.mainClock.advanceTimeBy(600) // a press that bounces is no answer
        ok()
        rule.waitUntil(5_000) { rule.focusedText() == rule.string(R.string.nova_connect) }
        assertEquals(0, hen.elvesAsked)
        back()
        rule.waitUntil(5_000) { rule.focusedText() == rule.string(R.string.nova_connect) }
        ok()
        rule.waitUntil(5_000) { rule.focusedText() == rule.string(R.string.consoles_add_cancel) }
        rule.press(Key.DirectionRight)
        ok()
        ended()
        assertEquals(1, hen.elvesAsked)

        // The screen off and on, and the activity made anew: looked for again, not sent.
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()
        assertEquals(1, hen.elvesAsked)

        // The next press is the yes, also when OK bounces.
        back()
        rule.waitUntil(5_000) { rule.focusedText() == rule.string(R.string.nova_connect) }
        ok()
        ok()
        ended()
        rule.waitUntil(10_000) { hen.elvesAsked == 2 }
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        assertEquals(2, hen.elvesAsked)
    }

    // The button says NOVA: it opens the page, also when that NOVA is gone by then.
    @Test
    fun theButtonOfAKnownNovaSendsNothing() {
        hen.publish("0.1.0", 3)
        novaChoices(rule.activity).save(Ps5.id, NovaChoices(lanAccepted = true))
        rule.openConsolePage()
        repeat(2) { rule.press(Key.DirectionRight) }
        ok()
        rule.waitUntil(5_000) { rule.focusedText() == rule.string(R.string.nova_pair) }
        back()
        rule.waitUntil(5_000) { rule.focusedText() == rule.string(R.string.console_nova) }
        transport.down = IOException("connection refused")
        ok()
        rule.waitUntil(5_000) { rule.focusedText() == rule.string(R.string.nova_connect) && shows(R.string.nova_experimental) }
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        assertFalse(shows(NovaSetupFailure.JailbreakInactive.message))
        assertEquals(0, hen.elvesAsked)
    }

    // The system threw the page away and makes it again: the press that opened it is spent.
    @Test
    fun aPageMadeAnewByTheSystemSendsNothing() {
        hen.publish("0.1.0", 3)
        transport.down = IOException("connection refused")
        novaChoices(rule.activity).save(Ps5.id, NovaChoices(lanAccepted = true))
        rule.openConsolePage()
        repeat(2) { rule.press(Key.DirectionRight) }
        ok()
        ended()
        assertEquals(1, hen.elvesAsked)
        rule.runOnUiThread { rule.activity.viewModelStore.clear() }
        rule.activityRule.scenario.recreate()
        rule.waitUntil(5_000) { rule.focusedText() == rule.string(R.string.nova_connect) && shows(R.string.nova_state_off) } // it looked again
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        assertEquals(1, hen.elvesAsked)
    }

    @Test
    fun aFinishedInstallIsSaidOnTheConsoleOnlyWithItsNoticesOnHere() {
        novaStoreFactory = { _, _ -> FakeNovaStore(DeviceCredential("dev-1", TEST_SECRET, emptySet())) }
        val choices = novaChoices(rule.activity)
        choices.save(Ps5.id, NovaChoices(notices = false))
        sayInstalled(rule.activity, Ps5)
        novaEnabled = false
        choices.save(Ps5.id, NovaChoices(notices = true))
        sayInstalled(rule.activity, Ps5)
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(0, transport.connections)
        novaEnabled = true
        sayInstalled(rule.activity, Ps5)
        rule.waitUntil(5_000) { "console.notify" in transport.methods }
        assertEquals("""{"text":"${rule.string(R.string.nova_notice_installed)}"}""", transport.params.last().toString())
    }
}
