package com.ouo.launcher

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ouo.launcher.core.ModuleRegistry
import com.ouo.launcher.core.TriggerConfig
import com.ouo.launcher.core.TriggerEdge
import com.ouo.launcher.overlay.OverlayHostService
import com.ouo.launcher.theme.MonetColors
import com.ouo.launcher.theme.MonetTheme

class MainActivity : AppCompatActivity() {

    private lateinit var triggerConfig: TriggerConfig
    private lateinit var colors: MonetColors
    private lateinit var overlayStatusText: TextView
    private lateinit var serviceStatusText: TextView
    private lateinit var edgeToggleBtn: TextView
    private lateinit var verticalPosLabel: TextView
    private lateinit var verticalPosSeekBar: SeekBar
    private var density = 1f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        triggerConfig = TriggerConfig(this)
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
            text = "Android 16 悬浮窗基座 · 首字母滑动启动 + 剪贴板文本处理"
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
        statusCard.addView(overlayStatusText, matchWrap(bottom = dp(6)))
        statusCard.addView(serviceStatusText, matchWrap())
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
                "停止悬浮窗服务",
                colors.errorContainer,
                colors.onErrorContainer
            ) {
                OverlayHostService.stop(this)
                root.postDelayed({ refreshStatus() }, 200)
            },
            matchWrap(bottom = dp(18))
        )

        // Quick launch buttons
        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        quickRow.addView(
            createButton(
                "打开应用启动面板",
                colors.surfaceContainerHigh,
                colors.onSurface
            ) {
                if (Settings.canDrawOverlays(this)) {
                    OverlayHostService.openPanel(this, ModuleRegistry.MODULE_APP_LAUNCHER)
                } else {
                    requestOverlayPermission()
                }
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        )
        quickRow.addView(
            createButton(
                "打开剪贴板工具",
                colors.surfaceContainerHigh,
                colors.onSurface
            ) {
                if (Settings.canDrawOverlays(this)) {
                    OverlayHostService.openPanel(this, ModuleRegistry.MODULE_CLIPBOARD)
                } else {
                    requestOverlayPermission()
                }
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(quickRow, matchWrap(bottom = dp(18)))

        // Trigger settings card
        val triggerCard = createCard()
        val triggerTitle = TextView(this).apply {
            text = "触发方式（v1）"
            setTextColor(colors.onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        }
        val triggerDesc = TextView(this).apply {
            text = "• 屏幕边缘悬浮条：按住并滑动直接选字母/应用，松手打开；轻点展开面板；长按上下拖动调整位置。\n" +
                "• 通知栏常驻入口：点击直接呼出启动器或剪贴板工具。\n" +
                "• 下拉快捷开关（Quick Settings Tile）：添加“悬浮启动器”磁贴随时呼出。"
            setTextColor(colors.onSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setLineSpacing(dp(3).toFloat(), 1f)
        }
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

        verticalPosLabel = TextView(this).apply {
            setTextColor(colors.onSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        verticalPosSeekBar = SeekBar(this).apply {
            max = 70 // maps 0..70 -> 15%..85%
            progressTintList = ColorStateList.valueOf(colors.primary)
            thumbTintList = ColorStateList.valueOf(colors.primary)
            progressBackgroundTintList = ColorStateList.valueOf(colors.outlineVariant)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val percent = 15 + progress
                    verticalPosLabel.text = "悬浮触发条上下位置：$percent%（上 15% ~ 下 85%）"
                    if (fromUser) {
                        triggerConfig.verticalRatio = percent / 100f
                        OverlayHostService.updateTrigger(this@MainActivity)
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }

        triggerCard.addView(triggerTitle, matchWrap(bottom = dp(8)))
        triggerCard.addView(triggerDesc, matchWrap(bottom = dp(12)))
        triggerCard.addView(edgeToggleBtn, matchWrap(bottom = dp(14)))
        triggerCard.addView(verticalPosLabel, matchWrap(bottom = dp(6)))
        triggerCard.addView(verticalPosSeekBar, matchWrap())
        root.addView(triggerCard, matchWrap())

        scroll.addView(root)
        setContentView(scroll)
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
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

        val sideLabel = if (triggerConfig.edge == TriggerEdge.RIGHT) "右侧边缘" else "左侧边缘"
        edgeToggleBtn.text = "切换悬浮触发条位置（当前：$sideLabel）"

        val currentPercent = (triggerConfig.verticalRatio * 100f).toInt().coerceIn(15, 85)
        verticalPosSeekBar.progress = currentPercent - 15
        verticalPosLabel.text = "悬浮触发条上下位置：$currentPercent%（上 15% ~ 下 85%）"
    }

    private fun requestOverlayPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = 12f * density
            }
            setOnClickListener { onClick() }
        }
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
