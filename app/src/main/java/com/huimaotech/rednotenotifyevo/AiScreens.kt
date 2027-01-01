/* SPDX-License-Identifier: GPL-3.0-only
 * Copyright (C) 2025-2026 OpenMinis contributors
 * Copyright (C) 2026 RedNote Notify Evo contributors
 */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.huimaotech.rednotenotifyevo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate

data class AiScreenActions(
    val setRange: (AiRange) -> Unit,
    val setCustomDateRange: (LocalDate, LocalDate) -> Unit = { _, _ -> },
    val selectProviderAndModel: (String, String?) -> Unit,
    val toggleConversation: (String) -> Unit,
    val selectAllConversations: () -> Unit,
    val selectOnlyConversations: (Set<String>) -> Unit = {},
    val clearConversationSelection: () -> Unit,
    val preview: () -> Unit,
    val sendQuestion: (String) -> Unit,
    val stop: () -> Unit,
    val retryLast: () -> Unit,
    val newChat: () -> Unit,
    val enableHistory: () -> Unit,
    val openProviders: () -> Unit,
)

@Composable
fun AiSummaryScreen(
    state: AiUiState,
    actions: AiScreenActions,
    focusSignal: Int = 0,
) {
    val context = LocalContext.current
    var input by rememberSaveable { mutableStateOf("") }
    var showScopeSheet by rememberSaveable { mutableStateOf(false) }
    var showModelSheet by rememberSaveable { mutableStateOf(false) }
    var showRawPreview by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(focusSignal) {
        if (focusSignal > 0) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    LaunchedEffect(state.chatTurns.size, state.streamingText.length, state.sending) {
        val totalItems = state.chatTurns.size + if (state.sending) 1 else 0
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    fun submitCurrent() {
        val text = input.trim()
        if (text.isEmpty() || state.sending) return
        if (!state.config.configured) {
            Toast.makeText(context, "请先配置 AI Provider 与模型", Toast.LENGTH_SHORT).show()
            showModelSheet = true
            return
        }
        input = ""
        actions.sendQuestion(text)
    }

    if (showRawPreview) {
        AlertDialog(
            onDismissRequest = { showRawPreview = false },
            title = {
                Text(
                    if (state.prepared.messages.isNotEmpty()) {
                        "范围原文（${state.prepared.conversationCount} 会话 · ${state.prepared.messages.size} 条）"
                    } else "范围原文"
                )
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (state.loading) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("正在解密预览…", style = MaterialTheme.typography.bodyMedium)
                        }
                    } else if (state.prepared.prompt.isBlank()) {
                        Text(
                            text = if (!state.historyEnabled) "本地记录尚未开启。" else "所选范围内暂无可发送消息。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        SelectionContainer {
                            Text(state.prepared.prompt, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRawPreview = false }) { Text("关闭") }
            },
        )
    }

    if (showScopeSheet) {
        val scopeSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showScopeSheet = false },
            sheetState = scopeSheetState,
        ) {
            ScopeSheetContent(
                state = state,
                onRange = actions.setRange,
                onCustomDateRange = actions.setCustomDateRange,
                onToggle = actions.toggleConversation,
                onSelectAll = actions.selectAllConversations,
                onSelectOnly = actions.selectOnlyConversations,
                onClear = actions.clearConversationSelection,
                onPreview = {
                    showScopeSheet = false
                    actions.preview()
                    showRawPreview = true
                },
                onClose = { showScopeSheet = false },
            )
        }
    }

    if (showModelSheet) {
        ModalBottomSheet(onDismissRequest = { showModelSheet = false }) {
            ModelSheetContent(
                state = state,
                onSelect = { providerId, modelEntryId ->
                    actions.selectProviderAndModel(providerId, modelEntryId)
                    showModelSheet = false
                },
                onManageProviders = {
                    showModelSheet = false
                    actions.openProviders()
                },
            )
        }
    }

    // Use WindowInsets.statusBars (NOT safeDrawing) so IME padding is applied strictly ONCE below,
    // preventing double-IME squashing when the soft keyboard opens.
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                title = {
                    Text(
                        text = "AI 助手",
                        fontWeight = FontWeight.Bold,
                    )
                },
                actions = {
                    Surface(
                        onClick = {
                            actions.preview()
                            showRawPreview = true
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.padding(end = if (state.chatTurns.isNotEmpty() || state.sending) 6.dp else 12.dp),
                    ) {
                        Text(
                            text = "原文",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                    if (state.chatTurns.isNotEmpty() || state.sending) {
                        FilledTonalIconButton(
                            onClick = actions.newChat,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                            modifier = Modifier.padding(end = 8.dp),
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "新对话", modifier = Modifier.size(20.dp))
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
        ) {
            // Expressive tonal selector pills (explicit min height so they never clip)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val scopeLabel = when {
                    !state.historyEnabled -> "本地记录未开启"
                    state.selectedConversationCount == 0 -> "${state.rangeLabel} · 未选会话"
                    else -> "${state.rangeLabel} · ${state.selectedConversationCount} 会话 (${state.selectedMessageCount} 条)"
                }
                ExpressiveSelectorPill(
                    label = scopeLabel,
                    leadingIcon = Icons.Default.Tune,
                    containerColor = if (state.historyEnabled) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    contentColor = if (state.historyEnabled) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    },
                    onClick = { showScopeSheet = true },
                )

                val modelLabel = if (state.config.configured) {
                    "${state.config.providerName} · ${state.config.model}"
                } else {
                    "配置 AI 模型"
                }
                ExpressiveSelectorPill(
                    label = modelLabel,
                    leadingIcon = Icons.Default.AutoAwesome,
                    containerColor = if (state.config.configured) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    contentColor = if (state.config.configured) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    },
                    onClick = { showModelSheet = true },
                )
            }

            if (state.chatTurns.isEmpty() && !state.sending) {
                EmptyChatStage(
                    modifier = Modifier.weight(1f),
                    state = state,
                    onQuickPrompt = { prompt ->
                        if (!state.config.configured) {
                            Toast.makeText(context, "请先配置 AI Provider 与模型", Toast.LENGTH_SHORT).show()
                            showModelSheet = true
                        } else {
                            actions.sendQuestion(prompt)
                        }
                    },
                    onEnableHistory = actions.enableHistory,
                    onOpenProviders = actions.openProviders,
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(state.chatTurns, key = { it.id }) { turn ->
                        ChatTurnBubble(
                            turn = turn,
                            modelName = state.config.model,
                            onCopy = {
                                context.getSystemService(ClipboardManager::class.java)
                                    ?.setPrimaryClip(ClipData.newPlainText("AI 回复", turn.text))
                                Toast.makeText(context, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
                            },
                            onShare = { shareSummary(context, turn.text) },
                            onRetry = actions.retryLast,
                        )
                    }
                    if (state.sending) {
                        item(key = "streaming") {
                            StreamingAssistantBubble(
                                text = state.streamingText,
                                modelName = state.config.model,
                            )
                        }
                    }
                }
            }

            // Floating M3 Expressive pill input bar
            FloatingChatInputBar(
                value = input,
                onValueChange = { input = it },
                placeholder = if (state.chatTurns.isEmpty()) "问问${state.range.label}的 小红书 消息…" else "继续追问…",
                sending = state.sending,
                canSend = input.isNotBlank(),
                focusRequester = focusRequester,
                onSend = ::submitCurrent,
                onStop = actions.stop,
            )
        }
    }
}

@Composable
private fun ExpressiveSelectorPill(
    label: String,
    leadingIcon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier.heightIn(min = 42.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = contentColor.copy(alpha = 0.85f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
internal fun ExpressiveFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: ImageVector? = null,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = bg,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.heightIn(min = 40.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val icon = when {
                selected -> Icons.Default.Check
                leadingIcon != null -> leadingIcon
                else -> null
            }
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = fg,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun EmptyChatStage(
    modifier: Modifier,
    state: AiUiState,
    onQuickPrompt: (String) -> Unit,
    onEnableHistory: () -> Unit,
    onOpenProviders: () -> Unit,
) {
    val promptIcons = listOf(
        Icons.Default.Person,
        Icons.Default.AutoAwesome,
        Icons.Default.CheckCircle,
        Icons.Default.Notifications,
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "想了解哪些 小红书 消息？",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (state.config.configured) {
                        "按所选范围直发至 ${state.config.providerName} · 对话仅存内存"
                    } else {
                        "自备 OpenAI-compatible 模型 · 对话不落盘"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (!state.config.configured) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("尚未配置 AI Provider", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "支持 OpenAI、DeepSeek、OpenRouter 或任意 OpenAI-compatible 接口。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onOpenProviders, shape = CircleShape) {
                        Text("前往配置模型")
                    }
                }
            }
        } else if (!state.historyEnabled) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("本地加密记录未开启", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "开启后应用会本地加密保存新捕获的 小红书 通知，AI 才能基于你的消息回答问题。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(onClick = onEnableHistory, shape = CircleShape) {
                        Text("立即开启本地记录")
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "快捷提问",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            AiChatPromptPolicy.QUICK_PROMPTS.forEachIndexed { index, prompt ->
                Surface(
                    onClick = { onQuickPrompt(prompt) },
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = promptIcons[index % promptIcons.size],
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatTurnBubble(
    turn: AiChatTurn,
    modelName: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onRetry: () -> Unit,
) {
    if (turn.role == AiChatRole.USER) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp, 24.dp, 6.dp, 24.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.widthIn(max = 310.dp),
            ) {
                SelectionContainer {
                    Text(
                        text = turn.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp, 24.dp, 24.dp, 6.dp),
                color = if (turn.isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!turn.isError && modelName.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = modelName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (turn.isError) {
                        Text(
                            text = turn.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    } else {
                        SelectionContainer {
                            MarkdownText(
                                markdown = turn.text,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 4.dp),
            ) {
                if (turn.isError) {
                    FilledTonalButton(onClick = onRetry, shape = CircleShape) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("重试")
                    }
                } else {
                    Surface(
                        onClick = onCopy,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("复制", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Surface(
                        onClick = onShare,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("分享", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingAssistantBubble(text: String, modelName: String) {
    Surface(
        shape = RoundedCornerShape(24.dp, 24.dp, 24.dp, 6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (modelName.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = modelName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (text.isBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.5.dp)
                    Text(
                        text = "正在阅读消息并整理回答…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                MarkdownText(
                    markdown = "$text▍",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun FloatingChatInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    sending: Boolean,
    canSend: Boolean,
    focusRequester: FocusRequester,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                )
            }
            if (sending) {
                FilledIconButton(
                    onClick = onStop,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(Icons.Default.Stop, contentDescription = "停止生成", modifier = Modifier.size(20.dp))
                }
            } else {
                FilledIconButton(
                    onClick = onSend,
                    enabled = canSend,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "发送", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun ScopeSheetContent(
    state: AiUiState,
    onRange: (AiRange) -> Unit,
    onCustomDateRange: (LocalDate, LocalDate) -> Unit,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onSelectOnly: (Set<String>) -> Unit,
    onClear: () -> Unit,
    onPreview: () -> Unit,
    onClose: () -> Unit,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    val filteredConversations = remember(state.conversations, searchQuery) {
        AiConversationFilterPolicy.filter(state.conversations, searchQuery)
    }

    if (showDatePicker) {
        AiDateRangePickerDialog(
            initialRange = state.customDateRange,
            onDismiss = { showDatePicker = false },
            onConfirm = { start, end ->
                showDatePicker = false
                onCustomDateRange(start, end)
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("消息范围", style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "关闭") }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(AiRange.TODAY, AiRange.DAYS_3, AiRange.DAYS_7).forEach { range ->
                ExpressiveFilterPill(
                    label = range.label,
                    selected = state.range == range,
                    onClick = { onRange(range) },
                )
            }
            val customLabel = if (state.range == AiRange.CUSTOM && state.customDateRange != null) {
                state.rangeLabel
            } else {
                AiRange.CUSTOM.label
            }
            ExpressiveFilterPill(
                label = customLabel,
                selected = state.range == AiRange.CUSTOM,
                leadingIcon = Icons.Default.DateRange,
                onClick = { showDatePicker = true },
            )
        }
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("搜索会话名称") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "清除搜索")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val statusText = if (searchQuery.isBlank()) {
                "已选 ${state.selectedConversationCount} / ${state.conversations.size} 个会话"
            } else {
                "匹配 ${filteredConversations.size} 个 · 已选 ${state.selectedConversationCount} 个"
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (searchQuery.isBlank()) {
                    TextButton(
                        onClick = onSelectAll,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) { Text("全选") }
                } else {
                    TextButton(
                        onClick = {
                            onSelectOnly(filteredConversations.mapTo(linkedSetOf()) { it.stableId })
                        },
                        enabled = filteredConversations.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) { Text("仅选匹配") }
                }
                TextButton(
                    onClick = onClear,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) { Text("清空") }
                TextButton(
                    onClick = onPreview,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) { Text("预览原文") }
            }
        }
        HorizontalDivider()
        if (state.conversations.isEmpty()) {
            Text(
                text = if (!state.historyEnabled) "本地记录未开启。" else "所选时间范围内暂无已捕获会话。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        } else if (filteredConversations.isEmpty()) {
            Text(
                text = "未找到包含「${searchQuery.trim()}」的会话。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 340.dp),
            ) {
                items(filteredConversations, key = { it.stableId }) { conv ->
                    val checked = conv.stableId in state.selectedIds
                    ListItem(
                        headlineContent = { Text(conv.title) },
                        supportingContent = { Text("${conv.messageCount} 条消息") },
                        leadingContent = { Checkbox(checked = checked, onCheckedChange = null) },
                        modifier = Modifier.clickable { onToggle(conv.stableId) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun AiDateRangePickerDialog(
    initialRange: AiCustomDateRange?,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate, LocalDate) -> Unit,
) {
    val today = remember { LocalDate.now() }
    val todayUtcMillis = remember(today) { AiRangePolicy.localDateToUtcPickerMillis(today) }
    val pickerState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialRange?.startDate?.let(AiRangePolicy::localDateToUtcPickerMillis),
        initialSelectedEndDateMillis = initialRange?.endDate?.let(AiRangePolicy::localDateToUtcPickerMillis),
        yearRange = (today.year - 5)..today.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= todayUtcMillis
            override fun isSelectableYear(year: Int): Boolean = year <= today.year
        },
    )
    val startMillis = pickerState.selectedStartDateMillis
    val endMillis = pickerState.selectedEndDateMillis ?: startMillis
    val headlineText = remember(startMillis, endMillis) {
        if (startMillis == null) {
            "点击选择开始与结束日期（可单选一天）"
        } else {
            val s = AiRangePolicy.utcPickerMillisToLocalDate(startMillis)
            val e = AiRangePolicy.utcPickerMillisToLocalDate(endMillis ?: startMillis)
            val normalized = AiCustomDateRange(s, e).normalized()
            if (normalized.startDate == normalized.endDate) {
                "${normalized.startDate.year}年${normalized.startDate.monthValue}月${normalized.startDate.dayOfMonth}日"
            } else {
                "${normalized.startDate.year}/${normalized.startDate.monthValue}/${normalized.startDate.dayOfMonth} - " +
                    "${normalized.endDate.year}/${normalized.endDate.monthValue}/${normalized.endDate.dayOfMonth}"
            }
        }
    }

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = startMillis != null,
                onClick = {
                    if (startMillis != null) {
                        val s = AiRangePolicy.utcPickerMillisToLocalDate(startMillis)
                        val e = AiRangePolicy.utcPickerMillisToLocalDate(endMillis ?: startMillis)
                        onConfirm(s, e)
                    }
                },
            ) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    ) {
        DateRangePicker(
            state = pickerState,
            modifier = Modifier
                .fillMaxWidth()
                .height(480.dp),
            title = {
                Text(
                    text = "选择日期范围",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 24.dp, top = 16.dp),
                )
            },
            headline = {
                Text(
                    text = headlineText,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            },
            showModeToggle = true,
        )
    }
}

@Composable
private fun ModelSheetContent(
    state: AiUiState,
    onSelect: (String, String?) -> Unit,
    onManageProviders: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("选择 AI 模型", style = MaterialTheme.typography.titleLarge)
        val enabledProviders = state.providers.filter { it.enabled }
        if (enabledProviders.isEmpty()) {
            Text(
                "还没有可用的 AI Provider，点击下方按钮添加。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
            ) {
                enabledProviders.forEach { provider ->
                    item(key = "hdr-${provider.id}") {
                        val keyBadge = when {
                            !provider.requiresApiKey -> "（免费 · 免 Key）"
                            !provider.hasApiKey -> "（未配 Key）"
                            else -> ""
                        }
                        Text(
                            text = "${provider.displayName} · ${provider.endpointHost.orEmpty()}$keyBadge",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                        )
                    }
                    val models = provider.models.filter { it.enabled }
                    if (models.isEmpty()) {
                        item(key = "default-${provider.id}") {
                            val selected = state.config.providerId == provider.id
                            ListItem(
                                headlineContent = { Text(provider.modelId.ifBlank { "默认模型" }) },
                                trailingContent = { if (selected) Icon(Icons.Default.Check, contentDescription = "当前选中") },
                                modifier = Modifier.clickable { onSelect(provider.id, null) },
                            )
                        }
                    } else {
                        items(models, key = { it.id }) { model ->
                            val selected = state.config.providerId == provider.id &&
                                (state.config.modelEntryId == model.id || state.config.model == model.modelId)
                            ListItem(
                                headlineContent = { Text(model.alias?.takeIf { it.isNotBlank() } ?: model.modelId) },
                                supportingContent = model.alias?.takeIf { it.isNotBlank() }?.let { { Text(model.modelId) } },
                                trailingContent = { if (selected) Icon(Icons.Default.Check, contentDescription = "当前选中") },
                                modifier = Modifier.clickable { onSelect(provider.id, model.id) },
                            )
                        }
                    }
                }
            }
        }
        OutlinedButton(
            onClick = onManageProviders,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text("管理 Provider 与 API Key")
        }
    }
}

/** Lightweight zero-dependency Markdown renderer for AI replies (headings, bold, inline code, lists, quotes). */
@Composable
internal fun MarkdownText(markdown: String, modifier: Modifier = Modifier) {
    val lines = remember(markdown) { markdown.replace("\r\n", "\n").split('\n') }
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val quoteColor = MaterialTheme.colorScheme.onSurfaceVariant
    val primary = MaterialTheme.colorScheme.primary
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        lines.forEach { rawLine ->
            val trimmed = rawLine.trim()
            when {
                trimmed.isEmpty() -> Spacer(Modifier.height(2.dp))
                trimmed.startsWith("### ") -> Text(
                    text = parseInlineMarkdown(trimmed.removePrefix("### "), codeBg),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                trimmed.startsWith("## ") -> Text(
                    text = parseInlineMarkdown(trimmed.removePrefix("## "), codeBg),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                trimmed.startsWith("# ") -> Text(
                    text = parseInlineMarkdown(trimmed.removePrefix("# "), codeBg),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("•", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = primary)
                    Text(
                        text = parseInlineMarkdown(trimmed.drop(2), codeBg),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                }
                trimmed.startsWith("> ") -> Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(20.dp)
                            .clip(CircleShape)
                            .background(primary.copy(alpha = 0.5f)),
                    )
                    Text(
                        text = parseInlineMarkdown(trimmed.removePrefix("> "), codeBg),
                        style = MaterialTheme.typography.bodyMedium,
                        color = quoteColor,
                        modifier = Modifier.weight(1f),
                    )
                }
                else -> Text(
                    text = parseInlineMarkdown(rawLine, codeBg),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

private fun parseInlineMarkdown(
    text: String,
    codeBackground: Color,
): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(text.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    append("**")
                    i += 2
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground))
                    append(" ${text.substring(i + 1, end)} ")
                    pop()
                    i = end + 1
                } else {
                    append('`')
                    i++
                }
            }
            else -> {
                append(text[i])
                i++
            }
        }
    }
}

private fun shareSummary(context: Context, summary: String) {
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, summary)
    context.startActivity(Intent.createChooser(intent, "分享 AI 回复"))
}
