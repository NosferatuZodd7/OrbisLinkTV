// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import java.io.InputStream

/**
 * Framing of orbislink-transfer/1 (REGISTRATION_TRANSFER.md §4): `type(1) || len(2 BE, ≤4096) || body`.
 * [read] enforces the §4.2 header rules (length cap, ABORT handling, expected type) but not the per-type
 * body checks, which the receiver does.
 */
internal object TransferFrame {
    const val TV_COMMIT = 0x01
    const val PC_HELLO = 0x02
    const val TV_REVEAL = 0x03
    const val PC_SEALED = 0x04
    const val TV_RESULT = 0x05
    const val ABORT = 0x7F
    const val MAX_LEN = 4096

    // ABORT reasons (§4.3).
    const val ABORT_UNSPECIFIED = 0x00
    const val ABORT_CANCELLED = 0x01
    const val ABORT_TIMEOUT = 0x02
    const val ABORT_PROTOCOL = 0x03
    const val ABORT_UNSUPPORTED_VERSION = 0x04
    const val ABORT_COMMITMENT_MISMATCH = 0x05
    const val ABORT_INVALID_PUBLIC_KEY = 0x06
    const val ABORT_WRONG_CODE = 0x07
    const val ABORT_DECRYPTION_FAILED = 0x08
    const val ABORT_INVALID_PAYLOAD = 0x09
    const val ABORT_STORAGE_FAILED = 0x0A

    fun encode(type: Int, body: ByteArray): ByteArray {
        require(body.size <= MAX_LEN) { "frame body over $MAX_LEN bytes" }
        return byteArrayOf(type.toByte(), (body.size ushr 8).toByte(), body.size.toByte()) + body
    }

    fun abort(reason: Int): ByteArray = encode(ABORT, byteArrayOf(reason.toByte()))

    sealed interface Read {
        /** A frame of the expected type, body read. */
        data class Frame(val type: Int, val body: ByteArray) : Read
        /** A valid ABORT (len 1) arrived; close without answering. */
        data class PeerAbort(val reason: Int) : Read
        /** An ABORT with len ≠ 1 arrived; close without answering. */
        data object AbortMalformed : Read
        /** The stream ended, the length cap was exceeded, or an unexpected type arrived: `protocol`. */
        data object Protocol : Read
    }

    /** Reads one frame per §4.2, given the single type expected now. ABORT is accepted whatever is expected. */
    fun read(input: InputStream, expected: Int): Read {
        val header = readFully(input, 3) ?: return Read.Protocol
        val type = header[0].toInt() and 0xFF
        val len = ((header[1].toInt() and 0xFF) shl 8) or (header[2].toInt() and 0xFF)
        if (len > MAX_LEN) return Read.Protocol // do not read the body (§4.2 step 1)
        if (type == ABORT && len != 1) return Read.AbortMalformed // (§4.2 step 2)
        if (type != ABORT && type != expected) return Read.Protocol // (§4.2 step 3), before reading the body
        val body = readFully(input, len) ?: return Read.Protocol
        if (type == ABORT) return Read.PeerAbort(body[0].toInt() and 0xFF)
        return Read.Frame(type, body)
    }

    private fun readFully(input: InputStream, n: Int): ByteArray? {
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = input.read(buf, off, n - off)
            if (r < 0) return null
            off += r
        }
        return buf
    }
}
