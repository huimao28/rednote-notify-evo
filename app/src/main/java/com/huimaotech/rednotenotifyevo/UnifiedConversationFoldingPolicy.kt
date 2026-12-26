package com.huimaotech.rednotenotifyevo

/** Pure policy for deciding whether active unread conversations share a summary. */
object UnifiedConversationFoldingPolicy {
    const val SUMMARY_THRESHOLD = 2
    const val MAX_SUMMARY_LINES = 5
    const val GROUP_KEY = "evo_group_unified_conversations"
    const val SUMMARY_ID = 900010
    val LEGACY_SUMMARY_IDS = intArrayOf(900001, 900002, 900003)

    data class Entry(
        val id: Int,
        val type: ConversationType,
        val title: String,
        val lastMessage: String,
        val lastTimestamp: Long,
    )

    data class ActiveShadeEntry(
        val id: Int,
        val groupKey: String?,
        val isGroupSummary: Boolean,
        val isBubbleSuppressed: Boolean,
        val title: String,
        val lastMessage: String,
        val postTime: Long,
    )

    data class Result(
        val showSummary: Boolean,
        val entries: List<Entry>,
        val totalCount: Int = entries.size,
    )

    fun evaluate(entries: List<Entry>): Result = Result(
        showSummary = entries.size >= SUMMARY_THRESHOLD,
        entries = entries.sortedByDescending { it.lastTimestamp }.take(MAX_SUMMARY_LINES),
        totalCount = entries.size,
    )

    fun mergeWithActiveShade(
        conversations: List<Conversation>,
        activeShade: List<ActiveShadeEntry>,
        ignoredIds: Set<Int>,
        freshlyPostedIds: Set<Int> = emptySet(),
    ): List<Entry> {
        val convById = conversations.associateBy { it.nid }
        val suppressedIds = activeShade
            .asSequence()
            .filter { it.isBubbleSuppressed && it.id !in freshlyPostedIds }
            .map { it.id }
            .toSet()
        val merged = LinkedHashMap<Int, Entry>()
        for (conv in conversations) {
            if (conv.nid in ignoredIds || conv.nid in suppressedIds) continue
            val last = conv.messages.lastOrNull()
            merged[conv.nid] = Entry(
                id = conv.nid,
                type = conv.type,
                title = conv.title,
                lastMessage = last?.text.orEmpty(),
                lastTimestamp = last?.timestamp ?: conv.notificationPostTime,
            )
        }
        for (shade in activeShade) {
            if (shade.id in ignoredIds || shade.isGroupSummary) continue
            if (shade.isBubbleSuppressed && shade.id !in freshlyPostedIds) continue
            if (shade.groupKey != GROUP_KEY) continue
            if (shade.id in merged) continue
            val conv = convById[shade.id]
            merged[shade.id] = Entry(
                id = shade.id,
                type = conv?.type ?: ConversationType.UNKNOWN,
                title = shade.title.ifBlank { conv?.title.orEmpty() },
                lastMessage = shade.lastMessage,
                lastTimestamp = shade.postTime,
            )
        }
        return merged.values.toList()
    }

    fun shouldUpdateSummary(
        activeShade: List<ActiveShadeEntry>,
        result: Result,
        summaryText: String,
        summaryId: Int = SUMMARY_ID,
    ): Boolean {
        val existingSummary = activeShade.firstOrNull { it.id == summaryId && it.isGroupSummary }
        return if (result.showSummary) {
            existingSummary == null || existingSummary.lastMessage != summaryText
        } else {
            existingSummary != null
        }
    }

    fun fromConversations(conversations: List<Conversation>): Result = evaluate(
        conversations.map { conversation ->
            val last = conversation.messages.lastOrNull()
            Entry(
                id = conversation.nid,
                type = conversation.type,
                title = conversation.title,
                lastMessage = last?.text.orEmpty(),
                lastTimestamp = last?.timestamp ?: conversation.notificationPostTime,
            )
        }
    )
}
