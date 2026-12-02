package com.tarek.casioboard.engine

import com.tarek.casioboard.engine.calc.CalculatorController
import com.tarek.casioboard.engine.calc.KeyId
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

/** The key-by-key behaviour, exactly as the screen uses it (integration of keys → engine → display). */
class ControllerTest {

    private fun calc(vararg keys: KeyId) = CalculatorController().apply { keys.forEach { perform(it) } }
    private fun CalculatorController.shown() = resultDisplay?.toText()

    @Test fun keysThenEquals() {
        val c = calc(KeyId.D2, KeyId.ADD, KeyId.D3, KeyId.MUL, KeyId.D4, KeyId.EQUALS)
        assertEquals("14", c.shown())
        assertEquals("2+3×4", c.expressionText)
    }

    @Test fun t18_delete_backspace_ac() {
        val c = calc(KeyId.D1, KeyId.D2, KeyId.D3)
        c.perform(KeyId.DEL)                                    // backspace removes the 3
        assertEquals("12", c.expressionText)
        c.perform(KeyId.LEFT); c.perform(KeyId.LEFT)              // cursor before the 1
        c.perform(KeyId.FWD_DEL)                                // delete removes the 1
        assertEquals("2", c.expressionText)
        c.perform(KeyId.SIN); c.perform(KeyId.DEL)              // DEL removes the whole "sin("
        assertEquals("2", c.expressionText)
        c.perform(KeyId.AC)
        assertEquals("", c.expressionText)
        assertNull(c.result)
    }

    @Test fun acKeepsAnsAndMemory() {
        val c = calc(KeyId.D7, KeyId.EQUALS, KeyId.M_PLUS, KeyId.AC)
        assertEquals(Num.of(7), c.ans)
        assertEquals(Num.of(7), c.memory)
    }

    @Test fun t19_keyboardInput() {
        val c = CalculatorController()
        c.typeText("2+3*4=")
        assertEquals("14", c.shown())
        c.typeText("(2+3)*4=")
        assertEquals("20", c.shown())
        c.typeText("sin(30)=")
        assertEquals("1/2", c.shown())
        c.typeText("2^10+1=")
        assertEquals("1025", c.shown())
        c.typeText("1/3+1/3=")
        assertEquals("2/3", c.shown())
    }

    @Test fun physicalKeyboardOneKeyAtATime() {
        fun typed(s: String): String? { val c = CalculatorController(); s.forEach { c.typeKey(it) }; return c.shown() }
        assertEquals("1/2", typed("sin(30)\n"))
        assertEquals("1/2", typed("sin30\n"))
        assertEquals("1", typed("sinh(0)+1\n"))
        assertEquals("2√(2)", typed("sqrt(8)\n"))
        assertEquals("14", typed("2+3*4\n"))
        assertEquals("2", typed("log(100)\n"))
        assertEquals("1", typed("ln(e)\n"))
        assertEquals("6.283185307", typed("2pi\n"))
        assertEquals("2000", typed("2E3\n"))
        assertEquals("5", typed("2+3xyz\n"))           // unknown letters are ignored
    }

    @Test fun continueFromAnswer() {
        val c = calc(KeyId.D5, KeyId.EQUALS, KeyId.ADD, KeyId.D2, KeyId.EQUALS)
        assertEquals("Ans+2", c.expressionText)
        assertEquals("7", c.shown())
        c.perform(KeyId.D3)                                     // a digit starts a new calculation
        assertEquals("3", c.expressionText)
    }

    @Test fun cursorEditing() {
        val c = calc(KeyId.D1, KeyId.ADD, KeyId.D3)
        c.perform(KeyId.LEFT); c.perform(KeyId.LEFT)
        c.perform(KeyId.D2)                                     // insert at the cursor
        assertEquals("12+3", c.expressionText)
        c.perform(KeyId.EQUALS)
        assertEquals("15", c.shown())
        c.perform(KeyId.LEFT)                                   // back to editing after a result
        assertTrue(c.editing)
        c.perform(KeyId.DEL)
        assertEquals("12+", c.expressionText)
    }

    @Test fun errorsShowAndRecover() {
        val c = calc(KeyId.D5, KeyId.DIV, KeyId.D0, KeyId.EQUALS)
        assertEquals(CalcError.Kind.MATH, c.error?.kind)
        c.perform(KeyId.DEL)                                    // back to the expression to fix it
        assertNull(c.error)
        c.perform(KeyId.D2); c.perform(KeyId.EQUALS)
        assertEquals("5/2", c.shown())
        val s = calc(KeyId.D2, KeyId.ADD, KeyId.EQUALS)
        assertEquals(CalcError.Kind.SYNTAX, s.error?.kind)
    }

    @Test fun fractionDecimalToggle() {
        val c = calc(KeyId.D1, KeyId.DIV, KeyId.D3, KeyId.EQUALS)
        assertEquals("1/3", c.shown())
        assertTrue(c.canToggle)
        c.perform(KeyId.SD)
        assertEquals("0.3333333333", c.shown())
        c.perform(KeyId.SD)
        assertEquals("1/3", c.shown())
    }

    @Test fun shiftAndHyp() {
        val c = CalculatorController()
        val sinKey = KeyPad.allKeys.first { it.main == KeyId.SIN }
        val shiftKey = KeyPad.allKeys.first { it.main == KeyId.SHIFT }
        c.press(shiftKey); c.press(sinKey)
        assertEquals("sin⁻¹(", c.expressionText)
        assertFalse(c.shift)
        c.perform(KeyId.AC)
        c.perform(KeyId.HYP); c.perform(KeyId.SIN)
        assertEquals("sinh(", c.expressionText)
        assertFalse(c.hyp)
    }

    @Test fun angleKey() {
        val c = CalculatorController()
        assertEquals(AngleUnit.DEG, c.angle)
        c.perform(KeyId.DRG); assertEquals(AngleUnit.RAD, c.angle)
        c.perform(KeyId.DRG); assertEquals(AngleUnit.GRA, c.angle)
        c.perform(KeyId.DRG); assertEquals(AngleUnit.DEG, c.angle)
        c.angle = AngleUnit.RAD
        c.typeText("sin(π/2)=")
        assertEquals("1", c.shown())
    }

    @Test fun memoryKeys() {
        val c = calc(KeyId.D5, KeyId.M_PLUS, KeyId.D2, KeyId.M_PLUS, KeyId.D1, KeyId.M_MINUS)
        assertEquals(Num.of(6), c.memory)
        c.perform(KeyId.MR); c.perform(KeyId.MUL); c.perform(KeyId.D2); c.perform(KeyId.EQUALS)
        assertEquals("12", c.shown())
        c.perform(KeyId.MC)
        assertEquals(Num.ZERO, c.memory)
    }

    @Test fun historyRecall() {
        val c = calc(KeyId.D1, KeyId.ADD, KeyId.D1, KeyId.EQUALS, KeyId.D2, KeyId.MUL, KeyId.D3, KeyId.EQUALS)
        c.perform(KeyId.UP)
        assertEquals("2×3", c.expressionText)
        c.perform(KeyId.UP)
        assertEquals("1+1", c.expressionText)
        assertEquals("2", c.shown())
        c.perform(KeyId.DOWN)
        assertEquals("2×3", c.expressionText)
    }

    @Test fun tenPowerKeyDoesNotMergeWithDigits() {
        val c = calc(KeyId.D2, KeyId.TEN_POW, KeyId.D3, KeyId.EQUALS)   // 2 × 10^3
        assertEquals("2000", c.shown())
        val d = calc(KeyId.D2, KeyId.EXP10, KeyId.NEG, KeyId.D3, KeyId.EQUALS)  // 2ᴇ−3
        assertEquals(Num.Exact(Rational.of(1, 500)), d.result)
    }

    @Test fun saveAndRestore() {
        val c = calc(KeyId.D1, KeyId.DIV, KeyId.D3, KeyId.EQUALS, KeyId.M_PLUS, KeyId.DRG, KeyId.D4)
        val m = c.saveState()
        val r = CalculatorController(); r.restoreState(m)
        assertEquals(c.snapshot(), r.snapshot())
        assertEquals("4", r.expressionText)
        assertEquals(Num.Exact(Rational.of(1, 3)), r.ans)
        assertEquals(1, r.history.size)
    }

    /** t20: every key and every SHIFT function on the keypad does something — no dead buttons. */
    @Test fun t20_everyKeyIsConnected() {
        fun scenarios(): List<CalculatorController> = listOf(
            CalculatorController(),
            calc(KeyId.D1, KeyId.D2, KeyId.ADD, KeyId.D3, KeyId.LEFT, KeyId.LEFT),
            calc(KeyId.D5, KeyId.M_PLUS, KeyId.D1, KeyId.EQUALS, KeyId.D1, KeyId.DIV, KeyId.D3, KeyId.EQUALS),
            calc(KeyId.D1, KeyId.EQUALS, KeyId.D2, KeyId.EQUALS, KeyId.UP, KeyId.UP),   // browsing the history (for ▼)
        )
        val ids = KeyPad.allKeys.flatMap { listOfNotNull(it.main, it.shift) }.toSet()
        assertEquals("every action is on the keypad", KeyId.values().toSet(), ids)
        for (id in ids) {
            val changed = scenarios().any { c ->
                val before = c.snapshot()
                c.perform(id)
                c.snapshot() != before
            }
            assertTrue("key $id did nothing in any situation", changed)
        }
        // pressing through the real key objects (with SHIFT) never crashes
        for (key in KeyPad.allKeys) for (sc in scenarios()) {
            sc.press(key)
            sc.press(KeyPad.allKeys.first { it.main == KeyId.SHIFT }); sc.press(key)
            sc.perform(KeyId.EQUALS)
        }
    }

    @Test fun deepNestingDoesNotCrash() {
        val c = CalculatorController()
        repeat(3000) { c.perform(KeyId.LPAREN) }
        c.perform(KeyId.D1); c.perform(KeyId.EQUALS)
        assertNotNull(c.result ?: c.error)
    }
}
