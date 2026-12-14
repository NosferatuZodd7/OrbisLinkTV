// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.session

import io.github.nosferatuzodd7.orbislinktv.ui.theme.Appearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PreviewStoreTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun theGamesIconComesFirstThenTheLastScreenThenTheArt() {
        assertEquals(TilePicture.GameIcon, tilePicture(hasIcon = true, hasLastScreen = true))
        assertEquals(TilePicture.LastScreen, tilePicture(hasIcon = false, hasLastScreen = true))
        assertEquals(TilePicture.Art, tilePicture(hasIcon = false, hasLastScreen = false))
    }

    @Test
    fun aFrameIsNeverKeptDuringOrJustAfterProtectedContent() {
        assertTrue(mayKeepFrame(blockedNow = false, lastBlockedAtMs = null, nowMs = 5_000))
        assertFalse(mayKeepFrame(blockedNow = true, lastBlockedAtMs = null, nowMs = 5_000))
        assertFalse(mayKeepFrame(blockedNow = false, lastBlockedAtMs = 1_000, nowMs = 1_000 + PROTECTED_WINDOW_MS - 1))
        assertTrue(mayKeepFrame(blockedNow = false, lastBlockedAtMs = 1_000, nowMs = 1_000 + PROTECTED_WINDOW_MS))
    }

    // One file per console and per title id, named from letters and digits only: never a path from what a console says.
    @Test
    fun fileNamesComeFromTheIdsLettersAndDigits() {
        val store = PreviewStore(temp.root)
        assertEquals("screen-A1B2C3D4E5F6.webp", store.snapshot("a1b2c3d4e5f6").name)
        assertEquals("screen-ETC.webp", store.snapshot("../etc/").name)
        assertEquals("icon-CUSA00001.png", store.icon("CUSA00001")!!.name)
        assertNull(store.icon("../CUSA00001"))
        assertNull(store.icon(null))
    }

    @Test
    fun turningTheSettingOffDeletesEveryLastScreenAndKeepsTheIcons() {
        val store = PreviewStore(temp.root)
        store.saveIcon("CUSA00001", byteArrayOf(1))
        listOf("A1", "B2").forEach { store.snapshot(it).writeBytes(byteArrayOf(2)) }

        store.onAppearanceChange(Appearance(saveLastScreen = true), Appearance(saveLastScreen = true))
        assertTrue(store.snapshot("A1").exists())

        store.onAppearanceChange(Appearance(saveLastScreen = true), Appearance(saveLastScreen = false))
        assertFalse(store.snapshot("A1").exists())
        assertFalse(store.snapshot("B2").exists())
        assertTrue(store.icon("CUSA00001")!!.exists())
    }

    @Test
    fun forgetDeletesThatConsolesLastScreenOnly() {
        val store = PreviewStore(temp.root)
        listOf("A1", "B2").forEach { store.snapshot(it).apply { parentFile!!.mkdirs() }.writeBytes(byteArrayOf(2)) }
        store.deleteSnapshot("a1")
        assertFalse(store.snapshot("A1").exists())
        assertTrue(store.snapshot("B2").exists())
    }
}
