package com.tarek.casioboard.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import com.tarek.casioboard.engine.calc.CalculatorController
import com.tarek.casioboard.engine.format.DisplayResult

/**
 * The calculator screen: status line (SHIFT, hyp, M, angle), the expression with its cursor,
 * and the result drawn as real math — stacked fractions, a radical sign over roots, ×10ⁿ.
 */
class CalculatorDisplayView(context: Context, private val calc: CalculatorController) : View(context) {

    private val bg = Color.parseColor("#DDE5D8")
    private val ink = Color.parseColor("#1B1F1A")
    private val dim = Color.parseColor("#5E6B5A")
    private val errorInk = Color.parseColor("#B3261E")

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
    private val statusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dim; typeface = Typeface.DEFAULT_BOLD }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg }
    private val rect = RectF()

    private var exprSize = 40f
    private var resultSize = 64f
    private var statusSize = 22f
    private var scrollX0 = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        statusSize = (h * 0.11f).coerceIn(14f, 40f)
        exprSize = (h * 0.20f).coerceAtMost(w * 0.06f).coerceAtLeast(20f)
        resultSize = (h * 0.30f).coerceAtMost(w * 0.09f).coerceAtLeast(28f)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = h * 0.06f
        rect.set(pad / 2, pad / 2, w - pad / 2, h - pad / 2)
        canvas.drawRoundRect(rect, pad, pad, bgPaint)

        drawStatus(canvas, pad * 1.2f, pad + statusSize)
        drawExpression(canvas, pad * 1.2f, w - pad * 1.2f, pad + statusSize * 1.4f + exprSize)

        val err = calc.error
        if (err != null) {
            textPaint.color = errorInk
            textPaint.textSize = resultSize * 0.8f
            val label = err.kind.label
            canvas.drawText(label, w - pad * 1.5f - textPaint.measureText(label), h * 0.72f, textPaint)
            statusPaint.textSize = statusSize
            val hint = "[AC] مسح    [◀][▶] رجوع للتعديل"
            canvas.drawText(hint, w - pad * 1.5f - statusPaint.measureText(hint), h - pad * 1.4f, statusPaint)
            textPaint.color = ink
            return
        }
        calc.resultDisplay?.let { drawResult(canvas, it, w - pad * 1.5f, h - pad * 1.3f) }
    }

    private fun drawStatus(canvas: Canvas, x: Float, y: Float) {
        statusPaint.textSize = statusSize
        val parts = buildList {
            if (calc.shift) add("SHIFT")
            if (calc.hyp) add(if (calc.hypInv) "hyp⁻¹" else "hyp")
            if (calc.memory.signum != 0) add("M")
            add(calc.angle.short)
            if (calc.result != null && calc.canToggle) add(if (calc.showDecimal) "≈" else "S⇔D")
        }
        var cx = x
        for (p in parts) {
            statusPaint.color = if (p == "SHIFT") Color.parseColor("#C46A00") else dim
            canvas.drawText(p, cx, y, statusPaint)
            cx += statusPaint.measureText(p) + statusSize
        }
        statusPaint.color = dim
    }

    /** The expression, left to right, scrolled so the cursor stays visible. */
    private fun drawExpression(canvas: Canvas, left: Float, right: Float, baseline: Float) {
        textPaint.textSize = exprSize
        textPaint.color = ink
        val els = calc.elements
        val xs = FloatArray(els.size + 1)
        for (i in els.indices) xs[i + 1] = xs[i] + textPaint.measureText(els[i])
        val avail = right - left
        val cursorX = xs[calc.cursor.coerceIn(0, els.size)]
        if (cursorX - scrollX0 > avail) scrollX0 = cursorX - avail
        if (cursorX - scrollX0 < 0) scrollX0 = cursorX
        if (xs.last() <= avail) scrollX0 = 0f
        canvas.save()
        canvas.clipRect(left, baseline - exprSize * 1.2f, right, baseline + exprSize * 0.4f)
        val x0 = left - scrollX0
        for (i in els.indices) canvas.drawText(els[i], x0 + xs[i], baseline, textPaint)
        if (calc.editing) {
            linePaint.strokeWidth = (exprSize * 0.07f).coerceAtLeast(2f)
            val cx = x0 + cursorX
            canvas.drawLine(cx, baseline - exprSize * 0.95f, cx, baseline + exprSize * 0.2f, linePaint)
        }
        canvas.restore()
    }

    // ---------- results as real math ----------

    private fun drawResult(canvas: Canvas, r: DisplayResult, right: Float, baseline: Float) {
        textPaint.textSize = resultSize
        textPaint.color = ink
        when (r) {
            is DisplayResult.Decimal -> drawDecimal(canvas, r, right, baseline)
            is DisplayResult.Fraction -> {
                val small = resultSize * 0.72f
                val fw = fractionWidth(r.num, r.den, small)
                val x = right - fw
                drawFraction(canvas, r.num, r.den, x, baseline - resultSize * 0.32f, small)
                if (r.negative) drawMinus(canvas, x, baseline)
            }
            is DisplayResult.Surd -> {
                val small = if (r.den.isEmpty()) resultSize else resultSize * 0.72f
                val topW = surdWidth(r.coef, r.rad, small)
                if (r.den.isEmpty()) {
                    val x = right - topW
                    drawSurd(canvas, r.coef, r.rad, x, baseline, small)
                    if (r.negative) drawMinus(canvas, x, baseline)
                } else {
                    textPaint.textSize = small
                    val denW = textPaint.measureText(r.den)
                    val fw = maxOf(topW, denW) + small * 0.3f
                    val x = right - fw
                    val mid = baseline - resultSize * 0.32f
                    drawSurd(canvas, r.coef, r.rad, x + (fw - topW) / 2, mid - small * 0.25f, small)
                    linePaint.strokeWidth = (small * 0.06f).coerceAtLeast(2f)
                    canvas.drawLine(x, mid, x + fw, mid, linePaint)
                    textPaint.textSize = small
                    canvas.drawText(r.den, x + (fw - denW) / 2, mid + small * 0.95f, textPaint)
                    if (r.negative) drawMinus(canvas, x, baseline)
                }
            }
        }
    }

    private fun drawMinus(canvas: Canvas, xRight: Float, baseline: Float) {
        textPaint.textSize = resultSize
        val m = "−"
        canvas.drawText(m, xRight - textPaint.measureText(m) - resultSize * 0.1f, baseline - resultSize * 0.02f, textPaint)
    }

    private fun drawDecimal(canvas: Canvas, r: DisplayResult.Decimal, right: Float, baseline: Float) {
        val mant = r.mantissa.replace("-", "−")
        if (r.exponent == null) {
            canvas.drawText(mant, right - textPaint.measureText(mant), baseline, textPaint)
            return
        }
        val exp = r.exponent.toString().replace("-", "−")
        val supSize = resultSize * 0.55f
        val main = "$mant×10"
        textPaint.textSize = supSize
        val ew = textPaint.measureText(exp)
        textPaint.textSize = resultSize
        val mw = textPaint.measureText(main)
        val x = right - mw - ew
        canvas.drawText(main, x, baseline, textPaint)
        textPaint.textSize = supSize
        canvas.drawText(exp, x + mw, baseline - resultSize * 0.45f, textPaint)
        textPaint.textSize = resultSize
    }

    private fun fractionWidth(num: String, den: String, size: Float): Float {
        textPaint.textSize = size
        return maxOf(textPaint.measureText(num), textPaint.measureText(den)) + size * 0.3f
    }

    private fun drawFraction(canvas: Canvas, num: String, den: String, x: Float, mid: Float, size: Float) {
        textPaint.textSize = size
        val nw = textPaint.measureText(num)
        val dw = textPaint.measureText(den)
        val fw = maxOf(nw, dw) + size * 0.3f
        canvas.drawText(num, x + (fw - nw) / 2, mid - size * 0.2f, textPaint)
        linePaint.strokeWidth = (size * 0.06f).coerceAtLeast(2f)
        canvas.drawLine(x, mid, x + fw, mid, linePaint)
        canvas.drawText(den, x + (fw - dw) / 2, mid + size * 0.95f, textPaint)
    }

    private fun surdWidth(coef: String, rad: String, size: Float): Float {
        textPaint.textSize = size
        return textPaint.measureText(coef) + size * 0.55f + textPaint.measureText(rad) + size * 0.1f
    }

    /** coef √rad, with the radical sign drawn as a line over the number. */
    private fun drawSurd(canvas: Canvas, coef: String, rad: String, x: Float, baseline: Float, size: Float) {
        textPaint.textSize = size
        var cx = x
        if (coef.isNotEmpty()) { canvas.drawText(coef, cx, baseline, textPaint); cx += textPaint.measureText(coef) }
        val rw = textPaint.measureText(rad)
        val top = baseline - size * 0.82f
        val bottom = baseline + size * 0.08f
        val signW = size * 0.5f
        linePaint.strokeWidth = (size * 0.06f).coerceAtLeast(2f)
        val p = Path().apply {
            moveTo(cx + signW * 0.05f, baseline - size * 0.32f)
            lineTo(cx + signW * 0.25f, baseline - size * 0.40f)
            lineTo(cx + signW * 0.55f, bottom)
            lineTo(cx + signW * 0.95f, top)
            lineTo(cx + signW + rw + size * 0.08f, top)
        }
        canvas.drawPath(p, linePaint)
        canvas.drawText(rad, cx + signW + size * 0.04f, baseline, textPaint)
    }
}
