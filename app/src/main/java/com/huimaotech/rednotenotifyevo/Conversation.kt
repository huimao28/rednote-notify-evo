/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.graphics.drawable.Icon

/** One message inside a conversation. sender == null means "self". */
data class ChatMessage(
    val text: String,
    val sender: String?,
    val timestamp: Long,
)

enum class ConversationType {
    UNKNOWN,
    DIRECT,
    GROUP,
    INTERACTION,
    PUSH,
}

/** Learned public RedNote route metadata for bubble / shortcut direct launch. */
data class LearnedRedNoteRoute(
    val routeKey: String,
    val targetClass: String? = null,
    val action: String? = null,
    val dataUri: String? = null,
    val extras: Map<String, Any> = emptyMap(),
)

/**
 * One RedNote conversation or notification stream, keyed by deterministic nid + sourceUserId.
 * Archives live only in process memory; optional encrypted history is stored in Room.
 */
class Conversation(val nid: Int, val sourceUserId: Int) {
    var title: String = ""
    var type: ConversationType = ConversationType.UNKNOWN
    var interactionKind: InteractionKind? = null
    var smallIcon: Icon? = null
    var originalLargeIcon: Icon? = null
        private set
    var processedLargeIcon: Icon? = null
        private set

    fun updateLargeIcon(context: Context, icon: Icon, circularEnabled: Boolean) {
        originalLargeIcon = icon
        processedLargeIcon = if (circularEnabled) AvatarIconProcessor.circularize(context, icon) else null
        shortcutPushed = false
    }

    fun rebuildLargeIcon(context: Context, circularEnabled: Boolean) {
        processedLargeIcon = if (circularEnabled) {
            originalLargeIcon?.let { AvatarIconProcessor.circularize(context, it) }
        } else {
            null
        }
        shortcutPushed = false
    }

    fun displayLargeIcon(circularEnabled: Boolean): Icon? =
        if (CircularAvatarPolicy.useProcessed(circularEnabled, processedLargeIcon != null)) {
            processedLargeIcon
        } else {
            originalLargeIcon
        }

    var contentIntent: PendingIntent? = null
    var snapshotToken: String = java.util.UUID.randomUUID().toString()
    var routeToken: String = java.util.UUID.randomUUID().toString()
    var conversationStableId: String = ""
    var conversationIdentityKind: ConversationIdentityStore.Kind =
        ConversationIdentityStore.Kind.TEMPORARY
    var sourceIdentity: String? = null
    var autoLearningConsidered = false
    var notificationKey: String? = null
    var notificationPostTime: Long = 0L
    var learnedRoute: LearnedRedNoteRoute? = null
    var directChatEligible: Boolean = false
    var learningStatus: String = "尚未学习当前通知"

    fun isCurrentSnapshot(token: String, key: String?, pi: PendingIntent?): Boolean =
        ConversationStore.get(nid, sourceUserId) === this && snapshotToken == token &&
            notificationKey == key && key != null && contentIntent === pi

    fun continues(key: String, identity: String?): Boolean =
        ConversationStore.get(nid, sourceUserId) === this && notificationKey == key &&
            sourceIdentity == identity

    fun replaceSnapshot(key: String, postTime: Long, pi: PendingIntent?, identity: String? = null) {
        val continuous = continues(key, identity)
        snapshotToken = java.util.UUID.randomUUID().toString()
        if (!continuous) {
            routeToken = java.util.UUID.randomUUID().toString()
            learnedRoute = null
            autoLearningConsidered = false
            learningStatus = "新会话：尚未学习"
            shortcutPushed = false
        }
        notificationKey = key
        sourceIdentity = identity
        notificationPostTime = postTime
        contentIntent = pi
    }

    var shortcutPushed: Boolean = false
    var replyPendingIntent: PendingIntent? = null
    var replyRemoteInputs: List<RemoteInput> = emptyList()
    var replySourceAction: Notification.Action? = null
    var readPendingIntent: PendingIntent? = null
    var readSourceAction: Notification.Action? = null
    var lastCounter: Int = -1
    val messages: MutableList<ChatMessage> = mutableListOf()
}

object ConversationStore {
    private data class Key(val sourceUserId: Int, val nid: Int)
    private val map = HashMap<Key, Conversation>()

    private fun normalizedUserId(sourceUserId: Int, currentUserId: Int?): Int {
        if (sourceUserId >= 0) return sourceUserId
        return UserIsolationPolicy.normalizeSourceUserId(
            sourceUserId,
            requireNotNull(currentUserId) { "currentUserId is required for an unknown source user" },
        )
    }

    fun getOrCreate(
        nid: Int,
        title: String,
        sourceUserId: Int,
        currentUserId: Int? = null,
    ): Conversation {
        val normalizedUserId = normalizedUserId(sourceUserId, currentUserId)
        val key = Key(normalizedUserId, nid)
        val existing = map[key]
        if (existing != null && existing.title != title) {
            remove(nid, normalizedUserId)
            val fresh = Conversation(nid, normalizedUserId)
            fresh.title = title
            map[key] = fresh
            return fresh
        }
        return existing ?: Conversation(nid, normalizedUserId).also {
            it.title = title
            map[key] = it
        }
    }

    fun get(nid: Int, sourceUserId: Int): Conversation? = map[Key(sourceUserId, nid)]

    fun findByNotificationKey(key: String, sourceUserId: Int): List<Conversation> =
        map.values.filter { it.sourceUserId == sourceUserId && it.notificationKey == key }

    fun remove(nid: Int, sourceUserId: Int) {
        map.remove(Key(sourceUserId, nid))?.invalidate()
    }

    private fun Conversation.invalidate() {
        learnedRoute = null
        contentIntent = null
        snapshotToken = java.util.UUID.randomUUID().toString()
    }

    fun all(): List<Conversation> = map.values.toList()
    fun allForUser(sourceUserId: Int): List<Conversation> =
        map.values.filter { it.sourceUserId == sourceUserId }

    fun removeOtherUsers(currentUserId: Int): List<Conversation> {
        val removed = map.values.filter { it.sourceUserId != currentUserId }
        removed.forEach { conv ->
            map.remove(Key(conv.sourceUserId, conv.nid))
            conv.invalidate()
        }
        return removed
    }

    fun clear() {
        map.values.toList().forEach { remove(it.nid, it.sourceUserId) }
    }
}
