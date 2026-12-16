package com.example.notifications

import android.util.Log
import com.example.crypto.E2eeCryptoManager
import com.example.data.CallRepository
import com.example.data.CallType
import com.example.data.ChatRepository
import com.example.data.LocalPreferencesRepository
import com.example.data.MessageType
import com.example.firebase.ensureFirebaseInitialized
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

class MewFirebaseMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (token.isBlank()) return
        val appCtx = applicationContext
        serviceScope.launch {
            runCatching {
                ensureFirebaseInitialized(appCtx)
                LocalPreferencesRepository(appCtx).setFcmToken(token)
                if (Firebase.auth.currentUser != null) {
                    ChatRepository(appCtx).syncFcmToken(token)
                }
            }.onFailure {
                Log.w(TAG, "Failed to sync refreshed FCM token: ${it.message}")
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        if (data.isEmpty()) return

        val appCtx = applicationContext
        // Block briefly while keeping the FCM wakelock active so killed-app call ringing starts reliably
        runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(8_500L) {
                runCatching {
                    ensureFirebaseInitialized(appCtx)
                    val type = data["type"].orEmpty()
                    val roomId = data["roomId"].orEmpty()
                    val callId = data["callId"].orEmpty()
                    val callTypeRaw = data["callType"].orEmpty()
                    val senderName = data["senderName"].orEmpty().ifBlank { "Friend" }

                    val prefsRepo = LocalPreferencesRepository(appCtx)
                    val settings = prefsRepo.getSnapshot()
                    val currentUid = Firebase.auth.currentUser?.uid.orEmpty()
                    if (currentUid.isBlank()) return@runCatching

                    when (type) {
                        "call" -> {
                            // Start full-screen call notification + looping ringtone FIRST before any network call
                            if (!AppVisibilityTracker.isAppForeground && settings.notificationsEnabled) {
                                val parsedCallType = CallType.fromRaw(callTypeRaw)
                                IncomingCallService.startRinging(
                                    context = appCtx,
                                    callId = callId,
                                    roomId = roomId,
                                    callerName = senderName,
                                    callType = parsedCallType
                                )
                            }
                            if (callId.isNotBlank()) {
                                // Tell caller this phone is actively ringing
                                withTimeoutOrNull(4_000L) {
                                    CallRepository(appCtx).markCallRinging(callId)
                                }
                            }
                        }

                        "call_cancel" -> {
                            if (callId.isNotBlank()) {
                                IncomingCallService.stop(appCtx, callId)
                            }
                        }

                        "message" -> {
                            if (!settings.notificationsEnabled || roomId.isBlank()) return@runCatching
                            if (roomId in settings.mutedRoomIds) return@runCatching
                            if (AppVisibilityTracker.isRoomActiveInForeground(roomId)) return@runCatching

                            val chatRepo = ChatRepository(appCtx)
                            val room = chatRepo.fetchRoomOnce(roomId) ?: return@runCatching
                            val members = chatRepo.fetchRoomMembersOnce(roomId)
                            val membersMap = members.associateBy { it.userId }
                            val me = membersMap[currentUid]
                            val roomKey = chatRepo.resolveRoomKey(room, members, currentUid)

                            val rawMessages = chatRepo.fetchRecentMessagesOnce(roomId, currentUid)
                            val unseen = rawMessages.filter { msg ->
                                msg.senderId != currentUid &&
                                    !msg.deleted &&
                                    currentUid !in msg.hiddenFor &&
                                    msg.clientTimeMs > settings.lastNotifiedClientMs
                            }.map { msg ->
                                val decText = E2eeCryptoManager.decryptText(msg.text, roomKey, roomId)
                                val decMedia = when (msg.resolvedType()) {
                                    MessageType.IMAGE, MessageType.AUDIO ->
                                        E2eeCryptoManager.decryptMediaBase64(msg.mediaPayload, roomKey, roomId)
                                    MessageType.TEXT, MessageType.POLL, MessageType.SYSTEM -> ""
                                }
                                msg.copy(text = decText, mediaPayload = decMedia)
                            }

                            if (unseen.isNotEmpty()) {
                                val maxTs = unseen.maxOf { it.clientTimeMs }
                                val partner = members.firstOrNull { it.userId != currentUid }
                                val title = if (room.isGroupRoom()) {
                                    room.groupName.ifBlank { "Group Chat" }
                                } else {
                                    partner?.displayName?.ifBlank { senderName } ?: senderName
                                }
                                val avatar = if (room.isGroupRoom()) room.groupAvatarBase64 else partner?.avatarBase64.orEmpty()
                                NotificationHelper.showIncomingMessagesNotification(
                                    context = appCtx,
                                    roomId = roomId,
                                    myName = me?.displayName ?: "Me",
                                    partnerName = partner?.displayName?.ifBlank { senderName } ?: senderName,
                                    partnerAvatarBase64 = avatar,
                                    messages = unseen,
                                    discreet = settings.discreetNotifications,
                                    isGroup = room.isGroupRoom(),
                                    groupTitle = title,
                                    senderMembers = membersMap
                                )
                                prefsRepo.updateLastNotifiedClientMs(maxTs)
                            }
                        }
                    }
                }.onFailure {
                    Log.w(TAG, "FCM handle error: ${it.message}")
                }
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MewFCMService"
    }
}
