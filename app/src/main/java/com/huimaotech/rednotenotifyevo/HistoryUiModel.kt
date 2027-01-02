package com.huimaotech.rednotenotifyevo

import java.time.Instant
import java.time.ZoneId

const val HISTORY_PAGE_SIZE = 30
const val HISTORY_CONVERSATION_PAGE_SIZE = 200

enum class HistoryRange(val label: String) {
    ALL("全部"),
    TODAY("今天"),
    DAYS_7("7天"),
    DAYS_30("30天"),
    CUSTOM("自定义日期"),
}

object HistoryRangePolicy {
    fun cutoff(range: HistoryRange, now: Long, zoneId: ZoneId = ZoneId.systemDefault()): Long = when (range) {
        HistoryRange.ALL, HistoryRange.CUSTOM -> 0L
        HistoryRange.TODAY -> Instant.ofEpochMilli(now).atZone(zoneId).toLocalDate()
            .atStartOfDay(zoneId).toInstant().toEpochMilli()
        HistoryRange.DAYS_7 -> now - 7L * 24 * 60 * 60 * 1000
        HistoryRange.DAYS_30 -> now - 30L * 24 * 60 * 60 * 1000
    }

    fun window(
        range: HistoryRange,
        customDateRange: AiCustomDateRange?,
        now: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): AiTimeWindow {
        if (range == HistoryRange.CUSTOM && customDateRange != null) {
            return AiRangePolicy.window(AiRange.CUSTOM, customDateRange, now, zoneId)
        }
        return AiTimeWindow(startMillis = cutoff(range, now, zoneId), endExclusiveMillis = null)
    }

    fun label(
        range: HistoryRange,
        customDateRange: AiCustomDateRange?,
        now: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String = if (range == HistoryRange.CUSTOM && customDateRange != null) {
        AiRangePolicy.label(AiRange.CUSTOM, customDateRange, now, zoneId)
    } else {
        range.label
    }
}

enum class HistoryUiError { KEY_UNAVAILABLE, READ_FAILED }

object HistoryUiStatePolicy {
    fun mapError(error: Throwable): HistoryUiError = when (error) {
        is HistoryReadException -> HistoryUiError.KEY_UNAVAILABLE
        else -> HistoryUiError.READ_FAILED
    }
}

object RetentionSelection {
    val values = listOf(Retention.HOURS_24, Retention.DAYS_7, Retention.DAYS_30, Retention.FOREVER)
    fun restore(name: String?): Retention = values.firstOrNull { it.name == name } ?: Retention.DAYS_7
    fun label(value: Retention): String = when (value) {
        Retention.HOURS_24 -> "24 小时"
        Retention.DAYS_7 -> "7 天"
        Retention.DAYS_30 -> "30 天"
        Retention.FOREVER -> "永久"
    }
}

object MaxRowsSelection {
    fun label(maxRows: Int?): String = when (val normalized = HistoryPolicy.normalizeMaxRows(maxRows)) {
        null -> "无限制"
        else -> "最多 $normalized 条"
    }
}

object HistorySearchPolicy {
    const val RESULT_LIMIT = 100
    const val MAX_SCAN = 10_000
    const val BATCH_SIZE = 500

    fun tokens(query: String): List<String> =
        query.trim().split(Regex("\\s+")).filter(String::isNotBlank).distinctBy { it.lowercase() }

    /** Every keyword must appear in the title, sender, or text (case-insensitive). */
    fun matches(query: String, title: String, sender: String, text: String): Boolean {
        val tokens = tokens(query)
        if (tokens.isEmpty()) return false
        val haystack = "$title\n$sender\n$text".lowercase()
        return tokens.all { it.lowercase() in haystack }
    }
}

data class HistoryUiState(
    val settings: HistorySettingsSnapshot = HistorySettingsSnapshot(),
    val stats: HistoryStats = HistoryStats(0, 0),
    val range: HistoryRange = HistoryRange.ALL,
    val customDateRange: AiCustomDateRange? = null,
    val conversations: List<ConversationHistorySummary> = emptyList(),
    val todayConversations: List<ConversationHistorySummary> = emptyList(),
    val hasMoreConversations: Boolean = false,
    val detailStableId: String? = null,
    val detailMessages: List<StoredHistoryMessage> = emptyList(),
    val hasMoreMessages: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<StoredHistoryMessage> = emptyList(),
    val searching: Boolean = false,
    val searchScanned: Int = 0,
    val searchTruncated: Boolean = false,
    val loading: Boolean = true,
    val error: HistoryUiError? = null,
) {
    val rangeLabel: String
        get() = HistoryRangePolicy.label(range, customDateRange)
}
