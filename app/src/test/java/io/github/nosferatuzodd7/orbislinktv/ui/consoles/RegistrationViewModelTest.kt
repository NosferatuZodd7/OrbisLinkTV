package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import io.github.nosferatuzodd7.orbislinktv.remoteplay.RegistrationException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RejectReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnavailableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnreadableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccountStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import javax.crypto.KeyGenerator

private const val PIN = "1234 5678"
private const val ACCOUNT = "1234567890123456789"

@OptIn(ExperimentalCoroutinesApi::class)
class RegistrationViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4)))

    @get:Rule val tmp = TemporaryFolder()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun accountStore(): PsnAccountStore {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        return PsnAccountStore(tmp.root.resolve("accounts.bin")) { key }
    }

    private fun viewModel(accounts: PsnAccountStore? = null) = ConsolesViewModel(repository, dispatcher, accounts)

    private fun opened(consoleId: String = Ps5.id) = viewModel().apply { openConsole(consoleId) }

    @Test
    fun storedRegistrationsMarkTheirConsoles() {
        repository.registered += Ps4.id
        assertEquals(setOf(Ps4.id), viewModel().state.value.registeredIds)
    }

    @Test
    fun malformedPinOrAccountIdNeverReachesTheRepository() {
        val viewModel = opened()
        val cases = listOf(
            "" to ACCOUNT, "1234567" to ACCOUNT, "123456789" to ACCOUNT, "1234 567a" to ACCOUNT,
        ).map { it to ConsolesError.InvalidPin } + listOf(
            (PIN to "") to ConsolesError.InvalidAccountId, (PIN to "my_psn_name") to ConsolesError.InvalidAccountId,
        )
        for ((input, expected) in cases) {
            viewModel.register(input.first, input.second)
            assertEquals(input.toString(), expected, viewModel.state.value.selected?.error)
        }
        assertTrue(repository.registerCalls.isEmpty())
    }

    @Test
    fun registeringMarksTheConsole() {
        val viewModel = opened()
        viewModel.register(PIN, ACCOUNT)

        assertEquals(listOf(Triple(Ps5.id, PIN, ACCOUNT)), repository.registerCalls)
        assertTrue(Ps5.id in viewModel.state.value.registeredIds)
        assertEquals(SelectedConsole(Ps5.id), viewModel.state.value.selected)
    }

    @Test
    fun everyRegistrationFailureMapsToItsError() {
        val cases = mapOf(
            RegistrationException.Rejected(RejectReason.WrongPin) to ConsolesError.WrongPin,
            RegistrationException.Rejected(RejectReason.AccountNotRecognised) to ConsolesError.AccountNotRecognised,
            RegistrationException.Rejected(RejectReason.InUse) to ConsolesError.ConsoleInUse,
            RegistrationException.Rejected(RejectReason.ConsoleCrashed) to ConsolesError.ConsoleCrashed,
            RegistrationException.Rejected(RejectReason.VersionMismatch) to ConsolesError.VersionMismatch,
            RegistrationException.Rejected(RejectReason.NotReady) to ConsolesError.NotReady,
            RegistrationException.Rejected(RejectReason.Other) to ConsolesError.Rejected,
            RegistrationException.InvalidPin() to ConsolesError.InvalidPin,
            RegistrationException.InvalidAccountId("bad") to ConsolesError.InvalidAccountId,
            RegistrationException.NoAnswer(Ps5.address) to ConsolesError.NoAnswer,
            RegistrationException.Unavailable(IOException("native")) to ConsolesError.RemotePlayUnavailable,
            IllegalStateException("unexpected") to ConsolesError.RemotePlayUnavailable,
        )
        val viewModel = opened()
        for ((failure, expected) in cases) {
            repository.registerFailure = failure
            viewModel.register(PIN, ACCOUNT)
            assertEquals(failure.toString(), expected, viewModel.state.value.selected?.error)
            assertFalse(viewModel.state.value.selected!!.isBusy)
        }
        assertTrue(viewModel.state.value.registeredIds.isEmpty())
        assertNull(viewModel.state.value.storeError)
    }

    @Test
    fun unreadableStoreOffersForgetAllOnlyAfterConfirmation() {
        repository.registrationsFailure = CredentialsUnreadableException(IOException("bad tag"))
        val viewModel = viewModel()
        assertEquals(ConsolesError.StoreUnreadable, viewModel.state.value.storeError)

        viewModel.forgetAll()
        assertEquals(0, repository.forgetAllCalls)

        viewModel.askForgetAll()
        assertTrue(viewModel.state.value.confirmingForgetAll)
        viewModel.cancelForgetAll()
        viewModel.forgetAll()
        assertEquals(0, repository.forgetAllCalls)

        viewModel.askForgetAll()
        viewModel.forgetAll()
        assertEquals(1, repository.forgetAllCalls)
        assertNull(viewModel.state.value.storeError)
        assertFalse(viewModel.state.value.confirmingForgetAll)
    }

    @Test
    fun unavailableStoreOffersRetryAndNeverForgetAll() {
        repository.registrationsFailure = CredentialsUnavailableException(IOException("keystore busy"))
        val viewModel = viewModel()
        assertEquals(ConsolesError.StoreUnavailable, viewModel.state.value.storeError)

        viewModel.askForgetAll()
        viewModel.forgetAll()
        assertFalse(viewModel.state.value.confirmingForgetAll)
        assertEquals(0, repository.forgetAllCalls)

        repository.registrationsFailure = null
        repository.registered += Ps5.id
        viewModel.loadRegistrations()
        assertNull(viewModel.state.value.storeError)
        assertEquals(setOf(Ps5.id), viewModel.state.value.registeredIds)
    }

    @Test
    fun storeFailureWhileRegisteringGoesToTheStoreBanner() {
        val viewModel = opened()
        repository.registerFailure = CredentialsUnreadableException(IOException("bad tag"))
        viewModel.register(PIN, ACCOUNT)

        assertEquals(ConsolesError.StoreUnreadable, viewModel.state.value.storeError)
        assertNull(viewModel.state.value.selected?.error)
    }

    @Test
    fun wakeThenForget() {
        repository.registered += Ps4.id
        val viewModel = opened(Ps4.id)
        viewModel.wake()
        assertEquals(listOf(Ps4.id), repository.wakeCalls)
        assertTrue(viewModel.state.value.selected!!.wakeSent)

        // Forget asks first: a bare forget() does nothing until it is confirmed.
        viewModel.forget()
        assertTrue(Ps4.id in viewModel.state.value.registeredIds)
        viewModel.askForget()
        assertTrue(viewModel.state.value.selected!!.confirmingForget)
        viewModel.cancelForget()
        viewModel.forget()
        assertTrue(Ps4.id in viewModel.state.value.registeredIds)

        viewModel.askForget()
        viewModel.forget()
        assertFalse(Ps4.id in viewModel.state.value.registeredIds)
        assertFalse(Ps4.id in repository.registered)
    }

    @Test
    fun registeredCheckAndForgetIgnoreHostIdCase() {
        // Item 6: the store returns the host ID in upper case; discovery may give it in lower case.
        repository.registered += Ps5.id.lowercase()
        val viewModel = viewModel()
        assertTrue(viewModel.state.value.isRegistered(Ps5.id))

        viewModel.openConsole(Ps5.id) // discovery's id is upper-case (Ps5.id)
        viewModel.askForget()
        viewModel.forget()
        assertFalse(viewModel.state.value.isRegistered(Ps5.id))
        assertTrue(repository.registered.isEmpty())
    }

    @Test
    fun savedAccountsAreOfferedAndASuccessfulRegistrationSavesTheAccount() {
        val accounts = accountStore().apply { save(PsnAccount("FYHpffQQIhE=", "Sala")) }
        val viewModel = ConsolesViewModel(repository, dispatcher, accounts).apply { openConsole(Ps5.id) }
        assertEquals(listOf("FYHpffQQIhE="), viewModel.state.value.savedAccounts.map { it.accountId })

        viewModel.register(PIN, ACCOUNT)
        // The fake stores every registration under base64 "AQIDBAUGBwg=".
        assertTrue("AQIDBAUGBwg=" in accounts.all().map { it.accountId })
        assertTrue("AQIDBAUGBwg=" in viewModel.state.value.savedAccounts.map { it.accountId })
        assertEquals("Sala", accounts.all().first { it.accountId == "FYHpffQQIhE=" }.displayName)
    }

    @Test
    fun reRegisteringASavedNamedAccountKeepsItsName() {
        // The fake stores every registration under base64 "AQIDBAUGBwg="; that account already has a name.
        val accounts = accountStore().apply { save(PsnAccount("AQIDBAUGBwg=", "Quarto")) }
        val viewModel = ConsolesViewModel(repository, dispatcher, accounts).apply { openConsole(Ps5.id) }
        viewModel.register(PIN, ACCOUNT)
        assertEquals("Quarto", accounts.all().single { it.accountId == "AQIDBAUGBwg=" }.displayName)
    }

    @Test
    fun wakeOnAConsoleThatForgotUsShowsTheRegistrationFormAgain() {
        repository.registered += Ps4.id
        val viewModel = opened(Ps4.id)
        repository.wakeFailure = RegistrationException.NotRegistered(Ps4.id)
        viewModel.wake()

        assertFalse(Ps4.id in viewModel.state.value.registeredIds)
        assertEquals(ConsolesError.NotRegistered, viewModel.state.value.selected?.error)
    }
}
