// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Expected values from chiaki-ng's scripts/psn-account-id.py: base64(user_id.to_bytes(8, "little")).
class AccountIdTest {
    private fun parse(text: String) = AccountId.parse(text).getOrThrow()

    private fun fails(text: String) =
        assertTrue(text, AccountId.parse(text).exceptionOrNull() is RegistrationException.InvalidAccountId)

    @Test
    fun `all three forms read as the same number`() {
        for (text in listOf("1234567890123456789", "0x112210F47DE98115", "112210f47de98115", "FYHpffQQIhE=")) {
            val id = parse(text)
            assertEquals(text, "FYHpffQQIhE=", id.base64)
            assertEquals(text, "112210F47DE98115", id.hex)
            assertEquals(text, "1234567890123456789", id.decimal)
        }
    }

    @Test
    fun `bytes are little-endian`() {
        assertArrayEquals(
            byteArrayOf(0x15, 0x81.toByte(), 0xE9.toByte(), 0x7D, 0xF4.toByte(), 0x10, 0x22, 0x11),
            parse("1234567890123456789").bytes(),
        )
    }

    @Test
    fun `numbers above Long MAX are unsigned, not negative`() {
        val id = parse("18364758544493064720")
        assertEquals("FEDCBA9876543210", id.hex)
        assertEquals("EDJUdpi63P4=", id.base64)
        assertEquals(id, parse("EDJUdpi63P4="))
    }

    @Test
    fun `spaces, separators and url-safe base64 are tolerated`() {
        assertEquals(parse("1234567890123456789"), parse(" 1234 5678 9012 3456 789 "))
        assertEquals(parse("0x112210F47DE98115"), parse("11:22:10:F4:7D:E9:81:15"))
        assertEquals(parse("EDJUdpi63P4="), parse("EDJUdpi63P4=".replace('+', '-').replace('/', '_')))
    }

    @Test
    fun `sixteen digits are decimal unless written with 0x`() {
        assertEquals("1234567890123456", parse("1234567890123456").decimal)
        assertEquals("1234567890123456", parse("0x1234567890123456").hex)
    }

    @Test
    fun `wrong input is refused with a reason`() {
        fails("")
        fails("   ")
        fails("18446744073709551616") // 2^64
        fails("0x12345") // too short
        fails("0x112210F47DE9811G")
        fails("AAAAAAAAAA==") // base64 of 7 bytes
        fails("my-psn-name")
        fails("+12210F47DE98115")
    }

    @Test
    fun `a 32 hex digit OpenPSID is refused as not an account id`() {
        for (text in listOf("0123456789ABCDEF0123456789ABCDEF", "0x0123456789abcdef0123456789abcdef")) {
            val e = AccountId.parse(text).exceptionOrNull()
            assertTrue(text, e is RegistrationException.InvalidAccountId)
            assertTrue(text, e!!.message!!.contains("OpenPSID"))
        }
    }

    @Test
    fun `toString does not show the ID`() {
        assertTrue("1234567890123456789" !in parse("1234567890123456789").toString())
    }
}
