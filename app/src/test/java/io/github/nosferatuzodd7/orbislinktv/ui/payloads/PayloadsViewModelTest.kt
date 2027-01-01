package io.github.nosferatuzodd7.orbislinktv.ui.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadTransport
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsState
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PayloadsViewModelTest {
    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    /** A PS4 with GoldHEN's and nexHEN's folders, and one ELF. */
    private val both = object : PayloadTransport {
        override fun list(dir: String, maxBytes: Int) = if (dir == "/data/payloads") listOf(FtpEntry("x.elf", "$dir/x.elf", 5)) else emptyList()
        override fun fetch(path: String, maxBytes: Int) = ByteArray(0)
        override fun store(path: String, bytes: ByteArray) = Unit
        override fun delete(path: String) = Unit
        override fun rename(from: String, to: String) = Unit
    }

    // An ELF never goes to 9090 because of a jailbreak that ran before the console restarted.
    @Test
    fun eachReadingAsksWhichJailbreakAnswersForItsLoaderRules() = runBlocking {
        var answers: String? = "nexHEN"
        val viewModel = PayloadsViewModel(Ps4, { _, _ -> true }, transport = both, hen = { answers })
        suspend fun port() = withTimeout(10_000) { viewModel.state.first { it is PayloadsState.Ready } as PayloadsState.Ready }.items.single().port
        assertEquals(9021, port())
        for ((now, port) in listOf("GoldHEN" to 9090, "nexHEN" to 9021, "GoldHEN" to 9090, null to 9021)) { // with no answer, the folders: nexHEN's strict rules
            answers = now
            viewModel.refresh()
            assertEquals(now, port, port())
        }
    }
}
