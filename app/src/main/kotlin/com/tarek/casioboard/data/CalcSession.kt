package com.tarek.casioboard.data

import android.content.Context
import com.tarek.casioboard.engine.calc.CalculatorController

/**
 * One calculator for the whole app: the full-screen calculator and (from phase 3) the floating one
 * share this same controller, so they share the expression, Ans, memory and history.
 * The state is saved in SharedPreferences and comes back after the app is closed or the board restarts.
 */
object CalcSession {
    private const val PREFS = "calc_state"
    val controller = CalculatorController()
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val map = p.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
        if (map.isNotEmpty()) controller.restoreState(map)
    }

    fun save(context: Context) {
        val e = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        for ((k, v) in controller.saveState()) e.putString(k, v)
        e.apply()
    }
}
