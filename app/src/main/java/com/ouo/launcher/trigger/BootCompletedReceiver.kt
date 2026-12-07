package com.ouo.launcher.trigger

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.ouo.launcher.core.TriggerConfig
import com.ouo.launcher.overlay.OverlayHostService

/**
 * Starts [OverlayHostService] on boot when boot auto-start is enabled and overlay permission is granted.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        if (TriggerConfig(context).autoStartOnBoot && Settings.canDrawOverlays(context)) {
            runCatching { OverlayHostService.start(context) }
        }
    }
}
