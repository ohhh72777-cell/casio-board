package com.tarek.casioboard.engine.calc

/** Every action a key can trigger. The controller handles each one (checked by tests). */
enum class KeyId {
    D0, D1, D2, D3, D4, D5, D6, D7, D8, D9, DOT, EXP10,
    ADD, SUB, MUL, DIV, NEG, LPAREN, RPAREN, COMMA, PERCENT,
    SQUARE, CUBE, POWER, ROOT_N, SQRT, CBRT, RECIP, FACT, NPR, NCR,
    LOG, TEN_POW, LN, EXP, SIN, COS, TAN, ASIN, ACOS, ATAN, HYP, HYP_INV, ABS,
    PI, E, ANS,
    SD, M_PLUS, M_MINUS, MR, MC,
    SHIFT, DRG, LEFT, RIGHT, UP, DOWN, DEL, FWD_DEL, AC, EQUALS,
}

enum class KeyStyle { CONTROL, FUNCTION, DIGIT, OPERATOR, DELETE, EQUALS }

/** One physical key: its main action and, optionally, its SHIFT action (shown in orange above it). */
data class KeySpec(
    val main: KeyId,
    val label: String,
    val style: KeyStyle,
    val shift: KeyId? = null,
    val shiftLabel: String? = null,
)

/** The key layout, shared by the full-screen calculator and (later) the floating one. */
object KeyPad {
    private fun k(main: KeyId, label: String, style: KeyStyle, shift: KeyId? = null, shiftLabel: String? = null) =
        KeySpec(main, label, style, shift, shiftLabel)

    private val F = KeyStyle.FUNCTION

    val scientificRows: List<List<KeySpec>> = listOf(
        listOf(
            k(KeyId.SHIFT, "SHIFT", KeyStyle.CONTROL),
            k(KeyId.DRG, "DRG", KeyStyle.CONTROL),
            k(KeyId.LEFT, "◀", KeyStyle.CONTROL),
            k(KeyId.RIGHT, "▶", KeyStyle.CONTROL),
            k(KeyId.UP, "▲", KeyStyle.CONTROL),
            k(KeyId.DOWN, "▼", KeyStyle.CONTROL),
        ),
        listOf(
            k(KeyId.RECIP, "x⁻¹", F, KeyId.FACT, "x!"),
            k(KeyId.NCR, "nCr", F, KeyId.NPR, "nPr"),
            k(KeyId.SQRT, "√", F, KeyId.CBRT, "∛"),
            k(KeyId.SQUARE, "x²", F, KeyId.CUBE, "x³"),
            k(KeyId.POWER, "xʸ", F, KeyId.ROOT_N, "ˣ√"),
            k(KeyId.LOG, "log", F, KeyId.TEN_POW, "10ˣ"),
        ),
        listOf(
            k(KeyId.LN, "ln", F, KeyId.EXP, "eˣ"),
            k(KeyId.NEG, "(−)", F, KeyId.ABS, "Abs"),
            k(KeyId.SIN, "sin", F, KeyId.ASIN, "sin⁻¹"),
            k(KeyId.COS, "cos", F, KeyId.ACOS, "cos⁻¹"),
            k(KeyId.TAN, "tan", F, KeyId.ATAN, "tan⁻¹"),
            k(KeyId.HYP, "hyp", F, KeyId.HYP_INV, "hyp⁻¹"),
        ),
        listOf(
            k(KeyId.LPAREN, "(", F, KeyId.PERCENT, "%"),
            k(KeyId.RPAREN, ")", F, KeyId.COMMA, ","),
            k(KeyId.SD, "S⇔D", F),
            k(KeyId.M_PLUS, "M+", F, KeyId.M_MINUS, "M−"),
            k(KeyId.MR, "MR", F, KeyId.MC, "MC"),
            k(KeyId.PI, "π", F, KeyId.E, "e"),
        ),
    )

    val numberRows: List<List<KeySpec>> = listOf(
        listOf(
            k(KeyId.D7, "7", KeyStyle.DIGIT), k(KeyId.D8, "8", KeyStyle.DIGIT), k(KeyId.D9, "9", KeyStyle.DIGIT),
            k(KeyId.DEL, "DEL", KeyStyle.DELETE, KeyId.FWD_DEL, "⌦"), k(KeyId.AC, "AC", KeyStyle.DELETE),
        ),
        listOf(
            k(KeyId.D4, "4", KeyStyle.DIGIT), k(KeyId.D5, "5", KeyStyle.DIGIT), k(KeyId.D6, "6", KeyStyle.DIGIT),
            k(KeyId.MUL, "×", KeyStyle.OPERATOR), k(KeyId.DIV, "÷", KeyStyle.OPERATOR),
        ),
        listOf(
            k(KeyId.D1, "1", KeyStyle.DIGIT), k(KeyId.D2, "2", KeyStyle.DIGIT), k(KeyId.D3, "3", KeyStyle.DIGIT),
            k(KeyId.ADD, "+", KeyStyle.OPERATOR), k(KeyId.SUB, "−", KeyStyle.OPERATOR),
        ),
        listOf(
            k(KeyId.D0, "0", KeyStyle.DIGIT), k(KeyId.DOT, ".", KeyStyle.DIGIT),
            k(KeyId.EXP10, "×10ˣ", KeyStyle.DIGIT), k(KeyId.ANS, "Ans", KeyStyle.DIGIT),
            k(KeyId.EQUALS, "=", KeyStyle.EQUALS),
        ),
    )

    val allKeys: List<KeySpec> get() = (scientificRows + numberRows).flatten()
}
