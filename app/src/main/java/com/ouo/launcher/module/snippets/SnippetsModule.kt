package com.ouo.launcher.module.snippets

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ouo.launcher.core.OverlayHostContext
import com.ouo.launcher.core.OverlayModule
import kotlinx.coroutines.launch

/**
 * Floating snippets and clipboard history module built with Jetpack Compose Material 3 (Material You).
 */
class SnippetsModule : OverlayModule {

    override val id: String = MODULE_ID
    override val title: String = "常用文本"
    override val requiresFocus: Boolean = true

    private enum class Tab {
        SNIPPETS, HISTORY
    }

    private var hostRef: OverlayHostContext? = null
    private var clipboardManager: ClipboardManager? = null
    private var store: SnippetStore? = null
    private var pendingFocusClipboardRead: Boolean = false

    private var currentTab by mutableStateOf(Tab.SNIPPETS)
    private var categories by mutableStateOf<List<SnippetCategory>>(emptyList())
    private var snippets by mutableStateOf<List<SnippetItem>>(emptyList())
    private var historyItems by mutableStateOf<List<ClipboardHistoryItem>>(emptyList())

    private var selectedCategoryId by mutableStateOf<String?>(null)
    private var showAddCategory by mutableStateOf(false)
    private var newCategoryText by mutableStateOf("")

    private var managingCategoryId by mutableStateOf<String?>(null)
    private var renameCategoryText by mutableStateOf("")

    private var showSnippetForm by mutableStateOf(false)
    private var editingSnippetId by mutableStateOf<String?>(null)
    private var snippetTitleText by mutableStateOf("")
    private var snippetContentText by mutableStateOf("")
    private var formCategoryId by mutableStateOf("")
    private var formScrollTrigger by mutableIntStateOf(0)

    private var expandedSnippetId by mutableStateOf<String?>(null)
    private var expandedHistoryId by mutableStateOf<String?>(null)
    private var clearFocusTrigger by mutableIntStateOf(0)

    override fun onShow() {
        expandedSnippetId = null
        expandedHistoryId = null
        reloadAllData()
    }

    override fun onHide() {
        expandedSnippetId = null
        expandedHistoryId = null
        closeAllInlineForms()
        clearFocusTrigger++
    }

    override fun onWindowFocusGained() {
        val currentStore = store
        if (currentStore == null) {
            pendingFocusClipboardRead = true
            return
        }
        val text = readClipboardText(silent = true) ?: return
        val changed = currentStore.recordClipboard(text)
        if (changed || historyItems.isEmpty()) {
            historyItems = currentStore.loadHistory()
        }
    }

    @Composable
    override fun Content(host: OverlayHostContext) {
        ensureInitialized(host)

        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        val haptic = LocalHapticFeedback.current
        val colorScheme = MaterialTheme.colorScheme
        val scope = rememberCoroutineScope()
        val snippetsListState = rememberLazyListState()

        LaunchedEffect(clearFocusTrigger) {
            focusManager.clearFocus()
            keyboardController?.hide()
        }

        LaunchedEffect(formScrollTrigger) {
            if (formScrollTrigger > 0 && showSnippetForm) {
                snippetsListState.animateScrollToItem(0)
            }
        }

        DisposableEffect(Unit) {
            onDispose {
                keyboardController?.hide()
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            SegmentedTabBar(
                currentTab = currentTab,
                historyCount = historyItems.size,
                onSelectTab = { target ->
                    if (currentTab != target) {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        if (target == Tab.HISTORY) {
                            closeAllInlineForms()
                        }
                    }
                    currentTab = target
                    if (target == Tab.HISTORY) {
                        historyItems = store?.loadHistory().orEmpty()
                    }
                }
            )

            Spacer(modifier = Modifier.height(8.dp))

            if (currentTab == Tab.SNIPPETS) {
                SnippetsTabContent(
                    host = host,
                    snippetsListState = snippetsListState,
                    onCopySnippet = { item ->
                        copyTextToClipboard(item.content)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        host.showToast("已复制：${item.title}")
                    },
                    onLongPressCategory = { cat ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        toggleManageCategoryBar(cat)
                    },
                    onLongPressSnippet = { item ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        expandedSnippetId = if (expandedSnippetId == item.id) null else item.id
                    },
                    onHideKeyboard = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    },
                    onScrollToForm = {
                        scope.launch { snippetsListState.animateScrollToItem(0) }
                    }
                )
            } else {
                HistoryTabContent(
                    host = host,
                    onCopyHistory = { item ->
                        copyTextToClipboard(item.content)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        host.showToast("已复制到剪贴板")
                    },
                    onLongPressHistory = { item ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        expandedHistoryId = if (expandedHistoryId == item.id) null else item.id
                    },
                    onSaveAsSnippet = { item ->
                        expandedHistoryId = null
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        currentTab = Tab.SNIPPETS
                        openSnippetFormForAdd(prefillContent = item.content)
                    },
                    colorSchemePrimary = colorScheme.primary
                )
            }
        }
    }

    private fun ensureInitialized(host: OverlayHostContext) {
        hostRef = host
        if (clipboardManager == null) {
            clipboardManager = host.appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        }
        if (store == null) {
            store = SnippetStore(host.appContext)
            reloadAllData()
            if (pendingFocusClipboardRead) {
                pendingFocusClipboardRead = false
                onWindowFocusGained()
            }
        }
    }

    @Composable
    private fun SegmentedTabBar(
        currentTab: Tab,
        historyCount: Int,
        onSelectTab: (Tab) -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SegmentedTabButton(
                    label = "常用短语",
                    selected = currentTab == Tab.SNIPPETS,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectTab(Tab.SNIPPETS) }
                )
                SegmentedTabButton(
                    label = "剪贴板历史 ($historyCount)",
                    selected = currentTab == Tab.HISTORY,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectTab(Tab.HISTORY) }
                )
            }
        }
    }

    @Composable
    private fun SegmentedTabButton(
        label: String,
        selected: Boolean,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        val bgColor by animateColorAsState(
            targetValue = if (selected) colorScheme.primary else Color.Transparent,
            animationSpec = tween(160),
            label = "snippets_seg_bg"
        )
        val fgColor by animateColorAsState(
            targetValue = if (selected) colorScheme.onPrimary else colorScheme.onSurfaceVariant,
            animationSpec = tween(160),
            label = "snippets_seg_fg"
        )

        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(11.dp),
            color = bgColor,
            contentColor = fgColor
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
            ) {
                Text(
                    text = label,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun SnippetsTabContent(
        host: OverlayHostContext,
        snippetsListState: androidx.compose.foundation.lazy.LazyListState,
        onCopySnippet: (SnippetItem) -> Unit,
        onLongPressCategory: (SnippetCategory) -> Unit,
        onLongPressSnippet: (SnippetItem) -> Unit,
        onHideKeyboard: () -> Unit,
        onScrollToForm: () -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        val categoryNameMap = categories.associate { it.id to it.name }
        val managingCat = categories.firstOrNull { it.id == managingCategoryId }
        var lastManagedCat by remember { mutableStateOf<SnippetCategory?>(null) }
        if (managingCat != null) {
            lastManagedCat = managingCat
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Horizontal category FilterChip bar
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = selectedCategoryId == null,
                        onClick = {
                            selectedCategoryId = null
                            expandedSnippetId = null
                            reloadSnippets()
                        },
                        label = {
                            Text(
                                text = "全部",
                                fontSize = 11.5.sp,
                                fontWeight = if (selectedCategoryId == null) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier.height(30.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colorScheme.primaryContainer,
                            selectedLabelColor = colorScheme.onPrimaryContainer,
                            containerColor = colorScheme.surfaceContainerHigh,
                            labelColor = colorScheme.onSurfaceVariant
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selectedCategoryId == null,
                            borderColor = colorScheme.outlineVariant.copy(alpha = 0.7f),
                            selectedBorderColor = colorScheme.primary
                        )
                    )

                    categories.forEach { cat ->
                        val isSelected = selectedCategoryId == cat.id
                        val isManaging = managingCategoryId == cat.id
                        val chipShape = RoundedCornerShape(10.dp)
                        val chipBg = when {
                            isSelected -> colorScheme.primaryContainer
                            isManaging -> colorScheme.secondaryContainer
                            else -> colorScheme.surfaceContainerHigh
                        }
                        val chipFg = when {
                            isSelected -> colorScheme.onPrimaryContainer
                            isManaging -> colorScheme.onSecondaryContainer
                            else -> colorScheme.onSurfaceVariant
                        }
                        val chipBorder = when {
                            isManaging -> BorderStroke(1.dp, colorScheme.secondary)
                            isSelected -> BorderStroke(1.dp, colorScheme.primary)
                            else -> BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
                        }

                        Surface(
                            modifier = Modifier
                                .height(30.dp)
                                .clip(chipShape)
                                .combinedClickable(
                                    onClick = {
                                        selectedCategoryId = cat.id
                                        expandedSnippetId = null
                                        reloadSnippets()
                                    },
                                    onLongClick = { onLongPressCategory(cat) }
                                ),
                            shape = chipShape,
                            color = chipBg,
                            contentColor = chipFg,
                            border = chipBorder
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 11.dp)
                            ) {
                                Text(
                                    text = cat.name,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected || isManaging) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // "+ 分类" button
                    Surface(
                        onClick = {
                            if (showAddCategory) {
                                closeAddCategoryRow(onHideKeyboard)
                            } else {
                                managingCategoryId = null
                                renameCategoryText = ""
                                newCategoryText = ""
                                showAddCategory = true
                            }
                        },
                        modifier = Modifier.height(30.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = if (showAddCategory) {
                            colorScheme.secondary
                        } else {
                            colorScheme.secondaryContainer.copy(alpha = 0.75f)
                        },
                        contentColor = if (showAddCategory) {
                            colorScheme.onSecondary
                        } else {
                            colorScheme.secondary
                        },
                        border = BorderStroke(1.dp, colorScheme.secondary)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "分类",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Inline add-category bar
            AnimatedVisibility(
                visible = showAddCategory,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, colorScheme.primary)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = newCategoryText,
                            onValueChange = { newCategoryText = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 12.sp),
                            placeholder = { Text("新分类名称", fontSize = 12.sp) },
                            shape = RoundedCornerShape(10.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = { submitAddCategory(host, onHideKeyboard) }
                            ),
                            colors = compactTextFieldColors()
                        )
                        Button(
                            onClick = { submitAddCategory(host, onHideKeyboard) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 34.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("添加", fontSize = 11.5.sp, maxLines = 1, softWrap = false)
                        }
                        FilledTonalButton(
                            onClick = { closeAddCategoryRow(onHideKeyboard) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 34.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("取消", fontSize = 11.5.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            // Inline manage-category card (long-press on category chip)
            AnimatedVisibility(
                visible = managingCat != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                val displayCat = managingCat ?: lastManagedCat
                if (displayCat != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, colorScheme.secondary)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "管理分类：${displayCat.name}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            OutlinedTextField(
                                value = renameCategoryText,
                                onValueChange = { renameCategoryText = it },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                textStyle = TextStyle(fontSize = 12.sp),
                                placeholder = { Text("输入新的分类名称", fontSize = 12.sp) },
                                shape = RoundedCornerShape(10.dp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(
                                    onDone = { submitRenameCategory(host, onHideKeyboard) }
                                ),
                                colors = compactTextFieldColors()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Button(
                                    onClick = { submitRenameCategory(host, onHideKeyboard) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 34.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("重命名", fontSize = 11.5.sp, maxLines = 1, softWrap = false)
                                }
                                FilledTonalButton(
                                    onClick = { submitDeleteCategory(host, onHideKeyboard) },
                                    modifier = Modifier
                                        .weight(0.9f)
                                        .heightIn(min = 34.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = colorScheme.errorContainer,
                                        contentColor = colorScheme.onErrorContainer
                                    )
                                ) {
                                    Text("删除", fontSize = 11.5.sp, maxLines = 1, softWrap = false)
                                }
                                TextButton(
                                    onClick = { closeManageCategoryBar(onHideKeyboard) },
                                    modifier = Modifier
                                        .weight(0.8f)
                                        .heightIn(min = 34.dp),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("取消", fontSize = 11.5.sp, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 2. Action bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "点击复制 · 长按管理",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Button(
                    onClick = {
                        openSnippetFormForAdd()
                        onScrollToForm()
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 32.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("新增短语", fontSize = 11.5.sp, maxLines = 1, softWrap = false)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 3 & 4. Inline add/edit form + Snippet cards LazyColumn
            LazyColumn(
                state = snippetsListState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp),
                contentPadding = PaddingValues(bottom = 2.dp)
            ) {
                item(key = "snippet_inline_form") {
                    AnimatedVisibility(
                        visible = showSnippetForm,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        SnippetInlineFormCard(
                            onSave = { saveSnippetForm(host, onHideKeyboard) },
                            onCancel = { closeSnippetForm(onHideKeyboard) }
                        )
                    }
                }

                if (snippets.isEmpty()) {
                    item(key = "snippets_empty") {
                        Text(
                            text = "暂无短语，点击“+ 新增短语”创建",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 24.dp)
                        )
                    }
                } else {
                    items(items = snippets, key = { it.id }) { item ->
                        SnippetCard(
                            item = item,
                            categoryName = categoryNameMap[item.categoryId],
                            isExpanded = expandedSnippetId == item.id,
                            onClick = { onCopySnippet(item) },
                            onLongClick = { onLongPressSnippet(item) },
                            onTogglePin = {
                                if (store?.toggleSnippetPin(item.id) == true) {
                                    expandedSnippetId = null
                                    reloadSnippets()
                                    host.showToast(if (item.pinned) "已取消置顶" else "已置顶：${item.title}")
                                }
                            },
                            onEdit = {
                                openSnippetFormForEdit(item)
                                onScrollToForm()
                            },
                            onDelete = {
                                if (store?.deleteSnippet(item.id) == true) {
                                    if (editingSnippetId == item.id) {
                                        closeSnippetForm(onHideKeyboard)
                                    }
                                    expandedSnippetId = null
                                    reloadSnippets()
                                    host.showToast("已删除：${item.title}")
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun SnippetInlineFormCard(
        onSave: () -> Unit,
        onCancel: () -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        val options = listOf(SnippetCategory(id = "", name = "未分类")) + categories

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, colorScheme.primary)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = if (editingSnippetId == null) "新增短语" else "编辑短语",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary
                )

                Text(
                    text = "标题",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = snippetTitleText,
                    onValueChange = { snippetTitleText = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 12.sp),
                    placeholder = { Text("例如：常用收货地址", fontSize = 12.sp) },
                    shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    colors = compactTextFieldColors()
                )

                Text(
                    text = "分类",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant
                )
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        options.forEach { cat ->
                            val selected = formCategoryId == cat.id
                            FilterChip(
                                selected = selected,
                                onClick = { formCategoryId = cat.id },
                                label = {
                                    Text(
                                        text = cat.name,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.height(28.dp),
                                shape = RoundedCornerShape(9.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colorScheme.primaryContainer,
                                    selectedLabelColor = colorScheme.onPrimaryContainer,
                                    containerColor = colorScheme.surface,
                                    labelColor = colorScheme.onSurfaceVariant
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = colorScheme.outlineVariant,
                                    selectedBorderColor = colorScheme.primary
                                )
                            )
                        }
                    }
                }

                Text(
                    text = "内容",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = snippetContentText,
                    onValueChange = { snippetContentText = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                    textStyle = TextStyle(fontSize = 12.sp),
                    placeholder = { Text("输入要快速复制的短语或模板...", fontSize = 12.sp) },
                    shape = RoundedCornerShape(10.dp),
                    colors = compactTextFieldColors()
                )

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = onSave,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 34.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("保存", fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                    FilledTonalButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .weight(0.75f)
                            .heightIn(min = 34.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("取消", fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun SnippetCard(
        item: SnippetItem,
        categoryName: String?,
        isExpanded: Boolean,
        onClick: () -> Unit,
        onLongClick: () -> Unit,
        onTogglePin: () -> Unit,
        onEdit: () -> Unit,
        onDelete: () -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        val cardShape = RoundedCornerShape(14.dp)

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                ),
            shape = cardShape,
            color = colorScheme.surfaceContainer,
            border = BorderStroke(
                width = 1.dp,
                color = if (isExpanded) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.65f)
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 11.dp, vertical = 9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.pinned) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = "置顶",
                            tint = colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }

                    Text(
                        text = item.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    val tagText = categoryName ?: "未分类"
                    val tagBg = if (categoryName != null) colorScheme.secondaryContainer else colorScheme.surfaceVariant
                    val tagFg = if (categoryName != null) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant

                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = tagBg,
                        contentColor = tagFg
                    ) {
                        Text(
                            text = tagText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = item.content,
                    fontSize = 11.5.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                AnimatedVisibility(
                    visible = isExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InlineCardActionPill(
                            label = if (item.pinned) "取消置顶" else "置顶",
                            icon = Icons.Rounded.Star,
                            containerColor = colorScheme.primaryContainer,
                            contentColor = colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1.1f),
                            onClick = onTogglePin
                        )
                        InlineCardActionPill(
                            label = "编辑",
                            icon = Icons.Rounded.Edit,
                            containerColor = colorScheme.secondaryContainer,
                            contentColor = colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(0.9f),
                            onClick = onEdit
                        )
                        InlineCardActionPill(
                            label = "删除",
                            icon = Icons.Rounded.Delete,
                            containerColor = colorScheme.errorContainer,
                            contentColor = colorScheme.onErrorContainer,
                            modifier = Modifier.weight(0.9f),
                            onClick = onDelete
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun HistoryTabContent(
        host: OverlayHostContext,
        onCopyHistory: (ClipboardHistoryItem) -> Unit,
        onLongPressHistory: (ClipboardHistoryItem) -> Unit,
        onSaveAsSnippet: (ClipboardHistoryItem) -> Unit,
        colorSchemePrimary: Color
    ) {
        val colorScheme = MaterialTheme.colorScheme

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { captureClipboardNow(host) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 34.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("立即采集", fontSize = 12.sp, maxLines = 1, softWrap = false)
                }
                FilledTonalButton(
                    onClick = { clearUnpinnedHistory(host) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 34.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = colorScheme.errorContainer,
                        contentColor = colorScheme.onErrorContainer
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("清空非置顶", fontSize = 12.sp, maxLines = 1, softWrap = false)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp),
                contentPadding = PaddingValues(bottom = 2.dp)
            ) {
                if (historyItems.isEmpty()) {
                    item(key = "history_empty") {
                        Text(
                            text = "暂无剪贴板历史，点击“立即采集”或切回面板自动记录",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 24.dp)
                        )
                    }
                } else {
                    items(items = historyItems, key = { it.id }) { item ->
                        HistoryCard(
                            item = item,
                            isExpanded = expandedHistoryId == item.id,
                            primaryColor = colorSchemePrimary,
                            onClick = { onCopyHistory(item) },
                            onLongClick = { onLongPressHistory(item) },
                            onTogglePin = {
                                if (store?.toggleHistoryPin(item.id) == true) {
                                    expandedHistoryId = null
                                    historyItems = store?.loadHistory().orEmpty()
                                    host.showToast(if (item.pinned) "已取消置顶" else "已置顶该条历史")
                                }
                            },
                            onSaveAsSnippet = { onSaveAsSnippet(item) },
                            onDelete = {
                                if (store?.deleteHistory(item.id) == true) {
                                    expandedHistoryId = null
                                    historyItems = store?.loadHistory().orEmpty()
                                    host.showToast("已删除该条历史")
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun HistoryCard(
        item: ClipboardHistoryItem,
        isExpanded: Boolean,
        primaryColor: Color,
        onClick: () -> Unit,
        onLongClick: () -> Unit,
        onTogglePin: () -> Unit,
        onSaveAsSnippet: () -> Unit,
        onDelete: () -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        val cardShape = RoundedCornerShape(14.dp)

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                ),
            shape = cardShape,
            color = colorScheme.surfaceContainer,
            border = BorderStroke(
                width = 1.dp,
                color = if (isExpanded) primaryColor else colorScheme.outlineVariant.copy(alpha = 0.65f)
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 11.dp, vertical = 9.dp)
            ) {
                Text(
                    text = item.content,
                    fontSize = 12.sp,
                    color = colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(5.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.pinned) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = "置顶",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }

                    Text(
                        text = "${item.content.length} 字符 · ${formatRelativeTime(item.capturedAt)}",
                        fontSize = 10.sp,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                AnimatedVisibility(
                    visible = isExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InlineCardActionPill(
                            label = if (item.pinned) "取消置顶" else "置顶",
                            icon = Icons.Rounded.Star,
                            containerColor = colorScheme.primaryContainer,
                            contentColor = colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                            onClick = onTogglePin
                        )
                        InlineCardActionPill(
                            label = "存为短语",
                            icon = Icons.Rounded.Add,
                            containerColor = colorScheme.secondaryContainer,
                            contentColor = colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1.1f),
                            onClick = onSaveAsSnippet
                        )
                        InlineCardActionPill(
                            label = "删除",
                            icon = Icons.Rounded.Delete,
                            containerColor = colorScheme.errorContainer,
                            contentColor = colorScheme.onErrorContainer,
                            modifier = Modifier.weight(0.85f),
                            onClick = onDelete
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun InlineCardActionPill(
        label: String,
        icon: ImageVector,
        containerColor: Color,
        contentColor: Color,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(9.dp),
            color = containerColor,
            contentColor = contentColor
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    @Composable
    private fun compactTextFieldColors() = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surface,
        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedTextColor = MaterialTheme.colorScheme.onSurface,
        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
        focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    )

    private fun reloadAllData() {
        val currentStore = store ?: return
        val loadedCategories = currentStore.loadCategories()
        categories = loadedCategories
        if (selectedCategoryId != null && loadedCategories.none { it.id == selectedCategoryId }) {
            selectedCategoryId = null
        }
        snippets = currentStore.loadSnippets(selectedCategoryId)
        historyItems = currentStore.loadHistory()
    }

    private fun reloadSnippets() {
        snippets = store?.loadSnippets(selectedCategoryId).orEmpty()
    }

    private fun closeAddCategoryRow(onHideKeyboard: () -> Unit) {
        showAddCategory = false
        newCategoryText = ""
        onHideKeyboard()
    }

    private fun submitAddCategory(host: OverlayHostContext, onHideKeyboard: () -> Unit) {
        val currentStore = store ?: return
        val created = currentStore.addCategory(newCategoryText)
        if (created == null) {
            host.showToast("分类名不能为空或与现有分类重复")
            return
        }
        closeAddCategoryRow(onHideKeyboard)
        categories = currentStore.loadCategories()
        selectedCategoryId = created.id
        reloadSnippets()
        host.showToast("已添加分类：${created.name}")
    }

    private fun toggleManageCategoryBar(cat: SnippetCategory) {
        if (managingCategoryId == cat.id) {
            managingCategoryId = null
            renameCategoryText = ""
            return
        }
        showAddCategory = false
        newCategoryText = ""
        managingCategoryId = cat.id
        renameCategoryText = cat.name
    }

    private fun closeManageCategoryBar(onHideKeyboard: () -> Unit) {
        managingCategoryId = null
        renameCategoryText = ""
        onHideKeyboard()
    }

    private fun submitRenameCategory(host: OverlayHostContext, onHideKeyboard: () -> Unit) {
        val catId = managingCategoryId ?: return
        val currentStore = store ?: return
        val newName = renameCategoryText
        if (!currentStore.renameCategory(catId, newName)) {
            host.showToast("重命名失败：名称不能为空或重复")
            return
        }
        closeManageCategoryBar(onHideKeyboard)
        categories = currentStore.loadCategories()
        reloadSnippets()
        host.showToast("已重命名分类：${newName.trim()}")
    }

    private fun submitDeleteCategory(host: OverlayHostContext, onHideKeyboard: () -> Unit) {
        val catId = managingCategoryId ?: return
        val currentStore = store ?: return
        val catName = categories.firstOrNull { it.id == catId }?.name.orEmpty()
        if (!currentStore.deleteCategory(catId)) {
            closeManageCategoryBar(onHideKeyboard)
            return
        }
        if (selectedCategoryId == catId) {
            selectedCategoryId = null
        }
        if (formCategoryId == catId) {
            formCategoryId = ""
        }
        closeManageCategoryBar(onHideKeyboard)
        categories = currentStore.loadCategories()
        reloadSnippets()
        host.showToast("已删除分类：$catName（短语已移至未分类）")
    }

    private fun openSnippetFormForAdd(prefillContent: String = "") {
        showAddCategory = false
        newCategoryText = ""
        managingCategoryId = null
        renameCategoryText = ""
        editingSnippetId = null
        expandedSnippetId = null
        snippetTitleText = ""
        snippetContentText = prefillContent
        formCategoryId = selectedCategoryId ?: ""
        showSnippetForm = true
        formScrollTrigger++
    }

    private fun openSnippetFormForEdit(item: SnippetItem) {
        showAddCategory = false
        newCategoryText = ""
        managingCategoryId = null
        renameCategoryText = ""
        editingSnippetId = item.id
        expandedSnippetId = null
        snippetTitleText = item.title
        snippetContentText = item.content
        formCategoryId = if (categories.any { it.id == item.categoryId }) item.categoryId else ""
        showSnippetForm = true
        formScrollTrigger++
    }

    private fun closeSnippetForm(onHideKeyboard: () -> Unit) {
        editingSnippetId = null
        showSnippetForm = false
        onHideKeyboard()
    }

    private fun closeAllInlineForms() {
        showAddCategory = false
        newCategoryText = ""
        managingCategoryId = null
        renameCategoryText = ""
        showSnippetForm = false
        editingSnippetId = null
    }

    private fun saveSnippetForm(host: OverlayHostContext, onHideKeyboard: () -> Unit) {
        val cleanTitle = snippetTitleText.trim()
        val rawContent = snippetContentText
        if (cleanTitle.isEmpty()) {
            host.showToast("请输入短语标题")
            return
        }
        if (rawContent.isBlank()) {
            host.showToast("请输入短语内容")
            return
        }

        val currentStore = store ?: return
        val editId = editingSnippetId
        if (editId == null) {
            currentStore.addSnippet(cleanTitle, rawContent, formCategoryId)
            host.showToast("已保存：$cleanTitle")
        } else {
            if (!currentStore.updateSnippet(editId, cleanTitle, rawContent, formCategoryId)) {
                currentStore.addSnippet(cleanTitle, rawContent, formCategoryId)
            }
            host.showToast("已更新：$cleanTitle")
        }

        closeSnippetForm(onHideKeyboard)
        reloadSnippets()
    }

    private fun captureClipboardNow(host: OverlayHostContext) {
        val text = readClipboardText(silent = false) ?: return
        val currentStore = store ?: return
        val changed = currentStore.recordClipboard(text)
        historyItems = currentStore.loadHistory()
        host.showToast(if (changed) "已采集剪贴板内容" else "该内容已在历史记录最新位置")
    }

    private fun clearUnpinnedHistory(host: OverlayHostContext) {
        val currentStore = store ?: return
        val removed = currentStore.clearUnpinnedHistory()
        expandedHistoryId = null
        historyItems = currentStore.loadHistory()
        if (removed > 0) {
            host.showToast("已清空 $removed 条非置顶历史")
        } else {
            host.showToast("没有可清空的非置顶历史")
        }
    }

    private fun readClipboardText(silent: Boolean): String? {
        val cm = clipboardManager ?: return null
        if (!cm.hasPrimaryClip()) {
            if (!silent) hostRef?.showToast("剪贴板为空或当前未获得读取焦点")
            return null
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
            if (!silent) hostRef?.showToast("剪贴板为图片内容，已略过")
            return null
        }

        val clip = cm.primaryClip
        if (clip == null || clip.itemCount == 0) {
            if (!silent) hostRef?.showToast("剪贴板为空或当前未获得读取焦点")
            return null
        }
        val item = clip.getItemAt(0)
        // Read in-memory text only; never call coerceToText(context) which opens external ContentProviders for URIs.
        val text = item?.text?.toString().orEmpty()
        if (text.isBlank()) {
            if (!silent) {
                val msg = if (item?.uri != null || hasImageMime) {
                    "剪贴板为图片或非文本内容，已略过"
                } else {
                    "剪贴板中没有文本内容"
                }
                hostRef?.showToast(msg)
            }
            return null
        }
        return text
    }

    private fun copyTextToClipboard(text: String) {
        clipboardManager?.setPrimaryClip(ClipData.newPlainText("FloatingLauncher", text))
    }

    private fun formatRelativeTime(timestampMs: Long): String {
        val diff = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
        val minutes = diff / 60_000L
        if (minutes < 1L) return "刚刚"
        if (minutes < 60L) return "${minutes}分钟前"
        val hours = minutes / 60L
        if (hours < 24L) return "${hours}小时前"
        val days = hours / 24L
        return "${days}天前"
    }

    companion object {
        const val MODULE_ID = "snippets"
    }
}
