package io.github.nosferatuzodd7.orbislinktv.store

import java.io.File
import java.security.KeyPairGenerator
import java.security.Signature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The two stores' lists: what makes one trusted, and what stays on screen when it is not. Made-up lists only. */
@RunWith(RobolectricTestRunner::class) // org.json
class StoreListsTest {
    @get:Rule val temp = TemporaryFolder()
    private val web = FakeStoreWeb()

    // A throwaway key per run: the catalogue's own stays with prosperostore.net.
    private val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    private val key = pair.public.encoded.takeLast(32).toByteArray()
    private val otherKey = KeyPairGenerator.getInstance("Ed25519").generateKeyPair().public.encoded.takeLast(32).toByteArray()
    private fun signed(bytes: ByteArray) = Signature.getInstance("Ed25519").run { initSign(pair.private); update(bytes); sign() }

    private fun catalogue(dir: File = temp.root) = Catalogue(dir, web.downloader, listOf(otherKey, key))

    private fun index(vararg names: String) = names.mapIndexed { i, name ->
        """{"titleid":"PPSA9999$i","status":"available","name":"$name","author":"Alguém","version":"1.0","content_version":"01.000.000","format":"zip","size":5}"""
    }.joinToString(",", """{"schema":3,"apps":[""", """,{"titleid":"../../etc","status":"available","name":"Bad"},{"titleid":"PPSA99998","status":"coming_soon","name":"Depois","version":7,"size":null}]}""")

    private fun publish(base: String, sequence: Int, index: String, detail: String = "{}", signature: (ByteArray) -> ByteArray = ::signed) {
        val manifest = """{"files":{"index.json":"${hexOf("SHA-256", index.toByteArray()).uppercase()}","apps/PPSA99990.json":"${hexOf("SHA-256", detail.toByteArray())}"},"sequence":$sequence}"""
        web.body(base + "manifest.json", manifest).body(base + "manifest.sig", signature(manifest.toByteArray())).body(base + "index.json", index).body(base + "apps/PPSA99990.json", detail)
    }

    private val main = Catalogue.BASES[0]
    private val second = Catalogue.BASES[1]

    @Test
    fun aSignedCatalogueIsReadAndOddEntriesLeftOut() {
        assertEquals(listOf("https://prosperostore.net/api/v1/", "https://homebrew.page/api/v1/"), Catalogue.BASES)
        publish(main, 7, index("Jogo de Exemplo"))
        val list = catalogue().refresh()
        assertNull(list.error)
        assertFalse(list.offline)
        assertEquals(listOf("PPSA99990", "PPSA99998"), list.apps.map { it.titleId })
        assertTrue(list.apps[0].installable)
        assertEquals("7", list.apps[1].version)
        assertFalse(list.apps[1].available)
        assertEquals(-1L, list.apps[1].sizeBytes)
    }

    // The second list, as the PC takes it: title IDs of any prefix, but not an app under another's ID.
    @Test
    fun theSharedListIsShownTooExceptAppsUnderAnothersId() {
        publish(main, 7, """{"schema":3,"apps":[{"titleid":"PPSA99990","status":"available","name":"Um","format":"zip","downloads":1974,"conflicts_with":["PPSA99990-outro"]}],
            "shared":[{"id":"ANDL00000","titleid":"ANDL00000","status":"available","name":"Outro prefixo","format":"zip","downloads":12},
            {"id":"PPSA99990-outro","titleid":"PPSA99990","status":"available","name":"O outro","format":"zip","conflicts_with":["PPSA99990"]}]}""")
        val list = catalogue().refresh()
        assertNull(list.error)
        assertEquals(listOf("Um", "Outro prefixo"), list.apps.map { it.name })
        assertEquals(listOf(1974L, 12L), list.apps.map { it.downloads })
        assertEquals(listOf(true, false), list.apps.map { it.sharesId })
        assertTrue(list.apps[1].installable)

        publish(main, 8, index("Jogo de Exemplo")) // without one, or without counts
        assertEquals(listOf(-1L, -1L), catalogue().refresh().apps.map { it.downloads })
    }

    @Test
    fun aBadSignatureAnOlderListAndAChangedFileAreRefusedAndTheLastGoodOneStays() {
        publish(main, 7, index("Jogo de Exemplo"))
        catalogue().refresh()

        fun refusedAs(failure: StoreFailure) {
            val list = catalogue().refresh() // a new start of the app: only what is on disk is left
            assertEquals(failure, list.error?.failure)
            assertTrue(list.offline)
            assertEquals("Jogo de Exemplo", list.apps[0].name)
        }
        publish(main, 8, index("Outro")) { signed(it + 0) }
        refusedAs(StoreFailure.CatalogueSignature)
        publish(main, 6, index("Outro"))
        refusedAs(StoreFailure.CatalogueOlder)
        publish(main, 8, index("Outro"))
        web.body(main + "index.json", index("Trocado"))
        refusedAs(StoreFailure.CatalogueHash)
        web.down = true
        refusedAs(StoreFailure.CatalogueSilent)
    }

    @Test
    fun theSecondAddressIsUsedWhenTheFirstIsNotGood() {
        publish(second, 7, index("Jogo de Exemplo"))
        web.statuses[main + "manifest.json"] = 503
        val list = catalogue().refresh()
        assertNull(list.error)
        assertEquals("Jogo de Exemplo", list.apps[0].name)
    }

    // The kept copy goes through the same checks: one changed on disk is not shown.
    @Test
    fun aKeptCopyThatNoLongerChecksOutIsNotShown() {
        publish(main, 7, index("Jogo de Exemplo"))
        catalogue().refresh()
        web.down = true
        val kept = File(temp.root, "catalogue")
        kept.writeBytes(kept.readBytes().also { it[it.size - 20] = 'x'.code.toByte() })
        val list = catalogue().refresh()
        assertEquals(emptyList<CatalogueApp>(), list.apps)
        assertEquals(StoreFailure.CatalogueSilent, list.error?.failure)
    }

    @Test
    fun anAppsOwnFileMustHaveTheManifestsHash() {
        val detail = """{"titleid":"PPSA99990","artifact_url":"https://files.example.com/a.zip","sha256":"${"AB".repeat(32)}","license":"GPL-3.0","safety":{"sandbox":"leaves"}}"""
        publish(main, 7, index("Jogo de Exemplo"), detail)
        val catalogue = catalogue()
        catalogue.refresh()
        assertEquals("ab".repeat(32), catalogue.detail("PPSA99990").sha256)
        assertEquals("leaves", catalogue.detail("PPSA99990").sandbox)
        assertEquals(1, web.asked.count { it.endsWith("PPSA99990.json") }) // the second time from the copy kept

        File(temp.root, "apps/PPSA99990.json").writeText("{}")
        web.body(main + "apps/PPSA99990.json", detail.replace("files.example.com", "other.example.com"))
        assertEquals(StoreFailure.CatalogueHash, failureOf { catalogue.detail("PPSA99990") })
        assertEquals(StoreFailure.CatalogueHash, failureOf { catalogue.detail("PPSA99998") }) // not in the manifest
    }

    @Test
    fun contentVersionsCompareOnlyWhenBothAreWhole() {
        assertTrue(Catalogue.compareContentVersions("01.000.070", "01.000.060")!! > 0)
        assertEquals(0, Catalogue.compareContentVersions("01.000.070", "01.000.070"))
        assertNull(Catalogue.compareContentVersions("0.10.0", "01.000.080"))
    }

    // ── PKG-Zone ────────────────────────────────────────────────────────────────

    private val database = "SQLite format 3\u0000made up".toByteArray()
    private val hashUrl = "${PackageStore.BASE}/api.php?db_check_hash=true"
    private val dbUrl = "${PackageStore.BASE}/store.db"
    private val row = mapOf("id" to "lapy00000", "name" to "Jogo de Exemplo", "package" to "http://api.pkg-zone.com/download.php?tid=LAPY00000", "version" to "1.0", "md5" to "AA", "desc" to "Um", "desc_2" to "Dois")

    private fun packages() = PackageStore(temp.root, web.downloader) { listOf(row) }

    @Test
    fun theListIsFetchedOnlyWhenItsMd5ChangedAndRefusedWhenItDiffers() {
        web.body(hashUrl, """{"hash":"${hexOf("MD5", database).uppercase()}"}""").body(dbUrl, database)
        assertEquals("LAPY00000", packages().refresh().apps.single().titleId)
        packages().refresh()
        assertEquals(1, web.asked.count { it == dbUrl })

        web.body(hashUrl, """{"hash":"${"0".repeat(32)}"}""") // the file is not the one it names
        val refused = packages().refresh()
        assertEquals(StoreFailure.PackagesHash, refused.error?.failure)
        assertTrue(refused.offline)
        assertEquals(1, refused.apps.size) // the last good copy
        assertTrue(File(temp.root, "store.db").readBytes().contentEquals(database))
    }

    // The PC reads the list all the same when the address of its hash does not answer.
    @Test
    fun aListWhoseHashIsNotAnsweredIsReadWithoutIt() {
        web.body(dbUrl, database).statuses[hashUrl] = 503
        val list = packages().refresh()
        assertNull(list.error)
        assertFalse(list.offline)
        assertEquals("LAPY00000", list.apps.single().titleId)

        web.down = true // the whole store: the last good copy
        assertEquals(StoreFailure.PackagesSilent, packages().refresh().error?.failure)
        assertEquals(1, packages().refresh().apps.size)
    }

    @Test
    fun aPageInsteadOfAListIsNotKept() {
        val page = "<html>".toByteArray()
        web.body(hashUrl, """{"hash":"${hexOf("MD5", page)}"}""").body(dbUrl, page)
        val list = packages().refresh()
        assertEquals(StoreFailure.PackagesUnreadable, list.error?.failure)
        assertEquals(emptyList<PackageApp>(), list.apps)
        assertFalse(File(temp.root, "store.db").exists())
    }

    @Test
    fun rowsAreReadAsThePcReadsThem() {
        val apps = PackageStore.packagesIn(
            listOf(row, row + ("name" to "Repetido"), row + ("id" to "short"), row + mapOf("id" to "LAPY00001", "package" to ""), row + mapOf("id" to "LAPY00002", "name" to "")),
        )
        assertEquals(listOf("LAPY00000", "LAPY00002"), apps.map { it.titleId })
        assertEquals("Jogo de Exemplo", apps[0].name)
        assertEquals("LAPY00002", apps[1].name)
        assertEquals("Um\nDois", apps[0].description)
        assertEquals("aa", apps[0].md5)
        assertEquals(StoreFailure.PackagesUnreadable, failureOf { PackageStore.packagesIn(listOf(mapOf("id" to "LAPY00000"))) })
    }

    @Test
    fun onlyPkgZonesOwnLinksAreMadeSecure() {
        assertEquals("https://api.pkg-zone.com/download.php?tid=LAPY00000", PackageStore.secure("http://api.pkg-zone.com/download.php?tid=LAPY00000"))
        for (other in listOf("http://example.com/a.pkg", "http://api.pkg-zone.com@example.com/a.pkg", "https://example.com/a.pkg", "not an address"))
            assertEquals(other, PackageStore.secure(other))
    }

    @Test
    fun looseVersionsCompareByTheirNumbers() {
        assertTrue(compareLooseVersions("1.10", "1.9") > 0)
        assertEquals(0, compareLooseVersions("01.08", "1.8"))
        assertTrue(compareLooseVersions("2.3.2b", "2.3.1") > 0)
        assertEquals(0, compareLooseVersions("beta", "1.0"))
        assertEquals(0, compareLooseVersions("1.0", "1"))
    }

    // ── what the user reads ─────────────────────────────────────────────────────

    @Test
    fun everyFailureHasItsOwnPlainSentenceInBothLanguages() {
        for (language in listOf("en", "pt-rPT")) {
            RuntimeEnvironment.setQualifiers(language)
            val context = RuntimeEnvironment.getApplication()
            val texts = StoreFailure.entries.associateWith { StoreException(it, "0x80991234").text(context, "Jogo de Exemplo") }
            for ((failure, text) in texts) assertFalse("$language $failure: $text", text.isBlank() || '%' in text)
            assertEquals(texts.size, texts.values.toSet().size)
            assertTrue("0x80991234" in texts[StoreFailure.Refused]!!) // a code nobody knows is shown as it is
        }
        assertEquals(StoreFailure.NoSpace, StoreFailure.ofCode(StoreFailure.codeIn("install failed 0x80990085")!!).failure)
        assertEquals("0x80991234", StoreFailure.ofCode(0x80991234).detail)
    }
}
