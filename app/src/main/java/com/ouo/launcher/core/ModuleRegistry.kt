package com.ouo.launcher.core

import android.content.Context
import com.ouo.launcher.module.clipboard.ClipboardToolModule
import com.ouo.launcher.module.launcher.AppLauncherModule
import com.ouo.launcher.module.quickactions.QuickActionsModule
import com.ouo.launcher.module.snippets.SnippetsModule

/**
 * Central registry for all modules mounted into the floating launcher base.
 * Add new modules here to expose them in the overlay tab bar.
 */
object ModuleRegistry {
    const val MODULE_APP_LAUNCHER = "app_launcher"
    const val MODULE_CLIPBOARD = "clipboard_tool"
    const val MODULE_SNIPPETS = SnippetsModule.MODULE_ID
    const val MODULE_QUICK_ACTIONS = QuickActionsModule.MODULE_ID

    data class ModuleDescriptor(val id: String, val title: String)

    val allDescriptors: List<ModuleDescriptor> = listOf(
        ModuleDescriptor(MODULE_APP_LAUNCHER, "应用启动"),
        ModuleDescriptor(MODULE_CLIPBOARD, "文本处理"),
        ModuleDescriptor(MODULE_SNIPPETS, "常用文本"),
        ModuleDescriptor(MODULE_QUICK_ACTIONS, "快捷方式")
    )

    fun createModuleById(id: String): OverlayModule? = when (id) {
        MODULE_APP_LAUNCHER -> AppLauncherModule()
        MODULE_CLIPBOARD -> ClipboardToolModule()
        MODULE_SNIPPETS -> SnippetsModule()
        MODULE_QUICK_ACTIONS -> QuickActionsModule()
        else -> null
    }

    fun createDefaultModules(): List<OverlayModule> =
        allDescriptors.mapNotNull { createModuleById(it.id) }

    fun createEnabledModules(context: Context): List<OverlayModule> {
        val enabledIds = ModuleConfig(context).getEnabledOrderedIds(allDescriptors.map { it.id })
        val modules = enabledIds.mapNotNull { createModuleById(it) }
        return modules.ifEmpty { createDefaultModules() }
    }
}
