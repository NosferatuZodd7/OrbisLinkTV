// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.settings

import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.MainActivity
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.credentialStoreFactory
import io.github.nosferatuzodd7.orbislinktv.psnAccountStoreFactory
import io.github.nosferatuzodd7.orbislinktv.remotePlayRepositoryFactory
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccountStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.RegisteredConsole
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.FakeRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.ui.upToTopBar
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusShown
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.file.Files
import javax.crypto.KeyGenerator

/** Settings → PSN accounts → "Forget the saved passcode", with the D-pad (Robolectric; temporary encrypted stores). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ForgetPasscodeTest {
    private val dir = Files.createTempDirectory("forget-passcode").toFile()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val registrations = CredentialStore(dir.resolve("credentials.bin")) { key }
    private val originalCredentials = credentialStoreFactory
    private val originalAccounts = psnAccountStoreFactory

    init {
        remotePlayRepositoryFactory = { FakeRemotePlayRepository(Result.success(emptyList())) }
        credentialStoreFactory = { registrations }
        psnAccountStoreFactory = { PsnAccountStore(dir.resolve("psn-accounts.bin")) { key } }
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @After fun tearDown() {
        credentialStoreFactory = originalCredentials
        psnAccountStoreFactory = originalAccounts
        dir.deleteRecursively()
    }

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun assertFocused(text: String) = rule.onNode(isFocused()).assertTextEquals(text)

    private fun shown(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun registration(passcode: String?) =
        RegisteredConsole("aabbccddeeff", "PS5-123", "FYHpffQQIhE=", true, 1000100, ByteArray(16) { it.toByte() }, ByteArray(16) { (it + 16).toByte() }, 2, passcode)

    private fun openAccounts() {
        rule.upToTopBar()
        assertFocused(string(R.string.nav_consoles))
        press(Key.DirectionRight)
        assertFocused(string(R.string.nav_settings))
        press(Key.DirectionDown) // onto Accounts, the first Settings entry
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { shown(string(R.string.accounts_add)) }
        assertFocused(string(R.string.accounts_add))
    }

    @Test
    fun hiddenForARegistrationWithoutAPasscode() {
        registrations.save(registration(passcode = null))
        // A second console with a passcode: once its row is on screen the list has loaded, so the absence below is real.
        registrations.save(registration(passcode = "1395").let {
            RegisteredConsole("001122334455", "PS4-456", it.accountId, false, it.target, it.registKey, it.rpKey, it.rpKeyType, "1395")
        })
        openAccounts()
        rule.waitUntil(5_000) { shown(string(R.string.accounts_passcode_for, "PS4-456", string(R.string.account_id_ending, "6789"))) }
        assertEquals(1, rule.onAllNodesWithText(string(R.string.accounts_passcode_forget)).fetchSemanticsNodes().size)
        assertTrue(!shown(string(R.string.accounts_passcode_for, "PS5-123", string(R.string.account_id_ending, "6789"))))
    }

    @Test
    fun shownWithAPasscodeAndForgetsOnlyThePasscodeAfterConfirmation() {
        registrations.save(registration(passcode = "0472"))
        openAccounts()
        val forget = string(R.string.accounts_passcode_forget)
        rule.waitUntil(5_000) { shown(forget) }
        // The row names the console and the account (its last four digits), never the passcode or its length.
        assertTrue(shown(string(R.string.accounts_passcode_for, "PS5-123", string(R.string.account_id_ending, "6789"))))
        assertTrue(!shown("0472") && !shown("••••"))

        press(Key.DirectionDown)
        assertFocused(forget)
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { shown(string(R.string.accounts_passcode_forget_question)) }
        assertFocused(string(R.string.consoles_add_cancel)) // Cancel is the safe default
        rule.onNode(isFocused()).assert(SemanticsMatcher.expectValue(FocusShown, true)) // and drawn focused from the start
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { shown(string(R.string.accounts_add)) }
        assertEquals("0472", registrations.all().single().passcode) // cancelled: nothing removed

        assertFocused(string(R.string.accounts_add))
        press(Key.DirectionDown)
        assertFocused(forget)
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { shown(string(R.string.accounts_passcode_forget_question)) }
        press(Key.DirectionRight)
        assertFocused(forget)
        press(Key.DirectionCenter)

        rule.waitUntil(5_000) { shown(string(R.string.accounts_passcode_forgotten)) }
        rule.waitUntil(5_000) { !shown(forget) } // no passcode left: the control is gone
        val stored = registrations.all().single()
        assertEquals(null, stored.passcode)
        assertEquals("PS5-123", stored.nickname) // the registration stays
        assertArrayEquals(registration(null).registKey, stored.registKey)
        assertArrayEquals(registration(null).rpKey, stored.rpKey)
    }
}
