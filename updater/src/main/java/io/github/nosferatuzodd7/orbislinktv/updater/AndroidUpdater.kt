package io.github.nosferatuzodd7.orbislinktv.updater

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** [ApkInspector] backed by PackageManager (API 28+: signing certificates through SigningInfo). */
class AndroidApkInspector(private val context: Context) : ApkInspector {
    private val pm get() = context.packageManager

    override fun installed(): ApkFacts =
        facts(pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES))
            ?: ApkFacts(context.packageName, 0, emptySet()) // no certificates: the verifier refuses everything

    override fun archive(file: File): ApkFacts? =
        pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES)?.let(::facts)

    private fun facts(info: PackageInfo): ApkFacts? {
        // apkContentsSigners: the current signer set, without certificates from a rotation history.
        val signers = info.signingInfo?.apkContentsSigners ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
        val certs = signers.map { Hex.of(digest.digest(it.toByteArray())) }.toSet()
        return ApkFacts(info.packageName, info.longVersionCode, certs)
    }
}

/** The installer's answer, for the UI. */
sealed interface InstallState {
    data object Idle : InstallState
    data object WaitingForUser : InstallState
    data class Failed(val message: String) : InstallState
}

/**
 * ADR-0003 §4: writes the verified APK into a PackageInstaller session, hashing the bytes it writes, and commits only
 * when they still hash to the verified SHA-256 (no swap between check and install). Android always shows its own
 * confirmation; nothing installs silently.
 */
class ApkInstaller(private val context: Context) {

    /** Android TV asks per app; without it, open [unknownSourcesSettings]. */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun unknownSourcesSettings(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun install(apk: Downloaded) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.size)
        }
        val id = installer.createSession(params)
        val session = installer.openSession(id)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            apk.file.inputStream().use { input ->
                session.openWrite("update.apk", 0, apk.size).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                    }
                    session.fsync(out)
                }
            }
            if (Hex.of(digest.digest()) != apk.sha256) throw IOException("the APK changed after it was verified")
            val intent = Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName)
            // MUTABLE: the installer adds the status and the confirmation intent to it.
            val pending = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            InstallResultReceiver.state.value = InstallState.Idle
            session.commit(pending.intentSender)
            session.close()
        } catch (e: Exception) {
            session.abandon()
            InstallResultReceiver.state.value = InstallState.Failed(e.message ?: e.javaClass.simpleName)
            throw e
        }
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION") // the typed overload is API 33+
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                mutableState.value = InstallState.WaitingForUser
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            // On success Android replaces the app and this process ends.
            PackageInstaller.STATUS_SUCCESS -> mutableState.value = InstallState.Idle
            else -> mutableState.value = InstallState.Failed(
                intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "status $status",
            )
        }
    }

    companion object {
        private val mutableState = MutableStateFlow<InstallState>(InstallState.Idle)
        internal val state: MutableStateFlow<InstallState> get() = mutableState
        /** The last installer answer, for the UI. */
        val events: StateFlow<InstallState> = mutableState.asStateFlow()
    }
}
