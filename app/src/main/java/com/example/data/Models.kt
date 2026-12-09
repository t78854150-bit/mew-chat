package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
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

enum class MessageType {
    TEXT, IMAGE, AUDIO;

    companion object {
        fun fromRaw(raw: String?): MessageType =
            entries.firstOrNull { it.name == raw } ?: TEXT
    }
}

enum class MemoryCategory(val key: String, val labelBn: String) {
    ABOUT("about", "About"),
    LIKE("like", "Likes"),
    DISLIKE("dislike", "Dislikes"),
    WISH("wish", "Wishes"),
    DREAM("dream", "Dreams"),
    ROUTINE("routine", "Routine & Schedule"),
    CALL("call", "Nicknames"),
    STYLE("style", "Chat Style"),
    OTHER("other", "Other");

    companion object {
        fun fromKey(key: String?): MemoryCategory =
            entries.firstOrNull { it.key == key } ?: OTHER
    }
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val phoneLabel: String = "",
    val activeRoomId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MemoryItem(
    @DocumentId val id: String = "",
    val category: String = "other",
    val text: String = "",
    val createdBy: String = "USER",
    val privateItem: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MemoryMeta(
    @DocumentId val id: String = "",
    val learnEnabled: Boolean = true,
    val lastLearnedEpochMs: Long = 0L,
    val lastRunEpochMs: Long = 0L,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatRoom(
    @DocumentId val id: String = "",
    val creatorId: String = "",
    val memberUids: List<String> = emptyList(),
    val pinnedMessageId: String = "",
    val blockedBy: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoomMember(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val phoneLabel: String = "",
    val avatarBase64: String = "",
    val online: Boolean = false,
    val typing: Boolean = false,
    val lastSeenMs: Long = 0L,
    val deliveredMs: Long = 0L,
    val readMs: Long = 0L,
    val sendReadReceipts: Boolean = true,
    val autoReplyEnabled: Boolean = false,
    val autoReplyAiEnabled: Boolean = false,
    val autoReplyText: String = DEFAULT_AUTO_REPLY_TEXT,
    val publicMemoryCard: String = "",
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
    val starredBy: List<String> = emptyList(),
    val hiddenFor: List<String> = emptyList(),
    val deleted: Boolean = false,
    val edited: Boolean = false,
    val autoReply: Boolean = false,
    val clientTimeMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedType(): MessageType = MessageType.fromRaw(type)

    fun isViewOncePhoto(): Boolean =
        resolvedType() == MessageType.IMAGE && mediaDurationMs == VIEW_ONCE_MEDIA_MARKER

    fun disappearingExpireAtMs(): Long? =
        if (resolvedType() != MessageType.AUDIO && mediaDurationMs > DISAPPEARING_EPOCH_THRESHOLD_MS) {
            mediaDurationMs
        } else null

    fun isExpiredAt(nowMs: Long = System.currentTimeMillis()): Boolean =
        disappearingExpireAtMs()?.let { nowMs >= it } == true

    fun previewText(): String = when {
        deleted -> "Deleted message"
        isViewOncePhoto() -> "View-once photo"
        resolvedType() == MessageType.IMAGE -> if (text.isNotBlank()) "📷 $text" else "Photo"
        resolvedType() == MessageType.AUDIO -> "Voice message"
        else -> text
    }
}

const val DEFAULT_AUTO_REPLY_TEXT = "I'm offline right now, I'll reply when I'm back."
const val FIXED_PAIR_ROOM_ID = "mew_pair_8801703272675_8801708789802"
val ALLOWED_E164_PHONES = setOf("+8801708789802", "+8801703272675")
val ALLOWED_AUTH_EMAILS = setOf("8801708789802@mewchat.app", "8801703272675@mewchat.app")

object SharedIntentHandler {
    private val _incomingSharedText = MutableStateFlow<String?>(null)
    val incomingSharedText: StateFlow<String?> = _incomingSharedText.asStateFlow()

    fun emitShare(text: String) {
        val trimmed = text.trim()
        if (trimmed.isNotBlank()) {
            _incomingSharedText.value = trimmed
        }
    }

    fun consumeShare() {
        _incomingSharedText.value = null
    }
}

fun normalizeBanglaPhoneToE164(raw: String): String? {
    var digits = raw.filter { it.isDigit() }
    if (digits.isEmpty()) return null
    if (digits.startsWith("0")) digits = "88$digits"
    if (digits.length == 10 && digits.startsWith("1")) digits = "880$digits"
    val e164 = "+$digits"
    return e164.takeIf { it.length in 11..15 }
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

