package io.github.nosferatuzodd7.orbislinktv.updater

import org.json.JSONException
import org.json.JSONObject

/**
 * `update-manifest.json`, written by the release workflow next to the APK (format in `docs/release-process.md`).
 * Every field is required: a manifest that misses one is refused, never filled in.
 */
data class UpdateManifest(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val apkName: String,
    val apkSize: Long,
    val apkSha256: String,
    val signingCertSha256: Set<String>,
) {
    companion object {
        const val SCHEMA = 1

        /** @throws UpdateException with [Failure.MANIFEST_UNREADABLE]. */
        fun parse(json: String): UpdateManifest = try {
            val o = JSONObject(json)
            require(o.getInt("schema") == SCHEMA) { "unknown schema ${o.opt("schema")}" }
            val apk = o.getJSONObject("apk")
            val certs = o.getJSONArray("signingCertSha256")
            val manifest = UpdateManifest(
                packageName = o.getString("packageName"),
                versionName = o.getString("versionName"),
                versionCode = o.getLong("versionCode"),
                apkName = apk.getString("name"),
                apkSize = apk.getLong("size"),
                apkSha256 = Hex.sha256(apk.getString("sha256")) ?: throw IllegalArgumentException("apk.sha256"),
                signingCertSha256 = (0 until certs.length()).map {
                    Hex.sha256(certs.getString(it)) ?: throw IllegalArgumentException("signingCertSha256[$it]")
                }.toSet(),
            )
            require(manifest.apkSize > 0) { "apk.size" }
            require(manifest.signingCertSha256.isNotEmpty()) { "signingCertSha256 is empty" }
            manifest
        } catch (e: JSONException) {
            throw UpdateException(Failure.MANIFEST_UNREADABLE, e.message ?: "not JSON")
        } catch (e: IllegalArgumentException) {
            throw UpdateException(Failure.MANIFEST_UNREADABLE, e.message ?: "invalid field")
        }
    }
}

/** The `<apk>.sha256` asset: `sha256sum` output, the hash first, optionally the file name after it. */
object Sha256File {
    /** The hash, or null when the first word is not 64 hex digits or the name after it is another file's. */
    fun parse(text: String, apkName: String): String? {
        val words = text.trim().split(Regex("\\s+"))
        val hash = Hex.sha256(words.firstOrNull() ?: return null) ?: return null
        val name = words.getOrNull(1)?.removePrefix("*")
        return if (name == null || name == apkName) hash else null
    }
}

internal object Hex {
    private val SHA256 = Regex("[0-9a-fA-F]{64}")

    /** Lower-case [text] when it is a SHA-256 in hex, with or without `:` separators (keytool prints those). */
    fun sha256(text: String): String? = text.replace(":", "").takeIf { SHA256.matches(it) }?.lowercase()

    fun of(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
