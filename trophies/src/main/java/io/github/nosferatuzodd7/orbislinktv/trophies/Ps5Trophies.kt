// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import java.nio.charset.StandardCharsets

/**
 * A PS5's trophies for PS5 games (test builds only): the sets a user has played are the folders of
 * `/user/home/<user>/trophy2/nobackup/data`; each set's trophies, names and grades come from
 * `/user/trophy2/nobackup/conf/<set>/TROPHY.UCP` (read in parts: its table, tropconf.json, one tropmeta), the user's
 * progress from that set's TRPTITLE.DAT. PS4 games on the PS5 are only noticed (their folder exists), never read: see
 * [Unsupported.PS4_GAMES_ON_PS5].
 */
internal class Ps5Trophies(private val ftp: TrophyFtp, private val language: String) {
    private class SetInfo(val name: String, val trophies: List<Ps5Formats.Definition>, val texts: Map<Int, Pair<String, String>>)

    private val sets = HashMap<String, SetInfo?>()

    fun read(onStep: (TrophyStep) -> Unit): List<UserTrophies> {
        val users = TrophyVault.users(ftp)
        return users.mapIndexedNotNull { i, folder ->
            onStep(TrophyStep(i + 1, users.size))
            var skipped = 0
            val played = try {
                played(folder)
            } catch (e: FtpException) {
                if (!e.final) throw e
                if (!e.missing) skipped++ // there but refused is unread: only a folder that is not there means nothing played
                emptyList()
            }
            // Only whether the folder is there, refused or not: its trophy.img is sealed with a console key and is never read.
            val ps4 = try {
                ftp.list("/user/home/$folder/trophy/data/sce_trop")
                true
            } catch (e: FtpException) {
                if (!e.final) throw e
                !e.missing
            }
            if (played.isEmpty() && !ps4 && skipped == 0) return@mapIndexedNotNull null
            val games = games(folder, played) { game, games -> onStep(TrophyStep(i + 1, users.size, game, games)) }
            skipped += played.size - games.size
            UserTrophies(
                TrophyVault.user(ftp, folder), games.sortedWith(TrophyVault.byName()), skipped,
                notSupported = if (ps4) Unsupported.PS4_GAMES_ON_PS5 else null,
            )
        }
    }

    /** [user] with the games that were not read asked for again; those that were stay as they are. */
    fun readAgain(user: UserTrophies, onGame: (Int, Int) -> Unit): UserTrophies {
        val folder = user.user.folder
        val read = user.games.mapTo(HashSet()) { it.npCommId }
        val unread = try {
            played(folder).filter { it.name !in read }
        } catch (e: FtpException) {
            if (!e.final) throw e
            return if (e.missing) user.copy(skipped = 0) else user
        }
        val games = games(folder, unread, onGame)
        return user.copy(games = (user.games + games).sortedWith(TrophyVault.byName()), skipped = unread.size - games.size)
    }

    private fun played(folder: String): List<FtpEntry> =
        ftp.list("/user/home/$folder/trophy2/nobackup/data").filter { it.isDirectory && TrophyImages.SET_ID.matches(it.name) }

    /** Those of [sets] that read, [onGame] told of each before it. */
    private fun games(folder: String, sets: List<FtpEntry>, onGame: (Int, Int) -> Unit): List<TrophyGame> = sets.mapIndexedNotNull { n, set ->
        onGame(n + 1, sets.size)
        game(folder, set.name)
    }

    private fun game(folder: String, set: String): TrophyGame? {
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
        return TrophyGame(set, info.name, "", if (trophies.isEmpty()) 0 else earned * 100 / trophies.size, grades, trophies)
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

    companion object {
        const val MAX_JSON = 4 * 1024 * 1024
        const val MAX_TITLE_FILE = 0x40 + Ps5Formats.MAX_BLOCKS * 0x420
    }
}
