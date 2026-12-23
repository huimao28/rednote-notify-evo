package com.huimaotech.rednotenotifyevo

import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

const val AI_MAX_MESSAGES = 1000
const val AI_MAX_CHARS = 50_000
const val AI_MAX_RESPONSE_BYTES = 2L * 1024 * 1024

data class AiEndpoint(val url: String, val host: String)

object AiEndpointValidator {
    fun validate(raw: String): Result<AiEndpoint> = runCatching {
        require(raw.isNotBlank()) { "端点不能为空" }
        val uri = URI(raw.trim())
        require(uri.scheme.equals("https", true)) { "仅允许 HTTPS" }
        require(uri.rawUserInfo == null) { "端点不能包含用户信息" }
        require(uri.rawQuery == null && uri.rawFragment == null) { "端点不能包含查询或片段" }
        require(!uri.host.isNullOrBlank()) { "端点必须包含明确主机" }
        require(uri.port in listOf(-1, 443)) { "仅允许默认 HTTPS 端口" }
        require(uri.path?.startsWith("/") == true && uri.path.isNotBlank()) { "端点必须包含 API 路径" }
        AiEndpoint(uri.normalize().toASCIIString().removeSuffix("/"), uri.host.lowercase())
    }
}

enum class AiRange(val label: String, val days: Int) {
    TODAY("今天", 1),
    DAYS_3("3天", 3),
    DAYS_7("7天", 7),
    CUSTOM("自定义日期", 0),
}

data class AiCustomDateRange(
    val startDate: LocalDate,
    val endDate: LocalDate,
) {
    fun normalized(): AiCustomDateRange =
        if (endDate.isBefore(startDate)) AiCustomDateRange(endDate, startDate) else this
}

data class AiTimeWindow(
    val startMillis: Long,
    val endExclusiveMillis: Long? = null,
)

object AiRangePolicy {
    fun cutoff(range: AiRange, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long = when (range) {
        AiRange.TODAY, AiRange.CUSTOM ->
            Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        else -> now - range.days.toLong() * 24 * 60 * 60 * 1000
    }

    fun window(
        range: AiRange,
        customDateRange: AiCustomDateRange?,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): AiTimeWindow {
        if (range == AiRange.CUSTOM && customDateRange != null) {
            val normalized = customDateRange.normalized()
            val start = normalized.startDate.atStartOfDay(zone).toInstant().toEpochMilli()
            val endExclusive = normalized.endDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            return AiTimeWindow(startMillis = start, endExclusiveMillis = endExclusive)
        }
        return AiTimeWindow(startMillis = cutoff(range, now, zone), endExclusiveMillis = null)
    }

    fun label(
        range: AiRange,
        customDateRange: AiCustomDateRange?,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        if (range != AiRange.CUSTOM || customDateRange == null) return range.label
        val normalized = customDateRange.normalized()
        val currentYear = Instant.ofEpochMilli(now).atZone(zone).year
        fun fmt(date: LocalDate, includeYear: Boolean): String =
            if (includeYear) "${date.year}/${date.monthValue}/${date.dayOfMonth}"
            else "${date.monthValue}/${date.dayOfMonth}"
        val includeYear = normalized.startDate.year != currentYear || normalized.endDate.year != currentYear
        return if (normalized.startDate == normalized.endDate) {
            fmt(normalized.startDate, includeYear)
        } else {
            "${fmt(normalized.startDate, includeYear)} - ${fmt(normalized.endDate, includeYear)}"
        }
    }

    /** Material 3 DateRangePicker represents dates as UTC midnight timestamps. */
    fun utcPickerMillisToLocalDate(millis: Long): LocalDate =
        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

    fun localDateToUtcPickerMillis(date: LocalDate): Long =
        date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
}

object AiConversationFilterPolicy {
    fun filter(
        conversations: List<ConversationHistorySummary>,
        query: String,
    ): List<ConversationHistorySummary> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return conversations
        return conversations.filter { it.title.contains(trimmed, ignoreCase = true) }
    }
}

data class AiPreparedPayload(
    val messages: List<StoredHistoryMessage>,
    val prompt: String,
    val conversationCount: Int,
    val characterCount: Int,
)

object AiPromptBuilder {
    const val SYSTEM = "你是谨慎的消息摘要助手。输入来自通知捕获，可能不完整。只能依据输入，禁止编造。用中文输出：摘要、待办、重要决定、未回复事项；无法判断时明确说明。"
    private const val PROMPT_HEADER = "以下是按会话分组的通知捕获原文（可能缺失上下文）：\n"
    private val TIMESTAMP_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    internal fun formatTimestamp(timestampMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(timestampMillis).atZone(zone).format(TIMESTAMP_FORMAT)

    fun isEligible(message: StoredHistoryMessage): Boolean {
        if (!message.incoming || message.source != "qq_evolved_notification") return false
        val text = message.text.trim()
        if (text.isBlank()) return false
        val placeholders = listOf("未发送小红书", "本地回显", "系统占位", "[占位]", "消息发送失败")
        return placeholders.none { text.contains(it, ignoreCase = true) }
    }

    fun prepare(
        messages: List<StoredHistoryMessage>,
        selectedIds: Set<String>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): AiPreparedPayload {
        if (selectedIds.isEmpty()) return AiPreparedPayload(emptyList(), "", 0, 0)
        val sorted = messages.asSequence()
            .filter { it.conversationStableId in selectedIds && isEligible(it) }
            .sortedWith(compareBy<StoredHistoryMessage> { it.timestamp }.thenBy { it.id })
            .take(AI_MAX_MESSAGES)
        val accepted = mutableListOf<StoredHistoryMessage>()
        val seenTitles = hashSetOf<String>()
        var usedChars = PROMPT_HEADER.length
        for (message in sorted) {
            val headerCost = if (message.title in seenTitles) 0 else ("## ${message.title}\n".length)
            val line = "[${formatTimestamp(message.timestamp, zone)}] ${message.sender}: ${message.text}\n"
            if (usedChars + headerCost + line.length > AI_MAX_CHARS) break
            seenTitles += message.title
            usedChars += headerCost + line.length
            accepted += message
        }
        if (accepted.isEmpty()) return AiPreparedPayload(emptyList(), "", 0, 0)
        // Newer captured notifications no longer carry the stable conversation id in their
        // title, so a stable-id-only header is meaningless for the model. Group lines by
        // human-readable conversation title instead, preserving all titles even on tied timestamps.
        val grouped = accepted.groupBy { it.title }
            .entries
            .sortedWith(
                compareBy<Map.Entry<String, List<StoredHistoryMessage>>> { it.value.last().timestamp }
                    .thenBy { it.key }
            )
        val promptBody = buildString(usedChars) {
            append(PROMPT_HEADER)
            grouped.forEach { (title, items) ->
                append("## $title\n")
                items.forEach { append("[${formatTimestamp(it.timestamp, zone)}] ${it.sender}: ${it.text}\n") }
            }
        }
        return AiPreparedPayload(accepted, promptBody, grouped.size, promptBody.length)
    }
}

enum class AiChatRole(val apiRole: String) {
    USER("user"),
    ASSISTANT("assistant"),
}

data class AiChatTurn(
    val id: String = java.util.UUID.randomUUID().toString(),
    val role: AiChatRole,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isError: Boolean = false,
)

object AiChatPromptPolicy {
    const val CHAT_SYSTEM = "你是小红书通知进化内置的消息问答与摘要助手。你会收到用户本机通过通知捕获的 小红书 消息记录（可能不完整，不包含未触发通知的内容）。只能依据提供的消息回答，禁止编造；若消息中无相关内容请直接说明。回答简洁清晰，可使用 Markdown 标题、加粗和清单。"

    val QUICK_PROMPTS: List<String> = listOf(
        "今天谁找过我？",
        "总结今天的重点消息",
        "提取待办和重要决定",
        "有没有我可能漏回的消息？",
    )

    fun buildTurns(
        contextPrompt: String,
        history: List<AiChatTurn>,
        userQuestion: String,
        maxHistoryTurns: Int = 10,
        maxTotalChars: Int = AI_MAX_CHARS + 8_000,
    ): List<AiChatTurn> {
        val question = userQuestion.trim()
        require(question.isNotEmpty()) { "问题不能为空" }
        val contextBlock = contextPrompt.trim().take(AI_MAX_CHARS)
        val cleanHistory = history.filter { !it.isError && it.text.isNotBlank() }.takeLast(maxHistoryTurns)

        val result = mutableListOf<AiChatTurn>()
        val contextPrefix = if (contextBlock.isNotEmpty()) {
            "$contextBlock\n\n---\n用户提问："
        } else {
            "（当前所选时间与会话范围内暂无已捕获的 小红书 消息。）\n\n用户提问："
        }

        if (cleanHistory.isEmpty()) {
            result += AiChatTurn(role = AiChatRole.USER, text = "$contextPrefix$question")
            return result
        }

        val first = cleanHistory.first()
        val tail = mutableListOf<AiChatTurn>()
        if (first.role == AiChatRole.USER) {
            result += first.copy(text = "$contextPrefix${first.text}")
            tail += cleanHistory.drop(1)
        } else {
            result += AiChatTurn(role = AiChatRole.USER, text = "${contextPrefix}请基于以上消息回答后续问题。")
            tail += cleanHistory
        }
        val latestUser = AiChatTurn(role = AiChatRole.USER, text = question)
        val baseChars = result.sumOf { it.text.length } + latestUser.text.length
        var remaining = (maxTotalChars - baseChars).coerceAtLeast(0)
        val keptTail = mutableListOf<AiChatTurn>()
        for (turn in tail.asReversed()) {
            if (turn.text.length <= remaining) {
                keptTail += turn
                remaining -= turn.text.length
            } else {
                break
            }
        }
        result += keptTail.asReversed()
        result += latestUser
        return result
    }
}

object AiJson {
    fun escape(value: String): String = buildString(value.length + 16) {
        value.forEach { c -> when (c) {
            '"' -> append("\\\""); '\\' -> append("\\\\"); '\b' -> append("\\b")
            '\u000C' -> append("\\f"); '\n' -> append("\\n"); '\r' -> append("\\r"); '\t' -> append("\\t")
            else -> if (c.code < 0x20) append("\\u%04x".format(c.code)) else append(c)
        } }
    }

    fun request(model: String, system: String, user: String): String =
        "{\"model\":\"${escape(model)}\",\"stream\":false,\"temperature\":0.2," +
            "\"messages\":[{\"role\":\"system\",\"content\":\"${escape(system)}\"}," +
            "{\"role\":\"user\",\"content\":\"${escape(user)}\"}]}"

    fun chatRequest(model: String, system: String, messages: List<AiChatTurn>, stream: Boolean): String = buildString {
        append("{\"model\":\""); append(escape(model))
        append("\",\"stream\":"); append(stream)
        append(",\"temperature\":0.2,\"messages\":[")
        append("{\"role\":\"system\",\"content\":\""); append(escape(system)); append("\"}")
        messages.forEach { turn ->
            append(",{\"role\":\""); append(turn.role.apiRole)
            append("\",\"content\":\""); append(escape(turn.text)); append("\"}")
        }
        append("]}")
    }

    fun responsesRequest(model: String, system: String, user: String): String =
        "{\"model\":\"${escape(model)}\",\"stream\":false,\"instructions\":\"${escape(system)}\"," +
            "\"input\":\"${escape(user)}\"}"

    fun responsesChatRequest(model: String, system: String, messages: List<AiChatTurn>, stream: Boolean): String = buildString {
        append("{\"model\":\""); append(escape(model))
        append("\",\"stream\":"); append(stream)
        append(",\"instructions\":\""); append(escape(system))
        append("\",\"input\":[")
        messages.forEachIndexed { index, turn ->
            if (index > 0) append(',')
            append("{\"role\":\""); append(turn.role.apiRole)
            append("\",\"content\":\""); append(escape(turn.text)); append("\"}")
        }
        append("]}")
    }

    /** Extracts choices[0].delta.content from a Chat Completions SSE chunk. */
    fun chatDeltaContent(json: String): String? {
        val choices = json.indexOf("\"choices\"")
        if (choices < 0) return null
        val deltaObj = objectSlice(json, "delta", choices) ?: return null
        return stringValue(deltaObj, "content", 0)?.takeIf { it.isNotEmpty() }
    }

    /** Extracts output text delta from a Responses API SSE event. */
    fun responsesDeltaContent(json: String): String? {
        val type = stringValue(json, "type", 0) ?: return null
        if (type == "response.output_text.delta") {
            return stringValue(json, "delta", 0)?.takeIf { it.isNotEmpty() }
        }
        return null
    }

    fun responsesContent(json: String): String {
        val output = json.indexOf("\"output\"")
        val directKey = json.indexOf("\"output_text\"")
        val direct = if (directKey >= 0 && (output < 0 || directKey < output)) stringValue(json, "output_text", directKey) else null
        if (!direct.isNullOrBlank()) return direct
        var from = output
        require(from >= 0) { "响应缺少 output" }
        val parts = mutableListOf<String>()
        while (true) {
            val key = json.indexOf("\"text\"", from)
            if (key < 0) break
            val text = stringValue(json, "text", key)
            if (!text.isNullOrBlank()) parts += text
            from = key + 6
        }
        return parts.joinToString("\n").takeIf { it.isNotBlank() } ?: error("响应缺少文本")
    }

    fun modelIds(json: String): List<String> {
        val data = json.indexOf("\"data\"")
        require(data >= 0) { "响应缺少 data" }
        val result = mutableListOf<String>()
        var from = data
        while (true) {
            val key = json.indexOf("\"id\"", from)
            if (key < 0) break
            stringValue(json, "id", key)?.trim()?.takeIf { it.isNotEmpty() }?.let(result::add)
            from = key + 4
        }
        return result.distinct()
    }

    private fun objectSlice(json: String, keyName: String, start: Int): String? {
        val key = json.indexOf("\"$keyName\"", start)
        if (key < 0) return null
        var i = json.indexOf(':', key) + 1
        while (i > 0 && i < json.length && json[i].isWhitespace()) i++
        if (i <= 0 || i >= json.length || json[i] != '{') return null
        val open = i
        var depth = 0
        var inString = false
        while (i < json.length) {
            val c = json[i++]
            if (inString) {
                if (c == '\\') { i++; continue }
                if (c == '"') inString = false
            } else {
                when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return json.substring(open, i)
                    }
                }
            }
        }
        return null
    }

    private fun stringValue(json: String, keyName: String, start: Int): String? {
        val key = json.indexOf("\"$keyName\"", start); if (key < 0) return null
        var i = json.indexOf(':', key) + 1; while (i > 0 && i < json.length && json[i].isWhitespace()) i++
        if (i <= 0 || i >= json.length || json[i] != '"') return null
        i++; val out = StringBuilder()
        while (i < json.length) { val c=json[i++]; if(c=='"') return out.toString(); if(c!='\\'){out.append(c);continue}; if(i>=json.length)return null
            when(val e=json[i++]){'"','\\','/'->out.append(e);'b'->out.append('\b');'f'->out.append('\u000C');'n'->out.append('\n');'r'->out.append('\r');'t'->out.append('\t');'u'->{if(i+4>json.length)return null;out.append(json.substring(i,i+4).toInt(16).toChar());i+=4};else->return null}}
        return null
    }

    /** Small strict parser for choices[0].message.content; decodes JSON string escapes. */
    fun responseContent(json: String): String {
        val choices = json.indexOf("\"choices\"")
        require(choices >= 0) { "响应缺少 choices" }
        val message = json.indexOf("\"message\"", choices)
        val key = json.indexOf("\"content\"", message)
        require(message >= 0 && key >= 0) { "响应缺少消息内容" }
        var i = json.indexOf(':', key) + 1
        while (i < json.length && json[i].isWhitespace()) i++
        require(i < json.length && json[i] == '"') { "响应内容格式无效" }
        i++
        val out = StringBuilder()
        while (i < json.length) {
            val c = json[i++]
            if (c == '"') return out.toString()
            if (c != '\\') { out.append(c); continue }
            require(i < json.length) { "响应转义无效" }
            when (val e = json[i++]) {
                '"', '\\', '/' -> out.append(e); 'b' -> out.append('\b'); 'f' -> out.append('\u000C')
                'n' -> out.append('\n'); 'r' -> out.append('\r'); 't' -> out.append('\t')
                'u' -> { require(i + 4 <= json.length); out.append(json.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                else -> error("响应转义无效")
            }
        }
        error("响应内容未结束")
    }
}

sealed interface AiPhase {
    data object Idle : AiPhase
    data object ConfigMissing : AiPhase
    data object Selecting : AiPhase
    data object Preview : AiPhase
    data object Confirming : AiPhase
    data object Running : AiPhase
    data class Success(val summary: String) : AiPhase
    data class Error(val message: String) : AiPhase
}
