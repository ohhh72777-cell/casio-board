package com.tarek.casioboard.engine.calc

import com.tarek.casioboard.engine.CalcError
import com.tarek.casioboard.engine.editor.MathEditor
import com.tarek.casioboard.engine.editor.TemplateKind
import com.tarek.casioboard.engine.eval.EvalContext
import com.tarek.casioboard.engine.eval.Evaluator
import com.tarek.casioboard.engine.eval.Numerics
import com.tarek.casioboard.engine.format.DisplayFormat
import com.tarek.casioboard.engine.format.DisplayResult
import com.tarek.casioboard.engine.format.Formatter
import com.tarek.casioboard.engine.format.ShowOptions
import com.tarek.casioboard.engine.math.AngleUnit
import com.tarek.casioboard.engine.math.Num
import com.tarek.casioboard.engine.math.NumOps
import com.tarek.casioboard.engine.parse.Node
import com.tarek.casioboard.engine.parse.Parser
import com.tarek.casioboard.engine.parse.Tokenizer
import java.util.Random

/** One finished calculation (the input is kept as editor text, so ▲ brings it back with its boxes). */
data class HistoryEntry(val input: String, val value: Num)

/** A list shown on the screen (MODE, SETUP, CLR, hyp, DRG▶…). Disabled lines are greyed out. */
data class MenuView(val title: String?, val lines: List<Pair<String, Boolean>>, val footer: String? = null)

/** CALC / SOLVE asking for a value: "X?" with what is being typed. */
class PromptView(val label: String, val current: Num, val editor: MathEditor)

/**
 * The calculator, key by key, independent of Android. Same behaviour as an fx-991ES PLUS in COMP mode:
 * SHIFT/ALPHA, Natural Display input, S⇔D, CALC, SOLVE, ∫, d/dx, Σ, STO/RCL, SETUP, CLR…
 */
class CalculatorController(private val random: Random = Random()) {

    companion object {
        const val HISTORY_MAX = 30
        val VARIABLES = Tokenizer.VARIABLES

        /** Keys that, pressed right after a result, continue from Ans (like 5 = then + 2). */
        private val CONTINUES = setOf(
            Action.ADD, Action.SUB, Action.MUL, Action.DIV, Action.POWER, Action.SQUARE, Action.CUBE,
            Action.RECIP, Action.FACT, Action.PERCENT, Action.NPR, Action.NCR,
        )

        private val MODE_LINES = listOf("1:COMP" to true, "2:CMPLX" to false, "3:STAT" to false, "4:BASE-N" to false,
            "5:EQN" to false, "6:MATRIX" to false, "7:TABLE" to false, "8:VECTOR" to false)
        private val SETUP1 = listOf("1:MthIO" to true, "2:LineIO" to true, "3:Deg" to true, "4:Rad" to true,
            "5:Gra" to true, "6:Fix" to true, "7:Sci" to true, "8:Norm" to true)
        private val SETUP2 = listOf("1:ab/c" to true, "2:d/c" to true, "3:CMPLX" to false, "4:STAT" to false,
            "5:TABLE" to false, "6:Disp" to false, "7:CONT" to false)

        /** Keys that pick a variable after STO / RCL (the red ALPHA letters). */
        private val VAR_KEYS = mapOf(
            Key.NEG to "A", Key.DMS to "B", Key.HYP to "C", Key.SIN to "D", Key.COS to "E", Key.TAN to "F",
            Key.RPAREN to "X", Key.SD to "Y", Key.MPLUS to "M",
        )

        const val NOT_YET_MESSAGE = "الوظيفة دي لسه مش متاحة في النسخة دي"
        const val MODE_NOT_YET = "الوضع ده لسه مش متاح في النسخة دي"
    }

    // ----- settings (SETUP) -----
    var angle = AngleUnit.DEG
    var format: DisplayFormat = DisplayFormat.NORM1; private set
    var mathIO = true; private set
    var mixedDefault = false; private set                       // SETUP ab/c (true) or d/c (false)

    // ----- state -----
    val editor = MathEditor()
    var shift = false; private set
    var alpha = false; private set
    val vars: MutableMap<String, Num> = VARIABLES.associateWith { Num.ZERO }.toMutableMap()
    var ans: Num = Num.ZERO; private set
    var result: Num? = null; private set
    var resultLines: List<Pair<String, Num>>? = null; private set     // Pol/Rec, SOLVE, RCL, STO
    var show = ShowOptions(); private set
    var error: CalcError? = null; private set
    var message: String? = null; private set
    var offRequests = 0; private set
    val history = ArrayList<HistoryEntry>()
    private var historyIndex: Int? = null

    private sealed class Menu {
        object Mode : Menu()
        class Setup(val page: Int) : Menu()
        object Fix : Menu()
        object Sci : Menu()
        object Norm : Menu()
        object Clr : Menu()
        class ClrConfirm(val what: Int) : Menu()
        object Drg : Menu()
        object Hyp : Menu()
        object Sto : Menu()
        object Rcl : Menu()
    }
    private var menu: Menu? = null

    private class Prompt(val solve: Boolean, val node: Node, val names: List<String>, var index: Int) {
        val editor = MathEditor()
    }
    private var prompt: Prompt? = null

    // ----- what the screen shows -----
    val editing: Boolean get() = result == null && error == null && prompt == null
    val resultDisplay: DisplayResult?
        get() {
            val lines = resultLines
            if (lines != null) return DisplayResult.Lines(lines.map { it.first to Formatter.format(it.second, show.copy(format = format)) })
            return result?.let { Formatter.format(it, show.copy(format = format)) }
        }
    val canToggle: Boolean get() = resultLines == null && (result?.let { Formatter.canToggle(it) } ?: false)
    val memoryInUse: Boolean get() = vars.getValue("M").signum != 0
    val expressionText: String get() = editor.linearText()
    val activeEditor: MathEditor get() = prompt?.editor ?: editor

    val menuView: MenuView?
        get() = when (val m = menu) {
            null -> null
            Menu.Mode -> MenuView(null, MODE_LINES)
            is Menu.Setup -> if (m.page == 1) MenuView(null, SETUP1, "▼") else MenuView(null, SETUP2, "▲")
            Menu.Fix -> MenuView("Fix 0~9?", emptyList())
            Menu.Sci -> MenuView("Sci 0~9?", emptyList())
            Menu.Norm -> MenuView("Norm 1~2?", emptyList())
            Menu.Clr -> MenuView("Clear?", listOf("1:Setup" to true, "2:Memory" to true, "3:All" to true))
            is Menu.ClrConfirm -> MenuView(listOf("Clear Setup?", "Clear Memory?", "Reset All?")[m.what - 1], emptyList(), "[=] :Yes   [AC] :Cancel")
            Menu.Drg -> MenuView(null, listOf("1:°" to true, "2:r" to true, "3:g" to true))
            Menu.Hyp -> MenuView(null, listOf("1:sinh" to true, "2:cosh" to true, "3:tanh" to true, "4:sinh⁻¹" to true, "5:cosh⁻¹" to true, "6:tanh⁻¹" to true))
            Menu.Sto -> MenuView("STO", emptyList(), "A–F, X, Y, M")
            Menu.Rcl -> MenuView("RCL", emptyList(), "A–F, X, Y, M")
        }

    val promptView: PromptView?
        get() = prompt?.let { p -> PromptView(p.names[p.index] + "?", vars.getValue(p.names[p.index]), p.editor) }

    // ----- keys -----

    /** The action a key does now (with SHIFT or ALPHA if pressed before it). */
    fun actionFor(spec: KeySpec): Action? = when {
        shift -> spec.shift
        alpha -> spec.alpha
        else -> spec.main
    }

    fun press(key: Key) = press(KeyPad.spec(key))

    fun press(spec: KeySpec) {
        when (spec.key) {
            Key.SHIFT -> { shift = !shift; alpha = false; return }
            Key.ALPHA -> { alpha = !alpha; shift = false; return }
            else -> Unit
        }
        val action = actionFor(spec)
        shift = false; alpha = false
        if (message != null) {
            message = null
            if (spec.key == Key.AC || spec.key == Key.ON) return
        }
        val m = menu
        if (m != null) { menuKey(m, spec.key); return }
        if (action == null) return                                       // a key with no SHIFT/ALPHA function
        perform(action)
    }

    /** Perform one action directly (used by tests and the keyboard). */
    fun perform(a: Action) {
        val p = prompt
        if (p != null && promptKey(p, a)) return
        when (a) {
            Action.NOT_YET -> message = NOT_YET_MESSAGE
            Action.ON -> clearAll()
            Action.AC -> clearAll()
            Action.OFF -> { offRequests++; clearAll() }
            Action.MODE -> menu = Menu.Mode
            Action.SETUP -> menu = Menu.Setup(1)
            Action.CLR -> menu = Menu.Clr
            Action.DRG -> menu = Menu.Drg
            Action.HYP -> menu = Menu.Hyp
            Action.STO -> menu = Menu.Sto
            Action.RCL -> menu = Menu.Rcl
            Action.LEFT -> if (!editing) backToEditing() else editor.left()
            Action.RIGHT -> if (!editing) backToEditing(atStart = true) else editor.right()
            Action.UP -> if (!(editing && editor.up())) recallHistory(-1)
            Action.DOWN -> if (!(editing && editor.down())) recallHistory(+1)
            Action.DEL -> if (!editing) backToEditing() else editor.backspace()
            Action.INS -> if (!editing) backToEditing() else editor.overwrite = !editor.overwrite
            Action.EQUALS -> equals()
            Action.CALC -> startPrompt(solve = false)
            Action.SOLVE -> startPrompt(solve = true)
            Action.SD -> if (canToggle) show = show.copy(decimal = !show.decimal, eng = null, dms = false)
            Action.AB_DC -> {
                val r = result
                if (r != null && resultLines == null && Formatter.canMix(r)) show = show.copy(mixed = !show.mixed, decimal = false, eng = null, dms = false)
            }
            Action.ENG -> if (result != null && resultLines == null) show = show.copy(eng = (show.eng ?: -1) + 1, dms = false)
            Action.ENG_BACK -> if (result != null && resultLines == null) show = show.copy(eng = (show.eng ?: 1) - 1, dms = false)
            Action.DMS -> if (result != null && resultLines == null) show = show.copy(dms = true, eng = null) else insert("°", a)
            Action.DMS_BACK -> if (result != null && show.dms) show = show.copy(dms = false)
            Action.M_PLUS -> addToMemory(+1)
            Action.M_MINUS -> addToMemory(-1)
            else -> input(a)
        }
    }

    // ----- typing -----

    private fun input(a: Action) {
        val line = !mathIO
        when (a) {
            Action.FRAC -> if (line) insert("⌟", a) else template(TemplateKind.FRAC, a)
            Action.MIXED -> if (line) insert("⌟", a) else template(TemplateKind.MIXED, a)
            Action.SQRT -> if (line) insert("√(", a) else template(TemplateKind.SQRT, a)
            Action.CBRT -> if (line) insert("∛(", a) else template(TemplateKind.CBRT, a)
            Action.POWER -> if (line) insert("^(", a) else template(TemplateKind.POW, a)
            Action.ROOT -> if (line) insert("ˣ√(", a) else template(TemplateKind.ROOT, a)
            Action.TEN_POW -> if (line) insert("10^(", a) else { insert("10", a); template(TemplateKind.POW, a) }
            Action.EXP_POW -> if (line) insert("e^(", a) else { insert("e", a); template(TemplateKind.POW, a) }
            Action.LOGBASE -> if (line) insert("log(", a) else template(TemplateKind.LOGBASE, a)
            Action.SUM -> if (line) insert("Σ(", a) else template(TemplateKind.SUM, a)
            Action.ABS -> if (line) insert("Abs(", a) else template(TemplateKind.ABS, a)
            Action.INTEGRAL -> if (line) insert("∫(", a) else template(TemplateKind.INTEGRAL, a)
            Action.DERIV -> if (line) insert("d/dx(", a) else template(TemplateKind.DERIV, a)
            else -> insert(textOf(a) ?: throw IllegalStateException("$a has no action"), a)   // tests make sure this never happens
        }
    }

    private fun textOf(a: Action): String? = when (a) {
        Action.D0 -> "0"; Action.D1 -> "1"; Action.D2 -> "2"; Action.D3 -> "3"; Action.D4 -> "4"
        Action.D5 -> "5"; Action.D6 -> "6"; Action.D7 -> "7"; Action.D8 -> "8"; Action.D9 -> "9"
        Action.DOT -> "."; Action.EXP10 -> "ᴇ"
        Action.ADD -> "+"; Action.SUB -> "−"; Action.MUL -> "×"; Action.DIV -> "÷"; Action.NEG -> "−"
        Action.LPAREN -> "("; Action.RPAREN -> ")"; Action.COMMA -> ","; Action.PERCENT -> "%"
        Action.SQUARE -> "²"; Action.CUBE -> "³"; Action.RECIP -> "⁻¹"; Action.FACT -> "!"
        Action.NPR -> "ℙ"; Action.NCR -> "ℂ"
        Action.LOG -> "log("; Action.LN -> "ln("
        Action.SIN -> "sin("; Action.COS -> "cos("; Action.TAN -> "tan("
        Action.ASIN -> "sin⁻¹("; Action.ACOS -> "cos⁻¹("; Action.ATAN -> "tan⁻¹("
        Action.PI -> "π"; Action.E -> "e"; Action.ANS -> "Ans"
        Action.VAR_A -> "A"; Action.VAR_B -> "B"; Action.VAR_C -> "C"; Action.VAR_D -> "D"; Action.VAR_E -> "E"
        Action.VAR_F -> "F"; Action.VAR_X -> "X"; Action.VAR_Y -> "Y"; Action.VAR_M -> "M"
        Action.EQUALS_SIGN -> "="
        Action.POL -> "Pol("; Action.REC -> "Rec("; Action.RND -> "Rnd("; Action.RAN -> "Ran#"; Action.RANINT -> "RanInt#("
        else -> null
    }

    /** Before typing: leave a result (continuing from Ans for operators) or an error. */
    private fun prepareToType(a: Action) {
        if (prompt != null) return
        if (error != null) { error = null; editor.clear() }
        if (result != null) {
            editor.clear()
            if (a in CONTINUES) editor.insert("Ans")
            result = null; resultLines = null; show = ShowOptions(); historyIndex = null
        }
    }

    private fun insert(text: String, a: Action) {
        prepareToType(a)
        activeEditor.insert(text)
    }

    private fun template(kind: TemplateKind, a: Action) {
        prepareToType(a)
        activeEditor.insertTemplate(kind)
    }

    // ----- editing and results -----

    private fun backToEditing(atStart: Boolean = false) {
        result = null; resultLines = null; error = null; show = ShowOptions(); historyIndex = null
        if (atStart) editor.moveToStart() else editor.moveToEnd()
    }

    fun clearAll() {
        editor.clear(); editor.overwrite = false
        result = null; resultLines = null; error = null; show = ShowOptions()
        shift = false; alpha = false; historyIndex = null; prompt = null; menu = null; message = null
    }

    private fun context() = EvalContext(angle, ans, vars.toMap(), format, random)

    private fun fail(e: Throwable) {
        result = null; resultLines = null
        error = when (e) {
            is CalcError -> e
            is StackOverflowError -> CalcError.syntax("expression too deep")
            else -> CalcError.math(e.message ?: "error")
        }
    }

    /** Runs [f], turning any calculation problem into an error on screen. */
    private inline fun <T> guarded(f: () -> T): T? = try {
        f()
    } catch (e: CalcError) {
        fail(e); null
    } catch (e: ArithmeticException) {
        fail(e); null
    } catch (e: StackOverflowError) {
        fail(e); null
    }

    private fun parsed(): Node? = guarded { Parser.parse(editor.engineText()) }

    private fun equals() {
        if (result != null || error != null) backToEditing()
        if (editor.isEmpty) return
        val node = parsed() ?: return
        guarded {
            val pair = Evaluator.evaluatePair(node, context())
            if (pair != null) {
                vars["X"] = pair.first; vars["Y"] = pair.second
                showResult(pair.first, listOf(pair.firstLabel to pair.first, pair.secondLabel to pair.second))
            } else {
                showResult(Evaluator.eval(node, context()))
            }
        }
    }

    private fun showResult(v: Num, lines: List<Pair<String, Num>>? = null, keepAns: Boolean = false) {
        result = v; resultLines = lines; error = null
        if (!keepAns) ans = v
        show = ShowOptions(decimal = !mathIO && Formatter.canToggle(v), mixed = mixedDefault)
        history.add(HistoryEntry(editor.encode(), v))
        while (history.size > HISTORY_MAX) history.removeAt(0)
        historyIndex = null
    }

    private fun currentValue(): Num? {
        result?.let { return it }
        if (editor.isEmpty) return null
        val node = parsed() ?: return null
        return guarded { Evaluator.eval(node, context()) }?.also { showResult(it) }
    }

    private fun addToMemory(sign: Int) {
        val v = currentValue() ?: return
        guarded { vars["M"] = if (sign > 0) NumOps.add(vars.getValue("M"), v) else NumOps.sub(vars.getValue("M"), v) }
    }

    private fun recallHistory(d: Int) {
        if (history.isEmpty()) return
        val i = when (val cur = historyIndex) {
            null -> if (d < 0) history.size - 1 else return
            else -> (cur + d).coerceIn(0, history.size - 1)
        }
        val h = history[i]
        editor.decode(h.input)
        result = h.value; resultLines = null; error = null
        show = ShowOptions(decimal = !mathIO && Formatter.canToggle(h.value), mixed = mixedDefault)
        historyIndex = i
    }

    // ----- CALC and SOLVE -----

    private fun startPrompt(solve: Boolean) {
        if (result != null || error != null) backToEditing()
        if (editor.isEmpty) return
        val node = parsed() ?: return
        val names: List<String> = if (solve) {
            val all = node.variables()
            if ("X" !in all) { error = CalcError.syntax("SOLVE needs X"); return }
            all.filter { it != "X" } + "X"
        } else {
            if (node is Node.Equation) {
                val target = (node.left as? Node.Const)?.name
                if (target == null || target !in VARIABLES) { error = CalcError.syntax("CALC: left side must be one variable"); return }
                node.right.variables().toList()
            } else node.variables().toList()
        }
        val p = Prompt(solve, node, names, 0)
        prompt = p
        if (names.isEmpty()) finishPrompt(p)
    }

    /** Keys while "X?" is shown. Returns true when the key was used by the prompt. */
    private fun promptKey(p: Prompt, a: Action): Boolean {
        when (a) {
            Action.AC, Action.ON -> { prompt = null; if (a == Action.ON) clearAll(); return true }
            Action.EQUALS -> {
                if (!p.editor.isEmpty) {
                    val v = guarded { Evaluator.evaluate(p.editor.engineText(), context()) }
                    if (v == null) { prompt = null; return true }
                    vars[p.names[p.index]] = v
                }
                p.editor.clear()
                p.index++
                if (p.index >= p.names.size) finishPrompt(p)
                return true
            }
            Action.DEL -> { p.editor.backspace(); return true }
            Action.LEFT -> { p.editor.left(); return true }
            Action.RIGHT -> { p.editor.right(); return true }
            Action.CALC, Action.SOLVE, Action.MODE, Action.SETUP, Action.CLR, Action.STO, Action.RCL, Action.HYP, Action.DRG,
            Action.UP, Action.DOWN, Action.M_PLUS, Action.M_MINUS, Action.SD, Action.AB_DC, Action.ENG, Action.ENG_BACK,
            Action.DMS_BACK, Action.INS, Action.NOT_YET, Action.OFF -> return true
            else -> { input(a); return true }
        }
    }

    private fun finishPrompt(p: Prompt) {
        prompt = null
        guarded {
            val n = p.node
            if (!p.solve) {
                if (n is Node.Equation) {
                    val target = (n.left as Node.Const).name
                    val v = Evaluator.eval(n.right, context())
                    vars[target] = v
                    showResult(v, listOf("$target=" to v))
                } else {
                    showResult(Evaluator.eval(n, context()))
                }
            } else {
                val ctx = context()
                val f: (Double) -> Double = { x ->
                    val c = ctx.withVar("X", Num.Approx(x))
                    if (n is Node.Equation) Evaluator.eval(n.left, c).toDouble() - Evaluator.eval(n.right, c).toDouble()
                    else Evaluator.eval(n, c).toDouble()
                }
                val sol = Numerics.solve(f, vars.getValue("X").toDouble())
                val x = NumOps.check(Num.Approx(sol.x))
                vars["X"] = x
                showResult(x, listOf("X=" to x, "L−R=" to Num.Approx(sol.residual)), keepAns = true)
            }
        }
    }

    // ----- menus -----

    private fun digitOf(k: Key): Int? = when (k) {
        Key.D0 -> 0; Key.D1 -> 1; Key.D2 -> 2; Key.D3 -> 3; Key.D4 -> 4; Key.D5 -> 5; Key.D6 -> 6; Key.D7 -> 7; Key.D8 -> 8; Key.D9 -> 9
        else -> null
    }

    private fun menuKey(m: Menu, k: Key) {
        if (k == Key.AC) { menu = null; return }
        if (k == Key.ON) { clearAll(); return }
        val d = digitOf(k)
        when (m) {
            Menu.Mode -> when (d) {
                1 -> { menu = null; clearAll() }
                2, 3, 4, 5, 6, 7, 8 -> { menu = null; message = MODE_NOT_YET }
            }
            is Menu.Setup -> when {
                k == Key.DOWN && m.page == 1 -> menu = Menu.Setup(2)
                k == Key.UP && m.page == 2 -> menu = Menu.Setup(1)
                m.page == 1 && d != null -> when (d) {
                    1 -> { menu = null; setMath(true) }
                    2 -> { menu = null; setMath(false) }
                    3 -> { angle = AngleUnit.DEG; menu = null }
                    4 -> { angle = AngleUnit.RAD; menu = null }
                    5 -> { angle = AngleUnit.GRA; menu = null }
                    6 -> menu = Menu.Fix
                    7 -> menu = Menu.Sci
                    8 -> menu = Menu.Norm
                }
                m.page == 2 && d != null -> when (d) {
                    1 -> { mixedDefault = true; menu = null }
                    2 -> { mixedDefault = false; menu = null }
                    3, 4, 5, 6, 7 -> { menu = null; message = NOT_YET_MESSAGE }
                }
            }
            Menu.Fix -> if (d != null) { format = DisplayFormat(DisplayFormat.Kind.FIX, d); menu = null }
            Menu.Sci -> if (d != null) { format = DisplayFormat(DisplayFormat.Kind.SCI, d); menu = null }
            Menu.Norm -> if (d == 1 || d == 2) { format = DisplayFormat(DisplayFormat.Kind.NORM, d); menu = null }
            Menu.Clr -> if (d != null && d in 1..3) menu = Menu.ClrConfirm(d)
            is Menu.ClrConfirm -> if (k == Key.EQUALS) { menu = null; clear(m.what) }
            Menu.Drg -> if (d != null && d in 1..3) { menu = null; insert(listOf("ᴰ", "ʳ", "ᵍ")[d - 1], Action.DRG) }
            Menu.Hyp -> if (d != null && d in 1..6) {
                menu = null
                insert(listOf("sinh(", "cosh(", "tanh(", "sinh⁻¹(", "cosh⁻¹(", "tanh⁻¹(")[d - 1], Action.HYP)
            }
            Menu.Sto -> VAR_KEYS[k]?.let { name ->
                menu = null
                val v = currentValue() ?: return
                vars[name] = v; ans = v
                result = v; resultLines = listOf("$name=" to v)
            }
            Menu.Rcl -> VAR_KEYS[k]?.let { name ->
                menu = null
                val v = vars.getValue(name)
                editor.clear(); editor.insert(name)
                result = v; resultLines = listOf("$name=" to v); error = null; show = ShowOptions()
            }
        }
    }

    private fun setMath(on: Boolean) {
        if (mathIO != on) { mathIO = on; clearAll() }
    }

    private fun clear(what: Int) {
        if (what == 1 || what == 3) { angle = AngleUnit.DEG; format = DisplayFormat.NORM1; mathIO = true; mixedDefault = false }
        if (what == 2 || what == 3) { VARIABLES.forEach { vars[it] = Num.ZERO }; ans = Num.ZERO }
        if (what == 3) history.clear()
        clearAll()
        message = listOf("Clear Setup", "Clear Memory", "Reset All")[what - 1] + " ✓"
    }

    // ----- physical keyboard -----

    private val words = listOf(
        "sinh" to "sinh(", "cosh" to "cosh(", "tanh" to "tanh(",
        "sin" to "sin(", "cos" to "cos(", "tan" to "tan(",
        "sqrt" to "√(", "log" to "log(", "ln" to "ln(", "abs" to "Abs(",
        "pi" to "π",
    )
    private var pendingWord = ""
    private var skipNextParen = false

    /** Text typed on a physical keyboard, all at once (tests, paste). */
    fun typeText(s: String) {
        s.forEach { typeKey(it) }
        flushWord()
    }

    /**
     * One character from a physical keyboard. Lower-case letters are collected until they spell a
     * function ("sin", "sqrt", "pi"…); "sin" waits one more key because it could still become "sinh".
     * Capital letters are the variables A–F, X, Y, M; E is ×10ˣ.
     */
    fun typeKey(c: Char) {
        val skip = skipNextParen
        skipNextParen = false
        if (c.isLetter() && c.isLowerCase()) {
            val buf = pendingWord + c
            val candidates = words.map { it.first } + "e"
            if (candidates.none { it.startsWith(buf) }) {
                flushWord()
                if (candidates.any { it.startsWith(c.toString()) }) typeKey(c)
                return
            }
            pendingWord = buf
            if (candidates.count { it.startsWith(buf) } == 1 && buf in candidates) skipNextParen = flushWord()
            return
        }
        val opened = flushWord() || skip
        if (opened && c == '(') return
        when (c) {
            in '0'..'9' -> perform(Action.values()[Action.D0.ordinal + (c - '0')])
            '.' -> perform(Action.DOT)
            '+' -> perform(Action.ADD)
            '-', '−' -> perform(Action.SUB)
            '*', '×' -> perform(Action.MUL)
            '/', '÷' -> perform(Action.DIV)
            '^' -> insert("^", Action.POWER)                  // typed powers have no bracket: 2^10+1
            '(' -> perform(Action.LPAREN)
            ')' -> {
                // ")" at the end of a box (√, fraction…) typed from a keyboard leaves the box
                val ed = activeEditor
                if (ed.slot.owner != null && ed.index == ed.slot.items.size && editing) ed.right() else perform(Action.RPAREN)
            }
            ',' -> {
                val ed = activeEditor
                if (ed.slot.owner != null && ed.index == ed.slot.items.size && editing) ed.right() else perform(Action.COMMA)
            }
            '%' -> perform(Action.PERCENT)
            '!' -> perform(Action.FACT)
            '²' -> perform(Action.SQUARE)
            '³' -> perform(Action.CUBE)
            'π' -> perform(Action.PI)
            'E' -> perform(Action.EXP10)
            '√' -> perform(Action.SQRT)
            '=', '\n' -> perform(Action.EQUALS)
            'A', 'B', 'C', 'D', 'F', 'X', 'Y', 'M' -> insert(c.toString(), Action.VAR_A)
            else -> Unit                                      // spaces and unknown keys are ignored
        }
    }

    /** Turns the collected letters into their key. Returns true when the word opened a bracket ("sin("). */
    private fun flushWord(): Boolean {
        val w = pendingWord
        pendingWord = ""
        if (w.isEmpty()) return false
        if (w == "e") { perform(Action.E); return false }
        val text = words.firstOrNull { it.first == w }?.second ?: return false     // not a word: dropped
        if (text == "√(" && mathIO) { perform(Action.SQRT); return true }
        insert(text, Action.SIN)
        return text.endsWith("(")
    }

    // ----- saving -----

    /** Everything needed to come back exactly where the teacher left off. */
    fun saveState(): Map<String, String> = mapOf(
        "input" to editor.encode(),
        "angle" to angle.name,
        "format" to format.label,
        "mathIO" to mathIO.toString(),
        "mixed" to mixedDefault.toString(),
        "ans" to NumCodec.encode(ans),
        "vars" to VARIABLES.joinToString("\u0001") { it + "=" + NumCodec.encode(vars.getValue(it)) },
        "result" to (result?.let { NumCodec.encode(it) } ?: ""),
        "history" to history.joinToString("\u0002") { it.input + "\u0003" + NumCodec.encode(it.value) },
    )

    fun restoreState(m: Map<String, String>) {
        clearAll()
        runCatching {
            m["angle"]?.let { a -> AngleUnit.values().firstOrNull { it.name == a }?.let { angle = it } }
            m["format"]?.let { DisplayFormat.parse(it)?.let { f -> format = f } }
            m["mathIO"]?.let { mathIO = it != "false" }
            m["mixed"]?.let { mixedDefault = it == "true" }
            m["input"]?.let { editor.decode(it) }
            m["ans"]?.let { NumCodec.decode(it)?.let { v -> ans = v } }
            m["vars"]?.takeIf { it.isNotEmpty() }?.split("\u0001")?.forEach { kv ->
                val i = kv.indexOf('=')
                if (i > 0) {
                    val name = kv.substring(0, i)
                    NumCodec.decode(kv.substring(i + 1))?.let { if (name in VARIABLES) vars[name] = it }
                }
            }
            m["result"]?.let { s ->
                NumCodec.decode(s)?.let { v -> result = v; show = ShowOptions(decimal = !mathIO && Formatter.canToggle(v), mixed = mixedDefault) }
            }
            m["history"]?.takeIf { it.isNotEmpty() }?.split("\u0002")?.forEach { line ->
                val parts = line.split("\u0003")
                val v = NumCodec.decode(parts.getOrNull(1) ?: "")
                if (parts.size == 2 && v != null) history += HistoryEntry(parts[0], v)
            }
        }
    }

    /** A one-line summary of the whole state, used by tests to see whether a key did something. */
    fun snapshot(): String =
        "${editor.encode()}|${System.identityHashCode(editor.slot)}:${editor.index}|${editor.overwrite}|$shift|$alpha|$angle|${format.label}|$mathIO|$mixedDefault|" +
            "${NumCodec.encode(ans)}|${vars.values.joinToString(",") { NumCodec.encode(it) }}|${result?.let { NumCodec.encode(it) }}|" +
            "$resultLines|$show|${error?.kind}|$message|$menuView|${prompt?.index}|${prompt?.editor?.encode()}|${history.size}|$historyIndex|$offRequests"
}
