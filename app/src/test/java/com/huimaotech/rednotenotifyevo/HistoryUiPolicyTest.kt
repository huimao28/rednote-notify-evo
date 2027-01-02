package com.huimaotech.rednotenotifyevo

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryUiPolicyTest {
    @Test fun `recording remains opt in by default`() {
        assertFalse(HistorySettingsSnapshot().enabled)
    }

    @Test fun `today cutoff is local start of day`() {
        val zone = ZoneId.of("America/Chicago")
        val now = ZonedDateTime.of(2026, 11, 9, 15, 30, 0, 0, zone).toInstant().toEpochMilli()
        val expected = ZonedDateTime.of(2026, 11, 9, 0, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(expected, HistoryRangePolicy.cutoff(HistoryRange.TODAY, now, zone))
    }

    @Test fun `range cutoffs use full requested days`() {
        val now = 2_000_000_000_000L
        assertEquals(now - 7L * 86_400_000, HistoryRangePolicy.cutoff(HistoryRange.DAYS_7, now))
        assertEquals(now - 30L * 86_400_000, HistoryRangePolicy.cutoff(HistoryRange.DAYS_30, now))
    }

    @Test fun `retention restores safe default`() {
        assertEquals(Retention.DAYS_7, RetentionSelection.restore("unknown"))
        assertEquals(Retention.FOREVER, RetentionSelection.restore(Retention.FOREVER.name))
    }

    @Test fun `decrypt failure maps to safe key state`() {
        assertEquals(HistoryUiError.KEY_UNAVAILABLE, HistoryUiStatePolicy.mapError(HistoryReadException(IllegalStateException())))
        assertEquals(HistoryUiError.READ_FAILED, HistoryUiStatePolicy.mapError(IllegalStateException()))
    }

    @Test fun `max rows label shows unlimited or custom count`() {
        assertEquals("无限制", MaxRowsSelection.label(null))
        assertEquals("无限制", MaxRowsSelection.label(0))
        assertEquals("最多 10000 条", MaxRowsSelection.label(10_000))
    }

    @Test fun `all and custom date ranges build expected windows and labels`() {
        val zone = java.time.ZoneOffset.ofHours(8)
        val now = ZonedDateTime.of(2026, 12, 22, 21, 0, 0, 0, zone).toInstant().toEpochMilli()
        val allWindow = HistoryRangePolicy.window(HistoryRange.ALL, null, now, zone)
        assertEquals(0L, allWindow.startMillis)
        assertEquals(null, allWindow.endExclusiveMillis)
        assertEquals("全部", HistoryRangePolicy.label(HistoryRange.ALL, null, now, zone))

        val custom = AiCustomDateRange(java.time.LocalDate.of(2026, 12, 18), java.time.LocalDate.of(2026, 12, 20))
        val customWindow = HistoryRangePolicy.window(HistoryRange.CUSTOM, custom, now, zone)
        assertEquals(
            ZonedDateTime.of(2026, 12, 18, 0, 0, 0, 0, zone).toInstant().toEpochMilli(),
            customWindow.startMillis,
        )
        assertEquals(
            ZonedDateTime.of(2026, 12, 21, 0, 0, 0, 0, zone).toInstant().toEpochMilli(),
            customWindow.endExclusiveMillis,
        )
        assertEquals("12/18 - 12/20", HistoryRangePolicy.label(HistoryRange.CUSTOM, custom, now, zone))
    }

    @Test fun `search matches title sender and text with all keywords`() {
        assertTrue(HistorySearchPolicy.matches("家人 晚饭", "家人群", "妈妈", "今晚回家吃晚饭"))
        assertTrue(HistorySearchPolicy.matches("HELLO", "群", "张三", "say hello"))
        assertFalse(HistorySearchPolicy.matches("家人 早餐", "家人群", "妈妈", "今晚回家吃晚饭"))
        assertFalse(HistorySearchPolicy.matches("  ", "家人群", "妈妈", "晚饭"))
    }
}
