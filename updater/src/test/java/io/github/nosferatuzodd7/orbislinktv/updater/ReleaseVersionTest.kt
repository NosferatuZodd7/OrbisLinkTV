package io.github.nosferatuzodd7.orbislinktv.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Properties

class ReleaseVersionTest {
    @Test
    fun parsesBothTagShapes() {
        assertEquals(ReleaseVersion(1, 2, 3, null), ReleaseVersion.parse("v1.2.3"))
        assertEquals(ReleaseVersion(1, 2, 3, null), ReleaseVersion.parse("1.2.3"))
        assertEquals(ReleaseVersion(0, 1, 0, 17), ReleaseVersion.parse("v0.1.0-dev.17"))
    }

    @Test
    fun refusesEverythingElse() {
        listOf("", "v1.2", "v1.2.3-beta.1", "v1.2.3-dev", "v1.2.3-dev.x", "1.2.3.4", "latest", "V1.2.3")
            .forEach { assertNull(it, ReleaseVersion.parse(it)) }
        // Surrounding blanks are tolerated, nothing else.
        assertEquals(ReleaseVersion(1, 2, 3, null), ReleaseVersion.parse(" v1.2.3 "))
    }

    @Test
    fun ordersDevBuildsNumericallyAndBeforeTheirStable() {
        val order = listOf("v0.9.9", "v1.0.0-dev.9", "v1.0.0-dev.10", "v1.0.0", "v1.0.1-dev.1", "v1.1.0")
            .map { ReleaseVersion.parse(it)!! }
        assertEquals(order, order.shuffled(java.util.Random(7)).sorted())
    }

    @Test
    fun versionCodeFollowsAdr0003() {
        assertEquals(1_02_03_9999, ReleaseVersion.parse("v1.2.3")!!.versionCode)
        assertEquals(1_02_03_0017, ReleaseVersion.parse("v1.2.3-dev.17")!!.versionCode)
        assertEquals(10_000, ReleaseVersion.parse("v0.0.1-dev.0")!!.versionCode)
        // The largest allowed still fits in an Int.
        assertEquals(20_99_99_9999, ReleaseVersion.parse("v20.99.99")!!.versionCode)
        // Codes keep the version order.
        val codes = listOf("v1.0.0-dev.9998", "v1.0.0", "v1.0.1-dev.0").map { ReleaseVersion.parse(it)!!.versionCode!! }
        assertTrue(codes == codes.sorted())
    }

    @Test
    fun versionCodeIsNullOutOfRange() {
        assertNull(ReleaseVersion.parse("v21.0.0")!!.versionCode)
        assertNull(ReleaseVersion.parse("v1.100.0")!!.versionCode)
        assertNull(ReleaseVersion.parse("v1.0.100")!!.versionCode)
        assertNull(ReleaseVersion.parse("v1.0.0-dev.9999")!!.versionCode)
    }

    @Test
    fun theFirstBuildOfThisVersionUpdatesTheLastPublishedOne() {
        // The Release workflow tags vVERSION_NAME-dev.<run number>; a new repository starts its run numbers at 1.
        val version = File("../gradle.properties").inputStream().use { Properties().apply { load(it) } }.getProperty("VERSION_NAME")
        val first = ReleaseVersion.parse("v$version-dev.1")!!.versionCode!!
        val lastPublished = ReleaseVersion.parse("v0.1.0-dev.7")!!.versionCode!!
        assertTrue("$first must be above $lastPublished", first > lastPublished)
    }
}
