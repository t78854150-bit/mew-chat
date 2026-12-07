package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.example.data.ChatRepository
import com.example.data.MessageType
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

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (Firebase.auth.currentUser != null) {
                    val repo = ChatRepository(context.applicationContext)
                    val room = repo.fetchRoomOnce(roomId)
                    if (room != null && room.memberUids.isNotEmpty()) {
                        repo.sendMessage(
                            roomId = roomId,
                            memberUids = room.memberUids,
                            type = MessageType.TEXT,
                            text = replyText
                        )
                    }
                }
                NotificationHelper.cancelChatNotification(context.applicationContext)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
