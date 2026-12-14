// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.session

/**
 * When the "the console cannot show this screen" banner shows: from the moment the console's flag turns on, for
 * [showMs] or until it turns off. The console does not always say it can display again (chiaki's ctrl.c sends that only
 * in one message order), so the flag alone could hold the banner over the picture for good. Repeated "on" without an
 * "off" between them do not show it again.
 */
class BlockedNotice(private val showMs: Long = SHOW_MS) {
    private var blocked = false
    private var until: Long? = null

    /** The console's flag as seen at [nowMs] (a monotonic clock). */
    fun update(blocked: Boolean, nowMs: Long) {
        if (blocked && !this.blocked) until = nowMs + showMs
        if (!blocked) until = null
        this.blocked = blocked
    }

    /** How much longer the banner shows: 0 when hidden. */
    fun remainingMs(nowMs: Long): Long = until?.let { (it - nowMs).coerceAtLeast(0) } ?: 0

    companion object {
        const val SHOW_MS = 6_000L
    }
}
