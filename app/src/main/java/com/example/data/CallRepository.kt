package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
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
import java.util.UUID

class CallRepository(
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
            ?: throw IllegalStateException("User must be signed in before accessing calls.")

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

    fun observeUserCalls(uid: String): Flow<List<CallSession>> =
        unwrapFirestoreFlow("calls", uid) {
            db.collection("calls")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.startedClientMs }
                }
        }

    suspend fun startCall(
        roomId: String,
        memberUids: List<String>,
        callerName: String,
        callerAvatarBase64: String,
        calleeId: String,
        calleeName: String,
        calleeAvatarBase64: String,
        callType: CallType
    ): Result<CallSession> {
        var path = "calls"
        return try {
            val uid = requireUserId()
            require(roomId.isNotBlank() && calleeId.isNotBlank() && calleeId != uid) {
                "Invalid recipient for call."
            }
            require(memberUids.size == 2 && uid in memberUids && calleeId in memberUids) {
                "Call participants do not match this room."
            }

            val suffix = UUID.randomUUID().toString().replace("-", "").take(20)
            val callId = "call_$suffix"
            val channelName = "mew_$suffix"
            val nowMs = System.currentTimeMillis()
            val cleanCallerName = callerName.trim().ifBlank { "Mew Friend" }.take(30)
            val cleanCalleeName = calleeName.trim().ifBlank { "Mew Friend" }.take(30)
            val cleanCallerAvatar = callerAvatarBase64.take(235_000)
            val cleanCalleeAvatar = calleeAvatarBase64.take(235_000)

            val docRef = db.collection("calls").document(callId)
            path = docRef.path
            docRef.set(
                mapOf(
                    "roomId" to roomId,
                    "callerId" to uid,
                    "calleeId" to calleeId,
                    "memberUids" to memberUids,
                    "callerName" to cleanCallerName,
                    "callerAvatarBase64" to cleanCallerAvatar,
                    "calleeName" to cleanCalleeName,
                    "calleeAvatarBase64" to cleanCalleeAvatar,
                    "channelName" to channelName,
                    "callType" to callType.name,
                    "status" to CallStatus.RINGING.name,
                    "ringedAtMs" to 0L,
                    "answeredAtMs" to 0L,
                    "endedAtMs" to 0L,
                    "startedClientMs" to nowMs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(
                CallSession(
                    id = callId,
                    roomId = roomId,
                    callerId = uid,
                    calleeId = calleeId,
                    memberUids = memberUids,
                    callerName = cleanCallerName,
                    callerAvatarBase64 = cleanCallerAvatar,
                    calleeName = cleanCalleeName,
                    calleeAvatarBase64 = cleanCalleeAvatar,
                    channelName = channelName,
                    callType = callType.name,
                    status = CallStatus.RINGING.name,
                    ringedAtMs = 0L,
                    startedClientMs = nowMs
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun startGroupCall(
        roomId: String,
        memberUids: List<String>,
        callerName: String,
        callerAvatarBase64: String,
        groupName: String,
        groupAvatarBase64: String,
        callType: CallType
    ): Result<CallSession> {
        var path = "calls"
        return try {
            val uid = requireUserId()
            require(roomId.isNotBlank() && memberUids.size in 2..50 && uid in memberUids) {
                "Group needs at least 2 members to start a call."
            }

            val suffix = UUID.randomUUID().toString().replace("-", "").take(20)
            val callId = "call_$suffix"
            val channelName = "mew_$suffix"
            val nowMs = System.currentTimeMillis()
            val cleanCallerName = callerName.trim().ifBlank { "Mew Friend" }.take(30)
            val cleanGroupName = groupName.trim().ifBlank { "Group Call" }.take(60)
            val cleanCallerAvatar = callerAvatarBase64.take(235_000)
            val cleanGroupAvatar = groupAvatarBase64.take(235_000)

            val docRef = db.collection("calls").document(callId)
            path = docRef.path
            docRef.set(
                mapOf(
                    "roomId" to roomId,
                    "callerId" to uid,
                    "calleeId" to "GROUP",
                    "callScope" to CallScope.GROUP.name,
                    "groupName" to cleanGroupName,
                    "memberUids" to memberUids,
                    "activeParticipantUids" to listOf(uid),
                    "callerName" to cleanCallerName,
                    "callerAvatarBase64" to cleanCallerAvatar,
                    "calleeName" to cleanGroupName,
                    "calleeAvatarBase64" to cleanGroupAvatar,
                    "channelName" to channelName,
                    "callType" to callType.name,
                    "status" to CallStatus.RINGING.name,
                    "ringedAtMs" to 0L,
                    "answeredAtMs" to 0L,
                    "endedAtMs" to 0L,
                    "startedClientMs" to nowMs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(
                CallSession(
                    id = callId,
                    roomId = roomId,
                    callerId = uid,
                    calleeId = "GROUP",
                    callScope = CallScope.GROUP.name,
                    groupName = cleanGroupName,
                    memberUids = memberUids,
                    activeParticipantUids = listOf(uid),
                    callerName = cleanCallerName,
                    callerAvatarBase64 = cleanCallerAvatar,
                    calleeName = cleanGroupName,
                    calleeAvatarBase64 = cleanGroupAvatar,
                    channelName = channelName,
                    callType = callType.name,
                    status = CallStatus.RINGING.name,
                    ringedAtMs = 0L,
                    startedClientMs = nowMs
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinGroupCall(callId: String, currentParticipants: List<String>): Result<Unit> {
        val path = "calls/$callId"
        return try {
            val uid = requireUserId()
            val updated = (currentParticipants + uid).distinct().take(50)
            db.collection("calls").document(callId)
                .update(
                    mapOf(
                        "status" to CallStatus.ACCEPTED.name,
                        "answeredAtMs" to System.currentTimeMillis(),
                        "activeParticipantUids" to updated,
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

    suspend fun leaveGroupCall(callId: String, currentParticipants: List<String>): Result<Unit> {
        val path = "calls/$callId"
        return try {
            val uid = requireUserId()
            val remaining = currentParticipants - uid
            val nextStatus = if (remaining.isEmpty()) CallStatus.ENDED.name else CallStatus.ACCEPTED.name
            db.collection("calls").document(callId)
                .update(
                    mapOf(
                        "status" to nextStatus,
                        "endedAtMs" to if (remaining.isEmpty()) System.currentTimeMillis() else 0L,
                        "activeParticipantUids" to remaining,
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

    suspend fun markCallRinging(callId: String): Result<Unit> {
        val path = "calls/$callId"
        return try {
            requireUserId()
            db.collection("calls").document(callId)
                .update(
                    mapOf(
                        "ringedAtMs" to System.currentTimeMillis(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun acceptCall(callId: String): Result<Unit> {
        val path = "calls/$callId"
        return try {
            requireUserId()
            db.collection("calls").document(callId)
                .update(
                    mapOf(
                        "status" to CallStatus.ACCEPTED.name,
                        "answeredAtMs" to System.currentTimeMillis(),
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

    suspend fun declineCall(callId: String): Result<Unit> {
        val path = "calls/$callId"
        return try {
            requireUserId()
            db.collection("calls").document(callId)
                .update(
                    mapOf(
                        "status" to CallStatus.DECLINED.name,
                        "endedAtMs" to System.currentTimeMillis(),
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

    suspend fun cancelOrMissRingingCall(callId: String, asMissed: Boolean): Result<Unit> {
        val path = "calls/$callId"
        return try {
            requireUserId()
            val target = if (asMissed) CallStatus.MISSED.name else CallStatus.ENDED.name
            db.collection("calls").document(callId)
                .update(
                    mapOf(
                        "status" to target,
                        "endedAtMs" to System.currentTimeMillis(),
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

    suspend fun endAcceptedCall(callId: String): Result<Unit> {
        val path = "calls/$callId"
        return try {
            requireUserId()
            db.collection("calls").document(callId)
                .update(
                    mapOf(
                        "status" to CallStatus.ENDED.name,
                        "endedAtMs" to System.currentTimeMillis(),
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
}
