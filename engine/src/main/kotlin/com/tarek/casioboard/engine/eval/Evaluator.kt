package com.tarek.casioboard.engine.eval

import com.tarek.casioboard.engine.CalcError
import com.tarek.casioboard.engine.math.AngleUnit
import com.tarek.casioboard.engine.math.Functions
import com.tarek.casioboard.engine.math.Num
import com.tarek.casioboard.engine.math.NumOps
import com.tarek.casioboard.engine.parse.Node
import com.tarek.casioboard.engine.parse.Parser

/** What an expression may read: the angle unit, the last answer and the memory. */
data class EvalContext(
    val angle: AngleUnit = AngleUnit.DEG,
    val ans: Num = Num.ZERO,
    val memory: Num = Num.ZERO,
)

object Evaluator {
    private val PI: Num = Num.Approx(Math.PI)
    private val E: Num = Num.Approx(Math.E)

    fun evaluate(text: String, ctx: EvalContext = EvalContext()): Num = eval(Parser.parse(text), ctx)

    fun eval(n: Node, c: EvalContext): Num = when (n) {
        is Node.Number -> NumOps.check(Num.Exact(n.value))
        is Node.Const -> when (n.name) {
            "π" -> PI
            "e" -> E
            "Ans" -> c.ans
            "M" -> c.memory
            else -> throw CalcError.syntax("unknown constant ${n.name}")
        }
        is Node.Neg -> NumOps.neg(eval(n.x, c))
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
                else -> throw CalcError.syntax("unknown operator ${n.op}")
            }
        }
        is Node.Call -> {
            val args = n.args.map { eval(it, c) }
            val x = args[0]
            when (n.name) {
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
                else -> throw CalcError.syntax("unknown function ${n.name}")
            }
        }
    }
}
