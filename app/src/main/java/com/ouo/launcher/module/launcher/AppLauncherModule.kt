package com.ouo.launcher.module.launcher

import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.ouo.launcher.core.ModuleRegistry
import com.ouo.launcher.core.OverlayHostContext
import com.ouo.launcher.core.OverlayModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Alphabetical app launcher module built with Jetpack Compose Material 3 (Material You).
 */
class AppLauncherModule : OverlayModule {

    override val id: String = ModuleRegistry.MODULE_APP_LAUNCHER
    override val title: String = "应用启动"
    override val requiresFocus: Boolean = false

    private sealed class ListItem {
        data class Header(val letter: String, val count: Int) : ListItem()
        data class App(val entry: AppEntry) : ListItem()
    }

    private var repository: AppRepository? = null
    private var hostRef: OverlayHostContext? = null

    private var sections by mutableStateOf<List<AppSection>>(emptyList())
    private var flatItems by mutableStateOf<List<ListItem>>(emptyList())
    private var availableLetters by mutableStateOf<Set<String>>(emptySet())
    private var isLoading by mutableStateOf(false)
    private var iconRevision by mutableIntStateOf(0)

    private var highlightedApp by mutableStateOf<AppEntry?>(null)
    private var activeLetter by mutableStateOf<String?>(null)

    private var activeMenuEntry by mutableStateOf<AppEntry?>(null)
    private var isEditingAlias by mutableStateOf(false)
    private var aliasInputText by mutableStateOf("")

    private var letterToHeaderPos: Map<String, Int> = emptyMap()
    private var lastPrefsSignature: String? = null
    private val iconCache = mutableMapOf<String, ImageBitmap>()

    private var rootViewRef: View? = null
    private var lazyListStateRef: LazyListState? = null
    private var coroutineScopeRef: CoroutineScope? = null
    private var scrollJob: Job? = null
    private var autoScrollJob: Job? = null

    private var slideAreaRootRect: Rect = Rect.Zero
    private var listAreaRootRect: Rect = Rect.Zero
    private var railRootRect: Rect = Rect.Zero
    private var densityPx: Float = 1f
    private val locBuffer = IntArray(2)

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    override fun Content(host: OverlayHostContext) {
        val view = LocalView.current
        val density = LocalDensity.current
        val lazyListState = rememberLazyListState()
        val coroutineScope = rememberCoroutineScope()

        densityPx = density.density
        hostRef = host

        LaunchedEffect(host) {
            val repo = ensureRepository(host.appContext)
            val currentSig = repo.prefs.getStateSignature()
            val cacheEmpty = repo.getCachedSections().isEmpty()
            if (sections.isEmpty() || cacheEmpty || currentSig != lastPrefsSignature) {
                loadApps(forceRefresh = cacheEmpty || currentSig != lastPrefsSignature)
            }
        }

        DisposableEffect(view, lazyListState, coroutineScope) {
            rootViewRef = view
            lazyListStateRef = lazyListState
            coroutineScopeRef = coroutineScope
            onDispose {
                if (rootViewRef === view) rootViewRef = null
                if (lazyListStateRef === lazyListState) lazyListStateRef = null
                if (coroutineScopeRef === coroutineScope) coroutineScopeRef = null
                scrollJob?.cancel()
                autoScrollJob?.cancel()
                slideAreaRootRect = Rect.Zero
                listAreaRootRect = Rect.Zero
                railRootRect = Rect.Zero
            }
        }

        val iconPx = with(density) { 32.dp.roundToPx().coerceAtLeast(1) }
        val railLetters = remember(availableLetters) {
            if (AppRepository.STAR_SECTION in availableLetters) {
                listOf(AppRepository.STAR_SECTION) + InitialLetterResolver.LETTERS
            } else {
                InitialLetterResolver.LETTERS
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 8.dp, top = 6.dp, end = 6.dp, bottom = 8.dp)
            ) {
                TopHintBar(
                    highlighted = highlightedApp,
                    activeLetter = activeLetter,
                    loading = isLoading,
                    onRefresh = { loadApps(forceRefresh = true) }
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .onGloballyPositioned { coords ->
                            slideAreaRootRect = coords.boundsInRoot()
                        },
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LazyColumn(
                        state = lazyListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .onGloballyPositioned { coords ->
                                listAreaRootRect = coords.boundsInRoot()
                            },
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        contentPadding = PaddingValues(bottom = 4.dp)
                    ) {
                        itemsIndexed(
                            items = flatItems,
                            key = { index, item ->
                                when (item) {
                                    is ListItem.Header -> "h_${item.letter}"
                                    is ListItem.App -> "a_${item.entry.initial}_${item.entry.packageName}_${item.entry.activityName}_$index"
                                }
                            }
                        ) { _, item ->
                            when (item) {
                                is ListItem.Header -> SectionHeaderItem(item)
                                is ListItem.App -> {
                                    val entry = item.entry
                                    val selected = isSameEntry(highlightedApp, entry)
                                    val cacheKey = "${entry.packageName}/${entry.activityName}"
                                    val iconBitmap = remember(cacheKey, iconPx, iconRevision) {
                                        iconCache.getOrPut(cacheKey) {
                                            entry.icon.toBitmap(iconPx, iconPx).asImageBitmap()
                                        }
                                    }
                                    AppRowCard(
                                        entry = entry,
                                        iconBitmap = iconBitmap,
                                        selected = selected,
                                        onClick = { launchAppAndDismiss(entry) },
                                        onLongClick = {
                                            performHaptic(HapticFeedbackConstants.LONG_PRESS)
                                            showQuickMenu(entry)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    AlphabetIndexRail(
                        letters = railLetters,
                        availableLetters = availableLetters,
                        activeLetter = activeLetter,
                        modifier = Modifier
                            .width(28.dp)
                            .fillMaxHeight()
                            .onGloballyPositioned { coords ->
                                railRootRect = coords.boundsInRoot()
                            }
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    if (activeMenuEntry != null) closeQuickMenu()

                                    fun dispatchLocal(localX: Float, localY: Float, allowAutoScroll: Boolean) {
                                        val railScreen = toScreenRect(railRootRect)
                                        if (!railScreen.isEmpty) {
                                            updateSelectionFromScreenCoords(
                                                rawX = railScreen.left + localX,
                                                rawY = railScreen.top + localY,
                                                allowAutoScroll = allowAutoScroll
                                            )
                                        } else {
                                            val heightPx = size.height.toFloat().coerceAtLeast(1f)
                                            selectLetterOnly(
                                                letterAtRailLocalY(localY, heightPx, currentRailLetters())
                                            )
                                        }
                                    }

                                    dispatchLocal(down.position.x, down.position.y, allowAutoScroll = false)
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val active = event.changes.firstOrNull { it.pressed }
                                        if (active == null) {
                                            finishSlideGesture()
                                            break
                                        }
                                        active.consume()
                                        dispatchLocal(active.position.x, active.position.y, allowAutoScroll = true)
                                    }
                                }
                            }
                    )
                }
            }

            QuickActionOverlay(
                entry = activeMenuEntry,
                editingAlias = isEditingAlias,
                aliasText = aliasInputText,
                iconPx = iconPx,
                onAliasTextChange = { aliasInputText = it },
                onDismiss = { closeQuickMenu() },
                onTogglePin = { entry ->
                    repository?.prefs?.togglePin(entry.packageName)
                    closeQuickMenu()
                    loadApps(forceRefresh = true)
                },
                onEnterAliasEdit = { entry ->
                    enterAliasEditMode(entry)
                },
                onSaveAlias = {
                    saveAliasAndClose()
                },
                onClearAlias = { entry ->
                    repository?.prefs?.setAlias(entry.packageName, null)
                    closeQuickMenu()
                    loadApps(forceRefresh = true)
                },
                onHideApp = { entry ->
                    repository?.prefs?.setHidden(entry.packageName, true)
                    closeQuickMenu()
                    loadApps(forceRefresh = true)
                },
                onOpenAppInfo = { entry ->
                    val opened = repository?.openAppInfo(entry.packageName) == true
                    if (!opened) {
                        host.showToast("无法打开应用详情")
                    }
                    closeQuickMenu()
                    host.dismissPanel()
                }
            )
        }
    }

    @Composable
    private fun TopHintBar(
        highlighted: AppEntry?,
        activeLetter: String?,
        loading: Boolean,
        onRefresh: () -> Unit
    ) {
        val hintText = when {
            highlighted != null -> "[${highlighted.initial}] ${highlighted.label} · 松手打开"
            activeLetter == AppRepository.STAR_SECTION -> "[★] 置顶与常用 · 左滑选应用"
            activeLetter != null -> "[$activeLetter] 分类 · 左滑选应用"
            loading -> "正在加载已安装应用..."
            else -> "滑动字母定位，松手启动"
        }

        val targetContainer = when {
            highlighted != null -> MaterialTheme.colorScheme.primaryContainer
            activeLetter != null -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        }
        val targetContent = when {
            highlighted != null -> MaterialTheme.colorScheme.onPrimaryContainer
            activeLetter != null -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }

        val containerColor by animateColorAsState(
            targetValue = targetContainer,
            animationSpec = tween(140),
            label = "hint_pill_bg"
        )
        val contentColor by animateColorAsState(
            targetValue = targetContent,
            animationSpec = tween(140),
            label = "hint_pill_fg"
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = CircleShape,
                color = containerColor,
                contentColor = contentColor
            ) {
                Text(
                    text = hintText,
                    fontSize = 12.sp,
                    fontWeight = if (highlighted != null || activeLetter != null) {
                        FontWeight.SemiBold
                    } else {
                        FontWeight.Medium
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }

            FilledTonalIconButton(
                onClick = onRefresh,
                modifier = Modifier.size(32.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新",
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }

    @Composable
    private fun SectionHeaderItem(header: ListItem.Header) {
        val text = if (header.letter == AppRepository.STAR_SECTION) {
            "★ 置顶与常用 (${header.count})"
        } else {
            "${header.letter} (${header.count})"
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp)
        )
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun AppRowCard(
        entry: AppEntry,
        iconBitmap: ImageBitmap,
        selected: Boolean,
        onClick: () -> Unit,
        onLongClick: () -> Unit
    ) {
        val shape = RoundedCornerShape(12.dp)
        val containerColor = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        }
        val labelColor = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        }
        val border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                ),
            shape = shape,
            color = containerColor,
            border = border
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = entry.label,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                )

                Spacer(modifier = Modifier.width(10.dp))

                Text(
                    text = entry.label,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (!selected && entry.isPinned) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = "已置顶",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(14.dp)
                    )
                } else if (!selected && entry.isFrequent && entry.initial == AppRepository.STAR_SECTION) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(start = 4.dp)
                    ) {
                        Text(
                            text = "常用",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }

                if (selected) {
                    Text(
                        text = "松手打开",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun AlphabetIndexRail(
        letters: List<String>,
        availableLetters: Set<String>,
        activeLetter: String?,
        modifier: Modifier = Modifier
    ) {
        val primaryColor = MaterialTheme.colorScheme.primary
        val onPrimaryColor = MaterialTheme.colorScheme.onPrimary
        val onSurfaceColor = MaterialTheme.colorScheme.onSurface
        val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        val density = LocalDensity.current

        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 4.dp)
            ) {
                val count = letters.size.coerceAtLeast(1)
                val slotHeightDp = maxHeight / count
                val fontSizeSp = with(density) {
                    (slotHeightDp.toPx() * 0.72f)
                        .coerceIn(7.5.sp.toPx(), 11.sp.toPx())
                        .toSp()
                }

                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    letters.forEach { letter ->
                        val isSelected = letter == activeLetter
                        val hasApps = letter in availableLetters
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .drawBehind {
                                    if (isSelected) {
                                        val radius = (size.minDimension * 0.44f)
                                            .coerceAtLeast(6.dp.toPx())
                                        drawCircle(
                                            color = primaryColor,
                                            radius = radius
                                        )
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = letter,
                                style = TextStyle(
                                    fontSize = fontSizeSp,
                                    lineHeight = fontSizeSp,
                                    fontWeight = if (isSelected || hasApps) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Normal
                                    },
                                    color = when {
                                        isSelected -> onPrimaryColor
                                        hasApps -> onSurfaceColor
                                        else -> mutedColor
                                    },
                                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun QuickActionOverlay(
        entry: AppEntry?,
        editingAlias: Boolean,
        aliasText: String,
        iconPx: Int,
        onAliasTextChange: (String) -> Unit,
        onDismiss: () -> Unit,
        onTogglePin: (AppEntry) -> Unit,
        onEnterAliasEdit: (AppEntry) -> Unit,
        onSaveAlias: () -> Unit,
        onClearAlias: (AppEntry) -> Unit,
        onHideApp: (AppEntry) -> Unit,
        onOpenAppInfo: (AppEntry) -> Unit
    ) {
        var lastEntry by remember { mutableStateOf<AppEntry?>(null) }
        LaunchedEffect(entry) {
            if (entry != null) {
                lastEntry = entry
            }
        }

        AnimatedVisibility(
            visible = entry != null,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120))
        ) {
            val targetEntry = entry ?: lastEntry ?: return@AnimatedVisibility
            val cacheKey = "${targetEntry.packageName}/${targetEntry.activityName}"
            val iconBitmap = remember(cacheKey, iconPx, iconRevision) {
                iconCache.getOrPut(cacheKey) {
                    targetEntry.icon.toBitmap(iconPx, iconPx).asImageBitmap()
                }
            }
            val isPinnedNow = remember(targetEntry, iconRevision) {
                repository?.prefs?.isPinned(targetEntry.packageName) ?: targetEntry.isPinned
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    ),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 8.dp,
                    shadowElevation = 10.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                bitmap = iconBitmap,
                                contentDescription = targetEntry.label,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = targetEntry.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = targetEntry.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (targetEntry.originalLabel != targetEntry.label) {
                                    Text(
                                        text = "原名：${targetEntry.originalLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )

                        if (!editingAlias) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onTogglePin(targetEntry) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Star,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(if (isPinnedNow) "取消置顶" else "置顶到常用区")
                                }

                                FilledTonalButton(
                                    onClick = { onEnterAliasEdit(targetEntry) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("设置别名")
                                }

                                FilledTonalButton(
                                    onClick = { onHideApp(targetEntry) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("隐藏应用")
                                }

                                FilledTonalButton(
                                    onClick = { onOpenAppInfo(targetEntry) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("应用详情")
                                }

                                TextButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("取消")
                                }
                            }
                        } else {
                            val focusRequester = remember { FocusRequester() }
                            val keyboardController = LocalSoftwareKeyboardController.current

                            LaunchedEffect(Unit) {
                                delay(60L)
                                focusRequester.requestFocus()
                                keyboardController?.show()
                            }

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "自定义应用别名（支持首字母与拼音检索）",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                OutlinedTextField(
                                    value = aliasText,
                                    onValueChange = onAliasTextChange,
                                    singleLine = true,
                                    placeholder = { Text("输入别名...") },
                                    shape = RoundedCornerShape(12.dp),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { onSaveAlias() }),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester)
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Button(
                                        onClick = onSaveAlias,
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("保存", fontSize = 12.sp, maxLines = 1)
                                    }

                                    FilledTonalButton(
                                        onClick = { onClearAlias(targetEntry) },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.errorContainer,
                                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("清除", fontSize = 12.sp, maxLines = 1)
                                    }

                                    FilledTonalButton(
                                        onClick = onDismiss,
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("取消", fontSize = 12.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onShow() {
        clearSelection()
        val repo = repository ?: return
        val currentSig = repo.prefs.getStateSignature()
        val cacheEmpty = repo.getCachedSections().isEmpty()
        if (sections.isEmpty() || cacheEmpty || currentSig != lastPrefsSignature) {
            loadApps(forceRefresh = cacheEmpty || currentSig != lastPrefsSignature)
        }
    }

    override fun onHide() {
        closeQuickMenu()
        clearSelection()
    }

    override fun onExternalSlideEvent(action: Int, rawX: Float, rawY: Float): Boolean {
        if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) && activeMenuEntry != null) {
            closeQuickMenu()
        }

        val slideRect = toScreenRect(slideAreaRootRect)
        if (slideRect.isEmpty) {
            if (action == MotionEvent.ACTION_UP) {
                finishSlideGesture()
            } else if (action == MotionEvent.ACTION_CANCEL) {
                clearSelection()
            }
            return true
        }

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                updateSelectionFromScreenCoords(
                    rawX = rawX,
                    rawY = rawY,
                    allowAutoScroll = action == MotionEvent.ACTION_MOVE
                )
                return true
            }

            MotionEvent.ACTION_UP -> {
                finishSlideGesture()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                clearSelection()
                return true
            }
        }
        return false
    }

    private fun finishSlideGesture() {
        val target = highlightedApp
        clearSelection()
        if (target != null) {
            launchAppAndDismiss(target)
        } else if (repository?.prefs?.dismissOnRailRelease == true) {
            hostRef?.dismissPanel()
        }
    }

    override fun onDestroy() {
        scrollJob?.cancel()
        autoScrollJob?.cancel()
        closeQuickMenu()
        repository?.stopPackageMonitor()
        repository?.shutdown()
        repository = null
        iconCache.clear()
        hostRef = null
        rootViewRef = null
        lazyListStateRef = null
        coroutineScopeRef = null
    }

    private fun ensureRepository(context: Context): AppRepository {
        val existing = repository
        if (existing != null) return existing
        return AppRepository(context.applicationContext).also { repo ->
            repository = repo
            repo.startPackageMonitor {
                iconCache.clear()
                iconRevision++
                loadApps(forceRefresh = true)
            }
        }
    }

    private fun loadApps(forceRefresh: Boolean) {
        val repo = repository ?: return
        isLoading = true
        val signatureSnapshot = repo.prefs.getStateSignature()
        repo.loadAppsAsync(forceRefresh) { loaded ->
            lastPrefsSignature = signatureSnapshot
            sections = loaded
            rebuildFlatList(loaded)
            isLoading = false
        }
    }

    private fun rebuildFlatList(loaded: List<AppSection>) {
        val items = mutableListOf<ListItem>()
        val headerMap = HashMap<String, Int>()

        loaded.forEach { section ->
            headerMap[section.letter] = items.size
            items.add(ListItem.Header(section.letter, section.apps.size))
            section.apps.forEach { app ->
                items.add(ListItem.App(app))
            }
        }

        letterToHeaderPos = headerMap
        availableLetters = loaded.map { it.letter }.toSet()
        flatItems = items
    }

    private fun toScreenRect(rootRect: Rect): Rect {
        if (rootRect.isEmpty) return Rect.Zero
        val view = rootViewRef ?: return Rect.Zero
        view.getLocationOnScreen(locBuffer)
        return rootRect.translate(locBuffer[0].toFloat(), locBuffer[1].toFloat())
    }

    private fun updateSelectionFromScreenCoords(
        rawX: Float,
        rawY: Float,
        allowAutoScroll: Boolean
    ) {
        val railRect = toScreenRect(railRootRect)
        val listRect = toScreenRect(listAreaRootRect)
        if (railRect.isEmpty || listRect.isEmpty) return

        val railHitMarginPx = 6f * densityPx
        if (rawX >= railRect.left - railHitMarginPx) {
            val railLetters = currentRailLetters()
            val letter = letterAtRailLocalY(rawY - railRect.top, railRect.height, railLetters)
            selectLetterOnly(letter)
            return
        }

        if (rawX < listRect.left || rawX > listRect.right || rawY < listRect.top || rawY > listRect.bottom) {
            updateHighlightedApp(null)
            return
        }

        if (allowAutoScroll) {
            val edgeZonePx = 34f * densityPx
            val scrollStepPx = 14f * densityPx
            if (rawY < listRect.top + edgeZonePx) {
                triggerAutoScroll(-scrollStepPx)
            } else if (rawY > listRect.bottom - edgeZonePx) {
                triggerAutoScroll(scrollStepPx)
            }
        }

        val listState = lazyListStateRef ?: return
        val listLocalY = rawY - listRect.top
        val hitInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
            listLocalY >= info.offset && listLocalY <= info.offset + info.size
        }
        if (hitInfo == null || hitInfo.index !in flatItems.indices) {
            updateHighlightedApp(null)
            return
        }

        when (val item = flatItems[hitInfo.index]) {
            is ListItem.App -> {
                activeLetter = item.entry.initial
                updateHighlightedApp(item.entry)
            }

            is ListItem.Header -> {
                activeLetter = item.letter
                updateHighlightedApp(null)
            }
        }
    }

    private fun triggerAutoScroll(deltaPx: Float) {
        val scope = coroutineScopeRef ?: return
        val listState = lazyListStateRef ?: return
        if (autoScrollJob?.isActive == true) return
        autoScrollJob = scope.launch {
            listState.scrollBy(deltaPx)
        }
    }

    private fun currentRailLetters(): List<String> {
        return if (AppRepository.STAR_SECTION in availableLetters) {
            listOf(AppRepository.STAR_SECTION) + InitialLetterResolver.LETTERS
        } else {
            InitialLetterResolver.LETTERS
        }
    }

    private fun letterAtRailLocalY(
        localY: Float,
        railHeightPx: Float,
        letters: List<String>
    ): String {
        if (letters.isEmpty()) return InitialLetterResolver.LETTERS.first()
        if (railHeightPx <= 0f) return letters.first()
        val padTopPx = 4f * densityPx
        val usableH = (railHeightPx - padTopPx * 2f).coerceAtLeast(1f)
        val ratio = ((localY - padTopPx) / usableH).coerceIn(0f, 0.9999f)
        val index = (ratio * letters.size).toInt().coerceIn(0, letters.lastIndex)
        return letters[index]
    }

    private fun selectLetterOnly(letter: String) {
        if (activeLetter != letter) {
            activeLetter = letter
            performHaptic(HapticFeedbackConstants.CLOCK_TICK)
        }

        val targetLetter = if (letterToHeaderPos.containsKey(letter)) {
            letter
        } else {
            findNearestAvailableLetter(letter)
        }

        if (targetLetter != null) {
            val headerPos = letterToHeaderPos[targetLetter]
            val scope = coroutineScopeRef
            val listState = lazyListStateRef
            if (headerPos != null && scope != null && listState != null) {
                scrollJob?.cancel()
                scrollJob = scope.launch {
                    listState.scrollToItem(headerPos)
                }
            }
        }

        highlightedApp = null
    }

    private fun findNearestAvailableLetter(letter: String): String? {
        if (letterToHeaderPos.isEmpty()) return null
        val letters = currentRailLetters()
        val idx = letters.indexOf(letter).coerceAtLeast(0)
        for (offset in 1 until letters.size) {
            val down = idx + offset
            if (down < letters.size && letterToHeaderPos.containsKey(letters[down])) {
                return letters[down]
            }
            val up = idx - offset
            if (up >= 0 && letterToHeaderPos.containsKey(letters[up])) {
                return letters[up]
            }
        }
        return null
    }

    private fun updateHighlightedApp(entry: AppEntry?) {
        if (isSameEntry(highlightedApp, entry)) return
        highlightedApp = entry
        if (entry != null) {
            performHaptic(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun clearSelection() {
        activeLetter = null
        highlightedApp = null
    }

    private fun isSameEntry(a: AppEntry?, b: AppEntry?): Boolean {
        if (a === b) return true
        if (a == null || b == null) return false
        return a.initial == b.initial &&
            a.packageName == b.packageName &&
            a.activityName == b.activityName
    }

    private fun launchAppAndDismiss(entry: AppEntry) {
        val launched = repository?.launchApp(entry) == true
        if (!launched) {
            hostRef?.showToast("无法启动：${entry.label}")
        }
        hostRef?.dismissPanel()
    }

    private fun showQuickMenu(entry: AppEntry) {
        isEditingAlias = false
        aliasInputText = ""
        activeMenuEntry = entry
    }

    private fun enterAliasEditMode(entry: AppEntry) {
        aliasInputText = repository?.prefs?.getAlias(entry.packageName).orEmpty()
        isEditingAlias = true
        hostRef?.setWindowFocusable(true)
    }

    private fun saveAliasAndClose() {
        val entry = activeMenuEntry ?: return
        val cleaned = aliasInputText.trim().ifEmpty { null }
        repository?.prefs?.setAlias(entry.packageName, cleaned)
        closeQuickMenu()
        loadApps(forceRefresh = true)
    }

    private fun closeQuickMenu() {
        if (isEditingAlias) {
            isEditingAlias = false
            hostRef?.setWindowFocusable(false)
        }
        activeMenuEntry = null
        aliasInputText = ""
    }

    private fun performHaptic(feedbackConstant: Int) {
        rootViewRef?.performHapticFeedback(feedbackConstant)
    }
}
