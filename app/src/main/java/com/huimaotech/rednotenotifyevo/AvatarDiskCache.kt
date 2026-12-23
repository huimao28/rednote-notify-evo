/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.util.AtomicFile
import android.util.LruCache
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Pure key hashing & expiration policy for the RedNote avatar cache.
 * Contact and group names are hashed with SHA-256 so raw names never appear in cache filenames.
 */
object AvatarCachePolicy {
    const val DEFAULT_TTL_MILLIS = 7L * 24L * 60L * 60L * 1000L
    const val MAX_DISK_FILES = 200
    const val MAX_BITMAP_EDGE_PX = 256

    fun cacheKey(scope: String, identity: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${RedNoteSourceApp.SHORT_CODE}|$scope|${identity.trim()}".toByteArray(StandardCharsets.UTF_8))
        return buildString(32) {
            for (i in 0 until 16) append("%02x".format(digest[i].toInt() and 0xFF))
        }
    }

    fun isExpired(lastModifiedMillis: Long, nowMillis: Long, ttlMillis: Long = DEFAULT_TTL_MILLIS): Boolean =
        ttlMillis > 0 && nowMillis - lastModifiedMillis > ttlMillis
}

data class AvatarCacheStats(val memoryCount: Int, val diskCount: Int, val diskBytes: Long)

/** Two-tier (in-memory LRU + private disk PNG) avatar cache for RedNote notifications. */
object AvatarDiskCache {
    private const val DIR_NAME = "rne_avatars"
    private const val MAX_MEMORY_BYTES = 16 * 1024 * 1024

    private val memory = object : LruCache<String, Bitmap>(
        minOf(MAX_MEMORY_BYTES, (Runtime.getRuntime().maxMemory() / 16L).toInt().coerceAtLeast(2 * 1024 * 1024))
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    private fun dir(context: Context): File = File(context.applicationContext.cacheDir, DIR_NAME).apply {
        if (!isDirectory) mkdirs()
    }

    fun putIcon(context: Context, scope: String, identity: String, icon: Icon) {
        if (!Prefs.isAvatarCacheEnabled(context) || identity.isBlank()) return
        val bitmap = decodeBoundedBitmap(context, icon) ?: return
        putBitmap(context, scope, identity, bitmap)
    }

    fun putBitmap(context: Context, scope: String, identity: String, bitmap: Bitmap) {
        if (!Prefs.isAvatarCacheEnabled(context) || identity.isBlank()) return
        val key = AvatarCachePolicy.cacheKey(scope, identity)
        memory.put(key, bitmap)
        val file = File(dir(context), "$key.png")
        val now = System.currentTimeMillis()
        if (file.isFile && !AvatarCachePolicy.isExpired(file.lastModified(), now)) return
        runCatching {
            val atomic = AtomicFile(file)
            val out = atomic.startWrite()
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    atomic.failWrite(out)
                } else {
                    atomic.finishWrite(out)
                }
            } catch (e: Throwable) {
                atomic.failWrite(out)
                throw e
            }
            pruneOverflow(dir(context))
        }
    }

    fun getIcon(context: Context, scope: String, identity: String): Icon? {
        if (!Prefs.isAvatarCacheEnabled(context) || identity.isBlank()) return null
        val bitmap = getBitmap(context, scope, identity) ?: return null
        return Icon.createWithBitmap(bitmap)
    }

    fun getBitmap(context: Context, scope: String, identity: String): Bitmap? {
        if (identity.isBlank()) return null
        val key = AvatarCachePolicy.cacheKey(scope, identity)
        memory.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        val file = File(dir(context), "$key.png")
        if (!file.isFile) return null
        val now = System.currentTimeMillis()
        if (AvatarCachePolicy.isExpired(file.lastModified(), now)) {
            file.delete()
            return null
        }
        return runCatching {
            BitmapFactory.decodeFile(file.absolutePath)?.also { decoded ->
                memory.put(key, decoded)
            }
        }.getOrElse {
            file.delete()
            null
        }
    }

    fun stats(context: Context): AvatarCacheStats {
        val files = dir(context).listFiles()?.filter { it.isFile && it.name.endsWith(".png") }.orEmpty()
        return AvatarCacheStats(
            memoryCount = memory.size(),
            diskCount = files.size,
            diskBytes = files.sumOf { it.length() },
        )
    }

    fun clear(context: Context) {
        memory.evictAll()
        runCatching {
            dir(context).listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    private fun pruneOverflow(cacheDir: File) {
        val files = cacheDir.listFiles()?.filter { it.isFile && it.name.endsWith(".png") }.orEmpty()
        if (files.size <= AvatarCachePolicy.MAX_DISK_FILES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - AvatarCachePolicy.MAX_DISK_FILES)
            .forEach { it.delete() }
    }

    private fun decodeBoundedBitmap(context: Context, icon: Icon): Bitmap? = runCatching {
        val drawable = icon.loadDrawable(context) ?: return null
        val raw = if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            drawable.bitmap
        } else {
            val width = drawable.intrinsicWidth.coerceIn(1, AvatarCachePolicy.MAX_BITMAP_EDGE_PX)
            val height = drawable.intrinsicHeight.coerceIn(1, AvatarCachePolicy.MAX_BITMAP_EDGE_PX)
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bmp ->
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, width, height)
                drawable.draw(canvas)
            }
        }
        val maxEdge = maxOf(raw.width, raw.height)
        if (maxEdge <= AvatarCachePolicy.MAX_BITMAP_EDGE_PX) {
            raw.copy(Bitmap.Config.ARGB_8888, false) ?: raw
        } else {
            val scale = AvatarCachePolicy.MAX_BITMAP_EDGE_PX.toFloat() / maxEdge.toFloat()
            val targetW = (raw.width * scale).toInt().coerceAtLeast(1)
            val targetH = (raw.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(raw, targetW, targetH, true)
        }
    }.getOrNull()
}
