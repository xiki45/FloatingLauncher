package com.ouo.launcher

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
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
import com.ouo.launcher.theme.MonetColors
import com.ouo.launcher.theme.MonetTheme
import com.ouo.launcher.trigger.OverlayAccessibilityService
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private data class SliderBinding(
        val label: TextView,
        val seekBar: SeekBar
    )

    private data class ButtonSpec(
        val label: String,
        val bgColor: Int,
        val fgColor: Int,
        val onClick: () -> Unit
    )

    private lateinit var triggerConfig: TriggerConfig
    private lateinit var moduleConfig: ModuleConfig
    private lateinit var appLauncherPrefs: AppLauncherPrefs
    private lateinit var appRepository: AppRepository
    private lateinit var textPipelineStore: TextPipelineStore
    private lateinit var colors: MonetColors

    private lateinit var overlayStatusText: TextView
    private lateinit var serviceStatusText: TextView
    private lateinit var accessibilityStatusText: TextView
    private lateinit var edgeToggleBtn: TextView
    private lateinit var verticalPosSlider: SliderBinding
    private lateinit var alphaSlider: SliderBinding
    private lateinit var heightSlider: SliderBinding
    private lateinit var barWidthSlider: SliderBinding
    private lateinit var hideInLandscapeSwitch: SwitchCompat
    private lateinit var autoStartSwitch: SwitchCompat
    private lateinit var moduleListContainer: LinearLayout
    private lateinit var pipelineSummaryText: TextView

    private var density = 1f
    private var isUpdatingUi = false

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
        density = resources.displayMetrics.density
        colors = MonetTheme.resolve(this)

        applySystemBars()

        val scroll = ScrollView(this).apply {
            setBackgroundColor(colors.background)
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(48), dp(20), dp(32))
        }

        val title = TextView(this).apply {
            text = "悬浮应用启动器"
            setTextColor(colors.onBackground)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
        }
        val subtitle = TextView(this).apply {
            text = "首字母滑动启动 · 文本处理 · 常用文本 · 快捷方式"
            setTextColor(colors.onSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        root.addView(title, matchWrap(bottom = dp(6)))
        root.addView(subtitle, matchWrap(bottom = dp(20)))

        // Status card
        val statusCard = createCard()
        overlayStatusText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        serviceStatusText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        accessibilityStatusText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        statusCard.addView(overlayStatusText, matchWrap(bottom = dp(6)))
        statusCard.addView(serviceStatusText, matchWrap(bottom = dp(6)))
        statusCard.addView(accessibilityStatusText, matchWrap())
        root.addView(statusCard, matchWrap(bottom = dp(16)))

        // Permissions & Service controls
        root.addView(
            createButton(
                "1. 授予悬浮窗权限 (SYSTEM_ALERT_WINDOW)",
                colors.primaryContainer,
                colors.onPrimaryContainer
            ) {
                requestOverlayPermission()
            },
            matchWrap(bottom = dp(10))
        )

        root.addView(
            createButton(
                "2. 启动悬浮窗常驻服务",
                colors.primary,
                colors.onPrimary
            ) {
                ensureNotificationPermission()
                if (!Settings.canDrawOverlays(this)) {
                    requestOverlayPermission()
                } else {
                    OverlayHostService.start(this)
                    refreshStatus()
                }
            },
            matchWrap(bottom = dp(10))
        )

        root.addView(
            createButton(
                "3. 开启无障碍自动拉起（可选 · 适配无障碍管理器）",
                colors.secondaryContainer,
                colors.onSecondaryContainer
            ) {
                openAccessibilitySettings()
            },
            matchWrap(bottom = dp(10))
        )

        root.addView(
            createButton(
                "停止悬浮窗服务",
                colors.errorContainer,
                colors.onErrorContainer
            ) {
                OverlayHostService.stop(this)
                root.postDelayed({ refreshStatus() }, 200)
            },
            matchWrap(bottom = dp(16))
        )

        // Quick launch buttons (4 modules, 2x2 grid)
        val quickRow1 = createButtonRow(
            listOf(
                ButtonSpec("应用启动", colors.surfaceContainerHigh, colors.onSurface) {
                    openOverlayModule(ModuleRegistry.MODULE_APP_LAUNCHER)
                },
                ButtonSpec("文本处理", colors.surfaceContainerHigh, colors.onSurface) {
                    openOverlayModule(ModuleRegistry.MODULE_CLIPBOARD)
                }
            )
        )
        val quickRow2 = createButtonRow(
            listOf(
                ButtonSpec("常用文本", colors.surfaceContainerHigh, colors.onSurface) {
                    openOverlayModule(ModuleRegistry.MODULE_SNIPPETS)
                },
                ButtonSpec("快捷方式", colors.surfaceContainerHigh, colors.onSurface) {
                    openOverlayModule(ModuleRegistry.MODULE_QUICK_ACTIONS)
                }
            )
        )
        root.addView(quickRow1, matchWrap(bottom = dp(8)))
        root.addView(quickRow2, matchWrap(bottom = dp(16)))

        // Trigger settings card (3-2)
        root.addView(buildTriggerSettingsCard(), matchWrap(bottom = dp(16)))

        // System & module management card (3-3)
        root.addView(buildModuleManagementCard(), matchWrap(bottom = dp(16)))

        // Text processing pipelines card
        root.addView(buildPipelineCard(), matchWrap(bottom = dp(16)))

        // App launcher management card (2-3)
        root.addView(buildAppLauncherCard(), matchWrap(bottom = dp(16)))

        // Backup & restore card (3-4)
        root.addView(buildBackupCard(), matchWrap())

        scroll.addView(root)
        setContentView(scroll)
        refreshStatus()
        rebuildModuleList()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        rebuildModuleList()
    }

    override fun onDestroy() {
        appRepository.shutdown()
        super.onDestroy()
    }

    private fun buildTriggerSettingsCard(): LinearLayout {
        val card = createCard()
        card.addView(createCardTitle("触发条设置"), matchWrap(bottom = dp(6)))

        val triggerDesc = TextView(this).apply {
            text = "• 屏幕边缘悬浮条：按住并滑动直接选字母/应用，松手打开；轻点展开面板；长按上下拖动调整位置。\n" +
                "• 通知栏常驻入口：点击直接呼出启动器或文本处理。\n" +
                "• 下拉快捷开关（Quick Settings Tile）：添加“悬浮启动器”磁贴随时呼出。"
            setTextColor(colors.onSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        card.addView(triggerDesc, matchWrap(bottom = dp(12)))

        edgeToggleBtn = createButton(
            "",
            colors.secondaryContainer,
            colors.onSecondaryContainer
        ) {
            triggerConfig.edge = if (triggerConfig.edge == TriggerEdge.RIGHT) {
                TriggerEdge.LEFT
            } else {
                TriggerEdge.RIGHT
            }
            OverlayHostService.updateTrigger(this)
            refreshStatus()
        }
        card.addView(edgeToggleBtn, matchWrap(bottom = dp(14)))

        verticalPosSlider = addSliderRow(
            parent = card,
            maxProgress = 70,
            formatLabel = { p -> formatVerticalPosLabel(15 + p) },
            onUserChange = { p ->
                triggerConfig.verticalRatio = (15 + p) / 100f
                OverlayHostService.updateTrigger(this)
            }
        )

        alphaSlider = addSliderRow(
            parent = card,
            maxProgress = 80,
            formatLabel = { p -> formatAlphaLabel(20 + p) },
            onUserChange = { p ->
                triggerConfig.alpha = (20 + p) / 100f
                OverlayHostService.updateTrigger(this)
            }
        )

        heightSlider = addSliderRow(
            parent = card,
            maxProgress = TriggerConfig.MAX_HEIGHT_DP - TriggerConfig.MIN_HEIGHT_DP,
            formatLabel = { p -> formatHeightLabel(TriggerConfig.MIN_HEIGHT_DP + p) },
            onUserChange = { p ->
                triggerConfig.heightDp = TriggerConfig.MIN_HEIGHT_DP + p
                OverlayHostService.updateTrigger(this)
            }
        )

        barWidthSlider = addSliderRow(
            parent = card,
            maxProgress = TriggerConfig.MAX_BAR_WIDTH_DP - TriggerConfig.MIN_BAR_WIDTH_DP,
            formatLabel = { p -> formatBarWidthLabel(TriggerConfig.MIN_BAR_WIDTH_DP + p) },
            onUserChange = { p ->
                triggerConfig.barWidthDp = TriggerConfig.MIN_BAR_WIDTH_DP + p
                OverlayHostService.updateTrigger(this)
            }
        )

        hideInLandscapeSwitch = createMonetSwitch { checked ->
            triggerConfig.hideInLandscape = checked
            OverlayHostService.updateTrigger(this)
        }
        card.addView(
            createSwitchRow("横屏自动隐藏触发条", hideInLandscapeSwitch),
            matchWrap()
        )
        return card
    }

    private fun buildModuleManagementCard(): LinearLayout {
        val card = createCard()
        card.addView(createCardTitle("系统与模块管理"), matchWrap(bottom = dp(8)))

        autoStartSwitch = createMonetSwitch { checked ->
            triggerConfig.autoStartOnBoot = checked
        }
        card.addView(
            createSwitchRow("开机自动启动悬浮服务", autoStartSwitch),
            matchWrap(bottom = dp(12))
        )

        val divider = View(this).apply {
            setBackgroundColor(colors.outlineVariant)
        }
        card.addView(
            divider,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
                bottomMargin = dp(12)
            }
        )

        val moduleHeader = TextView(this).apply {
            text = "面板模块排序与开关"
            setTextColor(colors.onSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        card.addView(moduleHeader, matchWrap(bottom = dp(8)))

        moduleListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        card.addView(moduleListContainer, matchWrap())
        return card
    }

    private fun buildPipelineCard(): LinearLayout {
        val card = createCard()
        card.addView(createCardTitle("文本处理流程（Pipeline）"), matchWrap(bottom = dp(6)))

        pipelineSummaryText = TextView(this).apply {
            setTextColor(colors.onSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        card.addView(pipelineSummaryText, matchWrap(bottom = dp(12)))

        card.addView(
            createButton(
                "管理文本处理流程",
                colors.secondaryContainer,
                colors.onSecondaryContainer
            ) {
                startActivity(Intent(this, PipelineEditorActivity::class.java))
            },
            matchWrap()
        )
        return card
    }

    private fun buildAppLauncherCard(): LinearLayout {
        val card = createCard()
        card.addView(createCardTitle("应用启动器管理"), matchWrap(bottom = dp(6)))

        val desc = TextView(this).apply {
            text = "长按启动器内的应用图标可置顶、重命名或隐藏；可在此恢复已隐藏的应用。"
            setTextColor(colors.onSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        card.addView(desc, matchWrap(bottom = dp(12)))

        card.addView(
            createButton(
                "管理隐藏应用",
                colors.secondaryContainer,
                colors.onSecondaryContainer
            ) {
                openHiddenAppsDialog()
            },
            matchWrap()
        )
        return card
    }

    private fun buildBackupCard(): LinearLayout {
        val card = createCard()
        card.addView(createCardTitle("配置备份与恢复"), matchWrap(bottom = dp(6)))

        val desc = TextView(this).apply {
            text = "支持导出或恢复触发条、模块排序、正则规则、应用别名/置顶及快捷方式。"
            setTextColor(colors.onSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        card.addView(desc, matchWrap(bottom = dp(12)))

        val row1 = createButtonRow(
            listOf(
                ButtonSpec("导出到文件", colors.primaryContainer, colors.onPrimaryContainer) {
                    exportBackupLauncher.launch("floating_launcher_backup.json")
                },
                ButtonSpec("从文件导入", colors.secondaryContainer, colors.onSecondaryContainer) {
                    importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                }
            )
        )
        val row2 = createButtonRow(
            listOf(
                ButtonSpec("复制到剪贴板", colors.surfaceContainerHigh, colors.onSurface) {
                    copyBackupToClipboard()
                },
                ButtonSpec("从剪贴板导入", colors.surfaceContainerHigh, colors.onSurface) {
                    importBackupFromClipboard()
                }
            )
        )

        card.addView(row1, matchWrap(bottom = dp(8)))
        card.addView(row2, matchWrap())
        return card
    }

    private fun rebuildModuleList() {
        moduleListContainer.removeAllViews()
        val knownIds = ModuleRegistry.allDescriptors.map { it.id }
        val titlesById = ModuleRegistry.allDescriptors.associate { it.id to it.title }
        val orderedIds = moduleConfig.getOrderedModuleIds(knownIds)

        val c = colors
        orderedIds.forEachIndexed { index, moduleId ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(8), dp(10), dp(8))
                background = GradientDrawable().apply {
                    setColor(c.surfaceContainerHigh)
                    cornerRadius = 12f * density
                    setStroke(dp(1), c.outlineVariant)
                }
            }

            val titleView = TextView(this).apply {
                text = titlesById[moduleId] ?: moduleId
                setTextColor(colors.onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            row.addView(
                titleView,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(8)
                }
            )

            val canMoveUp = index > 0
            val upBtn = createOrderButton("↑", canMoveUp) {
                if (moduleConfig.moveUp(moduleId, knownIds)) {
                    OverlayHostService.reloadModules(this)
                    rebuildModuleList()
                }
            }
            row.addView(
                upBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
            )

            val canMoveDown = index < orderedIds.lastIndex
            val downBtn = createOrderButton("↓", canMoveDown) {
                if (moduleConfig.moveDown(moduleId, knownIds)) {
                    OverlayHostService.reloadModules(this)
                    rebuildModuleList()
                }
            }
            row.addView(
                downBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
            )

            val switchView = SwitchCompat(this).apply {
                thumbTintList = switchThumbColors()
                trackTintList = switchTrackColors()
                isChecked = moduleConfig.isEnabled(moduleId)
                setOnCheckedChangeListener { button, isChecked ->
                    if (isUpdatingUi) return@setOnCheckedChangeListener
                    val updated = moduleConfig.setEnabled(moduleId, isChecked, knownIds)
                    if (!updated) {
                        showToast("至少需要保留一个启用的模块")
                        isUpdatingUi = true
                        button.isChecked = true
                        isUpdatingUi = false
                    } else {
                        OverlayHostService.reloadModules(this@MainActivity)
                        rebuildModuleList()
                    }
                }
            }
            row.addView(switchView)

            val bottomMargin = if (index < orderedIds.lastIndex) dp(8) else 0
            moduleListContainer.addView(row, matchWrap(bottom = bottomMargin))
        }
    }

    private fun openHiddenAppsDialog() {
        appRepository.loadHiddenAppsAsync { hiddenList ->
            if (isFinishing || isDestroyed) return@loadHiddenAppsAsync
            if (hiddenList.isEmpty()) {
                showToast("当前没有隐藏的应用")
                return@loadHiddenAppsAsync
            }

            val remaining = hiddenList.toMutableList()
            val listBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(8), dp(16), dp(4))
            }
            val scroll = ScrollView(this).apply {
                addView(listBox)
            }

            val dialog = AlertDialog.Builder(this)
                .setTitle("隐藏的应用（点击恢复）")
                .setView(scroll)
                .setNegativeButton("关闭", null)
                .create()

            fun renderHiddenRows() {
                val c = colors
                listBox.removeAllViews()
                if (remaining.isEmpty()) {
                    dialog.dismiss()
                    return
                }
                remaining.forEachIndexed { idx, (pkg, label) ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                        background = GradientDrawable().apply {
                            setColor(c.surfaceContainerHigh)
                            cornerRadius = 10f * density
                        }
                    }

                    val textCol = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                    }
                    val labelView = TextView(this).apply {
                        text = label
                        setTextColor(c.onSurface)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }
                    val pkgView = TextView(this).apply {
                        text = pkg
                        setTextColor(c.onSurfaceVariant)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }
                    textCol.addView(labelView, matchWrap())
                    textCol.addView(pkgView, matchWrap())
                    row.addView(
                        textCol,
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginEnd = dp(8)
                        }
                    )

                    val restoreBadge = TextView(this).apply {
                        text = "恢复"
                        setTextColor(c.onPrimaryContainer)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        setTypeface(null, Typeface.BOLD)
                        setPadding(dp(10), dp(5), dp(10), dp(5))
                        background = GradientDrawable().apply {
                            setColor(c.primaryContainer)
                            cornerRadius = 8f * density
                        }
                    }
                    row.addView(restoreBadge)

                    row.setOnClickListener {
                        appLauncherPrefs.setHidden(pkg, false)
                        remaining.removeAt(idx)
                        showToast("已恢复显示：$label")
                        renderHiddenRows()
                    }

                    listBox.addView(
                        row,
                        matchWrap(bottom = if (idx < remaining.lastIndex) dp(8) else 0)
                    )
                }
            }

            renderHiddenRows()
            dialog.show()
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
            refreshStatus()
            rebuildModuleList()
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
        @Suppress("DEPRECATION")
        window.statusBarColor = colors.background
        @Suppress("DEPRECATION")
        window.navigationBarColor = colors.background
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = !colors.isDark
        controller.isAppearanceLightNavigationBars = !colors.isDark
    }

    private fun refreshStatus() {
        val canOverlay = Settings.canDrawOverlays(this)
        overlayStatusText.text = if (canOverlay) {
            "悬浮窗权限：已授予"
        } else {
            "悬浮窗权限：未授予（请先点击下方授权）"
        }
        overlayStatusText.setTextColor(if (canOverlay) colors.secondary else colors.error)

        val running = OverlayHostService.isRunning
        serviceStatusText.text = if (running) {
            "悬浮服务状态：运行中（前台常驻）"
        } else {
            "悬浮服务状态：未启动"
        }
        serviceStatusText.setTextColor(if (running) colors.primary else colors.onSurfaceVariant)

        val a11yEnabled = OverlayAccessibilityService.isEnabledInSettings(this)
        accessibilityStatusText.text = if (a11yEnabled) {
            "无障碍自动拉起：已启用（覆盖安装/重启后可自动恢复）"
        } else {
            "无障碍自动拉起：未启用（可选，仅用于自动拉起悬浮窗）"
        }
        accessibilityStatusText.setTextColor(if (a11yEnabled) colors.secondary else colors.onSurfaceVariant)

        val sideLabel = if (triggerConfig.edge == TriggerEdge.RIGHT) "右侧边缘" else "左侧边缘"
        edgeToggleBtn.text = "切换悬浮触发条位置（当前：$sideLabel）"

        isUpdatingUi = true
        try {
            val posPercent = (triggerConfig.verticalRatio * 100f).roundToInt().coerceIn(15, 85)
            verticalPosSlider.seekBar.progress = posPercent - 15
            verticalPosSlider.label.text = formatVerticalPosLabel(posPercent)

            val alphaPercent = (triggerConfig.alpha * 100f).roundToInt().coerceIn(20, 100)
            alphaSlider.seekBar.progress = alphaPercent - 20
            alphaSlider.label.text = formatAlphaLabel(alphaPercent)

            val heightDp = triggerConfig.heightDp.coerceIn(
                TriggerConfig.MIN_HEIGHT_DP,
                TriggerConfig.MAX_HEIGHT_DP
            )
            heightSlider.seekBar.progress = heightDp - TriggerConfig.MIN_HEIGHT_DP
            heightSlider.label.text = formatHeightLabel(heightDp)

            val barWidthDp = triggerConfig.barWidthDp.coerceIn(
                TriggerConfig.MIN_BAR_WIDTH_DP,
                TriggerConfig.MAX_BAR_WIDTH_DP
            )
            barWidthSlider.seekBar.progress = barWidthDp - TriggerConfig.MIN_BAR_WIDTH_DP
            barWidthSlider.label.text = formatBarWidthLabel(barWidthDp)

            hideInLandscapeSwitch.isChecked = triggerConfig.hideInLandscape
            autoStartSwitch.isChecked = triggerConfig.autoStartOnBoot
        } finally {
            isUpdatingUi = false
        }

        val pipelineCount = textPipelineStore.loadAll().size
        pipelineSummaryText.text = "当前已保存 $pipelineCount 条处理流程，可在悬浮窗“流程”标签中一键执行。"
    }

    private fun formatVerticalPosLabel(percent: Int): String =
        "悬浮触发条上下位置：$percent%（15% ~ 85%）"

    private fun formatAlphaLabel(percent: Int): String =
        "悬浮触发条透明度：$percent%（20% ~ 100%）"

    private fun formatHeightLabel(heightDp: Int): String =
        "悬浮触发条高度：${heightDp}dp（64dp ~ 180dp）"

    private fun formatBarWidthLabel(widthDp: Int): String =
        "悬浮触发条粗细：${widthDp}dp（5dp ~ 16dp）"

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

    private fun addSliderRow(
        parent: LinearLayout,
        maxProgress: Int,
        bottomMargin: Int = dp(12),
        formatLabel: (Int) -> String,
        onUserChange: (Int) -> Unit
    ): SliderBinding {
        val label = TextView(this).apply {
            setTextColor(colors.onSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        val seekBar = SeekBar(this).apply {
            max = maxProgress
            progressTintList = ColorStateList.valueOf(colors.primary)
            thumbTintList = ColorStateList.valueOf(colors.primary)
            progressBackgroundTintList = ColorStateList.valueOf(colors.outlineVariant)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    label.text = formatLabel(progress)
                    if (fromUser && !isUpdatingUi) {
                        onUserChange(progress)
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        parent.addView(label, matchWrap(bottom = dp(6)))
        parent.addView(seekBar, matchWrap(bottom = bottomMargin))
        return SliderBinding(label, seekBar)
    }

    private fun createSwitchRow(labelText: String, switchView: SwitchCompat): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val label = TextView(this@MainActivity).apply {
                text = labelText
                setTextColor(colors.onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            }
            addView(
                label,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(12)
                }
            )
            addView(switchView)
        }
    }

    private fun createMonetSwitch(onChanged: (Boolean) -> Unit): SwitchCompat {
        return SwitchCompat(this).apply {
            thumbTintList = switchThumbColors()
            trackTintList = switchTrackColors()
            setOnCheckedChangeListener { _, isChecked ->
                if (!isUpdatingUi) {
                    onChanged(isChecked)
                }
            }
        }
    }

    private fun switchThumbColors(): ColorStateList = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
        intArrayOf(colors.primary, colors.outline)
    )

    private fun switchTrackColors(): ColorStateList = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
        intArrayOf(colors.primaryContainer, colors.surfaceVariant)
    )

    private fun createOrderButton(
        symbol: String,
        enabled: Boolean,
        onClick: () -> Unit
    ): TextView {
        val c = colors
        return TextView(this).apply {
            text = symbol
            gravity = Gravity.CENTER
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.4f
            setTextColor(c.onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = GradientDrawable().apply {
                setColor(c.surface)
                cornerRadius = 8f * density
                setStroke(dp(1), c.outlineVariant)
            }
            if (enabled) {
                setOnClickListener { onClick() }
            }
        }
    }

    private fun createButtonRow(buttons: List<ButtonSpec>): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        buttons.forEachIndexed { index, spec ->
            row.addView(
                createButton(spec.label, spec.bgColor, spec.fgColor, spec.onClick),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (index < buttons.lastIndex) marginEnd = dp(8)
                }
            )
        }
        return row
    }

    private fun createCard(): LinearLayout {
        val c = colors
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(c.surfaceContainer)
                cornerRadius = 16f * density
                setStroke(dp(1), c.outlineVariant)
            }
        }
    }

    private fun createCardTitle(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(colors.onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(null, Typeface.BOLD)
        }
    }

    private fun createButton(
        label: String,
        bgColor: Int,
        fgColor: Int,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setPadding(dp(10), dp(12), dp(10), dp(12))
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
        private const val REQ_NOTIFICATIONS = 2001
    }
}
