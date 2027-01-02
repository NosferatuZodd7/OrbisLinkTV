// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class SceneSourcesTest {
    private val sources = File("src/main/cpp/scenes/orbislink/ascii")

    /**
     * These files are OrbisLink's (src/orbislink/ascii in its repository, from the commit 39e4ecad) and are not edited here: a
     * change is made and tested there, then copied whole, with the new numbers.
     */
    @Test
    fun theEngineIsOrbisLinksFileForFile() {
        val expected = mapOf(
            "ascii_scene.cpp" to "9f648804853c1d1704fca3a5231b998bbde528d46702be07fa6d6a8648e12d4e",
            "ascii_scene.h" to "c4876b636021fec09b268604915d65a4fb9514c13c99eb4641956670905c802b",
            "bloom.cpp" to "8b3d178d290ca4b5c29065bf999529e2b763299105afcea699ae07329ae9c1e9",
            "bonfire.cpp" to "39b3bef6934d10464d59f03ce29ac4650de9552becb41e959c310b8dcec31d79",
            "scene_tools.h" to "3664d7f30dbcc50f2036d4d92596325d86c31fc3240ad072ab53186af2cbb36c",
        )
        assertEquals(expected, sources.listFiles()!!.associate { file ->
            file.name to MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        })
    }

    /** As ChiakiNativeTest: a name that differs would only be known on a TV. */
    @Test
    fun everyNativeFunctionIsInTheLibrarysSource() {
        val asked = Regex("external fun (\\w+)").findAll(File("src/main/java/io/github/nosferatuzodd7/orbislinktv/remoteplay/scene/AsciiScene.kt").readText())
        val made = File("src/main/cpp/scenes/scenes-jni.cpp").readText()
        assertTrue("#define SCENE(name) Java_${SceneNative::class.java.name.replace('.', '_')}_##name" in made)
        assertEquals(asked.map { it.groupValues[1] }.toSet(), Regex("JNICALL SCENE\\((\\w+)\\)").findAll(made).map { it.groupValues[1] }.toSet())
    }

    @Test
    fun aMachineWithoutTheLibraryHasNoScene() = assertEquals(null, AsciiScene.make("bonfire", 2, 2, ByteArray(95), 1, 1))
}
