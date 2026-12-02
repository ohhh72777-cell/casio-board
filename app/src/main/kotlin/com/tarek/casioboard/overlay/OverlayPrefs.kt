package com.tarek.casioboard.overlay

import android.content.Context
import android.content.SharedPreferences

/** Remembers whether the floating calculator is on, where the button and window are, and the pin. */
class OverlayPrefs(context: Context) {
    private val p: SharedPreferences = context.applicationContext.getSharedPreferences("overlay", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = p.getBoolean("enabled", false)
        set(v) = p.edit().putBoolean("enabled", v).apply()

    /** When pinned, touching the board outside the window does not shrink it back to the button. */
    var pinned: Boolean
        get() = p.getBoolean("pinned", false)
        set(v) = p.edit().putBoolean("pinned", v).apply()

    var bubbleX: Int
        get() = p.getInt("bubbleX", -1)
        set(v) = p.edit().putInt("bubbleX", v).apply()
    var bubbleY: Int
        get() = p.getInt("bubbleY", -1)
        set(v) = p.edit().putInt("bubbleY", v).apply()

    /** Window place and size per orientation (the board is usually landscape, the phone portrait). */
    fun panel(landscape: Boolean): OverlayGeometry.Box? {
        val k = if (landscape) "L" else "P"
        val w = p.getInt("panelW$k", -1)
        if (w <= 0) return null
        return OverlayGeometry.Box(p.getInt("panelX$k", 0), p.getInt("panelY$k", 0), w, p.getInt("panelH$k", 0))
    }

    fun savePanel(landscape: Boolean, b: OverlayGeometry.Box) {
        val k = if (landscape) "L" else "P"
        p.edit().putInt("panelX$k", b.x).putInt("panelY$k", b.y).putInt("panelW$k", b.w).putInt("panelH$k", b.h).apply()
    }
}
