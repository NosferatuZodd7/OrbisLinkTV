// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import java.nio.charset.StandardCharsets

/**
 * A PS5's trophies for PS5 games (test builds only): the sets a user has played are the folders of
 * `/user/home/<user>/trophy2/nobackup/data`; each set's trophies, names and grades come from
 * `/user/trophy2/nobackup/conf/<set>/TROPHY.UCP` (read in parts: its table, tropconf.json, one tropmeta), the user's
 * progress from that set's TRPTITLE.DAT, and the game's title ID from its npbind.dat. PS4 games on the PS5 are only
 * noticed (their folder exists), never read: see [Unsupported.PS4_GAMES_ON_PS5].
 */
internal class Ps5Trophies(private val ftp: TrophyFtp, private val language: String) {
    private class SetInfo(val name: String, val trophies: List<Ps5Formats.Definition>, val texts: Map<Int, Pair<String, String>>)

    private val sets = HashMap<String, SetInfo?>()

    fun read(onStep: (TrophyStep) -> Unit): List<UserTrophies> {
        val titles = titleIds()
        val users = TrophyVault.users(ftp)
        return users.mapIndexedNotNull { i, folder ->
            onStep(TrophyStep(i + 1, users.size))
            val played = TrophyVault.listOrNull(ftp, "/user/home/$folder/trophy2/nobackup/data")
                ?.filter { it.isDirectory && TrophyImages.SET_ID.matches(it.name) }.orEmpty()
            // Only whether the folder is there: its trophy.img is sealed with a console key and is never read.
            val ps4 = TrophyVault.listOrNull(ftp, "/user/home/$folder/trophy/data/sce_trop") != null
            if (played.isEmpty() && !ps4) return@mapIndexedNotNull null
            var skipped = 0
            val games = played.mapIndexedNotNull { n, set ->
                onStep(TrophyStep(i + 1, users.size, n + 1, played.size))
                game(folder, set.name, titles[set.name]) ?: run { skipped++; null }
            }
            UserTrophies(
                TrophyVault.user(ftp, folder), games.sortedWith(TrophyVault.byName()), skipped,
                notSupported = if (ps4) Unsupported.PS4_GAMES_ON_PS5 else null,
            )
        }
    }

    private fun game(folder: String, set: String, titleId: String?): TrophyGame? {
        if (set !in sets) sets[set] = TrophyVault.readOrNull(ftp) { readSet(set) } // a set that does not read is not asked again per user
        val info = sets[set] ?: return null
        val file = TrophyVault.readOrNull(ftp) { it.read("/user/home/$folder/trophy2/nobackup/data/$set/TRPTITLE.DAT", MAX_TITLE_FILE) }
            ?: return null
        val progress = Ps5Formats.titleProgress(file) ?: return null
        val trophies = info.trophies.map { d ->
            val p = progress[d.id]
            val (name, detail) = info.texts[d.id] ?: ("" to "")
            Trophy(d.id, d.group, name, detail, d.grade, d.hidden, earned = p?.earned == true, earnedAtMs = p?.atMs)
        }
        val grades = Grade.entries.associateWith { g ->
            trophies.filter { it.grade == g }.let { of -> GradeCount(earned = of.count { it.earned }, total = of.size) }
        }
        val earned = trophies.count { it.earned }
        return TrophyGame(set, titleId, info.name, "", if (trophies.isEmpty()) 0 else earned * 100 / trophies.size, grades, trophies)
    }

    private fun readSet(set: String): SetInfo? {
        val path = "${TrophyVault.PS5_CONF}/$set/TROPHY.UCP"
        val size = ftp.size(path) ?: return null
        val table = Archive.table(Archive.UCP_MAGIC, size) { offset, length -> ftp.readRange(path, offset, length) } ?: return null
        fun member(entry: ArchiveEntry?): String? {
            if (entry == null || entry.size > MAX_JSON) return null
            val bytes = ftp.readRange(path, entry.offset, entry.size.toInt())
            return if (bytes.size.toLong() == entry.size) String(bytes, StandardCharsets.UTF_8) else null
        }
        fun named(name: String) = table.firstOrNull { it.name.equals(name, ignoreCase = true) }
        val (definitions, defaultLanguage) = member(named("tropconf.json"))?.let(Ps5Formats::conf) ?: return null
        val metaEntry = listOfNotNull(language, "en-US", "en-GB", defaultLanguage).firstNotNullOfOrNull { named("tropmeta_$it.json") }
            ?: table.firstOrNull { it.name.startsWith("tropmeta_", ignoreCase = true) }
        val (name, texts) = member(metaEntry)?.let(Ps5Formats::meta) ?: ("" to emptyMap())
        return SetInfo(name.ifEmpty { set }, definitions, texts)
    }

    /** Set ID → the game's title ID, from each installed game's npbind.dat (the first 4 KiB, where the ID is). */
    private fun titleIds(): Map<String, String> {
        for (root in APPMETA) {
            val games = TrophyVault.listOrNull(ftp, root) ?: continue
            val out = HashMap<String, String>()
            for (game in games.filter { it.isDirectory && TITLE_ID.matches(it.name) }.take(MAX_GAMES)) {
                val head = TrophyVault.readOrNull(ftp) { it.readRange("$root/${game.name}/trophy2/npbind.dat", 0, 4096) } ?: continue
                Ps5Formats.npbindSet(head)?.let { out.putIfAbsent(it, game.name) }
            }
            return out
        }
        return emptyMap()
    }

    companion object {
        const val MAX_JSON = 4 * 1024 * 1024
        const val MAX_TITLE_FILE = 0x40 + Ps5Formats.MAX_BLOCKS * 0x420
        const val MAX_GAMES = 2000

        // pkg-shelf reads the first; XPS5 names the second. Which one etaHEN's FTP shows is to be confirmed on a PS5.
        private val APPMETA = listOf("/system_data/priv/appmeta", "/user/appmeta")
        private val TITLE_ID = Regex("[A-Z]{4}\\d{5}")
    }
}
