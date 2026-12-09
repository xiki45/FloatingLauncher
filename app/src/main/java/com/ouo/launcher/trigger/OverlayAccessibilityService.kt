package com.ouo.launcher.trigger

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import com.ouo.launcher.overlay.OverlayHostService

/**
 * Optional zero-event AccessibilityService used purely as a reliable trigger
 * to auto-start [OverlayHostService] after app updates, reboots, or process restarts
 * (especially useful with external accessibility managers on OEM ROMs).
 */
class OverlayAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
        if (Settings.canDrawOverlays(this)) {
            runCatching { OverlayHostService.start(this) }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally no-op: this service does not inspect screen content or UI events.
    }

    override fun onInterrupt() {
        // Intentionally no-op.
    }

    override fun onUnbind(intent: Intent?): Boolean {
        isConnected = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        isConnected = false
        super.onDestroy()
    }

    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        fun isEnabledInSettings(context: Context): Boolean {
            if (isConnected) return true
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            if (enabledServices.isBlank()) return false
            val target = ComponentName(context, OverlayAccessibilityService::class.java)
            val fullName = target.flattenToString()
            val shortName = target.flattenToShortString()
            return enabledServices.split(':').any {
                it.equals(fullName, ignoreCase = true) || it.equals(shortName, ignoreCase = true)
            }
        }
    }
}
