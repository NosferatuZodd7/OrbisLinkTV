// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.updater.Downloader
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import org.json.JSONException
import org.json.JSONObject

/** One app of prosperostore.net's list (its `docs/api.md`): an app folder for the PS5. */
data class CatalogueApp(
    val titleId: String,
    val name: String,
    val kind: String,
    val author: String,
    val version: String,
    val contentVersion: String,
    val available: Boolean,
    /** Available, and an app folder in a ZIP: the only kind the Store puts on the console. */
    val installable: Boolean,
    val sizeBytes: Long,
    val iconUrl: String,
    /** As the catalogue counts them; -1 when it does not say. */
    val downloads: Long = -1,
    /** Another app of the catalogue has the same title ID, and a console holds only one of them. */
    val sharesId: Boolean = false,
)

/** What an app's own signed file adds: where its archive is and what it must hash to. */
data class CatalogueDetail(
    val description: String,
    val license: String,
    val sourceRepo: String,
    val artifactUrl: String,
    val sha256: String,
    /** The catalogue's safety line: whether the app leaves its sandbox. */
    val sandbox: String,
)

/**
 * prosperostore.net's signed catalogue, with OrbisLink's checks (`store/store_catalog.cpp`): the manifest's Ed25519
 * signature by either of its keys, never a sequence below the highest seen, and every file by the SHA-256 the manifest
 * gives it. The last good copy is kept in [dir] and passes the same checks before it is shown. Blocking.
 */
class Catalogue internal constructor(
    private val dir: File,
    private val web: Downloader,
    private val keys: List<ByteArray> = KEYS,
) {
    private var base = ""
    private var files: Map<String, String> = emptyMap()
    private val sequenceFile = File(dir, "catalogue-sequence")
    private val kept = File(dir, "catalogue")

    fun refresh(): StoreList<CatalogueApp> {
        var first: StoreException? = null
        for (address in BASES) {
            try {
                val sent = online(StoreFailure.CatalogueSilent) {
                    listOf("manifest.json", "manifest.sig", "index.json").map { web.bytes(address + it, MAX_LIST) }
                }
                val apps = accept(sent)
                base = address
                runCatching { kept.replaceWith(pack(listOf(address.toByteArray()) + sent)) }
                return StoreList(apps)
            } catch (e: StoreException) {
                first = first ?: e
            }
        }
        return try {
            val parts = unpack(kept.readBytes())
            val apps = accept(parts.drop(1))
            base = parts.first().decodeToString()
            StoreList(apps, offline = true, error = first, keptAt = kept.lastModified())
        } catch (_: IOException) {
            StoreList(emptyList(), error = first)
        } catch (_: StoreException) {
            StoreList(emptyList(), error = first)
        }
    }

    /** The app's own file, by the hash the accepted manifest gives it; kept, and read from there while it still matches. */
    fun detail(titleId: String): CatalogueDetail {
        val path = "apps/$titleId.json"
        val expected = files[path]?.takeIf { plainTitleId(titleId) } ?: throw StoreException(StoreFailure.CatalogueHash)
        val copy = File(dir, "apps/$titleId.json")
        val bytes = runCatching { copy.readBytes() }.getOrNull()?.takeIf { hexOf("SHA-256", it) == expected }
            ?: online(StoreFailure.CatalogueSilent) { web.bytes(base + path, MAX_LIST) }.also {
                if (hexOf("SHA-256", it) != expected) throw StoreException(StoreFailure.CatalogueHash)
                runCatching { copy.replaceWith(it) }
            }
        return readable {
            val root = JSONObject(bytes.decodeToString())
            CatalogueDetail(
                description = root.text("description"),
                license = root.text("license"),
                sourceRepo = root.text("source_repo"),
                artifactUrl = root.text("artifact_url"),
                sha256 = root.text("sha256").lowercase(),
                sandbox = root.optJSONObject("safety")?.text("sandbox") ?: root.text("sandbox"),
            )
        }
    }

    /** Nothing changes unless all of it checks out. [sent]: the manifest, its signature and the index. */
    private fun accept(sent: List<ByteArray>): List<CatalogueApp> {
        val (manifest, signature, index) = sent
        if (keys.none { Ed25519.verify(it, manifest, signature) }) throw StoreException(StoreFailure.CatalogueSignature)
        val (sequence, hashes) = readable {
            val root = JSONObject(manifest.decodeToString())
            val listed = root.getJSONObject("files")
            (root.get("sequence") as? Number ?: throw JSONException("sequence")).toLong() to
                listed.keys().asSequence().associateWith { listed.text(it).lowercase() }
        }
        // Never an older one: a replayed list could bring back a release that was taken down.
        val highest = runCatching { sequenceFile.readText().trim().toLong() }.getOrDefault(-1)
        if (sequence < highest) throw StoreException(StoreFailure.CatalogueOlder)
        if (hexOf("SHA-256", index) != hashes["index.json"]) throw StoreException(StoreFailure.CatalogueHash)
        val apps = readable {
            val root = JSONObject(index.decodeToString())
            // "shared": the apps whose title ID is not a PPSA one, and those that use another app's.
            // shortcut: the latter (their "id" is not their title ID) are left out, as on the PC; list them once a card can offer both.
            listOfNotNull(root.getJSONArray("apps"), root.optJSONArray("shared"))
                .flatMap { list -> (0 until list.length()).mapNotNull { list.optJSONObject(it) } }
                .filter { it.opt("id") !is String || it.text("id") == it.text("titleid") }
                .map(::readApp).filter { plainTitleId(it.titleId) && it.name.isNotEmpty() }
        }
        files = hashes
        if (sequence > highest) runCatching { sequenceFile.replaceWith("$sequence".toByteArray()) }
        return apps
    }

    private fun readApp(item: JSONObject): CatalogueApp {
        val available = item.text("status") == "available"
        return CatalogueApp(
            titleId = item.text("titleid"),
            name = item.text("name"),
            kind = item.text("kind"),
            author = item.text("author"),
            version = (item.opt("version") as? Number)?.toLong()?.toString() ?: item.text("version"),
            contentVersion = item.text("content_version"),
            available = available,
            installable = available && item.text("format") == "zip",
            sizeBytes = (item.opt("size") as? Number)?.toLong() ?: -1,
            iconUrl = item.text("icon_small"),
            downloads = (item.opt("downloads") as? Number)?.toLong() ?: -1,
            sharesId = (item.optJSONArray("conflicts_with")?.length() ?: 0) > 0,
        )
    }

    private fun <T> readable(block: () -> T): T = try {
        block()
    } catch (_: JSONException) {
        throw StoreException(StoreFailure.CatalogueUnreadable)
    }

    companion object {
        /** The second is where it was before, under the same keys: it redirects to the first. */
        internal val BASES = listOf("https://prosperostore.net/api/v1/", "https://homebrew.page/api/v1/")

        /** Public keys, as the catalogue's own `docs/api.md` gives them. */
        private val KEYS = listOf(
            "87391bf1698ecef101bf5e29dc8585ee5947d571e19470de7411c5d3b137b5cf",
            "509bcfab7edfb4e5ed23639488517c6ef2657c13b6b7f2bf699c8989d9b0dd7b",
        ).map { key -> key.chunked(2).map { it.toInt(16).toByte() }.toByteArray() }
        private const val MAX_LIST = 8 shl 20

        // One file, so the four parts are always of the same list.
        private fun pack(parts: List<ByteArray>): ByteArray = ByteArrayOutputStream().also { bytes ->
            DataOutputStream(bytes).run { parts.forEach { writeInt(it.size); write(it) } }
        }.toByteArray()

        private fun unpack(bytes: ByteArray): List<ByteArray> = DataInputStream(bytes.inputStream()).run {
            List(4) {
                val size = readInt()
                if (size !in 0..available()) throw IOException("cut short")
                ByteArray(size).also(::readFully)
            }
        }

        private val CONTENT_VERSION = Regex("(\\d{2})\\.(\\d{3})\\.(\\d{3})")

        /** "NN.NNN.NNN" against another; null when either is not one. */
        fun compareContentVersions(a: String, b: String): Int? {
            if (!CONTENT_VERSION.matches(a) || !CONTENT_VERSION.matches(b)) return null
            return a.compareTo(b) // fixed width: the order of the text is the order of the numbers
        }
    }
}
