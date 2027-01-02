package io.github.nosferatuzodd7.orbislinktv.ui.nova

import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.nova.DeviceCredential
import io.github.nosferatuzodd7.orbislinktv.nova.DiskSpace
import io.github.nosferatuzodd7.orbislinktv.nova.NovaErrorCode
import io.github.nosferatuzodd7.orbislinktv.nova.NovaException
import io.github.nosferatuzodd7.orbislinktv.nova.Scope
import io.github.nosferatuzodd7.orbislinktv.novasetup.FakeLoaderPort
import io.github.nosferatuzodd7.orbislinktv.novasetup.FakeNovaHen
import io.github.nosferatuzodd7.orbislinktv.novasetup.NOVA_CLIENT_NAME
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaChoiceStore
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaChoices
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaConsole
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaFunction
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaJob
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelAction
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelState
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaReleases
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetup
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetupFailure
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaStage
import io.github.nosferatuzodd7.orbislinktv.novasetup.PS4_ELF
import io.github.nosferatuzodd7.orbislinktv.novasetup.PS5_ELF
import io.github.nosferatuzodd7.orbislinktv.novasetup.withNova
import io.github.nosferatuzodd7.orbislinktv.novasetup.withoutNova
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfig
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfigChoice
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaSetting
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.store.FakeConsole
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the page says and does, with a made-up NOVA, GitHub, FTP server and loader. The timers run on a clock of the test's. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class) // org.json, SharedPreferences
class NovaViewModelTest {
    @get:Rule val temp = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val silence = IOException("connection refused")
    private val bridge = FakeNovaTransport().apply { version = "0.1.0"; release = "0.1.0-dev.3"; route = ::answer }
    private val store = FakeNovaStore()
    private val hen = FakeNovaHen().apply { publish("0.1.0", 3) }
    private val disk = FakeConsole().file(NovaConfig.PATH, """{"schema_version":2}""")
    private val pairing = DeviceCredential("dev-0", TEST_SECRET, Scope.TV_DEFAULTS.toSet())
    private val notify = """"READ_SYSTEM","NOTIFY_CONSOLE""""

    /** The manifest of the NOVA that runs: supported, granted and available, by capability; none for one it lacks. */
    private val manifest = HashMap<String, Triple<Boolean, Boolean, Boolean>>()
    private val ready = Triple(true, true, true)
    private val off = Triple(false, true, false)
    private val refused = Triple(true, false, true)
    private var granted = """"READ_SYSTEM""""
    private var print: (String) -> Unit = {}

    /** Error codes by method, in place of the good answer. */
    private val errors = HashMap<String, String>()
    private var free = 40L
    private var broken: String? = null

    private fun answer(method: String, id: String): String? {
        errors[method]?.let { return if (it.startsWith("{")) """{"protocol":"nova.bridge","version":"1.0","id":"$id","status":"error","error":$it}""" else error(id, it) }
        return when (method) {
            "auth.pair.begin" -> {
                print("NOVA pairing code for '$NOVA_CLIENT_NAME': 482913")
                success(id, """{"pairing_id":"p-1","expires_in_ms":120000,"code_shown_on":"screen"}""")
            }
            "auth.pair.complete" -> success(id, """{"device_id":"dev-1","device_secret":"$TEST_SECRET","granted_scopes":[$granted]}""")
            "auth.login" -> success(
                id,
                """{"session_expires_in_ms":3600000,"granted_scopes":[$granted],"capabilities":[${
                    manifest.map { (name, state) -> """{"id":"$name","supported":${state.first},"granted":${state.second},"available":${state.third},"permission_required":null,"provider":"nova","version":"1.0"}""" }.joinToString(",")
                }]}""",
            )
            "storage.getSpace" -> bridge.params.last().getString("disk").let { name ->
                if (name == broken) error(id, "CAPABILITY_UNAVAILABLE") else success(id, if (name in listOf("internal", "usb1")) """{"disk":"$name","available":true,"free_bytes":$free,"total_bytes":100}""" else """{"disk":"$name","available":false}""")
            }
            "console.notify" -> success(id, "{}")
            else -> happyPath(method, id)
        }
    }

    /** Another console has this one's address. */
    private var moved = false
    private val clock = StandardTestDispatcher()
    private fun pass(ms: Long) { clock.scheduler.advanceTimeBy(ms); clock.scheduler.runCurrent() }
    private val opened = mutableListOf<NovaViewModel>()
    private val scope = CoroutineScope(SupervisorJob())
    private lateinit var loader: FakeLoaderPort

    @Before fun setUp() = withNova()

    @After fun tearDown() {
        opened.forEach { it.viewModelScope.cancel() }
        scope.cancel()
        if (::loader.isInitialized) loader.close()
        Dispatchers.resetMain()
        withoutNova()
    }

    /** On the test's clock; nothing is sent from it. */
    private fun page(setup: NovaSetup = setup(), io: CoroutineDispatcher = clock, send: Boolean = false): NovaViewModel {
        Dispatchers.setMain(clock)
        return novaViewModel(context, bridge, store, io, setup, now = { clock.scheduler.currentTime }, send = send).also { opened += it; pass(1) }
    }

    /** What the console's screen learns of it: whether a NOVA runs there. */
    @Volatile private var known = false
    private var jailbreak = true

    /** Something takes the connections to NOVA's port, whoever it is. */
    private var taken = false

    /** What the payload prints as it runs. */
    private var output: String? = null

    private fun setup() = NovaSetup(NovaReleases(temp.root, hen.web.downloader), store, scope, "0a1b2c3d", { bridge }, { _, _ -> !moved }, { if (jailbreak) listOf(disk) else emptyList() }, { taken }, io = clock, settle = {}, seen = { _, runs -> known = runs })

    /** On threads of its own, with a real loader port: what runs it is a NOVA. */
    private fun liveSetup(codeWaitMs: Long = 10_000, starts: Boolean = true): NovaSetup {
        Dispatchers.setMain(Dispatchers.Unconfined)
        loader = FakeLoaderPort(PS5_ELF.size) { print = it; output?.let(it); if (starts) bridge.down = null }
        return NovaSetup(NovaReleases(temp.root, hen.web.downloader), store, scope, "0a1b2c3d", { bridge }, { _, _ -> !moved }, { listOf(disk) }, { false }, settle = {}, loaderPort = loader.port, bridgeWaitMs = if (starts) 5_000 else 500, codeWaitMs = codeWaitMs, seen = { _, runs -> known = runs })
    }

    private fun live(setup: NovaSetup, console: Console = Ps5, send: Boolean = false): NovaViewModel = novaViewModel(context, bridge, store, Dispatchers.IO, setup, console.copy(address = "127.0.0.1"), send = send).also { opened += it }
    private fun NovaViewModel.until(what: (NovaUiState) -> Boolean): NovaUiState =
        runBlocking { withTimeoutOrNull(20_000) { state.first(what) } } ?: throw AssertionError("still ${state.value}")
    private fun NovaViewModel.idle() = until { !it.busy && it.step != NovaStep.Connecting }

    private fun NovaViewModel.shows(state: NovaPanelState, action: NovaPanelAction, note: Int? = null) = with(this.state.value) {
        assertEquals("$this", listOf(state, action, note), listOf(panel.state, panel.action, this.note?.text))
    }

    private fun logins() = bridge.methods.count { it == "auth.login" }
    private fun config() = JSONObject(disk.files[NovaConfig.PATH]!!.decodeToString()).toString()

    // The whole way: it asks once, the file goes, this TV pairs by itself, and after a restart no code.
    @Test
    fun connectsAsksOnceAndReconnectsAfterARestartWithoutACode() {
        bridge.down = silence
        bridge.route = { method, id -> if (method == "auth.pair.begin") answer(method, id)!!.replace(""","code_shown_on":"screen"""", "") else answer(method, id) }
        val page = live(liveSetup())
        page.idle()
        page.shows(NovaPanelState.NotConnected, NovaPanelAction.Connect, R.string.nova_error_unreachable)
        page.connect()
        page.until { it.note?.text == NovaSetupFailure.LanNotConfirmed.message }
        assertEquals(0, loader.received.size)
        page.connect(lanAccepted = true)
        page.until { it.panel.state == NovaPanelState.Connected && !it.busy }
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain, R.string.nova_connected)
        assertEquals("dev-1", store.credential!!.deviceId)
        assertEquals("""{"schema_version":2,"bridge":{"lan_enabled":true}}""", config())

        bridge.down = silence
        bridge.methods.clear()
        bridge.drop()
        page.until { it.step == NovaStep.Failed }
        page.shows(NovaPanelState.NoAnswer, NovaPanelAction.Reconnect, R.string.nova_error_unreachable)
        page.reconnect()
        page.until { it.panel.state == NovaPanelState.Connected && !it.busy }
        assertEquals(2, loader.received.size)
        assertEquals(listOf("auth.login"), bridge.methods.filter { it.startsWith("auth.") })
        assertFalse("482913" in page.state.value.toString() || TEST_SECRET in page.state.value.toString())
    }

    /** From the press on the console's screen on: asked the first time only, then at once, the newest there is, or without the internet the one kept. */
    private fun sendsWithOnePress(console: Console, elf: ByteArray) {
        bridge.down = silence
        bridge.route = { method, id -> if (method == "auth.pair.begin") answer(method, id)!!.replace(""","code_shown_on":"screen"""", "") else answer(method, id) }
        val setup = liveSetup()
        fun press() = live(setup, console, send = true)
        fun learns(runs: Boolean) = runBlocking { withTimeoutOrNull(5_000) { while (known != runs) delay(10) } ?: throw AssertionError("known: $known") } // a moment after the page
        fun NovaViewModel.sent(files: Int) {
            until { it.panel.state == NovaPanelState.Connected && !it.busy }
            assertEquals(files, loader.received.size)
            learns(true)
            // The console restarts, and the page is left.
            bridge.down = silence
            bridge.drop()
            until { it.step == NovaStep.Failed }
            learns(false)
            viewModelScope.cancel()
        }
        val first = press()
        first.until { it.confirms }
        assertEquals(0 to 0, loader.received.size to hen.elvesAsked)
        first.connect(lanAccepted = true)
        first.sent(1)
        assertArrayEquals(elf, loader.received[0])
        assertEquals("dev-1", store.credential!!.deviceId)

        press().sent(2)
        val newer = elf.copyOf().also { it[it.lastIndex] = '!'.code.toByte() }
        hen.publish("0.1.0", 4, ps4 = newer, ps5 = newer)
        press().sent(3)
        assertArrayEquals(newer, loader.received[2])

        hen.web.down = true
        val offline = press()
        assertEquals("v0.1.0-dev.4", offline.until { it.note?.text == R.string.nova_connected_kept }.note!!.arg)
        offline.sent(4)
        assertArrayEquals(newer, loader.received[3])
    }

    @Test fun onePressSendsNovaToAPs5() = sendsWithOnePress(Ps5, PS5_ELF)
    @Test fun onePressSendsNovaToAPs4() = sendsWithOnePress(NovaExamples.ps4, PS4_ELF)

    private fun accepted() = NovaChoiceStore.create(context).save(Ps5.id, NovaChoices(lanAccepted = true))

    // One that runs, whoever sent it, and one that is there and does not say: the page says what it is, and nothing is sent, asked nor downloaded.
    @Test
    fun aPressSendsNothingBesideANovaThatIsThere() {
        accepted()
        hen.publish("0.1.0", 4)
        fun press(state: NovaPanelState, action: NovaPanelAction, note: Int? = null, runs: Boolean = true) {
            val setup = setup()
            val page = page(setup, send = true)
            pass(1)
            page.shows(state, action, note)
            assertEquals(listOf(null, false, 0, runs), listOf(setup.job.value, page.state.value.confirms, hen.elvesAsked, known))
            page.viewModelScope.cancel()
        }
        press(NovaPanelState.NotConnected, NovaPanelAction.Pair)
        store.credential = pairing
        press(NovaPanelState.Connected, NovaPanelAction.Update) // after a restart: its steps
        bridge.down = NovaException(NovaErrorCode.TRANSPORT_ERROR, "full", retryAfterMs = 8_200)
        press(NovaPanelState.NotConnected, NovaPanelAction.CheckAgain, R.string.nova_error_full)
        bridge.down = NovaException(NovaErrorCode.UNSUPPORTED_VERSION, "2.0")
        press(NovaPanelState.Failed, NovaPanelAction.CheckAgain, R.string.nova_error_version, runs = false)
    }

    // Regression: the page said that something is there and that nothing was sent, with the button that sends under it, which did it all again.
    @Test
    fun whatDoesNotSayWhetherItIsANovaIsCheckedAgain() {
        accepted()
        bridge.down = silence
        taken = true
        val setup = setup()
        setup.releases.newest(NovaConsole.Ps5)
        val asked = hen.elvesAsked
        for ((credential, then) in listOf(null to NovaPanelAction.Connect, pairing to NovaPanelAction.Reconnect)) {
            store.credential = credential
            taken = true
            val page = page(setup, send = true)
            pass(1)
            page.shows(NovaPanelState.Failed, NovaPanelAction.CheckAgain, NovaSetupFailure.Occupied.message)
            assertFalse(page.state.value.panel.orReconnect)
            // Gone: what sends one is offered again.
            taken = false
            page.start(); pass(1)
            assertEquals(then, page.state.value.panel.action)
            page.viewModelScope.cancel()
        }
        assertEquals(asked, hen.elvesAsked)
    }

    // The jailbreak is off: said, with nothing sent. The page shown again or made anew does not try again; another press does.
    @Test
    fun onlyThePressSends() {
        accepted()
        bridge.down = silence
        jailbreak = false
        val setup = setup()
        val page = page(setup, send = true)
        pass(1)
        page.shows(NovaPanelState.Failed, NovaPanelAction.Connect, NovaSetupFailure.JailbreakInactive.message)
        assertEquals(1, hen.elvesAsked)
        page.shown(false); page.shown(true); page.start(); pass(70_000)
        page.viewModelScope.cancel()
        val anew = page(setup)
        anew.shown(true); pass(70_000)
        anew.shows(NovaPanelState.NotConnected, NovaPanelAction.Connect, R.string.nova_error_unreachable)
        assertEquals(1, hen.elvesAsked)
        anew.viewModelScope.cancel()

        // Left before it ended: what the next press comes to is its own.
        page(setup).run { connect(); viewModelScope.cancel() }
        pass(1)
        assertTrue(setup.job.value is NovaJob.Ended)
        jailbreak = true
        page(setup, send = true)
        pass(1)
        assertEquals(NovaStage.Sending, (setup.job.value as NovaJob.Running).stage)
        assertEquals(3, hen.elvesAsked)

        // And while that one works a press only shows it.
        val again = page(setup, send = true)
        pass(1)
        assertEquals(NovaStage.Sending, again.state.value.stage)
        assertEquals(3, hen.elvesAsked)
    }

    // The console took it, this TV does not see it, and nobody read that: it may run for the console alone, so the next press says so first.
    @Test
    fun aPressSaysWhatBecameOfOneThatMayRunUnseenBeforeAnotherGoes() {
        accepted()
        bridge.down = silence
        val setup = liveSetup(starts = false)
        fun leftBefore(failure: NovaSetupFailure, page: NovaViewModel, files: Int) {
            page.until { it.stage != null }
            page.viewModelScope.cancel()
            runBlocking { withTimeoutOrNull(20_000) { setup.job.first { it is NovaJob.Ended } } }
            disk.gone = false
            val next = live(setup, send = true)
            next.until { it.note?.text == failure.message && !it.busy }
            assertEquals(files, loader.received.size)
            next.viewModelScope.cancel()
        }
        leftBefore(NovaSetupFailure.NotStartedPs5, live(setup, send = true), files = 1)
        leftBefore(NovaSetupFailure.WrongLoader, live(setup, Ps5.copy(isPs5 = false), send = true), files = 2)
        output = "NOVA: runtime failed: NOVA is already running with this data directory; end it first"
        leftBefore(NovaSetupFailure.RunsUnseen, live(setup, send = true), files = 3)
        output = null
        store.credential = pairing
        disk.gone = true
        leftBefore(NovaSetupFailure.LanUnsure, live(setup).apply { idle(); reconnect() }, files = 4)
    }

    // It said hello and was gone before the login: one is there, and the question would be about a second.
    @Test
    fun aNovaThatOnlySaysHelloIsNotAskedAbout() {
        store.credential = pairing
        bridge.route = { method, id -> if (method == "auth.login") { bridge.drop(); null } else answer(method, id) }
        val setup = setup()
        val page = page(setup, send = true)
        pass(1)
        assertEquals("0.1.0-dev.3", page.state.value.running)
        assertEquals(listOf(false, null, 0), listOf(page.state.value.confirms, setup.job.value, hen.elvesAsked))
    }

    // The question is not an answer: a no, or the page made anew, sends nothing.
    @Test
    fun theQuestionOfTheFirstTimeSendsNothingByItself() {
        bridge.down = silence
        val setup = setup()
        val page = page(setup, send = true)
        pass(1)
        assertTrue(page.state.value.confirms)
        page.decline()
        page.shown(true); pass(10_000)
        assertFalse(page.state.value.confirms)
        page.viewModelScope.cancel()
        assertFalse(page(setup).state.value.confirms)
        assertEquals(null to 0, setup.job.value to hen.elvesAsked)
        assertFalse(NovaChoiceStore.create(context).load(Ps5.id).lanAccepted)
    }

    // The PC and this TV send one in the same second, and the PC's gets the port: this TV's code comes out where only the
    // PC reads it. The page says to pair with the one that runs, whose code is then on the console's screen.
    @Test
    fun whenBothAppsSendOneAtOnceTheOneThatLosesPairsWithTheOther() {
        bridge.down = silence
        val setup = liveSetup(codeWaitMs = 300)
        bridge.route = { method, id -> if (method == "auth.pair.begin") happyPath(method, id) else answer(method, id) }
        val page = live(setup)
        page.idle()
        page.connect(lanAccepted = true)
        page.until { it.note?.text == NovaSetupFailure.NoCode.message && !it.busy && it.step != NovaStep.Connecting }
        assertEquals(NovaPanelAction.Pair, page.state.value.panel.action)
        assertNull(store.credential)

        bridge.route = ::answer // the PC has closed its connection
        page.pair()
        page.until { it.step == NovaStep.EnterCode && !it.busy }
        page.submitCode("482913")
        page.until { it.panel.state == NovaPanelState.Connected && !it.busy }
        assertEquals(1, loader.received.size)
    }

    // The page is left while it sends: it goes on, and the next page shows how it ended.
    @Test
    fun whatIsUnderWayGoesOnWhenThePageIsLeft() {
        bridge.down = silence
        val setup = liveSetup()
        val page = live(setup)
        page.idle()
        bridge.route = { method, id -> if (method == "auth.pair.begin") answer(method, id)!!.replace(""","code_shown_on":"screen"""", "") else answer(method, id) }
        page.connect(lanAccepted = true)
        page.viewModelScope.cancel()
        val next = live(setup)
        next.until { it.panel.state == NovaPanelState.Connected && !it.busy }
        next.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain, R.string.nova_connected)
        assertEquals(1, loader.received.size)
    }

    @Test
    fun whatFailedIsSaidAndStaysUntilTheNextTry() {
        bridge.down = silence
        store.credential = pairing
        val page = page()
        page.shows(NovaPanelState.NoAnswer, NovaPanelAction.Connect, R.string.nova_error_unreachable)
        hen.web.down = true
        page.connect(lanAccepted = true)
        pass(5_000)
        page.shows(NovaPanelState.Failed, NovaPanelAction.Connect, NovaSetupFailure.Unreachable.message)
        page.start()
        pass(1)
        page.shows(NovaPanelState.NoAnswer, NovaPanelAction.Connect, R.string.nova_error_unreachable)
        assertNull(page.state.value.stage)
    }

    // Between the last answer of a login and the page saying so, the connection ends or the pairing is taken back.
    @Test
    fun aLoginThatEndsWhileItEntersIsNotShownAsConnected() {
        store.credential = pairing
        bridge.route = { method, id ->
            if (method == "system.getHealth") { bridge.deliver(happyPath(method, id)); bridge.drop(); null } else answer(method, id)
        }
        page().shows(NovaPanelState.NoAnswer, NovaPanelAction.Connect, R.string.nova_error_unreachable)
        for (method in listOf("events.subscribe", "system.getInfo", "system.getStatus", "system.getHealth")) {
            bridge.route = ::answer
            errors.clear()
            errors[method] = "UNAUTHENTICATED"
            page().shows(NovaPanelState.Failed, NovaPanelAction.Pair, R.string.nova_error_unpaired)
        }
    }

    // Regression: the connection fell between two of its requests, and the page said to pair again with a good pairing.
    @Test
    fun aConnectionCutOnTheWayInIsNoRefusalAndARefusalIsStillOne() {
        store.credential = pairing
        val refusal = """{"protocol":"nova.bridge","version":"1.0","id":null,"status":"error","error":{"code":"UNAUTHENTICATED","message":"x","retryable":false}}"""
        fun after(method: String, what: () -> Unit) {
            bridge.route = { m, id -> if (m == method) { bridge.deliver(answer(m, id)!!); what(); null } else answer(m, id) }
        }
        for (method in listOf("events.subscribe", "system.getInfo", "system.getStatus", "system.getHealth", "auth.login")) {
            after(method) { bridge.drop() }
            assertEquals(method, listOf(NovaPanelState.NoAnswer, R.string.nova_error_unreachable), page().state.value.run { listOf(panel.state, note?.text) })
            after(method) { bridge.deliver(refusal); bridge.drop() }
            assertEquals(method, listOf(NovaPanelAction.Pair, R.string.nova_error_unpaired), page().state.value.run { listOf(panel.action, note?.text) })
        }
    }

    @Test
    fun aNovaThatIsFullSaysSoAndHowLong() {
        bridge.down = NovaException(NovaErrorCode.TRANSPORT_ERROR, "full", retryAfterMs = 8_200)
        val page = page()
        assertEquals(R.string.nova_error_full to 9L, page.state.value.note!!.let { it.text to it.arg })
    }

    // Regression: it said to check again, with Connect or Reconnect in that button's place, which send nothing beside a NOVA that is there.
    @Test
    fun aNovaThatIsFullIsCheckedAgain() {
        val full = NovaException(NovaErrorCode.TRANSPORT_ERROR, "full", retryAfterMs = 8_200)
        val setup = setup()
        setup.releases.newest(NovaConsole.Ps5)
        for ((credential, then) in listOf(null to NovaPanelAction.Pair, pairing to NovaPanelAction.CheckAgain)) {
            store.credential = credential
            bridge.down = full
            val page = page(setup)
            page.shows(NovaPanelState.NotConnected, NovaPanelAction.CheckAgain, R.string.nova_error_full)
            assertFalse(page.state.value.panel.orReconnect)
            page.start(); pass(1)
            page.shows(NovaPanelState.NotConnected, NovaPanelAction.CheckAgain, R.string.nova_error_full)
            // It went: what sends one is offered again.
            bridge.down = silence
            page.start(); pass(1)
            assertEquals(if (credential == null) NovaPanelAction.Connect else NovaPanelAction.Reconnect, page.state.value.panel.action)
            bridge.down = null
            page.start(); pass(1)
            assertEquals(then, page.state.value.panel.action)
            assertNull(page.state.value.note)
        }
    }

    // Found so by the page itself, which looks again for the free space of the disks.
    @Test
    fun aNovaThatIsFullWhenThePageLooksForItIsCheckedAgain() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = ready
        val setup = setup()
        setup.releases.newest(NovaConsole.Ps5)
        val page = page(setup)
        page.shown(true); pass(100)
        bridge.down = NovaException(NovaErrorCode.TRANSPORT_ERROR, "full", retryAfterMs = 8_200)
        bridge.drop(); pass(30_000)
        page.shows(NovaPanelState.NotConnected, NovaPanelAction.CheckAgain, R.string.nova_error_unreachable)
        assertFalse(page.state.value.panel.orReconnect)
        bridge.down = silence
        pass(120_000)
        page.shows(NovaPanelState.NoAnswer, NovaPanelAction.Reconnect, R.string.nova_error_unreachable)
        bridge.down = null
        pass(120_000)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
    }

    // Regression: what failed before stays said, and hid that NOVA is full: Reconnect was offered beside it.
    @Test
    fun aNovaThatIsFullIsCheckedAgainAlsoAfterAnotherFailure() {
        store.credential = pairing
        bridge.down = silence
        val setup = setup()
        setup.releases.newest(NovaConsole.Ps5)
        val page = page(setup)
        bridge.down = NovaException(NovaErrorCode.TRANSPORT_ERROR, "full", retryAfterMs = 8_200)
        page.reconnect(lanAccepted = true); pass(1)
        page.shows(NovaPanelState.Failed, NovaPanelAction.CheckAgain, NovaSetupFailure.Occupied.message)
        assertFalse(page.state.value.panel.orReconnect)
        bridge.down = null
        page.start(); pass(1)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
        bridge.down = silence
        page.start(); pass(1)
        page.shows(NovaPanelState.NoAnswer, NovaPanelAction.Reconnect, R.string.nova_error_unreachable)
    }

    // Kept for another console of the same type: on this one nobody was told yet.
    @Test
    fun reconnectingAlsoNeedsTheAnswerAboutTheNetwork() {
        bridge.down = silence
        store.credential = pairing
        val setup = setup()
        setup.releases.newest(NovaConsole.Ps5)
        val page = page(setup)
        page.shows(NovaPanelState.NoAnswer, NovaPanelAction.Reconnect, R.string.nova_error_unreachable)
        page.reconnect()
        pass(1)
        assertEquals(NovaSetupFailure.LanNotConfirmed.message, page.state.value.note?.text)
        assertEquals("""{"schema_version":2}""", config())
        // The yes sends the one kept here, and GitHub is asked nothing.
        val asked = hen.web.asked.size
        page.reconnect(lanAccepted = true); clock.scheduler.runCurrent()
        assertEquals(NovaStage.Sending, page.state.value.stage)
        assertEquals(asked, hen.web.asked.size)
        assertTrue(NovaChoiceStore.create(context).load(Ps5.id).lanAccepted)
    }

    // Another app loaded it: this TV pairs by the code on the screen, beside it, and sends nothing.
    @Test
    fun aNovaThatRunsIsPairedWithByTheCodeOnTheScreen() {
        val page = page()
        page.shows(NovaPanelState.NotConnected, NovaPanelAction.Pair)
        assertEquals("0.1.0-dev.3", page.state.value.running)
        page.pair(); pass(1)
        assertEquals(NovaStep.EnterCode, page.state.value.step)
        assertNull(page.state.value.note)
        page.submitCode("482913"); pass(1)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
        assertEquals(1, bridge.connections)
        assertFalse(bridge.params[0].has("requested_scopes"))
        hen.publish("0.1.0", 4)
        page.start(); pass(1)
        page.shows(NovaPanelState.Connected, NovaPanelAction.Update)
        assertTrue(page.state.value.panel.restartFirst)

        // An older one says where the code is.
        store.credential = null
        bridge.route = { method, id -> if (method == "auth.pair.begin") happyPath(method, id) else answer(method, id) }
        val older = page()
        older.pair(); pass(1)
        assertEquals(R.string.nova_pair_code_elsewhere, older.state.value.note?.text)
    }

    // The code would be on that one's screen, and its pairing kept as this one's.
    @Test
    fun anotherConsoleThatHasTheAddressIsNeitherShownNorPairedWith() {
        val page = page()
        bridge.drop()
        moved = true
        page.pair(); pass(1)
        page.start(); pass(1)
        assertEquals(1 to emptyList<String>(), bridge.connections to bridge.methods)
        assertEquals(R.string.nova_error_unreachable, page.state.value.note?.text)
    }

    @Test
    fun aPairingThatDoesNotWorkSaysWhatToDo() {
        val page = page()
        fun begins(error: String, note: Int, arg: Any = "") {
            errors["auth.pair.begin"] = error
            page.pair(); pass(1)
            page.shows(NovaPanelState.NotConnected, NovaPanelAction.Pair, note)
            assertEquals(arg, page.state.value.note!!.arg)
        }
        begins("CAPABILITY_UNAVAILABLE", R.string.nova_pair_no_screen)
        begins("""{"code":"RATE_LIMITED","message":"x","retryable":true,"details":{"retry_after_ms":12001}}""", R.string.nova_pair_too_many_codes, 13L)
        begins("""{"code":"CONFLICT","message":"x","retryable":true,"details":{"retry_after_ms":5000}}""", R.string.nova_pair_conflict, 5L)
        begins("INTERNAL", R.string.nova_error_other)

        errors.clear()
        errors["auth.pair.complete"] = "UNAUTHENTICATED"
        page.pair(); pass(1)
        page.submitCode("12"); pass(1) // not a code: not a try either
        assertEquals(3, page.state.value.code.triesLeft)
        repeat(2) {
            page.submitCode("000000"); pass(1)
            assertEquals(NovaStep.EnterCode to R.string.nova_error_wrong_code, page.state.value.step to page.state.value.note?.text)
        }
        errors["auth.pair.complete"] = """{"code":"RATE_LIMITED","message":"x","retryable":true,"details":{"retry_after_ms":2000}}"""
        page.submitCode("000000"); pass(1)
        assertEquals(NovaStep.EnterCode to R.string.nova_pair_wait, page.state.value.step to page.state.value.note?.text)
        errors["auth.pair.complete"] = "UNAUTHENTICATED"
        page.submitCode("000000"); pass(1)
        page.shows(NovaPanelState.NotConnected, NovaPanelAction.Pair, R.string.nova_pair_three_wrong)
        assertNull(store.credential)

        // One that this TV cannot keep is said, and nothing breaks.
        errors.clear()
        page.pair(); pass(1)
        store.full = true
        page.submitCode("482913"); pass(1)
        assertEquals(NovaSetupFailure.NotStored.message, page.state.value.note?.text)
        assertFalse(page.state.value.busy)
    }

    @Test
    fun aCodeNobodyTypesInItsTimeIsGivenUpAndANewOneHasAllOfIts() {
        val page = page()
        page.pair(); pass(1)
        assertEquals(NovaCode(onScreen = true, endsAt = clock.scheduler.currentTime - 1 + 120_000, triesLeft = 3), page.state.value.code)
        errors["auth.pair.complete"] = "UNAUTHENTICATED"
        page.submitCode("000000"); pass(1)
        assertEquals(2, page.state.value.code.triesLeft)
        pass(100_000)
        page.cancelPairing(); pass(1)
        page.pair(); pass(1)
        assertEquals(3, page.state.value.code.triesLeft)
        pass(119_000) // the first one's time was up long ago
        assertEquals(NovaStep.EnterCode, page.state.value.step)
        pass(1_000)
        page.shows(NovaPanelState.NotConnected, NovaPanelAction.Pair, R.string.nova_error_expired)
    }

    // The question about the settings stays on a page opened during the job that asks it, which looks for NOVA too.
    @Test
    fun aPageOpenedDuringTheJobAsksAboutTheSettings() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = off
        disk.file(NovaConfig.PATH, """{"schema_version":2,"log":"old"}""").file("${NovaConfig.PATH}.orbislink-backup", """{"schema_version":2,"log":"mine"}""")
        val setup = setup()
        page(setup).run { setDiskSpace(true); viewModelScope.cancel() }
        val page = page(setup)
        assertTrue(page.state.value.settingsDiffer)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain, R.string.nova_setup_settings_differ)
        page.answer(NovaConfigChoice.KeepThere); pass(1)
        assertEquals("""{"schema_version":2,"log":"old","features":{"disk_space":true}}""", config())
    }

    // Regression: until that page had found a NOVA, the answer was taken and nothing was done with it.
    @Test
    fun anAnswerGivenBeforeThePageFoundANovaIsNotIgnored() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = off
        val held = mutableListOf<String>()
        fun opened(): NovaViewModel {
            NovaChoiceStore.create(context).save(Ps5.id, NovaChoices())
            bridge.route = ::answer
            bridge.down = null
            val setup = setup()
            val left = page(setup)
            differs { left.viewModelScope.cancel() }
            left.setDiskSpace(true)
            bridge.route = { method, id -> if (method == "auth.login") null.also { held += id } else answer(method, id) }
            return page(setup)
        }
        fun found() { bridge.route = ::answer; bridge.deliver(answer("auth.login", held.last())!!); pass(1) }
        // Still looking: the answer waits for that, and what came of it is said.
        val page = opened()
        assertTrue(page.state.value.settingsDiffer && page.state.value.busy)
        page.answer(NovaConfigChoice.KeepThere); pass(1)
        found()
        assertEquals("""{"schema_version":2,"log":"old","features":{"disk_space":true}}""", config())
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain, R.string.nova_settings_saved)

        // A "not now" is an answer too: said, and asked again only by Check again.
        val no = opened()
        no.answer(NovaConfigChoice.Ask); pass(1)
        found()
        assertFalse(no.state.value.settingsDiffer)
        no.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain, NovaSetupFailure.SettingsDiffer.message)
        no.start(); pass(1)
        assertTrue(no.state.value.settingsDiffer)

        // It looked, and none is there.
        val none = opened()
        bridge.down = silence
        bridge.drop(); pass(1)
        assertTrue(none.state.value.settingsDiffer && !none.state.value.busy)
        none.answer(NovaConfigChoice.KeepThere); pass(1)
        assertEquals("""{"schema_version":2,"log":"old","features":{"disk_space":true}}""", config())
        none.shows(NovaPanelState.NoAnswer, NovaPanelAction.Connect, R.string.nova_settings_saved)
    }

    // Regression: opened while only the settings were being written, the page stayed on "Not connected" beside a NOVA that runs.
    @Test
    fun aPageOpenedDuringAJobLooksForNovaWhenThatIsAllItDid() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = off
        val setup = setup()
        val left = page(setup)
        left.setDiskSpace(true)
        assertTrue(setup.job.value is NovaJob.Running)
        left.viewModelScope.cancel()
        page(setup).shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain, R.string.nova_settings_already)
        assertEquals("""{"schema_version":2,"features":{"disk_space":true}}""", config())
    }

    @Test
    fun oneLoginEachTimeANovaAnswersAndNoneAfterARefusal() {
        store.credential = pairing
        errors["auth.login"] = "UNAUTHENTICATED"
        val page = page()
        page.shown(true)
        page.shows(NovaPanelState.Failed, NovaPanelAction.Pair, R.string.nova_error_unpaired)
        pass(300_000)
        page.shown(false); page.shown(true); pass(300_000)
        assertEquals(1, logins())
        assertEquals("dev-0", store.credential!!.deviceId) // only the user forgets it

        // Gone and back while the page was away: in again by itself, once.
        errors.clear()
        page.start(); pass(1)
        bridge.down = silence
        bridge.drop(); pass(1)
        page.shows(NovaPanelState.NoAnswer, NovaPanelAction.Connect, R.string.nova_error_unreachable)
        page.shown(false); pass(60_000)
        bridge.down = null
        val connections = bridge.connections
        pass(300_000)
        assertEquals(connections, bridge.connections)
        page.shown(true); pass(1)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
        pass(300_000)
        assertEquals(3, logins())
    }

    @Test
    fun aSessionWhoseTimeIsUpGoesOnInANewOne() {
        store.credential = pairing
        val page = page()
        val over = """{"protocol":"nova.bridge","version":"1.0","id":null,"status":"error","error":{"code":"SESSION_EXPIRED","message":"x","retryable":true}}"""
        pass(3_600_000)
        bridge.deliver(over); pass(1)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
        assertEquals(2, logins())
        // One that ends at once is not gone after for ever.
        bridge.deliver(over); pass(600_000)
        page.shows(NovaPanelState.NoAnswer, NovaPanelAction.Connect, R.string.nova_error_unreachable)
        assertEquals(2, logins())
        // Revoked on the console: said, never by itself again.
        page.start(); pass(1)
        bridge.deliver(over.replace("SESSION_EXPIRED", "UNAUTHENTICATED")); pass(1)
        page.shows(NovaPanelState.Failed, NovaPanelAction.Pair, R.string.nova_error_unpaired)
    }

    @Test
    fun theSwitchesAreSavedOnTheConsoleAndWaitForNovaToStartAgain() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = off
        manifest[NovaFunction.NOTICES] = off
        val page = page()
        assertFalse(page.state.value.spaceOn)
        page.setDiskSpace(true); pass(1)
        assertEquals("""{"schema_version":2,"features":{"disk_space":true}}""", config())
        assertEquals(R.string.nova_settings_saved, page.state.value.note?.text)
        assertTrue(page.state.value.spaceOn)
        assertEquals(setOf(NovaSetting.DiskSpace), page.state.value.choices.waiting)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain, R.string.nova_settings_saved) // the session goes on
        page.setNotices(true); pass(1)
        assertEquals("""{"schema_version":2,"features":{"disk_space":true,"notify":true}}""", config())
        // Off here is only here, and what is on there already is not written again.
        val writes = disk.log.size
        page.setNotices(false); pass(1)
        page.setNotices(true); pass(1)
        assertEquals(R.string.nova_settings_already, page.state.value.note?.text)
        page.setNotices(false); page.setDiskSpace(false); pass(1)
        assertEquals(writes, disk.log.size)
        assertEquals(NovaChoices(diskSpace = false), NovaChoiceStore.create(context).load(Ps5.id))

        // The console cannot be written: said, and it goes on waiting.
        disk.gone = true
        page.setDiskSpace(true); pass(1)
        assertEquals(NovaSetupFailure.JailbreakInactive.message, page.state.value.note?.text)
        assertEquals(setOf(NovaSetting.DiskSpace), page.state.value.choices.waiting)
        disk.gone = false
        // It says to try again, and Check again does; once written, no more.
        page.start(); pass(1)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain, R.string.nova_settings_already)
        page.start(); pass(1)
        assertNull(page.state.value.note)

        // Seen running after a restart: it no longer waits. A NOVA that does not have it ends that too.
        manifest[NovaFunction.SPACE] = ready
        page.start(); pass(1)
        assertEquals(NovaChoices(diskSpace = true), page.state.value.choices)
        manifest.clear()
        page.start(); pass(1)
        assertEquals(NovaChoices(), page.state.value.choices)
        assertEquals(NovaFunction.Missing, page.state.value.space)
    }

    // Another app put NOVA's settings back to what they were once, or a person changed them: this TV does not choose.
    @Test
    fun settingsThatAreNotTheOnesLastSavedAreAskedAbout() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = off
        fun begin(): NovaViewModel {
            disk.file(NovaConfig.PATH, """{"schema_version":2,"log":"old"}""").file("${NovaConfig.PATH}.orbislink-backup", """{"schema_version":2,"log":"mine"}""")
            return page().also { it.setDiskSpace(true); pass(1) }
        }
        val page = begin()
        assertTrue(page.state.value.settingsDiffer)
        assertEquals("""{"schema_version":2,"log":"old"}""", config())
        page.answer(NovaConfigChoice.Ask); pass(1)
        assertFalse(page.state.value.settingsDiffer) // not now, and it is not asked again by itself
        assertEquals("""{"schema_version":2,"log":"old"}""", config())
        page.start(); pass(1)
        assertTrue(page.state.value.settingsDiffer)
        page.answer(NovaConfigChoice.KeepThere); pass(1)
        assertEquals("""{"schema_version":2,"log":"old","features":{"disk_space":true}}""", config())
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain, R.string.nova_settings_saved)
        page.setDiskSpace(false)
        begin().answer(NovaConfigChoice.BringBack); pass(1)
        assertEquals("""{"schema_version":2,"log":"mine","features":{"disk_space":true}}""", config())
    }

    /** Its settings differ from the last saved ones, and [then] is done once while the job looks at them. */
    private fun differs(then: () -> Unit) {
        disk.file(NovaConfig.PATH, """{"schema_version":2,"log":"old"}""").file("${NovaConfig.PATH}.orbislink-backup", """{"schema_version":2,"log":"mine"}""")
        disk.loses = { disk.loses = { false }; then(); false }
    }

    // Regression: it was asked all the same, and no answer did anything.
    @Test
    fun theSettingsAreNotAskedAboutForASwitchTurnedOffMeanwhile() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = off
        val page = page()
        differs { assertTrue(page.state.value.busy); page.setDiskSpace(false) }
        page.setDiskSpace(true); pass(1)
        assertFalse(page.state.value.settingsDiffer)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
        // On again, it is asked, and the answer does what it says.
        page.setDiskSpace(true); pass(1)
        assertTrue(page.state.value.settingsDiffer)
        page.answer(NovaConfigChoice.BringBack); pass(1)
        assertEquals("""{"schema_version":2,"log":"mine","features":{"disk_space":true}}""", config())
    }

    // Regression: the answer went on with the switches as they were when the job began, so NOVA started without the later ones.
    @Test
    fun theAnswerAboutTheSettingsGoesWithTheSwitchesAsTheyAreThen() {
        store.credential = pairing
        bridge.down = silence
        val setup = setup()
        setup.releases.newest(NovaConsole.Ps5)
        val page = page(setup)
        for (send in listOf<() -> Unit>({ page.reconnect(lanAccepted = true) }, { page.connect(lanAccepted = true) })) {
            page.setDiskSpace(false)
            differs { assertTrue(page.state.value.busy); page.setDiskSpace(true) }
            send(); clock.scheduler.runCurrent()
            assertTrue(page.state.value.settingsDiffer)
            page.answer(NovaConfigChoice.KeepThere); clock.scheduler.runCurrent()
            assertEquals(NovaStage.Sending, page.state.value.stage)
            for (part in listOf(""""log":"old"""", """"lan_enabled":true""", """"disk_space":true""")) assertTrue(config(), part in config())
            pass(200_000)
            assertFalse(page.state.value.busy)
        }

        // Reconnect goes on as Reconnect on the page opened after that one was left: the kept file, and GitHub is asked nothing more.
        differs { page.viewModelScope.cancel() }
        page.reconnect()
        val next = page(setup)
        assertTrue(next.state.value.settingsDiffer)
        val asked = hen.web.asked.size
        next.answer(NovaConfigChoice.KeepThere); clock.scheduler.runCurrent()
        assertEquals(NovaStage.Sending, next.state.value.stage)
        assertEquals(asked, hen.web.asked.size)
    }

    @Test
    fun aSwitchTurnedOnWhileNoNovaAnswersIsWrittenOnceOneDoes() {
        store.credential = pairing
        bridge.down = silence
        val page = page()
        page.setDiskSpace(true); pass(1)
        assertEquals("""{"schema_version":2}""", config())
        assertEquals(setOf(NovaSetting.DiskSpace), NovaChoiceStore.create(context).load(Ps5.id).waiting)
        bridge.down = null // loaded by another app
        manifest[NovaFunction.SPACE] = off
        page.start(); pass(1)
        assertEquals("""{"schema_version":2,"features":{"disk_space":true}}""", config())
        val asked = disk.log.size
        page.start(); pass(1)
        assertEquals(asked, disk.log.size)
    }

    // Their permission is asked for only when they are on, and giving up leaves the pairing there is.
    @Test
    fun theNoticesPermissionLeadsToPairingAgain() {
        store.credential = pairing
        manifest[NovaFunction.NOTICES] = refused
        val page = page()
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
        page.setNotices(true); pass(1)
        page.shows(NovaPanelState.Connected, NovaPanelAction.Pair)
        page.pair(); pass(1)
        assertEquals(NovaStep.EnterCode, page.state.value.step)
        assertTrue(bridge.params[bridge.methods.lastIndexOf("auth.pair.begin")].getJSONArray("requested_scopes").toString().contains("NOTIFY_CONSOLE"))
        page.cancelPairing(); pass(1)
        page.shows(NovaPanelState.Connected, NovaPanelAction.Pair)
        assertEquals("dev-0", store.credential!!.deviceId)
        errors["auth.pair.begin"] = "CAPABILITY_UNAVAILABLE"
        page.pair(); pass(1)
        page.shows(NovaPanelState.Connected, NovaPanelAction.Pair, R.string.nova_pair_no_screen)

        errors.clear()
        page.pair(); pass(1)
        page.submitCode("482913"); pass(1)
        page.shows(NovaPanelState.Connected, NovaPanelAction.Pair, R.string.nova_pair_no_permission)
        granted = notify
        manifest[NovaFunction.NOTICES] = ready
        page.pair(); pass(1)
        page.submitCode("482913"); pass(1)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
        assertTrue(Scope.NOTIFY_CONSOLE in page.state.value.granted)

        page.sendTestNotice("Test notice."); pass(1)
        assertEquals(R.string.nova_notice_sent, page.state.value.noticeNote?.text)
        assertEquals("""{"text":"Test notice."}""", bridge.params[bridge.methods.indexOf("console.notify")].toString())
        errors["console.notify"] = """{"code":"RATE_LIMITED","message":"x","retryable":true,"details":{"retry_after_ms":20000}}"""
        page.sendTestNotice("Test notice."); pass(1)
        assertEquals(NovaNote(R.string.nova_notice_wait, 20L), page.state.value.noticeNote)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
    }

    // Its connection is the pairing's: the free space's own login would throw the code away.
    @Test
    fun theFreeSpaceLeavesTheCodeAlone() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = ready
        manifest[NovaFunction.NOTICES] = refused
        val page = page()
        page.shown(true); pass(100)
        page.setNotices(true); pass(1)
        page.shows(NovaPanelState.Connected, NovaPanelAction.Pair)
        page.pair(); pass(60_000)
        assertEquals(NovaStep.EnterCode, page.state.value.step)
        assertEquals(1, logins())
        val before = reads()
        granted = notify
        manifest[NovaFunction.NOTICES] = ready
        page.submitCode("482913"); pass(600)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
        assertEquals("dev-1", store.credential!!.deviceId)
        assertEquals(before + 1, reads())
    }

    @Test
    fun aCodeTheConsoleDoesNotAnswerCanBeLeftAtOnce() {
        store.credential = pairing
        val page = page()
        page.pair(); pass(1)
        bridge.route = { method, id -> if (method == "auth.pair.complete") null else answer(method, id) }
        page.submitCode("482913"); pass(1)
        assertTrue(page.state.value.busy)
        page.cancelPairing(); page.cancelPairing(); pass(1)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
        assertEquals(2, logins())
        assertEquals("dev-0", store.credential!!.deviceId)
        pass(60_000)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
    }

    // The console restarted with the page open: Pair cannot work any more, and the page offers what can.
    @Test
    fun aNovaThatIsGoneWhilePairingIsNoLongerThoughtToAnswer() {
        fun gone() { bridge.down = silence; bridge.drop(); pass(1) }
        errors["auth.pair.begin"] = "CAPABILITY_UNAVAILABLE"
        val page = page()
        page.pair(); pass(1)
        page.shows(NovaPanelState.NotConnected, NovaPanelAction.Pair, R.string.nova_pair_no_screen)
        gone()
        page.pair(); pass(1)
        page.shows(NovaPanelState.NotConnected, NovaPanelAction.Connect, R.string.nova_error_unreachable)

        // With the code on the page: sent to nobody.
        errors.clear()
        bridge.down = null
        page.start(); pass(1)
        page.pair(); pass(1)
        gone()
        page.submitCode("482913"); pass(1)
        page.shows(NovaPanelState.NotConnected, NovaPanelAction.Connect, R.string.nova_error_unreachable)

        // It went without a word: the first try waits for an answer, the next finds nobody.
        bridge.down = null
        page.start(); pass(1)
        bridge.route = { _, _ -> null }
        page.pair(); pass(11_000)
        page.shows(NovaPanelState.Failed, NovaPanelAction.Pair, R.string.nova_error_unreachable)
        bridge.down = silence
        page.pair(); pass(1)
        assertEquals(NovaPanelAction.Connect, page.state.value.panel.action)
    }

    @Test
    fun aPairedTvThatLacksThePermissionConnectsAgainWhenNovaIsGone() {
        store.credential = pairing
        manifest[NovaFunction.NOTICES] = refused
        val page = page()
        page.setNotices(true); pass(1)
        page.pair(); pass(1)
        assertEquals(NovaStep.EnterCode, page.state.value.step)
        bridge.down = silence
        bridge.drop()
        pass(121_000) // the code's time
        page.shows(NovaPanelState.NoAnswer, NovaPanelAction.Connect, R.string.nova_error_unreachable)

        bridge.down = null
        page.start(); pass(1)
        page.shows(NovaPanelState.Connected, NovaPanelAction.Pair)
        bridge.down = silence
        page.pair(); pass(1)
        page.shows(NovaPanelState.NoAnswer, NovaPanelAction.Connect, R.string.nova_error_unreachable)
    }

    @Test
    fun aCancelledJobIsStoppingUntilItEnds() {
        bridge.down = silence
        val page = page()
        val seen = mutableListOf<NovaUiState>()
        page.viewModelScope.launch(Dispatchers.Unconfined) { page.state.collect(seen::add) }
        page.connect(lanAccepted = true)
        page.cancel(); pass(5_000)
        assertTrue(seen.any { it.cancelling && it.stage == NovaStage.Checking && !it.cancellable })
        assertFalse(page.state.value.cancelling)
        page.shows(NovaPanelState.NotConnected, NovaPanelAction.Connect, NovaSetupFailure.Cancelled.message)
    }

    private fun reads() = bridge.methods.count { it == "storage.getSpace" } / 10
    private fun NovaViewModel.space(name: String) = state.value.disks.firstOrNull { it.name == name }

    @Test
    fun theFreeSpaceIsReadEveryFiveSecondsOnlyWhileShown() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = ready
        val page = page()
        pass(60_000)
        assertEquals(0, reads())
        page.shown(true); pass(100)
        assertEquals(1, reads())
        // An empty USB place is no news; an external disk that is not there is.
        assertEquals(listOf(NovaDisk("internal", DiskSpace(40, 100)), NovaDisk("external", null), NovaDisk("usb1", DiskSpace(40, 100))), page.state.value.disks)
        free = 30
        pass(4_000)
        assertEquals(1, reads())
        pass(1_500)
        assertEquals(2, reads())
        assertEquals(DiskSpace(30, 100), page.space("internal")!!.space)
        pass(50_000)
        assertEquals(12, reads())
        assertEquals(1, logins())
        page.shown(false); pass(60_000)
        assertEquals(12, reads())

        // Off here: no longer asked for, and nothing on the console changes.
        page.shown(true); pass(100)
        page.setDiskSpace(false); pass(60_000)
        assertEquals(13, reads())
        assertEquals(emptyList<NovaDisk>(), page.state.value.disks)
        assertEquals("""{"schema_version":2}""", config())
    }

    @Test
    fun noNumberIsOlderThanFifteenSecondsAndOneFailureChangesNothing() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = ready
        val page = page()
        page.shown(true); pass(100)
        errors["storage.getSpace"] = "BACKEND_ERROR"
        pass(6_000)
        assertEquals(2, reads())
        assertEquals(DiskSpace(40, 100), page.space("internal")!!.space)
        pass(9_000)
        assertEquals(NovaDisk("internal", null, read = false), page.space("internal"))
        errors.clear(); pass(5_500)
        assertEquals(DiskSpace(40, 100), page.space("internal")!!.space)
        // A drive that fails is its own trouble: the others are read as often as before.
        broken = "usb2"
        val before = reads()
        pass(50_000)
        assertEquals(before + 10, reads())
        assertEquals(NovaDisk("usb2", null, read = false), page.space("usb2"))
        assertEquals(DiskSpace(40, 100), page.space("internal")!!.space)
        broken = null
        // A refusal is not taken back in seconds.
        errors["storage.getSpace"] = "PERMISSION_DENIED"
        pass(5_000)
        val asked = reads()
        pass(54_000)
        assertEquals(asked, reads())
        pass(7_000)
        assertEquals(asked + 1, reads())
        // The longest wait there is to ask for is not the shortest one kept.
        errors["storage.getSpace"] = """{"code":"RATE_LIMITED","message":"x","retryable":true,"details":{"retry_after_ms":${Long.MAX_VALUE}}}"""
        pass(61_000)
        assertEquals(asked + 2, reads())
        pass(600_000)
        assertEquals(asked + 2, reads())
    }

    // Its request has 10 s to be answered; the others take 0.2 s. They are shown as they come, and no number goes meanwhile.
    @Test
    fun aDiskThatDoesNotAnswerKeepsNoOtherFromShowing() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = ready
        bridge.route = { method, id ->
            val says = answer(method, id)!!
            if (method != "storage.getSpace") says else null.also {
                if (bridge.params.last().getString("disk") != "external") scope.launch(clock) { delay(200); bridge.deliver(says) }
            }
        }
        val page = page()
        page.shown(true); pass(300)
        assertEquals(listOf(NovaDisk("internal", DiskSpace(40, 100)), NovaDisk("usb1", DiskSpace(40, 100))), page.state.value.disks)
        assertEquals(1, page.state.value.readings)
        repeat(600) {
            pass(100)
            assertEquals("after $it", DiskSpace(40, 100), page.space("internal")?.space)
        }
        assertEquals(NovaDisk("external", null, read = false), page.space("external"))
        assertEquals(1, logins())
    }

    // One conversation at a time: an action waits for the login the free space began by itself, and takes nothing from it.
    @Test
    fun anActionWaitsForTheFreeSpacesOwnLogin() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = ready
        manifest[NovaFunction.NOTICES] = off
        val page = page()
        page.shown(true); pass(100)
        val held = mutableListOf<String>()
        bridge.route = { method, id -> if (method == "auth.login") null.also { held += id } else answer(method, id) }
        bridge.drop(); pass(1)
        page.setNotices(true) // for when a NOVA answers
        while (held.isEmpty()) pass(500)
        val connections = bridge.connections
        page.start(); pass(1)
        assertEquals(connections, bridge.connections)
        bridge.route = ::answer
        held.toList().forEach { bridge.deliver(answer("auth.login", it)!!) }
        pass(10_000)
        assertEquals(NovaPanelState.Connected, page.state.value.panel.state)
        assertEquals("""{"schema_version":2,"features":{"notify":true}}""", config())
    }

    // The free space's turn may come only once a code is on the console's screen: a login then would throw the pairing away.
    @Test
    fun aReadingWhoseTurnComesDuringThePairingLeavesItAlone() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = ready
        val late = mutableListOf<Runnable>()
        var busy = false // the threads are all taken: what comes waits
        val threads = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) { if (busy) late += block else clock.dispatch(context, block) }
        }
        val page = page(io = threads)
        page.shown(true); pass(100)
        busy = true
        while (late.isEmpty()) pass(500)
        busy = false
        page.pair(); pass(1)
        assertEquals(NovaStep.EnterCode, page.state.value.step)
        val connections = bridge.connections
        late.forEach { clock.dispatch(clock, it) }; pass(1)
        assertEquals(connections, bridge.connections)
        page.submitCode("482913"); pass(1)
        assertEquals("dev-1", store.credential!!.deviceId)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
    }

    // The page comes back with the question on it, and is still looking for a NOVA when the yes comes.
    @Test
    fun aYesWhileThePageLooksForANovaIsNotLost() {
        bridge.down = silence
        store.credential = pairing
        val page = page(send = true)
        page.shown(false)
        bridge.down = null
        bridge.route = { method, id -> if (method == "auth.login") null else answer(method, id) }
        page.shown(true); pass(1)
        assertTrue(page.state.value.busy && page.state.value.confirms)
        page.connect(lanAccepted = true); pass(1)
        assertFalse(page.state.value.confirms)
        bridge.route = ::answer
        pass(11_000)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain, R.string.nova_connected)
    }

    // A NOVA takes only a few connections: one kept by a page that is gone is one less for the others.
    @Test
    fun aPageThatIsGoneLeavesNoConnection() {
        store.credential = pairing
        val pages = ViewModelStore()
        pages.put("nova", page())
        assertTrue(bridge.open)
        pages.clear()
        assertFalse(bridge.open)
    }

    // They were as old as the session, up to an hour, and shown as of now.
    @Test
    fun theDetailsAreReadAgainWhenOpened() {
        store.credential = pairing
        val page = page()
        assertEquals(5_400_000L, page.state.value.status.uptimeMs)
        bridge.route = { method, id -> if (method == "system.getStatus") success(id, """{"uptime_ms":9000000,"connections":1}""") else answer(method, id) }
        page.readDetails(); pass(1)
        assertEquals(9_000_000L to 1, page.state.value.status.run { uptimeMs to connections })
        // Without an answer what is not known is not shown, and the page goes on.
        bridge.route = { method, id -> if (method == "system.getStatus") null else answer(method, id) }
        page.readDetails(); pass(1)
        assertFalse(page.state.value.busy)
        pass(11_000)
        assertNull(page.state.value.status.uptimeMs)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
        // Closed meanwhile: said by the page itself, and with no NOVA there nothing is asked.
        page.readDetails(); pass(1)
        bridge.down = silence
        bridge.drop(); pass(1)
        page.shows(NovaPanelState.NoAnswer, NovaPanelAction.Connect, R.string.nova_error_unreachable)
        val asked = bridge.methods.size
        page.readDetails(); pass(1)
        assertEquals(asked, bridge.methods.size)
    }

    // An exception that nobody catches would close the app: runTest fails for it.
    @Test
    fun theConsoleGoesWhileTheDetailsAreRead() = runTest(clock) {
        store.credential = pairing
        val page = page()
        assertEquals("11.00", page.state.value.status.firmware)
        bridge.route = { _, _ -> null }
        page.readDetails(); pass(1)
        bridge.down = silence
        bridge.drop(); pass(1)
        assertEquals(R.string.nova_error_unreachable, page.state.value.note?.text)
        assertEquals("11.00", page.state.value.status.firmware)
    }

    @Test
    fun whileTheConsoleIsSilentItAsksLessAndLessAndLogsInAgainByItself() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = ready
        val page = page()
        page.shown(true); pass(100)
        bridge.down = silence
        bridge.drop()
        val before = bridge.connections
        pass(1_000)
        page.shows(NovaPanelState.NoAnswer, NovaPanelAction.Connect, R.string.nova_error_unreachable)
        val at = mutableListOf<Long>()
        repeat(400) { val was = bridge.connections; pass(500); if (bridge.connections > was) at += clock.scheduler.currentTime }
        val pauses = at.zipWithNext { a, b -> (b - a) / 1_000 }
        assertEquals("$at", listOf(5L, 10L, 20L, 40L, 60L), pauses.take(5))
        assertTrue(bridge.connections - before <= 8)
        page.shows(NovaPanelState.NoAnswer, NovaPanelAction.Connect, R.string.nova_error_unreachable)
        bridge.down = null
        pass(61_000)
        page.shows(NovaPanelState.Connected, NovaPanelAction.CheckAgain)
        assertEquals(2, logins())
        // Back, but it no longer knows this TV: said once, never asked again.
        bridge.drop()
        errors["auth.login"] = "UNAUTHENTICATED"
        pass(600_000)
        assertEquals(3, logins())
        page.shows(NovaPanelState.Failed, NovaPanelAction.Pair, R.string.nova_error_unpaired)
        assertEquals(emptyList<NovaDisk>(), page.state.value.disks)

        // The same for someone who turned the free space on themselves: the choice outlives the refusal, the asking does not.
        page.shown(false)
        errors.clear()
        val chosen = page()
        chosen.shown(true); chosen.setDiskSpace(true); pass(100)
        assertEquals(4, logins())
        bridge.drop()
        errors["auth.login"] = "UNAUTHENTICATED"
        pass(600_000)
        assertTrue(chosen.state.value.spaceOn)
        assertEquals(5, logins())
        chosen.shows(NovaPanelState.Failed, NovaPanelAction.Pair, R.string.nova_error_unpaired)
    }

    @Test
    fun aConsoleThatTakesTheConnectionAndSaysNoMoreIsNoAnswer() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = ready
        val page = page()
        page.shown(true); pass(100)
        bridge.route = { method, id -> if (method == "auth.login") null else answer(method, id) }
        bridge.drop(); pass(1_000)
        while (logins() < 2) pass(500)
        pass(11_000)
        page.shows(NovaPanelState.NoAnswer, NovaPanelAction.Connect, R.string.nova_error_unreachable)
    }

    // Regression: it asked for a login every 5 s, with no pairing to log in with.
    @Test
    fun withoutAPairingTheFreeSpaceIsNotLookedFor() {
        store.credential = pairing
        manifest[NovaFunction.SPACE] = ready
        val page = page()
        page.shown(true); pass(100)
        page.forget(); pass(1)
        val connections = bridge.connections
        page.setDiskSpace(true); pass(60_000)
        assertEquals(connections, bridge.connections)
    }

    // Regression: a yes given while the page was at something else, begun by itself, did nothing and said nothing.
    @Test
    fun forgettingWaitsForWhatIsUnderWay() {
        store.credential = pairing
        val page = page()
        page.start()
        assertTrue(page.state.value.busy)
        page.forget(); pass(1)
        assertNull(store.credential)
        page.shows(NovaPanelState.NotConnected, NovaPanelAction.Pair, R.string.nova_forgotten)
    }

    @Test
    fun forgettingIsOnThisTvOnly() {
        store.credential = pairing
        manifest[NovaFunction.NOTICES] = ready
        granted = notify
        val page = page()
        page.setNotices(true); pass(1)
        page.forget(); pass(1)
        assertNull(store.credential)
        page.shows(NovaPanelState.NotConnected, NovaPanelAction.Pair, R.string.nova_forgotten)
        assertEquals(NovaChoices(), NovaChoiceStore.create(context).load(Ps5.id))
        assertEquals("""{"schema_version":2}""", config())
        assertFalse(bridge.methods.any { "revoke" in it })
    }

    // While something runs nothing else starts, and only what has touched nothing can be cancelled.
    @Test
    fun oneThingAtATime() {
        bridge.down = silence
        val page = page()
        bridge.down = null
        bridge.route = { _, _ -> null } // it answers the hello and nothing more
        store.credential = pairing
        page.start(); pass(1)
        page.shows(NovaPanelState.Working, NovaPanelAction.None)
        val connections = bridge.connections
        val asked = hen.web.asked.size
        page.connect(lanAccepted = true); page.reconnect(); page.pair(); page.start(); pass(1)
        assertEquals(connections, bridge.connections)
        assertEquals(asked, hen.web.asked.size) // GitHub neither
        assertNull(page.state.value.stage)
        pass(11_000)
        page.shows(NovaPanelState.Failed, NovaPanelAction.CheckAgain, R.string.nova_error_unreachable)
        assertEquals(NovaStage.entries.size, NovaStage.entries.map { it.message }.toSet().size)
    }

    // The page was closed and opened again while Connect ran: the question about the settings comes there, and so does its answer.
    @Test
    fun theAnswerOnAPageOpenedDuringConnectGoesOnWithIt() {
        store.credential = pairing
        bridge.down = silence
        val before = """{"schema_version":2,"log":"old"}"""
        disk.file(NovaConfig.PATH, before).file("${NovaConfig.PATH}.orbislink-backup", """{"schema_version":2,"log":"mine"}""")
        val setup = setup()
        val asks = page(setup)
        asks.viewModelScope.cancel()
        val left = page(setup)
        left.connect(lanAccepted = true)
        assertTrue(setup.job.value is NovaJob.Running)
        left.viewModelScope.cancel()
        val page = page(setup)
        assertTrue("${page.state.value}", page.state.value.settingsDiffer)
        page.answer(NovaConfigChoice.KeepThere); clock.scheduler.runCurrent()
        assertTrue("${page.state.value}", setup.job.value is NovaJob.Running)
    }
}
