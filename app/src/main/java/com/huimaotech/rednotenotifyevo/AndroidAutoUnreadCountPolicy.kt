package com.huimaotech.rednotenotifyevo

object AndroidAutoUnreadCountPolicy {
    fun count(lastCounter: Int, messageCount: Int): Int =
        (if (lastCounter > 0) lastCounter else messageCount).coerceAtLeast(1)
}
