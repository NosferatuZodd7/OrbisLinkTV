package io.github.nosferatuzodd7.orbislinktv.updater

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class ReleaseAsset(val name: String, val url: String, val size: Long)

data class Release(
    val tag: String,
    val draft: Boolean,
    val prerelease: Boolean,
    val assets: List<ReleaseAsset>,
) {
    val version: ReleaseVersion? get() = ReleaseVersion.parse(tag)
}

/** A release newer than the installed app that carries everything ADR-0003 §6 publishes. */
data class UpdateOffer(
    val version: ReleaseVersion,
    val versionCode: Int,
    val apk: ReleaseAsset,
    val sha256: ReleaseAsset,
    val manifest: ReleaseAsset,
)

/** Reads `GET /repos/{repo}/releases` and picks the update for a channel. */
object ReleaseFeed {
    const val MANIFEST_NAME = "update-manifest.json"

    fun url(repository: String): String = "https://api.github.com/repos/$repository/releases?per_page=20"

    /** @throws UpdateException with [Failure.FEED_UNREADABLE] when the body is not the releases array. */
    fun parse(json: String): List<Release> = try {
        val array = JSONArray(json)
        (0 until array.length()).map { i -> release(array.getJSONObject(i)) }
    } catch (e: JSONException) {
        throw UpdateException(Failure.FEED_UNREADABLE, e.message ?: "not a releases array")
    }

    private fun release(o: JSONObject): Release {
        val assets = o.optJSONArray("assets") ?: JSONArray()
        return Release(
            tag = o.getString("tag_name"),
            draft = o.optBoolean("draft", false),
            prerelease = o.optBoolean("prerelease", false),
            assets = (0 until assets.length()).map { i ->
                val a = assets.getJSONObject(i)
                ReleaseAsset(a.getString("name"), a.getString("browser_download_url"), a.getLong("size"))
            },
        )
    }

    /**
     * The newest release of [channel] whose version code is above [installedVersionCode] and that has exactly one
     * APK, its `<apk>.sha256` and the manifest. Drafts never count; Stable ignores prereleases and `-dev.N` tags.
     * Never a downgrade.
     */
    fun pick(releases: List<Release>, channel: Channel, installedVersionCode: Long): UpdateOffer? =
        releases.asSequence()
            .filter { !it.draft }
            .filter { channel == Channel.BETA || (!it.prerelease && it.version?.isStable == true) }
            .mapNotNull(::offerOf)
            .filter { it.versionCode > installedVersionCode }
            .maxByOrNull { it.version }

    private fun offerOf(release: Release): UpdateOffer? {
        val version = release.version ?: return null
        val code = version.versionCode ?: return null
        val apk = release.assets.filter { it.name.endsWith(".apk", ignoreCase = true) }.singleOrNull() ?: return null
        val sha = release.assets.firstOrNull { it.name == apk.name + ".sha256" } ?: return null
        val manifest = release.assets.firstOrNull { it.name == MANIFEST_NAME } ?: return null
        return UpdateOffer(version, code, apk, sha, manifest)
    }
}
