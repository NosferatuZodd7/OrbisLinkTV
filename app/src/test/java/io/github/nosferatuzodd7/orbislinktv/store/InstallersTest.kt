package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.UnlockProbe
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The three installers against the replies in OrbisLink's fixtures (tests/fixtures/providers; every value made up), and the server. */
@RunWith(RobolectricTestRunner::class) // org.json
class InstallersTest {
    private val open = mutableListOf<AutoCloseable>()

    @After fun tearDown() = open.forEach { it.close() }

    private var replies = mapOf<String, Pair<Int, String>>()
    private val port = FakeInstallerPort { call, _ -> replies[call] ?: (404 to "not found") }.also { open += it }
    private fun http() = ConsoleHttp("127.0.0.1", port.port)

    @Test
    fun rpiInstallsFollowsAndUninstalls() {
        val rpi = RpiInstaller(http())
        replies = mapOf(
            "POST /api/is_exists" to (200 to """{ "status": "success", "exists": "true", "size": 0x1A2B3C }"""),
            "POST /api/install" to (200 to """{ "status": "success", "task_id": 0x1F, "title": "Example Game" }"""),
            "POST /api/get_task_progress" to (200 to """{ "status": "success", "bits": 0x1, "error": 0, "length": 0x100000, "transferred": 0x80000, "length_total": 0x100000, "transferred_total": 0x80000 }"""),
            "POST /api/uninstall_patch" to (200 to """{ "status": "fail", "error_code": 0x80FF1234 }"""),
            "POST /api/uninstall_game" to (200 to """{ "status": "success" }"""),
            "POST /api/stop_task" to (200 to """{ "status": "success" }"""),
            "POST /api/unregister_task" to (200 to """{ "status": "success" }"""),
        )
        rpi.check()
        assertEquals("127.0.0.1", rpi.local!!.hostAddress)
        assertEquals("31", rpi.install("http://192.0.2.10:8765/f/abc/LAPY00000.pkg"))
        assertEquals("""{ "type": "direct", "packages": ["http://192.0.2.10:8765/f/abc/LAPY00000.pkg"] }""", port.asked.last().second)
        assertEquals(InstallStep(false, 0x80000, 0x100000), rpi.progress("31"))
        rpi.uninstall("LAPY00000") // a patch it has not got is no failure
        assertEquals(listOf("POST /api/uninstall_patch", "POST /api/uninstall_game"), port.asked.takeLast(2).map { it.first })
        assertTrue(rpi.stop("31"))
        assertEquals(listOf("POST /api/stop_task", "POST /api/unregister_task"), port.asked.takeLast(2).map { it.first })
    }

    @Test
    fun rpisRefusalsAreTypedAndAForeignAnswerIsNotTrusted() {
        val rpi = RpiInstaller(http())
        fun onInstall(body: String) = failureOf { replies = mapOf("POST /api/install" to (200 to body)); rpi.install("http://192.0.2.10/x") }
        assertEquals(StoreFailure.NoSpace, onInstall("""{ "status": "fail", "error_code": 0x8002001C }"""))
        assertEquals(StoreFailure.TaskLeft, onInstall("""{ "status": "fail", "error_code": 0x80990015 }"""))
        assertEquals(StoreFailure.Refused, onInstall("""{ "status": "fail", "error": "example error text" }"""))
        assertEquals(StoreFailure.InstallerChanged, onInstall("<html></html>"))
        replies = mapOf("POST /api/get_task_progress" to (200 to """{ "status": "success", "error": -2137456619, "length_total": 1 }"""))
        assertEquals(StoreFailure.TaskLeft, failureOf { rpi.progress("7") }) // 0x80990015, signed
        replies = mapOf("POST /api/get_task_progress" to (200 to """{ "status": "fail", "error_code": 0x80990001 }"""))
        assertNull(rpi.progress("7")) // the task is gone
    }

    @Test
    fun nexhenTakesAPathAndIsFollowedByItsOwnId() {
        val nexhen = NexhenInstaller(http())
        val path = "/data/orbislink/staging/PPSA99999.pkg"
        fun items(vararg items: String) = mapOf("GET /state" to (200 to items.joinToString(",", """{"deleteAfter":false,"items":[""", "]}")))
        fun item(id: Int, state: String, pct: Double, msg: String = "") = """{"id":$id,"label":"x.pkg","target":"$path","state":"$state","sent":0,"size":0,"pct":$pct,"msg":"$msg"}"""
        replies = items() + ("POST /api/install" to (200 to """{"status":"success","message":"Queued","already_queued":false}"""))
        nexhen.check()
        nexhen.install(path)
        // To the letter as the PC's, which was seen working; nexHEN 1.50 also undoes "\/".
        assertEquals("""{"target":"$path"}""", port.asked.last().second)
        assertTrue(port.heads.none { "Origin" in it }) // nexHEN refuses it

        replies = items(item(6, "done", 100.0), item(7, "installing", 37.5)) // 6 is an earlier try
        assertEquals(InstallStep(false, percent = 37.5), nexhen.progress(path))
        replies = items("""{"id":7,"state":"verifying","pct":80.0}""", item(8, "error", 0.0))
        assertFalse(nexhen.progress(path)!!.finished) // a state it did not have before
        replies = items(item(7, "done", 100.0))
        assertTrue(nexhen.progress(path)!!.finished)
        replies = items(item(7, "error", 0.0, "install failed 0x80990085"))
        assertEquals(StoreFailure.NoSpace, failureOf { nexhen.progress(path) })
        replies = items()
        assertNull(nexhen.progress(path))
        val still = items(item(7, "installing", 37.5, "Cancelling..."))
        replies = still + ("POST /cancel?id=7" to still.getValue("GET /state")) + ("POST /remove?id=7" to still.getValue("GET /state"))
        assertFalse(nexhen.stop(path)) // told, and not over yet
        replies = replies + ("POST /remove?id=7" to items().getValue("GET /state"))
        assertTrue(nexhen.stop(path))
        assertEquals(listOf("POST /cancel?id=7", "POST /remove?id=7"), port.asked.takeLast(2).map { it.first })

        replies = mapOf("POST /api/install" to (400 to """{"status":"fail","error":"example refusal text"}"""))
        assertEquals("example refusal text", (runCatching { nexhen.install(path) }.exceptionOrNull() as StoreException).detail)
        replies = mapOf("GET /state" to (200 to "<html></html>"))
        assertEquals(StoreFailure.InstallerChanged, failureOf { nexhen.check() })
    }

    @Test
    fun etahenTakesAFormAndAnswersInWords() {
        val dpi = EtahenInstaller(http())
        replies = mapOf(
            "GET /" to (200 to "<html><head><title>etaHEN DPIv2</title></head><body></body></html>"),
            "POST /" to (200 to "SUCCESS: Direct install console Task started for URL: /data/orbislink/staging/PPSA99999.pkg"),
        )
        dpi.check()
        dpi.install("/data/orbislink/staging/PPSA99999.pkg")
        assertEquals("url=%2Fdata%2Forbislink%2Fstaging%2FPPSA99999.pkg", port.asked.last().second)
        replies = mapOf("POST /" to (200 to "FAILED: Install failed with error SCE_BGFT_ERROR_TASK_DUPLICATED, code -2137456619 (0x80990015) for URL: /data/x.pkg"))
        assertEquals(StoreFailure.TaskLeft, failureOf { dpi.install("/data/x.pkg") })
        replies = mapOf("POST /" to (200 to "OK"))
        assertEquals(StoreFailure.InstallerChanged, failureOf { dpi.install("/data/x.pkg") })
    }

    private fun phase(name: String, error: String = "") =
        200 to """{"phase":"$name","loaded":0,"total":0,"speed_bps":0,"content_id":"","title":"","error":"$error","has_staged_file":false}"""

    /** What an install ends in when the payload gives [answers], the last one for ever; [lost]: these requests, counted from 0, get none. */
    private fun prospero(vararg answers: Pair<Int, String>, lost: (Int) -> Boolean = { false }, before: (Int) -> Unit = {}): Result<String> {
        var clock = 0L
        port.asked.clear()
        return FakeInstallerPort { call, body -> port.asked += call to body; answers[minOf(port.asked.lastIndex, answers.lastIndex)] }.use {
            it.missing = { if (lost(port.asked.lastIndex)) 5 else 0 }
            var asks = 0
            val http = ConsoleHttp("127.0.0.1", it.port).apply { opened = { before(asks++) } }
            runCatching { ProsperoInstaller(http, sleep = { ms -> clock += ms }, now = { clock }).install("/data/x.pkg") }
        }
    }
    private fun Result<String>.failed() = exceptionOrNull() as StoreException
    private val taken = 200 to """{"ok":true,"started":true}"""

    @Test
    fun prosperoTakesAPathAndIsFollowedUntilTheConsoleHasIt() {
        assertEquals("/data/x.pkg", prospero(taken, phase("idle"), phase("installing"), phase("queued")).getOrThrow())
        assertEquals(listOf("POST /api/pkg/install", "GET /api/pkg/status", "GET /api/pkg/status", "GET /api/pkg/status"), port.asked.map { it.first })
        assertEquals("""{"path":"/data/x.pkg"}""", port.asked.first().second)
        assertEquals(StoreFailure.TaskLeft, prospero(taken, phase("error", "the PKG service could not queue the install (error:install:0x80990015)")).failed().failure)
        for (nothing in listOf("", " ", "\\u202E\\n")) assertEquals("?", prospero(taken, phase("error", nothing)).failed().detail) // refused, and without a word
        assertEquals("example words", prospero(400 to """{"error":"example\u202E words"}""").failed().detail)
        assertEquals(StoreFailure.InstallerBusy, prospero(409 to """{"error":"a PKG install is already in progress"}""").failed().failure)
        assertEquals(1, port.asked.size) // who waits is the job, which can be stopped
        for (other in listOf(200 to "OK", 200 to """{"ok":false}""", 500 to "", 500 to "[".repeat(300_000))) assertEquals(StoreFailure.InstallerChanged, prospero(other).failed().failure)
        // Two minutes at most, and then it is followed by its size on the console.
        assertEquals("/data/x.pkg", prospero(taken, phase("installing")).getOrThrow())
        assertEquals(301, port.asked.size)
    }

    // It took the request, so the console may be reading the file: none of these is a refusal, which would delete it.
    @Test
    fun onceProsperoTookAPackageOnlyItsOwnRefusalOfItIsOne() {
        assertEquals("/data/x.pkg", prospero(taken, 200 to "<html></html>").getOrThrow())
        // One lost answer says nothing; several are a payload that was closed, and nothing else gives the console the package.
        assertEquals("/data/x.pkg", prospero(taken, phase("installing"), phase("installing"), phase("queued"), lost = { it in 1..2 }).getOrThrow())
        assertEquals(StoreFailure.ProsperoSilent, prospero(taken, phase("installing"), lost = { it > 0 }).failed().failure)
        // Whoever it was that could not tell who is at the address, the file was already handed over.
        assertEquals("/data/x.pkg", prospero(taken, phase("installing"), before = { if (it > 0) throw StoreException(StoreFailure.ConsoleLost) }).getOrThrow())
        assertEquals(StoreFailure.ConsoleLost, prospero(taken, before = { throw StoreException(StoreFailure.ConsoleLost) }).failed().failure)
        // Another device's install came after it, and was refused.
        val own = 200 to phase("installing").second.replace(""""title":""""", """"title":"Jogo de Exemplo"""")
        val others = 200 to phase("error", "0x80990015").second.replace(""""title":""""", """"title":"Another"""")
        assertEquals("/data/x.pkg", prospero(taken, phase("idle"), own, others).getOrThrow())
        assertEquals(StoreFailure.TaskLeft, prospero(taken, own, phase("error", "0x80990015")).failed().failure)
    }

    @Test
    fun aSilentPortSaysWhatToTurnOn() {
        port.close()
        assertEquals(StoreFailure.RpiClosed, failureOf { RpiInstaller(http()).check() })
        for (installer in listOf(RpiInstaller(http()), NexhenInstaller(http()))) assertFalse(installer.stop("7"))
        assertEquals(StoreFailure.NexhenSilent, failureOf { NexhenInstaller(http()).check() })
        assertEquals(StoreFailure.DpiOff, failureOf { EtahenInstaller(http()).check() })
        assertEquals(StoreFailure.ProsperoSilent, failureOf { ProsperoInstaller(http()).check() })
    }

    // A task's number may lack its last digits, a refusal its code: neither is taken at its word.
    @Test
    fun anAnswerCutShortIsNoAnswer() {
        port.missing = { 5 }
        replies = mapOf(
            "POST /api/install" to (200 to """{ "status": "success", "task_id": 0x1"""),
            "POST /" to (200 to "FAILED: "),
            "GET /state" to (200 to """{"items":[]}"""),
        )
        assertEquals(StoreFailure.RpiClosed, failureOf { RpiInstaller(http()).install("http://192.0.2.10/x") })
        assertEquals(StoreFailure.DpiOff, failureOf { EtahenInstaller(http()).install("/data/x.pkg") })
        assertEquals(StoreFailure.NexhenSilent, failureOf { NexhenInstaller(http()).progress("/data/x.pkg") })
    }

    /** A connection may wait for seconds, for whoever gets the address meanwhile: who is there is asked once it is open, before a word of the request. */
    @Test
    fun whoIsThereIsAskedWithTheConnectionOpen() {
        ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 2_000
            var there: Socket? = null
            val http = ConsoleHttp("127.0.0.1", server.localPort).apply {
                opened = { there = server.accept(); throw StoreException(StoreFailure.ConsoleLost) }
            }
            assertEquals(StoreFailure.ConsoleLost, assertThrows(StoreException::class.java) { RpiInstaller(http).uninstall("LAPY00000") }.failure)
            assertEquals(-1, there!!.use { it.getInputStream().read() })
        }
    }

    // ── which of them answers ───────────────────────────────────────────────────

    private val ps4 = Console("A1B2C3D4E5F6", "PS4 Sala", "127.0.0.1", ConsoleState.Ready, isPs5 = false, systemVersion = "09000000")
    private val queue = """{"deleteAfter":false,"items":[{"id":7,"label":"x.pkg","state":"done"}]}"""
    private val exists = """{ "status": "success", "exists": "true", "size": 0x1A2B3C }"""

    /** Who answers on [console], and the ports asked. */
    private fun answering(console: Console, readMs: Int = 5_000): Pair<PackageInstaller?, List<Int>> {
        val ports = mutableListOf<Int>()
        return answeringInstaller(console) {
            ports += it.port
            ConsoleHttp("127.0.0.1", port.port, 2_000, readMs)
        } to ports.distinct()
    }

    @Test
    fun aPs4sInstallerIsTheOneThatAnswersInItsOwnForm() {
        replies = mapOf("GET /state" to (200 to queue))
        assertEquals(PackageInstaller.NexhenPs4 to listOf(12800), answering(ps4))
        replies = mapOf("GET /state" to (200 to """{"deleteAfter":false,"items":[]}"""))
        assertEquals(PackageInstaller.NexhenPs4, answering(ps4).first)
        for (reply in listOf(exists, """{ "status": "success", "exists": "false" }""", """{ "status": "fail", "error_code": 0x80990015 }""", """{ "status": "fail", "error": "example" }""")) {
            replies = mapOf("POST /api/is_exists" to (200 to reply))
            port.asked.clear()
            assertEquals(reply, PackageInstaller.Rpi to listOf(12800), answering(ps4)) // never 9090, where a payload loader may listen
            assertEquals(listOf("GET /state" to "", "POST /api/is_exists" to """{ "title_id": "CUSA00000" }"""), port.asked) // readings only, once each
        }
    }

    @Test
    fun aPs5sInstallerIsTheOneThatAnswersInItsOwnForm() {
        val ps5 = ps4.copy(isPs5 = true)
        replies = mapOf("GET /state" to (200 to queue))
        assertEquals(PackageInstaller.NexhenPs5 to listOf(12800, 9090), answering(ps5))
        replies = mapOf("GET /" to (200 to "<html><head><title>etaHEN DPIv2</title></head></html>"))
        assertEquals(PackageInstaller.EtahenDpi2 to listOf(12800), answering(ps5))
        replies = mapOf("GET /" to (500 to "etaHEN DPIv2"))
        assertNull(answering(ps5).first)
        replies = mapOf("GET /" to (200 to "<html><head><title>OnionHEN Package Installer</title></head><body>DPIv2</body></html>"))
        assertEquals(PackageInstaller.OnionhenPage, answering(ps5).first) // who runs, not an installer: it takes files from a browser, no address and no path
        assertEquals(StoreFailure.OnionhenPage, assertThrows(StoreException::class.java) { Installer.of(PackageInstaller.OnionhenPage, ConsoleHttp("127.0.0.1", port.port)) }.failure)
        replies = mapOf("GET /" to (500 to "<title>OnionHEN Package Installer</title>"))
        assertNull(answering(ps5).first)
        replies = mapOf("GET /" to (200 to "<html><head><title>Another page</title></head><body>DPIv2 for OnionHEN</body></html>"))
        assertNull(answering(ps5).first)
        replies = mapOf("POST /api/is_exists" to (200 to exists))
        port.asked.clear()
        assertNull(answering(ps5).first)
        assertTrue(port.asked.none { "is_exists" in it.first })
    }

    // A payload any jailbreak may run, so the last one asked; where OnionHEN's page answers, that still says who runs.
    @Test
    fun prosperoManagerInstallsOnlyWhereNoJailbreaksOwnInstallerDoes() {
        val ps5 = ps4.copy(isPs5 = true)
        val prospero = "GET /api/pkg/status" to phase("idle")
        val dpi = "GET /" to (200 to "<html><head><title>etaHEN DPIv2</title></head></html>")
        val page = "GET /" to (200 to "<html><head><title>OnionHEN Package Installer</title></head></html>")
        replies = mapOf(prospero)
        assertEquals(PackageInstaller.Prospero to listOf(12800, 9090, 7070), answering(ps5))
        assertEquals(null to listOf(12800), answering(ps4))
        replies = mapOf(prospero, page)
        assertEquals(PackageInstaller.ProsperoUnderOnionhen, answering(ps5).first)
        replies = mapOf(prospero, dpi)
        assertEquals(PackageInstaller.EtahenDpi2 to listOf(12800), answering(ps5))
        replies = mapOf(prospero, "GET /state" to (200 to queue))
        assertEquals(PackageInstaller.NexhenPs5 to listOf(12800, 9090), answering(ps5))
        for (other in listOf(200 to "{}", 200 to """{"phase":1}""", 200 to "<html>phase</html>", 404 to phase("idle").second)) {
            replies = mapOf("GET /api/pkg/status" to other)
            assertNull("$other", answering(ps5).first)
        }
    }

    // etaHEN's other installer may listen there, and show a notification on the console at each connection.
    @Test
    fun aPs5IsNotAskedOn9090WhereEtahenOrOnionhenIsKnownToRunUnlessNexhenMay() {
        val ps5 = ps4.copy(isPs5 = true)
        fun asked(greeting: String?, at: Int, vararg folders: String, read: Boolean = true): Pair<String?, Boolean> {
            val ports = CopyOnWriteArrayList<Int>()
            val found = UnlockProbe({ it, mayBeNexhen -> answeringInstaller(it, mayBeNexhen) { kind -> ports += kind.port; ConsoleHttp("127.0.0.1", port.port) } }) { _, asks ->
                if (asks == at && greeting != null) greeting to folders.map { FtpEntry(it, "/data/$it", isDirectory = true) }.takeIf { read } else null
            }.probe(ps5)
            return (found as? Unlock.Hen)?.name to (9090 in ports)
        }
        assertEquals("etaHEN" to false, asked("220 etaHEN FTP", 2121, "nexHEN"))
        assertEquals("etaHEN" to false, asked("220 etaHEN FTP", 1337, "nexHEN"))
        assertEquals("etaHEN" to false, asked("220 Service is ready", 1337, "etaHEN"))
        assertEquals("etaHEN" to false, asked("220 Service is ready", 1337))
        assertEquals("OnionHEN" to false, asked("220 Service is ready", 1337, "OnionHEN"))
        assertEquals("etaHEN" to true, asked("220 Service is ready", 1337, "etaHEN", "nexHEN")) // it did not answer
        replies = mapOf("GET /" to (200 to "<html><head><title>etaHEN DPIv2</title></head></html>"))
        assertEquals("etaHEN" to false, asked(null, 0))
        assertEquals("etaHEN" to false, asked("220 Service is ready", 1337, "etaHEN", "nexHEN"))
        replies = mapOf("GET /" to (200 to "<html><head><title>OnionHEN Package Installer</title></head></html>"))
        assertEquals("OnionHEN" to false, asked("220 Service is ready", 1337, "etaHEN", "OnionHEN"))
        // Where nothing says so nexHEN may run, whatever was left in /data; on 1337, another's FTP server, when its folder is there or nobody knows.
        replies = mapOf("GET /state" to (200 to queue))
        assertEquals("nexHEN" to true, asked("220 ftpsrv.elf", 2121, "etaHEN", "nexHEN"))
        for (left in listOf(emptyArray(), arrayOf("etaHEN"), arrayOf("OnionHEN"))) assertEquals("nexHEN" to true, asked("220 Service is ready", 1337, "nexHEN", *left))
        assertEquals("nexHEN" to true, asked("220 Service is ready", 1337, read = false))
        assertEquals("nexHEN" to true, asked(null, 0))
    }

    @Test
    fun whatIsNotAnInstallersOwnAnswerIsNone() {
        val page = "<html><script>x = {\"status\": \"success\", \"exists\": 1, \"items\": []}</script></html>"
        val padding = " ".repeat(2 shl 20)
        for (reply in listOf(
            page, "", "[]", "{}", """{"items":{}}""", """{"items":[1]}""", """{"items":[{"state":"done"}]}""", """{"items":[{"id":"7","state":"done"}]}""",
            """{"items":[{"id":0x7,"state":"done"}]}""", """{"items":[{"id":7,"state":done}]}""", """{"items":[]} more""", """{"items":[""", queue.dropLast(1) + padding + "}", """{"items":""" + "[".repeat(400_000) + "]".repeat(400_000) + "}",
        )) {
            replies = mapOf("GET /state" to (200 to reply))
            assertNull(reply.take(60), answering(ps4).first)
        }
        for (reply in listOf("""{"items":""" + "[".repeat(400_000) + "]".repeat(400_000) + "}", "/", """{"items":["\uZZZZ"]}""")) {
            replies = mapOf("GET /state" to (200 to reply))
            assertEquals(StoreFailure.InstallerChanged, failureOf { NexhenInstaller(http()).check() }) // not a crash of the job that asks
        }
        replies = mapOf("GET /state" to (404 to queue))
        assertNull(answering(ps4).first)
        for (reply in listOf(page, "", """{ "status": "ok" }""", """{ "status": "success" }""", """{ "status": "success", "exists": "true"""", exists.dropLast(1) + padding + "}")) {
            replies = mapOf("POST /api/is_exists" to (200 to reply))
            assertNull(reply.take(60), answering(ps4).first)
        }
        port.missing = { 5 }
        replies = mapOf("GET /state" to (200 to queue), "POST /api/is_exists" to (200 to exists))
        assertNull(answering(ps4).first)
        port.close()
        assertEquals(null to listOf(12800), answering(ps4)) // still not 9090
    }

    // A byte now and then is not an answer either: the limit is for all of it.
    @Test
    fun aSlowAnswerEndsAtTheLimit() {
        port.drips = true
        replies = mapOf("GET /state" to (200 to queue), "POST /api/is_exists" to (200 to exists))
        val begun = System.nanoTime()
        assertNull(answering(ps4, readMs = 400).first)
        assertTrue((System.nanoTime() - begun) / 1_000_000 < 3_000)
    }

    // One connection and one answer of each port at most: a PS4's is not asked again once it did not answer in time.
    @Test
    fun aPortThatTakesTheConnectionAndSaysNothingIsWaitedForOnce() {
        ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { mute ->
            for (console in listOf(ps4, ps4.copy(isPs5 = true))) {
                val begun = System.nanoTime()
                assertNull(answeringInstaller(console) { ConsoleHttp("127.0.0.1", mute.localPort, 2_000, 1_500) })
                val ms = (System.nanoTime() - begun) / 1_000_000
                assertTrue("$ms ms", ms in if (console.isPs5) 4_400..5_900 else 1_400..2_700)
            }
        }
    }

    // ── the staged file, for the installer that only takes addresses ─────────────

    private val loopback = InetAddress.getByName("127.0.0.1")
    private val content = ByteArray(10_000) { (it % 251).toByte() }
    private val path = "/data/orbislink/staging/LAPY00000.pkg"
    private fun server(console: InetAddress = loopback) =
        StagedFileServer(FakeConsole().file(path, content), path, content.size.toLong(), console, loopback).also { open += it }

    private fun ask(server: StagedFileServer, vararg headers: String, method: String = "GET", route: String? = null): Pair<List<String>, ByteArray> {
        val port = server.url.substringAfter("127.0.0.1:").substringBefore('/').toInt()
        return Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 5_000
            val target = route ?: ("/" + server.url.substringAfter("//").substringAfter('/'))
            socket.getOutputStream().write((listOf("$method $target HTTP/1.1", "Host: x") + headers).joinToString("\r\n", postfix = "\r\n\r\n").toByteArray())
            val input = socket.getInputStream().buffered()
            (ConsoleHttp.readHead(input) ?: emptyList()) to input.readBytes()
        }
    }

    @Test
    fun theServerAnswersRangesAsThePcsDoes() {
        val server = server()
        val (whole, bytes) = ask(server)
        assertEquals("HTTP/1.1 200 OK", whole.first())
        assertTrue(bytes.contentEquals(content))
        assertEquals("bytes", ConsoleHttp.headerOf(whole, "Accept-Ranges"))
        for ((range, expected) in listOf("bytes=10-19" to 10..19, "bytes=9990-" to 9_990..9_999, "BYTES=-5" to 9_995..9_999, "bytes=9000-99999, 1-2" to 9_000..9_999)) {
            val (head, part) = ask(server, "Range: $range")
            assertEquals("HTTP/1.1 206 Partial Content", head.first())
            assertEquals("bytes ${expected.first}-${expected.last}/10000", ConsoleHttp.headerOf(head, "Content-Range"))
            assertTrue(part.contentEquals(content.sliceArray(expected)))
        }
        for (range in listOf("bytes=10000-", "bytes=-0", "bytes=9-1")) assertEquals("HTTP/1.1 416 Range Not Satisfiable", ask(server, "Range: $range").first.first())
        for (range in listOf("bytes=-", "bytes=a-b", "lines=1-2")) assertEquals("HTTP/1.1 400 Bad Request", ask(server, "Range: $range").first.first())
        val (head, nothing) = ask(server, method = "HEAD")
        assertEquals("10000", ConsoleHttp.headerOf(head, "Content-Length"))
        assertEquals(0, nothing.size)
        assertEquals("HTTP/1.1 405 Method Not Allowed", ask(server, method = "POST").first.first())
    }

    @Test
    fun theServerKnowsOnlyItsOwnPathAndItsOwnConsole() {
        val server = server()
        assertTrue(Regex("http://127\\.0\\.0\\.1:\\d+/f/[0-9a-f]{32}/LAPY00000\\.pkg").matches(server.url))
        for (route in listOf("/", "/f/${"0".repeat(32)}/LAPY00000.pkg", path)) assertEquals("HTTP/1.1 404 Not Found", ask(server, route = route).first.first())
        assertEquals(0L, server.served)
        val other = server(console = InetAddress.getByName("192.0.2.31"))
        assertEquals(0, runCatching { ask(other).first.size }.getOrDefault(0)) // closed without a word
    }

    @Test
    fun closingTheServerEndsWhatItWasServing() {
        val server = server()
        Socket("127.0.0.1", server.url.substringAfter("127.0.0.1:").substringBefore('/').toInt()).use { waiting ->
            waiting.soTimeout = 5_000
            ask(server) // answered after it: the one waiting is in
            server.close()
            assertEquals(-1, waiting.getInputStream().read())
        }
    }

    @Test
    fun bytesAskedForTwiceCountOnce() {
        val server = server()
        ask(server, "Range: bytes=0-99")
        ask(server, "Range: bytes=50-149")
        ask(server, "Range: bytes=1000-1099")
        assertEquals(250L, server.served)
        ask(server, "Range: bytes=150-999")
        assertEquals(1_100L, server.served)
    }
}

/** A console's installer: [answer] gives (status, body) for "METHOD /path" and the request's body. Keeps what it was asked. */
class FakeInstallerPort(host: String = "127.0.0.1", port: Int = 0, private val answer: (String, String) -> Pair<Int, String>) : AutoCloseable {
    private val socket = ServerSocket(port, 8, InetAddress.getByName(host))
    val port get() = socket.localPort
    val asked = CopyOnWriteArrayList<Pair<String, String>>()
    val heads = CopyOnWriteArrayList<String>()

    /** How many bytes of the answer to "METHOD /path" are promised and never sent. */
    @Volatile var missing: (String) -> Int = { 0 }

    /** The answers come a byte every 100 ms. */
    @Volatile var drips = false

    private val server = thread(isDaemon = true) {
        while (true) {
            val client = try { socket.accept() } catch (_: IOException) { return@thread }
            client.use {
                val input = it.getInputStream().buffered()
                val lines = ConsoleHttp.readHead(input) ?: return@use
                heads += lines.joinToString("\n")
                val body = ByteArray(ConsoleHttp.headerOf(lines, "Content-Length")?.toInt() ?: 0).also { b -> var n = 0; while (n < b.size) n += input.read(b, n, b.size - n) }.decodeToString()
                val call = lines.first().substringBeforeLast(' ')
                asked += call to body
                val (status, reply) = answer(call, body)
                val bytes = "HTTP/1.1 $status X\r\nContent-Length: ${reply.toByteArray().size + missing(call)}\r\n\r\n$reply".toByteArray()
                // One that is told no more closes: the rest is not written.
                runCatching { if (drips) bytes.forEach { b -> it.getOutputStream().write(b.toInt()); Thread.sleep(100) } else it.getOutputStream().write(bytes) }
            }
        }
    }

    override fun close() {
        socket.close()
        server.join(5_000) // until then the port still answers
    }
}
