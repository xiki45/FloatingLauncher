package com.ouo.launcher.core

import android.content.Context
import org.json.JSONObject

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
        get() = prefs.getFloat(KEY_VERTICAL_RATIO, DEFAULT_VERTICAL_RATIO).coerceIn(0.15f, 0.85f)
        set(value) {
            prefs.edit().putFloat(KEY_VERTICAL_RATIO, value.coerceIn(0.15f, 0.85f)).apply()
        }

    /** Idle trigger handle opacity [0.20f, 1.0f]. */
    var alpha: Float
        get() = prefs.getFloat(KEY_ALPHA, DEFAULT_ALPHA).coerceIn(MIN_ALPHA, MAX_ALPHA)
        set(value) {
            prefs.edit().putFloat(KEY_ALPHA, value.coerceIn(MIN_ALPHA, MAX_ALPHA)).apply()
        }

    /** Trigger handle height in dp [64, 180]. */
    var heightDp: Int
        get() = prefs.getInt(KEY_HEIGHT_DP, DEFAULT_HEIGHT_DP).coerceIn(MIN_HEIGHT_DP, MAX_HEIGHT_DP)
        set(value) {
            prefs.edit().putInt(KEY_HEIGHT_DP, value.coerceIn(MIN_HEIGHT_DP, MAX_HEIGHT_DP)).apply()
        }

    /** Trigger handle visual bar width in dp [5, 16]. */
    var barWidthDp: Int
        get() = prefs.getInt(KEY_BAR_WIDTH_DP, DEFAULT_BAR_WIDTH_DP).coerceIn(MIN_BAR_WIDTH_DP, MAX_BAR_WIDTH_DP)
        set(value) {
            prefs.edit().putInt(KEY_BAR_WIDTH_DP, value.coerceIn(MIN_BAR_WIDTH_DP, MAX_BAR_WIDTH_DP)).apply()
        }

    /** Whether to automatically hide the trigger handle in landscape orientation. */
    var hideInLandscape: Boolean
        get() = prefs.getBoolean(KEY_HIDE_IN_LANDSCAPE, DEFAULT_HIDE_IN_LANDSCAPE)
        set(value) {
            prefs.edit().putBoolean(KEY_HIDE_IN_LANDSCAPE, value).apply()
        }

    /** Whether to automatically start the overlay service after device boot. */
    var autoStartOnBoot: Boolean
        get() = prefs.getBoolean(KEY_AUTO_START_ON_BOOT, DEFAULT_AUTO_START_ON_BOOT)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_START_ON_BOOT, value).apply()
        }

    /** Tracks whether the user last left the overlay service running (used to auto-restore after app updates). */
    var serviceActive: Boolean
        get() = prefs.getBoolean(KEY_SERVICE_ACTIVE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SERVICE_ACTIVE, value).apply()
        }

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put(KEY_EDGE, edge.name)
        put(KEY_VERTICAL_RATIO, verticalRatio.toDouble())
        put(KEY_ALPHA, alpha.toDouble())
        put(KEY_HEIGHT_DP, heightDp)
        put(KEY_BAR_WIDTH_DP, barWidthDp)
        put(KEY_HIDE_IN_LANDSCAPE, hideInLandscape)
        put(KEY_AUTO_START_ON_BOOT, autoStartOnBoot)
    }

    fun importJsonObject(obj: JSONObject) {
        if (obj.has(KEY_EDGE)) {
            val rawEdge = obj.optString(KEY_EDGE, "")
            TriggerEdge.entries.firstOrNull { it.name == rawEdge }?.let { edge = it }
        }
        if (obj.has(KEY_VERTICAL_RATIO)) {
            val ratio = obj.optDouble(KEY_VERTICAL_RATIO, Double.NaN)
            if (!ratio.isNaN()) verticalRatio = ratio.toFloat()
        }
        if (obj.has(KEY_ALPHA)) {
            val importedAlpha = obj.optDouble(KEY_ALPHA, Double.NaN)
            if (!importedAlpha.isNaN()) alpha = importedAlpha.toFloat()
        }
        if (obj.has(KEY_HEIGHT_DP)) {
            heightDp = obj.optInt(KEY_HEIGHT_DP, heightDp)
        }
        if (obj.has(KEY_BAR_WIDTH_DP)) {
            barWidthDp = obj.optInt(KEY_BAR_WIDTH_DP, barWidthDp)
        }
        if (obj.has(KEY_HIDE_IN_LANDSCAPE)) {
            hideInLandscape = obj.optBoolean(KEY_HIDE_IN_LANDSCAPE, hideInLandscape)
        }
        if (obj.has(KEY_AUTO_START_ON_BOOT)) {
            autoStartOnBoot = obj.optBoolean(KEY_AUTO_START_ON_BOOT, autoStartOnBoot)
        }
    }

    companion object {
        private const val PREFS_NAME = "floating_launcher_trigger"
        private const val KEY_EDGE = "edge"
        private const val KEY_VERTICAL_RATIO = "vertical_ratio"
        private const val KEY_ALPHA = "alpha"
        private const val KEY_HEIGHT_DP = "height_dp"
        private const val KEY_BAR_WIDTH_DP = "bar_width_dp"
        private const val KEY_HIDE_IN_LANDSCAPE = "hide_in_landscape"
        private const val KEY_AUTO_START_ON_BOOT = "auto_start_on_boot"
        private const val KEY_SERVICE_ACTIVE = "service_active"

        const val DEFAULT_VERTICAL_RATIO = 0.52f
        const val MIN_ALPHA = 0.20f
        const val MAX_ALPHA = 1.0f
        const val DEFAULT_ALPHA = 0.78f
        const val MIN_HEIGHT_DP = 64
        const val MAX_HEIGHT_DP = 180
        const val DEFAULT_HEIGHT_DP = 108
        const val MIN_BAR_WIDTH_DP = 5
        const val MAX_BAR_WIDTH_DP = 16
        const val DEFAULT_BAR_WIDTH_DP = 8
        const val DEFAULT_HIDE_IN_LANDSCAPE = true
        const val DEFAULT_AUTO_START_ON_BOOT = false
    }
}
