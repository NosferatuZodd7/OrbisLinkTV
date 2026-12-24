// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.novasetup

import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.novaEnabled
import io.github.nosferatuzodd7.orbislinktv.store.FakeStoreWeb
import io.github.nosferatuzodd7.orbislinktv.store.hexOf
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

val PS4_ELF = "\u007fELF, made up, for a PS4".toByteArray()
val PS5_ELF = "\u007fELF, made up, for a PS5".toByteArray()

/** NOVA-HEN's releases as GitHub would give them, all made up; what a test needs different is changed before the app asks. */
class FakeNovaHen {
    val web = FakeStoreWeb()
    val releases = mutableListOf<JSONObject>() // newest first, as GitHub lists them
    private val manifests = HashMap<String, JSONObject>()

    fun at(tag: String, file: String) = "https://github.com/NosferatuZodd7/NOVA-HEN/releases/download/$tag/$file"

    /** v<version>-dev.<n>, as NOVA-HEN publishes it. Returns its tag. */
    fun publish(version: String, n: Int, ps4: ByteArray = PS4_ELF, ps5: ByteArray = PS5_ELF, protocol: String = "1.0"): String {
        val tag = "v$version-dev.$n"
        val assets = JSONArray()
        fun add(file: String, digest: String) = assets.put(JSONObject().put("name", file).put("browser_download_url", at(tag, file)).put("digest", digest))
        fun entry(file: String, bytes: ByteArray): JSONObject {
            web.body(at(tag, file), bytes)
            add(file, "sha256:" + hexOf("SHA-256", bytes))
            return JSONObject().put("name", file).put("size", bytes.size).put("sha256", hexOf("SHA-256", bytes))
        }
        manifests[tag] = JSONObject().put("schema", 1).put("name", "nova-hen").put("tag", tag).put("version", version)
            .put("nova_sdk", JSONObject().put("protocol", protocol))
            .put("files", JSONObject().put("ps4", entry("nova-hen-ps4.elf", ps4)).put("ps5", entry("nova-hen-ps5.elf", ps5)))
        add(NovaReleases.MANIFEST, "sha256:" + "c".repeat(64))
        releases.add(0, JSONObject().put("tag_name", tag).put("draft", false).put("prerelease", true).put("assets", assets))
        sync()
        return tag
    }

    fun asset(file: String, index: Int = 0): JSONObject =
        releases[index].getJSONArray("assets").let { a -> (0 until a.length()).map(a::getJSONObject).first { it.getString("name") == file } }

    fun manifest(tag: String): JSONObject = manifests.getValue(tag)
    fun file(tag: String, console: String): JSONObject = manifest(tag).getJSONObject("files").getJSONObject(console)

    /** What was changed is what GitHub gives from now on. */
    fun sync() {
        web.body(NovaReleases.API, JSONArray(releases).toString())
        manifests.forEach { (tag, manifest) -> web.body(at(tag, NovaReleases.MANIFEST), manifest.toString()) }
    }

    val elvesAsked get() = web.asked.count { it.endsWith(".elf") }
}

fun setupFailureOf(block: () -> Unit): NovaSetupFailure = try {
    block()
    throw AssertionError("it did not fail")
} catch (e: NovaSetupException) {
    e.failure
}

/** The switch as a test build has it, and back. */
fun withNova() { novaEnabled = true }
fun withoutNova() { novaEnabled = BuildConfig.NOVA_ENABLED }

fun File.novaFiles() = list().orEmpty().filter { it.endsWith(".elf") }
