package com.tarek.casioboard.engine

import com.tarek.casioboard.engine.eval.EvalContext
import com.tarek.casioboard.engine.eval.Evaluator
import com.tarek.casioboard.engine.format.DisplayFormat
import com.tarek.casioboard.engine.format.Formatter
import com.tarek.casioboard.engine.format.ShowOptions
import com.tarek.casioboard.engine.math.AngleUnit
import com.tarek.casioboard.engine.math.Num
import com.tarek.casioboard.engine.math.Rational
import com.tarek.casioboard.engine.parse.Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Random

/** π forms, ∫, d/dx, Σ, variables, DMS, DRG▶, Rnd, Ran#, Pol/Rec and the display formats. */
class ScientificTest {

    private fun ctx(angle: AngleUnit = AngleUnit.DEG, vars: Map<String, Num> = emptyMap()) =
        EvalContext(angle = angle, vars = vars, random = Random(7))

    private fun eval(s: String, angle: AngleUnit = AngleUnit.DEG, vars: Map<String, Num> = emptyMap()) =
        Evaluator.evaluate(s, ctx(angle, vars))

    private fun shown(s: String, angle: AngleUnit = AngleUnit.DEG, o: ShowOptions = ShowOptions()) =
        Formatter.format(eval(s, angle), o).toText()

    private fun error(s: String, kind: CalcError.Kind) {
        try { fail("$s gave ${eval(s)}") } catch (e: CalcError) { assertEquals(s, kind, e.kind) }
    }

    @Test fun piForms() {
        assertEquals("π", shown("π"))
        assertEquals("2π/3", shown("2π÷3"))
        assertEquals("π/6", shown("sin⁻¹(1÷2)", AngleUnit.RAD))
        assertEquals("3π/4", shown("cos⁻¹(−√(2)÷2)", AngleUnit.RAD))
        assertEquals("1/2", shown("cos(π÷3)", AngleUnit.RAD))
        assertEquals("√(3)/2", shown("sin(2π÷3)", AngleUnit.RAD))
        assertEquals("0", shown("sin(π)", AngleUnit.RAD))
        assertEquals("2", shown("2π÷π"))
        assertEquals("4.141592654", shown("π+1"))
    }

    @Test fun integrals() {
        assertEquals("1", shown("∫(cos(X),0,π÷2)", AngleUnit.RAD))
        assertEquals("9", shown("∫(X²,0,3)"))
        assertEquals("1", shown("∫(1÷X,1,e)"))
        assertEquals("0.7468241328", shown("∫(e^(−X²),0,1)"))
        assertEquals("-9", shown("∫(X²,3,0)"))
        assertEquals("0", shown("∫(X,2,2)"))
        error("∫(1÷X,−1,1)", CalcError.Kind.MATH)
    }

    @Test fun derivatives() {
        assertEquals("12", shown("d/dx(X³,2)"))
        assertEquals("1", shown("d/dx(sin(X),0)", AngleUnit.RAD))
        assertEquals("0.5", shown("d/dx(ln(X),2)"))
        assertEquals("7.389056099", shown("d/dx(e^(X),2)"))
        error("d/dx(√(X),0)", CalcError.Kind.MATH)            // √ is not defined left of 0
    }

    @Test fun sums() {
        assertEquals("55", shown("Σ(X,1,10)"))
        assertEquals("385", shown("Σ(X²,1,10)"))
        assertEquals("137/60", shown("Σ(1÷X,1,5)"))                // exact
        error("Σ(X,1.5,3)", CalcError.Kind.MATH)
        error("Σ(X,5,1)", CalcError.Kind.MATH)
    }

    @Test fun variables() {
        val v = mapOf("A" to Num.of(3), "B" to Num.of(4), "X" to Num.Exact(Rational.of(1, 2)))
        assertEquals(Num.of(5), eval("√(A²+B²)", vars = v))
        assertEquals(Num.Exact(Rational.of(3, 2)), eval("AX", vars = v))
        assertEquals(Num.ZERO, eval("Y"))                            // unused variables are 0
        assertEquals(listOf("A", "X", "B"), Parser.parse("A+X×B−A").variables().toList())
        assertEquals(listOf("A"), Parser.parse("∫(X²+A,0,1)").variables().toList())  // X inside ∫ is bound
    }

    @Test fun equationsOnlyForCalcAndSolve() = error("X=2", CalcError.Kind.SYNTAX)

    @Test fun degreesMinutesSeconds() {
        assertEquals(Num.Exact(Rational.of(5, 2)), eval("2°30°"))
        assertEquals(Num.Exact(Rational.of(9001, 3600)), eval("2°30°1°"))
        val d = Formatter.format(Num.Exact(Rational.of(5, 2)), ShowOptions(dms = true))
        assertEquals("2°30'0\"", d.toText())
        assertEquals("12°15'30\"", Formatter.format(eval("12.2583333333"), ShowOptions(dms = true)).toText())
    }

    @Test fun drgMarks() {
        assertEquals("π/2", shown("90ᴰ", AngleUnit.RAD))
        assertEquals("180", shown("πʳ"))
        assertEquals("90", shown("100ᵍ"))
        assertEquals("100", shown("90ᴰ", AngleUnit.GRA))
        assertEquals("1", shown("sin(90ᴰ)", AngleUnit.RAD))
    }

    @Test fun rndRanAndRanInt() {
        val fix2 = EvalContext(format = DisplayFormat(DisplayFormat.Kind.FIX, 2))
        assertEquals(Num.Exact(Rational.of(67, 100)), Evaluator.evaluate("Rnd(2÷3)", fix2))
        assertEquals(Num.Exact(Rational.of(201, 100)), Evaluator.evaluate("Rnd(2÷3)×3", fix2))
        assertEquals(Num.Exact(Rational.of(3333333333, 10000000000)), eval("Rnd(1÷3)"))
        val r = eval("Ran#")
        assertTrue(r is Num.Exact && (r as Num.Exact).q >= Rational.ZERO && r.q < Rational.ONE)
        repeat(50) {
            val k = Evaluator.evaluate("RanInt#(1,6)", EvalContext(random = Random(it.toLong()))) as Num.Exact
            assertTrue(k.q.isInteger && k.q >= Rational.of(1) && k.q <= Rational.of(6))
        }
        error("RanInt#(6,1)", CalcError.Kind.MATH)
    }

    @Test fun polRec() {
        val p = Evaluator.evaluatePair(Parser.parse("Pol(3,4)"), ctx())!!
        assertEquals(Num.of(5), p.first)
        assertEquals("53.13010235", Formatter.format(p.second).toText())
        val q = Evaluator.evaluatePair(Parser.parse("Pol(−1,0)"), ctx())!!
        assertEquals(Num.of(180), q.second)
        val r = Evaluator.evaluatePair(Parser.parse("Rec(2,60)"), ctx())!!
        assertEquals(Num.of(1), r.first)
        assertEquals("√(3)", Formatter.format(r.second).toText())
        error("Pol(3,4)+1", CalcError.Kind.SYNTAX)
    }

    @Test fun lineModeFractions() {
        assertEquals(Num.Exact(Rational.of(2, 3)), eval("2⌟3"))
        assertEquals(Num.Exact(Rational.of(5, 3)), eval("1⌟2⌟3"))
        assertEquals(Num.Exact(Rational.of(-5, 3)), eval("−1⌟2⌟3"))
        assertEquals(Num.Exact(Rational.of(2, 9)), eval("2⌟3²"))      // powers come before fractions: 2⌟(3²)
    }

    @Test fun displayFormats() {
        val fix3 = ShowOptions(decimal = true, format = DisplayFormat(DisplayFormat.Kind.FIX, 3))
        assertEquals("0.667", Formatter.format(eval("2÷3"), fix3).toText())
        assertEquals("5.000", Formatter.format(eval("5"), ShowOptions(format = DisplayFormat(DisplayFormat.Kind.FIX, 3))).toText())
        assertEquals("2/3", Formatter.format(eval("2÷3"), ShowOptions(format = DisplayFormat(DisplayFormat.Kind.FIX, 3))).toText())
        val sci4 = ShowOptions(format = DisplayFormat(DisplayFormat.Kind.SCI, 4))
        assertEquals("1.235E3", Formatter.format(eval("1234.5"), sci4.copy(decimal = true)).toText())
        assertEquals("1.000E0", Formatter.format(eval("1"), sci4).toText())
        val norm2 = ShowOptions(decimal = true, format = DisplayFormat(DisplayFormat.Kind.NORM, 2))
        assertEquals("0.001", Formatter.format(eval("0.001"), norm2).toText())
        assertEquals("1E-3", Formatter.format(eval("0.001"), ShowOptions(decimal = true)).toText())
    }

    @Test fun engAndMixed() {
        assertEquals("1.234E3", Formatter.format(eval("1234"), ShowOptions(eng = 0)).toText())
        assertEquals("0.001234E6", Formatter.format(eval("1234"), ShowOptions(eng = 1)).toText())
        assertEquals("1234E0", Formatter.format(eval("1234"), ShowOptions(eng = -1)).toText())
        assertEquals("1+2/3", Formatter.format(eval("5÷3"), ShowOptions(mixed = true)).toText())
        assertEquals("-1+2/3", Formatter.format(eval("−5÷3"), ShowOptions(mixed = true)).toText())
    }
}
