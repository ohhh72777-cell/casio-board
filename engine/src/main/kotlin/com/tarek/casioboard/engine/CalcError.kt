package com.tarek.casioboard.engine

/**
 * The errors a Casio-style calculator reports.
 * SYNTAX: the expression cannot be read (missing operand, stray bracket, empty box...).
 * MATH: the expression is readable but has no value (division by zero, √ of a negative, overflow...).
 * CANT_SOLVE: SOLVE could not find a solution from the starting value.
 */
class CalcError(val kind: Kind, message: String, val position: Int = -1) : RuntimeException(message) {
    enum class Kind(val label: String) { SYNTAX("Syntax ERROR"), MATH("Math ERROR"), CANT_SOLVE("Can't Solve") }

    companion object {
        fun syntax(msg: String, pos: Int = -1) = CalcError(Kind.SYNTAX, msg, pos)
        fun math(msg: String) = CalcError(Kind.MATH, msg)
        fun cantSolve(msg: String) = CalcError(Kind.CANT_SOLVE, msg)
    }
}
