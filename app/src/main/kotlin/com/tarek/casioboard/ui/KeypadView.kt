package com.tarek.casioboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import com.tarek.casioboard.engine.calc.KeySpec
import com.tarek.casioboard.engine.calc.KeyStyle

/** A grid of keys built from the shared KeyPad layout; every key calls [onKey]. */
class KeypadView(
    context: Context,
    rows: List<List<KeySpec>>,
    private val shiftOn: () -> Boolean,
    private val onKey: (KeySpec) -> Unit,
) : LinearLayout(context) {

    private val buttons = mutableListOf<KeyButton>()

    init {
        orientation = VERTICAL
        for (row in rows) {
            val line = LinearLayout(context).apply { orientation = HORIZONTAL }
            for (spec in row) {
                val b = KeyButton(context, spec)
                buttons += b
                line.addView(b, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            }
            addView(line, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    /** Redraw the keys (the orange SHIFT labels light up while SHIFT is on). */
    fun refresh() = buttons.forEach { it.invalidate() }

    private inner class KeyButton(context: Context, val spec: KeySpec) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
        private val shiftText = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
        private val r = RectF()
        private var down = false

        init {
            isClickable = true
            isFocusable = false                 // never takes keyboard focus (Enter must mean "=")
            isFocusableInTouchMode = false
            contentDescription = spec.label
        }

        private fun colors(): Pair<Int, Int> = when (spec.style) {
            KeyStyle.CONTROL -> Color.parseColor("#3A4250") to Color.WHITE
            KeyStyle.FUNCTION -> Color.parseColor("#2B3139") to Color.WHITE
            KeyStyle.DIGIT -> Color.parseColor("#E9ECEF") to Color.parseColor("#1B1F1A")
            KeyStyle.OPERATOR -> Color.parseColor("#C9D2DB") to Color.parseColor("#1B1F1A")
            KeyStyle.DELETE -> Color.parseColor("#D9682B") to Color.WHITE
            KeyStyle.EQUALS -> Color.parseColor("#2F6FD6") to Color.WHITE
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val gap = minOf(w, h) * 0.07f
            val hasShift = spec.shiftLabel != null
            // the key itself sits low in its cell when an orange SHIFT label is above it
            val top = if (hasShift) h * 0.26f else gap
            r.set(gap, top, w - gap, h - gap)
            val (bgc, fg) = colors()
            fill.color = if (down) blend(bgc) else bgc
            canvas.drawRoundRect(r, gap * 1.6f, gap * 1.6f, fill)

            val keyH = r.height()
            text.color = if (spec.label == "SHIFT" && shiftOn()) Color.parseColor("#F0A33A") else fg
            text.textSize = minOf(keyH * 0.46f, r.width() / (spec.label.length.coerceAtLeast(2) * 0.62f))
            canvas.drawText(spec.label, w / 2, r.centerY() + text.textSize * 0.36f, text)

            if (hasShift) {
                shiftText.color = if (shiftOn()) Color.parseColor("#FFB547") else Color.parseColor("#C98A2E")
                shiftText.textSize = minOf(h * 0.18f, w / (spec.shiftLabel!!.length.coerceAtLeast(2) * 0.6f))
                canvas.drawText(spec.shiftLabel!!, w / 2, top - h * 0.05f, shiftText)
            }
        }

        private fun blend(c: Int): Int {
            val f = 0.75f
            return Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())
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
                    val fire = down
                    down = false; invalidate()
                    if (fire) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        performClick()
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> { down = false; invalidate(); return true }
            }
            return super.onTouchEvent(e)
        }

        override fun performClick(): Boolean {
            super.performClick()
            onKey(spec)
            return true
        }
    }
}
