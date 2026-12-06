package com.ouo.launcher.module.launcher

import android.icu.text.Transliterator
import java.util.Locale

/**
 * Resolves Chinese (Pinyin) and Latin app names to an uppercase initial letter (A-Z or #)
 * using Android's built-in ICU Transliterator.
 */
object InitialLetterResolver {
    private val transliterator: Transliterator? by lazy {
        runCatching {
            Transliterator.getInstance("Han-Latin; Latin-ASCII")
        }.getOrNull()
    }

    val LETTERS: List<String> = ('A'..'Z').map { it.toString() } + "#"

    fun resolve(label: String): Pair<String, String> {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return "#" to ""

        val transliterated = runCatching {
            transliterator?.transliterate(trimmed) ?: trimmed
        }.getOrDefault(trimmed)

        val cleaned = transliterated
            .replace(Regex("[^A-Za-z0-9\\s]"), " ")
            .trim()
            .lowercase(Locale.ROOT)

        val firstLetterChar = cleaned.firstOrNull { it in 'a'..'z' }
        val initial = firstLetterChar?.uppercaseChar()?.toString() ?: "#"
        val sortKey = if (cleaned.isNotEmpty()) cleaned else trimmed.lowercase(Locale.ROOT)
        return initial to sortKey
    }
}
