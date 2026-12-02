package com.tarek.casioboard.overlay

/** Pure positioning rules for the floating button and window (no Android code, unit-tested). */
object OverlayGeometry {

    data class Box(val x: Int, val y: Int, val w: Int, val h: Int)

    /** A press that moved less than [slop] pixels is a tap, not a drag. */
    fun isTap(dx: Float, dy: Float, slop: Float) = dx * dx + dy * dy < slop * slop

    /** The button sticks to the nearer side of the screen when released. */
    fun snapX(x: Int, size: Int, screenW: Int): Int = if (x + size / 2 < screenW / 2) 0 else maxOf(0, screenW - size)

    fun clampY(y: Int, size: Int, screenH: Int): Int = y.coerceIn(0, maxOf(0, screenH - size))

    /** The calculator window (header + calculator body of width/height = [aspect]) for a given body height. */
    fun sizeForBodyHeight(bodyH: Int, header: Int, aspect: Float) = Pair((bodyH * aspect).toInt(), bodyH + header)

    /** Keeps the window fully on screen, between [minH] and the screen height, keeping the calculator's shape. */
    fun clampPanel(b: Box, screenW: Int, screenH: Int, header: Int, aspect: Float, minH: Int): Box {
        var h = b.h.coerceIn(minOf(minH, screenH), screenH)
        var w = ((h - header) * aspect).toInt()
        if (w > screenW) { w = screenW; h = (w / aspect).toInt() + header }
        return Box(b.x.coerceIn(0, maxOf(0, screenW - w)), b.y.coerceIn(0, maxOf(0, screenH - h)), w, h)
    }

    /**
     * First size and place of the window. Wide screens (the board): about 72% of the height,
     * centred vertically near the right edge, so the bottom system bar stays free and most of the
     * board stays visible. Tall screens (phone): almost the full width.
     */
    fun defaultPanel(screenW: Int, screenH: Int, header: Int, aspect: Float): Box {
        val landscape = screenW > screenH
        return if (landscape) {
            val h = (screenH * 0.72f).toInt()
            val w = ((h - header) * aspect).toInt()
            Box(screenW - w - screenW / 30, (screenH - h) / 2, w, h)
        } else {
            var w = (screenW * 0.92f).toInt()
            var h = (w / aspect).toInt() + header
            if (h > screenH * 0.85f) { h = (screenH * 0.85f).toInt(); w = ((h - header) * aspect).toInt() }
            Box((screenW - w) / 2, (screenH - h) / 2, w, h)
        }
    }
}
