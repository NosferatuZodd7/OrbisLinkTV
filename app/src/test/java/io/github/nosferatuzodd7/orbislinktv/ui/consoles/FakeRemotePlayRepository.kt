package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Registration
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import kotlinx.coroutines.CompletableDeferred
import java.io.IOException

val Ps5 = Console("A1B2C3D4E5F6", "Living room PS5", "192.0.2.20", ConsoleState.Ready, isPs5 = true, systemVersion = "09000000")
val Ps4 = Console("0A1B2C3D4E5F", "Bedroom PS4", "192.0.2.31", ConsoleState.Standby, isPs5 = false, systemVersion = "08000000")

/**
 * Discovery returns [discovered]; adding answers only the addresses in [answers]. Registration succeeds unless
 * [registerFailure] is set, and is remembered in [registered]; each other call fails with its own failure field.
 */
class FakeRemotePlayRepository(
    var discovered: Result<List<Console>> = Result.success(emptyList()),
    private val answers: Map<String, Console> = emptyMap(),
) : RemotePlayRepository {
    /** While set and not completed, discovery waits: the screen stays in its searching state. */
    var discoveryGate: CompletableDeferred<Unit>? = null
    var discoverCalls = 0
    val addCalls = mutableListOf<String>()
    /** When set, adding waits for it. */
    var addGate: CompletableDeferred<Unit>? = null

    override suspend fun discoverConsoles(): Result<List<Console>> {
        discoverCalls++
        discoveryGate?.await()
        return discovered
    }

    override suspend fun addConsole(address: String): Result<Console> {
        addCalls += address
        addGate?.await()
        return answers[address]?.let { Result.success(it) } ?: Result.failure(IOException("No answer from $address"))
    }

    /** The consoles whose address another one has now. */
    val moved = mutableSetOf<String>()

    /** While set and not completed, nobody has said yet who has the address. */
    var stillGate: CompletableDeferred<Unit>? = null

    override suspend fun isStill(console: Console, sure: Boolean): Boolean {
        stillGate?.await()
        return console.id !in moved
    }

    /** Console ids this fake is registered on. */
    val registered = mutableSetOf<String>()
    var registrationsFailure: Throwable? = null
    var registerFailure: Throwable? = null
    var wakeFailure: Throwable? = null
    var forgetAllFailure: Throwable? = null
    /** (console id, PIN, account ID) of each registration asked for. */
    val registerCalls = mutableListOf<Triple<String, String, String>>()
    val wakeCalls = mutableListOf<String>()
    /** The address of each of [wakeCalls]. */
    val wokenAt = mutableListOf<String>()
    var forgetAllCalls = 0
    /** While one is set for a console and not completed, its registration, wake-up or removal waits. */
    val callGates = mutableMapOf<String, CompletableDeferred<Unit>>()

    override suspend fun registrations(): Result<List<Registration>> =
        registrationsFailure?.let { Result.failure(it) } ?: Result.success(registered.map(::registration))

    override suspend fun registerConsole(console: Console, pin: String, accountId: String): Result<Registration> {
        registerCalls += Triple(console.id, pin, accountId)
        callGates[console.id]?.await()
        registerFailure?.let { return Result.failure(it) }
        registered += console.id
        return Result.success(registration(console.id))
    }

    override suspend fun forgetConsole(consoleId: String): Result<Unit> {
        callGates[consoleId]?.await()
        // Like ChiakiRemotePlayRepository: host IDs are matched without case.
        registered.removeAll { it.equals(consoleId, ignoreCase = true) }
        return Result.success(Unit)
    }

    override suspend fun forgetAllRegistrations(): Result<Unit> {
        forgetAllCalls++
        forgetAllFailure?.let { return Result.failure(it) }
        registered.clear()
        registrationsFailure = null
        return Result.success(Unit)
    }

    override suspend fun wakeConsole(console: Console): Result<Unit> {
        wakeCalls += console.id
        wokenAt += console.address
        callGates[console.id]?.await()
        return wakeFailure?.let { Result.failure(it) } ?: Result.success(Unit)
    }

    /** What [unlock] answers per console id; a console not here fails (the probe could not tell). */
    val unlocks = mutableMapOf<String, Unlock>()
    val unlockCalls = mutableListOf<String>()

    /** When set, a probe waits for it. */
    var unlockGate: CompletableDeferred<Unit>? = null
    private var probing = false
    /** Whether a probe began before the last one ended. */
    var probesOverlapped = false

    override suspend fun unlock(console: Console): Result<Unlock> {
        if (probing) probesOverlapped = true
        unlockCalls += console.id
        probing = true
        unlockGate?.await()
        probing = false
        return unlocks[console.id]?.let { Result.success(it) } ?: Result.failure(IOException("not probed"))
    }

    /** What [gameIcon] answers per title id; one not here fails. */
    val icons = mutableMapOf<String, ByteArray>()
    val iconCalls = mutableListOf<String>()

    override suspend fun gameIcon(console: Console, titleId: String): Result<ByteArray> {
        iconCalls += titleId
        return icons[titleId]?.let { Result.success(it) } ?: Result.failure(IOException("no icon"))
    }

    private fun registration(consoleId: String) = Registration(consoleId, "OrbisLink TV", "AQIDBAUGBwg=", isPs5 = true)
}
