package com.huimaotech.rednotenotifyevo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedConversationFoldingPolicyTest {
    private fun entry(
        id: Int,
        type: ConversationType = ConversationType.DIRECT,
        timestamp: Long = id.toLong(),
    ) = UnifiedConversationFoldingPolicy.Entry(
        id, type, "会话$id", "消息$id", timestamp
    )

    @Test fun `zero or one active conversation has no summary`() {
        for (count in 0..1) {
            assertFalse(UnifiedConversationFoldingPolicy.evaluate((1..count).map(::entry)).showSummary)
        }
    }

    @Test fun `two or more active conversations have one summary`() {
        assertTrue(UnifiedConversationFoldingPolicy.evaluate((1..2).map(::entry)).showSummary)
        assertTrue(UnifiedConversationFoldingPolicy.evaluate((1..9).map(::entry)).showSummary)
    }

    @Test fun `many messages in one conversation do not fold`() {
        // Message count/counter is intentionally absent from the policy input.
        assertFalse(UnifiedConversationFoldingPolicy.evaluate(listOf(entry(1))).showSummary)
    }

    @Test fun `conversation types share the same threshold`() {
        val mixed = listOf(
            entry(1, ConversationType.DIRECT), entry(2, ConversationType.GROUP),
        )
        assertTrue(UnifiedConversationFoldingPolicy.evaluate(mixed).showSummary)
    }

    @Test fun `summary sorts newest first and limits lines to five`() {
        val result = UnifiedConversationFoldingPolicy.evaluate(
            listOf(entry(1, timestamp = 10), entry(2, timestamp = 60),
                entry(3, timestamp = 20), entry(4, timestamp = 50),
                entry(5, timestamp = 30), entry(6, timestamp = 40))
        )
        assertEquals(listOf(2, 4, 6, 5, 3), result.entries.map { it.id })
    }

    @Test fun `dropping from two to one cancels summary decision`() {
        assertTrue(UnifiedConversationFoldingPolicy.evaluate((1..2).map(::entry)).showSummary)
        assertFalse(UnifiedConversationFoldingPolicy.evaluate(listOf(entry(1))).showSummary)
    }

    @Test fun `all children use one stable group and summary id`() {
        ConversationType.values().forEach {
            assertEquals(UnifiedConversationFoldingPolicy.GROUP_KEY, NotificationFactory.groupKeyFor(it))
        }
        assertEquals(900010, UnifiedConversationFoldingPolicy.SUMMARY_ID)
        assertEquals(NotificationFactory.SUMMARY_ID_UNIFIED, UnifiedConversationFoldingPolicy.SUMMARY_ID)
    }

    @Test fun `mergeWithActiveShade restores pre-restart notifications and excludes suppressed bubbles`() {
        val liveConv = Conversation(nid = 101, sourceUserId = 0).apply {
            title = "好友A"
            type = ConversationType.DIRECT
            notificationPostTime = 200L
            messages.add(ChatMessage("最新消息", "好友A", 200L))
        }
        val activeShade = listOf(
            UnifiedConversationFoldingPolicy.ActiveShadeEntry(
                id = 102,
                groupKey = UnifiedConversationFoldingPolicy.GROUP_KEY,
                isGroupSummary = false,
                isBubbleSuppressed = false,
                title = "群聊B",
                lastMessage = "好的",
                postTime = 100L,
            ),
            UnifiedConversationFoldingPolicy.ActiveShadeEntry(
                id = 103,
                groupKey = UnifiedConversationFoldingPolicy.GROUP_KEY,
                isGroupSummary = false,
                isBubbleSuppressed = true,
                title = "气泡C",
                lastMessage = "在吗",
                postTime = 150L,
            ),
        )
        val merged = UnifiedConversationFoldingPolicy.mergeWithActiveShade(
            conversations = listOf(liveConv),
            activeShade = activeShade,
            ignoredIds = setOf(UnifiedConversationFoldingPolicy.SUMMARY_ID),
        )
        val result = UnifiedConversationFoldingPolicy.evaluate(merged)
        assertTrue(result.showSummary)
        assertEquals(2, result.totalCount)
        assertEquals(listOf(101, 102), result.entries.map { it.id })
        assertFalse(ShortcutTargetCore.labelsMatch("旧昵称", "旧昵称", "新备注"))
        assertTrue(ShortcutTargetCore.labelsMatch("新备注", "新备注", "新备注"))
        assertTrue(ConversationChannelPolicy.shouldUpdateName("旧昵称", "新备注"))
        assertFalse(ConversationChannelPolicy.shouldUpdateName("新备注", "新备注"))
    }

    @Test fun `freshlyPostedIds overrides stale bubble suppression during async repost`() {
        val convA = Conversation(nid = 101, sourceUserId = 0).apply {
            title = "群聊A"
            type = ConversationType.GROUP
            notificationPostTime = 300L
            messages.add(ChatMessage("新消息", "成员", 300L))
        }
        val convB = Conversation(nid = 102, sourceUserId = 0).apply {
            title = "好友B"
            type = ConversationType.DIRECT
            notificationPostTime = 200L
            messages.add(ChatMessage("在吗", "好友B", 200L))
        }
        val staleShade = listOf(
            UnifiedConversationFoldingPolicy.ActiveShadeEntry(
                id = 101,
                groupKey = UnifiedConversationFoldingPolicy.GROUP_KEY,
                isGroupSummary = false,
                isBubbleSuppressed = true,
                title = "群聊A",
                lastMessage = "旧消息",
                postTime = 100L,
            ),
            UnifiedConversationFoldingPolicy.ActiveShadeEntry(
                id = 102,
                groupKey = UnifiedConversationFoldingPolicy.GROUP_KEY,
                isGroupSummary = false,
                isBubbleSuppressed = false,
                title = "好友B",
                lastMessage = "在吗",
                postTime = 200L,
            ),
        )
        val withoutOverride = UnifiedConversationFoldingPolicy.evaluate(
            UnifiedConversationFoldingPolicy.mergeWithActiveShade(
                conversations = listOf(convA, convB),
                activeShade = staleShade,
                ignoredIds = setOf(UnifiedConversationFoldingPolicy.SUMMARY_ID),
            )
        )
        assertFalse(withoutOverride.showSummary)

        val withOverride = UnifiedConversationFoldingPolicy.evaluate(
            UnifiedConversationFoldingPolicy.mergeWithActiveShade(
                conversations = listOf(convA, convB),
                activeShade = staleShade,
                ignoredIds = setOf(UnifiedConversationFoldingPolicy.SUMMARY_ID),
                freshlyPostedIds = setOf(101),
            )
        )
        assertTrue(withOverride.showSummary)
        assertEquals(2, withOverride.totalCount)
    }

    @Test fun `shouldUpdateSummary detects missing, matching, stale, and unneeded summaries`() {
        val twoResult = UnifiedConversationFoldingPolicy.evaluate(listOf(entry(1), entry(2)))
        val oneResult = UnifiedConversationFoldingPolicy.evaluate(listOf(entry(1)))

        assertTrue(
            UnifiedConversationFoldingPolicy.shouldUpdateSummary(
                activeShade = emptyList(),
                result = twoResult,
                summaryText = "2 个会话有新消息",
            )
        )

        val existingTwoSummary = listOf(
            UnifiedConversationFoldingPolicy.ActiveShadeEntry(
                id = UnifiedConversationFoldingPolicy.SUMMARY_ID,
                groupKey = UnifiedConversationFoldingPolicy.GROUP_KEY,
                isGroupSummary = true,
                isBubbleSuppressed = false,
                title = "小红书通知进化",
                lastMessage = "2 个会话有新消息",
                postTime = 200L,
            )
        )
        assertFalse(
            UnifiedConversationFoldingPolicy.shouldUpdateSummary(
                activeShade = existingTwoSummary,
                result = twoResult,
                summaryText = "2 个会话有新消息",
            )
        )
        assertTrue(
            UnifiedConversationFoldingPolicy.shouldUpdateSummary(
                activeShade = existingTwoSummary,
                result = UnifiedConversationFoldingPolicy.evaluate(listOf(entry(1), entry(2), entry(3))),
                summaryText = "3 个会话有新消息",
            )
        )
        assertTrue(
            UnifiedConversationFoldingPolicy.shouldUpdateSummary(
                activeShade = existingTwoSummary,
                result = oneResult,
                summaryText = "1 个会话有新消息",
            )
        )
        assertFalse(
            UnifiedConversationFoldingPolicy.shouldUpdateSummary(
                activeShade = emptyList(),
                result = oneResult,
                summaryText = "1 个会话有新消息",
            )
        )
    }
}
