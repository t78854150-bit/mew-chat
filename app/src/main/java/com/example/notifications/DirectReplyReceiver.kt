package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.example.data.ChatRepository
import com.example.data.LocalPreferencesRepository
import com.example.data.MessageType
import com.example.firebase.ensureFirebaseInitialized
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class DirectReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val replyText = RemoteInput.getResultsFromIntent(intent)
            ?.getCharSequence(NotificationHelper.KEY_TEXT_REPLY)
            ?.toString()
            ?.trim()
            ?: return
        if (replyText.isEmpty()) return

        val roomId = intent.getStringExtra(NotificationHelper.EXTRA_ROOM_ID).orEmpty()
        if (roomId.isBlank()) return

        val appCtx = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                runCatching { ensureFirebaseInitialized(appCtx) }
                val uid = Firebase.auth.currentUser?.uid
                if (!uid.isNullOrBlank()) {
                    val repo = ChatRepository(appCtx)
                    val prefsRepo = LocalPreferencesRepository(appCtx)
                    val room = repo.fetchRoomOnce(roomId)
                    if (room != null && room.memberUids.isNotEmpty()) {
                        val nowMs = System.currentTimeMillis()
                        val me = repo.fetchMemberOnce(roomId, uid)
                        repo.sendMessage(
                            roomId = roomId,
                            memberUids = room.memberUids,
                            type = MessageType.TEXT,
                            text = replyText
                        )
                        val readTs = if (me?.sendReadReceipts != false) nowMs else null
                        repo.updateReceipts(roomId, deliveredMs = nowMs, readMs = readTs)
                        NotificationHelper.markDispatchedUpTo(nowMs)
                        prefsRepo.updateLastNotifiedClientMs(nowMs)
                    }
                }
                NotificationHelper.cancelChatNotification(appCtx)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
