package app.smartconvo.engine.knowledge

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Ed25519 signature check (RFC 8032, section 6 reference algorithm), for word packs the cloud signs.
 * Plain Kotlin, no crypto library: Android below 13 has no Ed25519, and a pack is checked once, so speed
 * does not matter. Verify only; dore never signs on the phone.
 */
object Ed25519 {
    private val P: BigInteger = BigInteger.TWO.pow(255) - BigInteger.valueOf(19)
    private val Q: BigInteger = BigInteger.TWO.pow(252) + BigInteger("27742317777372353535851937790883648493")
    private val D: BigInteger = (BigInteger.valueOf(-121665) * inv(BigInteger.valueOf(121666))).mod(P)
    private val SQRT_M1: BigInteger = BigInteger.TWO.modPow((P - BigInteger.ONE).divide(BigInteger.valueOf(4)), P)
    private val G: Array<BigInteger> by lazy {
        val y = (BigInteger.valueOf(4) * inv(BigInteger.valueOf(5))).mod(P)
        val x = recoverX(y, 0)!!
        arrayOf(x, y, BigInteger.ONE, (x * y).mod(P))
    }

    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        if (publicKey.size != 32 || signature.size != 64) return false
        val a = decompress(publicKey) ?: return false
        val rBytes = signature.copyOfRange(0, 32)
        val r = decompress(rBytes) ?: return false
        val s = little(signature.copyOfRange(32, 64))
        if (s >= Q) return false
        val h = little(MessageDigest.getInstance("SHA-512").digest(rBytes + publicKey + message)).mod(Q)
        return equal(mul(s, G), add(r, mul(h, a)))
    }

    private fun inv(x: BigInteger) = x.modPow(P - BigInteger.TWO, P)

    private fun little(b: ByteArray) = BigInteger(1, b.reversedArray())

    private fun add(p: Array<BigInteger>, q: Array<BigInteger>): Array<BigInteger> {
        val a = ((p[1] - p[0]) * (q[1] - q[0])).mod(P)
        val b = ((p[1] + p[0]) * (q[1] + q[0])).mod(P)
        val c = (BigInteger.TWO * p[3] * q[3] * D).mod(P)
        val d = (BigInteger.TWO * p[2] * q[2]).mod(P)
        val e = b - a; val f = d - c; val g = d + c; val h = b + a
        return arrayOf((e * f).mod(P), (g * h).mod(P), (f * g).mod(P), (e * h).mod(P))
    }

    private fun mul(scalar: BigInteger, point: Array<BigInteger>): Array<BigInteger> {
        var s = scalar
        var p = point
        var q = arrayOf(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)
        while (s.signum() > 0) {
            if (s.testBit(0)) q = add(q, p)
            p = add(p, p)
            s = s.shiftRight(1)
        }
        return q
    }

    private fun equal(p: Array<BigInteger>, q: Array<BigInteger>) =
        (p[0] * q[2] - q[0] * p[2]).mod(P).signum() == 0 && (p[1] * q[2] - q[1] * p[2]).mod(P).signum() == 0

    private fun recoverX(y: BigInteger, sign: Int): BigInteger? {
        if (y >= P) return null
        val x2 = ((y * y - BigInteger.ONE) * inv(D * y * y + BigInteger.ONE)).mod(P)
        if (x2.signum() == 0) return if (sign == 1) null else BigInteger.ZERO
        var x = x2.modPow((P + BigInteger.valueOf(3)).divide(BigInteger.valueOf(8)), P)
        if ((x * x - x2).mod(P).signum() != 0) x = (x * SQRT_M1).mod(P)
        if ((x * x - x2).mod(P).signum() != 0) return null
        if ((if (x.testBit(0)) 1 else 0) != sign) x = P - x
        return x
    }

    private fun decompress(bytes: ByteArray): Array<BigInteger>? {
        var y = little(bytes)
        val sign = if (y.testBit(255)) 1 else 0
        y = y.clearBit(255)
        val x = recoverX(y, sign) ?: return null
        return arrayOf(x, y, BigInteger.ONE, (x * y).mod(P))
    }
}
