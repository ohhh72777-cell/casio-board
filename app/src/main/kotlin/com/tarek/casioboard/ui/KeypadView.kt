package com.tarek.casioboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import com.tarek.casioboard.engine.calc.Key
import com.tarek.casioboard.engine.calc.KeyPad
import com.tarek.casioboard.engine.calc.KeySpec
import com.tarek.casioboard.engine.calc.KeyStyle

/**
 * The keys, arranged like an fx-991ES PLUS: SHIFT/ALPHA and MODE/ON around the round cursor pad,
 * CALC ∫ x⁻¹ log□, three rows of function keys, then the number block. Above every key: its SHIFT
 * function in orange and its ALPHA function in red; functions not available yet are drawn grey.
 */
@SuppressLint("ViewConstructor")
class KeypadView(
    context: Context,
    private val shiftOn: () -> Boolean,
    private val alphaOn: () -> Boolean,
    private val onKey: (KeySpec) -> Unit,
) : LinearLayout(context) {

    companion object {
        val SHIFT_COLOR = Color.parseColor("#E8A33D")
        val ALPHA_COLOR = Color.parseColor("#E8507F")
        val OFF_COLOR = Color.parseColor("#5C5F66")
    }

    private val views = mutableListOf<View>()

    init {
        orientation = VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR

        // top block: two rows on each side of the cursor pad
        val top = LinearLayout(context).apply { orientation = HORIZONTAL }
        top.addView(column(KeyPad.shiftKey, KeyPad.alphaKey, KeyPad.calcKey, KeyPad.integralKey), LayoutParams(0, LayoutParams.MATCH_PARENT, 2f))
        val pad = DPad(context)
        views += pad
        top.addView(pad, LayoutParams(0, LayoutParams.MATCH_PARENT, 2f))
        top.addView(column(KeyPad.modeKey, KeyPad.onKey, KeyPad.recipKey, KeyPad.logBaseKey), LayoutParams(0, LayoutParams.MATCH_PARENT, 2f))
        addView(top, LayoutParams(LayoutParams.MATCH_PARENT, 0, 2.2f))

        for (rowSpecs in KeyPad.functionRows) addView(rowOf(rowSpecs), LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(View(context), LayoutParams(LayoutParams.MATCH_PARENT, 0, 0.15f))
        for (rowSpecs in KeyPad.numberRows) addView(rowOf(rowSpecs), LayoutParams(LayoutParams.MATCH_PARENT, 0, 1.22f))
    }

    private fun column(a: KeySpec, b: KeySpec, c: KeySpec, d: KeySpec) = LinearLayout(context).apply {
        orientation = VERTICAL
        val r1 = LinearLayout(context).apply { orientation = HORIZONTAL }
        r1.addView(button(a), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        r1.addView(button(b), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        val r2 = LinearLayout(context).apply { orientation = HORIZONTAL }
        r2.addView(button(c), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        r2.addView(button(d), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(r1, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(r2, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun rowOf(specs: List<KeySpec>) = LinearLayout(context).apply {
        orientation = HORIZONTAL
        for (s in specs) addView(button(s), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
    }

    private fun button(spec: KeySpec): View = KeyButton(context, spec).also { views += it }

    /** Redraw the keys (labels brighten while SHIFT or ALPHA is on). */
    fun refresh() = views.forEach { it.invalidate() }

    private fun fire(v: View, spec: KeySpec) {
        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        onKey(spec)
    }

    // ---------- one key ----------

    @SuppressLint("ViewConstructor")
    private inner class KeyButton(context: Context, val spec: KeySpec) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
        private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
        private val r = RectF()
        private var down = false

        init {
            isClickable = true
            isFocusable = false
            isFocusableInTouchMode = false
            contentDescription = spec.label
        }

        private fun colors(): Pair<Int, Int> = when (spec.style) {
            KeyStyle.ROUND, KeyStyle.CONTROL -> Color.parseColor("#3B3D42") to Color.WHITE
            KeyStyle.FUNCTION -> Color.parseColor("#2A2B2F") to Color.WHITE
            KeyStyle.DIGIT, KeyStyle.OPERATOR, KeyStyle.EQUALS -> Color.parseColor("#5D6168") to Color.WHITE
            KeyStyle.DELETE -> Color.parseColor("#8DBE3F") to Color.WHITE
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val gx = w * 0.07f
            val labelH = h * 0.30f
            val round = spec.style == KeyStyle.ROUND
            drawLabels(canvas, w, labelH, round)                       // the coloured labels above the key
            val (bgc, fg) = colors()
            fill.color = if (down) darker(bgc) else bgc
            if (round) {
                val cy = labelH + (h - labelH) / 2
                val rad = minOf(w * 0.32f, (h - labelH) * 0.44f)
                canvas.drawCircle(w / 2, cy, rad, fill)
                return
            }
            r.set(gx, labelH, w - gx, h - h * 0.06f)
            val corner = r.height() * 0.28f
            canvas.drawRoundRect(r, corner, corner, fill)
            text.color = fg
            val big = spec.style == KeyStyle.DIGIT || spec.style == KeyStyle.OPERATOR || spec.style == KeyStyle.EQUALS
            text.textSize = minOf(r.height() * (if (big) 0.62f else 0.46f), r.width() / (spec.label.length.coerceAtLeast(2) * 0.55f))
            canvas.drawText(spec.label, w / 2, r.centerY() + text.textSize * 0.36f, text)
        }

        private fun drawLabels(c: Canvas, w: Float, labelH: Float, round: Boolean) {
            val sl = spec.shiftLabel
            val al = spec.alphaLabel
            val base = labelH * 0.82f
            if (round) {
                // SHIFT, ALPHA, MODE (SETUP), ON: the name is printed above the round key
                small.textSize = 100f
                val widest = small.measureText("MODE SETUP")
                small.textSize = minOf(labelH * 0.62f, w / 5.5f, 100f * w * 0.92f / widest)
                when (spec.key) {
                    Key.SHIFT -> { small.color = if (shiftOn()) Color.WHITE else SHIFT_COLOR; c.drawText("SHIFT", w / 2, base, small) }
                    Key.ALPHA -> { small.color = if (alphaOn()) Color.WHITE else ALPHA_COLOR; c.drawText("ALPHA", w / 2, base, small) }
                    Key.MODE -> {
                        small.textAlign = Paint.Align.RIGHT; small.color = Color.WHITE
                        c.drawText("MODE", w / 2 - w * 0.02f, base, small)
                        small.textAlign = Paint.Align.LEFT; small.color = SHIFT_COLOR
                        c.drawText("SETUP", w / 2 + w * 0.02f, base, small)
                        small.textAlign = Paint.Align.CENTER
                    }
                    else -> { small.color = Color.WHITE; c.drawText(spec.label, w / 2, base, small) }
                }
                return
            }
            if (sl == null && al == null) return
            small.textSize = minOf(labelH * 0.62f, w / ((maxOf(sl?.length ?: 0, al?.length ?: 0) + 1).coerceAtLeast(3) * 0.62f))
            fun color(enabled: Boolean, base0: Int, active: Boolean) = when {
                !enabled -> OFF_COLOR
                active -> Color.WHITE
                else -> base0
            }
            if (sl != null && al != null) {
                small.textAlign = Paint.Align.LEFT
                small.color = color(spec.shiftEnabled, SHIFT_COLOR, shiftOn())
                c.drawText(sl, w * 0.06f, base, small)
                small.textAlign = Paint.Align.RIGHT
                small.color = color(spec.alphaEnabled, ALPHA_COLOR, alphaOn())
                c.drawText(al, w * 0.94f, base, small)
                small.textAlign = Paint.Align.CENTER
            } else if (sl != null) {
                small.color = color(spec.shiftEnabled, SHIFT_COLOR, shiftOn())
                c.drawText(sl, w / 2, base, small)
            } else if (al != null) {
                small.color = color(spec.alphaEnabled, ALPHA_COLOR, alphaOn())
                c.drawText(al, w / 2, base, small)
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { down = true; invalidate(); return true }
                MotionEvent.ACTION_MOVE -> {
                    val inside = e.x >= 0 && e.y >= 0 && e.x <= width && e.y <= height
                    if (inside != down) { down = inside; invalidate() }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    val go = down
                    down = false; invalidate()
                    if (go) performClick()
                    return true
                }
                MotionEvent.ACTION_CANCEL -> { down = false; invalidate(); return true }
            }
            return super.onTouchEvent(e)
        }

        override fun performClick(): Boolean {
            super.performClick()
            fire(this, spec)
            return true
        }
    }

    // ---------- the round cursor pad ----------

    @SuppressLint("ViewConstructor")
    private inner class DPad(context: Context) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D8DADF") }
        private var pressed: KeySpec? = null

        init {
            isClickable = true
            isFocusable = false
            isFocusableInTouchMode = false
            contentDescription = "▲▼◀▶"
        }

        private fun cx() = width / 2f
        private fun cy() = height / 2f + height * 0.04f
        private fun rad() = minOf(width, height) * 0.46f

        private fun which(x: Float, y: Float): KeySpec? {
            val dx = x - cx()
            val dy = y - cy()
            if (dx * dx + dy * dy > rad() * rad() * 1.3f) return null
            return if (Math.abs(dx) > Math.abs(dy)) (if (dx > 0) KeyPad.right else KeyPad.left) else (if (dy > 0) KeyPad.down else KeyPad.up)
        }

        override fun onDraw(c: Canvas) {
            val cx = cx(); val cy = cy(); val rad = rad()
            fill.color = Color.parseColor("#2A2B2F")
            c.drawCircle(cx, cy, rad, fill)
            fill.color = Color.parseColor("#3B3D42")
            c.drawCircle(cx, cy, rad * 0.92f, fill)
            val p = pressed
            if (p != null) {
                fill.color = Color.parseColor("#55585F")
                val ang = when (p) { KeyPad.right -> 0f; KeyPad.down -> 90f; KeyPad.left -> 180f; else -> 270f }
                c.drawArc(RectF(cx - rad * 0.92f, cy - rad * 0.92f, cx + rad * 0.92f, cy + rad * 0.92f), ang - 45f, 90f, true, fill)
            }
            fill.color = Color.parseColor("#2A2B2F")
            c.drawCircle(cx, cy, rad * 0.32f, fill)
            val a = rad * 0.16f
            val d = rad * 0.64f
            fun tri(x: Float, y: Float, dirX: Float, dirY: Float) {
                val path = Path()
                path.moveTo(x + dirX * a, y + dirY * a)
                path.lineTo(x - dirX * a * 0.6f + dirY * a, y - dirY * a * 0.6f + dirX * a)
                path.lineTo(x - dirX * a * 0.6f - dirY * a, y - dirY * a * 0.6f - dirX * a)
                path.close()
                c.drawPath(path, arrow)
            }
            tri(cx, cy - d, 0f, -1f); tri(cx, cy + d, 0f, 1f); tri(cx - d, cy, -1f, 0f); tri(cx + d, cy, 1f, 0f)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { pressed = which(e.x, e.y); invalidate(); return pressed != null }
                MotionEvent.ACTION_UP -> {
                    val p = pressed
                    pressed = null; invalidate()
                    if (p != null && which(e.x, e.y) == p) { performClick(); fire(this, p) }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> { pressed = null; invalidate(); return true }
            }
            return true
        }

        override fun performClick(): Boolean = super.performClick()
    }

    private fun darker(c: Int): Int {
        val f = 0.72f
        return Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())
    }
}
