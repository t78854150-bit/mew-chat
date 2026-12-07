package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

class ChatRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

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
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareBy<ChatMessage>(
                                { it.clientTimeMs },
                                { it.createdAt?.seconds ?: Long.MAX_VALUE },
                                { it.id }
                            )
                        )
                }
        }

    fun observeMemoryItems(uid: String): Flow<List<MemoryItem>> =
        unwrapFirestoreFlow("users/$uid/memoryItems", uid) {
            db.collection("users").document(uid)
                .collection("memoryItems")
                .snapshots()
                .map { snap ->
                    snap.toObjects(MemoryItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
        }

    fun observeMemoryMeta(uid: String): Flow<MemoryMeta> =
        unwrapFirestoreFlow("users/$uid/memoryMeta/learning", uid) {
            db.collection("users").document(uid)
                .collection("memoryMeta").document("learning")
                .snapshots()
                .map { snap ->
                    snap.toObject(MemoryMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: MemoryMeta(id = "learning")
                }
        }

    suspend fun ensureUserAccount(displayName: String, phoneLabel: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val cleanName = displayName.trim().ifBlank { "Mew Friend" }.take(30)
            val cleanPhone = phoneLabel.trim().take(24)
            val ref = db.collection("users").document(uid)
            path = ref.path
            val existing = ref.get().await()
            if (!existing.exists()) {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to cleanName,
                        "phoneLabel" to cleanPhone,
                        "activeRoomId" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureFixedPairRoom(
        displayName: String,
        phoneLabel: String
    ): Result<String> {
        var path = "rooms/$FIXED_PAIR_ROOM_ID"
        return try {
            val uid = requireUserId()
            val verifiedPhone = auth.currentUser?.phoneNumber.orEmpty()
                .ifBlank { authEmailToE164(auth.currentUser?.email) }
                .ifBlank { phoneLabel }
            val cleanPhone = verifiedPhone.trim().take(24)
            val cleanName = displayName.trim().ifBlank { cleanPhone.ifBlank { "Mew Friend" } }.take(30)

            val roomRef = db.collection("rooms").document(FIXED_PAIR_ROOM_ID)
            path = roomRef.path
            val snap = roomRef.get().await()
            if (!snap.exists()) {
                roomRef.set(
                    mapOf(
                        "creatorId" to uid,
                        "memberUids" to listOf(uid),
                        "pinnedMessageId" to "",
                        "blockedBy" to emptyList<String>(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val room = snap.toObject(ChatRoom::class.java)
                    ?: return Result.failure(IllegalStateException("Could not read private room."))
                if (uid !in room.memberUids) {
                    if (room.memberUids.size >= 2) {
                        return Result.failure(IllegalStateException("This private room already has 2 members."))
                    }
                    roomRef.update(
                        mapOf(
                            "memberUids" to (room.memberUids + uid),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            createOrUpdateMemberDoc(FIXED_PAIR_ROOM_ID, uid, cleanName, cleanPhone, "")
            ensureAndSetUserRoom(uid, cleanName, cleanPhone, FIXED_PAIR_ROOM_ID)
            Result.success(FIXED_PAIR_ROOM_ID)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun createPrivateRoom(
        displayName: String,
        phoneLabel: String,
        avatarBase64: String
    ): Result<String> {
        var path = "rooms"
        return try {
            val uid = requireUserId()
            val cleanName = displayName.trim().ifBlank { "Mew Friend" }.take(30)
            val cleanPhone = phoneLabel.trim().take(24)

            var roomId = generateRoomCode()
            repeat(4) {
                val snap = db.collection("rooms").document(roomId).get().await()
                if (!snap.exists()) return@repeat
                roomId = generateRoomCode()
            }

            val roomRef = db.collection("rooms").document(roomId)
            path = roomRef.path
            roomRef.set(
                mapOf(
                    "creatorId" to uid,
                    "memberUids" to listOf(uid),
                    "pinnedMessageId" to "",
                    "blockedBy" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            createOrUpdateMemberDoc(roomId, uid, cleanName, cleanPhone, avatarBase64)
            ensureAndSetUserRoom(uid, cleanName, cleanPhone, roomId)
            Result.success(roomId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinPrivateRoom(
        rawCode: String,
        displayName: String,
        phoneLabel: String,
        avatarBase64: String
    ): Result<String> {
        var path = "rooms"
        return try {
            val uid = requireUserId()
            val roomId = rawCode.trim().uppercase().replace(Regex("[^A-Z0-9_\\-]"), "")
            require(roomId.length in 4..32) { "Please enter a valid room code." }

            val cleanName = displayName.trim().ifBlank { "Mew Friend" }.take(30)
            val cleanPhone = phoneLabel.trim().take(24)

            val roomRef = db.collection("rooms").document(roomId)
            path = roomRef.path
            val snap = roomRef.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalArgumentException("No room found with code $roomId"))
            }
            val room = snap.toObject(ChatRoom::class.java)
                ?: return Result.failure(IllegalStateException("Could not read room details."))

            if (uid !in room.memberUids) {
                if (room.memberUids.size >= 2) {
                    return Result.failure(IllegalStateException("This private room is already full (2 members max)."))
                }
                roomRef.update(
                    mapOf(
                        "memberUids" to (room.memberUids + uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            createOrUpdateMemberDoc(roomId, uid, cleanName, cleanPhone, avatarBase64)
            ensureAndSetUserRoom(uid, cleanName, cleanPhone, roomId)
            Result.success(roomId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun leaveRoom(): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            path = userRef.path
            userRef.update(
                mapOf(
                    "activeRoomId" to "",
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

    private suspend fun ensureAndSetUserRoom(
        uid: String,
        cleanName: String,
        cleanPhone: String,
        roomId: String
    ) {
        val userRef = db.collection("users").document(uid)
        val userSnap = userRef.get().await()
        if (!userSnap.exists()) {
            userRef.set(
                mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "phoneLabel" to cleanPhone,
                    "activeRoomId" to roomId,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            userRef.update(
                mapOf(
                    "displayName" to cleanName,
                    "phoneLabel" to cleanPhone,
                    "activeRoomId" to roomId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    private suspend fun createOrUpdateMemberDoc(
        roomId: String,
        uid: String,
        displayName: String,
        phoneLabel: String,
        avatarBase64: String
    ) {
        val memberRef = db.collection("rooms").document(roomId)
            .collection("members").document(uid)
        val snap = memberRef.get().await()
        val nowMs = System.currentTimeMillis()
        if (!snap.exists()) {
            memberRef.set(
                mapOf(
                    "userId" to uid,
                    "displayName" to displayName.take(30),
                    "phoneLabel" to phoneLabel.take(24),
                    "avatarBase64" to avatarBase64.take(235_000),
                    "online" to true,
                    "typing" to false,
                    "lastSeenMs" to nowMs,
                    "deliveredMs" to 0L,
                    "readMs" to 0L,
                    "sendReadReceipts" to true,
                    "autoReplyEnabled" to false,
                    "autoReplyAiEnabled" to false,
                    "autoReplyText" to DEFAULT_AUTO_REPLY_TEXT,
                    "publicMemoryCard" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            memberRef.update(
                mapOf(
                    "online" to true,
                    "lastSeenMs" to nowMs,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun sendMessage(
        roomId: String,
        memberUids: List<String>,
        type: MessageType,
        text: String = "",
        mediaPayload: String = "",
        mediaDurationMs: Long = 0L,
        replyToId: String = "",
        autoReplySenderId: String? = null
    ): Result<Unit> {
        var path = "rooms/$roomId/messages"
        return try {
            val uid = requireUserId()
            require(roomId.isNotBlank() && memberUids.isNotEmpty()) { "Room is not ready." }
            val cleanText = text.trim().take(4000)
            if (type == MessageType.TEXT && cleanText.isEmpty()) {
                return Result.failure(IllegalArgumentException("Message cannot be empty."))
            }
            val docRef = db.collection("rooms").document(roomId).collection("messages").document()
            path = docRef.path
            val isAuto = autoReplySenderId != null && autoReplySenderId != uid
            val senderId = autoReplySenderId ?: uid
            val nowMs = System.currentTimeMillis()
            docRef.set(
                mapOf(
                    "authorUid" to uid,
                    "senderId" to senderId,
                    "memberUids" to memberUids,
                    "type" to type.name,
                    "text" to cleanText,
                    "mediaPayload" to mediaPayload.take(675_000),
                    "mediaDurationMs" to mediaDurationMs.coerceAtLeast(0L),
                    "replyToId" to replyToId.take(128),
                    "reactions" to emptyMap<String, String>(),
                    "starredBy" to emptyList<String>(),
                    "hiddenFor" to emptyList<String>(),
                    "deleted" to false,
                    "edited" to false,
                    "autoReply" to isAuto,
                    "clientTimeMs" to nowMs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun editMessage(roomId: String, messageId: String, newText: String): Result<Unit> {
        val path = "rooms/$roomId/messages/$messageId"
        return try {
            requireUserId()
            val clean = newText.trim().take(4000)
            require(clean.isNotEmpty()) { "Message cannot be empty." }
            db.collection("rooms").document(roomId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "text" to clean,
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
        var path = "rooms/$roomId/members"
        return try {
            val uid = auth.currentUser?.uid ?: return Result.success(Unit)
            val docRef = db.collection("rooms").document(roomId).collection("members").document(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "online" to online,
                    "typing" to (online && typing),
                    "lastSeenMs" to System.currentTimeMillis(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepository", "Presence update skipped: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun updateReceipts(roomId: String, deliveredMs: Long?, readMs: Long?): Result<Unit> {
        var path = "rooms/$roomId/members"
        return try {
            val uid = requireUserId()
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (deliveredMs != null) updates["deliveredMs"] = deliveredMs
            if (readMs != null) updates["readMs"] = readMs
            if (updates.size <= 1) return Result.success(Unit)
            val docRef = db.collection("rooms").document(roomId).collection("members").document(uid)
            path = docRef.path
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        roomId: String,
        displayName: String,
        phoneLabel: String,
        avatarBase64: String? = null
    ): Result<Unit> {
        var path = "rooms/$roomId/members"
        return try {
            val uid = requireUserId()
            val cleanName = displayName.trim().ifBlank { "Mew Friend" }.take(30)
            val cleanPhone = phoneLabel.trim().take(24)
            val updates = mutableMapOf<String, Any>(
                "displayName" to cleanName,
                "phoneLabel" to cleanPhone,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (avatarBase64 != null) {
                updates["avatarBase64"] = avatarBase64.take(235_000)
            }
            val memberRef = db.collection("rooms").document(roomId).collection("members").document(uid)
            path = memberRef.path
            memberRef.update(updates).await()
            db.collection("users").document(uid).update(
                mapOf(
                    "displayName" to cleanName,
                    "phoneLabel" to cleanPhone,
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

    suspend fun updateAutoReplySettings(
        roomId: String,
        enabled: Boolean,
        aiEnabled: Boolean,
        text: String
    ): Result<Unit> {
        var path = "rooms/$roomId/members"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().ifBlank { DEFAULT_AUTO_REPLY_TEXT }.take(180)
            val docRef = db.collection("rooms").document(roomId).collection("members").document(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "autoReplyEnabled" to enabled,
                    "autoReplyAiEnabled" to aiEnabled,
                    "autoReplyText" to cleanText,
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

    suspend fun addMemoryItem(category: String, text: String, createdBy: String = "USER"): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(160)
            require(cleanText.isNotEmpty()) { "Memory text cannot be empty." }
            val cat = MemoryCategory.fromKey(category).key
            val isPriv = cat == MemoryCategory.WISH.key || cat == MemoryCategory.DREAM.key
            val docRef = db.collection("users").document(uid).collection("memoryItems").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "category" to cat,
                    "text" to cleanText,
                    "createdBy" to createdBy,
                    "privateItem" to isPriv,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMemoryItem(itemId: String, text: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(160)
            require(cleanText.isNotEmpty()) { "Memory text cannot be empty." }
            val docRef = db.collection("users").document(uid).collection("memoryItems").document(itemId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "text" to cleanText,
                    "createdBy" to "USER",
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

    suspend fun toggleMemoryPrivacy(item: MemoryItem): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("memoryItems").document(item.id)
            path = docRef.path
            docRef.update(
                mapOf(
                    "privateItem" to !item.privateItem,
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

    suspend fun deleteMemoryItem(itemId: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("memoryItems").document(itemId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMemoryMeta(learnEnabled: Boolean, lastLearnedMs: Long, lastRunMs: Long): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("memoryMeta").document("learning")
            path = docRef.path
            docRef.set(
                mapOf(
                    "learnEnabled" to learnEnabled,
                    "lastLearnedEpochMs" to lastLearnedMs.coerceAtLeast(0L),
                    "lastRunEpochMs" to lastRunMs.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun syncPublicMemoryCard(roomId: String, items: List<MemoryItem>): Result<Unit> {
        var path = "rooms/$roomId/members"
        return try {
            val uid = requireUserId()
            val grouped = items.filter { !it.privateItem }.groupBy { MemoryCategory.fromKey(it.category) }
            val card = MemoryCategory.entries
                .mapNotNull { cat ->
                    val list = grouped[cat] ?: return@mapNotNull null
                    "${cat.labelBn}: ${list.joinToString("; ") { it.text }}"
                }
                .joinToString("\n")
                .take(900)
            val docRef = db.collection("rooms").document(roomId).collection("members").document(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "publicMemoryCard" to card,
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

    suspend fun fetchRecentPartnerMessagesOnce(roomId: String, uid: String): List<ChatMessage> {
        return try {
            db.collection("rooms").document(roomId)
                .collection("messages")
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

    private fun generateRoomCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(6) {
            repeat(6) { append(chars[Random.nextInt(chars.length)]) }
        }
    }
}
