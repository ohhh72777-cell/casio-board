package com.tarek.casioboard.engine.format

import com.tarek.casioboard.engine.math.Num
import com.tarek.casioboard.engine.math.Rational
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** How a result is shown. The screen draws these as real fractions, roots and powers of ten. */
sealed class DisplayResult {
    /** num/den with a sign, e.g. −2/3. */
    data class Fraction(val negative: Boolean, val num: String, val den: String) : DisplayResult()

    /** (coef √rad) / den, e.g. 3√2/4; coef and den are "" when 1. */
    data class Surd(val negative: Boolean, val coef: String, val rad: String, val den: String) : DisplayResult()

    /** mantissa × 10^exponent; exponent is null for an ordinary number. */
    data class Decimal(val mantissa: String, val exponent: Int?) : DisplayResult()

    /** Plain text, e.g. "2/3", "3√(2)/4", "1.5E12". */
    fun toText(): String = when (this) {
        is Fraction -> (if (negative) "-" else "") + "$num/$den"
        is Surd -> (if (negative) "-" else "") + coef + "√($rad)" + (if (den.isEmpty()) "" else "/$den")
        is Decimal -> if (exponent == null) mantissa else "${mantissa}E$exponent"
    }

    /** LaTeX, for copying into documents. */
    fun toLatex(): String = when (this) {
        is Fraction -> (if (negative) "-" else "") + "\\frac{$num}{$den}"
        is Surd -> {
            val top = coef + "\\sqrt{$rad}"
            (if (negative) "-" else "") + if (den.isEmpty()) top else "\\frac{$top}{$den}"
        }
        is Decimal -> if (exponent == null) mantissa else "$mantissa\\times10^{$exponent}"
    }
}

/**
 * Casio-style formatting: exact fractions and roots when they fit on the screen (MathIO),
 * otherwise 10 significant digits, switching to ×10ⁿ below 0.01 or from 10¹⁰ (Norm 1).
 */
object Formatter {
    private const val DIGITS = 10
    private val MC = MathContext(DIGITS, RoundingMode.HALF_UP)

    /** Can S⇔D switch this result between an exact form and a decimal? */
    fun canToggle(n: Num): Boolean = when (n) {
        is Num.Exact -> !n.q.isInteger && fractionFits(n.q)
        is Num.Surd -> surdFits(n)
        is Num.Approx -> false
    }

    fun format(n: Num, decimal: Boolean = false): DisplayResult = when (n) {
        is Num.Exact -> when {
            n.q.isInteger -> decimal(BigDecimal(n.q.num))
            !decimal && fractionFits(n.q) -> DisplayResult.Fraction(n.q.signum < 0, n.q.num.abs().toString(), n.q.den.toString())
            else -> decimal(n.q.toBigDecimal())
        }
        is Num.Surd -> if (!decimal && surdFits(n)) surd(n) else decimal(BigDecimal(n.toDouble().toString()))
        is Num.Approx -> decimal(BigDecimal(n.d.toString()))
    }

    private fun fractionFits(q: Rational) = q.num.abs().toString().length + q.den.toString().length <= DIGITS

    private fun surdFits(s: Num.Surd): Boolean {
        val c = s.coef.abs()
        return s.rad.toString().length <= 3 && c.num.toString().length <= 3 && c.den.toString().length <= 3
    }

    private fun surd(s: Num.Surd): DisplayResult {
        val c = s.coef.abs()
        return DisplayResult.Surd(
            negative = s.coef.signum < 0,
            coef = if (c.num.toString() == "1") "" else c.num.toString(),
            rad = s.rad.toString(),
            den = if (c.isInteger) "" else c.den.toString(),
        )
    }

    fun decimal(x: BigDecimal): DisplayResult.Decimal {
        if (x.signum() == 0) return DisplayResult.Decimal("0", null)
        val r = x.round(MC)
        val exp = r.precision() - r.scale() - 1                        // floor(log10 |r|)
        return if (exp < -2 || exp >= DIGITS) {
            DisplayResult.Decimal(plain(r.movePointLeft(exp)), exp)
        } else {
            DisplayResult.Decimal(plain(r), null)
        }
    }

    private fun plain(b: BigDecimal): String {
        val s = b.stripTrailingZeros()
        return (if (s.scale() < 0) s.setScale(0) else s).toPlainString()
    }
}
