/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

/** Pure policy shared by direct-chat preference transitions and unit tests. */
data class DirectChatFlags(
    val bubble: Boolean,
    val autoLearn: Boolean,
    val launcherControl: Boolean,
) {
    val enabled: Boolean get() = bubble && autoLearn && launcherControl

    companion object {
        fun linked(enabled: Boolean) = DirectChatFlags(enabled, enabled, enabled)
    }
}

object DirectChatModePolicy {
    fun migrate(legacy: DirectChatFlags): DirectChatFlags = DirectChatFlags.linked(legacy.enabled)
}

/**
 * Orders a direct-chat mode transition safely for OEM bubble implementations.
 * Enabling writes only the preference (next incoming notification applies it);
 * disabling cancels in-flight learning, writes the preference, cleans routes,
 * and removes active notifications without reposting.
 */
class DirectChatTransition(
    private val writeLinkedFlags: (Boolean) -> Unit,
    private val cancelPendingLearning: () -> Unit,
    private val cleanupLearnedRoutes: () -> Unit,
    private val removeActiveNotifications: () -> Unit,
) {
    fun setEnabled(enabled: Boolean) {
        if (enabled) {
            writeLinkedFlags(true)
            return
        }
        cancelPendingLearning()
        writeLinkedFlags(false)
        cleanupLearnedRoutes()
        removeActiveNotifications()
    }
}
