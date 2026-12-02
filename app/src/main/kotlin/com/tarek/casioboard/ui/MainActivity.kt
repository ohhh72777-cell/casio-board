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
import android.widget.FrameLayout
import android.widget.Toast
import com.tarek.casioboard.data.CalcSession
import com.tarek.casioboard.engine.calc.Action
import com.tarek.casioboard.engine.calc.KeySpec

/**
 * The calculator on its own screen. On a wide screen (the board) it takes about 72% of the usable
 * height, so it never reaches the system bar at the bottom; on a phone held upright it fills the width.
 */
class MainActivity : Activity() {

    private val calc get() = CalcSession.controller
    private lateinit var body: CalculatorBodyView
    private var offSeen = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CalcSession.ensureLoaded(this)
        offSeen = calc.offRequests
        buildUi()
        pressTestKeys(intent)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        pressTestKeys(intent)
    }

    /**
     * Test copies only (never the signed release): the emulator test passes key names such as
     * "FRAC,D1,DOWN,D3" to press real keys, then takes a screenshot of the result.
     */
    private fun pressTestKeys(i: android.content.Intent?) {
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        val keys = i?.getStringExtra("keys") ?: return
        calc.press(com.tarek.casioboard.engine.calc.Key.ON)
        for (name in keys.split(',').map { it.trim() }.filter { it.isNotEmpty() }) {
            val k = com.tarek.casioboard.engine.calc.Key.values().firstOrNull { it.name == name } ?: continue
            calc.press(k)
        }
        if (::body.isInitialized) body.refresh()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        buildUi()                                             // same calculator, new size
    }

    override fun onResume() {
        super.onResume()
        if (::body.isInitialized) body.refresh()
    }

    override fun onPause() {
        super.onPause()
        CalcSession.save(this)
    }

    private fun buildUi() {
        val frame = SizingFrame(this)
        frame.setBackgroundColor(Color.parseColor("#121316"))
        @Suppress("DEPRECATION")
        frame.setOnApplyWindowInsetsListener { v, insets ->
            // keep clear of the status bar and the navigation bar at the bottom of the board
            v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            insets
        }
        body = CalculatorBodyView(this, calc, ::onKey)
        body.display.setOnLongClickListener { copyResult(); true }
        frame.addView(body)
        setContentView(frame)
        frame.requestApplyInsets()
    }

    private fun onKey(spec: KeySpec) {
        calc.press(spec)
        afterKey()
    }

    private fun afterKey() {
        body.refresh()
        if (calc.offRequests != offSeen) {                    // SHIFT AC (OFF): put the calculator away
            offSeen = calc.offRequests
            CalcSession.save(this)
            moveTaskToBack(true)
        }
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
        val a = when (keyCode) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> Action.EQUALS
            KeyEvent.KEYCODE_DEL -> Action.DEL
            KeyEvent.KEYCODE_ESCAPE -> Action.AC
            KeyEvent.KEYCODE_DPAD_LEFT -> Action.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> Action.RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> Action.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> Action.DOWN
            else -> null
        }
        if (keyCode == KeyEvent.KEYCODE_FORWARD_DEL) { calc.editor.deleteForward(); afterKey(); return true }
        if (a != null) { calc.perform(a); afterKey(); return true }
        val ch = event.unicodeChar
        if (ch != 0) { calc.typeKey(ch.toChar()); afterKey(); return true }
        return false
    }

    /** Gives the calculator its size: ~72% of the height on a wide screen, the full width on a tall one. */
    private class SizingFrame(context: Context) : FrameLayout(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val h = MeasureSpec.getSize(heightMeasureSpec)
            setMeasuredDimension(w, h)
            val aw = (w - paddingLeft - paddingRight).coerceAtLeast(1)
            val ah = (h - paddingTop - paddingBottom).coerceAtLeast(1)
            var bh: Int
            var bw: Int
            if (aw > ah) {
                bh = (ah * 0.72f).toInt()
                bw = (bh * CalculatorBodyView.ASPECT).toInt()
            } else {
                bw = (aw * 0.98f).toInt()
                bh = (bw / CalculatorBodyView.ASPECT).toInt()
                if (bh > ah) { bh = ah; bw = (bh * CalculatorBodyView.ASPECT).toInt() }
            }
            for (i in 0 until childCount) {
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(bw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(bh, MeasureSpec.EXACTLY))
            }
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            val aw = width - paddingLeft - paddingRight
            val ah = height - paddingTop - paddingBottom
            for (i in 0 until childCount) {
                val c = getChildAt(i)
                val x = paddingLeft + (aw - c.measuredWidth) / 2
                val y = paddingTop + (ah - c.measuredHeight) / 2
                c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
            }
        }
    }

    @Suppress("unused")
    private fun View.hide() { visibility = View.GONE }
}
