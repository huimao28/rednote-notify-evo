package com.huimaotech.rednotenotifyevo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryCoreTest {

    private val sampleDevice = TelemetryDeviceInfo(
        appId = "xiaohongshu",
        appVersion = "1.2.4",
        androidVersion = "15",
        deviceBrand = "Xiaomi",
    )

    @Test
    fun buildCollectPayloadSerializesWhitelistedFieldsOnly() {
        val json = TelemetryCore.buildCollectPayloadJson(
            clientId = "550e8400-e29b-41d4-a716-446655440000",
            device = sampleDevice,
            sessionId = "1735171860",
            events = listOf(
                TelemetryEvent(name = TelemetryEvents.APP_OPEN),
                TelemetryEvent(name = TelemetryEvents.FEATURE_USED, feature = "history"),
                TelemetryEvent(name = "disallowed_event", feature = "secret"),
            ),
        )
        assertNotNull(json)
        val parsed = AppUpdateCore.parseJsonValue(json!!) as Map<*, *>
        assertEquals("550e8400-e29b-41d4-a716-446655440000", parsed["client_id"])

        val events = parsed["events"] as List<*>
        assertEquals(2, events.size)

        val first = events[0] as Map<*, *>
        assertEquals("app_open", first["name"])
        val firstParams = first["params"] as Map<*, *>
        assertEquals("xiaohongshu", firstParams["app_id"])
        assertEquals("1.2.4", firstParams["app_version"])
        assertEquals("15", firstParams["android_version"])
        assertEquals("xiaomi", firstParams["device_brand"])
        assertEquals("1735171860", firstParams["session_id"])
        assertEquals(100L, (firstParams["engagement_time_msec"] as Number).toLong())
        assertFalse(firstParams.containsKey("feature"))
        assertTrue(firstParams.keys.all { it in TelemetryParams.ALLOWED })

        val second = events[1] as Map<*, *>
        assertEquals("feature_used", second["name"])
        val secondParams = second["params"] as Map<*, *>
        assertEquals("history", secondParams["feature"])
        assertTrue(secondParams.keys.all { it in TelemetryParams.ALLOWED })
    }

    @Test
    fun buildCollectPayloadTruncatesLongStringsAndRejectsInvalidInput() {
        val longFeature = "x".repeat(150)
        val json = TelemetryCore.buildCollectPayloadJson(
            clientId = "uuid-1",
            device = sampleDevice,
            sessionId = "123",
            events = listOf(TelemetryEvent(name = TelemetryEvents.FEATURE_USED, feature = longFeature)),
        )!!
        val parsed = AppUpdateCore.parseJsonValue(json) as Map<*, *>
        val params = ((parsed["events"] as List<*>)[0] as Map<*, *>)["params"] as Map<*, *>
        assertEquals(TelemetryCore.MAX_STRING_LEN, (params["feature"] as String).length)

        assertNull(
            TelemetryCore.buildCollectPayloadJson(
                clientId = "   ",
                device = sampleDevice,
                sessionId = "123",
                events = listOf(TelemetryEvent(name = TelemetryEvents.APP_OPEN)),
            )
        )
        assertNull(
            TelemetryCore.buildCollectPayloadJson(
                clientId = "uuid-1",
                device = sampleDevice,
                sessionId = "123",
                events = listOf(TelemetryEvent(name = "unknown_event")),
            )
        )
    }

    @Test
    fun rateLimiterEnforcesColdStartNotificationWindowAndFeatureDedup() {
        val limiter = TelemetryRateLimiter(notificationIntervalMs = 60_000L)

        assertTrue(limiter.tryAcquireAppOpen())
        assertFalse(limiter.tryAcquireAppOpen())

        // Notification throttle checks both persisted and in-memory timestamps
        assertFalse(limiter.tryAcquireNotificationProcessed(nowMs = 100_000L, persistedLastSentAtMs = 80_000L))
        assertTrue(limiter.tryAcquireNotificationProcessed(nowMs = 150_000L, persistedLastSentAtMs = 80_000L))
        assertFalse(limiter.tryAcquireNotificationProcessed(nowMs = 180_000L, persistedLastSentAtMs = 80_000L))
        assertTrue(limiter.tryAcquireNotificationProcessed(nowMs = 220_000L, persistedLastSentAtMs = 150_000L))

        assertTrue(limiter.tryAcquireFeature("history"))
        assertFalse(limiter.tryAcquireFeature("history"))
        assertTrue(limiter.tryAcquireFeature("diagnostics"))

        assertTrue(limiter.tryAcquireUpdate("update_available"))
        assertFalse(limiter.tryAcquireUpdate("update_available"))
        assertTrue(limiter.tryAcquireUpdate("update_download"))
    }
}
