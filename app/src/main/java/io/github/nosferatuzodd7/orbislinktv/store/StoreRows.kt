// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import androidx.annotation.StringRes
import io.github.nosferatuzodd7.orbislinktv.R
import java.text.Collator

/** The two stores, by the names the PC shows. */
enum class Origin(val label: String) { Catalogue("prosperostore.net"), Packages("PKG-Zone") }

/** Why a source does not go on this console, in full ([StoreSource.noteDetail] is its %1$s) and in [brief] for a card. */
enum class StoreNote(@param:StringRes val text: Int, @param:StringRes val brief: Int = text) {
    Soon(R.string.hbstore_note_soon),
    NotAFolder(R.string.hbstore_note_not_folder),
    Ps5Folder(R.string.hbstore_note_ps5_folder, R.string.hbstore_note_ps5),
    Ps4Only(R.string.hbstore_note_ps4, R.string.hbstore_note_ps4_brief),
    Ps5Build(R.string.hbstore_note_ps5_build, R.string.hbstore_note_ps4_brief),
    Ps5Only(R.string.hbstore_note_ps5),
}

/** One store's offer of a title: exactly one of [folder] and [pkg]. */
data class StoreSource(
    val folder: CatalogueApp? = null,
    val pkg: PackageApp? = null,
    val note: StoreNote? = null,
    val noteDetail: String = "",
    /** Its version against the one installed the same way: above, equal to or below zero; null when there is none, or either does not say. */
    val order: Int? = null,
    /** Its version is the one installed, or that one does not say its own, by an update that was cut: installed again, it brings the user's files back into the app. */
    val finishes: Boolean = false,
) {
    val newer get() = (order ?: 0) > 0
    val older get() = (order ?: 0) < 0
    val origin get() = if (folder != null) Origin.Catalogue else Origin.Packages
    val installable get() = note == null
    val version get() = folder?.version ?: pkg!!.version
    val onPs4 get() = pkg?.forPs4 == true
    val onPs5 get() = folder != null || pkg!!.isPs5Package
}

enum class InstalledAs { Folder, Package }

/** Why a title is neither said to be installed nor not to be: in [brief] for a card, and in full. */
enum class Doubt(@param:StringRes val brief: Int, @param:StringRes val text: Int) {
    /** The console lists it and gives no version: it may still be installing it. */
    NoVersion(R.string.hbstore_maybe_installed, R.string.hbstore_maybe_installed_explain),

    /** What the console has could not be read. It can still be installed to. */
    NotRead(R.string.hbstore_not_known, R.string.hbstore_console_unread),

    /** This TV gave it to the console, and nothing has said since how it went. */
    OnItsWay(R.string.hbstore_on_its_way, R.string.hbstore_on_its_way_explain),
}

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
    val doubt: Doubt? = null,
    /** The most any of its stores counted; -1 when none did. */
    val downloads: Long = -1,
) {
    /**
     * Whether installing [source] takes the place of an app folder that may be another app's, with the same title ID: the
     * console keeps only one, and both use the same saved data. The user is asked, as on the PC, and also when what is there is not known.
     */
    fun mayReplaceAnother(source: StoreSource) = source.folder?.sharesId == true && (installedAs == InstalledAs.Folder || doubt == Doubt.NotRead)

    val update get() = sources.any { it.newer }

    /** The store's app when it is the very version of the app folder there, which can then be repaired; not with an update that was cut to end, nor when it may be another app. */
    val repairable get() = sources.firstOrNull { it.order == 0 && !it.finishes && it.folder?.sharesId == false }?.folder

    /** The stores it can come from onto this console now, of what is installed only a newer version, or the same to end an update that was cut, unless it may be another app; [replaces]: its installer removes an installed package itself. */
    fun ready(replaces: Boolean) = sources.filter {
        it.installable && when {
            installedAs != null -> (it.newer || it.finishes || mayReplaceAnother(it)) && (it.pkg == null || replaces)
            // An app folder's title may stay in the console's list without it: that is no package, and stands in no folder's way.
            doubt == Doubt.NoVersion -> it.pkg == null
            else -> doubt != Doubt.OnItsWay
        }
    }
}

/** The PC's order (`StoreView.qml`), whichever store has them: the most downloaded first, those no store counts last, each by name. */
fun List<StoreRow>.inStoreOrder(names: Comparator<Any> = Collator.getInstance()): List<StoreRow> =
    sortedWith(compareByDescending<StoreRow> { it.downloads }.thenBy(names) { it.name })

/** What is on the console, by title ID: the version, "" when the console does not say it. [cutUpdates]: see [ConsoleFiles.cutUpdates]. */
data class Installed(val folders: Map<String, String> = emptyMap(), val packages: Map<String, String> = emptyMap(), val cutUpdates: Set<String> = emptySet())

/**
 * The Store's cards as OrbisLink's `StoreController::publish` makes them: one per title ID, in the stores' order.
 * [installed] null: it could not be read. [counts]: how often PKG-Zone's were downloaded, by title ID, as far as is known. [onItsWay]: whether a title was given to the console to install.
 */
fun storeRows(
    catalogue: List<CatalogueApp>,
    packages: List<PackageApp>,
    installed: Installed?,
    isPs5: Boolean,
    counts: Map<String, Long> = emptyMap(),
    onItsWay: (String) -> Boolean = { false },
): List<StoreRow> {
    val rows = LinkedHashMap<String, StoreRow>()
    val asPackages = packages.mapTo(HashSet()) { it.titleId }
    fun add(id: String, source: StoreSource, first: () -> StoreRow) {
        val row = rows[id] ?: first()
        rows[id] = row.copy(
            sources = row.sources + source,
            description = row.description.ifEmpty { source.pkg?.description.orEmpty() },
            downloads = maxOf(row.downloads, source.folder?.downloads ?: counts[id] ?: -1),
        )
    }
    fun row(id: String, name: String, kind: String, author: String, version: String, icon: String): StoreRow {
        val folder = installed?.folders?.get(id)
        val pkg = installed?.packages?.get(id)
        val installedAs = if (folder != null) InstalledAs.Folder else if (!pkg.isNullOrEmpty()) InstalledAs.Package else null
        return StoreRow(
            id, name, kind, author, version, description = "", iconUrl = icon, sources = emptyList(),
            installedAs = installedAs,
            installedVersion = folder ?: pkg.orEmpty(),
            doubt = when {
                installedAs != null -> null
                onItsWay(id) -> Doubt.OnItsWay
                installed == null -> Doubt.NotRead
                pkg != null && id in asPackages -> Doubt.NoVersion
                else -> null
            },
        )
    }
    for (app in catalogue) {
        val note = when {
            !app.available -> StoreNote.Soon
            !app.installable -> StoreNote.NotAFolder
            !isPs5 -> StoreNote.Ps5Folder
            else -> null
        }
        val there = installed?.folders?.get(app.titleId)?.takeIf { note == null }
        val order = there?.let { Catalogue.compareContentVersions(app.contentVersion, it) }
        add(app.titleId, StoreSource(folder = app, note = note, order = order, finishes = there != null && (order ?: 0) == 0 && app.titleId in installed.cutUpdates)) { row(app.titleId, app.name, app.kind, app.author, app.version, app.iconUrl) }
    }
    for (app in packages) {
        val note = when {
            isPs5 && !app.forPs5 -> StoreNote.Ps4Only
            isPs5 && !app.isPs5Package -> StoreNote.Ps5Build
            !isPs5 && !app.forPs4 -> StoreNote.Ps5Only
            else -> null
        }
        val order = installed?.packages?.get(app.titleId)?.takeIf { note == null && it.isNotEmpty() && app.titleId !in installed.folders }?.let { compareLooseVersions(app.version, it) }
        add(app.titleId, StoreSource(pkg = app, note = note, noteDetail = if (note == StoreNote.Ps5Build) app.ps5Version else "", order = order)) { row(app.titleId, app.name, app.kind, app.author, app.version, app.iconUrl) }
    }
    return rows.values.toList()
}
