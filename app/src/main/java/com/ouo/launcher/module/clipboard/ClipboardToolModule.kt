package com.ouo.launcher.module.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ouo.launcher.core.ModuleRegistry
import com.ouo.launcher.core.OverlayHostContext
import com.ouo.launcher.core.OverlayModule
import java.util.concurrent.Executors
import java.util.regex.Pattern

/**
 * Floating clipboard text-processing module built with Jetpack Compose Material 3 (Material You).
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

    private var hostRef: OverlayHostContext? = null
    private var appContextRef: Context? = null
    private var clipboardManager: ClipboardManager? = null
    private var ruleStore: RegexRuleStore? = null
    private var pipelineStore: TextPipelineStore? = null

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var isRunningAsync = false
    private var pendingAutoReadOnFocus = false

    private var inputText by mutableStateOf("")
    private var outputText by mutableStateOf("")
    private var statusMessage by mutableStateOf("就绪 · 切到此面板会自动尝试读取剪贴板")
    private var statusIsError by mutableStateOf(false)
    private var isLoading by mutableStateOf(false)

    private var inputScrollResetTick by mutableIntStateOf(0)
    private var outputScrollResetTick by mutableIntStateOf(0)

    private var currentMode by mutableStateOf(Mode.PIPELINE)
    private var pipelines by mutableStateOf<List<TextPipeline>>(emptyList())
    private var customRules by mutableStateOf<List<CustomRegexRule>>(emptyList())

    private var showAddRuleForm by mutableStateOf(false)
    private var newRuleName by mutableStateOf("")
    private var newRuleExtract by mutableStateOf(false)

    private var regexPattern by mutableStateOf("")
    private var regexReplacement by mutableStateOf("")
    private var flagIgnoreCase by mutableStateOf(false)
    private var flagMultiline by mutableStateOf(false)
    private var flagDotAll by mutableStateOf(false)

    private var httpUrl by mutableStateOf("")
    private var httpHeaders by mutableStateOf("")
    private var httpBody by mutableStateOf("")

    private var base64UrlSafe by mutableStateOf(false)

    private fun ensureDependencies(context: Context) {
        if (appContextRef == null) {
            appContextRef = context.applicationContext
        }
        if (clipboardManager == null) {
            clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        }
        if (ruleStore == null) {
            ruleStore = RegexRuleStore(context)
        }
        if (pipelineStore == null) {
            pipelineStore = TextPipelineStore(context)
        }
    }

    private fun refreshStores() {
        pipelines = pipelineStore?.loadAll().orEmpty()
        customRules = ruleStore?.loadAll().orEmpty()
    }

    override fun onShow() {
        refreshStores()
    }

    override fun onDestroy() {
        ioExecutor.shutdownNow()
        mainHandler.removeCallbacksAndMessages(null)
    }

    override fun onWindowFocusGained() {
        if (clipboardManager == null) {
            if (inputText.isEmpty()) {
                pendingAutoReadOnFocus = true
            }
            return
        }
        if (inputText.isEmpty()) {
            readClipboard(silent = true)
        }
    }

    @Composable
    override fun Content(host: OverlayHostContext) {
        LaunchedEffect(host) {
            hostRef = host
            ensureDependencies(host.appContext)
            refreshStores()
            if (pendingAutoReadOnFocus) {
                pendingAutoReadOnFocus = false
                if (inputText.isEmpty()) {
                    readClipboard(silent = true)
                }
            }
        }

        val colorScheme = MaterialTheme.colorScheme
        val pageScrollState = rememberScrollState()
        val inputScrollState = rememberScrollState()
        val outputScrollState = rememberScrollState()

        LaunchedEffect(inputScrollResetTick) {
            inputScrollState.scrollTo(0)
        }
        LaunchedEffect(outputScrollResetTick) {
            outputScrollState.scrollTo(0)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(pageScrollState)
                .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top clipboard quick actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactActionButton(
                    label = "读取",
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = { readClipboard(silent = false) }
                )
                CompactActionButton(
                    label = "写回",
                    containerColor = colorScheme.secondaryContainer,
                    contentColor = colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                    onClick = { writeOutputToClipboard() }
                )
                CompactActionButton(
                    label = "复用结果",
                    containerColor = colorScheme.surfaceContainerHigh,
                    contentColor = colorScheme.onSurface,
                    modifier = Modifier.weight(1.35f),
                    onClick = { moveOutputToInput() }
                )
                CompactActionButton(
                    label = "清空",
                    containerColor = colorScheme.errorContainer,
                    contentColor = colorScheme.onErrorContainer,
                    modifier = Modifier.weight(0.95f),
                    onClick = {
                        inputText = ""
                        outputText = ""
                        inputScrollResetTick++
                        outputScrollResetTick++
                        showStatus("已清空", isError = false)
                    }
                )
            }

            // Input box
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FieldSectionLabel("输入文本")
                var inputFocused by remember { mutableStateOf(false) }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.surface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (inputFocused) colorScheme.primary else colorScheme.outlineVariant
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(88.dp)
                            .verticalScroll(inputScrollState)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        BasicTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            textStyle = TextStyle(
                                color = colorScheme.onSurface,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp
                            ),
                            cursorBrush = SolidColor(colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 72.dp)
                                .onFocusChanged { inputFocused = it.isFocused },
                            decorationBox = { innerTextField ->
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    if (inputText.isEmpty()) {
                                        Text(
                                            text = "点击“读取”或粘贴文本...",
                                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                            fontSize = 12.5.sp,
                                            lineHeight = 17.sp
                                        )
                                    }
                                    innerTextField()
                                }
                            }
                        )
                    }
                }
            }

            // 5-mode horizontal FilterChip switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Mode.entries.forEach { mode ->
                    val selected = currentMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { currentMode = mode },
                        modifier = Modifier.height(32.dp),
                        leadingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        } else {
                            null
                        },
                        label = {
                            Text(
                                text = mode.label,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    )
                }
            }

            // Mode-specific M3 surfaceContainer group card
            when (currentMode) {
                Mode.PIPELINE -> PipelineSection(host)
                Mode.REGEX -> RegexSection(host)
                Mode.HTTP -> HttpSection()
                Mode.BASE64 -> Base64Section()
                Mode.URL -> UrlSection()
            }

            // Async progress indicator + status bar
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AnimatedVisibility(
                    visible = isLoading,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = colorScheme.primary,
                        trackColor = colorScheme.surfaceContainerHigh
                    )
                }

                Text(
                    text = statusMessage,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = if (statusIsError) colorScheme.error else colorScheme.secondary
                )
            }

            // Output box: SelectionContainer + scrollable Text (triggers OverlayTextToolbar without IME)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FieldSectionLabel("处理结果")
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.surface,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(92.dp)
                            .verticalScroll(outputScrollState)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        if (outputText.isEmpty()) {
                            Text(
                                text = "处理结果将显示在这里...",
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp
                            )
                        } else {
                            key(outputScrollResetTick) {
                                SelectionContainer {
                                    Text(
                                        text = outputText,
                                        color = colorScheme.onSurface,
                                        fontSize = 12.5.sp,
                                        lineHeight = 17.sp,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun PipelineSection(host: OverlayHostContext) {
        val colorScheme = MaterialTheme.colorScheme
        val haptic = LocalHapticFeedback.current

        ModeGroupCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "点击执行 · 长按删除",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    onClick = { openPipelineEditor(host) },
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.secondaryContainer,
                    contentColor = colorScheme.onSecondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "编辑流程",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }

            if (pipelines.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = "暂无处理流程，点击右上角「编辑流程」新建",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 14.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    pipelines.forEach { pipeline ->
                        val stepsPreview = if (pipeline.steps.isEmpty()) {
                            "（无步骤）"
                        } else {
                            pipeline.steps.joinToString(" → ") { it.type.label }
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClick = {
                                        val input = inputText
                                        runAsyncTask("正在执行流程：${pipeline.title}...") {
                                            TextPipelineExecutor.execute(input, pipeline)
                                        }
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (pipelineStore?.delete(pipeline.id) == true) {
                                            pipelines = pipelineStore?.loadAll().orEmpty()
                                            showStatus("已删除流程：${pipeline.title}", isError = false)
                                            host.showToast("已删除流程：${pipeline.title}")
                                        }
                                    }
                                ),
                            shape = RoundedCornerShape(12.dp),
                            color = colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = pipeline.title,
                                        color = colorScheme.onSurface,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = stepsPreview,
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun RegexSection(host: OverlayHostContext) {
        val colorScheme = MaterialTheme.colorScheme
        val haptic = LocalHapticFeedback.current

        ModeGroupCard {
            // Presets + custom rules chip bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = showAddRuleForm,
                    onClick = { showAddRuleForm = !showAddRuleForm },
                    modifier = Modifier.height(32.dp),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    label = {
                        Text(
                            text = "新增规则",
                            fontSize = 11.5.sp,
                            maxLines = 1
                        )
                    }
                )

                customRules.forEach { rule ->
                    Surface(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .combinedClickable(
                                onClick = {
                                    regexPattern = rule.pattern
                                    regexReplacement = rule.replacement
                                    flagIgnoreCase = rule.ignoreCase
                                    flagMultiline = rule.multiline
                                    flagDotAll = rule.dotAll
                                    if (rule.isExtract) runRegexExtract() else runRegexReplace()
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (ruleStore?.delete(rule.id) == true) {
                                        customRules = ruleStore?.loadAll().orEmpty()
                                        showStatus("已删除自定义规则：${rule.title}", isError = false)
                                        host.showToast("已删除规则：${rule.title}")
                                    }
                                }
                            ),
                        shape = RoundedCornerShape(8.dp),
                        color = colorScheme.secondaryContainer,
                        contentColor = colorScheme.onSecondaryContainer,
                        border = BorderStroke(1.dp, colorScheme.secondary)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = rule.title,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }

                ClipboardProcessor.REGEX_PRESETS.forEach { preset ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            regexPattern = preset.pattern
                            regexReplacement = preset.replacement
                            flagIgnoreCase = false
                            flagMultiline = false
                            flagDotAll = false
                            if (preset.isExtract) runRegexExtract() else runRegexReplace()
                        },
                        modifier = Modifier.height(32.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = colorScheme.primaryContainer,
                            labelColor = colorScheme.onPrimaryContainer
                        ),
                        border = null,
                        label = {
                            Text(
                                text = preset.title,
                                fontSize = 11.5.sp,
                                maxLines = 1
                            )
                        }
                    )
                }
            }

            // Collapsible add-custom-rule form
            AnimatedVisibility(
                visible = showAddRuleForm,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, colorScheme.secondary)
                ) {
                    Column(
                        modifier = Modifier.padding(9.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "将下方当前正则保存为自定义规则（长按规则标签可删除）",
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = colorScheme.secondary
                        )
                        CompactSingleLineField(
                            value = newRuleName,
                            onValueChange = { newRuleName = it },
                            placeholder = "规则名称（如：提取邮箱 / 清理前缀）"
                        )
                        FilterChip(
                            selected = newRuleExtract,
                            onClick = { newRuleExtract = !newRuleExtract },
                            modifier = Modifier.height(32.dp),
                            leadingIcon = if (newRuleExtract) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            } else {
                                null
                            },
                            label = {
                                Text(
                                    text = "作为“正则提取”规则（默认替换）",
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CompactActionButton(
                                label = "保存规则",
                                containerColor = colorScheme.secondary,
                                contentColor = colorScheme.onSecondary,
                                modifier = Modifier.weight(1f),
                                onClick = { saveCustomRule() }
                            )
                            CompactActionButton(
                                label = "取消",
                                containerColor = colorScheme.surfaceContainer,
                                contentColor = colorScheme.onSurface,
                                modifier = Modifier.weight(0.7f),
                                onClick = { showAddRuleForm = false }
                            )
                        }
                    }
                }
            }

            CompactSingleLineField(
                value = regexPattern,
                onValueChange = { regexPattern = it },
                placeholder = "正则表达式（例如：\\d+ 或 https?://\\S+）"
            )

            CompactSingleLineField(
                value = regexReplacement,
                onValueChange = { regexReplacement = it },
                placeholder = "替换为（支持 $1、$2 分组，留空即删除匹配项）"
            )

            // Compact i / m / s flags
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlagFilterChip(
                    label = "忽略大小写(i)",
                    selected = flagIgnoreCase,
                    onClick = { flagIgnoreCase = !flagIgnoreCase }
                )
                FlagFilterChip(
                    label = "多行(m)",
                    selected = flagMultiline,
                    onClick = { flagMultiline = !flagMultiline }
                )
                FlagFilterChip(
                    label = "换行(s)",
                    selected = flagDotAll,
                    onClick = { flagDotAll = !flagDotAll }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CompactActionButton(
                    label = "正则替换",
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = { runRegexReplace() }
                )
                CompactActionButton(
                    label = "正则提取",
                    containerColor = colorScheme.secondary,
                    contentColor = colorScheme.onSecondary,
                    modifier = Modifier.weight(1f),
                    onClick = { runRegexExtract() }
                )
            }
        }
    }

    @Composable
    private fun HttpSection() {
        val colorScheme = MaterialTheme.colorScheme

        ModeGroupCard {
            Button(
                onClick = {
                    val input = inputText
                    runAsyncTask("正在展开短链...") {
                        HttpTextClient.expandShortUrl(input)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 36.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary
                )
            ) {
                Text(
                    text = "一键展开短链（追重定向）",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }

            CompactSingleLineField(
                value = httpUrl,
                onValueChange = { httpUrl = it },
                placeholder = "目标 URL（GET 留空则用上方输入，支持 {{input}}）"
            )

            CompactMultiLineField(
                value = httpHeaders,
                onValueChange = { httpHeaders = it },
                placeholder = "可选 Header（每行 Key: Value）",
                height = 64.dp
            )

            CompactMultiLineField(
                value = httpBody,
                onValueChange = { httpBody = it },
                placeholder = "POST Body（支持 {{input}} / {{input_json}}）",
                height = 72.dp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CompactActionButton(
                    label = "发送 GET",
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val input = inputText
                        val urlTemplate = httpUrl
                        val rawHeaders = httpHeaders
                        runAsyncTask("正在发送 GET 请求...") {
                            HttpTextClient.httpGet(urlTemplate, input, rawHeaders)
                        }
                    }
                )
                CompactActionButton(
                    label = "发送 POST",
                    containerColor = colorScheme.secondary,
                    contentColor = colorScheme.onSecondary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val input = inputText
                        val urlTemplate = httpUrl
                        val rawHeaders = httpHeaders
                        val bodyTemplate = httpBody
                        runAsyncTask("正在发送 POST 请求...") {
                            HttpTextClient.httpPost(
                                urlTemplate,
                                bodyTemplate,
                                input,
                                "application/json; charset=utf-8",
                                rawHeaders
                            )
                        }
                    }
                )
            }
        }
    }

    @Composable
    private fun Base64Section() {
        val colorScheme = MaterialTheme.colorScheme

        ModeGroupCard {
            FilterChip(
                selected = base64UrlSafe,
                onClick = { base64UrlSafe = !base64UrlSafe },
                modifier = Modifier.height(32.dp),
                leadingIcon = if (base64UrlSafe) {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                } else {
                    null
                },
                label = {
                    Text(
                        text = "编码时使用 URL-Safe（无 = 填充）",
                        fontSize = 11.5.sp,
                        maxLines = 1
                    )
                }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CompactActionButton(
                    label = "Base64 编码",
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        applyResult(
                            ClipboardProcessor.base64Encode(
                                inputText,
                                urlSafe = base64UrlSafe
                            )
                        )
                    }
                )
                CompactActionButton(
                    label = "Base64 解码",
                    containerColor = colorScheme.secondary,
                    contentColor = colorScheme.onSecondary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        applyResult(ClipboardProcessor.base64Decode(inputText))
                    }
                )
            }
        }
    }

    @Composable
    private fun UrlSection() {
        val colorScheme = MaterialTheme.colorScheme

        ModeGroupCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CompactActionButton(
                    label = "URL 编码",
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        applyResult(ClipboardProcessor.urlEncode(inputText))
                    }
                )
                CompactActionButton(
                    label = "URL 解码",
                    containerColor = colorScheme.secondary,
                    contentColor = colorScheme.onSecondary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        applyResult(ClipboardProcessor.urlDecode(inputText))
                    }
                )
            }
        }
    }

    @Composable
    private fun ModeGroupCard(content: @Composable ColumnScope.() -> Unit) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        }
    }

    @Composable
    private fun FieldSectionLabel(text: String) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    @Composable
    private fun CompactActionButton(
        label: String,
        containerColor: Color,
        contentColor: Color,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(10.dp),
            color = containerColor,
            contentColor = contentColor
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp)
            ) {
                Text(
                    text = label,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    @Composable
    private fun FlagFilterChip(
        label: String,
        selected: Boolean,
        onClick: () -> Unit
    ) {
        FilterChip(
            selected = selected,
            onClick = onClick,
            modifier = Modifier.height(30.dp),
            leadingIcon = if (selected) {
                {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                }
            } else {
                null
            },
            label = {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        )
    }

    @Composable
    private fun CompactSingleLineField(
        value: String,
        onValueChange: (String) -> Unit,
        placeholder: String
    ) {
        val colorScheme = MaterialTheme.colorScheme
        var focused by remember { mutableStateOf(false) }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = colorScheme.surface,
            border = BorderStroke(
                width = 1.dp,
                color = if (focused) colorScheme.primary else colorScheme.outlineVariant
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = colorScheme.onSurface,
                        fontSize = 12.sp
                    ),
                    cursorBrush = SolidColor(colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused },
                    decorationBox = { innerTextField ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (value.isEmpty()) {
                                Text(
                                    text = placeholder,
                                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            }
        }
    }

    @Composable
    private fun CompactMultiLineField(
        value: String,
        onValueChange: (String) -> Unit,
        placeholder: String,
        height: Dp
    ) {
        val colorScheme = MaterialTheme.colorScheme
        var focused by remember { mutableStateOf(false) }
        val scrollState = rememberScrollState()
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = colorScheme.surface,
            border = BorderStroke(
                width = 1.dp,
                color = if (focused) colorScheme.primary else colorScheme.outlineVariant
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = TextStyle(
                        color = colorScheme.onSurface,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    ),
                    cursorBrush = SolidColor(colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = (height - 16.dp).coerceAtLeast(32.dp))
                        .onFocusChanged { focused = it.isFocused },
                    decorationBox = { innerTextField ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (value.isEmpty()) {
                                Text(
                                    text = placeholder,
                                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            }
        }
    }

    private fun openPipelineEditor(host: OverlayHostContext) {
        host.dismissPanel()
        val targetContext = appContextRef ?: host.appContext
        val intent = Intent(targetContext, PipelineEditorActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            targetContext.startActivity(intent)
        }.onFailure { err ->
            showStatus("无法打开流程编辑器：${err.message ?: "未知错误"}", isError = true)
        }
    }

    private fun saveCustomRule() {
        val title = newRuleName.trim()
        val pattern = regexPattern
        val replacement = regexReplacement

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
            isExtract = newRuleExtract,
            ignoreCase = flagIgnoreCase,
            multiline = flagMultiline,
            dotAll = flagDotAll
        )
        newRuleName = ""
        showAddRuleForm = false
        customRules = ruleStore?.loadAll().orEmpty()
        showStatus("已保存自定义规则：$title（长按可删除）", isError = false)
        hostRef?.showToast("已保存规则：$title")
    }

    private fun runAsyncTask(loadingMessage: String, block: () -> TransformResult) {
        if (isRunningAsync) {
            showStatus("正在执行，请稍候...", isError = false)
            hostRef?.showToast("正在执行，请稍候...")
            return
        }
        isRunningAsync = true
        isLoading = true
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
                    isLoading = false
                    applyResult(result)
                }
            }
        } catch (t: Throwable) {
            isRunningAsync = false
            isLoading = false
            showStatus("无法执行：${t.message ?: "后台服务已停止"}", isError = true)
        }
    }

    private fun runRegexReplace() {
        val result = ClipboardProcessor.regexReplace(
            input = inputText,
            patternText = regexPattern,
            replacement = regexReplacement,
            ignoreCase = flagIgnoreCase,
            multiline = flagMultiline,
            dotAll = flagDotAll
        )
        applyResult(result)
    }

    private fun runRegexExtract() {
        val result = ClipboardProcessor.regexExtract(
            input = inputText,
            patternText = regexPattern,
            ignoreCase = flagIgnoreCase,
            multiline = flagMultiline,
            dotAll = flagDotAll
        )
        applyResult(result)
    }

    private fun applyResult(result: TransformResult) {
        when (result) {
            is TransformResult.Success -> {
                outputText = result.output
                outputScrollResetTick++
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
                inputText = ""
                inputScrollResetTick++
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
                inputText = ""
                inputScrollResetTick++
                val msg = if (item?.uri != null || hasImageMime) {
                    "剪贴板为图片或非文本内容，已略过（读取结果为空）"
                } else {
                    "剪贴板中没有文本内容"
                }
                showStatus(msg, isError = item?.uri == null && !hasImageMime)
            }
            return
        }
        inputText = text
        inputScrollResetTick++
        showStatus("已读取剪贴板（${text.length} 字符）", isError = false)
    }

    private fun writeOutputToClipboard() {
        val out = outputText
        if (out.isEmpty()) {
            showStatus("处理结果为空，无需写回", isError = true)
            return
        }
        clipboardManager?.setPrimaryClip(ClipData.newPlainText("FloatingLauncher", out))
        showStatus("已写回剪贴板（${out.length} 字符）", isError = false)
        hostRef?.showToast("已复制到剪贴板")
    }

    private fun moveOutputToInput() {
        val out = outputText
        if (out.isEmpty()) {
            showStatus("当前没有可传递的处理结果", isError = true)
            return
        }
        inputText = out
        inputScrollResetTick++
        showStatus("已将处理结果送入输入框，可继续链式处理", isError = false)
    }

    private fun showStatus(message: String, isError: Boolean) {
        statusIsError = isError
        statusMessage = message
    }
}
