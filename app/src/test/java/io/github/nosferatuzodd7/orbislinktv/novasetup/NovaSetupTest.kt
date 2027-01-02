// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.novasetup

import io.github.nosferatuzodd7.orbislinktv.nova.DeviceCredential
import io.github.nosferatuzodd7.orbislinktv.nova.NovaCredentialStore
import io.github.nosferatuzodd7.orbislinktv.nova.NovaCrypto
import io.github.nosferatuzodd7.orbislinktv.nova.NovaErrorCode
import io.github.nosferatuzodd7.orbislinktv.nova.NovaException
import io.github.nosferatuzodd7.orbislinktv.nova.NovaTransport
import io.github.nosferatuzodd7.orbislinktv.nova.OkHttpTransport
import io.github.nosferatuzodd7.orbislinktv.nova.Scope
import io.github.nosferatuzodd7.orbislinktv.novaEnabled
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetupFailure.*
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfig
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaSetting
import io.github.nosferatuzodd7.orbislinktv.store.FakeConsole
import io.github.nosferatuzodd7.orbislinktv.ui.nova.FakeNovaStore
import io.github.nosferatuzodd7.orbislinktv.ui.nova.FakeNovaTransport
import io.github.nosferatuzodd7.orbislinktv.ui.nova.TEST_SECRET
import io.github.nosferatuzodd7.orbislinktv.ui.nova.error
import io.github.nosferatuzodd7.orbislinktv.ui.nova.happyPath
import io.github.nosferatuzodd7.orbislinktv.ui.nova.success
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

/** A jailbreak's ELF loader on a real port: takes a payload whole, and [onPayload] is what running it does. */
class FakeLoaderPort(private val size: Int, private val slowMs: Long = 0, private val onPayload: (print: (String) -> Unit) -> Unit) : AutoCloseable {
    private val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
    private val open = CopyOnWriteArrayList<Socket>()
    val port get() = server.localPort
    val received = CopyOnWriteArrayList<ByteArray>()

    init {
        thread(isDaemon = true) {
            while (true) {
                val socket = try { server.accept() } catch (_: IOException) { break }
                open += socket
                Thread.sleep(slowMs)
                received += socket.getInputStream().readNBytes(size)
                onPayload { line -> socket.getOutputStream().write("$line\n".toByteArray()) }
            }
        }
    }

    override fun close() { server.close(); open.forEach(Socket::close) }
}

/** Connect, Reconnect and turning functions on, against a made-up GitHub, FTP server, loader port and Bridge. */
@RunWith(RobolectricTestRunner::class) // org.json
class NovaSetupTest {
    @get:Rule val temp = TemporaryFolder()

    private val ps5 = Console("A1B2C3D4E5F6", "Quarto PS5", "127.0.0.1", ConsoleState.Ready, isPs5 = true, systemVersion = "09000000")
    private val path = NovaConfig.PATH
    private val before = """{"schema_version":2,"bridge":{"lan_enabled":false,"port":7710},"mine":1}"""
    private val code = "482913"

    private val hen = FakeNovaHen().apply { publish("0.1.0", 1) }
    private val disk = FakeConsole().file(path, before)
    private val store = FakeNovaStore()
    private val silence = IOException("connection refused")

    /** One console has one NOVA, whoever asks: every app's connection goes to this one. */
    private val bridge = FakeNovaTransport().apply { down = silence; version = "0.1.0" }
    private var print: (String) -> Unit = {}

    /** What the payload does once it runs; a NOVA answers, unless a test says otherwise. */
    private var runs: () -> Unit = { bridge.down = null }
    private val loader = FakeLoaderPort(PS5_ELF.size) { print = it; runs() }
    private val scope = CoroutineScope(SupervisorJob())

    @Before fun setUp() {
        withNova()
        bridge.route = { method, id ->
            if (method == "auth.pair.begin") print("NOVA pairing code for '$NOVA_CLIENT_NAME': $code")
            happyPath(method, id)
        }
    }

    @After fun tearDown() { withoutNova(); scope.cancel(); loader.close() }

    /** What a job teaches the console's button, with no page open: that a NOVA runs there. */
    @Volatile private var known = false

    private fun setup(store: NovaCredentialStore = this.store, dir: File = temp.root, port: Int = loader.port, codeWaitMs: Long = 5_000, sendingMs: Long = 20_000, bridgeWaitMs: Long = 1_000, console: FakeConsole = disk, isStill: (sure: Boolean) -> Boolean = { true }, listens: (Console) -> Boolean? = { false }, transport: () -> NovaTransport = { bridge }) = NovaSetup(
        NovaReleases(dir, hen.web.downloader), store, scope, "0a1b2c3d", transport = { transport() }, isStill = { _, sure -> isStill(sure) }, files = { listOf(console) }, listens = listens,
        io = Dispatchers.IO, loaderPort = port, probeMs = 1_000, sendingMs = sendingMs, bridgeWaitMs = bridgeWaitMs, codeWaitMs = codeWaitMs, settle = {}, seen = { _, runs -> known = runs },
    )

    private fun NovaSetup.ended(start: NovaSetup.() -> Boolean): NovaJob.Ended = runBlocking {
        assertTrue(start())
        withTimeout(20_000) { job.first { it is NovaJob.Ended } as NovaJob.Ended }
    }

    private fun NovaSetup.connects(turnOn: Set<NovaSetting> = emptySet(), notices: Boolean = false, console: Console = ps5) = ended { connect(console, lanAccepted = true, turnOn, notices) }
    private fun NovaSetup.reconnects(turnOn: Set<NovaSetting> = emptySet(), console: Console = ps5) = ended { reconnect(console, lanAccepted = true, turnOn) }
    private fun pairedBefore(vararg scopes: Scope) { store.credential = DeviceCredential("dev-0", "f".repeat(64), scopes.toSet()) }
    private fun config() = JSONObject(disk.files[path]!!.decodeToString())
    private fun nothingTouched() { assertEquals(0, loader.received.size); assertEquals(before, disk.files[path]?.decodeToString()); assertEquals(emptyList<String>(), disk.log) }

    @Test
    fun connectSendsPairsThroughTheLoaderAndKeepsTheFile() {
        val setup = setup()
        val done = setup.connects()
        assertEquals(NovaJob.Ended(wrote = true), done)
        assertArrayEquals(PS5_ELF, loader.received.single())
        assertTrue(config().getJSONObject("bridge").getBoolean("lan_enabled"))
        assertEquals(before, disk.files["$path.orbislink-backup"]!!.decodeToString())
        // The code the loader printed is the one that paired, and only the LAN access was asked for.
        assertEquals(listOf("auth.pair.begin", "auth.pair.complete"), bridge.methods)
        assertEquals(NovaCrypto.pairingProof(code, "p-1", bridge.params[0].getString("client_nonce")), bridge.params[1].getString("proof"))
        assertFalse(bridge.params[0].has("requested_scopes"))
        assertEquals("dev-1", store.credential!!.deviceId)
        assertEquals(1, temp.root.novaFiles().size)
        assertTrue(known)
    }

    // A download is long enough for the router to restart: what came is not for the console that has the address now.
    @Test
    fun aConsoleThatLostItsAddressDuringTheDownloadGetsNothing() {
        val setup = setup(isStill = { temp.root.novaFiles().isEmpty() })
        assertEquals(ConsoleSilent, setup.connects().failure!!.failure)
        assertEquals(1, temp.root.novaFiles().size)
        nothingTouched()
    }

    // A console that does not say who it is may be another one: no settings are written there and NOVA is not sent.
    @Test
    fun aConsoleThatIsSilentWhenAskedWhoItIsGetsNothing() {
        assertEquals(ConsoleSilent, setup(isStill = { sure -> !sure }).connects().failure!!.failure)
        nothingTouched()
        // Silent only after the settings: they were written, and NOVA is not sent.
        assertEquals(ConsoleSilent, setup(isStill = { sure -> !sure || disk.files[path]!!.decodeToString() == before }).connects().failure!!.failure)
        assertEquals(0, loader.received.size)
        // It answers again.
        assertNull(setup().connects().failure)
        assertEquals(1, loader.received.size)
    }

    // The loader's output may still have a code from before, this app's name on it too: another TV's, say.
    @Test
    fun onlyACodeGivenAfterItWasAskedForIsSent() {
        runs = {
            print("NOVA pairing code for '$NOVA_CLIENT_NAME': 111111")
            Thread.sleep(500) // it is read before the console answers
            bridge.down = null
        }
        bridge.route = { method, id ->
            if (method == "auth.pair.begin") thread(isDaemon = true) { Thread.sleep(500); print("NOVA pairing code for '$NOVA_CLIENT_NAME': $code") }
            happyPath(method, id)
        }
        assertNull(setup().connects().failure)
        assertEquals(NovaCrypto.pairingProof(code, "p-1", bridge.params[0].getString("client_nonce")), bridge.params[1].getString("proof"))
    }

    @Test
    fun theCodeAndTheSecretAreInNoLogStateNorNote() {
        ShadowLog.clear()
        val setup = setup()
        val states = CopyOnWriteArrayList<String>()
        scope.launchCollect(setup, states)
        assertNull(setup.connects().failure)
        bridge.down = silence
        store.credential = null
        bridge.route = { method, id -> if (method == "auth.pair.begin") print("NOVA pairing code for '$NOVA_CLIENT_NAME': $code"); if (method == "auth.pair.complete") error(id, "UNAUTHENTICATED") else happyPath(method, id) }
        val failed = setup.connects()
        assertEquals(Pairing, failed.failure!!.failure)
        assertNull(failed.failure.cause)
        val said = ShadowLog.getLogs().map { "${it.msg}${it.throwable?.stackTraceToString()}" } + states + failed.failure.stackTraceToString() + File(temp.root, "nova-releases.json").readText()
        for (secret in listOf(code, TEST_SECRET)) assertTrue(said.none { secret in it })
        // Nor could it be: nothing of this writes to a log.
        val sources = listOf("src/main/java/io/github/nosferatuzodd7/orbislinktv/novasetup", "src/main/java/io/github/nosferatuzodd7/orbislinktv/ui/nova", "../nova/src/main/java")
            .flatMap { File(it).walk().filter { file -> file.extension == "kt" } }
        assertTrue(sources.size > 10)
        for (file in sources) assertFalse(file.name, Regex("""\bLog\.[dveiw]|\bprintln\(|\bprint\(|printStackTrace""").containsMatchIn(file.readText()))
    }

    private fun CoroutineScope.launchCollect(setup: NovaSetup, into: MutableList<String>) {
        val job = setup.job
        thread(isDaemon = true) { runBlocking { try { job.collect { into += it.toString() } } catch (_: Exception) {} } }
    }

    @Test
    fun aCheckThatFailsSendsNothingAndTouchesNothing() {
        fun refused(because: NovaSetupFailure, console: Console = ps5, spoil: () -> Unit = {}) {
            spoil()
            assertEquals(because, setup().connects(console = console).failure!!.failure)
            nothingTouched()
        }
        // No type known: nothing is even asked of GitHub.
        refused(UnknownConsole, ps5.copy(isPs5 = false, systemVersion = ""))
        refused(UnknownConsole, ps5.copy(systemVersion = " "))
        assertEquals(LanNotConfirmed, setup().ended { connect(ps5, lanAccepted = false) }.failure!!.failure)
        nothingTouched()
        assertEquals(emptyList<String>(), hen.web.asked)
        refused(HashMismatch) { hen.web.body(hen.at("v0.1.0-dev.1", "nova-hen-ps5.elf"), PS4_ELF) }
        refused(BadRelease) { hen.manifest("v0.1.0-dev.1").put("name", "another"); hen.sync() }
        refused(AppTooOld) { hen.manifest("v0.1.0-dev.1").put("schema", 2); hen.sync() }
        refused(RateLimited) { hen.web.statuses[NovaReleases.API] = 403 }
        refused(Unreachable) { hen.web.down = true }
        assertNull(store.credential)
    }

    // With no internet, and only then, Connect goes on with the kept file, and says so; never past a file that fails its check.
    @Test
    fun theKeptFileStandsInOnlyWhenGithubCannotBeReached() {
        setup().connects()
        bridge.down = silence
        hen.publish("0.1.0", 2)
        hen.web.body(hen.at("v0.1.0-dev.2", "nova-hen-ps5.elf"), PS4_ELF)
        assertEquals(HashMismatch, setup().connects().failure!!.failure)
        assertEquals(1, loader.received.size)
        hen.web.down = true
        assertEquals("v0.1.0-dev.1", setup().connects().kept)
        assertEquals(2, loader.received.size)
    }

    // The wait for NOVA begins once the file is there: a slow network is not the wrong loader.
    @Test
    fun aFileThatTakesLongToGoIsWaitedFor() {
        val big = PS5_ELF + ByteArray(24 shl 20) // more than the system takes in advance
        hen.publish("0.1.0", 2, ps5 = big)
        FakeLoaderPort(big.size, slowMs = 1_500) { print = it; runs() }.use { slow -> assertNull(setup(port = slow.port).connects().failure) }
    }

    @Test
    fun aNovaThatAnswersIsUsedAndNeverSentASecondOne() {
        bridge.down = null
        assertEquals(StartedElsewhere, setup().connects().failure!!.failure)
        assertTrue(known)
        pairedBefore(Scope.READ_SYSTEM)
        assertNull(setup().connects().failure) // the page logs in
        assertEquals(StillRunning, setup().connects(notices = true).failure!!.failure)
        assertNull(setup().reconnects().failure)
        // One that is full, or that this app does not understand, is there all the same.
        bridge.down = NovaException(NovaErrorCode.TRANSPORT_ERROR, "full", retryAfterMs = 1_000)
        assertEquals(Occupied, setup().connects().failure!!.failure)
        assertEquals(Occupied, setup().reconnects().failure!!.failure)
        nothingTouched()
        assertEquals(emptyList<String>(), hen.web.asked)
        assertEquals("dev-0", store.credential!!.deviceId)
    }

    // Whatever takes the connection may be a NOVA in trouble: nothing is sent beside it.
    @Test
    fun aPortWhereSomethingListensIsNeverTakenForSilence() {
        for (says in listOf("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n", "HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\n\r\n", "", null)) ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { port ->
            val taken = CopyOnWriteArrayList<Socket>()
            thread(isDaemon = true) {
                while (true) {
                    val socket = try { port.accept() } catch (_: IOException) { break }
                    taken += socket
                    if (says != null) runCatching { socket.use { it.getInputStream().read(); it.getOutputStream().write(says.toByteArray()) } } // null: it never says a word
                }
            }
            val setup = setup(listens = { NovaSetup.listensAt(it.address, port.localPort) }) { OkHttpTransport("ws://127.0.0.1:${port.localPort}/nova/v1") }
            assertEquals("$says", Occupied, setup.connects().failure!!.failure)
            taken.forEach(Socket::close)
            nothingTouched()
        }
        assertEquals(false, NovaSetup.listensAt("127.0.0.1", ServerSocket(0).use { it.localPort }))
    }

    // Regression: a port too busy to take a connection was taken for one where nobody listens.
    @Test
    fun aPortThatSaysNothingIsANovaInTroubleOrAConsoleThatIsOff() {
        assertEquals(Occupied, setup(listens = { null }).connects().failure!!.failure)
        nothingTouched()
        disk.gone = true
        assertEquals(JailbreakInactive, setup(listens = { null }).connects().failure!!.failure)
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { port ->
            val waiting = List(8) { Socket() }
            for (socket in waiting) runCatching { socket.connect(port.localSocketAddress, 200) }
            assertNull(NovaSetup.listensAt("127.0.0.1", port.localPort))
            waiting.forEach(Socket::close)
        }
    }

    // A fault nobody thought of, on what a console said, ends the job; the app goes on.
    @Test
    fun anUnexpectedFaultIsAFailureNotACrash() {
        pairedBefore(Scope.READ_SYSTEM)
        val thrown = CopyOnWriteArrayList<Throwable>()
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> thrown += e }
        try {
            disk.refuses = { throw IllegalStateException("a fault") }
            assertEquals(Unexpected, setup().connects().failure!!.failure)
            val settings = setup().ended { turnOn(ps5, setOf(NovaSetting.DiskSpace)) }
            assertEquals(Unexpected, settings.failure!!.failure)
            assertTrue(settings.settingsOnly)
            disk.refuses = { false }
            // The number that used to be one: refused, and left as it is.
            val strange = """{"schema_version":2,"x":[1e999]}"""
            disk.file(path, strange)
            assertEquals(ConfigRefused, setup().connects().failure!!.failure)
            assertEquals(strange, disk.files[path]!!.decodeToString())
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(old)
        }
        assertEquals(emptyList<Throwable>(), thrown)
        assertEquals(0, loader.received.size)
    }

    // Two apps, one console: the other one's NOVA comes up while this app downloads.
    @Test
    fun oneThatComesUpWhileThisAppDownloadsIsNotDoubled() {
        disk.refuses = { bridge.down = null; false } // as this app reads the settings
        assertEquals(StartedElsewhere, setup().connects().failure!!.failure)
        assertEquals(0, loader.received.size)

        // And two at once in this app: one job.
        disk.refuses = { false }
        bridge.down = silence
        val setup = setup()
        assertTrue(setup.connect(ps5, lanAccepted = true))
        assertFalse(setup.connect(ps5, lanAccepted = true))
        assertFalse(setup.reconnect(ps5, true))
        runBlocking { withTimeout(20_000) { setup.job.first { it is NovaJob.Ended } } }
        assertEquals(1, loader.received.size)

        // The second app, on another TV, finds it and pairs by the code on the screen, sending nothing.
        val dir = temp.newFolder()
        assertEquals(StartedElsewhere, setup(FakeNovaStore(), dir).connects().failure!!.failure)
        assertEquals(1, loader.received.size)
    }

    @Test
    fun cancelStopsItOnlyUntilTheConsoleIsTouched() {
        assertEquals(listOf(NovaStage.Checking, NovaStage.Downloading), NovaStage.entries.filter { NovaJob.Running(it).cancellable })
        // In time, while it checks: nothing is downloaded, sent nor changed.
        val asks = AskedStore()
        val setup = setup(asks)
        asks.onLoad = setup::cancel
        val asked = hen.web.asked.size
        assertEquals(Cancelled, setup.connects().failure!!.failure)
        assertEquals(asked, hen.web.asked.size)
        nothingTouched()

        // Too late, once the settings are being read: it goes on to its end.
        val late = setup()
        disk.refuses = { late.cancel(); false }
        assertNull(late.connects().failure)
        assertEquals(1, loader.received.size)
        assertEquals("dev-1", store.credential!!.deviceId)
    }

    /** A pairing store with nothing in it, that keeps nothing. */
    private class AskedStore : NovaCredentialStore {
        var onLoad: () -> Unit = {}
        override fun load(): DeviceCredential? = null.also { onLoad() }
        override fun save(credential: DeviceCredential) = throw IOException("no room")
        override fun clear() = Unit
    }

    @Test
    fun theConsolesOwnFailuresAreToldApart() {
        disk.gone = true
        assertEquals(JailbreakInactive, setup().connects().failure!!.failure)
        disk.gone = false
        disk.file(path, """{"schema_version":1}""")
        assertEquals(ConfigRefused, setup().connects().failure!!.failure)
        disk.file(path, before)
        disk.keeps = 20 // a full disk
        assertEquals(Files, setup().connects().failure!!.failure)
        assertEquals(before, disk.files[path]!!.decodeToString())
        disk.keeps = Int.MAX_VALUE
        assertEquals(0, loader.received.size)

        val closed = ServerSocket(0).use { it.localPort }
        assertEquals(PortClosed, setup(port = closed).connects().failure!!.failure)
        runs = {}
        assertEquals(NotStartedPs5, setup().connects().failure!!.failure)
        assertNull(store.credential)
        runs = { bridge.down = null }
        bridge.version = "0.0.9"
        assertEquals(OldElf, setup().connects().failure!!.failure)
        bridge.version = "0.1.0"
        bridge.down = silence
        assertEquals(NotStored, setup(AskedStore()).connects().failure!!.failure)
    }

    @Test
    fun onAPs4AFileThatDoesNotStartStillPointsAtTheLoader() {
        FakeLoaderPort(PS4_ELF.size) {}.use { ps4 ->
            assertEquals(WrongLoader, setup(port = ps4.port).connects(console = ps5.copy(isPs5 = false)).failure!!.failure)
            assertEquals(1, ps4.received.size)
            pairedBefore()
            disk.gone = true
            assertEquals(LanUnsure, setup(port = ps4.port).reconnects(console = ps5.copy(isPs5 = false)).failure!!.failure)
        }
    }

    // It runs for the console alone, and the one just sent ends by itself: said at once, and nobody waits for it to start.
    @Test
    fun oneThatFindsAnotherRunningSaysSoAtOnce() {
        val line = "NOVA: runtime failed: NOVA is already running with this data directory; end it first"
        runs = { print(line) }
        assertEquals(RunsUnseen, setup(bridgeWaitMs = 60_000).connects().failure!!.failure)
        assertEquals(1, loader.received.size)
        pairedBefore(Scope.READ_SYSTEM)
        disk.gone = true // nor is that its access from the network may be off
        assertEquals(RunsUnseen, setup(bridgeWaitMs = 60_000).reconnects().failure!!.failure)
        // Another app's, sent in the same second and not up yet: it is used.
        runs = { print(line); Thread.sleep(500); bridge.down = null }
        assertNull(setup(bridgeWaitMs = 60_000).reconnects().failure)
    }

    // "It did not start" is not known of a file that did not get there.
    @Test
    fun aLoaderThatStopsTakingNovaIsNotAFirmwareItDoesNotKnow() {
        hen.publish("0.1.0", 2, ps5 = PS5_ELF.copyOf(12 shl 20))
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { silent ->
            assertEquals(PortClosed, setup(port = silent.localPort, sendingMs = 500).connects().failure!!.failure)
        }
    }

    @Test
    fun aCodeThatOnlyAPersonCanReadIsLeftToThem() {
        // On the console's screen: not waited for on the loader's connection.
        bridge.route = { method, id -> if (method == "auth.pair.begin") success(id, """{"pairing_id":"p-1","expires_in_ms":120000,"code_shown_on":"screen"}""") else happyPath(method, id) }
        assertEquals(NoCode, setup(codeWaitMs = 60_000).connects().failure!!.failure)
        // Given for another app's name, or in another shape: not ours.
        bridge.down = silence
        bridge.route = { method, id -> if (method == "auth.pair.begin") print("NOVA pairing code for 'OrbisLink': 111111"); happyPath(method, id) }
        assertEquals(NoCode, setup(codeWaitMs = 300).connects().failure!!.failure)
        assertNull(store.credential)
        assertEquals("123456", NovaSetup.pairingCode("[nova] NOVA pairing code for 'OrbisLink TV': 123456  "))
        for (line in listOf("NOVA pairing code for 'OrbisLink TV': 12345", "NOVA pairing code for 'OrbisLink TV': 1234567", "NOVA pairing code for 'orbislink tv': 123456", "123456", "")) assertNull(line, NovaSetup.pairingCode(line))
    }

    @Test
    fun afterARestartTheKeptFileGoesAgainWithNoCodeNorInternet() {
        assertNull(setup().connects().failure)
        val pairing = store.credential
        bridge.down = silence
        bridge.methods.clear()
        hen.web.down = true
        hen.web.asked.clear()
        val writes = disk.log.size
        assertEquals(NovaJob.Ended(), setup().reconnects())
        assertEquals(2, loader.received.size)
        assertArrayEquals(PS5_ELF, loader.received[1])
        assertEquals(pairing, store.credential)
        assertEquals(emptyList<String>(), bridge.methods) // logging in is the page's
        assertEquals(emptyList<String>(), hen.web.asked)
        assertEquals(writes, disk.log.size)

        // LAN access that a PC's "Remove NOVA" turned off comes back with it: else it would run for the console alone, unseen from here.
        disk.file(path, before)
        bridge.down = silence
        assertTrue(setup().reconnects().wrote)
        assertTrue(config().getJSONObject("bridge").getBoolean("lan_enabled"))
        val sent = loader.received.size
        bridge.down = silence
        assertEquals(LanNotConfirmed, setup().ended { reconnect(ps5, lanAccepted = false) }.failure!!.failure)
        assertEquals(sent, loader.received.size)

        // Functions that wait are turned on with it; with no FTP they go on waiting and NOVA is sent all the same.
        bridge.down = silence
        assertTrue(setup().reconnects(setOf(NovaSetting.DiskSpace)).wrote)
        assertTrue(config().getJSONObject("features").getBoolean("disk_space"))
        bridge.down = silence
        disk.gone = true
        assertFalse(setup().reconnects(setOf(NovaSetting.Notices)).wrote)
        assertEquals(5, loader.received.size)

        // Its access from the network may be off then: not seen to start, it is not said that it did not.
        bridge.down = silence
        runs = {}
        assertEquals(LanUnsure, setup().reconnects().failure!!.failure)
        disk.gone = false
        assertEquals(NotStartedPs5, setup().reconnects().failure!!.failure)
        runs = { bridge.down = null }

        // Tampered with since: nothing is sent.
        bridge.down = silence
        File(temp.root, temp.root.novaFiles().single()).writeBytes(PS5_ELF.copyOf().also { it[9] = 0 })
        assertEquals(NoKeptFile, setup().reconnects().failure!!.failure)
        assertEquals(7, loader.received.size)
        store.credential = null
        assertEquals(Pairing, setup().reconnects().failure!!.failure)
    }

    // What the notices need is asked for only when they are on, and the pairing there is stays until the new one is complete.
    @Test
    fun pairingAgainForTheNoticesNeverDropsTheOldPairingFirst() {
        pairedBefore(Scope.READ_SYSTEM)
        bridge.route = { method, id -> if (method == "auth.pair.begin") error(id, "INTERNAL_ERROR") else happyPath(method, id) }
        assertEquals(Pairing, setup().connects(setOf(NovaSetting.Notices), notices = true).failure!!.failure)
        assertEquals("dev-0", store.credential!!.deviceId)
        assertTrue(config().getJSONObject("features").getBoolean("notify"))

        bridge.down = silence
        bridge.methods.clear(); bridge.params.clear()
        bridge.route = { method, id -> if (method == "auth.pair.begin") print("NOVA pairing code for '$NOVA_CLIENT_NAME': $code"); happyPath(method, id) }
        assertNull(setup().connects(setOf(NovaSetting.Notices), notices = true).failure)
        assertEquals("dev-1", store.credential!!.deviceId)
        val scopes = bridge.params[0].getJSONArray("requested_scopes").let { a -> (0 until a.length()).map(a::getString) }
        assertEquals(listOf("READ_SYSTEM", "READ_LIBRARY", "READ_TELEMETRY", "READ_DIAGNOSTICS", "MEDIA_STREAM", "NOTIFY_CONSOLE"), scopes)
    }

    @Test
    fun turningFunctionsOnSaysWhetherItWroteAndSendsNothing() {
        val all = setOf(NovaSetting.DiskSpace, NovaSetting.Notices)
        assertEquals(NovaJob.Ended(settingsOnly = true, wrote = true), setup().ended { turnOn(ps5, all) })
        assertEquals(NovaJob.Ended(settingsOnly = true, wrote = false), setup().ended { turnOn(ps5, all) })
        assertFalse(config().getJSONObject("bridge").getBoolean("lan_enabled"))
        assertFalse(config().getJSONObject("features").has("files"))
        disk.gone = true
        val failed = setup().ended { turnOn(ps5, all) }
        assertEquals(JailbreakInactive, failed.failure!!.failure)
        assertTrue(failed.settingsOnly)
        assertEquals(0, loader.received.size)
    }

    // No download and no connection come before the change: only the question at the start stands before another's settings.
    @Test
    fun theSettingsOfAnotherConsoleAreNotChanged() {
        val ended = setup(isStill = { false }).ended { turnOn(ps5, setOf(NovaSetting.LanAccess)) }
        nothingTouched()
        assertEquals(ConsoleSilent, ended.failure!!.failure)
        assertTrue(ended.settingsOnly)
    }

    @Test
    fun nothingOfItRunsWithTheSwitchOff() {
        novaEnabled = false
        val setup = setup()
        for (call in listOf<() -> Boolean>({ setup.connect(ps5, true) }, { setup.reconnect(ps5, true) }, { setup.turnOn(ps5, setOf(NovaSetting.DiskSpace)) }))
            assertThrows(IllegalStateException::class.java) { call() }
        assertNull(setup.job.value)
        assertEquals(0, bridge.connections)
        nothingTouched()
    }
}
