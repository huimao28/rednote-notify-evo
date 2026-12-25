/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log

/** Handles reply, mark-read, and swipe-dismiss callbacks for evolved 小红书 notifications. */
class EvolutionActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_REPLY = "com.huimaotech.rednotenotifyevo.ACTION_REPLY"
        const val ACTION_MARK_READ = "com.huimaotech.rednotenotifyevo.ACTION_MARK_READ"
        const val ACTION_DELETE = "com.huimaotech.rednotenotifyevo.ACTION_DELETE"
        const val EXTRA_NID = "nid"
        const val EXTRA_SOURCE_USER_ID = "source_user_id"
        const val EXTRA_REPLY_PI = "reply_pi"
        const val EXTRA_RESULT_KEY = "result_key"
        const val EXTRA_READ_PI = "read_pi"
        private const val TAG = "RNE.Actions"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val nid = intent.getIntExtra(EXTRA_NID, -1)
        val sourceUserId = intent.getIntExtra(EXTRA_SOURCE_USER_ID, -1)
        if (nid < 0 || sourceUserId != CurrentUserScope.id()) return
        val conv = ConversationStore.get(nid, sourceUserId)?.takeIf(CurrentUserScope::accepts) ?: return
        when (intent.action) {
            ACTION_REPLY -> handleReply(context, intent, conv)
            ACTION_MARK_READ -> handleMarkRead(context, intent, conv)
            ACTION_DELETE -> handleDelete(context, conv)
        }
    }

    private fun handleReply(context: Context, intent: Intent, conv: Conversation) {
        @Suppress("DEPRECATION")
        val replyPi = intent.getParcelableExtra<PendingIntent>(EXTRA_REPLY_PI) ?: return
        if (!CurrentUserScope.accepts(conv.sourceUserId, replyPi)) return
        val nid = conv.nid
        val resultKey = intent.getStringExtra(EXTRA_RESULT_KEY) ?: return
        val results = RemoteInput.getResultsFromIntent(intent) ?: return
        val input = results.getCharSequence(resultKey)?.toString() ?: return
        val sendIntent = Intent().addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
        replyPi.creatorPackage?.let { sendIntent.setPackage(it) }
        val forwardResults = Bundle().apply { putCharSequence(resultKey, input) }
        RemoteInput.addResultsToIntent(
            arrayOf(RemoteInput.Builder(resultKey).build()),
            sendIntent,
            forwardResults,
        )
        try {
            replyPi.send(context, 0, sendIntent, { _, _, _, _, _ ->
                val live = ConversationStore.get(nid, conv.sourceUserId)
                    ?.takeIf(CurrentUserScope::accepts)
                if (live === conv) {
                    conv.messages.add(ChatMessage(input, null, System.currentTimeMillis()))
                    RedNoteListenerService.repostConversation(context, conv, silent = true)
                }
            }, null)
        } catch (_: PendingIntent.CanceledException) {
            Log.w(TAG, "Reply PendingIntent cancelled for nid=$nid")
        }
    }

    private fun handleMarkRead(context: Context, intent: Intent, conv: Conversation) {
        val nid = conv.nid
        @Suppress("DEPRECATION")
        val readPi = intent.getParcelableExtra<PendingIntent>(EXTRA_READ_PI)
        if (readPi != null && CurrentUserScope.accepts(conv.sourceUserId, readPi)) {
            val sendIntent = Intent().addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            readPi.creatorPackage?.let { sendIntent.setPackage(it) }
            try {
                readPi.send(context, 0, sendIntent)
            } catch (_: PendingIntent.CanceledException) {
                Log.w(TAG, "Read PendingIntent cancelled for nid=$nid")
            }
        }
        ConversationShortcuts.remove(context, nid, conv.sourceUserId)
        ConversationStore.remove(nid, conv.sourceUserId)
        RedNoteListenerService.cancelEvolved(context, nid, conv.sourceUserId)
    }

    private fun handleDelete(context: Context, conv: Conversation) {
        val nid = conv.nid
        ConversationShortcuts.remove(context, nid, conv.sourceUserId)
        ConversationStore.remove(nid, conv.sourceUserId)
        RedNoteListenerService.refreshSummaries(context, excludeIds = setOf(nid))
    }
}
