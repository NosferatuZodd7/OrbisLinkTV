// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.about

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The credits are the About cards and the third-party notices: each must say what it is and match what is built. */
@RunWith(RobolectricTestRunner::class)
class CreditsTest {
    // Unit tests run in the app module's directory.
    private val root = File("..").canonicalFile

    private fun version(credit: String) = credits.single { it.name == credit }.version

    @Test
    fun everyCreditHasANameALicenceAndItsText() {
        val app = RuntimeEnvironment.getApplication()
        credits.forEach { credit ->
            assertTrue("a credit without a name", credit.name.isNotBlank())
            assertTrue("${credit.name}: no licence", credit.license.isNotBlank())
            assertTrue("${credit.name}: what it is", app.getString(credit.what).isNotBlank())
            assertTrue("${credit.name}: no licence text", credit.notices.isNotEmpty())
            // In the APK's assets, as the notices screen reads them.
            credit.notices.forEach { app.assets.open(it).use { text -> assertTrue("$it is empty", text.read() >= 0) } }
        }
    }

    @Test
    fun chiakiNgVersionIsTheOneCMakeBuilds() {
        val cmake = File(root, "third-party/chiaki-ng/CMakeLists.txt").readText()
        val built = listOf("MAJOR", "MINOR", "PATCH").joinToString(".") {
            Regex("""set\(CHIAKI_VERSION_$it (\d+)\)""").find(cmake)!!.groupValues[1]
        }
        assertEquals(built, version("chiaki-ng").substringBefore(" · "))
    }

    @Test
    fun openSslVersionIsTheOneCMakeDownloads() {
        val cmake = File(root, "remoteplay/src/main/cpp/openssl.cmake").readText()
        assertEquals(Regex("""set\(OLTV_OPENSSL_VERSION "([^"]+)"""").find(cmake)!!.groupValues[1], version("OpenSSL"))
    }

    @Test
    fun opusVersionIsTheOneCMakeDownloads() {
        val cmake = File(root, "remoteplay/src/main/cpp/CMakeLists.txt").readText()
        assertEquals(Regex("""set\(OPUS_VERSION "([^"]+)"""").find(cmake)!!.groupValues[1], version("Opus"))
    }

    @Test
    fun libraryVersionsAreTheCatalogs() {
        val catalog = File(root, "gradle/libs.versions.toml").readLines().takeWhile { it != "[libraries]" }
        fun pinned(key: String) = catalog.single { it.startsWith("$key = ") }.substringAfter('"').substringBefore('"')
        assertEquals("${pinned("tv-material")} · BOM ${pinned("compose-bom")}", version("Jetpack Compose for TV"))
        assertEquals(
            listOf("activity-compose", "navigation-compose", "lifecycle").joinToString(" · ", transform = ::pinned),
            version("AndroidX Activity · Navigation · Lifecycle"),
        )
        assertEquals("${pinned("kotlin")} · ${pinned("kotlinx-coroutines")}", version("Kotlin · kotlinx.coroutines"))
        assertEquals(pinned("okhttp"), version("OkHttp · Okio").substringBefore(" · "))
    }

    @Test
    fun submoduleCommitsAreThePinnedOnes() {
        val pinned = credits.filter { it.pin != null }
        assertTrue(pinned.size >= 7)
        pinned.forEach { credit ->
            // A nested submodule is pinned by chiaki-ng's tree, not ours.
            val (dir, path) = credit.pin!!.removePrefix("third-party/chiaki-ng/").let {
                if (it == credit.pin) root to it else File(root, "third-party/chiaki-ng") to it
            }
            val commit = git(dir, "ls-tree", "HEAD", path).split(Regex("\\s+"))[2]
            assertTrue("${credit.name}: ${credit.version} is not $commit", commit.startsWith(credit.version.substringAfterLast(" · ")))
        }
    }

    private fun git(dir: File, vararg args: String): String {
        val process = runCatching { ProcessBuilder("git", "-C", dir.path, *args).redirectErrorStream(true).start() }.getOrNull()
        assumeTrue("git is not available", process != null)
        val out = process!!.inputStream.bufferedReader().readText()
        assumeTrue("not a git checkout: $out", process.waitFor() == 0 && out.isNotBlank())
        return out
    }
}
