package com.example.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.ChatRepository
import com.example.data.LocalPreferencesRepository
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

        if (!settings.notificationsEnabled || settings.cachedRoomId.isBlank()) {
            return Result.success()
        }

        val chatRepo = ChatRepository(applicationContext)
        val room = chatRepo.fetchRoomOnce(settings.cachedRoomId) ?: return Result.success()
        if (uid !in room.memberUids) return Result.success()

        val partnerUid = room.memberUids.firstOrNull { it != uid } ?: return Result.success()
        val messages = chatRepo.fetchRecentPartnerMessagesOnce(room.id, uid)
        val unseen = messages.filter { msg ->
            msg.senderId == partnerUid &&
                !msg.deleted &&
                uid !in msg.hiddenFor &&
                msg.clientTimeMs > settings.lastNotifiedClientMs
        }

        if (unseen.isNotEmpty()) {
            val partner = chatRepo.fetchMemberOnce(room.id, partnerUid)
            val me = chatRepo.fetchMemberOnce(room.id, uid)
            NotificationHelper.showIncomingMessagesNotification(
                context = applicationContext,
                roomId = room.id,
                myName = me?.displayName ?: "Me",
                partnerName = partner?.displayName ?: "Friend",
                partnerAvatarBase64 = partner?.avatarBase64.orEmpty(),
                messages = unseen,
                discreet = settings.discreetNotifications
            )
            val maxTs = unseen.maxOf { it.clientTimeMs }
            prefsRepo.updateLastNotifiedClientMs(maxTs)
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
