package com.tarek.casioboard.engine.parse

import com.tarek.casioboard.engine.CalcError
import com.tarek.casioboard.engine.math.Rational
import java.math.BigInteger

sealed class Token(val pos: Int) {
    class Number(val value: Rational, pos: Int) : Token(pos)
    class Const(val name: String, pos: Int) : Token(pos)          // π, e, Ans, M
    class Func(val name: String, val hasParen: Boolean, pos: Int) : Token(pos)
    class Op(val op: String, pos: Int) : Token(pos)               // + − × ÷ ^ P C ˣ√
    class Postfix(val op: String, pos: Int) : Token(pos)          // ² ³ ⁻¹ ! %
    class LParen(pos: Int) : Token(pos)
    class RParen(pos: Int) : Token(pos)
    class Comma(pos: Int) : Token(pos)

    override fun toString() = javaClass.simpleName
}

/**
 * Turns calculator text into tokens. Accepts both the calculator's own symbols (× ÷ − √ π ᴇ ...)
 * and plain keyboard text (* / - sqrt pi ...). Capital letters A–F, X, Y, M are the memory variables.
 * The zero-width space U+200B only separates two keys typed one after the other (e.g. 2 then 10ˣ).
 */
object Tokenizer {
    const val SEP = '​'

    /** Canonical function names, and the spellings that mean them. Longest spellings are tried first. */
    private val FUNCS: List<Pair<String, String>> = listOf(
        "sinh⁻¹" to "asinh", "cosh⁻¹" to "acosh", "tanh⁻¹" to "atanh",
        "sin⁻¹" to "asin", "cos⁻¹" to "acos", "tan⁻¹" to "atan",
        "asinh" to "asinh", "acosh" to "acosh", "atanh" to "atanh",
        "asin" to "asin", "acos" to "acos", "atan" to "atan",
        "sinh" to "sinh", "cosh" to "cosh", "tanh" to "tanh",
        "sin" to "sin", "cos" to "cos", "tan" to "tan",
        "log" to "log", "ln" to "ln",
        "sqrt" to "sqrt", "cbrt" to "cbrt", "√" to "sqrt", "∛" to "cbrt",
        "Abs" to "abs", "abs" to "abs",
        "∫" to "integral", "d/dx" to "deriv", "Σ" to "sum",
        "Pol" to "pol", "Rec" to "rec", "Rnd" to "rnd", "RanInt#" to "ranint",
    ).sortedByDescending { it.first.length }

    /** Constants and the memory variables A–F, X, Y, M. */
    private val CONSTS: List<Pair<String, String>> = (listOf(
        "Ans" to "Ans", "Ran#" to "Ran#", "pi" to "π", "π" to "π", "e" to "e",
    ) + VARIABLES.map { it to it }).sortedByDescending { it.first.length }

    val VARIABLES: List<String> get() = listOf("A", "B", "C", "D", "E", "F", "X", "Y", "M")

    fun tokenize(text: String): List<Token> {
        val out = ArrayList<Token>()
        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]
            when {
                c == ' ' || c == SEP -> { i++; continue }
                c.isDigit() || c == '.' -> { i = readNumber(text, i, out); continue }
                c == '(' -> out += Token.LParen(i)
                c == ')' -> out += Token.RParen(i)
                c == ',' -> out += Token.Comma(i)
                c == '+' -> out += Token.Op("+", i)
                c == '-' || c == '−' -> out += Token.Op("−", i)
                c == '*' || c == '×' -> out += Token.Op("×", i)
                c == '/' || c == '÷' -> out += Token.Op("÷", i)
                c == '^' -> out += Token.Op("^", i)
                c == 'ℙ' -> out += Token.Op("P", i)                  // nPr
                c == 'ℂ' -> out += Token.Op("C", i)                  // nCr
                c == '=' -> out += Token.Op("=", i)                  // only in CALC / SOLVE equations
                c == '⌟' -> out += Token.Op("⌟", i)                  // a⌟b fraction in Line mode
                c == '°' -> out += Token.Postfix("°", i)             // degrees-minutes-seconds
                c == 'ᴰ' -> out += Token.Postfix("ᴰ", i)             // DRG▶ markers: degrees,
                c == 'ʳ' -> out += Token.Postfix("ʳ", i)             // radians,
                c == 'ᵍ' -> out += Token.Postfix("ᵍ", i)             // grads
                c == '²' -> out += Token.Postfix("²", i)
                c == '³' -> out += Token.Postfix("³", i)
                c == '!' -> out += Token.Postfix("!", i)
                c == '%' -> out += Token.Postfix("%", i)
                text.startsWith("⁻¹", i) -> { out += Token.Postfix("⁻¹", i); i += 2; continue }
                text.startsWith("ˣ√", i) -> { out += Token.Op("ˣ√", i); i += 2; continue }
                else -> {
                    val f = FUNCS.firstOrNull { text.startsWith(it.first, i) }
                    if (f != null) {
                        var j = i + f.first.length
                        val paren = j < n && text[j] == '('
                        if (paren) j++
                        out += Token.Func(f.second, paren, i)
                        i = j
                        continue
                    }
                    val k = CONSTS.firstOrNull { text.startsWith(it.first, i) }
                    if (k != null) { out += Token.Const(k.second, i); i += k.first.length; continue }
                    throw CalcError.syntax("unknown symbol '$c'", i)
                }
            }
            i++
        }
        return out
    }

    /** digits [. digits] [ᴇ|E [−] digits] → an exact rational. */
    private fun readNumber(s: String, start: Int, out: MutableList<Token>): Int {
        var i = start
        val sb = StringBuilder()
        var dot = false
        while (i < s.length && (s[i].isDigit() || s[i] == '.')) {
            if (s[i] == '.') { if (dot) throw CalcError.syntax("two decimal points", i); dot = true }
            sb.append(s[i]); i++
        }
        if (sb.toString() == ".") throw CalcError.syntax("lonely decimal point", start)
        var mant = Rational.parseDecimal(if (sb.endsWith(".")) sb.append('0').toString() else sb.toString().let { if (it.startsWith(".")) "0$it" else it })
        if (i < s.length && s[i] == 'ᴇ') {
            var j = i + 1
            var neg = false
            if (j < s.length && (s[j] == '−' || s[j] == '-')) { neg = true; j++ }
            val e0 = j
            while (j < s.length && s[j].isDigit()) j++
            if (j == e0) throw CalcError.syntax("×10ˣ needs a power", i)
            if (j - e0 > 3) throw CalcError.math("power of ten too large")
            val e = s.substring(e0, j).toInt()
            val p = Rational.of(BigInteger.TEN.pow(e))
            mant = if (neg) mant / p else mant * p
            i = j
        }
        out += Token.Number(mant, start)
        return i
    }
}
