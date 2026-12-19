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
import com.example.data.GroupInvite
import com.example.data.LocalPreferencesRepository
import com.example.data.LocalSettings
import com.example.data.MessageType
import com.example.data.PhoneDirectoryEntry
import com.example.data.RoomMember
import com.example.data.UiState
import com.example.data.UserAccount
import com.example.data.normalizePhoneToE164
import com.example.gamezone.LudoInviteCodec
import com.example.gamezone.fps.FpsInviteCodec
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
import kotlinx.coroutines.flow.distinctUntilChanged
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
    val hasUnread: Boolean,
    val isGroup: Boolean = false,
    val memberCount: Int = 2,
    val isMuted: Boolean = false,
    val typingNames: List<String> = emptyList(),
    val lastSenderPrefix: String = "",
    val members: List<RoomMember> = emptyList()
)

sealed interface PhoneSearchState {
    data object Idle : PhoneSearchState
    data object Searching : PhoneSearchState
    data class Found(val entry: PhoneDirectoryEntry, val isSelf: Boolean) : PhoneSearchState
    data class NotFound(val formattedPhone: String) : PhoneSearchState
    data class Error(val message: String) : PhoneSearchState
}

sealed interface InviteLookupState {
    data object Idle : InviteLookupState
    data object Searching : InviteLookupState
    data class Found(val invite: GroupInvite, val alreadyMember: Boolean) : InviteLookupState
    data class NotFound(val code: String) : InviteLookupState
    data class Error(val message: String) : InviteLookupState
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

    private val _inviteLookupState = MutableStateFlow<InviteLookupState>(InviteLookupState.Idle)
    val inviteLookupState: StateFlow<InviteLookupState> = _inviteLookupState.asStateFlow()

    private val _isOpeningChat = MutableStateFlow(false)
    val isOpeningChat: StateFlow<Boolean> = _isOpeningChat.asStateFlow()

    private val _isCreatingGroup = MutableStateFlow(false)
    val isCreatingGroup: StateFlow<Boolean> = _isCreatingGroup.asStateFlow()

    private val _isJoiningGroup = MutableStateFlow(false)
    val isJoiningGroup: StateFlow<Boolean> = _isJoiningGroup.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val mutedRoomIdsFlow: Flow<Set<String>> = localSettings
        .map { it.mutedRoomIds }
        .distinctUntilChanged()

    @Suppress("OPT_IN_USAGE")
    val chatItemsState: StateFlow<UiState<List<ChatListItem>>> = retryTrigger.flatMapLatest {
        chatRepo.observeUserRooms(currentUserId)
            .flatMapLatest { rooms ->
                if (rooms.isEmpty()) {
                    flowOf(UiState.Success(emptyList()))
                } else {
                    val roomFlows: List<Flow<ChatListItem>> = rooms.map { room ->
                        val membersFlow = chatRepo.observeRoomMembers(room.id, currentUserId)
                            .catch { emit(emptyList()) }
                        combine(membersFlow, mutedRoomIdsFlow) { members, mutedIds ->
                            buildChatListItem(
                                room = room,
                                members = members,
                                isMuted = room.id in mutedIds
                            )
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
        members: List<RoomMember>,
        isMuted: Boolean
    ): ChatListItem {
        val isGroup = room.isGroupRoom()
        val me = members.firstOrNull { it.userId == currentUserId }
        val others = members.filter { it.userId != currentUserId }
        val partner = if (!isGroup) others.firstOrNull() else null
        val partnerUid = if (!isGroup) {
            partner?.userId ?: room.memberUids.firstOrNull { it != currentUserId }.orEmpty()
        } else {
            room.id
        }

        val roomKey = chatRepo.resolveRoomKey(room, members, currentUserId)
        val rawSummary = when {
            room.lastMessageCipher.isBlank() -> {
                if (isGroup) "Group created • Tap to chat"
                else "Tap to send an encrypted message"
            }
            roomKey == null -> "Encrypted message"
            else -> E2eeCryptoManager.decryptText(room.lastMessageCipher, roomKey, room.id)
        }
        val decryptedSummary = when {
            LudoInviteCodec.parse(rawSummary) != null -> "Ludo Royal Game Invite"
            FpsInviteCodec.parse(rawSummary) != null -> "Strike Zone 3D FPS Invite"
            else -> rawSummary
        }

        val lastTs = room.lastMessageTimeMs
        val isMine = room.lastMessageSenderId == currentUserId
        val hasUnread = !isMine &&
            room.lastMessageSenderId.isNotBlank() &&
            lastTs > (me?.readMs ?: 0L)

        val isDelivered = if (!isGroup) {
            isMine && partner != null && partner.deliveredMs >= lastTs
        } else {
            isMine && others.isNotEmpty() && others.any { it.deliveredMs >= lastTs }
        }
        val isRead = if (!isGroup) {
            isMine && partner != null && partner.sendReadReceipts && partner.readMs >= lastTs
        } else {
            val receiptOthers = others.filter { it.sendReadReceipts }
            isMine && receiptOthers.isNotEmpty() && receiptOthers.all { it.readMs >= lastTs }
        }

        val typingNames = others.filter { it.typing }.map {
            it.displayName.ifBlank { it.phoneLabel.ifBlank { "Member" } }
        }

        val lastSenderPrefix = if (isGroup &&
            room.lastMessageSenderId.isNotBlank() &&
            room.lastMessageType != MessageType.SYSTEM.name &&
            room.lastMessageCipher.isNotBlank()
        ) {
            if (isMine) "You: "
            else {
                val sender = members.firstOrNull { it.userId == room.lastMessageSenderId }
                val sName = sender?.displayName?.ifBlank { sender.phoneLabel }.orEmpty()
                if (sName.isNotBlank()) "${sName.substringBefore(' ')}: " else ""
            }
        } else ""

        val title = if (isGroup) {
            room.groupName.ifBlank { "Mew Group" }
        } else {
            partner?.displayName?.ifBlank { partner.phoneLabel } ?: "Mew Friend"
        }

        val avatarB64 = if (isGroup) room.groupAvatarBase64 else partner?.avatarBase64.orEmpty()

        return ChatListItem(
            room = room,
            partnerUid = partnerUid,
            partnerName = title,
            partnerPhone = if (isGroup) "${room.memberUids.size.coerceAtLeast(members.size)} members" else partner?.phoneLabel.orEmpty(),
            partnerAvatarBase64 = avatarB64,
            partnerOnline = if (isGroup) others.any { it.online } else partner?.online == true,
            partnerTyping = typingNames.isNotEmpty(),
            lastSeenMs = partner?.lastSeenMs ?: 0L,
            lastMessagePreview = decryptedSummary,
            lastMessageTimeMs = lastTs,
            lastMessageIsMine = isMine,
            lastMessageDelivered = isDelivered,
            lastMessageRead = isRead,
            hasUnread = hasUnread,
            isGroup = isGroup,
            memberCount = room.memberUids.size.coerceAtLeast(members.size),
            isMuted = isMuted,
            typingNames = typingNames,
            lastSenderPrefix = lastSenderPrefix,
            members = members
        )
    }

    fun retryLoadChats() {
        retryTrigger.value += 1
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun toggleRoomMuted(roomId: String, currentlyMuted: Boolean) {
        viewModelScope.launch {
            prefsRepo.setRoomMuted(roomId, !currentlyMuted)
            showToast(
                if (!currentlyMuted) {
                    L10n.t(localSettings.value.appLanguage, "Chat muted", "চ্যাট মিউট করা হয়েছে")
                } else {
                    L10n.t(localSettings.value.appLanguage, "Chat unmuted", "মিউট বন্ধ করা হয়েছে")
                }
            )
        }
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

    fun lookupGroupInvite(rawCode: String) {
        val trimmed = rawCode.trim().uppercase()
        if (trimmed.isEmpty()) {
            _inviteLookupState.value = InviteLookupState.Error("Enter a group invite code.")
            return
        }
        _inviteLookupState.value = InviteLookupState.Searching
        viewModelScope.launch {
            chatRepo.fetchGroupInvitePreview(trimmed)
                .onSuccess { invite ->
                    if (invite == null) {
                        _inviteLookupState.value = InviteLookupState.NotFound(trimmed)
                    } else {
                        val currentItems = (chatItemsState.value as? UiState.Success)?.data.orEmpty()
                        val alreadyIn = currentItems.any { it.room.id == invite.roomId }
                        _inviteLookupState.value = InviteLookupState.Found(invite, alreadyMember = alreadyIn)
                    }
                }
                .onFailure { err ->
                    _inviteLookupState.value = InviteLookupState.Error(
                        err.localizedMessage ?: "Couldn't verify invite code"
                    )
                }
        }
    }

    fun clearInviteLookup() {
        _inviteLookupState.value = InviteLookupState.Idle
    }

    fun joinGroupByInvite(invite: GroupInvite, onJoined: (String) -> Unit) {
        val myAcc = userAccountFlow.value
        if (myAcc == null) {
            showToast("Account is still loading…")
            return
        }
        if (_isJoiningGroup.value) return
        _isJoiningGroup.value = true
        viewModelScope.launch {
            chatRepo.joinGroupViaInvite(invite, myAcc)
                .onSuccess { roomId ->
                    _isJoiningGroup.value = false
                    clearInviteLookup()
                    showToast(
                        L10n.t(
                            localSettings.value.appLanguage,
                            "Joined ${invite.groupName}",
                            "${invite.groupName} গ্রুপে যোগ দিয়েছেন"
                        )
                    )
                    onJoined(roomId)
                }
                .onFailure { err ->
                    _isJoiningGroup.value = false
                    showToast(err.localizedMessage ?: "Couldn't join group")
                }
        }
    }

    fun createGroup(
        groupName: String,
        groupDescription: String,
        avatarUri: Uri?,
        selectedMembers: List<PhoneDirectoryEntry>,
        onlyAdminsCanMessage: Boolean,
        onlyAdminsCanEditInfo: Boolean,
        onlyAdminsCanAddMembers: Boolean,
        enableInviteLink: Boolean,
        onCreated: (String) -> Unit
    ) {
        val myAcc = userAccountFlow.value
        if (myAcc == null) {
            showToast("Account is still loading…")
            return
        }
        if (_isCreatingGroup.value) return
        _isCreatingGroup.value = true
        viewModelScope.launch {
            val avatarB64 = if (avatarUri != null) {
                MediaUtils.compressUriToBase64(appContext, avatarUri, maxDimension = 256, maxBytes = 75_000).orEmpty()
            } else ""
            chatRepo.createGroupRoom(
                groupName = groupName,
                groupDescription = groupDescription,
                groupAvatarBase64 = avatarB64,
                selectedMembers = selectedMembers,
                myAccount = myAcc,
                onlyAdminsCanMessage = onlyAdminsCanMessage,
                onlyAdminsCanEditInfo = onlyAdminsCanEditInfo,
                onlyAdminsCanAddMembers = onlyAdminsCanAddMembers,
                enableInviteLink = enableInviteLink
            ).onSuccess { roomId ->
                _isCreatingGroup.value = false
                showToast(
                    L10n.t(
                        localSettings.value.appLanguage,
                        "Group created!",
                        "গ্রুপ তৈরি হয়েছে!"
                    )
                )
                onCreated(roomId)
            }.onFailure { err ->
                _isCreatingGroup.value = false
                showToast(err.localizedMessage ?: "Couldn't create group")
            }
        }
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

    fun setGameSoundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setGameSoundEnabled(enabled)
        }
    }

    fun sendLudoInviteToRoom(
        roomId: String,
        memberUids: List<String>,
        gameId: String,
        playerCount: Int
    ) {
        viewModelScope.launch {
            val chatList = (chatItemsState.value as? UiState.Success)?.data.orEmpty()
            val item = chatList.firstOrNull { it.room.id == roomId } ?: run {
                showToast("Chat room not ready")
                return@launch
            }
            val roomKey = chatRepo.resolveRoomKey(item.room, item.members, currentUserId)
            if (roomKey == null) {
                showToast("Waiting for security key…")
                return@launch
            }
            val hostName = userAccountFlow.value?.displayName?.ifBlank { null } ?: "Friend"
            val payload = LudoInviteCodec.encode(gameId, hostName, playerCount)
            chatRepo.sendEncryptedMessage(
                roomId = roomId,
                memberUids = memberUids.ifEmpty { item.room.memberUids },
                roomKey = roomKey,
                type = MessageType.TEXT,
                plainText = payload,
                senderName = hostName
            ).onSuccess {
                showToast("Ludo invite sent!")
            }.onFailure {
                showToast(it.localizedMessage ?: "Couldn't send Ludo invite")
            }
        }
    }

    fun sendFpsInviteToRoom(
        roomId: String,
        memberUids: List<String>,
        fpsRoomId: String,
        teamSize: Int
    ) {
        viewModelScope.launch {
            val chatList = (chatItemsState.value as? UiState.Success)?.data.orEmpty()
            val item = chatList.firstOrNull { it.room.id == roomId } ?: run {
                showToast("Chat room not ready")
                return@launch
            }
            val roomKey = chatRepo.resolveRoomKey(item.room, item.members, currentUserId)
            if (roomKey == null) {
                showToast("Waiting for security key…")
                return@launch
            }
            val hostName = userAccountFlow.value?.displayName?.ifBlank { null } ?: "Friend"
            val payload = FpsInviteCodec.encode(fpsRoomId, hostName, teamSize)
            chatRepo.sendEncryptedMessage(
                roomId = roomId,
                memberUids = memberUids.ifEmpty { item.room.memberUids },
                roomKey = roomKey,
                type = MessageType.TEXT,
                plainText = payload,
                senderName = hostName
            ).onSuccess {
                showToast("Strike Zone 3D invite sent!")
            }.onFailure {
                showToast(it.localizedMessage ?: "Couldn't send FPS invite")
            }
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
