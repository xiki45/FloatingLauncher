package com.ouo.launcher.module.clipboard

import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
import com.ouo.launcher.theme.FloatingLauncherTheme
import com.ouo.launcher.theme.MonetTheme
import java.util.regex.Pattern

/**
 * Full-screen Material 3 (Material You) editor activity for managing clipboard text-processing pipelines.
 */
class PipelineEditorActivity : AppCompatActivity() {

    private data class StepConfigRequest(
        val stepIndex: Int?,
        val type: PipelineStepType,
        val existingStep: PipelineStep?
    )

    private lateinit var store: TextPipelineStore

    private var pipelines by mutableStateOf<List<TextPipeline>>(emptyList())
    private var isEditing by mutableStateOf(false)
    private var editingPipelineId by mutableStateOf<String?>(null)
    private var editingTitle by mutableStateOf("")
    private var editingTitleError by mutableStateOf<String?>(null)
    private var editingSteps by mutableStateOf<List<PipelineStep>>(emptyList())

    private var pipelineToDelete by mutableStateOf<TextPipeline?>(null)
    private var showResetDefaultsDialog by mutableStateOf(false)
    private var showAddStepTypeDialog by mutableStateOf(false)
    private var stepConfigRequest by mutableStateOf<StepConfigRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = TextPipelineStore(this)
        pipelines = store.loadAll()

        applySystemBars()
        registerBackHandler()

        setContentView(
            ComposeView(this).apply {
                setContent {
                    FloatingLauncherTheme {
                        PipelineEditorScreen()
                    }
                }
            }
        )
    }

    override fun onResume() {
        super.onResume()
        if (!isEditing) {
            pipelines = store.loadAll()
        }
    }

    private fun applySystemBars() {
        val palette = MonetTheme.resolve(this)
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

    private fun showListMode() {
        isEditing = false
        editingPipelineId = null
        editingTitle = ""
        editingTitleError = null
        editingSteps = emptyList()
        showAddStepTypeDialog = false
        stepConfigRequest = null
        pipelines = store.loadAll()
    }

    private fun enterEditMode(pipeline: TextPipeline?) {
        isEditing = true
        editingPipelineId = pipeline?.id
        editingTitle = pipeline?.title.orEmpty()
        editingTitleError = null
        editingSteps = pipeline?.steps.orEmpty()
    }

    private fun swapSteps(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in editingSteps.indices || toIndex !in editingSteps.indices) return
        val mutable = editingSteps.toMutableList()
        val temp = mutable[fromIndex]
        mutable[fromIndex] = mutable[toIndex]
        mutable[toIndex] = temp
        editingSteps = mutable
    }

    private fun saveEditingPipeline() {
        val title = editingTitle.trim()
        if (title.isEmpty()) {
            editingTitleError = "请输入流程名称"
            showToast("请输入流程名称")
            return
        }
        if (editingSteps.isEmpty()) {
            showToast("请至少添加一个处理步骤")
            return
        }

        val currentId = editingPipelineId
        if (currentId == null) {
            store.add(title, editingSteps)
            showToast("已保存新流程「$title」")
        } else {
            val updated = store.update(currentId, title, editingSteps)
            if (updated) {
                showToast("已保存流程「$title」")
            } else {
                store.add(title, editingSteps)
                showToast("已保存流程「$title」")
            }
        }
        showListMode()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun PipelineEditorScreen() {
        val colorScheme = MaterialTheme.colorScheme
        val topAppBarState = rememberTopAppBarState()
        val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(topAppBarState)

        LaunchedEffect(isEditing) {
            topAppBarState.contentOffset = 0f
        }

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "文本处理流程",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isEditing) {
                                Text(
                                    text = if (editingPipelineId != null) "编辑流程" else "新建流程",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { handleBackAction() }) {
                            @Suppress("DEPRECATION")
                            Icon(
                                imageVector = Icons.Rounded.ArrowBack,
                                contentDescription = "返回"
                            )
                        }
                    },
                    actions = {
                        if (!isEditing) {
                            TextButton(
                                onClick = { showResetDefaultsDialog = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "重置默认",
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            FilledTonalButton(
                                onClick = { enterEditMode(pipeline = null) },
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .defaultMinSize(minWidth = 1.dp, minHeight = 36.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = colorScheme.primaryContainer,
                                    contentColor = colorScheme.onPrimaryContainer
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "新建",
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = colorScheme.background,
                        scrolledContainerColor = colorScheme.surfaceContainer
                    ),
                    scrollBehavior = scrollBehavior
                )
            },
            bottomBar = {
                if (isEditing) {
                    EditorBottomBar(
                        onCancel = { showListMode() },
                        onSave = { saveEditingPipeline() }
                    )
                }
            }
        ) { innerPadding ->
            if (!isEditing) {
                PipelineListContent(innerPadding = innerPadding)
            } else {
                PipelineEditContent(innerPadding = innerPadding)
            }
        }

        pipelineToDelete?.let { target ->
            DeletePipelineConfirmDialog(
                pipeline = target,
                onDismiss = { pipelineToDelete = null },
                onConfirm = {
                    if (store.delete(target.id)) {
                        showToast("已删除「${target.title}」")
                    }
                    pipelineToDelete = null
                    pipelines = store.loadAll()
                }
            )
        }

        if (showResetDefaultsDialog) {
            ResetDefaultsConfirmDialog(
                onDismiss = { showResetDefaultsDialog = false },
                onConfirm = {
                    pipelines = store.resetDefaults()
                    showResetDefaultsDialog = false
                    showToast("已重置为默认流程")
                }
            )
        }

        if (showAddStepTypeDialog) {
            AddStepTypeDialog(
                onDismiss = { showAddStepTypeDialog = false },
                onSelectType = { stepType ->
                    showAddStepTypeDialog = false
                    if (!requiresStepParameters(stepType)) {
                        editingSteps = editingSteps + PipelineStep(type = stepType)
                        showToast("已添加：${stepType.label}")
                    } else {
                        stepConfigRequest = StepConfigRequest(
                            stepIndex = null,
                            type = stepType,
                            existingStep = null
                        )
                    }
                }
            )
        }

        stepConfigRequest?.let { req ->
            StepConfigDialog(
                request = req,
                onDismiss = { stepConfigRequest = null },
                onConfirm = { newStep ->
                    val idx = req.stepIndex
                    editingSteps = if (idx != null && idx in editingSteps.indices) {
                        editingSteps.toMutableList().apply { this[idx] = newStep }
                    } else {
                        editingSteps + newStep
                    }
                    stepConfigRequest = null
                }
            )
        }
    }

    @Composable
    private fun PipelineListContent(innerPadding: PaddingValues) {
        val colorScheme = MaterialTheme.colorScheme

        if (pipelines.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = 2.dp,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "暂无文本处理流程",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "点击右上角「+ 新建」创建多步骤处理流程，或点击「重置默认」恢复内置预设。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                        ) {
                            OutlinedButton(onClick = { showResetDefaultsDialog = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("重置默认")
                            }
                            Button(onClick = { enterEditMode(pipeline = null) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("新建流程")
                            }
                        }
                    }
                }
            }
            return
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(pipelines, key = { it.id }) { pipeline ->
                PipelineCard(
                    pipeline = pipeline,
                    onEdit = { enterEditMode(pipeline) },
                    onDelete = { pipelineToDelete = pipeline }
                )
            }
        }
    }

    @Composable
    private fun PipelineCard(
        pipeline: TextPipeline,
        onEdit: () -> Unit,
        onDelete: () -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        val chainSummary = remember(pipeline.steps) {
            if (pipeline.steps.isEmpty()) {
                "暂无步骤"
            } else {
                pipeline.steps.mapIndexed { stepIdx, step ->
                    "${circledNumber(stepIdx)} ${step.type.label}"
                }.joinToString(" → ")
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 2.dp,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = pipeline.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "${pipeline.steps.size} 步",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = chainSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 20.sp
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = onEdit,
                        modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 36.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "编辑",
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    FilledTonalButton(
                        onClick = onDelete,
                        modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 36.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colorScheme.errorContainer,
                            contentColor = colorScheme.onErrorContainer
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "删除",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun PipelineEditContent(innerPadding: PaddingValues) {
        val colorScheme = MaterialTheme.colorScheme

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "pipeline_name_card") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = 2.dp,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = editingTitle,
                            onValueChange = {
                                editingTitle = it
                                if (editingTitleError != null && it.isNotBlank()) {
                                    editingTitleError = null
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("流程名称") },
                            placeholder = { Text("例如：短链展开并提取链接") },
                            singleLine = true,
                            isError = editingTitleError != null,
                            supportingText = editingTitleError?.let { err ->
                                { Text(err) }
                            },
                            shape = RoundedCornerShape(14.dp)
                        )
                    }
                }
            }

            item(key = "steps_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "处理步骤（${editingSteps.size} 步）",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onBackground
                    )
                    FilledTonalButton(
                        onClick = { showAddStepTypeDialog = true },
                        modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 36.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colorScheme.primaryContainer,
                            contentColor = colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "添加步骤",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (editingSteps.isEmpty()) {
                item(key = "steps_empty") {
                    Surface(
                        onClick = { showAddStepTypeDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 1.dp,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "当前还没有步骤，点击上方「+ 添加步骤」选择处理节点。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(editingSteps, key = { _, step -> step.id }) { index, step ->
                    StepCard(
                        index = index,
                        totalCount = editingSteps.size,
                        step = step,
                        onMoveUp = { swapSteps(index, index - 1) },
                        onMoveDown = { swapSteps(index, index + 1) },
                        onEdit = {
                            if (!requiresStepParameters(step.type)) {
                                showToast("该步骤无需额外参数")
                            } else {
                                stepConfigRequest = StepConfigRequest(
                                    stepIndex = index,
                                    type = step.type,
                                    existingStep = step
                                )
                            }
                        },
                        onDelete = {
                            editingSteps = editingSteps.toMutableList().apply {
                                if (index in indices) removeAt(index)
                            }
                        }
                    )
                }
            }
        }
    }

    @Composable
    private fun StepCard(
        index: Int,
        totalCount: Int,
        step: PipelineStep,
        onMoveUp: () -> Unit,
        onMoveDown: () -> Unit,
        onEdit: () -> Unit,
        onDelete: () -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        val summary = remember(step) { formatStepSummary(step) }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 2.dp,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colorScheme.primaryContainer
                    ) {
                        Text(
                            text = circledNumber(index),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = step.type.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = onMoveUp,
                        enabled = index > 0,
                        modifier = Modifier.size(36.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = colorScheme.surfaceContainerHigh,
                            contentColor = colorScheme.onSurface
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = "上移",
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    FilledTonalIconButton(
                        onClick = onMoveDown,
                        enabled = index < totalCount - 1,
                        modifier = Modifier.size(36.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = colorScheme.surfaceContainerHigh,
                            contentColor = colorScheme.onSurface
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "下移",
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    FilledTonalButton(
                        onClick = onEdit,
                        modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 36.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colorScheme.secondaryContainer,
                            contentColor = colorScheme.onSecondaryContainer
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "编辑",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    FilledTonalButton(
                        onClick = onDelete,
                        modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 36.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colorScheme.errorContainer,
                            contentColor = colorScheme.onErrorContainer
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "删除",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun EditorBottomBar(
        onCancel: () -> Unit,
        onSave: () -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        Surface(
            modifier = Modifier.fillMaxWidth(),
            tonalElevation = 4.dp
        ) {
            Column {
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "取消",
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = onSave,
                        modifier = Modifier
                            .weight(1.4f)
                            .height(46.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "保存流程",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun DeletePipelineConfirmDialog(
        pipeline: TextPipeline,
        onDismiss: () -> Unit,
        onConfirm: () -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("删除流程") },
            text = { Text("确定要删除「${pipeline.title}」吗？删除后无法恢复。") },
            confirmButton = {
                Button(
                    onClick = onConfirm,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.error,
                        contentColor = colorScheme.onError
                    )
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
            }
        )
    }

    @Composable
    private fun ResetDefaultsConfirmDialog(
        onDismiss: () -> Unit,
        onConfirm: () -> Unit
    ) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("重置默认流程") },
            text = { Text("确定恢复为默认文本处理流程吗？当前的自定义流程修改将被覆盖。") },
            confirmButton = {
                Button(onClick = onConfirm) {
                    Text("重置")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
            }
        )
    }

    @Composable
    private fun AddStepTypeDialog(
        onDismiss: () -> Unit,
        onSelectType: (PipelineStepType) -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        val allTypes = remember { PipelineStepType.entries }

        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("选择步骤类型") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allTypes.forEach { stepType ->
                        Surface(
                            onClick = { onSelectType(stepType) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f))
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = stepType.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = stepTypeDescription(stepType),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
            }
        )
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun StepConfigDialog(
        request: StepConfigRequest,
        onDismiss: () -> Unit,
        onConfirm: (PipelineStep) -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        val existing = request.existingStep
        val stepType = request.type
        val actionPrefix = if (request.stepIndex == null) "添加" else "编辑"

        var pattern by remember(request) { mutableStateOf(existing?.pattern.orEmpty()) }
        var replacement by remember(request) { mutableStateOf(existing?.replacement.orEmpty()) }
        var ignoreCase by remember(request) { mutableStateOf(existing?.ignoreCase ?: false) }
        var multiline by remember(request) { mutableStateOf(existing?.multiline ?: false) }
        var dotAll by remember(request) { mutableStateOf(existing?.dotAll ?: false) }
        var showEmptyPatternError by remember(request) { mutableStateOf(false) }

        var urlSafe by remember(request) { mutableStateOf(existing?.urlSafe ?: false) }

        var urlTemplate by remember(request) { mutableStateOf(existing?.urlTemplate.orEmpty()) }
        var contentType by remember(request) {
            mutableStateOf(existing?.contentType?.ifBlank { DEFAULT_CONTENT_TYPE } ?: DEFAULT_CONTENT_TYPE)
        }
        var bodyTemplate by remember(request) { mutableStateOf(existing?.bodyTemplate.orEmpty()) }
        var headers by remember(request) { mutableStateOf(existing?.headers.orEmpty()) }

        val livePatternError = remember(pattern, ignoreCase, multiline, dotAll) {
            if (pattern.isEmpty()) {
                null
            } else {
                validateRegexPattern(pattern, ignoreCase, multiline, dotAll)
            }
        }
        val displayedPatternError = livePatternError ?: if (showEmptyPatternError && pattern.isEmpty()) {
            "请输入正则表达式"
        } else {
            null
        }

        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("$actionPrefix · ${stepType.label}") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (stepType) {
                        PipelineStepType.REGEX_EXTRACT,
                        PipelineStepType.REGEX_REPLACE -> {
                            OutlinedTextField(
                                value = pattern,
                                onValueChange = {
                                    pattern = it
                                    if (it.isNotEmpty()) {
                                        showEmptyPatternError = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("正则表达式") },
                                placeholder = {
                                    Text("例如：https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+")
                                },
                                singleLine = true,
                                isError = displayedPatternError != null,
                                supportingText = displayedPatternError?.let { err ->
                                    { Text(err) }
                                },
                                shape = RoundedCornerShape(12.dp)
                            )

                            if (stepType == PipelineStepType.REGEX_REPLACE) {
                                OutlinedTextField(
                                    value = replacement,
                                    onValueChange = { replacement = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("替换为") },
                                    placeholder = { Text("支持 \$1 等分组，留空则删除匹配") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "匹配标志位",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    RegexFlagFilterChip(
                                        label = "i 忽略大小写",
                                        selected = ignoreCase,
                                        onClick = { ignoreCase = !ignoreCase }
                                    )
                                    RegexFlagFilterChip(
                                        label = "m 多行",
                                        selected = multiline,
                                        onClick = { multiline = !multiline }
                                    )
                                    RegexFlagFilterChip(
                                        label = "s 点匹配换行",
                                        selected = dotAll,
                                        onClick = { dotAll = !dotAll }
                                    )
                                }
                            }
                        }

                        PipelineStepType.BASE64_ENCODE -> {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { urlSafe = !urlSafe },
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = "URL-Safe 编码",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = colorScheme.onSurface
                                        )
                                        Text(
                                            text = "使用 - 和 _ 替换 + 和 /，并省略尾部 = 填充",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = urlSafe,
                                        onCheckedChange = { urlSafe = it }
                                    )
                                }
                            }
                        }

                        PipelineStepType.HTTP_GET -> {
                            PlaceholderHintCard()

                            OutlinedTextField(
                                value = urlTemplate,
                                onValueChange = { urlTemplate = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("目标 URL 模板") },
                                placeholder = {
                                    Text("支持 {{input}}、{{input_url}}；留空则直接使用上一步输出作为 URL")
                                },
                                minLines = 2,
                                maxLines = 4,
                                shape = RoundedCornerShape(12.dp)
                            )

                            OutlinedTextField(
                                value = headers,
                                onValueChange = { headers = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("可选请求头（每行 Key: Value）") },
                                placeholder = {
                                    Text("例如：\nAuthorization: Bearer token\nAccept: application/json")
                                },
                                minLines = 2,
                                maxLines = 5,
                                shape = RoundedCornerShape(12.dp)
                            )
                        }

                        PipelineStepType.HTTP_POST -> {
                            PlaceholderHintCard()

                            OutlinedTextField(
                                value = urlTemplate,
                                onValueChange = { urlTemplate = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("目标 URL 模板") },
                                placeholder = {
                                    Text("支持 {{input}}、{{input_url}}；留空则直接使用上一步输出作为 URL")
                                },
                                minLines = 2,
                                maxLines = 4,
                                shape = RoundedCornerShape(12.dp)
                            )

                            OutlinedTextField(
                                value = contentType,
                                onValueChange = { contentType = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Content-Type") },
                                placeholder = { Text(DEFAULT_CONTENT_TYPE) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp)
                            )

                            OutlinedTextField(
                                value = bodyTemplate,
                                onValueChange = { bodyTemplate = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Body 模板") },
                                placeholder = {
                                    Text("支持 {{input}}、{{input_json}}，例如：\n{\"content\": \"{{input_json}}\"}")
                                },
                                minLines = 3,
                                maxLines = 6,
                                shape = RoundedCornerShape(12.dp)
                            )

                            OutlinedTextField(
                                value = headers,
                                onValueChange = { headers = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("可选请求头（每行 Key: Value）") },
                                placeholder = { Text("例如：\nAuthorization: Bearer token") },
                                minLines = 2,
                                maxLines = 5,
                                shape = RoundedCornerShape(12.dp)
                            )
                        }

                        else -> Unit
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val baseStep = existing ?: PipelineStep(type = stepType)
                        val newStep = when (stepType) {
                            PipelineStepType.REGEX_EXTRACT,
                            PipelineStepType.REGEX_REPLACE -> {
                                val err = validateRegexPattern(pattern, ignoreCase, multiline, dotAll)
                                if (err != null) {
                                    if (pattern.isEmpty()) {
                                        showEmptyPatternError = true
                                    }
                                    showToast(err)
                                    return@Button
                                }
                                baseStep.copy(
                                    pattern = pattern,
                                    replacement = if (stepType == PipelineStepType.REGEX_REPLACE) {
                                        replacement
                                    } else {
                                        ""
                                    },
                                    ignoreCase = ignoreCase,
                                    multiline = multiline,
                                    dotAll = dotAll
                                )
                            }

                            PipelineStepType.BASE64_ENCODE -> {
                                baseStep.copy(urlSafe = urlSafe)
                            }

                            PipelineStepType.HTTP_GET -> {
                                baseStep.copy(
                                    urlTemplate = urlTemplate.trim(),
                                    headers = headers.trim()
                                )
                            }

                            PipelineStepType.HTTP_POST -> {
                                val ct = contentType.trim().ifEmpty { DEFAULT_CONTENT_TYPE }
                                baseStep.copy(
                                    urlTemplate = urlTemplate.trim(),
                                    contentType = ct,
                                    bodyTemplate = bodyTemplate,
                                    headers = headers.trim()
                                )
                            }

                            else -> baseStep
                        }
                        onConfirm(newStep)
                    }
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
            }
        )
    }

    @Composable
    private fun RegexFlagFilterChip(
        label: String,
        selected: Boolean,
        onClick: () -> Unit
    ) {
        FilterChip(
            selected = selected,
            onClick = onClick,
            leadingIcon = if (selected) {
                {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                }
            } else {
                null
            },
            label = {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1
                )
            }
        )
    }

    @Composable
    private fun PlaceholderHintCard() {
        val colorScheme = MaterialTheme.colorScheme
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = colorScheme.secondaryContainer,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "可用模板占位符",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSecondaryContainer
                )
                Text(
                    text = "• {{input}}：上一步输出的原始文本\n" +
                        "• {{input_url}}：经 UTF-8 URL 编码后的文本（适合拼在 URL 参数中）\n" +
                        "• {{input_json}}：经 JSON 字符串转义后的文本（适合放进 JSON 引号内）",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSecondaryContainer,
                    lineHeight = 17.sp
                )
            }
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

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val DEFAULT_CONTENT_TYPE = "application/json; charset=utf-8"
    }
}
