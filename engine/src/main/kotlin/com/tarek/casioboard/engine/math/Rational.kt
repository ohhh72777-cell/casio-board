package com.tarek.casioboard.engine.math

import com.tarek.casioboard.engine.CalcError
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext

/** An exact fraction num/den, always in lowest terms with den > 0. */
class Rational private constructor(val num: BigInteger, val den: BigInteger) : Comparable<Rational> {

    companion object {
        val ZERO = Rational(BigInteger.ZERO, BigInteger.ONE)
        val ONE = Rational(BigInteger.ONE, BigInteger.ONE)

        fun of(n: Long, d: Long = 1L): Rational = of(BigInteger.valueOf(n), BigInteger.valueOf(d))

        fun of(n: BigInteger, d: BigInteger = BigInteger.ONE): Rational {
            if (d.signum() == 0) throw CalcError.math("division by zero")
            var nn = n
            var dd = d
            if (dd.signum() < 0) { nn = nn.negate(); dd = dd.negate() }
            if (nn.signum() == 0) return ZERO
            val g = nn.gcd(dd)
            if (g != BigInteger.ONE) { nn = nn.divide(g); dd = dd.divide(g) }
            return Rational(nn, dd)
        }

        /** Exact value of a decimal literal such as "12.5" or "0.1". */
        fun parseDecimal(text: String): Rational = fromBigDecimal(BigDecimal(text))

        fun fromBigDecimal(bd: BigDecimal): Rational {
            val s = bd.scale()
            return if (s <= 0) of(bd.unscaledValue().multiply(BigInteger.TEN.pow(-s)))
            else of(bd.unscaledValue(), BigInteger.TEN.pow(s))
        }
    }

    val isInteger get() = den == BigInteger.ONE
    val signum get() = num.signum()
    val isZero get() = num.signum() == 0

    operator fun plus(o: Rational) = of(num * o.den + o.num * den, den * o.den)
    operator fun minus(o: Rational) = of(num * o.den - o.num * den, den * o.den)
    operator fun times(o: Rational) = of(num * o.num, den * o.den)
    operator fun div(o: Rational): Rational {
        if (o.isZero) throw CalcError.math("division by zero")
        return of(num * o.den, den * o.num)
    }
    operator fun unaryMinus() = of(num.negate(), den)
    fun abs() = if (signum < 0) -this else this
    fun reciprocal(): Rational {
        if (isZero) throw CalcError.math("division by zero")
        return of(den, num)
    }

    /** this^n for an integer n. */
    fun pow(n: Int): Rational = when {
        n == 0 -> ONE
        n > 0 -> of(num.pow(n), den.pow(n))
        else -> reciprocal().pow(-n)
    }

    /** Size in bits of the larger of numerator and denominator: a guard against huge exact numbers. */
    val bits get() = maxOf(num.bitLength(), den.bitLength())

    fun toBigDecimal(mc: MathContext = MathContext(34)): BigDecimal =
        BigDecimal(num).divide(BigDecimal(den), mc)

    fun toDouble(): Double = toBigDecimal(MathContext(20)).toDouble()

    override fun compareTo(other: Rational) = (num * other.den).compareTo(other.num * den)
    override fun equals(other: Any?) = other is Rational && num == other.num && den == other.den
    override fun hashCode() = num.hashCode() * 31 + den.hashCode()
    override fun toString() = if (isInteger) num.toString() else "$num/$den"
}
