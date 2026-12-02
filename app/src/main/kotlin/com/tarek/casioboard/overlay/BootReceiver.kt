package com.tarek.casioboard.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Brings the floating button back after the board restarts or the app is updated, if it was on. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ok = intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (!ok) return
        if (OverlayPrefs(context).enabled && FloatingService.canDraw(context)) {
            runCatching { FloatingService.start(context) }
        }
    }
}
