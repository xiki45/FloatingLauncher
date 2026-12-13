package com.ouo.launcher.module.clipboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class PipelineStepType(val label: String) {
    REGEX_EXTRACT("正则提取"),
    REGEX_REPLACE("正则替换"),
    BASE64_ENCODE("Base64 编码"),
    BASE64_DECODE("Base64 解码"),
    URL_ENCODE("URL 编码"),
    URL_DECODE("URL 解码"),
    EXPAND_URL("展开短链"),
    HTTP_GET("HTTP GET"),
    HTTP_POST("HTTP POST")
}

data class PipelineStep(
    val id: String = UUID.randomUUID().toString(),
    val type: PipelineStepType,
    val pattern: String = "",
    val replacement: String = "",
    val ignoreCase: Boolean = false,
    val multiline: Boolean = false,
    val dotAll: Boolean = false,
    val urlSafe: Boolean = false,
    val urlTemplate: String = "",
    val bodyTemplate: String = "",
    val headers: String = "",
    val contentType: String = "application/json; charset=utf-8"
)

data class TextPipeline(
    val id: String,
    val title: String,
    val steps: List<PipelineStep>,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Persists multi-step text processing pipelines in SharedPreferences (JSON),
 * seeding default pipelines on first run.
 */
class TextPipelineStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun loadAll(): List<TextPipeline> {
        if (!prefs.getBoolean(KEY_SEEDED, false)) {
            return resetDefaults()
        }
        val raw = prefs.getString(KEY_PIPELINES, null) ?: return emptyList()
        return runCatching {
            parseJsonArray(JSONArray(raw))
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun add(title: String, steps: List<PipelineStep>): TextPipeline {
        val pipeline = TextPipeline(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            steps = steps.toList(),
            updatedAt = System.currentTimeMillis()
        )
        val updated = loadAll() + pipeline
        saveAll(updated)
        return pipeline
    }

    @Synchronized
    fun update(id: String, title: String, steps: List<PipelineStep>): Boolean {
        val current = loadAll()
        var found = false
        val updated = current.map { existing ->
            if (existing.id == id) {
                found = true
                existing.copy(
                    title = title.trim(),
                    steps = steps.toList(),
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                existing
            }
        }
        if (!found) return false
        saveAll(updated)
        return true
    }

    @Synchronized
    fun delete(id: String): Boolean {
        val current = loadAll()
        val updated = current.filterNot { it.id == id }
        if (updated.size == current.size) return false
        saveAll(updated)
        return true
    }

    @Synchronized
    fun resetDefaults(): List<TextPipeline> {
        val defaults = createDefaultPipelines()
        saveAll(defaults)
        return defaults
    }

    @Synchronized
    fun toJsonArray(): JSONArray = serializePipelines(loadAll())

    @Synchronized
    fun importJsonArray(array: JSONArray) {
        saveAll(parseJsonArray(array))
    }

    private fun saveAll(pipelines: List<TextPipeline>) {
        prefs.edit()
            .putString(KEY_PIPELINES, serializePipelines(pipelines).toString())
            .putBoolean(KEY_SEEDED, true)
            .apply()
    }

    private fun parseJsonArray(array: JSONArray): List<TextPipeline> {
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                if (title.isEmpty()) continue
                val stepsArray = obj.optJSONArray("steps") ?: JSONArray()
                val steps = parseSteps(stepsArray)
                add(
                    TextPipeline(
                        id = obj.optString("id").ifEmpty { UUID.randomUUID().toString() },
                        title = title,
                        steps = steps,
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun parseSteps(array: JSONArray): List<PipelineStep> {
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val typeName = obj.optString("type")
                val type = PipelineStepType.entries.firstOrNull { it.name == typeName } ?: continue
                add(
                    PipelineStep(
                        id = obj.optString("id").ifEmpty { UUID.randomUUID().toString() },
                        type = type,
                        pattern = obj.optString("pattern", ""),
                        replacement = obj.optString("replacement", ""),
                        ignoreCase = obj.optBoolean("ignoreCase", false),
                        multiline = obj.optBoolean("multiline", false),
                        dotAll = obj.optBoolean("dotAll", false),
                        urlSafe = obj.optBoolean("urlSafe", false),
                        urlTemplate = obj.optString("urlTemplate", ""),
                        bodyTemplate = obj.optString("bodyTemplate", ""),
                        headers = obj.optString("headers", ""),
                        contentType = obj.optString("contentType", "application/json; charset=utf-8")
                    )
                )
            }
        }
    }

    private fun serializePipelines(pipelines: List<TextPipeline>): JSONArray {
        val array = JSONArray()
        pipelines.forEach { pipeline ->
            array.put(
                JSONObject().apply {
                    put("id", pipeline.id)
                    put("title", pipeline.title)
                    put("updatedAt", pipeline.updatedAt)
                    put("steps", serializeSteps(pipeline.steps))
                }
            )
        }
        return array
    }

    private fun serializeSteps(steps: List<PipelineStep>): JSONArray {
        val array = JSONArray()
        steps.forEach { step ->
            array.put(
                JSONObject().apply {
                    put("id", step.id)
                    put("type", step.type.name)
                    put("pattern", step.pattern)
                    put("replacement", step.replacement)
                    put("ignoreCase", step.ignoreCase)
                    put("multiline", step.multiline)
                    put("dotAll", step.dotAll)
                    put("urlSafe", step.urlSafe)
                    put("urlTemplate", step.urlTemplate)
                    put("bodyTemplate", step.bodyTemplate)
                    put("headers", step.headers)
                    put("contentType", step.contentType)
                }
            )
        }
        return array
    }

    private fun createDefaultPipelines(): List<TextPipeline> {
        val now = System.currentTimeMillis()
        val urlPattern = """https?://[\w\-._~:/?#\[\]@!$&'()*+,;=%]+"""
        val trackingParamPattern =
            """([?&])(?:utm_[^&#]*|spm_id_from|vd_source|from_spmid|share_source|share_medium|share_plat|share_session_id|share_tag|bbid|ts|xsec_token|xsec_source|xhsshare|appuid|apptime|s|t|si|feature|igshid)=[^&#]*&?"""

        return listOf(
            TextPipeline(
                id = UUID.randomUUID().toString(),
                title = "短链展开并去追踪",
                steps = listOf(
                    PipelineStep(type = PipelineStepType.REGEX_EXTRACT, pattern = urlPattern),
                    PipelineStep(type = PipelineStepType.EXPAND_URL),
                    PipelineStep(
                        type = PipelineStepType.REGEX_REPLACE,
                        pattern = trackingParamPattern,
                        replacement = "$1"
                    ),
                    PipelineStep(
                        type = PipelineStepType.REGEX_REPLACE,
                        pattern = """[?&]+$""",
                        replacement = ""
                    )
                ),
                updatedAt = now
            ),
            TextPipeline(
                id = UUID.randomUUID().toString(),
                title = "提取链接并展开短链",
                steps = listOf(
                    PipelineStep(type = PipelineStepType.REGEX_EXTRACT, pattern = urlPattern),
                    PipelineStep(type = PipelineStepType.EXPAND_URL)
                ),
                updatedAt = now
            ),
            TextPipeline(
                id = UUID.randomUUID().toString(),
                title = "URL 解码并去空白",
                steps = listOf(
                    PipelineStep(type = PipelineStepType.URL_DECODE),
                    PipelineStep(
                        type = PipelineStepType.REGEX_REPLACE,
                        pattern = """(?m)^[ \t]+|[ \t]+$""",
                        replacement = ""
                    )
                ),
                updatedAt = now
            )
        )
    }

    companion object {
        private const val PREFS_NAME = "floating_launcher_pipelines"
        private const val KEY_PIPELINES = "pipelines_json"
        private const val KEY_SEEDED = "seeded"
    }
}
