package io.github.nosferatuzodd7.orbislinktv.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApkVerifierTest {
    private val version = ReleaseVersion.parse("v0.2.0-dev.5")!!
    private val code = version.versionCode!!.toLong()
    private val bytes = "the apk".toByteArray()
    private val hash = sha256(bytes)
    private val offer = UpdateOffer(
        version, code.toInt(),
        apk = ReleaseAsset("OrbisLinkTV-0.2.0-dev.5.apk", "https://github.com/a", bytes.size.toLong()),
        sha256 = ReleaseAsset("OrbisLinkTV-0.2.0-dev.5.apk.sha256", "https://github.com/s", 90),
        manifest = ReleaseAsset("update-manifest.json", "https://github.com/m", 300),
    )
    private val manifest = UpdateManifest(PACKAGE, "0.2.0-dev.5", code, offer.apk.name, bytes.size.toLong(), hash, setOf(CERT))
    private val installed = ApkFacts(PACKAGE, code - 1, setOf(CERT))
    private val apk = ApkFacts(PACKAGE, code, setOf(CERT))

    private fun verify(
        manifest: UpdateManifest = this.manifest,
        sha256File: String? = hash,
        downloaded: String = hash,
        size: Long = bytes.size.toLong(),
        apk: ApkFacts? = this.apk,
        installed: ApkFacts = this.installed,
        release: Set<String> = setOf(CERT),
    ) = ApkVerifier.verify(offer, manifest, sha256File, downloaded, size, apk, installed, release)?.failure

    @Test
    fun acceptsOnlyWhenEverythingAgrees() {
        assertNull(verify())
        assertNull(verify(downloaded = hash.uppercase()))
    }

    @Test
    fun refusesEachMismatchOnItsOwn() {
        assertEquals(Failure.MANIFEST_MISMATCH, verify(manifest = manifest.copy(apkName = "other.apk")))
        assertEquals(Failure.MANIFEST_MISMATCH, verify(manifest = manifest.copy(versionName = "0.2.0-dev.6")))
        assertEquals(Failure.MANIFEST_MISMATCH, verify(manifest = manifest.copy(versionCode = code + 1)))
        assertEquals(Failure.NO_HASH, verify(manifest = manifest.copy(apkSha256 = "")))
        assertEquals(Failure.HASH_SOURCES_DISAGREE, verify(sha256File = "00".repeat(32)))
        assertEquals(Failure.HASH_MISMATCH, verify(downloaded = "00".repeat(32)))
        assertEquals(Failure.SIZE_MISMATCH, verify(size = 1))
        assertEquals(Failure.SIZE_MISMATCH, verify(manifest = manifest.copy(apkSize = 99)))
        assertEquals(Failure.UNREADABLE_APK, verify(apk = null))
        assertEquals(Failure.PACKAGE_MISMATCH, verify(apk = apk.copy(packageName = "com.example.other")))
        assertEquals(Failure.PACKAGE_MISMATCH, verify(manifest = manifest.copy(packageName = "com.example.other")))
        assertEquals(Failure.CERTIFICATE_MISMATCH, verify(apk = apk.copy(signingCertSha256 = setOf(OTHER_CERT))))
        assertEquals(Failure.CERTIFICATE_MISMATCH, verify(apk = apk.copy(signingCertSha256 = setOf(CERT, OTHER_CERT))))
        assertEquals(Failure.CERTIFICATE_MISMATCH, verify(manifest = manifest.copy(signingCertSha256 = setOf(OTHER_CERT))))
        // An installed app whose certificates Android did not give: nothing is trusted.
        assertEquals(Failure.CERTIFICATE_MISMATCH, verify(installed = installed.copy(signingCertSha256 = emptySet()), apk = apk.copy(signingCertSha256 = emptySet()), manifest = manifest))
        // Everything agrees with the installed app, but that is not the repository's release key (a test build).
        val other = setOf(OTHER_CERT)
        assertEquals(Failure.CERTIFICATE_MISMATCH, verify(installed = installed.copy(signingCertSha256 = other),
            apk = apk.copy(signingCertSha256 = other), manifest = manifest.copy(signingCertSha256 = other)))
        assertEquals(Failure.CERTIFICATE_MISMATCH, verify(release = emptySet()))
        assertEquals(Failure.VERSION_MISMATCH, verify(apk = apk.copy(versionCode = code + 1)))
        assertEquals(Failure.NOT_NEWER, verify(installed = installed.copy(versionCode = code)))
    }

    @Test
    fun aMissingSha256FileStillNeedsTheManifestHash() {
        // The updater refuses a missing .sha256 before calling this; here the manifest hash alone still decides.
        assertNull(verify(sha256File = null))
        assertEquals(Failure.HASH_MISMATCH, verify(sha256File = null, downloaded = "11".repeat(32)))
    }
}
