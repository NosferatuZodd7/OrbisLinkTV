package io.github.nosferatuzodd7.orbislinktv.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The whole flow against a fake GitHub; Robolectric only for a real org.json. */
@RunWith(RobolectricTestRunner::class)
class UpdaterTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo = "NosferatuZodd7/OrbisLinkTV"
    private val tag = "v0.2.0-dev.5"
    private val apkName = "OrbisLinkTV-0.2.0-dev.5.apk"
    private val apkBytes = ByteArray(5000) { (it * 7).toByte() }
    private val code = ReleaseVersion.parse(tag)!!.versionCode!!.toLong()
    private val base = "https://github.com/$repo/releases/download/$tag"

    private fun web(apk: ByteArray = apkBytes, manifestHash: String = sha256(apkBytes)): FakeWeb = FakeWeb()
        .body(ReleaseFeed.url(repo), """[{"tag_name":"$tag","draft":false,"prerelease":true,"assets":[
            {"name":"$apkName","browser_download_url":"$base/$apkName","size":${apkBytes.size}},
            {"name":"$apkName.sha256","browser_download_url":"$base/$apkName.sha256","size":90},
            {"name":"update-manifest.json","browser_download_url":"$base/update-manifest.json","size":300}]}]""")
        .body("$base/update-manifest.json", """{"schema":1,"packageName":"$PACKAGE","versionName":"0.2.0-dev.5",
            "versionCode":$code,"apk":{"name":"$apkName","size":${apkBytes.size},"sha256":"$manifestHash"},
            "signingCertSha256":["$CERT"]}""")
        .body("$base/$apkName.sha256", "${sha256(apkBytes)}  $apkName\n")
        .body("$base/$apkName", apk)

    private val inspector = FakeInspector(
        installedFacts = ApkFacts(PACKAGE, 1_00_0001, setOf(CERT)),
        archiveFacts = ApkFacts(PACKAGE, code, setOf(CERT)),
    )

    private fun updater(web: FakeWeb, enabled: Boolean = true) =
        Updater(repo, enabled, setOf(CERT), inspector, tmp.root.resolve("updates"), web.downloader)

    @Test
    fun offersDownloadsAndVerifies() {
        val updater = updater(web())
        assertNull(updater.check(Channel.STABLE))
        val offer = updater.check(Channel.BETA)!!
        val ready = updater.prepare(offer)
        assertEquals(sha256(apkBytes), ready.sha256)
        assertTrue(ready.file.exists())
    }

    @Test
    fun aTamperedApkIsRefusedAndDeleted() {
        val tampered = apkBytes.copyOf().also { it[10] = 0 }
        val updater = updater(web(apk = tampered))
        val offer = updater.check(Channel.BETA)!!
        assertEquals(Failure.HASH_MISMATCH, assertThrows(UpdateException::class.java) { updater.prepare(offer) }.failure)
        assertEquals(emptyList<String>(), tmp.root.resolve("updates").list()!!.toList())
    }

    @Test
    fun aManifestThatDisagreesWithTheSha256FileIsRefused() {
        val updater = updater(web(manifestHash = "00".repeat(32)))
        val offer = updater.check(Channel.BETA)!!
        assertEquals(Failure.HASH_SOURCES_DISAGREE, assertThrows(UpdateException::class.java) { updater.prepare(offer) }.failure)
    }

    @Test
    fun anotherSigningKeyIsRefused() {
        inspector.archiveFacts = ApkFacts(PACKAGE, code, setOf(OTHER_CERT))
        val updater = updater(web())
        val offer = updater.check(Channel.BETA)!!
        assertEquals(Failure.CERTIFICATE_MISMATCH, assertThrows(UpdateException::class.java) { updater.prepare(offer) }.failure)
    }

    @Test
    fun debugBuildsNeverAsk() {
        val web = web()
        assertEquals(Failure.DISABLED, assertThrows(UpdateException::class.java) { updater(web, enabled = false).check(Channel.BETA) }.failure)
        assertEquals(emptyList<String>(), web.asked)
    }
}
