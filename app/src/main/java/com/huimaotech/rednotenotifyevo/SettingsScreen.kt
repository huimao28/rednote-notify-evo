/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AppSettingsAlt
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

private data class SettingsUiState(
    val listenerGranted: Boolean,
    val postGranted: Boolean,
    val showPostPermission: Boolean,
    val enabled: Boolean,
    val groupEnabled: Boolean,
    val interactionEnabled: Boolean,
    val pushEvolutionEnabled: Boolean,
    val replyEnabled: Boolean,
    val androidAutoCompatMode: String,
    val keepAliveEnabled: Boolean,
    val directChatEnabled: Boolean,
    val avatarCacheEnabled: Boolean,
    val avatarCacheSummary: String,
    val circularAvatarEnabled: Boolean,
    val iconChoice: String,
    val hasCustomIcon: Boolean,
    val learningBusy: Boolean,
    val learningStatus: String,
)

private data class SettingsActions(
    val openListenerSettings: () -> Unit = {},
    val requestPostPermission: () -> Unit = {},
    val setEnabled: (Boolean) -> Unit = {},
    val setGroupEnabled: (Boolean) -> Unit = {},
    val setInteractionEnabled: (Boolean) -> Unit = {},
    val setPushEvolutionEnabled: (Boolean) -> Unit = {},
    val setReplyEnabled: (Boolean) -> Unit = {},
    val setAndroidAutoCompatMode: (String) -> Unit = {},
    val openChannelSettings: () -> Unit = {},
    val setKeepAliveEnabled: (Boolean) -> Unit = {},
    val openBatteryOptimization: () -> Unit = {},
    val openAppDetails: () -> Unit = {},
    val setDirectChatEnabled: (Boolean) -> Unit = {},
    val setAvatarCacheEnabled: (Boolean) -> Unit = {},
    val clearAvatarCache: () -> Unit = {},
    val setCircularAvatarEnabled: (Boolean) -> Unit = {},
    val setIconChoice: (String) -> Unit = {},
    val chooseCustomIcon: () -> Unit = {},
    val learnConversation: (Conversation, String) -> Unit = { _, _ -> },
    val refreshLearning: () -> Unit = {},
    val forgetLearning: () -> Unit = {},
    val rebindListener: () -> Unit = {},
)

@Composable
fun SettingsHomeRoute(
    onOpenCategory: (SettingsCategory) -> Unit,
    onOpenAbout: () -> Unit,
) {
    val context = LocalContext.current
    var listenerGranted by remember { mutableStateOf(isListenerGranted(context)) }
    var postGranted by remember { mutableStateOf(isPostGranted(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        listenerGranted = isListenerGranted(context)
        postGranted = isPostGranted(context)
    }
    SettingsHomeContent(
        listenerGranted = listenerGranted,
        postGranted = postGranted,
        showPostPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        onOpenCategory = onOpenCategory,
        onOpenAbout = onOpenAbout,
    )
}

@Composable
private fun SettingsHomeContent(
    listenerGranted: Boolean,
    postGranted: Boolean,
    showPostPermission: Boolean,
    onOpenCategory: (SettingsCategory) -> Unit,
    onOpenAbout: () -> Unit,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val projectUrl = stringResource(R.string.about_project_url)
    val websiteUrl = stringResource(R.string.about_website_url)
    val sponsorUrl = stringResource(R.string.about_sponsor_url)
    val pageBg = settingsPageBackground()
    val cardBg = settingsCardContainer()
    Scaffold(
        containerColor = pageBg,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 420.dp),
            modifier = Modifier.fillMaxSize().consumeWindowInsets(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = innerPadding.calculateTopPadding() + 18.dp,
                end = 16.dp,
                bottom = innerPadding.calculateBottomPadding() + 32.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        "设置",
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("搜索设置") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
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
                    if (searchQuery.isBlank()) IntroCard()
                }
            }
            val allEntries = listOf(
                SettingsHomeEntry(
                    category = SettingsCategory.PERMISSIONS,
                    title = "权限状态",
                    summary = if (listenerGranted && (!showPostPermission || postGranted)) "通知权限均已就绪" else "有权限需要处理",
                    icon = Icons.Default.Security,
                    color = Color(0xFF1A73E8),
                    keywords = "权限 通知使用权 发送通知",
                ),
                SettingsHomeEntry(
                    category = SettingsCategory.CORE,
                    title = "通知功能与渠道",
                    summary = "小红书、群聊、空间、特别关心、Android Auto",
                    icon = Icons.Default.Notifications,
                    color = Color(0xFF12B7F5),
                    keywords = "核心 小红书 私信 群聊 评论 互动 推荐 推送 渠道 回复 Android Auto",
                ),
                SettingsHomeEntry(
                    category = SettingsCategory.PRIVACY,
                    title = "隐私与本地记录",
                    summary = "本地加密记录、保留策略与匿名统计",
                    icon = Icons.Default.Security,
                    color = Color(0xFF188038),
                    keywords = "隐私 记录 本地 加密 统计 匿名",
                ),
                SettingsHomeEntry(
                    category = SettingsCategory.AI,
                    title = "AI Provider",
                    summary = "模型、端点与 API Key",
                    icon = Icons.Default.AutoAwesome,
                    color = Color(0xFF9334E6),
                    keywords = "AI Provider 模型 API",
                ),
                SettingsHomeEntry(
                    category = SettingsCategory.BACKGROUND,
                    title = "后台可靠性",
                    summary = "保活、电池优化与应用详情",
                    icon = Icons.Default.BatterySaver,
                    color = Color(0xFFE8710A),
                    keywords = "后台 保活 电池",
                ),
                SettingsHomeEntry(
                    category = SettingsCategory.BUBBLES,
                    title = "气泡聊天与学习",
                    summary = "气泡直达 小红书 会话与手动学习",
                    icon = Icons.Default.ChatBubble,
                    color = Color(0xFF007B83),
                    keywords = "气泡 聊天 直达 学习",
                ),
                SettingsHomeEntry(
                    category = SettingsCategory.APPEARANCE,
                    title = "外观与头像缓存",
                    summary = "莫奈取色、头像缓存与通知小图标",
                    icon = Icons.Default.Palette,
                    color = Color(0xFFC2185B),
                    keywords = "外观 莫奈 取色 主题 头像 缓存 圆形 图标",
                ),
                SettingsHomeEntry(
                    category = SettingsCategory.DIAGNOSTICS,
                    title = "诊断与监听",
                    summary = "状态自检、监听重绑与脱敏报告",
                    icon = Icons.Default.BugReport,
                    color = Color(0xFF5F6368),
                    keywords = "诊断 监听 报告",
                ),
            )
            val query = searchQuery.trim()
            val filtered = allEntries.filter {
                query.isEmpty() || (it.title + it.summary + it.keywords).contains(query, true)
            }
            val showAbout = query.isEmpty() || "关于 版本 许可 开源 致谢".contains(query, true)
            val showDeveloper = query.isEmpty() || "开发者 支持 github 官网 官方网站 sponsor 赞助 huimaotech".contains(query, true)

            if (filtered.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        filtered.forEachIndexed { index, entry ->
                            SettingsCategoryRow(
                                title = entry.title,
                                summary = entry.summary,
                                icon = entry.icon,
                                color = entry.color,
                                shape = settingsGroupItemShape(index, filtered.size),
                                onClick = { onOpenCategory(entry.category) },
                            )
                        }
                    }
                }
            }
            if (showAbout) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SettingsCategoryRow(
                        title = stringResource(R.string.about_title),
                        summary = stringResource(R.string.settings_about_summary),
                        icon = Icons.Default.Info,
                        color = Color(0xFF3A6278),
                        shape = settingsGroupItemShape(0, 1),
                        onClick = onOpenAbout,
                    )
                }
            }
            if (showDeveloper) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column {
                            SettingsGroupHeader(stringResource(R.string.settings_developer_section_title))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                SettingsCategoryRow(
                                    title = stringResource(R.string.about_github_title),
                                    summary = stringResource(R.string.about_github_host),
                                    icon = Icons.Default.Code,
                                    color = Color(0xFF1A73E8),
                                    shape = settingsGroupItemShape(0, 2),
                                    external = true,
                                    onClick = { context.openWebUrl(projectUrl) },
                                )
                                SettingsCategoryRow(
                                    title = stringResource(R.string.about_website_title),
                                    summary = stringResource(R.string.about_website_host),
                                    icon = Icons.Default.Language,
                                    color = Color(0xFF007B83),
                                    shape = settingsGroupItemShape(1, 2),
                                    external = true,
                                    onClick = { context.openWebUrl(websiteUrl) },
                                )
                            }
                        }
                        SponsorHighlightCard(
                            onClick = { context.openWebUrl(sponsorUrl) },
                        )
                    }
                }
            }
            if (filtered.isEmpty() && !showAbout && !showDeveloper) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = cardBg,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "未找到相关设置",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsCategoryScreen(
    category: SettingsCategory,
    onBack: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    privacyContent: @Composable () -> Unit = {},
    aiContent: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    var listenerGranted by remember { mutableStateOf(isListenerGranted(context)) }
    var postGranted by remember { mutableStateOf(isPostGranted(context)) }
    var enabled by remember { mutableStateOf(Prefs.isEnabled(context)) }
    var groupEnabled by remember { mutableStateOf(Prefs.isGroupEnabled(context)) }
    var interactionEnabled by remember { mutableStateOf(Prefs.isInteractionEnabled(context)) }
    var pushEvolutionEnabled by remember { mutableStateOf(Prefs.isPushEvolutionEnabled(context)) }
    var replyEnabled by remember { mutableStateOf(Prefs.isReplyEnabled(context)) }
    var androidAutoCompatMode by remember { mutableStateOf(Prefs.androidAutoCompatMode(context)) }
    var keepAliveEnabled by remember { mutableStateOf(Prefs.isKeepAliveEnabled(context)) }
    var directChatEnabled by remember { mutableStateOf(Prefs.isDirectChatEnabled(context)) }
    var avatarCacheEnabled by remember { mutableStateOf(Prefs.isAvatarCacheEnabled(context)) }
    var avatarCacheStats by remember { mutableStateOf(AvatarDiskCache.stats(context)) }
    var circularAvatarEnabled by remember { mutableStateOf(Prefs.isCircularAvatarEnabled(context)) }
    var iconChoice by remember { mutableStateOf(Prefs.iconChoice(context)) }
    var confirmDirectChat by rememberSaveable { mutableStateOf(false) }
    var showIconDialog by rememberSaveable { mutableStateOf(false) }
    var learningChoices by remember { mutableStateOf<List<Pair<Conversation, String>>?>(null) }

    fun refreshPermissions() {
        listenerGranted = isListenerGranted(context)
        postGranted = isPostGranted(context)
        avatarCacheStats = AvatarDiskCache.stats(context)
    }

    fun repostConversations() {
        ConversationStore.allForUser(CurrentUserScope.id())
            .filter(CurrentUserScope::accepts)
            .forEach { RedNoteListenerService.repostConversation(context, it, silent = true) }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshPermissions() }

    val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val appContext = context.applicationContext
            Thread {
                val success = CustomNotificationIcon.import(appContext, uri)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (success) {
                        iconChoice = Prefs.ICON_CUSTOM
                        Prefs.setIconChoice(appContext, iconChoice)
                        showIconDialog = false
                        ConversationStore.allForUser(CurrentUserScope.id())
                            .filter(CurrentUserScope::accepts)
                            .forEach { RedNoteListenerService.repostConversation(appContext, it, silent = true) }
                    } else {
                        Toast.makeText(appContext, "图片无法导入，请选择不超过 10 MB 的有效图片", Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        }
    }
    val postPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshPermissions() }

    val state = SettingsUiState(
        listenerGranted = listenerGranted,
        postGranted = postGranted,
        showPostPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        enabled = enabled,
        groupEnabled = groupEnabled,
        interactionEnabled = interactionEnabled,
        pushEvolutionEnabled = pushEvolutionEnabled,
        replyEnabled = replyEnabled,
        androidAutoCompatMode = androidAutoCompatMode,
        keepAliveEnabled = keepAliveEnabled,
        directChatEnabled = directChatEnabled,
        avatarCacheEnabled = avatarCacheEnabled,
        avatarCacheSummary = "已缓存 ${avatarCacheStats.diskCount} 个头像（约 ${avatarCacheStats.diskBytes / 1024} KB）",
        circularAvatarEnabled = circularAvatarEnabled,
        iconChoice = iconChoice,
        hasCustomIcon = CustomNotificationIcon.load(context) != null,
        learningBusy = ManualConversationLearning.busy,
        learningStatus = ManualConversationLearning.status,
    )

    val actions = SettingsActions(
        openListenerSettings = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
        requestPostPermission = { postPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
        setEnabled = {
            enabled = it
            Prefs.setEnabled(context, it)
            if (!it) RedNoteListenerService.cancelAll(context)
        },
        setGroupEnabled = { groupEnabled = it; Prefs.setGroupEnabled(context, it) },
        setInteractionEnabled = { interactionEnabled = it; Prefs.setInteractionEnabled(context, it) },
        setPushEvolutionEnabled = { pushEvolutionEnabled = it; Prefs.setPushEvolutionEnabled(context, it) },
        setReplyEnabled = { replyEnabled = it; Prefs.setReplyEnabled(context, it); repostConversations() },
        setAndroidAutoCompatMode = { mode ->
            androidAutoCompatMode = mode
            Prefs.setAndroidAutoCompatMode(context, mode)
            if (mode == Prefs.ANDROID_AUTO_MODE_AUTO) {
                AndroidAutoCompatAutoPolicy.simulatedActionsEnabled(AndroidAutoConnectionStateStore.current().type)
                    ?.let { Prefs.setAndroidAutoCompatAutoEffective(context, it) }
            }
            repostConversations()
        },
        openChannelSettings = {
            runCatching {
                context.startActivity(
                    DiagnosticsPlatform.standardSettingsIntent(Settings.ACTION_APP_NOTIFICATION_SETTINGS, context)
                )
            }
        },
        setKeepAliveEnabled = { requested ->
            var started = true
            KeepAliveTransition(
                writePreference = { Prefs.setKeepAliveEnabled(context, it) },
                enableKeepAlive = { started = KeepAliveCoordinator.enable(context) },
                disableKeepAlive = { KeepAliveCoordinator.disable(context) },
            ).setEnabled(requested)
            keepAliveEnabled = Prefs.isKeepAliveEnabled(context)
            if (requested && !started) {
                Toast.makeText(context, "系统未允许启动前台保活，请稍后在本页重试", Toast.LENGTH_LONG).show()
            }
        },
        openBatteryOptimization = {
            try {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: RuntimeException) {
                context.startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        },
        openAppDetails = {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            })
        },
        setDirectChatEnabled = { requested ->
            if (requested) {
                confirmDirectChat = true
            } else {
                DirectChatTransition(
                    writeLinkedFlags = { Prefs.setDirectChatEnabled(context, it) },
                    cancelPendingLearning = ManualConversationLearning::cancelPending,
                    cleanupLearnedRoutes = { ManualConversationLearning.forget(context, repostNotifications = false) },
                    removeActiveNotifications = { RedNoteListenerService.cancelAll(context) },
                ).setEnabled(false)
                directChatEnabled = false
            }
        },
        setAvatarCacheEnabled = {
            avatarCacheEnabled = it
            Prefs.setAvatarCacheEnabled(context, it)
        },
        clearAvatarCache = {
            AvatarDiskCache.clear(context)
            avatarCacheStats = AvatarDiskCache.stats(context)
            Toast.makeText(context, "已清空本地头像缓存", Toast.LENGTH_SHORT).show()
        },
        setCircularAvatarEnabled = { flag ->
            circularAvatarEnabled = flag
            Prefs.setCircularAvatarEnabled(context, flag)
            ConversationStore.allForUser(CurrentUserScope.id())
                .filter(CurrentUserScope::accepts)
                .forEach { it.rebuildLargeIcon(context, flag) }
            repostConversations()
        },
        setIconChoice = { iconChoice = it; Prefs.setIconChoice(context, it); repostConversations() },
        chooseCustomIcon = { imageLauncher.launch("image/*") },
        learnConversation = { conversation, token ->
            val activity = context.findActivity()
            if (activity != null) ManualConversationLearning.learn(activity, conversation, token)
        },
        refreshLearning = { ManualConversationLearning.refresh(context) },
        forgetLearning = { ManualConversationLearning.forget(context) },
        rebindListener = {
            NotificationListenerService.requestRebind(ComponentName(context, RedNoteListenerService::class.java))
            Toast.makeText(context, "已请求重新绑定监听服务", Toast.LENGTH_SHORT).show()
        },
    )

    val onShowLearningChoices = {
        learningChoices = ConversationStore.allForUser(CurrentUserScope.id())
            .filter {
                CurrentUserScope.accepts(it) &&
                    it.contentIntent != null &&
                    (it.type == ConversationType.DIRECT || it.type == ConversationType.GROUP)
            }
            .sortedByDescending { it.notificationPostTime }
            .map { it to it.snapshotToken }
    }

    val pageBg = settingsPageBackground()
    Scaffold(
        containerColor = pageBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = pageBg,
                    scrolledContainerColor = pageBg,
                ),
                title = { Text(category.title, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 420.dp),
            modifier = Modifier.fillMaxSize().consumeWindowInsets(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                end = 16.dp,
                bottom = innerPadding.calculateBottomPadding() + 32.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (category) {
                SettingsCategory.PERMISSIONS -> item(span = { GridItemSpan(maxLineSpan) }) { PermissionsSection(state, actions) }
                SettingsCategory.CORE -> item(span = { GridItemSpan(maxLineSpan) }) { CoreSection(state, actions) }
                SettingsCategory.PRIVACY -> item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        privacyContent()
                        AnalyticsPrivacySettingsSection()
                    }
                }
                SettingsCategory.AI -> item(span = { GridItemSpan(maxLineSpan) }) { aiContent() }
                SettingsCategory.BACKGROUND -> item(span = { GridItemSpan(maxLineSpan) }) { KeepAliveSection(state, actions) }
                SettingsCategory.BUBBLES -> item(span = { GridItemSpan(maxLineSpan) }) { DirectChatSection(state, actions, onShowLearningChoices) }
                SettingsCategory.APPEARANCE -> item(span = { GridItemSpan(maxLineSpan) }) { AppearanceSection(state, actions) { showIconDialog = true } }
                SettingsCategory.DIAGNOSTICS -> item(span = { GridItemSpan(maxLineSpan) }) { DiagnosticsSection(actions, onOpenDiagnostics) }
            }
        }
    }

    if (confirmDirectChat) DirectChatRiskDialog(
        onConfirm = {
            DirectChatTransition(
                writeLinkedFlags = { Prefs.setDirectChatEnabled(context, it) },
                cancelPendingLearning = ManualConversationLearning::cancelPending,
                cleanupLearnedRoutes = { ManualConversationLearning.forget(context) },
                removeActiveNotifications = { RedNoteListenerService.cancelAll(context) },
            ).setEnabled(true)
            AppTelemetry.trackFeatureUsed(context, "bubble_direct")
            directChatEnabled = true
            confirmDirectChat = false
            Toast.makeText(context, "已开启，从下一条新消息起生效", Toast.LENGTH_LONG).show()
        },
        onDismiss = { confirmDirectChat = false },
    )
    if (showIconDialog) IconChoiceDialog(
        currentChoice = iconChoice,
        hasCustomIcon = state.hasCustomIcon,
        onChooseImage = actions.chooseCustomIcon,
        onConfirm = { actions.setIconChoice(it); showIconDialog = false },
        onDismiss = { showIconDialog = false },
    )
    learningChoices?.let { choices ->
        LearningChoicesDialog(
            choices = choices,
            onChoose = { conversation, token ->
                learningChoices = null
                actions.learnConversation(conversation, token)
            },
            onDismiss = { learningChoices = null },
        )
    }
}

private data class SettingsHomeEntry(
    val category: SettingsCategory,
    val title: String,
    val summary: String,
    val icon: ImageVector,
    val color: Color,
    val keywords: String,
)

@Composable
internal fun settingsPageBackground(): Color = Color.Transparent

@Composable
internal fun settingsCardContainer(): Color =
    if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLowest

internal fun settingsGroupItemShape(index: Int, count: Int): RoundedCornerShape = when {
    count <= 1 -> RoundedCornerShape(24.dp)
    index == 0 -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
    index == count - 1 -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
    else -> RoundedCornerShape(6.dp)
}

@Composable
internal fun SettingsGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
    )
}

@Composable
internal fun SettingsMasterSwitchCard(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val containerColor = if (checked) {
        MaterialTheme.colorScheme.primaryContainer
    } else if (isSystemInDarkTheme()) {
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val titleColor = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val bodyColor = if (checked) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        onClick = { onCheckedChange(!checked) },
        shape = RoundedCornerShape(28.dp),
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { role = Role.Switch },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = bodyColor,
                )
            }
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

@Composable
internal fun SettingsSwitchTile(
    title: String,
    description: String,
    checked: Boolean,
    shape: Shape,
    onCheckedChange: (Boolean) -> Unit,
    leadingIcon: ImageVector? = null,
) {
    Surface(
        onClick = { onCheckedChange(!checked) },
        shape = shape,
        color = settingsCardContainer(),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { role = Role.Switch },
    ) {
        ListItem(
            headlineContent = { Text(title, fontWeight = FontWeight.Medium) },
            supportingContent = { Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant) },
            leadingContent = leadingIcon?.let { icon ->
                { Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            },
            trailingContent = { Switch(checked = checked, onCheckedChange = null) },
            colors = transparentListItemColors(),
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
}

@Composable
internal fun SettingsActionTile(
    title: String,
    summary: String? = null,
    shape: Shape,
    leadingIcon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailing: (@Composable () -> Unit)? = null,
    showChevron: Boolean = trailing == null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val content: @Composable () -> Unit = {
        ListItem(
            headlineContent = {
                Text(
                    text = title,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                )
            },
            supportingContent = summary?.let { text ->
                {
                    Text(
                        text = text,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.5f),
                    )
                }
            },
            leadingContent = leadingIcon?.let { icon ->
                {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint.copy(alpha = if (enabled) 1f else 0.45f),
                    )
                }
            },
            trailingContent = when {
                trailing != null -> trailing
                showChevron && onClick != null -> {
                    {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> null
            },
            colors = transparentListItemColors(),
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            color = settingsCardContainer(),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { role = Role.Button },
            content = content,
        )
    } else {
        Surface(
            shape = shape,
            color = settingsCardContainer(),
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    }
}

@Composable
internal fun SettingsRadioTile(
    title: String,
    description: String,
    selected: Boolean,
    shape: Shape,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = shape,
        color = settingsCardContainer(),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { role = Role.RadioButton },
    ) {
        ListItem(
            headlineContent = { Text(title, fontWeight = FontWeight.Medium) },
            supportingContent = { Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant) },
            leadingContent = { RadioButton(selected = selected, onClick = null) },
            colors = transparentListItemColors(),
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
}

@Composable
internal fun SettingsFootnote(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = Icons.Default.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsCategoryRow(
    title: String,
    summary: String,
    icon: ImageVector,
    color: Color,
    shape: Shape,
    external: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = shape,
        color = settingsCardContainer(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        ListItem(
            headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
            supportingContent = {
                Text(
                    summary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingContent = { SettingsIcon(icon, color) },
            trailingContent = {
                Icon(
                    imageVector = if (external) Icons.AutoMirrored.Filled.OpenInNew else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = if (external) "在外部打开" else null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = if (external) Modifier.size(18.dp) else Modifier,
                )
            },
            colors = transparentListItemColors(),
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
}

@Composable
private fun IntroCard() {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingsIcon(Icons.Default.AutoAwesome, MaterialTheme.colorScheme.primary)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "小红书通知进化",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    "小红书 分渠道 MessagingStyle、头像缓存、气泡学习与 Android Auto 均在本地处理。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
private fun PermissionsSection(state: SettingsUiState, actions: SettingsActions) {
    val count = if (state.showPostPermission) 2 else 1
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        PermissionItem(
            label = "通知使用权",
            granted = state.listenerGranted,
            description = "允许读取并改写 小红书 通知",
            shape = settingsGroupItemShape(0, count),
            onAction = actions.openListenerSettings,
        )
        if (state.showPostPermission) {
            PermissionItem(
                label = "发送通知",
                granted = state.postGranted,
                description = "允许显示进化版通知",
                shape = settingsGroupItemShape(1, count),
                onAction = actions.requestPostPermission,
            )
        }
    }
}

@Composable
private fun CoreSection(state: SettingsUiState, actions: SettingsActions) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SettingsMasterSwitchCard(
            title = "启用通知进化",
            description = "关闭后不再进化新通知，并清除已有进化版通知",
            checked = state.enabled,
            onCheckedChange = actions.setEnabled,
        )

        Column {
            SettingsGroupHeader("消息类型与渠道（com.xingin.xhs）")
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsSwitchTile(
                    title = "群聊进化",
                    description = "将小红书群聊消息转为 MessagingStyle 会话；关闭后群聊通知保持原样",
                    checked = state.groupEnabled,
                    shape = settingsGroupItemShape(0, 5),
                    onCheckedChange = actions.setGroupEnabled,
                )
                SettingsSwitchTile(
                    title = "评论与互动进化",
                    description = "将评论回复、@我、赞和收藏、新增关注归入独立「评论与互动」渠道",
                    checked = state.interactionEnabled,
                    shape = settingsGroupItemShape(1, 5),
                    onCheckedChange = actions.setInteractionEnabled,
                )
                SettingsSwitchTile(
                    title = "推荐与营销推送进化",
                    description = "默认关闭（忽略官方推荐、热门笔记、直播与营销推送）；开启后归入低优先级推送渠道",
                    checked = state.pushEvolutionEnabled,
                    shape = settingsGroupItemShape(2, 5),
                    onCheckedChange = actions.setPushEvolutionEnabled,
                )
                SettingsSwitchTile(
                    title = "直接回复",
                    description = "优先使用原通知提供的回复入口；Android Auto 兼容模拟回复也受此开关控制",
                    checked = state.replyEnabled,
                    shape = settingsGroupItemShape(3, 5),
                    onCheckedChange = actions.setReplyEnabled,
                )
                SettingsActionTile(
                    title = "管理四类通知渠道",
                    summary = "在系统通知设置中分别自定义私信、群聊、评论与互动、推荐推送的铃声与重要性",
                    leadingIcon = Icons.Default.Notifications,
                    shape = settingsGroupItemShape(4, 5),
                    onClick = actions.openChannelSettings,
                )
            }
        }

        Column {
            SettingsGroupHeader("Android Auto 兼容动作（模拟）")
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsRadioTile(
                    title = "自动",
                    description = "连接 Android Auto / Automotive 时开启，断开时关闭（默认）",
                    selected = state.androidAutoCompatMode == Prefs.ANDROID_AUTO_MODE_AUTO,
                    shape = settingsGroupItemShape(0, 3),
                ) { actions.setAndroidAutoCompatMode(Prefs.ANDROID_AUTO_MODE_AUTO) }
                SettingsRadioTile(
                    title = "开启",
                    description = "始终提供模拟回复与模拟已读，不随车机连接状态改变",
                    selected = state.androidAutoCompatMode == Prefs.ANDROID_AUTO_MODE_ON,
                    shape = settingsGroupItemShape(1, 3),
                ) { actions.setAndroidAutoCompatMode(Prefs.ANDROID_AUTO_MODE_ON) }
                SettingsRadioTile(
                    title = "关闭",
                    description = "始终关闭模拟动作，只使用 小红书 通知公开的真实操作",
                    selected = state.androidAutoCompatMode == Prefs.ANDROID_AUTO_MODE_OFF,
                    shape = settingsGroupItemShape(2, 3),
                ) { actions.setAndroidAutoCompatMode(Prefs.ANDROID_AUTO_MODE_OFF) }
            }
        }

        SettingsFootnote("请在 小红书 的消息通知设置中开启“通知显示消息内容”，否则隐藏详情通知将被保留原样。Android Auto 兼容模拟动作只补缺失项，不会发送到 小红书。")
    }
}

@Composable
private fun KeepAliveSection(state: SettingsUiState, actions: SettingsActions) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SettingsMasterSwitchCard(
            title = "前台保活（可选）",
            description = "开启后会显示常驻低优先级通知，并启用健康检查与断线监听重绑定；仅提高存活率，不能保证不被系统终止",
            checked = state.keepAliveEnabled,
            onCheckedChange = actions.setKeepAliveEnabled,
        )

        Column {
            SettingsGroupHeader("系统后台设置")
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsActionTile(
                    title = "打开电池优化设置",
                    summary = "将本应用设为不优化电池，减少后台被回收",
                    leadingIcon = Icons.Default.BatterySaver,
                    shape = settingsGroupItemShape(0, 2),
                    onClick = actions.openBatteryOptimization,
                )
                SettingsActionTile(
                    title = "打开应用详情",
                    summary = "配置厂商自启动、后台运行与其他系统权限",
                    leadingIcon = Icons.Default.AppSettingsAlt,
                    shape = settingsGroupItemShape(1, 2),
                    onClick = actions.openAppDetails,
                )
            }
        }

        SettingsFootnote("请在厂商系统设置中同时允许本应用自启动、后台运行，并将电池策略设为不优化。这里不会自动申请电池优化白名单。")
    }
}

@Composable
private fun DirectChatSection(
    state: SettingsUiState,
    actions: SettingsActions,
    onShowLearningChoices: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SettingsMasterSwitchCard(
            title = "气泡内直达聊天",
            description = "仅影响下一条新消息；遇到尚未学习的新会话时，自动学习可能短暂打开 小红书 以获取公开会话入口",
            checked = state.directChatEnabled,
            onCheckedChange = actions.setDirectChatEnabled,
        )

        Column {
            SettingsGroupHeader("会话学习")
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsActionTile(
                    title = "手动学习会话（会打开 小红书）",
                    summary = state.learningStatus,
                    leadingIcon = Icons.Default.School,
                    shape = settingsGroupItemShape(0, 3),
                    enabled = !state.learningBusy,
                    onClick = onShowLearningChoices,
                )
                SettingsActionTile(
                    title = "刷新当前通知 / shortcut",
                    summary = "不打开 小红书，重新同步快捷方式状态",
                    leadingIcon = Icons.Default.Refresh,
                    shape = settingsGroupItemShape(1, 3),
                    enabled = !state.learningBusy,
                    onClick = actions.refreshLearning,
                )
                SettingsActionTile(
                    title = "清除学习结果",
                    summary = "忘记已学习的直达路由记录",
                    leadingIcon = Icons.Default.DeleteSweep,
                    iconTint = MaterialTheme.colorScheme.error,
                    shape = settingsGroupItemShape(2, 3),
                    onClick = actions.forgetLearning,
                )
            }
        }

        SettingsFootnote("学习得到的直达路由仅驻留进程内存并用于系统 Shortcut；绝不写入日志或诊断报告。系统是否嵌入悬浮气泡窗口由 Android、系统桌面与 小红书 版本共同决定。")
    }
}

@Composable
private fun AppearanceSection(
    state: SettingsUiState,
    actions: SettingsActions,
    onShowIconDialog: () -> Unit,
) {
    val iconLabel = when (state.iconChoice) {
        Prefs.ICON_REDNOTE -> "小红书通知图标"
        Prefs.ICON_ORIGINAL -> "原应用图标"
        Prefs.ICON_CUSTOM -> "自定义"
        else -> "自动按类型切换"
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column {
            SettingsGroupHeader("头像处理")
            val monetContext = LocalContext.current
    var monetEnabled by remember { mutableStateOf(Prefs.isDynamicColorEnabled(monetContext)) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SettingsSwitchTile(
            title = "莫奈取色",
            description = "开启后跟随系统壁纸取色；关闭时使用小红书红品牌色渐变（默认关闭）",
            checked = monetEnabled,
            shape = settingsGroupItemShape(0, 3),
            onCheckedChange = { monetEnabled = it; Prefs.setDynamicColorEnabled(monetContext, it) },
        )
                SettingsSwitchTile(
                    title = "头像缓存",
                    description = "按不可逆哈希缓存私信、群聊与互动头像，在后续通知缺失图标时自动回填",
                    checked = state.avatarCacheEnabled,
                    shape = settingsGroupItemShape(0, 3),
                    onCheckedChange = actions.setAvatarCacheEnabled,
                )
                SettingsActionTile(
                    title = "清空头像缓存",
                    summary = state.avatarCacheSummary,
                    leadingIcon = Icons.Default.DeleteSweep,
                    iconTint = MaterialTheme.colorScheme.error,
                    shape = settingsGroupItemShape(1, 3),
                    onClick = actions.clearAvatarCache,
                )
                SettingsSwitchTile(
                    title = "圆形头像兼容",
                    description = "将方形头像中心裁剪为圆形透明位图，改善部分厂商的通知头像显示",
                    checked = state.circularAvatarEnabled,
                    shape = settingsGroupItemShape(2, 3),
                    onCheckedChange = actions.setCircularAvatarEnabled,
                )
            }
        }

        Column {
            SettingsGroupHeader("状态栏图标")
            SettingsActionTile(
                title = "通知小图标",
                summary = "修改状态栏单色小图标；通知卡片应用角标由系统绘制",
                shape = settingsGroupItemShape(0, 1),
                trailing = {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = iconLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                },
                onClick = onShowIconDialog,
            )
        }
    }
}

@Composable
private fun DiagnosticsSection(
    actions: SettingsActions,
    onOpenDiagnostics: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(
            onClick = onOpenDiagnostics,
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SettingsIcon(Icons.Default.BugReport, MaterialTheme.colorScheme.primary)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        "打开诊断中心",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        "小红书 与车机状态自检、厂商后台引导、重新绑定与脱敏报告",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }

        Column {
            SettingsGroupHeader("监听恢复")
            SettingsActionTile(
                title = "重新绑定监听服务",
                summary = "当通知不再触发进化时，请求系统重新连接监听服务",
                leadingIcon = Icons.Default.Sync,
                shape = settingsGroupItemShape(0, 1),
                onClick = actions.rebindListener,
            )
        }

        SettingsFootnote("会话学习相关功能已归类至「气泡聊天与学习」。诊断报告不含聊天正文、联系人、小红书号或凭据；最近事件仅保存在进程内存。")
    }
}

@Composable
private fun SettingsIcon(icon: ImageVector, color: Color) {
    Box(
        Modifier
            .size(42.dp)
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = color.copy(alpha = 0.16f),
            shape = CircleShape,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun PermissionItem(
    label: String,
    granted: Boolean,
    description: String,
    shape: Shape,
    onAction: () -> Unit,
) {
    Surface(
        onClick = onAction,
        shape = shape,
        color = settingsCardContainer(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        ListItem(
            headlineContent = { Text(label, fontWeight = FontWeight.Medium) },
            supportingContent = { Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant) },
            leadingContent = {
                SettingsIcon(
                    if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
                    if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            },
            trailingContent = {
                if (granted) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = "已授予",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                } else {
                    FilledTonalButton(onClick = onAction, shape = CircleShape) { Text("去设置") }
                }
            },
            colors = transparentListItemColors(),
            modifier = Modifier.padding(vertical = 6.dp),
        )
    }
}

@Composable
private fun transparentListItemColors() = ListItemDefaults.colors(containerColor = Color.Transparent)

@Composable
private fun DirectChatRiskDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("开启气泡内直达聊天？") },
        text = {
            Text(
                "确认开启时只保存开关，不刷新现有通知或 shortcut，也不会立即打开 小红书；功能从下一条新消息起生效。" +
                    "遇到尚未学习的新会话时，自动学习可能短暂打开 小红书 并影响未读状态。每条新通知最多触发一次；" +
                    "进程内至少间隔 60 秒、每小时最多 6 次。若回调未提供公开会话标识，气泡仍可通过跳转页转发原通知入口。" +
                    "关闭会立即失效在途结果，并取消当前进化通知以避免厂商系统触发旧气泡。"
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("了解风险并开启") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun IconChoiceDialog(
    currentChoice: String,
    hasCustomIcon: Boolean,
    onChooseImage: () -> Unit,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by rememberSaveable(currentChoice) { mutableStateOf(currentChoice) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("通知小图标") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                IconRadioItem("自动按类型切换", "私信/群聊、评论互动、推荐推送分别显示专属状态栏图标", selected == Prefs.ICON_AUTO) {
                    selected = Prefs.ICON_AUTO
                }
                IconRadioItem("小红书通知图标", "统一使用小红书通知进化单色气泡图标", selected == Prefs.ICON_REDNOTE) {
                    selected = Prefs.ICON_REDNOTE
                }
                IconRadioItem("原应用图标", "沿用 小红书 原始通知小图标", selected == Prefs.ICON_ORIGINAL) {
                    selected = Prefs.ICON_ORIGINAL
                }
                if (hasCustomIcon) {
                    IconRadioItem("自定义", "使用已保存的图片", selected == Prefs.ICON_CUSTOM) {
                        selected = Prefs.ICON_CUSTOM
                    }
                }
                TextButton(onClick = onChooseImage) { Text("选择自定义图片") }
                Text(
                    "透明图片使用透明度；不透明图片以亮度作为遮罩（白色显示，黑色透明）。选择成功后立即应用。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(selected) }) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun IconRadioItem(label: String, description: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = { Text(description) },
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        modifier = Modifier
            .clickable(onClick = onClick)
            .semantics { role = Role.RadioButton },
        colors = transparentListItemColors(),
    )
}

@Composable
private fun LearningChoicesDialog(
    choices: List<Pair<Conversation, String>>,
    onChoose: (Conversation, String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择会话并打开 小红书") },
        text = {
            Column(
                Modifier.widthIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("点击会发送一次该通知原始入口并打开对应应用，仅读取回调中的公开会话路由；返回后请刷新 shortcut。")
                if (choices.isEmpty()) Text("没有当前聊天通知，请等待新通知后再试。")
                choices.forEach { (conversation, token) ->
                    FilledTonalButton(
                        onClick = { onChoose(conversation, token) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("学习并打开：${conversation.title}") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
internal fun AnalyticsPrivacySettingsSection() {
    val context = LocalContext.current
    var analyticsEnabled by remember(context) {
        mutableStateOf(Prefs.isAnalyticsEnabled(context))
    }
    Column {
        SettingsGroupHeader("匿名使用统计")
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SettingsSwitchTile(
                title = "匿名使用统计",
                description = "用于了解版本分布与基础使用情况，关闭后完全停止上报",
                checked = analyticsEnabled,
                shape = settingsGroupItemShape(0, 2),
                leadingIcon = Icons.Default.BarChart,
                onCheckedChange = { enabled ->
                    analyticsEnabled = enabled
                    Prefs.setAnalyticsEnabled(context, enabled)
                },
            )
            Surface(
                shape = settingsGroupItemShape(1, 2),
                color = settingsCardContainer(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp).size(20.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "收集范围与隐私说明",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "仅在开启时上报本地随机生成的 UUID（client_id）及以下白名单字段：app_id、app_version、android_version、device_brand、feature、engagement_time_msec、session_id，事件仅限启动应用、通知处理活跃心跳（每 6 小时至多 1 次）、功能入口与更新检查。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "绝不收集任何通知标题或正文、联系人、账号或设备硬件标识，中转服务也不向统计后台转发 IP 与 UA。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

internal fun isListenerGranted(context: Context): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        ?: return false
    val component = ComponentName(context, RedNoteListenerService::class.java).flattenToString()
    return flat.split(":").any { it == component }
}

private fun isPostGranted(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

@Preview(name = "Phone", widthDp = 412, heightDp = 892, showBackground = true)
@Preview(name = "Tablet", widthDp = 840, heightDp = 900, showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    RedNoteNotifyEvoTheme(dynamicColor = false) {
        SettingsHomeContent(
            listenerGranted = true,
            postGranted = false,
            showPostPermission = true,
            onOpenCategory = {},
            onOpenAbout = {},
        )
    }
}
