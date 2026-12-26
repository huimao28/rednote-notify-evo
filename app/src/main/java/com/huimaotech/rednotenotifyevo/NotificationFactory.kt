/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.content.LocusId
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.Person as CompatPerson

/** Pure channel routing policy for RedNote notifications. */
object RedNoteChannelPolicy {
    const val CHANNEL_DIRECT = "evo_xhs_direct"
    const val CHANNEL_GROUP = "evo_xhs_group"
    const val CHANNEL_INTERACTION = "evo_xhs_interaction"
    const val CHANNEL_PUSH = "evo_xhs_push"

    val ALL_PARENT_CHANNELS = listOf(
        CHANNEL_DIRECT,
        CHANNEL_GROUP,
        CHANNEL_INTERACTION,
        CHANNEL_PUSH,
    )

    fun parentChannelFor(type: ConversationType): String = when (type) {
        ConversationType.DIRECT, ConversationType.UNKNOWN -> CHANNEL_DIRECT
        ConversationType.GROUP -> CHANNEL_GROUP
        ConversationType.INTERACTION -> CHANNEL_INTERACTION
        ConversationType.PUSH -> CHANNEL_PUSH
    }
}

object RedNoteUnreadTrimPolicy {
    const val MAX_HISTORY_MESSAGES = 20
}

/** Builds evolved RedNote notifications and owns the four parent channels plus conversation sub-channels. */
object NotificationFactory {
    const val CHANNEL_DIRECT = RedNoteChannelPolicy.CHANNEL_DIRECT
    const val CHANNEL_GROUP = RedNoteChannelPolicy.CHANNEL_GROUP
    const val CHANNEL_INTERACTION = RedNoteChannelPolicy.CHANNEL_INTERACTION
    const val CHANNEL_PUSH = RedNoteChannelPolicy.CHANNEL_PUSH

    const val GROUP_UNIFIED = UnifiedConversationFoldingPolicy.GROUP_KEY
    const val SUMMARY_ID_UNIFIED = UnifiedConversationFoldingPolicy.SUMMARY_ID

    private const val REDNOTE_BRAND_COLOR_ARGB = 0xFFFF2442.toInt()

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_DIRECT,
                context.getString(R.string.channel_direct),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply { description = context.getString(R.string.channel_direct_desc) }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_GROUP,
                context.getString(R.string.channel_group),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply { description = context.getString(R.string.channel_group_desc) }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_INTERACTION,
                context.getString(R.string.channel_interaction),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = context.getString(R.string.channel_interaction_desc) }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_PUSH,
                context.getString(R.string.channel_push),
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = context.getString(R.string.channel_push_desc) }
        )
    }

    fun channelFor(conv: Conversation): String = RedNoteChannelPolicy.parentChannelFor(conv.type)

    fun ensureConversationChannel(context: Context, conv: Conversation): String {
        val parentId = channelFor(conv)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !conv.shortcutPushed) return parentId
        if (conv.type != ConversationType.DIRECT && conv.type != ConversationType.GROUP) return parentId
        val nm = context.getSystemService(NotificationManager::class.java) ?: return parentId
        val shortcutId = ConversationShortcuts.shortcutId(conv)
        val id = ConversationChannelPolicy.channelId(parentId, shortcutId)
        val existing = nm.getNotificationChannel(id)
        if (ConversationChannelPolicy.shouldCreate(existing != null, conv.shortcutPushed)) {
            val parent = nm.getNotificationChannel(parentId) ?: return parentId
            val channel = NotificationChannel(id, conv.title, parent.importance)
            channel.setConversationId(parentId, shortcutId)
            nm.createNotificationChannel(channel)
        } else if (existing != null && ConversationChannelPolicy.shouldUpdateName(
                existing.name?.toString(), conv.title
            )
        ) {
            existing.name = conv.title
            nm.createNotificationChannel(existing)
        }
        return if (nm.getNotificationChannel(id) != null) id else parentId
    }

    fun groupKeyFor(type: ConversationType): String = GROUP_UNIFIED

    private fun smallIcon(context: Context, conv: Conversation?): Icon {
        when (Prefs.iconChoice(context)) {
            Prefs.ICON_REDNOTE -> return Icon.createWithResource(context, R.drawable.ic_stat_rednote)
            Prefs.ICON_ORIGINAL -> conv?.smallIcon?.let { return it }
            Prefs.ICON_CUSTOM -> CustomNotificationIcon.load(context)?.let { return it }
        }
        if (conv != null) {
            return when (conv.type) {
                ConversationType.INTERACTION -> Icon.createWithResource(context, R.drawable.ic_stat_rednote_interaction)
                ConversationType.PUSH -> Icon.createWithResource(context, R.drawable.ic_stat_rednote_push)
                else -> Icon.createWithResource(context, R.drawable.ic_stat_rednote)
            }
        }
        return Icon.createWithResource(context, R.drawable.ic_stat_rednote)
    }

    private fun messagePerson(context: Context, conv: Conversation, sender: String, avatar: Icon?): Person {
        val circular = Prefs.isCircularAvatarEnabled(context)
        val senderIcon = when (conv.type) {
            ConversationType.GROUP, ConversationType.INTERACTION -> {
                AvatarDiskCache.getIcon(context, "sender", sender)?.let { cached ->
                    if (circular) AvatarIconProcessor.circularize(context, cached) ?: cached else cached
                } ?: avatar
            }
            else -> avatar
        }
        val builder = Person.Builder()
            .setName(sender)
            .setKey(ConversationPersonKeys.sender(ConversationShortcuts.shortcutId(conv), sender))
            .setBot(conv.type == ConversationType.PUSH)
        senderIcon?.let { builder.setIcon(it) }
        return builder.build()
    }

    private fun summaryLaunchIntent(context: Context): PendingIntent? {
        val pm = context.packageManager
        val launch = pm.getLaunchIntentForPackage(RedNoteSourceApp.PACKAGE_NAME)
            ?: pm.getLaunchIntentForPackage(context.packageName)
            ?: return null
        return PendingIntent.getActivity(
            context,
            0,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun compatPendingIntent(
        context: Context,
        conv: Conversation,
        action: String,
        mutable: Boolean,
    ): PendingIntent {
        val intent = Intent(context, AndroidAutoCompatActionReceiver::class.java).apply {
            this.action = action
            data = Uri.Builder().scheme("rne-aa-compat")
                .authority(context.packageName)
                .appendPath(conv.sourceUserId.toString())
                .appendPath(conv.nid.toString())
                .appendPath(conv.routeToken)
                .appendPath(action.substringAfterLast('.'))
                .build()
            putExtra(AndroidAutoCompatActionReceiver.EXTRA_NID, conv.nid)
            putExtra(AndroidAutoCompatActionReceiver.EXTRA_SOURCE_USER_ID, conv.sourceUserId)
            putExtra(AndroidAutoCompatActionReceiver.EXTRA_ROUTE_TOKEN, conv.routeToken)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (mutable) {
            PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_IMMUTABLE
        }
        return PendingIntent.getBroadcast(context, 0, intent, flags)
    }

    private fun deletePendingIntent(context: Context, conv: Conversation): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            conv.nid,
            Intent(context, EvolutionActionReceiver::class.java).apply {
                action = EvolutionActionReceiver.ACTION_DELETE
                putExtra(EvolutionActionReceiver.EXTRA_NID, conv.nid)
                putExtra(EvolutionActionReceiver.EXTRA_SOURCE_USER_ID, conv.sourceUserId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun clickTrampolinePendingIntent(context: Context, conv: Conversation): PendingIntent {
        val original = requireNotNull(conv.contentIntent) { "original RedNote contentIntent is required" }
        val intent = Intent(context, NotificationClickTrampolineActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.Builder().scheme("rne-click")
                .authority(context.packageName)
                .appendPath(conv.sourceUserId.toString())
                .appendPath(conv.nid.toString())
                .appendPath(conv.routeToken)
                .build()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(NotificationClickTrampolineActivity.EXTRA_NID, conv.nid)
            putExtra(NotificationClickTrampolineActivity.EXTRA_SOURCE_USER_ID, conv.sourceUserId)
            putExtra(NotificationClickTrampolineActivity.EXTRA_ROUTE_TOKEN, conv.routeToken)
            putExtra(NotificationClickTrampolineActivity.EXTRA_FALLBACK_CONTENT_INTENT, original)
        }
        return PendingIntent.getActivity(
            context,
            conv.nid,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun buildConversationNotification(
        context: Context,
        conv: Conversation,
        silent: Boolean,
    ): Notification {
        require(CurrentUserScope.accepts(conv)) { "conversation is outside current user" }
        val avatar = conv.displayLargeIcon(Prefs.isCircularAvatarEnabled(context))
        val selfName = context.getString(R.string.self_display_name)
        val style = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Notification.MessagingStyle(
                Person.Builder().setName(selfName).setKey(ConversationPersonKeys.SELF).setBot(false).build()
            )
        } else {
            @Suppress("DEPRECATION")
            Notification.MessagingStyle(selfName)
        }
        for (msg in conv.messages.takeLast(RedNoteUnreadTrimPolicy.MAX_HISTORY_MESSAGES)) {
            if (msg.sender != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                style.addMessage(msg.text, msg.timestamp, messagePerson(context, conv, msg.sender, avatar))
            } else {
                style.addMessage(msg.text, msg.timestamp, msg.sender)
            }
        }
        val metadata = ConversationMetadataPolicy.forConversation(conv.title, conv.type)
        style.conversationTitle = metadata.conversationTitle
        style.isGroupConversation = metadata.isGroupConversation

        val isChat = conv.type == ConversationType.DIRECT || conv.type == ConversationType.GROUP
        val subText = when (conv.type) {
            ConversationType.INTERACTION -> conv.interactionKind?.defaultTitle ?: "小红书互动"
            ConversationType.PUSH -> "小红书推荐"
            else -> RedNoteSourceApp.DISPLAY_NAME
        }

        val builder = Notification.Builder(context, ensureConversationChannel(context, conv))
            .setSmallIcon(smallIcon(context, conv))
            .setColor(REDNOTE_BRAND_COLOR_ARGB)
            .setCategory(
                when (conv.type) {
                    ConversationType.PUSH -> Notification.CATEGORY_RECOMMENDATION
                    ConversationType.INTERACTION -> Notification.CATEGORY_SOCIAL
                    else -> Notification.CATEGORY_MESSAGE
                }
            )
            .setContentTitle(conv.title)
            .setContentText(conv.messages.lastOrNull()?.text ?: "")
            .setSubText(subText)
            .setShowWhen(true)
            .setWhen(conv.messages.lastOrNull()?.timestamp ?: System.currentTimeMillis())
            .setContentIntent(clickTrampolinePendingIntent(context, conv))
            .setDeleteIntent(deletePendingIntent(context, conv))
            .setAutoCancel(true)
            .setGroup(GROUP_UNIFIED)
            .setStyle(style)
            .setOnlyAlertOnce(silent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            isChat &&
            ConversationPublicationPolicy.associateAsConversation(conv.shortcutPushed)
        ) {
            builder.setShortcutId(ConversationShortcuts.shortcutId(conv))
            builder.setLocusId(LocusId(ConversationShortcuts.shortcutId(conv)))
        }

        if (Prefs.isBubbleEnabled(context) &&
            conv.directChatEligible &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            isChat &&
            ConversationShortcuts.isTargetPublished(context, conv)
        ) {
            builder.setBubbleMetadata(
                Notification.BubbleMetadata.Builder(ConversationShortcuts.shortcutId(conv))
                    .setDesiredHeight(Int.MAX_VALUE)
                    .build()
            )
        }
        avatar?.let { builder.setLargeIcon(it) }
        val unread = AndroidAutoUnreadCountPolicy.count(conv.lastCounter, conv.messages.size)
        builder.setNumber(unread)

        if (isChat) {
            val replyEnabled = Prefs.isReplyEnabled(context)
            val replyIntent = conv.replyPendingIntent
            val replyInputs = conv.replyRemoteInputs
            val plan = AndroidAutoCompatPolicy.plan(
                enabled = Prefs.isAndroidAutoCompatActionsEnabled(context),
                hasRealReply = replyEnabled && replyIntent != null && replyInputs.isNotEmpty(),
                hasRealMarkRead = conv.readPendingIntent != null,
            )
            when (plan.reply) {
                CompatActionKind.REAL -> {
                    val actionBuilder = Notification.Action.Builder(
                        conv.replySourceAction?.getIcon()
                            ?: Icon.createWithResource(context, R.drawable.ic_stat_rednote),
                        context.getString(R.string.action_reply),
                        requireNotNull(replyIntent),
                    )
                    replyInputs.forEach(actionBuilder::addRemoteInput)
                    actionBuilder.setAllowGeneratedReplies(
                        conv.replySourceAction?.allowGeneratedReplies ?: true
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        actionBuilder.setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
                    }
                    builder.addAction(actionBuilder.build())
                }
                CompatActionKind.SIMULATED -> if (replyEnabled) {
                    val remoteInput = android.app.RemoteInput.Builder(
                        AndroidAutoCompatPolicy.REMOTE_INPUT_RESULT_KEY
                    ).setLabel(context.getString(R.string.action_reply_simulated)).build()
                    val actionBuilder = Notification.Action.Builder(
                        Icon.createWithResource(context, R.drawable.ic_stat_rednote),
                        context.getString(R.string.action_reply_simulated),
                        compatPendingIntent(
                            context,
                            conv,
                            AndroidAutoCompatActionReceiver.ACTION_SIMULATED_REPLY,
                            mutable = true,
                        ),
                    ).addRemoteInput(remoteInput)
                        .setAllowGeneratedReplies(true)
                        .addExtras(Bundle().apply {
                            putBoolean(
                                AndroidAutoCompatPolicy.EXTRA_SHOWS_USER_INTERFACE,
                                AndroidAutoCompatPolicy.REPLY_SHOWS_USER_INTERFACE,
                            )
                        })
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        actionBuilder.setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
                    }
                    builder.addAction(actionBuilder.build())
                }
                CompatActionKind.NONE -> Unit
            }

            when (plan.markRead) {
                CompatActionKind.REAL -> {
                    val actionBuilder = Notification.Action.Builder(
                        conv.readSourceAction?.getIcon()
                            ?: Icon.createWithResource(context, R.drawable.ic_stat_rednote),
                        context.getString(R.string.action_mark_read),
                        requireNotNull(conv.readPendingIntent),
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        actionBuilder.setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ)
                    }
                    builder.addAction(actionBuilder.build())
                }
                CompatActionKind.SIMULATED -> {
                    val actionBuilder = Notification.Action.Builder(
                        Icon.createWithResource(context, R.drawable.ic_stat_rednote),
                        context.getString(R.string.action_mark_read_simulated),
                        compatPendingIntent(
                            context,
                            conv,
                            AndroidAutoCompatActionReceiver.ACTION_SIMULATED_MARK_READ,
                            mutable = false,
                        ),
                    ).addExtras(Bundle().apply {
                        putBoolean(
                            AndroidAutoCompatPolicy.EXTRA_SHOWS_USER_INTERFACE,
                            AndroidAutoCompatPolicy.MARK_READ_SHOWS_USER_INTERFACE,
                        )
                    })
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        actionBuilder.setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ)
                    }
                    builder.addAction(actionBuilder.build())
                }
                CompatActionKind.NONE -> Unit
            }
        }

        return builder.build().also { notification ->
            notification.extras.putInt("android.conversationUnreadMessageCount", unread)
            if (isChat) {
                val compatStyle = NotificationCompat.MessagingStyle(
                    CompatPerson.Builder()
                        .setName(selfName)
                        .setKey(ConversationPersonKeys.SELF)
                        .setBot(false)
                        .build()
                ).setConversationTitle(metadata.conversationTitle)
                    .setGroupConversation(metadata.isGroupConversation)
                conv.messages.takeLast(RedNoteUnreadTrimPolicy.MAX_HISTORY_MESSAGES).forEach { message ->
                    val sender = message.sender?.let { name ->
                        CompatPerson.Builder()
                            .setName(name)
                            .setKey(ConversationPersonKeys.sender(ConversationShortcuts.shortcutId(conv), name))
                            .setBot(false)
                            .build()
                    }
                    compatStyle.addMessage(message.text, message.timestamp, sender)
                }
                compatStyle.addCompatExtras(notification.extras)
            }
        }
    }

    sealed class SummarySyncPlan {
        data class Post(val notification: Notification) : SummarySyncPlan()
        data object Cancel : SummarySyncPlan()
        data object NoChange : SummarySyncPlan()
    }

    private fun summaryChannelId(context: Context): String {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return CHANNEL_DIRECT
        return RedNoteChannelPolicy.ALL_PARENT_CHANNELS.firstOrNull { id ->
            val ch = nm.getNotificationChannel(id)
            ch != null && ch.importance != NotificationManager.IMPORTANCE_NONE
        } ?: CHANNEL_DIRECT
    }

    fun planSummarySync(
        context: Context,
        excludeIds: Set<Int> = emptySet(),
        freshlyPostedIds: Set<Int> = emptySet(),
        onlyIfChanged: Boolean = false,
    ): SummarySyncPlan {
        val nm = context.getSystemService(NotificationManager::class.java)
        val activeShade = runCatching { nm?.activeNotifications?.toList().orEmpty() }
            .getOrDefault(emptyList())
            .mapNotNull { sbn ->
                val n = sbn.notification ?: return@mapNotNull null
                val isGroupSummary = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0
                val isBubbleSuppressed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                    (n.flags and Notification.FLAG_BUBBLE) != 0 &&
                    n.bubbleMetadata?.isNotificationSuppressed == true
                val title = n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                val text = n.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                UnifiedConversationFoldingPolicy.ActiveShadeEntry(
                    id = sbn.id,
                    groupKey = n.group,
                    isGroupSummary = isGroupSummary,
                    isBubbleSuppressed = isBubbleSuppressed,
                    title = title,
                    lastMessage = text,
                    postTime = n.`when`.takeIf { it > 0L } ?: sbn.postTime,
                )
            }
        val merged = UnifiedConversationFoldingPolicy.mergeWithActiveShade(
            conversations = ConversationStore.allForUser(CurrentUserScope.id()),
            activeShade = activeShade,
            ignoredIds = RedNoteListenerService.nonConversationNotificationIds() + excludeIds,
            freshlyPostedIds = freshlyPostedIds,
        )
        val policy = UnifiedConversationFoldingPolicy.evaluate(merged)
        val summaryText = "${policy.totalCount} 个会话有新消息"
        if (onlyIfChanged && !UnifiedConversationFoldingPolicy.shouldUpdateSummary(
                activeShade = activeShade,
                result = policy,
                summaryText = summaryText,
                summaryId = SUMMARY_ID_UNIFIED,
            )
        ) {
            return SummarySyncPlan.NoChange
        }
        if (!policy.showSummary) return SummarySyncPlan.Cancel
        val latestTimestamp = policy.entries.firstOrNull()?.lastTimestamp ?: System.currentTimeMillis()
        val style = Notification.InboxStyle().setBigContentTitle("小红书通知进化")
        policy.entries.forEach { entry ->
            style.addLine("${entry.title}：${entry.lastMessage}")
        }
        style.setSummaryText(summaryText)
        val notification = Notification.Builder(context, summaryChannelId(context))
            .setSmallIcon(smallIcon(context, null))
            .setColor(REDNOTE_BRAND_COLOR_ARGB)
            .setContentTitle("小红书通知进化")
            .setContentText(summaryText)
            .setShowWhen(true)
            .setWhen(latestTimestamp)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setGroup(GROUP_UNIFIED)
            .setGroupSummary(true)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
            .setContentIntent(summaryLaunchIntent(context))
            .setAutoCancel(true)
            .setStyle(style)
            .setOnlyAlertOnce(true)
            .build()
        return SummarySyncPlan.Post(notification)
    }

    fun buildSummaryNotification(
        context: Context,
        excludeIds: Set<Int> = emptySet(),
        freshlyPostedIds: Set<Int> = emptySet(),
    ): Notification? = when (val plan = planSummarySync(context, excludeIds, freshlyPostedIds)) {
        is SummarySyncPlan.Post -> plan.notification
        SummarySyncPlan.Cancel, SummarySyncPlan.NoChange -> null
    }
}
