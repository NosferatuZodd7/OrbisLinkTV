// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.ConsoleFiles
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadTransport
import java.io.ByteArrayOutputStream
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the apps at work on one console tell each other. activity_cases.tsv is the PC app's file too, byte for byte; its head says what each column is. */
@RunWith(RobolectricTestRunner::class) // org.json
class ConsoleActivityTest {
    private val table = javaClass.getResource("/activity_cases.tsv")!!.readBytes()

    private fun job(n: Int, state: String = "sending", title: String = "A", paths: List<String> = emptyList()) =
        ActivityJob(id(n), "install_pkg", "tv", state, title, percent = 7, bytes = 1, paths = paths)

    private fun id(n: Int) = "%016x".format(n)
    private fun file(by: String, count: Long, vararg jobs: ActivityJob, run: String = "c41b09e2", history: List<ActivityJob> = emptyList()) =
        ConsoleActivity.write(by, run, count, jobs.toList(), history)

    private fun read(by: String, bytes: ByteArray) = ConsoleActivity.read(by, bytes) as ConsoleActivity

    // ---- The format ----

    /** %HH is a byte, %*N(x) is x N times. */
    private fun unescaped(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        var at = 0
        for (code in Regex("%(?:\\*(\\d+)\\(([^)]*)\\)|([0-9A-F]{2}))").findAll(text)) {
            out.write(text.substring(at, code.range.first).toByteArray())
            val (times, what, byte) = code.destructured
            if (byte.isNotEmpty()) out.write(byte.toInt(16)) else unescaped(what).let { one -> repeat(times.toInt()) { out.write(one) } }
            at = code.range.last + 1
        }
        out.write(text.substring(at).toByteArray())
        return out.toByteArray()
    }

    private fun ids(jobs: List<ActivityJob>) = jobs.joinToString(",") { it.id }.ifEmpty { "-" }

    @Test
    fun everyCaseReadsAsTheTableSays() {
        val lines = table.decodeToString().lines().filter { it.isNotEmpty() && !it.startsWith("#") }.map { it.split('\t') }
        val names = lines.first()
        for (line in lines.drop(1)) {
            assertEquals(line[0], names.size, line.size)
            val case = names.zip(line).toMap()
            val name = unescaped(case.getValue("name")).decodeToString()
            val content = unescaped(case.getValue("content"))
            val by = ActivityReader.device(name)
            val reading = by?.let { ConsoleActivity.read(it, content) }
            val read = reading as? ConsoleActivity
            val one = read?.jobs?.firstOrNull()
            val first = one?.run { (listOf(op, from, state, why.orEmpty(), title, titleId, percent, bytes, target) + paths).joinToString("|") } ?: "-"
            val kind = when (reading) { null -> "never"; ActivityReading.Newer -> "newer"; ActivityReading.Damaged -> "damaged"; is ConsoleActivity -> "ok" }
            assertEquals(
                line[0],
                line.drop(3).dropLast(1) + unescaped(case.getValue("first")).decodeToString(),
                listOf(kind) + listOf(read?.run, read?.count, read?.more).map { it?.toString() ?: "-" } + ids(read?.jobs.orEmpty()) + ids(read?.history.orEmpty()) + first,
            )
        }
        assertEquals(171, lines.size)
    }

    // Changed here, it is changed in the PC app's repository too, and this constant in both.
    @Test
    fun theTableIsThePcsToTheByte() = assertEquals("4bf4d00a504a41b23253b8c1d3a9de60d6ad6657c3179564ce594d6e1b49f840", hexOf("SHA-256", table))

    @Test
    fun listsInListsWithoutEndNeverThrow() {
        for (lists in listOf(200, 30_000)) for (key in listOf("jobs", "other")) {
            ConsoleActivity.read("3f9a1c07", """{"format":1,"by":"3f9a1c07","$key":${"[".repeat(lists)}${"]".repeat(lists)}}""".toByteArray())
        }
    }

    @Test
    fun whatIsWrittenIsReadBackTheSame() {
        val jobs = listOf(job(1, paths = listOf("/data/a", "/data/b")).copy(from = "phone-tv", titleId = "CUSA00001", bytes = 48_318_382_080, target = "9d3f0c2ab1746e58"), job(2, "paused").copy(why = "no_space"))
        val history = listOf(job(3, "failed", "Maçã \"x\" \\n </b>").copy(why = "list_changed"), job(4, "done"))
        assertEquals(ConsoleActivity("c41b09e2", 5, 0, jobs, history), read("3f9a1c07", ConsoleActivity.write("3f9a1c07", "c41b09e2", 5, jobs, history)))
    }

    @Test
    fun aReasonThatIsNoCodeIsNotWritten() {
        val said = file("3f9a1c07", 1, job(1).copy(why = "secret /home/me"), job(2).copy(why = "no_space")).decodeToString()
        assertFalse("secret" in said)
        assertTrue("no_space" in said)
    }

    @Test
    fun theWriterKeepsToWhatAReaderTakes() {
        val long = "/data/" + "a".repeat(250)
        val jobs = listOf(job(1, title = "A\u202E\n" + "\uD83C\uDFAE".repeat(130)), job(2, paths = listOf(long, "/data/ok")), job(3, paths = listOf("/data/\uDCE3")))
        val said = read("3f9a1c07", file("3f9a1c07", 1, *jobs.toTypedArray()))
        assertEquals("A" + "\uD83C\uDFAE".repeat(119), said.jobs[0].title)
        assertEquals(listOf(emptyList(), listOf("/data/ok"), emptyList()), said.jobs.map { it.paths })
        assertEquals(2, said.more) // the two paths
    }

    @Test
    fun tooManyJobsLeaveOutTheOnesThatOnlyWaitAndSayHowMany() {
        val jobs = (1..28).map { job(it, "waiting") } + job(29) + job(30, "removing")
        val said = read("3f9a1c07", file("3f9a1c07", 1, *jobs.toTypedArray(), history = (40..70).map { job(it, "done") }))
        assertEquals((1..22).map(::id) + id(29) + id(30), said.jobs.map { it.id })
        assertEquals(6, said.more)
        assertEquals((40..59).map(::id), said.history.map { it.id })
    }

    @Test
    fun over32KilobytesTheOldestHistoryGoesFirstThenTheJobsThatOnlyWait() {
        val wide = "\uD83C\uDFAE".repeat(120)
        val path = "/" + "ã".repeat(254)
        fun big(n: Int, state: String) = job(n, state, wide, listOf(path, path))
        val some = file("3f9a1c07", 1, *(1..4).map { big(it, "waiting") }.toTypedArray(), history = (40..59).map { big(it, "done") })
        assertTrue(some.size in 30_000..32_768)
        read("3f9a1c07", some).let {
            assertEquals((1..4).map(::id), it.jobs.map { job -> job.id })
            assertEquals((40 until 40 + it.history.size).map(::id), it.history.map { job -> job.id })
            assertEquals(0, it.more)
        }
        val many = file("3f9a1c07", 1, *((1..23).map { big(it, "waiting") } + big(24, "sending")).toTypedArray(), history = listOf(big(40, "done")))
        assertTrue(many.size in 30_000..32_768)
        read("3f9a1c07", many).let {
            assertEquals(emptyList<ActivityJob>(), it.history)
            assertEquals(id(24), it.jobs.last().id)
            assertEquals(24L, it.jobs.size + it.more)
        }
    }

    // ---- When it is written ----

    @Test
    fun writtenAtEachChangeOfStateAndEveryTenSecondsOnlyWhileSomethingRuns() {
        val sending = listOf(job(1))
        val waiting = listOf(job(1, "waiting"), job(2, "paused"), job(3, "handed"))
        assertFalse(activityDue(emptyList(), emptyList(), written = true, sinceMs = 99_999))
        assertTrue(activityDue(emptyList(), waiting, written = true, sinceMs = 0))
        assertFalse(activityDue(waiting, waiting, written = true, sinceMs = 99_999))
        assertTrue(activityDue(waiting, sending, written = true, sinceMs = 0))
        assertTrue(activityDue(sending, emptyList(), written = true, sinceMs = 0))
        for (state in listOf("sending", "installing", "removing")) {
            val now = listOf(job(1, state).copy(percent = 8, bytes = 2))
            assertFalse(activityDue(listOf(job(1, state)), now, written = true, sinceMs = 9_999))
            assertTrue(activityDue(listOf(job(1, state)), now, written = true, sinceMs = 10_000))
        }
        // One that failed is tried again, and no sooner.
        assertFalse(activityDue(waiting, waiting, written = false, sinceMs = 9_999))
        assertTrue(activityDue(waiting, waiting, written = false, sinceMs = 10_000))
    }

    // ---- Writing it ----

    private val console = FakeConsole().folder("/data/orbislink/staging")
    private val dir = "/data/orbislink/activity"
    private var still = true
    private val writer = ActivityWriter(console, "0a1b2c3d", { still }, "d00dfeed")
    private val mine get() = read("0a1b2c3d", console.files.getValue("$dir/0a1b2c3d.json"))

    @Test
    fun theWholeFileIsSentBesideAndThenTakesTheName() {
        console.folders -= setOf("/data/orbislink/staging", "/data/orbislink")
        assertTrue(writer.write(listOf(job(1)), emptyList()))
        assertTrue(writer.write(emptyList(), listOf(job(1, "done"))))
        val once = listOf("upload $dir/0a1b2c3d.new", "rename $dir/0a1b2c3d.new $dir/0a1b2c3d.json")
        assertEquals(once + once, console.log)
        assertEquals(ConsoleActivity("d00dfeed", 2, 0, emptyList(), listOf(job(1, "done"))), mine)
        assertEquals(setOf("0a1b2c3d.json"), console.under(dir))
    }

    @Test
    fun aServerThatRefusesToRenameOverAFileLosesTheOldOneFirst() {
        assertTrue(writer.write(listOf(job(1)), emptyList()))
        console.refuses = { it.startsWith("rename") && "$dir/0a1b2c3d.json" in console.files }
        assertTrue(writer.write(listOf(job(2)), emptyList()))
        assertEquals(listOf(id(2)), mine.jobs.map { it.id })
        // No answer is no refusal: the old one stays.
        console.refuses = { false }
        console.loses = { it.startsWith("rename") }
        assertFalse(writer.write(listOf(job(3)), emptyList()))
        assertEquals(listOf(id(2)), mine.jobs.map { it.id })
    }

    @Test
    fun aRefusalThatIsOnlyForNowDeletesNothing() {
        assertTrue(writer.write(listOf(job(1)), emptyList()))
        val busy = object : ConsoleFiles by console {
            override fun rename(from: String, to: String) = throw FtpException("450 busy", final = true, passing = true)
        }
        assertFalse(ActivityWriter(busy, "0a1b2c3d", { true }).write(listOf(job(2)), emptyList()))
        assertEquals(listOf(id(1)), mine.jobs.map { it.id })
    }

    @Test
    fun aFailedWriteIsSaidAndTheNextOneCountsOn() {
        for (call in listOf("mkdir", "upload", "rename")) {
            console.loses = { it.startsWith(call) }
            assertFalse(call, writer.write(listOf(job(1)), emptyList()))
        }
        console.loses = { false }
        assertTrue(writer.write(listOf(job(1)), emptyList()))
        assertEquals(3, mine.count) // the one without a folder never got to it
        console.folders -= dir // somebody deleted it
        console.files.clear()
        assertFalse(writer.write(listOf(job(1)), emptyList()))
        assertTrue(writer.write(listOf(job(1)), emptyList()))
    }

    @Test
    fun nothingIsWrittenOnAnotherConsole() {
        still = false
        assertFalse(writer.write(listOf(job(1)), emptyList()))
        assertEquals(emptyList<String>(), console.log)
        assertFalse(dir in console.folders)
        // Nor once it is another one only from the rename on: it has a file of the same name to lose.
        still = true
        assertTrue(writer.write(listOf(job(1)), emptyList()))
        val before = console.log.size
        console.refuses = { call -> call.startsWith("rename").also { if (it) still = false } }
        assertFalse(writer.write(listOf(job(2)), emptyList()))
        assertEquals(listOf("upload $dir/0a1b2c3d.new"), console.log.drop(before))
    }

    // ---- Reading the others' ----

    private var clock = 1_000_000L
    private val asked = ArrayList<String>()
    private var fetched: (String) -> ByteArray? = { null }
    private val reader = ActivityReader(object : PayloadTransport by console {
        override fun list(dir: String, maxBytes: Int) = console.list(dir, maxBytes).also { assertEquals(65_536, maxBytes) }
        override fun fetch(path: String, maxBytes: Int): ByteArray {
            val name = path.removePrefix("$dir/").removeSuffix(".json").also(asked::add)
            return fetched(name) ?: console.files[path] ?: throw FtpException("no such file", final = true, missing = true)
        }
    }, "0a1b2c3d") { clock }

    private fun put(by: String, bytes: ByteArray) { console.file("$dir/$by.json", bytes); console.dates["$dir/$by.json"] = "${++written}" }
    private var written = 0
    private fun device(n: Int) = "%08x".format(n)

    /** A turn, 5 s after the one before: what it knows, and the files it read. */
    private fun turn(everything: Boolean = false): Pair<OtherDevices?, List<String>> {
        clock += 5_000
        asked.clear()
        return reader.turn(everything) to asked.toList()
    }

    private fun known(everything: Boolean = false) = turn(everything).first!!
    private fun OtherDevices.titles() = devices.associate { it.id to it.says.jobs.map { job -> job.title } }

    @Test
    fun onlyTheOthersFilesAreReadAndOnlyWhenTheyChange() {
        put("0a1b2c3d", file("0a1b2c3d", 1, job(1)))
        put("3f9a1c07", file("3f9a1c07", 1, job(2, "waiting", "B")))
        for (name in listOf("3f9a1c07.new", "3F9A1C08.json", "console-id", "3f9a1c07.json.bak", "x\ny")) console.file("$dir/$name", "x")
        val (said, read) = turn()
        assertEquals(mapOf("3f9a1c07" to listOf("B")), said!!.titles())
        assertFalse(said.unknown || said.newer || said.devices.single().noNews)
        assertEquals(listOf("3f9a1c07"), read)
        assertEquals(said to emptyList<String>(), turn())
        put("3f9a1c07", file("3f9a1c07", 2, job(2, "waiting", "C"))) // the same size, another date
        assertEquals(mapOf("3f9a1c07" to listOf("C")), known().titles())
        assertEquals(listOf("3f9a1c07"), turn(everything = true).second)
        assertEquals(emptyList<String>(), console.log)
    }

    @Test
    fun noFolderIsNobodyAndNoFtpIsNotKnown() {
        console.gone = true
        assertNull(turn().first)
        console.gone = false
        assertEquals(OtherDevices(emptyList(), unknown = false, newer = false), known())
        put("3f9a1c07", file("3f9a1c07", 1, job(1, "waiting")))
        val had = known()
        console.gone = true // once it answered, silence is no "nobody"
        assertEquals(had.copy(unknown = true), known())
        console.gone = false
        assertEquals(had, known())
    }

    @Test
    fun aFileMissingForAMomentKeepsWhatWasHadAndOneThatIsGoneIsForgotten() {
        put("3f9a1c07", file("3f9a1c07", 1, job(1)))
        val had = known()
        val bytes = console.files.remove("$dir/3f9a1c07.json")!!
        repeat(3) { assertEquals(had, known()) }
        console.file("$dir/3f9a1c07.json", bytes)
        fetched = { throw FtpException("gone between the listing and now", final = true, missing = true) }
        repeat(2) { assertEquals(had, known(everything = true)) }
        fetched = { null }
        assertEquals(had, known())
        console.files.clear()
        repeat(8) { assertEquals(1, known().devices.size) }
        assertEquals(OtherDevices(emptyList(), unknown = false, newer = false), known())
    }

    @Test
    fun oneBadReadingIsPassedOverAndTwoAreNotKnown() {
        put("3f9a1c07", file("3f9a1c07", 1, job(1, "waiting")))
        val had = known()
        put("3f9a1c07", "{".toByteArray())
        assertEquals(had, known())
        assertEquals(OtherDevices(emptyList(), unknown = true, newer = false), known())
        assertEquals(emptyList<String>(), turn().second) // not read again until it changes
        put("3f9a1c07", file("3f9a1c07", 2, job(1, "waiting")))
        assertFalse(known().unknown)
        // Before the console is touched there is no second reading to wait for; nor is there something to keep of a new one.
        put("3f9a1c07", "{".toByteArray())
        assertTrue(known(everything = true).unknown)
        put("3f9a1c07", file("3f9a1c07", 3, job(1, "waiting")))
        put("3f9a1c08", "{".toByteArray())
        assertTrue(known().unknown)
    }

    @Test
    fun aFileThatCouldNotBeReadIsReadAgainAlsoUnchanged() {
        put("3f9a1c07", file("3f9a1c07", 1, job(1, "waiting")))
        for (final in listOf(true, false)) {
            fetched = { throw FtpException("not now", final = final) }
            repeat(3) { assertEquals(OtherDevices(emptyList(), unknown = true, newer = false), known()) }
        }
        fetched = { null }
        assertFalse(known().unknown)
    }

    // No answer says nothing of the file: the transfer that was there a moment ago may well go on.
    @Test
    fun whatADeviceWasDoingStaysWhenItsFileCannotBeRead() {
        put("3f9a1c07", file("3f9a1c07", 1, job(1)))
        val had = known()
        for (final in listOf(true, false)) for (everything in listOf(false, false, true)) {
            fetched = { throw FtpException("not now", final = final) }
            assertEquals(had.copy(unknown = true), known(everything))
        }
        fetched = { null }
        assertEquals(had, known())
    }

    @Test
    fun aFileThatIsNotJsonHidesNoOtherDevice() {
        put("3f9a1c07", file("3f9a1c07", 1, job(1)))
        put("3f9a1c08", "/".toByteArray())
        put("3f9a1c09", """{"format":1,"x":"\uZZZZ"}""".toByteArray())
        repeat(3) { assertEquals(listOf("3f9a1c07"), known().devices.map { it.id }) }
    }

    @Test
    fun aNewerFileIsSaidAndOneThatLeftJobsOutOrIsTooBigIsNotKnown() {
        put("3f9a1c07", """{"format":2}""".toByteArray())
        assertEquals(OtherDevices(emptyList(), unknown = true, newer = true), known())
        console.files.clear() // between its delete and its rename
        assertEquals(OtherDevices(emptyList(), unknown = true, newer = true), known(everything = true))
        put("3f9a1c07", file("3f9a1c07", 1, *(1..25).map { job(it, "waiting") }.toTypedArray()))
        known().let { assertTrue(it.unknown && !it.newer && it.devices.single().says.jobs.size == 24) }
        put("3f9a1c07", ByteArray(65_537))
        turn()
        val (said, read) = turn()
        assertEquals(OtherDevices(emptyList(), unknown = true, newer = false) to emptyList<String>(), said to read)
    }

    @Test
    fun eightFilesATurnTheRunningOnesFirstAndNoneKeepsThePlaces() {
        for (n in 1..3) put(device(n), file(device(n), 1, job(n)))
        turn()
        for (n in 4..20) put(device(n), file(device(n), 1, job(n, "waiting")))
        var (said, read) = turn()
        assertEquals((1..8).map(::device), read)
        assertTrue(said!!.unknown) // twelve were not read yet
        assertEquals((1..3).map(::device) + (9..13).map(::device), turn().second)
        assertEquals((1..3).map(::device) + (14..18).map(::device), turn().second)
        turn().let { said = it.first; read = it.second }
        assertEquals((1..3).map(::device) + (19..20).map(::device), read)
        assertFalse(said!!.unknown)
        assertEquals(20, said!!.devices.size)
        // Ten that say they are sending, one that changed.
        for (n in 1..10) put(device(n), file(device(n), 2, job(n)))
        repeat(3) { turn() }
        put(device(20), file(device(20), 2, job(20, "waiting", "new")))
        turn().let { (now, files) -> assertEquals(8, files.size); assertEquals(listOf("new"), now!!.titles()[device(20)]) }
        val seen = HashSet<String>()
        repeat(2) { seen += turn().second }
        assertTrue(seen.containsAll((1..10).map(::device)))
    }

    @Test
    fun beforeTouchingTheConsoleAllAreReadUpTo32TheKnownOnesFirst() {
        put(device(99), file(device(99), 1, job(99, "waiting", "known")))
        turn()
        for (n in 1..31) put(device(n), file(device(n), 1, job(n, "waiting")))
        turn(everything = true).let { (said, read) ->
            assertEquals(listOf(device(99)) + (1..31).map(::device), read)
            assertFalse(said!!.unknown)
        }
        put(device(32), file(device(32), 1, job(32, "waiting"))) // as good as the others, and one too many
        assertTrue(known(everything = true).unknown)
        for (n in 32..5_000) console.file("$dir/${device(n)}.json", "{")
        turn(everything = true).let { (said, read) ->
            assertEquals(32, read.size)
            assertTrue(said!!.unknown)
            assertEquals(listOf("known"), said.titles()[device(99)])
        }
    }

    @Test
    fun aConsoleLostWhileAllAreReadIsNotKnownAndNotWaitedForAgain() {
        for (n in 1..5) put(device(n), file(device(n), 1, job(n, "waiting")))
        turn()
        fetched = { if (it == device(2)) throw FtpException("no answer") else null }
        val (said, read) = turn(everything = true)
        assertTrue(said!!.unknown)
        assertEquals((1..2).map(::device), read)
    }

    @Test
    fun aListingThatIsNotWholeStillFollowsTheKnownOnes() {
        put("3f9a1c07", file("3f9a1c07", 1, job(1)))
        turn()
        put("3f9a1c07", file("3f9a1c07", 2, job(1, title = "B")))
        console.refuses = { it.startsWith("list") } // as FtpClient says of one over the limit
        val said = known()
        assertEquals(mapOf("3f9a1c07" to listOf("B")), said.titles())
        assertTrue(said.unknown)
    }

    @Test
    fun noNewsIsOfARunningJobWhoseCountStoodStillForTwoReadingsAndFortySeconds() {
        put("3f9a1c07", file("3f9a1c07", 5, job(1)))
        put("3f9a1c08", file("3f9a1c08", 5, job(2, "paused"), job(3, "waiting"), job(4, "handed")))
        fun noNews() = known(everything = true).devices.associate { it.id to it.noNews }
        val none = mapOf("3f9a1c07" to false, "3f9a1c08" to false)
        repeat(8) { assertEquals(none, noNews()) } // 35 s after the first
        assertEquals(none + ("3f9a1c07" to true), noNews())
        put("3f9a1c07", file("3f9a1c07", 6, job(1)))
        assertEquals(none, noNews())
        clock += 60_000 // the time alone does not say it
        assertEquals(none, noNews())
        assertEquals(none + ("3f9a1c07" to true), noNews())
        put("3f9a1c07", file("3f9a1c07", 1, job(1), run = "00c0ffee")) // the app was opened again
        assertEquals(none, noNews())
    }

    // It would be at work for ever, over a console that was switched off. A file that is not there for a moment is another thing.
    @Test
    fun aReadingWithoutAnAnswerIsOneWithoutNewsAndTheNextNewsEndIt() {
        put("3f9a1c07", file("3f9a1c07", 5, job(1)))
        turn()
        for (outage in listOf<() -> Unit>({ console.gone = true }, { fetched = { throw FtpException("no answer") } })) {
            outage()
            assertEquals(List(9) { it >= 7 }, List(9) { known().also { assertTrue(it.unknown) }.devices.single().noNews })
            console.gone = false
            fetched = { null }
            put("3f9a1c07", file("3f9a1c07", 6L + written, job(1)))
            assertFalse(known().devices.single().noNews)
        }
        console.files.clear()
        assertFalse(known().devices.single().noNews)
    }
}
