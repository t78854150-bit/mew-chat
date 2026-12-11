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
        serviceScope.launch {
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
                if (currentUid.isBlank()) return@launch

                when (type) {
                    "call" -> {
                        if (callId.isNotBlank()) {
                            // Immediately tell the caller this phone is actually ringing
                            CallRepository(appCtx).markCallRinging(callId)
                        }
                        if (!AppVisibilityTracker.isAppForeground && settings.notificationsEnabled) {
                            val parsedCallType = CallType.fromRaw(callTypeRaw)
                            NotificationHelper.showIncomingCallNotification(
                                context = appCtx,
                                callId = callId,
                                roomId = roomId,
                                callerName = senderName,
                                callType = parsedCallType
                            )
                        }
                    }

                    "call_cancel" -> {
                        if (callId.isNotBlank()) {
                            NotificationHelper.cancelCallNotification(appCtx, callId)
                        }
                    }

                    "message" -> {
                        if (!settings.notificationsEnabled || roomId.isBlank()) return@launch
                        if (AppVisibilityTracker.isRoomActiveInForeground(roomId)) return@launch

                        val chatRepo = ChatRepository(appCtx)
                        val room = chatRepo.fetchRoomOnce(roomId) ?: return@launch
                        val partnerUid = room.memberUids.firstOrNull { it != currentUid } ?: return@launch
                        val partner = chatRepo.fetchMemberOnce(roomId, partnerUid)
                        val me = chatRepo.fetchMemberOnce(roomId, currentUid)
                        val myIdentity = E2eeCryptoManager.getOrLoadLocalIdentity(appCtx, currentUid)
                        val roomKey = if (myIdentity != null && partner != null && partner.e2eePublicKey.isNotBlank()) {
                            E2eeCryptoManager.deriveRoomSecretKey(
                                myUid = currentUid,
                                myPrivateKey = myIdentity.privateKey,
                                partnerPublicKeyB64 = partner.e2eePublicKey,
                                roomId = roomId
                            )
                        } else null

                        val rawMessages = chatRepo.fetchRecentMessagesOnce(roomId, currentUid)
                        val unseen = rawMessages.filter { msg ->
                            msg.senderId == partnerUid &&
                                !msg.deleted &&
                                currentUid !in msg.hiddenFor &&
                                msg.clientTimeMs > settings.lastNotifiedClientMs
                        }.map { msg ->
                            val decText = E2eeCryptoManager.decryptText(msg.text, roomKey, roomId)
                            val decMedia = when (msg.resolvedType()) {
                                MessageType.IMAGE, MessageType.AUDIO ->
                                    E2eeCryptoManager.decryptMediaBase64(msg.mediaPayload, roomKey, roomId)
                                MessageType.TEXT -> ""
                            }
                            msg.copy(text = decText, mediaPayload = decMedia)
                        }

                        if (unseen.isNotEmpty()) {
                            val maxTs = unseen.maxOf { it.clientTimeMs }
                            NotificationHelper.showIncomingMessagesNotification(
                                context = appCtx,
                                roomId = roomId,
                                myName = me?.displayName ?: "Me",
                                partnerName = partner?.displayName?.ifBlank { senderName } ?: senderName,
                                partnerAvatarBase64 = partner?.avatarBase64.orEmpty(),
                                messages = unseen,
                                discreet = settings.discreetNotifications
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

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MewFCMService"
    }
}
