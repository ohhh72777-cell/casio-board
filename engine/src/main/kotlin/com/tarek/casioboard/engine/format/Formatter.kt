package com.tarek.casioboard.engine.format

import com.tarek.casioboard.engine.math.Num
import com.tarek.casioboard.engine.math.Rational
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode

/** SETUP 6–8: how decimals are shown. Norm 1 is the Casio default. */
data class DisplayFormat(val kind: Kind = Kind.NORM, val digits: Int = 1) {
    enum class Kind { NORM, FIX, SCI }

    val label: String
        get() = when (kind) {
            Kind.NORM -> "Norm$digits"
            Kind.FIX -> "Fix$digits"
            Kind.SCI -> "Sci$digits"
        }

    companion object {
        val NORM1 = DisplayFormat(Kind.NORM, 1)
        fun parse(s: String): DisplayFormat? = runCatching {
            val d = s.last().digitToInt()
            when {
                s.startsWith("Norm") -> DisplayFormat(Kind.NORM, d)
                s.startsWith("Fix") -> DisplayFormat(Kind.FIX, d)
                s.startsWith("Sci") -> DisplayFormat(Kind.SCI, d)
                else -> null
            }
        }.getOrNull()
    }
}

/** How a result is shown. The screen draws these as real fractions, roots, powers of ten. */
sealed class DisplayResult {
    /** num/den with a sign, e.g. −2/3. */
    data class Fraction(val negative: Boolean, val num: String, val den: String) : DisplayResult()

    /** whole num/den, e.g. 1 2/3 (SETUP ab/c, or SHIFT S⇔D). */
    data class Mixed(val negative: Boolean, val whole: String, val num: String, val den: String) : DisplayResult()

    /** (coef √rad) / den, e.g. 3√2/4; coef and den are "" when 1. */
    data class Surd(val negative: Boolean, val coef: String, val rad: String, val den: String) : DisplayResult()

    /** (num π) / den, e.g. 2π/3; num and den are "" when 1. */
    data class PiForm(val negative: Boolean, val num: String, val den: String) : DisplayResult()

    /** mantissa × 10^exponent; exponent is null for an ordinary number. */
    data class Decimal(val mantissa: String, val exponent: Int?) : DisplayResult()

    /** Degrees, minutes, seconds: 2°30°0° on the screen. */
    data class Dms(val negative: Boolean, val deg: String, val min: String, val sec: String) : DisplayResult()

    /** Several labelled values, e.g. "r=5" / "θ=53.13010235", or "X=1.41" / "L−R=0". */
    data class Lines(val lines: List<Pair<String, DisplayResult>>) : DisplayResult()

    /** Plain text, e.g. "2/3", "3√(2)/4", "1.5E12". */
    fun toText(): String = when (this) {
        is Fraction -> (if (negative) "-" else "") + "$num/$den"
        is Mixed -> (if (negative) "-" else "") + "$whole+$num/$den"
        is Surd -> (if (negative) "-" else "") + coef + "√($rad)" + (if (den.isEmpty()) "" else "/$den")
        is PiForm -> (if (negative) "-" else "") + num + "π" + (if (den.isEmpty()) "" else "/$den")
        is Decimal -> if (exponent == null) mantissa else "${mantissa}E$exponent"
        is Dms -> (if (negative) "-" else "") + "$deg°$min'$sec\""
        is Lines -> lines.joinToString("  ") { it.first + it.second.toText() }
    }

    /** LaTeX, for copying into documents. */
    fun toLatex(): String = when (this) {
        is Fraction -> (if (negative) "-" else "") + "\\frac{$num}{$den}"
        is Mixed -> (if (negative) "-" else "") + "$whole\\frac{$num}{$den}"
        is Surd -> {
            val top = coef + "\\sqrt{$rad}"
            (if (negative) "-" else "") + if (den.isEmpty()) top else "\\frac{$top}{$den}"
        }
        is PiForm -> {
            val top = "$num\\pi"
            (if (negative) "-" else "") + if (den.isEmpty()) top else "\\frac{$top}{$den}"
        }
        is Decimal -> if (exponent == null) mantissa else "$mantissa\\times10^{$exponent}"
        is Dms -> (if (negative) "-" else "") + "$deg^\\circ$min'$sec''"
        is Lines -> lines.joinToString(",\\ ") { it.first + it.second.toLatex() }
    }
}

/** What the screen asks for: exact or decimal, improper or mixed, DMS, engineering steps. */
data class ShowOptions(
    val decimal: Boolean = false,
    val mixed: Boolean = false,
    val dms: Boolean = false,
    val eng: Int? = null,                      // null = off; 0, +1, −1… = engineering steps
    val format: DisplayFormat = DisplayFormat.NORM1,
)

/**
 * Casio-style formatting: exact fractions, roots and π forms when they fit on the screen,
 * otherwise 10 significant digits (Norm 1: ×10ⁿ below 0.01 or from 10¹⁰), or the Fix/Sci setting.
 */
object Formatter {
    private const val DIGITS = 10

    /** Can S⇔D switch this result between an exact form and a decimal? */
    fun canToggle(n: Num): Boolean = when (n) {
        is Num.Exact -> !n.q.isInteger && fractionFits(n.q)
        is Num.Surd -> surdFits(n)
        is Num.PiQ -> piFits(n.q)
        is Num.Approx -> false
    }

    /** Can a b/c ⇔ d/c switch this result between improper and mixed? */
    fun canMix(n: Num) = n is Num.Exact && !n.q.isInteger && fractionFits(n.q) && n.q.num.abs() > n.q.den

    fun format(n: Num, o: ShowOptions = ShowOptions()): DisplayResult {
        if (o.dms) return dms(n.toDouble())
        if (o.eng != null) return eng(toBig(n), o.eng)
        val exactShown = !o.decimal                 // Fix/Sci change decimals only; fractions stay fractions
        return when (n) {
            is Num.Exact -> when {
                n.q.isInteger -> decimal(BigDecimal(n.q.num), o.format)
                exactShown && fractionFits(n.q) -> if (o.mixed && canMix(n)) mixed(n.q) else
                    DisplayResult.Fraction(n.q.signum < 0, n.q.num.abs().toString(), n.q.den.toString())
                else -> decimal(n.q.toBigDecimal(), o.format)
            }
            is Num.Surd -> if (exactShown && surdFits(n)) surd(n) else decimal(toBig(n), o.format)
            is Num.PiQ -> if (exactShown && piFits(n.q)) pi(n.q) else decimal(toBig(n), o.format)
            is Num.Approx -> decimal(toBig(n), o.format)
        }
    }

    private fun toBig(n: Num): BigDecimal = when (n) {
        is Num.Exact -> n.q.toBigDecimal()
        else -> BigDecimal(n.toDouble().toString())
    }

    private fun fractionFits(q: Rational) = q.num.abs().toString().length + q.den.toString().length <= DIGITS

    private fun surdFits(s: Num.Surd): Boolean {
        val c = s.coef.abs()
        return s.rad.toString().length <= 3 && c.num.toString().length <= 3 && c.den.toString().length <= 3
    }

    private fun piFits(q: Rational) = q.num.abs().toString().length <= 3 && q.den.toString().length <= 3

    private fun surd(s: Num.Surd): DisplayResult {
        val c = s.coef.abs()
        return DisplayResult.Surd(
            negative = s.coef.signum < 0,
            coef = if (c.num == BigInteger.ONE) "" else c.num.toString(),
            rad = s.rad.toString(),
            den = if (c.isInteger) "" else c.den.toString(),
        )
    }

    private fun pi(q: Rational): DisplayResult {
        val a = q.abs()
        return DisplayResult.PiForm(q.signum < 0, if (a.num == BigInteger.ONE) "" else a.num.toString(), if (a.isInteger) "" else a.den.toString())
    }

    private fun mixed(q: Rational): DisplayResult {
        val a = q.abs()
        val w = a.num / a.den
        val r = a.num - w * a.den
        return DisplayResult.Mixed(q.signum < 0, w.toString(), r.toString(), a.den.toString())
    }

    /** Degrees–minutes–seconds, seconds rounded to what fits in 10 digits. */
    fun dms(v: Double): DisplayResult.Dms {
        val neg = v < 0
        var a = BigDecimal(Math.abs(v).toString())
        var d = a.toBigInteger()
        var rest = (a - BigDecimal(d)) * BigDecimal(60)
        var m = rest.toBigInteger()
        var sec = ((rest - BigDecimal(m)) * BigDecimal(60))
        val secDigits = maxOf(0, DIGITS - d.toString().length - 2 - 2)
        sec = sec.setScale(secDigits, RoundingMode.HALF_UP)
        if (sec >= BigDecimal(60)) { sec = sec.subtract(BigDecimal(60)); m += BigInteger.ONE }
        if (m >= BigInteger.valueOf(60)) { m -= BigInteger.valueOf(60); d += BigInteger.ONE }
        return DisplayResult.Dms(neg, d.toString(), m.toString(), plain(sec))
    }

    /** ENG: exponent a multiple of 3; each step moves it by 3 (ENG +1, SHIFT ENG −1). */
    fun eng(x: BigDecimal, step: Int): DisplayResult.Decimal {
        if (x.signum() == 0) return DisplayResult.Decimal("0", 0)
        val r = x.round(MathContext(DIGITS, RoundingMode.HALF_UP))
        val e10 = r.precision() - r.scale() - 1
        val base = Math.floorDiv(e10, 3) * 3 + 3 * step
        val mant = r.movePointLeft(base)
        return DisplayResult.Decimal(plain(mant.round(MathContext(DIGITS + 3, RoundingMode.HALF_UP))), base)
    }

    fun decimal(x: BigDecimal, f: DisplayFormat = DisplayFormat.NORM1): DisplayResult.Decimal {
        if (x.signum() == 0) return when (f.kind) {
            DisplayFormat.Kind.FIX -> DisplayResult.Decimal(BigDecimal.ZERO.setScale(f.digits).toPlainString(), null)
            DisplayFormat.Kind.SCI -> DisplayResult.Decimal(BigDecimal.ZERO.setScale(sciDigits(f) - 1).toPlainString(), 0)
            else -> DisplayResult.Decimal("0", null)
        }
        when (f.kind) {
            DisplayFormat.Kind.FIX -> {
                val fixed = x.setScale(f.digits, RoundingMode.HALF_UP)
                if (x.abs() < BigDecimal("1E10") && fixed.precision() <= DIGITS + f.digits) return DisplayResult.Decimal(fixed.toPlainString(), null)
                return normal(x, 1)
            }
            DisplayFormat.Kind.SCI -> {
                val r = x.round(MathContext(sciDigits(f), RoundingMode.HALF_UP))
                val exp = r.precision() - r.scale() - 1
                return DisplayResult.Decimal(r.movePointLeft(exp).setScale(sciDigits(f) - 1, RoundingMode.HALF_UP).toPlainString(), exp)
            }
            DisplayFormat.Kind.NORM -> return normal(x, f.digits)
        }
    }

    private fun sciDigits(f: DisplayFormat) = if (f.digits == 0) 10 else f.digits

    /** Norm 1: ×10ⁿ below 0.01; Norm 2: below 10⁻⁹. Both from 10¹⁰. */
    private fun normal(x: BigDecimal, norm: Int): DisplayResult.Decimal {
        val r = x.round(MathContext(DIGITS, RoundingMode.HALF_UP))
        val exp = r.precision() - r.scale() - 1
        val small = if (norm == 2) -9 else -2
        return if (exp < small || exp >= DIGITS) DisplayResult.Decimal(plain(r.movePointLeft(exp)), exp)
        else DisplayResult.Decimal(plain(r), null)
    }

    /** Rnd: the value rounded the way it is shown (Fix/Sci digits, or 10 significant digits). */
    fun round(n: Num, f: DisplayFormat): Rational {
        val x = toBig(n)
        if (x.signum() == 0) return Rational.ZERO
        val r = when (f.kind) {
            DisplayFormat.Kind.FIX -> x.setScale(f.digits, RoundingMode.HALF_UP)
            DisplayFormat.Kind.SCI -> x.round(MathContext(sciDigits(f), RoundingMode.HALF_UP))
            DisplayFormat.Kind.NORM -> x.round(MathContext(DIGITS, RoundingMode.HALF_UP))
        }
        return Rational.fromBigDecimal(r)
    }

    private fun plain(b: BigDecimal): String {
        val s = b.stripTrailingZeros()
        return (if (s.scale() < 0) s.setScale(0) else s).toPlainString()
    }
}
