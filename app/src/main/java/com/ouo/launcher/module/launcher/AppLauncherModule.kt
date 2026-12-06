package com.ouo.launcher.module.launcher

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ouo.launcher.core.ModuleRegistry
import com.ouo.launcher.core.OverlayHostContext
import com.ouo.launcher.core.OverlayModule
import com.ouo.launcher.theme.MonetColors
import com.ouo.launcher.theme.MonetTheme

/**
 * Alphabetical app launcher module themed with Material You Monet colors.
 */
class AppLauncherModule : OverlayModule {

    override val id: String = ModuleRegistry.MODULE_APP_LAUNCHER
    override val title: String = "应用启动"
    override val requiresFocus: Boolean = false

    private var repository: AppRepository? = null
    private var host: OverlayHostContext? = null
    private var rootView: View? = null
    private var slideAreaView: FrameLayout? = null
    private var recyclerView: RecyclerView? = null
    private var layoutManager: LinearLayoutManager? = null
    private var alphabetRail: AlphabetRailView? = null
    private var previewBanner: TextView? = null
    private var refreshButton: TextView? = null
    private var adapter: AppListAdapter? = null

    private var sections: List<AppSection> = emptyList()
    private val flatItems = mutableListOf<ListItem>()
    private val letterToHeaderPos = HashMap<String, Int>()

    private var highlightedApp: AppEntry? = null
    private var activeLetter: String? = null
    private val locBuffer = IntArray(2)
    private var density = 1f
    private var colors: MonetColors? = null

    private sealed class ListItem {
        data class Header(val letter: String, val count: Int) : ListItem()
        data class App(val entry: AppEntry) : ListItem()
    }

    override fun createView(context: Context, host: OverlayHostContext): View {
        this.host = host
        this.density = context.resources.displayMetrics.density
        val palette = MonetTheme.resolve(context).also { colors = it }
        val repo = repository ?: AppRepository(context.applicationContext).also {
            repository = it
        }
        fun dp(v: Int): Int = (v * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(6), dp(8))
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(2), dp(6))
        }

        val banner = TextView(context).apply {
            text = "滑动字母定位，选具体应用松手打开"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = GradientDrawable().apply {
                cornerRadius = 10f * density
            }
        }
        previewBanner = banner

        val refreshBtn = TextView(context).apply {
            text = "刷新"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(8), dp(7), dp(6), dp(7))
            setOnClickListener {
                loadApps(forceRefresh = true)
            }
        }
        refreshButton = refreshBtn

        topRow.addView(banner, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        topRow.addView(
            refreshBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(4) }
        )

        val slideArea = object : FrameLayout(context) {
            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                return handleLocalSlideEvent(event.actionMasked, event.x, event.y)
            }
        }
        slideAreaView = slideArea

        val bodyRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val lm = LinearLayoutManager(context)
        layoutManager = lm
        val listAdapter = AppListAdapter(density, palette)
        adapter = listAdapter

        val rv = RecyclerView(context).apply {
            layoutManager = lm
            adapter = listAdapter
            overScrollMode = View.OVER_SCROLL_NEVER
            itemAnimator = null
        }
        recyclerView = rv

        val rail = AlphabetRailView(context).apply {
            background = GradientDrawable().apply {
                cornerRadius = 14f * density
            }
        }
        alphabetRail = rail

        bodyRow.addView(rv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        bodyRow.addView(
            rail,
            LinearLayout.LayoutParams(dp(30), LinearLayout.LayoutParams.MATCH_PARENT).apply {
                marginStart = dp(6)
            }
        )

        slideArea.addView(
            bodyRow,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        root.addView(
            topRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(
            slideArea,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        rootView = root
        onThemeChanged(palette)
        loadApps(forceRefresh = false)
        return root
    }

    override fun onThemeChanged(colors: MonetColors) {
        this.colors = colors
        refreshButton?.setTextColor(colors.primary)
        (alphabetRail?.background as? GradientDrawable)?.setColor(colors.surfaceContainerHigh)
        alphabetRail?.applyTheme(colors)
        adapter?.applyTheme(colors)
        refreshBannerAppearance()
    }

    override fun onShow() {
        clearSelection()
        rootView?.requestLayout()
        if (sections.isEmpty()) {
            loadApps(forceRefresh = false)
        }
    }

    override fun onHide() {
        clearSelection()
    }

    override fun onExternalSlideEvent(action: Int, rawX: Float, rawY: Float): Boolean {
        val area = slideAreaView ?: return false
        if (area.width <= 0 || area.height <= 0) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                clearSelection()
                host?.dismissPanel()
            }
            return true
        }
        area.getLocationOnScreen(locBuffer)
        val localX = rawX - locBuffer[0]
        val localY = rawY - locBuffer[1]
        return handleLocalSlideEvent(action, localX, localY)
    }

    override fun onDestroy() {
        repository?.shutdown()
        repository = null
    }

    private fun loadApps(forceRefresh: Boolean) {
        previewBanner?.text = "正在加载已安装应用..."
        repository?.loadAppsAsync(forceRefresh) { loaded ->
            sections = loaded
            rebuildFlatList(loaded)
            resetBannerText()
        }
    }

    private fun rebuildFlatList(loaded: List<AppSection>) {
        flatItems.clear()
        letterToHeaderPos.clear()

        loaded.forEach { section ->
            letterToHeaderPos[section.letter] = flatItems.size
            flatItems.add(ListItem.Header(section.letter, section.apps.size))
            section.apps.forEach { app ->
                flatItems.add(ListItem.App(app))
            }
        }

        alphabetRail?.setAvailableLetters(loaded.map { it.letter }.toSet())
        adapter?.submit(flatItems)
    }

    private fun handleLocalSlideEvent(action: Int, localX: Float, localY: Float): Boolean {
        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                updateSelectionFromLocalCoords(
                    localX = localX,
                    localY = localY,
                    allowAutoScroll = action == MotionEvent.ACTION_MOVE
                )
                return true
            }

            MotionEvent.ACTION_UP -> {
                val target = highlightedApp
                clearSelection()
                if (target != null) {
                    val launched = repository?.launchApp(target) == true
                    if (!launched) {
                        host?.showToast("无法启动：${target.label}")
                    }
                    host?.dismissPanel()
                } else {
                    host?.dismissPanel()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                clearSelection()
                return true
            }
        }
        return false
    }

    private fun updateSelectionFromLocalCoords(
        localX: Float,
        localY: Float,
        allowAutoScroll: Boolean
    ) {
        val rail = alphabetRail ?: return
        val rv = recyclerView ?: return
        if (rail.width <= 0 || rail.height <= 0 || rv.width <= 0 || rv.height <= 0) return

        val railHitMargin = 6f * density
        if (localX >= rail.left - railHitMargin) {
            val railLocalY = localY - rail.top
            val letter = rail.letterAtLocalY(railLocalY)
            selectLetterOnly(letter)
            return
        }

        val rvLocalX = localX - rv.left
        val rvLocalY = localY - rv.top
        if (rvLocalX < 0f || rvLocalY < 0f || rvLocalY > rv.height) {
            setHighlightedApp(null)
            return
        }

        if (allowAutoScroll) {
            val edgeZone = 34f * density
            if (rvLocalY < edgeZone) {
                rv.scrollBy(0, -(14f * density).toInt())
            } else if (rvLocalY > rv.height - edgeZone) {
                rv.scrollBy(0, (14f * density).toInt())
            }
        }

        val probeX = rvLocalX.coerceIn(1f, (rv.width - 1).toFloat())
        val child = rv.findChildViewUnder(probeX, rvLocalY)
        if (child == null) {
            setHighlightedApp(null)
            return
        }

        val pos = rv.getChildAdapterPosition(child)
        if (pos == RecyclerView.NO_POSITION || pos !in flatItems.indices) {
            setHighlightedApp(null)
            return
        }

        when (val item = flatItems[pos]) {
            is ListItem.App -> {
                alphabetRail?.setActiveLetter(item.entry.initial)
                activeLetter = item.entry.initial
                setHighlightedApp(item.entry)
            }

            is ListItem.Header -> {
                alphabetRail?.setActiveLetter(item.letter)
                activeLetter = item.letter
                setHighlightedApp(null)
                showLetterHint(item.letter)
            }
        }
    }

    private fun selectLetterOnly(letter: String) {
        if (activeLetter != letter) {
            activeLetter = letter
            alphabetRail?.setActiveLetter(letter)
            rootView?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }

        val targetLetter = if (letterToHeaderPos.containsKey(letter)) {
            letter
        } else {
            findNearestAvailableLetter(letter)
        }

        if (targetLetter != null) {
            letterToHeaderPos[targetLetter]?.let { pos ->
                layoutManager?.scrollToPositionWithOffset(pos, 0)
            }
        }

        setHighlightedApp(null)
        showLetterHint(letter)
    }

    private fun showLetterHint(letter: String) {
        val c = colors ?: return
        previewBanner?.text = "[$letter] 分类 · 左滑选具体应用，松手关闭"
        previewBanner?.setTextColor(c.onSecondaryContainer)
        (previewBanner?.background as? GradientDrawable)?.setColor(c.secondaryContainer)
    }

    private fun resetBannerText() {
        val c = colors ?: return
        val total = sections.sumOf { it.apps.size }
        previewBanner?.text = "$total 个应用 · 选应用松手打开"
        previewBanner?.setTextColor(c.onSurface)
        (previewBanner?.background as? GradientDrawable)?.setColor(c.surfaceContainerHigh)
    }

    private fun refreshBannerAppearance() {
        val entry = highlightedApp
        val letter = activeLetter
        when {
            entry != null -> {
                val c = colors ?: return
                previewBanner?.text = "[${entry.initial}] ${entry.label} · 松手打开"
                previewBanner?.setTextColor(c.onPrimaryContainer)
                (previewBanner?.background as? GradientDrawable)?.setColor(c.primaryContainer)
            }

            letter != null -> showLetterHint(letter)
            else -> resetBannerText()
        }
    }

    private fun findNearestAvailableLetter(letter: String): String? {
        if (letterToHeaderPos.isEmpty()) return null
        val letters = InitialLetterResolver.LETTERS
        val idx = letters.indexOf(letter).coerceAtLeast(0)
        for (offset in 1 until letters.size) {
            val down = idx + offset
            if (down < letters.size && letterToHeaderPos.containsKey(letters[down])) {
                return letters[down]
            }
            val up = idx - offset
            if (up >= 0 && letterToHeaderPos.containsKey(letters[up])) {
                return letters[up]
            }
        }
        return null
    }

    private fun setHighlightedApp(entry: AppEntry?) {
        if (highlightedApp == entry) return
        highlightedApp = entry
        adapter?.setHighlighted(entry)
        if (entry != null) {
            rootView?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            refreshBannerAppearance()
        } else if (activeLetter == null) {
            resetBannerText()
        }
    }

    private fun clearSelection() {
        activeLetter = null
        alphabetRail?.setActiveLetter(null)
        highlightedApp = null
        adapter?.setHighlighted(null)
        resetBannerText()
    }

    private inner class AppListAdapter(
        private val density: Float,
        private var palette: MonetColors
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var items: List<ListItem> = emptyList()
        private var currentHighlightedKey: String? = null

        private fun dp(v: Int): Int = (v * density).toInt()

        fun applyTheme(newColors: MonetColors) {
            palette = newColors
            notifyDataSetChanged()
        }

        fun submit(newItems: List<ListItem>) {
            items = newItems.toList()
            notifyDataSetChanged()
        }

        fun setHighlighted(entry: AppEntry?) {
            val newKey = entry?.let { "${it.packageName}/${it.activityName}" }
            if (currentHighlightedKey == newKey) return
            val oldKey = currentHighlightedKey
            currentHighlightedKey = newKey

            items.forEachIndexed { index, item ->
                if (item is ListItem.App) {
                    val key = "${item.entry.packageName}/${item.entry.activityName}"
                    if (key == oldKey || key == newKey) {
                        notifyItemChanged(index)
                    }
                }
            }
        }

        override fun getItemViewType(position: Int): Int {
            return when (items[position]) {
                is ListItem.Header -> TYPE_HEADER
                is ListItem.App -> TYPE_APP
            }
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == TYPE_HEADER) {
                val tv = TextView(parent.context).apply {
                    layoutParams = RecyclerView.LayoutParams(
                        RecyclerView.LayoutParams.MATCH_PARENT,
                        RecyclerView.LayoutParams.WRAP_CONTENT
                    )
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setPadding(dp(8), dp(8), dp(8), dp(3))
                }
                HeaderVH(tv)
            } else {
                val row = LinearLayout(parent.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = RecyclerView.LayoutParams(
                        RecyclerView.LayoutParams.MATCH_PARENT,
                        RecyclerView.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(dp(2), dp(2), dp(2), dp(2))
                    }
                    setPadding(dp(8), dp(7), dp(8), dp(7))
                }

                val icon = ImageView(parent.context).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }

                val label = TextView(parent.context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = dp(10)
                    }
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }

                val badge = TextView(parent.context).apply {
                    text = "松手打开"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                    visibility = View.GONE
                }

                row.addView(icon)
                row.addView(label)
                row.addView(badge)
                AppVH(row, icon, label, badge)
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = items[position]) {
                is ListItem.Header -> {
                    val vh = holder as HeaderVH
                    vh.title.text = "${item.letter} (${item.count})"
                    vh.title.setTextColor(palette.primary)
                }

                is ListItem.App -> {
                    val vh = holder as AppVH
                    val entry = item.entry
                    vh.icon.setImageDrawable(entry.icon)
                    vh.label.text = entry.label

                    val key = "${entry.packageName}/${entry.activityName}"
                    val selected = key == currentHighlightedKey
                    vh.label.setTextColor(
                        if (selected) palette.onPrimaryContainer else palette.onSurface
                    )
                    vh.badge.setTextColor(palette.primary)
                    vh.badge.visibility = if (selected) View.VISIBLE else View.GONE
                    vh.row.background = GradientDrawable().apply {
                        setColor(if (selected) palette.primaryContainer else palette.surfaceContainer)
                        cornerRadius = 10f * density
                        if (selected) {
                            setStroke(dp(1), palette.primary)
                        }
                    }
                }
            }
        }

        private inner class HeaderVH(val title: TextView) : RecyclerView.ViewHolder(title)
        private inner class AppVH(
            val row: LinearLayout,
            val icon: ImageView,
            val label: TextView,
            val badge: TextView
        ) : RecyclerView.ViewHolder(row)
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_APP = 1
    }
}
