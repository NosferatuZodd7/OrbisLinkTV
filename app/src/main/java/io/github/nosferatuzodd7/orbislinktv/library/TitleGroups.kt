// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.library

import java.math.BigInteger

/** What a package brings, as its header says. [Disc] (one that the PC makes into a game) and [Other] (a theme) are entries of their own. */
enum class PackageKind { Game, Disc, Update, Dlc, Other }

/** A package that can be installed. [id]: the caller's. [title]: a DLC's is its own name, not the game's. [label]: a DLC's, from its content ID.
 * [isPs5]: from its header, as not every PS5 title ID is a PPSA one. */
data class GroupPackage(val id: String, val kind: PackageKind, val titleId: String, val title: String, val version: String, val isPs5: Boolean, val label: String = "", val size: Long = 0)

enum class PartKind { App, Patch, Addon }

/** One package of an installed title; [label]: an add-on's. */
data class InstalledPart(val kind: PartKind, val label: String = "", val size: Long = 0)

/** A title on the console. No [parts]: one the console starts by itself. */
data class InstalledTitle(val titleId: String, val title: String, val version: String, val parts: List<InstalledPart>)

/** [id] empty: the console has it, and there is no package of it here. [chosen]: what the console lacks, ticked when the list opens. */
data class GroupPart(
    val id: String,
    val title: String,
    val version: String,
    val label: String,
    val size: Long,
    val installed: Boolean = false,
    val chosen: Boolean = false,
)

/**
 * A game with its updates and its DLC. [titleId]: empty for an entry of its own. [installed]: the game is on the console.
 * [games]: the newest first, more than one is copies of it. [updates]: the newest first, which brings all those before it.
 */
data class TitleGroup(
    val titleId: String,
    val title: String,
    val state: State,
    val installed: Boolean,
    val games: List<GroupPart>,
    val updates: List<GroupPart>,
    val dlc: List<GroupPart>,
) {
    enum class State {
        Ready,

        /** Nothing here that the console lacks. */
        Complete,

        /** An update or DLC of a game that is neither here nor on the console. */
        NeedsGame,

        /** What the console has was not read: nothing is said to be installed or missing. */
        Unknown,
    }

    /** The packages to install, in the only order that works: game, update, DLC. */
    val chosen get() = (games + updates + dlc).filter { it.chosen }.map { it.id }
}

/**
 * A game is one entry of a library, never apart from its updates and its DLC: OrbisLink's `groupTitles`, held to the same
 * table of cases (title_groups.tsv). In the order their first package came. Regions of a game have title IDs of their own
 * and are not joined; the same DLC, update or game twice counts once. [installed] null: not known (the console is off, or
 * its FTP does not answer), which is not the same as a console with nothing on it.
 */
fun groupTitles(packages: List<GroupPackage>, installed: List<InstalledTitle>?): List<TitleGroup> {
    val onConsole = installed.orEmpty().asReversed().associateBy { it.titleId.lowercase() } // of two alike the first counts
    return packages.groupByTo(LinkedHashMap()) { if (it.titleId.isEmpty() || it.kind == PackageKind.Disc || it.kind == PackageKind.Other) Any() else it.titleId.lowercase() }
        .map { (key, own) -> if (key is String) together(own, onConsole[key], known = installed != null) else own.first().alone() }
}

private fun GroupPackage.part() = GroupPart(id, title, version, label, size)

private fun GroupPackage.alone() =
    TitleGroup("", title, TitleGroup.State.Ready, installed = false, games = listOf(part().copy(chosen = true)), updates = emptyList(), dlc = emptyList())

private fun together(own: List<GroupPackage>, there: InstalledTitle?, known: Boolean): TitleGroup {
    fun parts(kind: PackageKind) = own.filter { it.kind == kind }.map { it.part() }
    fun there(kind: PartKind) = there?.parts.orEmpty().filter { it.kind == kind }
    val version = there?.version.orEmpty()
    // What the console lists is there, also when none of its files says "app": one it starts by itself, or whose folder did not open.
    val installed = there != null

    // A game goes by its title ID alone, an update by its version, or by its size when one of the two does not say it.
    val games = parts(PackageKind.Game).once().marked(there(PartKind.App), "") { _, _ -> true }.map { it.copy(installed = installed) }.newestFirst()
    val updates = parts(PackageKind.Update).once().marked(there(PartKind.Patch), version) { part, have ->
        if (part.version.isEmpty() || version.isEmpty()) part.size == have.size else compareVersions(part.version, version) == 0
    }.newestFirst()
    val dlc = parts(PackageKind.Dlc).onceByLabel().marked(there(PartKind.Addon), "") { part, have -> part.label.equals(have.label, ignoreCase = true) }

    // The game says its name best, then its update; a DLC's name is not it.
    val title = listOf(PackageKind.Game, PackageKind.Update).firstNotNullOfOrNull { kind -> own.firstOrNull { it.kind == kind && it.title.isNotEmpty() }?.title }
        ?: there?.title?.ifEmpty { null } ?: own.first().titleId
    val gameHere = games.any { it.id.isNotEmpty() }
    if (known && !installed && !gameHere) return TitleGroup(own.first().titleId, title, TitleGroup.State.NeedsGame, installed, games, updates, dlc)

    val from = if (installed || !gameHere) version else games.first().version
    val group = TitleGroup(
        own.first().titleId, title, TitleGroup.State.Unknown, installed,
        games = games.mapIndexed { i, part -> part.copy(chosen = i == 0 && !installed && gameHere) },
        updates = updates.mapIndexed { i, part -> part.copy(chosen = i == 0 && !part.installed && compareVersions(part.version, from) > 0) },
        dlc = dlc.map { it.copy(chosen = !it.installed) },
    )
    return if (!known) group else group.copy(state = if (group.chosen.isEmpty()) TitleGroup.State.Complete else TitleGroup.State.Ready)
}

private fun List<GroupPart>.newestFirst() = sortedWith { a, b -> compareVersions(b.version, a.version) }

/** The same thing in another file counts once: the first. */
private fun List<GroupPart>.once() = fold(emptyList<GroupPart>()) { kept, part -> if (kept.any { it.sameFile(part) }) kept else kept + part }

/**
 * A DLC is the same by its label, or by its name too where it has none, and its newest version is the one kept.
 * shortcut: quadratic in the DLC of one title (2,000 take 0.2 s on a PC), a map by label if a title ever has thousands.
 */
private fun List<GroupPart>.onceByLabel() = fold(emptyList<GroupPart>()) { kept, part ->
    val twin = kept.indexOfFirst { if (it.label.isEmpty()) it.sameFile(part) && it.title == part.title else it.label.equals(part.label, ignoreCase = true) }
    if (twin < 0) kept + part else kept.mapIndexed { i, one -> if (i == twin && compareVersions(part.version, one.version) > 0) part else one }
}

private fun GroupPart.sameFile(other: GroupPart) = label == other.label && size == other.size && compareVersions(version, other.version) == 0

/** What the console [has] of these: marked where it is here too, else added, with [version]. */
private fun List<GroupPart>.marked(has: List<InstalledPart>, version: String, same: (GroupPart, InstalledPart) -> Boolean): List<GroupPart> =
    has.fold(this) { parts, have ->
        if (parts.none { same(it, have) }) {
            parts + GroupPart("", "", version, have.label, have.size, installed = true)
        } else {
            parts.map { if (same(it, have)) it.copy(installed = true) else it }
        }
    }

/** Part by part as numbers, as the PC reads them: "01.02" is 1.2, and a version that is missing is older than any but 0. */
fun compareVersions(a: String, b: String): Int {
    fun numbers(version: String) = version.split('.').map { part -> part.filter { it in '0'..'9' }.ifEmpty { "0" }.toBigInteger() }
    val x = numbers(a)
    val y = numbers(b)
    return (0 until maxOf(x.size, y.size)).map { i -> x.getOrElse(i) { BigInteger.ZERO }.compareTo(y.getOrElse(i) { BigInteger.ZERO }) }.firstOrNull { it != 0 } ?: 0
}
