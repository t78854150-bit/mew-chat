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
import com.example.crypto.E2eeCryptoManager
import com.example.data.ChatRepository
import com.example.data.ChatRoom
import com.example.data.LocalPreferencesRepository
import com.example.data.MessageType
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
    private val lastRoomTimestamp = mutableMapOf<String, Long>()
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
                if (uid == null || !settings.notificationsEnabled || !settings.instantNotifications) {
                    flowOf(null)
                } else {
                    chatRepo.observeUserRooms(uid)
                        .catch { emit(emptyList()) }
                        .combine(flowOf(uid)) { rooms, u ->
                            ServiceRoomsSnapshot(u, rooms)
                        }
                }
            }.collect { snapshot ->
                if (snapshot == null) {
                    stopSelf()
                    return@collect
                }
                val uid = snapshot.uid
                val rooms = snapshot.rooms
                val settings = prefsRepo.getSnapshot()

                if (!seededInitial) {
                    seededInitial = true
                    rooms.forEach { r ->
                        if (r.lastMessageTimeMs > 0L) {
                            lastRoomTimestamp[r.id] = r.lastMessageTimeMs
                        }
                    }
                    val maxTs = rooms.maxOfOrNull { it.lastMessageTimeMs } ?: 0L
                    if (settings.lastNotifiedClientMs == 0L && maxTs > 0L) {
                        prefsRepo.updateLastNotifiedClientMs(maxTs)
                        return@collect
                    }
                }

                val updatedRooms = rooms.filter { room ->
                    val prevSeen = lastRoomTimestamp[room.id] ?: 0L
                    room.lastMessageTimeMs > settings.lastNotifiedClientMs &&
                        room.lastMessageTimeMs > prevSeen &&
                        room.lastMessageSenderId.isNotBlank() &&
                        room.lastMessageSenderId != uid
                }

                rooms.forEach { r ->
                    if (r.lastMessageTimeMs > (lastRoomTimestamp[r.id] ?: 0L)) {
                        lastRoomTimestamp[r.id] = r.lastMessageTimeMs
                    }
                }

                updatedRooms.forEach { room ->
                    val partnerUid = room.memberUids.firstOrNull { it != uid } ?: return@forEach
                    val partner = chatRepo.fetchMemberOnce(room.id, partnerUid) ?: return@forEach
                    val me = chatRepo.fetchMemberOnce(room.id, uid)
                    val myIdentity = E2eeCryptoManager.getOrLoadLocalIdentity(applicationContext, uid)
                    val roomKey = if (myIdentity != null && partner.e2eePublicKey.isNotBlank()) {
                        E2eeCryptoManager.deriveRoomSecretKey(uid, myIdentity.privateKey, partner.e2eePublicKey, room.id)
                    } else null

                    val rawMessages = chatRepo.fetchRecentMessagesOnce(room.id, uid)
                    val unseen = rawMessages.filter { msg ->
                        msg.senderId == partnerUid &&
                            !msg.deleted &&
                            uid !in msg.hiddenFor &&
                            msg.clientTimeMs > settings.lastNotifiedClientMs
                    }.map { msg ->
                        val decText = E2eeCryptoManager.decryptText(msg.text, roomKey, room.id)
                        val decMedia = when (msg.resolvedType()) {
                            MessageType.IMAGE, MessageType.AUDIO ->
                                E2eeCryptoManager.decryptMediaBase64(msg.mediaPayload, roomKey, room.id)
                            MessageType.TEXT -> ""
                        }
                        msg.copy(text = decText, mediaPayload = decMedia)
                    }

                    if (unseen.isNotEmpty()) {
                        val maxTs = unseen.maxOf { it.clientTimeMs }
                        if (!AppVisibilityTracker.isRoomActiveInForeground(room.id) && settings.notificationsEnabled) {
                            NotificationHelper.showIncomingMessagesNotification(
                                context = applicationContext,
                                roomId = room.id,
                                myName = me?.displayName ?: "Me",
                                partnerName = partner.displayName.ifBlank { partner.phoneLabel.ifBlank { "Friend" } },
                                partnerAvatarBase64 = partner.avatarBase64,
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
    }

    private data class ServiceRoomsSnapshot(
        val uid: String,
        val rooms: List<ChatRoom>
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
