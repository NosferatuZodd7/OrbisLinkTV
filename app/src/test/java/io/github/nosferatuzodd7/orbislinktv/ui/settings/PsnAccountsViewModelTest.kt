package io.github.nosferatuzodd7.orbislinktv.ui.settings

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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.InvalidKeyException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

@OptIn(ExperimentalCoroutinesApi::class)
class PsnAccountsViewModelTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dispatcher = UnconfinedTestDispatcher()
    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun store(k: SecretKey = key) = PsnAccountStore(tmp.root.resolve("accounts.bin")) { k }
    private fun viewModel(store: PsnAccountStore = store()) = PsnAccountsViewModel(store, dispatcher)

    @Test
    fun loadsSavedAccounts() {
        val store = store().apply { save(PsnAccount("FYHpffQQIhE=", "Sala")) }
        assertEquals(listOf("FYHpffQQIhE=" to "Sala"), viewModel(store).state.value.accounts.map { it.accountId to it.displayName })
    }

    @Test
    fun addParsesAnyFormAndSaves() {
        val viewModel = viewModel()
        viewModel.openAdd()
        viewModel.submit(name = "Sala", accountIdText = "1234567890123456789") // decimal
        assertNull(viewModel.state.value.form)
        assertEquals(listOf("FYHpffQQIhE=" to "Sala"), viewModel.state.value.accounts.map { it.accountId to it.displayName })
    }

    @Test
    fun aMalformedAccountIdStaysOnTheFormWithItsReason() {
        val viewModel = viewModel()
        viewModel.openAdd()
        viewModel.submit(name = "", accountIdText = "0123456789ABCDEF0123456789ABCDEF") // an OpenPSID, 32 hex digits
        // The screen localizes this; the OpenPSID case keeps its own message.
        assertEquals(AccountIdError.OpenPsid, viewModel.state.value.form?.accountError)
        assertTrue(viewModel.state.value.accounts.isEmpty())
    }

    @Test
    fun addingAnExistingIdKeepsItsNameWhenNoNewOneIsTyped() {
        val store = store().apply { save(PsnAccount("FYHpffQQIhE=", "Sala")) }
        val viewModel = viewModel(store)
        viewModel.openAdd()
        viewModel.submit(name = "", accountIdText = "1234567890123456789") // same ID, decimal, blank name
        assertEquals(listOf("FYHpffQQIhE=" to "Sala"), viewModel.state.value.accounts.map { it.accountId to it.displayName })
    }

    @Test
    fun clearingAnUnreadableStoreEmptiesItAndClearsTheBanner() {
        store().save(PsnAccount("FYHpffQQIhE=", "a"))
        val viewModel = viewModel(store(KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()))
        assertEquals(PsnAccountsError.Unreadable, viewModel.state.value.error)
        viewModel.askClear()
        assertTrue(viewModel.state.value.confirmingReset)
        viewModel.clear()
        assertNull(viewModel.state.value.error)
        assertTrue(viewModel.state.value.accounts.isEmpty())
    }

    @Test
    fun editChangesOnlyTheName() {
        val store = store().apply { save(PsnAccount("FYHpffQQIhE=", "old")) }
        val viewModel = viewModel(store)
        viewModel.openEdit("FYHpffQQIhE=")
        viewModel.submit(name = "new", accountIdText = "ignored")
        assertEquals(listOf("FYHpffQQIhE=" to "new"), viewModel.state.value.accounts.map { it.accountId to it.displayName })
    }

    @Test
    fun deleteAsksFirstThenRemoves() {
        val store = store().apply { save(PsnAccount("FYHpffQQIhE=", "a")); save(PsnAccount("EDJUdpi63P4=", "b")) }
        val viewModel = viewModel(store)
        viewModel.askDelete("FYHpffQQIhE=")
        assertEquals("FYHpffQQIhE=", viewModel.state.value.confirmingDelete)
        viewModel.cancelDelete()
        assertNull(viewModel.state.value.confirmingDelete)
        assertEquals(2, viewModel.state.value.accounts.size)

        viewModel.askDelete("FYHpffQQIhE=")
        viewModel.delete()
        assertEquals(listOf("EDJUdpi63P4="), viewModel.state.value.accounts.map { it.accountId })
    }

    @Test
    fun anUnreadableStoreIsReportedInTheBanner() {
        store().save(PsnAccount("FYHpffQQIhE=", "a"))
        val viewModel = viewModel(store(KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()))
        assertEquals(PsnAccountsError.Unreadable, viewModel.state.value.error)
    }

    @Test
    fun aKeystoreFailureIsReportedAsUnavailable() {
        store().save(PsnAccount("FYHpffQQIhE=", "a")) // a file must exist for decryption (and the key) to be attempted
        val viewModel = viewModel(PsnAccountStore(tmp.root.resolve("accounts.bin")) { throw InvalidKeyException("busy") })
        assertEquals(PsnAccountsError.Unavailable, viewModel.state.value.error)
    }
}
