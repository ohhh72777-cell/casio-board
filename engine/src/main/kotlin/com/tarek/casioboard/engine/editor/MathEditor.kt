package com.tarek.casioboard.engine.editor

import com.tarek.casioboard.engine.parse.Tokenizer

/** One thing on the input line: a key's text ("7", "sin(", "+") or a box template (fraction, √, ∫…). */
sealed class MItem

/** Text inserted by one key press. Deleted as a whole, like "sin(" on the calculator. */
class MChar(val text: String) : MItem()

/** A list of items, e.g. the numerator of a fraction. */
class MSlot(var owner: MTemplate? = null) {
    val items = mutableListOf<MItem>()
    val isEmpty get() = items.isEmpty()
}

/** Natural Display templates, with their boxes (slots) in the order ▶ visits them. */
enum class TemplateKind(val slots: Int) {
    FRAC(2),        // numerator, denominator
    MIXED(3),       // whole, numerator, denominator
    SQRT(1),
    CBRT(1),
    ROOT(2),        // index, radicand
    POW(1),         // exponent of what is before it
    LOGBASE(2),     // base, argument
    ABS(1),
    INTEGRAL(3),    // f(X), lower, upper
    DERIV(2),       // f(X), value of X
    SUM(3),         // f(X), first, last
}

class MTemplate(val kind: TemplateKind) : MItem() {
    val slots: List<MSlot> = List(kind.slots) { MSlot(this) }
    var parent: MSlot? = null

    /** The box above / below box [i], for ▲ ▼ (e.g. numerator ↔ denominator). */
    fun above(i: Int): Int? = when (kind) {
        TemplateKind.FRAC -> if (i == 1) 0 else null
        TemplateKind.MIXED -> if (i == 2) 1 else null
        TemplateKind.ROOT -> if (i == 1) 0 else null
        TemplateKind.LOGBASE -> if (i == 0) 1 else null
        TemplateKind.INTEGRAL, TemplateKind.SUM -> when (i) { 1 -> 2; 0 -> 2; else -> null }
        else -> null
    }

    fun below(i: Int): Int? = when (kind) {
        TemplateKind.FRAC -> if (i == 0) 1 else null
        TemplateKind.MIXED -> if (i == 1) 2 else null
        TemplateKind.ROOT -> if (i == 0) 1 else null
        TemplateKind.LOGBASE -> if (i == 1) 0 else null
        TemplateKind.INTEGRAL, TemplateKind.SUM -> when (i) { 2 -> 1; 0 -> 1; else -> null }
        else -> null
    }
}

/**
 * The input line of the calculator: a tree of slots and templates with a cursor, exactly like
 * Casio's Natural Display. Independent of Android, so every key behaviour is unit-tested.
 */
class MathEditor {
    val root = MSlot(null)
    var slot: MSlot = root; private set
    var index = 0; private set
    /** INS (SHIFT DEL): typing replaces the character under the cursor instead of inserting. */
    var overwrite = false

    val isEmpty get() = root.isEmpty

    fun clear() { root.items.clear(); slot = root; index = 0 }

    fun moveToEnd() { slot = root; index = root.items.size }
    fun moveToStart() { slot = root; index = 0 }

    fun insert(text: String) {
        if (overwrite && index < slot.items.size && slot.items[index] is MChar) slot.items.removeAt(index)
        slot.items.add(index, MChar(text))
        index++
    }

    /** Inserts a template and puts the cursor in its first box; [prefill] puts text in boxes (e.g. ³√). */
    fun insertTemplate(kind: TemplateKind, prefill: Map<Int, String> = emptyMap(), enter: Int = 0): MTemplate {
        val t = MTemplate(kind)
        for ((i, txt) in prefill) t.slots[i].items += MChar(txt)
        t.parent = slot
        slot.items.add(index, t)
        slot = t.slots[enter]
        index = slot.items.size
        return t
    }

    // ---------- cursor ----------

    fun right() {
        if (index < slot.items.size) {
            val next = slot.items[index]
            if (next is MTemplate) { slot = next.slots[0]; index = 0 } else index++
            return
        }
        val t = slot.owner
        if (t == null) { index = 0; return }                                     // wraps to the start
        val si = t.slots.indexOf(slot)
        if (si < t.slots.size - 1) { slot = t.slots[si + 1]; index = 0 }
        else { val p = t.parent!!; index = p.items.indexOf(t) + 1; slot = p }
    }

    fun left() {
        if (index > 0) {
            val prev = slot.items[index - 1]
            if (prev is MTemplate) { slot = prev.slots.last(); index = slot.items.size } else index--
            return
        }
        val t = slot.owner
        if (t == null) { index = root.items.size; return }                      // wraps to the end
        val si = t.slots.indexOf(slot)
        if (si > 0) { slot = t.slots[si - 1]; index = slot.items.size }
        else { val p = t.parent!!; index = p.items.indexOf(t); slot = p }
    }

    /** ▲: into the box above (numerator, upper limit…). Returns false if there is none. */
    fun up(): Boolean = vertical { t, i -> t.above(i) }
    fun down(): Boolean = vertical { t, i -> t.below(i) }

    private fun vertical(target: (MTemplate, Int) -> Int?): Boolean {
        var s: MSlot = slot
        while (true) {
            val t = s.owner ?: return false
            val j = target(t, t.slots.indexOf(s))
            if (j != null) { slot = t.slots[j]; index = slot.items.size; return true }
            s = t.parent ?: return false
        }
    }

    // ---------- deleting ----------

    /** DEL: removes what is left of the cursor. An empty box template is removed; a full one is entered. */
    fun backspace() {
        if (index > 0) {
            when (val prev = slot.items[index - 1]) {
                is MChar -> { slot.items.removeAt(index - 1); index-- }
                is MTemplate -> if (prev.slots.all { it.isEmpty }) { slot.items.removeAt(index - 1); index-- }
                else { slot = prev.slots.last(); index = slot.items.size }
            }
            return
        }
        val t = slot.owner ?: return
        if (t.slots.all { it.isEmpty }) {
            val p = t.parent!!
            val at = p.items.indexOf(t)
            p.items.removeAt(at); slot = p; index = at
        } else left()
    }

    /** Delete key on a keyboard: removes what is right of the cursor. */
    fun deleteForward() {
        if (index < slot.items.size) {
            when (val next = slot.items[index]) {
                is MChar -> slot.items.removeAt(index)
                is MTemplate -> if (next.slots.all { it.isEmpty }) slot.items.removeAt(index) else right()
            }
        }
    }

    // ---------- conversion ----------

    /** The text the engine reads. Templates become functions; adjacent keys that must not merge are separated. */
    fun engineText(): String = joinPieces(pieces(root))

    private fun joinPieces(ps: List<String>): String {
        val numeric = Regex("[0-9.ᴇ]")
        val sb = StringBuilder()
        for ((i, e) in ps.withIndex()) {
            if (i > 0) {
                val prev = ps[i - 1]
                val joins = (numeric.matches(prev) && numeric.matches(e)) || (prev == "ᴇ" && e == "−") ||
                    (prev == "−" && i >= 2 && ps[i - 2] == "ᴇ" && numeric.matches(e))
                if (!joins) sb.append(Tokenizer.SEP)
            }
            sb.append(e)
        }
        return sb.toString()
    }

    private fun slotText(s: MSlot) = joinPieces(pieces(s))

    private fun pieces(s: MSlot): List<String> = s.items.map { item ->
        when (item) {
            is MChar -> item.text
            is MTemplate -> {
                val a = item.slots.map { slotText(it) }
                when (item.kind) {
                    TemplateKind.FRAC -> "((${a[0]})÷(${a[1]}))"
                    TemplateKind.MIXED -> "((${a[0]})+(${a[1]})÷(${a[2]}))"
                    TemplateKind.SQRT -> "√(${a[0]})"
                    TemplateKind.CBRT -> "∛(${a[0]})"
                    TemplateKind.ROOT -> "((${a[0]})ˣ√(${a[1]}))"
                    TemplateKind.POW -> "^(${a[0]})"
                    TemplateKind.LOGBASE -> "log(${a[0]},${a[1]})"
                    TemplateKind.ABS -> "Abs(${a[0]})"
                    TemplateKind.INTEGRAL -> "∫(${a[0]},${a[1]},${a[2]})"
                    TemplateKind.DERIV -> "d/dx(${a[0]},${a[1]})"
                    TemplateKind.SUM -> "Σ(${a[0]},${a[1]},${a[2]})"
                }
            }
        }
    }

    /** One-line, readable text of the input (history, copying). */
    fun linearText(): String = linear(root)

    private fun linear(s: MSlot): String = s.items.joinToString("") { item ->
        when (item) {
            is MChar -> display(item.text)
            is MTemplate -> {
                val a = item.slots.map { linear(it) }
                fun g(x: String) = if (x.length <= 1 || x.all { it.isDigit() || it == '.' }) x else "($x)"
                when (item.kind) {
                    TemplateKind.FRAC -> "${g(a[0])}/${g(a[1])}"
                    TemplateKind.MIXED -> "${a[0]}⌟${a[1]}⌟${a[2]}"
                    TemplateKind.SQRT -> "√(${a[0]})"
                    TemplateKind.CBRT -> "∛(${a[0]})"
                    TemplateKind.ROOT -> "${g(a[0])}√(${a[1]})"
                    TemplateKind.POW -> "^${g(a[0])}"
                    TemplateKind.LOGBASE -> "log_${g(a[0])}(${a[1]})"
                    TemplateKind.ABS -> "|${a[0]}|"
                    TemplateKind.INTEGRAL -> "∫(${a[0]},${a[1]},${a[2]})"
                    TemplateKind.DERIV -> "d/dx(${a[0]})|x=${a[1]}"
                    TemplateKind.SUM -> "Σ(${a[0]},${a[1]},${a[2]})"
                }
            }
        }
    }

    // ---------- saving (history, app restart) ----------

    fun encode(): String = encodeSlot(root)

    fun decode(s: String) {
        clear()
        runCatching {
            val r = Reader(s)
            readSlot(r, root)
        }.onFailure { clear() }
        moveToEnd()
    }

    fun copyFrom(other: MathEditor) = decode(other.encode())

    private fun esc(t: String) = t.replace("\\", "\\\\").replace("{", "\\{").replace("}", "\\}").replace("|", "\\|").replace(";", "\\;")

    private fun encodeSlot(s: MSlot): String = s.items.joinToString("") { item ->
        when (item) {
            is MChar -> esc(item.text) + ";"
            is MTemplate -> "{" + item.kind.name + "|" + item.slots.joinToString("|") { encodeSlot(it) } + "}"
        }
    }

    private class Reader(val s: String) { var i = 0 }

    private fun readSlot(r: Reader, into: MSlot) {
        val sb = StringBuilder()
        while (r.i < r.s.length) {
            val c = r.s[r.i]
            when {
                c == '\\' -> { sb.append(r.s[r.i + 1]); r.i += 2 }
                c == ';' -> { into.items += MChar(sb.toString()); sb.clear(); r.i++ }
                c == '{' -> {
                    r.i++
                    val bar = r.s.indexOf('|', r.i)
                    val kind = TemplateKind.valueOf(r.s.substring(r.i, bar))
                    r.i = bar + 1
                    val t = MTemplate(kind)
                    t.parent = into
                    for ((k, slot) in t.slots.withIndex()) {
                        readSlot(r, slot)
                        val end = r.s[r.i]
                        r.i++
                        if (k < t.slots.size - 1) require(end == '|') else require(end == '}')
                    }
                    into.items += t
                }
                c == '|' || c == '}' -> return
                else -> { sb.append(c); r.i++ }
            }
        }
    }

    companion object {
        /** How a key text is shown on screen (internal symbols → what the calculator prints). */
        fun display(text: String): String = when (text) {
            "ℙ" -> "P"
            "ℂ" -> "C"
            "ᴰ" -> "°"
            "ʳ" -> "r"
            "ᵍ" -> "g"
            "ᴇ" -> "ᴇ"
            else -> text
        }
    }
}
