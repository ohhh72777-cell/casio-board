package com.tarek.casioboard.ui

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.tarek.casioboard.engine.editor.MChar
import com.tarek.casioboard.engine.editor.MSlot
import com.tarek.casioboard.engine.editor.MTemplate
import com.tarek.casioboard.engine.editor.MathEditor
import com.tarek.casioboard.engine.editor.TemplateKind
import com.tarek.casioboard.engine.format.DisplayResult

/**
 * Draws math the way the Natural Display does: stacked fractions, radical signs over roots,
 * raised powers, ∫ with its limits, Σ, |x|, and an empty dotted box for every box still to fill.
 * Layout first (sizes), then drawing, so long expressions can be scrolled to keep the cursor visible.
 */
class MathRenderer(private val ink: Int, private val dim: Int) {

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val dotted = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dim; style = Paint.Style.STROKE }

    /** A laid-out piece: width, height above and below the baseline, how to draw it, and where the cursor is in it. */
    class Box(val w: Float, val asc: Float, val desc: Float, val caret: RectF?, val draw: (Canvas, Float, Float) -> Unit)

    // ---------- input (editor tree) ----------

    fun layoutEditor(e: MathEditor, size: Float, showCaret: Boolean): Box =
        slotBox(e.root, size, if (showCaret) e.slot else null, e.index, root = true)

    private fun textBox(s: String, size: Float, color: Int = ink): Box {
        text.textSize = size
        val w = text.measureText(s)
        return Box(w, size * 0.8f, size * 0.25f, null) { c, x, b ->
            text.textSize = size; text.color = color
            c.drawText(s, x, b, text)
            text.color = ink
        }
    }

    private fun row(parts: List<Box>, caretAt: Int?, size: Float): Box {
        var w = 0f
        var asc = size * 0.8f
        var desc = size * 0.25f
        val xs = FloatArray(parts.size + 1)
        var caret: RectF? = null
        for ((i, p) in parts.withIndex()) {
            xs[i] = w; w += p.w
            asc = maxOf(asc, p.asc); desc = maxOf(desc, p.desc)
            p.caret?.let { caret = RectF(it.left + xs[i], it.top, it.right + xs[i], it.bottom) }
        }
        xs[parts.size] = w
        if (caretAt != null) caret = RectF(xs[caretAt], -size * 0.85f, xs[caretAt], size * 0.25f)
        return Box(w, asc, desc, caret) { c, x, b -> for ((i, p) in parts.withIndex()) p.draw(c, x + xs[i], b) }
    }

    private fun slotBox(s: MSlot, size: Float, cursorSlot: MSlot?, cursorIndex: Int, root: Boolean = false): Box {
        val here = s === cursorSlot
        if (s.isEmpty && !root) {
            val bw = size * 0.55f
            val bh = size * 0.75f
            val caret = if (here) RectF(size * 0.08f, -bh, size * 0.08f, size * 0.05f) else null
            return Box(bw + size * 0.16f, bh + size * 0.05f, size * 0.12f, caret) { c, x, b ->
                dotted.strokeWidth = maxOf(1.5f, size * 0.05f)
                dotted.pathEffect = DashPathEffect(floatArrayOf(size * 0.06f, size * 0.06f), 0f)
                c.drawRect(x + size * 0.08f, b - bh, x + size * 0.08f + bw, b + size * 0.05f, dotted)
            }
        }
        val parts = ArrayList<Box>()
        for (item in s.items) {
            parts += when (item) {
                is MChar -> charBox(item.text, size)
                is MTemplate -> templateBox(item, size, cursorSlot, cursorIndex)
            }
        }
        return row(parts, if (here) cursorIndex else null, size)
    }

    private fun charBox(t: String, size: Float): Box = when (t) {
        "²", "³", "⁻¹" -> {
            val small = size * 0.62f
            val b = textBox(t.replace('²', '2').replace('³', '3').replace("⁻¹", "−1"), small)
            Box(b.w + size * 0.04f, size * 0.95f, size * 0.25f, null) { c, x, base -> b.draw(c, x + size * 0.02f, base - size * 0.42f) }
        }
        "ℙ", "ℂ" -> textBox(if (t == "ℙ") "P" else "C", size * 0.8f)
        else -> textBox(MathEditor.display(t), size)
    }

    private fun templateBox(t: MTemplate, size: Float, cs: MSlot?, ci: Int): Box {
        val small = maxOf(size * 0.62f, 12f)
        fun slot(i: Int, sz: Float) = slotBox(t.slots[i], sz, cs, ci)
        val gap = size * 0.12f
        val stroke = maxOf(1.5f, size * 0.055f)
        return when (t.kind) {
            TemplateKind.FRAC -> fraction(slot(0, size * 0.9f), slot(1, size * 0.9f), size)
            TemplateKind.MIXED -> {
                val whole = slot(0, size)
                val fr = fraction(slot(1, size * 0.8f), slot(2, size * 0.8f), size)
                row(listOf(whole, spacer(size * 0.08f, size), fr), null, size)
            }
            TemplateKind.SQRT -> radical(slot(0, size), null, size)
            TemplateKind.CBRT -> radical(slot(0, size), textBox("3", small * 0.85f), size)
            TemplateKind.ROOT -> radical(slot(1, size), slot(0, small * 0.85f), size)
            TemplateKind.POW -> {
                val e = slot(0, small)
                val lift = size * 0.45f
                Box(e.w + size * 0.04f, maxOf(size * 0.8f, lift + e.asc), size * 0.25f, e.caret?.let { RectF(it.left + size * 0.02f, it.top - lift, it.right + size * 0.02f, it.bottom - lift) }) { c, x, b ->
                    e.draw(c, x + size * 0.02f, b - lift)
                }
            }
            TemplateKind.LOGBASE -> {
                val log = textBox("log", size)
                val base = slot(0, small)
                val drop = size * 0.28f
                val baseShifted = Box(base.w, maxOf(0f, base.asc - drop), base.desc + drop, base.caret?.let { RectF(it.left, it.top + drop, it.right, it.bottom + drop) }) { c, x, b -> base.draw(c, x, b + drop) }
                row(listOf(log, baseShifted, paren("(", size, slot(1, size)), slot(1, size), paren(")", size, slot(1, size))), null, size)
            }
            TemplateKind.ABS -> {
                val a = slot(0, size)
                val pad = size * 0.14f
                Box(a.w + pad * 2, a.asc + gap * 0.5f, a.desc + gap * 0.5f, a.caret?.let { RectF(it.left + pad, it.top, it.right + pad, it.bottom) }) { c, x, b ->
                    line.strokeWidth = stroke
                    c.drawLine(x + pad * 0.4f, b - a.asc, x + pad * 0.4f, b + a.desc, line)
                    a.draw(c, x + pad, b)
                    c.drawLine(x + pad * 1.6f + a.w, b - a.asc, x + pad * 1.6f + a.w, b + a.desc, line)
                }
            }
            TemplateKind.INTEGRAL -> {
                val body = slot(0, size)
                val lower = slot(1, small)
                val upper = slot(2, small)
                val signH = maxOf(size * 1.9f, body.asc + body.desc + size * 0.4f)
                val signW = size * 0.42f
                val limW = maxOf(lower.w, upper.w)
                val top = signH * 0.62f
                val bottom = signH * 0.38f
                val dx = textBox("dx", size)
                val limX = signW * 1.15f
                val bodyX = limX + limW + size * 0.12f
                val asc = maxOf(top + upper.asc * 0.4f, body.asc)
                val desc = maxOf(bottom + lower.desc, body.desc)
                fun shift(bx: Box, dx0: Float, dy: Float) = bx.caret?.let { RectF(it.left + dx0, it.top + dy, it.right + dx0, it.bottom + dy) }
                val caret = shift(upper, limX, -top + upper.asc) ?: shift(lower, limX, bottom - lower.desc) ?: shift(body, bodyX, 0f)
                Box(bodyX + body.w + size * 0.1f + dx.w, asc, desc, caret) { c, x, b ->
                    integralSign(c, x, b - top, b + bottom, signW, stroke)
                    upper.draw(c, x + limX, b - top + upper.asc)
                    lower.draw(c, x + limX, b + bottom - lower.desc)
                    body.draw(c, x + bodyX, b)
                    dx.draw(c, x + bodyX + body.w + size * 0.1f, b)
                }
            }
            TemplateKind.DERIV -> {
                val ddx = fraction(textBox("d", small), textBox("dx", small), size * 0.8f)
                val body = slot(0, size)
                val at = slot(1, small)
                val xeq = textBox("x=", small)
                val drop = size * 0.3f
                val atRow = row(listOf(xeq, at), null, small)
                val atShift = Box(atRow.w, 0f, atRow.desc + drop + atRow.asc * 0.2f, atRow.caret?.let { RectF(it.left, it.top + drop, it.right, it.bottom + drop) }) { c, x, b -> atRow.draw(c, x, b + drop) }
                val bar = Box(size * 0.2f, body.asc, maxOf(body.desc, drop + small * 0.3f), null) { c, x, b ->
                    line.strokeWidth = stroke; c.drawLine(x + size * 0.1f, b - body.asc, x + size * 0.1f, b + drop + small * 0.25f, line)
                }
                row(listOf(ddx, paren("(", size, body), body, paren(")", size, body), bar, atShift), null, size)
            }
            TemplateKind.SUM -> {
                val body = slot(0, size)
                val from = slot(1, small)
                val to = slot(2, small)
                val sigma = textBox("Σ", size * 1.35f)
                val xeq = textBox("x=", small)
                val below = row(listOf(xeq, from), null, small)
                val colW = maxOf(sigma.w, below.w, to.w)
                val sigTop = sigma.asc
                val toY = -sigTop - size * 0.12f
                val belowY = sigma.desc + small * 0.85f
                val bodyX = colW + size * 0.08f
                fun shift(bx: Box, dx0: Float, dy: Float) = bx.caret?.let { RectF(it.left + dx0, it.top + dy, it.right + dx0, it.bottom + dy) }
                val caret = shift(to, (colW - to.w) / 2, toY) ?: shift(below, (colW - below.w) / 2, belowY) ?: shift(body, bodyX + size * 0.3f, 0f)
                val p1 = paren("(", size, body)
                val p2 = paren(")", size, body)
                Box(bodyX + p1.w + body.w + p2.w, sigTop + size * 0.12f + to.asc + to.desc, belowY + below.desc, caret) { c, x, b ->
                    to.draw(c, x + (colW - to.w) / 2, b + toY)
                    sigma.draw(c, x + (colW - sigma.w) / 2, b)
                    below.draw(c, x + (colW - below.w) / 2, b + belowY)
                    p1.draw(c, x + bodyX, b)
                    body.draw(c, x + bodyX + p1.w, b)
                    p2.draw(c, x + bodyX + p1.w + body.w, b)
                }
            }
        }
    }

    private fun spacer(w: Float, size: Float) = Box(w, size * 0.8f, size * 0.25f, null) { _, _, _ -> }

    /** A bracket as tall as [inner]. */
    private fun paren(p: String, size: Float, inner: Box): Box {
        val h = inner.asc + inner.desc
        val scale = maxOf(1f, h / (size * 1.05f))
        val b = textBox(p, size * scale)
        return Box(b.w, maxOf(inner.asc, size * 0.8f), maxOf(inner.desc, size * 0.25f), null) { c, x, base ->
            b.draw(c, x, base + (scale - 1) * size * 0.3f)
        }
    }

    private fun fraction(num: Box, den: Box, size: Float): Box {
        val pad = size * 0.12f
        val w = maxOf(num.w, den.w) + pad * 2
        val axis = size * 0.3f
        val gap = size * 0.12f
        val numBase = -axis - gap - num.desc
        val denBase = -axis + gap + den.asc
        val caret = num.caret?.let { RectF(it.left + (w - num.w) / 2, it.top + numBase, it.right + (w - num.w) / 2, it.bottom + numBase) }
            ?: den.caret?.let { RectF(it.left + (w - den.w) / 2, it.top + denBase, it.right + (w - den.w) / 2, it.bottom + denBase) }
        return Box(w + size * 0.08f, axis + gap + num.desc + num.asc, maxOf(0f, denBase + den.desc), caret) { c, x, b ->
            num.draw(c, x + (w - num.w) / 2, b + numBase)
            line.strokeWidth = maxOf(1.5f, size * 0.055f)
            c.drawLine(x + size * 0.04f, b - axis, x + w, b - axis, line)
            den.draw(c, x + (w - den.w) / 2, b + denBase)
        }
    }

    private fun radical(arg: Box, index: Box?, size: Float): Box {
        val gap = size * 0.12f
        val signW = size * 0.55f
        val idxW = index?.let { maxOf(0f, it.w - signW * 0.45f) } ?: 0f
        val top = arg.asc + gap
        val caret = arg.caret?.let { RectF(it.left + idxW + signW, it.top, it.right + idxW + signW, it.bottom) }
            ?: index?.caret?.let { RectF(it.left, it.top - top * 0.45f, it.right, it.bottom - top * 0.45f) }
        return Box(idxW + signW + arg.w + size * 0.1f, top + gap * 0.6f + (index?.let { it.asc * 0.3f } ?: 0f), arg.desc + gap * 0.3f, caret) { c, x, b ->
            index?.draw(c, x, b - top * 0.45f)
            val sx = x + idxW
            line.strokeWidth = maxOf(1.5f, size * 0.055f)
            val p = Path().apply {
                moveTo(sx + signW * 0.05f, b - size * 0.3f)
                lineTo(sx + signW * 0.25f, b - size * 0.38f)
                lineTo(sx + signW * 0.55f, b + arg.desc)
                lineTo(sx + signW * 0.92f, b - top)
                lineTo(sx + signW + arg.w + size * 0.08f, b - top)
            }
            c.drawPath(p, line)
            arg.draw(c, sx + signW, b)
        }
    }

    private fun integralSign(c: Canvas, x: Float, top: Float, bottom: Float, w: Float, stroke: Float) {
        line.strokeWidth = stroke
        val p = Path().apply {
            moveTo(x + w * 0.95f, top + w * 0.25f)
            cubicTo(x + w * 0.9f, top - w * 0.05f, x + w * 0.55f, top - w * 0.05f, x + w * 0.5f, top + w * 0.35f)
            lineTo(x + w * 0.5f, bottom - w * 0.35f)
            cubicTo(x + w * 0.45f, bottom + w * 0.05f, x + w * 0.1f, bottom + w * 0.05f, x + w * 0.05f, bottom - w * 0.25f)
        }
        c.drawPath(p, line)
    }

    // ---------- results ----------

    fun layoutResult(r: DisplayResult, size: Float): Box = when (r) {
        is DisplayResult.Decimal -> {
            val mant = textBox(r.mantissa.replace("-", "−"), size)
            if (r.exponent == null) mant
            else {
                val ten = textBox("×10", size)
                val e = textBox(r.exponent.toString().replace("-", "−"), size * 0.62f)
                val raised = Box(e.w, size * 1.05f, 0f, null) { c, x, b -> e.draw(c, x, b - size * 0.5f) }
                row(listOf(mant, ten, raised), null, size)
            }
        }
        is DisplayResult.Fraction -> signed(r.negative, fraction(textBox(r.num, size * 0.9f), textBox(r.den, size * 0.9f), size), size)
        is DisplayResult.Mixed -> signed(r.negative, row(listOf(textBox(r.whole, size), fraction(textBox(r.num, size * 0.8f), textBox(r.den, size * 0.8f), size)), null, size), size)
        is DisplayResult.PiForm -> {
            val top = textBox(r.num + "π", if (r.den.isEmpty()) size else size * 0.9f)
            signed(r.negative, if (r.den.isEmpty()) top else fraction(top, textBox(r.den, size * 0.9f), size), size)
        }
        is DisplayResult.Surd -> {
            val inner = if (r.den.isEmpty()) size else size * 0.9f
            val top = row(listOf(textBox(r.coef, inner), radical(textBox(r.rad, inner), null, inner)), null, inner)
            signed(r.negative, if (r.den.isEmpty()) top else fraction(top, textBox(r.den, inner), size), size)
        }
        is DisplayResult.Dms -> textBox((if (r.negative) "−" else "") + r.deg + "°" + r.min + "°" + r.sec + "°", size)
        is DisplayResult.Lines -> {
            val each = r.lines.map { (label, v) -> row(listOf(textBox(label, size * 0.8f), layoutResult(v, size * 0.8f)), null, size * 0.8f) }
            val w = each.maxOf { it.w }
            val gapL = size * 0.15f
            val offs = FloatArray(each.size)                 // baseline of each line, last line on the baseline
            var y = 0f
            for (i in each.indices.reversed()) {
                offs[i] = y
                if (i > 0) y -= each[i].asc + each[i - 1].desc + gapL
            }
            Box(w, -offs[0] + each[0].asc, each.last().desc, null) { c, x, b ->
                for (i in each.indices) each[i].draw(c, x + w - each[i].w, b + offs[i])
            }
        }
    }

    private fun signed(neg: Boolean, b: Box, size: Float): Box = if (!neg) b else row(listOf(textBox("−", size), b), null, size)
}
