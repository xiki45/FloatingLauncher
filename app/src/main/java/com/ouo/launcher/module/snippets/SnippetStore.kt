package com.ouo.launcher.module.snippets

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class SnippetCategory(
    val id: String,
    val name: String
)

data class SnippetItem(
    val id: String,
    val title: String,
    val content: String,
    val categoryId: String,
    val pinned: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

data class ClipboardHistoryItem(
    val id: String,
    val content: String,
    val pinned: Boolean = false,
    val capturedAt: Long = System.currentTimeMillis()
)

/**
 * Persists snippet categories, snippet templates, and recent clipboard history
 * in SharedPreferences using JSON.
 */
class SnippetStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun loadCategories(): List<SnippetCategory> {
        ensureSeeded()
        return loadRawCategories()
    }

    @Synchronized
    fun addCategory(name: String): SnippetCategory? {
        ensureSeeded()
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return null
        val current = loadRawCategories()
        if (current.any { it.name.trim() == cleanName }) return null
        val category = SnippetCategory(
            id = UUID.randomUUID().toString(),
            name = cleanName
        )
        saveCategories(current + category)
        return category
    }

    @Synchronized
    fun renameCategory(id: String, newName: String): Boolean {
        ensureSeeded()
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return false
        val current = loadRawCategories()
        val index = current.indexOfFirst { it.id == id }
        if (index == -1) return false
        if (current.any { it.id != id && it.name.trim() == cleanName }) return false
        val updated = current.toMutableList().apply {
            set(index, current[index].copy(name = cleanName))
        }
        saveCategories(updated)
        return true
    }

    @Synchronized
    fun deleteCategory(id: String): Boolean {
        ensureSeeded()
        val currentCategories = loadRawCategories()
        val updatedCategories = currentCategories.filterNot { it.id == id }
        if (updatedCategories.size == currentCategories.size) return false
        saveCategories(updatedCategories)

        val currentSnippets = loadRawSnippets()
        var snippetsChanged = false
        val updatedSnippets = currentSnippets.map { snippet ->
            if (snippet.categoryId == id) {
                snippetsChanged = true
                snippet.copy(categoryId = "")
            } else {
                snippet
            }
        }
        if (snippetsChanged) {
            saveSnippets(updatedSnippets)
        }
        return true
    }

    @Synchronized
    fun loadSnippets(categoryId: String? = null): List<SnippetItem> {
        ensureSeeded()
        val all = loadRawSnippets()
        val filtered = if (categoryId == null) {
            all
        } else {
            all.filter { it.categoryId == categoryId }
        }
        return filtered.sortedWith(
            compareByDescending<SnippetItem> { it.pinned }
                .thenByDescending { it.updatedAt }
        )
    }

    @Synchronized
    fun addSnippet(title: String, content: String, categoryId: String): SnippetItem {
        ensureSeeded()
        val item = SnippetItem(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            content = content,
            categoryId = categoryId.trim(),
            pinned = false,
            updatedAt = System.currentTimeMillis()
        )
        val updated = loadRawSnippets() + item
        saveSnippets(updated)
        return item
    }

    @Synchronized
    fun updateSnippet(id: String, title: String, content: String, categoryId: String): Boolean {
        ensureSeeded()
        val current = loadRawSnippets()
        val index = current.indexOfFirst { it.id == id }
        if (index == -1) return false
        val existing = current[index]
        val updated = current.toMutableList().apply {
            set(
                index,
                existing.copy(
                    title = title.trim(),
                    content = content,
                    categoryId = categoryId.trim(),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        saveSnippets(updated)
        return true
    }

    @Synchronized
    fun toggleSnippetPin(id: String): Boolean {
        ensureSeeded()
        val current = loadRawSnippets()
        val index = current.indexOfFirst { it.id == id }
        if (index == -1) return false
        val existing = current[index]
        val updated = current.toMutableList().apply {
            set(index, existing.copy(pinned = !existing.pinned))
        }
        saveSnippets(updated)
        return true
    }

    @Synchronized
    fun deleteSnippet(id: String): Boolean {
        ensureSeeded()
        val current = loadRawSnippets()
        val updated = current.filterNot { it.id == id }
        if (updated.size == current.size) return false
        saveSnippets(updated)
        return true
    }

    @Synchronized
    fun loadHistory(): List<ClipboardHistoryItem> {
        return loadRawHistory().sortedWith(
            compareByDescending<ClipboardHistoryItem> { it.pinned }
                .thenByDescending { it.capturedAt }
        )
    }

    @Synchronized
    fun recordClipboard(text: String): Boolean {
        if (text.isBlank()) return false
        val current = loadRawHistory()
        val now = System.currentTimeMillis()
        val existingIndex = current.indexOfFirst { it.content == text }
        if (existingIndex != -1) {
            val existing = current[existingIndex]
            val maxCapturedAt = current.maxOfOrNull { it.capturedAt } ?: 0L
            val isAlreadyNewest = existing.capturedAt == maxCapturedAt &&
                current.count { it.capturedAt == maxCapturedAt } == 1
            if (isAlreadyNewest) {
                return false
            }
            val updated = current.toMutableList().apply {
                set(existingIndex, existing.copy(capturedAt = now))
            }
            saveHistory(updated)
            return true
        }

        val newItem = ClipboardHistoryItem(
            id = UUID.randomUUID().toString(),
            content = text,
            pinned = false,
            capturedAt = now
        )
        val updated = (current + newItem).toMutableList()
        while (updated.size > MAX_HISTORY_SIZE) {
            val victim = updated.filter { !it.pinned }.minByOrNull { it.capturedAt }
                ?: updated.minByOrNull { it.capturedAt }
                ?: break
            updated.remove(victim)
        }
        saveHistory(updated)
        return true
    }

    @Synchronized
    fun toggleHistoryPin(id: String): Boolean {
        val current = loadRawHistory()
        val index = current.indexOfFirst { it.id == id }
        if (index == -1) return false
        val existing = current[index]
        val updated = current.toMutableList().apply {
            set(index, existing.copy(pinned = !existing.pinned))
        }
        saveHistory(updated)
        return true
    }

    @Synchronized
    fun deleteHistory(id: String): Boolean {
        val current = loadRawHistory()
        val updated = current.filterNot { it.id == id }
        if (updated.size == current.size) return false
        saveHistory(updated)
        return true
    }

    @Synchronized
    fun clearUnpinnedHistory(): Int {
        val current = loadRawHistory()
        val kept = current.filter { it.pinned }
        val removedCount = current.size - kept.size
        if (removedCount > 0) {
            saveHistory(kept)
        }
        return removedCount
    }

    @Synchronized
    fun toJsonObject(): JSONObject {
        ensureSeeded()
        return JSONObject().apply {
            put(KEY_JSON_CATEGORIES, serializeCategories(loadRawCategories()))
            put(KEY_JSON_SNIPPETS, serializeSnippets(loadSnippets()))
        }
    }

    @Synchronized
    fun importJsonObject(obj: JSONObject) {
        val importedCategories = obj.optJSONArray(KEY_JSON_CATEGORIES)?.let { parseCategories(it) }
        val importedSnippets = obj.optJSONArray(KEY_JSON_SNIPPETS)?.let { parseSnippets(it) }

        val editor = prefs.edit().putBoolean(KEY_SEEDED, true)
        if (importedCategories != null) {
            editor.putString(KEY_CATEGORIES, serializeCategories(importedCategories).toString())
        }
        if (importedSnippets != null) {
            val validCategoryIds = importedCategories?.mapTo(HashSet()) { it.id }
            val normalizedSnippets = if (validCategoryIds != null) {
                importedSnippets.map { item ->
                    if (item.categoryId.isNotEmpty() && item.categoryId !in validCategoryIds) {
                        item.copy(categoryId = "")
                    } else {
                        item
                    }
                }
            } else {
                importedSnippets
            }
            editor.putString(KEY_SNIPPETS, serializeSnippets(normalizedSnippets).toString())
        }
        editor.apply()
    }

    private fun ensureSeeded() {
        if (prefs.getBoolean(KEY_SEEDED, false)) return
        val categories = defaultCategories()
        val snippets = defaultSnippets()
        prefs.edit()
            .putString(KEY_CATEGORIES, serializeCategories(categories).toString())
            .putString(KEY_SNIPPETS, serializeSnippets(snippets).toString())
            .putBoolean(KEY_SEEDED, true)
            .apply()
    }

    private fun loadRawCategories(): List<SnippetCategory> {
        val raw = prefs.getString(KEY_CATEGORIES, null) ?: return emptyList()
        return runCatching {
            parseCategories(JSONArray(raw))
        }.getOrDefault(emptyList())
    }

    private fun loadRawSnippets(): List<SnippetItem> {
        val raw = prefs.getString(KEY_SNIPPETS, null) ?: return emptyList()
        return runCatching {
            parseSnippets(JSONArray(raw))
        }.getOrDefault(emptyList())
    }

    private fun loadRawHistory(): List<ClipboardHistoryItem> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            parseHistory(JSONArray(raw))
        }.getOrDefault(emptyList())
    }

    private fun saveCategories(categories: List<SnippetCategory>) {
        prefs.edit().putString(KEY_CATEGORIES, serializeCategories(categories).toString()).apply()
    }

    private fun saveSnippets(snippets: List<SnippetItem>) {
        prefs.edit().putString(KEY_SNIPPETS, serializeSnippets(snippets).toString()).apply()
    }

    private fun saveHistory(history: List<ClipboardHistoryItem>) {
        prefs.edit().putString(KEY_HISTORY, serializeHistory(history).toString()).apply()
    }

    private fun parseCategories(array: JSONArray): List<SnippetCategory> {
        val seenIds = HashSet<String>()
        val seenNames = HashSet<String>()
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isEmpty() || !seenNames.add(name)) continue
                val id = obj.optString("id").trim().ifEmpty { UUID.randomUUID().toString() }
                if (!seenIds.add(id)) continue
                add(SnippetCategory(id = id, name = name))
            }
        }
    }

    private fun parseSnippets(array: JSONArray): List<SnippetItem> {
        val seenIds = HashSet<String>()
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val content = obj.optString("content")
                if (title.isEmpty() || content.isBlank()) continue
                val id = obj.optString("id").trim().ifEmpty { UUID.randomUUID().toString() }
                if (!seenIds.add(id)) continue
                add(
                    SnippetItem(
                        id = id,
                        title = title,
                        content = content,
                        categoryId = obj.optString("categoryId").trim(),
                        pinned = obj.optBoolean("pinned", false),
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun parseHistory(array: JSONArray): List<ClipboardHistoryItem> {
        val seenIds = HashSet<String>()
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val content = obj.optString("content")
                if (content.isBlank()) continue
                val id = obj.optString("id").trim().ifEmpty { UUID.randomUUID().toString() }
                if (!seenIds.add(id)) continue
                add(
                    ClipboardHistoryItem(
                        id = id,
                        content = content,
                        pinned = obj.optBoolean("pinned", false),
                        capturedAt = obj.optLong("capturedAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun serializeCategories(categories: List<SnippetCategory>): JSONArray {
        return JSONArray().apply {
            categories.forEach { cat ->
                put(
                    JSONObject().apply {
                        put("id", cat.id)
                        put("name", cat.name)
                    }
                )
            }
        }
    }

    private fun serializeSnippets(snippets: List<SnippetItem>): JSONArray {
        return JSONArray().apply {
            snippets.forEach { item ->
                put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("title", item.title)
                        put("content", item.content)
                        put("categoryId", item.categoryId)
                        put("pinned", item.pinned)
                        put("updatedAt", item.updatedAt)
                    }
                )
            }
        }
    }

    private fun serializeHistory(history: List<ClipboardHistoryItem>): JSONArray {
        return JSONArray().apply {
            history.forEach { item ->
                put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("content", item.content)
                        put("pinned", item.pinned)
                        put("capturedAt", item.capturedAt)
                    }
                )
            }
        }
    }

    private fun defaultCategories(): List<SnippetCategory> = listOf(
        SnippetCategory(id = CAT_ADDRESS, name = "地址"),
        SnippetCategory(id = CAT_EMAIL, name = "邮箱"),
        SnippetCategory(id = CAT_REPLY, name = "常用回复"),
        SnippetCategory(id = CAT_PROMPT, name = "Prompt")
    )

    private fun defaultSnippets(): List<SnippetItem> {
        val baseTime = System.currentTimeMillis()
        return listOf(
            SnippetItem(
                id = UUID.randomUUID().toString(),
                title = "示例收货地址",
                content = "张三，13800138000，北京市海淀区中关村大街1号（示例）",
                categoryId = CAT_ADDRESS,
                pinned = false,
                updatedAt = baseTime
            ),
            SnippetItem(
                id = UUID.randomUUID().toString(),
                title = "常用个人邮箱",
                content = "name@example.com",
                categoryId = CAT_EMAIL,
                pinned = false,
                updatedAt = baseTime - 1_000L
            ),
            SnippetItem(
                id = UUID.randomUUID().toString(),
                title = "收到确认回复",
                content = "好的，已收到，我马上处理，有进展第一时间同步您。",
                categoryId = CAT_REPLY,
                pinned = false,
                updatedAt = baseTime - 2_000L
            ),
            SnippetItem(
                id = UUID.randomUUID().toString(),
                title = "总结提炼 Prompt",
                content = "请帮我提炼以下内容的核心要点，分条列出结论、关键数据与待办事项：",
                categoryId = CAT_PROMPT,
                pinned = false,
                updatedAt = baseTime - 3_000L
            )
        )
    }

    companion object {
        private const val PREFS_NAME = "floating_launcher_snippets"
        private const val KEY_CATEGORIES = "categories_json"
        private const val KEY_SNIPPETS = "snippets_json"
        private const val KEY_HISTORY = "history_json"
        private const val KEY_SEEDED = "seeded"

        private const val KEY_JSON_CATEGORIES = "categories"
        private const val KEY_JSON_SNIPPETS = "snippets"

        private const val MAX_HISTORY_SIZE = 25

        const val CAT_ADDRESS = "cat_address"
        const val CAT_EMAIL = "cat_email"
        const val CAT_REPLY = "cat_reply"
        const val CAT_PROMPT = "cat_prompt"
    }
}
