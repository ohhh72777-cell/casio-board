package com.tarek.casioboard.engine

import com.tarek.casioboard.engine.editor.MTemplate
import com.tarek.casioboard.engine.editor.MathEditor
import com.tarek.casioboard.engine.editor.TemplateKind
import com.tarek.casioboard.engine.eval.Evaluator
import com.tarek.casioboard.engine.math.Num
import com.tarek.casioboard.engine.math.Rational
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Natural Display input: boxes, cursor moves, DEL, and what the engine reads from it. */
class EditorTest {

    private fun MathEditor.type(vararg texts: String) = texts.forEach { insert(it) }
    private fun MathEditor.value() = Evaluator.evaluate(engineText())

    @Test fun fractionBoxes() {
        val e = MathEditor()
        e.insertTemplate(TemplateKind.FRAC)
        e.type("1"); e.right(); e.type("3")            // ▶ goes from numerator to denominator
        e.right()                                       // and out of the fraction
        e.type("+")
        e.insertTemplate(TemplateKind.FRAC)
        e.type("1"); e.down(); e.type("3")              // ▼ also goes to the denominator
        assertEquals(Num.Exact(Rational.of(2, 3)), e.value())
        assertEquals("1/3+1/3", e.linearText())
    }

    @Test fun fractionBindsTighterThanTimesAndMinus() {
        val e = MathEditor()
        e.type("2", "÷")
        e.insertTemplate(TemplateKind.FRAC); e.type("1"); e.right(); e.type("2"); e.right()
        assertEquals(Num.of(4), e.value())             // 2 ÷ (1/2) = 4
        val f = MathEditor()
        f.type("−"); f.insertTemplate(TemplateKind.FRAC); f.type("1"); f.right(); f.type("2"); f.right(); f.type("²")
        assertEquals(Num.Exact(Rational.of(-1, 4)), f.value())   // −(½)²
    }

    @Test fun rootsPowersAndLogBase() {
        val e = MathEditor()
        e.insertTemplate(TemplateKind.SQRT); e.type("8"); e.right()
        assertEquals("2√(2)", com.tarek.casioboard.engine.format.Formatter.format(e.value()).toText())
        val p = MathEditor()
        p.type("2"); p.insertTemplate(TemplateKind.POW); p.type("1", "0"); p.right(); p.type("+", "1")
        assertEquals(Num.of(1025), p.value())          // the exponent box closes with ▶
        val r = MathEditor()
        r.insertTemplate(TemplateKind.ROOT); r.type("3"); r.right(); r.type("2", "7")
        assertEquals(Num.of(3), r.value())
        val l = MathEditor()
        l.insertTemplate(TemplateKind.LOGBASE); l.type("2"); l.right(); l.type("8")
        assertEquals(Num.of(3), l.value())
        val c = MathEditor()
        c.insertTemplate(TemplateKind.CBRT); c.type("−", "8")
        assertEquals(Num.of(-2), c.value())
    }

    @Test fun calculusTemplates() {
        val i = MathEditor()
        i.insertTemplate(TemplateKind.INTEGRAL); i.type("X", "²"); i.right(); i.type("0"); i.right(); i.type("3")
        assertEquals(9.0, i.value().toDouble(), 1e-9)
        val d = MathEditor()
        d.insertTemplate(TemplateKind.DERIV); d.type("X", "³"); d.right(); d.type("2")
        assertEquals(12.0, d.value().toDouble(), 1e-9)
        val s = MathEditor()
        s.insertTemplate(TemplateKind.SUM); s.type("X"); s.right(); s.type("1"); s.right(); s.type("1", "0")
        assertEquals(Num.of(55), s.value())
        val u = MathEditor()
        u.insertTemplate(TemplateKind.INTEGRAL); u.type("X"); u.down(); u.type("1"); u.up(); u.type("2")
        assertEquals(1.5, u.value().toDouble(), 1e-9)   // ▼ lower limit, ▲ upper limit
    }

    @Test fun emptyBoxIsSyntaxError() {
        val e = MathEditor()
        e.insertTemplate(TemplateKind.FRAC); e.type("1")
        try { e.value(); throw AssertionError("should fail") } catch (x: CalcError) { assertEquals(CalcError.Kind.SYNTAX, x.kind) }
    }

    @Test fun delInsideAndAroundBoxes() {
        val e = MathEditor()
        e.type("5")
        e.insertTemplate(TemplateKind.FRAC)
        e.backspace()                                   // empty fraction: DEL removes it
        assertEquals("5", e.linearText())
        e.insertTemplate(TemplateKind.FRAC); e.type("1"); e.right(); e.type("2"); e.right()
        e.backspace()                                   // a full fraction is entered, not deleted
        e.backspace()                                   // removes the 2
        assertEquals("51/", e.linearText().replace("()", ""))
    }

    @Test fun cursorWrapsAround() {
        val e = MathEditor()
        e.type("1", "2")
        e.right()                                       // at the end → wraps to the start
        e.type("9")
        assertEquals("912", e.linearText())
        e.moveToStart(); e.left()                       // at the start → wraps to the end
        e.type("0")
        assertEquals("9120", e.linearText())
    }

    @Test fun overwriteMode() {
        val e = MathEditor()
        e.type("1", "2", "3")
        e.moveToStart(); e.overwrite = true
        e.type("9")
        assertEquals("923", e.linearText())
    }

    @Test fun saveAndLoadKeepsBoxes() {
        val e = MathEditor()
        e.type("2", "+")
        e.insertTemplate(TemplateKind.FRAC); e.type("1", "|", "{"); e.right(); e.insertTemplate(TemplateKind.SQRT); e.type("3")
        val copy = MathEditor(); copy.decode(e.encode())
        assertEquals(e.encode(), copy.encode())
        assertTrue(copy.root.items[2] is MTemplate)
        assertEquals(e.linearText(), copy.linearText())
    }

    @Test fun keysThatMustNotMerge() {
        val e = MathEditor()
        e.type("2", "10"); e.insertTemplate(TemplateKind.POW); e.type("3")   // 2 then 10■: 2×10³
        assertEquals(Num.of(2000), e.value())
        val s = MathEditor()
        s.type("2", "ᴇ", "−", "3")
        assertEquals(Num.Exact(Rational.of(1, 500)), s.value())
    }
}
