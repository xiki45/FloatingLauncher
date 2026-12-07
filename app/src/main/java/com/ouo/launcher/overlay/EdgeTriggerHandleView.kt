package com.ouo.launcher.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.ouo.launcher.core.TriggerEdge
import com.ouo.launcher.theme.MonetColors
import com.ouo.launcher.theme.MonetTheme
import kotlin.math.abs

/**
 * Edge-docked floating trigger handle themed with Material You Monet colors.
 */
class EdgeTriggerHandleView(
    context: Context,
    private var edge: TriggerEdge,
    private val listener: Listener
) : View(context) {

    interface Listener {
        fun onTap()
        fun onSlideStart(rawX: Float, rawY: Float)
        fun onSlideEvent(action: Int, rawX: Float, rawY: Float)
        fun onReposition(rawY: Float)
        fun onRepositionEnd(rawY: Float)
    }

    private enum class Mode {
        IDLE,
        SLIDE_LAUNCH,
        REPOSITION
    }

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val handler = Handler(Looper.getMainLooper())

    private var colors: MonetColors = MonetTheme.resolve(context)

    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val indicatorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pillRect = RectF()
    private val innerRect = RectF()

    private var mode = Mode.IDLE
    private var isPressedState = false
    private var handleAlpha = 0.78f
    private var barWidthDp = 8
    private var downRawX = 0f
    private var downRawY = 0f

    init {
        refreshPaintColors()
    }

    private val longPressRunnable = Runnable {
        if (mode == Mode.IDLE) {
            mode = Mode.REPOSITION
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            refreshPaintColors()
            invalidate()
        }
    }

    fun setEdge(newEdge: TriggerEdge) {
        edge = newEdge
        invalidate()
    }

    fun setAppearance(alpha: Float, barWidthDp: Int) {
        handleAlpha = alpha.coerceIn(0.20f, 1.0f)
        this.barWidthDp = barWidthDp.coerceIn(5, 16)
        refreshPaintColors()
        invalidate()
    }

    fun applyTheme(newColors: MonetColors) {
        colors = newColors
        refreshPaintColors()
        invalidate()
    }

    private fun refreshPaintColors() {
        val isActive = mode == Mode.REPOSITION || isPressedState
        pillPaint.color = when {
            mode == Mode.REPOSITION -> MonetTheme.withAlpha(colors.secondary, 235)
            isPressedState -> MonetTheme.withAlpha(colors.primary, 240)
            else -> MonetTheme.withAlpha(colors.primary, (255f * handleAlpha).toInt())
        }
        val indicatorAlpha = if (isActive) 235 else (235f * handleAlpha).toInt()
        indicatorPaint.color = MonetTheme.withAlpha(colors.onPrimary, indicatorAlpha)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val barWidth = barWidthDp * density
        val radius = barWidth / 2f
        val topMargin = 10f * density
        val bottomMargin = 10f * density

        val left = if (edge == TriggerEdge.RIGHT) w - barWidth - 3f * density else 3f * density
        pillRect.set(left, topMargin, left + barWidth, h - bottomMargin)
        canvas.drawRoundRect(pillRect, radius, radius, pillPaint)

        val gripW = 2.5f * density
        val gripX = pillRect.centerX() - gripW / 2f
        val gripPad = 14f * density
        if (pillRect.height() > gripPad * 2) {
            innerRect.set(gripX, pillRect.top + gripPad, gripX + gripW, pillRect.bottom - gripPad)
            canvas.drawRoundRect(innerRect, gripW / 2f, gripW / 2f, indicatorPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mode = Mode.IDLE
                isPressedState = true
                downRawX = event.rawX
                downRawY = event.rawY
                refreshPaintColors()
                invalidate()
                handler.removeCallbacks(longPressRunnable)
                handler.postDelayed(longPressRunnable, 450L)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                when (mode) {
                    Mode.IDLE -> {
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                            handler.removeCallbacks(longPressRunnable)
                            mode = Mode.SLIDE_LAUNCH
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            listener.onSlideStart(event.rawX, event.rawY)
                            listener.onSlideEvent(MotionEvent.ACTION_MOVE, event.rawX, event.rawY)
                        }
                    }

                    Mode.SLIDE_LAUNCH -> {
                        listener.onSlideEvent(MotionEvent.ACTION_MOVE, event.rawX, event.rawY)
                    }

                    Mode.REPOSITION -> {
                        listener.onReposition(event.rawY)
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                val currentMode = mode
                mode = Mode.IDLE
                isPressedState = false
                refreshPaintColors()
                invalidate()

                when (currentMode) {
                    Mode.IDLE -> {
                        if (event.actionMasked == MotionEvent.ACTION_UP) {
                            listener.onTap()
                        }
                    }

                    Mode.SLIDE_LAUNCH -> {
                        listener.onSlideEvent(event.actionMasked, event.rawX, event.rawY)
                    }

                    Mode.REPOSITION -> {
                        listener.onRepositionEnd(event.rawY)
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
