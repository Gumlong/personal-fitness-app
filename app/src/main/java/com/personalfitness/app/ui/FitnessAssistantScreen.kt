package com.personalfitness.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalfitness.app.assistant.AssistantMessage
import com.personalfitness.app.assistant.AssistantModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FitnessAssistantScreen(
    messages: List<AssistantMessage>,
    draft: String,
    onDraftChange: (String) -> Unit,
    configured: Boolean,
    busy: Boolean,
    error: String?,
    onOpenSettings: () -> Unit,
    onReviewTraining: () -> Unit,
    onComparePhotos: () -> Unit,
    onAttachPhoto: () -> Unit,
    onSend: () -> Unit,
    attachmentLabels: List<String> = emptyList(),
    onRemoveAttachments: () -> Unit = {},
    busyLabel: String = "豆包正在回复…",
    activeModel: String = "",
) {
    val colors = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val canSend = configured && !busy && (draft.isNotBlank() || attachmentLabels.isNotEmpty())

    LaunchedEffect(messages.size, busy, configured) {
        val setupCardCount = if (!configured || messages.isEmpty()) 1 else 0
        val itemCount = setupCardCount + messages.size + if (busy) 1 else 0
        if (itemCount > 1) listState.scrollToItem(itemCount - 1)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            )
            .imePadding(),
    ) {
        val compactHeight = maxHeight < 310.dp
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = if (compactHeight) 0.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "AI 助手",
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (!compactHeight) {
                        Text(
                            when {
                                !configured -> "尚未配置模型"
                                activeModel.isNotBlank() -> "当前模型 · $activeModel"
                                else -> "豆包 · 火山方舟"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                TextButton(
                    onClick = {
                        focus.clearFocus()
                        keyboard?.hide()
                        onOpenSettings()
                    },
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("assistant-settings"),
                ) {
                    Text("模型设置")
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("assistant-thread"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!configured || messages.isEmpty()) {
                    item(key = "welcome") {
                        AssistantWelcomeCard(configured, onOpenSettings)
                    }
                }
                items(messages) { message -> AssistantBubble(message) }
                if (busy) {
                    item(key = "loading") {
                        Row(
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                busyLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Surface(
                color = colors.surface,
                tonalElevation = 1.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (error != null && !busy) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = colors.errorContainer,
                            contentColor = colors.onErrorContainer,
                        ) {
                            Text(
                                error,
                                modifier = Modifier
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .semantics { liveRegion = LiveRegionMode.Polite }
                                    .testTag("assistant-error"),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    FlowRow(
                        modifier = if (compactHeight) {
                            Modifier.horizontalScroll(rememberScrollState())
                        } else {
                            Modifier
                        },
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AssistantShortcut("复盘最近训练", configured && !busy, onReviewTraining)
                        AssistantShortcut("对比体态照", configured && !busy, onComparePhotos)
                        AssistantShortcut("添加照片", configured && !busy, onAttachPhoto)
                    }
                    if (attachmentLabels.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = attachmentLabels.joinToString(" · "),
                                modifier = Modifier.weight(1f).testTag("assistant-attachments"),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = onRemoveAttachments,
                                enabled = !busy,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("清除附件")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = onDraftChange,
                            enabled = configured,
                            readOnly = busy,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { contentDescription = "输入消息" }
                                .testTag("assistant-draft"),
                            placeholder = {
                                Text(
                                    when {
                                        !configured -> "连接模型后发送消息"
                                        attachmentLabels.isNotEmpty() -> "可补充说明"
                                        else -> "问饮食或训练"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            maxLines = if (compactHeight) 2 else 4,
                            shape = RoundedCornerShape(18.dp),
                        )
                        val sendDescription = when {
                            attachmentLabels.isNotEmpty() -> "预览发送"
                            error != null -> "重试发送"
                            else -> "发送"
                        }
                        FilledIconButton(
                            onClick = {
                                focus.clearFocus()
                                keyboard?.hide()
                                onSend()
                            },
                            enabled = canSend,
                            modifier = Modifier
                                .size(48.dp)
                                .semantics { contentDescription = sendDescription }
                                .testTag("assistant-send"),
                        ) {
                            AssistantSendIcon()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistantWelcomeCard(configured: Boolean, onOpenSettings: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (configured) "你好，我是豆包" else "连接豆包视觉模型",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                if (configured) {
                    "可以问我饮食或训练，也可以添加餐食或动作照片。"
                } else {
                    "在模型设置里填写火山方舟 API Key，再从列表选择模型，或手动填写模型 ID。"
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!configured) {
                FilledTonalButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("配置模型")
                }
            }
        }
    }
}

@Composable
private fun AssistantBubble(message: AssistantMessage) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (message.fromUser) 28.dp else 0.dp,
                end = if (message.fromUser) 0.dp else 28.dp,
            ),
        horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (message.fromUser) 18.dp else 6.dp,
                bottomEnd = if (message.fromUser) 6.dp else 18.dp,
            ),
            color = if (message.fromUser) colors.primaryContainer else colors.surface,
            contentColor = if (message.fromUser) colors.onPrimaryContainer else colors.onSurface,
            border = if (message.fromUser) null else BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    if (message.fromUser) "你" else "豆包",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                SelectionContainer {
                    Text(message.text, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun AssistantShortcut(label: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(label)
    }
}

@Composable
private fun AssistantSendIcon() {
    val color = LocalContentColor.current
    Canvas(Modifier.size(20.dp)) {
        val tip = Offset(center.x, size.height * 0.22f)
        val strokeWidth = 2.dp.toPx()
        drawLine(color, Offset(center.x, size.height * 0.8f), tip, strokeWidth, StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.24f, size.height * 0.48f), tip, strokeWidth, StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.76f, size.height * 0.48f), tip, strokeWidth, StrokeCap.Round)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AssistantSettingsDialog(
    initialModel: String,
    hasStoredKey: Boolean,
    busy: Boolean,
    status: String?,
    onTest: (model: String, key: String) -> Unit,
    onSave: (model: String, key: String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    onInputChanged: () -> Unit = {},
    models: List<AssistantModel> = emptyList(),
    onFetchModels: (key: String) -> Unit = {},
    onKeyChanged: () -> Unit = onInputChanged,
) {
    var model by rememberSaveable(initialModel) { mutableStateOf(initialModel) }
    var key by remember { mutableStateOf("") }
    var showModelPicker by remember { mutableStateOf(false) }
    val canSave = !busy && (hasStoredKey || key.isNotBlank())
    val canTest = canSave && model.isNotBlank()
    val colors = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        modifier = Modifier.testTag("assistant-settings-dialog"),
        title = {
            Text("模型设置", modifier = Modifier.semantics { heading() })
        },
        text = {
            val focus = LocalFocusManager.current
            val keyboard = LocalSoftwareKeyboardController.current
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "粘贴在火山方舟控制台创建的 API Key。你可以先保存密钥，再选择模型。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = key,
                    onValueChange = {
                        key = it
                        onKeyChanged()
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("assistant-api-key"),
                    label = { Text("火山方舟 API Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    supportingText = if (hasStoredKey) {
                        { Text("已保存密钥。留空沿用，填写新密钥可替换。") }
                    } else {
                        null
                    },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            focus.clearFocus()
                            keyboard?.hide()
                            onFetchModels(key.trim())
                        },
                        enabled = canSave,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("assistant-fetch-models"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text("获取模型列表")
                    }
                    if (models.isNotEmpty()) {
                        FilledTonalButton(
                            onClick = {
                                focus.clearFocus()
                                keyboard?.hide()
                                showModelPicker = true
                            },
                            enabled = !busy,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("assistant-open-model-picker"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text("选择模型（${models.size}）")
                        }
                    }
                }
                OutlinedTextField(
                    value = model,
                    onValueChange = {
                        model = it
                        onInputChanged()
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("assistant-model-id"),
                    label = { Text("模型 ID 或推理接入点 ID") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                    ),
                )
                Text(
                    "测试连接会向火山方舟发送内置文字和图片，检查密钥以及模型的图文权限。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            focus.clearFocus()
                            keyboard?.hide()
                            onTest(model.trim(), key.trim())
                        },
                        enabled = canTest,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("测试连接")
                    }
                    if (hasStoredKey || initialModel.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                focus.clearFocus()
                                keyboard?.hide()
                                onClear()
                                key = ""
                            },
                            enabled = !busy,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("清除设置", color = if (busy) colors.onSurfaceVariant else colors.error)
                        }
                    }
                }
                if (status != null || busy) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .testTag("assistant-settings-status"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (busy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        }
                        Text(
                            if (busy) "正在处理…" else status.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = {
            val focus = LocalFocusManager.current
            val keyboard = LocalSoftwareKeyboardController.current
            Button(
                onClick = {
                    focus.clearFocus()
                    keyboard?.hide()
                    onSave(model.trim(), key.trim())
                },
                enabled = canSave,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            val focus = LocalFocusManager.current
            val keyboard = LocalSoftwareKeyboardController.current
            TextButton(
                onClick = {
                    focus.clearFocus()
                    keyboard?.hide()
                    onDismiss()
                },
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("取消")
            }
        },
    )

    if (showModelPicker && models.isNotEmpty() && !busy) {
        AssistantModelPicker(
            models = models,
            onSelect = { selected ->
                showModelPicker = false
                if (model != selected.id) {
                    model = selected.id
                    onInputChanged()
                }
            },
            onDismiss = { showModelPicker = false },
        )
    }
}

@Composable
private fun AssistantModelPicker(
    models: List<AssistantModel>,
    onSelect: (AssistantModel) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(models, query) {
        val search = query.trim()
        models.filter { model ->
            model.name.contains(search, ignoreCase = true) || model.id.contains(search, ignoreCase = true)
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(query) { listState.scrollToItem(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("assistant-model-picker"),
        title = { Text("选择模型", modifier = Modifier.semantics { heading() }) },
        text = {
            val focus = LocalFocusManager.current
            val keyboard = LocalSoftwareKeyboardController.current
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "列表显示可选的视觉聊天模型。请测试连接，确认此密钥有图文调用权限。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().testTag("assistant-model-search"),
                    label = { Text("搜索模型名称或 ID") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrectEnabled = false),
                )
                if (results.isEmpty()) {
                    Text("未找到匹配的模型。", style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyColumn(state = listState, modifier = Modifier.heightIn(max = 300.dp).fillMaxWidth()) {
                        items(results) { model ->
                            ListItem(
                                headlineContent = { Text(model.name.ifBlank { model.id }) },
                                supportingContent = if (model.name.isNotBlank() && model.name != model.id) {
                                    { Text(model.id) }
                                } else {
                                    null
                                },
                                modifier = Modifier
                                    .testTag("assistant-model-option-${model.id}")
                                    .clickable {
                                        focus.clearFocus()
                                        keyboard?.hide()
                                        onSelect(model)
                                    },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("返回") } },
    )
}
