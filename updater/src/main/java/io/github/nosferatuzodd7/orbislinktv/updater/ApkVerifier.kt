package io.github.nosferatuzodd7.orbislinktv.updater

/** Why an update did not get as far as the installer. */
enum class Failure {
    DISABLED,
    NETWORK,
    FEED_UNREADABLE,
    MANIFEST_UNREADABLE,
    HOST_NOT_ALLOWED,
    TOO_LARGE,
    // ADR-0003 §3, fail-closed: each of these alone stops the install.
    NO_HASH,
    HASH_SOURCES_DISAGREE,
    HASH_MISMATCH,
    SIZE_MISMATCH,
    MANIFEST_MISMATCH,
    UNREADABLE_APK,
    PACKAGE_MISMATCH,
    CERTIFICATE_MISMATCH,
    VERSION_MISMATCH,
    NOT_NEWER,
}

/** [status]: the HTTP code the server refused with, 0 when it is something else. */
class UpdateException(val failure: Failure, detail: String, val status: Int = 0) : Exception("$failure: $detail")

/** What Android says about an APK: the installed app's or a downloaded archive's. */
data class ApkFacts(val packageName: String, val versionCode: Long, val signingCertSha256: Set<String>)

object ApkVerifier {

    /**
     * ADR-0003 §3. Accepts only when the hash exists and matches (manifest and `.sha256` agree), every size agrees, the
     * package and the signing certificate set are the installed app's and the repository's release certificates
     * ([releaseCertSha256], from .github/release-cert-sha256.txt), and the version code is the offered one and above
     * the installed one. Returns null when accepted, otherwise the first reason found.
     */
    fun verify(
        offer: UpdateOffer,
        manifest: UpdateManifest,
        sha256File: String?,
        downloadedSha256: String,
        downloadedSize: Long,
        apk: ApkFacts?,
        installed: ApkFacts,
        releaseCertSha256: Set<String>,
    ): UpdateException? {
        fun no(failure: Failure, detail: String) = UpdateException(failure, detail)

        if (manifest.apkName != offer.apk.name || manifest.versionCode != offer.versionCode.toLong() ||
            ReleaseVersion.parse(manifest.versionName) != offer.version
        ) return no(Failure.MANIFEST_MISMATCH, "manifest describes ${manifest.versionName} / ${manifest.apkName}")

        val expected = manifest.apkSha256.takeIf { it.isNotEmpty() } ?: return no(Failure.NO_HASH, "no SHA-256")
        if (sha256File != null && sha256File != expected) return no(Failure.HASH_SOURCES_DISAGREE, ".sha256 differs from the manifest")
        if (downloadedSha256.lowercase() != expected) return no(Failure.HASH_MISMATCH, "downloaded file hashes to $downloadedSha256")

        if (downloadedSize != manifest.apkSize || downloadedSize != offer.apk.size)
            return no(Failure.SIZE_MISMATCH, "$downloadedSize bytes, manifest ${manifest.apkSize}, release ${offer.apk.size}")

        apk ?: return no(Failure.UNREADABLE_APK, "Android cannot read the downloaded APK")

        if (apk.packageName != installed.packageName || manifest.packageName != installed.packageName)
            return no(Failure.PACKAGE_MISMATCH, "${apk.packageName} is not ${installed.packageName}")

        if (releaseCertSha256.isEmpty() || installed.signingCertSha256 != releaseCertSha256 ||
            apk.signingCertSha256 != releaseCertSha256 || manifest.signingCertSha256 != releaseCertSha256
        ) return no(Failure.CERTIFICATE_MISMATCH, "not signed with the release key")

        if (apk.versionCode != manifest.versionCode) return no(Failure.VERSION_MISMATCH, "APK is ${apk.versionCode}, manifest ${manifest.versionCode}")
        if (apk.versionCode <= installed.versionCode) return no(Failure.NOT_NEWER, "${apk.versionCode} ≤ ${installed.versionCode}")
        return null
    }
}
