// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import android.content.Context
import java.io.File
import java.security.SecureRandom

/**
 * This installation's name on the consoles, so that two apps at work on one never touch each other's files: 8 random
 * characters that say nothing of the TV or its owner. Never backed up: another TV makes its own.
 */
object InstallationId {
    private var known: String? = null

    @Synchronized
    fun of(context: Context): String = known ?: load(File(context.noBackupFilesDir, "installation-id")).also { known = it }

    internal fun load(file: File): String {
        runCatching { file.readText() }.getOrNull()?.takeIf { Regex("[0-9a-f]{8}").matches(it) }?.let { return it }
        val fresh = hex(ByteArray(4).also(SecureRandom()::nextBytes))
        runCatching { file.replaceWith(fresh.toByteArray()) } // not kept: another next time, and what this one left counts as another device's
        return fresh
    }
}
