package com.tarek.casioboard.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.tarek.casioboard.R
import com.tarek.casioboard.data.CalcSession
import com.tarek.casioboard.ui.CalculatorBodyView

/**
 * The floating calculator: a small round button that stays on top of every app (the board app, PDF
 * readers…) and opens the same calculator as the app, in a window that can be moved and resized.
 * Runs as a foreground service (with a notification) so Android does not stop it in the middle of a lesson.
 */
class FloatingService : Service() {

    companion object {
        const val ACTION_OPEN = "com.tarek.casioboard.OPEN"
        const val ACTION_STOP = "com.tarek.casioboard.STOP"
        private const val CHANNEL = "floating"
        private const val NOTE_ID = 7

        @Volatile var running = false
            private set

        fun canDraw(ctx: Context) = Settings.canDrawOverlays(ctx)

        fun start(ctx: Context, open: Boolean = false) {
            val i = Intent(ctx, FloatingService::class.java)
            if (open) i.action = ACTION_OPEN
            ctx.startForegroundService(i)
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, FloatingService::class.java))
        }
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: OverlayPrefs
    private val calc get() = CalcSession.controller

    private var bubble: View? = null
    private var bubbleLp: WindowManager.LayoutParams? = null
    private var panel: View? = null
    private var panelLp: WindowManager.LayoutParams? = null
    private var body: CalculatorBodyView? = null
    private var offSeen = 0

    private val density get() = resources.displayMetrics.density
    private val headerH get() = (40 * density).toInt()
    private val isLarge get() = resources.configuration.smallestScreenWidthDp >= 600

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        prefs = OverlayPrefs(this)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        CalcSession.ensureLoaded(this)
        offSeen = calc.offRequests
        startInForeground()
        if (!canDraw(this)) { stopSelf(); return }
        prefs.enabled = true                                   // it comes back after a restart until it is closed
        showBubble()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { prefs.enabled = false; stopSelf(); return START_NOT_STICKY }
            ACTION_OPEN -> if (canDraw(this)) openPanel()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        CalcSession.save(this)
        removeBubble()
        removePanel()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // the screen turned: keep the button on screen, rebuild the window for the new shape
        bubbleLp?.let { lp ->
            val s = screen()
            lp.x = OverlayGeometry.snapX(lp.x, lp.width, s.x)
            lp.y = OverlayGeometry.clampY(lp.y, lp.height, s.y)
            bubble?.let { runCatching { wm.updateViewLayout(it, lp) } }
        }
        if (panel != null) { removePanel(); openPanel() }
    }

    // ---------- notification (required for a foreground service) ----------

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "الآلة الحاسبة العائمة", NotificationManager.IMPORTANCE_LOW))
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getService(this, 1, Intent(this, FloatingService::class.java).setAction(ACTION_OPEN), flags)
        val stop = PendingIntent.getService(this, 2, Intent(this, FloatingService::class.java).setAction(ACTION_STOP), flags)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_calc)
            .setContentTitle("الآلة الحاسبة العائمة شغالة")
            .setContentText("دوس هنا لفتح الآلة")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stat_calc), "إيقاف الزرار العايم", stop).build())
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTE_ID, n)
    }

    // ---------- screen size ----------

    private fun screen(): Point {
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            return Point(b.width(), b.height())
        }
        val p = Point()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealSize(p)
        return p
    }

    private fun overlayParams(w: Int, h: Int, extraFlags: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or extraFlags,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    // ---------- the round button ----------

    private fun showBubble() {
        if (bubble != null) return
        val size = ((if (isLarge) 84 else 60) * density).toInt()
        val s = screen()
        val lp = overlayParams(size, size, 0).apply {
            title = "CasioBubble"
            x = if (prefs.bubbleX >= 0) OverlayGeometry.snapX(prefs.bubbleX, size, s.x) else s.x - size
            y = if (prefs.bubbleY >= 0) OverlayGeometry.clampY(prefs.bubbleY, size, s.y) else (s.y * 0.28f).toInt()
        }
        prefs.bubbleX = lp.x; prefs.bubbleY = lp.y
        val v = BubbleView(this)
        attachBubbleTouch(v, lp)
        runCatching { wm.addView(v, lp) }.onFailure { stopSelf(); return }
        bubble = v; bubbleLp = lp
    }

    private fun removeBubble() {
        bubble?.let { runCatching { wm.removeView(it) } }
        bubble = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachBubbleTouch(v: View, lp: WindowManager.LayoutParams) {
        val slop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var dragging = false
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; dragging = false; v.isPressed = true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!dragging && !OverlayGeometry.isTap(dx, dy, slop)) dragging = true
                    if (dragging) {
                        val s = screen()
                        lp.x = (startX + dx).toInt().coerceIn(0, maxOf(0, s.x - lp.width))
                        lp.y = OverlayGeometry.clampY((startY + dy).toInt(), lp.height, s.y)
                        runCatching { wm.updateViewLayout(v, lp) }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    if (!dragging) openPanel() else snapBubble(v, lp)
                }
                MotionEvent.ACTION_CANCEL -> { v.isPressed = false; if (dragging) snapBubble(v, lp) }
            }
            true
        }
    }

    private fun snapBubble(v: View, lp: WindowManager.LayoutParams) {
        val target = OverlayGeometry.snapX(lp.x, lp.width, screen().x)
        ValueAnimator.ofInt(lp.x, target).apply {
            duration = 160
            addUpdateListener { lp.x = it.animatedValue as Int; if (bubble === v) runCatching { wm.updateViewLayout(v, lp) } }
            start()
        }
        prefs.bubbleX = target; prefs.bubbleY = lp.y
    }

    // ---------- the calculator window ----------

    private fun openPanel() {
        if (panel != null) return
        removeBubble()
        val s = screen()
        val landscape = s.x > s.y
        val saved = prefs.panel(landscape) ?: OverlayGeometry.defaultPanel(s.x, s.y, headerH, CalculatorBodyView.ASPECT)
        val minH = (minOf(s.x, s.y) * 0.4f).toInt()
        var box = OverlayGeometry.clampPanel(saved, s.x, s.y, headerH, CalculatorBodyView.ASPECT, minH)
        val lp = overlayParams(box.w, box.h,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH).apply {
            title = "CasioPanel"
            x = box.x; y = box.y
        }

        val root = OutsideFrame(this) { if (!prefs.pinned) minimize() }
        root.layoutDirection = View.LAYOUT_DIRECTION_LTR
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // header: drag to move; pin, minimise, close
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#2A2B2F"))
        }
        val title = TextView(this).apply {
            text = "⠿  الآلة الحاسبة"
            setTextColor(Color.parseColor("#D8DADF"))
            textSize = 14f
            setPadding((12 * density).toInt(), 0, 0, 0)
        }
        fun headerButton(label: String, onClick: () -> Unit) = TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding((14 * density).toInt(), 0, (14 * density).toInt(), 0)
            setOnClickListener { onClick() }
        }
        val pin = headerButton(if (prefs.pinned) "📌" else "📍") {}
        pin.contentDescription = "تثبيت"
        pin.alpha = if (prefs.pinned) 1f else 0.55f
        pin.setOnClickListener {
            prefs.pinned = !prefs.pinned
            pin.text = if (prefs.pinned) "📌" else "📍"
            pin.alpha = if (prefs.pinned) 1f else 0.55f
        }
        val min = headerButton("—") { minimize() }.apply { contentDescription = "تصغير" }
        val close = headerButton("✕") { prefs.enabled = false; stopSelf() }.apply { contentDescription = "إغلاق" }
        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        header.addView(pin, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
        header.addView(min, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
        header.addView(close, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
        column.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, headerH))

        val b = CalculatorBodyView(this, calc) { spec ->
            calc.press(spec)
            if (calc.offRequests != offSeen) { offSeen = calc.offRequests; minimize() }   // SHIFT AC (OFF)
        }
        body = b
        column.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(column, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // corner handle: drag to make the calculator bigger or smaller (it keeps its shape)
        val grip = GripView(this)
        val gs = (28 * density).toInt()
        root.addView(grip, FrameLayout.LayoutParams(gs, gs, Gravity.BOTTOM or Gravity.START))

        attachMove(header, title, lp, root)
        attachResize(grip, lp, root, minH)

        runCatching { wm.addView(root, lp) }.onFailure { showBubble(); return }
        panel = root; panelLp = lp
        box = OverlayGeometry.Box(lp.x, lp.y, lp.width, lp.height)
        prefs.savePanel(landscape, box)
    }

    private fun removePanel() {
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null; body = null
    }

    private fun minimize() {
        if (panel == null) return
        CalcSession.save(this)
        removePanel()
        showBubble()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachMove(header: View, title: View, lp: WindowManager.LayoutParams, root: View) {
        var dx0 = 0f; var dy0 = 0f; var sx = 0; var sy = 0
        val listener = View.OnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx0 = e.rawX; dy0 = e.rawY; sx = lp.x; sy = lp.y }
                MotionEvent.ACTION_MOVE -> {
                    val s = screen()
                    lp.x = (sx + (e.rawX - dx0)).toInt().coerceIn(0, maxOf(0, s.x - lp.width))
                    lp.y = (sy + (e.rawY - dy0)).toInt().coerceIn(0, maxOf(0, s.y - lp.height))
                    runCatching { wm.updateViewLayout(root, lp) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> savePanel(lp)
            }
            true
        }
        header.setOnTouchListener(listener)
        title.setOnTouchListener(listener)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachResize(grip: View, lp: WindowManager.LayoutParams, root: View, minH: Int) {
        var y0 = 0f; var h0 = 0; var right0 = 0
        grip.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { y0 = e.rawY; h0 = lp.height; right0 = lp.x + lp.width }
                MotionEvent.ACTION_MOVE -> {
                    val s = screen()
                    val want = OverlayGeometry.Box(lp.x, lp.y, lp.width, (h0 + (e.rawY - y0)).toInt())
                    val b = OverlayGeometry.clampPanel(want, s.x, s.y, headerH, CalculatorBodyView.ASPECT, minH)
                    lp.width = b.w; lp.height = b.h
                    lp.x = (right0 - b.w).coerceIn(0, maxOf(0, s.x - b.w))      // grows to the left, the right edge stays
                    lp.y = b.y
                    runCatching { wm.updateViewLayout(root, lp) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> savePanel(lp)
            }
            true
        }
    }

    private fun savePanel(lp: WindowManager.LayoutParams) {
        val s = screen()
        prefs.savePanel(s.x > s.y, OverlayGeometry.Box(lp.x, lp.y, lp.width, lp.height))
    }

    // ---------- small views ----------

    /** Gets the touches that land outside the window (on the board), to fold the window back into the button. */
    @SuppressLint("ViewConstructor")
    private class OutsideFrame(context: Context, private val onOutside: () -> Unit) : FrameLayout(context) {
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) { onOutside(); return true }
            return super.dispatchTouchEvent(ev)
        }
    }

    /** The round floating button with a small calculator drawn on it. */
    private class BubbleView(context: Context) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        init { contentDescription = "الآلة الحاسبة" }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            p.color = Color.parseColor(if (isPressed) "#244F9E" else "#2F6FD6")
            c.drawCircle(w / 2, h / 2, minOf(w, h) / 2 - 2, p)
            p.color = Color.WHITE
            val bw = w * 0.36f; val bh = h * 0.5f
            val left = (w - bw) / 2; val top = (h - bh) / 2
            r.set(left, top, left + bw, top + bh)
            c.drawRoundRect(r, bw * 0.12f, bw * 0.12f, p)
            p.color = Color.parseColor("#2F6FD6")
            r.set(left + bw * 0.14f, top + bh * 0.1f, left + bw * 0.86f, top + bh * 0.32f)
            c.drawRect(r, p)
            val cell = bw * 0.2f
            for (row in 0 until 3) for (col in 0 until 3) {
                val x = left + bw * 0.14f + col * (cell + bw * 0.06f)
                val y = top + bh * 0.42f + row * (cell * 0.75f + bh * 0.04f)
                c.drawRect(x, y, x + cell, y + cell * 0.75f, p)
            }
        }
        override fun setPressed(pressed: Boolean) { super.setPressed(pressed); invalidate() }
    }

    /** The resize corner (diagonal lines). */
    private class GripView(context: Context) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#9AA0A8"); strokeWidth = 3f }
        init { contentDescription = "تكبير وتصغير" }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            for (i in 1..3) c.drawLine(0f, h - h * i / 4f, w * i / 4f, h, p)
        }
    }

    @Suppress("unused")
    private val bold = Typeface.DEFAULT_BOLD
}
