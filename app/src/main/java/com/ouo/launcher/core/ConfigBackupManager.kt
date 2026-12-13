package com.ouo.launcher.core

import android.content.Context
import com.ouo.launcher.module.clipboard.RegexRuleStore
import com.ouo.launcher.module.clipboard.TextPipelineStore
import com.ouo.launcher.module.launcher.AppLauncherPrefs
import com.ouo.launcher.module.quickactions.QuickActionStore
import com.ouo.launcher.module.snippets.SnippetStore
import org.json.JSONObject

/**
 * Exports and imports all launcher configuration and module data as JSON.
 */
object ConfigBackupManager {

    const val BACKUP_VERSION = 1

    private const val KEY_VERSION = "version"
    private const val KEY_TRIGGER_CONFIG = "triggerConfig"
    private const val KEY_MODULE_CONFIG = "moduleConfig"
    private const val KEY_REGEX_RULES = "regexRules"
    private const val KEY_TEXT_PIPELINES = "textPipelines"
    private const val KEY_APP_LAUNCHER = "appLauncher"
    private const val KEY_QUICK_ACTIONS = "quickActions"
    private const val KEY_SNIPPETS = "snippets"

    fun exportToJson(context: Context): String {
        val root = JSONObject().apply {
            put(KEY_VERSION, BACKUP_VERSION)
            put(KEY_TRIGGER_CONFIG, TriggerConfig(context).toJsonObject())
            put(KEY_MODULE_CONFIG, ModuleConfig(context).toJsonObject())
            put(KEY_REGEX_RULES, RegexRuleStore(context).toJsonArray())
            put(KEY_TEXT_PIPELINES, TextPipelineStore(context).toJsonArray())
            put(KEY_APP_LAUNCHER, AppLauncherPrefs(context).toJsonObject())
            put(KEY_QUICK_ACTIONS, QuickActionStore(context).toJsonArray())
            put(KEY_SNIPPETS, SnippetStore(context).toJsonObject())
        }
        return root.toString(2)
    }

    fun importFromJson(context: Context, rawJson: String): Result<String> {
        return runCatching {
            val root = JSONObject(rawJson)
            val importedSections = mutableListOf<String>()

            root.optJSONObject(KEY_TRIGGER_CONFIG)?.let { section ->
                TriggerConfig(context).importJsonObject(section)
                importedSections.add("触发器")
            }
            root.optJSONObject(KEY_MODULE_CONFIG)?.let { section ->
                ModuleConfig(context).importJsonObject(section)
                importedSections.add("模块管理")
            }
            root.optJSONArray(KEY_REGEX_RULES)?.let { section ->
                RegexRuleStore(context).importJsonArray(section)
                importedSections.add("正则规则")
            }
            root.optJSONArray(KEY_TEXT_PIPELINES)?.let { section ->
                TextPipelineStore(context).importJsonArray(section)
                importedSections.add("处理流程")
            }
            root.optJSONObject(KEY_APP_LAUNCHER)?.let { section ->
                AppLauncherPrefs(context).importJsonObject(section)
                importedSections.add("应用启动器")
            }
            root.optJSONArray(KEY_QUICK_ACTIONS)?.let { section ->
                QuickActionStore(context).importJsonArray(section)
                importedSections.add("快捷方式")
            }
            root.optJSONObject(KEY_SNIPPETS)?.let { section ->
                SnippetStore(context).importJsonObject(section)
                importedSections.add("常用短语")
            }

            if (importedSections.isEmpty()) {
                error("未找到可识别的配置段")
            }
            "已恢复配置（${importedSections.joinToString("、")}）"
        }
    }
}
