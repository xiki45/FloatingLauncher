package com.ouo.launcher.overlay

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.ouo.launcher.core.OverlayHostContext
import com.ouo.launcher.core.OverlayModule
import com.ouo.launcher.core.TriggerEdge
import com.ouo.launcher.theme.MonetColors
import com.ouo.launcher.theme.MonetTheme

/**
 * Compact floating panel container docked near the active trigger edge.
 * Themed with Material You Monet dynamic colors (light & dark mode).
 */
class OverlayPanelView(
    context: Context,
    private val modules: List<OverlayModule>,
    private val host: OverlayHostContext,
    initialEdge: TriggerEdge = TriggerEdge.RIGHT
) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private val tabViews = LinkedHashMap<String, TextView>()
    private val moduleViews = LinkedHashMap<String, View>()
    private val card: LinearLayout
    private val closeBtn: TextView
    private val divider: View
    private val contentContainer: FrameLayout
    private var activeModule: OverlayModule? = null
    private var colors: MonetColors = MonetTheme.resolve(context)

    init {
        isClickable = true
        isFocusable = true
        isFocusableInTouchMode = true
        setOnClickListener { host.dismissPanel() }

        card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            elevation = 16f * density
            isClickable = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(8), dp(8))
        }

        val tabsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        modules.forEach { module ->
            val tab = TextView(context).apply {
                text = module.title
                maxLines = 1
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener { selectModule(module.id) }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(6)
            }
            tabsRow.addView(tab, lp)
            tabViews[module.id] = tab
        }

        val tabsScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(
                tabsRow,
                LayoutParams(
                    LayoutParams.WRAP_CONTENT,
                    LayoutParams.WRAP_CONTENT
                )
            )
        }

        closeBtn = TextView(context).apply {
            text = "×"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { host.dismissPanel() }
        }

        header.addView(
            tabsScroll,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
        )
        header.addView(closeBtn)

        divider = View(context)
        contentContainer = FrameLayout(context)

        card.addView(
            header,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        card.addView(
            divider,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        )
        card.addView(
            contentContainer,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        addView(card, buildCardLayoutParams(initialEdge))
        applyTheme(colors)
    }

    fun applyTheme(newColors: MonetColors) {
        colors = newColors
        val c = newColors
        setBackgroundColor(c.scrimBackdrop)

        card.background = GradientDrawable().apply {
            setColor(c.surfaceOverlay)
            cornerRadius = 20f * density
            setStroke(dp(1), c.outlineVariant)
        }

        closeBtn.setTextColor(c.onSurfaceVariant)
        closeBtn.background = GradientDrawable().apply {
            setColor(c.surfaceContainerHigh)
            cornerRadius = 12f * density
        }

        divider.setBackgroundColor(c.outlineVariant)
        updateTabStyles(activeModule?.id)
        modules.forEach { it.onThemeChanged(c) }
    }

    fun updateDockEdge(edge: TriggerEdge) {
        card.layoutParams = buildCardLayoutParams(edge)
    }

    private fun buildCardLayoutParams(edge: TriggerEdge): LayoutParams {
        val dm = resources.displayMetrics
        val targetWidth = (dm.widthPixels * 0.74f).toInt().coerceAtMost(dp(300)).coerceAtLeast(dp(240))
        val targetHeight = (dm.heightPixels * 0.56f).toInt().coerceAtMost(dp(490)).coerceAtLeast(dp(340))
        val horizGravity = if (edge == TriggerEdge.RIGHT) Gravity.END else Gravity.START
        return LayoutParams(targetWidth, targetHeight).apply {
            gravity = horizGravity or Gravity.CENTER_VERTICAL
            marginStart = dp(10)
            marginEnd = dp(10)
        }
    }

    fun selectModule(moduleId: String) {
        val target = modules.firstOrNull { it.id == moduleId } ?: modules.firstOrNull() ?: return
        if (activeModule?.id == target.id && contentContainer.childCount > 0) {
            host.setWindowFocusable(target.requiresFocus)
            target.onThemeChanged(colors)
            target.onShow()
            return
        }

        activeModule?.onHide()
        activeModule = target

        val view = moduleViews.getOrPut(target.id) {
            target.createView(context, host)
        }

        contentContainer.removeAllViews()
        contentContainer.addView(
            view,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )

        updateTabStyles(target.id)
        host.setWindowFocusable(target.requiresFocus)
        target.onThemeChanged(colors)
        target.onShow()
    }

    fun getActiveModule(): OverlayModule? = activeModule

    fun onPanelHidden() {
        activeModule?.onHide()
    }

    fun destroyModules() {
        modules.forEach { it.onDestroy() }
        moduleViews.clear()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) {
            activeModule?.onWindowFocusGained()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            host.dismissPanel()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun updateTabStyles(selectedId: String?) {
        val c = colors
        tabViews.forEach { (id, tab) ->
            val selected = id == selectedId
            tab.setTextColor(if (selected) c.onPrimary else c.onSurfaceVariant)
            tab.background = GradientDrawable().apply {
                setColor(if (selected) c.primary else c.surfaceContainerHigh)
                cornerRadius = 14f * density
            }
        }
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}
