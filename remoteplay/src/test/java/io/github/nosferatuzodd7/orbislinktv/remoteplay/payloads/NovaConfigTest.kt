// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfigFailure.Failed
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfigFailure.NoAnswer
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

/** NOVA's settings file, over a real FTP connection to a made-up console: never lost, never half, nobody's keys undone. */
@RunWith(RobolectricTestRunner::class) // org.json and JsonReader
class NovaConfigTest {
    private val path = NovaConfig.PATH
    private val backup = NovaConfig.BACKUPS.first()
    private val pcBackup = NovaConfig.BACKUPS.last()
    private val lan = setOf(NovaSetting.LanAccess)

    private val mine = """{"schema_version": 2, "bridge": {"lan_enabled": false, "port": 7711}, "mine": [1, 2.5, null, "\u00e9/"]}"""
    private val mineOn = mine.replace("false", "true")

    private val servers = mutableListOf<MockFtp>()

    private fun console(config: String? = mine, noSize: Boolean = false) = MockFtp(mlsd = false, live = true, noSize = noSize).also {
        it.folders += listOf("/data", "/data/nova")
        if (config != null) it.file(path, config.toByteArray())
        it.start()
        servers += it
    }

    @After fun tearDown() = servers.forEach { it.close() }

    private fun MockFtp.turnOn(settings: Set<NovaSetting> = lan): Boolean =
        NovaConfig(FtpClient(FtpClient.Config("127.0.0.1", port, readTimeoutMs = 3_000)), pause = {}).turnOn(settings)

    private fun MockFtp.failure(settings: Set<NovaSetting> = lan) = try {
        turnOn(settings)
        null
    } catch (e: NovaConfigException) {
        e.failure
    }

    private fun MockFtp.text(at: String = path) = content(at)?.decodeToString()
    private fun same(expected: String, actual: String?) = assertEquals(JSONObject(expected).toString(), actual?.let { JSONObject(it).toString() })

    /** What the person had is whole on the console, in one of the two. */
    private fun MockFtp.kept() = text() == mine || text(backup) == mine
    private fun MockFtp.stored() = commands.filter { it.startsWith("STOR") }
    private fun MockFtp.beside() = listOf("$path.orbislink-tv-new", "$path.orbislink-tv-old").filter(::has)

    @Test
    fun aSettingIsTurnedOnBesideEverythingElseAndTheOldFileIsKept() {
        val ftp = console()
        assertTrue(ftp.turnOn())
        same(mineOn, ftp.text())
        assertEquals(mine, ftp.text(backup))
        assertEquals(emptyList<String>(), ftp.beside())
        // Never open for writing, nor the backup, and under names OrbisLink on a PC does not use.
        assertEquals(listOf("STOR $backup.orbislink-tv-new", "STOR $path.orbislink-tv-new"), ftp.stored())

        // On already: nothing is written, and the backup stays the one before the change.
        assertFalse(ftp.turnOn())
        assertEquals(2, ftp.stored().size)

        // The two functions, with what this app does not know left alone, and files never touched.
        val before = """{"schema_version":2,"features":{"notify":false,"files":false,"discovery":true,"later":3},"future":[1,2]}"""
        ftp.file(path, before.toByteArray())
        assertTrue(ftp.turnOn(setOf(NovaSetting.DiskSpace, NovaSetting.Notices)))
        same("""{"schema_version":2,"features":{"notify":true,"files":false,"discovery":true,"later":3,"disk_space":true},"future":[1,2]}""", ftp.text())
        assertEquals(before, ftp.text(backup))
        assertEquals(listOf("bridge.lan_enabled", "features.disk_space", "features.notify"), NovaSetting.entries.map { "${it.section}.${it.key}" })

        // Nothing asked for: the console is not even read.
        ftp.commands.clear()
        assertFalse(ftp.turnOn(emptySet()))
        assertEquals(emptyList<String>(), ftp.commands)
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
        // The PC's app stopped halfway and only its backup is there: nobody's keys are lost to a new file.
        val pc = console(null).apply { file(backup, mine.take(20).toByteArray()); file(pcBackup, mine.toByteArray()) }
        assertTrue(pc.turnOn())
        same(mineOn, pc.text())
        assertEquals(mine, pc.text(pcBackup))
        // Nor when this app's own holds what no parser takes, or what cannot be written back.
        for (escape in listOf("\\u00zz", "\\ud800")) {
            val ftp = console(null).apply { file(backup, """{"schema_version":2,"n":"$escape"}""".toByteArray()); file(pcBackup, mine.toByteArray()) }
            assertTrue(ftp.turnOn())
            same(mineOn, ftp.text())
        }
        // One that is not whole is no backup.
        val bad = console(null).apply { file(backup, mine.take(20).toByteArray()) }
        assertTrue(bad.turnOn())
        same("""{"schema_version":2,"bridge":{"lan_enabled":true}}""", bad.text())
    }

    @Test
    fun itSurvivesAConnectionLostAtEverySingleCommand() {
        for (noRenameOver in listOf(false, true)) for (answered in listOf(true, false)) {
            var cut = 0
            while (true) {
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
                if (!reached) break
                assertTrue("it never ends", ++cut < 400)
            }
            assertTrue(cut > 8)
        }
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
        before.answers = { if (it == "STOR $path.orbislink-tv-new" && before.text(path) == mine) before.file(path, theirs.toByteArray()); null }
        assertTrue(before.turnOn())
        same(merged, before.text())
        assertEquals(theirs, before.text(backup))

        // Just after: read again, and changed again.
        val after = console()
        var once = true
        after.answers = { if (it == "SIZE $path" && once && after.text()?.contains("true") == true) { once = false; after.file(path, theirs.toByteArray()) }; null }
        assertTrue(after.turnOn())
        same(merged, after.text())

        // One that writes over it every single time: said, not fought for ever.
        val always = console()
        always.answers = { if (it == "RETR $path" ) always.file(path, theirs.toByteArray()); null }
        assertEquals(Failed, always.failure())
        same(theirs, always.text())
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
        moody.answers = { if (it == "STOR $path.orbislink-tv-new" && refusals-- > 0) "450 busy\r\n" else null }
        assertTrue(moody.turnOn())
        same(mineOn, moody.text())

        val stubborn = console()
        stubborn.answers = { if (it == "STOR $path.orbislink-tv-new") "550 no\r\n" else null }
        assertEquals(Failed, stubborn.failure())
        assertEquals(mine, stubborn.text())

        val gone = console().also { it.close() }
        assertEquals(NoAnswer, gone.failure())
    }
}
