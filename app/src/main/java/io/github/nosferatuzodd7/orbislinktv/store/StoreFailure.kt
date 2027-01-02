// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import android.content.Context
import androidx.annotation.StringRes
import io.github.nosferatuzodd7.orbislinktv.R

/**
 * What can go wrong in the Store, each with its one plain sentence: %1$s is the app's name, %2$s a detail (the console's
 * own code or words). Never an address, a token or a parser's words.
 */
enum class StoreFailure(@param:StringRes val message: Int) {
    // The two lists.
    CatalogueSilent(R.string.hbstore_error_catalogue_silent),
    CatalogueSignature(R.string.hbstore_error_catalogue_signature),
    CatalogueHash(R.string.hbstore_error_catalogue_hash),
    CatalogueOlder(R.string.hbstore_error_catalogue_older),
    CatalogueUnreadable(R.string.hbstore_error_catalogue_unreadable),
    PackagesSilent(R.string.hbstore_error_packages_silent),
    PackagesHash(R.string.hbstore_error_packages_hash),
    PackagesUnreadable(R.string.hbstore_error_packages_unreadable),

    // A download.
    DownloadBroke(R.string.hbstore_error_download),
    NotHttps(R.string.hbstore_error_not_https),
    PackageHash(R.string.hbstore_error_md5),
    NotAPackage(R.string.hbstore_error_not_package),
    ArchiveHash(R.string.hbstore_error_sha256),
    ArchiveNoApp(R.string.hbstore_error_no_app),
    ArchiveSeveralApps(R.string.hbstore_error_several_apps),
    ArchiveOtherApp(R.string.hbstore_error_other_app),
    ArchiveDamaged(R.string.hbstore_error_archive),

    // The console and its installer.
    ConsoleLost(R.string.session_error_unreachable),
    FtpSilent(R.string.hbstore_error_ftp_silent),
    ConsoleWouldNotWrite(R.string.hbstore_error_write),
    ConsoleWouldNotRead(R.string.hbstore_error_read),
    DeleteUnsure(R.string.hbstore_error_delete_unsure),
    DeleteRefused(R.string.hbstore_error_delete_refused),
    UpdateCut(R.string.hbstore_error_update_cut),
    AppChanged(R.string.hbstore_error_app_changed),
    SentNotWhole(R.string.hbstore_error_not_whole),
    AppNotWhole(R.string.hbstore_error_app_not_whole),
    NotSameVersion(R.string.hbstore_error_not_same_version),
    RemovalCut(R.string.hbstore_error_removal_cut),
    ReplaceCut(R.string.hbstore_error_replace_cut),
    LeftoverChanged(R.string.storage_changed),
    /** With who, in the activity file's word. */
    InUse(R.string.activity_in_use),
    RpiClosed(R.string.hbstore_error_rpi_closed),
    DpiOff(R.string.hbstore_error_dpi_off),
    NexhenSilent(R.string.hbstore_error_nexhen_silent),
    OnionhenSilent(R.string.hbstore_error_onionhen_silent),
    /** Its page answers, and takes files only. */
    OnionhenPage(R.string.hbstore_error_onionhen_page),
    ProsperoSilent(R.string.hbstore_error_prospero_silent),
    InstallerBusy(R.string.hbstore_error_prospero_busy),
    NoInstallerPs4(R.string.hbstore_error_no_installer_ps4),
    NoInstallerPs5(R.string.hbstore_error_no_installer_ps5),
    InstallerChanged(R.string.hbstore_error_installer_changed),
    DeleteFirst(R.string.hbstore_error_delete_first),
    NotFetched(R.string.hbstore_error_not_fetched),
    Refused(R.string.hbstore_error_refused),

    // What the console's own codes say (OrbisLink's installer/error_codes.cpp: libkernel's and BGFT's).
    NoSpace(R.string.hbstore_error_no_space),
    TaskLeft(R.string.hbstore_error_task_left),
    DownloadsFull(R.string.hbstore_error_downloads_full),
    CouldNotFetch(R.string.hbstore_error_could_not_fetch),
    OtherContent(R.string.hbstore_error_other_content),
    PackageBroken(R.string.hbstore_error_broken),
    PackageKind(R.string.hbstore_error_kind),
    Firmware(R.string.hbstore_error_firmware),
    AlreadyDownloading(R.string.hbstore_error_downloading),
    DiscInstalled(R.string.hbstore_error_disc),
    AlreadyInstalled(R.string.hbstore_error_installed),
    NewerInstalled(R.string.hbstore_error_newer_installed),
    Running(R.string.hbstore_error_running),

    // By the user, once the installed version was gone; before that a stop is no failure.
    Stopped(R.string.hbstore_error_stopped),

    // What nobody foresaw.
    Unexpected(R.string.nova_setup_unexpected),

    // Official tools (test builds).
    ToolSilent(R.string.hbstore_error_tool_silent),
    ToolNoFile(R.string.hbstore_error_tool_no_file),
    ToolNoHash(R.string.hbstore_error_tool_no_hash),
    ToolHash(R.string.hbstore_error_tool_hash),
    ToolChanged(R.string.hbstore_error_tool_changed),
    ToolNotKept(R.string.hbstore_error_tool_not_kept),
    ToolNoFolder(R.string.hbstore_error_tool_no_folder),
    ToolIsFolder(R.string.hbstore_error_tool_is_folder),
    ToolCut(R.string.hbstore_error_tool_cut),
    ;

    companion object {
        private val CODE = Regex("0x([0-9A-Fa-f]{8})")

        /** The first console code in [text] ("… (0x80990015) …"). */
        fun codeIn(text: String): Long? = CODE.find(text)?.groupValues?.get(1)?.toLong(16)

        /** The console's code in words; one this table lacks is shown as it is. */
        fun ofCode(code: Long): StoreException {
            val known = when (code) {
                0x8002001C, 0x80990039, 0x80990085, 0x8099008D, 0x80990106, 0x80990107 -> NoSpace
                0x80990015 -> TaskLeft
                0x80990018, 0x8099008C -> DownloadsFull
                0x80990027, 0x8099002C, 0x80990045, 0x80020033, 0x80020035, 0x80020036, 0x8002003C, 0x8002003D, 0x80020041 -> CouldNotFetch
                0x80990038 -> OtherContent
                0x80990053 -> PackageBroken
                0x80990079 -> PackageKind
                0x80990082 -> Firmware
                0x80990086 -> AlreadyDownloading
                0x80990087 -> DiscInstalled
                0x80990088 -> AlreadyInstalled
                0x8099008B -> Running
                else -> Refused
            }
            return StoreException(known, "0x%08X".format(code))
        }
    }
}

/**
 * [oldRemoved]: the installed version was already gone from the console when the new one failed. [deleted]: whether part of
 * the leftover being deleted was already gone when that stopped inside it; null when it did not, or nobody knows.
 */
class StoreException(val failure: StoreFailure, val detail: String = "", val oldRemoved: Boolean = false, val deleted: Boolean? = null) :
    Exception("$failure $detail") {
    /** The console was asked to install it and may be doing so all the same. */
    var maybeGoesOn = false

    fun text(context: Context, app: String): String = listOfNotNull(
        deleted?.let { context.getString(if (it) R.string.hbstore_part_deleted else R.string.hbstore_nothing_deleted, app) },
        // What stopped a deletion is named from the app's own folder there: the whole path does not help on a TV.
        context.getString(
            failure.message, app,
            when (failure) {
                StoreFailure.DeleteUnsure, StoreFailure.DeleteRefused -> detail.removePrefix("${StoreWork.ROOT}/")
                StoreFailure.InUse -> who(context, detail)
                else -> detail
            },
        ),
        if (oldRemoved) context.getString(R.string.hbstore_old_removed) else null,
    ).joinToString(" ")
}

/** What nobody foresaw in [block] ends as a failure with its sentence, not as the end of the app. */
internal fun <T> foreseen(block: () -> T): T = try {
    block()
} catch (e: Exception) {
    throw if (e is StoreException || e is StoreCancelled) e else StoreException(StoreFailure.Unexpected).apply { initCause(e) }
}
