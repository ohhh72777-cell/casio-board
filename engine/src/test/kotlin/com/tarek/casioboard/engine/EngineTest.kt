package com.tarek.casioboard.engine

import com.tarek.casioboard.engine.eval.EvalContext
import com.tarek.casioboard.engine.eval.Evaluator
import com.tarek.casioboard.engine.format.DisplayResult
import com.tarek.casioboard.engine.format.Formatter
import com.tarek.casioboard.engine.format.ShowOptions
import com.tarek.casioboard.engine.math.AngleUnit
import com.tarek.casioboard.engine.math.Num
import com.tarek.casioboard.engine.math.Rational
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigInteger

/** The calculation engine on its own: text in, exact value or error out. */
class EngineTest {

    private fun eval(s: String, angle: AngleUnit = AngleUnit.DEG) = Evaluator.evaluate(s, EvalContext(angle = angle))

    /** What the screen would show (exact form when it fits). */
    private fun shown(s: String, angle: AngleUnit = AngleUnit.DEG, decimal: Boolean = false) =
        Formatter.format(eval(s, angle), ShowOptions(decimal = decimal)).toText()

    private fun exact(s: String, n: Long, d: Long = 1, angle: AngleUnit = AngleUnit.DEG) =
        assertEquals("$s", Num.Exact(Rational.of(n, d)), eval(s, angle))

    private fun error(s: String, kind: CalcError.Kind, angle: AngleUnit = AngleUnit.DEG) {
        try {
            val v = eval(s, angle)
            fail("$s should give ${kind.label} but gave $v")
        } catch (e: CalcError) {
            assertEquals("$s → ${e.message}", kind, e.kind)
        }
    }

    // ---- the 17 required engine cases ----

    @Test fun t01_precedence() = exact("2+3×4", 14)
    @Test fun t02_brackets() = exact("(2+3)×4", 20)
    @Test fun t03_negativeSquare() = exact("−2²", -4)
    @Test fun t04_squareOfNegative() = exact("(−2)²", 4)
    @Test fun t05_sqrt() = exact("√(9)", 3)
    @Test fun t06_sin30() = exact("sin(30)", 1, 2)
    @Test fun t07_cos60() = exact("cos(60)", 1, 2)
    @Test fun t08_log100() = exact("log(100)", 2)
    @Test fun t09_lnE() = assertEquals("1", shown("ln(e)"))
    @Test fun t10_thirds() {
        exact("1÷3+1÷3", 2, 3)
        assertEquals("2/3", shown("1÷3+1÷3"))
        assertEquals("0.6666666667", shown("1÷3+1÷3", decimal = true))
    }
    @Test fun t11_pointOnePlusPointTwo() {
        exact("0.1+0.2", 3, 10)
        assertEquals("0.3", shown("0.1+0.2", decimal = true))
    }
    @Test fun t12_factorial() = exact("5!", 120)
    @Test fun t13_power() = exact("2^10", 1024)
    @Test fun t14_divisionByZero() {
        error("5÷0", CalcError.Kind.MATH)
        error("1÷(2−2)", CalcError.Kind.MATH)
        error("0⁻¹", CalcError.Kind.MATH)
    }
    @Test fun t15_unclosedBrackets() {
        exact("(2+3", 5)                         // closed automatically at the end, like a Casio
        exact("2×(3+(4", 14)
        error("2+3)", CalcError.Kind.SYNTAX)    // a ")" with no "(" is an error
    }
    @Test fun t16_invalidExpressions() {
        for (s in listOf("2+", "×3", "2××3", "()", "sin()", "1..2", "2+#", ".", "3,4")) error(s, CalcError.Kind.SYNTAX)
    }
    @Test fun t17_angleUnits() {
        exact("sin(90)", 1)
        assertEquals("1", shown("sin(π÷2)", AngleUnit.RAD))
        assertEquals("0.8939966636", shown("sin(90)", AngleUnit.RAD))
        exact("sin(100)", 1, angle = AngleUnit.GRA)
        exact("sin⁻¹(1)", 90)
        assertEquals("π/2", shown("sin⁻¹(1)", AngleUnit.RAD))
        assertEquals("1.570796327", shown("sin⁻¹(1)", AngleUnit.RAD, decimal = true))
        exact("sin⁻¹(1)", 100, angle = AngleUnit.GRA)
    }

    // ---- more checks of the same engine ----

    @Test fun exactRootsAndTrig() {
        assertEquals("√(3)/2", shown("sin(60)"))
        assertEquals("√(2)/2", shown("cos(45)"))
        assertEquals("√(3)", shown("tan(60)"))
        assertEquals("√(3)/3", shown("tan(30)"))
        assertEquals("2√(2)", shown("√(8)"))
        assertEquals("√(2)/2", shown("1÷√(2)"))
        assertEquals("6", shown("√(2)×√(18)"))
        assertEquals("3√(2)", shown("√(2)+√(8)"))
        exact("sin(−30)", -1, 2)
        exact("cos(180)", -1)
        exact("sin(390)", 1, 2)
        exact("sin⁻¹(√(3)÷2)", 60)
        exact("cos⁻¹(1÷2)", 60)
        exact("tan⁻¹(1)", 45)
        exact("tan⁻¹(−√(3))", -60)
        error("tan(90)", CalcError.Kind.MATH)
        error("sin⁻¹(2)", CalcError.Kind.MATH)
    }

    @Test fun powersAndRoots() {
        exact("2^−3", 1, 8)
        exact("2^3^2", 512)                 // powers group right to left
        exact("4^(1÷2)", 2)
        exact("8^(2÷3)", 4)
        exact("27^(−1÷3)", 1, 3)
        exact("∛(−27)", -3)
        exact("3ˣ√(8)", 2)
        exact("(2÷3)³", 8, 27)
        assertEquals("2√(2)", shown("2^(3÷2)"))
        error("√(−4)", CalcError.Kind.MATH)
        error("0^0", CalcError.Kind.MATH)
        error("(−8)^(1÷2)", CalcError.Kind.MATH)
        assertEquals("-2", shown("(−8)^(1÷3)"))
    }

    @Test fun logs() {
        exact("log(0.001)", -3)
        exact("log(2,8)", 3)
        exact("log(10,1000)", 3)
        exact("ln(1)", 0)
        assertEquals("0.3010299957", shown("log(2)"))
        assertEquals("2.718281828", shown("e"))
        assertEquals("7.389056099", shown("e^(2)"))
        error("log(0)", CalcError.Kind.MATH)
        error("ln(−1)", CalcError.Kind.MATH)
    }

    @Test fun countingAndPercent() {
        exact("5ℙ2", 20)
        exact("5ℂ2", 10)
        exact("10ℂ0", 1)
        exact("0!", 1)
        exact("50%", 1, 2)
        exact("200×15%", 30)
        error("3.5!", CalcError.Kind.MATH)
        error("(−1)!", CalcError.Kind.MATH)
        error("70!", CalcError.Kind.MATH)   // over 10^100, like the calculator
        error("2ℂ5", CalcError.Kind.MATH)
        assertEquals("1.711224524E98", shown("69!"))
    }

    @Test fun implicitMultiplicationAndConstants() {
        assertEquals("2π", shown("2π"))
        assertEquals("6.283185307", shown("2π", decimal = true))
        exact("2(3+4)", 14)
        exact("(1+1)(2+3)", 10)
        exact("2sin(30)", 1)
        exact("6÷2(1+2)", 9)                 // same priority as ×, left to right (fx-991ES PLUS / EX)
        assertEquals("1", shown("sin(π÷6)×2", AngleUnit.RAD))
    }

    @Test fun negativesAndAbs() {
        exact("−3+5", 2)
        exact("−(−3)", 3)
        exact("2×−3", -6)
        exact("Abs(−7.5)", 15, 2)
        exact("2−−3", 5)
    }

    @Test fun hyperbolic() {
        exact("sinh(0)", 0)
        exact("cosh(0)", 1)
        assertEquals("1.175201194", shown("sinh(1)"))
        assertEquals("1", shown("sinh⁻¹(sinh(1))"))
        error("cosh⁻¹(0.5)", CalcError.Kind.MATH)
        error("tanh⁻¹(1)", CalcError.Kind.MATH)
    }

    @Test fun scientificNotationAndRange() {
        exact("2ᴇ3", 2000)
        exact("1.5ᴇ−2", 3, 200)
        assertEquals("1E10", shown("10^10"))
        assertEquals("1E-3", shown("0.001", decimal = true))
        assertEquals("0.01", shown("0.01", decimal = true))
        assertEquals("123456789", shown("123456789"))
        assertEquals("1.234567891E10", shown("12345678912"))
        error("10^100", CalcError.Kind.MATH)
        error("1ᴇ99×10", CalcError.Kind.MATH)
    }

    @Test fun fractionDisplay() {
        val d = Formatter.format(eval("−3÷4"))
        assertTrue(d is DisplayResult.Fraction)
        d as DisplayResult.Fraction
        assertEquals(true, d.negative); assertEquals("3", d.num); assertEquals("4", d.den)
        assertEquals("-\\frac{3}{4}", d.toLatex())
        // too many digits for a fraction on screen → decimal, like the calculator
        assertTrue(Formatter.format(eval("123456÷1234567")) is DisplayResult.Decimal)
        assertTrue(Formatter.format(eval("1÷1023")) is DisplayResult.Fraction)
    }

    @Test fun keyboardStyleInput() {
        exact("2*3+4/2", 8)
        exact("2^10", 1024)
        exact("sqrt(16)+abs(-2)", 6)
        exact("-2^2", -4)
        assertEquals("π", shown("pi"))
        assertEquals("3.141592654", shown("pi", decimal = true))
    }

    @Test fun bigExactNumbersStayExact() {
        val v = eval("2^60")
        assertEquals(Num.Exact(Rational.of(BigInteger.ONE.shiftLeft(60))), v)
    }
}
