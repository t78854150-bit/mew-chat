package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class RoomType {
    DM, GROUP;

    companion object {
        fun fromRaw(raw: String?): RoomType =
            entries.firstOrNull { it.name == raw } ?: DM
    }
}

enum class MemberRole {
    ADMIN, MEMBER;

    companion object {
        fun fromRaw(raw: String?): MemberRole =
            entries.firstOrNull { it.name == raw } ?: MEMBER
    }
}

enum class MessageType {
    TEXT, IMAGE, AUDIO, POLL, SYSTEM;

    companion object {
        fun fromRaw(raw: String?): MessageType =
            entries.firstOrNull { it.name == raw } ?: TEXT
    }
}

data class PollData(
    val question: String,
    val options: List<String>,
    val allowMultiple: Boolean = false
)

fun serializePollPayload(
    question: String,
    options: List<String>,
    allowMultiple: Boolean
): String {
    val cleanOptions = options.map { it.trim().take(80) }.filter { it.isNotEmpty() }.take(8)
    val obj = org.json.JSONObject().apply {
        put("q", question.trim().take(240))
        put("options", org.json.JSONArray(cleanOptions))
        put("multi", allowMultiple)
    }
    return obj.toString()
}

fun parsePollPayload(raw: String): PollData? {
    if (raw.isBlank()) return null
    return runCatching {
        val obj = org.json.JSONObject(raw)
        val q = obj.optString("q").trim()
        val arr = obj.optJSONArray("options") ?: return@runCatching null
        val opts = buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotEmpty()) add(item)
            }
        }
        if (q.isBlank() || opts.size < 2) return@runCatching null
        PollData(
            question = q,
            options = opts,
            allowMultiple = obj.optBoolean("multi", false)
        )
    }.getOrNull()
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val phoneNumber: String = "",
    val phoneKey: String = "",
    val avatarBase64: String = "",
    val avatarConfigJson: String = "",
    val e2eePublicKey: String = "",
    val encryptedPrivateKey: String = "",
    val fcmToken: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class WorldInvitePayload(
    val worldId: String,
    val inviterName: String,
    val worldTitle: String
)

object WorldInviteCodec {
    private const val PREFIX = "[MEW_WORLD_INVITE|"

    fun encode(worldId: String, inviterName: String, worldTitle: String): String {
        val cleanId = worldId.replace("|", "").replace("]", "").trim().ifBlank { "public_plaza" }.take(48)
        val cleanInviter = inviterName.replace("|", " ").replace("]", " ").trim().ifBlank { "Mew Friend" }.take(30)
        val cleanTitle = worldTitle.replace("|", " ").replace("]", " ").trim().ifBlank { "Mew World 3D" }.take(40)
        return "$PREFIX$cleanId|$cleanInviter|$cleanTitle]\nJoin me in Mew World (3D Park, Ludo & Tic-Tac-Toe)!"
    }

    fun parse(rawText: String?): WorldInvitePayload? {
        if (rawText.isNullOrBlank()) return null
        val trimmed = rawText.trim()
        if (!trimmed.startsWith(PREFIX)) return null
        val closeIdx = trimmed.indexOf(']')
        if (closeIdx <= PREFIX.length) return null
        val body = trimmed.substring(PREFIX.length, closeIdx)
        val parts = body.split('|')
        val worldId = parts.getOrNull(0)?.trim().orEmpty()
        if (worldId.isBlank()) return null
        val inviter = parts.getOrNull(1)?.trim().orEmpty().ifBlank { "Mew Friend" }
        val title = parts.getOrNull(2)?.trim().orEmpty().ifBlank { "Mew World 3D" }
        return WorldInvitePayload(worldId = worldId, inviterName = inviter, worldTitle = title)
    }

    fun defaultWorldIdForRoom(roomId: String): String {
        val safe = roomId.replace(Regex("[^a-zA-Z0-9_\\-]"), "").take(28)
        return if (safe.isBlank()) "plaza_main" else "mw_$safe"
    }
}

@Keep
@IgnoreExtraProperties
data class PhoneDirectoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val phoneKey: String = "",
    val phoneNumber: String = "",
    val displayName: String = "",
    val avatarBase64: String = "",
    val e2eePublicKey: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatRoom(
    @DocumentId val id: String = "",
    val creatorId: String = "",
    val roomType: String = RoomType.DM.name,
    val groupName: String = "",
    val groupDescription: String = "",
    val groupAvatarBase64: String = "",
    val memberUids: List<String> = emptyList(),
    val adminUids: List<String> = emptyList(),
    val onlyAdminsCanMessage: Boolean = false,
    val onlyAdminsCanEditInfo: Boolean = true,
    val onlyAdminsCanAddMembers: Boolean = true,
    val inviteCode: String = "",
    val inviteEnabled: Boolean = false,
    val pinnedMessageId: String = "",
    val blockedBy: List<String> = emptyList(),
    val lastMessageCipher: String = "",
    val lastMessageType: String = "",
    val lastMessageSenderId: String = "",
    val lastMessageTimeMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val isPendingSync: Boolean = false
) {
    fun isGroupRoom(): Boolean = roomType == RoomType.GROUP.name
    fun isAdmin(uid: String): Boolean = uid.isNotBlank() && (uid in adminUids || creatorId == uid)
    fun canSend(uid: String): Boolean = uid in memberUids && (!isGroupRoom() || isAdmin(uid) || !onlyAdminsCanMessage)
    fun canEditInfo(uid: String): Boolean = uid in memberUids && (!isGroupRoom() || isAdmin(uid) || !onlyAdminsCanEditInfo)
    fun canAddMembers(uid: String): Boolean = uid in memberUids && (!isGroupRoom() || isAdmin(uid) || !onlyAdminsCanAddMembers)
}

@Keep
@IgnoreExtraProperties
data class RoomMember(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val phoneLabel: String = "",
    val avatarBase64: String = "",
    val e2eePublicKey: String = "",
    val role: String = MemberRole.MEMBER.name,
    val encryptedGroupKey: String = "",
    val online: Boolean = false,
    val typing: Boolean = false,
    val lastSeenMs: Long = 0L,
    val deliveredMs: Long = 0L,
    val readMs: Long = 0L,
    val sendReadReceipts: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun isAdminRole(): Boolean = role == MemberRole.ADMIN.name
}

@Keep
@IgnoreExtraProperties
data class GroupInvite(
    @DocumentId val id: String = "",
    val inviteCode: String = "",
    val roomId: String = "",
    val creatorId: String = "",
    val groupName: String = "",
    val groupDescription: String = "",
    val groupAvatarBase64: String = "",
    val memberCount: Int = 1,
    val inviteWrappedKey: String = "",
    val enabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class DisappearingTimer(val key: String, val label: String, val durationMs: Long) {
    OFF("off", "Off", 0L),
    HOUR_1("1h", "1 Hour", 3_600_000L),
    HOURS_24("24h", "24 Hours", 86_400_000L),
    DAYS_7("7d", "7 Days", 604_800_000L);

    companion object {
        fun fromKey(key: String?): DisappearingTimer =
            entries.firstOrNull { it.key == key } ?: OFF
    }
}

const val VIEW_ONCE_MEDIA_MARKER = 1L
const val DISAPPEARING_EPOCH_THRESHOLD_MS = 1_000_000_000_000L

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val authorUid: String = "",
    val senderId: String = "",
    val memberUids: List<String> = emptyList(),
    val type: String = MessageType.TEXT.name,
    val text: String = "",
    val mediaPayload: String = "",
    val mediaDurationMs: Long = 0L,
    val replyToId: String = "",
    val reactions: Map<String, String> = emptyMap(),
    val pollVotes: Map<String, String> = emptyMap(),
    val pollClosed: Boolean = false,
    val starredBy: List<String> = emptyList(),
    val hiddenFor: List<String> = emptyList(),
    val deleted: Boolean = false,
    val edited: Boolean = false,
    val clientTimeMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val isPendingSync: Boolean = false
) {
    fun resolvedType(): MessageType = MessageType.fromRaw(type)

    fun isViewOncePhoto(): Boolean =
        resolvedType() == MessageType.IMAGE && mediaDurationMs == VIEW_ONCE_MEDIA_MARKER

    fun disappearingExpireAtMs(): Long? =
        if (resolvedType() != MessageType.AUDIO &&
            resolvedType() != MessageType.SYSTEM &&
            mediaDurationMs > DISAPPEARING_EPOCH_THRESHOLD_MS
        ) {
            mediaDurationMs
        } else null

    fun isExpiredAt(nowMs: Long = System.currentTimeMillis()): Boolean =
        disappearingExpireAtMs()?.let { nowMs >= it } == true

    fun parsePoll(): PollData? =
        if (resolvedType() == MessageType.POLL) parsePollPayload(text) else null

    fun votesForOption(index: Int): List<String> =
        pollVotes.entries.mapNotNull { (uid, raw) ->
            val selected = raw.split(",").mapNotNull { it.trim().toIntOrNull() }
            if (index in selected) uid else null
        }

    fun mySelectedOptions(myUid: String): Set<Int> =
        pollVotes[myUid]?.split(",")?.mapNotNull { it.trim().toIntOrNull() }?.toSet() ?: emptySet()

    fun previewText(): String = when {
        deleted -> "Deleted message"
        resolvedType() == MessageType.SYSTEM -> text
        resolvedType() == MessageType.POLL -> "📊 ${parsePoll()?.question ?: "Poll"}"
        isViewOncePhoto() -> "View-once photo"
        resolvedType() == MessageType.IMAGE -> if (text.isNotBlank()) "📷 $text" else "Photo"
        resolvedType() == MessageType.AUDIO -> "Voice message"
        else -> text
    }
}

enum class CallType {
    AUDIO, VIDEO;

    companion object {
        fun fromRaw(raw: String?): CallType =
            entries.firstOrNull { it.name == raw } ?: AUDIO
    }
}

enum class CallScope {
    DM, GROUP;

    companion object {
        fun fromRaw(raw: String?): CallScope =
            entries.firstOrNull { it.name == raw } ?: DM
    }
}

enum class CallStatus {
    RINGING, ACCEPTED, DECLINED, ENDED, MISSED;

    companion object {
        fun fromRaw(raw: String?): CallStatus =
            entries.firstOrNull { it.name == raw } ?: ENDED
    }
}

@Keep
@IgnoreExtraProperties
data class CallSession(
    @DocumentId val id: String = "",
    val roomId: String = "",
    val callerId: String = "",
    val calleeId: String = "",
    val callScope: String = CallScope.DM.name,
    val groupName: String = "",
    val memberUids: List<String> = emptyList(),
    val activeParticipantUids: List<String> = emptyList(),
    val callerName: String = "",
    val callerAvatarBase64: String = "",
    val calleeName: String = "",
    val calleeAvatarBase64: String = "",
    val channelName: String = "",
    val callType: String = CallType.AUDIO.name,
    val status: String = CallStatus.RINGING.name,
    val ringedAtMs: Long = 0L,
    val answeredAtMs: Long = 0L,
    val endedAtMs: Long = 0L,
    val startedClientMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedType(): CallType = CallType.fromRaw(callType)
    fun resolvedScope(): CallScope = CallScope.fromRaw(callScope)
    fun resolvedStatus(): CallStatus = CallStatus.fromRaw(status)
    fun isGroupCall(): Boolean = resolvedScope() == CallScope.GROUP
    fun isTerminal(): Boolean = resolvedStatus() in setOf(CallStatus.DECLINED, CallStatus.ENDED, CallStatus.MISSED)
}

object SharedIntentHandler {
    private val _incomingSharedText = MutableStateFlow<String?>(null)
    val incomingSharedText: StateFlow<String?> = _incomingSharedText.asStateFlow()

    private val _pendingNotificationRoomId = MutableStateFlow<String?>(null)
    val pendingNotificationRoomId: StateFlow<String?> = _pendingNotificationRoomId.asStateFlow()

    private val _pendingCallAction = MutableStateFlow<Pair<String, String>?>(null)
    val pendingCallAction: StateFlow<Pair<String, String>?> = _pendingCallAction.asStateFlow()

    private val _pendingIncomingCallId = MutableStateFlow<String?>(null)
    val pendingIncomingCallId: StateFlow<String?> = _pendingIncomingCallId.asStateFlow()

    fun emitShare(text: String) {
        val trimmed = text.trim()
        if (trimmed.isNotBlank()) {
            _incomingSharedText.value = trimmed
        }
    }

    fun consumeShare() {
        _incomingSharedText.value = null
    }

    fun emitOpenRoom(roomId: String?) {
        val trimmed = roomId?.trim().orEmpty()
        if (trimmed.isNotBlank()) {
            _pendingNotificationRoomId.value = trimmed
        }
    }

    fun consumeOpenRoom() {
        _pendingNotificationRoomId.value = null
    }

    fun emitCallAction(callId: String?, action: String?) {
        val cleanId = callId?.trim().orEmpty()
        val cleanAction = action?.trim().orEmpty()
        if (cleanId.isNotBlank() && cleanAction.isNotBlank()) {
            _pendingCallAction.value = cleanId to cleanAction
        }
    }

    fun consumeCallAction() {
        _pendingCallAction.value = null
    }

    fun emitIncomingCall(callId: String?) {
        val cleanId = callId?.trim().orEmpty()
        if (cleanId.isNotBlank()) {
            _pendingIncomingCallId.value = cleanId
        }
    }

    fun consumeIncomingCall() {
        _pendingIncomingCallId.value = null
    }
}

fun normalizePhoneToE164(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    var digits = trimmed.filter { it.isDigit() }
    if (digits.isEmpty()) return null
    if (digits.startsWith("00") && digits.length > 7) {
        digits = digits.drop(2)
    }
    if (digits.startsWith("01") && digits.length == 11) {
        digits = "88$digits"
    } else if (digits.startsWith("1") && digits.length == 10) {
        digits = "880$digits"
    }
    if (digits.length !in 7..15) return null
    return "+$digits"
}

fun phoneToPhoneKey(rawOrE164: String): String {
    val normalized = normalizePhoneToE164(rawOrE164)
    return (normalized ?: rawOrE164).filter { it.isDigit() }.take(20)
}

fun phoneToAuthEmail(e164Phone: String): String {
    val digits = e164Phone.filter { it.isDigit() }
    return "$digits@mewchat.app"
}

fun authEmailToE164(email: String?): String {
    val clean = email?.trim()?.lowercase().orEmpty()
    if (!clean.endsWith("@mewchat.app")) return ""
    val digits = clean.substringBefore("@mewchat.app").filter { it.isDigit() }
    return if (digits.isNotEmpty()) "+$digits" else ""
}

fun directRoomIdFor(uidA: String, uidB: String): String {
    val sorted = listOf(uidA.trim(), uidB.trim()).sorted()
    return "dm_${sorted[0]}_${sorted[1]}"
}

fun newGroupRoomId(): String =
    "grp_" + java.util.UUID.randomUUID().toString().replace("-", "").take(18)

fun generateInviteCode(): String {
    val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    val suffix = buildString(12) {
        val rnd = java.security.SecureRandom()
        repeat(12) { append(chars[rnd.nextInt(chars.length)]) }
    }
    return "MEW-$suffix"
}
