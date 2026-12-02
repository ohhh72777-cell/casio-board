package com.tarek.casioboard.engine.eval

import com.tarek.casioboard.engine.CalcError
import com.tarek.casioboard.engine.format.DisplayFormat
import com.tarek.casioboard.engine.format.Formatter
import com.tarek.casioboard.engine.math.AngleUnit
import com.tarek.casioboard.engine.math.Functions
import com.tarek.casioboard.engine.math.Num
import com.tarek.casioboard.engine.math.NumOps
import com.tarek.casioboard.engine.math.Rational
import com.tarek.casioboard.engine.parse.Node
import com.tarek.casioboard.engine.parse.Parser
import java.math.BigInteger
import java.util.Random

/** What an expression may read: angle unit, Ans, the variables A–F, X, Y, M, the display format and Ran#. */
data class EvalContext(
    val angle: AngleUnit = AngleUnit.DEG,
    val ans: Num = Num.ZERO,
    val vars: Map<String, Num> = emptyMap(),
    val format: DisplayFormat = DisplayFormat.NORM1,
    val random: Random = Random(),
) {
    fun withVar(name: String, v: Num) = copy(vars = vars + (name to v))
}

/** Pol( and Rec( give two values at once. */
data class PairResult(val first: Num, val second: Num, val firstLabel: String, val secondLabel: String)

object Evaluator {
    private val E: Num = Num.Approx(Math.E)

    fun evaluate(text: String, ctx: EvalContext = EvalContext()): Num = eval(Parser.parse(text), ctx)

    /** Pol(x,y) → r, θ and Rec(r,θ) → x, y: only on their own, like the calculator. */
    fun evaluatePair(n: Node, c: EvalContext): PairResult? {
        if (n !is Node.Call || (n.name != "pol" && n.name != "rec")) return null
        val a = eval(n.args[0], c)
        val b = eval(n.args[1], c)
        return if (n.name == "pol") {
            val r = Functions.sqrt(NumOps.add(NumOps.powInt(a, 2), NumOps.powInt(b, 2)))
            if (a.signum == 0 && b.signum == 0) throw CalcError.math("Pol(0,0)")
            val theta = angleOf(a, b, c.angle)
            PairResult(r, theta, "r=", "θ=")
        } else {
            val x = NumOps.mul(a, Functions.cos(b, c.angle))
            val y = NumOps.mul(a, Functions.sin(b, c.angle))
            PairResult(x, y, "X=", "Y=")
        }
    }

    /** The angle of the point (x, y), exact for the special angles. */
    private fun angleOf(x: Num, y: Num, unit: AngleUnit): Num {
        if (x.signum == 0) return Functions.convertAngle(Num.of(if (y.signum > 0) 90 else -90), AngleUnit.DEG, unit)
        val base = Functions.atan(NumOps.div(y, x), unit)
        if (x.signum > 0) return base
        val half = Functions.convertAngle(Num.of(180), AngleUnit.DEG, unit)
        return if (y.signum >= 0) NumOps.add(base, half) else NumOps.sub(base, half)
    }

    fun eval(n: Node, c: EvalContext): Num = when (n) {
        is Node.Number -> NumOps.check(Num.Exact(n.value))
        is Node.Dms -> {
            var v = n.parts[0]
            if (n.parts.size > 1) v += n.parts[1] / Rational.of(60)
            if (n.parts.size > 2) v += n.parts[2] / Rational.of(3600)
            NumOps.check(Num.Exact(v))
        }
        is Node.Const -> when (n.name) {
            "π" -> Num.PI
            "e" -> E
            "Ans" -> c.ans
            "Ran#" -> Num.Exact(Rational.of(c.random.nextInt(1000).toLong(), 1000))
            else -> if (n.name in com.tarek.casioboard.engine.parse.Tokenizer.VARIABLES) c.vars[n.name] ?: Num.ZERO
            else throw CalcError.syntax("unknown constant ${n.name}")
        }
        is Node.Neg -> NumOps.neg(eval(n.x, c))
        is Node.Equation -> throw CalcError.syntax("= is used only with CALC or SOLVE")
        is Node.Binary -> {
            val a = eval(n.a, c)
            val b = eval(n.b, c)
            when (n.op) {
                "+" -> NumOps.add(a, b)
                "−" -> NumOps.sub(a, b)
                "×" -> NumOps.mul(a, b)
                "÷" -> NumOps.div(a, b)
                "^" -> Functions.pow(a, b)
                "ˣ√" -> Functions.nthRoot(a, b)
                "P" -> Functions.nPr(a, b)
                "C" -> Functions.nCr(a, b)
                else -> throw CalcError.syntax("unknown operator ${n.op}")
            }
        }
        is Node.Postfix -> {
            val x = eval(n.x, c)
            when (n.op) {
                "²" -> NumOps.powInt(x, 2)
                "³" -> NumOps.powInt(x, 3)
                "⁻¹" -> Functions.reciprocal(x)
                "!" -> Functions.factorial(x)
                "%" -> Functions.percent(x)
                "°" -> x
                "ᴰ" -> Functions.convertAngle(x, AngleUnit.DEG, c.angle)
                "ʳ" -> Functions.convertAngle(x, AngleUnit.RAD, c.angle)
                "ᵍ" -> Functions.convertAngle(x, AngleUnit.GRA, c.angle)
                else -> throw CalcError.syntax("unknown operator ${n.op}")
            }
        }
        is Node.Call -> call(n, c)
    }

    private fun call(n: Node.Call, c: EvalContext): Num {
        when (n.name) {
            "integral" -> {
                val a = eval(n.args[1], c).toDouble()
                val b = eval(n.args[2], c).toDouble()
                return NumOps.check(Num.Approx(Numerics.integrate(fOfX(n.args[0], c), a, b)))
            }
            "deriv" -> {
                val x0 = eval(n.args[1], c).toDouble()
                return NumOps.check(Num.Approx(snap(Numerics.derivative(fOfX(n.args[0], c), x0))))
            }
            "sum" -> return sum(n, c)
            "pol", "rec" -> throw CalcError.syntax("Pol( and Rec( must be used on their own")
        }
        val args = n.args.map { eval(it, c) }
        val x = args[0]
        return when (n.name) {
            "sin" -> Functions.sin(x, c.angle)
            "cos" -> Functions.cos(x, c.angle)
            "tan" -> Functions.tan(x, c.angle)
            "asin" -> Functions.asin(x, c.angle)
            "acos" -> Functions.acos(x, c.angle)
            "atan" -> Functions.atan(x, c.angle)
            "sinh" -> Functions.sinh(x)
            "cosh" -> Functions.cosh(x)
            "tanh" -> Functions.tanh(x)
            "asinh" -> Functions.asinh(x)
            "acosh" -> Functions.acosh(x)
            "atanh" -> Functions.atanh(x)
            "log" -> if (args.size == 2) Functions.logBase(args[0], args[1]) else Functions.log10(x)
            "ln" -> Functions.ln(x)
            "sqrt" -> Functions.sqrt(x)
            "cbrt" -> Functions.cbrt(x)
            "abs" -> Functions.abs(x)
            "rnd" -> Num.Exact(Formatter.round(x, c.format))
            "ranint" -> {
                val a = args[0].rational; val b = args[1].rational
                if (a == null || b == null || !a.isInteger || !b.isInteger || a > b) throw CalcError.math("RanInt# needs whole numbers a ≤ b")
                val span = (b - a).num + BigInteger.ONE
                if (span.bitLength() > 31) throw CalcError.math("RanInt# range too large")
                Num.Exact(a + Rational.of(c.random.nextInt(span.toInt()).toLong()))
            }
            "linefrac" -> if (args.size == 2) NumOps.div(args[0], args[1])
            else {
                // a⌟b⌟c: a whole number and a fraction with the same sign
                val frac = NumOps.div(args[1], args[2])
                if (args[0].signum < 0) NumOps.sub(args[0], frac) else NumOps.add(args[0], frac)
            }
            else -> throw CalcError.syntax("unknown function ${n.name}")
        }
    }

    /** The body of ∫ or d/dx as a function of X. */
    private fun fOfX(body: Node, c: EvalContext): (Double) -> Double = { x ->
        eval(body, c.withVar("X", Num.Approx(x))).toDouble()
    }

    private fun snap(d: Double) = if (Math.abs(d) < 1e-10) 0.0 else d

    /** Σ(f(X), a, b) for whole numbers a ≤ b; exact when every term is exact. */
    private fun sum(n: Node.Call, c: EvalContext): Num {
        val a = eval(n.args[1], c).rational
        val b = eval(n.args[2], c).rational
        if (a == null || b == null || !a.isInteger || !b.isInteger) throw CalcError.math("Σ needs whole-number limits")
        if (a > b) throw CalcError.math("Σ: start after end")
        if ((b - a).num > BigInteger.valueOf(100_000)) throw CalcError.math("Σ: too many terms")
        var total: Num = Num.ZERO
        var k = a.num
        while (k <= b.num) {
            total = NumOps.add(total, eval(n.args[0], c.withVar("X", Num.Exact(Rational.of(k)))))
            k += BigInteger.ONE
        }
        return total
    }
}
