// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.novasetup

import io.github.nosferatuzodd7.orbislinktv.nova.NovaVersion
import io.github.nosferatuzodd7.orbislinktv.novaOffered
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetupFailure.AppTooOld
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetupFailure.BadRelease
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetupFailure.HashMismatch
import io.github.nosferatuzodd7.orbislinktv.store.hexOf
import io.github.nosferatuzodd7.orbislinktv.store.replaceWith
import io.github.nosferatuzodd7.orbislinktv.store.text
import io.github.nosferatuzodd7.orbislinktv.updater.Downloader
import io.github.nosferatuzodd7.orbislinktv.updater.Failure
import io.github.nosferatuzodd7.orbislinktv.updater.UpdateException
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/** NOVA-HEN publishes one file for each. */
enum class NovaConsole(internal val key: String) { Ps4("ps4"), Ps5("ps5") }

/** One NOVA-HEN release's file for one type of console: what the user is asked about, by its [tag]. */
data class NovaOffer(val console: NovaConsole, val tag: String, val sha256: String, val size: Int, internal val url: String) {
    val page get() = "${NovaReleases.REPOSITORY}/releases/tag/$tag"
}

/** A file ready to be sent. [kept]: the one this TV had, not one downloaded now. */
class NovaElf(val tag: String, val bytes: ByteArray, val kept: Boolean)

/**
 * NOVA-HEN's own releases, in test builds only, with OrbisLink's rules (`nova_release.cpp`): the newest pre-release that
 * has a manifest and this console's file, over HTTPS and only at that repository; the user agrees to each version before
 * it is downloaded; its size and SHA-256 must be the manifest's (and GitHub's digest, when it gives one); the hash of each
 * version is kept from that yes on, and the same version with another one is refused. The last good file stays on this
 * TV, verified again before every use. Blocking.
 */
class NovaReleases(private val dir: File, private val web: Downloader = Downloader(), private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private val looked = ConcurrentHashMap<NovaConsole, Pair<Long, String?>>()

    // {"agreed": ["v0.1.0-dev.3"], "pins": {"ps5": {"v0.1.0-dev.3": "<sha256>"}}, "kept": {"ps5": "v0.1.0-dev.3"}}: nothing secret.
    private val memory = File(dir, "nova-releases.json")

    /** The newest release for [console], all but its file checked. */
    fun find(console: NovaConsole): NovaOffer {
        check(novaOffered()) { "NOVA is for test builds" }
        val list = try {
            json(web.text(API, limit = 4 shl 20)) as? JSONArray ?: fail(NovaSetupFailure.Download)
        } catch (e: UpdateException) {
            fail(
                when {
                    e.status == 403 || e.status == 429 -> NovaSetupFailure.RateLimited
                    e.status == 404 -> NovaSetupFailure.NotPublished
                    e.failure == Failure.NETWORK && e.status == 0 -> NovaSetupFailure.Unreachable
                    else -> NovaSetupFailure.Download
                },
            )
        } catch (_: IOException) {
            fail(NovaSetupFailure.Unreachable)
        }
        val file = "nova-hen-${console.key}.elf"
        val (release, _) = (0 until list.length()).mapNotNull(list::optJSONObject)
            .filter { it.opt("draft") != true && it.opt("prerelease") == true && asset(it, MANIFEST) != null && asset(it, file) != null }
            .mapNotNull { one -> version(one.text("tag_name"))?.takeIf { it.dev != null }?.let { one to it } }
            .maxByOrNull { it.second } ?: fail(NovaSetupFailure.NotPublished)
        val tag = release.text("tag_name")
        val manifestUrl = address(release, MANIFEST)
        val url = address(release, file)
        val manifest = try {
            web.text(manifestUrl, limit = 64 shl 10)
        } catch (e: UpdateException) {
            fail(if (e.failure == Failure.TOO_LARGE) BadRelease else NovaSetupFailure.Download)
        } catch (_: IOException) {
            fail(NovaSetupFailure.Download)
        }
        val (sha256, size) = described(json(manifest) as? JSONObject ?: fail(BadRelease), tag, console, file)
        val asset = asset(release, file)!!
        if (asset.has("digest") && !asset.isNull("digest") && asset.text("digest") != "sha256:$sha256") fail(HashMismatch)
        return NovaOffer(console, tag, sha256, size, url).also(::refuseChanged)
    }

    /** The newest release's tag, to say that there is one: GitHub is asked once an hour at most unless [again]; null while not known. */
    fun newestTag(console: NovaConsole, again: Boolean = false): String? {
        val last = looked[console]
        if (last != null && !again && now() - last.first < 3_600_000) return last.second
        looked[console] = now() to last?.second
        val tag = try {
            find(console).tag
        } catch (_: NovaSetupException) {
            last?.second
        }
        looked[console] = now() to tag
        return tag
    }

    /** The user said yes to this very version, having seen where it comes from: to this file of it, not to one put in its place later. */
    fun agree(offer: NovaOffer) = remember { all ->
        val agreed = all.optJSONArray("agreed") ?: JSONArray()
        if (offer.tag !in agreed.texts()) all.put("agreed", agreed.put(offer.tag))
        if (all.of("pins").of(offer.console.key).text(offer.tag).isEmpty()) all.pin(offer)
    }

    /** The newest release's file, verified and kept. [check] throws to stop the download; nothing is kept then. */
    fun newest(console: NovaConsole, check: () -> Unit = {}): NovaElf {
        val offer = find(console)
        check()
        if (offer.tag !in all().optJSONArray("agreed").texts()) throw NovaSetupException(NovaSetupFailure.NotAgreed, offer)
        val bytes = download(offer, check)
        if (bytes.size != offer.size || hexOf("SHA-256", bytes) != offer.sha256) fail(HashMismatch)
        if (!isElf(bytes)) fail(BadRelease)
        val file = kept(console, offer.sha256)
        val stays = try {
            file.replaceWith(bytes)
            true
        } catch (_: IOException) {
            false // no room: it is sent all the same, and the next Reconnect needs another download
        }
        remember { all ->
            all.pin(offer)
            if (stays) all.put("kept", all.of("kept").put(console.key, offer.tag))
        }
        if (stays) dir.listFiles { one -> one.name.startsWith("nova-hen-${console.key}-") && one != file }?.forEach(File::delete)
        return NovaElf(offer.tag, bytes, kept = false)
    }

    /** The version of the file this TV keeps for [console]; null for none. */
    fun keptTag(console: NovaConsole): String? = try {
        keptNote(console)?.first
    } catch (_: NovaSetupException) {
        null
    }

    /** That file, verified again against the hash kept when it was downloaded; one that fails is forgotten. */
    fun kept(console: NovaConsole): NovaElf {
        check(novaOffered()) { "NOVA is for test builds" }
        val (tag, sha256) = keptNote(console) ?: fail(NovaSetupFailure.NoKeptFile)
        val file = kept(console, sha256)
        val bytes = try {
            if (file.length() > MAX_ELF) null else file.readBytes()
        } catch (_: IOException) {
            null
        }
        if (bytes == null || !isElf(bytes) || hexOf("SHA-256", bytes) != sha256) {
            remember { it.of("kept").remove(console.key) }
            file.delete()
            fail(NovaSetupFailure.NoKeptFile)
        }
        return NovaElf(tag, bytes, kept = true)
    }

    private fun keptNote(console: NovaConsole): Pair<String, String>? {
        val all = all()
        val tag = all.of("kept").text(console.key)
        val sha256 = all.of("pins").of(console.key).text(tag)
        return if (version(tag) != null && SHA256.matches(sha256)) tag to sha256 else null
    }

    private fun kept(console: NovaConsole, sha256: String) = File(dir, "nova-hen-${console.key}-$sha256.elf")

    private fun download(offer: NovaOffer, check: () -> Unit): ByteArray = try {
        web.body(offer.url).use { body ->
            val out = ByteArrayOutputStream(offer.size)
            val buffer = ByteArray(64 * 1024)
            while (true) {
                check()
                val n = body.input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > offer.size) fail(HashMismatch)
            }
            out.toByteArray()
        }
    } catch (_: UpdateException) {
        fail(NovaSetupFailure.Download)
    } catch (_: IOException) {
        fail(NovaSetupFailure.Download)
    }

    private fun refuseChanged(offer: NovaOffer) {
        val pin = all().of("pins").of(offer.console.key).text(offer.tag)
        if (pin.isNotEmpty() && pin != offer.sha256) fail(NovaSetupFailure.ReleaseChanged)
    }

    private fun all(): JSONObject {
        if (!memory.exists()) return JSONObject()
        // Unreadable is not the same as empty: forgetting the hashes would let a changed file through.
        return try {
            json(memory.readText()) as? JSONObject
        } catch (_: IOException) {
            null
        } ?: fail(NovaSetupFailure.NotKept)
    }

    private fun remember(change: (JSONObject) -> Unit) = synchronized(LOCK) {
        try {
            memory.replaceWith(all().also(change).toString().toByteArray())
        } catch (_: IOException) {
            fail(NovaSetupFailure.NotKept)
        }
    }

    internal companion object {
        const val REPOSITORY = "https://github.com/NosferatuZodd7/NOVA-HEN"
        const val API = "https://api.github.com/repos/NosferatuZodd7/NOVA-HEN/releases?per_page=20"
        const val MANIFEST = "nova-hen-manifest.json"
        private const val MAX_ELF = 64 shl 20
        private val SHA256 = Regex("[0-9a-f]{64}")
        private val PROTOCOL = Regex("([0-9]{1,4})\\.[0-9]{1,4}")
        private val LOCK = Any() // two consoles at once share the memory

        private fun fail(failure: NovaSetupFailure): Nothing = throw NovaSetupException(failure)

        /** "v0.1.0-dev.3", to the letter. */
        fun version(tag: String): NovaVersion? = if (tag.startsWith("v")) NovaVersion.parse(tag.substring(1)) else null

        private fun json(text: String): Any? = try {
            JSONTokener(text).nextValue()
        } catch (_: JSONException) {
            null
        } catch (_: StackOverflowError) {
            null
        }

        private fun JSONObject.of(key: String) = optJSONObject(key) ?: JSONObject()
        private fun JSONObject.pin(offer: NovaOffer) = put("pins", of("pins").put(offer.console.key, of("pins").of(offer.console.key).put(offer.tag, offer.sha256)))
        private fun JSONArray?.texts(): List<String> = this?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        private fun isElf(bytes: ByteArray) = bytes.size >= 4 && bytes[0].toInt() == 0x7f && bytes.decodeToString(1, 4) == "ELF"

        private fun asset(release: JSONObject, name: String): JSONObject? =
            release.optJSONArray("assets")?.let { a -> (0 until a.length()).mapNotNull(a::optJSONObject).firstOrNull { it.text("name") == name } }

        /** An asset's address, only when it is exactly that release's own. */
        private fun address(release: JSONObject, name: String): String =
            asset(release, name)!!.text("browser_download_url").also { if (it != "$REPOSITORY/releases/download/${release.text("tag_name")}/$name") fail(BadRelease) }

        /** What the [manifest] says [file] must be: its SHA-256 and its size. */
        private fun described(manifest: JSONObject, tag: String, console: NovaConsole, file: String): Pair<String, Int> {
            val schema = manifest.opt("schema")
            if (schema !is Int && schema !is Long) fail(BadRelease)
            if (schema != 1) fail(AppTooOld)
            if (manifest.text("name") != "nova-hen" || manifest.text("tag") != tag || !tag.startsWith("v${manifest.text("version")}-dev.")) fail(BadRelease)
            // The same major is spoken here, whatever the minor (PROTOCOL.md §9).
            val major = PROTOCOL.matchEntire(manifest.of("nova_sdk").text("protocol"))?.groupValues?.get(1)?.toInt() ?: fail(BadRelease)
            if (major != 1) fail(if (major > 1) AppTooOld else NovaSetupFailure.NovaTooOld)
            val entry = manifest.of("files").of(console.key)
            val size = entry.opt("size") as? Int ?: 0
            if (entry.text("name") != file || !SHA256.matches(entry.text("sha256")) || size !in 4..MAX_ELF) fail(BadRelease)
            return entry.text("sha256") to size
        }
    }
}
