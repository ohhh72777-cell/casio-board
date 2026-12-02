package com.tarek.casioboard.engine.calc

import com.tarek.casioboard.engine.CalcError
import com.tarek.casioboard.engine.eval.EvalContext
import com.tarek.casioboard.engine.eval.Evaluator
import com.tarek.casioboard.engine.format.DisplayResult
import com.tarek.casioboard.engine.format.Formatter
import com.tarek.casioboard.engine.math.AngleUnit
import com.tarek.casioboard.engine.math.Num
import com.tarek.casioboard.engine.math.NumOps
import com.tarek.casioboard.engine.parse.Tokenizer

/** One finished calculation. */
data class HistoryEntry(val elements: List<String>, val value: Num)

/**
 * The calculator's state machine, independent of Android: keys in, screen state out.
 * The input is a list of "elements" — what one key press inserts ("7", "sin(", "²"…), so DEL removes
 * a whole "sin(" like a real Casio.
 */
class CalculatorController {
    companion object {
        const val HISTORY_MAX = 30
        private val NUMERIC = Regex("[0-9.ᴇ]")

        /** Keys that, pressed right after a result, continue from Ans (like 5 = then + 2). */
        private val CONTINUES = setOf(
            KeyId.ADD, KeyId.SUB, KeyId.MUL, KeyId.DIV, KeyId.POWER, KeyId.ROOT_N, KeyId.SQUARE, KeyId.CUBE,
            KeyId.RECIP, KeyId.FACT, KeyId.PERCENT, KeyId.NPR, KeyId.NCR,
        )
    }

    // ----- state -----
    val elements = mutableListOf<String>()
    var cursor = 0; private set
    var shift = false; private set
    var hyp = false; private set
    var hypInv = false; private set
    var angle = AngleUnit.DEG
    var ans: Num = Num.ZERO; private set
    var memory: Num = Num.ZERO; private set
    var result: Num? = null; private set
    var showDecimal = false; private set
    var error: CalcError? = null; private set
    val history = ArrayList<HistoryEntry>()
    private var historyIndex: Int? = null

    // ----- what the screen shows -----
    val resultDisplay: DisplayResult? get() = result?.let { Formatter.format(it, showDecimal) }
    val canToggle: Boolean get() = result?.let { Formatter.canToggle(it) } ?: false
    val editing: Boolean get() = result == null && error == null
    val expressionText: String get() = elements.joinToString("")

    /** Text the engine reads: elements joined, with a separator between keys that must not merge (2 then 10ˣ). */
    fun engineText(els: List<String> = elements): String {
        val sb = StringBuilder()
        for ((i, e) in els.withIndex()) {
            if (i > 0) {
                val prev = els[i - 1]
                val joins = (NUMERIC.matches(prev) && NUMERIC.matches(e)) || (prev == "ᴇ" && e == "−") ||
                    (prev == "−" && i >= 2 && els[i - 2] == "ᴇ" && NUMERIC.matches(e))   // 2ᴇ−3
                if (!joins) sb.append(Tokenizer.SEP)
            }
            sb.append(e)
        }
        return sb.toString()
    }

    // ----- input -----

    private fun insertText(id: KeyId): String? = when (id) {
        KeyId.D0 -> "0"; KeyId.D1 -> "1"; KeyId.D2 -> "2"; KeyId.D3 -> "3"; KeyId.D4 -> "4"
        KeyId.D5 -> "5"; KeyId.D6 -> "6"; KeyId.D7 -> "7"; KeyId.D8 -> "8"; KeyId.D9 -> "9"
        KeyId.DOT -> "."; KeyId.EXP10 -> "ᴇ"
        KeyId.ADD -> "+"; KeyId.SUB -> "−"; KeyId.MUL -> "×"; KeyId.DIV -> "÷"; KeyId.NEG -> "−"
        KeyId.LPAREN -> "("; KeyId.RPAREN -> ")"; KeyId.COMMA -> ","; KeyId.PERCENT -> "%"
        KeyId.SQUARE -> "²"; KeyId.CUBE -> "³"; KeyId.POWER -> "^("; KeyId.ROOT_N -> "ˣ√("
        KeyId.SQRT -> "√("; KeyId.CBRT -> "∛("; KeyId.RECIP -> "⁻¹"; KeyId.FACT -> "!"
        KeyId.NPR -> "P"; KeyId.NCR -> "C"
        KeyId.LOG -> "log("; KeyId.TEN_POW -> "10^("; KeyId.LN -> "ln("; KeyId.EXP -> "e^("
        KeyId.SIN -> if (hyp) (if (hypInv) "sinh⁻¹(" else "sinh(") else "sin("
        KeyId.COS -> if (hyp) (if (hypInv) "cosh⁻¹(" else "cosh(") else "cos("
        KeyId.TAN -> if (hyp) (if (hypInv) "tanh⁻¹(" else "tanh(") else "tan("
        KeyId.ASIN -> if (hyp) "sinh⁻¹(" else "sin⁻¹("
        KeyId.ACOS -> if (hyp) "cosh⁻¹(" else "cos⁻¹("
        KeyId.ATAN -> if (hyp) "tanh⁻¹(" else "tan⁻¹("
        KeyId.ABS -> "Abs("; KeyId.PI -> "π"; KeyId.E -> "e"; KeyId.ANS -> "Ans"; KeyId.MR -> "M"
        else -> null
    }

    /** Press a key as on the calculator: SHIFT changes the next key. */
    fun press(key: KeySpec) {
        val id = if (shift && key.shift != null) key.shift else key.main
        if (key.main != KeyId.SHIFT) shift = false
        perform(id)
    }

    /** Perform one action directly. */
    fun perform(id: KeyId) {
        val text = insertText(id)
        if (text != null) {
            insert(text, continues = id in CONTINUES)
            hyp = false; hypInv = false                          // hyp applies to the next key only
            return
        }
        when (id) {
            KeyId.SHIFT -> shift = !shift
            KeyId.HYP -> { hyp = !hyp; hypInv = false }
            KeyId.HYP_INV -> { hyp = true; hypInv = true }
            KeyId.DRG -> angle = angle.next()
            KeyId.LEFT -> moveCursor(-1)
            KeyId.RIGHT -> moveCursor(+1)
            KeyId.UP -> recallHistory(-1)
            KeyId.DOWN -> recallHistory(+1)
            KeyId.DEL -> deleteBack()
            KeyId.FWD_DEL -> deleteForward()
            KeyId.AC -> clearAll()
            KeyId.EQUALS -> equals()
            KeyId.SD -> if (canToggle) showDecimal = !showDecimal
            KeyId.M_PLUS -> addToMemory(+1)
            KeyId.M_MINUS -> addToMemory(-1)
            KeyId.MC -> memory = Num.ZERO
            else -> throw IllegalStateException("key $id has no action")   // tests make sure this never happens
        }
    }

    private fun insert(text: String, continues: Boolean) {
        if (error != null) { error = null; elements.clear(); cursor = 0 }
        if (result != null) {
            elements.clear(); cursor = 0
            if (continues) { elements += "Ans"; cursor = 1 }
            result = null; showDecimal = false; historyIndex = null
        }
        elements.add(cursor, text)
        cursor++
    }

    /** Leave the result or error screen and edit the expression again, cursor at the end (or start). */
    private fun backToEditing(atStart: Boolean = false) {
        result = null; error = null; showDecimal = false; historyIndex = null
        cursor = if (atStart) 0 else elements.size
    }

    private fun moveCursor(d: Int) {
        if (!editing) { backToEditing(atStart = d > 0); return }
        if (elements.isEmpty()) return
        cursor = when {
            d < 0 -> if (cursor > 0) cursor - 1 else elements.size   // wraps around like the calculator
            else -> if (cursor < elements.size) cursor + 1 else 0
        }
    }

    private fun deleteBack() {
        if (!editing) { backToEditing(); return }
        if (cursor > 0) { elements.removeAt(cursor - 1); cursor-- }
    }

    private fun deleteForward() {
        if (!editing) { backToEditing(); return }
        if (cursor < elements.size) elements.removeAt(cursor)
    }

    fun clearAll() {
        elements.clear(); cursor = 0; result = null; error = null; showDecimal = false
        shift = false; hyp = false; hypInv = false; historyIndex = null
    }

    private fun context() = EvalContext(angle, ans, memory)

    /** Evaluate the input. Returns the value, or null after an error (shown on screen). */
    private fun evaluateInput(): Num? {
        if (elements.isEmpty()) return null
        return try {
            Evaluator.evaluate(engineText(), context())
        } catch (e: CalcError) {
            error = e; result = null
            null
        } catch (e: ArithmeticException) {
            error = CalcError.math(e.message ?: "arithmetic"); result = null
            null
        } catch (e: StackOverflowError) {
            error = CalcError.syntax("expression too deep"); result = null
            null
        }
    }

    private fun equals() {
        if (result != null) {
            // "=" again on a result: compute the same expression again (Ans may have changed)
            backToEditing()
        }
        val v = evaluateInput() ?: return
        showResult(v)
    }

    private fun showResult(v: Num) {
        result = v; ans = v; error = null; showDecimal = false
        history.add(HistoryEntry(elements.toList(), v))
        while (history.size > HISTORY_MAX) history.removeAt(0)
        historyIndex = null
    }

    private fun addToMemory(sign: Int) {
        val v = result ?: (evaluateInput()?.also { showResult(it) } ?: return)
        memory = if (sign > 0) NumOps.add(memory, v) else NumOps.sub(memory, v)
    }

    private fun recallHistory(d: Int) {
        if (history.isEmpty()) return
        val i = when (val cur = historyIndex) {
            null -> if (d < 0) history.size - 1 else return
            else -> (cur + d).coerceIn(0, history.size - 1)
        }
        val h = history[i]
        elements.clear(); elements.addAll(h.elements)
        cursor = elements.size; result = h.value; error = null; showDecimal = false
        historyIndex = i
    }

    // ----- keyboard -----

    private val WORDS = listOf(
        "sinh" to KeyId.SIN, "cosh" to KeyId.COS, "tanh" to KeyId.TAN,
        "sin" to KeyId.SIN, "cos" to KeyId.COS, "tan" to KeyId.TAN,
        "sqrt" to KeyId.SQRT, "log" to KeyId.LOG, "ln" to KeyId.LN, "abs" to KeyId.ABS,
        "Ans" to KeyId.ANS, "pi" to KeyId.PI,
    )

    /** Text typed on a physical keyboard (e.g. "2+3*4=" or "sin(30)"). */
    fun typeText(s: String) {
        var i = 0
        while (i < s.length) {
            val w = WORDS.firstOrNull { s.startsWith(it.first, i) }
            if (w != null) {
                if (w.first.endsWith("h")) { hyp = true; hypInv = false }
                perform(w.second)
                i += w.first.length
                if (i < s.length && s[i] == '(') i++          // "sin(" already opened the bracket
                continue
            }
            when (val c = s[i]) {
                in '0'..'9' -> perform(KeyId.values()[KeyId.D0.ordinal + (c - '0')])
                '.' -> perform(KeyId.DOT)
                '+' -> perform(KeyId.ADD)
                '-', '−' -> perform(KeyId.SUB)
                '*', '×' -> perform(KeyId.MUL)
                '/', '÷' -> perform(KeyId.DIV)
                '^' -> insert("^", continues = true)          // typed powers have no bracket: 2^10+1
                '(' -> perform(KeyId.LPAREN)
                ')' -> perform(KeyId.RPAREN)
                ',' -> perform(KeyId.COMMA)
                '%' -> perform(KeyId.PERCENT)
                '!' -> perform(KeyId.FACT)
                '²' -> perform(KeyId.SQUARE)
                '³' -> perform(KeyId.CUBE)
                'π' -> perform(KeyId.PI)
                'e' -> perform(KeyId.E)
                'E' -> perform(KeyId.EXP10)
                '√' -> perform(KeyId.SQRT)
                '=', '\n' -> perform(KeyId.EQUALS)
                else -> Unit                                    // spaces and unknown keys are ignored
            }
            i++
        }
    }

    /** Letters typed so far on a physical keyboard, waiting to become a word such as "sin". */
    private var pendingWord = ""
    private var skipNextParen = false                  // "sinh" already opened its bracket

    /**
     * One character from a physical keyboard. Letters are collected until they spell a function
     * ("sin", "sqrt", "pi"…); "sin" waits one more key because it could still become "sinh".
     */
    fun typeKey(c: Char) {
        val skip = skipNextParen
        skipNextParen = false
        if (c.isLetter()) {
            val buf = pendingWord + c
            val candidates = WORDS.map { it.first } + "e"
            if (candidates.none { it.startsWith(buf) }) {
                commitWord(null)
                if (c == 'E') perform(KeyId.EXP10)
                else if (candidates.any { it.startsWith(c.toString()) }) typeKey(c)
                return
            }
            pendingWord = buf
            if (candidates.count { it.startsWith(buf) } == 1 && buf in candidates) skipNextParen = commitWord(null)
            return
        }
        val skipParen = commitWord(c) || skip
        if (!(skipParen && c == '(')) typeText(c.toString())
    }

    /** Turns the collected letters into their key. Returns true when the word opened a bracket ("sin("). */
    private fun commitWord(next: Char?): Boolean {
        val w = pendingWord
        pendingWord = ""
        if (w.isEmpty()) return false
        if (w == "e") { perform(KeyId.E); return false }
        if (WORDS.none { it.first == w }) return false          // not a word: the letters are dropped
        typeText(w)
        return w != "Ans" && w != "pi"
    }

    // ----- saving -----

    /** Everything needed to come back exactly where the teacher left off. */
    fun saveState(): Map<String, String> = mapOf(
        "elements" to elements.joinToString("\u0001"),
        "cursor" to cursor.toString(),
        "angle" to angle.name,
        "ans" to NumCodec.encode(ans),
        "memory" to NumCodec.encode(memory),
        "result" to (result?.let { NumCodec.encode(it) } ?: ""),
        "decimal" to showDecimal.toString(),
        "history" to history.joinToString("\u0002") { it.elements.joinToString("\u0001") + "\u0003" + NumCodec.encode(it.value) },
    )

    fun restoreState(m: Map<String, String>) {
        clearAll()
        runCatching {
            m["elements"]?.takeIf { it.isNotEmpty() }?.let { elements.addAll(it.split("\u0001")) }
            cursor = (m["cursor"]?.toIntOrNull() ?: elements.size).coerceIn(0, elements.size)
            m["angle"]?.let { a -> AngleUnit.values().firstOrNull { it.name == a }?.let { angle = it } }
            m["ans"]?.let { NumCodec.decode(it)?.let { v -> ans = v } }
            m["memory"]?.let { NumCodec.decode(it)?.let { v -> memory = v } }
            m["result"]?.let { NumCodec.decode(it)?.let { v -> result = v } }
            showDecimal = m["decimal"] == "true" && result != null
            m["history"]?.takeIf { it.isNotEmpty() }?.split("\u0002")?.forEach { line ->
                val parts = line.split("\u0003")
                val v = NumCodec.decode(parts.getOrNull(1) ?: "")
                if (parts.size == 2 && v != null) history += HistoryEntry(parts[0].split("\u0001").filter { it.isNotEmpty() }, v)
            }
        }
    }

    /** A one-line summary of the whole state, used by tests to see whether a key did something. */
    fun snapshot(): String =
        "$elements|$cursor|$shift|$hyp|$hypInv|$angle|${NumCodec.encode(ans)}|${NumCodec.encode(memory)}|" +
            "${result?.let { NumCodec.encode(it) }}|$showDecimal|${error?.kind}|${history.size}|$historyIndex"
}
