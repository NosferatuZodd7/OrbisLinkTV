// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.library

/** Why a package does not go to a console. */
enum class Refusal {
    Installed,
    Queued,

    /** The console has this version already, by the game itself or by a newer update, or a newer one is on its way or asked for as well. */
    Older,

    /** A PS5 package, for a PS4. */
    OnlyPs5,

    /** An update or a DLC of a game that is neither there, nor on its way, nor goes with it. */
    NoGame,
    NoRoom,
}

/** One console as it is now. [isPs5] null: it never said. [installed] null: it could not be read, which is not nothing. [queued]: waiting for it, or going there now. [freeBytes] null: not known. */
data class InstallTarget(val isPs5: Boolean?, val installed: List<InstalledTitle>?, val queued: List<GroupPackage> = emptyList(), val freeBytes: Long? = null)

/** [goes]: in the order that installs. [refused]: in the order they were asked. [nothing]: why none goes, [missingBytes] more with [Refusal.NoRoom]; null when some does. */
data class InstallPlan(val goes: List<GroupPackage>, val refused: List<Pair<GroupPackage, Refusal>>, val nothing: Refusal?, val missingBytes: Long = 0)

/**
 * What of [asked] goes to a console, whoever asks: OrbisLink's `whatGoes`, held to the same table of cases
 * (install_rules.tsv). What is there or on its way is not sent a second time, and an update or a DLC goes nowhere without
 * its game.
 */
fun whatGoes(asked: List<GroupPackage>, target: InstallTarget): InstallPlan {
    val goes = mutableListOf<GroupPackage>()
    val why = arrayOfNulls<Refusal>(asked.size)
    // Of two updates of a game the newest goes, and the other is older than it.
    val inOrder = asked.withIndex().sortedWith { a, b ->
        val (x, y) = a.value.order to b.value.order
        if (x == 1 && y == 1) compareVersions(b.value.version, a.value.version) else x - y
    }
    for ((i, one) in inOrder) {
        why[i] = refusalOf(one, target.copy(queued = target.queued + goes)) // the same thing asked twice goes once
        if (why[i] == null) goes += one
    }
    val refused = asked.zip(why).mapNotNull { (one, refusal) -> refusal?.let { one to it } }
    // Something other than "it is there" says more, when there is one.
    if (goes.isEmpty()) return InstallPlan(goes, refused, refused.map { it.second }.let { all -> all.firstOrNull { it != Refusal.Installed } ?: all.firstOrNull() })
    val missing = target.freeBytes?.let { free -> goes.sumOf { it.size } + target.queued.sumOf { it.size } - free } ?: 0
    return if (missing > 0) InstallPlan(emptyList(), refused, Refusal.NoRoom, missing) else InstallPlan(goes, refused, null)
}

/** Why this one does not go, or null; [along]: what was asked for together with it. Room is not looked at: it is a matter of all that goes ([whatGoes]). */
fun refusalOf(one: GroupPackage, target: InstallTarget, along: List<GroupPackage> = emptyList()): Refusal? {
    if (one.isPs5 && target.isPs5 == false) return Refusal.OnlyPs5
    val there = target.installed?.firstOrNull { sameId(it.titleId, one.titleId) }
    if (there != null && one.isOn(there)) return Refusal.Installed
    if (target.queued.any { it.sameAs(one) }) return Refusal.Queued
    if (one.kind == PackageKind.Update && one.version.isNotEmpty()) {
        // A game whose own version is as new needs no such update either.
        if (there != null && there.version.isNotEmpty() && compareVersions(there.version, one.version) >= 0) return Refusal.Older
        if (target.queued.any { it.kind == PackageKind.Update && sameId(it.titleId, one.titleId) && compareVersions(it.version, one.version) > 0 }) return Refusal.Older
    }
    val hasGame = target.installed == null || there != null || (target.queued + along).any { it.isWhole && sameId(it.titleId, one.titleId) }
    return if (one.isExtra && !hasGame) Refusal.NoGame else null
}

private val GroupPackage.isExtra get() = kind == PackageKind.Update || kind == PackageKind.Dlc
private val GroupPackage.isWhole get() = kind == PackageKind.Game || kind == PackageKind.Disc
private val GroupPackage.order get() = if (kind == PackageKind.Update) 1 else if (kind == PackageKind.Dlc) 2 else 0

private fun sameId(a: String, b: String) = a.isNotEmpty() && a.equals(b, ignoreCase = true)

private fun GroupPackage.isOn(there: InstalledTitle) = when (kind) {
    PackageKind.Game, PackageKind.Disc -> true // what the console lists is there, also when none of its files can be read
    PackageKind.Update -> there.parts.any { it.kind == PartKind.Patch && if (version.isEmpty() || there.version.isEmpty()) it.size == size else compareVersions(version, there.version) == 0 }
    PackageKind.Dlc -> there.parts.any { it.kind == PartKind.Addon && sameId(it.label, label) }
    PackageKind.Other -> false
}

/** The same thing, maybe in another file. */
private fun GroupPackage.sameAs(other: GroupPackage) = when {
    isWhole && other.isWhole && sameId(titleId, other.titleId) -> true // it goes by its title ID alone
    kind != other.kind || !titleId.equals(other.titleId, ignoreCase = true) -> false
    kind == PackageKind.Update -> if (version.isEmpty() || other.version.isEmpty()) size == other.size else compareVersions(version, other.version) == 0
    kind == PackageKind.Dlc -> if (label.isEmpty() || other.label.isEmpty()) title == other.title && size == other.size else label.equals(other.label, ignoreCase = true)
    else -> title == other.title && size == other.size // a theme often says no version
}
