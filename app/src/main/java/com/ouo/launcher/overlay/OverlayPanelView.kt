package com.ouo.launcher.overlay

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.ActionMode
import android.view.Gravity
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuInflater
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupMenu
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
    private val textActionBar: LinearLayout
    private val textActionDivider: View
    private val contentContainer: FrameLayout
    private var activeModule: OverlayModule? = null
    private var activeActionMode: OverlayActionMode? = null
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
        textActionBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        textActionDivider = View(context).apply {
            visibility = View.GONE
        }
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
            textActionBar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        card.addView(
            textActionDivider,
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
        textActionBar.setBackgroundColor(c.surfaceContainer)
        textActionDivider.setBackgroundColor(c.outlineVariant)
        activeActionMode?.refreshBar()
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

        activeActionMode?.finish()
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
        activeActionMode?.finish()
        activeModule?.onHide()
    }

    fun destroyModules() {
        activeActionMode?.finish()
        modules.forEach { it.onDestroy() }
        moduleViews.clear()
    }

    override fun startActionModeForChild(
        originalView: View?,
        callback: ActionMode.Callback?
    ): ActionMode? {
        return startActionModeForChild(originalView, callback, ActionMode.TYPE_FLOATING)
    }

    override fun startActionModeForChild(
        originalView: View?,
        callback: ActionMode.Callback?,
        type: Int
    ): ActionMode? {
        if (originalView == null || callback == null) {
            return super.startActionModeForChild(originalView, callback, type)
        }
        activeActionMode?.finish()
        val mode = OverlayActionMode(originalView, callback)
        if (!mode.start()) {
            return null
        }
        activeActionMode = mode
        return mode
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) {
            activeModule?.onWindowFocusGained()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            if (activeActionMode != null) {
                activeActionMode?.finish()
                return true
            }
            host.dismissPanel()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun isClipboardImageOnly(): Boolean {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        if (!cm.hasPrimaryClip()) return false
        val desc = cm.primaryClipDescription ?: return false
        val hasTextMime = desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
            desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
        val hasImageMime = (0 until desc.mimeTypeCount).any {
            desc.getMimeType(it).startsWith("image/", ignoreCase = true)
        }
        return hasImageMime && !hasTextMime
    }

    /**
     * Lightweight ActionMode host for EditText selection inside a Service overlay window,
     * where Activity's DecorView floating toolbar is unavailable.
     */
    private inner class OverlayActionMode(
        private val targetView: View,
        private val callback: ActionMode.Callback
    ) : ActionMode() {

        private val menu: Menu = PopupMenu(context, this@OverlayPanelView).menu
        private var finished = false

        fun start(): Boolean {
            if (!callback.onCreateActionMode(this, menu)) {
                return false
            }
            callback.onPrepareActionMode(this, menu)
            refreshBar()
            return true
        }

        fun refreshBar() {
            if (finished) return
            val c = colors
            textActionBar.removeAllViews()

            val candidates = listOf(
                android.R.id.cut to "剪切",
                android.R.id.copy to "复制",
                android.R.id.paste to "粘贴",
                android.R.id.selectAll to "全选"
            )

            val visibleActions = candidates.filter { (itemId, _) ->
                val menuItem = menu.findItem(itemId)
                menuItem != null && menuItem.isVisible && menuItem.isEnabled
            }

            visibleActions.forEach { (itemId, label) ->
                val btn = createBarButton(
                    label = label,
                    bgColor = c.primaryContainer,
                    fgColor = c.onPrimaryContainer
                ) {
                    if (itemId == android.R.id.paste && isClipboardImageOnly()) {
                        host.showToast("剪贴板为图片内容，无法粘贴")
                        return@createBarButton
                    }
                    val menuItem = menu.findItem(itemId)
                    val handled = if (menuItem != null) {
                        callback.onActionItemClicked(this, menuItem)
                    } else {
                        false
                    }
                    if (!handled && targetView is TextView) {
                        targetView.onTextContextMenuItem(itemId)
                    }
                }
                textActionBar.addView(
                    btn,
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(5)
                    }
                )
            }

            val doneBtn = createBarButton(
                label = "完成",
                bgColor = c.surfaceContainerHigh,
                fgColor = c.onSurfaceVariant
            ) {
                finish()
            }
            textActionBar.addView(
                doneBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )

            val shouldShow = visibleActions.isNotEmpty()
            textActionBar.visibility = if (shouldShow) View.VISIBLE else View.GONE
            textActionDivider.visibility = if (shouldShow) View.VISIBLE else View.GONE
        }

        private fun createBarButton(
            label: String,
            bgColor: Int,
            fgColor: Int,
            onClick: () -> Unit
        ): TextView {
            return TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                maxLines = 1
                setTextColor(fgColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(8), dp(6), dp(8), dp(6))
                background = GradientDrawable().apply {
                    setColor(bgColor)
                    cornerRadius = 8f * density
                }
                setOnClickListener { onClick() }
            }
        }

        override fun setTitle(title: CharSequence?) = Unit
        override fun setTitle(resId: Int) = Unit
        override fun setSubtitle(subtitle: CharSequence?) = Unit
        override fun setSubtitle(resId: Int) = Unit
        override fun setCustomView(view: View?) = Unit

        override fun invalidate() {
            if (finished) return
            callback.onPrepareActionMode(this, menu)
            refreshBar()
        }

        override fun finish() {
            if (finished) return
            finished = true
            if (activeActionMode === this) {
                activeActionMode = null
            }
            textActionBar.visibility = View.GONE
            textActionDivider.visibility = View.GONE
            textActionBar.removeAllViews()
            callback.onDestroyActionMode(this)
        }

        override fun getMenu(): Menu = menu
        override fun getTitle(): CharSequence? = null
        override fun getSubtitle(): CharSequence? = null
        override fun getCustomView(): View? = null
        override fun getMenuInflater(): MenuInflater = MenuInflater(context)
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
