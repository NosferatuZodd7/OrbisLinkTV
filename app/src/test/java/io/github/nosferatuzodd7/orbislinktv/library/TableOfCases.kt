// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.library

/** The rows of a table that OrbisLink on the PC is held to as well, without its head. */
internal fun tableOfCases(name: String): List<List<String>> =
    PackageKind::class.java.getResource("/$name.tsv")!!.readText().lines().filter { it.isNotEmpty() && !it.startsWith("#") }.map { it.split('\t') }.drop(1)

internal fun packagesOf(cell: String): List<GroupPackage> = if (cell == "-") emptyList() else cell.split(" ; ").map { text ->
    val (id, kind, titleId, version, label) = text.split('|')
    val (size, title) = text.split('|').drop(5)
    GroupPackage(id, PACKAGES[kind] ?: PackageKind.Other, titleId, title, version, isPs5 = titleId.startsWith("PPSA"), label, size.toLong())
}

/** Null for "?": the console was not read. */
internal fun installedOf(cell: String): List<InstalledTitle>? = when (cell) {
    "?" -> null
    "-" -> emptyList()
    else -> cell.split('|').let { (titleId, version, title, parts) ->
        listOf(InstalledTitle(titleId, title, version, parts.split(',').filter { it.isNotEmpty() }.map { it.split(':') }.map { (kind, what) ->
            if (kind == "addon") InstalledPart(PartKind.Addon, label = what) else InstalledPart(if (kind == "app") PartKind.App else PartKind.Patch, size = what.toLong())
        }))
    }
}

private val PACKAGES = mapOf("game" to PackageKind.Game, "disc" to PackageKind.Disc, "update" to PackageKind.Update, "dlc" to PackageKind.Dlc)
