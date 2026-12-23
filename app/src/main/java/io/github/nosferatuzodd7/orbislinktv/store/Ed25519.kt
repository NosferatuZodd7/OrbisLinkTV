// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Ed25519 signature checking (RFC 8032 §5.1.7), for the catalogue's manifest: Android has none before API 33 and the
 * app takes no crypto library. Only checking, only of public data, so nothing here needs constant time. A few
 * hundred milliseconds on a TV, once per refresh.
 */
internal object Ed25519 {
    private val P = BigInteger.ONE.shiftLeft(255) - BigInteger.valueOf(19)
    private val L = BigInteger.ONE.shiftLeft(252) + BigInteger("27742317777372353535851937790883648493")
    private val D = (BigInteger.valueOf(-121665) * BigInteger.valueOf(121666).modInverse(P)).mod(P)
    private val SQRT_M1 = TWO.modPow((P - BigInteger.ONE) / BigInteger.valueOf(4), P)

    /** Extended homogeneous coordinates (x = X/Z, y = Y/Z, xy = T/Z). */
    private class Point(val x: BigInteger, val y: BigInteger, val z: BigInteger, val t: BigInteger) {
        operator fun plus(o: Point): Point {
            val a = ((y - x) * (o.y - o.x)).mod(P)
            val b = ((y + x) * (o.y + o.x)).mod(P)
            val c = (TWO * t * o.t * D).mod(P)
            val d = (TWO * z * o.z).mod(P)
            val e = b - a
            val f = d - c
            val g = d + c
            val h = b + a
            return Point((e * f).mod(P), (g * h).mod(P), (f * g).mod(P), (e * h).mod(P))
        }

        fun times(k: BigInteger): Point {
            var sum = Point(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)
            for (bit in k.bitLength() - 1 downTo 0) {
                sum += sum
                if (k.testBit(bit)) sum += this
            }
            return sum
        }

        fun same(o: Point) = (x * o.z - o.x * z).mod(P).signum() == 0 && (y * o.z - o.y * z).mod(P).signum() == 0
    }

    // 4/5, with the even x.
    private val B = decode(ByteArray(32) { 0x66 }.also { it[0] = 0x58 })!!

    /** Null when the 32 bytes are not a point (RFC 8032 §5.1.3): y of P or more, or no square root. */
    private fun decode(bytes: ByteArray): Point? {
        val odd = bytes[31].toInt() and 0x80 != 0
        val y = little(bytes.copyOf().also { it[31] = (it[31].toInt() and 0x7F).toByte() })
        if (y >= P) return null
        val u = (y * y - BigInteger.ONE).mod(P)
        val v = (D * y * y + BigInteger.ONE).mod(P)
        val x2 = (u * v.modInverse(P)).mod(P)
        var x = x2.modPow((P + BigInteger.valueOf(3)) / BigInteger.valueOf(8), P)
        if ((x * x - x2).mod(P).signum() != 0) x = (x * SQRT_M1).mod(P)
        if ((x * x - x2).mod(P).signum() != 0) return null
        if (x.signum() == 0 && odd) return null
        if (x.testBit(0) != odd) x = P - x
        return Point(x, y, BigInteger.ONE, (x * y).mod(P))
    }

    private fun little(bytes: ByteArray) = BigInteger(1, bytes.reversedArray())

    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        if (publicKey.size != 32 || signature.size != 64) return false
        val s = little(signature.copyOfRange(32, 64))
        if (s >= L) return false // the same signature written another way
        val a = decode(publicKey) ?: return false
        val rBytes = signature.copyOfRange(0, 32)
        val r = decode(rBytes) ?: return false
        val hash = MessageDigest.getInstance("SHA-512").run { update(rBytes); update(publicKey); digest(message) }
        return B.times(s).same(r + a.times(little(hash).mod(L)))
    }
}

// BigInteger.TWO is API 33+.
private val TWO = BigInteger.valueOf(2)
