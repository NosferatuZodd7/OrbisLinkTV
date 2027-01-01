// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

class GameIconTest {
    private class FakeTransport(private val files: Map<String, ByteArray>) : PayloadTransport {
        val asked = mutableListOf<String>()
        override fun list(dir: String, maxBytes: Int) = emptyList<FtpEntry>()
        override fun fetch(path: String, maxBytes: Int): ByteArray {
            asked += path
            return files[path] ?: throw IOException("550 $path")
        }
        override fun store(path: String, bytes: ByteArray) = Unit
        override fun delete(path: String) = Unit
        override fun rename(from: String, to: String) = Unit
    }

    private val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10)

    @Test
    fun `the path is the console's appmeta folder, only for a real title id`() {
        assertEquals("/user/appmeta/CUSA00001/icon0.png", GameIcon.path("CUSA00001"))
        assertEquals("/user/appmeta/PPSA01325/icon0.png", GameIcon.path("PPSA01325"))
        assertNull(GameIcon.path("../../etc"))
        assertNull(GameIcon.path("cusa00001"))
        assertNull(GameIcon.path("CUSA0001"))
    }

    @Test
    fun `fetch returns a PNG and nothing else, and never asks for a bad id`() {
        val ftp = FakeTransport(mapOf("/user/appmeta/CUSA00001/icon0.png" to png, "/user/appmeta/CUSA00002/icon0.png" to "html".toByteArray()))
        assertArrayEquals(png, GameIcon.fetch(ftp, "CUSA00001"))
        assertNull(GameIcon.fetch(ftp, "CUSA00002")) // not a PNG
        assertNull(GameIcon.fetch(ftp, "PPSA09999")) // a PS5 without it: silently nothing
        assertNull(GameIcon.fetch(ftp, "../x"))
        assertEquals(listOf("/user/appmeta/CUSA00001/icon0.png", "/user/appmeta/CUSA00002/icon0.png", "/user/appmeta/PPSA09999/icon0.png"), ftp.asked)
    }
}
