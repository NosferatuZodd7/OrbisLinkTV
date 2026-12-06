package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RemotePlayRepository
import kotlinx.coroutines.CompletableDeferred
import java.io.IOException

val Ps5 = Console("A1B2C3D4E5F6", "Living room PS5", "192.168.1.20", ConsoleState.Ready, isPs5 = true, systemVersion = "09000000")
val Ps4 = Console("0A1B2C3D4E5F", "Bedroom PS4", "192.168.1.31", ConsoleState.Standby, isPs5 = false, systemVersion = "08000000")

/** Discovery returns [discovered]; adding answers only the addresses in [answers]. */
class FakeRemotePlayRepository(
    var discovered: Result<List<Console>> = Result.success(emptyList()),
    private val answers: Map<String, Console> = emptyMap(),
) : RemotePlayRepository {
    /** While set and not completed, discovery waits: the screen stays in its searching state. */
    var discoveryGate: CompletableDeferred<Unit>? = null
    var discoverCalls = 0
    val addCalls = mutableListOf<String>()

    override suspend fun discoverConsoles(): Result<List<Console>> {
        discoverCalls++
        discoveryGate?.await()
        return discovered
    }

    override suspend fun addConsole(address: String): Result<Console> {
        addCalls += address
        return answers[address]?.let { Result.success(it) } ?: Result.failure(IOException("No answer from $address"))
    }
}
