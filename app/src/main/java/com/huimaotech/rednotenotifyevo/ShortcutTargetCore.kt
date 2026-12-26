/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

/** Android-free shortcut routing policy for RedNote bubble direct launch and trampoline fallback. */
object ShortcutTargetCore {
    const val EXTRA_ROUTE_VERSION = "rne_route_v"
    const val ROUTE_VERSION = 2

    private val ROUTE_ID_KEYS = listOf(
        "conversation_id",
        "cid",
        "chat_id",
        "group_id",
        "target_id",
        "user_id",
        "peer_id",
        "session_id",
        "open_url",
        "deeplink",
        "url",
        "route",
        "link",
    )

    private val URI_CONVERSATION_QUERY_KEYS = listOf(
        "conversation_id",
        "cid",
        "chat_id",
        "group_id",
        "session_id",
        "peer_id",
        "to_user_id",
        "target_id",
        "uid",
        "user_id",
    )

    private val TRANSIENT_URI_QUERY_KEYS = setOf(
        "msg_id",
        "message_id",
        "rid",
        "rid64",
        "push_id",
        "gd_label",
        "timestamp",
        "ts",
    )

    private const val MAX_EXTRAS_COUNT = 64
    private const val MAX_STRING_EXTRA_LENGTH = 2048

    enum class Kind { DIRECT, TRAMPOLINE }

    data class LauncherAccess(
        val exported: Boolean,
        val activityEnabled: Boolean,
        val applicationEnabled: Boolean,
        val permission: String?,
    ) {
        val usable: Boolean
            get() = exported && activityEnabled && applicationEnabled && permission.isNullOrEmpty()
    }

    data class ResolvedActivityCandidate(
        val packageName: String,
        val className: String,
        val access: LauncherAccess,
    )

    data class OwnShortcut(
        val id: String,
        val componentPackage: String?,
        val componentClass: String?,
        val action: String? = null,
        val dataUri: String? = null,
        val extras: Map<String, Any> = emptyMap(),
    )

    fun routeVersionOf(extras: Map<String, Any?>): Int? = asIntOrNull(extras[EXTRA_ROUTE_VERSION])

    fun selectResolvedActivity(
        candidates: Iterable<ResolvedActivityCandidate>,
        expectedPackage: String,
        launcherClassName: String?,
    ): ResolvedActivityCandidate? {
        val usable = candidates.filter { it.packageName == expectedPackage && it.access.usable }
        if (usable.isEmpty()) return null
        if (!launcherClassName.isNullOrBlank()) {
            usable.firstOrNull { it.className != launcherClassName }?.let { return it }
        }
        return usable.first()
    }

    fun kind(learnedRoute: LearnedRedNoteRoute?, directChatEnabled: Boolean, launcherUsable: Boolean): Kind =
        if (learnedRoute != null &&
            (learnedRoute.routeKey.isNotEmpty() || !learnedRoute.dataUri.isNullOrEmpty()) &&
            directChatEnabled &&
            launcherUsable
        ) {
            Kind.DIRECT
        } else {
            Kind.TRAMPOLINE
        }

    fun filterPersistableExtras(rawExtras: Map<String, Any?>): Map<String, Any> {
        if (rawExtras.isEmpty()) return emptyMap()
        val result = linkedMapOf<String, Any>()
        for ((key, value) in rawExtras) {
            if (result.size >= MAX_EXTRAS_COUNT) break
            if (key.isBlank() || key.length > 256 || value == null) continue
            when (value) {
                is String -> if (value.length <= MAX_STRING_EXTRA_LENGTH) result[key] = value
                is Int, is Long, is Boolean, is Double, is Float -> result[key] = value
                is Short -> result[key] = value.toInt()
                is Byte -> result[key] = value.toInt()
            }
        }
        return result
    }

    fun canonicalUriRouteKey(dataUri: String): String {
        val trimmed = dataUri.trim()
        val queryStart = trimmed.indexOf('?')
        if (queryStart < 0 || queryStart >= trimmed.lastIndex) return trimmed
        val base = trimmed.substring(0, queryStart)
        val rawQuery = trimmed.substring(queryStart + 1).substringBefore('#')
        val pairs = rawQuery.split('&').mapNotNull { part ->
            if (part.isBlank()) return@mapNotNull null
            val eq = part.indexOf('=')
            if (eq <= 0) return@mapNotNull null
            val key = part.substring(0, eq).trim()
            val value = part.substring(eq + 1).trim()
            if (key.isEmpty() || value.isEmpty()) null else key to value
        }
        if (pairs.isEmpty()) return trimmed
        val byLowerKey = pairs.associate { (k, v) -> k.lowercase() to (k to v) }
        for (preferred in URI_CONVERSATION_QUERY_KEYS) {
            val matched = byLowerKey[preferred]
            if (matched != null) {
                return "$base?${matched.first}=${matched.second}"
            }
        }
        val stablePairs = pairs.filterNot { (k, _) -> k.lowercase() in TRANSIENT_URI_QUERY_KEYS }
        return if (stablePairs.isNotEmpty()) {
            "$base?${stablePairs.joinToString("&") { (k, v) -> "$k=$v" }}"
        } else {
            trimmed
        }
    }

    fun extractRoute(
        rawExtras: Map<String, Any?>,
        targetClass: String? = null,
        action: String? = null,
        dataUri: String? = null,
    ): LearnedRedNoteRoute? {
        val safeExtras = filterPersistableExtras(rawExtras)
        val cleanDataUri = dataUri?.trim()?.takeIf { it.isNotEmpty() }
        val matchedId = ROUTE_ID_KEYS.firstNotNullOfOrNull { key ->
            asTrimmedString(safeExtras[key]).takeIf { it.isNotEmpty() }?.let { "$key=$it" }
        }
        val routeKey = matchedId ?: cleanDataUri?.let(::canonicalUriRouteKey) ?: return null
        return LearnedRedNoteRoute(
            routeKey = routeKey,
            targetClass = targetClass?.trim()?.takeIf { it.isNotEmpty() },
            action = action?.trim()?.takeIf { it.isNotEmpty() },
            dataUri = cleanDataUri,
            extras = safeExtras,
        )
    }

    fun restorableRoute(
        stableId: String,
        candidates: Iterable<OwnShortcut>,
    ): LearnedRedNoteRoute? = candidates
        .firstOrNull {
            it.id == stableId &&
                it.componentPackage == RedNoteSourceApp.PACKAGE_NAME &&
                !it.componentClass.isNullOrEmpty() &&
                routeVersionOf(it.extras) == ROUTE_VERSION
        }?.let { shortcut ->
            extractRoute(
                rawExtras = shortcut.extras.filterKeys { it != EXTRA_ROUTE_VERSION },
                targetClass = shortcut.componentClass,
                action = shortcut.action,
                dataUri = shortcut.dataUri,
            )
        }

    private fun asTrimmedString(value: Any?): String = when (value) {
        is String -> value.trim()
        is Long -> value.toString()
        is Int -> value.toString()
        else -> ""
    }

    private fun asIntOrNull(value: Any?): Int? = when (value) {
        is Int -> value
        is Long -> value.toInt()
        is String -> value.toIntOrNull()
        else -> null
    }

    fun labelsMatch(
        existingShortLabel: String?,
        existingLongLabel: String?,
        expectedTitle: String,
    ): Boolean = existingShortLabel == expectedTitle && existingLongLabel == expectedTitle
}
