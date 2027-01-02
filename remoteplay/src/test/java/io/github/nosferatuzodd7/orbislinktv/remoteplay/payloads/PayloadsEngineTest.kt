// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.AutoStart
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.Kind
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The catalog builder and the engine over fake FTP/loader backends. Example addresses only (RFC 5737). */
class PayloadsEngineTest {
    private val host = "198.51.100.10"

    private fun entry(dir: String, name: String, size: Long = 10, isDir: Boolean = false) =
        FtpEntry(name = name, path = "$dir/$name", size = size, isDirectory = isDir)

    @Test
    fun buildsThePs4CatalogWithBootStateAndMarksUnreadableFolders() {
        val t = FakeTransport()
        t.dir("/data/GoldHEN/payloads", entry("/data/GoldHEN/payloads", "goldhen.bin", size = 500))
        // /data/payloads is not defined -> reported as missing (not as not answering), not a crash.
        t.dir(
            "/data/GoldHEN/plugins",
            entry("/data/GoldHEN/plugins", "game_patch.prx"),
            entry("/data/GoldHEN/plugins", "afr.prx"),
        )
        t.text(
            "/data/GoldHEN/plugins.ini",
            "[default]\n/data/GoldHEN/plugins/game_patch.prx=true\n/data/GoldHEN/plugins/afr.prx=false\n",
        )

        val catalog = PayloadCatalog.load(Kind.PS4, t)
        assertTrue(catalog.missingFolders.contains("/data/payloads"))
        assertTrue(catalog.unreachableFolders.isEmpty())
        assertEquals(
            listOf("/data/nexHEN/payloads", "/data/GoldHEN/payloads", "/data/payloads", "/data/GoldHEN/plugins"),
            catalog.searchedFolders,
        )
        assertEquals(PayloadLayout.Activator.GOLDHEN, catalog.activator)

        val goldhen = catalog.items.first { it.name == "goldhen.bin" }
        assertTrue(goldhen.critical)
        assertTrue(goldhen.sendable)
        assertEquals(9090, goldhen.port)
        assertEquals(AutoStart.NONE, goldhen.bootMechanism)
        assertTrue(goldhen.description.isNotEmpty()) // known payload

        val gamePatch = catalog.items.first { it.name == "game_patch.prx" }
        assertEquals(AutoStart.INI, gamePatch.bootMechanism)
        assertTrue(gamePatch.onBoot)
        assertFalse(gamePatch.sendable) // a plugin, not a loader payload
        assertFalse(catalog.items.first { it.name == "afr.prx" }.onBoot)
    }

    @Test
    fun ps5MarkerAndNestedListUnderstoodForBootState() {
        val t = FakeTransport()
        t.dir(
            "/data/etaHEN/payloads",
            entry("/data/etaHEN/payloads", "etahen.elf"),
            entry("/data/etaHEN/payloads", "etahen.elf.auto_start"), // the marker
            entry("/data/etaHEN/payloads", "ftpsrv.elf"),
        )
        t.dir("/data/etaHEN/plugins") // empty
        t.dir("/data/ps5_autoloader", entry("/data/ps5_autoloader", "kstuff.elf"))
        t.text("/data/ps5_autoloader/autoload.txt", "kstuff.elf\n")
        // PLDMGR: a sub-folder per payload a level down.
        t.dir("/data/pldmgr/payloads", entry("/data/pldmgr/payloads", "websrv", isDir = true))
        t.dir("/data/pldmgr/payloads/websrv", entry("/data/pldmgr/payloads/websrv", "websrv.elf"))
        t.text("/data/pldmgr/autoload.txt", "websrv.elf\n")

        val items = PayloadCatalog.load(Kind.PS5, t).items
        assertTrue(items.first { it.name == "etahen.elf" }.onBoot) // its marker is there
        assertFalse(items.first { it.name == "ftpsrv.elf" }.onBoot)
        assertFalse(items.any { it.name == "etahen.elf.auto_start" }) // the marker is not itself a payload
        assertTrue(items.first { it.name == "kstuff.elf" }.onBoot) // listed in autoload.txt
        val websrv = items.first { it.name == "websrv.elf" }
        assertEquals("/data/pldmgr/payloads/websrv/websrv.elf", websrv.path)
        assertTrue(websrv.onBoot)
    }

    // Payload Manager since its folders changed: each payload two levels down, under repo or local. What starts at boot is
    // its own page's to change: one wrong line can stop its whole list.
    @Test
    fun payloadManagersSlotsAreReadAndItsListIsLeftAlone() {
        val home = "/data/pldmgr/payloads"
        for (slot in listOf("repo", "local")) {
            val t = FakeTransport()
            t.dir(home, entry(home, slot, isDir = true), entry(home, "old", isDir = true))
            t.dir("$home/$slot", entry("$home/$slot", "websrv", isDir = true), entry("$home/$slot", "mine.elf")) // one put there by hand
            t.dir("$home/$slot/websrv", entry("$home/$slot/websrv", "websrv.elf"), entry("$home/$slot/websrv", "websrv.elf.json"))
            t.dir("$home/old", entry("$home/old", "ftpsrv.elf")) // left from before
            t.text("/data/pldmgr/autoload.txt", "websrv.elf\nftpsrv.elf\n")
            val items = PayloadCatalog.load(Kind.PS5, t).items
            assertEquals(slot, listOf("$home/old/ftpsrv.elf", "$home/$slot/mine.elf", "$home/$slot/websrv/websrv.elf"), items.map { it.path })
            assertEquals(setOf(AutoStart.NONE to false), items.map { it.bootMechanism to it.onBoot }.toSet())
            assertEquals(setOf<Int?>(9021), items.map { it.port }.toSet())
            for (item in items) assertEquals(BootResult.NotSupported, engine(t, loaderOk = true).setBoot(item, on = true))
            assertTrue(t.stored.isEmpty() && t.fetched.isEmpty())
        }
    }

    // A PS4 with nexHEN and a GoldHEN folder left from before: nexHEN's rules apply to every folder's files.
    @Test
    fun aNexhenConsoleRoutesEveryFolderByNexhenRules() {
        val t = FakeTransport()
        t.dir(
            "/data/nexHEN/payloads",
            entry("/data/nexHEN/payloads", "kstuff.elf"),
            entry("/data/nexHEN/payloads", "ps4debug.bin"),
            entry("/data/nexHEN/payloads", "payloads.ini"), // its own config: not listed
        )
        t.dir("/data/GoldHEN/payloads", entry("/data/GoldHEN/payloads", "goldhen.bin"))
        t.dir("/data/payloads", entry("/data/payloads", "old.elf"))
        val catalog = PayloadCatalog.load(Kind.PS4, t)
        assertEquals(PayloadLayout.Activator.NEXHEN, catalog.activator)
        assertEquals(9021, catalog.items.first { it.name == "kstuff.elf" }.port)
        assertEquals(9090, catalog.items.first { it.name == "ps4debug.bin" }.port)
        assertEquals(9021, catalog.items.first { it.name == "old.elf" }.port) // not GoldHEN's 9090
        assertEquals(9090, catalog.items.first { it.name == "goldhen.bin" }.port) // nexHEN's PS4 BIN loader
        assertFalse(catalog.items.any { it.name == "payloads.ini" })
        assertTrue("/data/GoldHEN/plugins" in catalog.missingFolders)

        // The same on a PS5: a .bin is listed but has no loader (9090 is nexHEN's package server there).
        val t5 = FakeTransport()
        t5.dir("/data/nexHEN/payloads", entry("/data/nexHEN/payloads", "a.elf"), entry("/data/nexHEN/payloads", "c.self"))
        t5.dir("/data/etaHEN/payloads", entry("/data/etaHEN/payloads", "b.bin"))
        val ps5 = PayloadCatalog.load(Kind.PS5, t5)
        assertEquals(PayloadLayout.Activator.NEXHEN, ps5.activator)
        assertEquals(9021, ps5.items.first { it.name == "a.elf" }.port)
        assertEquals(9021, ps5.items.firstOrNull { it.name == "c.self" }?.port)
        assertEquals(null, ps5.items.first { it.name == "b.bin" }.port)
        assertFalse(ps5.items.first { it.name == "b.bin" }.sendable)
    }

    @Test
    fun onionhensFoldersAreReadAndItsConfigIsNoPayload() {
        val t = FakeTransport()
        t.dir("/data/OnionHEN/payloads", entry("/data/OnionHEN/payloads", "kstuff.elf"), entry("/data/OnionHEN/payloads", "kstuff.elf.auto_start"), entry("/data/OnionHEN/payloads", "config.ini"))
        t.dir("/data/OnionHEN/plugins", entry("/data/OnionHEN/plugins", "FTPS00001.elf"))
        val catalog = PayloadCatalog.load(Kind.PS5, t)
        assertEquals(PayloadLayout.Activator.ONIONHEN, catalog.activator)
        assertEquals(listOf("FTPS00001.elf" to false, "kstuff.elf" to true), catalog.items.map { it.name to it.onBoot })
        assertTrue(catalog.items.all { it.port == 9021 && it.bootMechanism == AutoStart.MARKER && it.configPath.isEmpty() })
        assertTrue(PayloadCatalog.load(Kind.PS4, t).items.isEmpty())
    }

    // The name on the console's card decides the loaders, not a folder of nexHEN's left from before.
    @Test
    fun theEnablerThatAnswersDecidesTheLoaderRules() {
        val t = FakeTransport()
        t.dir("/data/nexHEN/payloads")
        t.dir("/data/payloads", entry("/data/payloads", "a.elf"))
        fun rules(kind: Kind, hen: String?) = PayloadCatalog.load(kind, t, hen = hen).let { it.activator to it.items.firstOrNull()?.port }
        assertEquals(PayloadLayout.Activator.GOLDHEN to 9090, rules(Kind.PS4, "GoldHEN"))
        assertEquals(PayloadLayout.Activator.NEXHEN to 9021, rules(Kind.PS4, "nexHEN"))
        assertEquals(PayloadLayout.Activator.ETAHEN, rules(Kind.PS5, "etaHEN").first)
        for (unknown in listOf("HEN", null)) assertEquals(PayloadLayout.Activator.NEXHEN to 9021, rules(Kind.PS4, unknown)) // the strictest
    }

    // Only on a PS5, and only when what runs is known: a guess of the loaders' rules says nothing of what was left.
    @Test
    fun whatAnotherEnablerLeftComesLastOnlyOnAPs5WhoseEnablerIsKnown() {
        fun left(kind: Kind, hen: String?, sure: Boolean = true): List<Pair<String, String?>> {
            val t = FakeTransport()
            for (folder in PayloadLayout.folders(kind)) t.dir(folder.path, entry(folder.path, if (folder.id == "nexhen-payloads") "z.elf" else "a.elf"))
            return PayloadsEngine(kind, host, t, FakeLoader(true)).loadCatalog(hen, sure).items.filter { PayloadLayout.owner(it.folderId) != null && "payloads" in it.folderId }.map { it.folderId to it.leftOf }
        }
        assertEquals(listOf("nexhen-payloads" to null, "etahen-payloads" to "etaHEN", "onionhen-payloads" to "OnionHEN"), left(Kind.PS5, "nexHEN"))
        for (none in listOf(left(Kind.PS5, "nexHEN", sure = false), left(Kind.PS5, "HEN"), left(Kind.PS5, null))) assertEquals(listOf("etahen-payloads" to null, "onionhen-payloads" to null, "nexhen-payloads" to null), none)
        for (hen in listOf("nexHEN", "GoldHEN", null)) assertEquals(listOf("nexhen-payloads" to null), left(Kind.PS4, hen))
    }

    // A PS5's FTP server is on 1337 (etaHEN) or 2121 (nexHEN): the first that answers is used and kept.
    @Test
    fun theFirstFtpServerThatAnswersIsUsedAndKept() {
        val silent = FakeTransport().apply { unreachable += "/data/nexHEN/payloads" }
        val live = FakeTransport().apply { dir("/data/nexHEN/payloads", entry("/data/nexHEN/payloads", "a.elf")) }
        val both = FirstAnsweringTransport(listOf(silent, live))
        assertEquals(listOf("a.elf"), both.list("/data/nexHEN/payloads").map { it.name })
        // Kept: a later "no such folder" from the live server is its answer, not a reason to try the silent one.
        val missing = assertThrows(FtpException::class.java) { both.list("/data/etaHEN/payloads") }
        assertTrue(missing.missing)
        // A server that answers "no such folder" is live too: it is chosen at once.
        val first = FirstAnsweringTransport(listOf(FakeTransport(), live))
        assertTrue(assertThrows(FtpException::class.java) { first.list("/nope") }.missing)
        assertTrue(assertThrows(FtpException::class.java) { first.list("/data/nexHEN/payloads") }.missing)
    }

    /** Each folder would wait for it as long again. One that answered and failed, or refused, is asked for the next. */
    @Test
    fun aConsoleThatSaysNothingIsAskedForOneFolderAlone() {
        ServerSocket(0, 8).use { mute ->
            val silent = FtpClient(FtpClient.Config("127.0.0.1", mute.localPort, connectTimeoutMs = 2_000, readTimeoutMs = 200))
            val refuses = FtpClient(FtpClient.Config("127.0.0.1", ServerSocket(0).use { it.localPort }))
            val cut = FakeTransport().apply { unreachable += PayloadLayout.folders(Kind.PS5).first().path }
            val all = PayloadLayout.folders(Kind.PS5).map { it.id }
            for ((candidates, told) in listOf(listOf(silent, silent) to (all to 1), listOf(silent, refuses) to (all to all.size), listOf(silent, cut, silent) to (all.take(1) to all.size))) {
                val files = FirstAnsweringTransport(candidates)
                var lists = 0
                val counted = object : PayloadTransport by files {
                    override fun list(dir: String, maxBytes: Int): List<FtpEntry> { lists++; return files.list(dir, maxBytes) }
                }
                assertEquals(told, PayloadCatalog.load(Kind.PS5, counted).unreachableFolders to lists)
            }
        }
    }

    @Test
    fun aWriteIsNeverSentToAnotherServer() {
        val kept = FakeTransport().apply { dir("/data") }
        val other = FakeTransport()
        val both = FirstAnsweringTransport(listOf(kept, other))
        both.list("/data")
        kept.gone = true
        assertThrows(FtpException::class.java) { both.store("/data/a", ByteArray(1)) }
        assertTrue(other.stored.isEmpty())
    }

    private fun engine(t: PayloadTransport, loaderOk: Boolean) =
        PayloadsEngine(Kind.PS5, host, t, FakeLoader(loaderOk))

    private fun item(name: String, path: String, port: Int? = 9021) = PayloadItem(
        name = name, path = path, folderId = "autoloader", size = 10, version = "", description = "", source = "",
        port = port, critical = false, bootMechanism = AutoStart.NONE, configPath = "", onBoot = false,
    )

    @Test
    fun executeSendsTheBytesToTheLoaderPort() {
        val t = FakeTransport().apply { files["/x.elf"] = ByteArray(128) }
        val loader = FakeLoader(accepts = true)
        val result = PayloadsEngine(Kind.PS5, host, t, loader).execute(item("x.elf", "/x.elf", port = 9021))
        assertEquals(ExecuteResult.Sent, result)
        assertEquals(1, loader.sends.size)
        assertEquals(host, loader.sends[0].host)
        assertEquals(9021, loader.sends[0].port)
        assertEquals(128, loader.sends[0].bytes)
    }

    @Test
    fun executeTellsAClosedPortFromALoaderThatStoppedTakingTheFile() {
        val t = FakeTransport().apply { files["/x.elf"] = ByteArray(8) }
        for ((opens, why) in listOf(false to RunFailure.PORT_CLOSED, true to RunFailure.CUT)) {
            val result = PayloadsEngine(Kind.PS5, host, t, FakeLoader(accepts = false, opens)).execute(item("x.elf", "/x.elf"))
            assertEquals(ExecuteResult.Failed(why), result)
        }
    }

    @Test
    fun executeRefusesANonSendableFileWithoutFetching() {
        val t = FakeTransport()
        val result = engine(t, loaderOk = true).execute(item("cfg.ini", "/cfg.ini", port = null))
        assertEquals(ExecuteResult.Failed(RunFailure.NOT_SUPPORTED), result)
        assertTrue(t.fetched.isEmpty())
    }

    @Test
    fun executeReportsAFetchFailureWhenTheFileIsGone() {
        val t = FakeTransport()
        val result = engine(t, loaderOk = true).execute(item("x.elf", "/x.elf"))
        assertEquals(ExecuteResult.Failed(RunFailure.FETCH), result)
    }

    @Test
    fun setBootMarkerWritesAndRemovesTheMarkerFile() {
        val t = FakeTransport()
        val e = engine(t, loaderOk = true)
        val marker = item("etahen.elf", "/data/etaHEN/payloads/etahen.elf").copy(bootMechanism = AutoStart.MARKER)
        assertEquals(BootResult.Changed(true), e.setBoot(marker, on = true))
        assertTrue(t.stored.containsKey("/data/etaHEN/payloads/etahen.elf.auto_start"))
        assertEquals(BootResult.Changed(false), e.setBoot(marker, on = false))
        assertTrue(t.deleted.contains("/data/etaHEN/payloads/etahen.elf.auto_start"))
    }

    // Regression: any refused DELE was read as "already off" while the console kept starting the file.
    @Test
    fun aMarkerIsOffOnlyWhenItIsReallyGone() {
        val t = FakeTransport().apply { refusesDelete = true }
        val e = engine(t, loaderOk = true)
        val marker = item("etahen.elf", "/data/etaHEN/payloads/etahen.elf").copy(bootMechanism = AutoStart.MARKER)
        assertEquals(BootResult.Changed(false), e.setBoot(marker, on = false))
        t.files["/data/etaHEN/payloads/etahen.elf.auto_start"] = ByteArray(0)
        assertEquals(BootResult.Failed, e.setBoot(marker, on = false))
    }

    @Test
    fun setBootListEditsTheAutoloadFile() {
        val t = FakeTransport().apply { text("/data/ps5_autoloader/autoload.txt", "kstuff.elf\n") }
        val e = engine(t, loaderOk = true)
        val listed = item("ftpsrv.elf", "/data/ps5_autoloader/ftpsrv.elf")
            .copy(bootMechanism = AutoStart.LIST, configPath = "/data/ps5_autoloader/autoload.txt")
        assertEquals(BootResult.Changed(true), e.setBoot(listed, on = true))
        assertEquals("kstuff.elf\nftpsrv.elf\n", String(t.stored["/data/ps5_autoloader/autoload.txt"]!!))
    }

    @Test
    fun setBootIniEditsPluginsIniEvenWhenItDoesNotYetExist() {
        val t = FakeTransport() // no plugins.ini on the console yet
        val e = engine(t, loaderOk = true)
        val plugin = item("afr.prx", "/data/GoldHEN/plugins/afr.prx", port = null)
            .copy(bootMechanism = AutoStart.INI, configPath = "/data/GoldHEN/plugins.ini")
        assertEquals(BootResult.Changed(true), e.setBoot(plugin, on = true))
        assertEquals("[default]\n/data/GoldHEN/plugins/afr.prx=true\n", String(t.stored["/data/GoldHEN/plugins.ini"]!!))
    }

    private val list = "/data/ps5_autoloader/autoload.txt"
    private fun listed(name: String) = item(name, "/data/ps5_autoloader/$name").copy(bootMechanism = AutoStart.LIST, configPath = list)

    // Regression: a line in another encoding came back as another name, and its payload no longer started.
    @Test
    fun aBootChangeLeavesEveryOtherByteOfTheListAsItWas() {
        val other = byteArrayOf('j'.code.toByte(), 0xE9.toByte()) + ".elf\n".toByteArray()
        for (own in listOf("outro.elf", "ação.elf")) {
            val t = FakeTransport().apply { files[list] = other }
            val e = engine(t, loaderOk = true)
            assertEquals(BootResult.Changed(true), e.setBoot(listed(own), on = true))
            assertArrayEquals(other + "$own\n".toByteArray(), t.files[list])
            assertEquals(BootResult.Changed(false), e.setBoot(listed(own), on = false))
            assertArrayEquals(other, t.files[list])
        }
    }

    // Regression: such a file was said to be off while the console started it, and turning it on wrote a "?" in its name.
    @Test
    fun aFileWhoseNameIsNotUtf8IsReadAndWrittenInTheBootListAsItIsOnTheDisk() {
        val name = "j\uDCE9.elf" // as FtpClient gives the byte E9
        val line = byteArrayOf('j'.code.toByte(), 0xE9.toByte()) + ".elf\n".toByteArray()
        val t = FakeTransport().apply { dir("/data/ps5_autoloader", FtpEntry(name, "/data/ps5_autoloader/$name")); files[list] = line }
        val e = engine(t, loaderOk = true)
        assertTrue(e.loadCatalog().items.single().onBoot)
        assertEquals(BootResult.Changed(false), e.setBoot(listed(name), on = false))
        assertArrayEquals(ByteArray(0), t.files[list])
        assertFalse(e.loadCatalog().items.single().onBoot)
        assertEquals(BootResult.Changed(true), e.setBoot(listed(name), on = true))
        assertArrayEquals(line, t.files[list])

        val ini = "/data/GoldHEN/plugins.ini"
        val plugin = item(name, "/data/GoldHEN/plugins/$name", port = null).copy(bootMechanism = AutoStart.INI, configPath = ini)
        assertEquals(BootResult.Changed(true), e.setBoot(plugin, on = true))
        assertArrayEquals("[default]\n/data/GoldHEN/plugins/j\u00E9.elf=true\n".toByteArray(Charsets.ISO_8859_1), t.files[ini])
    }

    // Regression: the byte A0 is a character of its own here, and Kotlin's trim() took it off as a blank.
    @Test
    fun aFileWhoseNameBeginsWithTheByteA0IsNotTakenForTheOneWithoutIt() {
        val name = "\uDCA0x.elf"
        val dir = "/data/ps5_autoloader"
        val line = byteArrayOf(0xA0.toByte()) + "x.elf\n".toByteArray()
        val t = FakeTransport().apply { dir(dir, FtpEntry(name, "$dir/$name"), FtpEntry("x.elf", "$dir/x.elf")); files[list] = line }
        val e = engine(t, loaderOk = true)
        assertEquals(mapOf(name to true, "x.elf" to false), e.loadCatalog().items.associate { it.path.substringAfterLast('/') to it.onBoot })
        e.setBoot(listed("x.elf"), on = false)
        assertArrayEquals(line, t.files[list])
        assertEquals(BootResult.Changed(true), e.setBoot(listed(name), on = true))
        assertArrayEquals(line, t.files[list])
        assertEquals(BootResult.Changed(false), e.setBoot(listed(name), on = false))
        assertArrayEquals(ByteArray(0), t.files[list])
    }

    // Regression: a list has no way to say such a name, and each press of On added one more line that nothing starts.
    @Test
    fun aFileWhoseNameTheBootListCannotHoldChangesNothingInIt() {
        for (name in listOf(" x.elf", "\tx.elf", "x.elf ", "#x.elf", ";x.elf", "!1000")) for (before in listOf(null, "kstuff.elf\nx.elf\n")) {
            val t = FakeTransport().apply { before?.let { text(list, it) } }
            repeat(2) { assertEquals("[$name]", BootResult.Failed, engine(t, loaderOk = true).setBoot(listed(name), on = true)) }
            assertEquals("[$name]", before, t.files[list]?.decodeToString())
            assertTrue("[$name]", t.stored.isEmpty())
        }
    }

    // The console may go away at any moment of a change. The list is then the one before or the one after, whole; where
    // the server does not rename over a file it may be missing, and the next change finds every line of the others again.
    @Test
    fun aBootListIsReplacedWholeOrLeftAsItWas() {
        val before = "kstuff.elf\n!1000\nwebsrv.elf\n"
        val without = "kstuff.elf\n"
        for (refusesOver in listOf(false, true)) for (blinks in listOf(false, true)) for (cut in listOf(false, true)) for (at in 0..20) {
            val case = "no rename over a file: $refusesOver, back at once: $blinks, change $at, done: $cut"
            val t = FakeTransport().apply { text(list, before); this.refusesOver = refusesOver; this.blinks = blinks }
            var changes = 0
            t.dies = { if (changes++ == at) cut else null }
            val said = engine(t, loaderOk = true).setBoot(listed("websrv.elf"), on = false)
            val there = t.files[list]?.decodeToString()
            assertTrue("$case: $there", there == before || there == without || (there == null && refusesOver))
            if (said == BootResult.Changed(false)) assertEquals(case, without, there)
            t.gone = false
            t.dies = { null }
            assertEquals(case, BootResult.Changed(true), engine(t, loaderOk = true).setBoot(listed("outro.elf"), on = true))
            assertEquals(case, (if (there == before) before else without) + "outro.elf\n", t.files[list]!!.decodeToString())
            assertEquals(case, setOf(list), t.files.keys)
        }
    }

    // A copy that a change left behind is no list: with the list gone since, what it says does not start again.
    @Test
    fun aLineTakenOutNeverComesBackFromACopySetAside() {
        val t = FakeTransport().apply { text(list, "kstuff.elf\nwebsrv.elf\n"); refusesOver = true }
        t.dies = { call -> if (call.startsWith("delete") && t.files[list]?.decodeToString() == "kstuff.elf\n") false else null }
        assertEquals(BootResult.Changed(false), engine(t, loaderOk = true).setBoot(listed("websrv.elf"), on = false))
        t.gone = false
        t.dies = { null }
        t.delete(list) // another app, or the person
        assertEquals(BootResult.Changed(true), engine(t, loaderOk = true).setBoot(listed("outro.elf"), on = true))
        assertEquals("outro.elf\n", t.files[list]!!.decodeToString())
        assertEquals(setOf(list), t.files.keys)
    }

    // A full disk, and one whose server says that all is well.
    @Test
    fun aListThatDidNotFitIsNotPutInPlace() {
        for (reply in listOf("552 No space left", "226 Transfer complete")) {
            val ftp = MockFtp(mlsd = true, live = true).apply { file(list, "kstuff.elf\n".toByteArray()); room = 12; fullReply = reply; start() }
            try {
                assertEquals(reply, BootResult.Failed, engine(FtpClient(FtpClient.Config("127.0.0.1", ftp.port)), loaderOk = true).setBoot(listed("websrv.elf"), on = true))
                assertEquals(reply, "kstuff.elf\n", ftp.content(list)!!.decodeToString())
                assertFalse(reply, ftp.has("$list.orbislink-new"))
            } finally {
                ftp.close()
            }
        }
    }

    @Test
    fun whatAnotherAppWritesDuringABootChangeStays() {
        val t = FakeTransport().apply { text(list, "kstuff.elf\n") }
        t.dies = { if (it.startsWith("store")) t.text(list, "kstuff.elf\nfrom-the-pc.elf\n"); null }
        assertEquals(BootResult.Failed, engine(t, loaderOk = true).setBoot(listed("a.elf"), on = true))
        assertEquals("kstuff.elf\nfrom-the-pc.elf\n", t.files[list]!!.decodeToString())
    }

    @Test
    fun aBootChangeWhoseLastAnswerIsLostIsNotSaidToHaveFailed() {
        val t = FakeTransport().apply { text(list, "kstuff.elf\n"); blinks = true }
        t.dies = { if (it.startsWith("rename")) true else null }
        assertEquals(BootResult.Changed(true), engine(t, loaderOk = true).setBoot(listed("a.elf"), on = true))
        assertEquals("kstuff.elf\na.elf\n", t.files[list]!!.decodeToString())
    }

    // The server takes no new file under the list's name, with the old one set aside or not: that one goes back at once.
    @Test
    fun aRefusedSecondRenamePutsTheListBack() {
        val t = FakeTransport().apply { text(list, "kstuff.elf\n") }
        val refuses = object : PayloadTransport by t {
            override fun rename(from: String, to: String) = if (from.endsWith("-new")) throw FtpException("no", final = true) else t.rename(from, to)
        }
        assertEquals(BootResult.Failed, engine(refuses, loaderOk = true).setBoot(listed("a.elf"), on = true))
        assertEquals("kstuff.elf\n", t.files[list]?.decodeToString())
        assertEquals(setOf(list), t.files.keys)
    }

    // Both upload under the same name: the first to rename puts the other's list in the place.
    @Test
    fun ofTwoTvsThatChangeAListAtOnceOnlyTheOneWhoseChangeIsThereSaysSo() {
        val t = FakeTransport().apply { text(list, "kstuff.elf\n") }
        val firstIsReady = CountDownLatch(1)
        val secondStored = CountDownLatch(1)
        val firstRenamed = CountDownLatch(1)
        val first = object : PayloadTransport by t {
            override fun rename(from: String, to: String) { firstIsReady.countDown(); secondStored.await(5, TimeUnit.SECONDS); t.rename(from, to) }
        }
        val second = object : PayloadTransport by t {
            override fun store(path: String, bytes: ByteArray) { firstIsReady.await(5, TimeUnit.SECONDS); t.store(path, bytes); secondStored.countDown(); firstRenamed.await(5, TimeUnit.SECONDS) }
        }
        var secondSaid: BootResult? = null
        val other = thread { secondSaid = engine(second, loaderOk = true).setBoot(listed("b.elf"), on = true) }
        val firstSaid = engine(first, loaderOk = true).setBoot(listed("a.elf"), on = true)
        firstRenamed.countDown()
        other.join()
        assertEquals("kstuff.elf\nb.elf\n", t.files[list]!!.decodeToString())
        assertEquals(BootResult.Failed to BootResult.Changed(true), firstSaid to secondSaid)
        assertEquals(setOf(list), t.files.keys)
    }

    // Its two renames, on a server that does not rename over a file: no list to be read is not one without the line.
    @Test
    fun aListThatAnotherTvIsReplacingIsNotTakenForNone() {
        val t = FakeTransport().apply { text(list, "kstuff.elf\nold.elf\n"); refusesOver = true }
        var reads = 0
        val between = object : PayloadTransport by t {
            override fun fetch(path: String, maxBytes: Int): ByteArray {
                if (path == list && ++reads == 2) t.files.remove(list)
                return try { t.fetch(path, maxBytes) } finally { if (path == list && reads == 2) t.text(list, "kstuff.elf\nold.elf\nb.elf\n") }
            }
        }
        assertEquals(BootResult.Failed, engine(between, loaderOk = true).setBoot(listed("old.elf"), on = false))
        assertEquals("kstuff.elf\nold.elf\nb.elf\n", t.files[list]!!.decodeToString())
    }

    // Another TV adds a line to the new list right after: the change is there all the same.
    @Test
    fun aBootChangeThatAnotherOneFollowsAtOnceIsDone() {
        val t = FakeTransport().apply { text(list, "kstuff.elf\n") }
        val followed = object : PayloadTransport by t {
            override fun rename(from: String, to: String) { t.rename(from, to); t.text(list, "kstuff.elf\na.elf\nb.elf\n") }
        }
        assertEquals(BootResult.Changed(true), engine(followed, loaderOk = true).setBoot(listed("a.elf"), on = true))
    }

    // Asked before each change, on a server that does not rename over a file: from the one it is silent at, nothing more is changed, and the next try ends it.
    @Test
    fun aConsoleThatIsSilentWhenAskedWhoItIsKeepsTheLinesOfItsList() {
        for (at in 1..5) {
            val t = FakeTransport().apply { text(list, "other.elf\n"); refusesOver = true }
            var asked = 0
            val silent = PayloadsEngine(Kind.PS5, host, t, FakeLoader(true), isStill = { ++asked < at }).setBoot(listed("a.elf"), on = true)
            assertEquals("$at", if (at == 5) BootResult.Changed(true) else BootResult.Failed, silent) // the last is only what was set aside
            assertTrue("$at: ${t.files.keys}", t.files.values.any { "other.elf" in it.decodeToString() })
            assertEquals("$at", BootResult.Changed(true), engine(t, loaderOk = true).setBoot(listed("a.elf"), on = true))
            assertEquals("$at", "other.elf\na.elf\n", t.files[list]!!.decodeToString())
        }
    }

    /** It says who it is, and another one has its address before the change is sent there, on a real connection: that one gets no change. */
    @Test
    fun aConsoleThatLeavesRightAfterItsAnswerLeavesNoChangeToTheOther() {
        val marker = item("a.elf", "/data/etaHEN/payloads/a.elf").copy(bootMechanism = AutoStart.MARKER)
        for ((what, on) in listOf(listed("a.elf") to true, marker to true, marker to false)) {
            var at = 1
            while (true) {
                val (a, b) = List(2) { MockFtp(mlsd = false, live = true).apply { file(list, "other.elf\n".toByteArray()); if (!on) file("${marker.path}.auto_start", ByteArray(0)) } }
                a.start()
                val port = a.port
                val closed = ServerSocket(0).use { it.localPort }
                val files = FirstAnsweringTransport(listOf(closed, port).map { FtpClient(FtpClient.Config("127.0.0.1", it, connectTimeoutMs = 2_000, readTimeoutMs = 3_000)) })
                var asked = 0
                PayloadsEngine(Kind.PS5, "127.0.0.1", files, FakeLoader(true), isStill = { if (++asked == at) { a.close(); b.start(port) }; asked <= at }).setBoot(what, on)
                (if (asked < at) a else b).close()
                assertEquals("${what.bootMechanism} $on, gone after answer $at", emptyList<String>(), b.commands.filter { it.substringBefore(' ') in listOf("STOR", "DELE", "RNFR") })
                if (asked < at) break
                at++
            }
            assertTrue("${what.bootMechanism} $on: $at", at > 1)
        }
    }

    // The owner's scope rule for the TV: start-at-boot only orders files already on the console. It writes an empty
    // marker or the activator's own list/ini naming that file; it never sends a payload's bytes, never touches the
    // payload itself and never reads anything but the config it edits.
    @Test
    fun setBootOnlyOrdersFilesAlreadyOnTheConsole() {
        val cases = listOf(
            item("etahen.elf", "/data/etaHEN/payloads/etahen.elf").copy(bootMechanism = AutoStart.MARKER),
            item("ftpsrv.elf", "/data/ps5_autoloader/ftpsrv.elf")
                .copy(bootMechanism = AutoStart.LIST, configPath = "/data/ps5_autoloader/autoload.txt"),
            item("afr.prx", "/data/GoldHEN/plugins/afr.prx", port = null)
                .copy(bootMechanism = AutoStart.INI, configPath = "/data/GoldHEN/plugins.ini"),
        )
        for (payload in cases) for (on in listOf(true, false)) {
            val t = FakeTransport().apply { files[payload.path] = ByteArray(64) { 7 } }
            val loader = FakeLoader(accepts = true)
            PayloadsEngine(Kind.PS5, host, t, loader).setBoot(payload, on)
            val marker = payload.path + ".auto_start"
            val allowed = if (payload.bootMechanism == AutoStart.MARKER) setOf(marker) else setOf(payload.configPath, payload.configPath + ".orbislink-new")
            assertTrue("${payload.name} on=$on wrote ${t.stored.keys}", allowed.containsAll(t.stored.keys))
            assertTrue(t.stored[marker]?.isEmpty() ?: true)
            assertTrue("${payload.name} on=$on deleted ${t.deleted}", allowed.containsAll(t.deleted))
            assertTrue("${payload.name} on=$on read ${t.fetched}", allowed.containsAll(t.fetched))
            assertTrue(loader.sends.isEmpty())
            assertEquals(64, t.files[payload.path]!!.size)
        }
    }

    @Test
    fun setBootIsNotSupportedWhenTheFolderHasNoBootMechanism() {
        val result = engine(FakeTransport(), loaderOk = true).setBoot(item("x.elf", "/x.elf"), on = true)
        assertEquals(BootResult.NotSupported, result)
    }
}
