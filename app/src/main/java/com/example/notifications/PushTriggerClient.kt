package com.example.notifications

import android.content.Context
import android.util.Log
import com.example.data.CallType
import com.example.data.NetworkMonitor
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object PushTriggerClient {
    private const val TAG = "PushTriggerClient"
    private const val WORKER_ENDPOINT = "https://mewchat-push.t78854150.workers.dev/"
    private const val PREFS_NAME = "mew_pending_push_queue"
    private const val KEY_QUEUE = "pending_pushes"
    private const val MAX_QUEUE_SIZE = 40
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val flushMutex = Mutex()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    suspend fun sendMessagePushOrQueue(
        context: Context,
        roomId: String,
        recipientUid: String,
        senderName: String,
        messageKey: String
    ) {
        val appCtx = context.applicationContext
        if (roomId.isBlank() || recipientUid.isBlank()) return
        if (!NetworkMonitor.isOnlineNow(appCtx)) {
            enqueuePendingMessagePush(appCtx, roomId, recipientUid, senderName, messageKey)
            return
        }
        val ok = sendPush(
            type = "message",
            roomId = roomId,
            recipientUid = recipientUid,
            senderName = senderName
        )
        if (!ok) {
            enqueuePendingMessagePush(appCtx, roomId, recipientUid, senderName, messageKey)
        }
    }

    suspend fun sendCallPush(
        roomId: String,
        recipientUid: String,
        senderName: String,
        callId: String,
        callType: CallType,
        channelName: String
    ): Boolean = sendPush(
        type = "call",
        roomId = roomId,
        recipientUid = recipientUid,
        senderName = senderName,
        callId = callId,
        callType = callType.name,
        channelName = channelName
    )

    suspend fun sendCallCancelPush(
        roomId: String,
        recipientUid: String,
        senderName: String,
        callId: String
    ): Boolean = sendPush(
        type = "call_cancel",
        roomId = roomId,
        recipientUid = recipientUid,
        senderName = senderName,
        callId = callId
    )

    suspend fun flushPendingMessagePushes(context: Context, db: FirebaseFirestore) {
        val appCtx = context.applicationContext
        if (!NetworkMonitor.isOnlineNow(appCtx)) return
        flushMutex.withLock {
            val items = readPendingQueue(appCtx)
            if (items.isEmpty()) return

            // Ensure offline Firestore writes actually reached the server before notifying recipient
            runCatching {
                withTimeoutOrNull(8_000L) {
                    db.waitForPendingWrites().await()
                }
            }

            // Re-read inside lock in case new items were enqueued while awaiting server sync
            val currentItems = readPendingQueue(appCtx)
            if (currentItems.isEmpty()) return

            val remaining = mutableListOf<PendingPush>()
            val sentKeys = mutableSetOf<String>()
            for (item in currentItems) {
                val sent = sendPush(
                    type = "message",
                    roomId = item.roomId,
                    recipientUid = item.recipientUid,
                    senderName = item.senderName
                )
                if (sent) {
                    sentKeys.add(item.messageKey)
                } else {
                    remaining.add(item)
                }
            }
            val latestQueue = readPendingQueue(appCtx)
            val mergedRemaining = latestQueue.filter { it.messageKey !in sentKeys }
            writePendingQueue(appCtx, mergedRemaining)
        }
    }

    @Synchronized
    fun enqueuePendingMessagePush(
        context: Context,
        roomId: String,
        recipientUid: String,
        senderName: String,
        messageKey: String
    ) {
        val current = readPendingQueue(context).toMutableList()
        if (current.any { it.messageKey == messageKey }) return
        current.add(
            PendingPush(
                messageKey = messageKey,
                roomId = roomId,
                recipientUid = recipientUid,
                senderName = senderName
            )
        )
        val trimmed = if (current.size > MAX_QUEUE_SIZE) current.takeLast(MAX_QUEUE_SIZE) else current
        writePendingQueue(context, trimmed)
    }

    @Synchronized
    fun removePendingMessagePush(context: Context, messageKey: String) {
        val current = readPendingQueue(context)
        val filtered = current.filterNot { it.messageKey == messageKey }
        if (filtered.size != current.size) {
            writePendingQueue(context, filtered)
        }
    }

    private suspend fun sendPush(
        type: String,
        roomId: String,
        recipientUid: String,
        senderName: String,
        callId: String = "",
        callType: String = "",
        channelName: String = ""
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val user = Firebase.auth.currentUser ?: return@withContext false
            var idToken = withTimeoutOrNull(4_000L) {
                user.getIdToken(false).await()?.token
            }.orEmpty()
            if (idToken.isBlank()) {
                idToken = withTimeoutOrNull(4_000L) {
                    user.getIdToken(true).await()?.token
                }.orEmpty()
            }
            if (idToken.isBlank()) return@withContext false

            val payload = JSONObject().apply {
                put("type", type)
                put("roomId", roomId)
                put("recipientUid", recipientUid)
                put("senderName", senderName.ifBlank { "Mew Friend" })
                if (callId.isNotBlank()) put("callId", callId)
                if (callType.isNotBlank()) put("callType", callType)
                if (channelName.isNotBlank()) put("channelName", channelName)
            }.toString()

            var responseCode = postToWorker(idToken, payload)
            if (responseCode == 401) {
                val refreshed = withTimeoutOrNull(4_000L) {
                    user.getIdToken(true).await()?.token
                }.orEmpty()
                if (refreshed.isNotBlank()) {
                    responseCode = postToWorker(refreshed, payload)
                }
            }
            val ok = responseCode in 200..299
            if (!ok) {
                Log.w(TAG, "Worker push ($type) returned HTTP $responseCode")
            }
            ok
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Worker push ($type) failed: ${e.message}")
            false
        }
    }

    private fun postToWorker(idToken: String, jsonBody: String): Int {
        val request = Request.Builder()
            .url(WORKER_ENDPOINT)
            .header("Authorization", "Bearer $idToken")
            .post(jsonBody.toRequestBody(JSON_MEDIA))
            .build()
        client.newCall(request).execute().use { resp ->
            return resp.code
        }
    }

    private data class PendingPush(
        val messageKey: String,
        val roomId: String,
        val recipientUid: String,
        val senderName: String
    )

    private fun readPendingQueue(context: Context): List<PendingPush> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_QUEUE, "[]")
            .orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val key = obj.optString("messageKey")
                    val room = obj.optString("roomId")
                    val uid = obj.optString("recipientUid")
                    val sender = obj.optString("senderName")
                    if (key.isNotBlank() && room.isNotBlank() && uid.isNotBlank()) {
                        add(PendingPush(key, room, uid, sender))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writePendingQueue(context: Context, list: List<PendingPush>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("messageKey", item.messageKey)
                    put("roomId", item.roomId)
                    put("recipientUid", item.recipientUid)
                    put("senderName", item.senderName)
                }
            )
        }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_QUEUE, arr.toString())
            .apply()
    }
}
