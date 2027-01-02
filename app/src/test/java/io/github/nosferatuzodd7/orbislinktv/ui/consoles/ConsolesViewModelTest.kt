package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RegistrationException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RejectReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnavailableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.EndReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionError
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.UnlockDetect
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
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
import io.github.nosferatuzodd7.orbislinktv.session.PreviewStore

@OptIn(ExperimentalCoroutinesApi::class)
class ConsolesViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(repository: FakeRemotePlayRepository, trophies: (Console) -> Boolean? = { false }) = ConsolesViewModel(repository, dispatcher, trophiesReadable = trophies)

    @get:Rule val temp = TemporaryFolder()

    // An unlocked console running a game: its icon is asked of the console once per title id, then kept on disk.
    @Test
    fun theRunningGamesIconIsFetchedOnceFromAnUnlockedConsoleAndKept() {
        val playing = Ps5.copy(runningTitleId = "PPSA01325", runningAppName = "Jogo de Exemplo")
        val locked = Ps5.copy(id = "B1B2C3D4E5F6", runningTitleId = "CUSA00001")
        val repository = FakeRemotePlayRepository(Result.success(listOf(playing, locked)))
        repository.unlocks[playing.id] = Unlock.Hen("etaHEN", "1.9")
        repository.icons["PPSA01325"] = byteArrayOf(1, 2, 3)
        val previews = PreviewStore(temp.root)

        val viewModel = ConsolesViewModel(repository, dispatcher, previews = previews)
        assertEquals(listOf("PPSA01325"), repository.iconCalls) // never from the console not known to be unlocked
        assertTrue(previews.icon("PPSA01325")!!.readBytes().contentEquals(byteArrayOf(1, 2, 3)))
        assertEquals(1, viewModel.state.value.previews)

        viewModel.searchAgain()
        assertEquals(1, repository.iconCalls.size)
    }

    // What its page learned is kept until the console sleeps, is gone, or is seen without its enabler: it restarted.
    @Test
    fun aConsoleThatIsGoneOrRestartedIsNoLongerKnownToRunNova() {
        val runs = MutableStateFlow(emptySet<String>())
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4))).apply { unlocks[Ps5.id] = Unlock.RemotePlayOnly }
        val viewModel = ConsolesViewModel(repository, dispatcher, novaRuns = runs)
        fun learned() { runs.value = setOf(Ps5.id); assertEquals(setOf(Ps5.id), viewModel.state.value.novaRuns) }
        learned() // the card's own news may be older: the jailbreak was run since
        viewModel.lookAgain(Ps5.id) // nor does one whose enabler was never seen say that it restarted
        assertEquals(setOf(Ps5.id), viewModel.state.value.novaRuns)
        repository.unlocks[Ps5.id] = Unlock.Hen("etaHEN", "1.9")
        viewModel.searchAgain()
        assertEquals(setOf(Ps5.id), viewModel.state.value.novaRuns)

        repository.unlocks[Ps5.id] = Unlock.RemotePlayOnly
        viewModel.lookAgain(Ps5.id)
        assertEquals(emptySet<String>(), viewModel.state.value.novaRuns)
        for (state in listOf(ConsoleState.Standby, ConsoleState.Unknown)) {
            learned()
            repository.discovered = Result.success(listOf(Ps5.copy(state = state), Ps4))
            viewModel.searchAgain()
            learned() // on a card that was already so
            viewModel.searchAgain()
            assertEquals("$state", emptySet<String>(), runs.value)
            repository.discovered = Result.success(listOf(Ps5, Ps4))
            repository.unlocks[Ps5.id] = Unlock.Hen("etaHEN", "1.9")
            viewModel.searchAgain()
            assertEquals(ConsoleState.Ready, viewModel.state.value.consoles.first().state)
            assertEquals("$state", emptySet<String>() to emptySet<String>(), viewModel.state.value.novaRuns to runs.value)
        }
    }

    // How a session ended shows once, on its console's hero: not again for the same state, and never for the user's own stop.
    @Test
    fun sessionChangedShowsEachEndingOnce() {
        val viewModel = viewModel(FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4))).apply { registered += Ps5.id })
        viewModel.openConsole(Ps5.id)
        val inUse = SessionState.Failed(Ps5, SessionError.InUse)
        viewModel.sessionChanged(inUse)
        assertEquals(inUse, viewModel.state.value.selected?.ended)

        viewModel.openConsole(Ps4.id)
        viewModel.openConsole(Ps5.id)
        viewModel.sessionChanged(inUse) // the same state seen again (the screen composed anew): not shown again
        assertNull(viewModel.state.value.selected?.ended)

        viewModel.sessionChanged(inUse.copy()) // a new failure is a new instance
        viewModel.sessionChanged(SessionState.Connecting(Ps5))
        assertNull(viewModel.state.value.selected?.ended)

        viewModel.sessionChanged(SessionState.Disconnected(Ps5, EndReason.UserStopped))
        assertNull(viewModel.state.value.selected?.ended)
        val off = SessionState.Disconnected(Ps5, EndReason.ConsoleShutDown)
        viewModel.sessionChanged(off)
        assertEquals(off, viewModel.state.value.selected?.ended)
        viewModel.wake() // the next action clears it
        assertNull(viewModel.state.value.selected?.ended)

        viewModel.sessionChanged(SessionState.Failed(Ps4, SessionError.InUse)) // another console's ending: not on this hero
        assertNull(viewModel.state.value.selected?.ended)
    }

    // Back while it works, and on to another console: what comes of it is the first one's.
    @Test
    fun whatIsDoneOnOneConsoleChangesNothingOnAnother() {
        val register: ConsolesViewModel.() -> Unit = { register("12345678", "AQIDBAUGBwg=") }
        val wake: ConsolesViewModel.() -> Unit = { wake() }
        val forget: ConsolesViewModel.() -> Unit = { askForget(); forget() }
        val wrongPin = RegistrationException.Rejected(RejectReason.WrongPin)
        val jobs = listOf(register to wrongPin, register to RegistrationException.NotRegistered(Ps4.id), register to null, wake to RegistrationException.NoAnswer(Ps4.address), wake to null, forget to null)
        for ((i, job) in jobs.withIndex()) {
            val (begin, failure) = job
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4, Ps5))).apply { registerFailure = failure; wakeFailure = failure }
            val gates = listOf(Ps4, Ps5).associate { it.id to CompletableDeferred<Unit>() }
            repository.callGates += gates
            val viewModel = viewModel(repository)
            viewModel.openConsole(Ps4.id)
            viewModel.begin()
            assertTrue("$i", viewModel.state.value.selected!!.isBusy)
            viewModel.openConsole(Ps5.id)
            assertFalse("$i", viewModel.state.value.selected!!.isBusy)
            viewModel.wake()
            viewModel.askForget() // a question of its own, open
            val before = viewModel.state.value.selected!!
            assertTrue("$i", before.isBusy)
            gates.getValue(Ps4.id).complete(Unit)
            assertEquals("$i", before, viewModel.state.value.selected)
            // Its own card says it, once.
            val said = when (failure) { null -> null; wrongPin -> ConsolesError.WrongPin; is RegistrationException.NotRegistered -> ConsolesError.NotRegistered; else -> ConsolesError.NoAnswer }
            for (error in listOf(said, null)) {
                viewModel.openConsole(Ps4.id)
                assertEquals("$i", error, viewModel.state.value.selected!!.error)
                viewModel.openConsole(Ps5.id)
                assertNull("$i", viewModel.state.value.selected!!.error)
            }
        }
    }

    @Test
    fun aConsoleOpenedAgainWhileItRegistersIsStillBusyAndSaysHowItEnded() {
        val gate = CompletableDeferred<Unit>()
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4, Ps5))).apply {
            registerFailure = RegistrationException.Rejected(RejectReason.WrongPin)
            callGates[Ps5.id] = gate
        }
        val viewModel = viewModel(repository)
        viewModel.openConsole(Ps5.id)
        viewModel.register("12345678", "AQIDBAUGBwg=")
        viewModel.openConsole(Ps4.id)
        viewModel.openConsole(Ps5.id)
        viewModel.register("12345678", "AQIDBAUGBwg=")
        assertEquals(1, repository.registerCalls.size)
        gate.complete(Unit)
        assertEquals(SelectedConsole(Ps5.id, error = ConsolesError.WrongPin), viewModel.state.value.selected)
    }

    @Test
    fun forgettingAConsoleDeletesItsLastScreen() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { registered += Ps5.id }
        val previews = PreviewStore(temp.root)
        previews.snapshot(Ps5.id).apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1)) }
        val viewModel = ConsolesViewModel(repository, dispatcher, previews = previews)

        viewModel.openConsole(Ps5.id)
        viewModel.askForget()
        viewModel.forget()
        assertFalse(previews.snapshot(Ps5.id).exists())
    }

    // Of two networks, addresses may end alike.
    @Test
    fun twoConsolesWithOneNameNeverHaveOneLabel() {
        val state = ConsolesUiState(listOf(Ps5.copy(address = "sala.local"), Ps5.copy(id = "0A1B2C3D4E6F", address = "quarto.local"), Ps4))
        assertEquals(listOf("${Ps5.name} (sala.local)", "${Ps5.name} (quarto.local)", Ps4.name), state.consoles.map(state::label))
    }

    @Test
    fun discoversOnceWhenCreated() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4)))
        val state = viewModel(repository).state.value

        assertEquals(listOf(Ps5, Ps4), state.consoles)
        assertFalse(state.isSearching)
        assertEquals(1, repository.discoverCalls)
    }

    // The unlock label: nothing until the probe tells (checking); then the enabler or Remote Play only, kept while a new
    // discovery asks again, so it never flickers; consoles in standby are not asked, a console that becomes the hero is.
    @Test
    fun eachReadyConsoleIsProbedOncePerDiscoveryAndKeepsItsAnswer() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4))).apply { discoveryGate = CompletableDeferred() }
        val viewModel = viewModel(repository)
        assertTrue(viewModel.state.value.unlocks.isEmpty())

        repository.unlocks[Ps5.id] = Unlock.Hen("etaHEN", "1.9")
        repository.discoveryGate!!.complete(Unit)
        assertEquals(mapOf(Ps5.id to Unlock.Hen("etaHEN", "1.9")), viewModel.state.value.unlocks)
        assertEquals(listOf(Ps5.id), repository.unlockCalls) // Ps4 is in standby

        viewModel.openConsole(Ps4.id)
        viewModel.openConsole(Ps5.id)
        assertEquals(listOf(Ps5.id, Ps5.id), repository.unlockCalls)

        // Asked again on the next discovery; a probe that cannot tell keeps the last answer.
        repository.unlocks.clear()
        viewModel.searchAgain()
        assertEquals(3, repository.unlockCalls.size)
        assertEquals(Unlock.Hen("etaHEN", "1.9"), viewModel.state.value.unlocks[Ps5.id])

        repository.unlocks[Ps5.id] = Unlock.RemotePlayOnly
        viewModel.searchAgain()
        assertEquals(Unlock.RemotePlayOnly, viewModel.state.value.unlocks[Ps5.id])
    }

    // Tiles passed over while a console is slow to answer: each asked once, after it, never two at a time.
    @Test
    fun probesNeverOverlapAndAConsoleWaitsInLineOnlyOnce() {
        val other = Ps5.copy(id = "B1B2C3D4E5F6")
        val gate = CompletableDeferred<Unit>()
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5, other))).apply { unlockGate = gate }
        val viewModel = viewModel(repository)
        repeat(3) {
            viewModel.openConsole(other.id)
            viewModel.lookAgain(Ps5.id)
        }
        assertEquals(listOf(Ps5.id), repository.unlockCalls)
        gate.complete(Unit)
        assertEquals(setOf(Ps5.id, other.id), repository.unlockCalls.toSet())
        assertTrue(repository.unlockCalls.size <= 3)
        assertFalse(repository.probesOverlapped)
    }

    // Restarted under another jailbreak: the card and the loader rules follow, and the one before is not kept.
    @Test
    fun theAnswerIsAskedAgainForPayloadsAndFollowsARestart() = runBlocking {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5)))
        val viewModel = viewModel(repository)
        val nexhen = Unlock.Hen("nexHEN", null, installer = PackageInstaller.NexhenPs4)
        val goldhen = Unlock.Hen("GoldHEN", "2.4b18", installer = PackageInstaller.Rpi)
        for ((now, name) in listOf(nexhen to "nexHEN", goldhen to "GoldHEN", nexhen to "nexHEN", Unlock.Hen("GoldHEN", null, folderOnly = true) to null, goldhen to "GoldHEN", Unlock.RemotePlayOnly to null,
            Unlock.Hen("HEN", null, etahenLeft = true) to "HEN")) {
            repository.unlocks[Ps5.id] = now
            assertEquals(name, viewModel.answeringHen(Ps5.id))
            assertEquals(now, viewModel.state.value.unlocks[Ps5.id])
            assertEquals("$now", now is Unlock.Hen && now.installer != null, viewModel.isSureOfHen(Ps5.id)) // what a folder or nobody names is a guess: no note on it
        }
    }

    // On 1337 or with DPI v2 it is etaHEN or OnionHEN: never nexHEN's rules, whose FTP is on 2121, whatever it left in /data.
    @Test
    fun theLoaderRulesOnEtahensPortAreEtahensOrOnionhens() = runBlocking {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5)))
        val viewModel = viewModel(repository)
        val dpi = PackageInstaller.EtahenDpi2
        fun told(folders: String?, port: Int = 1337, installer: PackageInstaller? = null, greeting: String = "220 Service is ready") =
            UnlockDetect.detect(greeting, folders?.split(' ')?.map { FtpEntry(it, "/data/$it", isDirectory = true) }, port, installer, ps5 = true)
        for ((now, name) in listOf(
            told("OnionHEN") to "OnionHEN", told("nexHEN OnionHEN") to "OnionHEN", told("etaHEN OnionHEN") to "etaHEN", told("etaHEN nexHEN OnionHEN") to "etaHEN",
            told("nexHEN") to "etaHEN", told(null) to "etaHEN", told("OnionHEN", greeting = "220 etaHEN v2.5B") to "etaHEN",
            // The DPI v2 page OnionHEN's plugin serves too, its FTP plugin off or on.
            told("OnionHEN", installer = dpi) to "OnionHEN", told("nexHEN OnionHEN", 2121, dpi) to "OnionHEN", told("etaHEN OnionHEN", installer = dpi) to "etaHEN", told(null, installer = dpi) to "etaHEN",
            // On 2121 with nothing that answers a folder says nothing of what runs.
            told("OnionHEN", 2121) to null, told("nexHEN OnionHEN", 2121) to "HEN", told("OnionHEN", installer = PackageInstaller.NexhenPs5) to "nexHEN",
        )) {
            repository.unlocks[Ps5.id] = now
            assertEquals("$now", name, viewModel.answeringHen(Ps5.id))
        }
    }

    // Its FTP server silent, an installer alone keeps the Store, which says so, and takes the trophies away.
    @Test
    fun aConsoleWhoseFtpServerIsSilentKeepsItsStoreButNotItsTrophies() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { unlocks[Ps5.id] = Unlock.Hen("nexHEN", null, installer = PackageInstaller.NexhenPs5) }
        val viewModel = viewModel(repository) { true }
        viewModel.openConsole(Ps5.id)
        assertTrue(viewModel.state.value.trophiesOffered(Ps5))
        repository.unlocks[Ps5.id] = Unlock.Hen("nexHEN", null, installer = PackageInstaller.NexhenPs5, ftpSilent = true)
        val opened = mutableListOf<String>()
        viewModel.openTrophies(Ps5) { opened += "trophies" }
        assertEquals(R.string.console_ftp_silent, viewModel.state.value.selected!!.closed)
        viewModel.openStore(Ps5) { opened += "store" }
        assertEquals(listOf("store"), opened)
        assertFalse(viewModel.state.value.trophiesOffered(Ps5))
    }

    // The Store opens on a fresh answer only: a console that restarted without its enabler says so instead.
    @Test
    fun theStoreOpensOnlyOnAConsoleStillUnlocked() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { unlocks[Ps5.id] = Unlock.Hen("etaHEN", null, port = 1337) }
        val viewModel = viewModel(repository)
        viewModel.openConsole(Ps5.id)
        val opened = mutableListOf<String>()
        val asked = repository.unlockCalls.size
        viewModel.openStore(Ps5) { opened += it.id }
        assertEquals(listOf(Ps5.id), opened)
        assertEquals(asked + 1, repository.unlockCalls.size)

        repository.unlocks[Ps5.id] = Unlock.RemotePlayOnly
        viewModel.openStore(Ps5) { opened += it.id }
        assertEquals(1, opened.size)
        assertEquals(R.string.hbstore_lost_unlock, viewModel.state.value.selected!!.closed)
        viewModel.clearEnded()
        assertNull(viewModel.state.value.selected!!.closed) // said once

        // Slow to answer, and the user is on another console by then: nothing opens over it.
        repository.unlocks[Ps5.id] = Unlock.Hen("etaHEN", null, port = 1337)
        repository.unlockGate = CompletableDeferred()
        viewModel.openStore(Ps5) { opened += it.id }
        viewModel.openConsole("B1B2C3D4E5F6")
        repository.unlockGate!!.complete(Unit)
        assertEquals(1, opened.size)
    }

    // Its address is another console's by now: nothing is offered there, and it is looked for once, not for as long as two say they have one address.
    @Test
    fun aConsoleWhoseAddressAnotherOneHasIsLookedForOnceAndOffersNothing() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { unlocks[Ps5.id] = Unlock.Hen("etaHEN", null, port = 1337) }
        val viewModel = viewModel(repository)
        viewModel.openConsole(Ps5.id)
        repository.moved += Ps5.id
        val searched = repository.discoverCalls
        viewModel.openStore(Ps5) { throw AssertionError("opened at ${it.address}") }
        assertEquals(searched + 1, repository.discoverCalls)
        assertEquals(ConsoleState.Unknown to emptySet<String>(), viewModel.state.value.run { consoles.single().state to unlocks.keys })
        // Nothing is known of its unlock: it is only not there.
        assertEquals(R.string.session_error_unreachable, viewModel.state.value.selected!!.closed)

        repository.moved.clear()
        repository.discovered = Result.success(listOf(Ps5.copy(address = "192.0.2.77")))
        viewModel.lookQuietly()
        assertEquals(setOf(Ps5.id), viewModel.state.value.unlocks.keys)
        // A page still open at the old address is not one of this console.
        assertEquals(false to true, runBlocking { viewModel.storeStillOffered(Ps5) to viewModel.storeStillOffered(Ps5.copy(name = "Sala", address = "192.0.2.77")) })
    }

    // The same probe, one step longer: only an unlocked console is asked for its trophies, and never beside another probe.
    @Test
    fun theTrophiesAreAskedAboutOnlyOnAnUnlockedConsoleAndGoWithItsUnlock() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { unlocks[Ps5.id] = Unlock.RemotePlayOnly }
        var answer: Boolean? = true
        val asked = mutableListOf<Int>()
        val viewModel = viewModel(repository) { asked += repository.unlockCalls.size; answer }
        fun offered() = viewModel.state.value.trophiesOffered(Ps5)
        assertEquals(emptyList<Int>(), asked)
        assertFalse(offered())

        repository.unlocks[Ps5.id] = Unlock.Hen("GoldHEN", "2.4b18")
        viewModel.openConsole(Ps5.id)
        assertEquals(listOf(2), asked) // after the unlock's own answer, once
        assertTrue(offered())
        answer = null // a vault is being read: it cannot tell now
        viewModel.lookAgain(Ps5.id)
        assertTrue(offered())
        answer = false
        viewModel.lookAgain(Ps5.id)
        assertFalse(offered())

        // Still unlocked, it opens: the vault says what there is to read. Not unlocked any more, its hero says so, once.
        val opened = mutableListOf<String>()
        viewModel.openTrophies(Ps5) { opened += it.id }
        assertEquals(listOf(Ps5.id), opened)
        answer = true
        viewModel.lookAgain(Ps5.id)
        repository.unlocks[Ps5.id] = Unlock.RemotePlayOnly
        viewModel.openTrophies(Ps5) { opened += it.id }
        assertEquals(1, opened.size)
        assertFalse(offered())
        assertEquals(R.string.trophies_lost_unlock, viewModel.state.value.selected!!.closed)
        viewModel.clearEnded()
        assertNull(viewModel.state.value.selected!!.closed)
        assertFalse(repository.probesOverlapped)

        // Unlocked again: nothing from before the restart counts.
        answer = null
        repository.unlocks[Ps5.id] = Unlock.Hen("GoldHEN", "2.4b18")
        viewModel.lookAgain(Ps5.id)
        assertFalse(offered())
    }

    @Test
    fun aConsoleFoundInStandbyIsNoLongerKnownToBeUnlocked() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { unlocks[Ps5.id] = Unlock.Hen("etaHEN", null, port = 1337) }
        val viewModel = viewModel(repository)
        assertEquals(1, viewModel.state.value.unlocks.size)
        repository.discovered = Result.success(listOf(Ps5.copy(state = ConsoleState.Standby)))
        viewModel.searchAgain()
        assertTrue(viewModel.state.value.unlocks.isEmpty())
    }

    @Test
    fun searchAgainWhileSearchingDoesNotStartASecondDiscovery() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { discoveryGate = CompletableDeferred() }
        val viewModel = viewModel(repository)
        assertTrue(viewModel.state.value.isSearching)

        viewModel.searchAgain()
        assertEquals(1, repository.discoverCalls)

        repository.discoveryGate!!.complete(Unit)
        assertFalse(viewModel.state.value.isSearching)
        viewModel.searchAgain()
        assertEquals(2, repository.discoverCalls)
    }

    @Test
    fun aQuietSearchSaysNothingUnlessThePersonAsksMeanwhile() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { unlocks[Ps5.id] = Unlock.Hen("etaHEN", null, port = 1337) }
        val viewModel = viewModel(repository)
        val before = viewModel.state.value
        repository.discoveryGate = CompletableDeferred()
        repository.discovered = Result.failure(IllegalStateException("no network"))
        viewModel.lookQuietly()
        assertEquals(before, viewModel.state.value)
        repository.discoveryGate!!.complete(Unit)
        assertEquals(before, viewModel.state.value) // it failed

        repository.discoveryGate = CompletableDeferred()
        viewModel.lookQuietly()
        viewModel.searchAgain()
        assertTrue(viewModel.state.value.isSearching)
        repository.discoveryGate!!.complete(Unit)
        assertEquals(3, repository.discoverCalls)
        assertEquals(ConsolesError.DiscoveryFailed, viewModel.state.value.searchError)

        // A console known to be unlocked is not asked again: its FTP server may be busy with a Store job.
        repository.discovered = Result.success(listOf(Ps5, Ps5.copy(id = "0A1B2C3D4E6F")))
        viewModel.lookQuietly()
        assertEquals(2, viewModel.state.value.consoles.size)
        assertEquals(listOf(Ps5.id, "0A1B2C3D4E6F"), repository.unlockCalls)
    }

    // It may have begun before the console changed.
    @Test
    fun aQuietSearchAskedForDuringAnotherIsMadeAfterIt() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { discoveryGate = CompletableDeferred() }
        val viewModel = viewModel(repository)
        viewModel.lookQuietly()
        assertEquals(1, repository.discoverCalls)
        repository.discoveryGate!!.complete(Unit)
        assertEquals(2, repository.discoverCalls)
    }

    // The TV wakes and its network is not up yet.
    @Test
    fun aQuietSearchThatFindsNobodyIsMadeOnceMore() {
        for (nobody in listOf(Result.failure(IllegalStateException("no network")), Result.success(emptyList<Console>()))) {
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5)))
            val viewModel = viewModel(repository)
            repository.discovered = nobody
            viewModel.lookQuietly()
            assertEquals(2, repository.discoverCalls)
            dispatcher.scheduler.advanceTimeBy(600_000)
            assertEquals(3, repository.discoverCalls)

            repository.discovered = Result.success(listOf(Ps5))
            viewModel.lookQuietly()
            dispatcher.scheduler.advanceTimeBy(600_000)
            assertEquals(4, repository.discoverCalls)
        }
    }

    // A lost unlock is noticed by asking the console again.
    @Test
    fun searchAgainWhileAQuietSearchAsksANewConsoleAsksTheKnownOnesToo() {
        val twin = Ps5.copy(id = "0A1B2C3D4E6F")
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { unlocks[Ps5.id] = Unlock.Hen("etaHEN", null, port = 1337) }
        val viewModel = viewModel(repository)
        repository.discovered = Result.success(listOf(Ps5, twin))
        repository.unlockGate = CompletableDeferred()
        viewModel.lookQuietly()
        repository.unlocks[Ps5.id] = Unlock.RemotePlayOnly
        viewModel.searchAgain()
        repository.unlockGate!!.complete(Unit)
        assertEquals(listOf(Ps5.id, twin.id, Ps5.id), repository.unlockCalls)
        assertEquals(Unlock.RemotePlayOnly, viewModel.state.value.unlocks[Ps5.id])
        assertFalse(repository.probesOverlapped)
        viewModel.lookQuietly()
        assertEquals(4, repository.unlockCalls.size) // the twin, which did not say; the known one is left alone again
    }

    @Test
    fun aQuietSearchDoesNotCutShortWhatThePersonsOwnAsks() {
        val twin = Ps5.copy(id = "0A1B2C3D4E6F")
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5, twin)))
        for (console in listOf(Ps5, twin)) repository.unlocks[console.id] = Unlock.RemotePlayOnly
        val viewModel = viewModel(repository)
        repository.unlockGate = CompletableDeferred()
        viewModel.searchAgain()
        viewModel.lookQuietly()
        repository.unlockGate!!.complete(Unit)
        assertEquals(listOf(Ps5.id, twin.id, Ps5.id, twin.id), repository.unlockCalls)
        assertFalse(repository.probesOverlapped)
    }

    @Test
    fun aQuietSearchLeavesWhatCameOfThePersonsOwnUnlessItIsNoLongerTrue() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5)))
        val viewModel = viewModel(repository)
        fun told() = viewModel.state.value.run { searchTold to found }
        repository.discovered = Result.success(listOf(Ps5, Ps4))
        viewModel.searchAgain()
        assertEquals(true to 1, told())
        viewModel.lookQuietly()
        assertEquals(true to 1, told())

        repository.discovered = Result.failure(IllegalStateException("no network"))
        viewModel.searchAgain()
        viewModel.lookQuietly()
        assertTrue(viewModel.state.value.searchTold)
        assertEquals(ConsolesError.DiscoveryFailed, viewModel.state.value.searchError)
        repository.discovered = Result.success(listOf(Ps5, Ps4))
        viewModel.lookQuietly()
        assertFalse(viewModel.state.value.searchTold) // the network is back: neither "failed" nor "no new consoles"
        assertNull(viewModel.state.value.searchError)
    }

    private fun woken(repository: FakeRemotePlayRepository) = viewModel(repository.apply { registered += Ps4.id }).apply {
        openConsole(Ps4.id)
        wake()
        assertTrue(state.value.selected!!.wakeSent)
    }

    // A console that is starting still answers as asleep.
    @Test
    fun aWakeJustSentIsKeptWhileTheConsoleStartsAndForgottenWhenItNeverWoke() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)), mapOf(Ps4.address to Ps4))
        val viewModel = woken(repository)
        viewModel.lookQuietly()
        viewModel.searchAgain()
        assertTrue(viewModel.state.value.selected!!.wakeSent)
        dispatcher.scheduler.advanceTimeBy(60_000)
        viewModel.lookQuietly()
        assertTrue(viewModel.state.value.selected!!.wakeSent)
        assertEquals(4, repository.discoverCalls)
        dispatcher.scheduler.advanceTimeBy(600_000)
        assertFalse(viewModel.state.value.selected!!.wakeSent)
        assertEquals(5, repository.discoverCalls) // looked for once more, not on a timer
    }

    // Regression: two minutes of nothing, and then only the button back, or a Play that said no more than "did not answer".
    @Test
    fun aConsoleThatNeverWokeSaysWhichSettingsThatNeeds() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4, Ps5)))
        val viewModel = woken(repository)
        val play = viewModel.whenUp(Ps4.id)!!
        viewModel.sessionChanged(SessionState.Connecting(Ps4))
        dispatcher.scheduler.advanceTimeBy(119_000)
        assertNull(viewModel.state.value.selected!!.error)
        dispatcher.scheduler.advanceTimeBy(2_000)
        assertFalse(play.isActive)
        assertEquals(ConsolesError.NeverWoke, viewModel.state.value.selected!!.error)
        viewModel.sessionChanged(SessionState.Failed(Ps4, SessionError.Unreachable))
        assertEquals(ConsolesError.NeverWoke to null, viewModel.state.value.selected!!.run { error to ended })

        // With the card of another open, its own says it when it is opened again. Awake after all, it does not.
        for (awake in listOf(false, true)) {
            viewModel.openConsole(Ps4.id)
            viewModel.wake()
            assertNull(viewModel.state.value.selected!!.error)
            viewModel.openConsole(Ps5.id)
            dispatcher.scheduler.advanceTimeBy(121_000)
            assertNull(viewModel.state.value.selected!!.error)
            if (awake) repository.discovered = Result.success(listOf(Ps4.copy(state = ConsoleState.Ready), Ps5))
            viewModel.lookQuietly()
            viewModel.openConsole(Ps4.id)
            assertEquals("$awake", if (awake) null else ConsolesError.NeverWoke, viewModel.state.value.selected!!.error)
        }
        repository.discovered = Result.success(listOf(Ps4, Ps5))
        viewModel.searchAgain()
        viewModel.wake()
        dispatcher.scheduler.advanceTimeBy(121_000)
        assertEquals(ConsolesError.NeverWoke, viewModel.state.value.selected!!.error)
        repository.discovered = Result.success(listOf(Ps4.copy(state = ConsoleState.Ready), Ps5))
        viewModel.lookQuietly()
        assertNull(viewModel.state.value.selected!!.error)
        // The person left meanwhile, so it was not asked again: nothing is said, on its card or when it is opened later.
        repository.discovered = Result.success(listOf(Ps4, Ps5))
        for (other in listOf(false, true)) {
            viewModel.searchAgain()
            viewModel.openConsole(Ps4.id)
            viewModel.wake()
            viewModel.left()
            if (other) viewModel.openConsole(Ps5.id)
            dispatcher.scheduler.advanceTimeBy(121_000)
            if (other) viewModel.openConsole(Ps4.id)
            assertEquals("$other", null to false, viewModel.state.value.selected!!.run { error to wakeSent })
        }
        // A refusal is news of its own: the console answered.
        viewModel.wake()
        dispatcher.scheduler.advanceTimeBy(121_000)
        assertEquals(ConsolesError.NeverWoke, viewModel.state.value.selected!!.error)
        val refused = SessionState.Failed(Ps4, SessionError.SessionRefused)
        viewModel.sessionChanged(refused)
        assertEquals(refused, viewModel.state.value.selected!!.ended)
    }

    /** The wake-up packets sent in the next [seconds]. */
    private fun FakeRemotePlayRepository.wakesIn(seconds: Int): Int {
        val before = wakeCalls.size
        dispatcher.scheduler.advanceTimeBy(seconds * 1_000L)
        return wakeCalls.size - before
    }

    // One packet is easily lost.
    @Test
    fun theWakeIsSentAgainUntilTheConsoleIsUpAndNeverToAnother() {
        val answers = mutableMapOf<String, Console>()
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)), answers)
        val viewModel = woken(repository)
        assertEquals(2, repository.wakesIn(11)) // nobody answers
        answers[Ps4.address] = Ps4
        assertEquals(2, repository.wakesIn(10)) // still asleep
        answers[Ps4.address] = Ps5.copy(address = Ps4.address)
        assertEquals(0, repository.wakesIn(10)) // the router gave its address to another console
        answers.clear()
        assertEquals(2, repository.wakesIn(10))
        answers[Ps4.address] = Ps4.copy(state = ConsoleState.Ready)
        repository.discovered = Result.success(answers.values.toList())
        assertEquals(0, repository.wakesIn(600))
        assertEquals(ConsoleState.Ready, viewModel.state.value.consoles.single().state)
        assertFalse(viewModel.state.value.selected!!.wakeSent)
        assertEquals(setOf(Ps4.id), repository.wakeCalls.toSet())
    }

    // The router may give it another address as it starts.
    @Test
    fun aWokenConsoleThatComesBackAtAnotherAddressIsFoundAndPlayedThere() {
        val there = Ps4.copy(address = "192.0.2.71")
        for (taken in listOf(false, true)) {
            val answers = mutableMapOf(Ps4.address to Ps4)
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)), answers)
            val viewModel = woken(repository)
            val play = viewModel.whenUp(Ps4.id)!!
            dispatcher.scheduler.advanceTimeBy(12_000)
            assertEquals(1, repository.discoverCalls) // it answers where it was
            fun now(state: ConsoleState) {
                answers.clear()
                answers[there.address] = there.copy(state = state)
                if (taken) answers[Ps4.address] = Ps5.copy(address = Ps4.address)
                repository.discovered = Result.success(answers.values.toList())
            }
            now(ConsoleState.Standby)
            dispatcher.scheduler.advanceTimeBy(10_000)
            assertEquals("$taken", there.address, repository.wokenAt.last())
            now(ConsoleState.Ready)
            dispatcher.scheduler.advanceTimeBy(10_100)
            assertFalse("$taken", play.isActive)
            assertEquals("$taken", there.copy(state = ConsoleState.Ready), runBlocking { play.await() })
        }
    }

    // The router gave its address to another, and no search finds it: a session would open at that other one.
    @Test
    fun aWokenConsoleWhoseAddressAnotherHasIsNotPlayedThereWhenItsWaitIsOver() {
        for (other in listOf(null, Ps5.copy(address = Ps4.address), Ps5.copy(address = Ps4.address, state = ConsoleState.Standby))) {
            val answers = mutableMapOf(Ps4.address to Ps4)
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)), answers)
            val viewModel = woken(repository)
            val play = viewModel.whenUp(Ps4.id)!!
            answers.clear()
            if (other != null) answers[Ps4.address] = other
            repository.discovered = Result.success(answers.values.toList())
            dispatcher.scheduler.advanceTimeBy(121_000)
            assertFalse("$other", play.isActive)
            assertEquals("$other", Ps4.takeIf { other == null }, runBlocking { play.await() })
        }
    }

    // A search asks more of the network than one question: not for a console nobody waits for any more.
    @Test
    fun aWokenConsoleThatIsSilentIsNotSearchedForOnceThePersonLeft() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)))
        val viewModel = woken(repository)
        dispatcher.scheduler.advanceTimeBy(12_000)
        val before = repository.discoverCalls
        assertTrue(before > 1)
        viewModel.left()
        dispatcher.scheduler.advanceTimeBy(60_000)
        assertEquals(before, repository.discoverCalls)
    }

    @Test
    fun theWakeIsNoLongerSentAfterTheTwoMinutesNorOnceThePersonChoseOtherwise() {
        val never = FakeRemotePlayRepository(Result.success(listOf(Ps4)))
        woken(never)
        assertTrue(never.wakesIn(121) in 22..24)
        assertEquals(0, never.wakesIn(600))

        val choices = listOf<ConsolesViewModel.() -> Unit>(
            { askForget(); forget() },
            { sessionChanged(SessionState.Connecting(Ps5)) },
            { sessionChanged(SessionState.Stopping(Ps4)) }, // Back, while it connected
        )
        for ((i, choice) in choices.withIndex()) {
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4, Ps5)))
            val viewModel = woken(repository)
            viewModel.sessionChanged(SessionState.Connecting(Ps4)) // Play waits for it
            assertEquals("$i", 2, repository.wakesIn(11))
            viewModel.choice()
            assertEquals("$i", 0, repository.wakesIn(600))
        }
    }

    // It says it is ready a little before it takes a session.
    @Test
    fun onlyAConsoleJustWokenMakesItsSessionWaitUntilItIsUpAndFiveSecondsMore() {
        val asleep = Ps5.copy(state = ConsoleState.Standby)
        for (bySearch in listOf(false, true)) {
            val answers = mutableMapOf<String, Console>()
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4, asleep)), answers)
            val viewModel = woken(repository)
            assertNull(viewModel.whenUp(Ps5.id)) // not woken from here
            val before = viewModel.whenUp(Ps4.id)!!
            dispatcher.scheduler.advanceTimeBy(12_000)
            assertTrue(before.isActive)
            if (bySearch) repository.discovered = Result.success(listOf(Ps4.copy(state = ConsoleState.Ready), asleep)) else answers[Ps4.address] = Ps4.copy(state = ConsoleState.Ready)
            if (bySearch) viewModel.lookQuietly() else dispatcher.scheduler.advanceTimeBy(3_001) // the look at 15 s
            val meanwhile = viewModel.whenUp(Ps4.id)!!
            dispatcher.scheduler.advanceTimeBy(4_900)
            assertTrue(before.isActive && meanwhile.isActive)
            dispatcher.scheduler.advanceTimeBy(200)
            assertFalse(before.isActive || meanwhile.isActive)
            assertNull(viewModel.whenUp(Ps4.id)) // it is on
        }

        val viewModel = woken(FakeRemotePlayRepository(Result.success(listOf(Ps4))))
        val never = viewModel.whenUp(Ps4.id)!!
        dispatcher.scheduler.advanceTimeBy(121_000)
        assertFalse(never.isActive) // it connects, and says what came of it
        assertNull(viewModel.whenUp(Ps4.id))
    }

    // A Play on a sleeping console: one wake-up, the session waits as after any other, and only for a console that sleeps.
    @Test
    fun aPlayWakesOnlyAConsoleThatSleepsAndOnlyOnce() {
        for (console in listOf(Ps4, Ps5.copy(state = ConsoleState.Standby))) {
            val answers = mutableMapOf<String, Console>()
            val repository = FakeRemotePlayRepository(Result.success(listOf(console)), answers).apply { registered += console.id }
            val viewModel = viewModel(repository).apply { openConsole(console.id) }
            viewModel.wakeToPlay(Console("C0FFEE000099", "PS4 Example", "192.0.2.99", ConsoleState.Standby, isPs5 = false, systemVersion = "").id)
            assertTrue(repository.wakeCalls.isEmpty()) // not the one of the card
            viewModel.wakeToPlay(console.id)
            viewModel.wakeToPlay(console.id)
            assertEquals(listOf(console.id), repository.wakeCalls)
            val play = viewModel.whenUp(console.id)!!
            viewModel.sessionChanged(SessionState.Connecting(console, waiting = true))
            answers[console.address] = console.copy(state = ConsoleState.Ready)
            dispatcher.scheduler.advanceTimeBy(5_001)
            assertTrue(play.isActive)
            dispatcher.scheduler.advanceTimeBy(5_001)
            assertEquals(console.copy(state = ConsoleState.Ready), runBlocking { play.await() })
            viewModel.wakeToPlay(console.id) // it is on
            assertEquals(1, repository.wakeCalls.size)
        }
    }

    @Test
    fun aWakeThatFailsGivesItsSessionNoConsoleAndItsCardKeepsWhy() {
        val refusals = listOf(
            null to ConsolesError.NoAnswer, // another console has its address
            RegistrationException.NotRegistered(Ps4.id) to ConsolesError.NotRegistered,
            CredentialsUnavailableException(java.io.IOException("made up")) to ConsolesError.StoreUnavailable,
        )
        for ((failure, error) in refusals) for (late in listOf(false, true)) {
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4))).apply { registered += Ps4.id; wakeFailure = failure }
            if (failure == null) repository.moved += Ps4.id
            val viewModel = viewModel(repository).apply { openConsole(Ps4.id) }
            repository.stillGate = CompletableDeferred()
            viewModel.wakeToPlay(Ps4.id)
            val play = viewModel.whenUp(Ps4.id)!!
            // The wake may be over before the card hears of the session.
            if (late) repository.stillGate!!.complete(Unit)
            viewModel.sessionChanged(SessionState.Connecting(Ps4, waiting = true))
            repository.stillGate!!.complete(Unit)
            assertNull("$error", runBlocking { play.await() })
            viewModel.sessionChanged(SessionState.Failed(Ps4, SessionError.Unreachable))
            val state = viewModel.state.value
            assertEquals("$error", error, state.storeError ?: state.selected!!.error)
            assertNull("$error", state.selected!!.ended)
            assertFalse("$error", state.selected.wokenToPlay)
        }
    }

    @Test
    fun aPlayLeftBeforeItsWakeWentOutSendsNone() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4))).apply { registered += Ps4.id }
        val viewModel = viewModel(repository).apply { openConsole(Ps4.id) }
        repository.stillGate = CompletableDeferred()
        viewModel.wakeToPlay(Ps4.id)
        viewModel.sessionChanged(SessionState.Connecting(Ps4, waiting = true))
        viewModel.sessionChanged(SessionState.Disconnected(Ps4, EndReason.UserStopped))
        repository.stillGate!!.complete(Unit)
        assertEquals(0, repository.wakesIn(600))
        assertEquals(SelectedConsole(Ps4.id), viewModel.state.value.selected)
        // Woken alone it goes out all the same.
        repository.stillGate = CompletableDeferred()
        viewModel.wake()
        viewModel.left()
        repository.stillGate!!.complete(Unit)
        assertEquals(1, repository.wakeCalls.size)
    }

    @Test
    fun theCardKnowsThatAPlayTurnedTheConsoleOnUntilItIsPlayedOrFails() {
        val on = Ps4.copy(state = ConsoleState.Ready)
        fun woken(answers: Map<String, Console> = emptyMap()) = viewModel(FakeRemotePlayRepository(Result.success(listOf(Ps4)), answers).apply { registered += Ps4.id }).apply {
            openConsole(Ps4.id)
            wakeToPlay(Ps4.id)
            sessionChanged(SessionState.Connecting(Ps4, waiting = true))
        }
        assertFalse(woken(mapOf(Ps4.address to on)).state.value.selected!!.wokenToPlay) // it was on before
        for ((end, said) in listOf(SessionState.Disconnected(Ps4, EndReason.UserStopped) to true, SessionState.Failed(Ps4, SessionError.InUse) to false, SessionState.Streaming(on) to false)) {
            val viewModel = woken()
            assertTrue(viewModel.state.value.selected!!.wokenToPlay)
            viewModel.sessionChanged(end)
            assertEquals("$end", said, viewModel.state.value.selected!!.wokenToPlay)
            viewModel.clearEnded()
            assertFalse(viewModel.state.value.selected!!.wokenToPlay)
        }
    }

    // The session is tried all the same when the wait is over: that it stops waiting is no news of the card's.
    @Test
    fun aPlayWhoseConsoleNeverWokeStillSaysSoWhenItsSessionIsTried() {
        val viewModel = viewModel(FakeRemotePlayRepository(Result.success(listOf(Ps4))).apply { registered += Ps4.id }).apply { openConsole(Ps4.id) }
        viewModel.wakeToPlay(Ps4.id)
        viewModel.sessionChanged(SessionState.Connecting(Ps4, waiting = true))
        dispatcher.scheduler.advanceTimeBy(121_000)
        viewModel.sessionChanged(SessionState.Connecting(Ps4))
        viewModel.sessionChanged(SessionState.Failed(Ps4, SessionError.Unreachable))
        assertEquals(ConsolesError.NeverWoke to null, viewModel.state.value.selected!!.run { error to ended })
    }

    // Turned on with its own controller while the app was in front: its card still said that it was asleep.
    @Test
    fun aConsoleThatWasOnBeforeTheWakeMakesNobodyWait() {
        val on = Ps4.copy(state = ConsoleState.Ready)
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)), mapOf(Ps4.address to on)).apply { registered += Ps4.id }
        val viewModel = viewModel(repository).apply { openConsole(Ps4.id) }
        viewModel.wake()
        assertNull(viewModel.whenUp(Ps4.id))
        assertEquals(on, viewModel.state.value.consoles.single())
        assertFalse(viewModel.state.value.selected!!.wakeSent)
        assertEquals(0, repository.wakesIn(600))
    }

    // Woken twice while it starts: that it answers now does not say that it was on.
    @Test
    fun aConsoleWokenAgainWhileItStartsIsStillGivenItsFiveSeconds() {
        val answers = mutableMapOf<String, Console>()
        val viewModel = woken(FakeRemotePlayRepository(Result.success(listOf(Ps4)), answers))
        dispatcher.scheduler.advanceTimeBy(12_000)
        answers[Ps4.address] = Ps4.copy(state = ConsoleState.Ready)
        viewModel.askForget()
        viewModel.cancelForget()
        viewModel.wake()
        val play = viewModel.whenUp(Ps4.id)!!
        dispatcher.scheduler.advanceTimeBy(9_900)
        assertTrue(play.isActive)
        dispatcher.scheduler.advanceTimeBy(200)
        assertFalse(play.isActive)
    }

    @Test
    fun theWakeIsNotSentAgainToOneWhoLeftUntilAPlayWantsIt() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4))).apply { registered += Ps4.id }
        val viewModel = viewModel(repository).apply { openConsole(Ps4.id) }
        repository.callGates[Ps4.id] = CompletableDeferred()
        viewModel.wake()
        viewModel.left() // before the first packet's call is over
        repository.callGates[Ps4.id]!!.complete(Unit)
        assertEquals(0, repository.wakesIn(21))
        val before = repository.wakeCalls.size
        viewModel.whenUp(Ps4.id)
        assertEquals(before + 1, repository.wakeCalls.size) // at once: who presses Play and Back quickly would never wake it
        assertEquals(2, repository.wakesIn(11))
    }

    // Regression: Play pressed while the wake was still being sent opened its session on a sleeping console.
    @Test
    fun aPlayPressedWhileTheWakeIsBeingSentWaitsForTheConsoleToo() {
        val answers = mutableMapOf(Ps4.address to Ps4)
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)), answers).apply { registered += Ps4.id }
        val sending = CompletableDeferred<Unit>().also { repository.callGates[Ps4.id] = it }
        val viewModel = viewModel(repository).apply { openConsole(Ps4.id); wake() }
        val play = viewModel.whenUp(Ps4.id)!!
        dispatcher.scheduler.advanceTimeBy(2_000)
        sending.complete(Unit)
        dispatcher.scheduler.advanceTimeBy(20_000)
        assertTrue(play.isActive)
        answers[Ps4.address] = Ps4.copy(state = ConsoleState.Ready)
        dispatcher.scheduler.advanceTimeBy(10_100)
        assertFalse(play.isActive)
    }

    // Regression: refused before the session asked what it waits for, it went at once to the sleeping console.
    @Test
    fun aPlayWhoseWakeFailedAtOnceOpensNoSession() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4))).apply { registered += Ps4.id; wakeFailure = RegistrationException.NoAnswer(Ps4.address) }
        val viewModel = viewModel(repository).apply { openConsole(Ps4.id) }
        val wake = viewModel.wakeToPlay(Ps4.id)!!
        assertFalse(wake.isActive)
        val play = viewModel.whenUp(Ps4.id, wake)!!
        assertFalse(play.isActive)
        assertNull(runBlocking { play.await() })
    }

    // Regression: it had only what was left of the first wake's time, and nobody had asked the console since.
    @Test
    fun aPlayAfterThePersonLeftHasItsOwnTwoMinutes() {
        val answers = mutableMapOf(Ps4.address to Ps4)
        val viewModel = woken(FakeRemotePlayRepository(Result.success(listOf(Ps4)), answers))
        dispatcher.scheduler.advanceTimeBy(3_000)
        viewModel.left()
        dispatcher.scheduler.advanceTimeBy(107_000)
        val play = viewModel.whenUp(Ps4.id)!!
        dispatcher.scheduler.advanceTimeBy(40_000)
        assertTrue(play.isActive)
        answers[Ps4.address] = Ps4.copy(state = ConsoleState.Ready)
        dispatcher.scheduler.advanceTimeBy(10_100)
        assertFalse(play.isActive)
        assertEquals(ConsoleState.Ready, runBlocking { play.await() }!!.state)
    }

    // Unlocked in rest mode: its enabler's FTP server is up some time after it says it is ready.
    @Test
    fun aWokenConsoleWhoseEnablerIsLateIsSeenToBeUnlocked() {
        val hen = Unlock.Hen("GoldHEN", "2.4b18")
        for (early in listOf(Unlock.RemotePlayOnly, hen.copy(ftpSilent = true))) for (played in listOf(0, 60, 600)) {
            val answers = mutableMapOf<String, Console>()
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)), answers).apply { unlocks[Ps4.id] = early }
            val viewModel = woken(repository)
            fun pass(seconds: Int) = dispatcher.scheduler.advanceTimeBy(seconds * 1_000L)
            pass(14)
            answers[Ps4.address] = Ps4.copy(state = ConsoleState.Ready)
            repository.discovered = Result.success(answers.values.toList())
            pass(4)
            assertEquals(listOf(Ps4.id), repository.unlockCalls)
            // Only that it is unlocked is said at once: it may still come, and its FTP server too.
            assertEquals("$early, $played", early as? Unlock.Hen, viewModel.state.value.unlocks[Ps4.id])
            repository.unlocks[Ps4.id] = hen
            if (played > 0) {
                viewModel.sessionChanged(SessionState.Streaming(Ps4))
                pass(played)
                assertEquals("$early, $played", 1, repository.unlockCalls.size) // not while it streams
                viewModel.sessionChanged(SessionState.Disconnected(Ps4, EndReason.UserStopped))
            } else pass(121)
            assertEquals("$early, $played", hen, viewModel.state.value.unlocks[Ps4.id])
            pass(600)
            assertEquals("$early, $played", 2, repository.unlockCalls.size)
        }
    }

    // Its card is left alone: nothing else asks before the enabler's two minutes are over.
    @Test
    fun aWokenConsolesStoreIsThereSoonAfterItsFtpServerIs() {
        val hen = Unlock.Hen("GoldHEN", "2.4b18")
        for ((ftp, seen) in listOf(10 to 21, 50 to 61, 100 to 121)) {
            val answers = mutableMapOf<String, Console>()
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)), answers).apply { unlocks[Ps4.id] = Unlock.RemotePlayOnly }
            val viewModel = woken(repository)
            answers[Ps4.address] = Ps4.copy(state = ConsoleState.Ready)
            repository.discovered = Result.success(answers.values.toList())
            dispatcher.scheduler.advanceTimeBy(5_001)
            dispatcher.scheduler.advanceTimeBy(ftp * 1_000L)
            assertNull("$ftp", viewModel.state.value.unlocks[Ps4.id])
            repository.unlocks[Ps4.id] = hen
            dispatcher.scheduler.advanceTimeBy((seen - ftp) * 1_000L)
            assertEquals("$ftp", hen, viewModel.state.value.unlocks[Ps4.id])
        }
    }

    // A PS5 whose package installer answers first; then one look finds neither in time.
    @Test
    fun aLookThatNobodyAnswersDoesNotTakeTheUnlockOfAConsoleJustWoken() {
        val hen = Unlock.Hen("etaHEN", null, 1337, PackageInstaller.EtahenDpi2)
        for (glance in listOf<ConsolesViewModel.() -> Unit>({ lookAgain(Ps5.id) }, { openStore(Ps5) { } })) {
            val answers = mutableMapOf<String, Console>()
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5.copy(state = ConsoleState.Standby))), answers).apply { unlocks[Ps5.id] = hen.copy(ftpSilent = true) }
            val viewModel = viewModel(repository).apply { openConsole(Ps5.id); wake() }
            answers[Ps5.address] = Ps5
            repository.discovered = Result.success(listOf(Ps5))
            dispatcher.scheduler.advanceTimeBy(10_000)
            assertEquals(hen.copy(ftpSilent = true), viewModel.state.value.unlocks[Ps5.id])
            repository.unlocks[Ps5.id] = Unlock.RemotePlayOnly
            glance(viewModel)
            assertEquals(2, repository.unlockCalls.size)
            assertEquals(hen.copy(ftpSilent = true), viewModel.state.value.unlocks[Ps5.id])
            repository.unlocks[Ps5.id] = hen
            dispatcher.scheduler.advanceTimeBy(121_000)
            assertEquals(hen, viewModel.state.value.unlocks[Ps5.id])
        }
    }

    @Test
    fun aWokenConsoleSentToRestBeforeItsEnablersTimeIsOverIsSeenAsleep() {
        val hen = Unlock.Hen("GoldHEN", "2.4b18")
        for (unlock in listOf(Unlock.RemotePlayOnly, hen, hen.copy(ftpSilent = true))) {
            val answers = mutableMapOf(Ps4.address to Ps4)
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)), answers).apply { unlocks[Ps4.id] = unlock }
            val viewModel = woken(repository)
            fun now(state: ConsoleState) {
                answers[Ps4.address] = Ps4.copy(state = state)
                repository.discovered = Result.success(answers.values.toList())
            }
            now(ConsoleState.Ready)
            dispatcher.scheduler.advanceTimeBy(30_000)
            assertEquals(ConsoleState.Ready, viewModel.state.value.consoles.single().state)
            now(ConsoleState.Standby)
            dispatcher.scheduler.advanceTimeBy(121_000)
            assertEquals("$unlock", ConsoleState.Standby, viewModel.state.value.consoles.single().state)
            assertNull("$unlock", viewModel.state.value.unlocks[Ps4.id])
            assertEquals("$unlock", if (unlock == hen) 1 else 2, repository.unlockCalls.size) // not asked while it sleeps
        }
    }

    // Its card would go on offering a Store that no longer answers.
    @Test
    fun aWokenConsoleSeenUnlockedThatThenLosesItSaysSoAtOnce() {
        val answers = mutableMapOf<String, Console>()
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)), answers).apply { unlocks[Ps4.id] = Unlock.Hen("GoldHEN", "2.4b18") }
        val viewModel = woken(repository)
        answers[Ps4.address] = Ps4.copy(state = ConsoleState.Ready)
        dispatcher.scheduler.advanceTimeBy(5_001)
        for (now in listOf(repository.unlocks[Ps4.id], Unlock.RemotePlayOnly)) {
            repository.unlocks[Ps4.id] = now!!
            viewModel.lookAgain(Ps4.id)
            assertEquals(now, viewModel.state.value.unlocks[Ps4.id])
        }
    }

    @Test
    fun aWokenConsoleThatIsNotUnlockedSaysSoOnceItsEnablerHadItsTime() {
        val answers = mutableMapOf<String, Console>()
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)), answers).apply { unlocks[Ps4.id] = Unlock.RemotePlayOnly }
        val viewModel = woken(repository)
        dispatcher.scheduler.advanceTimeBy(1_000)
        answers[Ps4.address] = Ps4.copy(state = ConsoleState.Ready)
        repository.discovered = Result.success(answers.values.toList())
        dispatcher.scheduler.advanceTimeBy(125_000)
        assertEquals(Unlock.RemotePlayOnly, viewModel.state.value.unlocks[Ps4.id])
        dispatcher.scheduler.advanceTimeBy(600_000)
        assertEquals(4, repository.unlockCalls.size)
    }

    // The network lost, nobody there, or only another console: it says nothing itself.
    @Test
    fun aConsoleThatNoLongerAnswersAtAllCanBeWokenAgain() {
        for (nothing in listOf(Result.success(emptyList()), Result.success(listOf(Ps5)), Result.failure<List<Console>>(IllegalStateException("no network")))) {
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)))
            val viewModel = woken(repository)
            repository.discovered = nothing
            viewModel.lookQuietly()
            dispatcher.scheduler.advanceTimeBy(60_000)
            assertTrue("$nothing", viewModel.state.value.selected!!.wakeSent)
            dispatcher.scheduler.advanceTimeBy(600_000)
            assertFalse("$nothing", viewModel.state.value.selected!!.wakeSent)
        }
    }

    @Test
    fun anotherConsolePlayedOrWokenLeavesTheWaitForTheFirst() {
        val others = listOf<ConsolesViewModel.() -> Unit>(
            { sessionChanged(SessionState.Streaming(Ps5)) },
            { sessionChanged(SessionState.Disconnected(Ps5, EndReason.RestMode)) },
            { wake() },
        )
        for ((i, other) in others.withIndex()) {
            val asleep = Ps5.copy(state = ConsoleState.Standby)
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4, asleep)))
            val viewModel = woken(repository)
            dispatcher.scheduler.advanceTimeBy(60_000)
            viewModel.openConsole(Ps5.id)
            viewModel.other()
            dispatcher.scheduler.advanceTimeBy(30_000)
            repository.discovered = Result.success(listOf(Ps4.copy(state = ConsoleState.Ready), asleep))
            dispatcher.scheduler.advanceTimeBy(31_000)
            assertEquals("$i", ConsoleState.Ready, viewModel.state.value.consoles.first { it.id == Ps4.id }.state)
            assertEquals("$i", i == 2, viewModel.state.value.selected!!.wakeSent) // the second has its own wait
        }
    }

    @Test
    fun aConsoleJustWokenKeepsItsWakeWhenTheFocusPassesOverAnother() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4, Ps5)))
        val viewModel = woken(repository)
        fun wakeSent(): Boolean {
            viewModel.openConsole(Ps5.id)
            assertFalse(viewModel.state.value.selected!!.wakeSent)
            viewModel.openConsole(Ps4.id)
            return viewModel.state.value.selected!!.wakeSent
        }
        assertTrue(wakeSent())
        dispatcher.scheduler.advanceTimeBy(121_000)
        assertFalse(wakeSent()) // it never woke

        // Awake meanwhile, and asleep again: the wake was for the first time.
        viewModel.wake()
        for (state in listOf(ConsoleState.Ready, ConsoleState.Standby)) {
            viewModel.openConsole(Ps5.id)
            repository.discovered = Result.success(listOf(Ps4.copy(state = state), Ps5))
            viewModel.lookQuietly()
            assertFalse("$state", wakeSent())
        }
    }

    // Regression: seen again within the two minutes, its card said it was waking beside the button that registers this TV.
    @Test
    fun aConsoleForgottenWhileItWakesIsNoLongerSaidToBeWaking() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4, Ps5)))
        val viewModel = woken(repository)
        viewModel.askForget()
        viewModel.forget()
        viewModel.openConsole(Ps5.id)
        viewModel.openConsole(Ps4.id)
        assertFalse(viewModel.state.value.isRegistered(Ps4.id))
        assertFalse(viewModel.state.value.selected!!.wakeSent)
        // It is still starting: what it is by then is looked at all the same.
        repository.discovered = Result.success(listOf(Ps4.copy(state = ConsoleState.Ready), Ps5))
        dispatcher.scheduler.advanceTimeBy(121_000)
        assertEquals(ConsoleState.Ready, viewModel.state.value.consoles.first { it.id == Ps4.id }.state)
    }

    @Test
    fun aConsoleJustWokenIsNotForgottenAndKeepsItsWake() {
        val viewModel = woken(FakeRemotePlayRepository(Result.success(listOf(Ps4))))
        viewModel.askForget()
        viewModel.cancelForget()
        assertTrue(viewModel.state.value.selected!!.wakeSent)
        viewModel.askForget()
        dispatcher.scheduler.advanceTimeBy(121_000) // it never woke, with the question open
        viewModel.cancelForget()
        assertFalse(viewModel.state.value.selected!!.wakeSent)
    }

    @Test
    fun aSecondWakeHasItsOwnTwoMinutes() {
        val viewModel = woken(FakeRemotePlayRepository(Result.success(listOf(Ps4))))
        dispatcher.scheduler.advanceTimeBy(90_000)
        viewModel.wake()
        dispatcher.scheduler.advanceTimeBy(60_000) // 150 s after the first
        viewModel.lookQuietly()
        assertTrue(viewModel.state.value.selected!!.wakeSent)
        dispatcher.scheduler.advanceTimeBy(61_000)
        assertFalse(viewModel.state.value.selected!!.wakeSent)
    }

    @Test
    fun aConsoleAddedByAddressWhileItStartsKeepsItsWake() {
        val viewModel = woken(FakeRemotePlayRepository(Result.success(listOf(Ps4)), answers = mapOf(Ps4.address to Ps4)))
        viewModel.openAddForm()
        viewModel.submitAddress(Ps4.address)
        assertNull(viewModel.state.value.addForm)
        assertTrue(viewModel.state.value.selected!!.wakeSent)
    }

    // The card then says Ready: that it "can take a few seconds to start" is no longer true.
    @Test
    fun aConsoleFoundAwakeIsNoLongerSaidToBeStarting() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)))
        val viewModel = woken(repository)
        repository.discovered = Result.success(listOf(Ps4.copy(state = ConsoleState.Ready)))
        viewModel.lookQuietly()
        assertFalse(viewModel.state.value.selected!!.wakeSent)
    }

    @Test
    fun aConsoleWokenAndPlayedIsLookedForWhenTheSessionEnds() {
        for (end in listOf(SessionState.Disconnected(Ps4, EndReason.UserStopped), SessionState.Failed(Ps4, SessionError.InUse))) {
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)))
            val viewModel = woken(repository)
            viewModel.sessionChanged(SessionState.Streaming(Ps4))
            repository.discovered = Result.success(listOf(Ps4.copy(state = ConsoleState.Ready)))
            viewModel.sessionChanged(end)
            assertFalse("$end", viewModel.state.value.selected!!.wakeSent)
            assertEquals("$end", ConsoleState.Ready, viewModel.state.value.consoles.single().state)
            assertEquals(2, repository.discoverCalls)

            viewModel.sessionChanged(SessionState.Streaming(Ps4))
            viewModel.sessionChanged(end)
            assertEquals("$end", 2, repository.discoverCalls) // its card has nothing to settle
        }
    }

    @Test
    fun aConsoleWokenBeforeAndAsleepAgainCanBeWokenAgain() {
        for (up in listOf(SessionState.Streaming(Ps4), SessionState.Disconnected(Ps4, EndReason.RestMode), SessionState.Disconnected(Ps4, EndReason.ConsoleShutDown))) {
            val viewModel = woken(FakeRemotePlayRepository(Result.success(listOf(Ps4))))
            viewModel.sessionChanged(SessionState.Connecting(Ps4))
            viewModel.sessionChanged(up)
            viewModel.lookQuietly()
            assertFalse("$up", viewModel.state.value.selected!!.wakeSent)
        }
    }

    // Playing: nothing to look for.
    @Test
    fun aSessionEndsTheWaitForTheWake() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)))
        val viewModel = woken(repository)
        viewModel.sessionChanged(SessionState.Streaming(Ps4))
        dispatcher.scheduler.advanceTimeBy(600_000)
        assertEquals(1, repository.discoverCalls)
    }

    // Added by its address, where no search reaches it: nothing else would say that it is on.
    @Test
    fun aConsoleThatStreamedIsOnAlsoWhenNoSearchFindsIt() {
        val answers = mutableMapOf(Ps4.address to Ps4)
        val repository = FakeRemotePlayRepository(answers = answers)
        val viewModel = viewModel(repository)
        viewModel.openAddForm()
        viewModel.submitAddress(Ps4.address)
        answers.clear()
        viewModel.openConsole(Ps4.id)
        viewModel.wake()
        viewModel.sessionChanged(SessionState.Streaming(Ps4))
        viewModel.sessionChanged(SessionState.Disconnected(Ps4, EndReason.UserStopped))
        assertEquals(ConsoleState.Ready, viewModel.state.value.consoles.single().state)

        // Sent to rest, it is asleep when a search says so.
        repository.discovered = Result.success(listOf(Ps4))
        viewModel.sessionChanged(SessionState.Streaming(Ps4))
        viewModel.sessionChanged(SessionState.Disconnected(Ps4, EndReason.RestMode))
        dispatcher.scheduler.advanceTimeBy(60_000)
        assertEquals(ConsoleState.Standby, viewModel.state.value.consoles.single().state)
    }

    private val everyEnd = EndReason.entries.map { SessionState.Disconnected(Ps5, it) } +
        listOf(SessionError.Unreachable, SessionError.ConnectTimeout, SessionError.ConnectionLost).map { SessionState.Failed(Ps5, it) }

    /** Added by its address ([answers]), no search finds it; played, and then [end], from when it answers as [after] (null: not at all). */
    private fun farConsolePlayed(answers: MutableMap<String, Console>, end: SessionState, after: ConsoleState?) = viewModel(FakeRemotePlayRepository(answers = answers).apply { registered += Ps5.id }).apply {
        answers[Ps5.address] = Ps5
        openAddForm()
        submitAddress(Ps5.address)
        openConsole(Ps5.id)
        sessionChanged(SessionState.Streaming(Ps5))
        if (after == null) answers.clear() else answers[Ps5.address] = Ps5.copy(state = after)
        sessionChanged(end)
    }

    // Regression: it said Play for ever once it slept, with no way to wake it from its card.
    @Test
    fun aConsoleNoSearchFindsIsAskedAtItsAddressHoweverItsSessionEnded() {
        for (end in everyEnd) for (after in listOf(ConsoleState.Standby, ConsoleState.Ready)) {
            val answers = mutableMapOf<String, Console>()
            val viewModel = farConsolePlayed(answers, end, after)
            fun state() = viewModel.state.value.consoles.single().state
            viewModel.lookQuietly() // the app back in front, the TV on again
            dispatcher.scheduler.advanceTimeBy(60_000)
            assertEquals("$end", after, state())

            // Woken by hand, or asleep on its own.
            val later = if (after == ConsoleState.Ready) ConsoleState.Standby else ConsoleState.Ready
            answers[Ps5.address] = Ps5.copy(state = later)
            viewModel.lookQuietly()
            assertEquals("$end", later, state())
        }
    }

    // With nobody to say how it is: asleep when it said that it went to sleep, not known when it was lost.
    @Test
    fun aConsoleThatAnswersNothingIsTakenForWhatItsSessionSaid() {
        for (end in everyEnd) {
            val viewModel = farConsolePlayed(mutableMapOf(), end, after = null)
            fun state() = viewModel.state.value.consoles.single().state
            dispatcher.scheduler.advanceTimeBy(60_000)
            val expected = when {
                end is SessionState.Failed -> ConsoleState.Unknown
                (end as SessionState.Disconnected).reason in setOf(EndReason.RestMode, EndReason.ConsoleShutDown) -> ConsoleState.Standby
                else -> ConsoleState.Ready
            }
            assertEquals("$end", expected, state())
            viewModel.lookQuietly()
            viewModel.searchAgain()
            assertEquals("$end", expected, state())

            // Played again: what the last session said is over.
            viewModel.sessionChanged(SessionState.Streaming(Ps5))
            viewModel.sessionChanged(SessionState.Disconnected(Ps5, EndReason.UserStopped))
            viewModel.lookQuietly()
            assertEquals("$end", ConsoleState.Ready, state())
        }
    }

    // Woken by hand and played before the look that its rest asked for.
    @Test
    fun aConsolePlayedAgainRightAfterItsRestIsOn() {
        val viewModel = farConsolePlayed(mutableMapOf(), SessionState.Disconnected(Ps5, EndReason.RestMode), after = null)
        dispatcher.scheduler.advanceTimeBy(5_000)
        viewModel.sessionChanged(SessionState.Streaming(Ps5))
        dispatcher.scheduler.advanceTimeBy(60_000)
        assertEquals(ConsoleState.Ready, viewModel.state.value.consoles.single().state)
    }

    // The silence after a lost stream takes what was known of its unlock with it, and no search is made when it is left.
    @Test
    fun theStoreIsBackOnceTheConsoleIsPlayedAgainAfterItsStreamWasLost() {
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { registered += Ps5.id; unlocks[Ps5.id] = Unlock.Hen("etaHEN", null) }
        val viewModel = viewModel(repository)
        viewModel.sessionChanged(SessionState.Streaming(Ps5))
        repository.discovered = Result.success(emptyList())
        viewModel.sessionChanged(SessionState.Failed(Ps5, SessionError.ConnectionLost))
        dispatcher.scheduler.advanceTimeBy(60_000)
        assertEquals(emptyMap<String, Unlock>(), viewModel.state.value.unlocks)
        repeat(2) {
            viewModel.sessionChanged(SessionState.Streaming(Ps5))
            viewModel.sessionChanged(SessionState.Disconnected(Ps5, EndReason.UserStopped))
            assertEquals(setOf(Ps5.id), viewModel.state.value.unlocks.keys)
        }
        assertEquals(2, repository.unlockCalls.size) // known again: not asked each time it is left
    }

    // Its session of before the network fell may still hold the console.
    @Test
    fun theStoreIsBackHoweverTheNextStreamEndsWithTheConsoleOn() {
        for (error in SessionError.entries) {
            val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5))).apply { registered += Ps5.id; unlocks[Ps5.id] = Unlock.Hen("etaHEN", null) }
            val viewModel = viewModel(repository)
            viewModel.sessionChanged(SessionState.Streaming(Ps5))
            repository.discovered = Result.success(emptyList())
            viewModel.sessionChanged(SessionState.Failed(Ps5, SessionError.ConnectionLost))
            dispatcher.scheduler.advanceTimeBy(60_000)
            assertEquals(emptyMap<String, Unlock>(), viewModel.state.value.unlocks)
            repository.discovered = Result.success(listOf(Ps5))
            viewModel.sessionChanged(SessionState.Streaming(Ps5))
            viewModel.sessionChanged(SessionState.Failed(Ps5, error))
            dispatcher.scheduler.advanceTimeBy(200_000)
            assertEquals("$error", setOf(Ps5.id), viewModel.state.value.unlocks.keys)
        }
    }

    @Test
    fun loadingUntilTheFirstDiscoveryAnswersNotOnALaterSearch() {
        val repository = FakeRemotePlayRepository(Result.success(emptyList())).apply { discoveryGate = CompletableDeferred() }
        val viewModel = viewModel(repository)
        assertTrue(viewModel.state.value.loading) // the stored registrations answered, discovery not yet
        assertFalse(viewModel.state.value.heroLoading) // the hero's text does not wait for discovery

        repository.discoveryGate!!.complete(Unit)
        assertFalse(viewModel.state.value.loading)
        repository.discoveryGate = CompletableDeferred()
        viewModel.searchAgain()
        assertTrue(viewModel.state.value.isSearching)
        assertFalse(viewModel.state.value.loading)
    }

    @Test
    fun discoveryFailureIsATypedErrorAndSearchAgainClearsIt() {
        val repository = FakeRemotePlayRepository(Result.failure(IllegalStateException("no network")))
        val viewModel = viewModel(repository)
        assertEquals(ConsolesError.DiscoveryFailed, viewModel.state.value.searchError)

        repository.discovered = Result.success(listOf(Ps5))
        viewModel.searchAgain()
        assertNull(viewModel.state.value.searchError)
        assertEquals(listOf(Ps5), viewModel.state.value.consoles)
    }

    @Test
    fun invalidAddressIsRejectedWithoutCallingTheRepository() {
        val repository = FakeRemotePlayRepository()
        val viewModel = viewModel(repository)
        viewModel.openAddForm()
        for (input in listOf("", "   ", "192.0.2.300", "192.0.2", "1.2.3.4.5", "my console", "-ps5.local", "ps5..local", "ps5_living")) {
            viewModel.submitAddress(input)
            assertEquals(input, ConsolesError.InvalidAddress, viewModel.state.value.addForm?.error)
        }
        assertTrue(repository.addCalls.isEmpty())
    }

    @Test
    fun acceptsIpv4AddressesAndHostnames() {
        for (input in listOf("192.0.2.20", "198.51.100.1", "255.255.255.255", "ps5", "PS5-living.local", "ps5.home.arpa")) {
            assertTrue(input, isValidAddress(input))
        }
    }

    @Test
    fun addFailureKeepsTheFormOpenWithNoAnswer() {
        val repository = FakeRemotePlayRepository()
        val viewModel = viewModel(repository)
        viewModel.openAddForm()
        viewModel.submitAddress(" 192.0.2.40 ")

        assertEquals(listOf("192.0.2.40"), repository.addCalls)
        assertEquals(AddConsoleForm(address = "192.0.2.40", error = ConsolesError.NoAnswer), viewModel.state.value.addForm)
        assertTrue(viewModel.state.value.consoles.isEmpty())
    }

    @Test
    fun consoleFoundByScanAndByAddressAppearsOnce() {
        val woken = Ps5.copy(state = ConsoleState.Standby)
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5, Ps4)), answers = mapOf(Ps5.address to woken))
        val viewModel = viewModel(repository)
        viewModel.openAddForm()
        viewModel.submitAddress(Ps5.address)

        assertNull(viewModel.state.value.addForm)
        assertEquals(listOf(woken, Ps4), viewModel.state.value.consoles)

        viewModel.searchAgain()
        assertEquals(listOf(Ps5, Ps4), viewModel.state.value.consoles)
    }

    @Test
    fun consoleAddedByAddressStaysAfterARescanThatDoesNotSeeIt() {
        val other = Ps4.copy(id = "FFEEDDCCBBAA", address = "192.0.2.57")
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps5)), answers = mapOf(other.address to other))
        val viewModel = viewModel(repository)
        viewModel.openAddForm()
        viewModel.submitAddress(other.address)
        viewModel.searchAgain()

        assertEquals(listOf(Ps5, other), viewModel.state.value.consoles)
    }

    // The banner of the secure storage stays up until it is read again: what ends meanwhile still says why.
    @Test
    fun aFailureIsSaidAlsoWhileTheSecureStorageIsNotAvailable() {
        val on = Ps4.copy(state = ConsoleState.Ready)
        val repository = FakeRemotePlayRepository(Result.success(listOf(on))).apply { registered += on.id }
        val viewModel = viewModel(repository).apply { openConsole(on.id) }
        repository.registrationsFailure = CredentialsUnavailableException(java.io.IOException("made up"))
        viewModel.loadRegistrations()
        viewModel.sessionChanged(SessionState.Connecting(on))
        val failed = SessionState.Failed(on, SessionError.Unreachable)
        viewModel.sessionChanged(failed)
        assertEquals(failed, viewModel.state.value.selected!!.ended)
    }

    @Test
    fun aConsoleThatWokeIsTriedAlsoWhenTheNextSearchMissesIt() {
        val answers = mutableMapOf<String, Console>()
        val repository = FakeRemotePlayRepository(Result.success(listOf(Ps4)), answers).apply { registered += Ps4.id }
        val viewModel = viewModel(repository).apply { openConsole(Ps4.id) }
        viewModel.sessionChanged(SessionState.Failed(Ps4, SessionError.Unreachable))
        viewModel.wake()
        answers[Ps4.address] = Ps4.copy(state = ConsoleState.Ready)
        dispatcher.scheduler.advanceTimeBy(5_001)
        answers.clear()
        repository.discovered = Result.success(emptyList())
        viewModel.lookQuietly()
        dispatcher.scheduler.runCurrent()
        assertEquals(ConsoleState.Unknown, viewModel.state.value.consoles.single().state)
        val play = viewModel.whenUp(Ps4.id)!!
        dispatcher.scheduler.advanceTimeBy(5_001)
        assertEquals(Ps4.id, runBlocking { play.await() }?.id)
    }
}
