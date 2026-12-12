// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

/**
 * A small permissive JSON reader for the test vectors only (the :remoteplay unit tests are plain JVM with no
 * JSON library). It is deliberately lenient — the vectors are trusted input — and is NOT the protocol parser;
 * the strict §8.2 parser under test is [TransferPayload]. Returns Map / List / String / Long / Double /
 * Boolean / null.
 */
internal object VectorJson {
    fun load(resource: String): Map<String, Any?> {
        val text = VectorJson::class.java.getResourceAsStream(resource)?.bufferedReader()?.use { it.readText() }
            ?: error("vector resource not found: $resource")
        @Suppress("UNCHECKED_CAST")
        return Parser(text).parseTop() as Map<String, Any?>
    }

    fun hex(s: String): ByteArray = ByteArray(s.length / 2) { ((s[it * 2].digitToInt(16) shl 4) or s[it * 2 + 1].digitToInt(16)).toByte() }

    private class Parser(private val s: String) {
        private var i = 0

        fun parseTop(): Any? = value().also { ws(); require(i == s.length) { "trailing JSON at $i" } }

        private fun value(): Any? {
            ws()
            return when (s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> { expect("true"); true }
                'f' -> { expect("false"); false }
                'n' -> { expect("null"); null }
                else -> num()
            }
        }

        private fun obj(): Map<String, Any?> {
            i++ // {
            val m = LinkedHashMap<String, Any?>()
            ws(); if (s[i] == '}') { i++; return m }
            while (true) {
                ws(); val k = str(); ws(); require(s[i++] == ':')
                m[k] = value(); ws()
                val c = s[i++]
                if (c == '}') return m
                require(c == ',')
            }
        }

        private fun arr(): List<Any?> {
            i++ // [
            val l = ArrayList<Any?>()
            ws(); if (s[i] == ']') { i++; return l }
            while (true) {
                l.add(value()); ws()
                val c = s[i++]
                if (c == ']') return l
                require(c == ',')
            }
        }

        private fun str(): String {
            require(s[i++] == '"')
            val sb = StringBuilder()
            while (true) {
                val c = s[i++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> when (val e = s[i++]) {
                        '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/')
                        'b' -> sb.append('\b'); 'f' -> sb.append('\u000C'); 'n' -> sb.append('\n')
                        'r' -> sb.append('\r'); 't' -> sb.append('\t')
                        'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                        else -> error("bad escape \\$e")
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun num(): Any {
            val start = i
            while (i < s.length && s[i] in "+-0123456789.eE") i++
            val raw = s.substring(start, i)
            return raw.toLongOrNull() ?: raw.toDouble()
        }

        private fun ws() { while (i < s.length && s[i] in " \t\n\r") i++ }
        private fun expect(w: String) { require(s.substring(i, i + w.length) == w); i += w.length }
    }
}
