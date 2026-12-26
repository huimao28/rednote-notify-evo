/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

enum class InteractionKind(val defaultTitle: String) {
    COMMENT_AT("评论和@"),
    LIKE_COLLECT("赞和收藏"),
    FOLLOW("新增关注"),
}

/**
 * Pure, Android-free parser for RedNote (小红书 / com.xingin.xhs) notification payloads.
 *
 * Categorizes incoming notifications into:
 * - [DirectMessage]: 1-on-1 private chats
 * - [GroupMessage]: RedNote group chats
 * - [InteractionMessage]: comments, replies, @mentions, likes, collections, new followers
 * - [PushNotification]: recommendations, hot notes, live reminders, official/marketing pushes
 * - [HiddenMessage]: privacy-masked "你收到了一条新消息" notifications
 */
sealed class ParsedRedNoteNotification {
    data class HiddenMessage(
        val unreadCount: Int = 1,
    ) : ParsedRedNoteNotification()

    data class DirectMessage(
        val sender: String,
        val message: String,
        val unreadCount: Int = 1,
        val explicitCount: Boolean = false,
    ) : ParsedRedNoteNotification()

    data class GroupMessage(
        val groupName: String,
        val sender: String,
        val message: String,
        val unreadCount: Int = 1,
        val explicitCount: Boolean = false,
        val mentionedMe: Boolean = false,
    ) : ParsedRedNoteNotification()

    data class InteractionMessage(
        val kind: InteractionKind,
        val actor: String,
        val content: String,
        val unreadCount: Int = 1,
    ) : ParsedRedNoteNotification()

    data class PushNotification(
        val title: String,
        val content: String,
    ) : ParsedRedNoteNotification()
}

object RedNoteNotificationParser {
    private val GENERIC_TITLES = setOf(
        "小红书", "RedNote", "REDnote", "私信", "新消息", "消息通知", "聊天消息",
    )

    private val HIDDEN_TEXT = Regex(
        """^(?:你收到了?\s*(\d+)?\s*条?新?(?:私信|消息)|您有\s*(\d+)?\s*条?新?(?:私信|消息)|You have (\d+) new messages?)$""",
        RegexOption.IGNORE_CASE,
    )

    private val LEADING_COUNTER = Regex("""^\[(\d+)(?:条|則| messages?)?]\s*([\s\S]+)$""", RegexOption.IGNORE_CASE)
    private val TITLE_WITH_COUNT = Regex("""^(.+?)\s*[(（](\d+)(?:条新消息|条消息|条未读)?[)）]$""")
    private val MENTION_PREFIX = Regex("""^\[(有人@我|@了我|有人提到了你)]\s*([\s\S]+)$""")

    // Interaction patterns: comments / replies / @mentions
    private val COMMENT_ACTION_PATTERN = Regex(
        """^(?<actor>.+?)\s*(?:评论了你的(?:笔记|视频|动态)|回复了你的(?:评论|留言)|在评论中?@了你|在笔记中?@了你|提到了你|@了你)(?:[:：\s]+(?<bodyRaw>[\s\S]*))?$"""
    )
    private val COMMENT_TITLES = setOf("评论和@", "收到的评论和@", "评论通知", "新评论", "@我的", "回复我的")

    // Interaction patterns: likes & collections
    private val LIKE_COLLECT_ACTION_PATTERN = Regex(
        """^(?<actor>.+?)\s*(?:等\s*\d+\s*人)?(?:赞了你的(?:笔记|评论|视频|动态)|收藏了你的(?:笔记|视频)|赞并收藏了你的笔记|点赞了你的(?:笔记|评论)|喜欢了你的笔记)(?:[:：\s]*(?<bodyRaw>[\s\S]*))?$"""
    )
    private val LIKE_COLLECT_TITLES = setOf("赞和收藏", "收到的赞和收藏", "点赞通知", "收藏通知", "赞与收藏")

    // Interaction patterns: new followers
    private val FOLLOW_ACTION_PATTERN = Regex(
        """^(?<actor>.+?)\s*(?:等\s*\d+\s*人)?(?:开始)?关注了你(?:啦|！|!)?(?:[:：\s]*(?<bodyRaw>[\s\S]*))?$"""
    )
    private val FOLLOW_TITLES = setOf("新增关注", "新的粉丝", "新粉丝", "关注通知")

    // Push / Recommendation / Live / Marketing cues
    private val PUSH_TITLES = setOf(
        "热门推荐", "猜你喜欢", "精彩推荐", "精选笔记", "每日精选", "为你推荐",
        "小红书商城", "小红书福利社", "活动通知", "官方通知", "系统通知",
        "直播提醒", "开播提醒", "热门活动", "小红书官方", "发现好物",
    )
    private val PUSH_CONTENT_KEYWORDS = listOf(
        "正在直播", "开播啦", "开播了", "为你推荐", "猜你喜欢", "你可能感兴趣",
        "限时优惠", "立即领取", "专属优惠券", "点击查看详情", "热门笔记推荐",
        "精选好物", "福利来袭", "红包已到账",
    )
    private val PUSH_CHANNEL_HINTS = listOf(
        "push", "recommend", "marketing", "promo", "advert", "ad_", "_ad",
        "live", "hot", "discover", "feed", "mall", "shop", "activity", "system",
    )
    private val CHAT_CHANNEL_HINTS = listOf(
        "im", "chat", "dm", "direct", "private", "group", "msg", "message",
    )
    private val INTERACTION_CHANNEL_HINTS = listOf(
        "comment", "like", "collect", "follow", "mention", "interact", "at_me",
    )

    // Sender: message separator (ASCII ": ", ":", or full-width "：")
    private val SENDER_COLON_SPACE = Regex("""^([^:：\n]{1,40})(?::\s+|：\s*)([\s\S]+)$""")
    private val DM_SENT_PHRASE = Regex("""^(.+?)\s*(?:给你发了一条(?:私信|消息)|发来一条(?:私信|消息)|向你发起了聊天)$""")

    fun parse(
        title: String?,
        content: String?,
        ticker: String? = null,
        sourceChannelId: String? = null,
        isGroupConversationHint: Boolean = false,
        conversationTitleHint: String? = null,
    ): ParsedRedNoteNotification? {
        val rawTitle = title?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val rawContent = content?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val cleanTicker = ticker?.trim()?.takeIf { it.isNotEmpty() }
        val channelLower = sourceChannelId?.lowercase().orEmpty()

        // 1. Privacy-hidden notification check
        HIDDEN_TEXT.matchEntire(rawContent)?.let { m ->
            val count = (m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } })
                .toIntOrNull()?.coerceAtLeast(1) ?: 1
            if (rawTitle in GENERIC_TITLES || rawTitle == "小红书消息") {
                return ParsedRedNoteNotification.HiddenMessage(unreadCount = count)
            }
        }

        // Strip leading unread counter from content (e.g. "[2条] ...")
        var body = rawContent
        var unreadCount = 1
        var explicitCount = false
        LEADING_COUNTER.matchEntire(body)?.let { m ->
            val count = m.groupValues[1].toIntOrNull() ?: 1
            if (count >= 2) {
                unreadCount = count
                explicitCount = true
                body = m.groupValues[2].trim()
            }
        }

        // Strip count suffix from title (e.g. "咖啡搭子群(3条新消息)")
        var cleanTitle = rawTitle
        TITLE_WITH_COUNT.matchEntire(cleanTitle)?.let { m ->
            val count = m.groupValues[2].toIntOrNull() ?: 1
            cleanTitle = m.groupValues[1].trim()
            if (!explicitCount && count >= 2) {
                unreadCount = count
                explicitCount = true
            }
        }

        // 2. Interaction notifications (Comment/@, Like/Collect, Follow)
        parseInteraction(cleanTitle, body, channelLower, unreadCount)?.let { return it }

        // 3. Push / Recommendation / Marketing notifications
        if (isPushNotification(cleanTitle, body, channelLower)) {
            return ParsedRedNoteNotification.PushNotification(
                title = if (cleanTitle in GENERIC_TITLES) "小红书推荐" else cleanTitle,
                content = body,
            )
        }

        // 4. Group chat detection
        var mentionedMe = false
        MENTION_PREFIX.matchEntire(body)?.let { m ->
            mentionedMe = true
            body = m.groupValues[2].trim()
        }

        val resolvedGroupTitle = conversationTitleHint?.trim()?.takeIf { it.isNotEmpty() } ?: cleanTitle
        val senderSplit = SENDER_COLON_SPACE.matchEntire(body)

        if (isGroupConversationHint && resolvedGroupTitle !in GENERIC_TITLES) {
            val sender = senderSplit?.groupValues?.get(1)?.trim() ?: resolvedGroupTitle
            val msg = senderSplit?.groupValues?.get(2)?.trim() ?: body
            return ParsedRedNoteNotification.GroupMessage(
                groupName = resolvedGroupTitle,
                sender = sender,
                message = msg,
                unreadCount = unreadCount,
                explicitCount = explicitCount,
                mentionedMe = mentionedMe,
            )
        }

        if (cleanTitle !in GENERIC_TITLES && senderSplit != null) {
            val sender = senderSplit.groupValues[1].trim()
            val msg = senderSplit.groupValues[2].trim()
            // Avoid treating URLs (http://, https://) or timestamps (12:30) as "sender: msg"
            if (isPlausibleSender(sender) && sender != cleanTitle) {
                return ParsedRedNoteNotification.GroupMessage(
                    groupName = cleanTitle,
                    sender = sender,
                    message = msg,
                    unreadCount = unreadCount,
                    explicitCount = explicitCount,
                    mentionedMe = mentionedMe,
                )
            }
        }

        // 5. Direct message with generic title (e.g., title="小红书", text="小明: 在吗" or "小明 给你发了一条私信")
        if (cleanTitle in GENERIC_TITLES) {
            DM_SENT_PHRASE.matchEntire(body)?.let { m ->
                val sender = m.groupValues[1].trim()
                if (sender.isNotEmpty()) {
                    return ParsedRedNoteNotification.DirectMessage(
                        sender = sender,
                        message = body,
                        unreadCount = unreadCount,
                        explicitCount = explicitCount,
                    )
                }
            }
            if (senderSplit != null) {
                val sender = senderSplit.groupValues[1].trim()
                val msg = senderSplit.groupValues[2].trim()
                if (isPlausibleSender(sender)) {
                    return ParsedRedNoteNotification.DirectMessage(
                        sender = sender,
                        message = msg,
                        unreadCount = unreadCount,
                        explicitCount = explicitCount,
                    )
                }
            }
            // Fallback ticker parse if title was generic
            if (cleanTicker != null) {
                SENDER_COLON_SPACE.matchEntire(cleanTicker)?.let { m ->
                    val sender = m.groupValues[1].trim()
                    val msg = m.groupValues[2].trim()
                    if (isPlausibleSender(sender) && sender !in GENERIC_TITLES) {
                        return ParsedRedNoteNotification.DirectMessage(
                            sender = sender,
                            message = msg,
                            unreadCount = unreadCount,
                            explicitCount = explicitCount,
                        )
                    }
                }
            }
            // Generic title with non-chat text -> treat as push/system notification
            return ParsedRedNoteNotification.PushNotification(
                title = "小红书推荐",
                content = body,
            )
        }

        // 6. Standard 1-on-1 Direct Message
        return ParsedRedNoteNotification.DirectMessage(
            sender = cleanTitle,
            message = body,
            unreadCount = unreadCount,
            explicitCount = explicitCount,
        )
    }

    private fun parseInteraction(
        title: String,
        body: String,
        channelLower: String,
        unreadCount: Int,
    ): ParsedRedNoteNotification.InteractionMessage? {
        COMMENT_ACTION_PATTERN.matchEntire(body)?.let { m ->
            val actor = m.groups["actor"]?.value?.trim().orEmpty()
                .ifEmpty { title.takeUnless { it in GENERIC_TITLES || it in COMMENT_TITLES } ?: "小红书用户" }
            val extra = m.groups["bodyRaw"]?.value?.trim().orEmpty()
            val content = if (extra.isNotEmpty()) body else body
            return ParsedRedNoteNotification.InteractionMessage(
                kind = InteractionKind.COMMENT_AT,
                actor = actor,
                content = content,
                unreadCount = unreadCount,
            )
        }
        LIKE_COLLECT_ACTION_PATTERN.matchEntire(body)?.let { m ->
            val actor = m.groups["actor"]?.value?.trim().orEmpty()
                .ifEmpty { title.takeUnless { it in GENERIC_TITLES || it in LIKE_COLLECT_TITLES } ?: "小红书用户" }
            return ParsedRedNoteNotification.InteractionMessage(
                kind = InteractionKind.LIKE_COLLECT,
                actor = actor,
                content = body,
                unreadCount = unreadCount,
            )
        }
        FOLLOW_ACTION_PATTERN.matchEntire(body)?.let { m ->
            val actor = m.groups["actor"]?.value?.trim().orEmpty()
                .ifEmpty { title.takeUnless { it in GENERIC_TITLES || it in FOLLOW_TITLES } ?: "小红书用户" }
            return ParsedRedNoteNotification.InteractionMessage(
                kind = InteractionKind.FOLLOW,
                actor = actor,
                content = body,
                unreadCount = unreadCount,
            )
        }

        // Title-based interaction fallback (e.g. title="评论和@", body="太好看了！")
        when {
            title in COMMENT_TITLES || title.contains("评论") && title.contains("@") -> {
                val (actor, msg) = extractActorOrFallback(body, InteractionKind.COMMENT_AT.defaultTitle)
                return ParsedRedNoteNotification.InteractionMessage(InteractionKind.COMMENT_AT, actor, msg, unreadCount)
            }
            title in LIKE_COLLECT_TITLES -> {
                val (actor, msg) = extractActorOrFallback(body, InteractionKind.LIKE_COLLECT.defaultTitle)
                return ParsedRedNoteNotification.InteractionMessage(InteractionKind.LIKE_COLLECT, actor, msg, unreadCount)
            }
            title in FOLLOW_TITLES -> {
                val (actor, msg) = extractActorOrFallback(body, InteractionKind.FOLLOW.defaultTitle)
                return ParsedRedNoteNotification.InteractionMessage(InteractionKind.FOLLOW, actor, msg, unreadCount)
            }
            INTERACTION_CHANNEL_HINTS.any { channelLower.contains(it) } -> {
                val kind = when {
                    channelLower.contains("follow") -> InteractionKind.FOLLOW
                    channelLower.contains("like") || channelLower.contains("collect") -> InteractionKind.LIKE_COLLECT
                    else -> InteractionKind.COMMENT_AT
                }
                val actor = title.takeUnless { it in GENERIC_TITLES } ?: kind.defaultTitle
                return ParsedRedNoteNotification.InteractionMessage(kind, actor, body, unreadCount)
            }
        }
        return null
    }

    private fun extractActorOrFallback(body: String, fallbackActor: String): Pair<String, String> {
        val match = SENDER_COLON_SPACE.matchEntire(body)
        if (match != null) {
            val actor = match.groupValues[1].trim()
            val msg = match.groupValues[2].trim()
            if (isPlausibleSender(actor)) return actor to msg
        }
        return fallbackActor to body
    }

    private fun isPushNotification(title: String, body: String, channelLower: String): Boolean {
        if (title in PUSH_TITLES) return true
        if (PUSH_CONTENT_KEYWORDS.any { body.contains(it) }) return true
        val looksLikePushChannel = PUSH_CHANNEL_HINTS.any { channelLower.contains(it) }
        val looksLikeChatChannel = CHAT_CHANNEL_HINTS.any { channelLower.contains(it) }
        if (looksLikePushChannel && !looksLikeChatChannel) return true
        return false
    }

    private fun isPlausibleSender(candidate: String): Boolean {
        if (candidate.isBlank() || candidate.length > 36) return false
        val lower = candidate.lowercase()
        if (lower == "http" || lower == "https" || lower == "xhsdiscover") return false
        if (candidate.all { it.isDigit() }) return false
        return true
    }

    /**
     * DIRECT and GROUP share one chat namespace so group messages that omit a
     * "sender: body" prefix map to the same notification ID, identity binding,
     * and avatar cache entry as normal group messages from the same group.
     */
    fun identityScope(type: ConversationType): String = when (type) {
        ConversationType.DIRECT, ConversationType.GROUP -> "CHAT"
        else -> type.name
    }

    fun chatConversationKey(title: String): String = "chat:$title"

    /**
     * Once a conversation has been identified as GROUP, a subsequent message without
     * a sender prefix parsed as DIRECT keeps the conversation as GROUP rather than
     * demoting it back to a private chat.
     */
    fun mergeConversationType(
        existing: ConversationType,
        incoming: ConversationType,
    ): ConversationType =
        if (existing == ConversationType.GROUP && incoming == ConversationType.DIRECT) {
            ConversationType.GROUP
        } else {
            incoming
        }

    /** Deterministic non-zero notification id for a RedNote conversation key. */
    fun conversationNid(key: String): Int {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(StandardCharsets.UTF_8))
        val raw = ((digest[0].toInt() and 0x7F) shl 24) or
            ((digest[1].toInt() and 0xFF) shl 16) or
            ((digest[2].toInt() and 0xFF) shl 8) or
            (digest[3].toInt() and 0xFF)
        val positive = (raw % 1_900_000_000).coerceAtLeast(1000)
        return positive
    }
}
