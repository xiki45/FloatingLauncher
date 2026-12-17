package com.ouo.launcher.module.quickactions

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ouo.launcher.core.OverlayHostContext
import com.ouo.launcher.core.OverlayModule
import kotlinx.coroutines.delay

/**
 * Floating quick actions module in Jetpack Compose Material 3 (Material You)
 * for launching URL schemes, web URLs, and Intent URIs.
 */
class QuickActionsModule : OverlayModule {

    override val id: String = MODULE_ID
    override val title: String = "快捷方式"
    override val requiresFocus: Boolean = false

    private var hostRef: OverlayHostContext? = null
    private var store: QuickActionStore? = null

    private var actions by mutableStateOf<List<QuickAction>>(emptyList())
    private var isFormVisible by mutableStateOf(false)
    private var editingActionId by mutableStateOf<String?>(null)
    private var titleInput by mutableStateOf("")
    private var targetInput by mutableStateOf("")
    private var selectedType by mutableStateOf(QuickActionType.URL_SCHEME)
    private var expandedActionId by mutableStateOf<String?>(null)

    override fun onShow() {
        expandedActionId = null
        store?.let { reloadActions(it) }
        if (!isFormVisible) {
            hostRef?.setWindowFocusable(false)
        }
    }

    override fun onHide() {
        expandedActionId = null
        closeForm()
    }

    @Composable
    override fun Content(host: OverlayHostContext) {
        val context = LocalContext.current
        val currentStore = remember(host) { ensureStore(host.appContext) }
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        val nameFocusRequester = remember { FocusRequester() }

        hostRef = host

        LaunchedEffect(currentStore) {
            reloadActions(currentStore)
        }

        LaunchedEffect(isFormVisible, editingActionId) {
            if (isFormVisible) {
                delay(80)
                runCatching { nameFocusRequester.requestFocus() }
                keyboardController?.show()
            } else {
                keyboardController?.hide()
                focusManager.clearFocus(force = true)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            TopActionBar(
                onAddClick = { openFormForAdd() },
                onResetClick = { resetToDefaults(currentStore) }
            )

            Spacer(modifier = Modifier.height(8.dp))

            AnimatedVisibility(
                visible = isFormVisible,
                enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    InlineActionForm(
                        isEditing = editingActionId != null,
                        title = titleInput,
                        onTitleChange = { titleInput = it },
                        selectedType = selectedType,
                        onTypeSelect = { selectedType = it },
                        target = targetInput,
                        onTargetChange = { targetInput = it },
                        nameFocusRequester = nameFocusRequester,
                        onSave = { saveForm(currentStore) },
                        onCancel = { closeForm() }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 4.dp)
            ) {
                if (actions.isEmpty()) {
                    item(key = "empty_state") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "暂无快捷方式，点击“+ 新增”添加或点击“重置”恢复预设",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    items(items = actions, key = { it.id }) { action ->
                        QuickActionCard(
                            action = action,
                            isExpanded = expandedActionId == action.id,
                            onClick = { launchAction(context, action) },
                            onToggleExpand = {
                                expandedActionId = if (expandedActionId == action.id) null else action.id
                            },
                            onEdit = { openFormForEdit(action) },
                            onDelete = { deleteAction(currentStore, action) }
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun TopActionBar(
        onAddClick: () -> Unit,
        onResetClick: () -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "点击启动 · 长按编辑或删除",
                style = MaterialTheme.typography.labelMedium,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Button(
                onClick = onAddClick,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = "新增",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }

            FilledTonalButton(
                onClick = onResetClick,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colorScheme.surfaceContainerHigh,
                    contentColor = colorScheme.onSurfaceVariant
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = "重置",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun InlineActionForm(
        isEditing: Boolean,
        title: String,
        onTitleChange: (String) -> Unit,
        selectedType: QuickActionType,
        onTypeSelect: (QuickActionType) -> Unit,
        target: String,
        onTargetChange: (String) -> Unit,
        nameFocusRequester: FocusRequester,
        onSave: () -> Unit,
        onCancel: () -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        val fieldColors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colorScheme.surface,
            unfocusedContainerColor = colorScheme.surface,
            focusedBorderColor = colorScheme.primary,
            unfocusedBorderColor = colorScheme.outlineVariant
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (isEditing) "编辑快捷方式" else "新增快捷方式",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.primary
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = onTitleChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(nameFocusRequester),
                    label = { Text("名称", fontSize = 12.sp) },
                    placeholder = { Text("例如：微信扫一扫", fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = MaterialTheme.typography.bodySmall,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    colors = fieldColors
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "类型",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TYPE_OPTIONS.forEach { option ->
                            val selected = selectedType == option.type
                            FilterChip(
                                selected = selected,
                                onClick = { onTypeSelect(option.type) },
                                label = {
                                    Text(
                                        text = option.label,
                                        fontSize = 11.5.sp,
                                        maxLines = 1
                                    )
                                },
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
                                shape = RoundedCornerShape(10.dp)
                            )
                        }
                    }
                }

                val targetPlaceholder = when (selectedType) {
                    QuickActionType.URL_SCHEME -> "例如：alipays://platformapi/startapp?saId=10000007"
                    QuickActionType.WEB_URL -> "例如：https://github.com 或 github.com"
                    QuickActionType.INTENT_URI -> "例如：intent:#Intent;action=android.settings.SETTINGS;end"
                }

                OutlinedTextField(
                    value = target,
                    onValueChange = onTargetChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("目标地址", fontSize = 12.sp) },
                    placeholder = { Text(targetPlaceholder, fontSize = 11.5.sp) },
                    minLines = 1,
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = MaterialTheme.typography.bodySmall,
                    colors = fieldColors
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onSave,
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "保存",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    FilledTonalButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .weight(0.8f)
                            .height(36.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colorScheme.surfaceContainer,
                            contentColor = colorScheme.onSurfaceVariant
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "取消",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun QuickActionCard(
        action: QuickAction,
        isExpanded: Boolean,
        onClick: () -> Unit,
        onToggleExpand: () -> Unit,
        onEdit: () -> Unit,
        onDelete: () -> Unit
    ) {
        val colorScheme = MaterialTheme.colorScheme
        val haptic = LocalHapticFeedback.current
        val cardShape = RoundedCornerShape(16.dp)

        val borderColor by animateColorAsState(
            targetValue = if (isExpanded) {
                colorScheme.primary
            } else {
                colorScheme.outlineVariant.copy(alpha = 0.65f)
            },
            animationSpec = tween(160),
            label = "quick_action_card_border"
        )
        val containerColor by animateColorAsState(
            targetValue = if (isExpanded) {
                colorScheme.surfaceContainerHigh
            } else {
                colorScheme.surfaceContainer
            },
            animationSpec = tween(160),
            label = "quick_action_card_bg"
        )

        val (badgeLabel, badgeContainerColor, badgeContentColor) = when (action.type) {
            QuickActionType.URL_SCHEME -> Triple(
                "Scheme",
                colorScheme.primaryContainer,
                colorScheme.onPrimaryContainer
            )
            QuickActionType.WEB_URL -> Triple(
                "网页",
                colorScheme.secondaryContainer,
                colorScheme.onSecondaryContainer
            )
            QuickActionType.INTENT_URI -> Triple(
                "Intent",
                colorScheme.tertiaryContainer,
                colorScheme.onTertiaryContainer
            )
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleExpand()
                    }
                ),
            shape = cardShape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = badgeContainerColor,
                        contentColor = badgeContentColor
                    ) {
                        Text(
                            text = badgeLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }

                    Text(
                        text = action.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "启动",
                        tint = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(16.dp)
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = action.target,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                AnimatedVisibility(
                    visible = isExpanded,
                    enter = expandVertically(tween(180)) + fadeIn(tween(160)),
                    exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onEdit,
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colorScheme.secondaryContainer,
                                contentColor = colorScheme.onSecondaryContainer
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "编辑",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        FilledTonalButton(
                            onClick = onDelete,
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colorScheme.errorContainer,
                                contentColor = colorScheme.onErrorContainer
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "删除",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }

    private fun ensureStore(context: Context): QuickActionStore {
        return store ?: QuickActionStore(context.applicationContext).also { store = it }
    }

    private fun reloadActions(currentStore: QuickActionStore) {
        actions = currentStore.loadAll()
    }

    private fun openFormForAdd() {
        editingActionId = null
        expandedActionId = null
        titleInput = ""
        targetInput = ""
        selectedType = QuickActionType.URL_SCHEME
        isFormVisible = true
        hostRef?.setWindowFocusable(true)
    }

    private fun openFormForEdit(action: QuickAction) {
        editingActionId = action.id
        expandedActionId = null
        titleInput = action.title
        targetInput = action.target
        selectedType = action.type
        isFormVisible = true
        hostRef?.setWindowFocusable(true)
    }

    private fun closeForm() {
        editingActionId = null
        isFormVisible = false
        hostRef?.setWindowFocusable(false)
    }

    private fun saveForm(currentStore: QuickActionStore) {
        val cleanTitle = titleInput.trim()
        val cleanTarget = targetInput.trim()
        if (cleanTitle.isEmpty()) {
            hostRef?.showToast("请输入快捷方式名称")
            return
        }
        if (cleanTarget.isEmpty()) {
            hostRef?.showToast("请输入目标地址")
            return
        }

        val editId = editingActionId
        if (editId == null) {
            currentStore.add(cleanTitle, cleanTarget, selectedType)
            hostRef?.showToast("已添加：$cleanTitle")
        } else {
            val updated = QuickAction(
                id = editId,
                title = cleanTitle,
                target = cleanTarget,
                type = selectedType
            )
            if (!currentStore.update(updated)) {
                currentStore.add(cleanTitle, cleanTarget, selectedType)
            }
            hostRef?.showToast("已更新：$cleanTitle")
        }

        closeForm()
        reloadActions(currentStore)
    }

    private fun deleteAction(currentStore: QuickActionStore, action: QuickAction) {
        if (currentStore.delete(action.id)) {
            if (editingActionId == action.id) {
                closeForm()
            }
            expandedActionId = null
            reloadActions(currentStore)
            hostRef?.showToast("已删除：${action.title}")
        }
    }

    private fun resetToDefaults(currentStore: QuickActionStore) {
        expandedActionId = null
        if (isFormVisible) {
            closeForm()
        }
        actions = currentStore.resetDefaults()
        hostRef?.showToast("已恢复默认快捷方式")
    }

    private fun launchAction(context: Context, action: QuickAction) {
        val result = runCatching {
            val intent = when (action.type) {
                QuickActionType.INTENT_URI -> {
                    Intent.parseUri(action.target, Intent.URI_INTENT_SCHEME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }

                QuickActionType.URL_SCHEME -> {
                    Intent(Intent.ACTION_VIEW, Uri.parse(action.target.trim()))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }

                QuickActionType.WEB_URL -> {
                    val url = normalizeWebUrl(action.target)
                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            (hostRef?.appContext ?: context).startActivity(intent)
        }
        if (result.isSuccess) {
            hostRef?.dismissPanel()
        } else {
            hostRef?.showToast("无法打开：${action.title}")
        }
    }

    private fun normalizeWebUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (SCHEME_REGEX.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
    }

    private data class TypeOption(
        val type: QuickActionType,
        val label: String
    )

    companion object {
        const val MODULE_ID = "quick_actions"

        private val SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

        private val TYPE_OPTIONS = listOf(
            TypeOption(QuickActionType.URL_SCHEME, "URL Scheme"),
            TypeOption(QuickActionType.WEB_URL, "网页链接"),
            TypeOption(QuickActionType.INTENT_URI, "Intent URI")
        )
    }
}
