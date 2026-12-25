/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.widget.TextView
import android.widget.Toast

/**
 * Opaque foreground trampoline for 小红书 bubble shortcuts.
 * Launches the learned public SplashActivity route when available, or forwards
 * the live original content PendingIntent with sender BAL opt-in on Android 14+.
 */
class BubbleTrampolineActivity : Activity() {
    companion object {
        const val EXTRA_NID = "nid"
        const val EXTRA_SOURCE_USER_ID = "source_user_id"
        private const val TAG = "RNE.Bubble"
        private const val FORWARD_DELAY_MS = 300L
        private const val FALLBACK_DELAY_MS = 5000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var resumed = false
    private var forwarded = false
    private var forwardScheduled = false
    private val forwardRunnable = Runnable {
        forwardScheduled = false
        if (resumed && !forwarded) {
            forwarded = true
            forward()
        }
    }
    private val fallback = Runnable {
        if (!isFinishing) {
            Log.w(TAG, "Forward timeout; forwarded=$forwarded")
            Toast.makeText(this, "未能打开 小红书 界面", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tv = TextView(this).apply {
            text = "正在打开聊天…"
            textSize = 18f
            gravity = Gravity.CENTER
            setBackgroundColor(Color.WHITE)
            setTextColor(Color.BLACK)
        }
        setContentView(tv)
        val nid = intent.getIntExtra(EXTRA_NID, -1)
        val sourceUserId = intent.getIntExtra(EXTRA_SOURCE_USER_ID, -1)
        if (nid >= 0 && sourceUserId == CurrentUserScope.id()) {
            RedNoteListenerService.onBubbleLaunched(this, keepNid = nid)
        }
        handler.postDelayed(fallback, FALLBACK_DELAY_MS)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        scheduleForward()
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        handler.removeCallbacks(forwardRunnable)
        handler.removeCallbacks(fallback)
        forwardScheduled = false
        finish()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            scheduleForward()
        } else if (forwarded) {
            handler.removeCallbacks(fallback)
            finish()
        }
    }

    private fun scheduleForward() {
        if (!forwarded && !forwardScheduled) {
            forwardScheduled = true
            handler.postDelayed(forwardRunnable, FORWARD_DELAY_MS)
        }
    }

    private fun forward() {
        val nid = intent.getIntExtra(EXTRA_NID, -1)
        val sourceUserId = intent.getIntExtra(EXTRA_SOURCE_USER_ID, -1)
        val currentUserId = CurrentUserScope.id()
        if (sourceUserId != currentUserId) {
            Log.w(TAG, "Rejected bubble route: sourceUserId=$sourceUserId currentUserId=$currentUserId")
            finish()
            return
        }
        val conv = ConversationStore.get(nid, sourceUserId)?.takeIf {
            CurrentUserScope.accepts(it) && intent.getStringExtra("snapshot") == it.routeToken
        }
        val pi = conv?.contentIntent
        if (pi == null) {
            Log.w(TAG, "No live content intent")
            finish()
            return
        }
        val verbatim = if (Prefs.isLauncherControlEnabled(this)) {
            ConversationShortcuts.getLearnedIntent(this, conv)
        } else null
        if (verbatim != null && launchIntent(verbatim)) {
            return
        }
        val learned = conv.learnedRoute
        if (Prefs.isLauncherControlEnabled(this) && learned != null && launchLearnedRoute(learned)) {
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = ActivityOptions.makeBasic().apply {
                    setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                }
                pi.send(this, 0, null, null, null, null, options.toBundle())
            } else {
                pi.send()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Content intent send failed: ${e.javaClass.simpleName}")
            Toast.makeText(this, "未能打开 ${RedNoteSourceApp.DISPLAY_NAME} 界面", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun launchIntent(launch: Intent): Boolean = try {
        startActivity(launch)
        forwarded = true
        true
    } catch (_: RuntimeException) {
        false
    }

    private fun launchLearnedRoute(route: LearnedRedNoteRoute): Boolean {
        val launch = ConversationShortcuts.directIntent(this, route) ?: return false
        return launchIntent(launch)
    }

    override fun onDestroy() {
        handler.removeCallbacks(forwardRunnable)
        handler.removeCallbacks(fallback)
        super.onDestroy()
    }
}
