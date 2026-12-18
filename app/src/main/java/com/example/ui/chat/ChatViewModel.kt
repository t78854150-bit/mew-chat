package com.example.ui.chat

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.MewAiRepository
import com.example.crypto.E2eeCryptoManager
import com.example.data.ChatMessage
import com.example.data.ChatRepository
import com.example.data.ChatRoom
import com.example.data.LocalPreferencesRepository
import com.example.data.LocalSettings
import com.example.data.MessageType
import com.example.data.NetworkMonitor
import com.example.data.PhoneDirectoryEntry
import com.example.data.RoomMember
import com.example.data.SharedIntentHandler
import com.example.data.UiState
import com.example.data.UserAccount
import com.example.data.VIEW_ONCE_MEDIA_MARKER
import com.example.data.WorldInviteCodec
import com.example.data.normalizePhoneToE164
import com.example.data.phoneToPhoneKey
import com.example.data.serializePollPayload
import com.example.ui.home.PhoneSearchState
import com.example.media.ChatSoundPlayer
import com.example.media.LinkMetadataFetcher
import com.example.media.LinkPreviewData
import com.example.media.LinkUtils
import com.example.media.MediaUtils
import com.example.media.VoiceNotePlayer
import com.example.media.VoiceNoteRecorder
import com.example.notifications.AppVisibilityTracker
import com.example.notifications.NotificationHelper
import com.example.ui.media.PreparedPhotoSend
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.crypto.SecretKey

class ChatViewModel(
    private val chatRepo: ChatRepository,
    private val aiRepo: MewAiRepository,
    private val prefsRepo: LocalPreferencesRepository,
    private val appContext: Context,
    val currentUserId: String,
    val roomId: String,
    private val myAccountProvider: () -> UserAccount?
) : ViewModel() {

    private val voiceRecorder = VoiceNoteRecorder(appContext)
    private val voicePlayer = VoiceNotePlayer(appContext)
    private val soundPlayer = ChatSoundPlayer(appContext)

    private val connectionRetry = MutableStateFlow(0)
    private var didAutoRetryPermission = false

    private inline fun <T> unwrapUiState(crossinline block: () -> kotlinx.coroutines.flow.Flow<T>) =
        block()
            .map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w("ChatVM", "Stream failure", root)
                emit(UiState.Error(root.message ?: "Failed to sync data"))
            }

    @Suppress("OPT_IN_USAGE")
    val roomState: StateFlow<UiState<ChatRoom?>> = connectionRetry.flatMapLatest {
        unwrapUiState { chatRepo.observeRoom(roomId, currentUserId) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    @Suppress("OPT_IN_USAGE")
    val membersList: StateFlow<List<RoomMember>> = connectionRetry.flatMapLatest {
        chatRepo.observeRoomMembers(roomId, currentUserId)
            .catch { error ->
                val fse = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fse == null && error is CancellationException) throw error
                emit(emptyList())
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val membersMap: StateFlow<Map<String, RoomMember>> = membersList.map { list ->
        list.associateBy { it.userId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val myMember: StateFlow<RoomMember?> = membersList.map { list ->
        list.firstOrNull { it.userId == currentUserId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val partnerMember: StateFlow<RoomMember?> = combine(roomState, membersList) { state, members ->
        val room = (state as? UiState.Success)?.data
        if (room?.isGroupRoom() == true) null
        else members.firstOrNull { it.userId != currentUserId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val roomKey: StateFlow<SecretKey?> = combine(roomState, membersList) { state, members ->
        val room = (state as? UiState.Success)?.data ?: return@combine null
        chatRepo.resolveRoomKey(room, members, currentUserId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val safetyFingerprint: StateFlow<String> = partnerMember.map { partner ->
        val partnerPub = partner?.e2eePublicKey.orEmpty()
        if (partnerPub.isBlank()) return@map ""
        val myIdentity = E2eeCryptoManager.getOrCreateLocalIdentity(appContext, currentUserId)
        E2eeCryptoManager.computeSafetyFingerprint(myIdentity.publicKeyB64, partnerPub)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), "")

    @Suppress("OPT_IN_USAGE")
    private val rawMessagesState: StateFlow<UiState<List<ChatMessage>>> = connectionRetry.flatMapLatest {
        unwrapUiState { chatRepo.observeMessages(roomId, currentUserId) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val messagesState: StateFlow<UiState<List<ChatMessage>>> = combine(
        rawMessagesState,
        roomKey
    ) { state, key ->
        when (state) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> state
            is UiState.Success -> UiState.Success(
                state.data.map { msg -> decryptMessage(msg, key) }
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val localSettings: StateFlow<LocalSettings> = prefsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LocalSettings())

    val isMuted: StateFlow<Boolean> = localSettings
        .map { roomId in it.mutedRoomIds }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val knownContactsFlow: StateFlow<List<PhoneDirectoryEntry>> = prefsRepo.knownContactsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _groupBusy = MutableStateFlow(false)
    val groupBusy: StateFlow<Boolean> = _groupBusy.asStateFlow()

    private val _memberPhoneSearchState = MutableStateFlow<PhoneSearchState>(PhoneSearchState.Idle)
    val memberPhoneSearchState: StateFlow<PhoneSearchState> = _memberPhoneSearchState.asStateFlow()

    private val _composerText = MutableStateFlow("")
    val composerText: StateFlow<String> = _composerText.asStateFlow()

    private val _replyTo = MutableStateFlow<ChatMessage?>(null)
    val replyTo: StateFlow<ChatMessage?> = _replyTo.asStateFlow()

    private val _editingMessage = MutableStateFlow<ChatMessage?>(null)
    val editingMessage: StateFlow<ChatMessage?> = _editingMessage.asStateFlow()

    private val _aiResults = MutableStateFlow<Map<String, String>>(emptyMap())
    val aiResults: StateFlow<Map<String, String>> = _aiResults.asStateFlow()

    private val _aiBusyIds = MutableStateFlow<Set<String>>(emptySet())
    val aiBusyIds: StateFlow<Set<String>> = _aiBusyIds.asStateFlow()

    private val _replySuggestions = MutableStateFlow<List<String>>(emptyList())
    val replySuggestions: StateFlow<List<String>> = _replySuggestions.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _isRecordingPaused = MutableStateFlow(false)
    val isRecordingPaused: StateFlow<Boolean> = _isRecordingPaused.asStateFlow()

    private val _recordingElapsedMs = MutableStateFlow(0L)
    val recordingElapsedMs: StateFlow<Long> = _recordingElapsedMs.asStateFlow()

    private val _recordingAmplitudes = MutableStateFlow<List<Float>>(emptyList())
    val recordingAmplitudes: StateFlow<List<Float>> = _recordingAmplitudes.asStateFlow()

    private val _playingAudioId = MutableStateFlow<String?>(null)
    val playingAudioId: StateFlow<String?> = _playingAudioId.asStateFlow()

    private val _activeAudioId = MutableStateFlow<String?>(null)
    val activeAudioId: StateFlow<String?> = _activeAudioId.asStateFlow()

    private val _audioProgress = MutableStateFlow(0f)
    val audioProgress: StateFlow<Float> = _audioProgress.asStateFlow()

    private val _audioPositionMs = MutableStateFlow(0L)
    val audioPositionMs: StateFlow<Long> = _audioPositionMs.asStateFlow()

    private val _audioSpeed = MutableStateFlow(1f)
    val audioSpeed: StateFlow<Float> = _audioSpeed.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _composerLinkPreview = MutableStateFlow<LinkPreviewData?>(null)
    val composerLinkPreview: StateFlow<LinkPreviewData?> = _composerLinkPreview.asStateFlow()

    private val _composerPreviewUrl = MutableStateFlow<String?>(null)
    val composerPreviewUrl: StateFlow<String?> = _composerPreviewUrl.asStateFlow()

    private val _isFetchingLinkPreview = MutableStateFlow(false)
    val isFetchingLinkPreview: StateFlow<Boolean> = _isFetchingLinkPreview.asStateFlow()

    private val _linkPreviewCache = MutableStateFlow<Map<String, LinkPreviewData>>(emptyMap())
    val linkPreviewCache: StateFlow<Map<String, LinkPreviewData>> = _linkPreviewCache.asStateFlow()

    private var isAppForeground = true
    private var isChatScreenVisible = true
    private var typingJob: Job? = null
    private var recordMeterJob: Job? = null
    private var audioProgressJob: Job? = null
    private var linkFetchJob: Job? = null
    private var dismissedPreviewUrl: String? = null
    private val inflightLinkUrls = mutableSetOf<String>()
    private var lastPartnerTyping = false
    private val seenMessageIds = mutableSetOf<String>()
    private val cleanedExpiredIds = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            prefsRepo.setCachedRoomId(roomId)
            if (NetworkMonitor.isOnlineNow(appContext)) {
                val acc = myAccountProvider()
                if (acc != null && !roomId.startsWith("grp_")) {
                    chatRepo.verifyOrRepairDirectRoomMember(roomId, acc)
                }
                chatRepo.updatePresence(roomId, online = true, typing = false)
                val settings = prefsRepo.getSnapshot()
                if (myMember.value?.sendReadReceipts != settings.sendReadReceipts) {
                    chatRepo.updateReadReceiptsSetting(roomId, settings.sendReadReceipts)
                }
            }
        }
        observePermissionRecovery()
        observeIncomingSharedLinks()
        observeIncomingNotificationsAndReceipts()
        observePartnerTypingSound()
        startDisappearingCleanupLoop()
    }

    fun fallbackOwnAvatar(): String = myAccountProvider()?.avatarBase64.orEmpty()

    private fun decryptMessage(msg: ChatMessage, key: SecretKey?): ChatMessage {
        if (msg.deleted) return msg
        val type = msg.resolvedType()
        val decryptedText = if (msg.text.isNotBlank()) {
            E2eeCryptoManager.decryptText(msg.text, key, roomId)
        } else ""

        val decryptedPayload = when {
            msg.mediaPayload.isBlank() -> ""
            type == MessageType.TEXT -> E2eeCryptoManager.decryptText(msg.mediaPayload, key, roomId)
            type == MessageType.POLL || type == MessageType.SYSTEM -> ""
            else -> E2eeCryptoManager.decryptMediaBase64(msg.mediaPayload, key, roomId)
        }

        return msg.copy(
            text = decryptedText,
            mediaPayload = decryptedPayload
        )
    }

    private suspend fun resolveActiveRoomKey(): SecretKey? {
        roomKey.value?.let { return it }
        val room = (roomState.value as? UiState.Success)?.data ?: chatRepo.fetchRoomOnce(roomId) ?: return null
        val members = membersList.value.takeIf { it.isNotEmpty() } ?: chatRepo.fetchRoomMembersOnce(roomId)
        return chatRepo.resolveRoomKey(room, members, currentUserId)
    }

    private fun observePermissionRecovery() {
        viewModelScope.launch {
            rawMessagesState.collect { state ->
                if (state is UiState.Error &&
                    !didAutoRetryPermission &&
                    state.message.contains("PERMISSION_DENIED", ignoreCase = true)
                ) {
                    didAutoRetryPermission = true
                    delay(350L)
                    retryConnection()
                }
            }
        }
    }

    fun retryConnection() {
        viewModelScope.launch {
            val acc = myAccountProvider()
            if (acc != null && !roomId.startsWith("grp_")) {
                chatRepo.verifyOrRepairDirectRoomMember(roomId, acc)
            }
            connectionRetry.value += 1
            chatRepo.updatePresence(roomId, online = isAppForeground, typing = false)
        }
    }

    private fun observeIncomingSharedLinks() {
        viewModelScope.launch {
            SharedIntentHandler.incomingSharedText.collect { pending ->
                if (!pending.isNullOrBlank()) {
                    SharedIntentHandler.consumeShare()
                    dismissedPreviewUrl = null
                    _editingMessage.value = null
                    _composerText.value = pending
                    scheduleComposerLinkPreviewFetch(pending, immediate = true)
                }
            }
        }
    }

    private fun observeIncomingNotificationsAndReceipts() {
        viewModelScope.launch {
            combine(
                roomState,
                messagesState,
                membersList,
                localSettings
            ) { rState, msgState, members, settings ->
                Tuple4(rState, msgState, members, settings)
            }.collect { (rState, msgState, members, settings) ->
                val room = (rState as? UiState.Success)?.data
                val list = (msgState as? UiState.Success)?.data ?: return@collect
                val me = members.firstOrNull { it.userId == currentUserId }
                val memberById = members.associateBy { it.userId }
                val partner = if (room?.isGroupRoom() == true) null else members.firstOrNull { it.userId != currentUserId }

                if (seenMessageIds.isEmpty() && list.isNotEmpty()) {
                    seenMessageIds.addAll(list.map { it.id })
                    val maxTs = list.maxOfOrNull { it.clientTimeMs } ?: 0L
                    if (maxTs > 0L) {
                        NotificationHelper.markDispatchedUpTo(maxTs)
                        prefsRepo.updateLastNotifiedClientMs(maxTs)
                    }
                } else {
                    val freshFromPartner = list.filter { m ->
                        m.id !in seenMessageIds &&
                            m.senderId != currentUserId &&
                            !m.deleted &&
                            currentUserId !in m.hiddenFor
                    }
                    seenMessageIds.addAll(list.map { it.id })

                    if (freshFromPartner.isNotEmpty()) {
                        val maxFreshTs = freshFromPartner.maxOf { it.clientTimeMs }
                        val roomMuted = roomId in settings.mutedRoomIds
                        if (!roomMuted && !AppVisibilityTracker.isRoomActiveInForeground(roomId) && settings.notificationsEnabled) {
                            val isGroup = room?.isGroupRoom() == true
                            val latestSender = memberById[freshFromPartner.last().senderId]
                            NotificationHelper.showIncomingMessagesNotification(
                                context = appContext,
                                roomId = roomId,
                                myName = me?.displayName ?: "Me",
                                partnerName = latestSender?.displayName ?: partner?.displayName ?: "Friend",
                                partnerAvatarBase64 = if (isGroup) {
                                    room?.groupAvatarBase64.orEmpty()
                                } else {
                                    partner?.avatarBase64.orEmpty()
                                },
                                messages = freshFromPartner,
                                discreet = settings.discreetNotifications,
                                isGroup = isGroup,
                                groupTitle = room?.groupName.orEmpty(),
                                senderMembers = memberById
                            )
                        } else {
                            if (!roomMuted && AppVisibilityTracker.isRoomActiveInForeground(roomId) && settings.chatSoundsEnabled) {
                                soundPlayer.playReceived()
                            }
                            NotificationHelper.markDispatchedUpTo(maxFreshTs)
                        }
                        prefsRepo.updateLastNotifiedClientMs(maxFreshTs)
                    }
                }

                cleanupExpiredMessages(list, room)
                markReceipts(list, me)
            }
        }
    }

    private fun observePartnerTypingSound() {
        viewModelScope.launch {
            membersList.collect { members ->
                val typingNow = members.any { it.userId != currentUserId && it.typing }
                if (typingNow && !lastPartnerTyping &&
                    AppVisibilityTracker.isRoomActiveInForeground(roomId) &&
                    localSettings.value.chatSoundsEnabled
                ) {
                    soundPlayer.playPartnerTyping()
                }
                lastPartnerTyping = typingNow
            }
        }
    }

    private fun startDisappearingCleanupLoop() {
        viewModelScope.launch {
            while (true) {
                delay(20_000L)
                val list = (messagesState.value as? UiState.Success)?.data.orEmpty()
                val room = (roomState.value as? UiState.Success)?.data
                if (list.isNotEmpty()) {
                    cleanupExpiredMessages(list, room)
                }
            }
        }
    }

    private fun cleanupExpiredMessages(messages: List<ChatMessage>, room: ChatRoom?) {
        val now = System.currentTimeMillis()
        val expired = messages.filter { msg ->
            !msg.deleted &&
                currentUserId !in msg.hiddenFor &&
                msg.isExpiredAt(now) &&
                msg.id !in cleanedExpiredIds
        }
        if (expired.isEmpty()) return
        val isAdmin = room?.isAdmin(currentUserId) == true
        expired.forEach { msg ->
            cleanedExpiredIds.add(msg.id)
            viewModelScope.launch {
                if (msg.senderId == currentUserId || isAdmin) {
                    chatRepo.deleteForEveryone(roomId, msg.id)
                } else {
                    chatRepo.hideForMe(roomId, msg)
                }
            }
        }
    }

    private fun computeExpireDurationArg(): Long {
        val timerMs = localSettings.value.disappearingTimer.durationMs
        return if (timerMs > 0L) System.currentTimeMillis() + timerMs else 0L
    }

    private fun markReceipts(messages: List<ChatMessage>, me: RoomMember?) {
        val partnerMsgs = messages.filter { it.senderId != currentUserId }
        val latestPartnerTs = partnerMsgs.maxOfOrNull { it.clientTimeMs } ?: return
        val newDelivered = if ((me?.deliveredMs ?: 0L) < latestPartnerTs) latestPartnerTs else null
        val canRead = AppVisibilityTracker.isRoomActiveInForeground(roomId) &&
            localSettings.value.sendReadReceipts &&
            (me?.sendReadReceipts != false)
        val newRead = if (canRead && (me?.readMs ?: 0L) < latestPartnerTs) latestPartnerTs else null
        if (newDelivered != null || newRead != null) {
            viewModelScope.launch {
                chatRepo.updateReceipts(roomId, newDelivered, newRead)
            }
        }
    }

    fun onForegroundStateChanged(foreground: Boolean) {
        isAppForeground = foreground
        AppVisibilityTracker.isAppForeground = foreground
        viewModelScope.launch {
            chatRepo.updatePresence(roomId, online = foreground && isChatScreenVisible, typing = false)
            if (foreground && isChatScreenVisible) {
                NotificationHelper.cancelChatNotification(appContext, roomId)
                val list = (messagesState.value as? UiState.Success)?.data.orEmpty()
                markReceipts(list, myMember.value)
            }
        }
    }

    fun onChatVisibilityChanged(visible: Boolean) {
        isChatScreenVisible = visible
        AppVisibilityTracker.isChatScreenVisible = visible
        AppVisibilityTracker.activeRoomId = if (visible) roomId else null
        viewModelScope.launch {
            chatRepo.updatePresence(roomId, online = visible && isAppForeground, typing = false)
        }
        if (visible && isAppForeground) {
            NotificationHelper.cancelChatNotification(appContext, roomId)
            val list = (messagesState.value as? UiState.Success)?.data.orEmpty()
            markReceipts(list, myMember.value)
        }
    }

    fun onComposerChanged(value: String) {
        val addedChars = value.length > _composerText.value.length
        _composerText.value = value
        if (addedChars && localSettings.value.chatSoundsEnabled) {
            soundPlayer.playTypingTick()
        }
        scheduleComposerLinkPreviewFetch(value, immediate = false)
        typingJob?.cancel()
        viewModelScope.launch {
            chatRepo.updatePresence(roomId, online = true, typing = value.isNotBlank())
        }
        if (value.isNotBlank()) {
            typingJob = viewModelScope.launch {
                delay(2000L)
                chatRepo.updatePresence(roomId, online = true, typing = false)
            }
        }
    }

    fun insertMention(member: RoomMember) {
        val current = _composerText.value
        val atIdx = current.lastIndexOf('@')
        val nameToken = member.displayName.trim().ifBlank { member.phoneLabel }.replace(" ", "_")
        val updated = if (atIdx >= 0) {
            current.substring(0, atIdx) + "@$nameToken "
        } else {
            "$current@$nameToken "
        }
        onComposerChanged(updated)
    }

    private fun scheduleComposerLinkPreviewFetch(text: String, immediate: Boolean) {
        val detectedUrl = LinkUtils.extractFirstUrl(text)
        if (detectedUrl == null) {
            linkFetchJob?.cancel()
            _composerLinkPreview.value = null
            _composerPreviewUrl.value = null
            _isFetchingLinkPreview.value = false
            dismissedPreviewUrl = null
            return
        }
        if (detectedUrl == dismissedPreviewUrl) {
            linkFetchJob?.cancel()
            _composerLinkPreview.value = null
            _composerPreviewUrl.value = null
            _isFetchingLinkPreview.value = false
            return
        }
        val existing = _composerLinkPreview.value
        if (existing != null && existing.url == detectedUrl) return

        val cached = _linkPreviewCache.value[detectedUrl]
        if (cached != null) {
            linkFetchJob?.cancel()
            _composerPreviewUrl.value = detectedUrl
            _composerLinkPreview.value = cached
            _isFetchingLinkPreview.value = false
            return
        }

        linkFetchJob?.cancel()
        linkFetchJob = viewModelScope.launch {
            if (!immediate) delay(320L)
            _composerPreviewUrl.value = detectedUrl
            _isFetchingLinkPreview.value = true
            val fetched = LinkMetadataFetcher.fetchLinkPreview(detectedUrl)
            _isFetchingLinkPreview.value = false
            if (fetched != null &&
                LinkUtils.extractFirstUrl(_composerText.value) == detectedUrl &&
                dismissedPreviewUrl != detectedUrl
            ) {
                _composerLinkPreview.value = fetched
                _linkPreviewCache.value = _linkPreviewCache.value + (detectedUrl to fetched)
            }
        }
    }

    fun dismissComposerLinkPreview() {
        dismissedPreviewUrl = _composerLinkPreview.value?.url
            ?: _composerPreviewUrl.value
            ?: LinkUtils.extractFirstUrl(_composerText.value)
        linkFetchJob?.cancel()
        _composerLinkPreview.value = null
        _composerPreviewUrl.value = null
        _isFetchingLinkPreview.value = false
    }

    fun ensureLinkPreviewForMessage(message: ChatMessage) {
        if (message.deleted || message.resolvedType() != MessageType.TEXT) return
        if (message.mediaPayload.isNotBlank()) return
        val url = LinkUtils.extractFirstUrl(message.text) ?: return
        if (_linkPreviewCache.value.containsKey(url) || !inflightLinkUrls.add(url)) return
        viewModelScope.launch {
            try {
                val fetched = LinkMetadataFetcher.fetchLinkPreview(url)
                if (fetched != null) {
                    _linkPreviewCache.value = _linkPreviewCache.value + (url to fetched)
                }
            } finally {
                inflightLinkUrls.remove(url)
            }
        }
    }

    fun sendTextOrSaveEdit() {
        val text = _composerText.value.trim()
        if (text.isEmpty()) return
        val room = (roomState.value as? UiState.Success)?.data ?: return
        if (isChatBlocked(room) || !room.canSend(currentUserId)) return

        val editing = _editingMessage.value
        if (editing != null) {
            _composerText.value = ""
            _editingMessage.value = null
            dismissComposerLinkPreview()
            viewModelScope.launch {
                val key = resolveActiveRoomKey()
                if (key == null) {
                    showToast("Encryption key unavailable — try reconnecting")
                    return@launch
                }
                chatRepo.editEncryptedMessage(roomId, editing.id, text, key)
                    .onSuccess {
                        _aiResults.value = _aiResults.value - editing.id
                    }
                    .onFailure { showToast(it.localizedMessage ?: "Couldn't edit message") }
            }
            return
        }

        val replyId = _replyTo.value?.id.orEmpty()
        val detectedUrl = LinkUtils.extractFirstUrl(text)
        val allowPreview = detectedUrl != null && detectedUrl != dismissedPreviewUrl
        val readyPreview = if (allowPreview) {
            _composerLinkPreview.value?.takeIf { it.url == detectedUrl }
                ?: _linkPreviewCache.value[detectedUrl]
        } else null

        _composerText.value = ""
        _replyTo.value = null
        _replySuggestions.value = emptyList()
        linkFetchJob?.cancel()
        _composerLinkPreview.value = null
        _composerPreviewUrl.value = null
        _isFetchingLinkPreview.value = false
        dismissedPreviewUrl = null

        viewModelScope.launch {
            chatRepo.updatePresence(roomId, online = true, typing = false)
            val key = resolveActiveRoomKey()
            if (key == null) {
                showToast("Waiting for security key…")
                return@launch
            }
            val finalPreview = readyPreview ?: if (allowPreview && detectedUrl != null && NetworkMonitor.isOnlineNow(appContext)) {
                withTimeoutOrNull(2800L) {
                    LinkMetadataFetcher.fetchLinkPreview(detectedUrl)
                }?.also {
                    _linkPreviewCache.value = _linkPreviewCache.value + (detectedUrl to it)
                }
            } else null

            val senderName = myMember.value?.displayName?.ifBlank { null }
                ?: myAccountProvider()?.displayName?.ifBlank { null }
                ?: "Mew Friend"
            val payload = finalPreview?.toJson()?.take(650_000).orEmpty()
            chatRepo.sendEncryptedMessage(
                roomId = roomId,
                memberUids = room.memberUids,
                roomKey = key,
                type = MessageType.TEXT,
                plainText = text,
                plainMediaPayload = payload,
                mediaDurationMs = computeExpireDurationArg(),
                replyToId = replyId,
                senderName = senderName
            ).onSuccess {
                if (localSettings.value.chatSoundsEnabled) {
                    soundPlayer.playSent()
                }
            }.onFailure {
                showToast(it.localizedMessage ?: "Failed to send encrypted message")
            }
        }
    }

    fun sendPoll(question: String, options: List<String>, allowMultiple: Boolean) {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        if (isChatBlocked(room) || !room.canSend(currentUserId)) return
        val payload = serializePollPayload(question, options, allowMultiple)
        viewModelScope.launch {
            val key = resolveActiveRoomKey()
            if (key == null) {
                showToast("Waiting for security key…")
                return@launch
            }
            val senderName = myMember.value?.displayName?.ifBlank { null }
                ?: myAccountProvider()?.displayName?.ifBlank { null }
                ?: "Mew Friend"
            chatRepo.sendEncryptedMessage(
                roomId = roomId,
                memberUids = room.memberUids,
                roomKey = key,
                type = MessageType.POLL,
                plainText = payload,
                mediaDurationMs = computeExpireDurationArg(),
                senderName = senderName
            ).onSuccess {
                if (localSettings.value.chatSoundsEnabled) {
                    soundPlayer.playSent()
                }
            }.onFailure {
                showToast(it.localizedMessage ?: "Couldn't create poll")
            }
        }
    }

    fun sendWorldInvite(
        worldId: String = WorldInviteCodec.defaultWorldIdForRoom(roomId),
        worldTitle: String = "Mew World 3D Park",
        onSent: (String) -> Unit = {}
    ) {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        if (isChatBlocked(room) || !room.canSend(currentUserId)) return
        viewModelScope.launch {
            val key = resolveActiveRoomKey()
            if (key == null) {
                showToast("Waiting for security key…")
                return@launch
            }
            val senderName = myMember.value?.displayName?.ifBlank { null }
                ?: myAccountProvider()?.displayName?.ifBlank { null }
                ?: "Mew Friend"
            val payload = WorldInviteCodec.encode(
                worldId = worldId,
                inviterName = senderName,
                worldTitle = worldTitle
            )
            chatRepo.sendEncryptedMessage(
                roomId = roomId,
                memberUids = room.memberUids,
                roomKey = key,
                type = MessageType.TEXT,
                plainText = payload,
                mediaDurationMs = computeExpireDurationArg(),
                senderName = senderName
            ).onSuccess {
                if (localSettings.value.chatSoundsEnabled) {
                    soundPlayer.playSent()
                }
                showToast("Sent Mew World invite!")
                onSent(worldId)
            }.onFailure {
                showToast(it.localizedMessage ?: "Couldn't send Mew World invite")
            }
        }
    }

    fun voteInPoll(message: ChatMessage, optionIndex: Int, allowMultiple: Boolean) {
        viewModelScope.launch {
            chatRepo.voteInPoll(roomId, message, optionIndex, allowMultiple)
                .onFailure { showToast(it.localizedMessage ?: "Couldn't submit vote") }
        }
    }

    fun closePoll(message: ChatMessage) {
        viewModelScope.launch {
            chatRepo.closePoll(roomId, message.id)
                .onSuccess { showToast("Poll closed") }
                .onFailure { showToast(it.localizedMessage ?: "Couldn't close poll") }
        }
    }

    fun toggleMute() {
        viewModelScope.launch {
            val currentlyMuted = isMuted.value
            prefsRepo.setRoomMuted(roomId, !currentlyMuted)
            showToast(if (!currentlyMuted) "Notifications muted" else "Notifications unmuted")
        }
    }

    fun searchFriendForGroup(rawPhone: String) {
        val trimmed = rawPhone.trim()
        if (trimmed.isEmpty()) {
            _memberPhoneSearchState.value = PhoneSearchState.Error("Enter friend's phone number.")
            return
        }
        val normalized = normalizePhoneToE164(trimmed)
        if (normalized == null) {
            _memberPhoneSearchState.value = PhoneSearchState.Error("Invalid phone number format.")
            return
        }
        _memberPhoneSearchState.value = PhoneSearchState.Searching
        viewModelScope.launch {
            chatRepo.findUserByPhone(normalized)
                .onSuccess { entry ->
                    _memberPhoneSearchState.value = if (entry == null) {
                        PhoneSearchState.NotFound(normalized)
                    } else {
                        PhoneSearchState.Found(entry = entry, isSelf = entry.userId == currentUserId)
                    }
                }
                .onFailure { err ->
                    _memberPhoneSearchState.value = PhoneSearchState.Error(err.localizedMessage ?: "Search failed")
                }
        }
    }

    fun clearGroupPhoneSearch() {
        _memberPhoneSearchState.value = PhoneSearchState.Idle
    }

    fun updateGroupInfo(groupName: String, groupDescription: String, avatarUri: Uri?) {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        val myAcc = myAccountProvider() ?: return
        if (_groupBusy.value) return
        _groupBusy.value = true
        viewModelScope.launch {
            val avatarB64 = if (avatarUri != null) {
                showToast("Updating group icon…")
                MediaUtils.compressUriToBase64(appContext, avatarUri, maxDimension = 256, maxBytes = 75_000)
            } else null
            chatRepo.updateGroupInfo(
                room = room,
                groupName = groupName,
                groupDescription = groupDescription,
                groupAvatarBase64 = avatarB64,
                members = membersList.value,
                myAccount = myAcc
            ).onSuccess {
                showToast("Group info updated")
            }.onFailure {
                showToast(it.localizedMessage ?: "Couldn't update group info")
            }
            _groupBusy.value = false
        }
    }

    fun updateGroupPermissions(
        onlyAdminsCanMessage: Boolean,
        onlyAdminsCanEditInfo: Boolean,
        onlyAdminsCanAddMembers: Boolean
    ) {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        val myAcc = myAccountProvider() ?: return
        viewModelScope.launch {
            chatRepo.updateGroupPermissions(
                room = room,
                onlyAdminsCanMessage = onlyAdminsCanMessage,
                onlyAdminsCanEditInfo = onlyAdminsCanEditInfo,
                onlyAdminsCanAddMembers = onlyAdminsCanAddMembers,
                members = membersList.value,
                myAccount = myAcc
            ).onFailure {
                showToast(it.localizedMessage ?: "Couldn't update permissions")
            }
        }
    }

    fun setGroupInviteLink(enable: Boolean, resetCode: Boolean = false) {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        if (_groupBusy.value) return
        _groupBusy.value = true
        viewModelScope.launch {
            chatRepo.setGroupInviteLink(
                room = room,
                members = membersList.value,
                enable = enable,
                resetCode = resetCode
            ).onSuccess {
                showToast(
                    when {
                        !enable -> "Invite code disabled"
                        resetCode -> "Invite code reset"
                        else -> "Invite code enabled"
                    }
                )
            }.onFailure {
                showToast(it.localizedMessage ?: "Couldn't update invite code")
            }
            _groupBusy.value = false
        }
    }

    fun addGroupMembers(newFriends: List<PhoneDirectoryEntry>, onDone: () -> Unit = {}) {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        val myAcc = myAccountProvider() ?: return
        if (_groupBusy.value || newFriends.isEmpty()) return
        _groupBusy.value = true
        viewModelScope.launch {
            chatRepo.addGroupMembers(
                room = room,
                newFriends = newFriends,
                existingMembers = membersList.value,
                myAccount = myAcc
            ).onSuccess { added ->
                showToast(if (added == 1) "1 participant added" else "$added participants added")
                clearGroupPhoneSearch()
                onDone()
            }.onFailure {
                showToast(it.localizedMessage ?: "Couldn't add participants")
            }
            _groupBusy.value = false
        }
    }

    fun removeGroupMember(member: RoomMember) {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        val myAcc = myAccountProvider() ?: return
        if (_groupBusy.value) return
        _groupBusy.value = true
        viewModelScope.launch {
            chatRepo.removeGroupMember(
                room = room,
                targetUid = member.userId,
                targetName = member.displayName.ifBlank { member.phoneLabel },
                members = membersList.value,
                myAccount = myAcc
            ).onSuccess {
                showToast("${member.displayName.ifBlank { "Member" }} removed")
            }.onFailure {
                showToast(it.localizedMessage ?: "Couldn't remove member")
            }
            _groupBusy.value = false
        }
    }

    fun setGroupMemberAdmin(member: RoomMember, makeAdmin: Boolean) {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        val myAcc = myAccountProvider() ?: return
        if (_groupBusy.value) return
        _groupBusy.value = true
        viewModelScope.launch {
            chatRepo.setGroupMemberAdmin(
                room = room,
                targetUid = member.userId,
                targetName = member.displayName.ifBlank { member.phoneLabel },
                makeAdmin = makeAdmin,
                members = membersList.value,
                myAccount = myAcc
            ).onSuccess {
                showToast(
                    if (makeAdmin) "${member.displayName.ifBlank { "Member" }} is now admin"
                    else "Admin role removed"
                )
            }.onFailure {
                showToast(it.localizedMessage ?: "Couldn't update admin role")
            }
            _groupBusy.value = false
        }
    }

    fun leaveGroup(onLeft: () -> Unit) {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        val myAcc = myAccountProvider() ?: return
        if (_groupBusy.value) return
        _groupBusy.value = true
        viewModelScope.launch {
            chatRepo.leaveGroup(room, membersList.value, myAcc)
                .onSuccess {
                    _groupBusy.value = false
                    showToast("Left group")
                    onLeft()
                }
                .onFailure {
                    _groupBusy.value = false
                    showToast(it.localizedMessage ?: "Couldn't leave group")
                }
        }
    }

    fun deleteGroupRoom(onDeleted: () -> Unit) {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        if (_groupBusy.value) return
        _groupBusy.value = true
        viewModelScope.launch {
            chatRepo.deleteGroupRoom(room)
                .onSuccess {
                    _groupBusy.value = false
                    showToast("Group deleted")
                    onDeleted()
                }
                .onFailure {
                    _groupBusy.value = false
                    showToast(it.localizedMessage ?: "Couldn't delete group")
                }
        }
    }

    fun openDirectChatWithMember(member: RoomMember, onOpened: (String) -> Unit) {
        val myAcc = myAccountProvider() ?: return
        if (member.userId == currentUserId || member.e2eePublicKey.isBlank()) {
            showToast("Cannot open direct chat with this user")
            return
        }
        viewModelScope.launch {
            val partnerEntry = PhoneDirectoryEntry(
                id = phoneToPhoneKey(member.phoneLabel),
                userId = member.userId,
                phoneKey = phoneToPhoneKey(member.phoneLabel),
                phoneNumber = member.phoneLabel,
                displayName = member.displayName,
                avatarBase64 = member.avatarBase64,
                e2eePublicKey = member.e2eePublicKey
            )
            chatRepo.openOrCreateDirectRoom(partnerEntry, myAcc)
                .onSuccess { directId -> onOpened(directId) }
                .onFailure { showToast(it.localizedMessage ?: "Couldn't open chat") }
        }
    }

    fun sendPreparedPhotos(photos: List<PreparedPhotoSend>) {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        if (isChatBlocked(room) || !room.canSend(currentUserId) || photos.isEmpty()) return

        viewModelScope.launch {
            val key = resolveActiveRoomKey()
            if (key == null) {
                showToast("Waiting for security key…")
                return@launch
            }
            val senderName = myMember.value?.displayName?.ifBlank { null }
                ?: myAccountProvider()?.displayName?.ifBlank { null }
                ?: "Mew Friend"
            var sent = 0
            photos.forEachIndexed { idx, photo ->
                showToast("Encrypting & sending photo ${idx + 1} of ${photos.size}…")
                val maxDim = if (photo.isHd) 1500 else 960
                val maxBytes = if (photo.isHd) 440_000 else 230_000
                val b64 = MediaUtils.compressBitmapToBase64(photo.bitmap, maxDimension = maxDim, maxBytes = maxBytes)
                if (b64.isNotBlank()) {
                    val replyId = _replyTo.value?.id.orEmpty()
                    val durationArg = if (photo.isViewOnce) VIEW_ONCE_MEDIA_MARKER else computeExpireDurationArg()
                    chatRepo.sendEncryptedMessage(
                        roomId = roomId,
                        memberUids = room.memberUids,
                        roomKey = key,
                        type = MessageType.IMAGE,
                        plainText = photo.caption,
                        plainMediaPayload = b64,
                        mediaDurationMs = durationArg,
                        replyToId = replyId,
                        senderName = senderName
                    ).onSuccess {
                        sent++
                        _replyTo.value = null
                    }.onFailure { err ->
                        showToast(err.localizedMessage ?: "Failed to send photo")
                    }
                }
            }
            if (sent > 0) {
                if (localSettings.value.chatSoundsEnabled) {
                    soundPlayer.playSent()
                }
                showToast(if (photos.size == 1) "Encrypted photo sent" else "Sent $sent of ${photos.size} photos")
            }
        }
    }

    fun startVoiceRecording() {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        if (isChatBlocked(room) || !room.canSend(currentUserId) || _isRecording.value) return
        if (voiceRecorder.start()) {
            _isRecording.value = true
            _isRecordingPaused.value = false
            _recordingElapsedMs.value = 0L
            _recordingAmplitudes.value = emptyList()
            startRecordMeterLoop()
        } else {
            showToast("Microphone unavailable")
        }
    }

    fun pauseOrResumeVoiceRecording() {
        if (!_isRecording.value) return
        if (voiceRecorder.isPaused()) {
            if (voiceRecorder.resume()) {
                _isRecordingPaused.value = false
            }
        } else {
            if (voiceRecorder.pause()) {
                _isRecordingPaused.value = true
            }
        }
    }

    fun cancelVoiceRecording() {
        recordMeterJob?.cancel()
        recordMeterJob = null
        voiceRecorder.stopAndDiscard()
        _isRecording.value = false
        _isRecordingPaused.value = false
        _recordingElapsedMs.value = 0L
        _recordingAmplitudes.value = emptyList()
    }

    fun sendVoiceRecording() {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        if (!_isRecording.value || isChatBlocked(room) || !room.canSend(currentUserId)) return
        recordMeterJob?.cancel()
        recordMeterJob = null
        _isRecording.value = false
        _isRecordingPaused.value = false

        val encoded = voiceRecorder.stopAndEncode()
        _recordingElapsedMs.value = 0L
        _recordingAmplitudes.value = emptyList()

        if (encoded == null) {
            showToast("Voice message too short or too large")
            return
        }
        val (b64, durationMs) = encoded
        val replyId = _replyTo.value?.id.orEmpty()
        _replyTo.value = null
        viewModelScope.launch {
            val key = resolveActiveRoomKey()
            if (key == null) {
                showToast("Waiting for security key…")
                return@launch
            }
            val senderName = myMember.value?.displayName?.ifBlank { null }
                ?: myAccountProvider()?.displayName?.ifBlank { null }
                ?: "Mew Friend"
            chatRepo.sendEncryptedMessage(
                roomId = roomId,
                memberUids = room.memberUids,
                roomKey = key,
                type = MessageType.AUDIO,
                plainMediaPayload = b64,
                mediaDurationMs = durationMs,
                replyToId = replyId,
                senderName = senderName
            ).onSuccess {
                if (localSettings.value.chatSoundsEnabled) {
                    soundPlayer.playSent()
                }
            }.onFailure {
                showToast("Couldn't send voice message")
            }
        }
    }

    private fun startRecordMeterLoop() {
        recordMeterJob?.cancel()
        recordMeterJob = viewModelScope.launch {
            while (_isRecording.value) {
                _recordingElapsedMs.value = voiceRecorder.currentElapsedMs()
                if (!_isRecordingPaused.value) {
                    val amp = voiceRecorder.getNormalizedAmplitude()
                    _recordingAmplitudes.value = (_recordingAmplitudes.value + amp).takeLast(28)
                }
                delay(90L)
            }
        }
    }

    fun toggleAudioPlayback(message: ChatMessage) {
        if (message.mediaPayload.isBlank()) return
        val wasSame = _activeAudioId.value == message.id
        voicePlayer.toggle(message.id, message.mediaPayload) { playingId ->
            _playingAudioId.value = playingId
            val currentActive = voicePlayer.activeMessageId()
            _activeAudioId.value = currentActive
            if (currentActive == null) {
                audioProgressJob?.cancel()
                _audioProgress.value = 0f
                _audioPositionMs.value = 0L
            } else if (playingId != null) {
                startAudioProgressLoop()
            } else if (wasSame) {
                audioProgressJob?.cancel()
            }
        }
        if (voicePlayer.activeMessageId() == message.id && _playingAudioId.value != null) {
            startAudioProgressLoop()
        }
    }

    fun seekAudio(message: ChatMessage, fraction: Float) {
        if (_activeAudioId.value != message.id) return
        val clamped = fraction.coerceIn(0f, 1f)
        voicePlayer.seekToFraction(message.id, clamped)
        _audioProgress.value = clamped
        val dur = voicePlayer.currentDurationMs().takeIf { it > 0 }?.toLong() ?: message.mediaDurationMs
        _audioPositionMs.value = (dur * clamped).toLong()
    }

    fun cycleAudioSpeed() {
        _audioSpeed.value = voicePlayer.cycleSpeed()
    }

    private fun startAudioProgressLoop() {
        audioProgressJob?.cancel()
        audioProgressJob = viewModelScope.launch {
            while (_playingAudioId.value != null) {
                val dur = voicePlayer.currentDurationMs()
                val pos = voicePlayer.currentPositionMs()
                if (dur > 0) {
                    _audioProgress.value = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                    _audioPositionMs.value = pos.toLong()
                }
                delay(60L)
            }
        }
    }

    fun startReply(message: ChatMessage) {
        if (message.deleted || message.resolvedType() == MessageType.SYSTEM) return
        _editingMessage.value = null
        _replyTo.value = message
    }

    fun startEdit(message: ChatMessage) {
        if (message.deleted || message.senderId != currentUserId || message.resolvedType() != MessageType.TEXT) return
        _replyTo.value = null
        _editingMessage.value = message
        _composerText.value = message.text
    }

    fun cancelReplyOrEdit() {
        if (_editingMessage.value != null) _composerText.value = ""
        _editingMessage.value = null
        _replyTo.value = null
    }

    fun toggleReaction(message: ChatMessage, emoji: String) {
        viewModelScope.launch {
            chatRepo.toggleReaction(roomId, message, emoji)
                .onFailure { showToast("Couldn't update reaction") }
        }
    }

    fun toggleStar(message: ChatMessage) {
        viewModelScope.launch {
            chatRepo.toggleStar(roomId, message)
                .onFailure { showToast("Couldn't update star") }
        }
    }

    fun togglePin(message: ChatMessage) {
        val pinnedId = (roomState.value as? UiState.Success)?.data?.pinnedMessageId.orEmpty()
        viewModelScope.launch {
            chatRepo.togglePinMessage(roomId, pinnedId, message.id)
                .onFailure { showToast("Couldn't update pin") }
        }
    }

    fun hideForMe(message: ChatMessage) {
        viewModelScope.launch {
            chatRepo.hideForMe(roomId, message)
                .onFailure { showToast("Couldn't hide message") }
        }
    }

    fun deleteForEveryone(message: ChatMessage) {
        viewModelScope.launch {
            chatRepo.deleteForEveryone(roomId, message.id)
                .onFailure { showToast("Couldn't delete message") }
        }
    }

    fun toggleBlock() {
        val blockedBy = (roomState.value as? UiState.Success)?.data?.blockedBy ?: emptyList()
        viewModelScope.launch {
            chatRepo.toggleBlock(roomId, blockedBy)
                .onSuccess {
                    val nowBlocked = currentUserId !in blockedBy
                    showToast(if (nowBlocked) "Blocked" else "Unblocked")
                }
                .onFailure { showToast("Couldn't update block status") }
        }
    }

    fun translateMessage(message: ChatMessage) {
        if (message.text.isBlank()) return
        _aiBusyIds.value += message.id
        viewModelScope.launch {
            aiRepo.translateToBangla(message.text)
                .onSuccess { translated ->
                    _aiResults.value += (message.id to translated)
                }
                .onFailure {
                    showToast(it.localizedMessage ?: "MewChat AI couldn't translate this message")
                }
            _aiBusyIds.value -= message.id
        }
    }

    fun transcribeVoiceMessage(message: ChatMessage) {
        if (message.mediaPayload.isBlank()) return
        _aiBusyIds.value += message.id
        viewModelScope.launch {
            aiRepo.transcribeVoiceNote(message.mediaPayload)
                .onSuccess { transcript ->
                    _aiResults.value += (message.id to transcript)
                }
                .onFailure {
                    showToast(it.localizedMessage ?: "Couldn't transcribe this voice message")
                }
            _aiBusyIds.value -= message.id
        }
    }

    fun consumeViewOncePhoto(message: ChatMessage) {
        if (!message.isViewOncePhoto()) return
        if (message.senderId != currentUserId) {
            viewModelScope.launch {
                chatRepo.hideForMe(roomId, message)
                    .onSuccess { showToast("View-once photo disappeared") }
            }
        }
    }

    fun analyzePhoto(message: ChatMessage) {
        if (message.isViewOncePhoto() || message.mediaPayload.isBlank()) return
        _aiBusyIds.value += message.id
        viewModelScope.launch {
            aiRepo.analyzePhoto(message.mediaPayload, message.text)
                .onSuccess { desc ->
                    _aiResults.value += (message.id to desc)
                }
                .onFailure {
                    showToast(it.localizedMessage ?: "MewChat AI couldn't describe this photo")
                }
            _aiBusyIds.value -= message.id
        }
    }

    fun suggestRepliesFor(message: ChatMessage) {
        val all = (messagesState.value as? UiState.Success)?.data.orEmpty()
        val windowMsgs = all
            .filter { !it.deleted && currentUserId !in it.hiddenFor && it.clientTimeMs <= message.clientTimeMs }
            .takeLast(6)
        if (windowMsgs.isEmpty()) return

        val mMap = membersMap.value
        showToast("MewChat AI is thinking…")
        viewModelScope.launch {
            var targetExtra = _aiResults.value[message.id]
            if (targetExtra.isNullOrBlank()) {
                when (message.resolvedType()) {
                    MessageType.IMAGE -> {
                        if (!message.isViewOncePhoto() && message.mediaPayload.isNotBlank()) {
                            aiRepo.analyzePhoto(message.mediaPayload, message.text).onSuccess { desc ->
                                targetExtra = desc
                                _aiResults.value += (message.id to desc)
                            }
                        }
                    }
                    MessageType.AUDIO -> {
                        if (message.mediaPayload.isNotBlank()) {
                            aiRepo.transcribeVoiceNote(message.mediaPayload).onSuccess { transcript ->
                                targetExtra = transcript
                                _aiResults.value += (message.id to transcript)
                            }
                        }
                    }
                    MessageType.TEXT, MessageType.POLL, MessageType.SYSTEM -> Unit
                }
            }

            val recentLog = windowMsgs.joinToString("\n") { m ->
                val who = if (m.senderId == currentUserId) "Me: "
                else "${mMap[m.senderId]?.displayName?.ifBlank { "Friend" } ?: "Friend"}: "
                val extra = if (m.id == message.id) targetExtra else _aiResults.value[m.id]
                val body = when (m.resolvedType()) {
                    MessageType.TEXT -> m.text
                    MessageType.IMAGE -> buildString {
                        append("[Photo")
                        if (!extra.isNullOrBlank()) append(": $extra")
                        append("]")
                        if (m.text.isNotBlank()) append(" ${m.text}")
                    }
                    MessageType.AUDIO -> if (!extra.isNullOrBlank()) "[Voice message: $extra]" else "[Voice message]"
                    MessageType.POLL -> "[Poll: ${m.parsePoll()?.question ?: "Poll"}]"
                    MessageType.SYSTEM -> m.text
                }
                who + body
            }

            if (recentLog.isBlank()) return@launch
            aiRepo.suggestReplies(recentLog)
                .onSuccess { chips ->
                    _replySuggestions.value = chips
                }
                .onFailure {
                    showToast(it.localizedMessage ?: "Couldn't suggest replies")
                }
        }
    }

    fun applySuggestion(text: String) {
        _composerText.value = text
        _replySuggestions.value = emptyList()
    }

    fun dismissSuggestions() {
        _replySuggestions.value = emptyList()
    }

    suspend fun savePhotoOnceWithFeedback(base64: String): String {
        val photoKey = prefsRepo.photoKeyFor(base64)
        val snapshot = prefsRepo.getSnapshot()
        if (photoKey in snapshot.savedPhotoKeys) {
            return "Already saved to gallery"
        }
        val ok = MediaUtils.saveBase64ImageToGallery(appContext, base64)
        return if (ok) {
            prefsRepo.markPhotoSaved(photoKey)
            "Saved to Pictures/MewChat"
        } else {
            "Couldn't save photo"
        }
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun isChatBlocked(room: ChatRoom): Boolean = !room.isGroupRoom() && room.blockedBy.isNotEmpty()

    override fun onCleared() {
        super.onCleared()
        if (AppVisibilityTracker.activeRoomId == roomId) {
            AppVisibilityTracker.isChatScreenVisible = false
            AppVisibilityTracker.activeRoomId = null
        }
        recordMeterJob?.cancel()
        audioProgressJob?.cancel()
        voiceRecorder.stopAndDiscard()
        voicePlayer.stop()
        soundPlayer.release()
    }
}

private data class Tuple4<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
