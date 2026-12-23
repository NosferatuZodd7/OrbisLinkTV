// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The Trophy Vault's PS5 reader is in test builds only (docs/design.md, "Trophy Vault"). Off by default, and the build
 * script, which decides it, refuses it in a stable release. What the vault does without it: `Ps5TrophiesTest` in :trophies.
 */
class Ps5TrophiesGateTest {
    // Gradle runs unit tests from the module's folder.
    private val script = File("build.gradle.kts").readText()

    @Test
    fun aDefaultBuildDoesNotHaveThePs5Reader() {
        assertFalse("this test build must not set -PexperimentalTransfer", BuildConfig.PS5_TROPHIES_ENABLED)
    }

    @Test
    fun onlyTheTwoExperimentSwitchesTurnItOnOnePerBuildType() {
        val buildTypes = script.substringAfter("    buildTypes {\n").substringBefore("    buildFeatures {\n")
        fun switches(of: String) = Regex(""""PS5_TROPHIES_ENABLED", (.+)\)""").findAll(of).map { it.groupValues[1] }.toList()
        assertEquals(listOf("experimentalTransfer.toString()"), switches(buildTypes.substringBefore("        release {\n")))
        assertEquals(listOf("transferInPrerelease.toString()"), switches(buildTypes.substringAfter("        release {\n")))
        assertEquals(2, switches(script).size)
    }

    @Test
    fun theBuildRefusesTheReleaseSwitchOnAStableTagAndTheDebugSwitchOnAnyTag() {
        assertTrue("check(releaseTag == null || !experimentalTransfer)" in script)
        val allowed = Regex("""check\(!transferInPrerelease \|\| releaseTag\?\.let \{ Regex\("{3}(.+?)"{3}\)\.matches\(it\) \} == true\)""")
            .find(script)!!.groupValues[1].toRegex()
        assertTrue(allowed.matches("v1.2.3-dev.4"))
        assertFalse(allowed.matches("v1.2.3"))
    }
}
