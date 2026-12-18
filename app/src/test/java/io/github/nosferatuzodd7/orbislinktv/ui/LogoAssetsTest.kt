// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

/**
 * The logo's single source is branding/logo: every size there is rendered natively from the vector master by
 * `node generator/build.js`. The app's launcher layers, banner and logos are byte-for-byte copies of those renders
 * (never resized here), and every PNG carries only the IHDR, IDAT and IEND chunks.
 */
class LogoAssetsTest {
    private val logo = File("../branding/logo")
    private val res = File("src/main/res")

    /** App resource (under res) to its render in branding/logo. */
    private val copies: Map<String, String> = buildMap {
        for ((density, px) in listOf("mdpi" to 108, "hdpi" to 162, "xhdpi" to 216, "xxhdpi" to 324, "xxxhdpi" to 432)) {
            put("mipmap-$density/ic_launcher_foreground.png", "orbislinktv-adaptive-foreground-$px.png")
            put("mipmap-$density/ic_launcher_monochrome.png", "variants/orbislinktv-mono-adaptive-$px.png")
        }
        for ((density, size) in listOf("mdpi" to "320x180", "hdpi" to "480x270", "xhdpi" to "640x360", "xxhdpi" to "960x540")) {
            put("drawable-$density/banner.png", "orbislinktv-banner-$size.png")
        }
        // Drawn at a fixed dp size: one native render per density (1, 1.5, 2, 3, 4 x the dp size).
        for ((name, source) in listOf("orbislinktv_logo_36dp" to "orbislinktv", "orbislinktv_logo_80dp" to "orbislinktv",
            "orbislink_pc_mark_112dp" to "orbislink", "orbislink_pc_mark_56dp" to "orbislink")) {
            val dp = name.substringAfterLast('_').removeSuffix("dp").toInt()
            for ((density, halves) in listOf("mdpi" to 2, "hdpi" to 3, "xhdpi" to 4, "xxhdpi" to 6, "xxxhdpi" to 8)) {
                put("drawable-$density/$name.png", "$source-logo-${dp * halves / 2}.png")
            }
        }
    }

    @Test
    fun everyLogoAssetIsTheGeneratorsRender() {
        for ((target, source) in copies) {
            assertArrayEquals(
                "app/src/main/res/$target is not branding/logo/$source: copy it there",
                File(logo, source).readBytes(),
                File(res, target).readBytes(),
            )
        }
        assertArrayEquals(
            "docs/branding/orbislinktv-logo-512.png is not branding/logo/orbislinktv-logo-512.png",
            File(logo, "orbislinktv-logo-512.png").readBytes(),
            File("../docs/branding/orbislinktv-logo-512.png").readBytes(),
        )
    }

    @Test
    fun logoPngsCarryOnlyTheCriticalChunks() {
        val pngs = logo.walkTopDown().onEnter { it.name != "generator" }.filter { it.extension == "png" }.toList() +
            copies.keys.map { File(res, it) }
        assertTrue("no PNGs in ${logo.absolutePath}", pngs.size > copies.size)
        for (png in pngs) assertEquals(png.path, setOf("IHDR", "IDAT", "IEND"), chunks(png))
    }

    private fun chunks(png: File): Set<String> {
        val bytes = ByteBuffer.wrap(png.readBytes())
        var at = 8 // after the signature
        return buildSet {
            while (at < bytes.limit()) {
                add(String(bytes.array(), at + 4, 4, Charsets.US_ASCII))
                at += 12 + bytes.getInt(at) // length, type, data, CRC
            }
        }
    }
}
