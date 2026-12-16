package com.example.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import com.example.data.CallType
import com.example.data.ChatMessage
import com.example.data.MessageType
import com.example.media.MediaUtils
import kotlin.math.abs

object AppVisibilityTracker {
    @Volatile
    var isAppForeground: Boolean = false

    @Volatile
    var isChatScreenVisible: Boolean = false

    @Volatile
    var activeRoomId: String? = null

    fun isRoomActiveInForeground(roomId: String): Boolean =
        isAppForeground && isChatScreenVisible && activeRoomId == roomId
}

object NotificationHelper {
    const val CHANNEL_MESSAGES = "mew_messages"
    const val CHANNEL_URGENT = "mew_urgent"
    const val CHANNEL_LISTENER = "mew_background_listener"
    const val CHANNEL_CALLS = "mew_incoming_calls"
    const val CHANNEL_CALLS_LIVE = "mew_incoming_calls_live"
    const val CHAT_NOTIFICATION_ID = 7001
    const val LISTENER_NOTIFICATION_ID = 7002
    const val CALL_NOTIFICATION_ID = 7003
    const val KEY_TEXT_REPLY = "mew_key_text_reply"
    const val EXTRA_ROOM_ID = "mew_extra_room_id"
    const val EXTRA_PARTNER_NAME = "mew_extra_partner_name"
    const val EXTRA_CALL_ID = "mew_extra_call_id"
    const val EXTRA_CALL_ACTION = "mew_extra_call_action"
    const val CALL_ACTION_ACCEPT = "ACCEPT"
    const val CALL_ACTION_DECLINE = "DECLINE"

    @Volatile
    private var lastDispatchedMaxTs: Long = 0L

    @Synchronized
    fun markDispatchedUpTo(clientMs: Long) {
        if (clientMs > lastDispatchedMaxTs) {
            lastDispatchedMaxTs = clientMs
        }
    }

    private fun notificationIdForRoom(roomId: String): Int =
        if (roomId.isBlank()) CHAT_NOTIFICATION_ID else 8000 + abs(roomId.hashCode() % 1000)

    val URGENT_REGEX = Regex(
        "জরুরি|জরুরী|এখনই|এক্ষুনি|তাড়াতাড়ি|বিপদ|urgent|emergency|asap|joruri|jaruri|ekhoni|ekhuni|taratari|\\bhelp\\b",
        RegexOption.IGNORE_CASE
    )
    val QUESTION_REGEX = Regex(
        "\\?|？|কি\\b|কী\\b|কেন|কখন|কোথায়|কবে|কিভাবে|\\bki\\b|\\bkeno\\b|\\bkokhon\\b|\\bkothay\\b|\\bkobe\\b|\\bkivabe\\b",
        RegexOption.IGNORE_CASE
    )

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val normalChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            context.getString(R.string.channel_messages_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.channel_messages_desc)
            enableVibration(true)
        }

        val urgentChannel = NotificationChannel(
            CHANNEL_URGENT,
            context.getString(R.string.channel_urgent_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_urgent_desc)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 220, 120, 220)
        }

        val listenerChannel = NotificationChannel(
            CHANNEL_LISTENER,
            context.getString(R.string.channel_listener_name),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = context.getString(R.string.channel_listener_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val callsChannel = NotificationChannel(
            CHANNEL_CALLS,
            context.getString(R.string.channel_calls_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_calls_desc)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 700, 900, 700, 900)
            setSound(
                ringtoneUri,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val callsLiveChannel = NotificationChannel(
            CHANNEL_CALLS_LIVE,
            context.getString(R.string.channel_calls_live_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_calls_live_desc)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        nm.createNotificationChannel(normalChannel)
        nm.createNotificationChannel(urgentChannel)
        nm.createNotificationChannel(listenerChannel)
        nm.createNotificationChannel(callsChannel)
        nm.createNotificationChannel(callsLiveChannel)
    }

    fun buildListenerNotification(context: Context): Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_LISTENER)
            .setSmallIcon(R.drawable.ic_mew_notif)
            .setContentTitle("Mew Chat")
            .setContentText("End-to-end encrypted instant alerts active")
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    fun showIncomingMessagesNotification(
        context: Context,
        roomId: String,
        myName: String,
        partnerName: String,
        partnerAvatarBase64: String,
        messages: List<ChatMessage>,
        discreet: Boolean,
        isGroup: Boolean = false,
        groupTitle: String = "",
        senderMembers: Map<String, com.example.data.RoomMember> = emptyMap()
    ) {
        if (messages.isEmpty()) return
        val batchMaxTs = messages.maxOfOrNull { it.clientTimeMs } ?: 0L
        synchronized(this) {
            if (batchMaxTs > 0L && batchMaxTs <= lastDispatchedMaxTs) return
            if (batchMaxTs > lastDispatchedMaxTs) {
                lastDispatchedMaxTs = batchMaxTs
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannels(context)

        val isUrgent = !discreet && messages.any {
            it.resolvedType() == MessageType.TEXT && URGENT_REGEX.containsMatchIn(it.text)
        }
        val channelId = if (isUrgent) CHANNEL_URGENT else CHANNEL_MESSAGES

        val conversationTitle = if (isGroup && groupTitle.isNotBlank()) groupTitle else partnerName.ifBlank { "Friend" }
        val avatarBitmap = MediaUtils.decodeBase64Bitmap(partnerAvatarBase64)
        val partnerPerson = Person.Builder()
            .setName(partnerName.ifBlank { "Friend" })
            .apply {
                if (avatarBitmap != null) {
                    setIcon(IconCompat.createWithBitmap(avatarBitmap))
                }
            }
            .build()
        val mePerson = Person.Builder().setName(myName.ifBlank { "Me" }).build()

        val latestMsg = messages.last()
        val latestPhotoBitmap = if (!discreet &&
            latestMsg.resolvedType() == MessageType.IMAGE &&
            !latestMsg.isViewOncePhoto() &&
            latestMsg.mediaPayload.isNotBlank()
        ) {
            MediaUtils.decodeBase64Bitmap(latestMsg.mediaPayload)
        } else null

        val style: NotificationCompat.Style = if (latestPhotoBitmap != null) {
            val caption = latestMsg.text.trim()
            NotificationCompat.BigPictureStyle()
                .bigPicture(latestPhotoBitmap)
                .bigLargeIcon(avatarBitmap)
                .setBigContentTitle(conversationTitle)
                .setSummaryText(if (caption.isNotBlank()) caption else "Sent a photo")
        } else {
            NotificationCompat.MessagingStyle(mePerson)
                .setConversationTitle(conversationTitle)
                .setGroupConversation(isGroup)
                .also { msgStyle ->
                    if (discreet) {
                        val latestTs = latestMsg.clientTimeMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                        msgStyle.addMessage(
                            context.getString(R.string.notif_discreet_body),
                            latestTs,
                            partnerPerson
                        )
                    } else {
                        messages.takeLast(5).forEach { msg ->
                            val senderMember = senderMembers[msg.senderId]
                            val senderPerson = if (isGroup && senderMember != null) {
                                val senderBmp = MediaUtils.decodeBase64Bitmap(senderMember.avatarBase64)
                                Person.Builder()
                                    .setName(senderMember.displayName.ifBlank { "Member" })
                                    .apply { if (senderBmp != null) setIcon(IconCompat.createWithBitmap(senderBmp)) }
                                    .build()
                            } else {
                                partnerPerson
                            }
                            val body = when {
                                msg.isViewOncePhoto() -> "💣 View-once photo"
                                msg.resolvedType() == MessageType.IMAGE -> if (msg.text.isNotBlank()) "📷 ${msg.text}" else "Photo"
                                msg.resolvedType() == MessageType.AUDIO -> "Voice message"
                                msg.resolvedType() == MessageType.POLL -> "📊 ${msg.parsePoll()?.question ?: "Poll"}"
                                msg.resolvedType() == MessageType.SYSTEM -> msg.text
                                else -> {
                                    val prefix = if (URGENT_REGEX.containsMatchIn(msg.text)) "Urgent: " else ""
                                    prefix + msg.text
                                }
                            }
                            val ts = msg.clientTimeMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                            msgStyle.addMessage(body, ts, senderPerson)
                        }
                    }
                }
        }

        val notifId = notificationIdForRoom(roomId)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_ROOM_ID, roomId)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
            .setLabel(context.getString(R.string.notif_reply_action))
            .build()

        val replyIntent = Intent(context, DirectReplyReceiver::class.java).apply {
            putExtra(EXTRA_ROOM_ID, roomId)
            putExtra(EXTRA_PARTNER_NAME, partnerName)
        }
        val replyFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            notifId + 1000,
            replyIntent,
            replyFlags
        )

        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            context.getString(R.string.notif_reply_action),
            replyPendingIntent
        )
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(true)
            .build()

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_mew_notif)
            .setStyle(style)
            .setContentIntent(openPendingIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(
                if (isUrgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT
            )
            .setVisibility(
                if (discreet) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC
            )
            .addAction(replyAction)

        if (latestPhotoBitmap != null) {
            builder.setContentTitle(partnerName.ifBlank { "Friend" })
                .setContentText(latestMsg.text.ifBlank { "Sent a photo" })
                .setLargeIcon(avatarBitmap ?: latestPhotoBitmap)
        }

        NotificationManagerCompat.from(context).notify(notifId, builder.build())
    }

    fun cancelChatNotification(context: Context, roomId: String? = null) {
        val nm = NotificationManagerCompat.from(context)
        if (!roomId.isNullOrBlank()) {
            nm.cancel(notificationIdForRoom(roomId))
        } else {
            nm.cancel(CHAT_NOTIFICATION_ID)
        }
    }

    fun callNotificationId(callId: String): Int =
        if (callId.isBlank()) CALL_NOTIFICATION_ID else 9000 + abs(callId.hashCode() % 1000)

    fun buildIncomingCallNotification(
        context: Context,
        callId: String,
        roomId: String,
        callerName: String,
        callType: CallType,
        useSilentLiveChannel: Boolean = false
    ): Notification {
        ensureChannels(context)
        val notifId = callNotificationId(callId)
        val safeCallerName = callerName.ifBlank { "Mew Friend" }
        val typeLabel = if (callType == CallType.VIDEO) "Incoming video call" else "Incoming voice call"

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_ROOM_ID, roomId)
            putExtra(EXTRA_CALL_ID, callId)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val acceptIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_ROOM_ID, roomId)
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_CALL_ACTION, CALL_ACTION_ACCEPT)
        }
        val acceptPendingIntent = PendingIntent.getActivity(
            context,
            notifId + 100,
            acceptIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(context, CallActionReceiver::class.java).apply {
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_CALL_ACTION, CALL_ACTION_DECLINE)
        }
        val declinePendingIntent = PendingIntent.getBroadcast(
            context,
            notifId + 200,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callerPerson = Person.Builder()
            .setName(safeCallerName)
            .setImportant(true)
            .build()

        val channelId = if (useSilentLiveChannel) CHANNEL_CALLS_LIVE else CHANNEL_CALLS
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_mew_notif)
            .setContentTitle(safeCallerName)
            .setContentText(typeLabel)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setColorized(true)
            .setTimeoutAfter(48_000L)
            .setContentIntent(openPendingIntent)
            .setFullScreenIntent(openPendingIntent, true)
            .addPerson(callerPerson)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    callerPerson,
                    declinePendingIntent,
                    acceptPendingIntent
                )
            )

        val notification = builder.build()
        if (!useSilentLiveChannel) {
            notification.flags = notification.flags or Notification.FLAG_INSISTENT
        }
        return notification
    }

    fun showIncomingCallNotification(
        context: Context,
        callId: String,
        roomId: String,
        callerName: String,
        callType: CallType
    ) {
        if (callId.isBlank()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val notifId = callNotificationId(callId)
        val notification = buildIncomingCallNotification(
            context = context,
            callId = callId,
            roomId = roomId,
            callerName = callerName,
            callType = callType,
            useSilentLiveChannel = false
        )
        NotificationManagerCompat.from(context).notify(notifId, notification)
    }

    fun cancelCallNotification(context: Context, callId: String? = null) {
        val nm = NotificationManagerCompat.from(context)
        if (!callId.isNullOrBlank()) {
            nm.cancel(callNotificationId(callId))
        } else {
            nm.cancel(CALL_NOTIFICATION_ID)
        }
    }
}
