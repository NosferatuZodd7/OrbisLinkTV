// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** A name a console's FTP server returns is untrusted; it must never reach back out as a path escape. */
class PayloadPathsTest {
    @Test
    fun acceptsPlainSingleSegments() {
        for (name in listOf("goldhen.bin", "kstuff-lite_v1.10.elf", "a.b.c.elf", "name with spaces.elf")) {
            assertTrue(name, PayloadPaths.safeName(name))
        }
    }

    @Test
    fun rejectsEscapesSeparatorsAndControlCharacters() {
        for (name in listOf(
            "", ".", "..", "..elf", "a..b", "../etc", "..\\etc",
            "a/b", "a\\b", "/abs", "payload\u0000.elf", "line\nbreak.elf", "tab\tname.elf", "del\u007f.elf",
        )) {
            assertFalse(name, PayloadPaths.safeName(name))
        }
    }

    @Test
    fun aSegmentWithDotsInsideIsOnlyAName() {
        for (name in listOf("Jogo...rom", "a..b", "..elf", "...")) assertTrue(name, PayloadPaths.oneSegment(name))
        for (name in listOf("", ".", "..", "../a", "a/b", "a\\b", "a\u0000", "a\nDELE b", "a\u007f")) assertFalse(name, PayloadPaths.oneSegment(name))
    }

    @Test
    fun normalizeCollapsesSlashesWithoutResolvingDotDot() {
        assertEquals("/data/GoldHEN/payloads", PayloadPaths.normalize("/data//GoldHEN/payloads/"))
        assertEquals("/data/payloads", PayloadPaths.normalize("data/payloads"))
        assertEquals("/", PayloadPaths.normalize(""))
    }

    @Test
    fun childPathJoinsASafeNameAndRefusesAnUnsafeOne() {
        assertEquals("/data/payloads/x.elf", PayloadPaths.childPath("/data/payloads", "x.elf"))
        assertThrows(IllegalArgumentException::class.java) { PayloadPaths.childPath("/data/payloads", "../secret") }
    }
}
