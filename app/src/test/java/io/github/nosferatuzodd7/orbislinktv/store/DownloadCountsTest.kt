package io.github.nosferatuzodd7.orbislinktv.store

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The PC's order and the counts it needs, asked at the store's own pace. */
@RunWith(RobolectricTestRunner::class) // org.json
class DownloadCountsTest {
    @get:Rule val temp = TemporaryFolder()
    private val web = FakeStoreWeb()
    private var clock = 1_700_000_000_000
    private val pauses = mutableListOf<Long>()
    private fun counts() = DownloadCounts(temp.root, web.downloader, { clock }, { pauses += it })
    private fun url(id: String) = "${PackageStore.BASE}/download.php?tid=$id&check=true"
    private val ids = listOf("LAPY00000", "LAPY00001")

    @Test
    fun countsAreAskedOneAtATimeAndKeptForAWeek() = runTest {
        for ((i, id) in ids.withIndex()) web.body(url(id), """{"number_of_downloads":"${27 + i}"}""")
        counts().update(ids)
        assertEquals(mapOf("LAPY00000" to 27L, "LAPY00001" to 28L), counts().known())
        assertEquals(listOf(3_000L, 3_000L), pauses)
        counts().update(ids)
        assertEquals(2, web.asked.size)
        clock += 7 * 24 * 3_600_000L
        counts().update(ids)
        assertEquals(4, web.asked.size)
    }

    @Test
    fun aStoreThatRefusesIsLeftAloneAfterTheThirdTime() = runTest {
        web.body(url(ids[0]), """{"number_of_downloads":"5"}""")
        web.body(url(ids[1]), "<html>slow down</html>")
        counts().update(ids)
        assertEquals(listOf(3_000L, 180_000L, 180_000L), pauses)
        assertEquals(mapOf("LAPY00000" to 5L), counts().known()) // what it did say is kept
    }

    // Only an order: whatever comes in its place is a refusal, never the app's end.
    @Test
    fun anAnswerNobodyForesawIsARefusal() = runTest {
        web.body(url(ids[0]), """{"number_of_downloads":"5"}""").breaks = ids[1]
        counts().update(ids)
        assertEquals(mapOf("LAPY00000" to 5L), counts().known())
        web.breaks = null
        web.body(url(ids[1]), """{"a":""" + "[".repeat(60_000))
        counts().update(ids)
        assertEquals(mapOf("LAPY00000" to 5L), counts().known())
    }

    @Test
    fun theMostDownloadedComeFirstFromEitherStoreThenByName() {
        fun pkg(id: String, name: String) = PackageApp(id, name, "", "", "1.0", "", "", "", "", "https://api.pkg-zone.com/x", "", "", "", "")
        fun folder(id: String, name: String, downloads: Long) = CatalogueApp(id, name, "app", "", "1.0", "", available = true, installable = true, 1, "", downloads)
        val rows = storeRows(
            listOf(folder("PPSA99999", "Aa", -1), folder("ANDL00000", "Mapa", 50), folder("LAPY00004", "Nos dois", 5)),
            listOf(pkg("LAPY00000", "Zebra"), pkg("LAPY00001", "Órbita"), pkg("LAPY00002", "Pato"), pkg("LAPY00003", "Bola"), pkg("LAPY00004", "Nos dois")),
            Installed(), isPs5 = true, counts = mapOf("LAPY00000" to 60L, "LAPY00003" to 7L, "LAPY00004" to 9L),
        )
        // In both stores: the most any of them counted.
        assertEquals(listOf("Zebra" to 60L, "Mapa" to 50L, "Nos dois" to 9L, "Bola" to 7L, "Aa" to -1L, "Órbita" to -1L, "Pato" to -1L), rows.inStoreOrder().map { it.name to it.downloads })
    }
}
