package com.tarek.casioboard.engine.math

import com.tarek.casioboard.engine.CalcError
import java.math.BigInteger

/** Exact roots: √ as a simplified surd, n-th roots when they are rational. */
object Roots {
    private val TWO = BigInteger.valueOf(2)   // BigInteger.TWO is missing on older Android
    private val TRIAL_LIMIT = BigInteger.valueOf(1_000_000_000_000L)   // up to 10^12 we can split out square factors fully

    /** Integer square root (floor), Newton's method; works on every Android version. */
    fun isqrt(n: BigInteger): BigInteger {
        require(n.signum() >= 0)
        if (n < TWO) return n
        var x = BigInteger.ONE.shiftLeft((n.bitLength() + 1) / 2)
        while (true) {
            val y = (x + n / x).shiftRight(1)
            if (y >= x) return x
            x = y
        }
    }

    /** Integer k-th root (floor) of n ≥ 0. */
    fun iroot(n: BigInteger, k: Int): BigInteger {
        require(n.signum() >= 0 && k >= 1)
        if (k == 1 || n < TWO) return n
        var lo = BigInteger.ZERO
        var hi = BigInteger.ONE.shiftLeft(n.bitLength() / k + 1)
        while (lo < hi) {
            val mid = (lo + hi + BigInteger.ONE).shiftRight(1)
            if (mid.pow(k) <= n) lo = mid else hi = mid - BigInteger.ONE
        }
        return lo
    }

    /**
     * √n for an integer n ≥ 0 as s·√r (r square-free), or null when n is too large to factor quickly
     * and is not a perfect square.
     */
    fun sqrtInteger(n: BigInteger): Num? {
        if (n.signum() < 0) throw CalcError.math("square root of a negative number")
        val s = isqrt(n)
        if (s * s == n) return Num.Exact(Rational.of(s))
        if (n > TRIAL_LIMIT) return null
        var rest = n.toLong()
        var outside = 1L
        var p = 2L
        while (p * p <= rest) {
            val pp = p * p
            while (rest % pp == 0L) { rest /= pp; outside *= p }
            p += if (p == 2L) 1 else 2
        }
        return NumOps.surd(Rational.of(outside), BigInteger.valueOf(rest))
    }

    /** √q for an exact fraction: √(a/b) = √(ab)/b. */
    fun sqrtExact(q: Rational): Num {
        if (q.signum < 0) throw CalcError.math("square root of a negative number")
        if (q.isZero) return Num.ZERO
        val inner = sqrtInteger(q.num * q.den) ?: return Num.Approx(Math.sqrt(q.toDouble()))
        return NumOps.div(inner, Num.Exact(Rational.of(q.den)))
    }

    /** The exact k-th root of q if it is rational, otherwise null. Negative q is allowed for odd k. */
    fun rationalRoot(q: Rational, k: Int): Rational? {
        if (k <= 0) return null
        if (q.signum < 0) {
            if (k % 2 == 0) throw CalcError.math("even root of a negative number")
            return rationalRoot(-q, k)?.let { -it }
        }
        val a = iroot(q.num, k)
        if (a.pow(k) != q.num) return null
        val b = iroot(q.den, k)
        if (b.pow(k) != q.den) return null
        return Rational.of(a, b)
    }
}
