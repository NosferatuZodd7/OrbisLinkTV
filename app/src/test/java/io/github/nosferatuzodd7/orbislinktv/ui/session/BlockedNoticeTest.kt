// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.session

import org.junit.Assert.assertEquals
import org.junit.Test

/** The "cannot show this screen" banner over a fake clock (ms). */
class BlockedNoticeTest {
    private val notice = BlockedNotice()

    @Test
    fun showsWhenTheFlagTurnsOn() {
        assertEquals(0L, notice.remainingMs(1_000))
        notice.update(true, 1_000)
        assertEquals(6_000L, notice.remainingMs(1_000))
    }

    @Test
    fun hidesAfterSixSecondsEvenIfTheFlagStaysOn() {
        notice.update(true, 1_000)
        assertEquals(1L, notice.remainingMs(6_999))
        assertEquals(0L, notice.remainingMs(7_000))
        notice.update(true, 8_000) // repeated "on", no "off" between: stays hidden
        assertEquals(0L, notice.remainingMs(8_000))
    }

    @Test
    fun hidesAtOnceWhenTheFlagTurnsOff() {
        notice.update(true, 1_000)
        notice.update(false, 2_000)
        assertEquals(0L, notice.remainingMs(2_000))
    }

    @Test
    fun showsAgainOnANewOnAfterAnOff() {
        notice.update(true, 1_000)
        notice.update(false, 10_000)
        notice.update(true, 20_000)
        assertEquals(6_000L, notice.remainingMs(20_000))
    }
}
