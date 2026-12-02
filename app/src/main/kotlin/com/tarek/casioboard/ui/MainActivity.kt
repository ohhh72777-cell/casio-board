package com.tarek.casioboard.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import com.tarek.casioboard.data.CalcSession
import com.tarek.casioboard.engine.calc.KeyId
import com.tarek.casioboard.engine.calc.KeyPad
import com.tarek.casioboard.engine.calc.KeySpec

/** Full-screen calculator. Landscape (the board): keys in two blocks side by side. Portrait (phone): stacked. */
class MainActivity : Activity() {

    private val calc get() = CalcSession.controller
    private lateinit var display: CalculatorDisplayView
    private val keypads = mutableListOf<KeypadView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CalcSession.ensureLoaded(this)
        buildUi()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        buildUi()                                             // same calculator, new arrangement
    }

    override fun onPause() {
        super.onPause()
        CalcSession.save(this)
    }

    private fun buildUi() {
        keypads.clear()
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR           // keys stay in calculator order on an Arabic system
            setBackgroundColor(Color.parseColor("#1E2329"))
            val p = (resources.displayMetrics.density * 8).toInt()
            setPadding(p, p, p, p)
        }
        display = CalculatorDisplayView(this, calc).apply {
            setOnLongClickListener { copyResult(); true }
            isFocusable = false
            isFocusableInTouchMode = false
        }
        root.addView(display, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, if (landscape) 3f else 2.6f))

        val sci = KeypadView(this, KeyPad.scientificRows, { calc.shift }, ::onKey)
        val num = KeypadView(this, KeyPad.numberRows, { calc.shift }, ::onKey)
        keypads += sci; keypads += num
        if (landscape) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(sci, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.2f))
            row.addView(View(this), LinearLayout.LayoutParams((resources.displayMetrics.density * 12).toInt(), 1))
            row.addView(num, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            root.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 7f))
        } else {
            root.addView(sci, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 4f))
            root.addView(num, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 4.2f))
        }
        setContentView(root)
    }

    private fun onKey(spec: KeySpec) {
        calc.press(spec)
        refresh()
    }

    private fun refresh() {
        display.invalidate()
        keypads.forEach { it.refresh() }
    }

    /** Long press on the screen copies the result (or the expression) as text. */
    private fun copyResult() {
        val text = calc.resultDisplay?.toText() ?: calc.expressionText.takeIf { it.isNotEmpty() } ?: return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("result", text))
        Toast.makeText(this, "اتنسخ: $text", Toast.LENGTH_SHORT).show()
    }

    /**
     * A physical or Bluetooth keyboard works too. Keys are taken here, before any view sees them:
     * otherwise Enter would "click" whichever on-screen key has the focus instead of meaning "=".
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_HOME ||
            KeyEvent.isModifierKey(event.keyCode) || event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) return handleKey(event.keyCode, event) || super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP) return true
        return super.dispatchKeyEvent(event)
    }

    private fun handleKey(keyCode: Int, event: KeyEvent): Boolean {
        val id = when (keyCode) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> KeyId.EQUALS
            KeyEvent.KEYCODE_DEL -> KeyId.DEL
            KeyEvent.KEYCODE_FORWARD_DEL -> KeyId.FWD_DEL
            KeyEvent.KEYCODE_ESCAPE -> KeyId.AC
            KeyEvent.KEYCODE_DPAD_LEFT -> KeyId.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> KeyId.RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> KeyId.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> KeyId.DOWN
            else -> null
        }
        if (id != null) { calc.perform(id); refresh(); return true }
        val ch = event.unicodeChar
        if (ch != 0) { calc.typeKey(ch.toChar()); refresh(); return true }
        return false
    }
}
