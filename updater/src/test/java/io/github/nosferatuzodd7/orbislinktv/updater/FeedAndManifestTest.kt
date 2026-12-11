package io.github.nosferatuzodd7.orbislinktv.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Robolectric only for a real org.json. */
@RunWith(RobolectricTestRunner::class)
class FeedAndManifestTest {

    private fun release(tag: String, prerelease: Boolean = false, draft: Boolean = false, assets: String? = null): String {
        val apk = "OrbisLinkTV-${tag.removePrefix("v")}.apk"
        val list = assets ?: """
            {"name":"$apk","browser_download_url":"https://github.com/x/$apk","size":1000},
            {"name":"$apk.sha256","browser_download_url":"https://github.com/x/$apk.sha256","size":100},
            {"name":"update-manifest.json","browser_download_url":"https://github.com/x/$tag/m.json","size":300}
        """.trimIndent()
        return """{"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,"assets":[$list]}"""
    }

    private fun feed(vararg releases: String) = ReleaseFeed.parse("[${releases.joinToString(",")}]")

    @Test
    fun stableIgnoresPrereleasesAndDevTags() {
        val releases = feed(
            release("v0.3.0-dev.4", prerelease = true),
            release("v0.2.0"),
            release("v0.2.1", prerelease = true), // a stable-looking tag marked prerelease stays out of Stable
            release("v0.1.0"),
        )
        assertEquals("0.2.0", ReleaseFeed.pick(releases, Channel.STABLE, 0)!!.version.toString())
        assertEquals("0.3.0-dev.4", ReleaseFeed.pick(releases, Channel.BETA, 0)!!.version.toString())
    }

    @Test
    fun neverOffersTheInstalledVersionOrOlder() {
        val releases = feed(release("v0.2.0"), release("v0.1.0"))
        val installed = ReleaseVersion.parse("v0.2.0")!!.versionCode!!.toLong()
        assertNull(ReleaseFeed.pick(releases, Channel.STABLE, installed))
        assertNull(ReleaseFeed.pick(releases, Channel.BETA, installed + 1))
    }

    @Test
    fun skipsDraftsAndIncompleteReleases() {
        val releases = feed(
            release("v0.5.0", draft = true),
            release("v0.4.0", assets = """{"name":"a.apk","browser_download_url":"https://github.com/a.apk","size":1}"""),
            release("v0.3.0", assets = """
                {"name":"a.apk","browser_download_url":"https://github.com/a.apk","size":1},
                {"name":"b.apk","browser_download_url":"https://github.com/b.apk","size":1},
                {"name":"a.apk.sha256","browser_download_url":"https://github.com/a.sha","size":1},
                {"name":"update-manifest.json","browser_download_url":"https://github.com/m","size":1}
            """.trimIndent()),
            release("not-a-version"),
            release("v0.1.0"),
        )
        val offer = ReleaseFeed.pick(releases, Channel.BETA, 0)!!
        assertEquals("0.1.0", offer.version.toString())
        assertEquals("OrbisLinkTV-0.1.0.apk.sha256", offer.sha256.name)
        assertEquals(1_00_9999, offer.versionCode)
    }

    @Test
    fun unreadableFeedIsAFailure() {
        assertEquals(Failure.FEED_UNREADABLE, assertThrows(UpdateException::class.java) { ReleaseFeed.parse("""{"message":"Not Found"}""") }.failure)
    }

    private val goodManifest = """
        {"schema":1,"packageName":"$PACKAGE","versionName":"0.2.0","versionCode":2009999,
         "apk":{"name":"OrbisLinkTV-0.2.0.apk","size":1000,"sha256":"${"AB".repeat(32)}"},
         "signingCertSha256":["${CERT.chunked(2).joinToString(":").uppercase()}"]}
    """.trimIndent()

    @Test
    fun manifestIsReadAndNormalised() {
        val m = UpdateManifest.parse(goodManifest)
        assertEquals("ab".repeat(32), m.apkSha256)
        assertEquals(setOf(CERT), m.signingCertSha256) // keytool's AB:CD:… form is accepted
        assertEquals(2009999L, m.versionCode)
    }

    @Test
    fun manifestMissingAnythingIsRefused() {
        val broken = listOf(
            goodManifest.replace("\"schema\":1", "\"schema\":2"),
            goodManifest.replace(""""sha256":"${"AB".repeat(32)}"""", """"sha256":"abc""""),
            goodManifest.replace(""""size":1000""", """"size":0"""),
            goodManifest.replace(Regex(""""signingCertSha256":\[.*]"""), """"signingCertSha256":[]"""),
            goodManifest.replace(""""packageName":"$PACKAGE",""", ""),
            "not json",
        )
        broken.forEach {
            assertEquals(it, Failure.MANIFEST_UNREADABLE, assertThrows(UpdateException::class.java) { UpdateManifest.parse(it) }.failure)
        }
    }

    @Test
    fun sha256FileMustNameTheApk() {
        val hash = "0f".repeat(32)
        assertEquals(hash, Sha256File.parse("$hash  app.apk\n", "app.apk"))
        assertEquals(hash, Sha256File.parse("$hash *app.apk", "app.apk"))
        assertEquals(hash, Sha256File.parse(hash.uppercase(), "app.apk"))
        assertNull(Sha256File.parse("$hash  other.apk", "app.apk"))
        assertNull(Sha256File.parse("nothing here", "app.apk"))
        assertNull(Sha256File.parse("", "app.apk"))
    }
}
