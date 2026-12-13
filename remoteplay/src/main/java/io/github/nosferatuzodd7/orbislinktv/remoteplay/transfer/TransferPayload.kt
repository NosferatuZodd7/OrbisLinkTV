// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Base64

private class PayloadException : Exception()

private fun fail(): Nothing = throw PayloadException()

/**
 * The PC_SEALED payload (REGISTRATION_TRANSFER.md §8): a strict JSON parser (§8.2) over the TV's own code —
 * org.json is too lenient for the duplicate-member, null, depth, lone-surrogate and exact-integer rules — plus
 * the field conversions of §8.3. [parse] returns null for anything the TV must reject as `invalid_payload`.
 */
internal class TransferPayload private constructor(
    val consoleName: String,
    val hostId: String,
    val ps5: Boolean,
    val target: Int,
    /** The 16 decoded bytes of `regist_key`. Caller zeroes it. */
    val registKey: ByteArray,
    /** The 16 decoded bytes of `rp_key`. Caller zeroes it. */
    val rpKey: ByteArray,
    val rpKeyType: Int,
    val accountName: String,
    val accountId: String,
    val addressHint: String?,
    val passcode: String?,
) {
    companion object {
        private val TARGETS = setOf(800, 900, 1000, 1000000, 1000100)
        private val HOST_ID = Regex("[0-9A-F]{12}")
        private val KEY_HEX = Regex("[0-9a-f]{32}")

        /** Parses the 2048-byte PC_SEALED plaintext; null means reject (`invalid_payload`). */
        fun parse(plaintext: ByteArray): TransferPayload? = try {
            parseOrThrow(plaintext)
        } catch (_: PayloadException) {
            null
        }

        private fun parseOrThrow(plaintext: ByteArray): TransferPayload {
            var end = plaintext.size
            while (end > 0 && plaintext[end - 1] == 0x20.toByte()) end-- // only the padding spaces
            if (end == 0 || plaintext[0] != '{'.code.toByte() || plaintext[end - 1] != '}'.code.toByte()) fail()
            val text = strictUtf8(plaintext, end) ?: fail() // decoded in place; no secret-bearing copy of the plaintext (§9)
            val obj = StrictJson(text).parseDocument() as? JObj ?: fail()
            return fromObject(obj)
        }

        private fun fromObject(obj: JObj): TransferPayload {
            if (obj.int("v") != 1L) fail()
            val console = obj.obj("console")
            val consoleName = console.str("name").also { if (!TransferName.isValidDecoded(it, TransferName.Kind.CONSOLE)) fail() }
            val hostId = console.str("host_id").also { if (!HOST_ID.matches(it)) fail() }
            val target = console.int("target").let { if (it in TARGETS.map(Int::toLong)) it.toInt() else fail() }
            val ps5 = console.bool("ps5")
            if (ps5 != (target >= 1000000)) fail()
            // Decoded key bytes are zeroed if any later field fails validation, so a rejected payload leaves no key behind (§9).
            var registKey: ByteArray? = null
            var rpKey: ByteArray? = null
            var ok = false
            try {
                registKey = decodeRegistKey(console.str("regist_key"))
                rpKey = decodeHexKey(console.str("rp_key"))
                val rpKeyType = console.int("rp_key_type").let { if (it in 0L..0xFFFFFFFFL) it.toInt() else fail() }
                val account = obj.obj("account")
                val accountName = account.str("name").also { if (!TransferName.isValidDecoded(it, TransferName.Kind.ACCOUNT)) fail() }
                val accountId = account.str("id").also { if (!canonicalAccountId(it)) fail() }
                val addressHint = obj.optStr("address_hint")?.also { if (!TransferAddress.validHint(it)) fail() }
                val passcode = obj.optStr("passcode")?.also { if (it.length != 4 || it.any { c -> c !in '0'..'9' }) fail() }
                val payload = TransferPayload(consoleName, hostId, ps5, target, registKey, rpKey, rpKeyType, accountName, accountId, addressHint, passcode)
                ok = true
                return payload
            } finally {
                if (!ok) TransferCrypto.zero(registKey, rpKey)
            }
        }

        private fun decodeHexKey(hex: String): ByteArray {
            if (!KEY_HEX.matches(hex)) fail()
            return ByteArray(16) { ((hex[it * 2].digitToInt(16) shl 4) or hex[it * 2 + 1].digitToInt(16)).toByte() }
        }

        // 32 lowercase hex; the first byte is non-zero and, after the first 0x00, every byte is 0x00 (text then padding).
        private fun decodeRegistKey(hex: String): ByteArray {
            val bytes = decodeHexKey(hex)
            if (bytes[0] == 0.toByte()) fail()
            var seenZero = false
            for (b in bytes) {
                if (b == 0.toByte()) seenZero = true else if (seenZero) fail()
            }
            return bytes
        }

        // base64 (basic alphabet, with padding) of exactly 8 bytes, and canonical: re-encoding gives the same text.
        private fun canonicalAccountId(s: String): Boolean {
            if (s.length != 12 || s.any { it !in "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/=" }) return false
            val bytes = try {
                Base64.getDecoder().decode(s)
            } catch (_: IllegalArgumentException) {
                return false
            }
            return bytes.size == 8 && Base64.getEncoder().encodeToString(bytes) == s
        }

        private fun strictUtf8(bytes: ByteArray, end: Int): String? = runCatching {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes, 0, end)).toString()
        }.getOrNull()
    }

    private sealed interface JVal
    private class JObj(val members: Map<String, JVal>) : JVal {
        fun str(name: String) = (members[name] as? JStr)?.value ?: fail()
        fun optStr(name: String) = members[name]?.let { (it as? JStr)?.value ?: fail() }
        fun int(name: String) = (members[name] as? JNum)?.integer ?: fail()
        fun bool(name: String) = (members[name] as? JBool)?.value ?: fail()
        fun obj(name: String) = members[name] as? JObj ?: fail()
    }
    private class JArr(val items: List<JVal>) : JVal
    private class JStr(val value: String) : JVal
    private class JNum(val integer: Long?) : JVal
    private class JBool(val value: Boolean) : JVal

    /** A strict RFC 8259 parser with the extra §8.2 rules. Rejects null, duplicate names, depth > 4, lone surrogates. */
    private class StrictJson(private val s: String) {
        private var i = 0

        fun parseDocument(): JVal {
            val v = parseValue(1)
            skipWs()
            if (i != s.length) fail() // trailing content after the top-level value
            return v
        }

        private fun parseValue(depth: Int): JVal {
            skipWs()
            return when (peek()) {
                '{' -> parseObject(depth)
                '[' -> parseArray(depth)
                '"' -> JStr(parseString())
                't' -> { literal("true"); JBool(true) }
                'f' -> { literal("false"); JBool(false) }
                else -> parseNumber() // null and every non-number token fail here
            }
        }

        private fun parseObject(depth: Int): JObj {
            if (depth > 4) fail()
            expect('{'); skipWs()
            val members = LinkedHashMap<String, JVal>()
            if (peek() == '}') { i++; return JObj(members) }
            while (true) {
                skipWs()
                if (peek() != '"') fail()
                val key = parseString()
                skipWs(); expect(':')
                val value = parseValue(depth + 1)
                if (members.put(key, value) != null) fail() // duplicate member name after unescaping
                skipWs()
                when (next()) {
                    ',' -> {}
                    '}' -> return JObj(members)
                    else -> fail()
                }
            }
        }

        private fun parseArray(depth: Int): JArr {
            if (depth > 4) fail()
            expect('['); skipWs()
            val items = ArrayList<JVal>()
            if (peek() == ']') { i++; return JArr(items) }
            while (true) {
                items.add(parseValue(depth + 1))
                skipWs()
                when (next()) {
                    ',' -> {}
                    ']' -> return JArr(items)
                    else -> fail()
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) fail()
                val c = s[i++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> parseEscape(sb)
                    c.code < 0x20 -> fail() // unescaped control character
                    else -> sb.append(c)
                }
            }
        }

        private fun parseEscape(sb: StringBuilder) {
            if (i >= s.length) fail()
            when (s[i++]) {
                '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/')
                'b' -> sb.append('\b'); 'f' -> sb.append('\u000C'); 'n' -> sb.append('\n')
                'r' -> sb.append('\r'); 't' -> sb.append('\t')
                'u' -> parseUnicodeEscape(sb)
                else -> fail()
            }
        }

        private fun parseUnicodeEscape(sb: StringBuilder) {
            val hi = hex4()
            if (hi in 0xD800..0xDBFF) { // high surrogate: must be followed by \u low surrogate
                if (i + 1 >= s.length || s[i] != '\\' || s[i + 1] != 'u') fail()
                i += 2
                val lo = hex4()
                if (lo !in 0xDC00..0xDFFF) fail()
                sb.appendCodePoint(0x10000 + ((hi - 0xD800) shl 10) + (lo - 0xDC00))
            } else if (hi in 0xDC00..0xDFFF) {
                fail() // lone low surrogate
            } else {
                sb.append(hi.toChar())
            }
        }

        private fun hex4(): Int {
            if (i + 4 > s.length) fail()
            var v = 0
            repeat(4) {
                val c = s[i++]
                // ASCII hex only: digitToIntOrNull also takes other scripts' digits (JSON allows 0-9 a-f A-F).
                val d = if (c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F') c.digitToInt(16) else fail()
                v = (v shl 4) or d
            }
            return v
        }

        private fun parseNumber(): JNum {
            val start = i
            if (peek() == '-') i++
            if (i >= s.length) fail()
            if (s[i] == '0') {
                i++
            } else if (s[i] in '1'..'9') {
                while (i < s.length && s[i] in '0'..'9') i++
            } else {
                fail()
            }
            var isInt = true
            if (i < s.length && s[i] == '.') {
                isInt = false; i++
                if (i >= s.length || s[i] !in '0'..'9') fail()
                while (i < s.length && s[i] in '0'..'9') i++
            }
            if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                isInt = false; i++
                if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
                if (i >= s.length || s[i] !in '0'..'9') fail()
                while (i < s.length && s[i] in '0'..'9') i++
            }
            val raw = s.substring(start, i)
            if (raw == "-0") isInt = false // -0 is not an integer (§8.2)
            return JNum(if (isInt) raw.toLongOrNull() else null)
        }

        private fun literal(word: String) {
            if (i + word.length > s.length || s.substring(i, i + word.length) != word) fail()
            i += word.length
        }

        private fun skipWs() { while (i < s.length && s[i] in " \t\n\r") i++ }
        private fun peek(): Char { if (i >= s.length) fail(); return s[i] }
        private fun next(): Char { if (i >= s.length) fail(); return s[i++] }
        private fun expect(c: Char) { if (next() != c) fail() }
    }
}
