// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.transfer

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer.RegistrationReceiver

/**
 * The TV's name for the transfer protocol (REGISTRATION_TRANSFER.md §7), in the app's private SharedPreferences
 * (not secret; it travels in clear in announcements and TV_COMMIT). Default "OrbisLinkTV"; it must hold no digits.
 */
class TvNameStore(private val prefs: SharedPreferences) {
    fun load(): String = prefs.getString(NAME, null)?.takeIf { RegistrationReceiver.isValidTvName(it) } ?: DEFAULT

    /** Saves [name] if it is a valid tv_name; returns false (storing nothing) if not. */
    fun save(name: String): Boolean {
        if (!RegistrationReceiver.isValidTvName(name)) return false
        prefs.edit { putString(NAME, name) }
        return true
    }

    companion object {
        const val DEFAULT = "OrbisLinkTV"
        private const val NAME = "tv_name"

        fun create(context: Context) = TvNameStore(context.getSharedPreferences("transfer", Context.MODE_PRIVATE))
    }
}
