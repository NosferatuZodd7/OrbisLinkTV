// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import kotlin.random.Random

/**
 * The parsers against synthetic files, then truncated, mutated and hostile ones: they return null (or skip the damaged
 * part) and never throw or run away. Robolectric for the real org.json.
 */
@RunWith(RobolectricTestRunner::class)
class TrophyFormatsTest {
    private val trp = Fixtures.trp(
        Triple("TROPCONF.ESFM", ByteArray(64) { 0x5A }, 3),
        Triple("ICON0.PNG", Fixtures.png("icon"), 0),
        Triple("TROP001.PNG", Fixtures.png("encrypted"), 3),
    )
    private val title = Fixtures.trpTitle(mapOf(0 to Fixtures.EARNED_AT, 3 to null), trophies = 5)

    private fun table(bytes: ByteArray, magic: Int = Archive.TRP_MAGIC) =
        Archive.table(magic, bytes.size.toLong()) { o, l -> bytes.copyOfRange(minOf(o, bytes.size.toLong()).toInt(), minOf(bytes.size.toLong(), o + l).toInt()) }

    @Test
    fun readsATrpTableWithEachEntrysFlag() {
        val entries = table(trp)!!
        assertEquals(listOf("TROPCONF.ESFM", "ICON0.PNG", "TROP001.PNG"), entries.map { it.name })
        assertEquals(listOf(3, 0, 3), entries.map { it.flag })
        assertNull(table(trp, Archive.UCP_MAGIC)) // the wrong magic
    }

    @Test
    fun entriesPointingOutsideTheFileAreLeftOut() {
        val bad = trp.copyOf()
        ByteBuffer.wrap(bad).putLong(0x60 + 0x40 + 0x28, Long.MAX_VALUE) // ICON0.PNG's size
        ByteBuffer.wrap(bad).putLong(0x60 + 0x20, -1) // the config's offset
        assertEquals(listOf("TROP001.PNG"), table(bad)!!.map { it.name })
        val huge = trp.copyOf()
        ByteBuffer.wrap(huge).putInt(0x10, Int.MAX_VALUE) // a count the file cannot hold
        assertNull(table(huge))
    }

    @Test
    fun anEntryThatStartsInsideTheFileAndEndsOutsideIsLeftOut() {
        val bad = trp.copyOf()
        ByteBuffer.wrap(bad).putLong(0x60 + 0x40 + 0x20, bad.size - 1L) // ICON0.PNG starts at the last byte
        assertEquals(listOf("TROPCONF.ESFM", "TROP001.PNG"), table(bad)!!.map { it.name })
    }

    @Test
    fun aTableOverTheEntryLimitIsRefusedHoweverLargeTheFile() {
        fun entries(count: Int) = Archive.table(Archive.TRP_MAGIC, Long.MAX_VALUE) { o, l ->
            ByteArray(l).also { if (o == 0L) ByteBuffer.wrap(it).putInt(0, Archive.TRP_MAGIC).putInt(0x10, count).putInt(0x14, 0x40) }
        }
        assertEquals(emptyList<ArchiveEntry>(), entries(Archive.MAX_ENTRIES)) // accepted; its rows have no names
        assertNull(entries(Archive.MAX_ENTRIES + 1))
    }

    // The first time is zero in some files: the second one, 0x10 further, is the date.
    @Test
    fun anEarnedTrophyWithOnlyTheSecondTimeHasItsDate() {
        val data = block0(title)
        ByteBuffer.wrap(data).putLong(0x100 + 3 * 0x40 + 0x30, Fixtures.EARNED_AT * 1000 + 62_135_596_800_000_000L)
        assertEquals(Ps5Formats.Progress(true, Fixtures.EARNED_AT), Ps5Formats.titleProgress(rehash(title, data))!![3])
    }

    @Test
    fun readsTrpTitleProgress() {
        val progress = Ps5Formats.titleProgress(title)!!
        assertEquals(5, progress.size)
        assertEquals(Ps5Formats.Progress(true, Fixtures.EARNED_AT), progress[0])
        assertEquals(Ps5Formats.Progress(true, null), progress[3])
        assertEquals(Ps5Formats.Progress(false, null), progress[1])
    }

    @Test
    fun aBlockWhoseSha256DoesNotMatchMakesTheFileUnreadable() {
        val changed = title.copyOf().also { it[0x40 + 0x110] = 1 }
        assertNull(Ps5Formats.titleProgress(changed))
    }

    @Test
    fun aBlockNeverWrittenIsAllZerosHashIncluded() {
        val padded = Fixtures.trpTitle(mapOf(0 to Fixtures.EARNED_AT), trophies = 5, unwritten = 2)
        assertEquals(Fixtures.EARNED_AT, Ps5Formats.titleProgress(padded)!![0]!!.atMs)
        assertNull(Ps5Formats.titleProgress(padded.copyOf().also { it[it.size - 100] = 1 })) // data without its hash
    }

    @Test
    fun aFileWithoutTheProgressSectionIsNotReadAsNothingEarned() {
        val data = block0(title)
        ByteBuffer.wrap(data).putInt(0x50, 0x700) // the progress section's type
        assertNull(Ps5Formats.titleProgress(rehash(title, data)))
    }

    @Test
    fun hostileCountsAreRefused() {
        val blocks = title.copyOf().also { ByteBuffer.wrap(it).putLong(0x20, Long.MAX_VALUE) }
        assertNull(Ps5Formats.titleProgress(blocks))
        val negative = title.copyOf().also { ByteBuffer.wrap(it).putLong(0x20, -1) }
        assertNull(Ps5Formats.titleProgress(negative))
    }

    @Test
    fun everyTruncationIsHandled() {
        for (n in 0 until title.size) Ps5Formats.titleProgress(title.copyOf(n))
        for (n in 0 until trp.size) table(trp.copyOf(n))
        for (n in 0 until 0x60) assertNull(table(trp.copyOf(n)))
        assertNull(Ps5Formats.titleProgress(title.copyOf(title.size - 1)))
    }

    // Random bytes changed in valid files, with a fixed seed so a failure repeats. Each call must return; any
    // exception fails the test. Mutations inside the data blocks are caught by the SHA-256, so the T2TD content is
    // also mutated directly, with its hashes recomputed by the fixture.
    @Test
    fun mutatedFilesNeverThrow() {
        val random = Random(20261221)
        repeat(3_000) {
            val t = trp.copyOf()
            repeat(1 + random.nextInt(8)) { t[random.nextInt(t.size)] = random.nextInt().toByte() }
            table(t)
            val f = title.copyOf()
            repeat(1 + random.nextInt(8)) { f[random.nextInt(0x40)] = random.nextInt().toByte() }
            Ps5Formats.titleProgress(f)
        }
        val logical = Fixtures.trpTitle(mapOf(1 to Fixtures.EARNED_AT), trophies = 4)
        repeat(3_000) {
            // Rewrite the logical file's header and section table, then rehash, so the parser sees the damage.
            val data = block0(logical)
            repeat(1 + random.nextInt(6)) { data[random.nextInt(0x140)] = random.nextInt().toByte() }
            Ps5Formats.titleProgress(rehash(logical, data))
        }
    }

    private fun block0(file: ByteArray): ByteArray = file.copyOfRange(0x40, 0x440)

    private fun rehash(file: ByteArray, block0: ByteArray): ByteArray = file.copyOf().also {
        System.arraycopy(block0, 0, it, 0x40, 0x400)
        System.arraycopy(java.security.MessageDigest.getInstance("SHA-256").digest(block0), 0, it, 0x440, 32)
    }

    @Test
    fun aRecordCountBeyondTheFileIsRefused() {
        val data = block0(title)
        ByteBuffer.wrap(data).putInt(0x5C, 9_999) // the progress section's count
        assertNull(Ps5Formats.titleProgress(rehash(title, data)))
        // An offset so large that adding the records' size to it would overflow.
        val far = block0(title)
        ByteBuffer.wrap(far).putLong(0x60, Long.MAX_VALUE)
        assertNull(Ps5Formats.titleProgress(rehash(title, far)))
    }

    @Test
    fun jsonThatIsNotTheExpectedShapeReadsAsNothing() {
        assertNull(Ps5Formats.conf("not json"))
        assertNull(Ps5Formats.conf("""{"trophies":5}"""))
        assertNull(Ps5Formats.meta("[]"))
        assertNull(Ps5Formats.conf("[".repeat(200_000))) // nesting deep enough to overflow a recursive parser
        val conf = Ps5Formats.conf("""{"trophies":[{"id":"0001","grade":"G"},{"id":"x"},{"id":-3},7,{"id":2,"grade":"?","hidden":"true"}]}""")!!
        assertEquals(listOf(Ps5Formats.Definition(1, 0, Grade.GOLD, false), Ps5Formats.Definition(2, 0, Grade.BRONZE, true)), conf.first)
    }

    @Test
    fun npbindGivesTheFirstSetIdInItsFirstBytes() {
        assertEquals("NPWR00000_00", Ps5Formats.npbindSet(Fixtures.npbind("NPWR00000_00")))
        assertNull(Ps5Formats.npbindSet(ByteArray(5000) + "NPWR00000_00".toByteArray()))
        assertNull(Ps5Formats.npbindSet(ByteArray(0)))
    }
}
