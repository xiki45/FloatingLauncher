package com.ouo.launcher

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ouo.launcher.core.ConfigBackupManager
import com.ouo.launcher.core.ModuleConfig
import com.ouo.launcher.core.ModuleRegistry
import com.ouo.launcher.core.TriggerConfig
import com.ouo.launcher.core.TriggerEdge
import com.ouo.launcher.module.clipboard.PipelineEditorActivity
import com.ouo.launcher.module.clipboard.TextPipelineStore
import com.ouo.launcher.module.launcher.AppLauncherPrefs
import com.ouo.launcher.module.launcher.AppRepository
import com.ouo.launcher.overlay.OverlayHostService
import com.ouo.launcher.theme.FloatingLauncherTheme
import com.ouo.launcher.theme.MonetTheme
import com.ouo.launcher.trigger.OverlayAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private data class MainUiState(
        val canDrawOverlays: Boolean = false,
        val isServiceRunning: Boolean = false,
        val isAccessibilityEnabled: Boolean = false,
        val triggerEdge: TriggerEdge = TriggerEdge.RIGHT,
        val verticalPercent: Int = 52,
        val alphaPercent: Int = 78,
        val heightDp: Int = TriggerConfig.DEFAULT_HEIGHT_DP,
        val barWidthDp: Int = TriggerConfig.DEFAULT_BAR_WIDTH_DP,
        val hideInLandscape: Boolean = TriggerConfig.DEFAULT_HIDE_IN_LANDSCAPE,
        val autoStartOnBoot: Boolean = TriggerConfig.DEFAULT_AUTO_START_ON_BOOT,
        val orderedModuleIds: List<String> = emptyList(),
        val enabledModules: Map<String, Boolean> = emptyMap(),
        val pipelineCount: Int = 0,
        val dismissOnRailRelease: Boolean = false
    )

    private lateinit var triggerConfig: TriggerConfig
    private lateinit var moduleConfig: ModuleConfig
    private lateinit var appLauncherPrefs: AppLauncherPrefs
    private lateinit var appRepository: AppRepository
    private lateinit var textPipelineStore: TextPipelineStore

    private var uiState by mutableStateOf(MainUiState())
    private var hiddenAppsDialogVisible by mutableStateOf(false)
    private var hiddenAppsList by mutableStateOf<List<Pair<String, String>>>(emptyList())

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            val json = ConfigBackupManager.exportToJson(this)
            contentResolver.openOutputStream(uri)?.use { output ->
                output.write(json.toByteArray(Charsets.UTF_8))
                output.flush()
            } ?: error("无法打开目标文件")
        }.onSuccess {
            showToast("已导出配置到文件")
        }.onFailure { err ->
            showToast("导出失败：${err.message ?: "未知错误"}")
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val rawJson = runCatching {
            contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            } ?: error("无法读取所选文件")
        }.getOrElse { err ->
            showToast("读取失败：${err.message ?: "未知错误"}")
            return@registerForActivityResult
        }
        onConfigImported(ConfigBackupManager.importFromJson(this, rawJson))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        triggerConfig = TriggerConfig(this)
        moduleConfig = ModuleConfig(this)
        appLauncherPrefs = AppLauncherPrefs(this)
        appRepository = AppRepository(this)
        textPipelineStore = TextPipelineStore(this)

        applySystemBars()
        refreshState()

        setContentView(
            ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    FloatingLauncherTheme {
                        MainScreen()
                    }
                }
            }
        )
    }

    override fun onResume() {
        super.onResume()
        applySystemBars()
        refreshState()
    }

    override fun onDestroy() {
        appRepository.shutdown()
        super.onDestroy()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun MainScreen() {
        val state = uiState
        val scope = rememberCoroutineScope()
        val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
        val knownIds = remember { ModuleRegistry.allDescriptors.map { it.id } }
        val titlesById = remember { ModuleRegistry.allDescriptors.associate { it.id to it.title } }

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "悬浮启动器",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "首字母滑动启动 · 文本处理 · 常用文本 · 快捷方式",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { refreshState() }) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "刷新状态"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    scrollBehavior = scrollBehavior
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                StatusOverviewCard(state = state)

                CoreControlButtons(
                    onRequestOverlay = { requestOverlayPermission() },
                    onStartService = {
                        ensureNotificationPermission()
                        if (!Settings.canDrawOverlays(this@MainActivity)) {
                            requestOverlayPermission()
                        } else {
                            OverlayHostService.start(this@MainActivity)
                            refreshState()
                            scope.launch {
                                delay(200)
                                refreshState()
                            }
                        }
                    },
                    onOpenAccessibility = { openAccessibilitySettings() },
                    onStopService = {
                        OverlayHostService.stop(this@MainActivity)
                        scope.launch {
                            delay(200)
                            refreshState()
                        }
                    }
                )

                QuickLaunchGrid(
                    onOpenModule = { moduleId -> openOverlayModule(moduleId) }
                )

                TriggerSettingsCard(
                    state = state,
                    onToggleEdge = {
                        triggerConfig.edge = if (triggerConfig.edge == TriggerEdge.RIGHT) {
                            TriggerEdge.LEFT
                        } else {
                            TriggerEdge.RIGHT
                        }
                        OverlayHostService.updateTrigger(this@MainActivity)
                        refreshState()
                    },
                    onVerticalPosChange = { percent ->
                        triggerConfig.verticalRatio = percent / 100f
                        OverlayHostService.updateTrigger(this@MainActivity)
                        uiState = uiState.copy(verticalPercent = percent)
                    },
                    onAlphaChange = { percent ->
                        triggerConfig.alpha = percent / 100f
                        OverlayHostService.updateTrigger(this@MainActivity)
                        uiState = uiState.copy(alphaPercent = percent)
                    },
                    onHeightChange = { heightDp ->
                        triggerConfig.heightDp = heightDp
                        OverlayHostService.updateTrigger(this@MainActivity)
                        uiState = uiState.copy(heightDp = heightDp)
                    },
                    onBarWidthChange = { barWidthDp ->
                        triggerConfig.barWidthDp = barWidthDp
                        OverlayHostService.updateTrigger(this@MainActivity)
                        uiState = uiState.copy(barWidthDp = barWidthDp)
                    },
                    onHideInLandscapeChange = { checked ->
                        triggerConfig.hideInLandscape = checked
                        OverlayHostService.updateTrigger(this@MainActivity)
                        uiState = uiState.copy(hideInLandscape = checked)
                    }
                )

                ModuleManagementCard(
                    state = state,
                    titlesById = titlesById,
                    onAutoStartChange = { checked ->
                        triggerConfig.autoStartOnBoot = checked
                        uiState = uiState.copy(autoStartOnBoot = checked)
                    },
                    onMoveUp = { moduleId ->
                        if (moduleConfig.moveUp(moduleId, knownIds)) {
                            OverlayHostService.reloadModules(this@MainActivity)
                            refreshState()
                        }
                    },
                    onMoveDown = { moduleId ->
                        if (moduleConfig.moveDown(moduleId, knownIds)) {
                            OverlayHostService.reloadModules(this@MainActivity)
                            refreshState()
                        }
                    },
                    onToggleModule = { moduleId, checked ->
                        val updated = moduleConfig.setEnabled(moduleId, checked, knownIds)
                        if (!updated) {
                            showToast("至少需要保留一个启用的模块")
                        } else {
                            OverlayHostService.reloadModules(this@MainActivity)
                            refreshState()
                        }
                    }
                )

                PipelineCard(
                    pipelineCount = state.pipelineCount,
                    onManagePipelines = {
                        startActivity(Intent(this@MainActivity, PipelineEditorActivity::class.java))
                    }
                )

                AppLauncherCard(
                    dismissOnRailRelease = state.dismissOnRailRelease,
                    onDismissOnRailReleaseChange = { checked ->
                        appLauncherPrefs.dismissOnRailRelease = checked
                        uiState = uiState.copy(dismissOnRailRelease = checked)
                    },
                    onManageHiddenApps = { openHiddenAppsDialog() }
                )

                BackupCard(
                    onExportFile = {
                        exportBackupLauncher.launch("floating_launcher_backup.json")
                    },
                    onImportFile = {
                        importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onCopyClipboard = { copyBackupToClipboard() },
                    onImportClipboard = { importBackupFromClipboard() }
                )
            }
        }

        if (hiddenAppsDialogVisible && hiddenAppsList.isNotEmpty()) {
            HiddenAppsDialog(
                hiddenApps = hiddenAppsList,
                onRestoreSingle = { pkg, label ->
                    appLauncherPrefs.setHidden(pkg, false)
                    val remaining = hiddenAppsList.filterNot { it.first == pkg }
                    hiddenAppsList = remaining
                    showToast("已恢复显示：$label")
                    if (remaining.isEmpty()) {
                        hiddenAppsDialogVisible = false
                    }
                },
                onRestoreAll = {
                    val count = hiddenAppsList.size
                    hiddenAppsList.forEach { (pkg, _) ->
                        appLauncherPrefs.setHidden(pkg, false)
                    }
                    hiddenAppsList = emptyList()
                    hiddenAppsDialogVisible = false
                    showToast("已恢复全部 $count 个隐藏应用")
                },
                onDismiss = {
                    hiddenAppsDialogVisible = false
                }
            )
        }
    }

    @Composable
    private fun StatusOverviewCard(state: MainUiState) {
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatusItemRow(
                    icon = if (state.canDrawOverlays) Icons.Rounded.Check else Icons.Rounded.Close,
                    text = if (state.canDrawOverlays) {
                        "悬浮窗权限：已授予"
                    } else {
                        "悬浮窗权限：未授予（请先点击下方授权）"
                    },
                    tint = if (state.canDrawOverlays) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
                StatusItemRow(
                    icon = if (state.isServiceRunning) Icons.Rounded.PlayArrow else Icons.Rounded.Info,
                    text = if (state.isServiceRunning) {
                        "悬浮服务状态：运行中（前台常驻）"
                    } else {
                        "悬浮服务状态：未启动"
                    },
                    tint = if (state.isServiceRunning) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                StatusItemRow(
                    icon = if (state.isAccessibilityEnabled) Icons.Rounded.Check else Icons.Rounded.Info,
                    text = if (state.isAccessibilityEnabled) {
                        "无障碍自动拉起：已启用（覆盖安装/重启后可自动恢复）"
                    } else {
                        "无障碍自动拉起：未启用（可选，仅用于自动拉起悬浮窗）"
                    },
                    tint = if (state.isAccessibilityEnabled) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }

    @Composable
    private fun StatusItemRow(
        icon: ImageVector,
        text: String,
        tint: Color
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = tint
            )
        }
    }

    @Composable
    private fun CoreControlButtons(
        onRequestOverlay: () -> Unit,
        onStartService: () -> Unit,
        onOpenAccessibility: () -> Unit,
        onStopService: () -> Unit
    ) {
        val buttonShape = RoundedCornerShape(14.dp)
        val buttonPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = onRequestOverlay,
                modifier = Modifier.fillMaxWidth(),
                shape = buttonShape,
                contentPadding = buttonPadding,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            ) {
                Text(
                    text = "1. 授予悬浮窗权限 (SYSTEM_ALERT_WINDOW)",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = onStartService,
                modifier = Modifier.fillMaxWidth(),
                shape = buttonShape,
                contentPadding = buttonPadding
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "2. 启动悬浮窗常驻服务",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FilledTonalButton(
                onClick = onOpenAccessibility,
                modifier = Modifier.fillMaxWidth(),
                shape = buttonShape,
                contentPadding = buttonPadding,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            ) {
                Text(
                    text = "3. 开启无障碍自动拉起（可选 · 适配无障碍管理器）",
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FilledTonalButton(
                onClick = onStopService,
                modifier = Modifier.fillMaxWidth(),
                shape = buttonShape,
                contentPadding = buttonPadding,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                )
            ) {
                Text(
                    text = "停止悬浮窗服务",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    @Composable
    private fun QuickLaunchGrid(
        onOpenModule: (String) -> Unit
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickModuleButton(
                    label = "应用启动",
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenModule(ModuleRegistry.MODULE_APP_LAUNCHER) }
                )
                QuickModuleButton(
                    label = "文本处理",
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenModule(ModuleRegistry.MODULE_CLIPBOARD) }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickModuleButton(
                    label = "常用文本",
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenModule(ModuleRegistry.MODULE_SNIPPETS) }
                )
                QuickModuleButton(
                    label = "快捷方式",
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenModule(ModuleRegistry.MODULE_QUICK_ACTIONS) }
                )
            }
        }
    }

    @Composable
    private fun QuickModuleButton(
        label: String,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        FilledTonalButton(
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface
            )
        ) {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    @Composable
    private fun TriggerSettingsCard(
        state: MainUiState,
        onToggleEdge: () -> Unit,
        onVerticalPosChange: (Int) -> Unit,
        onAlphaChange: (Int) -> Unit,
        onHeightChange: (Int) -> Unit,
        onBarWidthChange: (Int) -> Unit,
        onHideInLandscapeChange: (Boolean) -> Unit
    ) {
        val sideLabel = if (state.triggerEdge == TriggerEdge.RIGHT) "右侧边缘" else "左侧边缘"

        SectionCard(title = "触发条设置") {
            Text(
                text = "• 屏幕边缘悬浮条：按住并滑动直接选字母/应用，松手打开；轻点展开面板；长按上下拖动调整位置。\n" +
                    "• 通知栏常驻入口：点击直接呼出启动器或文本处理。\n" +
                    "• 下拉快捷开关（Quick Settings Tile）：添加“悬浮启动器”磁贴随时呼出。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FilledTonalButton(
                onClick = onToggleEdge,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            ) {
                Text(
                    text = "切换悬浮触发条位置（当前：$sideLabel）",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            TriggerSliderRow(
                value = state.verticalPercent,
                valueRange = 15..85,
                label = { percent -> "悬浮触发条上下位置：$percent%（15% ~ 85%）" },
                onValueCommitted = onVerticalPosChange
            )

            TriggerSliderRow(
                value = state.alphaPercent,
                valueRange = 20..100,
                label = { percent -> "悬浮触发条透明度：$percent%（20% ~ 100%）" },
                onValueCommitted = onAlphaChange
            )

            TriggerSliderRow(
                value = state.heightDp,
                valueRange = TriggerConfig.MIN_HEIGHT_DP..TriggerConfig.MAX_HEIGHT_DP,
                label = { height -> "悬浮触发条高度：${height}dp（64dp ~ 180dp）" },
                onValueCommitted = onHeightChange
            )

            TriggerSliderRow(
                value = state.barWidthDp,
                valueRange = TriggerConfig.MIN_BAR_WIDTH_DP..TriggerConfig.MAX_BAR_WIDTH_DP,
                label = { width -> "悬浮触发条粗细：${width}dp（5dp ~ 16dp）" },
                onValueCommitted = onBarWidthChange
            )

            SwitchSettingRow(
                label = "横屏自动隐藏触发条",
                checked = state.hideInLandscape,
                onCheckedChange = onHideInLandscapeChange
            )
        }
    }

    @Composable
    private fun TriggerSliderRow(
        value: Int,
        valueRange: IntRange,
        label: (Int) -> String,
        onValueCommitted: (Int) -> Unit
    ) {
        var dragging by remember { mutableStateOf(false) }
        var sliderPosition by remember { mutableFloatStateOf(value.toFloat()) }

        LaunchedEffect(value) {
            if (!dragging) {
                sliderPosition = value.toFloat()
            }
        }

        val currentInt = sliderPosition.roundToInt().coerceIn(valueRange.first, valueRange.last)

        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label(currentInt),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = sliderPosition,
                onValueChange = { next ->
                    dragging = true
                    val prevRounded = sliderPosition.roundToInt().coerceIn(valueRange.first, valueRange.last)
                    sliderPosition = next
                    val nextRounded = next.roundToInt().coerceIn(valueRange.first, valueRange.last)
                    if (nextRounded != prevRounded) {
                        onValueCommitted(nextRounded)
                    }
                },
                onValueChangeFinished = {
                    dragging = false
                    val finalInt = sliderPosition.roundToInt().coerceIn(valueRange.first, valueRange.last)
                    sliderPosition = finalInt.toFloat()
                    onValueCommitted(finalInt)
                },
                valueRange = valueRange.first.toFloat()..valueRange.last.toFloat(),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    @Composable
    private fun ModuleManagementCard(
        state: MainUiState,
        titlesById: Map<String, String>,
        onAutoStartChange: (Boolean) -> Unit,
        onMoveUp: (String) -> Unit,
        onMoveDown: (String) -> Unit,
        onToggleModule: (String, Boolean) -> Unit
    ) {
        SectionCard(title = "系统与模块管理") {
            SwitchSettingRow(
                label = "开机自动启动悬浮服务",
                checked = state.autoStartOnBoot,
                onCheckedChange = onAutoStartChange
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text(
                text = "面板模块排序与开关",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.orderedModuleIds.forEachIndexed { index, moduleId ->
                    val enabled = state.enabledModules[moduleId] ?: true
                    val title = titlesById[moduleId] ?: moduleId
                    ModuleOrderRow(
                        title = title,
                        canMoveUp = index > 0,
                        canMoveDown = index < state.orderedModuleIds.lastIndex,
                        checked = enabled,
                        onMoveUp = { onMoveUp(moduleId) },
                        onMoveDown = { onMoveDown(moduleId) },
                        onCheckedChange = { checked -> onToggleModule(moduleId, checked) }
                    )
                }
            }
        }
    }

    @Composable
    private fun ModuleOrderRow(
        title: String,
        canMoveUp: Boolean,
        canMoveDown: Boolean,
        checked: Boolean,
        onMoveUp: () -> Unit,
        onMoveDown: () -> Unit,
        onCheckedChange: (Boolean) -> Unit
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onMoveUp,
                    enabled = canMoveUp
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "上移 $title"
                    )
                }
                IconButton(
                    onClick = onMoveDown,
                    enabled = canMoveDown
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "下移 $title"
                    )
                }
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange
                )
            }
        }
    }

    @Composable
    private fun PipelineCard(
        pipelineCount: Int,
        onManagePipelines: () -> Unit
    ) {
        SectionCard(title = "文本处理流程（Pipeline）") {
            Text(
                text = "当前已保存 $pipelineCount 条组合处理流程，可在悬浮窗“流程”标签中一键执行。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FilledTonalButton(
                onClick = onManagePipelines,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            ) {
                Text("管理文本处理流程")
            }
        }
    }

    @Composable
    private fun AppLauncherCard(
        dismissOnRailRelease: Boolean,
        onDismissOnRailReleaseChange: (Boolean) -> Unit,
        onManageHiddenApps: () -> Unit
    ) {
        SectionCard(title = "应用启动器管理") {
            SwitchSettingRow(
                label = "字母滑动松手自动关闭面板（未选应用）",
                checked = dismissOnRailRelease,
                onCheckedChange = onDismissOnRailReleaseChange
            )
            Text(
                text = "对边缘滑入与点击侧边栏后的字母条滑动统一生效；关闭时松手会停留在当前列表。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "长按启动器内的应用图标可置顶、重命名或隐藏；可在此恢复已隐藏的应用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FilledTonalButton(
                onClick = onManageHiddenApps,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            ) {
                Text("管理已隐藏应用（恢复显示）")
            }
        }
    }

    @Composable
    private fun BackupCard(
        onExportFile: () -> Unit,
        onImportFile: () -> Unit,
        onCopyClipboard: () -> Unit,
        onImportClipboard: () -> Unit
    ) {
        SectionCard(title = "配置备份与恢复") {
            Text(
                text = "支持导出或恢复触发条、模块排序、正则规则、应用别名/置顶及快捷方式。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onExportFile,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Text("导出到文件", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        onClick = onImportFile,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    ) {
                        Text("从文件恢复", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onCopyClipboard,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Text("复制到剪贴板", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        onClick = onImportClipboard,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Text("从剪贴板恢复", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    @Composable
    private fun HiddenAppsDialog(
        hiddenApps: List<Pair<String, String>>,
        onRestoreSingle: (String, String) -> Unit,
        onRestoreAll: () -> Unit,
        onDismiss: () -> Unit
    ) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(text = "隐藏的应用（点击恢复）")
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    hiddenApps.forEach { (pkg, label) ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onRestoreSingle(pkg, label) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = pkg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                FilledTonalButton(
                                    onClick = { onRestoreSingle(pkg, label) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                ) {
                                    Text(
                                        text = "恢复",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onRestoreAll) {
                    Text("全部恢复")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text("关闭")
                }
            }
        )
    }

    @Composable
    private fun SectionCard(
        title: String,
        content: @Composable ColumnScope.() -> Unit
    ) {
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                content()
            }
        }
    }

    @Composable
    private fun SwitchSettingRow(
        label: String,
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp)
            )
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }

    private fun openHiddenAppsDialog() {
        appRepository.loadHiddenAppsAsync { hiddenList ->
            if (isFinishing || isDestroyed) return@loadHiddenAppsAsync
            if (hiddenList.isEmpty()) {
                showToast("当前没有隐藏的应用")
                return@loadHiddenAppsAsync
            }
            hiddenAppsList = hiddenList
            hiddenAppsDialogVisible = true
        }
    }

    private fun copyBackupToClipboard() {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val json = ConfigBackupManager.exportToJson(this)
        clipboard.setPrimaryClip(ClipData.newPlainText("floating_launcher_backup", json))
        showToast("已复制配置 JSON 到剪贴板")
    }

    private fun importBackupFromClipboard() {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        if (!clipboard.hasPrimaryClip()) {
            showToast("剪贴板为空")
            return
        }
        val desc = clipboard.primaryClipDescription
        val hasTextMime = desc != null && (
            desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
                desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
            )
        val hasImageMime = desc != null && (0 until desc.mimeTypeCount).any {
            desc.getMimeType(it).startsWith("image/", ignoreCase = true)
        }
        if (hasImageMime && !hasTextMime) {
            showToast("剪贴板为图片内容，无法导入")
            return
        }
        val clip = clipboard.primaryClip
        val rawText = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0)?.text?.toString().orEmpty()
        } else {
            ""
        }
        if (rawText.isBlank()) {
            showToast("剪贴板中没有文本内容")
            return
        }
        onConfigImported(ConfigBackupManager.importFromJson(this, rawText))
    }

    private fun onConfigImported(result: Result<String>) {
        result.onSuccess { message ->
            OverlayHostService.updateTrigger(this)
            OverlayHostService.reloadModules(this)
            refreshState()
            showToast(message)
        }.onFailure { err ->
            showToast("导入失败：${err.message ?: "JSON 格式无效"}")
        }
    }

    private fun openOverlayModule(moduleId: String) {
        if (Settings.canDrawOverlays(this)) {
            OverlayHostService.openPanel(this, moduleId)
        } else {
            requestOverlayPermission()
        }
    }

    private fun applySystemBars() {
        val palette = MonetTheme.resolve(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = AndroidColor.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = AndroidColor.TRANSPARENT
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = !palette.isDark
        controller.isAppearanceLightNavigationBars = !palette.isDark
    }

    private fun refreshState() {
        val knownIds = ModuleRegistry.allDescriptors.map { it.id }
        val orderedIds = moduleConfig.getOrderedModuleIds(knownIds)
        val enabledMap = orderedIds.associateWith { moduleConfig.isEnabled(it) }

        uiState = MainUiState(
            canDrawOverlays = Settings.canDrawOverlays(this),
            isServiceRunning = OverlayHostService.isRunning,
            isAccessibilityEnabled = OverlayAccessibilityService.isEnabledInSettings(this),
            triggerEdge = triggerConfig.edge,
            verticalPercent = (triggerConfig.verticalRatio * 100f).roundToInt().coerceIn(15, 85),
            alphaPercent = (triggerConfig.alpha * 100f).roundToInt().coerceIn(20, 100),
            heightDp = triggerConfig.heightDp.coerceIn(
                TriggerConfig.MIN_HEIGHT_DP,
                TriggerConfig.MAX_HEIGHT_DP
            ),
            barWidthDp = triggerConfig.barWidthDp.coerceIn(
                TriggerConfig.MIN_BAR_WIDTH_DP,
                TriggerConfig.MAX_BAR_WIDTH_DP
            ),
            hideInLandscape = triggerConfig.hideInLandscape,
            autoStartOnBoot = triggerConfig.autoStartOnBoot,
            orderedModuleIds = orderedIds,
            enabledModules = enabledMap,
            pipelineCount = textPipelineStore.loadAll().size,
            dismissOnRailRelease = appLauncherPrefs.dismissOnRailRelease
        )
    }

    private fun requestOverlayPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
    }

    private fun openAccessibilitySettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }.onFailure {
            showToast("无法打开系统无障碍设置")
        }
    }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    REQ_NOTIFICATIONS
                )
            }
        }
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val REQ_NOTIFICATIONS = 2001
    }
}
