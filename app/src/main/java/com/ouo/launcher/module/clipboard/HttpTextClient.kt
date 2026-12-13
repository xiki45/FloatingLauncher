package com.ouo.launcher.module.clipboard

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * Lightweight HTTP text client for the Clipboard module backed by [HttpURLConnection].
 * Supports template interpolation, short-URL redirect expansion, GET, and POST requests.
 */
object HttpTextClient {

    private const val DEFAULT_TIMEOUT_MS = 10_000
    private const val MAX_RESPONSE_BYTES = 256 * 1024
    private const val ERROR_PREVIEW_LIMIT = 400
    private const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 16; Mobile) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val TEMPLATE_TOKEN_REGEX = Regex("\\{\\{(input|input_url|input_json)\\}\\}")
    private val URL_EXTRACT_REGEX = Regex("""https?://[^\s<>"]+""")
    private val CHARSET_REGEX = Regex("""charset\s*=\s*"?([^";\s]+)"?""", RegexOption.IGNORE_CASE)
    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    fun renderTemplate(template: String, input: String): String {
        if (!template.contains("{{")) return template
        val urlEncoded by lazy(LazyThreadSafetyMode.NONE) {
            URLEncoder.encode(input, StandardCharsets.UTF_8.name()).replace("+", "%20")
        }
        val jsonEscaped by lazy(LazyThreadSafetyMode.NONE) {
            val quoted = JSONObject.quote(input)
            if (quoted.length >= 2 && quoted.startsWith("\"") && quoted.endsWith("\"")) {
                quoted.substring(1, quoted.length - 1)
            } else {
                quoted
            }
        }
        return TEMPLATE_TOKEN_REGEX.replace(template) { match ->
            when (match.groupValues[1]) {
                "input" -> input
                "input_url" -> urlEncoded
                "input_json" -> jsonEscaped
                else -> match.value
            }
        }
    }

    fun expandShortUrl(
        input: String,
        maxRedirects: Int = 10,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS
    ): TransformResult {
        val initialUrl = URL_EXTRACT_REGEX.find(input)?.value
            ?: return TransformResult.Error("未在输入中找到有效链接")

        return runCatching {
            var current = initialUrl
            var hops = 0
            while (true) {
                val conn = openConnection(current, "GET", emptyList(), timeoutMs, followRedirects = false)
                var nextUrl: String? = null
                var shouldStop = false
                try {
                    val code = conn.responseCode
                    if (code in REDIRECT_CODES) {
                        val location = conn.getHeaderField("Location")?.trim()
                        if (location.isNullOrEmpty()) {
                            shouldStop = true
                        } else if (hops >= maxRedirects) {
                            return TransformResult.Error("重定向次数超过上限（$maxRedirects 次）")
                        } else {
                            nextUrl = URL(URL(current), location).toString()
                        }
                    } else {
                        shouldStop = true
                    }
                } finally {
                    conn.disconnect()
                }

                if (shouldStop) break
                if (nextUrl != null) {
                    current = nextUrl
                    hops++
                }
            }
            val summary = if (hops > 0) {
                "短链展开完成（跳转 $hops 次）"
            } else {
                "已是最终链接（无重定向）"
            }
            TransformResult.Success(current, summary)
        }.getOrElse { e ->
            TransformResult.Error("短链展开失败：${e.message ?: "网络异常"}")
        }
    }

    fun httpGet(
        urlTemplate: String,
        input: String,
        rawHeaders: String = "",
        timeoutMs: Int = DEFAULT_TIMEOUT_MS
    ): TransformResult {
        val trimmedTemplate = urlTemplate.trim()
        val targetUrl = if (trimmedTemplate.isEmpty()) {
            input.trim()
        } else {
            renderTemplate(trimmedTemplate, input).trim()
        }
        if (!isValidHttpUrl(targetUrl)) {
            return TransformResult.Error("URL 必须以 http:// 或 https:// 开头")
        }

        val headers = parseHeaders(rawHeaders)
        return runCatching {
            val conn = openConnection(targetUrl, "GET", headers, timeoutMs, followRedirects = true)
            try {
                readResponse(conn, "GET")
            } finally {
                conn.disconnect()
            }
        }.getOrElse { e ->
            TransformResult.Error("GET 请求失败：${e.message ?: "网络异常"}")
        }
    }

    fun httpPost(
        urlTemplate: String,
        bodyTemplate: String,
        input: String,
        contentType: String = "application/json; charset=utf-8",
        rawHeaders: String = "",
        timeoutMs: Int = DEFAULT_TIMEOUT_MS
    ): TransformResult {
        val trimmedTemplate = urlTemplate.trim()
        if (trimmedTemplate.isEmpty()) {
            return TransformResult.Error("请输入 POST 目标 URL")
        }
        val targetUrl = renderTemplate(trimmedTemplate, input).trim()
        if (!isValidHttpUrl(targetUrl)) {
            return TransformResult.Error("URL 必须以 http:// 或 https:// 开头")
        }

        val requestBody = if (bodyTemplate.isEmpty()) input else renderTemplate(bodyTemplate, input)
        val headers = parseHeaders(rawHeaders)
        return runCatching {
            val conn = openConnection(targetUrl, "POST", headers, timeoutMs, followRedirects = true)
            try {
                if (contentType.isNotBlank() && !hasHeader(headers, "Content-Type")) {
                    conn.setRequestProperty("Content-Type", contentType)
                }
                conn.doOutput = true
                val payload = requestBody.toByteArray(StandardCharsets.UTF_8)
                conn.outputStream.use { it.write(payload) }
                readResponse(conn, "POST")
            } finally {
                conn.disconnect()
            }
        }.getOrElse { e ->
            TransformResult.Error("POST 请求失败：${e.message ?: "网络异常"}")
        }
    }

    private fun openConnection(
        targetUrl: String,
        method: String,
        headers: List<Pair<String, String>>,
        timeoutMs: Int,
        followRedirects: Boolean
    ): HttpURLConnection {
        val conn = URL(targetUrl).openConnection() as? HttpURLConnection
            ?: throw IllegalArgumentException("不支持的协议：$targetUrl")
        conn.instanceFollowRedirects = followRedirects
        conn.requestMethod = method
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        headers.forEach { (key, value) ->
            conn.setRequestProperty(key, value)
        }
        if (!hasHeader(headers, "User-Agent")) {
            conn.setRequestProperty("User-Agent", DEFAULT_USER_AGENT)
        }
        return conn
    }

    private fun readResponse(conn: HttpURLConnection, methodLabel: String): TransformResult {
        val code = conn.responseCode
        val charset = resolveCharset(conn.contentType)
        return if (code >= 400) {
            val errText = readBoundedString(conn.errorStream, charset).trim()
            val preview = when {
                errText.isEmpty() -> conn.responseMessage?.takeIf { it.isNotBlank() } ?: "请求失败"
                errText.length > ERROR_PREVIEW_LIMIT -> errText.take(ERROR_PREVIEW_LIMIT) + "…"
                else -> errText
            }
            TransformResult.Error("HTTP $code：$preview")
        } else {
            val body = readBoundedString(conn.inputStream, charset)
            TransformResult.Success(body, "$methodLabel $code（${body.length} 字符）")
        }
    }

    private fun readBoundedString(stream: InputStream?, charset: Charset): String {
        if (stream == null) return ""
        return stream.use { input ->
            val buffer = ByteArray(8192)
            val out = ByteArrayOutputStream()
            var total = 0
            while (total < MAX_RESPONSE_BYTES) {
                val toRead = minOf(buffer.size, MAX_RESPONSE_BYTES - total)
                val read = input.read(buffer, 0, toRead)
                if (read <= 0) break
                out.write(buffer, 0, read)
                total += read
            }
            String(out.toByteArray(), charset)
        }
    }

    private fun parseHeaders(rawHeaders: String): List<Pair<String, String>> {
        if (rawHeaders.isBlank()) return emptyList()
        return buildList {
            rawHeaders.lineSequence().forEach { line ->
                val idx = line.indexOf(':')
                if (idx <= 0) return@forEach
                val key = line.substring(0, idx).trim()
                val value = line.substring(idx + 1).trim()
                if (key.isNotEmpty()) {
                    add(key to value)
                }
            }
        }
    }

    private fun hasHeader(headers: List<Pair<String, String>>, targetKey: String): Boolean {
        return headers.any { it.first.equals(targetKey, ignoreCase = true) }
    }

    private fun isValidHttpUrl(url: String): Boolean {
        return url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true)
    }

    private fun resolveCharset(contentType: String?): Charset {
        if (contentType.isNullOrBlank()) return StandardCharsets.UTF_8
        val charsetName = CHARSET_REGEX.find(contentType)?.groupValues?.get(1)
            ?: return StandardCharsets.UTF_8
        return runCatching { Charset.forName(charsetName) }.getOrDefault(StandardCharsets.UTF_8)
    }
}
