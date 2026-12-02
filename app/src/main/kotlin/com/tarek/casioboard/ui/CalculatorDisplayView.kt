package com.tarek.casioboard.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import com.tarek.casioboard.engine.calc.CalculatorController
import com.tarek.casioboard.engine.format.DisplayFormat
import com.tarek.casioboard.engine.math.Num

/**
 * The calculator's screen: status icons (S, A, M, D/R/G, FIX/SCI, Math, ▲▼), the input in Natural Display
 * with its cursor, the result at the bottom right, and the menus (MODE, SETUP, CLR, hyp, DRG▶) like an ES PLUS.
 */
class CalculatorDisplayView(context: Context, private val calc: CalculatorController) : View(context) {

    private val lcd = Color.parseColor("#CBD8D2")
    private val ink = Color.parseColor("#151A17")
    private val dim = Color.parseColor("#7A8780")
    private val errorInk = Color.parseColor("#9E1C14")

    private val renderer = MathRenderer(ink, dim)
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lcd }
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0E0F11") }
    private val status = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = Typeface.DEFAULT_BOLD }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
    private val caretPaint = Paint().apply { color = ink }
    private val arabic = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }
    private val rect = RectF()
    private var scroll = 0f

    init {
        isFocusable = false
        isFocusableInTouchMode = false
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = minOf(w, h) * 0.05f
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, frame)
        val inset = minOf(w, h) * 0.045f
        rect.set(inset, inset, w - inset, h - inset)
        canvas.drawRoundRect(rect, r * 0.6f, r * 0.6f, bg)

        val l = rect.left + inset * 0.8f
        val ri = rect.right - inset * 0.8f
        val top = rect.top
        val lcdH = rect.height()
        val statusSize = lcdH * 0.1f
        drawStatus(canvas, l, ri, top + statusSize * 1.15f, statusSize)

        val bodyTop = top + statusSize * 1.5f
        val size = minOf(lcdH * 0.2f, (ri - l) * 0.09f)

        calc.message?.let { drawMessage(canvas, it, l, ri, bodyTop, rect.bottom, size); return }
        calc.menuView?.let { drawMenu(canvas, it, l, ri, bodyTop, rect.bottom, size); return }

        val err = calc.error
        if (err != null) {
            textPaint.textSize = size * 1.0f; textPaint.color = errorInk
            val label = err.kind.label
            canvas.drawText(label, (l + ri - textPaint.measureText(label)) / 2, bodyTop + lcdH * 0.32f, textPaint)
            textPaint.textSize = size * 0.55f; textPaint.color = ink
            val h1 = "[AC] :Cancel"; val h2 = "[◀][▶] :Goto"
            canvas.drawText(h1, (l + ri - textPaint.measureText(h1)) / 2, bodyTop + lcdH * 0.52f, textPaint)
            canvas.drawText(h2, (l + ri - textPaint.measureText(h2)) / 2, bodyTop + lcdH * 0.66f, textPaint)
            return
        }

        val p = calc.promptView
        // the input (Natural Display), scrolled so the cursor stays on screen
        // tall inputs (∫, Σ, nested fractions) shrink so they stay inside the upper part of the screen
        val maxInputH = (rect.bottom - bodyTop) * (if (p != null || calc.resultDisplay != null) 0.62f else 0.9f)
        var inSize = size
        var input = renderer.layoutEditor(calc.editor, inSize, showCaret = calc.editing)
        while (input.asc + input.desc > maxInputH && inSize > size * 0.45f) {
            inSize *= 0.88f
            input = renderer.layoutEditor(calc.editor, inSize, showCaret = calc.editing)
        }
        val inputBase = bodyTop + input.asc + size * 0.05f
        val avail = ri - l
        val caret = input.caret
        if (caret != null) {
            if (caret.left - scroll > avail - size * 0.3f) scroll = caret.left - avail + size * 0.3f
            if (caret.left - scroll < 0) scroll = caret.left
        }
        if (input.w <= avail) scroll = 0f
        canvas.save()
        canvas.clipRect(l - 2, bodyTop - size * 0.2f, ri + 2, rect.bottom - inset * 0.3f)
        input.draw(canvas, l - scroll, inputBase)
        if (caret != null && calc.editing) {
            caretPaint.strokeWidth = maxOf(2f, inSize * 0.07f)
            canvas.drawLine(l - scroll + caret.left, inputBase + caret.top, l - scroll + caret.left, inputBase + caret.bottom, caretPaint)
        }
        canvas.restore()

        if (p != null) {
            // CALC / SOLVE: "X?" and the value being typed (or the current value)
            textPaint.textSize = size * 0.85f; textPaint.color = ink
            val base = rect.bottom - inset * 0.6f
            canvas.drawText(p.label, l, base - size * 0.9f, textPaint)
            val box = if (p.editor.isEmpty) renderer.layoutResult(com.tarek.casioboard.engine.format.Formatter.format(p.current), size)
            else renderer.layoutEditor(p.editor, size, true)
            box.draw(canvas, ri - box.w, base)
            box.caret?.let { c -> caretPaint.strokeWidth = maxOf(2f, size * 0.07f); canvas.drawLine(ri - box.w + c.left, base + c.top, ri - box.w + c.left, base + c.bottom, caretPaint) }
            return
        }

        calc.resultDisplay?.let { res ->
            var rs = size * 1.1f
            var box = renderer.layoutResult(res, rs)
            while (box.w > avail && rs > size * 0.5f) { rs *= 0.9f; box = renderer.layoutResult(res, rs) }
            box.draw(canvas, ri - box.w, rect.bottom - inset * 0.5f - box.desc)
        }
    }

    private fun drawStatus(c: Canvas, l: Float, r: Float, base: Float, size: Float) {
        status.textSize = size
        var x = l
        fun tag(s: String, inverted: Boolean = false) {
            val tw = status.measureText(s)
            if (inverted) {
                status.color = ink
                c.drawRect(x - size * 0.12f, base - size * 0.9f, x + tw + size * 0.12f, base + size * 0.15f, status)
                status.color = lcd
            }
            c.drawText(s, x, base, status)
            status.color = ink
            x += tw + size * 0.7f
        }
        if (calc.shift) tag("S", true)
        if (calc.alpha) tag("A", true)
        if (calc.memoryInUse) tag("M")
        tag(when (calc.angle.short) { "D" -> "D"; "R" -> "R"; else -> "G" }, true)
        when (calc.format.kind) {
            DisplayFormat.Kind.FIX -> tag("FIX")
            DisplayFormat.Kind.SCI -> tag("SCI")
            else -> Unit
        }
        if (calc.editor.overwrite) tag("INS")
        val right = (if (calc.mathIO) "Math " else "") + (if (calc.history.isNotEmpty()) "▲" else "")
        status.color = ink
        c.drawText(right, r - status.measureText(right), base, status)
    }

    private fun drawMenu(c: Canvas, m: com.tarek.casioboard.engine.calc.MenuView, l: Float, r: Float, top: Float, bottom: Float, size: Float) {
        textPaint.textSize = size * 0.75f
        var y = top + size * 0.75f
        m.title?.let { textPaint.color = ink; c.drawText(it, l, y, textPaint); y += size * 0.95f }
        val colW = (r - l) / 2
        val rowH = minOf(size * 0.9f, (bottom - y - size * 0.6f) / maxOf(1, (m.lines.size + 1) / 2).toFloat())
        textPaint.textSize = minOf(size * 0.75f, rowH * 0.85f)
        for ((i, line) in m.lines.withIndex()) {
            textPaint.color = if (line.second) ink else dim
            val x = l + (i % 2) * colW
            val yy = y + (i / 2) * rowH
            c.drawText(line.first + if (line.second) "" else "  ✕", x, yy, textPaint)
        }
        m.footer?.let {
            textPaint.color = ink; textPaint.textSize = size * 0.6f
            c.drawText(it, r - textPaint.measureText(it), bottom - size * 0.25f, textPaint)
        }
        textPaint.color = ink
    }

    private fun drawMessage(c: Canvas, msg: String, l: Float, r: Float, top: Float, bottom: Float, size: Float) {
        arabic.textSize = size * 0.62f
        val width = (r - l).toInt().coerceAtLeast(10)
        @Suppress("DEPRECATION")
        val layout = StaticLayout(msg + "\n[AC]", arabic, width, Layout.Alignment.ALIGN_CENTER, 1f, 0f, false)
        c.save()
        c.translate(l, top + ((bottom - top) - layout.height) / 2)
        layout.draw(c)
        c.restore()
    }

    @Suppress("unused")
    private fun Num.short() = toString()
}
