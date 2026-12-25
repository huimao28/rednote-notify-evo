/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Low-level HTTP transport for the Cloudflare GA4 telemetry Worker.
 * Fire-and-forget, short timeouts, no retries, and silent failure isolation.
 */
class TelemetryHttpClient(
    private val endpointUrl: String = TelemetryCore.COLLECT_ENDPOINT,
    private val client: OkHttpClient = defaultClient(),
) {
    /** Sends a whitelisted batch to [endpointUrl]; returns true on HTTP 2xx, never throws. */
    fun sendPayload(payloadJson: String): Boolean = runCatching {
        val request = Request.Builder()
            .url(endpointUrl)
            .header("Content-Type", "application/json; charset=utf-8")
            .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        client.newCall(request).execute().use { resp ->
            resp.isSuccessful
        }
    }.getOrDefault(false)

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
}

/**
 * App-wide anonymous telemetry facade.
 *
 * Privacy contract:
 * - Completely inert when [Prefs.isAnalyticsEnabled] is false (zero network calls, no UUID generated).
 * - Uses only a locally generated random UUID as `client_id` (no Android ID / IMEI / MAC).
 * - Never collects notification titles, message content, contacts, accounts, or `Main_User`.
 */
object AppTelemetry {
    const val APP_ID = "xiaohongshu"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = TelemetryHttpClient()
    private val rateLimiter = TelemetryRateLimiter()
    private val sessionId: String = (System.currentTimeMillis() / 1000L).toString()

    fun trackAppOpen(context: Context) {
        val appContext = context.applicationContext
        if (!Prefs.isAnalyticsEnabled(appContext)) return
        if (!rateLimiter.tryAcquireAppOpen()) return
        dispatch(appContext, TelemetryEvent(name = TelemetryEvents.APP_OPEN))
    }

    /** Throttled heartbeat after a notification is successfully evolved (at most once per 6 hours). */
    fun trackNotificationProcessed(context: Context) {
        val appContext = context.applicationContext
        if (!Prefs.isAnalyticsEnabled(appContext)) return
        val nowMs = System.currentTimeMillis()
        val lastSentAtMs = Prefs.lastTelemetryNotificationSentAtMs(appContext)
        if (!rateLimiter.tryAcquireNotificationProcessed(nowMs, lastSentAtMs)) return
        Prefs.setLastTelemetryNotificationSentAtMs(appContext, nowMs)
        dispatch(appContext, TelemetryEvent(name = TelemetryEvents.NOTIFICATION_PROCESSED))
    }

    fun trackFeatureUsed(context: Context, feature: String) {
        val appContext = context.applicationContext
        if (!Prefs.isAnalyticsEnabled(appContext)) return
        if (!rateLimiter.tryAcquireFeature(feature)) return
        dispatch(
            appContext,
            TelemetryEvent(name = TelemetryEvents.FEATURE_USED, feature = feature),
        )
    }

    fun trackAppUpdate(context: Context, action: String) {
        val appContext = context.applicationContext
        if (!Prefs.isAnalyticsEnabled(appContext)) return
        if (!rateLimiter.tryAcquireUpdate(action)) return
        dispatch(
            appContext,
            TelemetryEvent(name = TelemetryEvents.APP_UPDATE, feature = action),
        )
    }

    private fun dispatch(appContext: Context, event: TelemetryEvent) {
        scope.launch {
            runCatching {
                if (!Prefs.isAnalyticsEnabled(appContext)) return@runCatching
                val clientId = Prefs.getOrCreateTelemetryClientId(appContext)
                val device = readDeviceInfo(appContext)
                val payload = TelemetryCore.buildCollectPayloadJson(
                    clientId = clientId,
                    device = device,
                    sessionId = sessionId,
                    events = listOf(event),
                ) ?: return@runCatching
                httpClient.sendPayload(payload)
            }
        }
    }

    private fun readDeviceInfo(context: Context): TelemetryDeviceInfo {
        val appVersion = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "unknown" }
        val androidVersion = Build.VERSION.RELEASE
            ?.takeIf { it.isNotBlank() }
            ?: Build.VERSION.SDK_INT.toString()
        val deviceBrand = Build.BRAND
            ?.takeIf { it.isNotBlank() }
            ?: Build.MANUFACTURER.orEmpty().ifBlank { "unknown" }
        return TelemetryDeviceInfo(
            appId = APP_ID,
            appVersion = appVersion,
            androidVersion = androidVersion,
            deviceBrand = deviceBrand,
        )
    }
}
