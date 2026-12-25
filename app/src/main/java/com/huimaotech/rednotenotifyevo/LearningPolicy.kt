/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

enum class AutoLearningDecision {
    ADMITTED,
    DISABLED,
    BUSY,
    RATE_LIMITED,
    ALREADY_CONSIDERED,
    ALREADY_LEARNED,
    STALE,
}

/** Main-thread only. Busy/rate-limited work is skipped without consuming the conversation. */
class AutoLearningPolicy {
    private val attempts = ArrayDeque<Long>()
    private val attemptedIds = mutableSetOf<String>()

    private fun attemptKey(conv: Conversation): String =
        conv.conversationStableId.ifBlank { "${conv.sourceUserId}:${conv.nid}" }

    fun decide(conv: Conversation, enabled: Boolean, busy: Boolean, now: Long): AutoLearningDecision {
        if (!enabled) return AutoLearningDecision.DISABLED
        if (conv.autoLearningConsidered || attemptKey(conv) in attemptedIds) {
            return AutoLearningDecision.ALREADY_CONSIDERED
        }
        if (conv.learnedRoute != null) return AutoLearningDecision.ALREADY_LEARNED
        if (ConversationStore.get(conv.nid, conv.sourceUserId) !== conv) return AutoLearningDecision.STALE
        if (busy) return AutoLearningDecision.BUSY
        while (attempts.isNotEmpty() && now - attempts.first() >= 3_600_000L) attempts.removeFirst()
        if (attempts.size >= 6 || (attempts.isNotEmpty() && now - attempts.last() < 60_000L)) {
            return AutoLearningDecision.RATE_LIMITED
        }
        attempts.addLast(now)
        attemptedIds.add(attemptKey(conv))
        conv.autoLearningConsidered = true
        return AutoLearningDecision.ADMITTED
    }

    fun admit(conv: Conversation, enabled: Boolean, busy: Boolean, now: Long): Boolean =
        decide(conv, enabled, busy, now) == AutoLearningDecision.ADMITTED

    /**
     * Releases the conversation for retry only when the attempt aborted BEFORE dispatching
     * `PendingIntent.send()`. Once `send()` has been invoked ([dispatched] == true), keep the
     * conversation marked attempted so incoming messages never repeatedly jump into RedNote.
     */
    fun failed(conv: Conversation, dispatched: Boolean = false) {
        if (!dispatched && conv.learnedRoute == null) {
            conv.autoLearningConsidered = false
            attemptedIds.remove(attemptKey(conv))
        }
    }

    fun clearAttempted() {
        attemptedIds.clear()
    }
}

/** Both manual and automatic requests share one slot and one cancellation epoch. */
class LearningRequestGate {
    private var serial = 0L
    private var active: Long? = null

    fun begin(): Long? {
        if (active != null) return null
        return (++serial).also { active = it }
    }

    fun accepts(id: Long): Boolean = active == id

    fun finish(id: Long): Boolean {
        if (!accepts(id)) return false
        active = null
        return true
    }

    fun cancel() {
        active = null
        ++serial
    }
}
