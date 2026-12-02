package com.tarek.casioboard.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayGeometryTest {
    private val aspect = 0.5f
    private val header = 60

    @Test fun tapOrDrag() {
        assertTrue(OverlayGeometry.isTap(3f, 4f, 10f))
        assertFalse(OverlayGeometry.isTap(8f, 8f, 10f))
    }

    @Test fun buttonSnapsToTheNearerSide() {
        assertEquals(0, OverlayGeometry.snapX(100, 80, 1920))
        assertEquals(1840, OverlayGeometry.snapX(1500, 80, 1920))
        assertEquals(0, OverlayGeometry.clampY(-50, 80, 1080))
        assertEquals(1000, OverlayGeometry.clampY(5000, 80, 1080))
    }

    @Test fun boardWindowIsAbout72PercentHigh() {
        // the 75" board: 3840 × 2160
        val b = OverlayGeometry.defaultPanel(3840, 2160, header, aspect)
        assertEquals((2160 * 0.72f).toInt(), b.h)
        assertEquals(((b.h - header) * aspect).toInt(), b.w)
        assertTrue("clear of the bottom bar", b.y + b.h <= 2160 * 0.9)
        assertTrue("on screen", b.x >= 0 && b.x + b.w <= 3840)
    }

    @Test fun phoneWindowFitsTheWidth() {
        // S25 Ultra upright: 1440 × 3120
        val b = OverlayGeometry.defaultPanel(1440, 3120, header, aspect)
        assertTrue(b.w <= 1440 && b.h <= 3120 * 0.85 + 1)
        assertTrue(b.x >= 0 && b.y >= 0)
    }

    @Test fun windowStaysOnScreenAndKeepsItsShape() {
        val b = OverlayGeometry.clampPanel(OverlayGeometry.Box(3000, 1900, 900, 1800), 1920, 1080, header, aspect, 400)
        assertEquals(1080, b.h)
        assertEquals(((1080 - header) * aspect).toInt(), b.w)
        assertTrue(b.x + b.w <= 1920 && b.y + b.h <= 1080)
        val small = OverlayGeometry.clampPanel(OverlayGeometry.Box(10, 10, 10, 10), 1920, 1080, header, aspect, 400)
        assertEquals(400, small.h)
    }
}
