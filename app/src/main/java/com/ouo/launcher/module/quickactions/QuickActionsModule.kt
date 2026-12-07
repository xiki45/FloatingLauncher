package com.ouo.launcher.module.quickactions

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.ouo.launcher.core.OverlayHostContext
import com.ouo.launcher.core.OverlayModule
import com.ouo.launcher.theme.MonetColors
import com.ouo.launcher.theme.MonetTheme

/**
 * Floating quick actions module for launching URL schemes, web URLs, and Intent URIs.
 */
class QuickActionsModule : OverlayModule {

    override val id: String = MODULE_ID
    override val title: String = "快捷方式"
    override val requiresFocus: Boolean = false

    private enum class ButtonRole {
        PRIMARY, SECONDARY, TONAL, ERROR
    }

    private var host: OverlayHostContext? = null
    private var appContextRef: Context? = null
    private var store: QuickActionStore? = null

    private var scrollView: ScrollView? = null
    private var hintView: TextView? = null
    private var formContainer: LinearLayout? = null
    private var formTitleView: TextView? = null
    private var nameEdit: EditText? = null
    private var targetEdit: EditText? = null
    private var cardsContainer: LinearLayout? = null

    private val typeChips = LinkedHashMap<QuickActionType, TextView>()
    private val formLabels = mutableListOf<TextView>()
    private val formEdits = mutableListOf<EditText>()
    private val themedButtons = mutableListOf<Pair<TextView, ButtonRole>>()

    private var actions: List<QuickAction> = emptyList()
    private var selectedType: QuickActionType = QuickActionType.URL_SCHEME
    private var editingActionId: String? = null
    private var expandedActionId: String? = null

    private var density = 1f
    private var colors: MonetColors? = null

    override fun createView(context: Context, host: OverlayHostContext): View {
        this.host = host
        this.appContextRef = context
        this.store = QuickActionStore(context)
        this.density = context.resources.displayMetrics.density
        val palette = MonetTheme.resolve(context).also { colors = it }

        typeChips.clear()
        formLabels.clear()
        formEdits.clear()
        themedButtons.clear()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }

        // Top action bar
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val hint = TextView(context).apply {
            text = "点击启动 · 长按编辑或删除"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        hintView = hint
        topBar.addView(hint, weightLp(1f, marginEnd = dp(6)))

        val addBtn = createActionButton(context, "+ 新增", ButtonRole.PRIMARY) {
            openFormForAdd()
        }
        topBar.addView(addBtn, wrapLp(marginEnd = dp(6)))

        val resetBtn = createActionButton(context, "重置", ButtonRole.TONAL) {
            resetToDefaults()
        }
        topBar.addView(resetBtn, wrapLp())

        root.addView(topBar, matchWrapLp(bottom = dp(8)))

        // Scrollable body containing inline form + cards list
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        scrollView = scroll

        val scrollContent = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val form = buildInlineForm(context)
        formContainer = form
        scrollContent.addView(form, matchWrapLp(bottom = dp(8)))

        val listBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        cardsContainer = listBox
        scrollContent.addView(listBox, matchWrapLp())

        scroll.addView(scrollContent)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        reloadActions()
        onThemeChanged(palette)
        return root
    }

    override fun onShow() {
        expandedActionId = null
        reloadActions()
        if (!isFormVisible()) {
            host?.setWindowFocusable(false)
        }
    }

    override fun onHide() {
        expandedActionId = null
        if (isFormVisible()) {
            closeForm()
        }
    }

    override fun onThemeChanged(colors: MonetColors) {
        this.colors = colors
        hintView?.setTextColor(colors.onSurfaceVariant)

        formContainer?.background = GradientDrawable().apply {
            setColor(colors.surfaceContainerHigh)
            cornerRadius = 12f * density
            setStroke(dp(1), colors.primary)
        }
        formTitleView?.setTextColor(colors.primary)
        formLabels.forEach { it.setTextColor(colors.onSurfaceVariant) }

        formEdits.forEach { edit ->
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

        updateTypeChipStyles()
        renderCards()
    }

    private fun buildInlineForm(context: Context): LinearLayout {
        val form = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        val formTitle = TextView(context).apply {
            text = "新增快捷方式"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
        }
        formTitleView = formTitle
        form.addView(formTitle, matchWrapLp(bottom = dp(6)))

        form.addView(createFormLabel(context, "名称"), matchWrapLp(bottom = dp(3)))
        val nameInput = EditText(context).apply {
            hint = "例如：微信扫一扫"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            isSingleLine = true
            setPadding(dp(9), dp(7), dp(9), dp(7))
        }.also { formEdits.add(it) }
        nameEdit = nameInput
        form.addView(nameInput, matchWrapLp(bottom = dp(6)))

        form.addView(createFormLabel(context, "类型"), matchWrapLp(bottom = dp(3)))
        val chipsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        TYPE_OPTIONS.forEachIndexed { idx, (type, label) ->
            val chip = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dp(8), dp(7), dp(8), dp(7))
                setOnClickListener { selectType(type) }
            }
            typeChips[type] = chip
            chipsRow.addView(
                chip,
                weightLp(1f, marginEnd = if (idx < TYPE_OPTIONS.lastIndex) dp(6) else 0)
            )
        }
        form.addView(chipsRow, matchWrapLp(bottom = dp(6)))

        form.addView(createFormLabel(context, "目标地址"), matchWrapLp(bottom = dp(3)))
        val targetInput = EditText(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 1
            maxLines = 3
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(9), dp(7), dp(9), dp(7))
        }.also { formEdits.add(it) }
        targetEdit = targetInput
        form.addView(targetInput, matchWrapLp(bottom = dp(8)))

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        btnRow.addView(
            createActionButton(context, "保存", ButtonRole.PRIMARY) { saveForm() },
            weightLp(1f, marginEnd = dp(6))
        )
        btnRow.addView(
            createActionButton(context, "取消", ButtonRole.TONAL) { closeForm() },
            weightLp(0.75f)
        )
        form.addView(btnRow, matchWrapLp())

        selectType(QuickActionType.URL_SCHEME)
        return form
    }

    private fun openFormForAdd() {
        editingActionId = null
        expandedActionId = null
        formTitleView?.text = "新增快捷方式"
        nameEdit?.setText("")
        targetEdit?.setText("")
        selectType(QuickActionType.URL_SCHEME)
        showForm()
    }

    private fun openFormForEdit(action: QuickAction) {
        editingActionId = action.id
        expandedActionId = null
        formTitleView?.text = "编辑快捷方式"
        nameEdit?.setText(action.title)
        targetEdit?.setText(action.target)
        selectType(action.type)
        showForm()
    }

    private fun showForm() {
        formContainer?.visibility = View.VISIBLE
        host?.setWindowFocusable(true)
        renderCards()
        scrollView?.post {
            scrollView?.smoothScrollTo(0, 0)
            nameEdit?.requestFocus()
        }
    }

    private fun closeForm() {
        editingActionId = null
        val ctx = appContextRef
        if (ctx != null) {
            val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            val focusTarget = formContainer?.findFocus() ?: nameEdit
            focusTarget?.windowToken?.let { token ->
                imm?.hideSoftInputFromWindow(token, 0)
            }
            focusTarget?.clearFocus()
        }
        formContainer?.visibility = View.GONE
        host?.setWindowFocusable(false)
    }

    private fun saveForm() {
        val cleanTitle = nameEdit?.text?.toString()?.trim().orEmpty()
        val cleanTarget = targetEdit?.text?.toString()?.trim().orEmpty()
        if (cleanTitle.isEmpty()) {
            host?.showToast("请输入快捷方式名称")
            return
        }
        if (cleanTarget.isEmpty()) {
            host?.showToast("请输入目标地址")
            return
        }

        val currentStore = store ?: return
        val editId = editingActionId
        if (editId == null) {
            currentStore.add(cleanTitle, cleanTarget, selectedType)
            host?.showToast("已添加：$cleanTitle")
        } else {
            val updated = QuickAction(
                id = editId,
                title = cleanTitle,
                target = cleanTarget,
                type = selectedType
            )
            if (!currentStore.update(updated)) {
                currentStore.add(cleanTitle, cleanTarget, selectedType)
            }
            host?.showToast("已更新：$cleanTitle")
        }

        closeForm()
        reloadActions()
    }

    private fun resetToDefaults() {
        val currentStore = store ?: return
        expandedActionId = null
        if (isFormVisible()) {
            closeForm()
        }
        actions = currentStore.resetDefaults()
        renderCards()
        host?.showToast("已恢复默认快捷方式")
    }

    private fun selectType(type: QuickActionType) {
        selectedType = type
        targetEdit?.hint = when (type) {
            QuickActionType.URL_SCHEME -> "例如：alipays://platformapi/startapp?saId=10000007"
            QuickActionType.WEB_URL -> "例如：https://github.com 或 github.com"
            QuickActionType.INTENT_URI -> "例如：intent:#Intent;action=android.settings.SETTINGS;end"
        }
        updateTypeChipStyles()
    }

    private fun updateTypeChipStyles() {
        val c = colors ?: return
        typeChips.forEach { (type, chip) ->
            val active = type == selectedType
            chip.setTextColor(if (active) c.onPrimaryContainer else c.onSurfaceVariant)
            chip.background = GradientDrawable().apply {
                setColor(if (active) c.primaryContainer else c.surface)
                cornerRadius = 9f * density
                setStroke(dp(1), if (active) c.primary else c.outlineVariant)
            }
        }
    }

    private fun reloadActions() {
        actions = store?.loadAll().orEmpty()
        renderCards()
    }

    private fun renderCards() {
        val container = cardsContainer ?: return
        val context = appContextRef ?: return
        val c = colors ?: MonetTheme.resolve(context)
        container.removeAllViews()

        if (actions.isEmpty()) {
            val emptyView = TextView(context).apply {
                text = "暂无快捷方式，点击“+ 新增”添加或点击“重置”恢复预设"
                gravity = Gravity.CENTER
                setTextColor(c.onSurfaceVariant)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dp(12), dp(24), dp(12), dp(24))
            }
            container.addView(emptyView, matchWrapLp())
            return
        }

        actions.forEachIndexed { index, action ->
            val card = buildActionCard(context, action, c)
            val bottomMargin = if (index < actions.lastIndex) dp(7) else dp(2)
            container.addView(card, matchWrapLp(bottom = bottomMargin))
        }
    }

    private fun buildActionCard(
        context: Context,
        action: QuickAction,
        c: MonetColors
    ): View {
        val isExpanded = expandedActionId == action.id

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = GradientDrawable().apply {
                setColor(c.surfaceContainer)
                cornerRadius = 12f * density
                setStroke(dp(1), if (isExpanded) c.primary else c.outlineVariant)
            }
            setOnClickListener {
                launchAction(context, action)
            }
            setOnLongClickListener {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                expandedActionId = if (isExpanded) null else action.id
                renderCards()
                true
            }
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val (badgeText, badgeBg, badgeFg) = when (action.type) {
            QuickActionType.URL_SCHEME -> Triple("Scheme", c.primaryContainer, c.onPrimaryContainer)
            QuickActionType.WEB_URL -> Triple("网页", c.secondaryContainer, c.onSecondaryContainer)
            QuickActionType.INTENT_URI -> Triple("Intent", c.surfaceVariant, c.onSurfaceVariant)
        }

        val badge = TextView(context).apply {
            text = badgeText
            setTextColor(badgeFg)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(7), dp(2), dp(7), dp(2))
            background = GradientDrawable().apply {
                setColor(badgeBg)
                cornerRadius = 6f * density
            }
        }
        headerRow.addView(badge, wrapLp(marginEnd = dp(8)))

        val titleView = TextView(context).apply {
            text = action.title
            setTextColor(c.onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        headerRow.addView(titleView, weightLp(1f))

        card.addView(headerRow, matchWrapLp())

        val targetView = TextView(context).apply {
            text = action.target
            setTextColor(c.onSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        card.addView(
            targetView,
            matchWrapLp().apply { topMargin = dp(4) }
        )

        if (isExpanded) {
            val actionBar = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val editBtn = createInlineCardButton(
                context = context,
                label = "编辑",
                bgColor = c.secondaryContainer,
                fgColor = c.onSecondaryContainer
            ) {
                openFormForEdit(action)
            }
            val deleteBtn = createInlineCardButton(
                context = context,
                label = "删除",
                bgColor = c.errorContainer,
                fgColor = c.onErrorContainer
            ) {
                if (store?.delete(action.id) == true) {
                    if (editingActionId == action.id) {
                        closeForm()
                    }
                    expandedActionId = null
                    reloadActions()
                    host?.showToast("已删除：${action.title}")
                }
            }

            actionBar.addView(editBtn, weightLp(1f, marginEnd = dp(6)))
            actionBar.addView(deleteBtn, weightLp(1f))
            card.addView(
                actionBar,
                matchWrapLp().apply { topMargin = dp(8) }
            )
        }

        return card
    }

    private fun launchAction(context: Context, action: QuickAction) {
        val result = runCatching {
            val intent = when (action.type) {
                QuickActionType.INTENT_URI -> {
                    Intent.parseUri(action.target, Intent.URI_INTENT_SCHEME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }

                QuickActionType.URL_SCHEME -> {
                    Intent(Intent.ACTION_VIEW, Uri.parse(action.target.trim()))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }

                QuickActionType.WEB_URL -> {
                    val url = normalizeWebUrl(action.target)
                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            (host?.appContext ?: context).startActivity(intent)
        }
        if (result.isSuccess) {
            host?.dismissPanel()
        } else {
            host?.showToast("无法打开：${action.title}")
        }
    }

    private fun normalizeWebUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (SCHEME_REGEX.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
    }

    private fun isFormVisible(): Boolean = formContainer?.visibility == View.VISIBLE

    private fun createFormLabel(context: Context, text: String): TextView {
        return TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }.also { formLabels.add(it) }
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(10), dp(6), dp(10), dp(6))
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
        const val MODULE_ID = "quick_actions"

        private val SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

        private val TYPE_OPTIONS = listOf(
            QuickActionType.URL_SCHEME to "Scheme",
            QuickActionType.WEB_URL to "网页",
            QuickActionType.INTENT_URI to "Intent"
        )
    }
}
