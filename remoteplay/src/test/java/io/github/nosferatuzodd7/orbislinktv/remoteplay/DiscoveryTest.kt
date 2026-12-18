// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Inet4Address
import java.net.InetAddress

class DiscoveryTest {
    private fun ip(text: String) = InetAddress.getByName(text) as Inet4Address

    private fun fields(vararg values: String?) = values.map { it?.toByteArray(Charsets.UTF_8) }.toTypedArray()

    @Test
    fun `consoles keep any Unicode name, emoji included`() {
        val consoles = consolesFrom(
            fields("1122334455AA", "Sala 🎮 PS5", "192.0.2.20", "ready", "1", "09000000", "Astro Bot", "PPSA01325") +
                fields("AABBCCDDEEFF", "Quarto", "192.0.2.21", "standby", "0", "08000000", null, null),
        )

        assertEquals(
            listOf(
                Console("1122334455AA", "Sala 🎮 PS5", "192.0.2.20", ConsoleState.Ready, true, "09000000", "Astro Bot", "PPSA01325"),
                Console("AABBCCDDEEFF", "Quarto", "192.0.2.21", ConsoleState.Standby, false, "08000000", null, null),
            ),
            consoles,
        )
    }

    @Test
    fun `missing or odd fields do not crash`() {
        val console = consolesFrom(fields(null, null, null, "bogus", null, null, "", "")).single()
        assertEquals(ConsoleState.Unknown, console.state)
        assertEquals("", console.name)
        assertNull(console.runningAppName)
        // An incomplete trailing record is ignored, not read past the end.
        assertEquals(1, consolesFrom(fields(null, null, null, null, null, null, null, null, "extra")).size)
        // Invalid UTF-8 becomes U+FFFD instead of throwing.
        val bad = arrayOf<ByteArray?>(null, byteArrayOf(0xff.toByte()), null, null, null, null, null, null)
        assertEquals("�", consolesFrom(bad).single().name)
    }

    @Test
    fun `a home network gets its broadcast and every other host`() {
        val targets = lanTargets(listOf(ip("10.0.0.10") to 24))
        assertEquals(listOf("255.255.255.255", "10.0.0.255"), targets.broadcasts)
        assertEquals(253, targets.hosts.size)
        assertEquals("10.0.0.1", targets.hosts.first())
        assertEquals("10.0.0.254", targets.hosts.last())
        assertTrue("10.0.0.10" !in targets.hosts)
    }

    @Test
    fun `Ethernet and Wi-Fi together are both asked`() {
        val targets = lanTargets(listOf(ip("10.0.1.10") to 24, ip("10.0.0.5") to 24))
        assertEquals(listOf("255.255.255.255", "10.0.1.255", "10.0.0.255"), targets.broadcasts)
        assertTrue("10.0.0.7" in targets.hosts && "10.0.1.7" in targets.hosts)
    }

    @Test
    fun `large, public, link-local and point-to-point networks are not swept`() {
        val targets = lanTargets(
            listOf(
                ip("10.1.2.3") to 16, // too large: broadcast only
                ip("203.0.113.5") to 24, // not private: broadcast only
                ip("169.254.3.4") to 16, // link-local: nothing
                ip("100.64.0.1") to 32, // VPN-style /32: nothing
            ),
        )
        assertEquals(listOf("255.255.255.255", "10.1.255.255", "203.0.113.255"), targets.broadcasts)
        assertTrue(targets.hosts.isEmpty())
    }

    @Test
    fun `host sweep is capped`() {
        assertEquals(509, lanTargets(listOf(ip("10.0.0.1") to 23)).hosts.size)
        assertEquals(10, lanTargets(listOf(ip("10.0.0.1") to 23), maxHosts = 10).hosts.size)
    }

    @Test
    fun `no interface still broadcasts`() {
        val targets = lanTargets(emptyList())
        assertEquals(listOf("255.255.255.255"), targets.broadcasts)
        assertTrue(targets.hosts.isEmpty())
    }
}

class ChiakiNativeTest {
    @Test
    fun `native method names match the C symbols`() {
        // Loaded without running its init block, which needs the .so.
        val type = Class.forName(ChiakiNative::class.java.name, false, javaClass.classLoader)
        val natives = type.declaredMethods.filter { java.lang.reflect.Modifier.isNative(it.modifiers) }.map { it.name }
        // chiaki-jni.c and session-jni.c define Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_<name>.
        assertEquals(
            setOf(
                "libInit", "discoveryProbe", "discoveryScan", "register", "wakeup",
                "sessionCreate", "sessionStart", "sessionClose", "sessionSetSurface", "sessionSetControllerState", "sessionStats",
                "sessionGotoBed", "sessionSetMuted", "sessionSetLoginPin", "sessionSetMicrophone", "sessionMicFrame",
            ),
            natives.toSet(),
        )
    }
}
