package com.ouo.launcher.module.clipboard

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ouo.launcher.theme.MonetColors
import com.ouo.launcher.theme.MonetTheme
import java.util.regex.Pattern

/**
 * Full-screen editor activity for managing clipboard text-processing pipelines.
 * Uses pure programmatic Views styled with [MonetTheme] and adapts to system bars and day/night mode.
 */
class PipelineEditorActivity : AppCompatActivity() {

    private lateinit var store: TextPipelineStore
    private lateinit var palette: MonetColors
    private var density = 1f

    private lateinit var rootLayout: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var backButton: TextView
    private lateinit var topTitleText: TextView
    private lateinit var topSubtitleText: TextView
    private lateinit var newPipelineBtn: TextView
    private lateinit var resetDefaultsBtn: TextView

    private lateinit var contentHost: FrameLayout
    private lateinit var listScrollView: ScrollView
    private lateinit var listContainer: LinearLayout

    private lateinit var editorContainer: LinearLayout
    private lateinit var editorScrollView: ScrollView
    private lateinit var pipelineTitleEdit: EditText
    private lateinit var stepsHeaderText: TextView
    private lateinit var stepsContainer: LinearLayout
    private lateinit var bottomActionBar: LinearLayout

    private var isEditing = false
    private var editingPipelineId: String? = null
    private val editingSteps = mutableListOf<PipelineStep>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = TextPipelineStore(this)
        density = resources.displayMetrics.density
        palette = MonetTheme.resolve(this)

        applySystemBars()
        buildUi()
        registerBackHandler()
        showListMode()
    }

    private fun applySystemBars() {
        @Suppress("DEPRECATION")
        window.statusBarColor = palette.background
        @Suppress("DEPRECATION")
        window.navigationBarColor = palette.background
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = !palette.isDark
        controller.isAppearanceLightNavigationBars = !palette.isDark
    }

    private fun registerBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackAction()
            }
        })
    }

    private fun handleBackAction() {
        if (isEditing) {
            showListMode()
        } else {
            finish()
        }
    }

    private fun buildUi() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.background)
        }

        topBar = buildTopBar()
        rootLayout.addView(topBar, matchWrap())

        val topDivider = View(this).apply {
            setBackgroundColor(palette.outlineVariant)
        }
        rootLayout.addView(topDivider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))

        contentHost = FrameLayout(this)
        rootLayout.addView(
            contentHost,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        listScrollView = buildListView()
        editorContainer = buildEditorView()

        contentHost.addView(
            listScrollView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        contentHost.addView(
            editorContainer,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        setContentView(rootLayout)

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            topBar.setPadding(
                dp(16) + bars.left,
                dp(12) + bars.top,
                dp(16) + bars.right,
                dp(12)
            )
            listContainer.setPadding(
                dp(16) + bars.left,
                dp(14),
                dp(16) + bars.right,
                dp(24) + bars.bottom
            )
            editorScrollView.setPadding(
                bars.left,
                0,
                bars.right,
                0
            )
            bottomActionBar.setPadding(
                dp(16) + bars.left,
                dp(12),
                dp(16) + bars.right,
                dp(12) + bars.bottom
            )
            insets
        }
    }

    private fun buildTopBar(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(palette.background)
            setPadding(dp(16), dp(14), dp(16), dp(12))

            backButton = createPillButton(
                label = "← 返回",
                bgColor = palette.surfaceContainerHigh,
                fgColor = palette.onSurface,
                strokeColor = palette.outlineVariant
            ) {
                handleBackAction()
            }
            addView(
                backButton,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(10) }
            )

            val titleCol = LinearLayout(this@PipelineEditorActivity).apply {
                orientation = LinearLayout.VERTICAL
            }
            topTitleText = TextView(this@PipelineEditorActivity).apply {
                text = "文本处理流程"
                setTextColor(palette.onBackground)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            topSubtitleText = TextView(this@PipelineEditorActivity).apply {
                setTextColor(palette.onSurfaceVariant)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                visibility = View.GONE
            }
            titleCol.addView(topTitleText, matchWrap())
            titleCol.addView(topSubtitleText, matchWrap())
            addView(
                titleCol,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(8)
                }
            )

            newPipelineBtn = createPillButton(
                label = "+ 新建",
                bgColor = palette.primary,
                fgColor = palette.onPrimary
            ) {
                enterEditMode(pipeline = null)
            }
            addView(
                newPipelineBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
            )

            resetDefaultsBtn = createPillButton(
                label = "重置默认",
                bgColor = palette.surfaceContainerHigh,
                fgColor = palette.onSurface,
                strokeColor = palette.outlineVariant
            ) {
                confirmResetDefaults()
            }
            addView(resetDefaultsBtn)
        }
    }

    private fun buildListView(): ScrollView {
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
        }
        return ScrollView(this).apply {
            isFillViewport = true
            addView(listContainer)
        }
    }

    private fun buildEditorView(): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val editorBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(20))
        }

        val nameCard = createCard()
        nameCard.addView(createSectionLabel("流程名称"), matchWrap(bottom = dp(6)))
        pipelineTitleEdit = createSingleLineEditText("例如：短链展开并提取链接")
        nameCard.addView(pipelineTitleEdit, matchWrap())
        editorBody.addView(nameCard, matchWrap(bottom = dp(14)))

        stepsHeaderText = TextView(this).apply {
            setTextColor(palette.onBackground)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(null, Typeface.BOLD)
        }
        editorBody.addView(stepsHeaderText, matchWrap(bottom = dp(8)))

        stepsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        editorBody.addView(stepsContainer, matchWrap(bottom = dp(12)))

        val addStepBtn = TextView(this).apply {
            text = "+ 添加步骤"
            gravity = Gravity.CENTER
            setTextColor(palette.onPrimaryContainer)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = GradientDrawable().apply {
                setColor(palette.primaryContainer)
                cornerRadius = 14f * density
                setStroke(dp(1), palette.outlineVariant)
            }
            setOnClickListener { showAddStepTypeDialog() }
        }
        editorBody.addView(addStepBtn, matchWrap())

        editorScrollView = ScrollView(this).apply {
            isFillViewport = true
            addView(editorBody)
        }
        container.addView(
            editorScrollView,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        val bottomDivider = View(this).apply {
            setBackgroundColor(palette.outlineVariant)
        }
        container.addView(bottomDivider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))

        bottomActionBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(palette.surface)
            setPadding(dp(16), dp(12), dp(16), dp(16))

            val cancelBtn = createActionButton("取消", palette.surfaceContainerHigh, palette.onSurface) {
                showListMode()
            }
            addView(
                cancelBtn,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(10)
                }
            )

            val saveBtn = createActionButton("保存流程", palette.primary, palette.onPrimary) {
                saveEditingPipeline()
            }
            addView(
                saveBtn,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f)
            )
        }
        container.addView(bottomActionBar, matchWrap())

        return container
    }

    private fun showListMode() {
        isEditing = false
        editingPipelineId = null
        editingSteps.clear()

        listScrollView.visibility = View.VISIBLE
        editorContainer.visibility = View.GONE
        newPipelineBtn.visibility = View.VISIBLE
        resetDefaultsBtn.visibility = View.VISIBLE
        topSubtitleText.visibility = View.GONE

        renderPipelineList()
    }

    private fun enterEditMode(pipeline: TextPipeline?) {
        isEditing = true
        editingPipelineId = pipeline?.id
        editingSteps.clear()
        if (pipeline != null) {
            editingSteps.addAll(pipeline.steps)
            pipelineTitleEdit.setText(pipeline.title)
            pipelineTitleEdit.setSelection(pipeline.title.length)
            topSubtitleText.text = "编辑流程"
        } else {
            pipelineTitleEdit.setText("")
            topSubtitleText.text = "新建流程"
        }
        pipelineTitleEdit.error = null

        listScrollView.visibility = View.GONE
        editorContainer.visibility = View.VISIBLE
        newPipelineBtn.visibility = View.GONE
        resetDefaultsBtn.visibility = View.GONE
        topSubtitleText.visibility = View.VISIBLE

        renderSteps()
        editorScrollView.scrollTo(0, 0)
    }

    private fun renderPipelineList() {
        listContainer.removeAllViews()
        val pipelines = store.loadAll()

        if (pipelines.isEmpty()) {
            val emptyCard = createCard()
            val emptyTitle = TextView(this).apply {
                text = "暂无文本处理流程"
                setTextColor(palette.onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTypeface(null, Typeface.BOLD)
            }
            val emptyDesc = TextView(this).apply {
                text = "点击右上角「+ 新建」创建多步骤处理流程，或点击「重置默认」恢复内置预设。"
                setTextColor(palette.onSurfaceVariant)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            }
            emptyCard.addView(emptyTitle, matchWrap(bottom = dp(4)))
            emptyCard.addView(emptyDesc, matchWrap())
            listContainer.addView(emptyCard, matchWrap())
            return
        }

        pipelines.forEachIndexed { index, pipeline ->
            val card = createCard()

            val titleView = TextView(this).apply {
                text = pipeline.title
                setTextColor(palette.onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTypeface(null, Typeface.BOLD)
            }
            card.addView(titleView, matchWrap(bottom = dp(6)))

            val chainSummary = if (pipeline.steps.isEmpty()) {
                "暂无步骤"
            } else {
                pipeline.steps.mapIndexed { stepIdx, step ->
                    "${circledNumber(stepIdx)} ${step.type.label}"
                }.joinToString(" → ")
            }
            val summaryView = TextView(this).apply {
                text = chainSummary
                setTextColor(palette.onSurfaceVariant)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setLineSpacing(dp(2).toFloat(), 1f)
            }
            card.addView(summaryView, matchWrap(bottom = dp(12)))

            val actionRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
            }
            val editBtn = createPillButton(
                label = "编辑",
                bgColor = palette.primaryContainer,
                fgColor = palette.onPrimaryContainer
            ) {
                enterEditMode(pipeline)
            }
            val deleteBtn = createPillButton(
                label = "删除",
                bgColor = palette.errorContainer,
                fgColor = palette.onErrorContainer
            ) {
                confirmDeletePipeline(pipeline)
            }
            actionRow.addView(
                editBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
            )
            actionRow.addView(deleteBtn)
            card.addView(actionRow, matchWrap())

            val bottomMargin = if (index < pipelines.lastIndex) dp(12) else 0
            listContainer.addView(card, matchWrap(bottom = bottomMargin))
        }
    }

    private fun renderSteps() {
        stepsHeaderText.text = "处理步骤（${editingSteps.size} 步）"
        stepsContainer.removeAllViews()

        if (editingSteps.isEmpty()) {
            val emptyCard = createCard()
            val hint = TextView(this).apply {
                text = "当前还没有步骤，点击下方「+ 添加步骤」选择处理节点。"
                setTextColor(palette.onSurfaceVariant)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            }
            emptyCard.addView(hint, matchWrap())
            stepsContainer.addView(emptyCard, matchWrap())
            return
        }

        editingSteps.forEachIndexed { index, step ->
            val card = createCard()

            val headerRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val indexBadge = TextView(this).apply {
                text = circledNumber(index)
                setTextColor(palette.onPrimaryContainer)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(7), dp(2), dp(7), dp(2))
                background = GradientDrawable().apply {
                    setColor(palette.primaryContainer)
                    cornerRadius = 8f * density
                }
            }
            val typeTitle = TextView(this).apply {
                text = step.type.label
                setTextColor(palette.onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            headerRow.addView(
                indexBadge,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
            )
            headerRow.addView(typeTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(headerRow, matchWrap(bottom = dp(6)))

            val paramSummary = TextView(this).apply {
                text = formatStepSummary(step)
                setTextColor(palette.onSurfaceVariant)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setLineSpacing(dp(2).toFloat(), 1f)
            }
            card.addView(paramSummary, matchWrap(bottom = dp(10)))

            val controlsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val upBtn = createStepControlButton("↑上移", enabled = index > 0) {
                swapSteps(index, index - 1)
            }
            val downBtn = createStepControlButton("↓下移", enabled = index < editingSteps.lastIndex) {
                swapSteps(index, index + 1)
            }
            val editBtn = createPillButton(
                label = "编辑",
                bgColor = palette.secondaryContainer,
                fgColor = palette.onSecondaryContainer
            ) {
                showStepConfigDialog(stepIndex = index, initialType = step.type, existingStep = step)
            }
            val deleteBtn = createPillButton(
                label = "删除",
                bgColor = palette.errorContainer,
                fgColor = palette.onErrorContainer
            ) {
                editingSteps.removeAt(index)
                renderSteps()
            }

            controlsRow.addView(
                upBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
            )
            controlsRow.addView(
                downBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
            )
            controlsRow.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f))
            controlsRow.addView(
                editBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
            )
            controlsRow.addView(deleteBtn)
            card.addView(controlsRow, matchWrap())

            val bottomMargin = if (index < editingSteps.lastIndex) dp(10) else 0
            stepsContainer.addView(card, matchWrap(bottom = bottomMargin))
        }
    }

    private fun swapSteps(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in editingSteps.indices || toIndex !in editingSteps.indices) return
        val temp = editingSteps[fromIndex]
        editingSteps[fromIndex] = editingSteps[toIndex]
        editingSteps[toIndex] = temp
        renderSteps()
    }

    private fun saveEditingPipeline() {
        val title = pipelineTitleEdit.text?.toString()?.trim().orEmpty()
        if (title.isEmpty()) {
            pipelineTitleEdit.error = "请输入流程名称"
            pipelineTitleEdit.requestFocus()
            showToast("请输入流程名称")
            return
        }
        if (editingSteps.isEmpty()) {
            showToast("请至少添加一个处理步骤")
            return
        }

        val currentId = editingPipelineId
        if (currentId == null) {
            store.add(title, editingSteps.toList())
            showToast("已保存新流程「$title」")
        } else {
            val updated = store.update(currentId, title, editingSteps.toList())
            if (updated) {
                showToast("已保存流程「$title」")
            } else {
                store.add(title, editingSteps.toList())
                showToast("已保存流程「$title」")
            }
        }
        showListMode()
    }

    private fun confirmDeletePipeline(pipeline: TextPipeline) {
        AlertDialog.Builder(this)
            .setTitle("删除流程")
            .setMessage("确定要删除「${pipeline.title}」吗？删除后无法恢复。")
            .setPositiveButton("删除") { _, _ ->
                if (store.delete(pipeline.id)) {
                    showToast("已删除「${pipeline.title}」")
                }
                renderPipelineList()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmResetDefaults() {
        AlertDialog.Builder(this)
            .setTitle("重置默认流程")
            .setMessage("确定恢复为默认文本处理流程吗？当前的自定义流程修改将被覆盖。")
            .setPositiveButton("重置") { _, _ ->
                store.resetDefaults()
                renderPipelineList()
                showToast("已重置为默认流程")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showAddStepTypeDialog() {
        val listBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val scroll = ScrollView(this).apply {
            addView(listBox)
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("选择步骤类型")
            .setView(scroll)
            .setNegativeButton("取消", null)
            .create()

        val allTypes = PipelineStepType.values()
        allTypes.forEachIndexed { idx, stepType ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = GradientDrawable().apply {
                    setColor(palette.surfaceContainerHigh)
                    cornerRadius = 12f * density
                    setStroke(dp(1), palette.outlineVariant)
                }
            }
            val title = TextView(this).apply {
                text = stepType.label
                setTextColor(palette.onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTypeface(null, Typeface.BOLD)
            }
            val desc = TextView(this).apply {
                text = stepTypeDescription(stepType)
                setTextColor(palette.onSurfaceVariant)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            }
            row.addView(title, matchWrap(bottom = dp(2)))
            row.addView(desc, matchWrap())

            row.setOnClickListener {
                dialog.dismiss()
                if (!requiresStepParameters(stepType)) {
                    editingSteps.add(PipelineStep(type = stepType))
                    renderSteps()
                    showToast("已添加：${stepType.label}")
                } else {
                    showStepConfigDialog(stepIndex = null, initialType = stepType, existingStep = null)
                }
            }

            listBox.addView(row, matchWrap(bottom = if (idx < allTypes.lastIndex) dp(8) else 0))
        }

        dialog.show()
    }

    private fun showStepConfigDialog(
        stepIndex: Int?,
        initialType: PipelineStepType,
        existingStep: PipelineStep?
    ) {
        if (!requiresStepParameters(initialType)) {
            AlertDialog.Builder(this)
                .setTitle(initialType.label)
                .setMessage("该步骤无需额外参数，可直接通过上移、下移调整执行顺序。")
                .setPositiveButton("确定", null)
                .show()
            return
        }

        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(8))
        }
        val scroll = ScrollView(this).apply {
            addView(form)
        }

        var patternEdit: EditText? = null
        var replacementEdit: EditText? = null
        var ignoreCaseCheck: CheckBox? = null
        var multilineCheck: CheckBox? = null
        var dotAllCheck: CheckBox? = null
        var urlSafeSwitch: SwitchCompat? = null
        var urlTemplateEdit: EditText? = null
        var contentTypeEdit: EditText? = null
        var bodyTemplateEdit: EditText? = null
        var headersEdit: EditText? = null

        when (initialType) {
            PipelineStepType.REGEX_EXTRACT,
            PipelineStepType.REGEX_REPLACE -> {
                form.addView(createSectionLabel("正则表达式"), matchWrap(bottom = dp(4)))
                val pEdit = createSingleLineEditText("例如：https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+").apply {
                    setText(existingStep?.pattern.orEmpty())
                }
                patternEdit = pEdit
                form.addView(pEdit, matchWrap(bottom = dp(10)))

                if (initialType == PipelineStepType.REGEX_REPLACE) {
                    form.addView(createSectionLabel("替换为"), matchWrap(bottom = dp(4)))
                    val rEdit = createSingleLineEditText("支持 \$1 等分组，留空则删除匹配").apply {
                        setText(existingStep?.replacement.orEmpty())
                    }
                    replacementEdit = rEdit
                    form.addView(rEdit, matchWrap(bottom = dp(10)))
                }

                form.addView(createSectionLabel("匹配标志位"), matchWrap(bottom = dp(4)))
                val flagsRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val iCheck = createFlagCheckBox("i 忽略大小写", existingStep?.ignoreCase ?: false)
                val mCheck = createFlagCheckBox("m 多行", existingStep?.multiline ?: false)
                val sCheck = createFlagCheckBox("s 点匹配换行", existingStep?.dotAll ?: false)
                ignoreCaseCheck = iCheck
                multilineCheck = mCheck
                dotAllCheck = sCheck

                flagsRow.addView(iCheck, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f))
                flagsRow.addView(mCheck, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f))
                flagsRow.addView(sCheck, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f))
                form.addView(flagsRow, matchWrap())
            }

            PipelineStepType.BASE64_ENCODE -> {
                val switchRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = GradientDrawable().apply {
                        setColor(palette.surfaceContainerHigh)
                        cornerRadius = 12f * density
                        setStroke(dp(1), palette.outlineVariant)
                    }
                }
                val labelCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                }
                val title = TextView(this).apply {
                    text = "URL-Safe 编码"
                    setTextColor(palette.onSurface)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTypeface(null, Typeface.BOLD)
                }
                val desc = TextView(this).apply {
                    text = "使用 - 和 _ 替换 + 和 /，并省略尾部 = 填充"
                    setTextColor(palette.onSurfaceVariant)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                }
                labelCol.addView(title, matchWrap(bottom = dp(2)))
                labelCol.addView(desc, matchWrap())

                val sw = createMonetSwitch(existingStep?.urlSafe ?: false)
                urlSafeSwitch = sw

                switchRow.addView(
                    labelCol,
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(10)
                    }
                )
                switchRow.addView(sw)
                form.addView(switchRow, matchWrap())
            }

            PipelineStepType.HTTP_GET -> {
                form.addView(createPlaceholderHintCard(), matchWrap(bottom = dp(12)))

                form.addView(createSectionLabel("目标 URL 模板"), matchWrap(bottom = dp(4)))
                val uEdit = createMultiLineEditText(
                    hint = "支持 {{input}}、{{input_url}}；留空则直接使用上一步输出作为 URL",
                    minLines = 2,
                    maxLines = 4
                ).apply {
                    setText(existingStep?.urlTemplate.orEmpty())
                }
                urlTemplateEdit = uEdit
                form.addView(uEdit, matchWrap(bottom = dp(10)))

                form.addView(createSectionLabel("可选请求头（每行 Key: Value）"), matchWrap(bottom = dp(4)))
                val hEdit = createMultiLineEditText(
                    hint = "例如：\nAuthorization: Bearer token\nAccept: application/json",
                    minLines = 2,
                    maxLines = 5
                ).apply {
                    setText(existingStep?.headers.orEmpty())
                }
                headersEdit = hEdit
                form.addView(hEdit, matchWrap())
            }

            PipelineStepType.HTTP_POST -> {
                form.addView(createPlaceholderHintCard(), matchWrap(bottom = dp(12)))

                form.addView(createSectionLabel("目标 URL 模板"), matchWrap(bottom = dp(4)))
                val uEdit = createMultiLineEditText(
                    hint = "支持 {{input}}、{{input_url}}；留空则直接使用上一步输出作为 URL",
                    minLines = 2,
                    maxLines = 4
                ).apply {
                    setText(existingStep?.urlTemplate.orEmpty())
                }
                urlTemplateEdit = uEdit
                form.addView(uEdit, matchWrap(bottom = dp(10)))

                form.addView(createSectionLabel("Content-Type"), matchWrap(bottom = dp(4)))
                val ctEdit = createSingleLineEditText(DEFAULT_CONTENT_TYPE).apply {
                    setText(existingStep?.contentType?.ifBlank { DEFAULT_CONTENT_TYPE } ?: DEFAULT_CONTENT_TYPE)
                }
                contentTypeEdit = ctEdit
                form.addView(ctEdit, matchWrap(bottom = dp(10)))

                form.addView(createSectionLabel("Body 模板"), matchWrap(bottom = dp(4)))
                val bEdit = createMultiLineEditText(
                    hint = "支持 {{input}}、{{input_json}}，例如：\n{\"content\": \"{{input_json}}\"}",
                    minLines = 3,
                    maxLines = 6
                ).apply {
                    setText(existingStep?.bodyTemplate.orEmpty())
                }
                bodyTemplateEdit = bEdit
                form.addView(bEdit, matchWrap(bottom = dp(10)))

                form.addView(createSectionLabel("可选请求头（每行 Key: Value）"), matchWrap(bottom = dp(4)))
                val hEdit = createMultiLineEditText(
                    hint = "例如：\nAuthorization: Bearer token",
                    minLines = 2,
                    maxLines = 5
                ).apply {
                    setText(existingStep?.headers.orEmpty())
                }
                headersEdit = hEdit
                form.addView(hEdit, matchWrap())
            }

            else -> Unit
        }

        val actionPrefix = if (stepIndex == null) "添加" else "编辑"
        val dialog = AlertDialog.Builder(this)
            .setTitle("$actionPrefix · ${initialType.label}")
            .setView(scroll)
            .setPositiveButton("确定", null)
            .setNegativeButton("取消", null)
            .create()

        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val baseStep = existingStep ?: PipelineStep(type = initialType)
            val newStep = when (initialType) {
                PipelineStepType.REGEX_EXTRACT,
                PipelineStepType.REGEX_REPLACE -> {
                    val pat = patternEdit?.text?.toString().orEmpty()
                    val iFlag = ignoreCaseCheck?.isChecked ?: false
                    val mFlag = multilineCheck?.isChecked ?: false
                    val sFlag = dotAllCheck?.isChecked ?: false
                    val err = validateRegexPattern(pat, iFlag, mFlag, sFlag)
                    if (err != null) {
                        patternEdit?.error = err
                        patternEdit?.requestFocus()
                        showToast(err)
                        return@setOnClickListener
                    }
                    baseStep.copy(
                        pattern = pat,
                        replacement = if (initialType == PipelineStepType.REGEX_REPLACE) {
                            replacementEdit?.text?.toString().orEmpty()
                        } else {
                            ""
                        },
                        ignoreCase = iFlag,
                        multiline = mFlag,
                        dotAll = sFlag
                    )
                }

                PipelineStepType.BASE64_ENCODE -> {
                    baseStep.copy(urlSafe = urlSafeSwitch?.isChecked ?: false)
                }

                PipelineStepType.HTTP_GET -> {
                    baseStep.copy(
                        urlTemplate = urlTemplateEdit?.text?.toString()?.trim().orEmpty(),
                        headers = headersEdit?.text?.toString()?.trim().orEmpty()
                    )
                }

                PipelineStepType.HTTP_POST -> {
                    val ct = contentTypeEdit?.text?.toString()?.trim().orEmpty()
                        .ifEmpty { DEFAULT_CONTENT_TYPE }
                    baseStep.copy(
                        urlTemplate = urlTemplateEdit?.text?.toString()?.trim().orEmpty(),
                        contentType = ct,
                        bodyTemplate = bodyTemplateEdit?.text?.toString().orEmpty(),
                        headers = headersEdit?.text?.toString()?.trim().orEmpty()
                    )
                }

                else -> baseStep
            }

            if (stepIndex != null && stepIndex in editingSteps.indices) {
                editingSteps[stepIndex] = newStep
            } else {
                editingSteps.add(newStep)
            }
            renderSteps()
            dialog.dismiss()
        }
    }

    private fun createPlaceholderHintCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(palette.secondaryContainer)
                cornerRadius = 12f * density
                setStroke(dp(1), palette.outlineVariant)
            }

            val title = TextView(this@PipelineEditorActivity).apply {
                text = "可用模板占位符"
                setTextColor(palette.onSecondaryContainer)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(null, Typeface.BOLD)
            }
            val body = TextView(this@PipelineEditorActivity).apply {
                text = "• {{input}}：上一步输出的原始文本\n" +
                    "• {{input_url}}：经 UTF-8 URL 编码后的文本（适合拼在 URL 参数中）\n" +
                    "• {{input_json}}：经 JSON 字符串转义后的文本（适合放进 JSON 引号内）"
                setTextColor(palette.onSecondaryContainer)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setLineSpacing(dp(2).toFloat(), 1f)
            }
            addView(title, matchWrap(bottom = dp(4)))
            addView(body, matchWrap())
        }
    }

    private fun requiresStepParameters(type: PipelineStepType): Boolean {
        return when (type) {
            PipelineStepType.BASE64_DECODE,
            PipelineStepType.URL_ENCODE,
            PipelineStepType.URL_DECODE,
            PipelineStepType.EXPAND_URL -> false

            PipelineStepType.REGEX_EXTRACT,
            PipelineStepType.REGEX_REPLACE,
            PipelineStepType.BASE64_ENCODE,
            PipelineStepType.HTTP_GET,
            PipelineStepType.HTTP_POST -> true
        }
    }

    private fun stepTypeDescription(type: PipelineStepType): String {
        return when (type) {
            PipelineStepType.REGEX_EXTRACT -> "按正则表达式提取匹配的文本片段（支持 i/m/s 标志）"
            PipelineStepType.REGEX_REPLACE -> "按正则表达式替换匹配的文本内容（支持捕获组与标志）"
            PipelineStepType.BASE64_ENCODE -> "将文本编码为 Base64，可选 URL-Safe 模式"
            PipelineStepType.BASE64_DECODE -> "将 Base64 字符串解码为 UTF-8 文本（无需参数）"
            PipelineStepType.URL_ENCODE -> "对文本执行 UTF-8 URL 编码（无需参数）"
            PipelineStepType.URL_DECODE -> "对 URL 编码字符串执行解码（无需参数）"
            PipelineStepType.EXPAND_URL -> "跟踪 HTTP 重定向还原短链接真实目标地址（无需参数）"
            PipelineStepType.HTTP_GET -> "向指定 URL 发起 GET 请求并返回响应正文"
            PipelineStepType.HTTP_POST -> "向指定 URL 发起 POST 请求并提交 Body 模板"
        }
    }

    private fun formatStepSummary(step: PipelineStep): String {
        return when (step.type) {
            PipelineStepType.REGEX_EXTRACT -> {
                val flags = formatRegexFlags(step)
                val flagSuffix = if (flags.isNotEmpty()) "  [$flags]" else ""
                "模式：${step.pattern.ifEmpty { "（未设置）" }}$flagSuffix"
            }

            PipelineStepType.REGEX_REPLACE -> {
                val flags = formatRegexFlags(step)
                val flagSuffix = if (flags.isNotEmpty()) "  [$flags]" else ""
                val repl = if (step.replacement.isEmpty()) "（空）" else step.replacement
                "模式：${step.pattern.ifEmpty { "（未设置）" }} → 替换为：$repl$flagSuffix"
            }

            PipelineStepType.BASE64_ENCODE -> {
                if (step.urlSafe) "URL-Safe：开启" else "URL-Safe：关闭（标准 Base64）"
            }

            PipelineStepType.BASE64_DECODE,
            PipelineStepType.URL_ENCODE,
            PipelineStepType.URL_DECODE,
            PipelineStepType.EXPAND_URL -> "无需额外参数"

            PipelineStepType.HTTP_GET -> {
                val urlDesc = step.urlTemplate.ifBlank { "（使用上一步输出作为 URL）" }
                val headerCount = countNonBlankLines(step.headers)
                if (headerCount > 0) "URL：$urlDesc · 请求头 $headerCount 条" else "URL：$urlDesc"
            }

            PipelineStepType.HTTP_POST -> {
                val urlDesc = step.urlTemplate.ifBlank { "（使用上一步输出作为 URL）" }
                val ct = step.contentType.ifBlank { DEFAULT_CONTENT_TYPE }
                val headerCount = countNonBlankLines(step.headers)
                val bodyPreview = step.bodyTemplate.trim().replace('\n', ' ')
                val parts = mutableListOf("URL：$urlDesc", "类型：$ct")
                if (bodyPreview.isNotEmpty()) {
                    val clipped = if (bodyPreview.length > 40) "${bodyPreview.take(40)}…" else bodyPreview
                    parts.add("Body：$clipped")
                }
                if (headerCount > 0) {
                    parts.add("请求头 $headerCount 条")
                }
                parts.joinToString(" · ")
            }
        }
    }

    private fun formatRegexFlags(step: PipelineStep): String {
        return buildString {
            if (step.ignoreCase) append('i')
            if (step.multiline) append('m')
            if (step.dotAll) append('s')
        }
    }

    private fun countNonBlankLines(text: String): Int {
        if (text.isBlank()) return 0
        return text.lineSequence().count { it.isNotBlank() }
    }

    private fun validateRegexPattern(
        patternText: String,
        ignoreCase: Boolean,
        multiline: Boolean,
        dotAll: Boolean
    ): String? {
        if (patternText.isEmpty()) return "请输入正则表达式"
        var flags = 0
        if (ignoreCase) flags = flags or Pattern.CASE_INSENSITIVE
        if (multiline) flags = flags or Pattern.MULTILINE
        if (dotAll) flags = flags or Pattern.DOTALL
        return runCatching {
            Pattern.compile(patternText, flags)
            null
        }.getOrElse { e ->
            "正则语法错误：${e.message ?: "无效表达式"}"
        }
    }

    private fun circledNumber(index: Int): String {
        val oneBased = index + 1
        return if (oneBased in 1..20) {
            ('\u2460'.code + oneBased - 1).toChar().toString()
        } else {
            "($oneBased)"
        }
    }

    private fun createCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(palette.surfaceContainer)
                cornerRadius = 16f * density
                setStroke(dp(1), palette.outlineVariant)
            }
        }
    }

    private fun createSectionLabel(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(palette.onSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
        }
    }

    private fun createSingleLineEditText(hint: String): EditText {
        return EditText(this).apply {
            this.hint = hint
            isSingleLine = true
            setTextColor(palette.onSurface)
            setHintTextColor(palette.onSurfaceMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(palette.surface)
                cornerRadius = 10f * density
                setStroke(dp(1), palette.outlineVariant)
            }
        }
    }

    private fun createMultiLineEditText(hint: String, minLines: Int, maxLines: Int): EditText {
        return EditText(this).apply {
            this.hint = hint
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            this.minLines = minLines
            this.maxLines = maxLines
            gravity = Gravity.TOP or Gravity.START
            isVerticalScrollBarEnabled = true
            setTextColor(palette.onSurface)
            setHintTextColor(palette.onSurfaceMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(palette.surface)
                cornerRadius = 10f * density
                setStroke(dp(1), palette.outlineVariant)
            }
        }
    }

    private fun createFlagCheckBox(label: String, checked: Boolean): CheckBox {
        return CheckBox(this).apply {
            text = label
            isChecked = checked
            setTextColor(palette.onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            buttonTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(palette.primary, palette.outline)
            )
        }
    }

    private fun createMonetSwitch(checked: Boolean): SwitchCompat {
        return SwitchCompat(this).apply {
            isChecked = checked
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(palette.primary, palette.outline)
            )
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(palette.primaryContainer, palette.surfaceVariant)
            )
        }
    }

    private fun createPillButton(
        label: String,
        bgColor: Int,
        fgColor: Int,
        strokeColor: Int? = null,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(11), dp(7), dp(11), dp(7))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = 10f * density
                if (strokeColor != null) {
                    setStroke(dp(1), strokeColor)
                }
            }
            setOnClickListener { onClick() }
        }
    }

    private fun createStepControlButton(
        label: String,
        enabled: Boolean,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.4f
            setTextColor(palette.onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(9), dp(6), dp(9), dp(6))
            background = GradientDrawable().apply {
                setColor(palette.surface)
                cornerRadius = 9f * density
                setStroke(dp(1), palette.outlineVariant)
            }
            if (enabled) {
                setOnClickListener { onClick() }
            }
        }
    }

    private fun createActionButton(
        label: String,
        bgColor: Int,
        fgColor: Int,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = 12f * density
            }
            setOnClickListener { onClick() }
        }
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun matchWrap(bottom: Int = 0): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = bottom }
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    companion object {
        private const val DEFAULT_CONTENT_TYPE = "application/json; charset=utf-8"
    }
}
