package com.ouo.launcher.module.clipboard

import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.regex.Pattern

sealed class TransformResult {
    data class Success(val output: String, val summary: String) : TransformResult()
    data class Error(val message: String) : TransformResult()
}

data class RegexPreset(
    val title: String,
    val pattern: String,
    val replacement: String,
    val isExtract: Boolean
)

/**
 * Pure text-processing engine for the Clipboard module:
 * - Regex replace & extract
 * - Base64 encode & decode (standard + URL-safe)
 * - URL encode & decode (UTF-8)
 */
object ClipboardProcessor {

    val REGEX_PRESETS: List<RegexPreset> = listOf(
        RegexPreset("提取URL", "https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+", "", true),
        RegexPreset("提取数字", "\\d+(?:\\.\\d+)?", "", true),
        RegexPreset("去除空行", "(?m)^[ \\t]*\\r?\\n", "", false),
        RegexPreset("去首尾空白", "(?m)^[ \\t]+|[ \\t]+$", "", false)
    )

    fun regexReplace(
        input: String,
        patternText: String,
        replacement: String,
        ignoreCase: Boolean = false,
        multiline: Boolean = false,
        dotAll: Boolean = false
    ): TransformResult {
        if (patternText.isEmpty()) {
            return TransformResult.Error("请输入正则表达式")
        }
        return runCatching {
            val pattern = compilePattern(patternText, ignoreCase, multiline, dotAll)
            val matcher = pattern.matcher(input)
            var count = 0
            while (matcher.find()) count++
            val replaced = pattern.matcher(input).replaceAll(replacement)
            TransformResult.Success(replaced, "正则替换完成（命中 $count 处）")
        }.getOrElse { e ->
            TransformResult.Error("正则错误：${e.message ?: "语法无效"}")
        }
    }

    fun regexExtract(
        input: String,
        patternText: String,
        ignoreCase: Boolean = false,
        multiline: Boolean = false,
        dotAll: Boolean = false
    ): TransformResult {
        if (patternText.isEmpty()) {
            return TransformResult.Error("请输入正则表达式")
        }
        return runCatching {
            val pattern = compilePattern(patternText, ignoreCase, multiline, dotAll)
            val matcher = pattern.matcher(input)
            val matches = mutableListOf<String>()
            while (matcher.find()) {
                matches.add(matcher.group())
            }
            if (matches.isEmpty()) {
                TransformResult.Success("", "未匹配到内容")
            } else {
                TransformResult.Success(
                    matches.joinToString("\n"),
                    "正则提取完成（共 ${matches.size} 条）"
                )
            }
        }.getOrElse { e ->
            TransformResult.Error("正则错误：${e.message ?: "语法无效"}")
        }
    }

    fun base64Encode(input: String, urlSafe: Boolean = false): TransformResult {
        return runCatching {
            val bytes = input.toByteArray(StandardCharsets.UTF_8)
            val encoded = if (urlSafe) {
                Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
            } else {
                Base64.getEncoder().encodeToString(bytes)
            }
            TransformResult.Success(
                encoded,
                if (urlSafe) "Base64 (URL-Safe) 编码完成" else "Base64 编码完成"
            )
        }.getOrElse { e ->
            TransformResult.Error("Base64 编码失败：${e.message}")
        }
    }

    fun base64Decode(input: String): TransformResult {
        val compact = input.replace(Regex("\\s+"), "")
        if (compact.isEmpty()) {
            return TransformResult.Error("输入为空，无法解码")
        }
        return runCatching {
            val isUrlSafe = compact.contains('-') || compact.contains('_')
            val padded = when (compact.length % 4) {
                2 -> "$compact=="
                3 -> "$compact="
                else -> compact
            }
            val decodedBytes = if (isUrlSafe) {
                Base64.getUrlDecoder().decode(padded)
            } else {
                Base64.getDecoder().decode(padded)
            }
            val decoded = String(decodedBytes, StandardCharsets.UTF_8)
            TransformResult.Success(decoded, "Base64 解码完成（${decodedBytes.size} 字节）")
        }.getOrElse { e ->
            TransformResult.Error("Base64 解码失败：${e.message ?: "格式无效"}")
        }
    }

    fun urlEncode(input: String, spaceAsPercent20: Boolean = true): TransformResult {
        return runCatching {
            var encoded = URLEncoder.encode(input, StandardCharsets.UTF_8.name())
            if (spaceAsPercent20) {
                encoded = encoded.replace("+", "%20")
            }
            TransformResult.Success(encoded, "URL 编码完成")
        }.getOrElse { e ->
            TransformResult.Error("URL 编码失败：${e.message}")
        }
    }

    fun urlDecode(input: String): TransformResult {
        return runCatching {
            val decoded = URLDecoder.decode(input, StandardCharsets.UTF_8.name())
            TransformResult.Success(decoded, "URL 解码完成")
        }.getOrElse { e ->
            TransformResult.Error("URL 解码失败：${e.message ?: "包含非法转义序列"}")
        }
    }

    private fun compilePattern(
        patternText: String,
        ignoreCase: Boolean,
        multiline: Boolean,
        dotAll: Boolean
    ): Pattern {
        var flags = 0
        if (ignoreCase) flags = flags or Pattern.CASE_INSENSITIVE
        if (multiline) flags = flags or Pattern.MULTILINE
        if (dotAll) flags = flags or Pattern.DOTALL
        return Pattern.compile(patternText, flags)
    }
}
