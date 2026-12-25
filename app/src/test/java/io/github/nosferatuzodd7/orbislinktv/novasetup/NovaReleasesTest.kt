// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.novasetup

import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.novaEnabled
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaConsole.Ps4
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaConsole.Ps5
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetupFailure.*
import io.github.nosferatuzodd7.orbislinktv.store.hexOf
import io.github.nosferatuzodd7.orbislinktv.updater.Downloader
import java.io.File
import org.json.JSONArray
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

/** NOVA-HEN's file: only its own release's, for the right console, agreed to, of the size and hash its manifest gives. */
@RunWith(RobolectricTestRunner::class) // org.json
class NovaReleasesTest {
    @get:Rule val temp = TemporaryFolder()
    private val tag = "v0.1.0-dev.1"
    private val hen = FakeNovaHen().apply { publish("0.1.0", 1) }

    @Before fun setUp() = withNova()
    @After fun tearDown() = withoutNova()

    private fun releases(dir: File = temp.root) = NovaReleases(dir, hen.web.downloader)
    private fun NovaReleases.agreed(console: NovaConsole = Ps5) = apply { agree(find(console)) }

    /** One thing wrong from the start, and agreed to if it is even asked about: what it says, and that nothing came of it. */
    private fun spoilt(console: NovaConsole = Ps5, spoil: FakeNovaHen.() -> Unit): NovaSetupFailure {
        val hen = FakeNovaHen().apply { publish("0.1.0", 1) }
        val dir = temp.newFolder()
        val releases = NovaReleases(dir, hen.web.downloader)
        hen.spoil()
        hen.sync()
        val failure = setupFailureOf { releases.agreed(console).newest(console) }
        assertNull(releases.keptTag(console))
        assertEquals(emptyList<String>(), dir.novaFiles())
        return failure
    }

    @Test
    fun theNewestDevPreReleaseWithThisConsolesFileIsChosen() {
        assertEquals(tag, releases().find(Ps5).tag)
        hen.publish("0.1.0", 10)
        hen.publish("0.1.0", 9) // published later, still older
        assertEquals("v0.1.0-dev.10", releases().find(Ps5).tag)
        // Higher ones that do not count: a draft, not a pre-release, without the manifest, and tags of another shape.
        hen.publish("0.9.0", 1); hen.releases[0].put("draft", true)
        hen.publish("0.9.0", 2); hen.releases[0].put("prerelease", false)
        hen.publish("0.9.0", 3); hen.asset(NovaReleases.MANIFEST).put("name", "manifest.json")
        for (odd in listOf("v0.9.0", "0.9.0-dev.4", "v0.9.0-beta.4", "v0.9.0-dev.4.1", "v0.09.0-dev.4", "v0.9-dev.4", "v0.9.0-local")) {
            hen.publish("0.9.0", 4)
            hen.releases[0].put("tag_name", odd)
        }
        hen.sync()
        assertEquals("v0.1.0-dev.10", releases().find(Ps5).tag)
        // A higher version wins over a higher N, once it has this console's file.
        hen.publish("0.2.0", 1)
        assertEquals("v0.2.0-dev.1", releases().find(Ps5).tag)
        hen.asset("nova-hen-ps5.elf").put("name", "nova-hen-ps5.elf.old")
        hen.sync()
        assertEquals("v0.1.0-dev.10", releases().find(Ps5).tag)
        assertEquals("v0.2.0-dev.1", releases().find(Ps4).tag)
    }

    @Test
    fun aPs4NeverGetsAPs5FileNorTheOtherWayRound() {
        for ((console, own, other) in listOf(Triple(Ps4, "ps4", "ps5"), Triple(Ps5, "ps5", "ps4"))) {
            assertArrayEquals(if (console == Ps4) PS4_ELF else PS5_ELF, releases(temp.newFolder()).agreed(console).newest(console).bytes)
            assertEquals(BadRelease, spoilt(console) { manifest(tag).getJSONObject("files").put(own, file(tag, other)) })
            assertEquals(BadRelease, spoilt(console) { asset("nova-hen-$own.elf").put("browser_download_url", at(tag, "nova-hen-$other.elf")) })
            // The two files uploaded the wrong way round.
            assertEquals(HashMismatch, spoilt(console) { web.body(at(tag, "nova-hen-$own.elf"), if (console == Ps4) PS5_ELF else PS4_ELF) })
        }
    }

    @Test
    fun sizeHashAndGithubsDigestMustAllAgree() {
        val file = "nova-hen-ps5.elf"
        val wrong = "e".repeat(64)
        assertEquals(HashMismatch, spoilt { file(tag, "ps5").put("sha256", wrong) })
        assertEquals(HashMismatch, spoilt { file(tag, "ps5").put("sha256", wrong); asset(file).put("digest", JSONObject.NULL) })
        for (digest in listOf("sha256:$wrong", "md5:0123", "", 7)) assertEquals(HashMismatch, spoilt { asset(file).put("digest", digest) })
        for (bytes in listOf(PS5_ELF + 1, PS5_ELF.copyOf(PS5_ELF.size - 1), PS5_ELF.copyOf().also { it[8] = 0 })) assertEquals(HashMismatch, spoilt { web.body(at(tag, file), bytes) })
        assertEquals(HashMismatch, spoilt { file(tag, "ps5").put("size", PS5_ELF.size + 1) })
        // Nothing to check it against.
        for (size in listOf(JSONObject.NULL, 0, 3, 65 shl 20, 1L shl 40, "24")) assertEquals(BadRelease, spoilt { file(tag, "ps5").put("size", size) })
        for (sha in listOf(JSONObject.NULL, "", "E".repeat(64), "e".repeat(63))) assertEquals(BadRelease, spoilt { file(tag, "ps5").put("sha256", sha) })
        // It matches, and is not an ELF.
        assertEquals(BadRelease, spoilt { releases.clear(); publish("0.1.0", 1, ps5 = "MZ, not an ELF".toByteArray()) })
        assertEquals(Download, spoilt { web.bodies.remove(at(tag, file)) })
        // GitHub gives no digest: the manifest's is enough.
        hen.asset(file).remove("digest")
        hen.sync()
        assertArrayEquals(PS5_ELF, releases().agreed().newest(Ps5).bytes)
    }

    @Test
    fun onlyFilesAtNovaHensOwnReleasesAreAskedFor() {
        for (file in listOf("nova-hen-ps5.elf", NovaReleases.MANIFEST)) for (elsewhere in listOf(
            "https://example.com/NOVA-HEN/releases/download/$tag/$file", "http://github.com/NosferatuZodd7/NOVA-HEN/releases/download/$tag/$file",
            "https://github.com/Someone/NOVA-HEN/releases/download/$tag/$file", "https://github.com/NosferatuZodd7/NOVA-HEN/releases/download/v0.1.0-dev.9/$file",
        )) {
            val one = FakeNovaHen().apply { publish("0.1.0", 1); asset(file).put("browser_download_url", elsewhere); sync() }
            assertEquals(BadRelease, setupFailureOf { NovaReleases(temp.newFolder(), one.web.downloader).find(Ps5) })
            assertEquals(listOf(NovaReleases.API), one.web.asked) // the list alone
        }
    }

    @Test
    fun aManifestThisAppCannotGoByStopsBeforeTheDownload() {
        fun with(change: JSONObject.() -> Unit): NovaSetupFailure? {
            val one = FakeNovaHen().apply { publish("0.1.0", 1); manifest(tag).change(); sync() }
            return try {
                NovaReleases(temp.newFolder(), one.web.downloader).find(Ps5)
                null
            } catch (e: NovaSetupException) {
                assertEquals(0, one.elvesAsked)
                e.failure
            }
        }
        fun protocol(says: Any?) = with { put("nova_sdk", JSONObject().put("protocol", says)) }
        assertNull(protocol("1.7")) // the same major, whatever the minor
        assertEquals(AppTooOld, protocol("2.0"))
        assertEquals(NovaTooOld, protocol("0.9"))
        for (odd in listOf("1", "", 1.0, "1.0\nforged")) assertEquals(BadRelease, protocol(odd))
        assertEquals(BadRelease, with { remove("nova_sdk") })
        assertEquals(AppTooOld, with { put("schema", 2) })
        for (odd in listOf("1", 1.5, true)) assertEquals(BadRelease, with { put("schema", odd) })
        assertNull(with { put("later", JSONObject().put("a", 1)) }) // what it does not know is left alone
        assertEquals(BadRelease, with { put("name", "nova-sdk") })
        assertEquals(BadRelease, with { put("tag", "v0.1.0-dev.2") })
        assertEquals(BadRelease, with { put("version", "0.2.0") })
        assertEquals(BadRelease, with { put("later", "x".repeat(64 * 1024)) }) // longer than any manifest
        for (odd in listOf("[]", "", "{", "[".repeat(60_000))) {
            hen.web.body(hen.at(tag, NovaReleases.MANIFEST), odd)
            assertEquals(BadRelease, setupFailureOf { releases().find(Ps5) })
        }
    }

    @Test
    fun onlyAVersionAgreedToIsDownloadedAndEachOneAsks() {
        val asked = assertThrows(NovaSetupException::class.java) { releases().newest(Ps5) }
        assertEquals(NotAgreed, asked.failure)
        assertEquals("https://github.com/NosferatuZodd7/NOVA-HEN/releases/tag/$tag", asked.offer!!.page)
        assertEquals(0, hen.elvesAsked)
        releases().agree(asked.offer)
        assertArrayEquals(PS5_ELF, releases().newest(Ps5).bytes)
        hen.publish("0.1.0", 2)
        assertEquals(NotAgreed, setupFailureOf { releases().newest(Ps5) })
        assertEquals(1, hen.elvesAsked)
        // The one agreed to was taken down: the older one left asks too, unless it was agreed to.
        releases().agreed()
        hen.releases.removeAt(0); hen.sync()
        assertEquals(tag, releases().newest(Ps5).tag)
    }

    // What was agreed to is that file: one put in its place before the first download is not sent on the same yes.
    @Test
    fun aFileChangedBetweenTheYesAndTheFirstDownloadIsRefused() {
        val asked = releases().find(Ps5)
        releases().agree(asked)
        hen.releases.clear()
        hen.publish("0.1.0", 1, ps5 = PS5_ELF + 1)
        assertEquals(ReleaseChanged, setupFailureOf { releases().newest(Ps5) })
        assertEquals(0, hen.elvesAsked)
        // Nor does a yes to it move the hash that is kept.
        releases().agree(asked.copy(sha256 = "e".repeat(64)))
        hen.releases.clear()
        hen.publish("0.1.0", 1)
        assertArrayEquals(PS5_ELF, releases().newest(Ps5).bytes)
    }

    @Test
    fun aReleaseWhoseFileChangedIsRefusedForGood() {
        releases().agreed().newest(Ps5)
        hen.releases.clear()
        hen.publish("0.1.0", 1, ps5 = PS5_ELF + 1) // the same version again, all of it consistent
        repeat(2) { assertEquals(ReleaseChanged, setupFailureOf { releases().newest(Ps5) }) }
        assertEquals(1, hen.elvesAsked)
        assertArrayEquals(PS4_ELF, releases().newest(Ps4).bytes) // each console's file has its own
        assertArrayEquals(PS5_ELF, releases().kept(Ps5).bytes) // and the good one is still there
        // Hashes lost are not hashes that match, and one that cannot be kept stops there.
        File(temp.root, "nova-releases.json").writeText("not json")
        assertEquals(NotKept, setupFailureOf { releases().newest(Ps5) })
        assertEquals(NotKept, setupFailureOf { releases().kept(Ps5) })
        assertNull(releases().keptTag(Ps5))
        assertEquals(NotKept, setupFailureOf { releases(temp.newFile()).agreed() })
    }

    @Test
    fun noReleaseNoInternetAndTheRateLimitAreToldApart() {
        fun failure() = setupFailureOf { releases().find(Ps5) }
        val list = hen.web.statuses
        for ((status, says) in listOf(403 to RateLimited, 429 to RateLimited, 404 to NotPublished, 503 to Download)) {
            list[NovaReleases.API] = status
            assertEquals(says, failure())
        }
        list.clear()
        hen.web.body(NovaReleases.API, "\"a page\"")
        assertEquals(Download, failure())
        hen.web.body(NovaReleases.API, JSONArray().toString())
        assertEquals(NotPublished, failure())
        hen.web.down = true
        assertEquals(Unreachable, failure())
    }

    @Test
    fun theNewestVersionIsLookedForOnceAnHour() {
        var time = 0L
        val releases = NovaReleases(temp.root, hen.web.downloader) { time }
        fun asked() = hen.web.asked.count { it == NovaReleases.API }
        repeat(3) { assertEquals(tag, releases.newestTag(Ps5)) }
        assertEquals(1, asked())
        hen.publish("0.1.0", 2)
        assertEquals("v0.1.0-dev.2", releases.newestTag(Ps5, again = true))
        hen.web.down = true
        time = 3_600_000
        assertEquals("v0.1.0-dev.2", releases.newestTag(Ps5)) // silence is no news
        assertEquals(2, asked())
        assertNull(releases.newestTag(Ps4))
        assertEquals(0, hen.elvesAsked)
    }

    /** The page closed and opened again before GitHub answered. */
    @Test
    fun aSecondLookDuringTheFirstIsNotToldThatThereIsNone() {
        lateinit var releases: NovaReleases
        var first = true
        var second: String? = null
        releases = NovaReleases(temp.root, Downloader(allowedHosts = null, userAgent = "test", open = { url ->
            if (first) { first = false; second = releases.newestTag(Ps5) }
            hen.web.Answer(url)
        }))
        assertEquals(tag, releases.newestTag(Ps5))
        assertEquals(tag, second)
    }

    @Test
    fun theLastGoodFileStaysAndIsVerifiedAgainBeforeEveryUse() {
        assertEquals(NoKeptFile, setupFailureOf { releases().kept(Ps5) })
        releases().agreed().newest(Ps5)
        hen.web.down = true
        val kept = releases().kept(Ps5)
        assertArrayEquals(PS5_ELF, kept.bytes)
        assertTrue(kept.kept)
        assertEquals(tag, releases().keptTag(Ps5))
        assertNull(releases().keptTag(Ps4))
        val file = File(temp.root, temp.root.novaFiles().single())
        assertEquals("nova-hen-ps5-${hexOf("SHA-256", PS5_ELF)}.elf", file.name)

        // A newer one takes its place; the other console's stays.
        hen.web.down = false
        hen.publish("0.1.0", 2, ps5 = PS5_ELF + 2)
        releases().agreed().newest(Ps5)
        releases().newest(Ps4)
        assertEquals("v0.1.0-dev.2", releases().keptTag(Ps5))
        assertFalse(file.exists())
        assertEquals(2, temp.root.novaFiles().size)

        // Tampered with, cut or gone: refused, and forgotten.
        val spoil = listOf<(File) -> Unit>({ it.writeBytes(PS5_ELF + 3) }, { it.writeBytes(ByteArray(0)) }, { it.delete() })
        for (change in spoil) {
            releases().newest(Ps5)
            change(File(temp.root, temp.root.novaFiles().first { "ps5" in it }))
            assertEquals(NoKeptFile, setupFailureOf { releases().kept(Ps5) })
            assertNull(releases().keptTag(Ps5))
        }
        assertEquals("v0.1.0-dev.2", releases().keptTag(Ps4))
    }

    @Test
    fun aDownloadThatIsStoppedOrCutKeepsNothing() {
        val releases = releases().agreed()
        var blocks = 0
        assertEquals(Cancelled, setupFailureOf { releases.newest(Ps5) { if (blocks++ == 1) throw NovaSetupException(Cancelled) } })
        assertEquals(emptyList<String>(), temp.root.novaFiles())
        assertNull(releases.keptTag(Ps5))
    }

    // One that goes on past its size is left there: it would fill the memory before the hash could say no.
    @Test
    fun aDownloadLargerThanItsSizeIsCutWhereItPassesIt() {
        val releases = releases().agreed()
        hen.web.sized = false
        hen.web.body(hen.at("v0.1.0-dev.1", "nova-hen-ps5.elf"), PS5_ELF + ByteArray(4 shl 20))
        var blocks = 0
        assertEquals(HashMismatch, setupFailureOf { releases.newest(Ps5) { blocks++ } })
        assertTrue("$blocks", blocks <= 3)
    }

    // As the official tools: a release build has NOVA only by the property a stable tag refuses.
    @Test
    fun aStableBuildHasNoneOfIt() {
        novaEnabled = false
        for (call in listOf<() -> Any>({ releases().find(Ps5) }, { releases().newest(Ps5) }, { releases().kept(Ps5) })) assertThrows(IllegalStateException::class.java) { call() }
        assertEquals(emptyList<String>(), hen.web.asked)

        val gradle = File("build.gradle.kts").readText()
        val debug = gradle.substringAfter("        debug {").substringBefore("        release {")
        val release = gradle.substringAfter("        release {").substringBefore("    buildFeatures")
        assertTrue("\"NOVA_ENABLED\", experimentalTransfer.toString()" in debug)
        assertTrue("\"NOVA_ENABLED\", transferInPrerelease.toString()" in release)
        val allowed = Regex("""check\(!transferInPrerelease \|\| releaseTag\?\.let \{ Regex\("{3}(.+?)"{3}\)\.matches\(it\) \} == true\)""")
            .find(gradle)!!.groupValues[1].toRegex()
        assertTrue(allowed.matches("v1.2.3-dev.4"))
        for (stable in listOf("v1.2.3", "v1.2.3-dev", "1.2.3-dev.4")) assertFalse(allowed.matches(stable))
        assertFalse(BuildConfig.NOVA_ENABLED)
    }
}
