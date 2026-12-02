package com.tarek.casioboard.engine

import com.tarek.casioboard.engine.calc.Action
import com.tarek.casioboard.engine.calc.CalculatorController
import com.tarek.casioboard.engine.calc.Key
import com.tarek.casioboard.engine.calc.KeyPad
import com.tarek.casioboard.engine.math.AngleUnit
import com.tarek.casioboard.engine.math.Num
import com.tarek.casioboard.engine.math.Rational
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** Key-by-key behaviour, exactly as the on-screen keys use it (keys → editor → engine → display). */
class ControllerTest {

    private fun calc(vararg keys: Key) = CalculatorController(Random(1)).apply { keys.forEach { press(it) } }
    private fun CalculatorController.keys(vararg k: Key) = apply { k.forEach { press(it) } }
    private fun CalculatorController.shown() = resultDisplay?.toText()

    // ---- basic use ----

    @Test fun keysThenEquals() {
        val c = calc(Key.D2, Key.ADD, Key.D3, Key.MUL, Key.D4, Key.EQUALS)
        assertEquals("14", c.shown())
        assertEquals("2+3×4", c.expressionText)
    }

    @Test fun fractionKey() {
        // □/□ 1 ▼ 3 ▶ + □/□ 1 ▼ 3 =  →  2/3, then S⇔D → 0.6666666667
        val c = calc(Key.FRAC, Key.D1, Key.DOWN, Key.D3, Key.RIGHT, Key.ADD, Key.FRAC, Key.D1, Key.DOWN, Key.D3, Key.EQUALS)
        assertEquals("2/3", c.shown())
        c.press(Key.SD); assertEquals("0.6666666667", c.shown())
        c.press(Key.SD); assertEquals("2/3", c.shown())
    }

    @Test fun mixedFractionsAndAbDc() {
        val c = calc(Key.SHIFT, Key.FRAC, Key.D1, Key.RIGHT, Key.D2, Key.RIGHT, Key.D3, Key.EQUALS)   // 1 2/3
        assertEquals("5/3", c.shown())
        c.keys(Key.SHIFT, Key.SD); assertEquals("1+2/3", c.shown())                               // a b/c ⇔ d/c
        c.keys(Key.SHIFT, Key.SD); assertEquals("5/3", c.shown())
    }

    @Test fun t18_delInsAc() {
        val c = calc(Key.D1, Key.D2, Key.D3)
        c.press(Key.DEL); assertEquals("12", c.expressionText)
        c.keys(Key.LEFT, Key.LEFT, Key.SHIFT, Key.DEL)          // INS: overwrite
        c.press(Key.D9); assertEquals("92", c.expressionText)
        c.keys(Key.SHIFT, Key.DEL, Key.RIGHT, Key.SIN, Key.DEL) // INS off again, then sin( and DEL                               // DEL removes the whole "sin("
        assertEquals("92", c.expressionText)
        c.press(Key.AC); assertEquals("", c.expressionText); assertNull(c.result)
    }

    @Test fun acKeepsAnsAndMemory() {
        val c = calc(Key.D7, Key.EQUALS, Key.MPLUS, Key.AC)
        assertEquals(Num.of(7), c.ans)
        assertEquals(Num.of(7), c.vars["M"])
    }

    @Test fun t19_keyboardInput() {
        val c = CalculatorController()
        c.typeText("2+3*4="); assertEquals("14", c.shown())
        c.typeText("(2+3)*4="); assertEquals("20", c.shown())
        c.typeText("sin(30)="); assertEquals("1/2", c.shown())
        c.typeText("sin30="); assertEquals("1/2", c.shown())
        c.typeText("sinh(0)+1="); assertEquals("1", c.shown())
        c.typeText("2^10+1="); assertEquals("1025", c.shown())
        c.typeText("1/3+1/3="); assertEquals("2/3", c.shown())
        c.typeText("sqrt(8)="); assertEquals("2√(2)", c.shown())
        c.typeText("2pi="); assertEquals("2π", c.shown())
        c.typeText("2E3="); assertEquals("2000", c.shown())
        c.typeText("ln(e)="); assertEquals("1", c.shown())
        c.typeText("2+3xyz="); assertEquals("5", c.shown())
    }

    @Test fun continueFromAnswer() {
        val c = calc(Key.D5, Key.EQUALS, Key.ADD, Key.D2, Key.EQUALS)
        assertEquals("Ans+2", c.expressionText)
        assertEquals("7", c.shown())
        c.press(Key.D3)
        assertEquals("3", c.expressionText)
    }

    @Test fun errorsShowAndRecover() {
        val c = calc(Key.D5, Key.DIV, Key.D0, Key.EQUALS)
        assertEquals(CalcError.Kind.MATH, c.error?.kind)
        c.press(Key.DEL); assertNull(c.error)
        c.keys(Key.D2, Key.EQUALS); assertEquals("5/2", c.shown())
        assertEquals(CalcError.Kind.SYNTAX, calc(Key.D2, Key.ADD, Key.EQUALS).error?.kind)
        assertEquals(CalcError.Kind.SYNTAX, calc(Key.FRAC, Key.D1, Key.EQUALS).error?.kind)   // empty box
    }

    // ---- SHIFT and ALPHA ----

    @Test fun shiftAndAlphaAreOneShot() {
        val c = calc(Key.SHIFT, Key.SIN)
        assertEquals("sin⁻¹(", c.expressionText); assertFalse(c.shift)
        c.keys(Key.AC, Key.ALPHA, Key.NEG); assertEquals("A", c.expressionText); assertFalse(c.alpha)
        c.keys(Key.AC, Key.SHIFT, Key.ALPHA); assertTrue(c.alpha); assertFalse(c.shift)    // ALPHA cancels SHIFT
    }

    @Test fun alphaLetters() {
        val letters = listOf(Key.NEG to "A", Key.DMS to "B", Key.HYP to "C", Key.SIN to "D", Key.COS to "E", Key.TAN to "F",
            Key.RPAREN to "X", Key.SD to "Y", Key.MPLUS to "M")
        for ((k, name) in letters) assertEquals(name, calc(Key.ALPHA, k).expressionText)
        assertEquals("e", calc(Key.ALPHA, Key.EXP10).expressionText)
        assertEquals("π", calc(Key.SHIFT, Key.EXP10).expressionText)
    }

    @Test fun hypMenu() {
        val c = calc(Key.HYP)
        assertNotNull(c.menuView)
        c.press(Key.D1); assertEquals("sinh(", c.expressionText)
        c.keys(Key.AC, Key.HYP, Key.D4, Key.D1, Key.RPAREN, Key.EQUALS)
        assertEquals("0.881373587", c.shown())
    }

    @Test fun angleUnitsAndSetup() {
        val c = calc(Key.SHIFT, Key.MODE)               // SETUP
        assertNotNull(c.menuView)
        c.press(Key.D4); assertEquals(AngleUnit.RAD, c.angle)
        c.keys(Key.SIN, Key.SHIFT, Key.EXP10, Key.DIV, Key.D2, Key.EQUALS)
        assertEquals("1", c.shown())
        c.keys(Key.SHIFT, Key.MODE, Key.D5); assertEquals(AngleUnit.GRA, c.angle)
        c.keys(Key.SHIFT, Key.MODE, Key.D3); assertEquals(AngleUnit.DEG, c.angle)
    }

    @Test fun fixSciNorm() {
        val c = calc(Key.SHIFT, Key.MODE, Key.D6, Key.D3)          // Fix 3
        c.keys(Key.D2, Key.DIV, Key.D3, Key.EQUALS)
        assertEquals("2/3", c.shown())                              // fractions stay fractions
        c.press(Key.SD); assertEquals("0.667", c.shown())
        c.keys(Key.SHIFT, Key.MODE, Key.D8, Key.D1)                 // Norm 1
        c.keys(Key.D2, Key.DIV, Key.D3, Key.EQUALS, Key.SD); assertEquals("0.6666666667", c.shown())
    }

    @Test fun lineIOMode() {
        val c = calc(Key.SHIFT, Key.MODE, Key.D2)                   // LineIO
        assertFalse(c.mathIO)
        c.keys(Key.D2, Key.FRAC, Key.D3, Key.EQUALS)
        assertEquals("0.6666666667", c.shown())                     // decimals first in Line mode
        c.press(Key.SD); assertEquals("2/3", c.shown())
        c.keys(Key.SHIFT, Key.MODE, Key.D1); assertTrue(c.mathIO)
    }

    // ---- CALC, SOLVE, ∫, d/dx, Σ ----

    @Test fun calcAsksForEachVariable() {
        // X² + A,  CALC  X? 3 =  A? 1 =  → 10
        val c = calc(Key.ALPHA, Key.RPAREN, Key.SQUARE, Key.ADD, Key.ALPHA, Key.NEG, Key.CALC)
        assertEquals("X?", c.promptView?.label)
        c.keys(Key.D3, Key.EQUALS)
        assertEquals("A?", c.promptView?.label)
        c.keys(Key.D1, Key.EQUALS)
        assertEquals("10", c.shown())
        // CALC again keeps the last values when = is pressed without typing
        c.keys(Key.CALC, Key.EQUALS, Key.D2, Key.EQUALS)
        assertEquals("11", c.shown())
    }

    @Test fun calcAssignment() {
        // Y = 2X + 1 with X = 4  → Y = 9, stored in Y
        val c = calc(Key.ALPHA, Key.SD, Key.ALPHA, Key.CALC, Key.D2, Key.ALPHA, Key.RPAREN, Key.ADD, Key.D1, Key.CALC, Key.D4, Key.EQUALS)
        assertEquals("Y=9", c.shown())
        assertEquals(Num.of(9), c.vars["Y"])
    }

    @Test fun solveEquation() {
        // X² = 2,  SHIFT CALC (SOLVE)  X? 1 =  → X = 1.414213562, L−R = 0
        val c = calc(Key.ALPHA, Key.RPAREN, Key.SQUARE, Key.ALPHA, Key.CALC, Key.D2, Key.SHIFT, Key.CALC)
        assertEquals("X?", c.promptView?.label)
        c.keys(Key.D1, Key.EQUALS)
        assertEquals("X=1.414213562  L−R=0", c.shown())
        assertEquals(Math.sqrt(2.0), c.vars.getValue("X").toDouble(), 1e-12)
        // from −1 it finds the other root
        c.keys(Key.SHIFT, Key.CALC, Key.SUB, Key.D1, Key.EQUALS)
        assertEquals("X=-1.414213562  L−R=0", c.shown())
    }

    @Test fun solveWithoutEqualsSolvesForZero() {
        val c = calc(Key.ALPHA, Key.RPAREN, Key.SHIFT, Key.SQUARE, Key.SUB, Key.D8, Key.SHIFT, Key.CALC, Key.EQUALS)
        assertEquals("X=2  L−R=0", c.shown())
    }

    @Test fun cantSolve() {
        val c = calc(Key.ALPHA, Key.RPAREN, Key.SQUARE, Key.ADD, Key.D1, Key.SHIFT, Key.CALC, Key.EQUALS)
        assertEquals(CalcError.Kind.CANT_SOLVE, c.error?.kind)
    }

    @Test fun integralDerivativeSumKeys() {
        val i = calc(Key.INTEGRAL, Key.ALPHA, Key.RPAREN, Key.SQUARE, Key.RIGHT, Key.D0, Key.RIGHT, Key.D3, Key.EQUALS)
        assertEquals("9", i.shown())
        val d = calc(Key.SHIFT, Key.INTEGRAL, Key.ALPHA, Key.RPAREN, Key.SHIFT, Key.SQUARE, Key.RIGHT, Key.D2, Key.EQUALS)
        assertEquals("12", d.shown())
        val s = calc(Key.SHIFT, Key.LOGBASE, Key.ALPHA, Key.RPAREN, Key.RIGHT, Key.D1, Key.RIGHT, Key.D1, Key.D0, Key.EQUALS)
        assertEquals("55", s.shown())
        val l = calc(Key.LOGBASE, Key.D2, Key.RIGHT, Key.D8, Key.EQUALS)
        assertEquals("3", l.shown())
    }

    // ---- memory, STO, RCL ----

    @Test fun storeAndRecall() {
        val c = calc(Key.D5, Key.SHIFT, Key.RCL, Key.NEG)       // 5 STO A
        assertEquals(Num.of(5), c.vars["A"])
        c.keys(Key.AC, Key.ALPHA, Key.NEG, Key.MUL, Key.D2, Key.EQUALS)
        assertEquals("10", c.shown())
        c.keys(Key.AC, Key.RCL, Key.NEG)                        // RCL A
        assertEquals("A=5", c.shown())
    }

    @Test fun memoryKeys() {
        val c = calc(Key.D5, Key.MPLUS, Key.D2, Key.MPLUS, Key.D1, Key.SHIFT, Key.MPLUS)
        assertEquals(Num.of(6), c.vars["M"])
        assertTrue(c.memoryInUse)
        c.keys(Key.ALPHA, Key.MPLUS, Key.MUL, Key.D2, Key.EQUALS)
        assertEquals("12", c.shown())
    }

    @Test fun clrMemoryAndSetup() {
        val c = calc(Key.D5, Key.MPLUS, Key.SHIFT, Key.MODE, Key.D4)   // M = 5, Rad
        c.keys(Key.SHIFT, Key.D9, Key.D2, Key.EQUALS)                   // CLR Memory
        assertEquals(Num.ZERO, c.vars["M"]); assertEquals(AngleUnit.RAD, c.angle)
        c.keys(Key.AC, Key.SHIFT, Key.D9, Key.D1, Key.EQUALS)           // CLR Setup
        assertEquals(AngleUnit.DEG, c.angle)
        c.keys(Key.AC, Key.SHIFT, Key.D9, Key.D3, Key.AC)               // cancel
        assertNull(c.menuView)
    }

    // ---- other COMP functions ----

    @Test fun dmsEngDrgPolRec() {
        val c = calc(Key.D2, Key.DMS, Key.D3, Key.D0, Key.DMS, Key.EQUALS)     // 2°30°
        assertEquals("5/2", c.shown())
        c.press(Key.DMS); assertEquals("2°30'0\"", c.shown())
        c.keys(Key.SHIFT, Key.DMS); assertEquals("5/2", c.shown())
        val e = calc(Key.D1, Key.D2, Key.D3, Key.D4, Key.EQUALS, Key.ENG)
        assertEquals("1.234E3", e.shown())
        e.keys(Key.SHIFT, Key.ENG); assertEquals("1234E0", e.shown())
        val r = calc(Key.SHIFT, Key.MODE, Key.D4, Key.D9, Key.D0, Key.SHIFT, Key.ANS, Key.D1, Key.EQUALS)   // Rad: 90°
        assertEquals("π/2", r.shown())
        val p = calc(Key.SHIFT, Key.ADD, Key.D3, Key.SHIFT, Key.RPAREN, Key.D4, Key.RPAREN, Key.EQUALS)     // Pol(3,4)
        assertEquals("r=5  θ=53.13010235", p.shown())
        assertEquals(Num.of(5), p.vars["X"])
    }

    @Test fun percentNprNcrFactorialRndRan() {
        assertEquals("30", calc(Key.D2, Key.D0, Key.D0, Key.MUL, Key.D1, Key.D5, Key.SHIFT, Key.LPAREN, Key.EQUALS).shown())
        assertEquals("20", calc(Key.D5, Key.SHIFT, Key.MUL, Key.D2, Key.EQUALS).shown())
        assertEquals("10", calc(Key.D5, Key.SHIFT, Key.DIV, Key.D2, Key.EQUALS).shown())
        assertEquals("120", calc(Key.D5, Key.SHIFT, Key.RECIP, Key.EQUALS).shown())
        val ran = calc(Key.SHIFT, Key.DOT, Key.EQUALS).result as Num.Exact
        assertTrue(ran.q >= Rational.ZERO && ran.q < Rational.ONE)
        val k = calc(Key.ALPHA, Key.DOT, Key.D1, Key.SHIFT, Key.RPAREN, Key.D6, Key.RPAREN, Key.EQUALS).result as Num.Exact
        assertTrue(k.q.isInteger && k.q >= Rational.of(1) && k.q <= Rational.of(6))
        val rnd = calc(Key.SHIFT, Key.D0, Key.D1, Key.DIV, Key.D3, Key.RPAREN, Key.EQUALS).result
        assertEquals(Num.Exact(Rational.of(3333333333, 10000000000)), rnd)
    }

    @Test fun powersRootsLogsKeys() {
        assertEquals("1024", calc(Key.D2, Key.POWER, Key.D1, Key.D0, Key.EQUALS).shown())
        assertEquals("3", calc(Key.SHIFT, Key.POWER, Key.D3, Key.RIGHT, Key.D2, Key.D7, Key.EQUALS).shown())
        assertEquals("3", calc(Key.SHIFT, Key.SQRT, Key.D2, Key.D7, Key.EQUALS).shown())
        assertEquals("1000", calc(Key.SHIFT, Key.LOG, Key.D3, Key.EQUALS).shown())
        assertEquals("1", calc(Key.LN, Key.SHIFT, Key.LN, Key.D1, Key.RIGHT, Key.RPAREN, Key.EQUALS).shown())
        assertEquals("8", calc(Key.D2, Key.SHIFT, Key.SQUARE, Key.EQUALS).shown())
        assertEquals("7", calc(Key.SHIFT, Key.HYP, Key.SUB, Key.D7, Key.EQUALS).shown())     // Abs
    }

    @Test fun modeMenuOnlyCompWorks() {
        val c = calc(Key.MODE)
        val lines = c.menuView!!.lines
        assertTrue(lines[0].second)
        assertTrue(lines.drop(1).none { it.second })               // CMPLX … VECTOR are greyed out
        c.press(Key.D3)
        assertEquals(CalculatorController.MODE_NOT_YET, c.message)
        c.press(Key.AC); assertNull(c.message)
    }

    @Test fun notYetFunctionsSayItClearly() {
        for (k in listOf(Key.D7, Key.D8, Key.D4, Key.D5, Key.D1, Key.D2, Key.D3, Key.NEG)) {
            val c = calc(Key.SHIFT, k)
            assertEquals("SHIFT $k", CalculatorController.NOT_YET_MESSAGE, c.message)
            assertEquals("SHIFT $k typed nothing", "", c.expressionText)
        }
        assertEquals(CalculatorController.NOT_YET_MESSAGE, calc(Key.ALPHA, Key.ENG).message)
        assertEquals(CalculatorController.NOT_YET_MESSAGE, calc(Key.ALPHA, Key.INTEGRAL).message)
    }

    @Test fun historyRecall() {
        val c = calc(Key.D1, Key.ADD, Key.D1, Key.EQUALS, Key.D2, Key.MUL, Key.D3, Key.EQUALS)
        c.press(Key.UP); assertEquals("2×3", c.expressionText)
        c.press(Key.UP); assertEquals("1+1", c.expressionText); assertEquals("2", c.shown())
        c.press(Key.DOWN); assertEquals("2×3", c.expressionText)
    }

    @Test fun saveAndRestore() {
        val c = calc(Key.FRAC, Key.D1, Key.DOWN, Key.D3, Key.EQUALS, Key.MPLUS, Key.SHIFT, Key.MODE, Key.D4, Key.D4)
        val r = CalculatorController(); r.restoreState(c.saveState())
        assertEquals(c.saveState(), r.saveState())
        assertEquals("4", r.expressionText)
        assertEquals(Num.Exact(Rational.of(1, 3)), r.ans)
        assertEquals(AngleUnit.RAD, r.angle)
        assertEquals(1, r.history.size)
    }

    @Test fun onAndOff() {
        val c = calc(Key.D5, Key.MODE, Key.ON)
        assertNull(c.menuView); assertEquals("", c.expressionText)
        c.keys(Key.SHIFT, Key.AC); assertEquals(1, c.offRequests)
    }

    /** t20: every key, every SHIFT and every ALPHA function on the keypad does something — no dead buttons. */
    @Test fun t20_everyKeyAndFunctionIsConnected() {
        fun scenarios(): List<CalculatorController> = listOf(
            CalculatorController(Random(1)),
            calc(Key.D1, Key.D2, Key.ADD, Key.FRAC, Key.D3, Key.DOWN, Key.D4, Key.RIGHT, Key.LEFT, Key.LEFT),
            calc(Key.D5, Key.MPLUS, Key.D1, Key.EQUALS, Key.D5, Key.DIV, Key.D3, Key.EQUALS),
            calc(Key.D1, Key.EQUALS, Key.D2, Key.EQUALS, Key.UP, Key.UP),
            calc(Key.D2, Key.DMS, Key.D3, Key.D0, Key.DMS, Key.EQUALS, Key.DMS),     // a result shown in ° ′ ″ (for SHIFT ←)
        )
        val specs = KeyPad.allKeys
        assertEquals("50 keys like the real calculator", 50, specs.size)
        assertEquals(Key.values().toSet(), specs.map { it.key }.toSet())
        val used = specs.flatMap { listOfNotNull(it.main, it.shift, it.alpha) }.toSet()
        val unused = Action.values().toSet() - used
        assertTrue("actions not on any key: $unused", unused.isEmpty())
        for (spec in specs) {
            if (spec.key == Key.SHIFT || spec.key == Key.ALPHA) continue
            for (mod in listOf<Key?>(null, Key.SHIFT, Key.ALPHA)) {
                val action = when (mod) { null -> spec.main; Key.SHIFT -> spec.shift; else -> spec.alpha } ?: continue
                val changed = scenarios().any { c ->
                    val before = c.snapshot()
                    if (mod != null) c.press(mod)
                    c.press(spec)
                    c.snapshot() != before
                }
                assertTrue("${mod ?: ""} ${spec.label} ($action) did nothing", changed)
            }
        }
        // pressing every key with every modifier never crashes
        for (spec in specs) for (sc in scenarios()) for (mod in listOf<Key?>(null, Key.SHIFT, Key.ALPHA)) {
            if (mod != null) sc.press(mod)
            sc.press(spec)
            sc.press(Key.EQUALS)
            sc.press(Key.D1); sc.press(Key.EQUALS)
        }
    }

    @Test fun deepNestingDoesNotCrash() {
        val c = CalculatorController()
        repeat(3000) { c.press(Key.LPAREN) }
        c.keys(Key.D1, Key.EQUALS)
        assertNotNull(c.result ?: c.error)
    }
}
