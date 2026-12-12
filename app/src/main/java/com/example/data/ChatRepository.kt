package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.example.crypto.E2eeCryptoManager
import com.example.notifications.PushTriggerClient
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import javax.crypto.SecretKey

class ChatRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val appContext: Context? = null
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        Firebase.auth,
        context.applicationContext
    )

    private val prefsRepo: LocalPreferencesRepository? by lazy {
        appContext?.let { LocalPreferencesRepository(it) }
    }

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing Firestore.")

    private inline fun <T> unwrapFirestoreFlow(
        path: String,
        uid: String,
        crossinline upstream: () -> Flow<T>
    ): Flow<T> = flow {
        emitAll(
            upstream().catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                throw error
            }
        )
    }

    fun observeUserAccount(uid: String): Flow<UserAccount?> =
        unwrapFirestoreFlow("users/$uid", uid) {
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
        }

    fun observeUserRooms(uid: String): Flow<List<ChatRoom>> =
        unwrapFirestoreFlow("rooms", uid) {
            db.collection("rooms")
                .whereArrayContains("memberUids", uid)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(ChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.copy(isPendingSync = doc.metadata.hasPendingWrites())
                    }.sortedByDescending { room ->
                        maxOf(
                            room.lastMessageTimeMs,
                            room.updatedAt?.seconds?.times(1000L) ?: 0L,
                            room.createdAt?.seconds?.times(1000L) ?: 0L
                        )
                    }
                }
        }

    fun observeRoom(roomId: String, currentUid: String): Flow<ChatRoom?> =
        unwrapFirestoreFlow("rooms/$roomId", currentUid) {
            db.collection("rooms").document(roomId)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(ChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
        }

    fun observeMember(roomId: String, memberUid: String, currentUid: String): Flow<RoomMember?> =
        unwrapFirestoreFlow("rooms/$roomId/members/$memberUid", currentUid) {
            db.collection("rooms").document(roomId)
                .collection("members").document(memberUid)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(RoomMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
        }

    fun observeMessages(roomId: String, currentUid: String): Flow<List<ChatMessage>> =
        unwrapFirestoreFlow("rooms/$roomId/messages", currentUid) {
            db.collection("rooms").document(roomId)
                .collection("messages")
                .whereArrayContains("memberUids", currentUid)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.copy(isPendingSync = doc.metadata.hasPendingWrites())
                    }.sortedWith(
                        compareBy<ChatMessage>(
                            { it.clientTimeMs },
                            { it.createdAt?.seconds ?: Long.MAX_VALUE },
                            { it.id }
                        )
                    )
                }
        }

    suspend fun syncFcmToken(token: String) {
        val clean = token.trim().take(512)
        if (clean.isBlank()) return
        val uid = auth.currentUser?.uid ?: return
        runCatching { prefsRepo?.setFcmToken(clean) }
        val ctx = appContext
        if (ctx != null && !NetworkMonitor.isOnlineNow(ctx)) return
        runCatching {
            withTimeoutOrNull(4_000L) {
                db.collection("users").document(uid)
                    .update(
                        mapOf(
                            "fcmToken" to clean,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }
        }
    }

    suspend fun clearFcmToken() {
        val uid = auth.currentUser?.uid
        runCatching { prefsRepo?.setFcmToken("") }
        if (uid.isNullOrBlank()) return
        runCatching {
            withTimeoutOrNull(2_000L) {
                db.collection("users").document(uid)
                    .update(
                        mapOf(
                            "fcmToken" to "",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }
        }
    }

    suspend fun ensureUserSessionAndKeys(
        context: Context,
        displayName: String,
        phoneLabel: String,
        rawPassword: String?,
        preferCachedFast: Boolean = false
    ): Result<UserAccount> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val localPrefs = LocalPreferencesRepository(context)
            val isOnline = NetworkMonitor.isOnlineNow(context)
            val localCachedAcc = runCatching { localPrefs.getCachedUserAccount(uid) }.getOrNull()
            var identity = E2eeCryptoManager.getOrLoadLocalIdentity(context, uid)

            if ((!isOnline || preferCachedFast) && localCachedAcc != null && identity != null) {
                return Result.success(localCachedAcc)
            }

            if (isOnline) {
                runCatching { withTimeoutOrNull(4_500L) { auth.currentUser?.getIdToken(true)?.await() } }
            }

            val userRef = db.collection("users").document(uid)
            path = userRef.path
            val existingSnap = if (isOnline) {
                runCatching {
                    withTimeoutOrNull(5_500L) { userRef.get(Source.SERVER).await() }
                }.getOrNull() ?: runCatching { userRef.get(Source.CACHE).await() }.getOrNull()
            } else {
                runCatching { userRef.get(Source.CACHE).await() }.getOrNull()
            }
            val existingAcc = if (existingSnap != null && existingSnap.exists()) {
                existingSnap.toObject(UserAccount::class.java)
            } else localCachedAcc

            if (!isOnline && existingAcc != null && identity != null) {
                runCatching { localPrefs.saveCachedUserAccount(existingAcc) }
                return Result.success(existingAcc)
            }

            val resolvedPhone = (
                auth.currentUser?.phoneNumber.orEmpty()
                    .ifBlank { authEmailToE164(auth.currentUser?.email) }
                    .ifBlank { existingAcc?.phoneNumber.orEmpty() }
                    .ifBlank { phoneLabel }
                ).let { normalizePhoneToE164(it) ?: it.trim() }.take(24)

            val resolvedPhoneKey = phoneToPhoneKey(resolvedPhone)
            if (!isOnline && resolvedPhoneKey.length < 5) {
                return Result.failure(IllegalStateException("Connect to the internet to complete first-time sign-in."))
            }
            require(resolvedPhoneKey.length >= 5) { "Valid phone number is required." }

            val cleanName = displayName.trim()
                .ifBlank { existingAcc?.displayName.orEmpty() }
                .ifBlank { auth.currentUser?.displayName.orEmpty() }
                .ifBlank { resolvedPhone }
                .take(30)

            val avatarB64 = existingAcc?.avatarBase64.orEmpty().take(235_000)

            if (identity == null && existingAcc != null &&
                existingAcc.encryptedPrivateKey.isNotBlank() &&
                existingAcc.e2eePublicKey.isNotBlank() &&
                !rawPassword.isNullOrBlank()
            ) {
                val recoveredPriv = E2eeCryptoManager.unwrapPrivateKeyWithPassword(
                    wrappedPayload = existingAcc.encryptedPrivateKey,
                    password = rawPassword,
                    uid = uid
                )
                if (recoveredPriv != null) {
                    E2eeCryptoManager.saveLocalIdentity(context, uid, existingAcc.e2eePublicKey, recoveredPriv)
                    identity = E2eeCryptoManager.getOrLoadLocalIdentity(context, uid)
                }
            }
            if (identity == null) {
                identity = E2eeCryptoManager.generateAndStoreIdentity(context, uid)
            }

            val wrappedBackup = when {
                !rawPassword.isNullOrBlank() ->
                    E2eeCryptoManager.wrapPrivateKeyWithPassword(identity.privateKey, rawPassword, uid)
                existingAcc?.encryptedPrivateKey?.isNotBlank() == true ->
                    existingAcc.encryptedPrivateKey
                else -> ""
            }.take(1024)

            if (!isOnline) {
                val offlineAcc = existingAcc ?: UserAccount(
                    id = uid,
                    userId = uid,
                    displayName = cleanName,
                    phoneNumber = resolvedPhone,
                    phoneKey = resolvedPhoneKey,
                    avatarBase64 = avatarB64,
                    e2eePublicKey = identity.publicKeyB64,
                    encryptedPrivateKey = wrappedBackup
                )
                runCatching { localPrefs.saveCachedUserAccount(offlineAcc) }
                return Result.success(offlineAcc)
            }

            if (existingAcc == null || existingSnap == null || !existingSnap.exists()) {
                userRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to cleanName,
                        "phoneNumber" to resolvedPhone,
                        "phoneKey" to resolvedPhoneKey,
                        "avatarBase64" to avatarB64,
                        "e2eePublicKey" to identity.publicKeyB64.take(512),
                        "encryptedPrivateKey" to wrappedBackup,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else if (existingAcc.e2eePublicKey != identity.publicKeyB64 ||
                existingAcc.displayName != cleanName ||
                existingAcc.phoneNumber != resolvedPhone ||
                existingAcc.phoneKey != resolvedPhoneKey ||
                (!rawPassword.isNullOrBlank() && existingAcc.encryptedPrivateKey != wrappedBackup)
            ) {
                userRef.update(
                    mapOf(
                        "displayName" to cleanName,
                        "phoneNumber" to resolvedPhone,
                        "phoneKey" to resolvedPhoneKey,
                        "e2eePublicKey" to identity.publicKeyB64.take(512),
                        "encryptedPrivateKey" to wrappedBackup,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val dirRef = db.collection("phoneDirectory").document(resolvedPhoneKey)
            path = dirRef.path
            val dirSnap = runCatching {
                withTimeoutOrNull(6_000L) { dirRef.get(Source.SERVER).await() }
            }.getOrNull() ?: runCatching { dirRef.get().await() }.getOrNull()
            if (dirSnap == null || !dirSnap.exists()) {
                dirRef.set(
                    mapOf(
                        "userId" to uid,
                        "phoneKey" to resolvedPhoneKey,
                        "phoneNumber" to resolvedPhone,
                        "displayName" to cleanName,
                        "avatarBase64" to avatarB64,
                        "e2eePublicKey" to identity.publicKeyB64.take(512),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val existingDir = dirSnap.toObject(PhoneDirectoryEntry::class.java)
                if (existingDir == null ||
                    existingDir.phoneNumber != resolvedPhone ||
                    existingDir.displayName != cleanName ||
                    existingDir.avatarBase64 != avatarB64 ||
                    existingDir.e2eePublicKey != identity.publicKeyB64
                ) {
                    dirRef.update(
                        mapOf(
                            "phoneNumber" to resolvedPhone,
                            "displayName" to cleanName,
                            "avatarBase64" to avatarB64,
                            "e2eePublicKey" to identity.publicKeyB64.take(512),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            val finalAcc = runCatching {
                withTimeoutOrNull(4_000L) { userRef.get().await().toObject(UserAccount::class.java) }
            }.getOrNull() ?: UserAccount(
                    id = uid,
                    userId = uid,
                    displayName = cleanName,
                    phoneNumber = resolvedPhone,
                    phoneKey = resolvedPhoneKey,
                    avatarBase64 = avatarB64,
                    e2eePublicKey = identity.publicKeyB64,
                    encryptedPrivateKey = wrappedBackup
                )
            runCatching { localPrefs.saveCachedUserAccount(finalAcc) }
            Result.success(finalAcc)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val uid = auth.currentUser?.uid
            val fallbackAcc = if (!uid.isNullOrBlank()) {
                val cached = runCatching { LocalPreferencesRepository(context).getCachedUserAccount(uid) }.getOrNull()
                val localId = E2eeCryptoManager.getOrLoadLocalIdentity(context, uid)
                if (cached != null && localId != null) cached else null
            } else null
            if (fallbackAcc != null) {
                Result.success(fallbackAcc)
            } else {
                handleFirestoreError(e, OperationType.WRITE, path)
                Result.failure(e)
            }
        }
    }

    suspend fun findUserByPhone(rawQuery: String): Result<PhoneDirectoryEntry?> {
        var path = "phoneDirectory"
        return try {
            requireUserId()
            val e164 = normalizePhoneToE164(rawQuery)
                ?: return Result.failure(IllegalArgumentException("Enter a valid phone number (e.g. 017XXXXXXXX)."))
            val key = phoneToPhoneKey(e164)
            require(key.length in 5..20) { "Enter a valid phone number." }
            val ref = db.collection("phoneDirectory").document(key)
            path = ref.path
            val snap = runCatching {
                withTimeoutOrNull(5_000L) { ref.get(Source.SERVER).await() }
            }.getOrNull() ?: ref.get().await()
            if (!snap.exists()) {
                Result.success(null)
            } else {
                val entry = snap.toObject(PhoneDirectoryEntry::class.java)
                if (entry != null) {
                    runCatching { prefsRepo?.saveKnownContact(entry) }
                }
                Result.success(entry)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun openOrCreateDirectRoom(
        partner: PhoneDirectoryEntry,
        myAccount: UserAccount
    ): Result<String> {
        var path = "rooms"
        return try {
            val myUid = requireUserId()
            require(partner.userId.isNotBlank() && partner.userId != myUid) {
                "Choose a friend's registered number to start chatting."
            }
            val roomId = directRoomIdFor(myUid, partner.userId)
            val sortedMembers = listOf(myUid, partner.userId).sorted()
            val roomRef = db.collection("rooms").document(roomId)
            path = roomRef.path

            val roomSnap = runCatching { roomRef.get(Source.SERVER).await() }
                .getOrElse { roomRef.get().await() }
            if (!roomSnap.exists()) {
                roomRef.set(
                    mapOf(
                        "creatorId" to myUid,
                        "memberUids" to sortedMembers,
                        "pinnedMessageId" to "",
                        "blockedBy" to emptyList<String>(),
                        "lastMessageCipher" to "",
                        "lastMessageType" to "",
                        "lastMessageSenderId" to "",
                        "lastMessageTimeMs" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            ensureMemberDoc(
                roomId = roomId,
                targetUid = myUid,
                displayName = myAccount.displayName.ifBlank { "Mew Friend" },
                phoneLabel = myAccount.phoneNumber,
                avatarBase64 = myAccount.avatarBase64,
                e2eePublicKey = myAccount.e2eePublicKey,
                markOnline = true
            )
            ensureMemberDoc(
                roomId = roomId,
                targetUid = partner.userId,
                displayName = partner.displayName.ifBlank { partner.phoneNumber },
                phoneLabel = partner.phoneNumber,
                avatarBase64 = partner.avatarBase64,
                e2eePublicKey = partner.e2eePublicKey,
                markOnline = false
            )

            runCatching { prefsRepo?.saveKnownContact(partner) }
            Result.success(roomId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun verifyOrRepairDirectRoomMember(
        roomId: String,
        myAccount: UserAccount
    ): Result<Unit> {
        var path = "rooms/$roomId/members"
        return try {
            val uid = requireUserId()
            val ctx = appContext
            if (ctx != null && !NetworkMonitor.isOnlineNow(ctx)) {
                val cachedMember = runCatching {
                    db.collection("rooms").document(roomId)
                        .collection("members").document(uid)
                        .get(Source.CACHE).await()
                }.getOrNull()
                if (cachedMember != null && cachedMember.exists()) {
                    return Result.success(Unit)
                }
            } else {
                runCatching { withTimeoutOrNull(3_000L) { auth.currentUser?.getIdToken(true)?.await() } }
            }
            ensureMemberDoc(
                roomId = roomId,
                targetUid = uid,
                displayName = myAccount.displayName.ifBlank { "Mew Friend" },
                phoneLabel = myAccount.phoneNumber,
                avatarBase64 = myAccount.avatarBase64,
                e2eePublicKey = myAccount.e2eePublicKey,
                markOnline = ctx == null || NetworkMonitor.isOnlineNow(ctx)
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun ensureMemberDoc(
        roomId: String,
        targetUid: String,
        displayName: String,
        phoneLabel: String,
        avatarBase64: String,
        e2eePublicKey: String,
        markOnline: Boolean
    ) {
        val memberRef = db.collection("rooms").document(roomId)
            .collection("members").document(targetUid)
        val ctx = appContext
        val onlineNow = ctx == null || NetworkMonitor.isOnlineNow(ctx)
        val snap = if (onlineNow) {
            runCatching { withTimeoutOrNull(4_000L) { memberRef.get(Source.SERVER).await() } }.getOrNull()
                ?: runCatching { memberRef.get(Source.CACHE).await() }.getOrNull()
        } else {
            runCatching { memberRef.get(Source.CACHE).await() }.getOrNull()
        }
        val nowMs = System.currentTimeMillis()
        if (snap == null || !snap.exists()) {
            memberRef.set(
                mapOf(
                    "userId" to targetUid,
                    "displayName" to displayName.trim().ifBlank { "Mew Friend" }.take(30),
                    "phoneLabel" to phoneLabel.trim().take(24),
                    "avatarBase64" to avatarBase64.take(235_000),
                    "e2eePublicKey" to e2eePublicKey.take(512),
                    "online" to markOnline,
                    "typing" to false,
                    "lastSeenMs" to if (markOnline) nowMs else 0L,
                    "deliveredMs" to 0L,
                    "readMs" to 0L,
                    "sendReadReceipts" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        } else if (markOnline) {
            val updates = mutableMapOf<String, Any>(
                "online" to true,
                "lastSeenMs" to nowMs,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (e2eePublicKey.isNotBlank()) updates["e2eePublicKey"] = e2eePublicKey.take(512)
            if (displayName.isNotBlank()) updates["displayName"] = displayName.trim().take(30)
            if (avatarBase64.isNotBlank()) updates["avatarBase64"] = avatarBase64.take(235_000)
            memberRef.update(updates)
        }
    }

    suspend fun sendEncryptedMessage(
        roomId: String,
        memberUids: List<String>,
        roomKey: SecretKey,
        type: MessageType,
        plainText: String = "",
        plainMediaPayload: String = "",
        mediaDurationMs: Long = 0L,
        replyToId: String = "",
        senderName: String = ""
    ): Result<Unit> {
        var path = "rooms/$roomId/messages"
        return try {
            val uid = requireUserId()
            require(roomId.isNotBlank() && memberUids.size == 2) { "Chat room is not ready." }
            val cleanText = plainText.trim().take(4000)
            if (type == MessageType.TEXT && cleanText.isEmpty()) {
                return Result.failure(IllegalArgumentException("Message cannot be empty."))
            }

            val encryptedText = if (cleanText.isNotEmpty()) {
                E2eeCryptoManager.encryptText(cleanText, roomKey, roomId)
            } else ""

            val encryptedMedia = when {
                plainMediaPayload.isBlank() -> ""
                type == MessageType.TEXT -> E2eeCryptoManager.encryptText(plainMediaPayload, roomKey, roomId)
                else -> E2eeCryptoManager.encryptMediaBase64(plainMediaPayload, roomKey, roomId)
            }

            require(encryptedText.length <= 8000) { "Message is too long to encrypt." }
            require(encryptedMedia.length <= 960_000) { "Media attachment is too large." }

            val summaryPlain = when (type) {
                MessageType.TEXT -> cleanText.take(120)
                MessageType.IMAGE -> when {
                    mediaDurationMs == VIEW_ONCE_MEDIA_MARKER -> "💣 View-once photo"
                    cleanText.isNotBlank() -> "📷 ${cleanText.take(90)}"
                    else -> "📷 Photo"
                }
                MessageType.AUDIO -> "🎤 Voice message"
            }
            val encryptedSummary = E2eeCryptoManager.encryptText(summaryPlain, roomKey, roomId).take(4000)

            val docRef = db.collection("rooms").document(roomId).collection("messages").document()
            path = docRef.path
            val nowMs = System.currentTimeMillis()
            val msgTask = docRef.set(
                mapOf(
                    "authorUid" to uid,
                    "senderId" to uid,
                    "memberUids" to memberUids,
                    "type" to type.name,
                    "text" to encryptedText,
                    "mediaPayload" to encryptedMedia,
                    "mediaDurationMs" to mediaDurationMs.coerceAtLeast(0L),
                    "replyToId" to replyToId.take(128),
                    "reactions" to emptyMap<String, String>(),
                    "starredBy" to emptyList<String>(),
                    "hiddenFor" to emptyList<String>(),
                    "deleted" to false,
                    "edited" to false,
                    "clientTimeMs" to nowMs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            db.collection("rooms").document(roomId).update(
                mapOf(
                    "lastMessageCipher" to encryptedSummary,
                    "lastMessageType" to type.name,
                    "lastMessageSenderId" to uid,
                    "lastMessageTimeMs" to nowMs,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val ctx = appContext
            val recipientUid = memberUids.firstOrNull { it != uid }.orEmpty()
            if (ctx != null && recipientUid.isNotBlank()) {
                val cleanSender = senderName.ifBlank { "Mew Friend" }
                PushTriggerClient.enqueuePendingMessagePush(
                    context = ctx,
                    roomId = roomId,
                    recipientUid = recipientUid,
                    senderName = cleanSender,
                    messageKey = docRef.id
                )
                msgTask.addOnSuccessListener {
                    CoroutineScope(Dispatchers.IO).launch {
                        PushTriggerClient.flushPendingMessagePushes(ctx, db)
                    }
                }
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun editEncryptedMessage(
        roomId: String,
        messageId: String,
        newPlainText: String,
        roomKey: SecretKey
    ): Result<Unit> {
        val path = "rooms/$roomId/messages/$messageId"
        return try {
            requireUserId()
            val clean = newPlainText.trim().take(4000)
            require(clean.isNotEmpty()) { "Message cannot be empty." }
            val cipherText = E2eeCryptoManager.encryptText(clean, roomKey, roomId).take(8000)
            db.collection("rooms").document(roomId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "text" to cipherText,
                        "edited" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteForEveryone(roomId: String, messageId: String): Result<Unit> {
        val path = "rooms/$roomId/messages/$messageId"
        return try {
            requireUserId()
            db.collection("rooms").document(roomId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "deleted" to true,
                        "text" to "",
                        "mediaPayload" to "",
                        "type" to MessageType.TEXT.name,
                        "reactions" to emptyMap<String, String>(),
                        "starredBy" to emptyList<String>(),
                        "edited" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun hideForMe(roomId: String, message: ChatMessage): Result<Unit> {
        val path = "rooms/$roomId/messages/${message.id}"
        return try {
            val uid = requireUserId()
            val updated = (message.hiddenFor + uid).distinct().take(2)
            db.collection("rooms").document(roomId)
                .collection("messages").document(message.id)
                .update(
                    mapOf(
                        "hiddenFor" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleReaction(roomId: String, message: ChatMessage, emoji: String): Result<Unit> {
        val path = "rooms/$roomId/messages/${message.id}"
        return try {
            val uid = requireUserId()
            val updated = message.reactions.toMutableMap()
            if (updated[uid] == emoji) {
                updated.remove(uid)
            } else {
                updated[uid] = emoji.take(16)
            }
            db.collection("rooms").document(roomId)
                .collection("messages").document(message.id)
                .update(
                    mapOf(
                        "reactions" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleStar(roomId: String, message: ChatMessage): Result<Unit> {
        val path = "rooms/$roomId/messages/${message.id}"
        return try {
            val uid = requireUserId()
            val updated = if (uid in message.starredBy) {
                message.starredBy - uid
            } else {
                (message.starredBy + uid).distinct().take(2)
            }
            db.collection("rooms").document(roomId)
                .collection("messages").document(message.id)
                .update(
                    mapOf(
                        "starredBy" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun togglePinMessage(roomId: String, currentPinnedId: String, targetMsgId: String): Result<Unit> {
        val path = "rooms/$roomId"
        return try {
            requireUserId()
            val nextPin = if (currentPinnedId == targetMsgId) "" else targetMsgId
            db.collection("rooms").document(roomId)
                .update(
                    mapOf(
                        "pinnedMessageId" to nextPin,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleBlock(roomId: String, currentBlockedBy: List<String>): Result<Unit> {
        val path = "rooms/$roomId"
        return try {
            val uid = requireUserId()
            val nextBlocked = if (uid in currentBlockedBy) {
                currentBlockedBy - uid
            } else {
                (currentBlockedBy + uid).distinct().take(2)
            }
            db.collection("rooms").document(roomId)
                .update(
                    mapOf(
                        "blockedBy" to nextBlocked,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePresence(roomId: String, online: Boolean, typing: Boolean): Result<Unit> {
        return try {
            val uid = auth.currentUser?.uid ?: return Result.success(Unit)
            val ctx = appContext
            if (ctx != null && !NetworkMonitor.isOnlineNow(ctx)) return Result.success(Unit)
            val docRef = db.collection("rooms").document(roomId).collection("members").document(uid)
            docRef.update(
                mapOf(
                    "online" to online,
                    "typing" to (online && typing),
                    "lastSeenMs" to System.currentTimeMillis(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepository", "Presence update skipped: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun updateReceipts(roomId: String, deliveredMs: Long?, readMs: Long?): Result<Unit> {
        return try {
            val uid = requireUserId()
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (deliveredMs != null) updates["deliveredMs"] = deliveredMs
            if (readMs != null) updates["readMs"] = readMs
            if (updates.size <= 1) return Result.success(Unit)
            val docRef = db.collection("rooms").document(roomId).collection("members").document(uid)
            docRef.update(updates)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepository", "Receipt update skipped: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun updateGlobalProfile(
        displayName: String,
        avatarBase64: String? = null
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val cleanName = displayName.trim().ifBlank { "Mew Friend" }.take(30)
            val userRef = db.collection("users").document(uid)
            path = userRef.path
            val userAcc = userRef.get().await().toObject(UserAccount::class.java)

            val userUpdates = mutableMapOf<String, Any>(
                "displayName" to cleanName,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (avatarBase64 != null) {
                userUpdates["avatarBase64"] = avatarBase64.take(235_000)
            }
            userRef.update(userUpdates).await()

            val phoneKey = userAcc?.phoneKey.orEmpty()
            if (phoneKey.isNotBlank()) {
                val dirUpdates = mutableMapOf<String, Any>(
                    "displayName" to cleanName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (avatarBase64 != null) {
                    dirUpdates["avatarBase64"] = avatarBase64.take(235_000)
                }
                runCatching {
                    db.collection("phoneDirectory").document(phoneKey).update(dirUpdates).await()
                }
            }

            val rooms = fetchUserRoomsOnce(uid)
            rooms.forEach { room ->
                val memberUpdates = mutableMapOf<String, Any>(
                    "displayName" to cleanName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (avatarBase64 != null) {
                    memberUpdates["avatarBase64"] = avatarBase64.take(235_000)
                }
                runCatching {
                    db.collection("rooms").document(room.id)
                        .collection("members").document(uid)
                        .update(memberUpdates).await()
                }
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateReadReceiptsSetting(roomId: String, enabled: Boolean): Result<Unit> {
        var path = "rooms/$roomId/members"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("rooms").document(roomId).collection("members").document(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "sendReadReceipts" to enabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateAllReadReceiptsSetting(enabled: Boolean): Result<Unit> {
        return try {
            val uid = requireUserId()
            val rooms = fetchUserRoomsOnce(uid)
            rooms.forEach { room ->
                runCatching {
                    db.collection("rooms").document(room.id)
                        .collection("members").document(uid)
                        .update(
                            mapOf(
                                "sendReadReceipts" to enabled,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "rooms")
            Result.failure(e)
        }
    }

    suspend fun fetchUserRoomsOnce(uid: String): List<ChatRoom> {
        return try {
            db.collection("rooms")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
                .toObjects(ChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.lastMessageTimeMs }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "rooms")
            emptyList()
        }
    }

    suspend fun fetchRecentMessagesOnce(roomId: String, uid: String): List<ChatMessage> {
        return try {
            db.collection("rooms").document(roomId)
                .collection("messages")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
                .toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedBy { it.clientTimeMs }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "rooms/$roomId/messages")
            emptyList()
        }
    }

    suspend fun fetchRoomOnce(roomId: String): ChatRoom? {
        return try {
            db.collection("rooms").document(roomId).get().await()
                .toObject(ChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "rooms/$roomId")
            null
        }
    }

    suspend fun fetchMemberOnce(roomId: String, memberId: String): RoomMember? {
        return try {
            db.collection("rooms").document(roomId).collection("members").document(memberId).get().await()
                .toObject(RoomMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "rooms/$roomId/members/$memberId")
            null
        }
    }
}
