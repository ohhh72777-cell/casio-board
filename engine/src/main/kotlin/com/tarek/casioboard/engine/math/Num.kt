package com.tarek.casioboard.engine.math

import com.tarek.casioboard.engine.CalcError
import java.math.BigInteger

/**
 * A calculator value. Exact forms are kept as long as possible (like Casio's MathIO):
 *  - Exact: a fraction, e.g. 2/3
 *  - Surd: coef × √rad with rad square-free > 1, e.g. √3/2
 *  - Approx: a double, used once a result has no exact form (π, sin 20°, ln 2...)
 */
sealed class Num {
    abstract fun toDouble(): Double

    data class Exact(val q: Rational) : Num() {
        override fun toDouble() = q.toDouble()
    }

    data class Surd(val coef: Rational, val rad: BigInteger) : Num() {
        override fun toDouble() = coef.toDouble() * Math.sqrt(rad.toDouble())
    }

    data class Approx(val d: Double) : Num() {
        override fun toDouble() = d
    }

    val isExact get() = this !is Approx
    val signum: Int
        get() = when (this) {
            is Exact -> q.signum
            is Surd -> coef.signum
            is Approx -> if (d > 0) 1 else if (d < 0) -1 else 0
        }

    companion object {
        val ZERO: Num = Exact(Rational.ZERO)
        val ONE: Num = Exact(Rational.ONE)
        fun of(n: Long): Num = Exact(Rational.of(n))
        fun of(q: Rational): Num = Exact(q)
    }
}

/** Arithmetic that keeps exact forms and falls back to doubles; every result is range-checked (|x| < 1e100). */
object NumOps {
    private const val MAX_BITS = 1200            // exact numbers bigger than this become approximate
    private const val LIMIT = 1e100              // Casio's display range

    fun surd(coef: Rational, rad: BigInteger): Num = when {
        coef.isZero -> Num.ZERO
        rad == BigInteger.ONE -> Num.Exact(coef)
        else -> Num.Surd(coef, rad)
    }

    /** Range check + size guard for every value the engine produces. */
    fun check(n: Num): Num = when (n) {
        is Num.Approx -> {
            val d = n.d
            if (d.isNaN() || d.isInfinite() || Math.abs(d) >= LIMIT) throw CalcError.math("out of range")
            if (Math.abs(d) < 1e-99) Num.ZERO else n
        }
        is Num.Exact -> {
            if (n.q.bits > MAX_BITS) check(Num.Approx(n.q.toDouble()))
            else { if (n.q.abs() >= Rational.of(BigInteger.TEN.pow(100))) throw CalcError.math("out of range"); n }
        }
        is Num.Surd -> {
            if (n.coef.bits > MAX_BITS) check(Num.Approx(n.toDouble()))
            else { if (Math.abs(n.toDouble()) >= LIMIT) throw CalcError.math("out of range"); n }
        }
    }

    fun neg(a: Num): Num = when (a) {
        is Num.Exact -> Num.Exact(-a.q)
        is Num.Surd -> Num.Surd(-a.coef, a.rad)
        is Num.Approx -> Num.Approx(-a.d)
    }

    fun add(a: Num, b: Num): Num = check(
        when {
            a is Num.Exact && b is Num.Exact -> Num.Exact(a.q + b.q)
            a is Num.Exact && a.q.isZero -> b
            b is Num.Exact && b.q.isZero -> a
            a is Num.Surd && b is Num.Surd && a.rad == b.rad -> surd(a.coef + b.coef, a.rad)
            else -> Num.Approx(a.toDouble() + b.toDouble())
        }
    )

    fun sub(a: Num, b: Num): Num = add(a, neg(b))

    fun mul(a: Num, b: Num): Num = check(
        when {
            a is Num.Exact && b is Num.Exact -> Num.Exact(a.q * b.q)
            a is Num.Exact && b is Num.Surd -> surd(a.q * b.coef, b.rad)
            a is Num.Surd && b is Num.Exact -> surd(a.coef * b.q, a.rad)
            a is Num.Surd && b is Num.Surd -> {
                // c1√r1 · c2√r2 = c1c2 · √(r1 r2), then pull squares out
                val s = Roots.sqrtInteger(a.rad * b.rad) ?: return check(Num.Approx(a.toDouble() * b.toDouble()))
                mul(Num.Exact(a.coef * b.coef), s)
            }
            (a is Num.Exact && a.q.isZero) || (b is Num.Exact && b.q.isZero) -> Num.ZERO
            else -> Num.Approx(a.toDouble() * b.toDouble())
        }
    )

    fun div(a: Num, b: Num): Num {
        if (b.signum == 0) throw CalcError.math("division by zero")
        return check(
            when {
                a is Num.Exact && b is Num.Exact -> Num.Exact(a.q / b.q)
                a is Num.Surd && b is Num.Exact -> surd(a.coef / b.q, a.rad)
                // q / (c√r) = q/(c r) · √r
                a is Num.Exact && b is Num.Surd -> surd(a.q / (b.coef * Rational.of(b.rad)), b.rad)
                // c1√r1 / (c2√r2) = c1/(c2 r2) · √(r1 r2)
                a is Num.Surd && b is Num.Surd -> {
                    val s = Roots.sqrtInteger(a.rad * b.rad) ?: return check(Num.Approx(a.toDouble() / b.toDouble()))
                    mul(Num.Exact(a.coef / (b.coef * Rational.of(b.rad))), s)
                }
                else -> Num.Approx(a.toDouble() / b.toDouble())
            }
        )
    }

    /** a^k for an integer k. */
    fun powInt(a: Num, k: Int): Num {
        if (a.signum == 0 && k <= 0) throw CalcError.math("0 to a power ≤ 0")
        return check(
            when (a) {
                is Num.Exact -> {
                    if (a.q.bits.toLong() * Math.abs(k.toLong()) > 4 * MAX_BITS) Num.Approx(Math.pow(a.toDouble(), k.toDouble()))
                    else Num.Exact(a.q.pow(k))
                }
                is Num.Surd -> {
                    if (a.coef.bits.toLong() * Math.abs(k.toLong()) > 4 * MAX_BITS || a.rad.bitLength().toLong() * Math.abs(k) > 4 * MAX_BITS)
                        Num.Approx(Math.pow(a.toDouble(), k.toDouble()))
                    else {
                        // (c√r)^k = c^k · r^(k div 2) · (√r if k odd)
                        val half = k / 2
                        val r = Rational.of(a.rad)
                        val base = a.coef.pow(k) * r.pow(half)
                        if (k % 2 == 0) Num.Exact(base) else if (k > 0) surd(base, a.rad) else div(Num.Exact(base), Num.Surd(Rational.ONE, a.rad))
                    }
                }
                is Num.Approx -> Num.Approx(Math.pow(a.d, k.toDouble()))
            }
        )
    }
}
