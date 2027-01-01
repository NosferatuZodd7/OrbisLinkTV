// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.scene

/**
 * How many pictures a second a scene may have on this TV. One may take a third of its interval; when 40 in a row take more
 * on average, the scene goes from [perSecond] to 20, then to 12, then to its still picture (0), and never back.
 */
class SceneCeiling(perSecond: Int) {
    var perSecond = perSecond
        private set
    private var pictures = 0
    private var total = 0f

    /** One more picture was drawn, in [ms]. */
    fun drew(ms: Float) {
        total += ms
        if (++pictures < 40) return
        if (perSecond > 0 && total / pictures > 1000f / perSecond / 3) perSecond = Slower.firstOrNull { it < perSecond } ?: 0
        pictures = 0
        total = 0f
    }
}

private val Slower = listOf(20, 12)
