/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RedNoteNotificationParserTest {

    @Test
    fun parsesStandardDirectMessage() {
        val parsed = RedNoteNotificationParser.parse(
            title = "小美",
            content = "这家咖啡店地址发我一下～",
        )
        assertTrue(parsed is ParsedRedNoteNotification.DirectMessage)
        val dm = parsed as ParsedRedNoteNotification.DirectMessage
        assertEquals("小美", dm.sender)
        assertEquals("这家咖啡店地址发我一下～", dm.message)
        assertEquals(1, dm.unreadCount)
    }

    @Test
    fun parsesDirectMessageWithLeadingCounter() {
        val parsed = RedNoteNotificationParser.parse(
            title = "小美",
            content = "[3条] 收到啦谢谢！",
        )
        val dm = parsed as ParsedRedNoteNotification.DirectMessage
        assertEquals("小美", dm.sender)
        assertEquals("收到啦谢谢！", dm.message)
        assertEquals(3, dm.unreadCount)
        assertTrue(dm.explicitCount)
    }

    @Test
    fun parsesDirectMessageUnderGenericAppTitle() {
        val parsed = RedNoteNotificationParser.parse(
            title = "小红书",
            content = "阿星: 周末一起去露营吗？",
        )
        val dm = parsed as ParsedRedNoteNotification.DirectMessage
        assertEquals("阿星", dm.sender)
        assertEquals("周末一起去露营吗？", dm.message)
    }

    @Test
    fun parsesGroupMessageWithSenderAndMention() {
        val parsed = RedNoteNotificationParser.parse(
            title = "上海咖啡探店群(5条新消息)",
            content = "[有人@我] 林林：明天下午两点集合",
        )
        assertTrue(parsed is ParsedRedNoteNotification.GroupMessage)
        val grp = parsed as ParsedRedNoteNotification.GroupMessage
        assertEquals("上海咖啡探店群", grp.groupName)
        assertEquals("林林", grp.sender)
        assertEquals("明天下午两点集合", grp.message)
        assertEquals(5, grp.unreadCount)
        assertTrue(grp.mentionedMe)
    }

    @Test
    fun parsesGroupHintEvenWithoutColon() {
        val parsed = RedNoteNotificationParser.parse(
            title = "摄影交流群",
            content = "[图片]",
            isGroupConversationHint = true,
        )
        assertTrue(parsed is ParsedRedNoteNotification.GroupMessage)
        val grp = parsed as ParsedRedNoteNotification.GroupMessage
        assertEquals("摄影交流群", grp.groupName)
        assertEquals("[图片]", grp.message)
    }

    @Test
    fun parsesCommentAndAtInteraction() {
        val parsed = RedNoteNotificationParser.parse(
            title = "小红书",
            content = "旅行日记 评论了你的笔记：构图太绝了！",
        )
        assertTrue(parsed is ParsedRedNoteNotification.InteractionMessage)
        val interaction = parsed as ParsedRedNoteNotification.InteractionMessage
        assertEquals(InteractionKind.COMMENT_AT, interaction.kind)
        assertEquals("旅行日记", interaction.actor)
    }

    @Test
    fun parsesLikeAndCollectInteraction() {
        val parsed = RedNoteNotificationParser.parse(
            title = "赞和收藏",
            content = "奶油泡芙 等3人赞了你的笔记",
        )
        assertTrue(parsed is ParsedRedNoteNotification.InteractionMessage)
        val interaction = parsed as ParsedRedNoteNotification.InteractionMessage
        assertEquals(InteractionKind.LIKE_COLLECT, interaction.kind)
        assertEquals("奶油泡芙", interaction.actor)
    }

    @Test
    fun parsesFollowInteraction() {
        val parsed = RedNoteNotificationParser.parse(
            title = "新增关注",
            content = "一只橘猫 关注了你",
        )
        assertTrue(parsed is ParsedRedNoteNotification.InteractionMessage)
        val interaction = parsed as ParsedRedNoteNotification.InteractionMessage
        assertEquals(InteractionKind.FOLLOW, interaction.kind)
        assertEquals("一只橘猫", interaction.actor)
    }

    @Test
    fun parsesRecommendationAndMarketingAsPush() {
        val rec = RedNoteNotificationParser.parse(
            title = "热门推荐",
            content = "为你推荐：秋季穿搭灵感合集",
        )
        assertTrue(rec is ParsedRedNoteNotification.PushNotification)

        val live = RedNoteNotificationParser.parse(
            title = "某博主",
            content = "正在直播中，快来围观！",
        )
        assertTrue(live is ParsedRedNoteNotification.PushNotification)

        val byChannel = RedNoteNotificationParser.parse(
            title = "今日精选",
            content = "高分好物榜单更新",
            sourceChannelId = "xhs_marketing_push",
        )
        assertTrue(byChannel is ParsedRedNoteNotification.PushNotification)
    }

    @Test
    fun parsesHiddenPrivacyNotification() {
        val parsed = RedNoteNotificationParser.parse(
            title = "小红书",
            content = "你收到了2条新消息",
        )
        assertTrue(parsed is ParsedRedNoteNotification.HiddenMessage)
        assertEquals(2, (parsed as ParsedRedNoteNotification.HiddenMessage).unreadCount)
    }

    @Test
    fun returnsNullForBlankInput() {
        assertNull(RedNoteNotificationParser.parse(null, "hello"))
        assertNull(RedNoteNotificationParser.parse("小美", "   "))
    }

    @Test
    fun routesChannelsCorrectly() {
        assertEquals(RedNoteChannelPolicy.CHANNEL_DIRECT, RedNoteChannelPolicy.parentChannelFor(ConversationType.DIRECT))
        assertEquals(RedNoteChannelPolicy.CHANNEL_GROUP, RedNoteChannelPolicy.parentChannelFor(ConversationType.GROUP))
        assertEquals(RedNoteChannelPolicy.CHANNEL_INTERACTION, RedNoteChannelPolicy.parentChannelFor(ConversationType.INTERACTION))
        assertEquals(RedNoteChannelPolicy.CHANNEL_PUSH, RedNoteChannelPolicy.parentChannelFor(ConversationType.PUSH))
    }

    @Test
    fun extractsRedNoteShortcutRouteFromDeeplinkOrExtras() {
        val route = ShortcutTargetCore.extractRoute(
            rawExtras = mapOf("conversation_id" to "conv_12345", "ignored" to null),
            targetClass = RedNoteSourceApp.DEFAULT_LAUNCHER_CLASS,
            dataUri = "xhsdiscover://im/chat/conv_12345",
        )
        assertNotNull(route)
        assertEquals("conversation_id=conv_12345", route!!.routeKey)
        assertEquals("xhsdiscover://im/chat/conv_12345", route.dataUri)
        assertEquals(
            ShortcutTargetCore.Kind.DIRECT,
            ShortcutTargetCore.kind(route, directChatEnabled = true, launcherUsable = true),
        )
        assertEquals(
            ShortcutTargetCore.Kind.TRAMPOLINE,
            ShortcutTargetCore.kind(route, directChatEnabled = false, launcherUsable = true),
        )
    }

    @Test
    fun deterministicConversationNidDiffersPerKey() {
        val a = RedNoteNotificationParser.conversationNid("dm:小美")
        val b = RedNoteNotificationParser.conversationNid("dm:阿星")
        assertTrue(a >= 1000)
        assertEquals(a, RedNoteNotificationParser.conversationNid("dm:小美"))
        assertNotEquals(a, b)
    }

    @Test
    fun unifiesDirectAndGroupChatIdentityAndKeepsGroupSticky() {
        val groupMsg = RedNoteNotificationParser.parse(
            title = "周末探店群",
            content = "阿星: 这家咖啡不错",
        ) as ParsedRedNoteNotification.GroupMessage
        val bareMsg = RedNoteNotificationParser.parse(
            title = "周末探店群",
            content = "[表情]",
        ) as ParsedRedNoteNotification.DirectMessage

        val groupKey = RedNoteNotificationParser.chatConversationKey(groupMsg.groupName)
        val bareKey = RedNoteNotificationParser.chatConversationKey(bareMsg.sender)
        assertEquals(groupKey, bareKey)
        assertEquals(
            RedNoteNotificationParser.conversationNid(groupKey),
            RedNoteNotificationParser.conversationNid(bareKey),
        )
        assertEquals(
            RedNoteNotificationParser.identityScope(ConversationType.DIRECT),
            RedNoteNotificationParser.identityScope(ConversationType.GROUP),
        )
        assertNotEquals(
            RedNoteNotificationParser.identityScope(ConversationType.GROUP),
            RedNoteNotificationParser.identityScope(ConversationType.INTERACTION),
        )
        assertEquals(
            ConversationType.GROUP,
            RedNoteNotificationParser.mergeConversationType(ConversationType.GROUP, ConversationType.DIRECT),
        )
        assertEquals(
            ConversationType.GROUP,
            RedNoteNotificationParser.mergeConversationType(ConversationType.DIRECT, ConversationType.GROUP),
        )
        assertEquals(
            ConversationType.DIRECT,
            RedNoteNotificationParser.mergeConversationType(ConversationType.UNKNOWN, ConversationType.DIRECT),
        )
    }
}
