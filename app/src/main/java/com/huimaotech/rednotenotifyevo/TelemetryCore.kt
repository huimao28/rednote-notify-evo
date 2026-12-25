/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure JVM-testable telemetry schema, whitelist enforcement, JSON serialization,
 * and throttling/deduplication rules for the Notify Evolution GA4 Worker.
 *
 * Shared across WeChat / QQ / Xiaohongshu / Douyin editions by switching [TelemetryContext.appId].
 */
object TelemetryEvents {
    const val APP_OPEN = "app_open"
    const val NOTIFICATION_PROCESSED = "notification_processed"
    const val FEATURE_USED = "feature_used"
    const val APP_UPDATE = "app_update"

    val ALLOWED: Set<String> = setOf(
        APP_OPEN,
        NOTIFICATION_PROCESSED,
        FEATURE_USED,
        APP_UPDATE,
    )
}

object TelemetryParams {
    const val APP_ID = "app_id"
    const val APP_VERSION = "app_version"
    const val ANDROID_VERSION = "android_version"
    const val DEVICE_BRAND = "device_brand"
    const val FEATURE = "feature"
    const val ENGAGEMENT_TIME_MSEC = "engagement_time_msec"
    const val SESSION_ID = "session_id"

    val ALLOWED: Set<String> = setOf(
        APP_ID,
        APP_VERSION,
        ANDROID_VERSION,
        DEVICE_BRAND,
        FEATURE,
        ENGAGEMENT_TIME_MSEC,
        SESSION_ID,
    )
}

data class TelemetryDeviceInfo(
    val appId: String,
    val appVersion: String,
    val androidVersion: String,
    val deviceBrand: String,
)

data class TelemetryEvent(
    val name: String,
    val feature: String? = null,
    val engagementTimeMsec: Long = DEFAULT_ENGAGEMENT_TIME_MSEC,
) {
    companion object {
        const val DEFAULT_ENGAGEMENT_TIME_MSEC = 100L
    }
}

object TelemetryCore {
    const val COLLECT_ENDPOINT = "https://telemetry.huimaotech.com/collect"
    const val MAX_STRING_LEN = 100
    const val DEFAULT_NOTIFICATION_THROTTLE_MS = 6L * 60L * 60L * 1000L // 6 hours

    /**
     * Builds the strict whitelisted JSON body accepted by the Cloudflare telemetry Worker.
     * Returns null when [clientId] is blank or no valid whitelisted events remain.
     */
    fun buildCollectPayloadJson(
        clientId: String,
        device: TelemetryDeviceInfo,
        sessionId: String,
        events: List<TelemetryEvent>,
    ): String? {
        val cleanClientId = sanitizeString(clientId) ?: return null
        val validEvents = events.filter { it.name in TelemetryEvents.ALLOWED }
        if (validEvents.isEmpty()) return null

        val cleanAppId = sanitizeString(device.appId) ?: "unknown"
        val cleanVersion = sanitizeString(device.appVersion) ?: "unknown"
        val cleanAndroid = sanitizeString(device.androidVersion) ?: "unknown"
        val cleanBrand = sanitizeString(device.deviceBrand.lowercase()) ?: "unknown"
        val cleanSession = sanitizeString(sessionId)

        val sb = StringBuilder(256)
        sb.append("{\"client_id\":\"").append(escapeJson(cleanClientId)).append("\",\"events\":[")
        validEvents.forEachIndexed { idx, event ->
            if (idx > 0) sb.append(',')
            sb.append("{\"name\":\"").append(escapeJson(event.name)).append("\",\"params\":{")
            val entries = ArrayList<Pair<String, Any>>(7)
            entries += TelemetryParams.APP_ID to cleanAppId
            entries += TelemetryParams.APP_VERSION to cleanVersion
            entries += TelemetryParams.ANDROID_VERSION to cleanAndroid
            entries += TelemetryParams.DEVICE_BRAND to cleanBrand
            val cleanFeature = event.feature?.let(::sanitizeString)
            if (cleanFeature != null) {
                entries += TelemetryParams.FEATURE to cleanFeature
            }
            entries += TelemetryParams.ENGAGEMENT_TIME_MSEC to event.engagementTimeMsec.coerceAtLeast(1L)
            if (cleanSession != null) {
                entries += TelemetryParams.SESSION_ID to cleanSession
            }
            entries.forEachIndexed { pIdx, (key, value) ->
                if (key !in TelemetryParams.ALLOWED) return@forEachIndexed
                if (pIdx > 0) sb.append(',')
                sb.append('"').append(escapeJson(key)).append("\":")
                when (value) {
                    is Number -> sb.append(value)
                    else -> sb.append('"').append(escapeJson(value.toString())).append('"')
                }
            }
            sb.append("}}")
        }
        sb.append("]}")
        return sb.toString()
    }

    internal fun sanitizeString(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return if (trimmed.length <= MAX_STRING_LEN) trimmed else trimmed.substring(0, MAX_STRING_LEN)
    }

    internal fun escapeJson(value: String): String {
        val out = StringBuilder(value.length)
        for (ch in value) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch.code < 0x20) {
                    out.append("\\u%04x".format(ch.code))
                } else {
                    out.append(ch)
                }
            }
        }
        return out.toString()
    }
}

/**
 * Process-level deduplication and time-window throttling so telemetry stays lightweight
 * and never spams the Worker or GA4 on bursts of incoming notifications.
 */
class TelemetryRateLimiter(
    private val notificationIntervalMs: Long = TelemetryCore.DEFAULT_NOTIFICATION_THROTTLE_MS,
) {
    private val appOpenSent = AtomicBoolean(false)
    private val lastNotificationSentAtMs = AtomicLong(0L)
    private val sentFeatures = ConcurrentHashMap.newKeySet<String>()
    private val sentUpdateTags = ConcurrentHashMap.newKeySet<String>()

    fun tryAcquireAppOpen(): Boolean = !appOpenSent.getAndSet(true)

    fun tryAcquireNotificationProcessed(
        nowMs: Long,
        persistedLastSentAtMs: Long,
    ): Boolean {
        while (true) {
            val inMemoryLast = lastNotificationSentAtMs.get()
            val effectiveLast = maxOf(inMemoryLast, persistedLastSentAtMs)
            if (effectiveLast > 0L && nowMs - effectiveLast < notificationIntervalMs) {
                return false
            }
            if (lastNotificationSentAtMs.compareAndSet(inMemoryLast, nowMs)) {
                return true
            }
        }
    }

    fun tryAcquireFeature(feature: String): Boolean {
        val clean = TelemetryCore.sanitizeString(feature) ?: return false
        return sentFeatures.add(clean)
    }

    fun tryAcquireUpdate(tag: String): Boolean {
        val clean = TelemetryCore.sanitizeString(tag) ?: return false
        return sentUpdateTags.add(clean)
    }
}
