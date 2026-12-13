package com.ouo.launcher.module.clipboard

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.ouo.launcher.core.ModuleRegistry
import com.ouo.launcher.core.OverlayHostContext
import com.ouo.launcher.core.OverlayModule
import com.ouo.launcher.theme.MonetColors
import com.ouo.launcher.theme.MonetTheme
import java.util.concurrent.Executors
import java.util.regex.Pattern

/**
 * Floating clipboard text-processing module themed with Material You Monet colors.
 */
class ClipboardToolModule : OverlayModule {

    override val id: String = ModuleRegistry.MODULE_CLIPBOARD
    override val title: String = "文本处理"
    override val requiresFocus: Boolean = true

    private enum class Mode(val label: String) {
        PIPELINE("流程"),
        REGEX("正则"),
        HTTP("HTTP"),
        BASE64("Base64"),
        URL("URL")
    }

    private enum class ButtonRole {
        PRIMARY, SECONDARY, TONAL, ERROR
    }

    private var host: OverlayHostContext? = null
    private var appContextRef: Context? = null
    private var clipboardManager: ClipboardManager? = null
    private var ruleStore: RegexRuleStore? = null
    private var pipelineStore: TextPipelineStore? = null

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var isRunningAsync = false

    private var inputEdit: EditText? = null
    private var outputEdit: EditText? = null
    private var statusText: TextView? = null
    private var lastStatusIsError: Boolean = false

    private var pipelineSection: View? = null
    private var regexSection: View? = null
    private var httpSection: View? = null
    private var base64Section: View? = null
    private var urlSection: View? = null
    private val modeChips = LinkedHashMap<Mode, TextView>()

    private var pipelineListContainer: LinearLayout? = null
    private var httpUrlEdit: EditText? = null
    private var httpHeadersEdit: EditText? = null
    private var httpBodyEdit: EditText? = null

    private var presetsRowView: LinearLayout? = null
    private var addRuleForm: LinearLayout? = null
    private var addFormHint: TextView? = null
    private var newRuleNameEdit: EditText? = null
    private var newRuleExtractCheck: CheckBox? = null

    private var regexPatternEdit: EditText? = null
    private var regexReplaceEdit: EditText? = null
    private var flagIgnoreCase: CheckBox? = null
    private var flagMultiline: CheckBox? = null
    private var flagDotAll: CheckBox? = null
    private var base64UrlSafeCheck: CheckBox? = null

    private val sectionBoxes = mutableListOf<View>()
    private val labels = mutableListOf<TextView>()
    private val editTexts = mutableListOf<EditText>()
    private val checkBoxes = mutableListOf<CheckBox>()
    private val themedButtons = mutableListOf<Pair<TextView, ButtonRole>>()

    private var currentMode = Mode.PIPELINE
    private var density = 1f
    private var colors: MonetColors? = null

    override fun createView(context: Context, host: OverlayHostContext): View {
        this.host = host
        this.appContextRef = context
        this.clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        this.ruleStore = RegexRuleStore(context)
        this.pipelineStore = TextPipelineStore(context)
        this.density = context.resources.displayMetrics.density
        val palette = MonetTheme.resolve(context).also { colors = it }

        sectionBoxes.clear()
        labels.clear()
        editTexts.clear()
        checkBoxes.clear()
        themedButtons.clear()
        modeChips.clear()

        val scroll = ScrollView(context).apply {
            isFillViewport = true
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(18))
        }

        // Top clipboard quick actions
        val topActions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topActions.addView(
            createActionButton(context, "读取", ButtonRole.PRIMARY) { readClipboard(silent = false) },
            weightLp(1f, marginEnd = dp(5))
        )
        topActions.addView(
            createActionButton(context, "写回", ButtonRole.SECONDARY) { writeOutputToClipboard() },
            weightLp(1f, marginEnd = dp(5))
        )
        topActions.addView(
            createActionButton(context, "复用结果", ButtonRole.TONAL) { moveOutputToInput() },
            weightLp(1.25f, marginEnd = dp(5))
        )
        topActions.addView(
            createActionButton(context, "清空", ButtonRole.ERROR) {
                inputEdit?.setText("")
                outputEdit?.setText("")
                showStatus("已清空", isError = false)
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        container.addView(topActions, matchWrapLp(bottom = dp(8)))

        // Input box
        container.addView(createLabel(context, "输入文本"), matchWrapLp(bottom = dp(3)))
        val input = createMultiLineEditText(context, "点击“读取”或粘贴文本...", minLines = 2)
        inputEdit = input
        container.addView(input, matchWrapLp(bottom = dp(8)))

        // Mode switcher tabs: Pipeline | Regex | HTTP | Base64 | URL
        val modeScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
        }
        val modeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val modes = Mode.entries
        modes.forEachIndexed { idx, mode ->
            val chip = TextView(context).apply {
                text = mode.label
                gravity = Gravity.CENTER
                maxLines = 1
                isSingleLine = true
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setPadding(dp(9), dp(6), dp(9), dp(6))
                setOnClickListener { switchMode(mode) }
            }
            modeChips[mode] = chip
            modeRow.addView(
                chip,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = if (idx < modes.lastIndex) dp(4) else 0
                }
            )
        }
        modeScroll.addView(modeRow)
        container.addView(modeScroll, matchWrapLp(bottom = dp(8)))

        // Mode-specific control sections
        val pipelineBox = buildPipelineSection(context)
        pipelineSection = pipelineBox
        container.addView(pipelineBox, matchWrapLp(bottom = dp(8)))

        val regexBox = buildRegexSection(context)
        regexSection = regexBox
        container.addView(regexBox, matchWrapLp(bottom = dp(8)))

        val httpBox = buildHttpSection(context)
        httpSection = httpBox
        container.addView(httpBox, matchWrapLp(bottom = dp(8)))

        val b64Box = buildBase64Section(context)
        base64Section = b64Box
        container.addView(b64Box, matchWrapLp(bottom = dp(8)))

        val urlBox = buildUrlSection(context)
        urlSection = urlBox
        container.addView(urlBox, matchWrapLp(bottom = dp(8)))

        // Status feedback
        val status = TextView(context).apply {
            text = "就绪 · 切到此面板会自动尝试读取剪贴板"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        statusText = status
        container.addView(status, matchWrapLp(bottom = dp(6)))

        // Output box (selectable/copyable without popping up the soft keyboard)
        container.addView(createLabel(context, "处理结果"), matchWrapLp(bottom = dp(3)))
        val output = createMultiLineEditText(context, "处理结果将显示在这里...", minLines = 2).apply {
            showSoftInputOnFocus = false
            setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) {
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.hideSoftInputFromWindow(v.windowToken, 0)
                }
            }
        }
        outputEdit = output
        container.addView(output, matchWrapLp(bottom = dp(6)))

        scroll.addView(container)
        switchMode(Mode.PIPELINE)
        onThemeChanged(palette)
        return scroll
    }

    override fun onThemeChanged(colors: MonetColors) {
        this.colors = colors

        sectionBoxes.forEach { box ->
            box.background = GradientDrawable().apply {
                setColor(colors.surfaceContainer)
                cornerRadius = 12f * density
            }
        }

        addRuleForm?.background = GradientDrawable().apply {
            setColor(colors.surfaceContainerHigh)
            cornerRadius = 10f * density
            setStroke(dp(1), colors.secondary)
        }
        addFormHint?.setTextColor(colors.secondary)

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

        val cbTint = ColorStateList.valueOf(colors.primary)
        checkBoxes.forEach { cb ->
            cb.setTextColor(colors.onSurface)
            cb.buttonTintList = cbTint
        }

        themedButtons.forEach { (btn, role) ->
            styleButton(btn, role, colors)
        }

        statusText?.setTextColor(if (lastStatusIsError) colors.error else colors.secondary)
        updateModeChipStyles()
        appContextRef?.let {
            rebuildPresetsBar(it)
            rebuildPipelineList(it)
        }
    }

    override fun onShow() {
        appContextRef?.let { rebuildPipelineList(it) }
    }

    override fun onDestroy() {
        ioExecutor.shutdownNow()
        mainHandler.removeCallbacksAndMessages(null)
    }

    override fun onWindowFocusGained() {
        val currentText = inputEdit?.text?.toString().orEmpty()
        if (currentText.isEmpty()) {
            readClipboard(silent = true)
        }
    }

    private fun buildPipelineSection(context: Context): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        sectionBoxes.add(box)

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerRow.addView(
            createLabel(context, "点击执行 · 长按删除"),
            weightLp(1f, marginEnd = dp(6))
        )
        val editBtn = createActionButton(context, "编辑流程", ButtonRole.SECONDARY) {
            host?.dismissPanel()
            val targetContext = appContextRef ?: context
            val intent = Intent(targetContext, PipelineEditorActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                targetContext.startActivity(intent)
            }.onFailure { err ->
                showStatus("无法打开流程编辑器：${err.message ?: "未知错误"}", isError = true)
            }
        }.apply {
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
        headerRow.addView(
            editBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        box.addView(headerRow, matchWrapLp(bottom = dp(6)))

        val listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        pipelineListContainer = listContainer
        box.addView(listContainer, matchWrapLp())

        rebuildPipelineList(context)
        return box
    }

    private fun rebuildPipelineList(context: Context) {
        val list = pipelineListContainer ?: return
        val c = colors ?: MonetTheme.resolve(context)
        list.removeAllViews()

        val pipelines = pipelineStore?.loadAll().orEmpty()
        if (pipelines.isEmpty()) {
            val emptyView = TextView(context).apply {
                text = "暂无处理流程，点击右上角「编辑流程」新建"
                setTextColor(c.onSurfaceVariant)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(12), dp(8), dp(12))
                background = GradientDrawable().apply {
                    setColor(c.surfaceContainerHigh)
                    cornerRadius = 10f * density
                }
            }
            list.addView(emptyView, matchWrapLp())
            return
        }

        pipelines.forEachIndexed { index, pipeline ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(9), dp(7), dp(9), dp(7))
                background = GradientDrawable().apply {
                    setColor(c.surfaceContainerHigh)
                    cornerRadius = 10f * density
                    setStroke(dp(1), c.outlineVariant)
                }
                setOnClickListener {
                    val input = inputEdit?.text?.toString().orEmpty()
                    runAsyncTask("正在执行流程：${pipeline.title}...") {
                        TextPipelineExecutor.execute(input, pipeline)
                    }
                }
                setOnLongClickListener {
                    if (pipelineStore?.delete(pipeline.id) == true) {
                        rebuildPipelineList(context)
                        showStatus("已删除流程：${pipeline.title}", isError = false)
                        host?.showToast("已删除流程：${pipeline.title}")
                    }
                    true
                }
            }

            val nameView = TextView(context).apply {
                text = pipeline.title
                setTextColor(c.onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val stepsPreview = if (pipeline.steps.isEmpty()) {
                "（无步骤）"
            } else {
                pipeline.steps.joinToString(" → ") { it.type.label }
            }
            val previewView = TextView(context).apply {
                text = stepsPreview
                setTextColor(c.onSurfaceVariant)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            card.addView(nameView, matchWrapLp(bottom = dp(2)))
            card.addView(previewView, matchWrapLp())

            val bottomMargin = if (index < pipelines.lastIndex) dp(6) else 0
            list.addView(card, matchWrapLp(bottom = bottomMargin))
        }
    }

    private fun buildHttpSection(context: Context): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        sectionBoxes.add(box)

        box.addView(
            createActionButton(context, "一键展开短链（追重定向）", ButtonRole.PRIMARY) {
                val input = inputEdit?.text?.toString().orEmpty()
                runAsyncTask("正在展开短链...") {
                    HttpTextClient.expandShortUrl(input)
                }
            },
            matchWrapLp(bottom = dp(6))
        )

        val urlInput = createSingleLineEditText(context, "目标 URL（GET 留空则用上方输入，支持 {{input}}）")
        httpUrlEdit = urlInput
        box.addView(urlInput, matchWrapLp(bottom = dp(6)))

        val headersInput = createMultiLineEditText(
            context,
            "可选 Header（每行 Key: Value）",
            minLines = 2,
            maxLines = 3
        )
        httpHeadersEdit = headersInput
        box.addView(headersInput, matchWrapLp(bottom = dp(6)))

        val bodyInput = createMultiLineEditText(
            context,
            "POST Body（支持 {{input}} / {{input_json}}）",
            minLines = 2,
            maxLines = 4
        )
        httpBodyEdit = bodyInput
        box.addView(bodyInput, matchWrapLp(bottom = dp(6)))

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        btnRow.addView(
            createActionButton(context, "发送 GET", ButtonRole.PRIMARY) {
                val input = inputEdit?.text?.toString().orEmpty()
                val urlTemplate = httpUrlEdit?.text?.toString().orEmpty()
                val rawHeaders = httpHeadersEdit?.text?.toString().orEmpty()
                runAsyncTask("正在发送 GET 请求...") {
                    HttpTextClient.httpGet(urlTemplate, input, rawHeaders)
                }
            },
            weightLp(1f, marginEnd = dp(6))
        )
        btnRow.addView(
            createActionButton(context, "发送 POST", ButtonRole.SECONDARY) {
                val input = inputEdit?.text?.toString().orEmpty()
                val urlTemplate = httpUrlEdit?.text?.toString().orEmpty()
                val rawHeaders = httpHeadersEdit?.text?.toString().orEmpty()
                val bodyTemplate = httpBodyEdit?.text?.toString().orEmpty()
                runAsyncTask("正在发送 POST 请求...") {
                    HttpTextClient.httpPost(
                        urlTemplate,
                        bodyTemplate,
                        input,
                        "application/json; charset=utf-8",
                        rawHeaders
                    )
                }
            },
            weightLp(1f)
        )
        box.addView(btnRow, matchWrapLp())
        return box
    }

    private fun runAsyncTask(loadingMessage: String, block: () -> TransformResult) {
        if (isRunningAsync) {
            showStatus("正在执行，请稍候...", isError = false)
            host?.showToast("正在执行，请稍候...")
            return
        }
        isRunningAsync = true
        showStatus(loadingMessage, isError = false)
        try {
            ioExecutor.execute {
                val result = try {
                    block()
                } catch (t: Throwable) {
                    TransformResult.Error("执行失败：${t.message ?: "未知错误"}")
                }
                mainHandler.post {
                    isRunningAsync = false
                    applyResult(result)
                }
            }
        } catch (t: Throwable) {
            isRunningAsync = false
            showStatus("无法执行：${t.message ?: "后台服务已停止"}", isError = true)
        }
    }

    private fun buildRegexSection(context: Context): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        sectionBoxes.add(box)

        val presetsScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
        }
        val presetsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        presetsRowView = presetsRow
        presetsScroll.addView(presetsRow)
        box.addView(presetsScroll, matchWrapLp(bottom = dp(6)))

        val addForm = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val formHint = TextView(context).apply {
            text = "将下方当前正则保存为自定义规则（长按规则标签可删除）"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        addFormHint = formHint
        val nameInput = createSingleLineEditText(context, "规则名称（如：提取邮箱 / 清理前缀）")
        newRuleNameEdit = nameInput
        val extractCb = createCheckBox(context, "作为“正则提取”规则（不勾选则为“正则替换”）")
        newRuleExtractCheck = extractCb

        val formBtns = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        formBtns.addView(
            createActionButton(context, "保存规则", ButtonRole.SECONDARY) { saveCustomRule(context) },
            weightLp(1f, marginEnd = dp(6))
        )
        formBtns.addView(
            createActionButton(context, "取消", ButtonRole.TONAL) {
                addForm.visibility = View.GONE
            },
            weightLp(0.7f)
        )

        addForm.addView(formHint, matchWrapLp(bottom = dp(5)))
        addForm.addView(nameInput, matchWrapLp(bottom = dp(4)))
        addForm.addView(extractCb, matchWrapLp(bottom = dp(6)))
        addForm.addView(formBtns, matchWrapLp())
        addRuleForm = addForm
        box.addView(addForm, matchWrapLp(bottom = dp(6)))

        val patternInput = createSingleLineEditText(context, "正则表达式（例如：\\d+ 或 https?://\\S+）")
        regexPatternEdit = patternInput
        box.addView(patternInput, matchWrapLp(bottom = dp(6)))

        val replaceInput = createSingleLineEditText(context, "替换为（支持 $1、$2 分组，留空即删除匹配项）")
        regexReplaceEdit = replaceInput
        box.addView(replaceInput, matchWrapLp(bottom = dp(4)))

        val flagsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cbIgnore = createCheckBox(context, "忽略大小写(i)")
        val cbMulti = createCheckBox(context, "多行(m)")
        val cbDot = createCheckBox(context, "换行(s)")
        flagIgnoreCase = cbIgnore
        flagMultiline = cbMulti
        flagDotAll = cbDot
        flagsRow.addView(cbIgnore)
        flagsRow.addView(cbMulti)
        flagsRow.addView(cbDot)
        box.addView(flagsRow, matchWrapLp(bottom = dp(6)))

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        btnRow.addView(
            createActionButton(context, "正则替换", ButtonRole.PRIMARY) { runRegexReplace() },
            weightLp(1f, marginEnd = dp(6))
        )
        btnRow.addView(
            createActionButton(context, "正则提取", ButtonRole.SECONDARY) { runRegexExtract() },
            weightLp(1f)
        )
        box.addView(btnRow, matchWrapLp())

        return box
    }

    private fun rebuildPresetsBar(context: Context) {
        val row = presetsRowView ?: return
        val c = colors ?: MonetTheme.resolve(context)
        row.removeAllViews()

        val addBtn = TextView(context).apply {
            text = "+ 新增规则"
            setTextColor(c.secondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(9), dp(5), dp(9), dp(5))
            background = GradientDrawable().apply {
                setColor(MonetTheme.withAlpha(c.secondaryContainer, 180))
                cornerRadius = 11f * density
                setStroke(dp(1), c.secondary)
            }
            setOnClickListener {
                val form = addRuleForm ?: return@setOnClickListener
                form.visibility = if (form.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }
        row.addView(addBtn, pillLp())

        val customRules = ruleStore?.loadAll().orEmpty()
        customRules.forEach { rule ->
            val pill = TextView(context).apply {
                text = "★ ${rule.title}"
                setTextColor(c.onSecondaryContainer)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setPadding(dp(9), dp(5), dp(9), dp(5))
                background = GradientDrawable().apply {
                    setColor(c.secondaryContainer)
                    cornerRadius = 11f * density
                    setStroke(dp(1), c.secondary)
                }
                setOnClickListener {
                    regexPatternEdit?.setText(rule.pattern)
                    regexReplaceEdit?.setText(rule.replacement)
                    flagIgnoreCase?.isChecked = rule.ignoreCase
                    flagMultiline?.isChecked = rule.multiline
                    flagDotAll?.isChecked = rule.dotAll
                    if (rule.isExtract) runRegexExtract() else runRegexReplace()
                }
                setOnLongClickListener {
                    if (ruleStore?.delete(rule.id) == true) {
                        rebuildPresetsBar(context)
                        showStatus("已删除自定义规则：${rule.title}", isError = false)
                        host?.showToast("已删除规则：${rule.title}")
                    }
                    true
                }
            }
            row.addView(pill, pillLp())
        }

        ClipboardProcessor.REGEX_PRESETS.forEach { preset ->
            val pill = TextView(context).apply {
                text = preset.title
                setTextColor(c.onPrimaryContainer)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setPadding(dp(9), dp(5), dp(9), dp(5))
                background = GradientDrawable().apply {
                    setColor(c.primaryContainer)
                    cornerRadius = 11f * density
                }
                setOnClickListener {
                    regexPatternEdit?.setText(preset.pattern)
                    regexReplaceEdit?.setText(preset.replacement)
                    flagIgnoreCase?.isChecked = false
                    flagMultiline?.isChecked = false
                    flagDotAll?.isChecked = false
                    if (preset.isExtract) runRegexExtract() else runRegexReplace()
                }
            }
            row.addView(pill, pillLp())
        }
    }

    private fun saveCustomRule(context: Context) {
        val title = newRuleNameEdit?.text?.toString()?.trim().orEmpty()
        val pattern = regexPatternEdit?.text?.toString().orEmpty()
        val replacement = regexReplaceEdit?.text?.toString().orEmpty()

        if (title.isEmpty()) {
            showStatus("请先输入规则名称", isError = true)
            return
        }
        if (pattern.isEmpty()) {
            showStatus("请先在下方输入正则表达式", isError = true)
            return
        }
        val syntaxValid = runCatching { Pattern.compile(pattern) }.isSuccess
        if (!syntaxValid) {
            showStatus("正则表达式语法无效，请检查后再保存", isError = true)
            return
        }

        ruleStore?.add(
            title = title,
            pattern = pattern,
            replacement = replacement,
            isExtract = newRuleExtractCheck?.isChecked == true,
            ignoreCase = flagIgnoreCase?.isChecked == true,
            multiline = flagMultiline?.isChecked == true,
            dotAll = flagDotAll?.isChecked == true
        )
        newRuleNameEdit?.setText("")
        addRuleForm?.visibility = View.GONE
        rebuildPresetsBar(context)
        showStatus("已保存自定义规则：$title（长按可删除）", isError = false)
        host?.showToast("已保存规则：$title")
    }

    private fun buildBase64Section(context: Context): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        sectionBoxes.add(box)

        val urlSafeCb = createCheckBox(context, "编码时使用 URL-Safe（无 = 填充）")
        base64UrlSafeCheck = urlSafeCb
        box.addView(urlSafeCb, matchWrapLp(bottom = dp(6)))

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        btnRow.addView(
            createActionButton(context, "Base64 编码", ButtonRole.PRIMARY) {
                val text = inputEdit?.text?.toString().orEmpty()
                applyResult(
                    ClipboardProcessor.base64Encode(
                        text,
                        urlSafe = base64UrlSafeCheck?.isChecked == true
                    )
                )
            },
            weightLp(1f, marginEnd = dp(6))
        )
        btnRow.addView(
            createActionButton(context, "Base64 解码", ButtonRole.SECONDARY) {
                val text = inputEdit?.text?.toString().orEmpty()
                applyResult(ClipboardProcessor.base64Decode(text))
            },
            weightLp(1f)
        )
        box.addView(btnRow, matchWrapLp())
        return box
    }

    private fun buildUrlSection(context: Context): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        sectionBoxes.add(box)

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        btnRow.addView(
            createActionButton(context, "URL 编码", ButtonRole.PRIMARY) {
                val text = inputEdit?.text?.toString().orEmpty()
                applyResult(ClipboardProcessor.urlEncode(text))
            },
            weightLp(1f, marginEnd = dp(6))
        )
        btnRow.addView(
            createActionButton(context, "URL 解码", ButtonRole.SECONDARY) {
                val text = inputEdit?.text?.toString().orEmpty()
                applyResult(ClipboardProcessor.urlDecode(text))
            },
            weightLp(1f)
        )
        box.addView(btnRow, matchWrapLp())
        return box
    }

    private fun switchMode(mode: Mode) {
        currentMode = mode
        pipelineSection?.visibility = if (mode == Mode.PIPELINE) View.VISIBLE else View.GONE
        regexSection?.visibility = if (mode == Mode.REGEX) View.VISIBLE else View.GONE
        httpSection?.visibility = if (mode == Mode.HTTP) View.VISIBLE else View.GONE
        base64Section?.visibility = if (mode == Mode.BASE64) View.VISIBLE else View.GONE
        urlSection?.visibility = if (mode == Mode.URL) View.VISIBLE else View.GONE
        updateModeChipStyles()
    }

    private fun updateModeChipStyles() {
        val c = colors ?: return
        modeChips.forEach { (m, chip) ->
            val active = m == currentMode
            chip.setTextColor(if (active) c.onPrimaryContainer else c.onSurfaceVariant)
            chip.background = GradientDrawable().apply {
                setColor(if (active) c.primaryContainer else c.surfaceContainerHigh)
                cornerRadius = 10f * density
                if (active) setStroke(dp(1), c.primary)
            }
        }
    }

    private fun runRegexReplace() {
        val result = ClipboardProcessor.regexReplace(
            input = inputEdit?.text?.toString().orEmpty(),
            patternText = regexPatternEdit?.text?.toString().orEmpty(),
            replacement = regexReplaceEdit?.text?.toString().orEmpty(),
            ignoreCase = flagIgnoreCase?.isChecked == true,
            multiline = flagMultiline?.isChecked == true,
            dotAll = flagDotAll?.isChecked == true
        )
        applyResult(result)
    }

    private fun runRegexExtract() {
        val result = ClipboardProcessor.regexExtract(
            input = inputEdit?.text?.toString().orEmpty(),
            patternText = regexPatternEdit?.text?.toString().orEmpty(),
            ignoreCase = flagIgnoreCase?.isChecked == true,
            multiline = flagMultiline?.isChecked == true,
            dotAll = flagDotAll?.isChecked == true
        )
        applyResult(result)
    }

    private fun applyResult(result: TransformResult) {
        when (result) {
            is TransformResult.Success -> {
                outputEdit?.setText(result.output)
                outputEdit?.scrollTo(0, 0)
                showStatus(result.summary, isError = false)
            }

            is TransformResult.Error -> {
                showStatus(result.message, isError = true)
            }
        }
    }

    private fun readClipboard(silent: Boolean) {
        val cm = clipboardManager ?: return
        if (!cm.hasPrimaryClip()) {
            if (!silent) showStatus("剪贴板为空或当前未获得读取焦点", isError = true)
            return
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
            if (!silent) {
                inputEdit?.setText("")
                inputEdit?.scrollTo(0, 0)
                showStatus("剪贴板为图片内容，已略过（读取结果为空）", isError = false)
            }
            return
        }

        val clip = cm.primaryClip
        if (clip == null || clip.itemCount == 0) {
            if (!silent) showStatus("剪贴板为空或当前未获得读取焦点", isError = true)
            return
        }
        val item = clip.getItemAt(0)
        // Read in-memory text only; never call coerceToText(context) which opens external ContentProviders for URIs.
        val text = item?.text?.toString().orEmpty()
        if (text.isEmpty()) {
            if (!silent) {
                inputEdit?.setText("")
                inputEdit?.scrollTo(0, 0)
                val msg = if (item?.uri != null || hasImageMime) {
                    "剪贴板为图片或非文本内容，已略过（读取结果为空）"
                } else {
                    "剪贴板中没有文本内容"
                }
                showStatus(msg, isError = item?.uri == null && !hasImageMime)
            }
            return
        }
        inputEdit?.setText(text)
        inputEdit?.scrollTo(0, 0)
        showStatus("已读取剪贴板（${text.length} 字符）", isError = false)
    }

    private fun writeOutputToClipboard() {
        val out = outputEdit?.text?.toString().orEmpty()
        if (out.isEmpty()) {
            showStatus("处理结果为空，无需写回", isError = true)
            return
        }
        clipboardManager?.setPrimaryClip(ClipData.newPlainText("FloatingLauncher", out))
        showStatus("已写回剪贴板（${out.length} 字符）", isError = false)
        host?.showToast("已复制到剪贴板")
    }

    private fun moveOutputToInput() {
        val out = outputEdit?.text?.toString().orEmpty()
        if (out.isEmpty()) {
            showStatus("当前没有可传递的处理结果", isError = true)
            return
        }
        inputEdit?.setText(out)
        inputEdit?.scrollTo(0, 0)
        showStatus("已将处理结果送入输入框，可继续链式处理", isError = false)
    }

    private fun showStatus(message: String, isError: Boolean) {
        lastStatusIsError = isError
        statusText?.text = message
        val c = colors ?: return
        statusText?.setTextColor(if (isError) c.error else c.secondary)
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
    private fun createMultiLineEditText(
        context: Context,
        hint: String,
        minLines: Int,
        maxLines: Int = 5
    ): EditText {
        return EditText(context).apply {
            this.hint = hint
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            this.minLines = minLines
            this.maxLines = maxLines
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

    private fun createCheckBox(context: Context, label: String): CheckBox {
        return CheckBox(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }.also { checkBoxes.add(it) }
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
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { onClick() }
        }.also { themedButtons.add(it to role) }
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

    private fun pillLp(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(6) }
    }

    private fun matchWrapLp(bottom: Int = 0): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = bottom }
    }

    private fun weightLp(weight: Float, marginEnd: Int = 0): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight).apply {
            this.marginEnd = marginEnd
        }
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}
