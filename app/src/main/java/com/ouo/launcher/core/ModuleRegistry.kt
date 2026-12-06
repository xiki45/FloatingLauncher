package com.ouo.launcher.core

import com.ouo.launcher.module.clipboard.ClipboardToolModule
import com.ouo.launcher.module.launcher.AppLauncherModule

/**
 * Central registry for all modules mounted into the floating launcher base.
 * Add new modules here to expose them in the overlay tab bar.
 */
object ModuleRegistry {
    const val MODULE_APP_LAUNCHER = "app_launcher"
    const val MODULE_CLIPBOARD = "clipboard_tool"

    fun createDefaultModules(): List<OverlayModule> = listOf(
        AppLauncherModule(),
        ClipboardToolModule()
    )
}
