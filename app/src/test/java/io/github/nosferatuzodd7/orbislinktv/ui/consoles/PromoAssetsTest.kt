// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.DataInputStream
import java.io.File

/** The QR made by scripts/make-promo-assets.py: version 4 (33 modules) and a 4-module quiet zone, 1 px per module. */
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
}
