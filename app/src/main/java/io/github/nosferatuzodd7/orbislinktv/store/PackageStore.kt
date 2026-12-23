// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import io.github.nosferatuzodd7.orbislinktv.updater.Downloader
import java.io.File
import java.net.URI
import org.json.JSONException
import org.json.JSONObject

/** One row of PKG-Zone's `homebrews` table: a package. The names are OrbisLink's (`store/hb_store.h`). */
data class PackageApp(
    val titleId: String,
    val name: String,
    val description: String,
    val author: String,
    val version: String,
    val sizeText: String,
    val type: String,
    val firmware: String,
    val md5: String,
    val packageUrl: String,
    val iconUrl: String,
    val ps5Version: String,
    val ps5Firmware: String,
    val ps5SizeText: String,
) {
    val forPs5 get() = firmware.contains("ps5", ignoreCase = true) || ps5Firmware.isNotEmpty() || titleId.startsWith("PPSA")

    /** "ps5_supported" alone, or a PS5 title: made for the PS5 only. */
    val forPs4 get() = !titleId.startsWith("PPSA") && firmware.trim().lowercase() != "ps5_supported"

    /** The store hands out one package per title: it is the PS5's only when its PS5 version (and size) is this one. */
    val isPs5Package
        get() = forPs5 && (ps5Version.isEmpty() || compareLooseVersions(ps5Version, version) == 0 && (ps5SizeText.isEmpty() || ps5SizeText == sizeText))

    val kind: String
        get() {
            val t = type.trim().lowercase()
            return when {
                "emulator" in t -> "emulator"
                "game" in t -> "game"
                t == "utility" || t == "dev menu" || t == "tool" -> "tool"
                t == "homebrew" || t.isEmpty() -> "app"
                else -> t
            }
        }
}

/**
 * PKG-Zone's list, with OrbisLink's checks (`store/hb_store.cpp`): a SQLite file fetched again only when the MD5 the
 * store gives for it is not the kept copy's, and refused when it does not match; when the store gives none, read without
 * it. Blocking.
 */
class PackageStore internal constructor(
    dir: File,
    private val web: Downloader,
    private val readTable: (File) -> List<Map<String, String>> = ::readHomebrews,
) {
    private val kept = File(dir, "store.db")

    fun refresh(): StoreList<PackageApp> {
        val error = try {
            update()
            null
        } catch (e: StoreException) {
            e
        }
        if (!kept.exists()) return StoreList(emptyList(), error = error)
        return try {
            StoreList(packagesIn(readTable(kept)), offline = error != null, error = error, keptAt = kept.lastModified())
        } catch (e: StoreException) {
            StoreList(emptyList(), error = error ?: e)
        }
    }

    private fun update() {
        // As the PC: without that answer the list is read all the same, unchecked.
        val hash = runCatching { hashIn(web.text("$BASE/api.php?db_check_hash=true", limit = 64 shl 10)) }.getOrNull()
        if (hash != null && runCatching { hexOf("MD5", kept.readBytes()) }.getOrNull() == hash) return
        val list = online(StoreFailure.PackagesSilent) { web.bytes("$BASE/store.db", MAX_LIST) }
        if (hash != null && hexOf("MD5", list) != hash) throw StoreException(StoreFailure.PackagesHash)
        if (!list.decodeToString(0, minOf(16, list.size)).startsWith("SQLite format 3\u0000")) throw StoreException(StoreFailure.PackagesUnreadable)
        online(StoreFailure.PackagesUnreadable) { kept.replaceWith(list) }
    }

    companion object {
        private const val HOST = "api.pkg-zone.com"
        internal const val BASE = "https://$HOST"
        private const val MAX_LIST = 32 shl 20

        internal fun hashIn(body: String): String? = try {
            JSONObject(body).text("hash").trim().lowercase().takeIf { Regex("[0-9a-f]{32}").matches(it) }
        } catch (_: JSONException) {
            null
        }

        /**
         * The list's links are plain http; the same address answers over https with the same file, so that is the one
         * used. Any other http address stays as it is, and is refused when it comes to downloading it.
         */
        internal fun secure(url: String): String {
            val uri = runCatching { URI(url) }.getOrNull() ?: return url
            if (!uri.scheme.equals("http", ignoreCase = true) || !uri.authority.equals(HOST, ignoreCase = true)) return url
            return "https" + url.substring(4)
        }

        /** Rows as OrbisLink's `hb_store_db.cpp` reads them; column names in lower case (the PC matches them without case). */
        internal fun packagesIn(rows: List<Map<String, String>>): List<PackageApp> {
            if (rows.isNotEmpty() && ("id" !in rows[0] || "package" !in rows[0])) throw StoreException(StoreFailure.PackagesUnreadable)
            return rows.mapNotNull { row ->
                fun text(column: String) = row[column]?.trim().orEmpty()
                val id = text("id").uppercase()
                if (!Regex("[A-Z0-9]{9}").matches(id) || text("package").isEmpty()) return@mapNotNull null
                PackageApp(
                    titleId = id,
                    name = text("name").ifEmpty { id },
                    description = listOf("desc", "desc_1", "desc_2").map(::text).filter { it.isNotEmpty() }.joinToString("\n"),
                    author = text("author"),
                    version = text("version"),
                    sizeText = text("size"),
                    type = text("apptype"),
                    firmware = text("pv"),
                    md5 = text("md5").lowercase(),
                    packageUrl = secure(text("package")),
                    iconUrl = secure(text("image").ifEmpty { text("main_icon_path") }),
                    ps5Version = text("ps5_version"),
                    ps5Firmware = text("ps5_pv"),
                    ps5SizeText = text("ps5_size"),
                )
            }.distinctBy { it.titleId }
        }
    }
}

/** Only the read itself: what a row means is [PackageStore.packagesIn]'s, tested without Android's SQLite. */
private fun readHomebrews(file: File): List<Map<String, String>> = try {
    // The handler does nothing: Android's own deletes a file it finds damaged, and this one is the kept copy.
    SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS) {}.use { db ->
        db.rawQuery("SELECT * FROM homebrews", null).use { rows ->
            val columns = rows.columnNames.map { it.lowercase() }
            buildList { while (rows.moveToNext()) add(columns.indices.associate { columns[it] to rows.getString(it).orEmpty() }) }
        }
    }
} catch (_: SQLiteException) {
    throw StoreException(StoreFailure.PackagesUnreadable)
}

/** The numbers of a version, in order, up to the first character that is neither a digit nor a dot: "2.3.2b" is 2, 3, 2. */
private fun numbersOf(version: String): List<Long> {
    val start = version.indexOfFirst { it in '0'..'9' }
    if (start < 0 || version.take(start).any { it != '.' }) return emptyList()
    return version.takeWhile { it in '0'..'9' || it == '.' }.split('.').filter { it.isNotEmpty() }.map { it.take(9).toLong() }
}

/** Below, equal or above zero as [a] is older, the same or newer; 0 too when either has no numbers. */
fun compareLooseVersions(a: String, b: String): Int {
    val x = numbersOf(a)
    val y = numbersOf(b)
    if (x.isEmpty() || y.isEmpty()) return 0
    return (0 until maxOf(x.size, y.size)).firstNotNullOfOrNull { i ->
        x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 }).takeIf { it != 0 }
    } ?: 0
}
