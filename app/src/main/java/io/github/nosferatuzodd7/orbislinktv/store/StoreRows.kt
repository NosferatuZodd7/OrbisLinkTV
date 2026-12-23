// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import androidx.annotation.StringRes
import io.github.nosferatuzodd7.orbislinktv.R

/** The two stores, by the names the PC shows. */
enum class Origin(val label: String) { Catalogue("homebrew.page"), Packages("PKG-Zone") }

/** Why a source does not go on this console, in full; [detail] on the source is its %1$s. */
enum class StoreNote(@param:StringRes val text: Int) {
    Soon(R.string.hbstore_note_soon),
    NotAFolder(R.string.hbstore_note_not_folder),
    Ps5Folder(R.string.hbstore_note_ps5_folder),
    Ps4Only(R.string.hbstore_note_ps4),
    Ps5Build(R.string.hbstore_note_ps5_build),
    Ps5Only(R.string.hbstore_note_ps5),
    InstallerUnknown(R.string.hbstore_error_installer_unknown),
}

/** One store's offer of a title: exactly one of [folder] and [pkg]. */
data class StoreSource(
    val folder: CatalogueApp? = null,
    val pkg: PackageApp? = null,
    val note: StoreNote? = null,
    val noteDetail: String = "",
) {
    val origin get() = if (folder != null) Origin.Catalogue else Origin.Packages
    val installable get() = note == null
    val version get() = folder?.version ?: pkg!!.version
    val onPs4 get() = pkg?.forPs4 == true
    val onPs5 get() = folder != null || pkg!!.isPs5Package
}

enum class InstalledAs { Folder, Package }

/** One card: a title, with every store that has it. The first one that does gives what the card shows. */
data class StoreRow(
    val titleId: String,
    val name: String,
    val kind: String,
    val author: String,
    val version: String,
    val description: String,
    val iconUrl: String,
    val sources: List<StoreSource>,
    /** How it is on the console; only a [InstalledAs.Folder] can be removed from here. */
    val installedAs: InstalledAs?,
    val installedVersion: String,
    val update: Boolean,
) {
    val installable get() = sources.any { it.installable }
}

/** What is on the console, by title ID: the version, "" when the console does not say it. */
data class Installed(val folders: Map<String, String> = emptyMap(), val packages: Map<String, String> = emptyMap())

/**
 * The Store's cards as OrbisLink's `StoreController::publish` makes them: one per title ID, in the stores' order.
 * [packagesInstall]: this console's package installer is known ([packageInstaller]); without it packages only say why.
 */
fun storeRows(
    catalogue: List<CatalogueApp>,
    packages: List<PackageApp>,
    installed: Installed,
    isPs5: Boolean,
    packagesInstall: Boolean,
): List<StoreRow> {
    val rows = LinkedHashMap<String, StoreRow>()
    fun add(id: String, source: StoreSource, newer: Boolean, first: () -> StoreRow) {
        val row = rows[id] ?: first()
        rows[id] = row.copy(
            sources = row.sources + source,
            update = row.update || newer,
            description = row.description.ifEmpty { source.pkg?.description.orEmpty() },
        )
    }
    fun row(id: String, name: String, kind: String, author: String, version: String, icon: String) = StoreRow(
        id, name, kind, author, version, description = "", iconUrl = icon, sources = emptyList(),
        installedAs = if (id in installed.folders) InstalledAs.Folder else if (id in installed.packages) InstalledAs.Package else null,
        installedVersion = installed.folders[id] ?: installed.packages[id].orEmpty(),
        update = false,
    )
    for (app in catalogue) {
        val note = when {
            !app.available -> StoreNote.Soon
            !app.installable -> StoreNote.NotAFolder
            !isPs5 -> StoreNote.Ps5Folder
            else -> null
        }
        val newer = app.installable && (installed.folders[app.titleId]?.let { Catalogue.compareContentVersions(app.contentVersion, it) } ?: 0) > 0
        add(app.titleId, StoreSource(folder = app, note = note), newer) { row(app.titleId, app.name, app.kind, app.author, app.version, app.iconUrl) }
    }
    for (app in packages) {
        val note = when {
            isPs5 && !app.forPs5 -> StoreNote.Ps4Only
            isPs5 && !app.isPs5Package -> StoreNote.Ps5Build
            !isPs5 && !app.forPs4 -> StoreNote.Ps5Only
            !packagesInstall -> StoreNote.InstallerUnknown
            else -> null
        }
        val source = StoreSource(pkg = app, note = note, noteDetail = if (note == StoreNote.Ps5Build) app.ps5Version else "")
        val newer = note == null && (installed.packages[app.titleId]?.let { compareLooseVersions(app.version, it) } ?: 0) > 0
        add(app.titleId, source, newer) { row(app.titleId, app.name, app.kind, app.author, app.version, app.iconUrl) }
    }
    return rows.values.toList()
}
