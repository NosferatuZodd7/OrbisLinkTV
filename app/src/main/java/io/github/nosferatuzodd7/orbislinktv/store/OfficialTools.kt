// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import androidx.annotation.StringRes
import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadPaths
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.updater.Downloader
import io.github.nosferatuzodd7.orbislinktv.updater.UpdateException
import java.io.File
import java.io.IOException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/**
 * A PS5 tool fetched only from its author's own GitHub releases. [licence] "" when the project gives none. [firmware]: the
 * sentence on which firmware one with a kstuff in it is for; null: it has none, or that is not known. [file]: how its
 * file's name begins, in a release with several. [renamed]: put on the console as "<label>_<tag>", as the PC app does,
 * because "kstuff.elf" is what several different ones are called. [picture]: its PNG in that repository, "" for none
 * (the kstuff-ngs have an SVG, which Android does not read). [firmwareSaysAll]: that sentence also says what it can run with.
 */
enum class OfficialTool(
    val label: String,
    val repository: String,
    val licence: String,
    @param:StringRes val firmware: Int? = null,
    internal val file: String = "",
    internal val endings: List<String> = listOf(".elf"),
    internal val renamed: Boolean = false,
    internal val picture: String = "",
    val firmwareSaysAll: Boolean = false,
) {
    TitanCore("TITAN-CORE", "devchmod/TITAN-CORE", "GPL-3.0", R.string.hbstore_tool_titan_firmware, picture = "ps5/icon0.png"),
    KstuffLite("kstuff-lite", "EchoStretch/kstuff-lite", "", R.string.hbstore_tool_kstuff_firmware, file = "kstuff.elf", renamed = true),

    // One release, with a file for each range of firmware.
    KstuffNg("kstuff-ng", "EchoStretch/kstuff-ng", "GPL-3.0", R.string.hbstore_tool_ng_firmware, file = "kstuff.elf", renamed = true),
    Kstuff14("kstuff-14xx", "EchoStretch/kstuff-ng", "GPL-3.0", R.string.hbstore_tool_14xx_firmware, file = "kstuff-14xx.elf", renamed = true, firmwareSaysAll = true),
    KstuffNgP2k("kstuff-ng-p2k", "Pharaoh2k/kstuff-ng-p2k", "GPL-3.0", R.string.hbstore_tool_p2k_firmware, file = "kstuff-ng-p2k-"),

    // The release has the PS4's file too.
    NexHen(
        "nexHEN", "ItsJokerZz/nexHEN", "GPL-3.0-or-later", R.string.hbstore_tool_nexhen_firmware, file = "nexHEN-PS5.elf", renamed = true,
        picture = "source/bootstrapper/assets/images/icons/logo.png", firmwareSaysAll = true,
    ),

    // Its releases may carry a .bin instead: not seen from here, to be confirmed on a real release.
    EtaHen("etaHEN", "etaHEN/etaHEN", "GPL-3.0", endings = listOf(".elf", ".bin")),
}

/** One release of a tool, with the SHA-256 its file must have: what the user is asked about, by its [tag]. [fileName]: its name on the console. */
data class ToolOffer(val tool: OfficialTool, val tag: String, val fileName: String, val url: String, val sha256: String, val published: String) {
    val page get() = "https://github.com/${tool.repository}/releases/tag/$tag"
}

/**
 * The official tools, in test builds only ([enabled]), with OrbisLink's rules (`payloads/payload_catalog.cpp`): the
 * file from the project's own release, its SHA-256 from the release's checksums file or else GitHub's digest, never
 * without one; the hash of each verified version is kept, and the same version with another hash is refused; the user
 * agrees to each version before it is downloaded. Nothing here runs a file or sets it to start. Blocking.
 */
class OfficialTools internal constructor(
    dir: File,
    private val web: Downloader = Downloader(),
    private val enabled: Boolean = BuildConfig.STORE_OFFICIAL_TOOLS,
    private val pictures: Downloader = web,
) {
    constructor(dir: File) : this(dir, Downloader(), pictures = Downloader(allowedHosts = setOf("raw.githubusercontent.com")))

    // {"TITAN-CORE": {"pins": {"v1.0": "<sha256>"}, "agreed": ["v1.0"]}}: nothing secret.
    private val memory = File(dir, "official-tools.json")
    private val pictureFolder = File(dir, "tool-pictures")

    /** None in a stable build, and none for a PS4: they are PS5 tools. */
    fun offered(console: Console): List<OfficialTool> = if (enabled && console.isPs5) OfficialTool.entries else emptyList()

    fun find(tool: OfficialTool): ToolOffer {
        check(enabled) { "official tools are for test builds" }
        val api = "https://api.github.com/repos/${tool.repository}/releases"
        val release = online(StoreFailure.ToolSilent) {
            releaseIn(
                try {
                    web.text("$api/latest")
                } catch (e: UpdateException) {
                    if (e.status != 404) throw e
                    web.text("$api?per_page=1") // only pre-releases so far
                },
            )
        }
        val sums = checksumsUrl(tool, release)?.let { online(StoreFailure.ToolSilent) { web.text(it, limit = 1 shl 20) } }
        return offerIn(tool, release, sums).also(::refuseChanged)
    }

    fun agreed(offer: ToolOffer): Boolean = remembered(offer.tool).optJSONArray("agreed")?.let { a -> (0 until a.length()).any { a.optString(it) == offer.tag } } == true

    /** The user said yes to this very version, having seen where it comes from. */
    fun agree(offer: ToolOffer) {
        if (!agreed(offer)) remember(offer.tool) { it.put("agreed", (it.optJSONArray("agreed") ?: JSONArray()).put(offer.tag)) }
    }

    /** The tool's file, verified; its hash is kept for this version from the first time on. */
    fun download(offer: ToolOffer): ByteArray {
        check(enabled && agreed(offer)) { "not agreed to ${offer.tag}" }
        refuseChanged(offer)
        val bytes = online(StoreFailure.ToolSilent) { web.bytes(offer.url, MAX_TOOL) }
        if (hexOf("SHA-256", bytes) != offer.sha256) throw StoreException(StoreFailure.ToolHash)
        val pins = pins(offer.tool)
        if (!pins.has(offer.tag)) remember(offer.tool) { it.put("pins", pins.put(offer.tag, offer.sha256)) }
        return bytes
    }

    /**
     * The picture of [tool], a PNG in its author's repository, kept on this TV once [decode] could read it; null when it has
     * none or it did not come: it is only a picture.
     * shortcut: a good one is never asked for again, so an author's new one shows only after the app's data is cleared.
     */
    fun <T : Any> picture(tool: OfficialTool, decode: (ByteArray) -> T?): T? {
        if (!enabled || tool.picture.isEmpty()) return null
        val kept = File(pictureFolder, "${tool.label}.png")
        runCatching { decode(kept.readBytes()) }.getOrNull()?.let { return it }
        return runCatching {
            val png = pictures.bytes("https://raw.githubusercontent.com/${tool.repository}/HEAD/${tool.picture}", MAX_PICTURE)
            if (!png.copyOf(PNG.size).contentEquals(PNG)) return null
            decode(png)?.also { runCatching { pictureFolder.mkdirs(); kept.replaceWith(png) } }
        }.getOrNull()
    }

    private fun refuseChanged(offer: ToolOffer) {
        val pins = pins(offer.tool)
        if (pins.keys().asSequence().any { version(it) == version(offer.tag) && pins.text(it) != offer.sha256 }) throw StoreException(StoreFailure.ToolChanged)
    }

    private fun pins(tool: OfficialTool) = remembered(tool).optJSONObject("pins") ?: JSONObject()

    private fun all(): JSONObject {
        if (!memory.exists()) return JSONObject()
        // Unreadable is not the same as empty: forgetting the hashes would let a changed file through.
        return try {
            JSONObject(memory.readText())
        } catch (_: JSONException) {
            throw StoreException(StoreFailure.ToolChanged)
        }
    }

    private fun remembered(tool: OfficialTool) = all().optJSONObject(tool.label) ?: JSONObject()

    private fun remember(tool: OfficialTool, change: (JSONObject) -> Unit) {
        val all = all()
        all.put(tool.label, (all.optJSONObject(tool.label) ?: JSONObject()).also(change))
        try {
            memory.replaceWith(all.toString().toByteArray())
        } catch (_: IOException) {
            throw StoreException(StoreFailure.ToolNotKept)
        }
    }

    companion object {
        private const val MAX_TOOL = 16 shl 20
        private const val MAX_PICTURE = 512 shl 10
        private val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

        /**
         * The payload folder Payloads reads: etaHEN's own only when etaHEN answered and nothing points to OnionHEN
         * ([Unlock.Hen.maybeOnionhen]), else the autoloader's, which belongs to no jailbreak and is listed under each;
         * never its autoload.txt or a boot marker. Null, nothing to be written: etaHEN's folder is there and nobody knows
         * whether etaHEN runs.
         */
        fun folder(unlock: Unlock.Hen): String? = when {
            unlock.etahenLeft -> null
            unlock.name == "etaHEN" && !unlock.maybeOnionhen -> "/data/etaHEN/payloads"
            else -> "/data/ps5_autoloader"
        }

        private fun releaseIn(json: String): JSONObject = try {
            when (val root = JSONTokener(json).nextValue()) {
                is JSONArray -> root.optJSONObject(0)
                is JSONObject -> root
                else -> null
            }
        } catch (_: JSONException) {
            null
        } ?: throw StoreException(StoreFailure.ToolNoHash)

        private fun assets(release: JSONObject): List<JSONObject> =
            release.optJSONArray("assets")?.let { a -> (0 until a.length()).mapNotNull(a::optJSONObject) }.orEmpty()

        private fun checksums(release: JSONObject) = assets(release).firstOrNull { it.text("name").lowercase() in setOf("sha256sums", "sha256sums.txt") }

        private fun checksumsUrl(tool: OfficialTool, release: JSONObject): String? = checksums(release)?.let { address(tool, release, it) }

        /** The asset's address, only when it is exactly the project's own release's: `<repository>/releases/download/<tag>/<name>`. */
        private fun address(tool: OfficialTool, release: JSONObject, asset: JSONObject): String {
            val tag = release.text("tag_name")
            val name = asset.text("name")
            val url = asset.text("browser_download_url")
            val base = "https://github.com/${tool.repository}/releases/download/"
            val plain = listOf(tag, name).all { part -> PayloadPaths.safeName(part) && part.none { it in "%?#" } }
            if (!plain || !url.startsWith(base, ignoreCase = true) || url.substring(base.length) != "$tag/$name") throw StoreException(StoreFailure.ToolNoHash)
            return url
        }

        internal fun offerIn(tool: OfficialTool, release: JSONObject, sums: String?): ToolOffer {
            val files = assets(release).filter { it.text("name").startsWith(tool.file, ignoreCase = true) && !it.text("name").contains("debug", ignoreCase = true) }
            val file = tool.endings.firstNotNullOfOrNull { end -> files.firstOrNull { it.text("name").endsWith(end, ignoreCase = true) } }
                ?: throw StoreException(StoreFailure.ToolNoFile)
            val url = address(tool, release, file)
            val name = file.text("name")
            // A release with a checksums file is checked against it, never against GitHub's digest instead.
            val sha256 = if (checksums(release) != null) {
                sums.orEmpty().lines().map { it.trim().split(Regex("\\s+"), limit = 2) }.lastOrNull { it.size == 2 && it[1].removePrefix("*") == name }?.first()
            } else {
                file.text("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
            }?.lowercase()
            if (sha256 == null || !Regex("[0-9a-f]{64}").matches(sha256)) throw StoreException(StoreFailure.ToolNoHash)
            val tag = release.text("tag_name")
            return ToolOffer(tool, tag, if (tool.renamed) "${tool.label}_$tag.${name.substringAfterLast('.')}" else name, url, sha256, release.text("published_at").take(10))
        }

        /** "v1.0", "V1.0" and "1.0" are one version. */
        private fun version(tag: String) = tag.trim().lowercase().removePrefix("v")
    }
}
