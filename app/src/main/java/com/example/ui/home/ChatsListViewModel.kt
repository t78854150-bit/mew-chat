package com.example.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.E2eeCryptoManager
import com.example.data.ChatRepository
import com.example.data.ChatRoom
import com.example.data.DisappearingTimer
import com.example.data.LocalPreferencesRepository
import com.example.data.LocalSettings
import com.example.data.PhoneDirectoryEntry
import com.example.data.RoomMember
import com.example.data.UiState
import com.example.data.UserAccount
import com.example.data.normalizePhoneToE164
import com.example.media.ChatSoundPlayer
import com.example.media.MediaUtils
import com.example.notifications.MewListenerService
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.L10n
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ChatListItem(
    val room: ChatRoom,
    val partnerUid: String,
    val partnerName: String,
    val partnerPhone: String,
    val partnerAvatarBase64: String,
    val partnerOnline: Boolean,
    val partnerTyping: Boolean,
    val lastSeenMs: Long,
    val lastMessagePreview: String,
    val lastMessageTimeMs: Long,
    val lastMessageIsMine: Boolean,
    val lastMessageDelivered: Boolean,
    val lastMessageRead: Boolean,
    val hasUnread: Boolean
)

sealed interface PhoneSearchState {
    data object Idle : PhoneSearchState
    data object Searching : PhoneSearchState
    data class Found(val entry: PhoneDirectoryEntry, val isSelf: Boolean) : PhoneSearchState
    data class NotFound(val formattedPhone: String) : PhoneSearchState
    data class Error(val message: String) : PhoneSearchState
}

class ChatsListViewModel(
    private val chatRepo: ChatRepository,
    private val prefsRepo: LocalPreferencesRepository,
    private val appContext: Context,
    val currentUserId: String,
    val userAccountFlow: StateFlow<UserAccount?>
) : ViewModel() {

    private val soundPlayer = ChatSoundPlayer(appContext)
    private val retryTrigger = MutableStateFlow(0)

    val localSettings: StateFlow<LocalSettings> = prefsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LocalSettings())

    val knownContactsFlow: StateFlow<List<PhoneDirectoryEntry>> = prefsRepo.knownContactsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _phoneSearchState = MutableStateFlow<PhoneSearchState>(PhoneSearchState.Idle)
    val phoneSearchState: StateFlow<PhoneSearchState> = _phoneSearchState.asStateFlow()

    private val _isOpeningChat = MutableStateFlow(false)
    val isOpeningChat: StateFlow<Boolean> = _isOpeningChat.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    @Suppress("OPT_IN_USAGE")
    val chatItemsState: StateFlow<UiState<List<ChatListItem>>> = retryTrigger.flatMapLatest {
        chatRepo.observeUserRooms(currentUserId)
            .flatMapLatest { rooms ->
                if (rooms.isEmpty()) {
                    flowOf(UiState.Success(emptyList()))
                } else {
                    val roomFlows: List<Flow<ChatListItem>> = rooms.map { room ->
                        val partnerUid = room.memberUids.firstOrNull { it != currentUserId }.orEmpty()
                        val partnerFlow = if (partnerUid.isNotBlank()) {
                            chatRepo.observeMember(room.id, partnerUid, currentUserId).catch { emit(null) }
                        } else {
                            flowOf(null)
                        }
                        val myMemberFlow = chatRepo.observeMember(room.id, currentUserId, currentUserId)
                            .catch { emit(null) }

                        combine(partnerFlow, myMemberFlow) { partner, me ->
                            buildChatListItem(room, partnerUid, partner, me)
                        }
                    }
                    combine(roomFlows) { array ->
                        UiState.Success(
                            array.toList().sortedByDescending { it.lastMessageTimeMs }
                        ) as UiState<List<ChatListItem>>
                    }
                }
            }
            .catch { err ->
                emit(UiState.Error(err.localizedMessage ?: "Couldn't load conversations"))
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private fun buildChatListItem(
        room: ChatRoom,
        partnerUid: String,
        partner: RoomMember?,
        me: RoomMember?
    ): ChatListItem {
        val partnerPub = partner?.e2eePublicKey.orEmpty()
        val roomKey = if (partnerPub.isNotBlank()) {
            val myId = E2eeCryptoManager.getOrCreateLocalIdentity(appContext, currentUserId)
            E2eeCryptoManager.deriveRoomSecretKey(currentUserId, myId.privateKey, partnerPub, room.id)
        } else null

        val decryptedSummary = when {
            room.lastMessageCipher.isBlank() -> "Tap to send an encrypted message"
            else -> E2eeCryptoManager.decryptText(room.lastMessageCipher, roomKey, room.id)
        }

        val lastTs = room.lastMessageTimeMs
        val isMine = room.lastMessageSenderId == currentUserId
        val hasUnread = !isMine &&
            room.lastMessageSenderId.isNotBlank() &&
            lastTs > (me?.readMs ?: 0L)

        val isDelivered = isMine && partner != null && partner.deliveredMs >= lastTs
        val isRead = isMine && partner != null && partner.sendReadReceipts && partner.readMs >= lastTs

        return ChatListItem(
            room = room,
            partnerUid = partnerUid,
            partnerName = partner?.displayName?.ifBlank { partner.phoneLabel } ?: "Mew Friend",
            partnerPhone = partner?.phoneLabel.orEmpty(),
            partnerAvatarBase64 = partner?.avatarBase64.orEmpty(),
            partnerOnline = partner?.online == true,
            partnerTyping = partner?.typing == true,
            lastSeenMs = partner?.lastSeenMs ?: 0L,
            lastMessagePreview = decryptedSummary,
            lastMessageTimeMs = lastTs,
            lastMessageIsMine = isMine,
            lastMessageDelivered = isDelivered,
            lastMessageRead = isRead,
            hasUnread = hasUnread
        )
    }

    fun retryLoadChats() {
        retryTrigger.value += 1
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun searchDirectoryByPhone(rawPhone: String) {
        val trimmed = rawPhone.trim()
        if (trimmed.isEmpty()) {
            _phoneSearchState.value = PhoneSearchState.Error("Enter your friend's phone number.")
            return
        }
        val normalized = normalizePhoneToE164(trimmed)
        if (normalized == null) {
            _phoneSearchState.value = PhoneSearchState.Error("Invalid phone number format (e.g. 017XXXXXXXX).")
            return
        }
        _phoneSearchState.value = PhoneSearchState.Searching
        viewModelScope.launch {
            chatRepo.findUserByPhone(normalized)
                .onSuccess { entry ->
                    _phoneSearchState.value = if (entry == null) {
                        PhoneSearchState.NotFound(normalized)
                    } else {
                        PhoneSearchState.Found(entry = entry, isSelf = entry.userId == currentUserId)
                    }
                }
                .onFailure { err ->
                    _phoneSearchState.value = PhoneSearchState.Error(err.localizedMessage ?: "Search failed")
                }
        }
    }

    fun clearPhoneSearch() {
        _phoneSearchState.value = PhoneSearchState.Idle
    }

    fun openOrCreateChatWith(partner: PhoneDirectoryEntry, onOpened: (String) -> Unit) {
        val myAcc = userAccountFlow.value
        if (myAcc == null) {
            showToast("Account is still loading…")
            return
        }
        if (_isOpeningChat.value) return
        _isOpeningChat.value = true
        viewModelScope.launch {
            chatRepo.openOrCreateDirectRoom(partner, myAcc)
                .onSuccess { roomId ->
                    _isOpeningChat.value = false
                    onOpened(roomId)
                }
                .onFailure { err ->
                    _isOpeningChat.value = false
                    showToast(err.localizedMessage ?: "Couldn't open encrypted chat")
                }
        }
    }

    fun saveOwnProfile(displayName: String, avatarUri: Uri? = null) {
        viewModelScope.launch {
            val avatarB64 = if (avatarUri != null) {
                showToast("Updating photo…")
                MediaUtils.compressUriToBase64(appContext, avatarUri, maxDimension = 256, maxBytes = 75_000)
            } else null
            chatRepo.updateGlobalProfile(displayName, avatarB64)
                .onSuccess { showToast(if (avatarUri != null) "Photo updated" else "Profile saved") }
                .onFailure { showToast(it.localizedMessage ?: "Couldn't save profile") }
        }
    }

    fun saveOwnProfileBitmap(displayName: String, bitmap: Bitmap) {
        viewModelScope.launch {
            showToast("Updating photo…")
            val avatarB64 = MediaUtils.compressBitmapToBase64(bitmap, maxDimension = 256, maxBytes = 75_000)
            chatRepo.updateGlobalProfile(displayName, avatarB64)
                .onSuccess { showToast("Profile photo updated") }
                .onFailure { showToast(it.localizedMessage ?: "Couldn't update photo") }
        }
    }

    fun updateGlobalReadReceipts(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setSendReadReceipts(enabled)
            chatRepo.updateAllReadReceiptsSetting(enabled)
                .onSuccess { showToast(if (enabled) "Read receipts on" else "Read receipts off") }
                .onFailure { showToast("Couldn't update read receipts") }
        }
    }

    fun setAppTheme(theme: AppThemeStyle) {
        viewModelScope.launch {
            prefsRepo.setAppTheme(theme)
            val msg = L10n.t(
                localSettings.value.appLanguage,
                "Theme changed to ${theme.label}",
                "থিম পরিবর্তন হয়েছে: ${theme.label}"
            )
            showToast(msg)
        }
    }

    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            prefsRepo.setAppLanguage(language)
            showToast(
                if (language == AppLanguage.BENGALI) "ভাষা বাংলা নির্ধারিত হয়েছে"
                else "Language set to English"
            )
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setNotificationsEnabled(enabled)
            MewListenerService.syncState(appContext, enabled && localSettings.value.instantNotifications)
            showToast(if (enabled) "Notifications turned on" else "Notifications turned off")
        }
    }

    fun setInstantNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setInstantNotifications(enabled)
            MewListenerService.syncState(appContext, enabled && localSettings.value.notificationsEnabled)
            showToast(if (enabled) "Always-On Instant Alerts enabled" else "Always-On Instant Alerts disabled")
        }
    }

    fun setDiscreetNotifications(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setDiscreetNotifications(enabled)
            showToast(if (enabled) "Discreet preview on" else "Discreet preview off")
        }
    }

    fun setBiometricLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setBiometricLockEnabled(enabled)
            showToast(if (enabled) "Biometric unlock enabled" else "Biometric unlock disabled")
        }
    }

    fun setChatSoundsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setChatSoundsEnabled(enabled)
            if (enabled) {
                soundPlayer.playSent()
            }
            showToast(if (enabled) "Chat sounds on" else "Chat sounds off")
        }
    }

    fun setDisappearingTimer(timer: DisappearingTimer) {
        viewModelScope.launch {
            prefsRepo.setDisappearingTimer(timer)
            showToast(
                if (timer == DisappearingTimer.OFF) "Disappearing messages turned off"
                else "New messages will disappear after ${timer.label}"
            )
        }
    }

    fun disableAppLock() {
        viewModelScope.launch {
            prefsRepo.clearPin()
            showToast("App lock turned off")
        }
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        soundPlayer.release()
    }
}
