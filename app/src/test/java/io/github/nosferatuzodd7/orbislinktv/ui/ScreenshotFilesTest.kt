// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/** docs/screenshots: no two files the same picture, which is what a shot that never reached its screen leaves behind. */
class ScreenshotFilesTest {
    @Test
    fun noTwoScreenshotsAreTheSameImage() {
        val dir = File("../docs/screenshots")
        val pngs = dir.listFiles { f -> f.extension == "png" }.orEmpty()
        assertTrue("no screenshots in ${dir.absolutePath}", pngs.isNotEmpty())
        val md5 = MessageDigest.getInstance("MD5")
        val same = pngs.groupBy { md5.digest(it.readBytes()).joinToString("") { b -> "%02x".format(b) } }
            .values.filter { it.size > 1 }.map { group -> group.map { it.name }.sorted() }
        assertTrue("identical screenshots: $same", same.isEmpty())
    }
}
