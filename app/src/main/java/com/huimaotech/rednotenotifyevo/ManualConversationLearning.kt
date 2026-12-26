/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Memory-only conversation learning for RedNote bubble direct launch.
 * Only ShortcutManager receives a locally persisted direct route when enabled.
 */
object ManualConversationLearning {
    var status by mutableStateOf("尚未手动学习；学习会短暂打开小红书")
        private set
    var busy by mutableStateOf(false)
        private set
    @Volatile
    var lastCallbackSchema: String = "尚未收到回调"
        private set
    private val requests = LearningRequestGate()
    private val automatic = AutoLearningPolicy()

    private fun automaticFailed(
        conv: Conversation,
        stage: DiagnosticStage,
        dispatched: Boolean = false,
    ) {
        automatic.failed(conv, dispatched = dispatched)
        InMemoryDiagnostics.record(conv.sourceUserId, stage)
    }

    fun cancelPending() {
        requests.cancel()
        busy = false
        status = "在途学习已取消；不会应用旧回调"
    }

    fun considerAutomatic(context: Context, conv: Conversation) {
        if (!CurrentUserScope.accepts(conv) ||
            (conv.type != ConversationType.DIRECT && conv.type != ConversationType.GROUP) ||
            ConversationShortcuts.hasLearnedDirectRoute(context, conv)
        ) {
            InMemoryDiagnostics.record(conv.sourceUserId, DiagnosticStage.AUTO_LEARN_SKIP)
            return
        }
        when (automatic.decide(
            conv,
            Prefs.isAutoLearningEnabled(context),
            busy,
            android.os.SystemClock.elapsedRealtime(),
        )) {
            AutoLearningDecision.ADMITTED -> Unit
            AutoLearningDecision.BUSY -> {
                status = "自动学习忙碌：保留到下一条新通知重试"
                InMemoryDiagnostics.record(conv.sourceUserId, DiagnosticStage.AUTO_LEARN_BUSY)
                return
            }
            AutoLearningDecision.RATE_LIMITED -> {
                status = "自动学习限频：保留到下一条新通知重试"
                InMemoryDiagnostics.record(conv.sourceUserId, DiagnosticStage.AUTO_LEARN_RATE_LIMITED)
                return
            }
            else -> {
                InMemoryDiagnostics.record(conv.sourceUserId, DiagnosticStage.AUTO_LEARN_SKIP)
                return
            }
        }
        InMemoryDiagnostics.record(conv.sourceUserId, DiagnosticStage.AUTO_LEARN_STARTED)
        learn(context, conv, conv.snapshotToken, auto = true)
    }

    fun learn(activity: Context, conv: Conversation, token: String, auto: Boolean = false) {
        if (!CurrentUserScope.accepts(conv)) {
            status = "仅允许学习应用所在用户空间的小红书通知"
            if (auto) automaticFailed(conv, DiagnosticStage.AUTO_LEARN_RESULT, dispatched = false)
            return
        }
        if (auto && !Prefs.isAutoLearningEnabled(activity)) {
            automatic.failed(conv, dispatched = false)
            return
        }
        val pi = conv.contentIntent
        val key = conv.notificationKey
        if (busy) {
            if (auto) automaticFailed(conv, DiagnosticStage.AUTO_LEARN_BUSY, dispatched = false)
            return
        }
        if (pi == null ||
            !conv.isCurrentSnapshot(token, key, pi) ||
            pi.creatorPackage != RedNoteSourceApp.PACKAGE_NAME ||
            !CurrentUserScope.accepts(conv.sourceUserId, pi)
        ) {
            status = "通知已变化或入口不可用；下一条新通知可重试"
            if (auto) automaticFailed(conv, DiagnosticStage.AUTO_LEARN_RESULT, dispatched = false)
            return
        }
        val id = requests.begin() ?: run {
            if (auto) automaticFailed(conv, DiagnosticStage.AUTO_LEARN_BUSY, dispatched = false)
            return
        }
        val handler = Handler(Looper.getMainLooper())
        busy = true
        status = "已请求打开小红书，等待当前会话回调（不代表直达成功）"
        val timeout = Runnable {
            if (requests.finish(id)) {
                busy = false
                requests.cancel()
                status = if (auto) {
                    "自动学习超时；已停止自动重试（可在设置中手动学习）"
                } else {
                    "5 秒内未收到回调；本次已失效，可重新手动学习"
                }
                if (auto) automaticFailed(conv, DiagnosticStage.AUTO_LEARN_TIMEOUT, dispatched = true)
            }
        }
        handler.postDelayed(timeout, 5_000)
        try {
            pi.send(activity, 0, null, { returnedPi, intent, _, _, _ ->
                if (requests.finish(id)) {
                    busy = false
                    handler.removeCallbacks(timeout)
                    if ((auto && (!Prefs.isAutoLearningEnabled(activity) || !Prefs.isEnabled(activity))) ||
                        !conv.isCurrentSnapshot(token, key, pi) ||
                        returnedPi != pi
                    ) {
                        status = "回调对应的通知已失效；已停止本次自动重试"
                        if (auto) automaticFailed(conv, DiagnosticStage.AUTO_LEARN_RESULT, dispatched = true)
                    } else {
                        lastCallbackSchema = ConversationShortcuts.describeIntentSchema(
                            context = activity,
                            intent = intent,
                        )
                        val verbatimIntent = ConversationShortcuts.validateAndCopyCallbackIntent(activity, intent)
                        val route = try {
                            val resolvedClass = verbatimIntent?.component?.className
                                ?: intent?.component
                                    ?.takeIf { it.packageName == RedNoteSourceApp.PACKAGE_NAME }
                                    ?.className
                            val primitiveExtras = ConversationShortcuts.extractPrimitiveExtras(intent?.extras)
                            ShortcutTargetCore.extractRoute(
                                rawExtras = primitiveExtras,
                                targetClass = resolvedClass,
                                action = intent?.action,
                                dataUri = intent?.dataString,
                            )
                        } catch (_: RuntimeException) {
                            null
                        }
                        val launchableFallback = if (verbatimIntent == null && route != null) {
                            ConversationShortcuts.directIntent(activity, route)
                        } else {
                            null
                        }
                        val effectiveIntent = verbatimIntent ?: launchableFallback
                        if (effectiveIntent == null) {
                            status = if (auto) {
                                "回调未包含可直达的公开入口；已停止自动重试"
                            } else {
                                "回调未提供可直达的公开入口（已记录脱敏结构，可在诊断中心查看）"
                            }
                            if (auto) automaticFailed(conv, DiagnosticStage.AUTO_LEARN_MISSING_ROUTE, dispatched = true)
                        } else {
                            val supersededId = conv.conversationStableId
                            if (route != null) {
                                conv.learnedRoute = route
                                conv.conversationStableId = ConversationIdentityStore.bindLearnedRoute(
                                    activity, conv, route
                                )
                                conv.conversationIdentityKind = ConversationIdentityStore.Kind.STABLE
                            }
                            ConversationShortcuts.putLearnedIntent(
                                ConversationShortcuts.shortcutId(conv),
                                effectiveIntent,
                            )
                            conv.shortcutPushed = false
                            if (supersededId != conv.conversationStableId) {
                                ConversationShortcuts.retireSupersededShortcut(activity, supersededId)
                            }
                            conv.learningStatus = "已学习直达入口并绑定稳定会话身份"
                            status = conv.learningStatus
                            ConversationShortcuts.publish(activity, conv)
                            if (!ConversationShortcuts.isTargetPublished(activity, conv)) {
                                conv.shortcutPushed = false
                                conv.learningStatus = "稳定身份已保存；shortcut 暂未发布，本次使用普通消息通知"
                            }
                            RedNoteListenerService.repostConversation(activity, conv, silent = true)
                            status = conv.learningStatus
                            if (auto) {
                                InMemoryDiagnostics.record(conv.sourceUserId, DiagnosticStage.AUTO_LEARN_SUCCESS)
                            }
                        }
                    }
                }
            }, handler)
        } catch (_: Exception) {
            handler.removeCallbacks(timeout)
            busy = false
            requests.cancel()
            status = if (auto) {
                "自动学习发送失败；已停止自动重试（可在设置中手动学习）"
            } else {
                "原通知入口发送失败或已取消；未绑定，请等待新通知"
            }
            if (auto) automaticFailed(conv, DiagnosticStage.AUTO_LEARN_SEND_FAILED, dispatched = true)
        }
    }

    fun refresh(context: Context) {
        ConversationShortcuts.pruneOrphans(context)
        val current = ConversationStore.allForUser(CurrentUserScope.id())
            .filter(CurrentUserScope::accepts)
        if (current.isEmpty()) {
            status = "无当前通知；请等待新通知并重新学习"
            return
        }
        current.forEach { RedNoteListenerService.repostConversation(context, it, silent = true) }
        val learned = current.filter { it.learnedRoute != null }
        status = if (learned.isEmpty()) {
            "当前通知未学习（旧快照可能已失效）；请手动选择会话学习"
        } else {
            learned.map { it.learningStatus }.distinct().joinToString("\n")
        }
    }

    fun forget(context: Context, repostNotifications: Boolean = true) {
        requests.cancel()
        busy = false
        automatic.clearAttempted()
        ConversationShortcuts.clearLearnedIntents()
        ConversationStore.allForUser(CurrentUserScope.id())
            .filter(CurrentUserScope::accepts)
            .forEach {
                ConversationShortcuts.remove(context, it.nid, it.sourceUserId)
                it.snapshotToken = java.util.UUID.randomUUID().toString()
                it.routeToken = java.util.UUID.randomUUID().toString()
                it.learnedRoute = null
                it.shortcutPushed = false
                it.directChatEligible = false
                it.learningStatus = "已清除学习结果"
                if (repostNotifications) {
                    RedNoteListenerService.repostConversation(context, it, silent = true)
                }
            }
        status = if (repostNotifications) {
            "已清除内存学习结果并重置本地会话 shortcut；已打开的旧气泡请手动关闭"
        } else {
            "已关闭直达聊天并清理 shortcut；请等待下一条新消息"
        }
    }
}
