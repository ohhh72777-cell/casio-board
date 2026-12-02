package com.tarek.casioboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.LinearLayout
import com.tarek.casioboard.engine.calc.CalculatorController
import com.tarek.casioboard.engine.calc.KeySpec

/**
 * The whole calculator (screen + keys) as one piece, so the full-screen app and, later, the floating
 * window show exactly the same thing. Proportions follow a real fx-991ES PLUS (about twice as tall as wide).
 */
@SuppressLint("ViewConstructor")
class CalculatorBodyView(context: Context, private val calc: CalculatorController, onKeyPressed: (KeySpec) -> Unit) : LinearLayout(context) {

    companion object {
        /** width ÷ height of the calculator body. */
        const val ASPECT = 0.5f
    }

    val display = CalculatorDisplayView(context, calc)
    val keypad = KeypadView(context, { calc.shift }, { calc.alpha }) { spec ->
        onKeyPressed(spec)
        refresh()
    }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1D1E21") }
    private val rect = RectF()

    init {
        orientation = VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        setWillNotDraw(false)
        addView(display, LayoutParams(LayoutParams.MATCH_PARENT, 0, 2.7f))
        addView(View(context), LayoutParams(LayoutParams.MATCH_PARENT, 0, 0.25f))
        addView(keypad, LayoutParams(LayoutParams.MATCH_PARENT, 0, 10f))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val p = (minOf(w, h) * 0.035f).toInt()
        setPadding(p, p, p, p)
    }

    override fun onDraw(canvas: Canvas) {
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        val r = width * 0.06f
        canvas.drawRoundRect(rect, r, r, body)
    }

    fun refresh() {
        display.invalidate()
        keypad.refresh()
    }
}
