package io.github.nosferatuzodd7.orbislinktv.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloaderTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun followsRedirectsOnlyBetweenAllowedHosts() {
        val web = FakeWeb()
            .redirect("https://github.com/r/a.apk", "https://release-assets.githubusercontent.com/x?sig=1")
            .body("https://release-assets.githubusercontent.com/x?sig=1", "payload")
        assertEquals("payload", web.downloader.text("https://github.com/r/a.apk"))

        val evil = FakeWeb().redirect("https://github.com/r/a.apk", "https://example.com/a.apk")
        assertEquals(Failure.HOST_NOT_ALLOWED, assertThrows(UpdateException::class.java) { evil.downloader.text("https://github.com/r/a.apk") }.failure)
        assertEquals(listOf("https://github.com/r/a.apk"), evil.asked) // the other host is never contacted
    }

    @Test
    fun refusesPlainHttpAndUnknownHosts() {
        val web = FakeWeb().body("http://github.com/a", "x").body("https://example.com/a", "x")
        listOf("http://github.com/a", "https://example.com/a").forEach {
            assertEquals(Failure.HOST_NOT_ALLOWED, assertThrows(UpdateException::class.java) { web.downloader.text(it) }.failure)
        }
        assertEquals(emptyList<String>(), web.asked)
        // A redirect down to http is refused too.
        val down = FakeWeb().redirect("https://github.com/a", "http://github.com/a")
        assertEquals(Failure.HOST_NOT_ALLOWED, assertThrows(UpdateException::class.java) { down.downloader.text("https://github.com/a") }.failure)
    }

    @Test
    fun stopsRedirectLoopsAndHttpErrors() {
        val loop = FakeWeb().redirect("https://github.com/a", "https://github.com/a")
        assertEquals(Failure.NETWORK, assertThrows(UpdateException::class.java) { loop.downloader.text("https://github.com/a") }.failure)
        val missing = FakeWeb()
        assertEquals(Failure.NETWORK, assertThrows(UpdateException::class.java) { missing.downloader.text("https://api.github.com/x") }.failure)
    }

    @Test
    fun hashesWhatItWritesAndKeepsNoPartialFile() {
        val bytes = ByteArray(200_000) { (it % 251).toByte() }
        val web = FakeWeb().body("https://github.com/a.apk", bytes)
        val dest = tmp.newFolder().resolve("update.apk")
        val got = web.downloader.file("https://github.com/a.apk", dest, maxSize = bytes.size.toLong())
        assertEquals(sha256(bytes), got.sha256)
        assertEquals(bytes.size.toLong(), got.size)
        assertEquals(bytes.toList(), dest.readBytes().toList())

        val small = tmp.newFolder().resolve("update.apk")
        assertEquals(Failure.TOO_LARGE, assertThrows(UpdateException::class.java) { web.downloader.file("https://github.com/a.apk", small, maxSize = 1000) }.failure)
        assertFalse(small.exists())
        assertFalse(java.io.File(small.path + ".part").exists())
    }

    // The Store's downloads: a file named by a signed list may be on any host, never over plain http.
    @Test
    fun anOpenBodyIsReadInRangesFromAnyHostOverHttpsOnlyWithItsOwnUserAgent() {
        val web = FakeWeb().body("https://files.example.com/a.zip", "0123456789").redirect("https://files.example.com/b", "http://files.example.com/a.zip")
        val store = Downloader(allowedHosts = null, userAgent = "OrbisLink TV/0.0.0", open = web::open)
        store.body("https://files.example.com/a.zip", range = "7-").use {
            assertEquals("789", it.input.readBytes().decodeToString())
            assertEquals(10L, it.total) // the file's size, not the range's
        }
        store.body("https://files.example.com/a.zip").use { assertEquals(10L, it.total) }
        assertEquals(setOf("OrbisLink TV/0.0.0"), web.agents.toSet())
        assertEquals(Failure.HOST_NOT_ALLOWED, assertThrows(UpdateException::class.java) { store.body("https://files.example.com/b") }.failure)
        assertEquals(404, assertThrows(UpdateException::class.java) { store.body("https://files.example.com/none") }.status)
    }

    @Test
    fun textHasALimit() {
        val web = FakeWeb().body("https://api.github.com/big", "x".repeat(2000))
        assertEquals(Failure.TOO_LARGE, assertThrows(UpdateException::class.java) { web.downloader.text("https://api.github.com/big", limit = 1000) }.failure)
    }
}
