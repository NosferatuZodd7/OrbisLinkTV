// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.ConsoleFiles
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONException
import org.json.JSONObject

internal const val HOMEBREW = "/data/homebrew"
internal const val APPS = "/user/app"

/** What the system knows of each package installed; `external` in it, of those on the extended storage. */
private const val APPMETA = "/system_data/priv/appmeta"

/** Runs FTP work; a console that stopped answering is [StoreFailure.ConsoleLost], one that said no [refused]. */
internal fun <T> onConsole(refused: StoreFailure = StoreFailure.ConsoleWouldNotWrite, block: () -> T): T = try {
    block()
} catch (e: FtpException) {
    throw StoreException(if (e.final) refused else StoreFailure.ConsoleLost)
}

/** What [block] reads; null when the console refuses it. A console gone is thrown. */
internal fun <T> given(block: () -> T): T? = try {
    block()
} catch (e: FtpException) {
    if (e.final) null else throw e
}

/** What [block] reads; null when the console has no such folder. */
internal fun <T> ifThere(block: () -> T): T? = try {
    block()
} catch (e: FtpException) {
    if (e.missing) null else throw e
}

/** The entries of [dir]; null when the console has no such folder. */
internal fun ConsoleFiles.listOrNull(dir: String): List<FtpEntry>? = ifThere { list(dir) }

/**
 * What is on the console, as OrbisLink reads it: the catalogue's app folders (PS5) with the version in their
 * param.json, and the packages, with a version only for the title IDs in [offered] (one small read each). Null when it
 * does not let one of the lists be read, which is not nothing: every console has [APPS]. Blocking.
 */
fun readInstalled(files: ConsoleFiles, isPs5: Boolean, offered: Set<String>): Installed? = onConsole { given {
    fun titles(entries: List<FtpEntry>?) = entries.orEmpty().filter { it.isDirectory }.map { it.name }
    Installed(
        folders = if (!isPs5) emptyMap() else titles(files.listOrNull(HOMEBREW)).filter(::plainTitleId).associateWith(files::folderVersion),
        packages = titles(files.list(APPS)).map { it.uppercase() }.associateWith { id -> if (id in offered) files.packageVersion(id) else "" }
            .filterNot { (id, version) -> id in offered && version.isEmpty() && files.leftover(id) },
        cutUpdates = if (isPs5) files.cutUpdates() else emptySet(),
    )
} }

private val CUT_UPDATE = Regex("([A-Z0-9]{9})-moving-[1-9][0-9]{0,5}")

/** The title IDs of the app folders whose last update left files of the user's on their way, in [StoreWork.PREVIOUS] (`StoreWork.goLive`): the next install goes on with them. None when that cannot be read. */
internal fun ConsoleFiles.cutUpdates(): Set<String> = given { listAll(StoreWork.PREVIOUS) }.orEmpty().mapNotNullTo(HashSet()) { CUT_UPDATE.matchEntire(it.name)?.groupValues?.get(1) }

/** The version the console says of an app folder, or of a package; "" when it does not. */
internal fun ConsoleFiles.folderVersion(id: String) = small("$HOMEBREW/$id/sce_sys/param.json")?.let { param(it)?.text("contentVersion") }.orEmpty()
internal fun ConsoleFiles.packageVersion(id: String) = (small("$APPMETA/$id/param.sfo") ?: small("$APPMETA/external/$id/param.sfo"))?.let(::sfoVersion).orEmpty()

/**
 * Whether the folder of [id] in [APPS] is what a failed install left: empty, of a title the system does not know. Only
 * lists that were read say so, and a system that knows no title at all was not read: a server may show as empty what it cannot open.
 */
internal fun ConsoleFiles.leftover(id: String): Boolean {
    if (given { listAll("$APPS/$id") }?.isEmpty() != true) return false
    val known = given { listAll(APPMETA) + ifThere { listAll("$APPMETA/external") }.orEmpty() }.orEmpty().map { it.name } - "external"
    return known.isNotEmpty() && known.none { it.equals(id, ignoreCase = true) }
}

// A file it lacks is a version not known.
private fun ConsoleFiles.small(path: String): ByteArray? = given { fetch(path, maxBytes = 1 shl 20) }

internal fun param(bytes: ByteArray): JSONObject? = try {
    JSONObject(bytes.decodeToString().removePrefix("\uFEFF"))
} catch (_: JSONException) {
    null
} catch (_: StackOverflowError) { // hundreds of thousands of arrays, one in another
    null
}

/** The version a param.sfo gives: APP_VER (a patch raises it), or VERSION when that one is newer; "" when unreadable. */
internal fun sfoVersion(sfo: ByteArray): String {
    val values = runCatching { sfoTexts(sfo) }.getOrDefault(emptyMap())
    val app = values["APP_VER"].orEmpty()
    val master = values["VERSION"].orEmpty()
    return if (app.isEmpty() || compareLooseVersions(master, app) > 0) master else app
}

// "\0PSF", then the offsets of the key and value tables and the count; 16 bytes an entry from 0x14, little-endian.
private fun sfoTexts(sfo: ByteArray): Map<String, String> {
    val b = ByteBuffer.wrap(sfo).order(ByteOrder.LITTLE_ENDIAN)
    require(b.getInt(0) == 0x46535000)
    fun textAt(at: Int, max: Int): String {
        val end = (at until minOf(at + max, sfo.size)).firstOrNull { sfo[it] == 0.toByte() } ?: minOf(at + max, sfo.size)
        return sfo.decodeToString(at, end)
    }
    val keys = b.getInt(0x08)
    val data = b.getInt(0x0C)
    return (0 until b.getInt(0x10).coerceIn(0, 4096)).associate { i ->
        val entry = 0x14 + i * 16
        textAt(keys + (b.getShort(entry).toInt() and 0xFFFF), 256) to textAt(data + b.getInt(entry + 12), b.getInt(entry + 4))
    }
}
