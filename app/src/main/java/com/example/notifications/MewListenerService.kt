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
import com.example.data.CallRepository
import com.example.data.CallSession
import com.example.data.CallStatus
import com.example.data.ChatRepository
import com.example.data.ChatRoom
import com.example.data.LocalPreferencesRepository
import com.example.data.MessageType
import com.example.data.NetworkMonitor
import com.example.data.authStateFlow
import com.example.firebase.ensureFirebaseInitialized
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.messaging.FirebaseMessaging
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
import kotlinx.coroutines.tasks.await

class MewListenerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var observeJob: Job? = null
    private var observeCallsJob: Job? = null
    private val lastRoomTimestamp = mutableMapOf<String, Long>()
    private val handledIncomingCallIds = mutableSetOf<String>()
    private val activeRingingCallIds = mutableSetOf<String>()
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
        observeCallsJob?.cancel()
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
        val prefsRepo = LocalPreferencesRepository(applicationContext)
        val chatRepo = ChatRepository(applicationContext)
        val callRepo = CallRepository(applicationContext)

        if (observeJob?.isActive != true) {
            observeJob = serviceScope.launch {
                if (NetworkMonitor.isOnlineNow(applicationContext)) {
                    runCatching {
                        val token = FirebaseMessaging.getInstance().token.await()
                        if (!token.isNullOrBlank()) {
                            chatRepo.syncFcmToken(token)
                        }
                    }
                }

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
                        room.id !in settings.mutedRoomIds &&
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
                        val members = chatRepo.fetchRoomMembersOnce(room.id)
                        val membersMap = members.associateBy { it.userId }
                        val me = membersMap[uid]
                        val partner = members.firstOrNull { it.userId != uid }
                        val roomKey = chatRepo.resolveRoomKey(room, members, uid)

                        val rawMessages = chatRepo.fetchRecentMessagesOnce(room.id, uid)
                        val unseen = rawMessages.filter { msg ->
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
                            val maxTs = unseen.maxOf { it.clientTimeMs }
                            if (!AppVisibilityTracker.isRoomActiveInForeground(room.id) && settings.notificationsEnabled) {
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
                            } else {
                                NotificationHelper.markDispatchedUpTo(maxTs)
                            }
                            prefsRepo.updateLastNotifiedClientMs(maxTs)
                        }
                    }
                }
            }
        }

        if (observeCallsJob?.isActive != true) {
            observeCallsJob = serviceScope.launch {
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
                        callRepo.observeUserCalls(uid)
                            .catch { emit(emptyList()) }
                            .combine(flowOf(uid)) { calls, u ->
                                ServiceCallsSnapshot(u, calls)
                            }
                    }
                }.collect { snapshot ->
                    if (snapshot == null) return@collect
                    val uid = snapshot.uid
                    val now = System.currentTimeMillis()
                    val settings = prefsRepo.getSnapshot()

                    val toStop = snapshot.calls.filter { call ->
                        call.id in activeRingingCallIds && call.resolvedStatus() != CallStatus.RINGING
                    }
                    toStop.forEach { finished ->
                        activeRingingCallIds.remove(finished.id)
                        IncomingCallService.stop(applicationContext, finished.id)
                    }

                    val liveIncoming = snapshot.calls.firstOrNull { call ->
                        (call.calleeId == uid || (call.isGroupCall() && call.callerId != uid && uid in call.memberUids)) &&
                            call.resolvedStatus() == CallStatus.RINGING &&
                            (now - call.startedClientMs) < 75_000L &&
                            call.id !in handledIncomingCallIds
                    } ?: return@collect

                    if (liveIncoming.ringedAtMs <= 0L) {
                        launch {
                            callRepo.markCallRinging(liveIncoming.id)
                        }
                    }

                    if (!AppVisibilityTracker.isAppForeground && settings.notificationsEnabled) {
                        handledIncomingCallIds.add(liveIncoming.id)
                        activeRingingCallIds.add(liveIncoming.id)
                        val displayCaller = if (liveIncoming.isGroupCall()) {
                            "${liveIncoming.groupName.ifBlank { "Group" }} (${liveIncoming.callerName})"
                        } else {
                            liveIncoming.callerName
                        }
                        IncomingCallService.startRinging(
                            context = applicationContext,
                            callId = liveIncoming.id,
                            roomId = liveIncoming.roomId,
                            callerName = displayCaller,
                            callType = liveIncoming.resolvedType()
                        )
                    }
                }
            }
        }
    }

    private data class ServiceRoomsSnapshot(
        val uid: String,
        val rooms: List<ChatRoom>
    )

    private data class ServiceCallsSnapshot(
        val uid: String,
        val calls: List<CallSession>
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
