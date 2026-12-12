// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

/**
 * Entering the SAS / confirmation code (REGISTRATION_TRANSFER.md §5.6): strip ASCII spaces, require exactly
 * [digits] ASCII digits, then compare in constant time. The TV uses this for the 4-digit confirmation code.
 */
internal object TransferCodes {
    enum class Verdict { MATCH, WRONG, MALFORMED }

    const val SAS_DIGITS = 6
    const val CONF_DIGITS = 4

    fun check(typed: String, expected: String, digits: Int): Verdict {
        val stripped = typed.filter { it != ' ' } // only U+0020; any other space character is malformed
        if (stripped.length != digits || stripped.any { it !in '0'..'9' }) return Verdict.MALFORMED
        return if (constantTimeEquals(stripped, expected)) Verdict.MATCH else Verdict.WRONG
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }
}
