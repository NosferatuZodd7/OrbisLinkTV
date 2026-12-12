package io.github.nosferatuzodd7.orbislinktv.updater

import java.io.File

/** What Android knows about APKs: [AndroidApkInspector] on a device, a fake in tests. */
interface ApkInspector {
    fun installed(): ApkFacts
    /** Null when Android cannot parse [file] as an APK. */
    fun archive(file: File): ApkFacts?
}

/**
 * The updater's flow (ADR-0003): [check] reads the release feed of the fixed [repository]; [prepare] downloads the
 * offered APK into [workDir] and verifies it fail-closed. Installing the verified file is [ApkInstaller]'s job, which
 * hashes the bytes again as it writes them. Both calls block: run them on a background dispatcher.
 */
class Updater(
    private val repository: String,
    private val enabled: Boolean,
    /** The release certificate SHA-256s an update must be signed with: the repository's, built into the app. */
    private val releaseCertSha256: Set<String>,
    private val inspector: ApkInspector,
    private val workDir: File,
    private val downloader: Downloader = Downloader(),
    private val maxApkSize: Long = 256L shl 20,
) {
    /** The newest offer for [channel], or null when the installed app is already the newest. */
    fun check(channel: Channel): UpdateOffer? {
        if (!enabled) throw UpdateException(Failure.DISABLED, "this build does not update itself")
        val releases = ReleaseFeed.parse(downloader.text(ReleaseFeed.url(repository)))
        return ReleaseFeed.pick(releases, channel, inspector.installed().versionCode)
    }

    /**
     * Downloads and verifies [offer]; returns the verified file, or throws with the reason it was refused.
     * [onDownloaded] runs between the download and the checks (the UI shows "verifying").
     */
    fun prepare(offer: UpdateOffer, onDownloaded: () -> Unit = {}): Downloaded {
        if (!enabled) throw UpdateException(Failure.DISABLED, "this build does not update itself")
        if (offer.apk.size !in 1..maxApkSize) throw UpdateException(Failure.TOO_LARGE, "${offer.apk.size} bytes")
        val manifest = UpdateManifest.parse(downloader.text(offer.manifest.url, limit = 64 shl 10))
        val sha256File = Sha256File.parse(downloader.text(offer.sha256.url, limit = 4 shl 10), offer.apk.name)
            ?: throw UpdateException(Failure.HASH_SOURCES_DISAGREE, "${offer.sha256.name} is not a hash of ${offer.apk.name}")

        workDir.mkdirs()
        // Only one APK is ever kept: an older download must not be installed by mistake.
        workDir.listFiles()?.forEach { it.delete() }
        val downloaded = downloader.file(offer.apk.url, File(workDir, "update.apk"), maxSize = offer.apk.size)
        onDownloaded()

        val refusal = ApkVerifier.verify(
            offer = offer,
            manifest = manifest,
            sha256File = sha256File,
            downloadedSha256 = downloaded.sha256,
            downloadedSize = downloaded.size,
            apk = inspector.archive(downloaded.file),
            installed = inspector.installed(),
            releaseCertSha256 = releaseCertSha256,
        )
        if (refusal != null) {
            downloaded.file.delete()
            throw refusal
        }
        return downloaded
    }

    /** Removes downloads left behind (a refused one, or one the user did not install). */
    fun clear() {
        workDir.listFiles()?.forEach { it.delete() }
    }
}
