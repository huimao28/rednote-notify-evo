/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

/** Android-free shortcut routing policy for RedNote bubble direct launch and trampoline fallback. */
object ShortcutTargetCore {
    const val EXTRA_ROUTE_VERSION = "rne_route_v"
    const val ROUTE_VERSION = 1

    private val ROUTE_ID_KEYS = listOf(
        "conversation_id",
        "chat_id",
        "group_id",
        "target_id",
        "user_id",
        "peer_id",
        "session_id",
        "deeplink",
        "url",
        "route",
        "link",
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

    data class OwnShortcut(
        val id: String,
        val componentPackage: String?,
        val componentClass: String?,
        val action: String? = null,
        val dataUri: String? = null,
        val extras: Map<String, Any> = emptyMap(),
    )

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
        val routeKey = matchedId ?: cleanDataUri ?: return null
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
                asIntOrNull(it.extras[EXTRA_ROUTE_VERSION]) == ROUTE_VERSION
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
