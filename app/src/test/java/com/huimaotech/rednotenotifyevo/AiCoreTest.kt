package com.huimaotech.rednotenotifyevo

import org.junit.Assert.*
import org.junit.Test

class AiCoreTest {
    @Test fun endpointRequiresStrictHttpsWithoutCredentialsOrQuery() {
        assertTrue(AiEndpointValidator.validate("https://api.example.com/v1/chat/completions").isSuccess)
        listOf(
            "http://api.example.com/v1/chat/completions",
            "https://user:pass@api.example.com/v1/chat/completions",
            "https://api.example.com/v1/chat/completions?q=x",
            "https://api.example.com/v1/chat/completions#x",
            "https:///v1/chat/completions",
            "https://api.example.com:8443/v1/chat/completions",
        ).forEach { assertTrue(it, AiEndpointValidator.validate(it).isFailure) }
    }

    @Test fun selectionDefaultsEmptyAndSortsFiltersAndCaps() {
        assertTrue(AiPromptBuilder.prepare(sampleMessages(3), emptySet()).messages.isEmpty())
        val prepared = AiPromptBuilder.prepare(sampleMessages(1100).reversed(), setOf("a"))
        assertEquals(AI_MAX_MESSAGES, prepared.messages.size)
        assertTrue(prepared.messages.zipWithNext().all { it.first.timestamp <= it.second.timestamp })
        assertTrue(prepared.characterCount <= AI_MAX_CHARS)
    }

    @Test fun promptExcludesOutgoingPlaceholdersAndWrongSource() {
        val excluded = listOf(
            message(1, "未发送小红书", incoming = true),
            message(2, "本地回显 hello", incoming = true),
            message(3, "secret outgoing", incoming = false),
            message(4, "wrong source", incoming = true, source = "other"),
        )
        val result = AiPromptBuilder.prepare(excluded + message(5, "保留内容"), setOf("a"))
        assertEquals(1, result.messages.size)
        assertTrue(result.prompt.contains("保留内容"))
        assertFalse(result.prompt.contains("secret outgoing"))
        assertFalse(result.prompt.contains("未发送小红书"))
    }

    @Test fun jsonEscapesAndParsesContent() {
        val request = AiJson.request("m\"x", "sys\n", "中文\\\n")
        assertTrue(request.contains("m\\\"x"))
        assertTrue(request.contains("sys\\n"))
        assertEquals("第一行\n第二行 \"ok\"", AiJson.responseContent("""{"choices":[{"message":{"content":"第一行\n第二行 \"ok\""}}]}"""))
    }

    @Test fun responseRejectsMissingChoice() {
        assertThrows(IllegalArgumentException::class.java) { AiJson.responseContent("{}") }
    }

    @Test fun fakeSecretStoreNeverNeedsPersistence() {
        val fake = FakeSecretStore()
        val input = "sk-test".toCharArray()
        fake.put(input)
        assertTrue(input.all { it == '\u0000' })
        assertArrayEquals("sk-test".toCharArray(), fake.get())
        fake.clear(); assertFalse(fake.exists())
    }

    @Test fun promptGroupsByConversationTitleWithoutStableIds() {
        val result = AiPromptBuilder.prepare(
            listOf(message(1, "早上好"), message(2, "晚上好")),
            setOf("a"),
            zone = java.time.ZoneOffset.UTC,
        )
        assertTrue(result.prompt.contains("## 会话"))
        assertFalse(result.prompt.contains("[a]"))
        assertTrue(result.prompt.contains("[1970-01-01 00:00] 发送者: 早上好"))
        assertTrue(result.prompt.contains("早上好") && result.prompt.contains("晚上好"))
    }

    @Test fun promptFormatsTimestampsAndKeepsTiedConversations() {
        val ts = 1_766_389_800_000L // 2025-12-22 07:50 UTC
        val first = StoredHistoryMessage(1, "a", "工作群", "张三", "发版了", ts, "GROUP", true, "qq_evolved_notification")
        val second = StoredHistoryMessage(2, "b", "家人群", "妈妈", "回家吃饭", ts, "GROUP", true, "qq_evolved_notification")
        val result = AiPromptBuilder.prepare(listOf(first, second), setOf("a", "b"), zone = java.time.ZoneOffset.UTC)
        assertEquals(2, result.conversationCount)
        assertTrue(result.prompt.contains("## 工作群"))
        assertTrue(result.prompt.contains("## 家人群"))
        assertTrue(result.prompt.contains("[2025-12-22 07:50] 张三: 发版了"))
        assertTrue(result.prompt.contains("[2025-12-22 07:50] 妈妈: 回家吃饭"))
        assertFalse(result.prompt.contains(ts.toString()))
    }

    @Test fun promptStrictlyEnforcesMaxCharsAcrossManyConversations() {
        val longBody = "测".repeat(200)
        val many = (1..400).map { i ->
            StoredHistoryMessage(
                i.toLong(),
                "id-$i",
                "超长会话标题-$i",
                "发送者",
                longBody,
                1_766_389_800_000L + i * 1000L,
                "DIRECT",
                true,
                "qq_evolved_notification",
            )
        }
        val result = AiPromptBuilder.prepare(many, many.mapTo(hashSetOf()) { it.conversationStableId }, zone = java.time.ZoneOffset.UTC)
        assertTrue(result.messages.isNotEmpty())
        assertEquals(result.prompt.length, result.characterCount)
        assertTrue(result.characterCount <= AI_MAX_CHARS)
    }

    @Test fun multiTurnChatEmbedsContextOnceAndSkipsErrors() {
        val history = listOf(
            AiChatTurn(role = AiChatRole.USER, text = "今天谁找我？"),
            AiChatTurn(role = AiChatRole.ASSISTANT, text = "张三找过你。"),
            AiChatTurn(role = AiChatRole.ASSISTANT, text = "网络超时", isError = true),
        )
        val turns = AiChatPromptPolicy.buildTurns("## 张三\n[2026-12-22 10:00] 张三: 下午开会", history, "几点开会？")
        assertEquals(3, turns.size)
        assertEquals(AiChatRole.USER, turns[0].role)
        assertTrue(turns[0].text.contains("## 张三"))
        assertTrue(turns[0].text.contains("今天谁找我？"))
        assertEquals("张三找过你。", turns[1].text)
        assertEquals("几点开会？", turns[2].text)
        assertFalse(turns.any { it.text.contains("网络超时") })
    }

    @Test fun sseDeltaParsersExtractOnlyTextContent() {
        val chatChunk = """{"choices":[{"delta":{"role":"assistant","reasoning_content":"思考中","content":"你好"}}]}"""
        assertEquals("你好", AiJson.chatDeltaContent(chatChunk))
        val reasoningOnly = """{"choices":[{"delta":{"reasoning_content":"思考中","content":null}}]}"""
        assertNull(AiJson.chatDeltaContent(reasoningOnly))
        val responsesChunk = """{"type":"response.output_text.delta","delta":"世界"}"""
        assertEquals("世界", AiJson.responsesDeltaContent(responsesChunk))
        val responsesOther = """{"type":"response.created","delta":"ignore"}"""
        assertNull(AiJson.responsesDeltaContent(responsesOther))
    }

    @Test fun homeGreetingPolicyFormatsDateAndTimeOfDay() {
        val zone = java.time.ZoneOffset.UTC
        val tuesdayAfternoon = java.time.ZonedDateTime.of(2026, 12, 22, 15, 46, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("2026年12月22日星期二", HomeGreetingPolicy.dateHeader(tuesdayAfternoon, zone))
        assertEquals("下午好", HomeGreetingPolicy.greeting(tuesdayAfternoon, zone))
        val morning = java.time.ZonedDateTime.of(2026, 12, 22, 8, 30, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("早上好", HomeGreetingPolicy.greeting(morning, zone))
        val evening = java.time.ZonedDateTime.of(2026, 12, 22, 21, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("晚上好", HomeGreetingPolicy.greeting(evening, zone))
    }

    @Test fun customDateRangeComputesInclusiveDayWindowAndFormatsLabels() {
        val zone = java.time.ZoneOffset.ofHours(8)
        val now = java.time.ZonedDateTime.of(2026, 12, 22, 20, 15, 0, 0, zone).toInstant().toEpochMilli()
        val reversed = AiCustomDateRange(java.time.LocalDate.of(2026, 12, 15), java.time.LocalDate.of(2026, 12, 10))
        val window = AiRangePolicy.window(AiRange.CUSTOM, reversed, now, zone)
        assertEquals(
            java.time.ZonedDateTime.of(2026, 12, 10, 0, 0, 0, 0, zone).toInstant().toEpochMilli(),
            window.startMillis,
        )
        assertEquals(
            java.time.ZonedDateTime.of(2026, 12, 16, 0, 0, 0, 0, zone).toInstant().toEpochMilli(),
            window.endExclusiveMillis,
        )
        assertEquals("12/10 - 12/15", AiRangePolicy.label(AiRange.CUSTOM, reversed, now, zone))

        val singleDay = AiCustomDateRange(java.time.LocalDate.of(2026, 12, 18), java.time.LocalDate.of(2026, 12, 18))
        assertEquals("12/18", AiRangePolicy.label(AiRange.CUSTOM, singleDay, now, zone))

        val crossYear = AiCustomDateRange(java.time.LocalDate.of(2025, 12, 28), java.time.LocalDate.of(2026, 1, 3))
        assertEquals("2025/12/28 - 2026/1/3", AiRangePolicy.label(AiRange.CUSTOM, crossYear, now, zone))

        val date = java.time.LocalDate.of(2026, 12, 18)
        assertEquals(date, AiRangePolicy.utcPickerMillisToLocalDate(AiRangePolicy.localDateToUtcPickerMillis(date)))
    }

    @Test fun conversationFilterMatchesCaseInsensitivelyAndTrims() {
        val list = listOf(
            ConversationHistorySummary("1", "微信支付", 100L, 15, false),
            ConversationHistorySummary("2", "Android Dev 群", 200L, 42, false),
            ConversationHistorySummary("3", "家人群", 300L, 7, false),
        )
        assertEquals(3, AiConversationFilterPolicy.filter(list, "   ").size)
        assertEquals(listOf("2"), AiConversationFilterPolicy.filter(list, "  dev ").map { it.stableId })
        assertEquals(listOf("1"), AiConversationFilterPolicy.filter(list, "支付").map { it.stableId })
        assertTrue(AiConversationFilterPolicy.filter(list, "不存在").isEmpty())
    }

    private fun sampleMessages(count: Int) = (0 until count).map { message(it.toLong(), "消息$it") }
    private fun message(id: Long, text: String, incoming: Boolean = true, source: String = "qq_evolved_notification") = StoredHistoryMessage(
        id, "a", "会话", "发送者", text, id, "CHAT", incoming, source,
    )

    private class FakeSecretStore : AiSecretStore {
        private var secret: CharArray? = null
        override fun put(providerId: String, secret: CharArray) { this.secret = secret.copyOf(); secret.fill('\u0000') }
        override fun get(providerId: String) = secret?.copyOf()
        override fun clear(providerId: String) { secret?.fill('\u0000'); secret = null }
    }
}
