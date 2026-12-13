// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.transfer

import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.RegisteredConsole
import io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer.TvReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread

class ReceiveTransferViewModelTest {
    private object NoStore : TvReceiver.Store {
        override fun existing(hostId: String, accountId: String): TvReceiver.Existing? = null
        override fun save(console: RegisteredConsole) = true
    }

    private fun vm(clock: () -> Long = { 0L }) =
        ReceiveTransferViewModel(sessionFactory = { error("no session in these tests") }, store = NoStore, clock = clock)

    private inline fun <reified T> awaitState(vm: ReceiveTransferViewModel): T {
        val end = System.currentTimeMillis() + 2000
        while (System.currentTimeMillis() < end) {
            val s = vm.state.value
            if (s is T) return s
            Thread.sleep(5)
        }
        fail("state never became ${T::class.simpleName}, was ${vm.state.value}")
        error("unreachable")
    }

    // Between rounds the state stays an EnterCode, so wait for the exact one this round produces.
    private fun awaitEnterCode(vm: ReceiveTransferViewModel, triesLeft: Int, lastWrong: Boolean): ReceiveState.EnterCode {
        val end = System.currentTimeMillis() + 2000
        while (System.currentTimeMillis() < end) {
            val s = vm.state.value
            if (s is ReceiveState.EnterCode && s.triesLeft == triesLeft && s.lastWrong == lastWrong) return s
            Thread.sleep(5)
        }
        fail("state never became EnterCode($triesLeft,$lastWrong), was ${vm.state.value}")
        error("unreachable")
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun startOpensTheWindowOncePerViewModel() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            var opened = 0
            val vm = ReceiveTransferViewModel(
                sessionFactory = { opened++; error("no window in this test") }, store = NoStore, io = Dispatchers.Unconfined,
            )
            vm.start()
            vm.start() // a recreated screen runs its LaunchedEffect again
            assertEquals(1, opened)
            assertEquals(ReceiveState.Done(ReceiveState.Outcome.Failed), vm.state.value)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun theTwoStepDialogHandsOffTheCodeThenTheSaveDecision() {
        val vm = vm()
        vm.onReady("969544", "Desk PC")
        assertEquals(ReceiveState.ShowSas("969544", "Desk PC"), vm.state.value)

        var typed: String? = null
        val codeThread = thread { typed = vm.confirmationCode(3) }
        val step1 = awaitState<ReceiveState.EnterCode>(vm)
        assertEquals("969544", step1.sas)
        assertEquals("Desk PC", step1.pcName)
        assertEquals(3, step1.triesLeft)
        assertFalse(step1.lastWrong)
        vm.submitCode("9509")
        codeThread.join(2000)
        assertEquals("9509", typed)

        var saved: Boolean? = null
        val saveThread = thread { saved = vm.saveDecision(TvReceiver.SaveInfo("Test PS5", "Player One", "Desk PC", "OldNick")) }
        val step2 = awaitState<ReceiveState.Confirm>(vm)
        assertEquals("Test PS5", step2.consoleLabel)
        assertEquals("Player One", step2.accountName)
        assertEquals("OldNick", step2.replacesNickname)
        assertEquals("969544", step2.sas)
        vm.save()
        saveThread.join(2000)
        assertTrue(saved!!)
    }

    @Test
    fun step1NeverExposesPayloadNames() {
        val vm = vm()
        vm.onReady("111111", "Desk PC")
        val codeThread = thread { vm.confirmationCode(3) }
        val step1 = awaitState<ReceiveState.EnterCode>(vm)
        // The console/account names only reach the VM in saveDecision (step 2); step 1 cannot carry them (§10.2).
        assertFalse(step1.toString().contains("Test PS5"))
        assertFalse(step1.toString().contains("Player One"))
        vm.cancel()
        codeThread.join(2000)
    }

    @Test
    fun aWrongCodeIsFlaggedButAMalformedReAskIsNot() {
        val vm = vm()
        vm.onReady("111111", "Desk PC")
        var t = thread { vm.confirmationCode(3) }
        awaitEnterCode(vm, triesLeft = 3, lastWrong = false)
        vm.submitCode("0000")
        t.join(2000)

        t = thread { vm.confirmationCode(2) } // a counted wrong try: fewer tries left -> flagged
        awaitEnterCode(vm, triesLeft = 2, lastWrong = true)
        vm.submitCode("00")
        t.join(2000)

        t = thread { vm.confirmationCode(2) } // malformed re-ask: same tries left -> not flagged
        awaitEnterCode(vm, triesLeft = 2, lastWrong = false)
        vm.cancel()
        t.join(2000)
    }

    @Test
    fun theDialogDeclinesWhenItsTimeRunsOut() {
        var calls = 0
        // The first read (setting the deadline) is at t=0; the second (remaining) is past the 60 s limit.
        val vm = vm(clock = { if (calls++ == 0) 0L else ReceiveTransferViewModel.DIALOG_MILLIS + 1 })
        assertNull(vm.confirmationCode(3))
        assertTrue(vm.state.value is ReceiveState.EnterCode)
    }

    @Test
    fun cancelDeclinesAnOpenCodeStep() {
        val vm = vm()
        var typed: String? = "x"
        val t = thread { typed = vm.confirmationCode(3) }
        awaitState<ReceiveState.EnterCode>(vm)
        vm.cancel()
        t.join(2000)
        assertNull(typed)
    }

    // Regression for finding 1 (High): Cancelar before PC_SEALED must actually cancel. A cancel that arrives while
    // the receiver is still reading PC_SEALED (no ask in flight yet) must not be dropped by the next ask clearing the
    // queue, and a later (even correct) code or Guardar must not revive the session. The invariant: a cancelled
    // session yields neither a confirmation code nor a save.
    @Test
    fun aCancelledSessionYieldsNoCodeAndNoSaveEvenIfTheUserTypesLater() {
        val pool = Executors.newCachedThreadPool()
        try {
            val vm = vm() // clock { 0L }: without a cancel short-circuit, the asks block the full 60 s
            vm.cancel() // during the SAS step, before the dialog opened
            // The receiver reaches the dialog and asks; a cancelled session must decline at once, never block.
            val firstAsk = pool.submit(Callable { vm.confirmationCode(3) })
            assertNull("a cancelled session must not return a code", await(firstAsk))
            // The user, unaware, types a correct code and taps Guardar after cancelling.
            vm.submitCode("9509"); vm.save()
            assertNull("a late code must not revive a cancelled session", await(pool.submit(Callable { vm.confirmationCode(3) })))
            val info = TvReceiver.SaveInfo("Test PS5", "Player One", "Desk PC", null)
            assertFalse("a cancelled session must not save", await(pool.submit(Callable { vm.saveDecision(info) }))!!)
        } finally {
            pool.shutdownNow()
        }
    }

    // Returns the ask's result, or fails the test if it blocks (the pre-fix bug) past a generous timeout.
    private fun <T> await(f: java.util.concurrent.Future<T>): T = try {
        f.get(1, TimeUnit.SECONDS)
    } catch (_: TimeoutException) {
        fail("the ask blocked instead of declining a cancelled session")
        error("unreachable")
    }
}
