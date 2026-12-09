package com.ouo.launcher.module.snippets

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.ouo.launcher.core.OverlayHostContext
import com.ouo.launcher.core.OverlayModule
import com.ouo.launcher.theme.MonetColors
import com.ouo.launcher.theme.MonetTheme

/**
 * Floating snippets and clipboard history module themed with Material You Monet colors.
 */
class SnippetsModule : OverlayModule {

    override val id: String = MODULE_ID
    override val title: String = "常用文本"
    override val requiresFocus: Boolean = true

    private enum class Tab {
        SNIPPETS, HISTORY
    }

    private enum class ButtonRole {
        PRIMARY, SECONDARY, TONAL, ERROR
    }

    private var host: OverlayHostContext? = null
    private var appContextRef: Context? = null
    private var clipboardManager: ClipboardManager? = null
    private var store: SnippetStore? = null

    private var tabContainer: LinearLayout? = null
    private var snippetsTabBtn: TextView? = null
    private var historyTabBtn: TextView? = null

    private var snippetsPage: LinearLayout? = null
    private var historyPage: LinearLayout? = null

    private var categoryChipsRow: LinearLayout? = null
    private var addCategoryRow: LinearLayout? = null
    private var newCategoryEdit: EditText? = null
    private var manageCategoryBar: LinearLayout? = null
    private var manageCategoryLabel: TextView? = null
    private var renameCategoryEdit: EditText? = null

    private var snippetsHintView: TextView? = null
    private var snippetsScrollView: ScrollView? = null
    private var snippetFormContainer: LinearLayout? = null
    private var snippetFormTitleView: TextView? = null
    private var snippetTitleEdit: EditText? = null
    private var formCategoryChipsRow: LinearLayout? = null
    private var snippetContentEdit: EditText? = null
    private var snippetCardsContainer: LinearLayout? = null

    private var historyCardsContainer: LinearLayout? = null

    private val labels = mutableListOf<TextView>()
    private val editTexts = mutableListOf<EditText>()
    private val themedButtons = mutableListOf<Pair<TextView, ButtonRole>>()

    private var currentTab: Tab = Tab.SNIPPETS
    private var categories: List<SnippetCategory> = emptyList()
    private var snippets: List<SnippetItem> = emptyList()
    private var historyItems: List<ClipboardHistoryItem> = emptyList()

    private var selectedCategoryId: String? = null
    private var managingCategoryId: String? = null
    private var editingSnippetId: String? = null
    private var formCategoryId: String = ""
    private var expandedSnippetId: String? = null
    private var expandedHistoryId: String? = null

    private var density = 1f
    private var colors: MonetColors? = null

    override fun createView(context: Context, host: OverlayHostContext): View {
        this.host = host
        this.appContextRef = context
        this.clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        this.store = SnippetStore(context)
        this.density = context.resources.displayMetrics.density
        val palette = MonetTheme.resolve(context).also { colors = it }

        labels.clear()
        editTexts.clear()
        themedButtons.clear()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }

        // Top segmented tab switcher
        val tabs = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        tabContainer = tabs

        val tabSnippets = TextView(context).apply {
            text = "常用短语"
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            setOnClickListener { switchTab(Tab.SNIPPETS) }
        }
        snippetsTabBtn = tabSnippets

        val tabHistory = TextView(context).apply {
            text = "剪贴板历史 (0)"
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            setOnClickListener { switchTab(Tab.HISTORY) }
        }
        historyTabBtn = tabHistory

        tabs.addView(tabSnippets, weightLp(1f, marginEnd = dp(3)))
        tabs.addView(tabHistory, weightLp(1f))
        root.addView(tabs, matchWrapLp(bottom = dp(8)))

        val snippetsContainer = buildSnippetsPage(context)
        snippetsPage = snippetsContainer
        root.addView(snippetsContainer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val historyContainer = buildHistoryPage(context)
        historyPage = historyContainer
        root.addView(historyContainer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        reloadAllData()
        switchTab(Tab.SNIPPETS)
        onThemeChanged(palette)
        return root
    }

    override fun onShow() {
        expandedSnippetId = null
        expandedHistoryId = null
        reloadAllData()
        updateTabUI()
        renderCategoryBar()
        renderFormCategoryChips()
        renderSnippetCards()
        renderHistoryCards()
    }

    override fun onHide() {
        expandedSnippetId = null
        expandedHistoryId = null
        closeAllInlineForms()
        hideKeyboard()
    }

    override fun onWindowFocusGained() {
        val text = readClipboardText(silent = true) ?: return
        val currentStore = store ?: return
        val changed = currentStore.recordClipboard(text)
        if (changed || historyItems.isEmpty()) {
            historyItems = currentStore.loadHistory()
            updateHistoryTabTitle()
            if (currentTab == Tab.HISTORY) {
                renderHistoryCards()
            }
        }
    }

    override fun onThemeChanged(colors: MonetColors) {
        this.colors = colors

        tabContainer?.background = GradientDrawable().apply {
            setColor(colors.surfaceContainer)
            cornerRadius = 11f * density
            setStroke(dp(1), colors.outlineVariant)
        }
        updateTabStyles()

        addCategoryRow?.background = GradientDrawable().apply {
            setColor(colors.surfaceContainerHigh)
            cornerRadius = 10f * density
            setStroke(dp(1), colors.primary)
        }
        manageCategoryBar?.background = GradientDrawable().apply {
            setColor(colors.surfaceContainerHigh)
            cornerRadius = 10f * density
            setStroke(dp(1), colors.secondary)
        }
        manageCategoryLabel?.setTextColor(colors.secondary)

        snippetsHintView?.setTextColor(colors.onSurfaceVariant)

        snippetFormContainer?.background = GradientDrawable().apply {
            setColor(colors.surfaceContainerHigh)
            cornerRadius = 12f * density
            setStroke(dp(1), colors.primary)
        }
        snippetFormTitleView?.setTextColor(colors.primary)

        labels.forEach { it.setTextColor(colors.onSurfaceVariant) }

        editTexts.forEach { edit ->
            edit.setTextColor(colors.onSurface)
            edit.setHintTextColor(colors.onSurfaceMuted)
            edit.background = GradientDrawable().apply {
                setColor(colors.surface)
                cornerRadius = 9f * density
                setStroke(dp(1), colors.outlineVariant)
            }
        }

        themedButtons.forEach { (btn, role) ->
            styleButton(btn, role, colors)
        }

        renderCategoryBar()
        renderFormCategoryChips()
        renderSnippetCards()
        renderHistoryCards()
    }

    private fun buildSnippetsPage(context: Context): LinearLayout {
        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        // 1. Horizontal category bar
        val categoryScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val catRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        categoryChipsRow = catRow
        categoryScroll.addView(catRow)
        page.addView(categoryScroll, matchWrapLp(bottom = dp(6)))

        // Inline add-category row
        val addCatBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(8), dp(7), dp(8), dp(7))
        }
        val catInput = createSingleLineEditText(context, "新分类名称")
        newCategoryEdit = catInput
        addCatBar.addView(catInput, weightLp(1f, marginEnd = dp(5)))
        addCatBar.addView(
            createActionButton(context, "添加", ButtonRole.PRIMARY) { submitAddCategory() },
            wrapLp(marginEnd = dp(4))
        )
        addCatBar.addView(
            createActionButton(context, "取消", ButtonRole.TONAL) { closeAddCategoryRow() },
            wrapLp()
        )
        addCategoryRow = addCatBar
        page.addView(addCatBar, matchWrapLp(bottom = dp(6)))

        // Inline manage-category bar (triggered by long-press on a category chip)
        val manageBar = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(8), dp(7), dp(8), dp(7))
        }
        val manageLabel = TextView(context).apply {
            text = "管理分类"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        manageCategoryLabel = manageLabel
        manageBar.addView(manageLabel, matchWrapLp(bottom = dp(5)))

        val renameInput = createSingleLineEditText(context, "输入新的分类名称")
        renameCategoryEdit = renameInput
        manageBar.addView(renameInput, matchWrapLp(bottom = dp(6)))

        val manageBtnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        manageBtnRow.addView(
            createActionButton(context, "重命名", ButtonRole.PRIMARY) { submitRenameCategory() },
            weightLp(1f, marginEnd = dp(5))
        )
        manageBtnRow.addView(
            createActionButton(context, "删除", ButtonRole.ERROR) { submitDeleteCategory() },
            weightLp(0.85f, marginEnd = dp(5))
        )
        manageBtnRow.addView(
            createActionButton(context, "取消", ButtonRole.TONAL) { closeManageCategoryBar() },
            weightLp(0.75f)
        )
        manageBar.addView(manageBtnRow, matchWrapLp())
        manageCategoryBar = manageBar
        page.addView(manageBar, matchWrapLp(bottom = dp(6)))

        // 2. Action bar
        val actionBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val hint = TextView(context).apply {
            text = "点击复制 · 长按管理"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        snippetsHintView = hint
        actionBar.addView(hint, weightLp(1f, marginEnd = dp(6)))
        actionBar.addView(
            createActionButton(context, "+ 新增短语", ButtonRole.PRIMARY) {
                openSnippetFormForAdd()
            },
            wrapLp()
        )
        page.addView(actionBar, matchWrapLp(bottom = dp(6)))

        // 3 & 4. Scrollable form + snippet cards
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        snippetsScrollView = scroll

        val scrollContent = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val form = buildSnippetForm(context)
        snippetFormContainer = form
        scrollContent.addView(form, matchWrapLp(bottom = dp(8)))

        val cardsBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        snippetCardsContainer = cardsBox
        scrollContent.addView(cardsBox, matchWrapLp())

        scroll.addView(scrollContent)
        page.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        return page
    }

    private fun buildSnippetForm(context: Context): LinearLayout {
        val form = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        val formTitle = TextView(context).apply {
            text = "新增短语"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
        }
        snippetFormTitleView = formTitle
        form.addView(formTitle, matchWrapLp(bottom = dp(6)))

        form.addView(createLabel(context, "标题"), matchWrapLp(bottom = dp(3)))
        val titleInput = createSingleLineEditText(context, "例如：常用收货地址")
        snippetTitleEdit = titleInput
        form.addView(titleInput, matchWrapLp(bottom = dp(6)))

        form.addView(createLabel(context, "分类"), matchWrapLp(bottom = dp(3)))
        val catScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val catRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        formCategoryChipsRow = catRow
        catScroll.addView(catRow)
        form.addView(catScroll, matchWrapLp(bottom = dp(6)))

        form.addView(createLabel(context, "内容"), matchWrapLp(bottom = dp(3)))
        val contentInput = createMultiLineEditText(context, "输入要快速复制的短语或模板...", minLines = 2)
        snippetContentEdit = contentInput
        form.addView(contentInput, matchWrapLp(bottom = dp(8)))

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        btnRow.addView(
            createActionButton(context, "保存", ButtonRole.PRIMARY) { saveSnippetForm() },
            weightLp(1f, marginEnd = dp(6))
        )
        btnRow.addView(
            createActionButton(context, "取消", ButtonRole.TONAL) { closeSnippetForm() },
            weightLp(0.75f)
        )
        form.addView(btnRow, matchWrapLp())

        return form
    }

    private fun buildHistoryPage(context: Context): LinearLayout {
        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }

        val actionBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actionBar.addView(
            createActionButton(context, "立即采集", ButtonRole.PRIMARY) { captureClipboardNow() },
            weightLp(1f, marginEnd = dp(6))
        )
        actionBar.addView(
            createActionButton(context, "清空非置顶", ButtonRole.ERROR) { clearUnpinnedHistory() },
            weightLp(1f)
        )
        page.addView(actionBar, matchWrapLp(bottom = dp(8)))

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val cardsBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        historyCardsContainer = cardsBox
        scroll.addView(cardsBox)
        page.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        return page
    }

    private fun switchTab(tab: Tab) {
        if (currentTab != tab) {
            hideKeyboard()
            if (tab == Tab.HISTORY) {
                closeAllInlineForms()
            }
        }
        currentTab = tab
        updateTabUI()
        if (tab == Tab.SNIPPETS) {
            renderCategoryBar()
            renderSnippetCards()
        } else {
            historyItems = store?.loadHistory().orEmpty()
            updateHistoryTabTitle()
            renderHistoryCards()
        }
    }

    private fun updateTabUI() {
        snippetsPage?.visibility = if (currentTab == Tab.SNIPPETS) View.VISIBLE else View.GONE
        historyPage?.visibility = if (currentTab == Tab.HISTORY) View.VISIBLE else View.GONE
        updateHistoryTabTitle()
        updateTabStyles()
    }

    private fun updateHistoryTabTitle() {
        historyTabBtn?.text = "剪贴板历史 (${historyItems.size})"
    }

    private fun updateTabStyles() {
        val c = colors ?: return
        styleSegmentTab(snippetsTabBtn, currentTab == Tab.SNIPPETS, c)
        styleSegmentTab(historyTabBtn, currentTab == Tab.HISTORY, c)
    }

    private fun styleSegmentTab(tab: TextView?, active: Boolean, c: MonetColors) {
        tab ?: return
        tab.setTextColor(if (active) c.onPrimary else c.onSurfaceVariant)
        tab.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
        tab.background = GradientDrawable().apply {
            setColor(if (active) c.primary else android.graphics.Color.TRANSPARENT)
            cornerRadius = 8f * density
        }
    }

    private fun reloadAllData() {
        val currentStore = store ?: return
        categories = currentStore.loadCategories()
        if (selectedCategoryId != null && categories.none { it.id == selectedCategoryId }) {
            selectedCategoryId = null
        }
        snippets = currentStore.loadSnippets(selectedCategoryId)
        historyItems = currentStore.loadHistory()
    }

    private fun reloadSnippets() {
        snippets = store?.loadSnippets(selectedCategoryId).orEmpty()
        renderSnippetCards()
    }

    private fun renderCategoryBar() {
        val row = categoryChipsRow ?: return
        val context = appContextRef ?: return
        val c = colors ?: MonetTheme.resolve(context)
        row.removeAllViews()

        // "全部" chip
        row.addView(
            createCategoryChip(
                context = context,
                label = "全部",
                active = selectedCategoryId == null,
                managing = false,
                c = c,
                onClick = {
                    selectedCategoryId = null
                    expandedSnippetId = null
                    renderCategoryBar()
                    reloadSnippets()
                }
            ),
            pillLp()
        )

        // Category chips
        categories.forEach { cat ->
            val isSelected = selectedCategoryId == cat.id
            val isManaging = managingCategoryId == cat.id && manageCategoryBar?.visibility == View.VISIBLE
            row.addView(
                createCategoryChip(
                    context = context,
                    label = cat.name,
                    active = isSelected,
                    managing = isManaging,
                    c = c,
                    onClick = {
                        selectedCategoryId = cat.id
                        expandedSnippetId = null
                        renderCategoryBar()
                        reloadSnippets()
                    },
                    onLongClick = {
                        toggleManageCategoryBar(cat)
                    }
                ),
                pillLp()
            )
        }

        // "+ 分类" button
        val addCatOpen = addCategoryRow?.visibility == View.VISIBLE
        val addChip = TextView(context).apply {
            text = "+ 分类"
            setTextColor(if (addCatOpen) c.onSecondary else c.secondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(9), dp(5), dp(9), dp(5))
            background = GradientDrawable().apply {
                setColor(if (addCatOpen) c.secondary else MonetTheme.withAlpha(c.secondaryContainer, 180))
                cornerRadius = 11f * density
                setStroke(dp(1), c.secondary)
            }
            setOnClickListener { toggleAddCategoryRow() }
        }
        row.addView(addChip, pillLp(marginEnd = 0))
    }

    private fun createCategoryChip(
        context: Context,
        label: String,
        active: Boolean,
        managing: Boolean,
        c: MonetColors,
        onClick: () -> Unit,
        onLongClick: (() -> Unit)? = null
    ): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(
                when {
                    active -> c.onPrimaryContainer
                    managing -> c.onSecondaryContainer
                    else -> c.onSurfaceVariant
                }
            )
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
            setPadding(dp(9), dp(5), dp(9), dp(5))
            background = GradientDrawable().apply {
                setColor(
                    when {
                        active -> c.primaryContainer
                        managing -> c.secondaryContainer
                        else -> c.surfaceContainerHigh
                    }
                )
                cornerRadius = 11f * density
                when {
                    managing -> setStroke(dp(1), c.secondary)
                    active -> setStroke(dp(1), c.primary)
                }
            }
            setOnClickListener { onClick() }
            if (onLongClick != null) {
                setOnLongClickListener {
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onLongClick()
                    true
                }
            }
        }
    }

    private fun toggleAddCategoryRow() {
        val bar = addCategoryRow ?: return
        if (bar.visibility == View.VISIBLE) {
            closeAddCategoryRow()
        } else {
            closeManageCategoryBar()
            newCategoryEdit?.setText("")
            bar.visibility = View.VISIBLE
            renderCategoryBar()
            bar.post { newCategoryEdit?.requestFocus() }
        }
    }

    private fun closeAddCategoryRow() {
        addCategoryRow?.visibility = View.GONE
        newCategoryEdit?.setText("")
        hideKeyboard()
        renderCategoryBar()
    }

    private fun submitAddCategory() {
        val name = newCategoryEdit?.text?.toString().orEmpty()
        val currentStore = store ?: return
        val created = currentStore.addCategory(name)
        if (created == null) {
            host?.showToast("分类名不能为空或与现有分类重复")
            return
        }
        closeAddCategoryRow()
        categories = currentStore.loadCategories()
        selectedCategoryId = created.id
        renderCategoryBar()
        renderFormCategoryChips()
        reloadSnippets()
        host?.showToast("已添加分类：${created.name}")
    }

    private fun toggleManageCategoryBar(cat: SnippetCategory) {
        val bar = manageCategoryBar ?: return
        if (bar.visibility == View.VISIBLE && managingCategoryId == cat.id) {
            closeManageCategoryBar()
            return
        }
        closeAddCategoryRow()
        managingCategoryId = cat.id
        manageCategoryLabel?.text = "管理分类：${cat.name}"
        renameCategoryEdit?.setText(cat.name)
        bar.visibility = View.VISIBLE
        renderCategoryBar()
        bar.post {
            renameCategoryEdit?.requestFocus()
            renameCategoryEdit?.setSelection(cat.name.length)
        }
    }

    private fun closeManageCategoryBar() {
        managingCategoryId = null
        manageCategoryBar?.visibility = View.GONE
        renameCategoryEdit?.setText("")
        hideKeyboard()
        renderCategoryBar()
    }

    private fun submitRenameCategory() {
        val catId = managingCategoryId ?: return
        val newName = renameCategoryEdit?.text?.toString().orEmpty()
        val currentStore = store ?: return
        if (!currentStore.renameCategory(catId, newName)) {
            host?.showToast("重命名失败：名称不能为空或重复")
            return
        }
        closeManageCategoryBar()
        categories = currentStore.loadCategories()
        renderCategoryBar()
        renderFormCategoryChips()
        reloadSnippets()
        host?.showToast("已重命名分类：${newName.trim()}")
    }

    private fun submitDeleteCategory() {
        val catId = managingCategoryId ?: return
        val currentStore = store ?: return
        val catName = categories.firstOrNull { it.id == catId }?.name.orEmpty()
        if (!currentStore.deleteCategory(catId)) {
            closeManageCategoryBar()
            return
        }
        if (selectedCategoryId == catId) {
            selectedCategoryId = null
        }
        if (formCategoryId == catId) {
            formCategoryId = ""
        }
        closeManageCategoryBar()
        categories = currentStore.loadCategories()
        renderCategoryBar()
        renderFormCategoryChips()
        reloadSnippets()
        host?.showToast("已删除分类：$catName（短语已移至未分类）")
    }

    private fun renderFormCategoryChips() {
        val row = formCategoryChipsRow ?: return
        val context = appContextRef ?: return
        val c = colors ?: MonetTheme.resolve(context)
        row.removeAllViews()

        val options = listOf(SnippetCategory(id = "", name = "未分类")) + categories
        options.forEachIndexed { idx, cat ->
            val active = formCategoryId == cat.id
            val chip = TextView(context).apply {
                text = cat.name
                setTextColor(if (active) c.onPrimaryContainer else c.onSurfaceVariant)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
                setPadding(dp(9), dp(5), dp(9), dp(5))
                background = GradientDrawable().apply {
                    setColor(if (active) c.primaryContainer else c.surface)
                    cornerRadius = 9f * density
                    setStroke(dp(1), if (active) c.primary else c.outlineVariant)
                }
                setOnClickListener {
                    formCategoryId = cat.id
                    renderFormCategoryChips()
                }
            }
            row.addView(chip, pillLp(marginEnd = if (idx < options.lastIndex) dp(5) else 0))
        }
    }

    private fun openSnippetFormForAdd(prefillContent: String = "") {
        closeAddCategoryRow()
        closeManageCategoryBar()
        editingSnippetId = null
        expandedSnippetId = null
        snippetFormTitleView?.text = "新增短语"
        snippetTitleEdit?.setText("")
        snippetContentEdit?.setText(prefillContent)
        formCategoryId = selectedCategoryId ?: ""
        showSnippetForm(focusContentFirst = false)
    }

    private fun openSnippetFormForEdit(item: SnippetItem) {
        closeAddCategoryRow()
        closeManageCategoryBar()
        editingSnippetId = item.id
        expandedSnippetId = null
        snippetFormTitleView?.text = "编辑短语"
        snippetTitleEdit?.setText(item.title)
        snippetContentEdit?.setText(item.content)
        formCategoryId = if (categories.any { it.id == item.categoryId }) item.categoryId else ""
        showSnippetForm(focusContentFirst = false)
    }

    private fun showSnippetForm(focusContentFirst: Boolean) {
        renderFormCategoryChips()
        snippetFormContainer?.visibility = View.VISIBLE
        renderSnippetCards()
        snippetsScrollView?.post {
            snippetsScrollView?.smoothScrollTo(0, 0)
            if (focusContentFirst) {
                snippetContentEdit?.requestFocus()
            } else {
                snippetTitleEdit?.requestFocus()
            }
        }
    }

    private fun closeSnippetForm() {
        editingSnippetId = null
        snippetFormContainer?.visibility = View.GONE
        hideKeyboard()
    }

    private fun closeAllInlineForms() {
        addCategoryRow?.visibility = View.GONE
        manageCategoryBar?.visibility = View.GONE
        managingCategoryId = null
        snippetFormContainer?.visibility = View.GONE
        editingSnippetId = null
    }

    private fun saveSnippetForm() {
        val cleanTitle = snippetTitleEdit?.text?.toString()?.trim().orEmpty()
        val rawContent = snippetContentEdit?.text?.toString().orEmpty()
        if (cleanTitle.isEmpty()) {
            host?.showToast("请输入短语标题")
            return
        }
        if (rawContent.isBlank()) {
            host?.showToast("请输入短语内容")
            return
        }

        val currentStore = store ?: return
        val editId = editingSnippetId
        if (editId == null) {
            currentStore.addSnippet(cleanTitle, rawContent, formCategoryId)
            host?.showToast("已保存：$cleanTitle")
        } else {
            if (!currentStore.updateSnippet(editId, cleanTitle, rawContent, formCategoryId)) {
                currentStore.addSnippet(cleanTitle, rawContent, formCategoryId)
            }
            host?.showToast("已更新：$cleanTitle")
        }

        closeSnippetForm()
        reloadSnippets()
    }

    private fun renderSnippetCards() {
        val container = snippetCardsContainer ?: return
        val context = appContextRef ?: return
        val c = colors ?: MonetTheme.resolve(context)
        container.removeAllViews()

        if (snippets.isEmpty()) {
            val emptyView = TextView(context).apply {
                text = "暂无短语，点击“+ 新增短语”创建"
                gravity = Gravity.CENTER
                setTextColor(c.onSurfaceVariant)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dp(12), dp(24), dp(12), dp(24))
            }
            container.addView(emptyView, matchWrapLp())
            return
        }

        val categoryNameMap = categories.associate { it.id to it.name }
        snippets.forEachIndexed { index, item ->
            val card = buildSnippetCard(context, item, categoryNameMap[item.categoryId], c)
            val bottomMargin = if (index < snippets.lastIndex) dp(7) else dp(2)
            container.addView(card, matchWrapLp(bottom = bottomMargin))
        }
    }

    private fun buildSnippetCard(
        context: Context,
        item: SnippetItem,
        categoryName: String?,
        c: MonetColors
    ): View {
        val isExpanded = expandedSnippetId == item.id

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = GradientDrawable().apply {
                setColor(c.surfaceContainer)
                cornerRadius = 12f * density
                setStroke(dp(1), if (isExpanded) c.primary else c.outlineVariant)
            }
            setOnClickListener {
                copyTextToClipboard(item.content)
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                host?.showToast("已复制：${item.title}")
            }
            setOnLongClickListener {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                expandedSnippetId = if (isExpanded) null else item.id
                renderSnippetCards()
                true
            }
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        if (item.pinned) {
            val starView = TextView(context).apply {
                text = "★"
                setTextColor(c.primary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, Typeface.BOLD)
            }
            headerRow.addView(starView, wrapLp(marginEnd = dp(4)))
        }

        val titleView = TextView(context).apply {
            text = item.title
            setTextColor(c.onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        headerRow.addView(titleView, weightLp(1f, marginEnd = dp(6)))

        val tagText = categoryName ?: "未分类"
        val tagBg = if (categoryName != null) c.secondaryContainer else c.surfaceVariant
        val tagFg = if (categoryName != null) c.onSecondaryContainer else c.onSurfaceVariant
        val tagBadge = TextView(context).apply {
            text = tagText
            setTextColor(tagFg)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
            setPadding(dp(6), dp(2), dp(6), dp(2))
            background = GradientDrawable().apply {
                setColor(tagBg)
                cornerRadius = 6f * density
            }
        }
        headerRow.addView(tagBadge, wrapLp())
        card.addView(headerRow, matchWrapLp())

        val previewView = TextView(context).apply {
            text = item.content
            setTextColor(c.onSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        card.addView(previewView, matchWrapLp().apply { topMargin = dp(4) })

        if (isExpanded) {
            val actionBar = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val pinBtn = createInlineCardButton(
                context = context,
                label = if (item.pinned) "取消置顶" else "置顶",
                bgColor = c.primaryContainer,
                fgColor = c.onPrimaryContainer
            ) {
                if (store?.toggleSnippetPin(item.id) == true) {
                    expandedSnippetId = null
                    reloadSnippets()
                    host?.showToast(if (item.pinned) "已取消置顶" else "已置顶：${item.title}")
                }
            }

            val editBtn = createInlineCardButton(
                context = context,
                label = "编辑",
                bgColor = c.secondaryContainer,
                fgColor = c.onSecondaryContainer
            ) {
                openSnippetFormForEdit(item)
            }

            val deleteBtn = createInlineCardButton(
                context = context,
                label = "删除",
                bgColor = c.errorContainer,
                fgColor = c.onErrorContainer
            ) {
                if (store?.deleteSnippet(item.id) == true) {
                    if (editingSnippetId == item.id) {
                        closeSnippetForm()
                    }
                    expandedSnippetId = null
                    reloadSnippets()
                    host?.showToast("已删除：${item.title}")
                }
            }

            actionBar.addView(pinBtn, weightLp(1.1f, marginEnd = dp(5)))
            actionBar.addView(editBtn, weightLp(0.9f, marginEnd = dp(5)))
            actionBar.addView(deleteBtn, weightLp(0.9f))
            card.addView(actionBar, matchWrapLp().apply { topMargin = dp(8) })
        }

        return card
    }

    private fun renderHistoryCards() {
        val container = historyCardsContainer ?: return
        val context = appContextRef ?: return
        val c = colors ?: MonetTheme.resolve(context)
        container.removeAllViews()

        if (historyItems.isEmpty()) {
            val emptyView = TextView(context).apply {
                text = "暂无剪贴板历史，点击“立即采集”或切回面板自动记录"
                gravity = Gravity.CENTER
                setTextColor(c.onSurfaceVariant)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dp(12), dp(24), dp(12), dp(24))
            }
            container.addView(emptyView, matchWrapLp())
            return
        }

        historyItems.forEachIndexed { index, item ->
            val card = buildHistoryCard(context, item, c)
            val bottomMargin = if (index < historyItems.lastIndex) dp(7) else dp(2)
            container.addView(card, matchWrapLp(bottom = bottomMargin))
        }
    }

    private fun buildHistoryCard(
        context: Context,
        item: ClipboardHistoryItem,
        c: MonetColors
    ): View {
        val isExpanded = expandedHistoryId == item.id

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = GradientDrawable().apply {
                setColor(c.surfaceContainer)
                cornerRadius = 12f * density
                setStroke(dp(1), if (isExpanded) c.primary else c.outlineVariant)
            }
            setOnClickListener {
                copyTextToClipboard(item.content)
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                host?.showToast("已复制到剪贴板")
            }
            setOnLongClickListener {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                expandedHistoryId = if (isExpanded) null else item.id
                renderHistoryCards()
                true
            }
        }

        val contentView = TextView(context).apply {
            text = item.content
            setTextColor(c.onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
        }
        card.addView(contentView, matchWrapLp())

        val metaRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        if (item.pinned) {
            val pinTag = TextView(context).apply {
                text = "★ 置顶"
                setTextColor(c.primary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                setTypeface(null, Typeface.BOLD)
            }
            metaRow.addView(pinTag, wrapLp(marginEnd = dp(6)))
        }

        val metaText = TextView(context).apply {
            text = "${item.content.length} 字符 · ${formatRelativeTime(item.capturedAt)}"
            setTextColor(c.onSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        metaRow.addView(metaText, weightLp(1f))
        card.addView(metaRow, matchWrapLp().apply { topMargin = dp(5) })

        if (isExpanded) {
            val actionBar = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val pinBtn = createInlineCardButton(
                context = context,
                label = if (item.pinned) "取消置顶" else "置顶",
                bgColor = c.primaryContainer,
                fgColor = c.onPrimaryContainer
            ) {
                if (store?.toggleHistoryPin(item.id) == true) {
                    expandedHistoryId = null
                    historyItems = store?.loadHistory().orEmpty()
                    updateHistoryTabTitle()
                    renderHistoryCards()
                    host?.showToast(if (item.pinned) "已取消置顶" else "已置顶该条历史")
                }
            }

            val saveBtn = createInlineCardButton(
                context = context,
                label = "存为短语",
                bgColor = c.secondaryContainer,
                fgColor = c.onSecondaryContainer
            ) {
                expandedHistoryId = null
                switchTab(Tab.SNIPPETS)
                openSnippetFormForAdd(prefillContent = item.content)
            }

            val deleteBtn = createInlineCardButton(
                context = context,
                label = "删除",
                bgColor = c.errorContainer,
                fgColor = c.onErrorContainer
            ) {
                if (store?.deleteHistory(item.id) == true) {
                    expandedHistoryId = null
                    historyItems = store?.loadHistory().orEmpty()
                    updateHistoryTabTitle()
                    renderHistoryCards()
                    host?.showToast("已删除该条历史")
                }
            }

            actionBar.addView(pinBtn, weightLp(1f, marginEnd = dp(5)))
            actionBar.addView(saveBtn, weightLp(1.1f, marginEnd = dp(5)))
            actionBar.addView(deleteBtn, weightLp(0.8f))
            card.addView(actionBar, matchWrapLp().apply { topMargin = dp(8) })
        }

        return card
    }

    private fun captureClipboardNow() {
        val text = readClipboardText(silent = false) ?: return
        val currentStore = store ?: return
        val changed = currentStore.recordClipboard(text)
        historyItems = currentStore.loadHistory()
        updateHistoryTabTitle()
        renderHistoryCards()
        host?.showToast(if (changed) "已采集剪贴板内容" else "该内容已在历史记录最新位置")
    }

    private fun clearUnpinnedHistory() {
        val currentStore = store ?: return
        val removed = currentStore.clearUnpinnedHistory()
        expandedHistoryId = null
        historyItems = currentStore.loadHistory()
        updateHistoryTabTitle()
        renderHistoryCards()
        if (removed > 0) {
            host?.showToast("已清空 $removed 条非置顶历史")
        } else {
            host?.showToast("没有可清空的非置顶历史")
        }
    }

    private fun readClipboardText(silent: Boolean): String? {
        val cm = clipboardManager ?: return null
        if (!cm.hasPrimaryClip()) {
            if (!silent) host?.showToast("剪贴板为空或当前未获得读取焦点")
            return null
        }
        val desc = cm.primaryClipDescription
        val hasTextMime = desc != null && (
            desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
                desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
            )
        val hasImageMime = desc != null && (0 until desc.mimeTypeCount).any {
            desc.getMimeType(it).startsWith("image/", ignoreCase = true)
        }
        // Skip image-only clipboard entries before accessing primaryClip to avoid cross-app URI reads.
        if (hasImageMime && !hasTextMime) {
            if (!silent) host?.showToast("剪贴板为图片内容，已略过")
            return null
        }

        val clip = cm.primaryClip
        if (clip == null || clip.itemCount == 0) {
            if (!silent) host?.showToast("剪贴板为空或当前未获得读取焦点")
            return null
        }
        val item = clip.getItemAt(0)
        // Read in-memory text only; never call coerceToText(context) which opens external ContentProviders for URIs.
        val text = item?.text?.toString().orEmpty()
        if (text.isBlank()) {
            if (!silent) {
                val msg = if (item?.uri != null || hasImageMime) {
                    "剪贴板为图片或非文本内容，已略过"
                } else {
                    "剪贴板中没有文本内容"
                }
                host?.showToast(msg)
            }
            return null
        }
        return text
    }

    private fun copyTextToClipboard(text: String) {
        clipboardManager?.setPrimaryClip(ClipData.newPlainText("FloatingLauncher", text))
    }

    private fun formatRelativeTime(timestampMs: Long): String {
        val diff = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
        val minutes = diff / 60_000L
        if (minutes < 1L) return "刚刚"
        if (minutes < 60L) return "${minutes}分钟前"
        val hours = minutes / 60L
        if (hours < 24L) return "${hours}小时前"
        val days = hours / 24L
        return "${days}天前"
    }

    private fun hideKeyboard() {
        val ctx = appContextRef ?: return
        val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val focused = snippetsPage?.findFocus() ?: historyPage?.findFocus()
        if (focused != null) {
            imm?.hideSoftInputFromWindow(focused.windowToken, 0)
            focused.clearFocus()
        } else {
            val fallback = snippetTitleEdit ?: newCategoryEdit ?: renameCategoryEdit
            fallback?.windowToken?.let { token ->
                imm?.hideSoftInputFromWindow(token, 0)
            }
        }
    }

    private fun createLabel(context: Context, text: String): TextView {
        return TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }.also { labels.add(it) }
    }

    private fun createSingleLineEditText(context: Context, hint: String): EditText {
        return EditText(context).apply {
            this.hint = hint
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            isSingleLine = true
            setPadding(dp(9), dp(7), dp(9), dp(7))
        }.also { editTexts.add(it) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createMultiLineEditText(context: Context, hint: String, minLines: Int): EditText {
        return EditText(context).apply {
            this.hint = hint
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            this.minLines = minLines
            maxLines = 5
            gravity = Gravity.TOP or Gravity.START
            isVerticalScrollBarEnabled = true
            scrollBarStyle = View.SCROLLBARS_INSIDE_INSET
            overScrollMode = View.OVER_SCROLL_ALWAYS
            setPadding(dp(9), dp(7), dp(9), dp(7))
            setOnTouchListener { v, event ->
                val canScroll = v.canScrollVertically(1) || v.canScrollVertically(-1)
                if (canScroll) {
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        }

                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                }
                false
            }
        }.also { editTexts.add(it) }
    }

    private fun createActionButton(
        context: Context,
        label: String,
        role: ButtonRole,
        onClick: () -> Unit
    ): TextView {
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            maxLines = 1
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(9), dp(6), dp(9), dp(6))
            setOnClickListener { onClick() }
        }.also { themedButtons.add(it to role) }
    }

    private fun createInlineCardButton(
        context: Context,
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
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = 8f * density
            }
            setOnClickListener { onClick() }
        }
    }

    private fun styleButton(btn: TextView, role: ButtonRole, c: MonetColors) {
        val (bg, fg) = when (role) {
            ButtonRole.PRIMARY -> c.primary to c.onPrimary
            ButtonRole.SECONDARY -> c.secondary to c.onSecondary
            ButtonRole.TONAL -> c.surfaceContainerHigh to c.onSurface
            ButtonRole.ERROR -> c.errorContainer to c.onErrorContainer
        }
        btn.setTextColor(fg)
        btn.background = GradientDrawable().apply {
            setColor(bg)
            cornerRadius = 9f * density
        }
    }

    private fun pillLp(marginEnd: Int = dp(6)): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { this.marginEnd = marginEnd }
    }

    private fun matchWrapLp(bottom: Int = 0): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = bottom }
    }

    private fun wrapLp(marginEnd: Int = 0): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { this.marginEnd = marginEnd }
    }

    private fun weightLp(weight: Float, marginEnd: Int = 0): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight).apply {
            this.marginEnd = marginEnd
        }
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    companion object {
        const val MODULE_ID = "snippets"
    }
}
