package com.tarek.casioboard.engine.calc

/** The 50 physical keys of an fx-991ES PLUS–style calculator, in the same places. */
enum class Key {
    SHIFT, ALPHA, LEFT, RIGHT, UP, DOWN, MODE, ON,
    CALC, INTEGRAL, RECIP, LOGBASE,
    FRAC, SQRT, SQUARE, POWER, LOG, LN,
    NEG, DMS, HYP, SIN, COS, TAN,
    RCL, ENG, LPAREN, RPAREN, SD, MPLUS,
    D7, D8, D9, DEL, AC,
    D4, D5, D6, MUL, DIV,
    D1, D2, D3, ADD, SUB,
    D0, DOT, EXP10, ANS, EQUALS,
}

/** What a key press does (after SHIFT / ALPHA). */
enum class Action {
    D0, D1, D2, D3, D4, D5, D6, D7, D8, D9, DOT, EXP10,
    ADD, SUB, MUL, DIV, NEG, LPAREN, RPAREN, COMMA, PERCENT,
    SQUARE, CUBE, RECIP, FACT, NPR, NCR,
    FRAC, MIXED, SQRT, CBRT, POWER, ROOT, LOG, TEN_POW, LN, EXP_POW, LOGBASE, SUM, ABS, INTEGRAL, DERIV,
    SIN, COS, TAN, ASIN, ACOS, ATAN, HYP,
    PI, E, ANS, VAR_A, VAR_B, VAR_C, VAR_D, VAR_E, VAR_F, VAR_X, VAR_Y, VAR_M,
    EQUALS_SIGN, DMS, DMS_BACK, DRG, POL, REC, RND, RAN, RANINT,
    ENG, ENG_BACK, SD, AB_DC, M_PLUS, M_MINUS, STO, RCL,
    CALC, SOLVE, MODE, SETUP, CLR, ON, OFF,
    LEFT, RIGHT, UP, DOWN, DEL, INS, AC, EQUALS,
    /** Functions of other modes (STAT, MATRIX…) that this version does not have yet. */
    NOT_YET,
}

enum class KeyStyle { CONTROL, ROUND, FUNCTION, DIGIT, OPERATOR, DELETE, EQUALS }

/**
 * One key: its main action and the yellow SHIFT and red ALPHA functions printed above it.
 * [notYet] names functions that are shown but switched off in this version (drawn dimmed).
 */
data class KeySpec(
    val key: Key,
    val label: String,
    val style: KeyStyle,
    val main: Action,
    val shiftLabel: String? = null,
    val shift: Action? = null,
    val alphaLabel: String? = null,
    val alpha: Action? = null,
) {
    val shiftEnabled get() = shift != null && shift != Action.NOT_YET
    val alphaEnabled get() = alpha != null && alpha != Action.NOT_YET
}

/** The key layout, shared by the full-screen calculator and the floating one. */
object KeyPad {
    private fun k(
        key: Key, label: String, style: KeyStyle, main: Action,
        shiftLabel: String? = null, shift: Action? = null, alphaLabel: String? = null, alpha: Action? = null,
    ) = KeySpec(key, label, style, main, shiftLabel, shift, alphaLabel, alpha)

    private val F = KeyStyle.FUNCTION
    private val N = KeyStyle.DIGIT
    private val O = KeyStyle.OPERATOR

    // ----- top: SHIFT ALPHA [▲▼◀▶] MODE ON, then CALC ∫ [pad] x⁻¹ log□ -----
    val shiftKey = k(Key.SHIFT, "SHIFT", KeyStyle.ROUND, Action.AC)
    val alphaKey = k(Key.ALPHA, "ALPHA", KeyStyle.ROUND, Action.AC)
    val modeKey = k(Key.MODE, "MODE", KeyStyle.ROUND, Action.MODE, "SETUP", Action.SETUP)
    val onKey = k(Key.ON, "ON", KeyStyle.ROUND, Action.ON)

    val up = k(Key.UP, "▲", KeyStyle.CONTROL, Action.UP)
    val down = k(Key.DOWN, "▼", KeyStyle.CONTROL, Action.DOWN)
    val left = k(Key.LEFT, "◀", KeyStyle.CONTROL, Action.LEFT)
    val right = k(Key.RIGHT, "▶", KeyStyle.CONTROL, Action.RIGHT)

    val calcKey = k(Key.CALC, "CALC", F, Action.CALC, "SOLVE", Action.SOLVE, "=", Action.EQUALS_SIGN)
    val integralKey = k(Key.INTEGRAL, "∫□", F, Action.INTEGRAL, "d/dx", Action.DERIV, ":", Action.NOT_YET)
    val recipKey = k(Key.RECIP, "x⁻¹", F, Action.RECIP, "x!", Action.FACT)
    val logBaseKey = k(Key.LOGBASE, "log□", F, Action.LOGBASE, "Σ", Action.SUM)

    val functionRows: List<List<KeySpec>> = listOf(
        listOf(
            k(Key.FRAC, "□/□", F, Action.FRAC, "□ □/□", Action.MIXED),
            k(Key.SQRT, "√□", F, Action.SQRT, "∛□", Action.CBRT),
            k(Key.SQUARE, "x²", F, Action.SQUARE, "x³", Action.CUBE),
            k(Key.POWER, "x□", F, Action.POWER, "□√□", Action.ROOT),
            k(Key.LOG, "log", F, Action.LOG, "10□", Action.TEN_POW),
            k(Key.LN, "ln", F, Action.LN, "e□", Action.EXP_POW),
        ),
        listOf(
            k(Key.NEG, "(−)", F, Action.NEG, "∠", Action.NOT_YET, "A", Action.VAR_A),
            k(Key.DMS, "°′″", F, Action.DMS, "←", Action.DMS_BACK, "B", Action.VAR_B),
            k(Key.HYP, "hyp", F, Action.HYP, "Abs", Action.ABS, "C", Action.VAR_C),
            k(Key.SIN, "sin", F, Action.SIN, "sin⁻¹", Action.ASIN, "D", Action.VAR_D),
            k(Key.COS, "cos", F, Action.COS, "cos⁻¹", Action.ACOS, "E", Action.VAR_E),
            k(Key.TAN, "tan", F, Action.TAN, "tan⁻¹", Action.ATAN, "F", Action.VAR_F),
        ),
        listOf(
            k(Key.RCL, "RCL", F, Action.RCL, "STO", Action.STO),
            k(Key.ENG, "ENG", F, Action.ENG, "←", Action.ENG_BACK, "i", Action.NOT_YET),
            k(Key.LPAREN, "(", F, Action.LPAREN, "%", Action.PERCENT),
            k(Key.RPAREN, ")", F, Action.RPAREN, ",", Action.COMMA, "X", Action.VAR_X),
            k(Key.SD, "S⇔D", F, Action.SD, "a b/c⇔d/c", Action.AB_DC, "Y", Action.VAR_Y),
            k(Key.MPLUS, "M+", F, Action.M_PLUS, "M−", Action.M_MINUS, "M", Action.VAR_M),
        ),
    )

    val numberRows: List<List<KeySpec>> = listOf(
        listOf(
            k(Key.D7, "7", N, Action.D7, "CONST", Action.NOT_YET), k(Key.D8, "8", N, Action.D8, "CONV", Action.NOT_YET),
            k(Key.D9, "9", N, Action.D9, "CLR", Action.CLR),
            k(Key.DEL, "DEL", KeyStyle.DELETE, Action.DEL, "INS", Action.INS), k(Key.AC, "AC", KeyStyle.DELETE, Action.AC, "OFF", Action.OFF),
        ),
        listOf(
            k(Key.D4, "4", N, Action.D4, "MATRIX", Action.NOT_YET), k(Key.D5, "5", N, Action.D5, "VECTOR", Action.NOT_YET),
            k(Key.D6, "6", N, Action.D6),
            k(Key.MUL, "×", O, Action.MUL, "nPr", Action.NPR), k(Key.DIV, "÷", O, Action.DIV, "nCr", Action.NCR),
        ),
        listOf(
            k(Key.D1, "1", N, Action.D1, "STAT", Action.NOT_YET), k(Key.D2, "2", N, Action.D2, "CMPLX", Action.NOT_YET),
            k(Key.D3, "3", N, Action.D3, "BASE", Action.NOT_YET),
            k(Key.ADD, "+", O, Action.ADD, "Pol", Action.POL), k(Key.SUB, "−", O, Action.SUB, "Rec", Action.REC),
        ),
        listOf(
            k(Key.D0, "0", N, Action.D0, "Rnd", Action.RND), k(Key.DOT, "•", N, Action.DOT, "Ran#", Action.RAN, "RanInt", Action.RANINT),
            k(Key.EXP10, "×10ˣ", N, Action.EXP10, "π", Action.PI, "e", Action.E),
            k(Key.ANS, "Ans", N, Action.ANS, "DRG▶", Action.DRG), k(Key.EQUALS, "=", KeyStyle.EQUALS, Action.EQUALS),
        ),
    )

    val allKeys: List<KeySpec> = listOf(shiftKey, alphaKey, modeKey, onKey, up, down, left, right, calcKey, integralKey, recipKey, logBaseKey) +
        functionRows.flatten() + numberRows.flatten()

    fun spec(key: Key): KeySpec = allKeys.first { it.key == key }
}
