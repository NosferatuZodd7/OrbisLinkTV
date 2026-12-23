// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * The PS5's trophy files, written for the TV from their published layout (big-endian; none of them is encrypted).
 * Every reader takes untrusted bytes and returns null for anything damaged, truncated or larger than its caps: it never
 * throws and every loop is bounded by a checked count.
 */
internal object Ps5Formats {
    private val SET_ID = Regex("""NPWR\d{5}_\d{2}""")

    /** npbind.dat: the trophy set of the game, the first set ID in the file's first 4 KiB. */
    fun npbindSet(bytes: ByteArray): String? =
        SET_ID.find(String(bytes, 0, minOf(bytes.size, 4096), StandardCharsets.ISO_8859_1))?.value

    /** One trophy's state in a TRPTITLE.DAT. [atMs]: Unix time in ms, when earned and the time is set. */
    data class Progress(val earned: Boolean, val atMs: Long?)

    const val MAX_BLOCKS = 4096 // 4 MiB of data, far above any set seen (a few blocks)
    private const val BLOCK = 0x400
    private const val STRIDE = BLOCK + 32 // each block's data, then its SHA-256
    private const val VERSION = 0x00010000
    private const val PROGRESS = 0x800
    private const val MAX_RECORDS = 10_000
    private const val MAX_SECTIONS = 64

    // Microseconds from 0001-01-01 to 1970-01-01.
    private const val EPOCH_US = 62_135_596_800_000_000L

    /**
     * TRPTITLE.DAT, one user's progress in one set, by trophy ID. The container ("T2PD", 0x40 header, block size 0x420
     * at 0x08, block count at 0x20) holds blocks of 0x400 bytes, each followed by its SHA-256: a block that does not
     * match (the console rewrote the file while it was read) makes the file unreadable, except one never written, which is
     * all zeros, hash included. The blocks joined are a "T2TD"
     * file: a section count at 0x08 and a table at 0x30 of 0x20-byte rows (type, body size, -, count, offset u64). The
     * section of type 0x800 has a record per trophy: a 0x10 header (its type, its body size), then the body: trophy ID
     * at +0, flags at +4 (bit 0: earned), the time at +0x10 in microseconds since 0001-01-01, UTC.
     */
    fun titleProgress(file: ByteArray): Map<Int, Progress>? {
        if (file.size < 0x40) return null
        val f = ByteBuffer.wrap(file)
        if (!ascii(file, 0, "T2PD") || f.getInt(4) != VERSION || f.getLong(8) != STRIDE.toLong()) return null
        val blocks = f.getLong(0x20)
        if (blocks < 1 || blocks > MAX_BLOCKS || 0x40 + blocks * STRIDE > file.size) return null
        val data = ByteArray(blocks.toInt() * BLOCK)
        val sha = MessageDigest.getInstance("SHA-256")
        for (i in 0 until blocks.toInt()) {
            val at = 0x40 + i * STRIDE
            sha.update(file, at, BLOCK)
            val matches = sha.digest().contentEquals(file.copyOfRange(at + BLOCK, at + STRIDE))
            if (!matches && (at until at + STRIDE).any { file[it] != 0.toByte() }) return null
            System.arraycopy(file, at, data, i * BLOCK, BLOCK)
        }
        return progressSection(data)
    }

    private fun progressSection(data: ByteArray): Map<Int, Progress>? {
        val d = ByteBuffer.wrap(data)
        if (!ascii(data, 0, "T2TD") || d.getInt(4) != VERSION) return null
        val sections = d.getInt(8)
        if (sections < 0 || sections > MAX_SECTIONS || 0x30 + sections * 0x20 > data.size) return null
        for (s in 0 until sections) {
            val row = 0x30 + s * 0x20
            if (d.getInt(row) != PROGRESS) continue
            val body = d.getInt(row + 4)
            val count = d.getInt(row + 12)
            val offset = d.getLong(row + 16)
            if (body < 0x18 || body > BLOCK || count < 0 || count > MAX_RECORDS || offset < 0) return null
            val stride = 0x10L + body
            if (offset > data.size - count * stride) return null // no sum with the file's u64, which could overflow
            val out = LinkedHashMap<Int, Progress>()
            for (r in 0 until count) {
                val rec = (offset + r * stride).toInt()
                if (d.getInt(rec) != PROGRESS) return null
                val id = d.getInt(rec + 0x10)
                val earned = d.getInt(rec + 0x14) and 1 != 0
                // A second time follows the first, which some earned trophies leave at zero (one source; docs/testing.md).
                val time = d.getLong(rec + 0x20).takeIf { it != 0L || body < 0x28 } ?: d.getLong(rec + 0x30)
                val atMs = if (earned && time > EPOCH_US) (time - EPOCH_US) / 1000 else null
                if (id >= 0) out[id] = Progress(earned, atMs)
            }
            return out
        }
        return null // no progress section: not a layout this knows, which is not the same as nothing earned
    }

    private fun ascii(bytes: ByteArray, at: Int, text: String) =
        text.indices.all { bytes[at + it] == text[it].code.toByte() }

    /** A trophy as tropconf.json defines it; names come from tropmeta. */
    data class Definition(val id: Int, val group: Int, val grade: Grade, val hidden: Boolean)

    /** tropconf.json: the set's trophies and its default language, or null when it is not that. */
    fun conf(json: String): Pair<List<Definition>, String?>? = parse {
        val root = JSONObject(json)
        val list = root.optJSONArray("trophies") ?: return@parse null
        val defs = (0 until minOf(list.length(), MAX_RECORDS)).mapNotNull { i ->
            val t = list.optJSONObject(i) ?: return@mapNotNull null
            val id = number(t.opt("id")) ?: return@mapNotNull null
            val grade = when (t.optString("grade").uppercase()) {
                "P" -> Grade.PLATINUM
                "G" -> Grade.GOLD
                "S" -> Grade.SILVER
                else -> Grade.BRONZE
            }
            val hidden = when (val h = t.opt("hidden")) { is Boolean -> h; is String -> h.equals("true", true) || h.equals("yes", true); else -> false }
            Definition(id, number(t.opt("groupId")) ?: 0, grade, hidden)
        }
        defs to root.optString("defaultLanguage").takeIf { it.isNotEmpty() }
    }

    /** tropmeta_<language>.json: the set's name and each trophy's name and detail by ID, or null when it is not that. */
    fun meta(json: String): Pair<String, Map<Int, Pair<String, String>>>? = parse {
        val metadata = JSONObject(json).optJSONObject("metadata") ?: return@parse null
        val name = metadata.optJSONObject("titleMetadata")?.optString("name").orEmpty()
        val list = metadata.optJSONArray("trophyMetadata") ?: JSONArray()
        val trophies = (0 until minOf(list.length(), MAX_RECORDS)).mapNotNull { i ->
            val t = list.optJSONObject(i) ?: return@mapNotNull null
            val id = number(t.opt("id")) ?: return@mapNotNull null
            id to (t.optString("name") to t.optString("detail"))
        }.toMap()
        name to trophies
    }

    /** "0012", 12 or "12" as 12; anything else null. */
    private fun number(value: Any?): Int? = when (value) {
        is Int -> value.takeIf { it >= 0 }
        is String -> value.takeIf { it.length in 1..9 && it.all(Char::isDigit) }?.toInt()
        else -> null
    }

    // org.json throws JSONException (checked, on Android) on bad input and recurses on nesting: either way that file is
    // unreadable, nothing more.
    private fun <T> parse(block: () -> T?): T? =
        try { block() } catch (e: JSONException) { null } catch (e: StackOverflowError) { null }
}
