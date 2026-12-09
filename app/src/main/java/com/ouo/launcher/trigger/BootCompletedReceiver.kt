package com.ouo.launcher.trigger

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.ouo.launcher.core.TriggerConfig
import com.ouo.launcher.overlay.OverlayHostService

/**
 * Restores [OverlayHostService] on device boot (when enabled) and automatically after
 * the app is updated / reinstalled if the overlay service was active.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val config = TriggerConfig(context)
        val shouldStart = when (action) {
            Intent.ACTION_BOOT_COMPLETED -> config.autoStartOnBoot
            Intent.ACTION_MY_PACKAGE_REPLACED -> config.serviceActive || config.autoStartOnBoot
            else -> false
        }
        if (shouldStart && Settings.canDrawOverlays(context)) {
            runCatching { OverlayHostService.start(context) }
        }
    }
}
