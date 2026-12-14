// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.session

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** A console's last stream: when it ended, how long it ran, and the picture it had. */
data class LastSession(val endedAt: Long, val durationMs: Long, val height: Int, val fps: Int)

/**
 * The last stream of each console (by its id), in the app's private SharedPreferences (not secret), written when a
 * stream ends. The Consoles screen shows it in words; a console never streamed has none.
 */
class LastSessionStore(private val prefs: SharedPreferences) {
    fun load(consoleId: String): LastSession? {
        val parts = prefs.getString(consoleId.lowercase(), null)?.split(',')?.mapNotNull { it.toLongOrNull() } ?: return null
        if (parts.size != 4) return null
        return LastSession(parts[0], parts[1], parts[2].toInt(), parts[3].toInt())
    }

    fun save(consoleId: String, session: LastSession) = prefs.edit {
        putString(consoleId.lowercase(), listOf(session.endedAt, session.durationMs, session.height.toLong(), session.fps.toLong()).joinToString(","))
    }

    companion object {
        fun create(context: Context) = LastSessionStore(context.getSharedPreferences("last_sessions", Context.MODE_PRIVATE))
    }
}
