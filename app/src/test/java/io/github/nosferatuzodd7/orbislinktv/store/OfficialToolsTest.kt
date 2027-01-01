package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.UnlockDetect
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps4
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The official tools: only from their own release, only the file whose hash it gives, only in test builds, and never run. */
@RunWith(RobolectricTestRunner::class) // org.json
class OfficialToolsTest {
    @get:Rule val temp = TemporaryFolder()
    private val web = FakeStoreWeb()
    private val tool = OfficialTool.TitanCore
    private val latest = "https://api.github.com/repos/devchmod/TITAN-CORE/releases/latest"
    private val bytes = "made-up elf".toByteArray()

    private fun tools(enabled: Boolean = true) = OfficialTools(temp.root, web.downloader, enabled)
    private fun at(tag: String, name: String) = "https://github.com/devchmod/TITAN-CORE/releases/download/$tag/$name"

    private fun asset(tag: String, name: String, digest: String? = null, url: String = at(tag, name)) =
        """{"name":"$name","browser_download_url":"$url","digest":${digest?.let { "\"$it\"" }}}"""

    private fun release(tag: String, vararg assets: String) = """{"tag_name":"$tag","published_at":"2026-12-01T00:00:00Z","assets":[${assets.joinToString(",")}]}"""

    private fun publish(tag: String, file: ByteArray = bytes) {
        web.body(latest, release(tag, asset(tag, "titan.elf", "sha256:" + hexOf("SHA-256", file)))).body(at(tag, "titan.elf"), file)
    }

    @Test
    fun aStableBuildAndAPs4HaveNone() {
        assertEquals(OfficialTool.entries.toList(), tools().offered(Ps5))
        assertEquals(emptyList<OfficialTool>(), tools().offered(Ps4))
        assertEquals(emptyList<OfficialTool>(), tools(enabled = false).offered(Ps5))
        assertThrows(IllegalStateException::class.java) { tools(enabled = false).find(tool) }

        // The switch itself: a debug build has them, a release only by the property a stable tag refuses.
        val gradle = File("build.gradle.kts").readText()
        val debug = gradle.substringAfter("        debug {").substringBefore("        release {")
        val release = gradle.substringAfter("        release {").substringBefore("    buildFeatures")
        assertTrue("\"STORE_OFFICIAL_TOOLS\", \"true\"" in debug)
        assertTrue("\"STORE_OFFICIAL_TOOLS\", officialToolsInPrerelease.toString()" in release)
        val allowed = Regex("""check\(!officialToolsInPrerelease \|\| releaseTag\?\.let \{ Regex\("{3}(.+?)"{3}\)\.matches\(it\) \} == true\)""")
            .find(gradle)!!.groupValues[1].toRegex()
        assertTrue(allowed.matches("v1.2.3-dev.4"))
        assertFalse(allowed.matches("v1.2.3"))
        // The Release workflow asks for them only under a -dev.N tag.
        val asked = File("../.github/workflows/release.yml").readLines().filter { "officialToolsInPrerelease" in it }
        assertEquals(listOf("""case "${'$'}TAG" in *-dev.*) tools=-PofficialToolsInPrerelease=true ;; esac"""), asked.map { it.trim() })
        assertEquals(BuildConfig.DEBUG, BuildConfig.STORE_OFFICIAL_TOOLS)
    }

    @Test
    fun eachVersionIsAskedAboutAndItsHashIsKept() {
        publish("v1.0")
        val offer = tools().find(tool)
        assertEquals(hexOf("SHA-256", bytes), offer.sha256)
        assertThrows(IllegalStateException::class.java) { tools().download(offer) } // not asked yet
        tools().agree(offer)
        assertTrue(tools().download(offer).contentEquals(bytes))

        // The same version, however its tag is written, now with another file: refused, before and after asking.
        for (tag in listOf("v1.0", "1.0", "V1.0")) {
            publish(tag, "another file".toByteArray())
            assertEquals(StoreFailure.ToolChanged, failureOf { tools().find(tool) })
        }
        publish("v1.1", "a new version".toByteArray())
        val next = tools().find(tool)
        assertFalse(tools().agreed(next)) // a yes to v1.0 is not a yes to v1.1
    }

    @Test
    fun aFileThatIsNotTheReleasesIsNotUsedNorRemembered() {
        publish("v1.0")
        val offer = tools().find(tool)
        tools().agree(offer)
        web.body(offer.url, "another file")
        assertEquals(StoreFailure.ToolHash, failureOf { tools().download(offer) })
        web.body(offer.url, bytes)
        tools().download(offer)

        File(temp.root, "official-tools.json").writeText("not json")
        assertEquals(StoreFailure.ToolChanged, failureOf { tools().find(tool) }) // hashes lost are not hashes that match
    }

    @Test
    fun aHashThatCannotBeKeptStopsThere() {
        publish("v1.0")
        val nowhere = OfficialTools(temp.newFile(), web.downloader, enabled = true) // no folder to write in
        assertEquals(StoreFailure.ToolNotKept, failureOf { nowhere.agree(nowhere.find(tool)) })
    }

    @Test
    fun theChecksumsFileWinsOverTheDigestAndNoHashIsNoOffer() {
        val sha = hexOf("SHA-256", bytes)
        val digest = "sha256:" + "0".repeat(64)
        web.body(latest, release("v1.0", asset("v1.0", "titan.elf", digest), asset("v1.0", "SHA256SUMS"))).body(at("v1.0", "SHA256SUMS"), "${"1".repeat(64)}  other.elf\n$sha *titan.elf\n")
        assertEquals(sha, tools().find(tool).sha256)
        web.body(at("v1.0", "SHA256SUMS"), "$sha  other.elf")
        assertEquals(StoreFailure.ToolNoHash, failureOf { tools().find(tool) }) // never the digest instead

        fun refused(vararg assets: String) { web.body(latest, release("v1.0", *assets)); assertEquals(StoreFailure.ToolNoHash, failureOf { tools().find(tool) }) }
        refused(asset("v1.0", "titan.elf"))
        refused(asset("v1.0", "titan.elf", "md5:00"))
        web.body(latest, release("v1.0", asset("v1.0", "titan.zip", "sha256:$sha")))
        assertEquals(StoreFailure.ToolNoFile, failureOf { tools().find(tool) })
        refused(asset("v1.0", "titan.elf", "sha256:$sha", url = "https://github.com/someone/TITAN-CORE/releases/download/v1.0/titan.elf"))
        refused(asset("v1.0", "titan.elf", "sha256:$sha", url = at("v0.9", "titan.elf")))
        refused(asset("v1.0", "../titan.elf", "sha256:$sha"))
    }

    // Releases as their authors have them: several files, and two projects that call theirs "kstuff.elf".
    @Test
    fun eachToolTakesItsOwnFileAndHasANameOfItsOwnOnTheConsole() {
        fun releaseOf(repository: String, tag: String, vararg names: String) = web.body(
            "https://api.github.com/repos/$repository/releases/latest",
            release(tag, *names.map { asset(tag, it, "sha256:" + hexOf("SHA-256", it.toByteArray()), "https://github.com/$repository/releases/download/$tag/$it") }.toTypedArray()),
        )
        releaseOf("EchoStretch/kstuff-lite", "v1.11", "kstuff.elf", "ps5-kstuff-ldr.zip")
        releaseOf("EchoStretch/kstuff-ng", "v1.06", "kstuff-14xx-debug.elf", "kstuff-14xx.elf", "kstuff.elf", "kstuff.elf.sha256")
        releaseOf("Pharaoh2k/kstuff-ng-p2k", "v1.06-p2k.5", "kstuff-ng-p2k-1.06.5.elf")
        releaseOf("ItsJokerZz/nexHEN", "v1.50", "nexHEN-PS4.bin", "nexHEN-PS4.elf", "nexHEN-PS5.elf")
        releaseOf("devchmod/TITAN-CORE", "v1.0", "titan-core_v1.0.elf")
        releaseOf("etaHEN/etaHEN", "2.5b", "etaHEN.bin")
        val offers = OfficialTool.entries.associateWith { tools().find(it) }
        val names = mapOf(
            OfficialTool.TitanCore to ("titan-core_v1.0.elf" to "titan-core_v1.0.elf"),
            OfficialTool.KstuffLite to ("kstuff.elf" to "kstuff-lite_v1.11.elf"),
            OfficialTool.KstuffNg to ("kstuff.elf" to "kstuff-ng_v1.06.elf"),
            OfficialTool.Kstuff14 to ("kstuff-14xx.elf" to "kstuff-14xx_v1.06.elf"),
            OfficialTool.KstuffNgP2k to ("kstuff-ng-p2k-1.06.5.elf" to "kstuff-ng-p2k-1.06.5.elf"),
            OfficialTool.NexHen to ("nexHEN-PS5.elf" to "nexHEN_v1.50.elf"),
            OfficialTool.EtaHen to ("etaHEN.bin" to "etaHEN.bin"),
        )
        assertEquals(names, offers.mapValues { (_, offer) -> offer.url.substringAfterLast('/') to offer.fileName })
        for ((tool, offer) in offers) {
            assertEquals(hexOf("SHA-256", names.getValue(tool).first.toByteArray()), offer.sha256)
            assertTrue(offer.fileName, PayloadLayout.knownPayload(offer.fileName) != null) // Payloads says what it is
        }
        releaseOf("EchoStretch/kstuff-ng", "v1.07", "kstuff.elf") // one file again
        assertEquals(StoreFailure.ToolNoFile, failureOf { tools().find(OfficialTool.Kstuff14) })
    }

    @Test
    fun aPictureIsASmallPngOfTheAuthorsAndIsKeptOnceItCouldBeRead() {
        fun OfficialTools.picture(tool: OfficialTool) = picture(tool) { bytes -> bytes.takeIf { it.last() == 2.toByte() } }
        val address = "https://raw.githubusercontent.com/devchmod/TITAN-CORE/HEAD/ps5/icon0.png"
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2)
        assertNull(tools().picture(tool)) // none there: 404
        for (wrong in listOf("<svg/>".toByteArray(), "<html>".toByteArray(), png.copyOf(4), png.copyOf(8), png + ByteArray(512 shl 10))) {
            web.body(address, wrong)
            assertNull(tools().picture(tool))
        }
        web.body(address, png)
        assertTrue(tools().picture(tool).contentEquals(png))
        web.down = true
        assertTrue(tools().picture(tool).contentEquals(png))
        assertNull(tools().picture(OfficialTool.NexHen)) // no answer
        web.down = false
        // One kept that went bad is asked for again.
        for (bad in listOf(byteArrayOf(), png.copyOf(9))) {
            File(temp.root, "tool-pictures/TITAN-CORE.png").writeBytes(bad)
            assertTrue(tools().picture(tool).contentEquals(png))
        }
        web.asked.clear()
        for (none in listOf(OfficialTool.KstuffNg, OfficialTool.KstuffLite, OfficialTool.EtaHen)) assertNull(tools().picture(none))
        assertNull(tools(enabled = false).picture(OfficialTool.NexHen))
        assertEquals(emptyList<String>(), web.asked)
        // No room to keep it: shown all the same.
        assertTrue(OfficialTools(temp.newFile(), web.downloader, enabled = true).picture(tool).contentEquals(png))
    }

    // Its name has the version, so an earlier one stays: both could start with the console.
    @Test
    fun earlierOnesOfTheSameToolAreSaid() {
        val console = FakeConsole()
        for (name in listOf("kstuff.elf", "kstuff-lite_v1.11.elf", "kstuff-ng_v1.06.elf", "kstuff-14xx_v1.06.elf", "nexHEN-PS5.elf", "titan.elf", "autoload.txt")) console.file("/data/ps5_autoloader/$name", "x")
        console.folder("/data/ps5_autoloader/kstuff-lite_v1.0.elf")
        fun others(name: String) = StoreWork(console, FakeControl(), Unfinished(File("unused")), "0a1b2c3d").putTool("/data/ps5_autoloader", name) { bytes }.others
        assertEquals(setOf("kstuff.elf", "kstuff-lite_v1.11.elf"), others("kstuff-lite_v1.12.elf").toSet())
        assertEquals(listOf("kstuff-ng_v1.06.elf"), others("kstuff-ng_v1.07-beta.elf"))
        assertEquals(listOf("nexHEN-PS5.elf"), others("nexHEN_v1.50.elf"))
        assertEquals(emptyList<String>(), others("kstuff-14xx_v1.06.elf")) // the same one, put again
        assertEquals(emptyList<String>(), others("etaHEN.bin"))
    }

    @Test
    fun aProjectWithOnlyPreReleasesGivesItsNewest() {
        val list = "https://api.github.com/repos/devchmod/TITAN-CORE/releases?per_page=1"
        web.body(list, "[" + release("v2.0-beta", asset("v2.0-beta", "titan.elf", "sha256:" + hexOf("SHA-256", bytes))) + "]")
        assertEquals("v2.0-beta", tools().find(tool).tag)
        web.statuses[latest] = 500
        assertEquals(StoreFailure.ToolSilent, failureOf { tools().find(tool) })
    }

    // Nothing is run or armed: the console gets one file, no boot marker, no autoload list, and no loader is spoken to.
    @Test
    fun theFileGoesToThePayloadFolderAndNothingElseHappens() {
        val known = PayloadLayout.folders(PayloadLayout.Kind.PS5).map { it.path }
        for (unlock in listOf(Unlock.Hen("etaHEN", null, port = 1337), Unlock.Hen("nexHEN", null), Unlock.Hen("HEN", null, port = 1337))) {
            val folder = OfficialTools.folder(unlock)!!
            assertTrue(folder in known)
            val console = FakeConsole().folder(folder.substringBeforeLast('/')).file("/data/ps5_autoloader/autoload.txt", "own.elf\n")
            val before = console.files.keys.toSet()
            StoreWork(console, FakeControl(), Unfinished(File("unused")), "0a1b2c3d").putTool(folder, "titan.elf") { bytes }
            assertEquals(setOf("$folder/titan.elf"), console.files.keys - before)
            assertEquals("own.elf\n", console.files["/data/ps5_autoloader/autoload.txt"]!!.decodeToString())
            StoreWork(console, FakeControl(), Unfinished(File("unused")), "0a1b2c3d").putTool(folder, "titan.elf") { bytes + 1 } // a newer one replaces it
            assertEquals(bytes.size + 1, console.files["$folder/titan.elf"]!!.size)
        }
    }

    // etaHEN's folder outlives it: only etaHEN answering makes it the one to write to.
    @Test
    fun theFolderIsEtahensOnlyWhenEtahenAnswers() {
        val both = listOf("etaHEN", "nexHEN").map { FtpEntry(it, "/data/$it", isDirectory = true) }
        fun folder(port: Int, installer: PackageInstaller?, data: List<FtpEntry> = both) = OfficialTools.folder(UnlockDetect.detect("220-ftpsrv.elf", data, port, installer))
        for ((port, installer) in listOf(1337 to PackageInstaller.EtahenDpi2, 1337 to null, 2121 to PackageInstaller.EtahenDpi2)) assertEquals("/data/etaHEN/payloads", folder(port, installer))
        for ((port, installer) in listOf(2121 to PackageInstaller.NexhenPs5, 1337 to PackageInstaller.NexhenPs5)) assertEquals("/data/ps5_autoloader", folder(port, installer))
        for (left in listOf(both, both.take(1))) assertNull(folder(2121, null, left)) // nobody knows: nothing is written
        for (none in listOf(both.drop(1), emptyList())) assertEquals("/data/ps5_autoloader", folder(2121, null, none))
        // Payloads lists it whichever enabler runs, and its files have a loader under each.
        for (hen in UnlockDetect.HENS + UnlockDetect.OTHER) assertEquals(9021, PayloadLayout.loaderPort(PayloadLayout.Kind.PS5, PayloadLayout.activator(PayloadLayout.Kind.PS5, setOf("autoloader"), hen), "titan.elf"))
    }

    @Test
    fun aNewerFileThatDoesNotGetItsNameLeavesTheOneThatWasThere() {
        val console = FakeConsole().folder("/data/etaHEN")
        val target = "/data/etaHEN/payloads/titan.elf"
        fun put(what: ByteArray) = StoreWork(console, FakeControl(), Unfinished(File("unused")), "0a1b2c3d").putTool("/data/etaHEN/payloads", "titan.elf") { what }
        put(bytes)
        val old = "$target.orbislink-0a1b2c3d-old"
        console.refuses = { it == "rename $target.orbislink-0a1b2c3d-new $target" }
        failureOf { put(bytes + 1) }
        assertEquals(setOf("titan.elf"), console.under("/data/etaHEN/payloads"))
        assertEquals(bytes.size, console.files[target]!!.size)
        // Not even its own name back: it is there under the other until the next one is in place, and it comes back when that fails.
        console.refuses = { it.startsWith("rename") && it.endsWith(" $target") }
        failureOf { put(bytes + 1) }
        assertEquals(bytes.size, console.files[old]!!.size)
        console.refuses = { it == "rename $target.orbislink-0a1b2c3d-new $target" }
        failureOf { put(bytes + 1) }
        assertEquals(setOf("titan.elf"), console.under("/data/etaHEN/payloads"))
        assertEquals(bytes.size, console.files[target]!!.size)
        console.refuses = { false }
        console.file(old, "of a run that stopped before its end")
        put(bytes + 1)
        assertEquals(setOf("titan.elf"), console.under("/data/etaHEN/payloads"))
        assertEquals(bytes.size + 1, console.files[target]!!.size)
    }

    // Only what this installation set aside is deleted.
    @Test
    fun whatAnotherDeviceSetAsideStays() {
        val target = "/data/etaHEN/payloads/titan.elf"
        for (earlier in listOf(true, false)) for (refused in listOf(null, "rename $target.orbislink-0a1b2c3d-new $target", "rename $target ")) {
            val console = FakeConsole().file("$target.orbislink-ffffffff-old", "theirs")
            if (earlier) console.file(target, bytes)
            console.refuses = { refused != null && it.startsWith(refused) }
            val put = runCatching { StoreWork(console, FakeControl(), Unfinished(File("unused")), "0a1b2c3d").putTool("/data/etaHEN/payloads", "titan.elf") { bytes + 1 } }.isSuccess
            assertEquals("$earlier $refused", refused == null || !earlier && refused == "rename $target ", put)
            assertEquals("$earlier $refused", listOfNotNull("titan.elf".takeIf { put || earlier }, "titan.elf.orbislink-ffffffff-old").toSet(), console.under("/data/etaHEN/payloads"))
            assertEquals("theirs", console.files["$target.orbislink-ffffffff-old"]!!.decodeToString())
            if (put || earlier) assertEquals(bytes.size + if (put) 1 else 0, console.files[target]!!.size)
        }
    }
}
