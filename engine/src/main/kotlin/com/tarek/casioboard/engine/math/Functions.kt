package com.tarek.casioboard.engine.math

import com.tarek.casioboard.engine.CalcError
import java.math.BigInteger

enum class AngleUnit(val short: String) {
    DEG("D"), RAD("R"), GRA("G");

    fun next() = values()[(ordinal + 1) % values().size]
}

/** Scientific functions with exact answers wherever a Casio ClassWiz gives one. */
object Functions {
    private val R2: Num = Num.Surd(Rational.of(1, 2), BigInteger.valueOf(2))    // √2/2
    private val R3: Num = Num.Surd(Rational.of(1, 2), BigInteger.valueOf(3))    // √3/2
    private val HALF: Num = Num.Exact(Rational.of(1, 2))
    private val R3_3: Num = Num.Surd(Rational.of(1, 3), BigInteger.valueOf(3))  // √3/3
    private val ROOT3: Num = Num.Surd(Rational.ONE, BigInteger.valueOf(3))     // √3

    /** sin of the angles 0, 30, 45, 60, 90 degrees. */
    private val SIN_FIRST_QUADRANT = mapOf(0 to Num.ZERO, 30 to HALF, 45 to R2, 60 to R3, 90 to Num.ONE)

    // ---------- angles ----------

    /** The angle in exact degrees, when the input is exact and the unit allows it. */
    private fun exactDegrees(x: Num, unit: AngleUnit): Rational? = when {
        x is Num.Exact && unit == AngleUnit.DEG -> x.q
        x is Num.Exact && unit == AngleUnit.GRA -> x.q * Rational.of(9, 10)
        x is Num.Exact && unit == AngleUnit.RAD -> if (x.q.isZero) Rational.ZERO else null
        x is Num.PiQ && unit == AngleUnit.RAD -> x.q * Rational.of(180)        // π/6 rad = 30°
        else -> null
    }

    private fun toRadians(x: Num, unit: AngleUnit): Double = when (unit) {
        AngleUnit.DEG -> Math.toRadians(x.toDouble())
        AngleUnit.RAD -> x.toDouble()
        AngleUnit.GRA -> x.toDouble() * Math.PI / 200.0
    }

    private fun fromDegrees(deg: Rational, unit: AngleUnit): Num = when (unit) {
        AngleUnit.DEG -> Num.Exact(deg)
        AngleUnit.GRA -> Num.Exact(deg * Rational.of(10, 9))
        AngleUnit.RAD -> NumOps.piq(deg / Rational.of(180))                    // 30° = π/6
    }

    /** DRG▶: the value [x] given in [from] units, expressed in the current [to] unit. */
    fun convertAngle(x: Num, from: AngleUnit, to: AngleUnit): Num {
        if (from == to) return x
        val inDegrees: Num = when (from) {
            AngleUnit.DEG -> x
            AngleUnit.GRA -> NumOps.mul(x, Num.Exact(Rational.of(9, 10)))
            AngleUnit.RAD -> if (x is Num.PiQ) Num.Exact(x.q * Rational.of(180)) else NumOps.check(Num.Approx(Math.toDegrees(x.toDouble())))
        }
        return when (to) {
            AngleUnit.DEG -> inDegrees
            AngleUnit.GRA -> NumOps.mul(inDegrees, Num.Exact(Rational.of(10, 9)))
            AngleUnit.RAD -> if (inDegrees is Num.Exact) NumOps.piq(inDegrees.q / Rational.of(180)) else NumOps.check(Num.Approx(Math.toRadians(inDegrees.toDouble())))
        }
    }

    private fun fromRadians(r: Double, unit: AngleUnit): Num = when (unit) {
        AngleUnit.DEG -> Num.Approx(Math.toDegrees(r))
        AngleUnit.RAD -> Num.Approx(r)
        AngleUnit.GRA -> Num.Approx(r * 200.0 / Math.PI)
    }

    /** Exact sin for multiples of 30° and 45°, otherwise null. */
    private fun exactSin(deg: Rational): Num? {
        if (!deg.isInteger) return null
        var d = deg.num.mod(BigInteger.valueOf(360)).toInt()
        if (d % 30 != 0 && d % 45 != 0) return null
        var sign = 1
        if (d >= 180) { d -= 180; sign = -1 }
        if (d > 90) d = 180 - d
        val v = SIN_FIRST_QUADRANT.getValue(d)
        return if (sign < 0) NumOps.neg(v) else v
    }

    private fun snap(d: Double) = if (Math.abs(d) < 1e-13) 0.0 else d

    private fun guardAngle(x: Num, unit: AngleUnit) {
        val deg = when (unit) {
            AngleUnit.DEG -> x.toDouble(); AngleUnit.RAD -> Math.toDegrees(x.toDouble()); AngleUnit.GRA -> x.toDouble() * 0.9
        }
        if (Math.abs(deg) >= 9e9) throw CalcError.math("angle too large")
    }

    fun sin(x: Num, unit: AngleUnit): Num {
        guardAngle(x, unit)
        exactDegrees(x, unit)?.let { d -> exactSin(d)?.let { return it } }
        return NumOps.check(Num.Approx(snap(Math.sin(toRadians(x, unit)))))
    }

    fun cos(x: Num, unit: AngleUnit): Num {
        guardAngle(x, unit)
        exactDegrees(x, unit)?.let { d -> exactSin(d + Rational.of(90))?.let { return it } }
        return NumOps.check(Num.Approx(snap(Math.cos(toRadians(x, unit)))))
    }

    fun tan(x: Num, unit: AngleUnit): Num {
        guardAngle(x, unit)
        exactDegrees(x, unit)?.let { d ->
            val s = exactSin(d)
            val c = exactSin(d + Rational.of(90))
            if (s != null && c != null) {
                if (c.signum == 0) throw CalcError.math("tan of 90°")
                return NumOps.div(s, c)
            }
        }
        val r = toRadians(x, unit)
        val c = Math.cos(r)
        if (Math.abs(c) < 1e-15) throw CalcError.math("tan of 90°")
        return NumOps.check(Num.Approx(snap(Math.sin(r) / c)))
    }

    private fun same(a: Num, b: Num) = a == b

    /** Exact inverse: which of 0, 30, 45, 60, 90 degrees has this sine? */
    private fun exactAsinDegrees(x: Num): Rational? {
        if (x is Num.Approx) return null
        val neg = x.signum < 0
        val ax = if (neg) NumOps.neg(x) else x
        val d = SIN_FIRST_QUADRANT.entries.firstOrNull { same(it.value, ax) }?.key ?: return null
        return Rational.of(if (neg) -d.toLong() else d.toLong())
    }

    fun asin(x: Num, unit: AngleUnit): Num {
        val v = x.toDouble()
        if (v > 1 + 1e-15 || v < -1 - 1e-15) throw CalcError.math("sin⁻¹ outside [-1, 1]")
        exactAsinDegrees(x)?.let { return fromDegrees(it, unit) }
        return NumOps.check(fromRadians(Math.asin(v.coerceIn(-1.0, 1.0)), unit))
    }

    fun acos(x: Num, unit: AngleUnit): Num {
        val v = x.toDouble()
        if (v > 1 + 1e-15 || v < -1 - 1e-15) throw CalcError.math("cos⁻¹ outside [-1, 1]")
        exactAsinDegrees(x)?.let { return fromDegrees(Rational.of(90) - it, unit) }
        return NumOps.check(fromRadians(Math.acos(v.coerceIn(-1.0, 1.0)), unit))
    }

    fun atan(x: Num, unit: AngleUnit): Num {
        if (x !is Num.Approx) {
            val neg = x.signum < 0
            val ax = if (neg) NumOps.neg(x) else x
            val d = when {
                ax.signum == 0 -> 0
                same(ax, R3_3) -> 30
                same(ax, Num.ONE) -> 45
                same(ax, ROOT3) -> 60
                else -> null
            }
            if (d != null) return fromDegrees(Rational.of(if (neg) -d.toLong() else d.toLong()), unit)
        }
        return NumOps.check(fromRadians(Math.atan(x.toDouble()), unit))
    }

    // ---------- hyperbolic ----------

    private fun approx(d: Double) = NumOps.check(Num.Approx(d))
    private fun zeroIfExactZero(x: Num, f: () -> Num): Num = if (x is Num.Exact && x.q.isZero) Num.ZERO else f()

    fun sinh(x: Num) = zeroIfExactZero(x) { approx(Math.sinh(x.toDouble())) }
    fun cosh(x: Num) = if (x is Num.Exact && x.q.isZero) Num.ONE else approx(Math.cosh(x.toDouble()))
    fun tanh(x: Num) = zeroIfExactZero(x) { approx(Math.tanh(x.toDouble())) }
    fun asinh(x: Num) = zeroIfExactZero(x) { val v = x.toDouble(); approx(Math.log(v + Math.sqrt(v * v + 1))) }
    fun acosh(x: Num): Num {
        val v = x.toDouble()
        if (v < 1) throw CalcError.math("cosh⁻¹ of a number below 1")
        if (x is Num.Exact && x.q == Rational.ONE) return Num.ZERO
        return approx(Math.log(v + Math.sqrt(v * v - 1)))
    }
    fun atanh(x: Num): Num {
        val v = x.toDouble()
        if (v <= -1 || v >= 1) throw CalcError.math("tanh⁻¹ outside (-1, 1)")
        return zeroIfExactZero(x) { approx(0.5 * Math.log((1 + v) / (1 - v))) }
    }

    // ---------- logs and powers ----------

    /** k if q = 10^k exactly. */
    private fun powerOfTen(q: Rational): Int? {
        fun tenExp(n: BigInteger): Int? {
            var m = n; var k = 0
            while (m > BigInteger.ONE && m.mod(BigInteger.TEN).signum() == 0) { m /= BigInteger.TEN; k++ }
            return if (m == BigInteger.ONE) k else null
        }
        if (q.signum <= 0) return null
        if (q.den == BigInteger.ONE) return tenExp(q.num)
        if (q.num == BigInteger.ONE) return tenExp(q.den)?.let { -it }
        return null
    }

    fun log10(x: Num): Num {
        if (x.signum <= 0) throw CalcError.math("log of a number ≤ 0")
        if (x is Num.Exact) powerOfTen(x.q)?.let { return Num.of(it.toLong()) }
        return approx(Math.log10(x.toDouble()))
    }

    fun ln(x: Num): Num {
        if (x.signum <= 0) throw CalcError.math("ln of a number ≤ 0")
        if (x is Num.Exact && x.q == Rational.ONE) return Num.ZERO
        return approx(Math.log(x.toDouble()))
    }

    /** log_b(x); exact when x is an integer power of b. */
    fun logBase(b: Num, x: Num): Num {
        if (b.signum <= 0 || x.signum <= 0) throw CalcError.math("log of a number ≤ 0")
        if (b is Num.Exact && b.q == Rational.ONE) throw CalcError.math("log base 1")
        if (b is Num.Exact && x is Num.Exact) {
            val guess = Math.round(Math.log(x.toDouble()) / Math.log(b.toDouble()))
            if (Math.abs(guess) <= 400 && b.q.pow(guess.toInt()) == x.q) return Num.of(guess)
        }
        return approx(Math.log(x.toDouble()) / Math.log(b.toDouble()))
    }

    fun exp(x: Num): Num = if (x is Num.Exact && x.q.isZero) Num.ONE else approx(Math.exp(x.toDouble()))

    /** a^b. Exact for integer b, and for rational b = p/q when the q-th root is exact (or a square root). */
    fun pow(a: Num, b: Num): Num {
        if (b is Num.Exact) {
            val q = b.q
            if (q.isInteger && q.num.bitLength() < 31) return NumOps.powInt(a, q.num.toInt())
            if (a is Num.Exact && q.num.bitLength() < 31 && q.den.bitLength() < 16) {
                val p = q.num.toInt()
                val k = q.den.toInt()
                if (a.q.isZero) { if (p <= 0) throw CalcError.math("0 to a power ≤ 0"); return Num.ZERO }
                Roots.rationalRoot(a.q, k)?.let { return NumOps.powInt(Num.Exact(it), p) }
                if (k == 2) return NumOps.powInt(Roots.sqrtExact(a.q), p)
            }
        }
        val av = a.toDouble()
        val bv = b.toDouble()
        if (av == 0.0 && bv <= 0) throw CalcError.math("0 to a power ≤ 0")
        if (av < 0) {
            // a negative base needs an odd-denominator exponent: (-8)^(1/3) = -2
            if (b is Num.Exact && b.q.den.testBit(0)) {
                val m = Math.pow(-av, bv)
                return approx(if (b.q.num.testBit(0)) -m else m)
            }
            throw CalcError.math("negative base with a non-integer power")
        }
        return approx(Math.pow(av, bv))
    }

    fun sqrt(x: Num): Num = when (x) {
        is Num.Exact -> Roots.sqrtExact(x.q)
        else -> {
            if (x.signum < 0) throw CalcError.math("square root of a negative number")
            approx(Math.sqrt(x.toDouble()))
        }
    }

    fun cbrt(x: Num): Num = nthRoot(Num.of(3), x)

    /** n-th root: ⁿ√x = x^(1/n). */
    fun nthRoot(n: Num, x: Num): Num {
        if (n.signum == 0) throw CalcError.math("0-th root")
        if (n is Num.Exact && n.q.isInteger && n.q.num.bitLength() < 16) {
            val k = n.q.num.toInt()
            if (x is Num.Exact) {
                if (k == 2) return Roots.sqrtExact(x.q)
                if (k > 0) Roots.rationalRoot(x.q, k)?.let { return Num.Exact(it) }
            }
            if (x.signum < 0) {
                if (k % 2 == 0) throw CalcError.math("even root of a negative number")
                return approx(-Math.pow(-x.toDouble(), 1.0 / k))
            }
        }
        return pow(x, NumOps.div(Num.ONE, n))
    }

    fun tenPow(x: Num): Num = pow(Num.of(10), x)

    fun abs(x: Num): Num = if (x.signum < 0) NumOps.neg(x) else x

    fun reciprocal(x: Num): Num = NumOps.div(Num.ONE, x)

    fun percent(x: Num): Num = NumOps.div(x, Num.of(100))

    // ---------- counting ----------

    private fun nonNegativeInt(x: Num, what: String): Int {
        if (x !is Num.Exact || !x.q.isInteger || x.q.signum < 0) throw CalcError.math("$what needs a whole number ≥ 0")
        if (x.q.num.bitLength() > 31) throw CalcError.math("$what too large")
        return x.q.num.toInt()
    }

    fun factorial(x: Num): Num {
        val n = nonNegativeInt(x, "x!")
        if (n > 69) throw CalcError.math("x! too large")   // 70! ≥ 10^100, like a Casio
        var r = BigInteger.ONE
        for (i in 2..n) r *= BigInteger.valueOf(i.toLong())
        return Num.Exact(Rational.of(r))
    }

    private fun fallingProduct(n: Int, r: Int): BigInteger {
        var p = BigInteger.ONE
        for (i in 0 until r) p *= BigInteger.valueOf((n - i).toLong())
        return p
    }

    fun nPr(nn: Num, rr: Num): Num {
        val n = nonNegativeInt(nn, "nPr"); val r = nonNegativeInt(rr, "nPr")
        if (r > n) throw CalcError.math("r > n in nPr")
        if (r > 2000) throw CalcError.math("nPr too large")
        return NumOps.check(Num.Exact(Rational.of(fallingProduct(n, r))))
    }

    fun nCr(nn: Num, rr: Num): Num {
        val n = nonNegativeInt(nn, "nCr"); var r = nonNegativeInt(rr, "nCr")
        if (r > n) throw CalcError.math("r > n in nCr")
        r = minOf(r, n - r)
        if (r > 2000) throw CalcError.math("nCr too large")
        var c = BigInteger.ONE
        for (i in 0 until r) c = c * BigInteger.valueOf((n - i).toLong()) / BigInteger.valueOf((i + 1).toLong())
        return NumOps.check(Num.Exact(Rational.of(c)))
    }
}
