// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.DataInputStream
import java.io.File

/**
 * scripts/make-promo-assets.py's output: the QR, version 4 (33 modules) and a 4-module quiet zone, 1 px per module; and
 * the PC app's mark, the OrbisLink logo rendered at 512 px by branding/logo (drawn at 112 dp, 448 px at xxxhdpi).
 */
class PromoAssetsTest {
    @Test
    fun theQrIsOnePixelPerModuleWithItsQuietZone() {
        DataInputStream(File("src/main/res/drawable-nodpi/promo_pc_qr.png").inputStream()).use { png ->
            png.skipBytes(16) // signature, IHDR length and type
            val expected = 4 * 4 + 17 + 2 * 4
            assertEquals(expected, png.readInt())
            assertEquals(expected, png.readInt())
        }
    }

    @Test
    fun thePcMarkIsTheOrbisLinkLogoAt512() {
        assertArrayEquals(
            "drawable-nodpi/orbislink_pc_mark.png is not branding/logo/orbislink-logo-512.png",
            File("../branding/logo/orbislink-logo-512.png").readBytes(),
            File("src/main/res/drawable-nodpi/orbislink_pc_mark.png").readBytes(),
        )
    }
}
