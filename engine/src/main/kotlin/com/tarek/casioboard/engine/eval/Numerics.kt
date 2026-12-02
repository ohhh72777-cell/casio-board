package com.tarek.casioboard.engine.eval

import com.tarek.casioboard.engine.CalcError

/** Numerical methods behind ∫, d/dx and SOLVE. All work on doubles, like the calculator itself. */
object Numerics {

    // ---------- ∫: adaptive Gauss–Kronrod (7–15 points) ----------

    private val XK = doubleArrayOf(
        0.991455371120812639206854697526329, 0.949107912342758524526189684047851,
        0.864864423359769072789712788640926, 0.741531185599394439863864773280788,
        0.586087235467691130294144845693013, 0.405845151377397166906606412076961,
        0.207784955007898467600689403773245, 0.000000000000000000000000000000000,
    )
    private val WK = doubleArrayOf(
        0.022935322010529224963732008058970, 0.063092092629978553290700663189204,
        0.104790010322250183839876322541518, 0.140653259715525918745189590510238,
        0.169004726639267902826583426598550, 0.190350578064785409913256402421014,
        0.204432940075298892414161999234649, 0.209482141084727828012999174891714,
    )
    private val WG = doubleArrayOf(
        0.129484966168869693270611432679082, 0.279705391489276667901467771423780,
        0.381830050505118944950369775488975, 0.417959183673469387755102040816327,
    )

    private class Segment(val value: Double, val error: Double)

    private fun gk15(f: (Double) -> Double, a: Double, b: Double): Segment {
        val c = (a + b) / 2
        val h = (b - a) / 2
        val fc = f(c)
        var k = fc * WK[7]
        var g = fc * WG[3]
        for (j in 0 until 7) {
            val dx = h * XK[j]
            val s = f(c - dx) + f(c + dx)
            k += WK[j] * s
            if (j % 2 == 1) g += WG[j / 2] * s
        }
        return Segment(k * h, Math.abs((k - g) * h))
    }

    /** ∫ from a to b of f. Throws Math ERROR when the integral does not settle (like "Time Out"). */
    fun integrate(f: (Double) -> Double, a: Double, b: Double): Double {
        if (a == b) return 0.0
        if (a > b) return -integrate(f, b, a)
        var evaluations = 0
        val counted: (Double) -> Double = { x ->
            evaluations++
            if (evaluations > 200_000) throw CalcError.math("integral takes too long")
            val y = f(x)
            if (y.isNaN() || y.isInfinite()) throw CalcError.math("function not defined on the interval")
            y
        }
        fun adapt(lo: Double, hi: Double, whole: Segment, depth: Int): Double {
            val mid = (lo + hi) / 2
            val left = gk15(counted, lo, mid)
            val right = gk15(counted, mid, hi)
            val sum = left.value + right.value
            val err = left.error + right.error
            if (err <= 1e-13 * maxOf(1.0, Math.abs(sum)) || depth >= 40 || Math.abs(hi - lo) < 1e-12 * maxOf(1.0, Math.abs(lo))) {
                if (depth >= 40 && err > 1e-6 * maxOf(1.0, Math.abs(sum))) throw CalcError.math("integral does not converge")
                return sum
            }
            return adapt(lo, mid, left, depth + 1) + adapt(mid, hi, right, depth + 1)
        }
        val first = gk15(counted, a, b)
        return adapt(a, b, first, 0)
    }

    // ---------- d/dx: Ridders' extrapolation of central differences ----------

    fun derivative(f: (Double) -> Double, x: Double): Double {
        val n = 10
        val con = 1.4
        val con2 = con * con
        var h = 0.1 * maxOf(1.0, Math.abs(x))
        val a = Array(n) { DoubleArray(n) }
        fun diff(hh: Double): Double {
            val y1 = f(x + hh); val y2 = f(x - hh)
            if (y1.isNaN() || y2.isNaN() || y1.isInfinite() || y2.isInfinite()) throw CalcError.math("not differentiable here")
            return (y1 - y2) / (2 * hh)
        }
        a[0][0] = diff(h)
        var err = Double.MAX_VALUE
        var ans = a[0][0]
        for (i in 1 until n) {
            h /= con
            a[0][i] = diff(h)
            var fac = con2
            for (j in 1..i) {
                a[j][i] = (a[j - 1][i] * fac - a[j - 1][i - 1]) / (fac - 1)
                fac *= con2
                val errt = maxOf(Math.abs(a[j][i] - a[j - 1][i]), Math.abs(a[j][i] - a[j - 1][i - 1]))
                if (errt <= err) { err = errt; ans = a[j][i] }
            }
            if (Math.abs(a[i][i] - a[i - 1][i - 1]) >= 2 * err) break
        }
        if (ans.isNaN() || ans.isInfinite()) throw CalcError.math("not differentiable here")
        if (err > 1e-5 * maxOf(1.0, Math.abs(ans))) throw CalcError.math("not differentiable here")
        return ans
    }

    // ---------- SOLVE: Newton's method with a numerical slope, then secant, from a starting value ----------

    class Solution(val x: Double, val residual: Double)

    fun solve(f: (Double) -> Double, start: Double): Solution {
        fun safe(x: Double): Double = try { f(x) } catch (e: CalcError) { Double.NaN }
        var x = start
        var fx = safe(x)
        if (fx.isNaN()) {
            // the start value is outside the domain: look nearby
            for (d in listOf(1.0, -1.0, 0.5, -0.5, 2.0, -2.0, 10.0, -10.0)) { val y = safe(start + d); if (!y.isNaN()) { x = start + d; fx = y; break } }
            if (fx.isNaN()) throw CalcError.cantSolve("not defined near the start value")
        }
        repeat(200) {
            if (fx == 0.0) return Solution(x, 0.0)
            val h = 1e-6 * maxOf(1.0, Math.abs(x))
            val slope = (safe(x + h) - safe(x - h)) / (2 * h)
            var step = if (slope.isNaN() || slope == 0.0) Double.NaN else fx / slope
            if (step.isNaN() || step.isInfinite()) step = if (fx > 0) h * 100 else -h * 100
            // damped step: never make |f| much worse
            var lambda = 1.0
            var nx: Double
            var nf: Double
            var tries = 0
            do {
                nx = x - lambda * step
                nf = safe(nx)
                lambda /= 2
                tries++
            } while ((nf.isNaN() || Math.abs(nf) > Math.abs(fx) * 1.5) && tries < 30)
            if (nf.isNaN()) throw CalcError.cantSolve("left the domain")
            val moved = Math.abs(nx - x)
            x = nx; fx = nf
            if (moved <= 1e-14 * maxOf(1.0, Math.abs(x)) || Math.abs(fx) < 1e-15) {
                return checked(x, fx, ::safe)
            }
        }
        return checked(x, fx, ::safe)
    }

    /** A root is accepted only if f really is close to 0 there (otherwise "Can't Solve"). */
    private fun checked(x: Double, fx: Double, f: (Double) -> Double): Solution {
        val scale = maxOf(1.0, Math.abs(f(x + 1e-3 * maxOf(1.0, Math.abs(x)))), Math.abs(f(x - 1e-3 * maxOf(1.0, Math.abs(x)))))
        if (fx.isNaN() || Math.abs(fx) > 1e-8 * scale) throw CalcError.cantSolve("no solution found")
        val clean = if (Math.abs(x) < 1e-12) 0.0 else x
        return Solution(clean, if (Math.abs(fx) < 1e-14) 0.0 else fx)
    }
}
