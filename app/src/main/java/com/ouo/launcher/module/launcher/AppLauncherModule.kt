package com.ouo.launcher.module.launcher

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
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
import kotlin.math.hypot

/**
 * Alphabetical app launcher module themed with Material You Monet colors.
 */
class AppLauncherModule : OverlayModule {

    override val id: String = ModuleRegistry.MODULE_APP_LAUNCHER
    override val title: String = "应用启动"
    override val requiresFocus: Boolean = false

    private enum class MenuButtonRole {
        PRIMARY, TONAL, ERROR, MUTED
    }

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

    // In-panel long-press quick action menu views
    private var menuOverlay: FrameLayout? = null
    private var menuCard: LinearLayout? = null
    private var menuIconView: ImageView? = null
    private var menuTitleView: TextView? = null
    private var menuSubtitleView: TextView? = null
    private var menuActionsContainer: LinearLayout? = null
    private var menuPinButton: TextView? = null
    private var menuAliasContainer: LinearLayout? = null
    private var menuAliasHintView: TextView? = null
    private var menuAliasEdit: EditText? = null
    private val menuButtons = mutableListOf<Pair<TextView, MenuButtonRole>>()

    private var activeMenuEntry: AppEntry? = null
    private var isEditingAlias = false

    private var sections: List<AppSection> = emptyList()
    private val flatItems = mutableListOf<ListItem>()
    private val letterToHeaderPos = HashMap<String, Int>()
    private var lastPrefsSignature: String? = null

    private var highlightedApp: AppEntry? = null
    private var activeLetter: String? = null
    private val locBuffer = IntArray(2)
    private var density = 1f
    private var touchSlop = 16f
    private var colors: MonetColors? = null

    // Local long-press tracking (only for direct touch inside slideAreaView)
    private var localDownX = 0f
    private var localDownY = 0f
    private var longPressTriggered = false
    private var longPressRunnable: Runnable? = null

    private sealed class ListItem {
        data class Header(val letter: String, val count: Int) : ListItem()
        data class App(val entry: AppEntry) : ListItem()
    }

    override fun createView(context: Context, host: OverlayHostContext): View {
        this.host = host
        this.density = context.resources.displayMetrics.density
        this.touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        val palette = MonetTheme.resolve(context).also { colors = it }
        val repo = repository ?: AppRepository(context.applicationContext).also {
            repository = it
        }
        repo.startPackageMonitor {
            loadApps(forceRefresh = true)
        }
        fun dp(v: Int): Int = (v * density).toInt()

        val rootContainer = FrameLayout(context)

        val mainColumn = LinearLayout(context).apply {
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
                return handleTouchFromPanel(event)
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

        mainColumn.addView(
            topRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        mainColumn.addView(
            slideArea,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        rootContainer.addView(
            mainColumn,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val overlay = buildQuickMenuOverlay(context)
        menuOverlay = overlay
        rootContainer.addView(
            overlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        rootView = rootContainer
        onThemeChanged(palette)
        loadApps(forceRefresh = false)
        return rootContainer
    }

    private fun buildQuickMenuOverlay(context: Context): FrameLayout {
        fun dp(v: Int): Int = (v * density).toInt()
        menuButtons.clear()

        val overlay = FrameLayout(context).apply {
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { closeQuickMenu() }
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(12))
            isClickable = true
        }
        menuCard = card

        // Header: icon + app name (+ original name if aliased)
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }

        val icon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        menuIconView = icon

        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val titleTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        menuTitleView = titleTv

        val subtitleTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
        }
        menuSubtitleView = subtitleTv

        titleCol.addView(titleTv)
        titleCol.addView(subtitleTv)

        headerRow.addView(icon, LinearLayout.LayoutParams(dp(32), dp(32)))
        headerRow.addView(
            titleCol,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(10)
            }
        )
        card.addView(
            headerRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        // Default action buttons
        val actionsBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        menuActionsContainer = actionsBox

        val pinBtn = createMenuButton(context, "置顶到常用区", MenuButtonRole.PRIMARY) {
            val entry = activeMenuEntry ?: return@createMenuButton
            repository?.prefs?.togglePin(entry.packageName)
            closeQuickMenu()
            loadApps(forceRefresh = true)
        }
        menuPinButton = pinBtn

        val aliasBtn = createMenuButton(context, "设置别名", MenuButtonRole.TONAL) {
            enterAliasEditMode()
        }

        val hideBtn = createMenuButton(context, "隐藏此应用", MenuButtonRole.ERROR) {
            val entry = activeMenuEntry ?: return@createMenuButton
            repository?.prefs?.setHidden(entry.packageName, true)
            closeQuickMenu()
            loadApps(forceRefresh = true)
        }

        val infoBtn = createMenuButton(context, "应用详情", MenuButtonRole.TONAL) {
            val entry = activeMenuEntry ?: return@createMenuButton
            val opened = repository?.openAppInfo(entry.packageName) == true
            if (!opened) {
                host?.showToast("无法打开应用详情")
            }
            closeQuickMenu()
            host?.dismissPanel()
        }

        val cancelBtn = createMenuButton(context, "取消", MenuButtonRole.MUTED) {
            closeQuickMenu()
        }

        listOf(pinBtn, aliasBtn, hideBtn, infoBtn, cancelBtn).forEachIndexed { idx, btn ->
            actionsBox.addView(
                btn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = dp(6)
                }
            )
        }

        card.addView(
            actionsBox,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        // Inline alias input container
        val aliasBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        menuAliasContainer = aliasBox

        val aliasHint = TextView(context).apply {
            text = "自定义应用别名（支持首字母与拼音检索）"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        menuAliasHintView = aliasHint

        val aliasEdit = EditText(context).apply {
            hint = "输入别名..."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    saveAliasAndClose()
                    true
                } else {
                    false
                }
            }
        }
        menuAliasEdit = aliasEdit

        val aliasBtnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val saveBtn = createMenuButton(context, "保存", MenuButtonRole.PRIMARY) {
            saveAliasAndClose()
        }
        val clearAliasBtn = createMenuButton(context, "清除别名", MenuButtonRole.ERROR) {
            val entry = activeMenuEntry ?: return@createMenuButton
            repository?.prefs?.setAlias(entry.packageName, null)
            closeQuickMenu()
            loadApps(forceRefresh = true)
        }
        val aliasCancelBtn = createMenuButton(context, "取消", MenuButtonRole.MUTED) {
            closeQuickMenu()
        }

        aliasBtnRow.addView(
            saveBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
        )
        aliasBtnRow.addView(
            clearAliasBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f).apply {
                marginEnd = dp(6)
            }
        )
        aliasBtnRow.addView(
            aliasCancelBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )

        aliasBox.addView(
            aliasHint,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        )
        aliasBox.addView(
            aliasEdit,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        )
        aliasBox.addView(
            aliasBtnRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        card.addView(
            aliasBox,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        overlay.addView(
            card,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply {
                marginStart = dp(12)
                marginEnd = dp(12)
            }
        )

        return overlay
    }

    private fun createMenuButton(
        context: Context,
        label: String,
        role: MenuButtonRole,
        onClick: () -> Unit
    ): TextView {
        val dp = { v: Int -> (v * density).toInt() }
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(10), dp(9), dp(10), dp(9))
            setOnClickListener { onClick() }
        }.also {
            menuButtons.add(it to role)
        }
    }

    private fun showQuickMenu(entry: AppEntry) {
        activeMenuEntry = entry
        isEditingAlias = false

        menuIconView?.setImageDrawable(entry.icon)
        menuTitleView?.text = entry.label
        if (entry.originalLabel != entry.label) {
            menuSubtitleView?.text = "原名：${entry.originalLabel}"
            menuSubtitleView?.visibility = View.VISIBLE
        } else {
            menuSubtitleView?.visibility = View.GONE
        }

        val pinnedNow = repository?.prefs?.isPinned(entry.packageName) ?: entry.isPinned
        menuPinButton?.text = if (pinnedNow) "取消置顶" else "置顶到常用区"

        menuActionsContainer?.visibility = View.VISIBLE
        menuAliasContainer?.visibility = View.GONE
        menuOverlay?.visibility = View.VISIBLE
    }

    private fun enterAliasEditMode() {
        val entry = activeMenuEntry ?: return
        val edit = menuAliasEdit ?: return
        isEditingAlias = true
        menuActionsContainer?.visibility = View.GONE
        menuAliasContainer?.visibility = View.VISIBLE

        val existingAlias = repository?.prefs?.getAlias(entry.packageName).orEmpty()
        edit.setText(existingAlias)
        edit.setSelection(existingAlias.length)

        host?.setWindowFocusable(true)
        edit.postDelayed({
            if (!isEditingAlias) return@postDelayed
            edit.requestFocus()
            val imm = edit.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT)
        }, 60L)
    }

    private fun saveAliasAndClose() {
        val entry = activeMenuEntry ?: return
        val alias = menuAliasEdit?.text?.toString()?.trim()
        repository?.prefs?.setAlias(entry.packageName, alias?.ifEmpty { null })
        closeQuickMenu()
        loadApps(forceRefresh = true)
    }

    private fun closeQuickMenu() {
        if (isEditingAlias) {
            menuAliasEdit?.let { edit ->
                val imm = edit.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.hideSoftInputFromWindow(edit.windowToken, 0)
                edit.clearFocus()
            }
            isEditingAlias = false
            host?.setWindowFocusable(false)
        }
        activeMenuEntry = null
        menuActionsContainer?.visibility = View.VISIBLE
        menuAliasContainer?.visibility = View.GONE
        menuOverlay?.visibility = View.GONE
    }

    override fun onThemeChanged(colors: MonetColors) {
        this.colors = colors
        refreshButton?.setTextColor(colors.primary)
        (alphabetRail?.background as? GradientDrawable)?.setColor(colors.surfaceContainerHigh)
        alphabetRail?.applyTheme(colors)
        adapter?.applyTheme(colors)
        refreshBannerAppearance()
        applyMenuTheme(colors)
    }

    private fun applyMenuTheme(colors: MonetColors) {
        val dp = { v: Int -> (v * density).toInt() }
        menuOverlay?.setBackgroundColor(colors.scrimBackdrop)
        menuCard?.background = GradientDrawable().apply {
            setColor(colors.surfaceOverlay)
            cornerRadius = 16f * density
            setStroke(dp(1), colors.outlineVariant)
        }
        menuTitleView?.setTextColor(colors.onSurface)
        menuSubtitleView?.setTextColor(colors.onSurfaceVariant)
        menuAliasHintView?.setTextColor(colors.onSurfaceVariant)

        menuAliasEdit?.apply {
            setTextColor(colors.onSurface)
            setHintTextColor(colors.onSurfaceVariant)
            background = GradientDrawable().apply {
                setColor(colors.surfaceContainer)
                cornerRadius = 10f * density
                setStroke(dp(1), colors.outline)
            }
        }

        menuButtons.forEach { (btn, role) ->
            val (bgColor, textColor) = when (role) {
                MenuButtonRole.PRIMARY -> colors.primaryContainer to colors.onPrimaryContainer
                MenuButtonRole.TONAL -> colors.secondaryContainer to colors.onSecondaryContainer
                MenuButtonRole.ERROR -> colors.errorContainer to colors.onErrorContainer
                MenuButtonRole.MUTED -> colors.surfaceContainerHigh to colors.onSurfaceVariant
            }
            btn.setTextColor(textColor)
            btn.background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = 10f * density
            }
        }
    }

    override fun onShow() {
        cancelPendingLongPress()
        clearSelection()
        rootView?.requestLayout()

        val repo = repository
        val currentSig = repo?.prefs?.getStateSignature()
        val cacheEmpty = repo?.getCachedSections().isNullOrEmpty()
        if (sections.isEmpty() || cacheEmpty || currentSig != lastPrefsSignature) {
            loadApps(forceRefresh = cacheEmpty || currentSig != lastPrefsSignature)
        }
    }

    override fun onHide() {
        cancelPendingLongPress()
        closeQuickMenu()
        clearSelection()
    }

    override fun onExternalSlideEvent(action: Int, rawX: Float, rawY: Float): Boolean {
        if (action == MotionEvent.ACTION_DOWN && menuOverlay?.visibility == View.VISIBLE) {
            closeQuickMenu()
        }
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
        cancelPendingLongPress()
        closeQuickMenu()
        repository?.stopPackageMonitor()
        repository?.shutdown()
        repository = null
    }

    private fun loadApps(forceRefresh: Boolean) {
        previewBanner?.text = "正在加载已安装应用..."
        val repo = repository ?: return
        val signatureSnapshot = repo.prefs.getStateSignature()
        repo.loadAppsAsync(forceRefresh) { loaded ->
            lastPrefsSignature = signatureSnapshot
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

    private fun handleTouchFromPanel(event: MotionEvent): Boolean {
        val area = slideAreaView ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                localDownX = event.x
                localDownY = event.y
                longPressTriggered = false
                cancelPendingLongPress()

                handleLocalSlideEvent(MotionEvent.ACTION_DOWN, event.x, event.y)
                val pressedApp = highlightedApp
                if (pressedApp != null && !isPointOnRail(event.x)) {
                    val runnable = Runnable {
                        longPressRunnable = null
                        longPressTriggered = true
                        clearSelection()
                        rootView?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        showQuickMenu(pressedApp)
                    }
                    longPressRunnable = runnable
                    area.postDelayed(runnable, LONG_PRESS_TIMEOUT_MS)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (longPressTriggered) {
                    return true
                }
                if (longPressRunnable != null) {
                    val distance = hypot(event.x - localDownX, event.y - localDownY)
                    if (distance > touchSlop) {
                        cancelPendingLongPress()
                    }
                }
                return handleLocalSlideEvent(MotionEvent.ACTION_MOVE, event.x, event.y)
            }

            MotionEvent.ACTION_UP -> {
                cancelPendingLongPress()
                if (longPressTriggered) {
                    longPressTriggered = false
                    return true
                }
                return handleLocalSlideEvent(MotionEvent.ACTION_UP, event.x, event.y)
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelPendingLongPress()
                if (longPressTriggered) {
                    longPressTriggered = false
                    return true
                }
                return handleLocalSlideEvent(MotionEvent.ACTION_CANCEL, event.x, event.y)
            }
        }
        return false
    }

    private fun cancelPendingLongPress() {
        longPressRunnable?.let { runnable ->
            slideAreaView?.removeCallbacks(runnable)
        }
        longPressRunnable = null
    }

    private fun isPointOnRail(localX: Float): Boolean {
        val rail = alphabetRail ?: return false
        return localX >= rail.left - 6f * density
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
        previewBanner?.text = if (letter == AppRepository.STAR_SECTION) {
            "[★] 置顶与常用 · 左滑选应用，松手关闭"
        } else {
            "[$letter] 分类 · 左滑选具体应用，松手关闭"
        }
        previewBanner?.setTextColor(c.onSecondaryContainer)
        (previewBanner?.background as? GradientDrawable)?.setColor(c.secondaryContainer)
    }

    private fun resetBannerText() {
        val c = colors ?: return
        val total = sections
            .filter { it.letter != AppRepository.STAR_SECTION }
            .sumOf { it.apps.size }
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
        val letters = alphabetRail?.getLetters() ?: InitialLetterResolver.LETTERS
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

        private fun itemKey(entry: AppEntry): String =
            "${entry.initial}|${entry.packageName}/${entry.activityName}"

        fun applyTheme(newColors: MonetColors) {
            palette = newColors
            notifyDataSetChanged()
        }

        fun submit(newItems: List<ListItem>) {
            items = newItems.toList()
            notifyDataSetChanged()
        }

        fun setHighlighted(entry: AppEntry?) {
            val newKey = entry?.let { itemKey(it) }
            if (currentHighlightedKey == newKey) return
            val oldKey = currentHighlightedKey
            currentHighlightedKey = newKey

            items.forEachIndexed { index, item ->
                if (item is ListItem.App) {
                    val key = itemKey(item.entry)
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

                val tag = TextView(parent.context).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                    setPadding(dp(5), dp(1), dp(5), dp(1))
                    visibility = View.GONE
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginStart = dp(4)
                    }
                }

                val badge = TextView(parent.context).apply {
                    text = "松手打开"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                    visibility = View.GONE
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginStart = dp(6)
                    }
                }

                row.addView(icon)
                row.addView(label)
                row.addView(tag)
                row.addView(badge)
                AppVH(row, icon, label, tag, badge)
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = items[position]) {
                is ListItem.Header -> {
                    val vh = holder as HeaderVH
                    vh.title.text = if (item.letter == AppRepository.STAR_SECTION) {
                        "★ 置顶与常用 (${item.count})"
                    } else {
                        "${item.letter} (${item.count})"
                    }
                    vh.title.setTextColor(palette.primary)
                }

                is ListItem.App -> {
                    val vh = holder as AppVH
                    val entry = item.entry
                    vh.icon.setImageDrawable(entry.icon)
                    vh.label.text = entry.label

                    val selected = itemKey(entry) == currentHighlightedKey
                    vh.label.setTextColor(
                        if (selected) palette.onPrimaryContainer else palette.onSurface
                    )

                    if (!selected && entry.isPinned) {
                        vh.tag.text = "★"
                        vh.tag.setTextColor(palette.primary)
                        vh.tag.background = null
                        vh.tag.visibility = View.VISIBLE
                    } else if (!selected && entry.isFrequent && entry.initial == AppRepository.STAR_SECTION) {
                        vh.tag.text = "常用"
                        vh.tag.setTextColor(palette.onSecondaryContainer)
                        vh.tag.background = GradientDrawable().apply {
                            setColor(palette.secondaryContainer)
                            cornerRadius = 6f * density
                        }
                        vh.tag.visibility = View.VISIBLE
                    } else {
                        vh.tag.visibility = View.GONE
                    }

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
            val tag: TextView,
            val badge: TextView
        ) : RecyclerView.ViewHolder(row)
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_APP = 1
        private const val LONG_PRESS_TIMEOUT_MS = 450L
    }
}
