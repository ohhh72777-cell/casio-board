package com.tarek.casioboard.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.TextView
import com.tarek.casioboard.overlay.FloatingService
import com.tarek.casioboard.overlay.OverlayPrefs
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pressTestKeys(intent)
    }

    /**
     * Test copies only (never the signed release): the emulator test passes key names such as
     * "FRAC,D1,DOWN,D3" to press real keys, then takes a screenshot of the result.
     */
    private fun pressTestKeys(i: android.content.Intent?) {
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        when (i?.getStringExtra("float")) {
            "start" -> { OverlayPrefs(this).enabled = true; FloatingService.start(this); moveTaskToBack(true); return }
            "open" -> { FloatingService.start(this, open = true); moveTaskToBack(true); return }
        }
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
        val prefs = OverlayPrefs(this)
        if (waitingForPermission) {
            waitingForPermission = false
            if (FloatingService.canDraw(this)) startFloating()
            else Toast.makeText(this, "الإذن ما اتفعّلش، فالزرار العايم مش هيظهر.", Toast.LENGTH_LONG).show()
        } else if (prefs.enabled && !FloatingService.running && FloatingService.canDraw(this)) {
            FloatingService.start(this)                       // it was on before: bring it back
        }
        updateFloatButton()
        floatButton?.postDelayed({ updateFloatButton() }, 400)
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
        floatButton = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.WHITE)
            val p = (10 * resources.displayMetrics.density).toInt()
            setPadding(p * 2, p, p * 2, p)
            background = GradientDrawable().apply { setColor(Color.parseColor("#2F6FD6")); cornerRadius = p * 3f }
            setOnClickListener { toggleFloating() }
        }
        frame.addView(floatButton)
        updateFloatButton()
        setContentView(frame)
        frame.requestApplyInsets()
    }

    // ---------- floating calculator ----------

    private var floatButton: TextView? = null
    private var waitingForPermission = false

    private fun updateFloatButton() {
        floatButton?.text = if (FloatingService.running) "◉ الآلة العايمة شغالة — إيقاف" else "◎ تشغيل الآلة العايمة فوق السبورة"
    }

    private fun toggleFloating() {
        val prefs = OverlayPrefs(this)
        if (FloatingService.running) {
            prefs.enabled = false
            FloatingService.stop(this)
            floatButton?.postDelayed({ updateFloatButton() }, 300)
            return
        }
        if (!FloatingService.canDraw(this)) { askOverlayPermission(); return }
        startFloating()
    }

    private fun startFloating() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 5)   // optional: the button works without it
        }
        OverlayPrefs(this).enabled = true
        CalcSession.save(this)
        FloatingService.start(this)
        floatButton?.postDelayed({ updateFloatButton() }, 300)
        Toast.makeText(this, "الزرار العايم اشتغل. افتح السبورة ودوس على الدايرة الزرقا.", Toast.LENGTH_LONG).show()
        moveTaskToBack(true)                                  // back to the board: the button is now on top of it
    }

    private fun askOverlayPermission() {
        AlertDialog.Builder(this)
            .setTitle("إذن الظهور فوق التطبيقات")
            .setMessage("عشان الآلة تظهر فوق السبورة، Android محتاج إذن «الظهور فوق التطبيقات الأخرى».\n\nفي الشاشة الجاية فعّل الإذن لـ «آلة كاسيو للسبورة»، وارجع للتطبيق.")
            .setPositiveButton("افتح الإعدادات") { _, _ ->
                waitingForPermission = true
                val specific = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                val general = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                val opened = runCatching { startActivity(specific) }.isSuccess || runCatching { startActivity(general) }.isSuccess
                if (!opened) {
                    waitingForPermission = false
                    AlertDialog.Builder(this)
                        .setTitle("الشاشة مش متاحة")
                        .setMessage("الجهاز ده مش بيفتح شاشة إذن «الظهور فوق التطبيقات». غالبًا الشركة المصنّعة قافلاها. جرّب من: الإعدادات ← التطبيقات ← آلة كاسيو للسبورة ← الظهور فوق التطبيقات.")
                        .setPositiveButton("تمام", null)
                        .show()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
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
            var ah = (h - paddingTop - paddingBottom).coerceAtLeast(1)
            for (i in 1 until childCount) {
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(aw, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(ah, MeasureSpec.AT_MOST))
            }
            val buttonH = if (childCount > 1) getChildAt(1).measuredHeight + (12 * resources.displayMetrics.density).toInt() else 0
            // on a tall screen the calculator sits below the button; on a wide one there is room above it
            topGap = if (aw > ah) 0 else buttonH
            ah = (ah - topGap).coerceAtLeast(1)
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
            if (childCount > 0) getChildAt(0).measure(MeasureSpec.makeMeasureSpec(bw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(bh, MeasureSpec.EXACTLY))
        }

        private var topGap = 0

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            val aw = width - paddingLeft - paddingRight
            val ah = height - paddingTop - paddingBottom
            if (childCount > 0) {
                val c = getChildAt(0)
                val x = paddingLeft + (aw - c.measuredWidth) / 2
                val y = paddingTop + topGap + (ah - topGap - c.measuredHeight).coerceAtLeast(0) / 2
                c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
            }
            val m = (8 * resources.displayMetrics.density).toInt()
            for (i in 1 until childCount) {
                val c = getChildAt(i)
                val x = paddingLeft + (aw - c.measuredWidth) / 2
                val y = paddingTop + m / 2
                c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
            }
        }
    }

    @Suppress("unused")
    private fun View.hide() { visibility = View.GONE }
}
