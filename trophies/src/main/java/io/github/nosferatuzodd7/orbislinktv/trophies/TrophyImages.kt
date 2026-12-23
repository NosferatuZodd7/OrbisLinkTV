// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import java.util.Locale
import kotlin.concurrent.withLock

/**
 * The pictures of a console's trophy sets, read when a screen asks for them; nothing is kept on this device. Blocking,
 * and calls are serialised, with the vault's reads too: the HEN FTP servers dislike parallel connections.
 *
 * PS4: the loose `/user/trophy/conf/<set>/ICON0.PNG` and `TROPnnn.PNG` the PC app reads, else the same names inside
 * that folder's TROPHY.TRP, taking only entries flagged plain whose bytes are a PNG (the encrypted config is never
 * read). PS5: `icon0_<language>.png` and `tropnnnn.png` inside the set's TROPHY.UCP, which is not encrypted.
 */
class TrophyImages(
    private val ftp: TrophyFtp,
    private val isPs5: Boolean,
    private val ps5Enabled: Boolean,
    private val language: String = "en-US",
) {
    private val tables = HashMap<String, List<ArchiveEntry>?>()
    private val missingLoose = HashSet<String>()

    fun gameIcon(npCommId: String): TrophyPicture = picture(npCommId) { conf ->
        if (isPs5) {
            val names = listOf("icon0_$language.png", "icon0_en-US.png", "icon0_en-GB.png", "icon0.png")
            fromArchive("$conf/TROPHY.UCP", Archive.UCP_MAGIC) { t -> named(t, names) ?: t.firstOrNull { it.name.lowercase(Locale.ROOT).startsWith("icon0") } }
        } else {
            loose("$conf/ICON0.PNG") ?: fromArchive("$conf/TROPHY.TRP", Archive.TRP_MAGIC) { t -> named(t, listOf("ICON0.PNG")) }
        }
    }

    fun trophyImage(npCommId: String, trophyId: Int): TrophyPicture = picture(npCommId) { conf ->
        when {
            trophyId !in 0..9999 -> null
            isPs5 -> fromArchive("$conf/TROPHY.UCP", Archive.UCP_MAGIC) { t -> named(t, listOf(String.format(Locale.ROOT, "trop%04d.png", trophyId))) }
            else -> {
                val name = String.format(Locale.ROOT, "TROP%03d.PNG", trophyId)
                loose("$conf/$name") ?: fromArchive("$conf/TROPHY.TRP", Archive.TRP_MAGIC) { t -> named(t, listOf(name)) }
            }
        }
    }

    private fun picture(npCommId: String, find: (String) -> ByteArray?): TrophyPicture {
        if (isPs5 && !ps5Enabled) return TrophyPicture.None // as in TrophyVault: the PS5 is in test builds only
        // The set ID comes from the console: only the documented shape is joined into a path.
        if (!SET_ID.matches(npCommId)) return TrophyPicture.None
        val conf = (if (isPs5) "/user/trophy2/nobackup/conf/" else "/user/trophy/conf/") + npCommId
        return try {
            TrophyVault.oneRead.withLock { find(conf) }?.let(TrophyPicture::Png) ?: TrophyPicture.None
        } catch (e: FtpException) {
            if (e.final) TrophyPicture.None else TrophyPicture.ConsoleLost
        }
    }

    private fun loose(path: String): ByteArray? {
        if (path in missingLoose) return null
        // Only the server's "no" marks it missing; a console that stopped answering is asked again next time.
        val bytes = try { ftp.read(path, MAX_PICTURE) } catch (e: FtpException) { if (e.final) null else throw e }
        return bytes?.takeIf(Archive::isPng) ?: run { missingLoose += path; null }
    }

    private fun named(table: List<ArchiveEntry>, names: List<String>): ArchiveEntry? =
        names.firstNotNullOfOrNull { n -> table.firstOrNull { it.name.equals(n, ignoreCase = true) } }

    /**
     * The entry [pick] chooses in the container at [path], if it is a PNG. In a TRP only an entry flagged plain (0) is
     * read at all: any other flag means encrypted, and it is skipped unread.
     */
    private fun fromArchive(path: String, magic: Int, pick: (List<ArchiveEntry>) -> ArchiveEntry?): ByteArray? {
        if (path !in tables) { // no such file, or not a container, is remembered too: a set has dozens of pictures
            tables[path] = ftp.size(path)?.let { size -> Archive.table(magic, size) { offset, length -> ftp.readRange(path, offset, length) } }
        }
        val table = tables[path] ?: return null
        val entry = pick(table) ?: return null
        if (magic == Archive.TRP_MAGIC && entry.flag != 0) return null
        if (entry.size > MAX_PICTURE) return null
        return ftp.readRange(path, entry.offset, entry.size.toInt()).takeIf { it.size.toLong() == entry.size && Archive.isPng(it) }
    }

    companion object {
        const val MAX_PICTURE = 8 * 1024 * 1024
        internal val SET_ID = Regex("""NPWR\d{5}_\d{2}""")
    }
}
