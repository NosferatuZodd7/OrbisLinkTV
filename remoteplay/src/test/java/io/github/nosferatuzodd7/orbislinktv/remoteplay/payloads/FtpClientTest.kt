// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The FTP subset against a loopback double that speaks like the HEN servers (greeting, anonymous login, PASV, LIST or
 * MLSD, SIZE, RETR, STOR, DELE) — mirrors the mock console's `FtpSession`. Covers listing parse, the dropping of
 * symlinks and unsafe names, the fetch size limit, and a server that never answers (timeout).
 */
class FtpClientTest {
    private var server: MockFtp? = null

    @After fun tearDown() = server?.close() ?: Unit

    private fun client(mlsd: Boolean = false, readTimeoutMs: Int = 4_000): FtpClient {
        val s = MockFtp(mlsd).also { server = it; it.start() }
        return FtpClient(FtpClient.Config(host = "127.0.0.1", port = s.port, connectTimeoutMs = 2_000, readTimeoutMs = readTimeoutMs))
    }

    @Test
    fun listsAFolderOverListDroppingSymlinksAndUnsafeNames() {
        val c = client(mlsd = false)
        server!!.dir("/data/payloads", listOf(
            MockFtp.Node("goldhen.bin", size = 42),
            MockFtp.Node("sub", isDir = true),
            MockFtp.Node("link.elf", isSymlink = true, target = "/data/evil.elf"),
            MockFtp.Node("..", isDir = true), // the server listing "." / ".." must never become entries
        ))
        val entries = c.list("/data/payloads")
        assertEquals(listOf("sub", "goldhen.bin"), entries.map { it.name }) // dirs first, then by name
        val file = entries.first { it.name == "goldhen.bin" }
        assertEquals(42L, file.size)
        assertEquals("/data/payloads/goldhen.bin", file.path)
        assertFalse(entries.any { it.name == "link.elf" }) // symlink dropped
    }

    // Regression (seen on a PS4): a folder that does not exist listed the server's current folder instead, so the menu
    // said "no payloads" without saying where it had looked.
    @Test
    fun aFolderThatDoesNotExistIsReportedMissingOnAPs4StyleServer() {
        val s = MockFtp(mlsd = false, ps4Style = true).also { server = it; it.start() }
        s.dir("/", listOf(MockFtp.Node("data", isDir = true)))
        val c = FtpClient(FtpClient.Config(host = "127.0.0.1", port = s.port, connectTimeoutMs = 2_000, readTimeoutMs = 4_000))
        val e = assertThrows(FtpException::class.java) { c.list("/data/payloads") }
        assertTrue(e.missing)
    }

    @Test
    fun listsAFolderOverMlsdWhenOffered() {
        val c = client(mlsd = true)
        server!!.dir("/data/etaHEN/payloads", listOf(
            MockFtp.Node("etahen.elf", size = 7),
            MockFtp.Node("plugins", isDir = true),
            MockFtp.Node("sl.elf", isSymlink = true, target = "x"),
        ))
        val entries = c.list("/data/etaHEN/payloads")
        assertEquals(listOf("plugins", "etahen.elf"), entries.map { it.name })
        assertEquals(7L, entries.first { it.name == "etahen.elf" }.size)
    }

    @Test
    fun fetchReadsASmallFileAndEnforcesTheSizeLimit() {
        val c = client()
        val content = ByteArray(300) { it.toByte() }
        server!!.file("/data/payloads/x.bin", content)
        assertArrayEquals(content, c.fetch("/data/payloads/x.bin", maxBytes = 1024))
        val tooSmall = assertThrows(FtpException::class.java) { c.fetch("/data/payloads/x.bin", maxBytes = 100) }
        assertTrue(tooSmall.final) // the SIZE reply already says it is too big: no point retrying
    }

    @Test
    fun fetchRangeReadsFromAnOffsetAndStopsAtTheLength() {
        val c = client()
        val content = ByteArray(200_000) { (it % 251).toByte() }
        server!!.file("/user/trophy2/nobackup/conf/NPWR00000_00/TROPHY.UCP", content)
        val part = c.fetchRange("/user/trophy2/nobackup/conf/NPWR00000_00/TROPHY.UCP", offset = 1_000, length = 96)
        assertArrayEquals(content.copyOfRange(1_000, 1_096), part)
        val tail = c.fetchRange("/user/trophy2/nobackup/conf/NPWR00000_00/TROPHY.UCP", offset = 199_990, length = 96)
        assertArrayEquals(content.copyOfRange(199_990, 200_000), tail) // fewer at the end of the file
        assertEquals(200_000L, c.size("/user/trophy2/nobackup/conf/NPWR00000_00/TROPHY.UCP"))
    }

    // A refused RETR has no second reply: waiting for one turned "no such file" into a read timeout, not final.
    @Test
    fun aMissingFileFailsAtOnceAndFinal() {
        val c = client(readTimeoutMs = 3_000)
        val started = System.currentTimeMillis()
        val e = assertThrows(FtpException::class.java) { c.fetch("/user/home/00000001/username.dat", maxBytes = 64) }
        assertTrue(e.final)
        assertTrue(e.missing)
        assertTrue(System.currentTimeMillis() - started < 2_000)
        assertEquals(null, c.size("/user/home/00000001/username.dat"))
    }

    // As for a refused RETR: no second reply comes, so the server's "no" must not become a timeout.
    @Test
    fun aRefusedListingFailsAtOnceAndFinal() {
        val s = MockFtp(mlsd = false, refuseList = true).also { server = it; it.start() }
        s.dir("/system_data/priv/appmeta", emptyList())
        val c = FtpClient(FtpClient.Config(host = "127.0.0.1", port = s.port, connectTimeoutMs = 2_000, readTimeoutMs = 3_000))
        val started = System.currentTimeMillis()
        assertTrue(assertThrows(FtpException::class.java) { c.list("/system_data/priv/appmeta") }.final)
        assertTrue(System.currentTimeMillis() - started < 2_000)
    }

    // The Store moves and deletes whole folders: what the payload menu's listing hides, it has to see.
    @Test
    fun theWholeListingHasDottedNamesAndLinksAndFailsOnANameNoCommandCanCarry() {
        for (mlsd in listOf(false, true)) {
            val c = client(mlsd)
            val nodes = listOf(MockFtp.Node("..", isDir = true), MockFtp.Node("Jogo...rom", size = 3), MockFtp.Node("roms", isSymlink = true, target = "/mnt/usb0/roms"))
            server!!.dir("/data/homebrew/PPSA99999", nodes)
            val all = c.listAll("/data/homebrew/PPSA99999")
            assertEquals(listOf("Jogo...rom", "roms"), all.map { it.name })
            assertEquals("/data/homebrew/PPSA99999/Jogo...rom", all[0].path)
            assertTrue(all[1].isSymlink && !all[1].isDirectory)
            assertEquals(emptyList<FtpEntry>(), c.list("/data/homebrew/PPSA99999")) // the payload menu's stays strict

            for (name in listOf("a/b", "a\\b", "a\u0001b", "\u00e9\\b", "\uD83D\uDE00\\b")) {
                server!!.dir("/data/homebrew/PPSA99999", nodes + MockFtp.Node(name))
                assertTrue(assertThrows(FtpException::class.java) { c.listAll("/data/homebrew/PPSA99999") }.final)
                assertEquals(emptyList<FtpEntry>(), c.list("/data/homebrew/PPSA99999"))
            }
            server!!.close()
        }
    }

    // A listing cut short looks like a folder with fewer files: the ones left out would be lost without a word.
    @Test
    fun aListingTheServerReportsAbortedIsNotAWholeFolder() {
        val c = client()
        server!!.dir("/data/x", listOf(MockFtp.Node("a.bin")))
        server!!.listReply = "426 Transfer aborted"
        assertFalse(assertThrows(FtpException::class.java) { c.listAll("/data/x") }.final)
        assertThrows(FtpException::class.java) { c.list("/data/x") }
    }

    // Anyone on the network can fill a folder: its listing is not read without end.
    @Test
    fun aListingLongerThanTheLimitIsRefusedAndNeverCut() {
        for (mlsd in listOf(false, true)) {
            val c = client(mlsd)
            server!!.dir("/data/x", (1..5_000).map { MockFtp.Node("$it.json") })
            assertEquals(5_000, FirstAnsweringTransport(listOf(c)).list("/data/x", 1 shl 20).size)
            val e = assertThrows(FtpException::class.java) { FirstAnsweringTransport(listOf(c)).list("/data/x", 64 shl 10) }
            assertTrue(e.final && !e.missing) // the console is there, and so is the folder
            assertEquals(5_000, c.list("/data/x").size)
            server!!.close()
        }
    }

    // "No size" is an answer; a console gone while asked is not.
    @Test
    fun aConsoleGoneWhileAskedASizeIsNotAnAnswer() {
        val s = MockFtp(mlsd = false, dropOnSize = true).also { server = it; it.start() }
        val c = FtpClient(FtpClient.Config(host = "127.0.0.1", port = s.port, connectTimeoutMs = 2_000, readTimeoutMs = 3_000))
        assertFalse(assertThrows(FtpException::class.java) { c.size("/user/trophy2/nobackup/conf/NPWR00000_00/TROPHY.UCP") }.final)
    }

    // A transfer that broke off (426) is not a whole file, even though the data connection closed normally.
    @Test
    fun aTransferTheServerReportsAbortedIsNotAWholeFile() {
        val s = MockFtp(mlsd = false, abortRetr = true).also { server = it; it.start() }
        s.file("/user/home/00000001/trophy/db/trophy_local.db", ByteArray(1_000) { 7 })
        val c = FtpClient(FtpClient.Config(host = "127.0.0.1", port = s.port, connectTimeoutMs = 2_000, readTimeoutMs = 4_000))
        val e = assertThrows(FtpException::class.java) { c.fetch("/user/home/00000001/trophy/db/trophy_local.db", maxBytes = 4_096) }
        assertFalse(e.final) // asking again may work
    }

    private val autoload = "/data/ps5_autoloader/autoload.txt"

    /** Turns new.elf's start-at-boot on, through the engine and the real client, on [s]. */
    private fun bootOn(s: MockFtp, maxConfigBytes: Int = 1 shl 20): BootResult {
        server = s
        s.start()
        val c = FtpClient(FtpClient.Config(host = "127.0.0.1", port = s.port, connectTimeoutMs = 2_000, readTimeoutMs = 3_000))
        val item = PayloadItem(
            name = "new.elf", path = "/data/ps5_autoloader/new.elf", folderId = "autoloader", size = 10, version = "",
            description = "", source = "", port = 9021, critical = false, bootMechanism = PayloadLayout.AutoStart.LIST,
            configPath = autoload, onBoot = false,
        )
        return PayloadsEngine(PayloadLayout.Kind.PS5, "127.0.0.1", c, FakeLoader(true), maxConfigBytes = maxConfigBytes).setBoot(item, on = true)
    }

    // Regression: a refused read of the start-at-boot list was taken for "no list yet" and the list was overwritten.
    @Test
    fun aBootListThatExistsButCannotBeReadIsNeverOverwritten() {
        val list = "first.elf\nsecond.elf\n".toByteArray()
        val servers = listOf(
            MockFtp(mlsd = false, refuseRetr = "550 Too many open files") to 1024,
            MockFtp(mlsd = false, refuseRetr = "451 Requested action aborted") to 1024,
            MockFtp(mlsd = false, refuseRetr = "550 Too many open files", noSize = true) to 1024, // cannot tell: not absent
            MockFtp(mlsd = false) to 4, // over the size limit
        )
        for ((s, limit) in servers) {
            s.file(autoload, list)
            assertEquals(BootResult.Failed, bootOn(s, limit))
            assertArrayEquals(list, s.content(autoload))
            s.close()
        }
    }

    // SIZE says no such file, but RETR fails for a passing reason: not proof enough to start a new list.
    @Test
    fun aBootListIsNotCreatedWhenTheReadFailsForAnotherReason() {
        val s = MockFtp(mlsd = false, refuseRetr = "451 Requested action aborted")
        assertEquals(BootResult.Failed, bootOn(s))
        assertFalse(s.has(autoload))
    }

    @Test
    fun aBootListThatDoesNotExistIsCreated() {
        val s = MockFtp(mlsd = false)
        assertEquals(BootResult.Changed(true), bootOn(s))
        assertEquals("new.elf\n", String(s.content(autoload)!!))
    }

    // Numbers no address or port has: the console's failure to report, never a crash.
    @Test
    fun aPassiveReplyWithImpossibleNumbersIsAnFtpError() {
        for (reply in listOf("227 x (127,0,0,1,999,1)", "227 x (127,0,0,1,99999999999,1)", "227 x (300,0,0,1,4,1)", "227 x (127,0,0,1,0,0)", "227 no address")) {
            val s = MockFtp(mlsd = false, pasvReply = reply).also { it.start() }
            s.file("/data/a.txt", "a".toByteArray())
            val c = FtpClient(FtpClient.Config(host = "127.0.0.1", port = s.port, connectTimeoutMs = 2_000, readTimeoutMs = 3_000))
            val error = assertThrows(FtpException::class.java) { c.fetch("/data/a.txt", 10) }
            assertFalse(reply, error.final)
            assertEquals(reply, "the console did not open a data connection", error.message) // refused, not tried
            s.close()
        }
    }

    // Regression: the client went to whatever address the answer to PASV named.
    @Test
    fun theDataConnectionGoesToTheConsoleWhateverAddressItNames() {
        val s = MockFtp(mlsd = false, pasvHost = "127.0.0.2").also { it.start() }
        s.file("/data/a.txt", "abc".toByteArray())
        s.dir("/data", listOf(MockFtp.Node("a.txt", size = 3)))
        val c = FtpClient(FtpClient.Config(host = "127.0.0.1", port = s.port, connectTimeoutMs = 2_000, readTimeoutMs = 3_000))
        val read = runCatching { String(c.fetch("/data/a.txt", 10)) + c.list("/data").single().name }
        c.runCatching { store("/data/b.txt", "b".toByteArray()) }
        assertEquals(0, s.strayed.get())
        assertEquals("abca.txt", read.getOrThrow())
        assertEquals("b", String(s.content("/data/b.txt")!!))
        s.close()
    }

    // Regression: the reply after the upload was not looked at, so a full disk left a short list and "it starts at boot".
    @Test
    fun aBootListTheConsoleHasNoRoomForIsPutBackAsItWas() {
        val list = "first.elf\nsecond.elf\n".toByteArray()
        val s = MockFtp(mlsd = false).apply { file(autoload, list); room = list.size }
        assertEquals(BootResult.Failed, bootOn(s))
        assertArrayEquals(list, s.content(autoload))
        s.close()

        val without = MockFtp(mlsd = false).apply { room = 3 }
        assertEquals(BootResult.Failed, bootOn(without))
        assertFalse(without.has(autoload)) // there was none: a part of one is not left either
    }

    @Test
    fun storeAndDeleteRoundTrip() {
        val c = client()
        c.store("/data/ps5_autoloader/autoload.txt", "kstuff.elf\n".toByteArray())
        assertArrayEquals("kstuff.elf\n".toByteArray(), server!!.content("/data/ps5_autoloader/autoload.txt"))
        c.delete("/data/ps5_autoloader/autoload.txt")
        assertFalse(server!!.has("/data/ps5_autoloader/autoload.txt"))
    }

    /** The Store's file server reads while the job changes: only the job's own request is asked about, and only while it is. */
    @Test
    fun aReadingBesideAChangeIsNotAskedAbout() {
        val c = client()
        server!!.file("/data/a", byteArrayOf(1))
        var asked = 0
        c.asking({ if (asked++ == 0) thread { c.fetch("/data/a", 10) }.join() }) { c.store("/data/b", byteArrayOf(2)) }
        c.delete("/data/b")
        assertThrows(FtpException::class.java) { c.asking({ throw FtpException("another") }) { c.delete("/data/a") } }
        assertEquals(1 to true, asked to server!!.has("/data/a"))
    }

    @Test
    fun aStreamedUploadIsWholeOnlyWhenTheServerSaysSo() {
        val c = client()
        val content = ByteArray(200_000) { (it % 251).toByte() }
        c.upload("/data/orbislink/staging/LAPY00000.pkg") { out -> out.write(content, 0, 100_000); out.write(content, 100_000, 100_000) }
        assertArrayEquals(content, server!!.content("/data/orbislink/staging/LAPY00000.pkg"))

        server!!.storReply = "552 No space left"
        val full = assertThrows(FtpException::class.java) { c.upload("/data/x") { it.write(1) } }
        assertTrue(full.final)

        // The reader's own failure is not the console's.
        assertThrows(IllegalStateException::class.java) { c.upload("/data/x") { error("the download broke off") } }
    }

    // A socket write has no timeout: a console that went away mid-upload would hold the job for many minutes.
    @Test(timeout = 20_000)
    fun anUploadAConsoleStopsTakingFails() {
        val s = MockFtp(mlsd = false).also { server = it; it.stuckStor = true; it.start() }
        val c = FtpClient(FtpClient.Config(host = "127.0.0.1", port = s.port, connectTimeoutMs = 2_000, readTimeoutMs = 1_000, writeTimeoutMs = 600))
        val started = System.currentTimeMillis()
        val e = assertThrows(FtpException::class.java) { c.upload("/data/x") { out -> repeat(1_000) { out.write(ByteArray(64 * 1024)) } } }
        assertFalse(e.final)
        assertTrue(System.currentTimeMillis() - started < 10_000)
    }

    @Test
    fun aFolderWithSomethingInItIsToldFromWhatIsNoFolder() {
        val c = client()
        c.makeDir("/data/orbislink")
        server!!.file("/data/orbislink/a", byteArrayOf(1))
        assertTrue(assertThrows(FtpException::class.java) { c.removeDir("/data/orbislink") }.notEmpty)
        val link = assertThrows(FtpException::class.java) { c.removeDir("/data/link") }
        assertTrue(link.final && !link.notEmpty)
    }

    private fun MockFtp.removals() = commands.filter { it.startsWith("DELE") || it.startsWith("RMD") }

    private fun refused(c: FtpClient, path: String = "/data/one") = assertThrows(FtpException::class.java) { c.removeFolderOrLink(path) }

    // The answers of a PS4 with nexHEN 1.10, word for word, as in the PC's tests.
    @Test
    fun aListedFolderIsAskedForWithDeleAndOnlyThenWithRmd() {
        val c = client()
        val s = server!!
        s.answers = { mapOf("DELE /data/one" to "550 Operation not permitted\r\n", "RMD /data/one" to "550 Directory not empty\r\n")[it] }
        assertTrue(refused(c).notEmpty)
        assertEquals(listOf("DELE /data/one", "RMD /data/one"), s.removals())

        // DELE took the link: RMD, which on some servers is of where it led, is not sent.
        s.commands.clear()
        s.answers = { if (it.startsWith("DELE")) "250 Done\r\n" else null }
        c.removeFolderOrLink("/data/one")
        assertEquals(listOf("DELE /data/one"), s.removals())

        // A no for now is no answer to go by, whatever its words.
        s.commands.clear()
        s.answers = { if (it.startsWith("DELE")) "450 Directory not empty\r\n" else null }
        assertFalse(refused(c).notEmpty)
        assertEquals(listOf("DELE /data/one"), s.removals())
        s.answers = { if (it.startsWith("DELE")) "550 No\r\n" else if (it.startsWith("RMD")) "450 Directory not empty\r\n" else null }
        assertFalse(refused(c).notEmpty)
    }

    // A last line may be in a known form while the ones before it are about another folder, or the rest never came.
    @Test
    fun anAnswerIsJudgedWholeAsItCameFromTheConsole() {
        val c = client()
        fun full(answer: String, hangsUp: Boolean = false): Boolean {
            server!!.hangsUp = hangsUp
            server!!.answers = { if (it.startsWith("RMD")) answer else null }
            return assertThrows(FtpException::class.java) { c.removeDir("/data/one") }.notEmpty
        }
        assertTrue(full("550 Directory not empty\r\n"))
        assertTrue(full("550 Directory not empty\n"))
        for (answer in listOf(
            "550-Cannot remove /mnt/one\r\n550 Directory not empty\r\n",
            "550-Cannot remove\r\n /mnt/one\r\n550 Directory not empty\r\n",
            "550-Directory not empty\r\n550 /mnt/one\r\n",
            "550-Directory not empty\r\n550 \r\n",
            "550-\r\n550 Directory not empty\r\n",
            "550 Directory not empty\r/mnt/one\r\n",
        )) assertFalse(answer, full(answer))
        for (cut in listOf("550-Directory not empty\r\n", "550 Directory not empty")) assertFalse(cut, full(cut, hangsUp = true))
    }

    @Test
    fun aNameWithSpacesAroundItIsSentAsItWasListed() {
        for (mlsd in listOf(false, true)) {
            server?.close()
            val c = client(mlsd)
            val s = server!!
            val names = listOf("one", "one ", " one", " one  ")
            s.dir("/data/pair", names.map { MockFtp.Node(it, isDir = true) } + MockFtp.Node(" a.bin ", size = 1))
            names.forEach { s.folders += "/data/pair/$it" }
            val listed = c.listAll("/data/pair")
            assertEquals((names + " a.bin ").toSet(), listed.map { it.name }.toSet())
            listed.filter { it.isDirectory && it.name != "one" }.forEach { c.removeFolderOrLink(it.path) }
            assertEquals(setOf("/data/pair/one"), s.folders)
            assertEquals((names - "one").flatMap { listOf("DELE /data/pair/$it", "RMD /data/pair/$it") }.toSet(), s.removals().toSet())
        }
    }

    /** The PC's rule (its readRefusal): what a mounted folder holds is lost when a name is read as the reason. */
    // Files copied from an old PC: the bytes of their names are no UTF-8, and only those very bytes name them.
    @Test
    fun aNameThatIsNotUtf8IsSentAsItWasListed() {
        for (mlsd in listOf(false, true)) for ((charset, name) in listOf(Charsets.ISO_8859_1 to "Cora\u00e7\u00e3o", Charsets.ISO_8859_1 to "\u00e7\u00e3\u00bf \u00c0\u00af", charset("Shift_JIS") to "\u30bd\u30cb\u30c3\u30af", charset("Shift_JIS") to "\u30bd", Charsets.UTF_8 to "Cora\u00e7\u00e3o \uD83D\uDE00")) {
            val s = MockFtp(mlsd, live = true, charset = charset).also { server = it; it.start() }
            s.folders += listOf("/roms", "/roms/$name")
            s.file("/roms/$name/$name.gba", ByteArray(3))
            s.answers = { if (it == "RMD /roms/$name") "550 /roms/$name: Directory not empty\r\n" else null }
            val c = FtpClient(FtpClient.Config(host = "127.0.0.1", port = s.port, connectTimeoutMs = 2_000, readTimeoutMs = 4_000))
            val folder = c.listAll("/roms").single().path
            if (charset == Charsets.UTF_8) assertEquals("/roms/$name", folder)
            val file = c.listAll(folder).single().path
            assertEquals(3L, c.size(file))
            assertTrue(assertThrows(FtpException::class.java) { c.removeDir(folder) }.notEmpty)
            c.openToAll(file)
            c.rename(file, "$file.old")
            assertArrayEquals(ByteArray(3), s.content("/roms/$name/$name.gba.old"))
            s.close()
        }
    }

    @Test
    fun onlyAClearAnswerAboutThePathAskedForSaysAFolderIsNotEmpty() {
        val path = "/data/one"
        for (answer in listOf("%w", "%w.", "%a: %w", "%a/: %w", "%w: %a", "%w: %a/", "%w (%a)", "%a: %w (39)", "\"%a\": %w", "RMD %a: %w: %a", "`%a': %w", "'%a/' %w",
            "%a - %w", "Can't remove %a, %w", "%a: %w (os error 39)", "%w (os error 39)", "ENOTEMPTY: %w, rmdir '%a'",
            "Could not delete dir %a: remove %a: %w", "Directory delete failed: remove %a: %w", "[Errno 39] %w: '%a'", "Can't remove directory: %w")) {
            val said = "server said: 550 " + answer.replace("%w", "Directory not empty").replace("%a", path)
            assertTrue(said, FtpClient.saysNotEmpty(said, path))
            assertTrue(said, FtpClient.saysNotEmpty(said, "$path/"))
        }
        for (answer in listOf("$path is not empty", "Directory $path is not empty.", "The directory $path/ is not empty", "The directory is not empty.", "Directory is not empty.")) {
            assertTrue(answer, FtpClient.saysNotEmpty("server said: 550 $answer", path))
        }
        for (real in listOf(
            "/data/one: Two", "/data/one, Two", "/data/one - Two", "/data/one' old", "/data/one: 2", "/data/one (2)", "/data/one directory",
            "/data/one2", "/data/one 2", "/data/one/2", "/data/One", "/x/data/one", "x/data/one", "/mnt/usual/one", "\\mnt\\usual",
            "/data/one'", "/data/one.", "/data/one ", "/data/one:", "/data/one: Directory", "/data/one - Directory", "mnt/usb0/games", "data/one", "mnt\\games", "games", "%2Fmnt%2Fgames",
        )) for (answer in listOf("%r: %w", "%r/: %w", "'%r': %w", "%w: %r", "%w (%r)", "Cannot remove %r: %w", "ENOTEMPTY: %w, rmdir '%r'", "%r is not empty",
            "Cannot remove %r\n550 %w", "%w\n550-%r\n550 %w")) {
            val said = "server said: 550 " + answer.replace("%w", "Directory not empty").replace("%r", real)
            assertFalse(said, FtpClient.saysNotEmpty(said, path))
        }
        for (answer in listOf(
            "Device busy", "Not a directory", "Operation not permitted", "Could not delete the directory.", "Not a directory, or not empty",
            "/mnt/not empty/one: Device busy", "/data/one: Resource in use: not empty", "/data/one not empty: Device busy", "/data/one: not empty: Device busy",
            "Device busy: /data/one: not empty", "not empty: Device busy", "Device busy: not empty",
            "not/data/one empty: Device busy", "not empty \u00e9: 16",
            "\u0001: Directory not empty", "Input/output error", "Remove failed: Directory not empty", "Directory not empty (${"1".repeat(20_000)})",
            "can't remove directory ".repeat(5_000) + "not empty",
        )) assertFalse(answer.take(80), FtpClient.saysNotEmpty("server said: 550 $answer", path))
        assertFalse("not final", FtpClient.saysNotEmpty("server said: 450 Directory not empty", path))
        for (named in listOf("/data/Not Empty/one", "/data/not a directory")) {
            assertFalse(FtpClient.saysNotEmpty("server said: 550 Directory not empty", named))
            assertFalse(FtpClient.saysNotEmpty("server said: 550 $named: Device busy", named))
        }
    }

    @Test
    fun foldersRenamesPermissionsAndRanges() {
        foldersRenamesPermissionsAndRanges("250 Done")
        foldersRenamesPermissionsAndRanges("226 Done")
    }

    private fun foldersRenamesPermissionsAndRanges(done: String) {
        server?.close()
        val c = client()
        server!!.done = done
        c.makeDir("/data/orbislink")
        c.makeDir("/data/orbislink") // there already: refused by MKD, told by CWD
        c.removeDir("/data/orbislink")
        assertFalse("/data/orbislink" in server!!.folders)
        server!!.file("/data/a", byteArrayOf(1, 2, 3, 4, 5))
        c.rename("/data/a", "/data/b")
        assertFalse(server!!.has("/data/a"))
        assertTrue(assertThrows(FtpException::class.java) { c.rename("/data/a", "/data/c") }.final)
        c.openToAll("/data/b")
        assertTrue("/data/b" in server!!.opened)
        assertTrue(assertThrows(FtpException::class.java) { c.openToAll("/data/gone") }.final)
        val part = java.io.ByteArrayOutputStream()
        c.copyRange("/data/b", offset = 1, length = 3, sink = part)
        assertArrayEquals(byteArrayOf(2, 3, 4), part.toByteArray())
        c.delete("/data/b")
        assertFalse(server!!.has("/data/b"))
    }

    @Test
    fun aServerThatNeverAnswersFailsWithinTheReadTimeout() {
        val stalled = MockFtp(mlsd = false, stall = true).also { server = it; it.start() }
        val c = FtpClient(FtpClient.Config(host = "127.0.0.1", port = stalled.port, connectTimeoutMs = 2_000, readTimeoutMs = 400))
        val started = System.currentTimeMillis()
        assertThrows(FtpException::class.java) { c.list("/data/payloads") }
        assertTrue(System.currentTimeMillis() - started < 3_000)
    }

    // Another app's connection, or this one's own on its way out: nothing was sent yet, so asking again changes nothing twice.
    @Test
    fun aServerWithNoRoomIsAskedAgainForAFewSecondsAndNothingIsSentTwice() {
        client()
        val s = server!!
        val c = FtpClient(FtpClient.Config("127.0.0.1", s.port, readTimeoutMs = 4_000, busyMs = 8_000))
        for (reply in listOf("421 Too many connections", null)) {
            s.full = reply
            s.file("/data/a", byteArrayOf(1))
            s.turnsAway.set(3)
            c.delete("/data/a")
            assertEquals(listOf("DELE /data/a"), s.commands)
            s.commands.clear()
        }
        s.file("/data/a", byteArrayOf(1))
        s.mutes = { it.startsWith("DELE") }
        assertThrows(FtpException::class.java) { c.delete("/data/a") }
        assertEquals(listOf("DELE /data/a"), s.commands)
        s.turnsAway.set(Int.MAX_VALUE)
        val hasty = FtpClient(FtpClient.Config("127.0.0.1", s.port, busyMs = 500))
        val started = System.nanoTime()
        assertFalse(assertThrows(FtpException::class.java) { hasty.size("/data/a") }.final)
        assertTrue((System.nanoTime() - started) / 1_000_000 in 500..3_000)
    }

    // A page asks for folder after folder, and a wait for each would be a minute.
    @Test
    fun onlyAClientThatIsToldToWaitAsksAServerWithNoRoomAgain() {
        val c = client()
        server!!.turnsAway.set(100)
        assertEquals(8, PayloadCatalog.load(PayloadLayout.Kind.PS5, c).unreachableFolders.size)
        assertEquals(92, server!!.turnsAway.get())
    }

    // One that does not listen while it has a connection; one that was not there a moment ago is off, and nobody waits for it.
    @Test
    fun aServerThatWasThereAMomentAgoIsAskedAgainWhenItRefuses() {
        fun ms(call: () -> Unit) = System.nanoTime().let { started -> call(); (System.nanoTime() - started) / 1_000_000 }
        val off = java.net.ServerSocket(0).use { it.localPort }
        assertTrue(ms { assertThrows(FtpException::class.java) { FtpClient(FtpClient.Config("127.0.0.1", off, busyMs = 8_000)).size("/data/a") } } < 250)
        client().size("/data/a")
        val port = server!!.port
        server!!.close()
        kotlin.concurrent.thread { Thread.sleep(600); server = MockFtp(mlsd = false).also { it.file("/data/a", byteArrayOf(1)); it.start(port) } }
        assertEquals(1L, FtpClient(FtpClient.Config("127.0.0.1", port, busyMs = 8_000)).size("/data/a")) // another client, as the job's is not its activity file's
    }

    // ── pure parser tests (no socket) ───────────────────────────────────────────

    @Test
    fun parsesAUnixListing() {
        val listing = "drwxr-xr-x  2 ps4 ps4   4096 Jan 01 00:00 plugins\r\n" +
            "-rw-r--r--  1 ps4 ps4    128 Jan 01 00:00 goldhen.bin\r\n" +
            "lrwxrwxrwx  1 ps4 ps4      0 Jan 01 00:00 link.elf -> /data/evil.elf\r\n"
        val entries = FtpClient.parseListing(listing, "/data/payloads")
        assertEquals(listOf("plugins", "goldhen.bin", "link.elf"), entries.map { it.name })
        assertEquals(128L, entries.first { it.name == "goldhen.bin" }.size)
        assertTrue(entries.first { it.name == "link.elf" }.isSymlink)
        assertTrue(entries.first { it.name == "plugins" }.isDirectory)
        assertEquals("/data/payloads/goldhen.bin", entries.first { it.name == "goldhen.bin" }.path)
    }

    /** What a server does not say is not known: neither open nor closed. */
    @Test
    fun tellsWhatIsOpenToEveryone() {
        for ((mode, open) in listOf("drwxrwxrwx" to true, "-rwxrwxrwt" to true, "-rwxrwxrwx+" to true, "drwxr-xr-x" to false, "-rwxrwxrw-" to false, "-rwxrwxrwT" to false, "-rwSrwxrwx" to false, "---------x" to false, "-something" to null)) {
            assertEquals(mode, open, FtpClient.parseListing("$mode 1 root root 1 Mar 15 2024 a\r\n", "/data").single().open)
        }
        assertEquals(null, FtpClient.parseListing("01-15-24  10:22AM  5  a\r\n", "/data").single().open)
        for ((fact, open) in listOf("UNIX.mode=0777;" to true, "UNIX.mode=777;" to true, "unix.mode=100777;" to true, "UNIX.mode=0755;" to false, "UNIX.mode=x;" to null, "perm=adfrw;" to null)) {
            assertEquals(fact, open, FtpClient.parseMachineListing("type=file;size=1;$fact a\r\n", "/data").single().open)
        }
    }

    /** Without its spaces, a name is that of another file or folder. */
    @Test
    fun keepsTheSpacesAroundAName() {
        val listing = "-rw-r--r-- 1 root root 1 Mar 15  2024  a \r\n01-15-24  10:22AM       <DIR>          b \r\nc \r\n"
        assertEquals(listOf("/data/b ", "/data/ a ", "/data/c "), FtpClient.parseListing(listing, "/data").map { it.path })
        assertEquals(listOf("01-15-24 10:22AM", "Mar 15 2024", ""), FtpClient.parseListing(listing, "/data").map { it.modified })
    }

    @Test
    fun parsesAnMlsdListing() {
        val listing = "type=cdir;modify=20260101000000; .\r\n" +
            "type=dir;size=0;modify=20260101000000; plugins\r\n" +
            "type=file;size=99;modify=20260101000000; etahen.elf\r\n" +
            "type=OS.unix=symlink;size=0; link.elf\r\n"
        val entries = FtpClient.parseMachineListing(listing, "/data/etaHEN/payloads")
        assertEquals(listOf("plugins", "etahen.elf", "link.elf"), entries.map { it.name })
        assertEquals(99L, entries.first { it.name == "etahen.elf" }.size)
        assertEquals("20260101000000", entries.first { it.name == "etahen.elf" }.modified)
        assertTrue(entries.first { it.name == "link.elf" }.isSymlink)
        assertFalse(entries.any { it.name == "." })
    }
}
