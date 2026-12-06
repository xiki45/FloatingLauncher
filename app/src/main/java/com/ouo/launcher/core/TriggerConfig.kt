package com.ouo.launcher.core

import android.content.Context

enum class TriggerEdge {
    RIGHT, LEFT
}

class TriggerConfig(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var edge: TriggerEdge
        get() = if (prefs.getString(KEY_EDGE, TriggerEdge.RIGHT.name) == TriggerEdge.LEFT.name) {
            TriggerEdge.LEFT
        } else {
            TriggerEdge.RIGHT
        }
        set(value) {
            prefs.edit().putString(KEY_EDGE, value.name).apply()
        }

    /** Vertical position ratio [0.15f, 0.85f] of screen height. */
    var verticalRatio: Float
        get() = prefs.getFloat(KEY_VERTICAL_RATIO, 0.52f).coerceIn(0.15f, 0.85f)
        set(value) {
            prefs.edit().putFloat(KEY_VERTICAL_RATIO, value.coerceIn(0.15f, 0.85f)).apply()
        }

    companion object {
        private const val PREFS_NAME = "floating_launcher_trigger"
        private const val KEY_EDGE = "edge"
        private const val KEY_VERTICAL_RATIO = "vertical_ratio"
    }
}
