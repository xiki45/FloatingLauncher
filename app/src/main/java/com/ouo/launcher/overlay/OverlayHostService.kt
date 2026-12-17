package com.ouo.launcher.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.ouo.launcher.R
import com.ouo.launcher.core.ModuleRegistry
import com.ouo.launcher.core.OverlayHostContext
import com.ouo.launcher.core.OverlayModule
import com.ouo.launcher.core.TriggerConfig
import com.ouo.launcher.core.TriggerEdge
import com.ouo.launcher.theme.MonetTheme

/**
 * Persistent foreground service that keeps the floating trigger handle and expandable
 * modular overlay panel alive in the foreground on Android 16 (API 36).
 */
class OverlayHostService : Service(), OverlayHostContext {

    private lateinit var windowManager: WindowManager
    private lateinit var triggerConfig: TriggerConfig
    private val mainHandler = Handler(Looper.getMainLooper())

    private var modules: List<OverlayModule> = emptyList()
    private var triggerHandleView: EdgeTriggerHandleView? = null
    private var triggerLayoutParams: WindowManager.LayoutParams? = null

    private var panelView: OverlayPanelView? = null
    private var panelLayoutParams: WindowManager.LayoutParams? = null
    private var isPanelShowing = false

    override val appContext: Context
        get() = applicationContext

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        triggerConfig = TriggerConfig(this)
        modules = loadModules()
        isRunning = true
    }

    private fun loadModules(): List<OverlayModule> = ModuleRegistry.createEnabledModules(this)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                triggerConfig.serviceActive = false
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_OPEN_PANEL -> {
                ensureForeground()
                if (!Settings.canDrawOverlays(this)) {
                    showToast("请先授予悬浮窗权限")
                    return START_STICKY
                }
                ensureTriggerHandle()
                val moduleId = intent.getStringExtra(EXTRA_MODULE_ID)
                    ?: ModuleRegistry.MODULE_APP_LAUNCHER
                showPanel(moduleId)
                return START_STICKY
            }

            ACTION_TOGGLE_PANEL -> {
                ensureForeground()
                if (!Settings.canDrawOverlays(this)) {
                    showToast("请先授予悬浮窗权限")
                    return START_STICKY
                }
                ensureTriggerHandle()
                if (isPanelShowing) {
                    dismissPanel()
                } else {
                    val moduleId = intent.getStringExtra(EXTRA_MODULE_ID)
                        ?: ModuleRegistry.MODULE_APP_LAUNCHER
                    showPanel(moduleId)
                }
                return START_STICKY
            }

            ACTION_UPDATE_TRIGGER -> {
                ensureForeground()
                if (Settings.canDrawOverlays(this)) {
                    ensureTriggerHandle()
                }
                return START_STICKY
            }

            ACTION_RELOAD_MODULES -> {
                ensureForeground()
                if (Settings.canDrawOverlays(this)) {
                    ensureTriggerHandle()
                    reloadModulesInternal()
                }
                return START_STICKY
            }

            else -> {
                ensureForeground()
                if (!Settings.canDrawOverlays(this)) {
                    showToast("请先授予悬浮窗权限")
                    stopSelf()
                    return START_NOT_STICKY
                }
                ensureTriggerHandle()
                return START_STICKY
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val updatedColors = MonetTheme.resolve(this)
        triggerHandleView?.applyTheme(updatedColors)
        panelView?.applyTheme(updatedColors)
        updateTriggerHandlePosition(newConfig.orientation)
    }

    override fun onDestroy() {
        isRunning = false
        removePanel()
        removeTriggerHandle()
        modules.forEach { it.onDestroy() }
        super.onDestroy()
    }

    override fun dismissPanel() {
        mainHandler.post {
            if (!isPanelShowing) return@post
            panelView?.onPanelHidden()
            removePanel()
        }
    }

    override fun setWindowFocusable(focusable: Boolean) {
        mainHandler.post {
            val view = panelView ?: return@post
            val lp = panelLayoutParams ?: return@post
            val newFlags = if (focusable) {
                lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            } else {
                lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            }
            if (newFlags != lp.flags) {
                lp.flags = newFlags
                if (isPanelShowing && view.isAttachedToWindow) {
                    windowManager.updateViewLayout(view, lp)
                }
            }
        }
    }

    override fun showToast(message: String) {
        mainHandler.post {
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun ensureForeground() {
        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val toggleIntent = Intent(this, OverlayHostService::class.java).apply {
            action = ACTION_TOGGLE_PANEL
        }
        val togglePending = PendingIntent.getService(
            this,
            100,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val clipboardIntent = Intent(this, OverlayHostService::class.java).apply {
            action = ACTION_OPEN_PANEL
            putExtra(EXTRA_MODULE_ID, ModuleRegistry.MODULE_CLIPBOARD)
        }
        val clipboardPending = PendingIntent.getService(
            this,
            101,
            clipboardIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(togglePending)
            .addAction(0, "应用启动", togglePending)
            .addAction(0, "文本处理", clipboardPending)
            .build()
    }

    private fun ensureTriggerHandle() {
        triggerConfig.serviceActive = true
        if (triggerHandleView != null) {
            updateTriggerHandlePosition()
            return
        }

        val density = resources.displayMetrics.density
        val handleHeight = (triggerConfig.heightDp * density).toInt()
        val handleWidth = ((triggerConfig.barWidthDp + 18) * density)
            .toInt()
            .coerceAtLeast((24 * density).toInt())
        val screenHeight = currentScreenHeight()

        val view = EdgeTriggerHandleView(
            context = this,
            edge = triggerConfig.edge,
            listener = object : EdgeTriggerHandleView.Listener {
                override fun onTap() {
                    showPanel(modules.firstOrNull()?.id ?: ModuleRegistry.MODULE_APP_LAUNCHER)
                }

                override fun onSlideStart(rawX: Float, rawY: Float) {
                    showPanel(ModuleRegistry.MODULE_APP_LAUNCHER)
                }

                override fun onSlideEvent(action: Int, rawX: Float, rawY: Float) {
                    panelView?.getActiveModule()?.onExternalSlideEvent(action, rawX, rawY)
                }

                override fun onReposition(rawY: Float) {
                    val lp = triggerLayoutParams ?: return
                    val v = triggerHandleView ?: return
                    val h = currentScreenHeight()
                    val currentHandleHeight = lp.height
                    val minY = (h * 0.12f).toInt()
                    val maxY = ((h * 0.88f).toInt() - currentHandleHeight).coerceAtLeast(minY)
                    val clampedY = (rawY - currentHandleHeight / 2f)
                        .toInt()
                        .coerceIn(minY, maxY)
                    lp.y = clampedY
                    if (v.isAttachedToWindow) {
                        windowManager.updateViewLayout(v, lp)
                    }
                }

                override fun onRepositionEnd(rawY: Float) {
                    val h = currentScreenHeight().coerceAtLeast(1)
                    triggerConfig.verticalRatio = rawY / h.toFloat()
                }
            }
        ).apply {
            setAppearance(triggerConfig.alpha, triggerConfig.barWidthDp)
        }

        val gravity = if (triggerConfig.edge == TriggerEdge.RIGHT) {
            Gravity.TOP or Gravity.END
        } else {
            Gravity.TOP or Gravity.START
        }

        val lp = WindowManager.LayoutParams(
            handleWidth,
            handleHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            this.gravity = gravity
            x = 0
            y = ((screenHeight * triggerConfig.verticalRatio) - handleHeight / 2f).toInt()
        }

        windowManager.addView(view, lp)
        triggerHandleView = view
        triggerLayoutParams = lp
        updateTriggerHandleVisibility()
    }

    private fun updateTriggerHandlePosition(orientation: Int = resources.configuration.orientation) {
        val view = triggerHandleView ?: return
        val lp = triggerLayoutParams ?: return
        val density = resources.displayMetrics.density
        val handleHeight = (triggerConfig.heightDp * density).toInt()
        val handleWidth = ((triggerConfig.barWidthDp + 18) * density)
            .toInt()
            .coerceAtLeast((24 * density).toInt())

        lp.width = handleWidth
        lp.height = handleHeight
        view.setEdge(triggerConfig.edge)
        view.setAppearance(triggerConfig.alpha, triggerConfig.barWidthDp)
        lp.gravity = if (triggerConfig.edge == TriggerEdge.RIGHT) {
            Gravity.TOP or Gravity.END
        } else {
            Gravity.TOP or Gravity.START
        }
        val screenHeight = currentScreenHeight()
        lp.y = ((screenHeight * triggerConfig.verticalRatio) - lp.height / 2f).toInt()
        if (view.isAttachedToWindow) {
            windowManager.updateViewLayout(view, lp)
        }
        updateTriggerHandleVisibility(orientation)
        panelView?.updateDockEdge(triggerConfig.edge)
    }

    private fun updateTriggerHandleVisibility(orientation: Int = resources.configuration.orientation) {
        val view = triggerHandleView ?: return
        val isLandscape = orientation == Configuration.ORIENTATION_LANDSCAPE
        when {
            triggerConfig.hideInLandscape && isLandscape && !isPanelShowing -> {
                view.alpha = 0f
                view.visibility = View.GONE
            }
            isPanelShowing -> {
                // Keep VISIBLE during active panel/slide so an ongoing touch stream on the handle is not cancelled.
                view.alpha = 0f
            }
            else -> {
                view.visibility = View.VISIBLE
                view.alpha = 1f
            }
        }
    }

    private fun reloadModulesInternal() {
        if (isPanelShowing) {
            panelView?.onPanelHidden()
            removePanel()
        }
        modules.forEach { it.onDestroy() }
        modules = loadModules()
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun showPanel(moduleId: String) {
        val panel = panelView ?: OverlayPanelView(this, modules, this, triggerConfig.edge).also {
            panelView = it
        }
        panel.updateDockEdge(triggerConfig.edge)
        panel.applyTheme(MonetTheme.resolve(this))

        if (panelLayoutParams == null) {
            panelLayoutParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                @Suppress("DEPRECATION")
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }
        }

        if (!isPanelShowing) {
            windowManager.addView(panel, panelLayoutParams)
            isPanelShowing = true
            updateTriggerHandleVisibility()
        }
        panel.selectModule(moduleId)
    }

    private fun removePanel() {
        val view = panelView
        if (isPanelShowing && view != null && view.isAttachedToWindow) {
            runCatching { windowManager.removeViewImmediate(view) }
        }
        // Compose's WindowRecomposer is cancelled on detach; release this host view so the next
        // showPanel() creates a fresh ComposeView while preserving all in-memory module states.
        view?.releaseComposeHost()
        panelView = null
        isPanelShowing = false
        updateTriggerHandleVisibility()
    }

    private fun removeTriggerHandle() {
        val view = triggerHandleView
        if (view != null && view.isAttachedToWindow) {
            runCatching { windowManager.removeViewImmediate(view) }
        }
        triggerHandleView = null
        triggerLayoutParams = null
    }

    private fun currentScreenHeight(): Int {
        return windowManager.currentWindowMetrics.bounds.height()
    }

    companion object {
        const val ACTION_START = "com.ouo.launcher.action.START"
        const val ACTION_STOP = "com.ouo.launcher.action.STOP"
        const val ACTION_OPEN_PANEL = "com.ouo.launcher.action.OPEN_PANEL"
        const val ACTION_TOGGLE_PANEL = "com.ouo.launcher.action.TOGGLE_PANEL"
        const val ACTION_UPDATE_TRIGGER = "com.ouo.launcher.action.UPDATE_TRIGGER"
        const val ACTION_RELOAD_MODULES = "com.ouo.launcher.action.RELOAD_MODULES"
        const val EXTRA_MODULE_ID = "extra_module_id"

        private const val CHANNEL_ID = "floating_launcher_host"
        private const val NOTIFICATION_ID = 1001

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            val intent = Intent(context, OverlayHostService::class.java).apply {
                action = ACTION_START
            }
            context.startForegroundService(intent)
        }

        fun openPanel(context: Context, moduleId: String = ModuleRegistry.MODULE_APP_LAUNCHER) {
            val intent = Intent(context, OverlayHostService::class.java).apply {
                action = ACTION_OPEN_PANEL
                putExtra(EXTRA_MODULE_ID, moduleId)
            }
            context.startForegroundService(intent)
        }

        fun togglePanel(context: Context, moduleId: String = ModuleRegistry.MODULE_APP_LAUNCHER) {
            val intent = Intent(context, OverlayHostService::class.java).apply {
                action = ACTION_TOGGLE_PANEL
                putExtra(EXTRA_MODULE_ID, moduleId)
            }
            context.startForegroundService(intent)
        }

        fun updateTrigger(context: Context) {
            if (!isRunning) return
            val intent = Intent(context, OverlayHostService::class.java).apply {
                action = ACTION_UPDATE_TRIGGER
            }
            context.startForegroundService(intent)
        }

        fun reloadModules(context: Context) {
            if (!isRunning) return
            val intent = Intent(context, OverlayHostService::class.java).apply {
                action = ACTION_RELOAD_MODULES
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, OverlayHostService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
