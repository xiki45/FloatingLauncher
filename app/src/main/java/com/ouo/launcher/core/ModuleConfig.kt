package com.ouo.launcher.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists overlay module ordering and enabled states.
 */
class ModuleConfig(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getOrderedModuleIds(allKnownIds: List<String> = DEFAULT_ORDER): List<String> {
        val known = allKnownIds.distinct()
        if (known.isEmpty()) return emptyList()

        val knownSet = known.toSet()
        val stored = readStoredOrder()
        val result = ArrayList<String>(known.size)
        val seen = HashSet<String>(known.size)

        stored.forEach { id ->
            if (id in knownSet && seen.add(id)) {
                result.add(id)
            }
        }
        known.forEach { id ->
            if (seen.add(id)) {
                result.add(id)
            }
        }
        return result
    }

    fun isEnabled(moduleId: String): Boolean {
        return prefs.getBoolean(KEY_ENABLED_PREFIX + moduleId, true)
    }

    fun setEnabled(
        moduleId: String,
        enabled: Boolean,
        allKnownIds: List<String> = DEFAULT_ORDER
    ): Boolean {
        if (!enabled) {
            val remainingEnabled = getOrderedModuleIds(allKnownIds).count { it != moduleId && isEnabled(it) }
            if (remainingEnabled == 0) {
                return false
            }
        }
        prefs.edit().putBoolean(KEY_ENABLED_PREFIX + moduleId, enabled).apply()
        return true
    }

    fun moveUp(moduleId: String, allKnownIds: List<String> = DEFAULT_ORDER): Boolean {
        val list = getOrderedModuleIds(allKnownIds).toMutableList()
        val index = list.indexOf(moduleId)
        if (index <= 0) return false
        val previous = list[index - 1]
        list[index - 1] = list[index]
        list[index] = previous
        saveOrder(list)
        return true
    }

    fun moveDown(moduleId: String, allKnownIds: List<String> = DEFAULT_ORDER): Boolean {
        val list = getOrderedModuleIds(allKnownIds).toMutableList()
        val index = list.indexOf(moduleId)
        if (index < 0 || index >= list.lastIndex) return false
        val next = list[index + 1]
        list[index + 1] = list[index]
        list[index] = next
        saveOrder(list)
        return true
    }

    fun getEnabledOrderedIds(allKnownIds: List<String> = DEFAULT_ORDER): List<String> {
        return getOrderedModuleIds(allKnownIds).filter { isEnabled(it) }
    }

    fun toJsonObject(): JSONObject {
        val ordered = getOrderedModuleIds()
        val orderArray = JSONArray()
        val enabledObj = JSONObject()
        ordered.forEach { id ->
            orderArray.put(id)
            enabledObj.put(id, isEnabled(id))
        }
        return JSONObject().apply {
            put(KEY_ORDER, orderArray)
            put(KEY_ENABLED, enabledObj)
        }
    }

    fun importJsonObject(obj: JSONObject) {
        if (obj.has(KEY_ORDER)) {
            val array = obj.optJSONArray(KEY_ORDER)
            if (array != null) {
                val importedOrder = ArrayList<String>(array.length())
                val seen = HashSet<String>()
                for (i in 0 until array.length()) {
                    val id = array.optString(i, "").trim()
                    if (id.isNotEmpty() && seen.add(id)) {
                        importedOrder.add(id)
                    }
                }
                if (importedOrder.isNotEmpty()) {
                    saveOrder(importedOrder)
                }
            }
        }

        if (obj.has(KEY_ENABLED)) {
            val enabledObj = obj.optJSONObject(KEY_ENABLED)
            if (enabledObj != null) {
                val editor = prefs.edit()
                val keys = enabledObj.keys()
                while (keys.hasNext()) {
                    val id = keys.next()
                    if (id.isNotBlank()) {
                        editor.putBoolean(KEY_ENABLED_PREFIX + id, enabledObj.optBoolean(id, true))
                    }
                }
                editor.apply()
            }
        }

        if (getEnabledOrderedIds().isEmpty()) {
            getOrderedModuleIds().firstOrNull()?.let { fallbackId ->
                prefs.edit().putBoolean(KEY_ENABLED_PREFIX + fallbackId, true).apply()
            }
        }
    }

    private fun readStoredOrder(): List<String> {
        val raw = prefs.getString(KEY_ORDER, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index -> array.optString(index, "") }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    private fun saveOrder(order: List<String>) {
        val array = JSONArray()
        order.forEach { array.put(it) }
        prefs.edit().putString(KEY_ORDER, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "floating_launcher_modules"
        private const val KEY_ORDER = "module_order"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_ENABLED_PREFIX = "enabled_"

        val DEFAULT_ORDER: List<String> = listOf(
            "app_launcher",
            "clipboard_tool",
            "snippets",
            "quick_actions"
        )
    }
}
