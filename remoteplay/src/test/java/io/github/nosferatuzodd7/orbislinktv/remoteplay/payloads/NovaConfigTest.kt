// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfigFailure.Differs
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfigFailure.Failed
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfigFailure.NoAnswer
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfigFailure.NotKept
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfigFailure.Refused
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/** NOVA's settings file, over a real FTP connection to a made-up console: never lost, never half, nobody's keys undone. */
@RunWith(RobolectricTestRunner::class) // org.json and JsonReader
class NovaConfigTest {
    private val path = NovaConfig.PATH
    private val backup = NovaConfig.BACKUP
    private val part = "$path.orbislink-0a1b2c3d-new"
    private val aside = "$path.orbislink-0a1b2c3d-old"
    private val lan = setOf(NovaSetting.LanAccess)

    private val mine = """{"schema_version": 2, "bridge": {"lan_enabled": false, "port": 7711}, "mine": [1, 2.5, null, "\u00e9/"]}"""
    private val mineOn = mine.replace("false", "true")

    private val servers = CopyOnWriteArrayList<MockFtp>()

    private fun console(config: String? = mine, noSize: Boolean = false) = MockFtp(mlsd = false, live = true, noSize = noSize).also {
        it.folders += listOf("/data", "/data/nova")
        if (config != null) it.file(path, config.toByteArray())
        it.start()
        servers += it
    }

    @After fun tearDown() = servers.forEach { it.close() }

    private fun MockFtp.turnOn(settings: Set<NovaSetting> = lan, choice: NovaConfigChoice = NovaConfigChoice.Ask, isStill: () -> Boolean = { true }, waited: () -> Unit = {}): Boolean =
        NovaConfig(FtpClient(FtpClient.Config("127.0.0.1", port, readTimeoutMs = 3_000)), "0a1b2c3d", isStill, pause = { if (it == NovaConfig.SETTLE_MS) waited() })
            .turnOn(settings, choice)

    private fun MockFtp.failure(settings: Set<NovaSetting> = lan, isStill: () -> Boolean = { true }, waited: () -> Unit = {}) = try {
        turnOn(settings, isStill = isStill, waited = waited)
        null
    } catch (e: NovaConfigException) {
        e.failure
    }

    private fun MockFtp.text(at: String = path) = content(at)?.decodeToString()
    private fun same(expected: String, actual: String?) = assertEquals(JSONObject(expected).toString(), actual?.let { JSONObject(it).toString() })

    /** What the person had is whole on the console, in one of the two. */
    private fun MockFtp.kept() = text() == mine || text(backup) == mine
    private fun MockFtp.stored() = commands.filter { it.startsWith("STOR") }
    private fun MockFtp.beside() = listOf(part, aside).filter(::has)

    @Test
    fun aSettingIsTurnedOnBesideEverythingElseAndTheOldFileIsKept() {
        val ftp = console()
        assertTrue(ftp.turnOn())
        same(mineOn, ftp.text())
        assertEquals(mine, ftp.text(backup))
        assertEquals(emptyList<String>(), ftp.beside())
        // Never open for writing, nor the backup, and under names no other installation uses.
        assertEquals(listOf("STOR $backup.orbislink-0a1b2c3d-new", "STOR $part"), ftp.stored())

        // On already: nothing is written, and the backup stays the one before the change.
        assertFalse(ftp.turnOn())
        assertEquals(2, ftp.stored().size)

        // The two functions, with what this app does not know left alone, and files never touched.
        val before = """{"schema_version":2,"features":{"notify":false,"files":false,"discovery":true,"later":3},"future":[1,2]}"""
        ftp.file(path, before.toByteArray())
        assertTrue(ftp.turnOn(setOf(NovaSetting.DiskSpace, NovaSetting.Notices), NovaConfigChoice.KeepThere))
        same("""{"schema_version":2,"features":{"notify":true,"files":false,"discovery":true,"later":3,"disk_space":true},"future":[1,2]}""", ftp.text())
        assertEquals(before, ftp.text(backup))
        assertEquals(listOf("bridge.lan_enabled", "features.disk_space", "features.notify"), NovaSetting.entries.map { "${it.section}.${it.key}" })

        // Nothing asked for: the console is not even read.
        ftp.commands.clear()
        assertFalse(ftp.turnOn(emptySet()))
        assertEquals(emptyList<String>(), ftp.commands)
    }

    // Asked before each change: from the first one it is silent at, nothing more is changed, and the next try ends it.
    @Test
    fun aConsoleThatIsSilentWhenAskedWhoItIsIsNotWrittenTo() {
        val untouched = console()
        assertEquals(Failed, untouched.failure(isStill = { false }))
        assertEquals(mine to emptyList<String>(), untouched.text() to untouched.commands.filter { it.substringBefore(' ') in listOf("STOR", "DELE", "RNFR") })
        for (at in 2..4) {
            val ftp = console()
            var asked = 0
            assertEquals("$at", Failed, ftp.failure(isStill = { ++asked < at }))
            assertTrue("$at", ftp.kept())
            assertTrue("$at", ftp.turnOn())
            same(mineOn, ftp.text())
        }
    }

    /** It says who it is, and another one has its address before the change is sent there: that one gets no change. */
    @Test
    fun aConsoleThatLeavesRightAfterItsAnswerLeavesNoChangeToTheOther() {
        for (at in 1..6) { // the folder, the file beside it and its new name: for the backup, then for the settings
            val a = console()
            val port = a.port
            val b = MockFtp(mlsd = false, live = true).also { it.folders += "/data"; it.file(path, mine.toByteArray()); servers += it }
            var asked = 0
            a.failure(isStill = { if (++asked == at) { a.close(); b.start(port) }; asked <= at })
            assertTrue("$at", asked >= at)
            assertEquals("$at", emptyList<String>(), b.commands.filter { it.substringBefore(' ') in listOf("MKD", "STOR", "DELE", "RNFR") })
        }
    }

    @Test
    fun aConsoleWithNoFileYetGetsOneWithOnlyWhatWasAsked() {
        val ftp = console(config = null)
        assertTrue(ftp.turnOn(setOf(NovaSetting.DiskSpace)))
        same("""{"schema_version":2,"features":{"disk_space":true}}""", ftp.text())
        assertFalse(ftp.has(backup))

        // Not even the folder: NOVA never ran there.
        val fresh = console(config = null).apply { folders -= "/data/nova" }
        assertTrue(fresh.turnOn())
        same("""{"schema_version":2,"bridge":{"lan_enabled":true}}""", fresh.text())
    }

    @Test
    fun aFileItCannotMergeIntoIsLeftAsItIs() {
        for (strange in listOf(
            """{"schema_version":2,"features":[]}""", """{"schema_version":2,"features":null}""", """{"features":{}}""", """{"schema_version":3}""",
            """{"schema_version":"2"}""", """{"schema_version":2""", "{not json", "[2]", "2", """{"schema_version":2} more""",
            """{"schema_version":2,"error_code":0x10}""", """{"schema_version":2,/* mine */"a":1}""", """{'schema_version':2}""", """{"schema_version":2;"a":1}""",
            """{"schema_version":2,"x":[1e999]}""", """{"schema_version":2,"x":[-1e999]}""", """{"schema_version":2,"x":1e999}""",
            """{"schema_version":2,"big":18446744073709551616}""", """{"schema_version":2,"deep":${"[".repeat(5000)}${"]".repeat(5000)}}""",
            """{"schema_version":2,"n":"\u00zz"}""", """{"schema_version":2,"n":"\ud800"}""", """{"schema_version":2,"\udc00":1}""",
        )) {
            val ftp = console(strange).apply { file(backup, mine.toByteArray()) }
            assertEquals(strange.take(80), Refused, ftp.failure(setOf(NovaSetting.DiskSpace)))
            assertEquals(strange, ftp.text())
            assertEquals(mine, ftp.text(backup))
            assertEquals(emptyList<String>(), ftp.stored())
        }
        val latin = """{"schema_version":2,"name":"é"}""".toByteArray(Charsets.ISO_8859_1) // not UTF-8: it would come back changed
        val ftp = console().apply { file(path, latin) }
        assertEquals(Refused, ftp.failure())
        assertTrue(latin.contentEquals(ftp.content(path)))
    }

    @Test
    fun aLostOrEmptyFileIsMadeAgainFromAWholeBackup() {
        for (left in listOf(null, "", " \n")) {
            val ftp = console(left).apply { file(backup, mine.toByteArray()) }
            assertTrue(ftp.turnOn())
            same(mineOn, ftp.text())
            assertEquals(mine, ftp.text(backup))
        }
        // An app stopped between its two renames: what it set aside is the file, this TV's own first.
        val older = mine.replace("7711", "7700")
        val another = "$path.orbislink-00000000-old"
        for (left in listOf(mapOf(aside to mine, another to older), mapOf(another to mine), mapOf("$path.orbislink-0a1b2c3d-2-old" to mine), mapOf("$path.orbislink-old" to mine), mapOf("$path.orbislink-tv-old" to mine), mapOf(aside to mine.take(20), another to mine), mapOf("$backup.orbislink-00000000-old" to older))) {
            val ftp = console(null).apply { file(backup, mine.toByteArray()); left.forEach { (at, text) -> file(at, text.toByteArray()) } }
            assertTrue(ftp.turnOn())
            same(mineOn, ftp.text())
        }
        // One that nobody cleaned up may be months older than the backup, or newer: only the user knows.
        for ((choice, on) in listOf(NovaConfigChoice.KeepThere to older, NovaConfigChoice.BringBack to mine)) {
            val ftp = console(null).apply { file(backup, mine.toByteArray()); file(another, older.toByteArray()) }
            assertEquals(Differs, ftp.failure())
            assertEquals(emptyList<String>(), ftp.stored())
            assertTrue(ftp.turnOn(choice = choice))
            same(on.replace("false", "true"), ftp.text())
            assertEquals(on, ftp.text(backup))
            assertFalse(ftp.turnOn()) // and it is not asked again
        }
        // A listing refused once is not a folder without one.
        val shy = console(null).apply { file(backup, older.toByteArray()); file(aside, mine.toByteArray()) }
        var lists = 0
        shy.answers = { if (it == "LIST /data/nova" && lists++ == 1) "450 busy\r\n" else null }
        assertEquals(Failed, shy.failure())
        assertNull(shy.text())
        // The backup OrbisLink TV kept for itself until 0.1.2, also when the shared one holds what no parser takes, or what cannot be written back.
        for (shared in listOf(null, mine.take(20), """{"schema_version":2,"n":"\u00zz"}""", """{"schema_version":2,"n":"\ud800"}""")) {
            val ftp = console(null).apply { if (shared != null) file(backup, shared.toByteArray()); file(NovaConfig.TV_BACKUP, mine.toByteArray()) }
            assertTrue(ftp.turnOn())
            same(mineOn, ftp.text())
            assertEquals(mine, ftp.text(NovaConfig.TV_BACKUP))
        }
        // One that is not whole is no backup.
        val bad = console(null).apply { file(backup, mine.take(20).toByteArray()) }
        assertTrue(bad.turnOn())
        same("""{"schema_version":2,"bridge":{"lan_enabled":true}}""", bad.text())
    }

    @Test
    fun itSurvivesAConnectionLostAtEverySingleCommand() {
        // Most of it is waiting for a console that says nothing: many at once, or it takes minutes.
        val pool = Executors.newFixedThreadPool(16)
        try {
            for (noRenameOver in listOf(false, true)) for (answered in listOf(true, false)) {
                val reached = mutableListOf<Boolean>()
                while (false !in reached && reached.size < 400)
                    reached += List(32) { reached.size + it }.map { cut -> pool.submit<Boolean> { lostAt(cut, noRenameOver, answered) } }.map { it.get() }
                assertTrue("not every command was lost once: $reached", reached.indexOf(false) > 8)
            }
        } finally {
            pool.shutdownNow()
        }
    }

    /** Whether the change got as far as command [cut], which is the one that was lost. */
    private fun lostAt(cut: Int, noRenameOver: Boolean, answered: Boolean): Boolean {
        val ftp = console()
        var commands = 0
        val refused: (String) -> String? = { if (noRenameOver && it == "RNTO $path" && ftp.has(path)) "550 File exists\r\n" else null }
        // From this command on the console is gone; or it does this one, says nothing, and answers again.
        if (answered) ftp.answers = { if (commands++ >= cut) "".also { ftp.hangsUp = true } else refused(it) }
        else {
            ftp.answers = refused
            ftp.mutes = { line -> line.substringBefore(' ') in listOf("SIZE", "MKD", "RNFR", "RNTO", "DELE") && commands++ == cut }
        }
        ftp.failure()
        val reached = commands > cut
        val where = "no rename over a file: $noRenameOver, gone: $answered, command $cut"
        assertTrue(where, ftp.kept())
        ftp.hangsUp = false; ftp.answers = refused; ftp.mutes = { false }
        // It answers again: the next press ends it, and one more changes nothing.
        repeat(2) {
            assertNull(where, ftp.failure())
            same(mineOn, ftp.text())
            assertTrue(where, ftp.kept())
        }
        ftp.close()
        return reached
    }

    @Test
    fun aFullDiskAndAServerThatSaysNothingOfItChangeNothing() {
        for (noSize in listOf(false, true)) for (says in listOf("226 Transfer complete", "552 No space left")) for (room in listOf(0, 20, 60, mine.length)) {
            val ftp = console(noSize = noSize).apply { fullReply = says; this.room = room }
            assertEquals(Failed, ftp.failure())
            assertEquals(mine, ftp.text())
            assertTrue(ftp.text(backup) in listOf(null, mine))
            assertEquals(emptyList<String>(), ftp.beside())
            ftp.room = Int.MAX_VALUE
            assertTrue(ftp.turnOn())
            same(mineOn, ftp.text())
        }
    }

    @Test
    fun whatAnotherAppWritesMeanwhileIsMergedInto() {
        val theirs = """{"schema_version":2,"bridge":{"lan_enabled":false},"features":{"notify":true}}"""
        val merged = theirs.replace("false", "true")
        // Just before ours takes its place: it is read again before the rename.
        val before = console()
        before.answers = { if (it == "STOR $part" && before.text(path) == mine) before.file(path, theirs.toByteArray()); null }
        assertTrue(before.turnOn())
        same(merged, before.text())
        assertEquals(mine, before.text(backup)) // theirs has not all that this one has

        // Just after: read again, and changed again.
        val after = console()
        var once = true
        after.answers = { if (it == "SIZE $path" && once && after.text()?.contains("true") == true) { once = false; after.file(path, theirs.toByteArray()) }; null }
        assertTrue(after.turnOn())
        same(merged, after.text())

        // One that writes over it every single time: said, not fought for ever.
        val always = console()
        always.answers = { if (it == "RETR $path" ) always.file(path, theirs.toByteArray()); null }
        assertEquals(NotKept, always.failure())
        same(theirs, always.text())
    }

    @Test
    fun aChangeIsDoneOnlyOnceItStays() {
        val theirs = """{"schema_version":2,"bridge":{"lan_enabled":false,"port":7711},"mine":[1,2.5,null,"\u00e9/"],"features":{"notify":true}}"""
        // Another app that read before this change writes after it: seen some seconds later, and changed again, on top of its own.
        for (times in 1..2) {
            val ftp = console()
            var waits = 0
            assertTrue(ftp.turnOn(waited = { if (waits++ < times) ftp.file(path, theirs.toByteArray()) }))
            same(theirs.replace("false", "true"), ftp.text())
            assertEquals(times + 1, waits)
        }
        // Three times in all, and then it says that it did not stay.
        val ftp = console()
        var waits = 0
        assertEquals(NotKept, ftp.failure { waits++; ftp.file(path, theirs.toByteArray()) })
        assertEquals(3, waits)
        same(theirs, ftp.text())
        // On already: nothing to wait for.
        val on = console(mineOn)
        assertFalse(on.turnOn(waited = { throw AssertionError() }))
    }

    @Test
    fun whatComesDuringTheWaitIsNeitherUndoneNorWrittenOver() {
        // After "bring back" another app changes a value of its own: it stays.
        val later = mineOn.replace("2.5", "9.5")
        for (mute in listOf(false, true)) {
            val back = console(mine.replace("7711", "7700")).apply { file(backup, mineOn.toByteArray()) }
            var renames = 0
            back.mutes = { mute && it == "RNTO $path" && renames++ == 0 }
            var once = true
            assertTrue(back.turnOn(choice = NovaConfigChoice.BringBack) { if (once) { once = false; back.file(path, later.replace("true", "false").toByteArray()) } })
            same(later, back.text())
        }
        // "Bring back" refused once is still what was asked for.
        val refused = console(mine.replace("7711", "7700")).apply { file(backup, mineOn.toByteArray()) }
        var refusals = 1
        refused.answers = { if (it == "STOR $part" && refusals-- > 0) "450 busy\r\n" else null }
        assertTrue(refused.turnOn(choice = NovaConfigChoice.BringBack))
        same(mineOn, refused.text())
        // "Keep these": what comes after the answer does not take the place of the backup.
        val kept = console(mine.replace("7711", "7700")).apply { file(backup, mineOn.toByteArray()) }
        var first = true
        assertTrue(kept.turnOn(choice = NovaConfigChoice.KeepThere) { if (first) { first = false; kept.file(path, """{"schema_version":2}""".toByteArray()) } })
        same(mine.replace("7711", "7700"), kept.text(backup))

        // One that is whole and that this app cannot write back is refused, as it is before the first change.
        val strange = """{"schema_version":2,"big":18446744073709551615,"theirs":true}"""
        val ftp = console()
        assertEquals(Refused, ftp.failure { ftp.file(path, strange.toByteArray()) })
        assertEquals(strange, ftp.text())
        // Half of one: it is waited for, with nothing written over it, and only then taken for lost.
        val slow = console()
        val half = later.take(20)
        var waits = 0
        assertTrue(slow.turnOn { when (waits++) { 0 -> slow.file(path, half.toByteArray()); 1 -> { assertEquals(half, slow.text()); slow.file(path, later.toByteArray()) } } })
        same(later, slow.text())
        val dead = console()
        waits = 0
        assertTrue(dead.turnOn { if (waits++ == 0) dead.file(path, later.take(20).toByteArray()) })
        same(mineOn, dead.text())
        // Emptied every time: said, with the last whole one put back.
        val emptied = console()
        assertEquals(NotKept, emptied.failure { emptied.file(path, ByteArray(0)) })
        same(mineOn, emptied.text())
    }

    @Test
    fun aLostAnswerIsNotTakenForAnother() {
        val ftp = console()
        var renames = 0
        ftp.mutes = { it == "RNTO $path" && renames++ == 0 }
        assertTrue("written by this very call", ftp.turnOn())
        // A server that will not rename over a file: neither one left in the way before nor this one's stays beside it.
        val stiff = console().apply { file(aside, "{}".toByteArray()) }
        stiff.answers = { if (it.startsWith("RNTO ") && stiff.has(it.removePrefix("RNTO "))) "550 File exists\r\n" else null }
        assertTrue(stiff.turnOn())
        same(mineOn, stiff.text())
        assertEquals(emptyList<String>(), stiff.beside())
    }

    @Test
    fun valuesThatAreNotTheOnesLastSavedAreAskedAbout() {
        // NOVA wrote its defaults over a file it could not read: every key is there, with other values.
        val defaults = """{"schema_version":2,"bridge":{"lan_enabled":false,"port":7700},"mine":[]}"""
        fun console() = console(defaults).apply { file(backup, mineOn.toByteArray()) }
        val asked = console()
        assertEquals(Differs, asked.failure())
        assertEquals(emptyList<String>(), asked.stored())
        assertEquals(defaults, asked.text())

        val kept = console()
        assertTrue(kept.turnOn(choice = NovaConfigChoice.KeepThere))
        same(defaults.replace("false", "true"), kept.text())
        assertEquals(defaults, kept.text(backup))

        val back = console()
        assertTrue(back.turnOn(choice = NovaConfigChoice.BringBack))
        same(mineOn, back.text())
        assertEquals(mineOn, back.text(backup))

        // The copy is from before the LAN access was turned on: it, and what another app turned on, stay on.
        val since = console("""{"schema_version":2,"bridge":{"lan_enabled":true,"port":7700},"mine":[],"features":{"disk_space":true}}""").apply { file(backup, mine.toByteArray()) }
        assertTrue(since.turnOn(setOf(NovaSetting.Notices), NovaConfigChoice.BringBack))
        same(mineOn.dropLast(1) + ""","features":{"disk_space":true,"notify":true}}""", since.text())

        // What was asked for is there already: nothing would be written, so nothing is asked.
        val done = console(defaults.replace("false", "true")).apply { file(backup, mineOn.toByteArray()) }
        assertFalse(done.turnOn())

        // The three the apps themselves set are no difference, nor is a key that only the file has; a missing one is, also a null.
        val saved = """{"schema_version":2,"features":{"disk_space":true,"notify":true},"bridge":{"lan_enabled":true},"x":{"y":[1,null]}}"""
        for ((now, lacks) in listOf(
            """{"schema_version":2,"x":{"y":[1.0,null]}}""" to false, """{"schema_version":2,"x":{"y":[1,null,2],"z":3},"features":{"notify":false}}""" to false,
            """{"schema_version":2,"x":{"y":[1]}}""" to true, """{"schema_version":2,"x":{"y":[1,0]}}""" to true, """{"schema_version":2,"x":{}}""" to true, """{"schema_version":2}""" to true,
            "not whole" to false,
        )) assertEquals(now, lacks, NovaConfig.lacks(now, saved))
        assertFalse(NovaConfig.lacks(mine, mine.take(20)))
    }

    @Test
    fun aFileIsNeverTakenForMissing() {
        // Refused once, by a server whose listing leaves it out: it is there again before anything takes its place.
        val hidden = console().apply { this.hidden = path }
        var reads = 0
        hidden.answers = { if (it == "RETR $path" && reads++ == 0) "550 not now\r\n" else null }
        assertTrue(hidden.turnOn())
        assertTrue(reads > 1)
        same(mineOn, hidden.text())
        assertTrue(hidden.kept())

        // Refused, but listed.
        val listed = console()
        listed.answers = { if (it == "RETR $path") "550 no\r\n" else null }
        assertEquals(Failed, listed.failure())
        assertEquals(mine, listed.text())

        // Refused, and the folder will not list though it is there.
        val closed = console()
        closed.answers = { if (it == "RETR $path" || it == "LIST /data/nova") "550 no\r\n" else null }
        assertEquals(Failed, closed.failure())
        assertEquals(mine, closed.text())

        // Empty, from a server that does not say the size: believed only when it is listed empty.
        val empty = console(noSize = true).apply { readsEmpty = path; file(backup, """{"schema_version":2,"old":true}""".toByteArray()) }
        assertEquals(Failed, empty.failure())
        assertEquals(mine, empty.text())
        empty.readsEmpty = ""
        empty.file(path, ByteArray(0))
        assertTrue(empty.turnOn())
        same("""{"schema_version":2,"old":true,"bridge":{"lan_enabled":true}}""", empty.text())
    }

    @Test
    fun aRefusalOfAMomentIsTriedAgainAndASilentConsoleIsSaidAsOne() {
        val moody = console()
        var refusals = 2
        moody.answers = { if (it == "STOR $part" && refusals-- > 0) "450 busy\r\n" else null }
        assertTrue(moody.turnOn())
        same(mineOn, moody.text())

        val stubborn = console()
        stubborn.answers = { if (it == "STOR $part") "550 no\r\n" else null }
        assertEquals(Failed, stubborn.failure())
        assertEquals(mine, stubborn.text())

        val gone = console().also { it.close() }
        assertEquals(NoAnswer, gone.failure())
    }
}
