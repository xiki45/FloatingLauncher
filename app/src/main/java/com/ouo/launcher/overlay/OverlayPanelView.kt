package com.ouo.launcher.overlay

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.view.KeyEvent
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.ouo.launcher.core.OverlayHostContext
import com.ouo.launcher.core.OverlayModule
import com.ouo.launcher.core.TriggerEdge
import com.ouo.launcher.theme.FloatingLauncherTheme
import com.ouo.launcher.theme.MonetColors
import com.ouo.launcher.theme.MonetTheme

/**
 * Compact Material 3 (Material You) floating panel container docked near the active trigger edge.
 * Hosts a Jetpack Compose [ComposeView] backed by [OverlayLifecycleOwner] and a custom [TextToolbar].
 */
class OverlayPanelView(
    context: Context,
    private val modules: List<OverlayModule>,
    private val host: OverlayHostContext,
    initialEdge: TriggerEdge = TriggerEdge.RIGHT
) : FrameLayout(context) {

    private val lifecycleOwner = OverlayLifecycleOwner()
    private val composeView: ComposeView
    private val overlayTextToolbar = OverlayTextToolbar()

    private var currentModule by mutableStateOf<OverlayModule?>(null)
    private var dockEdge by mutableStateOf(initialEdge)
    private var darkTheme by mutableStateOf(MonetTheme.isNightMode(context))
    private var themeRevision by mutableIntStateOf(0)
    private var colors: MonetColors = MonetTheme.resolve(context)

    init {
        isFocusable = true
        isFocusableInTouchMode = true

        lifecycleOwner.onCreate()
        setViewTreeLifecycleOwner(lifecycleOwner)
        setViewTreeSavedStateRegistryOwner(lifecycleOwner)

        composeView = ComposeView(context).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnDetachedFromWindow
            )
            setContent {
                val revision = themeRevision
                FloatingLauncherTheme(darkTheme = darkTheme) {
                    CompositionLocalProvider(LocalTextToolbar provides overlayTextToolbar) {
                        PanelRootContent(themeRev = revision)
                    }
                }
            }
        }

        addView(
            composeView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lifecycleOwner.onResume()
    }

    override fun onDetachedFromWindow() {
        overlayTextToolbar.hide()
        lifecycleOwner.onPause()
        super.onDetachedFromWindow()
    }

    fun applyTheme(newColors: MonetColors) {
        colors = newColors
        darkTheme = newColors.isDark
        themeRevision++
        modules.forEach { it.onThemeChanged(newColors) }
    }

    fun updateDockEdge(edge: TriggerEdge) {
        dockEdge = edge
    }

    fun selectModule(moduleId: String) {
        val target = modules.firstOrNull { it.id == moduleId } ?: modules.firstOrNull() ?: return
        if (currentModule?.id == target.id) {
            host.setWindowFocusable(target.requiresFocus)
            target.onThemeChanged(colors)
            target.onShow()
            return
        }

        overlayTextToolbar.hide()
        currentModule?.onHide()
        currentModule = target

        host.setWindowFocusable(target.requiresFocus)
        target.onThemeChanged(colors)
        target.onShow()
    }

    fun getActiveModule(): OverlayModule? = currentModule

    fun onPanelHidden() {
        overlayTextToolbar.hide()
        currentModule?.onHide()
    }

    /** Releases only the Compose lifecycle host when the window is removed, keeping module state alive. */
    fun releaseComposeHost() {
        overlayTextToolbar.hide()
        lifecycleOwner.onDestroy()
    }

    fun destroyModules() {
        overlayTextToolbar.hide()
        modules.forEach { it.onDestroy() }
        lifecycleOwner.onDestroy()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) {
            currentModule?.onWindowFocusGained()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            if (overlayTextToolbar.status == TextToolbarStatus.Shown) {
                overlayTextToolbar.hide()
                return true
            }
            host.dismissPanel()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun isClipboardImageOnly(): Boolean {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        if (!cm.hasPrimaryClip()) return false
        val desc = cm.primaryClipDescription ?: return false
        val hasTextMime = desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
            desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
        val hasImageMime = (0 until desc.mimeTypeCount).any {
            desc.getMimeType(it).startsWith("image/", ignoreCase = true)
        }
        return hasImageMime && !hasTextMime
    }

    @Composable
    private fun PanelRootContent(themeRev: Int) {
        @Suppress("UNUSED_VARIABLE")
        val rev = themeRev
        val cfg = LocalConfiguration.current
        val targetWidth = (cfg.screenWidthDp * 0.78f).coerceIn(260f, 320f).dp
        val targetHeight = (cfg.screenHeightDp * 0.60f).coerceIn(360f, 520f).dp
        val alignment = if (dockEdge == TriggerEdge.RIGHT) {
            Alignment.CenterEnd
        } else {
            Alignment.CenterStart
        }

        val scrimColor = MaterialTheme.colorScheme.scrim.copy(
            alpha = if (darkTheme) 0.45f else 0.28f
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { host.dismissPanel() }
                ),
            contentAlignment = alignment
        ) {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 10.dp)
                    .width(targetWidth)
                    .height(targetHeight)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 6.dp,
                shadowElevation = 14.dp,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                )
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    PanelHeaderBar()
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                    OverlayTextToolbarBar()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        val current = currentModule
                        Crossfade(
                            targetState = current,
                            animationSpec = tween(durationMillis = 160),
                            label = "overlay_module_crossfade"
                        ) { mod ->
                            mod?.Content(host)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun PanelHeaderBar() {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                modules.forEach { module ->
                    val selected = currentModule?.id == module.id
                    val bgColor by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        animationSpec = tween(160),
                        label = "tab_bg"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = tween(160),
                        label = "tab_fg"
                    )

                    Surface(
                        onClick = { selectModule(module.id) },
                        shape = RoundedCornerShape(14.dp),
                        color = bgColor,
                        contentColor = contentColor
                    ) {
                        Text(
                            text = module.title,
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            FilledTonalIconButton(
                onClick = { host.dismissPanel() },
                modifier = Modifier.size(30.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }

    @Composable
    private fun OverlayTextToolbarBar() {
        val state = overlayTextToolbar.barState
        AnimatedVisibility(
            visible = state.visible,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    state.onCut?.let { action ->
                        ToolbarActionPill("剪切", Modifier.weight(1f)) {
                            action()
                            overlayTextToolbar.hide()
                        }
                    }
                    state.onCopy?.let { action ->
                        ToolbarActionPill("复制", Modifier.weight(1f)) {
                            action()
                            overlayTextToolbar.hide()
                        }
                    }
                    state.onPaste?.let { action ->
                        ToolbarActionPill("粘贴", Modifier.weight(1f)) {
                            if (isClipboardImageOnly()) {
                                host.showToast("剪贴板为图片内容，无法粘贴")
                            } else {
                                action()
                                overlayTextToolbar.hide()
                            }
                        }
                    }
                    state.onSelectAll?.let { action ->
                        ToolbarActionPill("全选", Modifier.weight(1f)) {
                            action()
                        }
                    }
                    Surface(
                        onClick = { overlayTextToolbar.hide() },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ) {
                        Text(
                            text = "完成",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )
            }
        }
    }

    @Composable
    private fun ToolbarActionPill(
        label: String,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(PaddingValues(horizontal = 6.dp, vertical = 5.dp))
            ) {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }

    private data class ToolbarBarState(
        val visible: Boolean = false,
        val onCopy: (() -> Unit)? = null,
        val onPaste: (() -> Unit)? = null,
        val onCut: (() -> Unit)? = null,
        val onSelectAll: (() -> Unit)? = null
    )

    /**
     * Custom Compose [TextToolbar] for Service overlay windows where the system floating toolbar
     * is unavailable. Renders actions inside the panel header via [OverlayTextToolbarBar].
     */
    private class OverlayTextToolbar : TextToolbar {
        var barState by mutableStateOf(ToolbarBarState())
            private set

        override val status: TextToolbarStatus
            get() = if (barState.visible) TextToolbarStatus.Shown else TextToolbarStatus.Hidden

        override fun showMenu(
            rect: Rect,
            onCopyRequested: (() -> Unit)?,
            onPasteRequested: (() -> Unit)?,
            onCutRequested: (() -> Unit)?,
            onSelectAllRequested: (() -> Unit)?
        ) {
            val hasAny = onCopyRequested != null ||
                onPasteRequested != null ||
                onCutRequested != null ||
                onSelectAllRequested != null
            barState = ToolbarBarState(
                visible = hasAny,
                onCopy = onCopyRequested,
                onPaste = onPasteRequested,
                onCut = onCutRequested,
                onSelectAll = onSelectAllRequested
            )
        }

        override fun hide() {
            if (barState.visible) {
                barState = ToolbarBarState(visible = false)
            }
        }
    }
}
