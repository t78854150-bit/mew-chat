package com.example.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.crypto.E2eeCryptoManager
import com.example.data.ChatRepository
import com.example.data.LocalPreferencesRepository
import com.example.data.MessageType
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.concurrent.TimeUnit

class MessageSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val currentUser = Firebase.auth.currentUser ?: return Result.success()
        val uid = currentUser.uid
        val prefsRepo = LocalPreferencesRepository(applicationContext)
        val settings = prefsRepo.getSnapshot()

        if (!settings.notificationsEnabled) {
            return Result.success()
        }

        val chatRepo = ChatRepository(applicationContext)
        val rooms = chatRepo.fetchUserRoomsOnce(uid)
        var maxDispatchedTs = settings.lastNotifiedClientMs

        for (room in rooms) {
            if (room.id in settings.mutedRoomIds) continue
            if (room.lastMessageTimeMs <= settings.lastNotifiedClientMs) continue
            if (room.lastMessageSenderId == uid) continue
            val members = chatRepo.fetchRoomMembersOnce(room.id)
            val membersMap = members.associateBy { it.userId }
            val partner = members.firstOrNull { it.userId != uid }
            val me = membersMap[uid]
            val roomKey = chatRepo.resolveRoomKey(room, members, uid)

            val messages = chatRepo.fetchRecentMessagesOnce(room.id, uid)
            val unseen = messages.filter { msg ->
                msg.senderId != uid &&
                    !msg.deleted &&
                    uid !in msg.hiddenFor &&
                    msg.clientTimeMs > settings.lastNotifiedClientMs
            }.map { msg ->
                val decText = E2eeCryptoManager.decryptText(msg.text, roomKey, room.id)
                val decMedia = when (msg.resolvedType()) {
                    MessageType.IMAGE, MessageType.AUDIO ->
                        E2eeCryptoManager.decryptMediaBase64(msg.mediaPayload, roomKey, room.id)
                    MessageType.TEXT, MessageType.POLL, MessageType.SYSTEM -> ""
                }
                msg.copy(text = decText, mediaPayload = decMedia)
            }

            if (unseen.isNotEmpty()) {
                NotificationHelper.showIncomingMessagesNotification(
                    context = applicationContext,
                    roomId = room.id,
                    myName = me?.displayName ?: "Me",
                    partnerName = partner?.displayName?.ifBlank { partner.phoneLabel.ifBlank { "Friend" } } ?: "Friend",
                    partnerAvatarBase64 = if (room.isGroupRoom()) room.groupAvatarBase64 else partner?.avatarBase64.orEmpty(),
                    messages = unseen,
                    discreet = settings.discreetNotifications,
                    isGroup = room.isGroupRoom(),
                    groupTitle = room.groupName.ifBlank { "Group Chat" },
                    senderMembers = membersMap
                )
                val roomMax = unseen.maxOf { it.clientTimeMs }
                if (roomMax > maxDispatchedTs) maxDispatchedTs = roomMax
            }
        }

        if (maxDispatchedTs > settings.lastNotifiedClientMs) {
            prefsRepo.updateLastNotifiedClientMs(maxDispatchedTs)
        }

        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "mew_chat_background_sync"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<MessageSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
