@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.huimaotech.rednotenotifyevo

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.text.DateFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date
import kotlin.math.abs

object HomeGreetingPolicy {
    fun dateHeader(nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val dt = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val weekday = when (dt.dayOfWeek) {
            DayOfWeek.MONDAY -> "星期一"
            DayOfWeek.TUESDAY -> "星期二"
            DayOfWeek.WEDNESDAY -> "星期三"
            DayOfWeek.THURSDAY -> "星期四"
            DayOfWeek.FRIDAY -> "星期五"
            DayOfWeek.SATURDAY -> "星期六"
            DayOfWeek.SUNDAY -> "星期日"
        }
        return "${dt.year}年${dt.monthValue}月${dt.dayOfMonth}日$weekday"
    }

    fun greeting(nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val hour = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zone).hour
        return when (hour) {
            in 0..5 -> "夜深了"
            in 6..10 -> "早上好"
            in 11..13 -> "中午好"
            in 14..17 -> "下午好"
            else -> "晚上好"
        }
    }
}

@Composable
fun HomeScreen(
    state: HistoryUiState,
    onToggleRecording: (Boolean) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenConversation: (String) -> Unit,
    onOpenAi: () -> Unit,
    onAskPrompt: (String) -> Unit = { onOpenAi() },
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    var listenerGranted by remember { mutableStateOf(isListenerGranted(context)) }
    var listenerConnected by remember { mutableStateOf(RedNoteListenerService.isListenerConnected()) }
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        listenerGranted = isListenerGranted(context)
        listenerConnected = RedNoteListenerService.isListenerConnected()
        nowMillis = System.currentTimeMillis()
    }

    val dateHeader = remember(nowMillis) { HomeGreetingPolicy.dateHeader(nowMillis) }
    val greeting = remember(nowMillis) { HomeGreetingPolicy.greeting(nowMillis) }
    val todayMessages = remember(state.todayConversations) { state.todayConversations.sumOf { it.messageCount } }
    val todayCount = state.todayConversations.size
    val recentToday = remember(state.todayConversations) { state.todayConversations.take(3) }
    val timeFormat = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = 18.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // Editorial Material 3 Expressive header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = dateHeader,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalIconButton(
                            onClick = onOpenHistory,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        ) {
                            Icon(Icons.Default.ChatBubble, contentDescription = "消息记录", modifier = Modifier.size(20.dp))
                        }
                        FilledTonalIconButton(
                            onClick = onOpenSettings,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "设置", modifier = Modifier.size(20.dp))
                        }
                    }
                }

                // Expressive hero briefing card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(32.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shadowElevation = 2.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        // Top status badges row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val badgeBg = when {
                                !listenerGranted -> MaterialTheme.colorScheme.errorContainer
                                listenerConnected -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                            val badgeFg = when {
                                !listenerGranted -> MaterialTheme.colorScheme.onErrorContainer
                                listenerConnected -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            val dotColor = when {
                                !listenerGranted -> MaterialTheme.colorScheme.error
                                listenerConnected -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.outline
                            }
                            val statusText = when {
                                !listenerGranted -> "未授予通知权限"
                                listenerConnected -> "监听运行中"
                                else -> "监听待连接"
                            }
                            Surface(shape = CircleShape, color = badgeBg) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(dotColor),
                                    )
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = badgeFg,
                                    )
                                }
                            }
                            if (state.stats.count > 0) {
                                Surface(
                                    onClick = onOpenHistory,
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                ) {
                                    Text(
                                        text = "累计 ${state.stats.count} 条",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }

                        // Primary expressive metric
                        val headline = when {
                            !listenerGranted -> "需要通知使用权"
                            !state.settings.enabled -> "本地记录已关闭"
                            todayMessages == 0 -> "今日暂无新消息"
                            else -> "今日 $todayMessages 条消息"
                        }
                        val subline = when {
                            !listenerGranted -> "授权后才能进化 小红书 通知并同步捕获消息"
                            !state.settings.enabled -> "开启本机加密记录后，即可用 AI 随时问答"
                            todayMessages == 0 -> "收到 小红书 通知后会自动整理到这里"
                            else -> "来自 $todayCount 个活跃会话 · 仅存本机并加密"
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = headline,
                                style = MaterialTheme.typography.headlineLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = subline,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        // Nested soft preview block
                        when {
                            !listenerGranted -> {
                                Surface(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                "前往系统设置授权",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                            )
                                            Text(
                                                "仅监听 小红书 通知，绝不后台上传聊天内容",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f),
                                            )
                                        }
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowForward,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                    }
                                }
                            }
                            !state.settings.enabled -> {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 18.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                "开启本地加密记录",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                "Android Keystore 加密，支持随时清空",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Switch(checked = false, onCheckedChange = onToggleRecording)
                                    }
                                }
                            }
                            recentToday.isNotEmpty() -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    recentToday.forEach { conv ->
                                        Surface(
                                            onClick = { onOpenConversation(conv.stableId) },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(20.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                MonogramAvatar(title = conv.title, size = 38.dp)
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                                ) {
                                                    Text(
                                                        text = conv.title,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = "最近活跃 ${timeFormat.format(Date(conv.lastTimestamp))}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                                ) {
                                                    Text(
                                                        text = "${conv.messageCount} 条",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (todayCount > recentToday.size) {
                                        TextButton(
                                            onClick = onOpenHistory,
                                            modifier = Modifier.align(Alignment.End),
                                        ) {
                                            Text("查看全部 $todayCount 个会话")
                                        }
                                    }
                                }
                            }
                            else -> {
                                Surface(
                                    onClick = onOpenHistory,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                "一切就绪",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                if (state.stats.count > 0) "点击查看过往 ${state.stats.count} 条加密记录" else "新到的 小红书 通知会自动归档到这里",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowForward,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick-ask expressive chips right on Home
                if (listenerGranted && state.settings.enabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "快捷提问",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            AiChatPromptPolicy.QUICK_PROMPTS.forEach { prompt ->
                                Surface(
                                    onClick = { onAskPrompt(prompt) },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = prompt,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Signature Classing-style floating AI pill bar
            Surface(
                onClick = onOpenAi,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .heightIn(min = 60.dp),
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Text(
                        text = if (todayMessages > 0) "询问今日 $todayMessages 条小红书消息…" else "询问小红书消息助手…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "进入 AI 助手",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HistoryScreen(
    state: HistoryUiState,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onLoadMore: () -> Unit,
    onClear: () -> Unit,
    onRange: (HistoryRange) -> Unit = {},
    onSearchQuery: (String) -> Unit = {},
    onCustomDateRange: (LocalDate, LocalDate) -> Unit = { _, _ -> },
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    val searchQuery = state.searchQuery
    val searching = searchQuery.isNotBlank()
    val pageBg = settingsPageBackground()
    val cardBg = settingsCardContainer()

    if (confirmClear) ConfirmDialog("清空所有本地记录？", "此操作不可撤销。加密数据库中的全部消息会被删除。", "清空", { confirmClear = false; onClear() }, { confirmClear = false })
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

    Scaffold(
        containerColor = pageBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = pageBg,
                    scrolledContainerColor = pageBg,
                ),
                title = { Text("消息记录", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (state.stats.count > 0) {
                        TextButton(onClick = { confirmClear = true }) { Text("清空") }
                    }
                },
            )
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = inner.calculateTopPadding() + 6.dp,
                end = 16.dp,
                bottom = inner.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.settings.enabled) {
                item(key = "controls", contentType = "controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchQuery,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("搜索会话、发送者或消息内容") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQuery("") }) {
                                        Icon(Icons.Default.Close, contentDescription = "清除搜索")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = CircleShape,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = cardBg,
                                unfocusedContainerColor = cardBg,
                                unfocusedBorderColor = Color.Transparent,
                                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                            ),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                HistoryRange.ALL,
                                HistoryRange.TODAY,
                                HistoryRange.DAYS_7,
                                HistoryRange.DAYS_30,
                            ).forEach { range ->
                                ExpressiveFilterPill(
                                    label = range.label,
                                    selected = state.range == range,
                                    onClick = { onRange(range) },
                                )
                            }
                            val customLabel = if (state.range == HistoryRange.CUSTOM && state.customDateRange != null) {
                                state.rangeLabel
                            } else {
                                HistoryRange.CUSTOM.label
                            }
                            ExpressiveFilterPill(
                                label = customLabel,
                                selected = state.range == HistoryRange.CUSTOM,
                                leadingIcon = Icons.Default.DateRange,
                                onClick = { showDatePicker = true },
                            )
                        }
                    }
                }
            }
            state.error?.let { error -> item(key = "error", contentType = "error") { CryptoErrorCard(error, onClear) } }
            if (!state.settings.enabled) {
                item(key = "off", contentType = "empty") { EmptyCard("本地记录未开启", "前往设置或首页开启后，才会从新的进化通知开始记录。已有通知不会补录。") }
            } else if (searching) {
                item(key = "search-summary", contentType = "summary") {
                    Text(
                        text = when {
                            state.searching -> "正在搜索…"
                            state.searchResults.isEmpty() -> "未找到包含「${searchQuery.trim()}」的消息"
                            else -> "找到 ${state.searchResults.size} 条消息" +
                                if (state.searchTruncated) "（仅搜索最近 ${state.searchScanned} 条）" else ""
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            } else if (state.conversations.isEmpty() && !state.loading && state.error == null) {
                item(key = "empty", contentType = "empty") {
                    EmptyCard(
                        title = "暂无记录",
                        body = if (state.range == HistoryRange.ALL) "还没有捕获到会话。" else "所选时间范围（${state.rangeLabel}）内暂无已捕获会话。",
                    )
                }
            }
            if (searching) {
                items(state.searchResults, key = { "search-${it.id}" }, contentType = { "search-result" }) { message ->
                    SearchResultCard(message, searchQuery, cardBg) { onOpen(message.conversationStableId) }
                }
            }
            items(if (searching) emptyList() else state.conversations, key = { it.stableId }, contentType = { "conversation" }) { conversation ->
                val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
                Surface(
                    onClick = { onOpen(conversation.stableId) },
                    shape = RoundedCornerShape(22.dp),
                    color = cardBg,
                    modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        MonogramAvatar(title = conversation.title, size = 44.dp)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = conversation.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${formatter.format(Date(conversation.lastTimestamp))}${if (conversation.titleDecryptionFailed) " · 标题解密失败" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = "${conversation.messageCount} 条",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
            if (!searching && state.hasMoreConversations) {
                item(key = "more", contentType = "action") {
                    FilledTonalButton(
                        onClick = onLoadMore,
                        enabled = !state.loading,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text("加载更多会话") }
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(message: StoredHistoryMessage, query: String, cardBg: Color, onClick: () -> Unit) {
    val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = cardBg,
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = highlightQuery(message.title, query),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                )
                Text(
                    text = formatter.format(Date(message.timestamp)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (message.sender.isNotBlank() && message.sender != message.title) {
                Text(
                    text = highlightQuery(message.sender, query),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = highlightQuery(message.text, query),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun highlightQuery(text: String, query: String): AnnotatedString {
    val tokens = HistorySearchPolicy.tokens(query)
    val highlight = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    return remember(text, query, highlight) {
        if (tokens.isEmpty()) return@remember AnnotatedString(text)
        val lower = text.lowercase()
        val ranges = mutableListOf<IntRange>()
        tokens.forEach { token ->
            var index = lower.indexOf(token.lowercase())
            while (index >= 0) {
                ranges += index until index + token.length
                index = lower.indexOf(token.lowercase(), index + token.length)
            }
        }
        if (ranges.isEmpty()) return@remember AnnotatedString(text)
        buildAnnotatedString {
            var cursor = 0
            ranges.sortedBy { it.first }.forEach { range ->
                if (range.first < cursor) return@forEach
                append(text.substring(cursor, range.first))
                withStyle(highlight) { append(text.substring(range.first, range.last + 1)) }
                cursor = range.last + 1
            }
            append(text.substring(cursor))
        }
    }
}

@Composable
fun HistoryDetailScreen(state: HistoryUiState, onBack: () -> Unit, onLoadMore: () -> Unit, onDelete: (String) -> Unit, onClear: () -> Unit) {
    val id = state.detailStableId ?: return
    var confirmDelete by rememberSaveable(id) { mutableStateOf(false) }
    val title = state.conversations.firstOrNull { it.stableId == id }?.title
        ?: state.todayConversations.firstOrNull { it.stableId == id }?.title
        ?: "会话记录"
    if (confirmDelete) ConfirmDialog("删除此会话？", "该会话的全部本地记录会被永久删除。", "删除", { confirmDelete = false; onDelete(id) }, { confirmDelete = false })
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "删除此会话")
                    }
                },
            )
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = inner.calculateTopPadding() + 8.dp,
                end = 16.dp,
                bottom = inner.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            state.error?.let { item(key = "error", contentType = "error") { CryptoErrorCard(it, onClear) } }
            items(state.detailMessages, key = { it.id }, contentType = { "message" }) { message -> MessageCard(message) }
            if (state.hasMoreMessages) {
                item(key = "more", contentType = "action") {
                    FilledTonalButton(
                        onClick = onLoadMore,
                        enabled = !state.loading,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text("加载更早/更多消息") }
                }
            }
        }
    }
}

@Composable
private fun MessageCard(message: StoredHistoryMessage) {
    val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val sender = message.sender.ifBlank { message.title }
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (message.incoming) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = sender,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = formatter.format(Date(message.timestamp)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
internal fun MonogramAvatar(title: String, size: androidx.compose.ui.unit.Dp) {
    val palette = listOf(
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
        Color(0xFFFDE293) to Color(0xFF3E2D00),
        Color(0xFFFAD2CF) to Color(0xFF410E0B),
    )
    val (bg, fg) = palette[abs(title.hashCode()) % palette.size]
    val initial = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "微"
    Surface(
        shape = CircleShape,
        color = bg,
        modifier = Modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = fg,
            )
        }
    }
}

@Composable
fun HistoryPrivacySettingsCard(
    state: HistoryUiState,
    onEnabled: (Boolean) -> Unit,
    onRetention: (Retention) -> Unit,
    onMaxRows: (Int?) -> Unit,
    onExcluded: (Set<String>, Boolean) -> Unit,
    onClear: () -> Unit,
) {
    var retentionDialog by rememberSaveable { mutableStateOf(false) }
    var maxRowsDialog by rememberSaveable { mutableStateOf(false) }
    var exclusionDialog by rememberSaveable { mutableStateOf(false) }
    var clearDialog by rememberSaveable { mutableStateOf(false) }
    if (retentionDialog) RetentionDialog(state.settings.retention, { retentionDialog = false; onRetention(it) }, { retentionDialog = false })
    if (maxRowsDialog) MaxRowsDialog(state.settings.maxRows, { maxRowsDialog = false; onMaxRows(it) }, { maxRowsDialog = false })
    if (exclusionDialog) ExclusionDialog(state.conversations, state.settings.excludedStableConversationIds, { ids, delete -> exclusionDialog = false; onExcluded(ids, delete) }, { exclusionDialog = false })
    if (clearDialog) ConfirmDialog("清空所有本地记录？", "设置会保留，但所有已记录消息会被删除。", "清空", { clearDialog = false; onClear() }, { clearDialog = false })
    val usageText = if (state.settings.maxRows == null) {
        "${state.stats.count} 条（无限制） · ${formatBytes(state.stats.encryptedBytes)} 加密内容"
    } else {
        "${state.stats.count} / ${state.settings.maxRows} 条 · ${formatBytes(state.stats.encryptedBytes)} 加密内容"
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SettingsMasterSwitchCard(
            title = "记录新消息",
            description = "只记录成功生成的进化通知；排除会话不会写入",
            checked = state.settings.enabled,
            onCheckedChange = onEnabled,
        )

        Column {
            SettingsGroupHeader("存储与过滤")
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsActionTile(
                    title = "保留期",
                    summary = RetentionSelection.label(state.settings.retention),
                    leadingIcon = Icons.Default.Schedule,
                    shape = settingsGroupItemShape(0, 4),
                    onClick = { retentionDialog = true },
                )
                SettingsActionTile(
                    title = "保留条数上限",
                    summary = MaxRowsSelection.label(state.settings.maxRows),
                    leadingIcon = Icons.Default.Storage,
                    shape = settingsGroupItemShape(1, 4),
                    onClick = { maxRowsDialog = true },
                )
                SettingsActionTile(
                    title = "用量",
                    summary = usageText,
                    leadingIcon = Icons.Default.DataUsage,
                    shape = settingsGroupItemShape(2, 4),
                    showChevron = false,
                )
                SettingsActionTile(
                    title = "排除会话",
                    summary = "已排除 ${state.settings.excludedStableConversationIds.size} 个；从已记录会话选择",
                    leadingIcon = Icons.Default.Block,
                    shape = settingsGroupItemShape(3, 4),
                    onClick = { exclusionDialog = true },
                )
            }
        }

        FilledTonalButton(
            onClick = { clearDialog = true },
            enabled = state.stats.count > 0,
            shape = CircleShape,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(8.dp))
            Text("清空本地记录", fontWeight = FontWeight.SemiBold)
        }

        SettingsFootnote("所有记录仅使用本机 Keystore 加密保存在设备本地，卸载或清空后不可恢复。")
    }
}

@Composable
private fun RetentionDialog(current: Retention, onSelect: (Retention) -> Unit, onDismiss: () -> Unit) { AlertDialog(onDismissRequest = onDismiss, title = { Text("选择保留期") }, text = { Column { RetentionSelection.values.forEach { value -> ListItem(headlineContent = { Text(RetentionSelection.label(value)) }, leadingContent = { RadioButton(current == value, onClick = { onSelect(value) }) }, modifier = Modifier.clickable { onSelect(value) }) } } }, confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } }) }

@Composable
private fun MaxRowsDialog(current: Int?, onSelect: (Int?) -> Unit, onDismiss: () -> Unit) {
    val normalizedCurrent = HistoryPolicy.normalizeMaxRows(current)
    var customInput by rememberSaveable(normalizedCurrent) {
        mutableStateOf(
            if (normalizedCurrent != null && normalizedCurrent !in HistoryPolicy.MAX_ROWS_PRESETS) {
                normalizedCurrent.toString()
            } else ""
        )
    }
    val parsedCustom = HistoryPolicy.parseCustomMaxRows(customInput)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("保留条数上限") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "默认无限制；设定上限后会按时间自动清理超出上限的最早记录。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HistoryPolicy.MAX_ROWS_PRESETS.forEach { preset ->
                    ListItem(
                        headlineContent = { Text(MaxRowsSelection.label(preset)) },
                        leadingContent = { RadioButton(normalizedCurrent == preset, onClick = { onSelect(preset) }) },
                        modifier = Modifier.clickable { onSelect(preset) },
                    )
                }
                OutlinedTextField(
                    value = customInput,
                    onValueChange = { value -> customInput = value.filter { it.isDigit() }.take(8) },
                    label = { Text("自定义条数（正整数）") },
                    placeholder = { Text("例如 20000") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { parsedCustom?.let(onSelect) },
                enabled = parsedCustom != null,
            ) { Text("应用自定义") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun ExclusionDialog(conversations: List<ConversationHistorySummary>, current: Set<String>, onSave: (Set<String>, Boolean) -> Unit, onDismiss: () -> Unit) {
    var selected by remember(current) { mutableStateOf(current) }
    var deleteExisting by rememberSaveable { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("排除会话") }, text = { Column(Modifier.verticalScroll(rememberScrollState())) {
        Text("选中的会话今后不会记录。")
        if (conversations.isEmpty()) Text("暂无可选择的已记录会话。")
        conversations.forEach { item -> ListItem(headlineContent = { Text(item.title) }, leadingContent = { Checkbox(item.stableId in selected, onCheckedChange = null) }, modifier = Modifier.clickable { selected = if (item.stableId in selected) selected - item.stableId else selected + item.stableId }) }
        ListItem(headlineContent = { Text("排除并删除已有记录") }, supportingContent = { Text("保存时删除所有已选会话的已有消息") }, leadingContent = { Checkbox(deleteExisting, { deleteExisting = it }) }, modifier = Modifier.clickable { deleteExisting = !deleteExisting })
    } }, confirmButton = { Button(onClick = { onSave(selected, deleteExisting) }) { Text(if (deleteExisting) "确认并删除" else "保存") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}

@Composable
private fun CryptoErrorCard(error: HistoryUiError, onClear: () -> Unit) { Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), shape = RoundedCornerShape(24.dp)) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { Text(if (error == HistoryUiError.KEY_UNAVAILABLE) "无法解密本地记录" else "读取本地记录失败", style = MaterialTheme.typography.titleMedium); Text("密钥可能已失效。为保护隐私，不会显示或导出密文。"); Button(onClick = onClear, modifier = Modifier.heightIn(min = 48.dp)) { Text("清除本地记录") } } } }
@Composable private fun EmptyCard(title: String, body: String) { Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(title, style = MaterialTheme.typography.titleLarge); Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant) } } }
@Composable private fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) { AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(body) }, confirmButton = { Button(onClick = onConfirm) { Text(confirm) } }, dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }) }
private fun formatBytes(bytes: Long): String = if (bytes < 1024) "$bytes B" else if (bytes < 1024 * 1024) "${bytes / 1024} KiB" else "${bytes / (1024 * 1024)} MiB"

@Preview(name = "History Phone", widthDp = 412, heightDp = 892, showBackground = true)
@Composable private fun HistoryPreview() { RedNoteNotifyEvoTheme(dynamicColor = false) { HistoryScreen(HistoryUiState(settings = HistorySettingsSnapshot(enabled = true), stats = HistoryStats(12, 2048), conversations = listOf(ConversationHistorySummary("demo", "家人群", 1_700_000_000_000, 12, false)), loading = false), {}, {}, {}, {}) } }
@Preview(name = "Home Preview", widthDp = 412, heightDp = 892, showBackground = true)
@Composable private fun HomePreview() { RedNoteNotifyEvoTheme(dynamicColor = false) { HomeScreen(HistoryUiState(settings = HistorySettingsSnapshot(enabled = true), stats = HistoryStats(235, 2048), todayConversations = listOf(ConversationHistorySummary("demo", "产品研发群", 1_700_000_000_000, 18, false), ConversationHistorySummary("demo2", "家人群", 1_700_000_000_000, 5, false)), loading = false), {}, {}, {}, {}, {}, {}) } }
