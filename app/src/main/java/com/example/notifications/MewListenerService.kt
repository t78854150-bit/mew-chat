package com.example.notifications

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.ChatMessage
import com.example.data.ChatRepository
import com.example.data.ChatRoom
import com.example.data.LocalPreferencesRepository
import com.example.data.RoomMember
import com.example.data.authStateFlow
import com.example.firebase.ensureFirebaseInitialized
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

class MewListenerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var observeJob: Job? = null
    private val seenMessageIds = mutableSetOf<String>()
    private var seededInitial = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        promoteToForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        promoteToForeground()
        runCatching { ensureFirebaseInitialized(applicationContext) }
        ensureObserving()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val immediateSync = OneTimeWorkRequestBuilder<MessageSyncWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(applicationContext).enqueueUniqueWork(
                "mew_chat_immediate_sync",
                ExistingWorkPolicy.REPLACE,
                immediateSync
            )
            MessageSyncWorker.schedule(applicationContext)
        }
    }

    override fun onDestroy() {
        observeJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun promoteToForeground() {
        runCatching {
            val notification = NotificationHelper.buildListenerNotification(applicationContext)
            val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            ServiceCompat.startForeground(
                this,
                NotificationHelper.LISTENER_NOTIFICATION_ID,
                notification,
                serviceType
            )
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun ensureObserving() {
        if (observeJob?.isActive == true) return
        val prefsRepo = LocalPreferencesRepository(applicationContext)
        val chatRepo = ChatRepository(applicationContext)

        observeJob = serviceScope.launch {
            combine(
                prefsRepo.settingsFlow,
                Firebase.auth.authStateFlow()
            ) { settings, user ->
                settings to user
            }.flatMapLatest { (settings, user) ->
                val uid = user?.uid
                if (uid == null ||
                    !settings.notificationsEnabled ||
                    !settings.instantNotifications ||
                    settings.cachedRoomId.isBlank()
                ) {
                    flowOf(null)
                } else {
                    val roomId = settings.cachedRoomId
                    combine(
                        chatRepo.observeRoom(roomId, uid).catch { emit(null) },
                        chatRepo.observeMessages(roomId, uid).catch { emit(emptyList()) },
                        chatRepo.observeMember(roomId, uid, uid).catch { emit(null) }
                    ) { room, messages, me ->
                        ServiceSnapshot(
                            uid = uid,
                            roomId = roomId,
                            room = room,
                            messages = messages,
                            me = me
                        )
                    }
                }
            }.collect { snapshot ->
                if (snapshot == null) {
                    stopSelf()
                    return@collect
                }
                val room = snapshot.room ?: return@collect
                if (snapshot.uid !in room.memberUids) return@collect
                val partnerUid = room.memberUids.firstOrNull { it != snapshot.uid } ?: return@collect

                val messages = snapshot.messages
                val latestAnyTs = messages.maxOfOrNull { it.clientTimeMs } ?: 0L
                val settings = prefsRepo.getSnapshot()

                if (!seededInitial) {
                    seededInitial = true
                    seenMessageIds.addAll(messages.map { it.id })
                    if (settings.lastNotifiedClientMs == 0L && latestAnyTs > 0L) {
                        prefsRepo.updateLastNotifiedClientMs(latestAnyTs)
                        return@collect
                    }
                }

                val unseen = messages.filter { msg ->
                    msg.senderId == partnerUid &&
                        !msg.deleted &&
                        snapshot.uid !in msg.hiddenFor &&
                        msg.clientTimeMs > settings.lastNotifiedClientMs &&
                        (msg.id !in seenMessageIds || settings.lastNotifiedClientMs > 0L)
                }
                seenMessageIds.addAll(messages.map { it.id })

                if (unseen.isNotEmpty()) {
                    val maxTs = unseen.maxOf { it.clientTimeMs }
                    if (!AppVisibilityTracker.isChatActiveInForeground() && settings.notificationsEnabled) {
                        val partner = chatRepo.fetchMemberOnce(snapshot.roomId, partnerUid)
                        NotificationHelper.showIncomingMessagesNotification(
                            context = applicationContext,
                            roomId = snapshot.roomId,
                            myName = snapshot.me?.displayName ?: "Me",
                            partnerName = partner?.displayName ?: "Friend",
                            partnerAvatarBase64 = partner?.avatarBase64.orEmpty(),
                            messages = unseen,
                            discreet = settings.discreetNotifications
                        )
                    } else {
                        NotificationHelper.markDispatchedUpTo(maxTs)
                    }
                    prefsRepo.updateLastNotifiedClientMs(maxTs)
                }
            }
        }
    }

    private data class ServiceSnapshot(
        val uid: String,
        val roomId: String,
        val room: ChatRoom?,
        val messages: List<ChatMessage>,
        val me: RoomMember?
    )

    companion object {
        fun syncState(context: Context, shouldRun: Boolean) {
            val appCtx = context.applicationContext
            runCatching {
                val intent = Intent(appCtx, MewListenerService::class.java)
                if (shouldRun) {
                    ContextCompat.startForegroundService(appCtx, intent)
                } else {
                    appCtx.stopService(intent)
                }
            }
        }
    }
}
