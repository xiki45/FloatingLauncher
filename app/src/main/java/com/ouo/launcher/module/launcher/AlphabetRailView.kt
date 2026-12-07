package com.ouo.launcher.module.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import com.ouo.launcher.theme.MonetColors
import com.ouo.launcher.theme.MonetTheme

/**
 * Vertical A-Z / # alphabet index rail themed with Material You Monet colors.
 */
class AlphabetRailView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private var letters: List<String> = InitialLetterResolver.LETTERS
    private var availableLetters: Set<String> = emptySet()
    private var activeLetter: String? = null
    private var colors: MonetColors = MonetTheme.resolve(context)

    private val activeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colors.primary
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    fun applyTheme(newColors: MonetColors) {
        colors = newColors
        activeBgPaint.color = colors.primary
        invalidate()
    }

    fun getLetters(): List<String> = letters

    fun setAvailableLetters(lettersSet: Set<String>) {
        availableLetters = lettersSet
        letters = if (STAR_SECTION in lettersSet) {
            listOf(STAR_SECTION) + InitialLetterResolver.LETTERS
        } else {
            InitialLetterResolver.LETTERS
        }
        invalidate()
    }

    fun setActiveLetter(letter: String?) {
        if (activeLetter != letter) {
            activeLetter = letter
            invalidate()
        }
    }

    fun letterAtLocalY(localY: Float): String {
        if (height <= 0) return letters.first()
        val padTop = 4f * density
        val usableH = (height - padTop * 2).coerceAtLeast(1f)
        val ratio = ((localY - padTop) / usableH).coerceIn(0f, 0.9999f)
        val index = (ratio * letters.size).toInt().coerceIn(0, letters.lastIndex)
        return letters[index]
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (height <= 0 || width <= 0) return

        val padTop = 4f * density
        val usableH = (height - padTop * 2).coerceAtLeast(1f)
        val step = usableH / letters.size
        textPaint.textSize = (step * 0.72f).coerceIn(8.5f * density, 11.5f * density)

        val cx = width / 2f
        val fontMetrics = textPaint.fontMetrics
        val textOffsetY = -(fontMetrics.ascent + fontMetrics.descent) / 2f

        letters.forEachIndexed { index, letter ->
            val cy = padTop + step * index + step / 2f
            val isSelected = letter == activeLetter
            val hasApps = availableLetters.contains(letter)

            if (isSelected) {
                val radius = (step * 0.50f).coerceAtMost(width * 0.44f).coerceAtLeast(7.5f * density)
                canvas.drawCircle(cx, cy, radius, activeBgPaint)
                textPaint.color = colors.onPrimary
            } else if (hasApps) {
                textPaint.color = colors.onSurface
            } else {
                textPaint.color = colors.onSurfaceMuted
            }

            canvas.drawText(letter, cx, cy + textOffsetY, textPaint)
        }
    }

    companion object {
        const val STAR_SECTION = "★"
    }
}
