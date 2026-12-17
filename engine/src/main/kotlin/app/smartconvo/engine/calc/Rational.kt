package app.smartconvo.engine.calc

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode

/**
 * An exact fraction (numerator / denominator, always reduced, denominator positive), so 1/3 + 1/6 is
 * exactly 1/2 and no rounding creeps into a chain of steps. Idea from computer-algebra systems such as
 * Symja (GPL, ideas only); own code.
 */
class Rational private constructor(val num: BigInteger, val den: BigInteger) : Comparable<Rational> {

    operator fun plus(o: Rational) = of(num * o.den + o.num * den, den * o.den)
    operator fun minus(o: Rational) = of(num * o.den - o.num * den, den * o.den)
    operator fun times(o: Rational) = of(num * o.num, den * o.den)
    operator fun div(o: Rational): Rational { if (o.num.signum() == 0) throw ArithmeticException("divide by zero"); return of(num * o.den, den * o.num) }
    operator fun unaryMinus() = of(num.negate(), den)

    fun pow(e: Int): Rational = if (e >= 0) of(num.pow(e), den.pow(e)) else ONE / of(num.pow(-e), den.pow(-e))

    val isZero get() = num.signum() == 0
    val isInteger get() = den == BigInteger.ONE
    fun signum() = num.signum()

    /** True when the decimal form ends (denominator has only 2s and 5s): 1/8 = 0.125, but 1/3 does not end. */
    val terminates: Boolean get() {
        var d = den
        for (p in listOf(BigInteger.TWO, BigInteger.valueOf(5))) while (d.mod(p).signum() == 0) d /= p
        return d == BigInteger.ONE
    }

    fun toBigDecimal(mc: MathContext = MathContext(20, RoundingMode.HALF_UP)): BigDecimal = BigDecimal(num).divide(BigDecimal(den), mc)

    /** "5/8", "-1/3"; whole numbers as "4". */
    fun fraction(): String = if (isInteger) num.toString() else "$num/$den"

    override fun compareTo(other: Rational) = (num * other.den).compareTo(other.num * den)
    override fun equals(other: Any?) = other is Rational && num == other.num && den == other.den
    override fun hashCode() = num.hashCode() * 31 + den.hashCode()
    override fun toString() = fraction()

    companion object {
        val ZERO = Rational(BigInteger.ZERO, BigInteger.ONE)
        val ONE = Rational(BigInteger.ONE, BigInteger.ONE)

        fun of(n: BigInteger, d: BigInteger): Rational {
            if (d.signum() == 0) throw ArithmeticException("divide by zero")
            val g = n.gcd(d).let { if (it.signum() == 0) BigInteger.ONE else it }
            val s = if (d.signum() < 0) BigInteger.ONE.negate() else BigInteger.ONE
            return Rational(n / g * s, d / g * s)
        }

        fun of(n: Long, d: Long = 1) = of(BigInteger.valueOf(n), BigInteger.valueOf(d))

        /** "2.5" → 5/2, "1,250" → 1250, "3/4" → 3/4. */
        fun parse(s: String): Rational {
            val t = s.replace(",", "").trim()
            if ('/' in t) return parse(t.substringBefore('/')) / parse(t.substringAfter('/'))
            val bd = BigDecimal(t)
            return if (bd.scale() <= 0) of(bd.toBigIntegerExact(), BigInteger.ONE) else of(bd.unscaledValue(), BigInteger.TEN.pow(bd.scale()))
        }

        fun of(v: BigDecimal) = parse(v.toPlainString())
    }
}
