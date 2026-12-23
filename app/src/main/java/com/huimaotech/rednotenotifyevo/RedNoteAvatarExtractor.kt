/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import android.app.Notification
import android.app.Person
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews

/**
 * Multi-source avatar extractor for RedNote (com.xingin.xhs) notifications.
 *
 * Checks standard Notification.getLargeIcon(), legacy/compat Bitmap extras,
 * MessagingStyle / People Person icons, and falls back to inspecting custom
 * RemoteViews (contentView / bigContentView) ImageViews when RedNote renders
 * avatars in a custom notification layout.
 */
object RedNoteAvatarExtractor {
    data class Result(val icon: Icon?, val source: String)

    fun extract(context: Context, notification: Notification): Result {
        // 1. Standard largeIcon
        notification.getLargeIcon()?.let { return Result(it, "largeIcon") }

        val extras = notification.extras
        if (extras != null) {
            // 2. EXTRA_LARGE_ICON (may hold Bitmap or Icon)
            extractIconOrBitmap(extras, Notification.EXTRA_LARGE_ICON)?.let {
                return Result(it, "extraLargeIcon")
            }

            // 3. EXTRA_LARGE_ICON_BIG (may hold Bitmap or Icon)
            extractIconOrBitmap(extras, Notification.EXTRA_LARGE_ICON_BIG)?.let {
                return Result(it, "extraLargeIconBig")
            }

            // 4. MessagingStyle Person icon (API 28+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                extractMessagingPersonIcon(extras)?.let {
                    return Result(it, "messagingPerson")
                }
                extractPeopleListIcon(extras)?.let {
                    return Result(it, "peopleList")
                }
            }
        }

        // 5. Custom RemoteViews (contentView / bigContentView) ImageView bitmap fallback
        @Suppress("DEPRECATION")
        val views = listOfNotNull(notification.contentView, notification.bigContentView)
        for (rv in views) {
            extractFromRemoteViews(context, rv)?.let {
                return Result(it, "remoteViews")
            }
        }

        return Result(null, "none")
    }

    @Suppress("DEPRECATION")
    private fun extractIconOrBitmap(extras: Bundle, key: String): Icon? = runCatching {
        when (val value = extras.get(key)) {
            is Icon -> value
            is Bitmap -> if (!value.isRecycled) Icon.createWithBitmap(value) else null
            else -> null
        }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun extractMessagingPersonIcon(extras: Bundle): Icon? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            val rawMessages = extras.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return null
            for (i in rawMessages.indices.reversed()) {
                val bundle = rawMessages[i] as? Bundle ?: continue
                val person = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    bundle.getParcelable("sender_person", Person::class.java)
                } else {
                    bundle.getParcelable("sender_person")
                }
                person?.icon?.let { return it }
            }
            null
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun extractPeopleListIcon(extras: Bundle): Icon? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            val people = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelableArrayList(Notification.EXTRA_PEOPLE_LIST, Person::class.java)
            } else {
                extras.getParcelableArrayList(Notification.EXTRA_PEOPLE_LIST)
            }
            people?.firstNotNullOfOrNull { it.icon }
        }.getOrNull()
    }

    private fun extractFromRemoteViews(context: Context, remoteViews: RemoteViews): Icon? = runCatching {
        val parent = FrameLayout(context)
        val inflated = remoteViews.apply(context, parent) ?: return null
        val bitmaps = mutableListOf<Bitmap>()
        collectImageBitmaps(inflated, bitmaps)
        val best = bitmaps
            .filter { !it.isRecycled && it.width in 32..512 && it.height in 32..512 }
            .filter { bmp ->
                val ratio = bmp.width.toFloat() / bmp.height.toFloat()
                ratio in 0.75f..1.35f
            }
            .maxByOrNull { it.width * it.height }
            ?: return null
        Icon.createWithBitmap(best.copy(Bitmap.Config.ARGB_8888, false) ?: best)
    }.getOrNull()

    private fun collectImageBitmaps(view: View, out: MutableList<Bitmap>) {
        if (view is ImageView) {
            val drawable = view.drawable
            if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
                out.add(drawable.bitmap)
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectImageBitmaps(view.getChildAt(i), out)
            }
        }
    }
}
