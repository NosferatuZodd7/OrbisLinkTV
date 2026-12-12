// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import java.nio.ByteBuffer
import java.nio.charset.CharsetDecoder
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * The name rules of REGISTRATION_TRANSFER.md §7, shared by the frame names (tv_name, pc_name) and the payload
 * names (console.name, account.name). The category is the receiver's Unicode version ([Character.getType]).
 */
internal object TransferName {
    /** One of the four names, with its UTF-8 byte-length range, whether digits are allowed, and whether it may be empty. */
    enum class Kind(val minBytes: Int, val maxBytes: Int, val allowDigits: Boolean) {
        TV(1, 96, false), PC(1, 96, false), CONSOLE(0, 32, true), ACCOUNT(1, 96, true)
    }

    /** Decodes [bytes] as UTF-8, rejecting any invalid input (no silent replacement), then validates it as [kind]. */
    fun validFromBytes(bytes: ByteArray, kind: Kind): String? {
        if (bytes.size < kind.minBytes || bytes.size > kind.maxBytes) return null
        val decoded = strictDecode(bytes) ?: return null
        return if (isValid(decoded, kind)) decoded else null
    }

    /**
     * Validates an already-decoded name (from the strict JSON parser, which has already rejected lone surrogates).
     * The byte length is the UTF-8 length.
     */
    fun isValidDecoded(name: String, kind: Kind): Boolean {
        val bytes = name.toByteArray(StandardCharsets.UTF_8).size
        if (bytes < kind.minBytes || bytes > kind.maxBytes) return false
        return isValid(name, kind)
    }

    /**
     * Strips the code points §7 forbids (controls, format — includes bidi overrides —, surrogates, private-use,
     * line/paragraph separators, noncharacters) from a possibly-untrusted stored name, for safe one-line display.
     */
    fun sanitize(name: String): String {
        val sb = StringBuilder(name.length)
        var i = 0
        while (i < name.length) {
            val cp = name.codePointAt(i)
            i += Character.charCount(cp)
            if (isNoncharacter(cp)) continue
            when (Character.getType(cp)) {
                Character.CONTROL.toInt(), Character.FORMAT.toInt(), Character.SURROGATE.toInt(),
                Character.PRIVATE_USE.toInt(), Character.LINE_SEPARATOR.toInt(), Character.PARAGRAPH_SEPARATOR.toInt(),
                -> continue
            }
            sb.appendCodePoint(cp)
        }
        return sb.toString()
    }

    private fun isValid(name: String, kind: Kind): Boolean {
        var hasVisible = false
        var i = 0
        while (i < name.length) {
            val cp = name.codePointAt(i)
            i += Character.charCount(cp)
            if (isNoncharacter(cp)) return false
            when (Character.getType(cp)) {
                Character.CONTROL.toInt(), Character.FORMAT.toInt(), Character.SURROGATE.toInt(),
                Character.PRIVATE_USE.toInt(), Character.LINE_SEPARATOR.toInt(), Character.PARAGRAPH_SEPARATOR.toInt(),
                -> return false
                Character.DECIMAL_DIGIT_NUMBER.toInt(), Character.OTHER_NUMBER.toInt() ->
                    if (!kind.allowDigits) return false
            }
            if (!hasVisible && isVisible(cp)) hasVisible = true
        }
        return name.isEmpty() || hasVisible
    }

    private fun isVisible(cp: Int): Boolean {
        if (cp == 0x115F || cp == 0x1160 || cp == 0x3164 || cp == 0xFFA0 || cp == 0x2800) return false // fillers, Braille blank
        return when (Character.getType(cp)) {
            Character.UNASSIGNED.toInt() -> !isNoncharacter(cp) // may be assigned (and visible) on the peer
            Character.UPPERCASE_LETTER.toInt(), Character.LOWERCASE_LETTER.toInt(), Character.TITLECASE_LETTER.toInt(),
            Character.MODIFIER_LETTER.toInt(), Character.OTHER_LETTER.toInt(),
            Character.DECIMAL_DIGIT_NUMBER.toInt(), Character.LETTER_NUMBER.toInt(), Character.OTHER_NUMBER.toInt(),
            Character.DASH_PUNCTUATION.toInt(), Character.START_PUNCTUATION.toInt(), Character.END_PUNCTUATION.toInt(),
            Character.CONNECTOR_PUNCTUATION.toInt(), Character.OTHER_PUNCTUATION.toInt(),
            Character.INITIAL_QUOTE_PUNCTUATION.toInt(), Character.FINAL_QUOTE_PUNCTUATION.toInt(),
            Character.MATH_SYMBOL.toInt(), Character.CURRENCY_SYMBOL.toInt(), Character.MODIFIER_SYMBOL.toInt(),
            Character.OTHER_SYMBOL.toInt(),
            -> true
            else -> false
        }
    }

    private fun isNoncharacter(cp: Int): Boolean = cp in 0xFDD0..0xFDEF || (cp and 0xFFFF) == 0xFFFE || (cp and 0xFFFF) == 0xFFFF

    private fun strictDecoder(): CharsetDecoder = StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)

    private fun strictDecode(bytes: ByteArray): String? =
        runCatching { strictDecoder().decode(ByteBuffer.wrap(bytes)).toString() }.getOrNull()
}
