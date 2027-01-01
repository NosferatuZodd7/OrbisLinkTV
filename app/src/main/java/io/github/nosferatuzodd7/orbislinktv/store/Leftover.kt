// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import androidx.annotation.StringRes
import io.github.nosferatuzodd7.orbislinktv.R

/**
 * Something OrbisLink left on a console, on this TV or elsewhere (OrbisLink's `ConsoleLeftover`): nothing here goes by
 * itself. [size]: everything in it. [modified]: as the server writes it.
 */
data class Leftover(val kind: Kind, val path: String, val name: String, val folder: Boolean, val size: Long, val modified: String) {
    /** The app's that it is of, where its name says so; else "". */
    val titleId get() = name.removeSuffix(".pkg").takeIf(Regex("[A-Z0-9]{9}")::matches).orEmpty()

    /** [row]: whose it is, with its size and date. [question]: what is asked before it goes, with its name first. */
    enum class Kind(@param:StringRes val row: Int, @param:StringRes val question: Int) {
        Mine(R.string.storage_row_mine, R.string.storage_ask_left),
        Handed(R.string.storage_row_handed, R.string.storage_ask_handed),
        Other(R.string.storage_row_other, R.string.storage_ask_left),
        OldNames(R.string.storage_row_old, R.string.storage_ask_left),
        Previous(R.string.storage_row_previous, R.string.storage_ask_previous),

        /** The same, of an app that is not in its place: an update cut halfway leaves it so. */
        Only(R.string.storage_row_only, R.string.storage_ask_only),
        Removed(R.string.storage_row_removed, R.string.storage_ask_removed),
    }
}

/** [whole] false: a folder there could not be read, and there may be more. */
data class Leftovers(val items: List<Leftover>, val whole: Boolean)
