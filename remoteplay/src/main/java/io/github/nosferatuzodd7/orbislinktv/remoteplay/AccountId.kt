// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay

import java.util.Base64

/**
 * The PSN account ID, ported from OrbisLink (beta) stream/account_id.cpp. It is one 64-bit number written three ways:
 * [decimal] (the PSN `user_id`, digits only: the easiest to type with a TV remote), [hex] (16 digits, most significant
 * byte first, as console tools show it) and [base64] (its 8 bytes little-endian, the only form Remote Play takes; the
 * byte order comes from chiaki-ng's scripts/psn-account-id.py). Not a secret, but personal: no logging.
 */
class AccountId private constructor(private val value: Long) {
    val base64: String get() = Base64.getEncoder().encodeToString(bytes())
    val hex: String get() = "%016X".format(value)
    val decimal: String get() = java.lang.Long.toUnsignedString(value)

    /** The 8 bytes chiaki sends, little-endian. */
    internal fun bytes() = ByteArray(8) { (value ushr (it * 8)).toByte() }

    override fun equals(other: Any?) = other is AccountId && other.value == value
    override fun hashCode() = value.hashCode()
    override fun toString() = "AccountId(<redacted>)"

    companion object {
        /**
         * Reads any of the three forms; spaces anywhere are ignored. All digits is decimal (the form PSN gives), even
         * at 16 digits: write "0x" in front to force hexadecimal. Fails with [RegistrationException.InvalidAccountId].
         */
        fun parse(text: String): Result<AccountId> {
            val cleaned = text.filterNot { it.isWhitespace() }
            val explicitHex = cleaned.length > 2 && cleaned[0] == '0' && (cleaned[1] == 'x' || cleaned[1] == 'X')
            val value = when {
                cleaned.isEmpty() -> return invalid("The PSN account ID is missing.")
                !explicitHex && cleaned.length == 12 && cleaned.endsWith('=') && cleaned.dropLast(1).all(::isBase64Char) ->
                    fromBase64(cleaned) ?: return invalid(
                        "This looks like base64 but does not decode to 8 bytes. Check that you copied the whole account ID.",
                    )
                !explicitHex && cleaned.all { it in '0'..'9' } ->
                    cleaned.toULongOrNull()?.toLong() ?: return invalid("That number is too large to be an account ID.")
                else -> {
                    val digits = (if (explicitHex) cleaned.substring(2) else cleaned).filterNot { it == ':' || it == '-' }
                    val allHex = digits.isNotEmpty() && digits.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' }
                    when {
                        allHex && digits.length == 16 -> digits.toULongOrNull(16)?.toLong()
                            ?: return invalid("That is not a valid 16-digit hexadecimal account ID.")
                        // An OpenPSID is the console's own 16-byte identifier (32 hex digits), not the account ID.
                        allHex && digits.length == 32 -> return invalid(
                            "That looks like an OpenPSID (the console's own identifier, 32 hexadecimal digits), not an " +
                                "account ID. The account ID is 16 hexadecimal digits (OrbisLink on the PC calls it the PSID).",
                            openPsid = true,
                        )
                        else -> return invalid(
                            "This is not an account ID. Type the decimal number, the 16 hexadecimal digits or the 12 base64 characters.",
                        )
                    }
                }
            }
            return Result.success(AccountId(value))
        }

        internal fun fromBytes(bytes: ByteArray): AccountId {
            require(bytes.size == 8)
            return AccountId(bytes.foldIndexed(0L) { i, acc, b -> acc or ((b.toLong() and 0xff) shl (i * 8)) })
        }

        private fun invalid(message: String, openPsid: Boolean = false) =
            Result.failure<AccountId>(RegistrationException.InvalidAccountId(message, openPsid))

        private fun isBase64Char(c: Char) = c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c in "+/-_"

        private fun fromBase64(text: String): Long? {
            val bytes = runCatching { Base64.getDecoder().decode(text.replace('-', '+').replace('_', '/')) }.getOrNull()
            return bytes?.takeIf { it.size == 8 }?.let { fromBytes(it).value }
        }
    }
}
