/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Standalone NotificationListenerService for RedNote (小红书 / com.xingin.xhs).
 *
 * Flow: RedNote posts -> onNotificationPosted -> filter ongoing/progress/push ->
 * parse DM/group/interaction/push -> cache/circularize avatar -> archive ->
 * cancel original -> post evolved MessagingStyle notification under RNE channels ->
 * maintain unified summary when >= 2 active conversations exist.
 */
class RedNoteListenerService : NotificationListenerService() {
    private val ownRemovals = linkedSetOf<Triple<Int, String, Long>>()
    private var androidAutoLiveData: LiveData<Int>? = null
    private var androidAutoLastApplied: Boolean? = null

    private val androidAutoObserver = Observer<Int> { rawType ->
        val type = AndroidAutoConnectionMonitor.mapConnectionType(rawType)
        AndroidAutoConnectionStateStore.update(type)
        if (Prefs.androidAutoCompatMode(this) != Prefs.ANDROID_AUTO_MODE_AUTO) return@Observer
        val enabled = AndroidAutoCompatAutoPolicy.simulatedActionsEnabled(type) ?: return@Observer
        if (androidAutoLastApplied == enabled &&
            Prefs.isAndroidAutoCompatActionsEnabled(this) == enabled
        ) return@Observer
        androidAutoLastApplied = enabled
        if (Prefs.isAndroidAutoCompatActionsEnabled(this) != enabled) {
            Prefs.setAndroidAutoCompatAutoEffective(this, enabled)
            Log.i(TAG, "Android Auto auto-toggle simulated actions enabled=$enabled rawType=$rawType")
        }
    }

    private fun replaceOriginal(sbn: StatusBarNotification) {
        val marker = Triple(sbn.userId, sbn.key, sbn.postTime)
        ownRemovals.add(marker)
        if (ownRemovals.size > 128) ownRemovals.remove(ownRemovals.first())
        try {
            cancelNotification(sbn.key)
        } catch (e: RuntimeException) {
            ownRemovals.remove(marker)
            throw e
        }
    }

    private fun sourceUserForProcessing(sbn: StatusBarNotification): Int? {
        val sourceUserId = sbn.userId
        val currentUserId = CurrentUserScope.id()
        if (UserIsolationPolicy.decide(sourceUserId, currentUserId, null) ==
            UserIsolationDecision.IGNORE_SOURCE_USER
        ) {
            InMemoryDiagnostics.record(sourceUserId, DiagnosticStage.FOREIGN_USER)
            return null
        }
        return UserIsolationPolicy.normalizeSourceUserId(sourceUserId, currentUserId)
    }

    private fun captureBridgeActions(notification: Notification, conv: Conversation) {
        val actions = notification.actions?.toList().orEmpty()
        val standard = actions.mapIndexed { index, action ->
            val inputs = action.remoteInputs?.toList().orEmpty()
            ActionCandidate(
                index = index,
                hasPendingIntent = action.actionIntent != null,
                remoteInputResultKeys = inputs.map { it.resultKey },
                allowsFreeFormInput = inputs.any { it.allowFreeFormInput },
                semanticAction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    action.semanticAction
                } else 0,
            )
        }
        val car = Notification.CarExtender(notification).unreadConversation
        val carRemoteInput = car?.remoteInput
        val selection = AndroidAutoActionPolicy.select(
            standard = standard,
            carReply = carRemoteInput?.let {
                ActionCandidate(-1, car.replyPendingIntent != null, listOf(it.resultKey), it.allowFreeFormInput)
            },
            carRead = car?.let { ActionCandidate(-2, it.readPendingIntent != null) },
        )

        conv.replyPendingIntent = null
        conv.replyRemoteInputs = emptyList()
        conv.replySourceAction = null
        conv.readPendingIntent = null
        conv.readSourceAction = null

        selection.reply?.let { selected ->
            if (selected.source == ActionBridgeSource.STANDARD) {
                val source = actions[selected.index]
                conv.replyPendingIntent = source.actionIntent
                conv.replyRemoteInputs = source.remoteInputs?.toList().orEmpty()
                conv.replySourceAction = source
            } else {
                conv.replyPendingIntent = car?.replyPendingIntent
                conv.replyRemoteInputs = listOfNotNull(carRemoteInput)
            }
        }
        selection.markRead?.let { selected ->
            if (selected.source == ActionBridgeSource.STANDARD) {
                val source = actions[selected.index]
                conv.readPendingIntent = source.actionIntent
                conv.readSourceAction = source
            } else {
                conv.readPendingIntent = car?.readPendingIntent
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        listenerConnected.set(true)
        NotificationFactory.ensureChannels(this)
        KeepAliveCoordinator.restoreIfEnabled(this)
        ConversationStore.removeOtherUsers(CurrentUserScope.id())
        reconcileNotifications(this)
        seedOwnBubbleStates()
        try {
            val liveData = CarConnection(this).type
            androidAutoLiveData = liveData
            liveData.observeForever(androidAutoObserver)
        } catch (t: Throwable) {
            Log.w(TAG, "CarConnection unavailable: ${t.javaClass.simpleName}")
        }
        InMemoryDiagnostics.record(CurrentUserScope.id(), DiagnosticStage.LISTENER_CONNECTED)
    }

    private fun seedOwnBubbleStates() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val nm = notificationManager(this) ?: return
        val active = runCatching { nm.activeNotifications?.toList().orEmpty() }
            .getOrDefault(emptyList())
        val snapshots = active
            .filter { it.id !in NON_CONVERSATION_NOTIFICATION_IDS }
            .mapNotNull { sbn ->
                val n = sbn.notification ?: return@mapNotNull null
                val isBubble = (n.flags and Notification.FLAG_BUBBLE) != 0
                val meta = n.bubbleMetadata
                val isOpened = isBubble && meta != null &&
                    (meta.isNotificationSuppressed || meta.autoExpandBubble)
                ActiveOwnBubbleSnapshot(
                    id = sbn.id,
                    isBubble = isBubble,
                    isOpened = isOpened,
                )
            }
        bubbleExclusivity.seedFromActive(snapshots)
    }

    private fun handleOwnNotificationPosted(sbn: StatusBarNotification) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (sourceUserForProcessing(sbn) == null) return
        if (sbn.id in NON_CONVERSATION_NOTIFICATION_IDS) return
        val n = sbn.notification ?: return
        val isBubble = (n.flags and Notification.FLAG_BUBBLE) != 0
        val meta = n.bubbleMetadata
        val trigger = bubbleExclusivity.onOwnNotificationPosted(
            nid = sbn.id,
            isBubble = isBubble,
            isSuppressed = isBubble && meta?.isNotificationSuppressed == true,
            isAutoExpand = isBubble && meta?.autoExpandBubble == true,
            nowMillis = SystemClock.elapsedRealtime(),
        )
        when (trigger) {
            BubbleOpenTrigger.NONE -> refreshSummaries(this, onlyIfChanged = true)
            BubbleOpenTrigger.FROM_SHADE -> {
                val closed = closeOtherBubbles(this, keepNid = sbn.id, onlyOpened = false)
                if (closed > 0) {
                    Log.i(TAG, "Closed $closed other active bubble(s) on shade open for keepNid=${sbn.id}")
                } else {
                    refreshSummaries(this)
                }
            }
            BubbleOpenTrigger.FROM_STACK -> {
                val closed = closeOtherBubbles(this, keepNid = sbn.id, onlyOpened = true)
                if (closed > 0) {
                    Log.i(TAG, "Closed $closed other opened bubble(s) on stack open for keepNid=${sbn.id}")
                } else {
                    refreshSummaries(this)
                }
            }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        listenerConnected.set(false)
        bubbleExclusivity.clear()
        androidAutoLiveData?.removeObserver(androidAutoObserver)
        androidAutoLiveData = null
        InMemoryDiagnostics.record(CurrentUserScope.id(), DiagnosticStage.LISTENER_DISCONNECTED)
    }

    private fun canPostNotifications(): Boolean {
        val nm = notificationManager(this) ?: return false
        if (!nm.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return true
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName == packageName) {
            handleOwnNotificationPosted(sbn)
            return
        }
        if (!RedNoteSourceApp.matchesPackage(sbn.packageName)) return
        InMemoryDiagnostics.record(sbn.userId, DiagnosticStage.RECEIVED)
        if (!Prefs.isEnabled(this)) {
            InMemoryDiagnostics.record(sbn.userId, DiagnosticStage.SKIPPED_DISABLED)
            return
        }

        val sourceUserId = sourceUserForProcessing(sbn) ?: return
        val notification = sbn.notification ?: return

        if (!canPostNotifications()) {
            InMemoryDiagnostics.record(sourceUserId, DiagnosticStage.MISSING_POST_PERMISSION)
            return
        }

        // Skip ongoing, foreground-service, group-summary, and progress notifications (uploads, playback, etc.)
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0 ||
            (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        ) {
            InMemoryDiagnostics.record(sourceUserId, DiagnosticStage.SKIPPED_NON_CHAT)
            return
        }
        val category = notification.category
        if (category == Notification.CATEGORY_PROGRESS ||
            category == Notification.CATEGORY_TRANSPORT ||
            category == Notification.CATEGORY_SERVICE ||
            category == Notification.CATEGORY_CALL
        ) {
            InMemoryDiagnostics.record(sourceUserId, DiagnosticStage.SKIPPED_NON_CHAT)
            return
        }
        val extras = notification.extras
        if (extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0 ||
            extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        ) {
            InMemoryDiagnostics.record(sourceUserId, DiagnosticStage.SKIPPED_NON_CHAT)
            return
        }
        if (notification.contentIntent == null) {
            InMemoryDiagnostics.record(sourceUserId, DiagnosticStage.SKIPPED_NO_INTENT)
            return
        }

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
                ?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.lastOrNull()?.toString()
        val ticker = notification.tickerText?.toString()
        val isGroupHint = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)
        val convTitleHint = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        val sourceChannelId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) notification.channelId else null

        val parsed = RedNoteNotificationParser.parse(
            title = title,
            content = text,
            ticker = ticker,
            sourceChannelId = sourceChannelId,
            isGroupConversationHint = isGroupHint,
            conversationTitleHint = convTitleHint,
        )
        lastNotificationSchema =
            "ch=${sourceChannelId ?: "null"} flags=0x${Integer.toHexString(notification.flags)} " +
                "cat=${category ?: "null"} hasTitle=${!title.isNullOrBlank()} hasText=${!text.isNullOrBlank()} " +
                "parsed=${parsed?.javaClass?.simpleName ?: "null"}"

        if (parsed == null) {
            InMemoryDiagnostics.record(sourceUserId, DiagnosticStage.PARSE_SKIPPED)
            return
        }

        when (parsed) {
            is ParsedRedNoteNotification.HiddenMessage -> {
                InMemoryDiagnostics.record(sourceUserId, DiagnosticStage.SKIPPED_HIDDEN)
                return
            }
            is ParsedRedNoteNotification.GroupMessage -> {
                if (!Prefs.isGroupEnabled(this)) {
                    InMemoryDiagnostics.record(sourceUserId, DiagnosticStage.SKIPPED_DISABLED)
                    return
                }
            }
            is ParsedRedNoteNotification.InteractionMessage -> {
                if (!Prefs.isInteractionEnabled(this)) {
                    InMemoryDiagnostics.record(sourceUserId, DiagnosticStage.SKIPPED_DISABLED)
                    return
                }
            }
            is ParsedRedNoteNotification.PushNotification -> {
                if (!Prefs.isPushEvolutionEnabled(this)) {
                    InMemoryDiagnostics.record(sourceUserId, DiagnosticStage.SKIPPED_PUSH)
                    return
                }
            }
            is ParsedRedNoteNotification.DirectMessage -> Unit
        }

        NotificationFactory.ensureChannels(this)
        val postTime = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        val conv = applyParsed(sbn, notification, parsed, sourceUserId, postTime) ?: return

        // Post evolved notification FIRST so a failure never swallows the original RedNote notification.
        val posted = try {
            repostConversation(this, conv, silent = false)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to post evolved notification: ${t.javaClass.simpleName}", t)
            lastNotificationSchema += " postErr=${t.javaClass.simpleName}"
            InMemoryDiagnostics.record(sourceUserId, DiagnosticStage.POST_FAILED)
            false
        }
        if (!posted) return

        try {
            replaceOriginal(sbn)
        } catch (_: RuntimeException) {
            InMemoryDiagnostics.record(sourceUserId, DiagnosticStage.CANCEL_FAILED)
        }

        HistoryRecorder.recordEvolved(this, conv)
        AppTelemetry.trackNotificationProcessed(this)
        InMemoryDiagnostics.record(sourceUserId, DiagnosticStage.EVOLVED)

        if (conv.type == ConversationType.DIRECT || conv.type == ConversationType.GROUP) {
            ManualConversationLearning.considerAutomatic(this, conv)
        }
    }

    private fun applyParsed(
        sbn: StatusBarNotification,
        notification: Notification,
        parsed: ParsedRedNoteNotification,
        sourceUserId: Int,
        postTime: Long,
    ): Conversation? {
        val convKey: String
        val convTitle: String
        val convType: ConversationType
        val interactionKind: InteractionKind?
        val senderName: String
        val messageText: String
        val unreadCount: Int
        val explicitCount: Boolean

        when (parsed) {
            is ParsedRedNoteNotification.DirectMessage -> {
                convKey = RedNoteNotificationParser.chatConversationKey(parsed.sender)
                convTitle = parsed.sender
                convType = ConversationType.DIRECT
                interactionKind = null
                senderName = parsed.sender
                messageText = parsed.message
                unreadCount = parsed.unreadCount
                explicitCount = parsed.explicitCount
            }
            is ParsedRedNoteNotification.GroupMessage -> {
                convKey = RedNoteNotificationParser.chatConversationKey(parsed.groupName)
                convTitle = parsed.groupName
                convType = ConversationType.GROUP
                interactionKind = null
                senderName = parsed.sender
                messageText = if (parsed.mentionedMe) "[有人@我] ${parsed.message}" else parsed.message
                unreadCount = parsed.unreadCount
                explicitCount = parsed.explicitCount
            }
            is ParsedRedNoteNotification.InteractionMessage -> {
                convKey = "int:${parsed.kind.name}"
                convTitle = parsed.kind.defaultTitle
                convType = ConversationType.INTERACTION
                interactionKind = parsed.kind
                senderName = parsed.actor
                messageText = parsed.content
                unreadCount = parsed.unreadCount
                explicitCount = false
            }
            is ParsedRedNoteNotification.PushNotification -> {
                convKey = "push:${parsed.title}"
                convTitle = parsed.title
                convType = ConversationType.PUSH
                interactionKind = null
                senderName = parsed.title
                messageText = parsed.content
                unreadCount = 1
                explicitCount = false
            }
            is ParsedRedNoteNotification.HiddenMessage -> return null
        }

        val nid = RedNoteNotificationParser.conversationNid(convKey)
        val conv = ConversationStore.getOrCreate(nid, convTitle, sourceUserId, CurrentUserScope.id())
        val effectiveType = RedNoteNotificationParser.mergeConversationType(conv.type, convType)
        conv.type = effectiveType
        conv.interactionKind = interactionKind
        conv.smallIcon = notification.smallIcon
        conv.replaceSnapshot(
            key = sbn.key,
            postTime = postTime,
            pi = notification.contentIntent,
            identity = convKey,
        )
        conv.directChatEligible = Prefs.isDirectChatEnabled(this) &&
            (effectiveType == ConversationType.DIRECT || effectiveType == ConversationType.GROUP)

        if (conv.conversationStableId.isEmpty()) {
            val resolved = ConversationIdentityStore.resolve(
                context = this,
                nid = nid,
                sourceUserId = sourceUserId,
                type = effectiveType,
                conversationKey = convKey,
                sourceIdentity = convKey,
            )
            conv.conversationStableId = resolved.id
            conv.conversationIdentityKind = resolved.kind
        }

        captureBridgeActions(notification, conv)

        // Avatar extraction (largeIcon / extras / Person / RemoteViews), caching & circularization
        val circular = Prefs.isCircularAvatarEnabled(this)
        val avatarResult = RedNoteAvatarExtractor.extract(this, notification)
        val incomingIcon = avatarResult.icon
        lastNotificationSchema += " avatar=${avatarResult.source}"
        val cacheScope = when (effectiveType) {
            ConversationType.DIRECT, ConversationType.GROUP -> "chat"
            ConversationType.INTERACTION -> "sender"
            else -> "push"
        }
        if (incomingIcon != null) {
            conv.updateLargeIcon(this, incomingIcon, circular)
            val cacheIdentity = if (effectiveType == ConversationType.INTERACTION) senderName else convTitle
            AvatarDiskCache.putIcon(this, cacheScope, cacheIdentity, incomingIcon)
        } else if (conv.originalLargeIcon == null) {
            val cached = AvatarDiskCache.getIcon(this, cacheScope, convTitle)
                ?: if (effectiveType == ConversationType.GROUP) {
                    AvatarDiskCache.getIcon(this, "group", convTitle)
                } else {
                    AvatarDiskCache.getIcon(this, "sender", convTitle)
                }
            if (cached != null) {
                conv.updateLargeIcon(this, cached, circular)
            }
        }

        val last = conv.messages.lastOrNull()
        val isDuplicate = last != null &&
            last.sender == senderName &&
            last.text == messageText &&
            kotlin.math.abs(postTime - last.timestamp) < 1_500L
        if (!isDuplicate) {
            conv.messages.add(ChatMessage(text = messageText, sender = senderName, timestamp = postTime))
            if (conv.messages.size > RedNoteUnreadTrimPolicy.MAX_HISTORY_MESSAGES) {
                conv.messages.removeAt(0)
            }
        }
        conv.lastCounter = if (explicitCount) unreadCount else maxOf(conv.messages.size, unreadCount)
        return conv
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification?,
        rankingMap: RankingMap?,
        reason: Int,
    ) {
        if (sbn == null) return
        if (sbn.packageName == packageName) {
            val userId = sourceUserForProcessing(sbn)
            if (userId != null) {
                bubbleExclusivity.onNotificationRemoved(sbn.id)
                if (sbn.id !in NON_CONVERSATION_NOTIFICATION_IDS) {
                    ConversationStore.remove(sbn.id, userId)
                    refreshSummaries(this, excludeIds = setOf(sbn.id))
                }
            }
            return
        }
        if (!RedNoteSourceApp.matchesPackage(sbn.packageName)) return
        val marker = Triple(sbn.userId, sbn.key, sbn.postTime)
        val removedOwn = ownRemovals.remove(marker)
        // Never wipe our own evolved notification when the original was cancelled by a listener.
        if (removedOwn || reason == REASON_LISTENER_CANCEL || reason == REASON_LISTENER_CANCEL_ALL) {
            return
        }
        val sourceUserId = sourceUserForProcessing(sbn) ?: return
        val matching = if (reason == REASON_APP_CANCEL_ALL) {
            ConversationStore.allForUser(sourceUserId)
        } else {
            ConversationStore.findByNotificationKey(sbn.key, sourceUserId)
        }
        for (conv in matching) {
            ConversationStore.remove(conv.nid, conv.sourceUserId)
            cancelEvolved(this, conv.nid, conv.sourceUserId)
        }
    }

    companion object {
        private const val TAG = "RNE.Listener"
        private val listenerConnected = AtomicBoolean(false)
        private val bubbleExclusivity = BubbleExclusivityTracker()
        private val NON_CONVERSATION_NOTIFICATION_IDS: Set<Int> = buildSet {
            add(NotificationFactory.SUMMARY_ID_UNIFIED)
            UnifiedConversationFoldingPolicy.LEGACY_SUMMARY_IDS.forEach(::add)
            add(OptionalKeepAliveService.NOTIFICATION_ID)
        }
        @Volatile var lastNotificationSchema: String = "尚未收到小红书通知"
            private set

        internal fun nonConversationNotificationIds(): Set<Int> = NON_CONVERSATION_NOTIFICATION_IDS

        fun isListenerConnected(): Boolean = listenerConnected.get()

        private fun notificationManager(context: Context): NotificationManager? =
            context.getSystemService(NotificationManager::class.java)

        /** Records a trampoline bubble launch and closes other already-opened bubbles. */
        fun onBubbleLaunched(context: Context, keepNid: Int): Int {
            bubbleExclusivity.onBubbleLaunched(keepNid)
            return closeOtherBubbles(context, keepNid, onlyOpened = true)
        }

        /**
         * Closes other active bubbles created by this app via NotificationManager.cancel,
         * without demoting notifications or removing conversation shortcuts/channels.
         */
        fun closeOtherBubbles(context: Context, keepNid: Int, onlyOpened: Boolean): Int {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0
            val nm = notificationManager(context) ?: return 0
            val currentUserId = CurrentUserScope.id()
            val active = runCatching { nm.activeNotifications?.toList().orEmpty() }
                .getOrDefault(emptyList())
            val previouslyOpened = if (onlyOpened) bubbleExclusivity.openedIdsSnapshot() else emptySet()
            val targets = BubbleExclusivityPolicy.otherBubbleIdsToClose(
                active = active.map { sbn ->
                    val n = sbn.notification
                    val isBubble = n != null && (n.flags and Notification.FLAG_BUBBLE) != 0
                    val meta = n?.bubbleMetadata
                    val isOpened = isBubble && meta != null &&
                        (meta.isNotificationSuppressed || meta.autoExpandBubble)
                    ActiveOwnNotification(
                        id = sbn.id,
                        isBubble = isBubble,
                        isOpened = isOpened,
                    )
                },
                keepNid = keepNid,
                ignoredIds = NON_CONVERSATION_NOTIFICATION_IDS,
                onlyOpened = onlyOpened,
                previouslyOpenedIds = previouslyOpened,
            )
            val closedIds = LinkedHashSet<Int>()
            for (targetId in targets) {
                val matching = active.firstOrNull { it.id == targetId }
                if (matching != null) {
                    nm.cancel(matching.tag, targetId)
                } else {
                    nm.cancel(targetId)
                }
                ConversationStore.remove(targetId, currentUserId)
                bubbleExclusivity.onNotificationRemoved(targetId)
                closedIds.add(targetId)
            }
            if (closedIds.isNotEmpty()) {
                refreshSummaries(context, excludeIds = closedIds)
            }
            return closedIds.size
        }

        fun repostConversation(context: Context, conv: Conversation, silent: Boolean): Boolean {
            if (!CurrentUserScope.accepts(conv)) return false
            val nm = notificationManager(context) ?: return false
            if (conv.type == ConversationType.DIRECT || conv.type == ConversationType.GROUP) {
                ConversationShortcuts.publish(context, conv)
            }
            bubbleExclusivity.noteConversationPosted(conv.nid, SystemClock.elapsedRealtime())
            nm.notify(
                conv.nid,
                NotificationFactory.buildConversationNotification(context, conv, silent),
            )
            refreshSummaries(context, freshlyPostedIds = setOf(conv.nid))
            return true
        }

        fun cancelEvolved(context: Context, nid: Int, sourceUserId: Int) {
            if (sourceUserId != CurrentUserScope.id()) return
            val nm = notificationManager(context) ?: return
            nm.cancel(nid)
            bubbleExclusivity.onNotificationRemoved(nid)
            ConversationShortcuts.remove(context, nid, sourceUserId)
            refreshSummaries(context, excludeIds = setOf(nid))
        }

        fun refreshSummaries(
            context: Context,
            excludeIds: Set<Int> = emptySet(),
            freshlyPostedIds: Set<Int> = emptySet(),
            onlyIfChanged: Boolean = false,
        ) {
            val nm = notificationManager(context) ?: return
            when (
                val plan = NotificationFactory.planSummarySync(
                    context = context,
                    excludeIds = excludeIds,
                    freshlyPostedIds = freshlyPostedIds,
                    onlyIfChanged = onlyIfChanged,
                )
            ) {
                is NotificationFactory.SummarySyncPlan.Post ->
                    nm.notify(NotificationFactory.SUMMARY_ID_UNIFIED, plan.notification)
                NotificationFactory.SummarySyncPlan.Cancel ->
                    nm.cancel(NotificationFactory.SUMMARY_ID_UNIFIED)
                NotificationFactory.SummarySyncPlan.NoChange -> Unit
            }
        }

        fun reconcileNotifications(context: Context) {
            val nm = notificationManager(context) ?: return
            UnifiedConversationFoldingPolicy.LEGACY_SUMMARY_IDS.forEach(nm::cancel)
            ConversationStore.allForUser(CurrentUserScope.id()).forEach { conv ->
                nm.notify(conv.nid, NotificationFactory.buildConversationNotification(context, conv, true))
            }
            refreshSummaries(context)
        }

        fun cancelAll(context: Context) {
            val nm = notificationManager(context) ?: return
            val currentUserId = CurrentUserScope.id()
            val allConvs = ConversationStore.all()
            allConvs.filter { it.sourceUserId == currentUserId }.forEach { nm.cancel(it.nid) }
            runCatching { nm.activeNotifications?.toList().orEmpty() }
                .getOrDefault(emptyList())
                .filter { sbn ->
                    sbn.id !in NON_CONVERSATION_NOTIFICATION_IDS &&
                        sbn.notification?.group == NotificationFactory.GROUP_UNIFIED
                }
                .forEach { sbn ->
                    if (sbn.tag != null) nm.cancel(sbn.tag, sbn.id) else nm.cancel(sbn.id)
                }
            bubbleExclusivity.clear()
            ConversationShortcuts.removeAll(context, allConvs)
            nm.cancel(NotificationFactory.SUMMARY_ID_UNIFIED)
            UnifiedConversationFoldingPolicy.LEGACY_SUMMARY_IDS.forEach(nm::cancel)
            ConversationStore.clear()
        }
    }
}
