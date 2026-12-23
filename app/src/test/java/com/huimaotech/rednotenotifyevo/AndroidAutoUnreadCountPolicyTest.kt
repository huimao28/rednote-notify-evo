package com.huimaotech.rednotenotifyevo

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidAutoUnreadCountPolicyTest {
    @Test fun usesWeChatCounterWhenAvailable() {
        assertEquals(7, AndroidAutoUnreadCountPolicy.count(lastCounter = 7, messageCount = 20))
    }

    @Test fun fallsBackToVisibleMessageCount() {
        assertEquals(3, AndroidAutoUnreadCountPolicy.count(lastCounter = -1, messageCount = 3))
    }
}
