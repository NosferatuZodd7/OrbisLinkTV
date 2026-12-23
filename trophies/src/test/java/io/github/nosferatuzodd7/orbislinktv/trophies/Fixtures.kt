// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.assertArrayEquals
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.time.Instant

/**
 * Made-up consoles for the tests, every file generated here (never a real console's): users "PlayerOne" and
 * "PlayerTwo" (00000001, 00000002), the game "Jogo de Exemplo" (NPWR00000_00, PPSA00000).
 */
object Fixtures {
    const val USER = "00000001"
    const val SET = "NPWR00000_00"
    const val OTHER_SET = "NPWR00001_00"
    val EARNED_AT: Long = Instant.parse("2026-01-02T03:04:05Z").toEpochMilli()

    fun png(tag: String): ByteArray =
        byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A) + tag.toByteArray()

    fun assertPng(tag: String, picture: TrophyPicture) = assertArrayEquals(png(tag), (picture as TrophyPicture.Png).bytes)

    fun name(text: String): ByteArray = text.toByteArray().copyOf(16) // NUL-padded, as username.dat

    /** A trophy_local.db with the tables and columns the PC app reads (needs Robolectric's native SQLite). */
    fun ps4Database(dir: File, change: (SQLiteDatabase) -> Unit = {}): ByteArray {
        val f = File(dir, "fixture-${System.nanoTime()}.db")
        SQLiteDatabase.openOrCreateDatabase(f, null).use { db ->
            db.execSQL(
                "CREATE TABLE tbl_trophy_title (id INTEGER, trophy_title_id TEXT, title TEXT, description TEXT, status INTEGER, " +
                    "trophy_num INTEGER, unlocked_trophy_num INTEGER, progress INTEGER, platinum_num INTEGER, unlocked_platinum_num INTEGER, " +
                    "gold_num INTEGER, unlocked_gold_num INTEGER, silver_num INTEGER, unlocked_silver_num INTEGER, bronze_num INTEGER, unlocked_bronze_num INTEGER)",
            )
            db.execSQL(
                "CREATE TABLE tbl_trophy_flag (title_id INTEGER, trophyid INTEGER, groupid INTEGER, title TEXT, description TEXT, " +
                    "grade INTEGER, unlocked INTEGER, visible INTEGER, time_unlocked TEXT)",
            )
            db.execSQL("INSERT INTO tbl_trophy_title VALUES (1, '$SET', 'Jogo de Exemplo', 'Um jogo inventado', 0, 5, 2, 40, 1, 0, 1, 1, 1, 0, 2, 1)")
            db.execSQL("INSERT INTO tbl_trophy_title VALUES (2, '$OTHER_SET', 'Another Example', '', 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0)")
            db.execSQL("INSERT INTO tbl_trophy_title VALUES (3, 'NPWR00002_00', 'Removed Example', '', 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0)")
            db.execSQL("INSERT INTO tbl_trophy_flag VALUES (1, 0, 0, 'Platina', 'Todos', 1, 0, 1, NULL)")
            db.execSQL("INSERT INTO tbl_trophy_flag VALUES (1, 1, 0, 'Ouro', 'Um', 2, 1, 1, '2026-01-02T03:04:05.00Z')")
            db.execSQL("INSERT INTO tbl_trophy_flag VALUES (1, 2, 0, 'Prata', 'Dois', 3, 0, 1, NULL)")
            db.execSQL("INSERT INTO tbl_trophy_flag VALUES (1, 3, 1, 'Bronze', 'Tres', 4, 1, 1, '2026-01-02T03:04:05')")
            db.execSQL("INSERT INTO tbl_trophy_flag VALUES (1, 4, 1, 'Escondido', 'Quatro', 9, 0, 0, NULL)")
            db.execSQL("INSERT INTO tbl_trophy_flag VALUES (2, 0, 0, 'Only one', 'Made up', 4, 0, 1, NULL)")
            change(db)
        }
        return f.readBytes().also { SQLiteDatabase.deleteDatabase(f) }
    }

    /**
     * A TRP or UCP container: the 0x60 header ([magic], count at 0x10, 0x40 at 0x14), a 0x40-byte row per entry
     * (name, offset, size, flag), then the data.
     */
    fun archive(magic: Int, entries: List<Triple<String, ByteArray, Int>>): ByteArray {
        val dataStart = 0x60 + entries.size * 0x40
        val b = ByteBuffer.allocate(dataStart + entries.sumOf { it.second.size })
        b.putInt(0, magic)
        b.putLong(8, b.capacity().toLong())
        b.putInt(0x10, entries.size)
        b.putInt(0x14, 0x40)
        var at = dataStart
        entries.forEachIndexed { i, (name, bytes, flag) ->
            val row = 0x60 + i * 0x40
            name.toByteArray().forEachIndexed { j, c -> b.put(row + j, c) }
            b.putLong(row + 0x20, at.toLong())
            b.putLong(row + 0x28, bytes.size.toLong())
            b.putInt(row + 0x30, flag)
            bytes.forEachIndexed { j, c -> b.put(at + j, c) }
            at += bytes.size
        }
        return b.array()
    }

    fun trp(vararg entries: Triple<String, ByteArray, Int>) = archive(Archive.TRP_MAGIC, entries.toList())

    fun ucp(vararg members: Pair<String, ByteArray>) = archive(Archive.UCP_MAGIC, members.map { Triple(it.first, it.second, 0) })

    /**
     * A TRPTITLE.DAT: a T2TD file (a version section and a progress section) in T2PD blocks with their SHA-256, then
     * [unwritten] blocks of zeros, hash included.
     */
    fun trpTitle(earned: Map<Int, Long?>, trophies: Int, unwritten: Int = 0): ByteArray {
        val records = 0x100
        val logical = ByteBuffer.allocate(((records + trophies * 0x40) / 0x400 + 1) * 0x400)
        "T2TD".forEachIndexed { i, c -> logical.put(i, c.code.toByte()) }
        logical.putInt(4, 0x00010000)
        logical.putInt(8, 2)
        // Section rows at 0x30: type, body size, -, count, offset.
        logical.putInt(0x30, 0x001); logical.putInt(0x34, 0x10); logical.putInt(0x3C, 1); logical.putLong(0x40, 0x80)
        logical.putInt(0x50, 0x800); logical.putInt(0x54, 0x30); logical.putInt(0x5C, trophies); logical.putLong(0x60, records.toLong())
        logical.putInt(0x80, 0x001); logical.putInt(0x84, 0x10)
        for (id in 0 until trophies) {
            val rec = records + id * 0x40
            logical.putInt(rec, 0x800)
            logical.putInt(rec + 4, 0x30)
            logical.putInt(rec + 0x10, id)
            if (id in earned) {
                logical.putInt(rec + 0x14, 1)
                earned[id]?.let { logical.putLong(rec + 0x20, it * 1000 + 62_135_596_800_000_000L) }
            }
        }
        val data = logical.array()
        val blocks = data.size / 0x400
        val out = ByteArrayOutputStream()
        val head = ByteBuffer.allocate(0x40)
        "T2PD".forEachIndexed { i, c -> head.put(i, c.code.toByte()) }
        head.putInt(4, 0x00010000)
        head.putLong(8, 0x420)
        head.putLong(0x20, (blocks + unwritten).toLong())
        out.write(head.array())
        for (i in 0 until blocks) {
            val block = data.copyOfRange(i * 0x400, (i + 1) * 0x400)
            out.write(block)
            out.write(MessageDigest.getInstance("SHA-256").digest(block))
        }
        out.write(ByteArray(unwritten * 0x420))
        return out.toByteArray()
    }

    /** An npbind.dat naming [set] (a made-up header; the reader only looks for the set ID). */
    fun npbind(set: String): ByteArray = ByteArray(0x80).also { ByteBuffer.wrap(it).putInt(0, 0xD294A018.toInt()) } + set.toByteArray() + ByteArray(0x20)

    fun tropconf(vararg trophies: Pair<String, String>, hiddenId: String? = null) =
        """{"trophyNpCommId":"$SET","defaultLanguage":"en-US","trophies":[""" +
            trophies.joinToString(",") { (id, grade) -> """{"id":"$id","grade":"$grade","hidden":${id == hiddenId}}""" } + "]}"

    fun tropmeta(name: String, vararg trophies: Pair<String, String>) =
        """{"metadata":{"titleMetadata":{"name":"$name"},"trophyMetadata":[""" +
            trophies.joinToString(",") { (id, text) -> """{"id":"$id","name":"$text","detail":"$text detail"}""" } + "]}}"

    fun ps4Tree(db: ByteArray): ConsoleTree = ConsoleTree()
        .file("/user/home/$USER/username.dat", name("PlayerOne"))
        .file("/user/home/$USER/trophy/db/trophy_local.db", db)
        .file("/user/home/00000002/username.dat", name("PlayerTwo")) // no list of trophies
        .dir("/user/home/not-a-user")
        .file("/user/trophy/conf/$SET/ICON0.PNG", png("icon of Jogo de Exemplo"))
        .file("/user/trophy/conf/$SET/TROP001.PNG", png("gold"))
        // The other set has no loose pictures: only its TROPHY.TRP, with an encrypted config and an encrypted picture.
        .file(
            "/user/trophy/conf/$OTHER_SET/TROPHY.TRP",
            trp(
                Triple("TROPCONF.ESFM", ByteArray(64) { 0x5A }, 3),
                Triple("ICON0.PNG", png("icon from the TRP"), 0),
                Triple("TROP000.PNG", png("plain picture"), 0),
                Triple("TROP001.PNG", png("flagged encrypted"), 3),
                Triple("TROP002.PNG", ByteArray(64) { 0x5A }, 0),
            ),
        )

    fun ps5Tree(): ConsoleTree {
        val conf = tropconf("0000" to "P", "0001" to "G", "0002" to "B", hiddenId = "0002")
        return ConsoleTree()
            .file("/user/home/$USER/username.dat", name("PlayerOne"))
            .file("/user/home/$USER/trophy2/nobackup/data/$SET/TRPTITLE.DAT", trpTitle(mapOf(1 to EARNED_AT, 2 to null), trophies = 3, unwritten = 1))
            .file("/user/home/$USER/trophy2/nobackup/data/$OTHER_SET/TRPTITLE.DAT", trpTitle(emptyMap(), 1).also { it[0x50] = (it[0x50] + 1).toByte() })
            .dir("/user/home/$USER/trophy/data/sce_trop") // PS4 games: noticed, never read
            .file("/user/home/00000002/username.dat", name("PlayerTwo")) // nothing played
            .file(
                "/user/trophy2/nobackup/conf/$SET/TROPHY.UCP",
                ucp(
                    "tropconf.json" to conf.toByteArray(),
                    "tropmeta_pt-PT.json" to tropmeta("Jogo de Exemplo", "0000" to "Platina", "0001" to "Ouro", "0002" to "Segredo").toByteArray(),
                    "tropmeta_en-US.json" to tropmeta("Example Game", "0000" to "Platinum", "0001" to "Gold one", "0002" to "Secret").toByteArray(),
                    "icon0_en-US.png" to png("ps5 icon"),
                    "trop0001.png" to png("ps5 gold"),
                ),
            )
            .file(
                "/user/trophy2/nobackup/conf/$OTHER_SET/TROPHY.UCP",
                ucp("tropconf.json" to tropconf("0000" to "B").toByteArray(), "tropmeta_en-US.json" to tropmeta("Another Example", "0000" to "One").toByteArray()),
            )
            .file("/system_data/priv/appmeta/PPSA00000/trophy2/npbind.dat", npbind(SET))
    }
}
