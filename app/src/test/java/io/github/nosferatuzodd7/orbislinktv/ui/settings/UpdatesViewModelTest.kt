// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.settings

import io.github.nosferatuzodd7.orbislinktv.updater.Channel
import io.github.nosferatuzodd7.orbislinktv.updater.Failure
import io.github.nosferatuzodd7.orbislinktv.updater.InstallState
import io.github.nosferatuzodd7.orbislinktv.updater.UpdateException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class UpdatesViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val saved = mutableListOf<Channel>()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(updates: FakeUpdates, channel: Channel = Channel.STABLE) =
        UpdatesViewModel(updates, channel, { saved += it }, dispatcher)

    @Test
    fun aBuildThatCannotUpdateItselfDoesNothing() {
        val updates = FakeUpdates(enabled = false)
        val vm = viewModel(updates)
        vm.check()
        vm.toggleChannel()
        assertEquals(UpdatesUiState(enabled = false, channel = Channel.STABLE), vm.state.value)
        assertTrue(updates.checked.isEmpty() && saved.isEmpty())
    }

    @Test
    fun checkSaysUpToDateOrOffersTheVersionOfTheChosenChannel() {
        val updates = FakeUpdates()
        val vm = viewModel(updates)
        vm.check()
        assertEquals(UpdateStatus.UpToDate, vm.state.value.status)

        vm.toggleChannel()
        assertEquals(listOf(Channel.BETA), saved)
        updates.offer = offer("v0.2.0-dev.3")
        vm.check()
        assertEquals(listOf(Channel.STABLE, Channel.BETA), updates.checked)
        assertEquals(UpdateStatus.Found("0.2.0-dev.3"), vm.state.value.status)
        assertTrue(updates.prepared.isEmpty()) // nothing is downloaded until the user asks
    }

    @Test
    fun downloadVerifyThenAndroidAsksAndItsRefusalIsShown() {
        val updates = FakeUpdates().apply { offer = offer("v0.2.0") }
        val vm = viewModel(updates)
        val seen = mutableListOf<UpdateStatus>()
        updates.statusWhenDownloaded = { seen += vm.state.value.status }
        vm.check()
        vm.install()
        assertEquals(listOf<UpdateStatus>(UpdateStatus.Verifying), seen)
        assertEquals(1, updates.installed.size)
        assertEquals(UpdateStatus.WaitingForUser, vm.state.value.status)

        updates.installState.value = InstallState.Failed("aborted") // the user said no in Android's dialog
        assertEquals(UpdateStatus.Failed(null), vm.state.value.status)
    }

    @Test
    fun withoutInstallPermissionItWaitsForTheUserThenInstallsTheVerifiedFile() {
        val updates = FakeUpdates().apply { offer = offer("v0.2.0"); installAllowed = false }
        val vm = viewModel(updates)
        vm.check()
        vm.install()
        assertEquals(UpdateStatus.NeedsPermission, vm.state.value.status)
        assertTrue(updates.installed.isEmpty())

        updates.installAllowed = true
        vm.install()
        assertEquals(1, updates.prepared.size) // not downloaded again
        assertEquals(1, updates.installed.size)
        assertEquals(UpdateStatus.WaitingForUser, vm.state.value.status)
    }

    @Test
    fun failuresKeepTheirReasonAndNothingIsInstalled() {
        val updates = FakeUpdates().apply { offer = offer("v0.2.0") }
        val vm = viewModel(updates)
        updates.checkError = IOException("no route")
        vm.check()
        assertEquals(UpdateStatus.Failed(Failure.NETWORK), vm.state.value.status)

        updates.checkError = null
        vm.check()
        updates.prepareError = UpdateException(Failure.CERTIFICATE_MISMATCH, "other key")
        vm.install()
        assertEquals(UpdateStatus.Failed(Failure.CERTIFICATE_MISMATCH), vm.state.value.status)
        assertTrue(updates.installed.isEmpty())

        // An old installer answer from before this screen does not count.
        updates.installState.value = InstallState.Failed("old")
        assertEquals(UpdateStatus.Failed(Failure.CERTIFICATE_MISMATCH), vm.state.value.status)
    }
}
