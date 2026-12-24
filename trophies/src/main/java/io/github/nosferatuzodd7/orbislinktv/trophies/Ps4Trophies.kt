// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

/**
 * A PS4's trophies, as the PC app reads them: each user's `/user/home/<user>/trophy/db/trophy_local.db` (SQLite, not
 * encrypted) is copied to a temporary file in [cacheDir], opened read-only there (never on the console) and deleted
 * once read, whether the read worked or not. The per-game files (trophy.img and sealedkey) are never touched.
 */
internal class Ps4Trophies(private val ftp: TrophyFtp, private val cacheDir: File) {
    fun read(onStep: (TrophyStep) -> Unit): List<UserTrophies> {
        cleanUp()
        val users = TrophyVault.users(ftp)
        return users.mapIndexedNotNull { i, folder ->
            onStep(TrophyStep(i + 1, users.size))
            user(folder)
        }
    }

    /** [user], whose list was not read, asked for it again; a list no longer there is one with no games. */
    fun readAgain(user: UserTrophies): UserTrophies {
        cleanUp()
        return user(user.user.folder) ?: user.copy(skipped = 0)
    }

    /** A copy a killed app left behind is account data too: it goes at the next read. */
    private fun cleanUp() {
        cacheDir.listFiles { file -> file.name.startsWith(COPY) }?.forEach { it.delete() }
    }

    private fun user(folder: String): UserTrophies? {
        val user by lazy { TrophyVault.user(ftp, folder) }
        var copy: File? = null
        return try {
            copy = File.createTempFile(COPY, ".db", cacheDir)
            ftp.readToFile("/user/home/$folder/trophy/db/trophy_local.db", copy, MAX_DATABASE)
            UserTrophies(user, games(copy))
        } catch (e: FtpException) {
            when {
                !e.final -> throw e // the console is gone: the vault's result
                e.missing -> null // no list for this user
                else -> UserTrophies(user, emptyList(), skipped = 1) // there, but refused or over the limit
            }
        } catch (e: IOException) {
            UserTrophies(user, emptyList(), skipped = 1) // no room for the copy on this device
        } catch (e: RuntimeException) {
            UserTrophies(user, emptyList(), skipped = 1) // a damaged copy (SQLiteException and the like)
        } finally {
            copy?.let(SQLiteDatabase::deleteDatabase) // the file and any -journal/-wal/-shm beside it
        }
    }

    private fun games(file: File): List<TrophyGame> =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            if (!db.hasTable("tbl_trophy_title")) throw SQLiteException("no trophy list")
            val trophies = HashMap<Int, MutableList<Trophy>>()
            var rows = 0
            // An OutOfMemoryError would take the app with it: past the limit the list counts as unread.
            fun Cursor.next() = moveToNext() && if (++rows > MAX_ROWS) throw SQLiteException("too many rows") else true
            // Without the trophies' own table the games are still shown, as in the PC app.
            if (db.hasTable("tbl_trophy_flag")) db.rawQuery("SELECT * FROM tbl_trophy_flag ORDER BY title_id, trophyid", null).use { c ->
                while (c.next()) {
                    val earned = c.int("unlocked") != 0
                    trophies.getOrPut(c.int("title_id")) { mutableListOf() } += Trophy(
                        id = c.int("trophyid"),
                        group = c.int("groupid"),
                        name = c.text("title"),
                        detail = c.text("description"),
                        grade = grade(c.int("grade")),
                        // Hidden until earned, where the list says so (visible = 0).
                        hidden = c.getColumnIndex("visible") >= 0 && c.int("visible") == 0,
                        earned = earned,
                        earnedAtMs = if (earned) epochMs(c.text("time_unlocked")) else null,
                    )
                }
            }
            val games = mutableListOf<TrophyGame>()
            db.rawQuery("SELECT * FROM tbl_trophy_title WHERE status = 0", null).use { c ->
                while (c.next()) {
                    games += TrophyGame(
                        npCommId = c.text("trophy_title_id"),
                        name = c.text("title"),
                        detail = c.text("description"),
                        progress = c.int("progress"),
                        grades = Grade.entries.associateWith { g ->
                            val column = g.name.lowercase()
                            GradeCount(earned = c.int("unlocked_${column}_num"), total = c.int("${column}_num"))
                        },
                        trophies = trophies[c.int("id")].orEmpty(),
                    )
                }
            }
            games.sortedWith(TrophyVault.byName())
        }

    companion object {
        private const val COPY = "trophies-"
        const val MAX_DATABASE = 64L * 1024 * 1024
        const val MAX_ROWS = 200_000 // games and trophies together, far above any real list

        /** 1 platinum, 2 gold, 3 silver, anything else bronze: the PC app's mapping (trophies_controller.cpp). */
        fun grade(value: Int): Grade = when (value) {
            1 -> Grade.PLATINUM
            2 -> Grade.GOLD
            3 -> Grade.SILVER
            else -> Grade.BRONZE
        }

        /** `time_unlocked` as ISO 8601 (with or without an offset; none is taken as UTC), else null. */
        fun epochMs(text: String): Long? {
            if (text.isBlank()) return null
            return runCatching { Instant.parse(text).toEpochMilli() }
                .recoverCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }
                .recoverCatching { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli() }
                .getOrNull()
        }

        // Only a real table is read: a view in a damaged or hostile file could take for ever.
        private fun SQLiteDatabase.hasTable(name: String): Boolean =
            rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ? COLLATE NOCASE", arrayOf(name)).use { it.moveToFirst() }

        // A column the console's version of the table does not have reads as 0 or "", as in the PC app.
        private fun Cursor.int(column: String): Int = getColumnIndex(column).let { if (it < 0 || isNull(it)) 0 else getInt(it) }

        private fun Cursor.text(column: String): String = getColumnIndex(column).let { if (it < 0 || isNull(it)) "" else getString(it) }
    }
}
