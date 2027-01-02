// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.scene

import org.junit.Assert.assertEquals
import org.junit.Test

class SceneCeilingTest {
    private fun SceneCeiling.draw(pictures: Int, ms: Float) = repeat(pictures) { drew(ms) }

    @Test
    fun aSceneWithinAThirdOfItsIntervalKeepsItsRate() {
        val fire = SceneCeiling(30)
        fire.draw(400, 11f) // a third of 33.3 ms is 11.1
        assertEquals(30, fire.perSecond)
    }

    @Test
    fun overItFor40PicturesASceneSlowsDownAndThenStops() {
        val fire = SceneCeiling(30)
        fire.draw(39, 30f)
        assertEquals(30, fire.perSecond)
        fire.draw(1, 30f)
        assertEquals(20, fire.perSecond)
        fire.draw(40, 30f) // over 16.7
        assertEquals(12, fire.perSecond)
        fire.draw(40, 30f) // over 27.8
        assertEquals(0, fire.perSecond)
        fire.draw(40, 1f)
        assertEquals("the still picture stays", 0, fire.perSecond)
    }

    @Test
    fun aSlowerRateGivesMoreTime() {
        val rose = SceneCeiling(24)
        rose.draw(40, 15f) // over 13.9, under 16.7
        assertEquals(20, rose.perSecond)
        rose.draw(400, 15f)
        assertEquals(20, rose.perSecond)
    }

    @Test
    fun aFewSlowPicturesChangeNothing() {
        val fire = SceneCeiling(30)
        repeat(10) {
            fire.draw(4, 60f)
            fire.draw(36, 1f)
        }
        assertEquals(30, fire.perSecond)
    }
}
