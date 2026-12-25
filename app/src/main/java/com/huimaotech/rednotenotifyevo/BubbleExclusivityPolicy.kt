/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

/** Minimal representation of an active notification owned by this app. */
data class ActiveOwnNotification(
    val id: Int,
    val isBubble: Boolean,
    val isOpened: Boolean = false,
)

/** Snapshot used to seed in-memory bubble state after listener reconnection. */
data class ActiveOwnBubbleSnapshot(val id: Int, val isBubble: Boolean, val isOpened: Boolean)

/** Tracked presentation state for an active own bubble notification. */
enum class OwnBubbleState { COLLAPSED, OPENED }

/** Classification of a newly observed bubble-open transition. */
enum class BubbleOpenTrigger { NONE, FROM_SHADE, FROM_STACK }

/** Pure Android-free policy for selecting other active bubbles to cancel. */
object BubbleExclusivityPolicy {
    const val SELF_UPDATE_GRACE_MS = 1_500L

    fun otherBubbleIdsToClose(
        active: Iterable<ActiveOwnNotification>,
        keepNid: Int,
        ignoredIds: Set<Int>,
        onlyOpened: Boolean,
        previouslyOpenedIds: Set<Int> = emptySet(),
    ): List<Int> = active
        .asSequence()
        .filter {
            it.isBubble &&
                it.id != keepNid &&
                it.id !in ignoredIds &&
                (!onlyOpened || it.isOpened || it.id in previouslyOpenedIds)
        }
        .map { it.id }
        .distinct()
        .toList()
}

/**
 * Tracks active bubble states so opening a new bubble cancels existing RedNote bubbles
 * without demoting notifications or removing conversation shortcuts/channels.
 */
class BubbleExclusivityTracker(
    private val selfUpdateGraceMs: Long = BubbleExclusivityPolicy.SELF_UPDATE_GRACE_MS,
) {
    private val states = LinkedHashMap<Int, OwnBubbleState>()
    private val openedNids = LinkedHashSet<Int>()
    private var lastOpenedNid: Int? = null
    private val recentSelfPostMillis = HashMap<Int, Long>()

    @Synchronized
    fun noteConversationPosted(nid: Int, nowMillis: Long) {
        recentSelfPostMillis[nid] = nowMillis
    }

    @Synchronized
    fun openedIdsSnapshot(): Set<Int> = openedNids.toSet()

    @Synchronized
    fun seedFromActive(snapshots: Iterable<ActiveOwnBubbleSnapshot>) {
        states.clear()
        openedNids.clear()
        lastOpenedNid = null
        recentSelfPostMillis.clear()
        for (snapshot in snapshots) {
            if (!snapshot.isBubble) continue
            states[snapshot.id] = if (snapshot.isOpened) OwnBubbleState.OPENED else OwnBubbleState.COLLAPSED
            if (snapshot.isOpened) {
                openedNids.add(snapshot.id)
                lastOpenedNid = snapshot.id
            }
        }
    }

    /**
     * Records an update posted for one of our own conversation notifications.
     * - Returns [BubbleOpenTrigger.FROM_SHADE] when SystemUI promotes/auto-expands a
     *   notification into a bubble from the notification shade or overflow.
     * - Returns [BubbleOpenTrigger.FROM_STACK] when a collapsed floating bubble is opened.
     * - Returns [BubbleOpenTrigger.NONE] when no other bubbles should be closed.
     */
    @Synchronized
    fun onOwnNotificationPosted(
        nid: Int,
        isBubble: Boolean,
        isSuppressed: Boolean,
        isAutoExpand: Boolean,
        nowMillis: Long,
    ): BubbleOpenTrigger {
        if (!isBubble) {
            states.remove(nid)
            openedNids.remove(nid)
            if (lastOpenedNid == nid) lastOpenedNid = null
            recentSelfPostMillis.remove(nid)
            return BubbleOpenTrigger.NONE
        }
        val isOpened = isSuppressed || isAutoExpand
        if (!isOpened) {
            states[nid] = OwnBubbleState.COLLAPSED
            // Keep nid in openedNids if it was already opened earlier: a new incoming
            // message to an already-opened collapsed bubble clears suppression briefly
            // while its TaskView/app task is still alive.
            return BubbleOpenTrigger.NONE
        }
        val previous = states.put(nid, OwnBubbleState.OPENED)
        openedNids.add(nid)
        val recentPost = recentSelfPostMillis[nid]
        val isExpectedResuppress = !isAutoExpand &&
            lastOpenedNid == nid &&
            recentPost != null &&
            nowMillis - recentPost in 0..selfUpdateGraceMs
        if (isExpectedResuppress) {
            return BubbleOpenTrigger.NONE
        }
        if (previous == OwnBubbleState.OPENED && lastOpenedNid == nid && !isAutoExpand) {
            return BubbleOpenTrigger.NONE
        }
        lastOpenedNid = nid
        recentSelfPostMillis.remove(nid)
        return if (isAutoExpand) BubbleOpenTrigger.FROM_SHADE else BubbleOpenTrigger.FROM_STACK
    }

    @Synchronized
    fun onBubbleLaunched(nid: Int) {
        states[nid] = OwnBubbleState.OPENED
        openedNids.add(nid)
        lastOpenedNid = nid
        recentSelfPostMillis.remove(nid)
    }

    @Synchronized
    fun onNotificationRemoved(nid: Int) {
        states.remove(nid)
        openedNids.remove(nid)
        if (lastOpenedNid == nid) lastOpenedNid = null
        recentSelfPostMillis.remove(nid)
    }

    @Synchronized
    fun clear() {
        states.clear()
        openedNids.clear()
        recentSelfPostMillis.clear()
        lastOpenedNid = null
    }
}
