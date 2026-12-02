package com.tarek.casioboard.engine.parse

import com.tarek.casioboard.engine.CalcError
import com.tarek.casioboard.engine.math.Rational

/** The expression tree. The engine never evaluates text directly: text → tokens → Node → value. */
sealed class Node {
    data class Number(val value: Rational) : Node()
    data class Const(val name: String) : Node()
    data class Neg(val x: Node) : Node()
    data class Binary(val op: String, val a: Node, val b: Node) : Node()
    data class Postfix(val op: String, val x: Node) : Node()
    data class Call(val name: String, val args: List<Node>) : Node()
}

/**
 * Recursive-descent parser. Priority, lowest first (Casio fx-991 order):
 *   + −
 *   × ÷ and omitted ×   (2π, 3(4), 2sin(30)) — left to right
 *   nPr nCr
 *   prefix −            (so −2² = −(2²) = −4)
 *   ^ ˣ√                (right to left: 2^3^2 = 2^9)
 *   postfix ² ³ ⁻¹ ! %
 *   numbers, constants, (…), functions
 * Missing ")" at the very end are closed automatically, like on the calculator.
 */
class Parser private constructor(private val t: List<Token>) {

    companion object {
        fun parse(text: String): Node = parseTokens(Tokenizer.tokenize(text))

        fun parseTokens(tokens: List<Token>): Node {
            if (tokens.isEmpty()) throw CalcError.syntax("empty expression")
            val p = Parser(tokens)
            val node = p.expr()
            if (p.i < tokens.size) {
                val tok = tokens[p.i]
                throw CalcError.syntax(if (tok is Token.RParen) "unmatched )" else "unexpected $tok", tok.pos)
            }
            return node
        }
    }

    private var i = 0
    private fun peek(): Token? = t.getOrNull(i)
    private fun isOp(vararg ops: String) = (peek() as? Token.Op)?.op in ops

    private fun expr(): Node {
        var left = term()
        while (isOp("+", "−")) {
            val op = (t[i++] as Token.Op).op
            left = Node.Binary(op, left, term())
        }
        return left
    }

    /** Can this token start a value that is multiplied without a × sign? */
    private fun startsImplicit(tok: Token?) =
        tok is Token.Number || tok is Token.Const || tok is Token.Func || tok is Token.LParen

    private fun term(): Node {
        var left = perm()
        while (true) {
            left = when {
                isOp("×", "÷") -> { val op = (t[i++] as Token.Op).op; Node.Binary(op, left, perm()) }
                startsImplicit(peek()) -> Node.Binary("×", left, perm())
                else -> return left
            }
        }
    }

    private fun perm(): Node {
        var left = neg()
        while (isOp("P", "C")) {
            val op = (t[i++] as Token.Op).op
            left = Node.Binary(op, left, neg())
        }
        return left
    }

    private fun neg(): Node {
        if (isOp("−")) { i++; return Node.Neg(neg()) }
        if (isOp("+")) { i++; return neg() }
        return power()
    }

    private fun power(): Node {
        val base = postfix()
        if (isOp("^")) { i++; return Node.Binary("^", base, neg()) }      // exponent may be negative: 2^−3
        if (isOp("ˣ√")) { i++; return Node.Binary("ˣ√", base, neg()) }    // 3ˣ√(8): index 3, radicand 8
        return base
    }

    private fun postfix(): Node {
        var x = primary()
        while (peek() is Token.Postfix) x = Node.Postfix((t[i++] as Token.Postfix).op, x)
        return x
    }

    /** ")" — or the end of the expression, which closes every open bracket. */
    private fun closeParen() {
        when (peek()) {
            is Token.RParen -> i++
            null -> Unit
            else -> throw CalcError.syntax("missing )", peek()!!.pos)
        }
    }

    private fun primary(): Node {
        val tok = peek() ?: throw CalcError.syntax("missing number at the end")
        return when (tok) {
            is Token.Number -> { i++; Node.Number(tok.value) }
            is Token.Const -> { i++; Node.Const(tok.name) }
            is Token.LParen -> {
                i++
                if (peek() is Token.RParen) throw CalcError.syntax("empty ( )", tok.pos)
                val e = expr()
                closeParen()
                e
            }
            is Token.Func -> {
                i++
                if (tok.hasParen) {
                    if (peek() is Token.RParen) throw CalcError.syntax("empty ${tok.name}( )", tok.pos)
                    val args = mutableListOf(expr())
                    while (peek() is Token.Comma) { i++; args += expr() }
                    closeParen()
                    val ok = if (tok.name == "log") args.size in 1..2 else args.size == 1
                    if (!ok) throw CalcError.syntax("wrong number of values for ${tok.name}", tok.pos)
                    Node.Call(tok.name, args)
                } else {
                    Node.Call(tok.name, listOf(neg()))                       // √9, sin30 without brackets
                }
            }
            is Token.RParen -> throw CalcError.syntax("unmatched )", tok.pos)
            else -> throw CalcError.syntax("missing number before $tok", tok.pos)
        }
    }
}
