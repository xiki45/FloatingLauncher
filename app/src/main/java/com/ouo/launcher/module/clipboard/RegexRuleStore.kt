package com.ouo.launcher.module.clipboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class CustomRegexRule(
    val id: String,
    val title: String,
    val pattern: String,
    val replacement: String,
    val isExtract: Boolean,
    val ignoreCase: Boolean,
    val multiline: Boolean,
    val dotAll: Boolean
)

/**
 * Persists user-created regex processing rules in SharedPreferences (JSON).
 */
class RegexRuleStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAll(): List<CustomRegexRule> {
        val raw = prefs.getString(KEY_RULES, null) ?: return emptyList()
        return runCatching {
            parseJsonArray(JSONArray(raw))
        }.getOrDefault(emptyList())
    }

    fun toJsonArray(): JSONArray = serializeRules(loadAll())

    fun importJsonArray(array: JSONArray) {
        saveAll(parseJsonArray(array))
    }

    fun add(
        title: String,
        pattern: String,
        replacement: String,
        isExtract: Boolean,
        ignoreCase: Boolean,
        multiline: Boolean,
        dotAll: Boolean
    ): CustomRegexRule {
        val rule = CustomRegexRule(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            pattern = pattern,
            replacement = replacement,
            isExtract = isExtract,
            ignoreCase = ignoreCase,
            multiline = multiline,
            dotAll = dotAll
        )
        val updated = loadAll() + rule
        saveAll(updated)
        return rule
    }

    fun delete(ruleId: String): Boolean {
        val current = loadAll()
        val updated = current.filterNot { it.id == ruleId }
        if (updated.size == current.size) return false
        saveAll(updated)
        return true
    }

    private fun parseJsonArray(array: JSONArray): List<CustomRegexRule> {
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val pattern = obj.optString("pattern")
                if (title.isEmpty() || pattern.isEmpty()) continue
                add(
                    CustomRegexRule(
                        id = obj.optString("id").ifEmpty { UUID.randomUUID().toString() },
                        title = title,
                        pattern = pattern,
                        replacement = obj.optString("replacement", ""),
                        isExtract = obj.optBoolean("isExtract", false),
                        ignoreCase = obj.optBoolean("ignoreCase", false),
                        multiline = obj.optBoolean("multiline", false),
                        dotAll = obj.optBoolean("dotAll", false)
                    )
                )
            }
        }
    }

    private fun serializeRules(rules: List<CustomRegexRule>): JSONArray {
        val array = JSONArray()
        rules.forEach { rule ->
            array.put(
                JSONObject().apply {
                    put("id", rule.id)
                    put("title", rule.title)
                    put("pattern", rule.pattern)
                    put("replacement", rule.replacement)
                    put("isExtract", rule.isExtract)
                    put("ignoreCase", rule.ignoreCase)
                    put("multiline", rule.multiline)
                    put("dotAll", rule.dotAll)
                }
            )
        }
        return array
    }

    private fun saveAll(rules: List<CustomRegexRule>) {
        prefs.edit().putString(KEY_RULES, serializeRules(rules).toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "floating_launcher_regex_rules"
        private const val KEY_RULES = "custom_rules_json"
    }
}
