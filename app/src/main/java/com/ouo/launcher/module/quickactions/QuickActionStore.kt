package com.ouo.launcher.module.quickactions

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class QuickActionType {
    URL_SCHEME,
    WEB_URL,
    INTENT_URI
}

data class QuickAction(
    val id: String,
    val title: String,
    val target: String,
    val type: QuickActionType
)

/**
 * Persists quick actions (URL schemes, web URLs, and Intent URIs) in SharedPreferences using JSON.
 */
class QuickActionStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAll(): List<QuickAction> {
        if (!prefs.contains(KEY_ACTIONS)) {
            val defaults = defaultPresets()
            saveAll(defaults)
            return defaults
        }
        val raw = prefs.getString(KEY_ACTIONS, null) ?: return emptyList()
        return runCatching {
            fromJsonArray(JSONArray(raw))
        }.getOrDefault(emptyList())
    }

    fun add(title: String, target: String, type: QuickActionType): QuickAction {
        val action = QuickAction(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            target = target.trim(),
            type = type
        )
        val updated = loadAll() + action
        saveAll(updated)
        return action
    }

    fun update(action: QuickAction): Boolean {
        val current = loadAll()
        val index = current.indexOfFirst { it.id == action.id }
        if (index == -1) return false
        val updated = current.toMutableList().apply {
            set(
                index,
                action.copy(
                    title = action.title.trim(),
                    target = action.target.trim()
                )
            )
        }
        saveAll(updated)
        return true
    }

    fun delete(id: String): Boolean {
        val current = loadAll()
        val updated = current.filterNot { it.id == id }
        if (updated.size == current.size) return false
        saveAll(updated)
        return true
    }

    fun replaceAll(actions: List<QuickAction>) {
        val sanitized = actions.mapNotNull { action ->
            val cleanTitle = action.title.trim()
            val cleanTarget = action.target.trim()
            if (cleanTitle.isEmpty() || cleanTarget.isEmpty()) {
                null
            } else {
                action.copy(
                    id = action.id.trim().ifEmpty { UUID.randomUUID().toString() },
                    title = cleanTitle,
                    target = cleanTarget
                )
            }
        }
        saveAll(sanitized)
    }

    fun resetDefaults(): List<QuickAction> {
        val defaults = defaultPresets()
        saveAll(defaults)
        return defaults
    }

    fun toJsonArray(): JSONArray {
        return serializeActions(loadAll())
    }

    fun fromJsonArray(array: JSONArray): List<QuickAction> {
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val target = obj.optString("target").trim()
                if (title.isEmpty() || target.isEmpty()) continue
                val id = obj.optString("id").trim().ifEmpty { UUID.randomUUID().toString() }
                val typeRaw = obj.optString("type").trim()
                val type = QuickActionType.entries.firstOrNull {
                    it.name.equals(typeRaw, ignoreCase = true)
                } ?: QuickActionType.URL_SCHEME
                add(
                    QuickAction(
                        id = id,
                        title = title,
                        target = target,
                        type = type
                    )
                )
            }
        }
    }

    fun importJsonArray(array: JSONArray): List<QuickAction> {
        val imported = fromJsonArray(array)
        replaceAll(imported)
        return imported
    }

    private fun saveAll(actions: List<QuickAction>) {
        prefs.edit().putString(KEY_ACTIONS, serializeActions(actions).toString()).apply()
    }

    private fun serializeActions(actions: List<QuickAction>): JSONArray {
        val array = JSONArray()
        actions.forEach { action ->
            array.put(
                JSONObject().apply {
                    put("id", action.id)
                    put("title", action.title)
                    put("target", action.target)
                    put("type", action.type.name)
                }
            )
        }
        return array
    }

    private fun defaultPresets(): List<QuickAction> = listOf(
        QuickAction(
            id = UUID.randomUUID().toString(),
            title = "微信扫一扫",
            target = "intent:#Intent;component=com.tencent.mm/.ui.LauncherUI;B.LauncherUI.From.Scaner.Shortcut=true;end",
            type = QuickActionType.INTENT_URI
        ),
        QuickAction(
            id = UUID.randomUUID().toString(),
            title = "支付宝扫一扫",
            target = "alipays://platformapi/startapp?saId=10000007",
            type = QuickActionType.URL_SCHEME
        ),
        QuickAction(
            id = UUID.randomUUID().toString(),
            title = "支付宝付款码",
            target = "alipays://platformapi/startapp?appId=20000056",
            type = QuickActionType.URL_SCHEME
        ),
        QuickAction(
            id = UUID.randomUUID().toString(),
            title = "支付宝乘车码",
            target = "alipays://platformapi/startapp?appId=200011235",
            type = QuickActionType.URL_SCHEME
        ),
        QuickAction(
            id = UUID.randomUUID().toString(),
            title = "系统设置",
            target = "intent:#Intent;action=android.settings.SETTINGS;end",
            type = QuickActionType.INTENT_URI
        ),
        QuickAction(
            id = UUID.randomUUID().toString(),
            title = "GitHub",
            target = "https://github.com",
            type = QuickActionType.WEB_URL
        )
    )

    companion object {
        private const val PREFS_NAME = "floating_launcher_quick_actions"
        private const val KEY_ACTIONS = "quick_actions_json"
    }
}
