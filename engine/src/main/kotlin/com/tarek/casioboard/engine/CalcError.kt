package com.tarek.casioboard.engine

/**
 * The two errors a Casio-style calculator reports.
 * SYNTAX: the expression cannot be read (missing operand, stray bracket, unknown symbol...).
 * MATH: the expression is readable but has no value (division by zero, √ of a negative, overflow...).
 */
class CalcError(val kind: Kind, message: String, val position: Int = -1) : RuntimeException(message) {
    enum class Kind(val label: String) { SYNTAX("Syntax ERROR"), MATH("Math ERROR") }

    companion object {
        fun syntax(msg: String, pos: Int = -1) = CalcError(Kind.SYNTAX, msg, pos)
        fun math(msg: String) = CalcError(Kind.MATH, msg)
    }
}
