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
     * These files are OrbisLink's (src/orbislink/ascii in its repository, from the commit 8c5cf265) and are not edited here: a
     * change is made and tested there, then copied whole, with the new numbers.
     */
    @Test
    fun theEngineIsOrbisLinksFileForFile() {
        val expected = mapOf(
            "ascii_scene.cpp" to "01467e2ed00f1ebc276eaa35239bb2c54b119cd34ee9b4231d0f85fac643588f",
            "ascii_scene.h" to "2dc809779566ae2a29d3c45583d37af49baf7faabf084e5e3fac01cf49b546ef",
            "bloom.cpp" to "d09d401666f50e1c72a86a232b0c0609a9993be439c13c80421c5d59df205cad",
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
