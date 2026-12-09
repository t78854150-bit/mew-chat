package com.example.ui.chat

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.MewAiRepository
import com.example.data.ChatMessage
import com.example.data.ChatRepository
import com.example.data.ChatRoom
import com.example.data.DEFAULT_AUTO_REPLY_TEXT
import com.example.data.DisappearingTimer
import com.example.data.LocalPreferencesRepository
import com.example.data.LocalSettings
import com.example.data.MemoryItem
import com.example.data.MemoryMeta
import com.example.data.MessageType
import com.example.data.RoomMember
import com.example.data.UiState
import com.example.data.VIEW_ONCE_MEDIA_MARKER
import com.example.media.ChatSoundPlayer
import com.example.media.LinkMetadataFetcher
import com.example.media.LinkPreviewData
import com.example.media.LinkUtils
import com.example.media.MediaUtils
import com.example.media.VoiceNotePlayer
import com.example.media.VoiceNoteRecorder
import com.example.notifications.AppVisibilityTracker
import com.example.notifications.MewListenerService
import com.example.notifications.NotificationHelper
import com.example.ui.media.PreparedPhotoSend
import com.example.ui.theme.AppThemeStyle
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AwaySummaryState(
    val visible: Boolean = false,
    val missedCount: Int = 0,
    val urgentCount: Int = 0,
    val questionCount: Int = 0,
    val autoRepliedCount: Int = 0,
    val summaryText: String = "",
    val loading: Boolean = false,
    val missedMessageIds: Set<String> = emptySet()
)

class ChatViewModel(
    private val chatRepo: ChatRepository,
    private val aiRepo: MewAiRepository,
    private val prefsRepo: LocalPreferencesRepository,
    private val appContext: Context,
    val currentUserId: String,
    val roomId: String
) : ViewModel() {

    private val voiceRecorder = VoiceNoteRecorder(appContext)
    private val voicePlayer = VoiceNotePlayer(appContext)
    private val soundPlayer = ChatSoundPlayer(appContext)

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

    val roomState: StateFlow<UiState<ChatRoom?>> = unwrapUiState {
        chatRepo.observeRoom(roomId, currentUserId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val myMember: StateFlow<RoomMember?> = chatRepo.observeMember(roomId, currentUserId, currentUserId)
        .catch { error ->
            val fse = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fse == null && error is CancellationException) throw error
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    @Suppress("OPT_IN_USAGE")
    val partnerMember: StateFlow<RoomMember?> = roomState.flatMapLatest { state ->
        val room = (state as? UiState.Success)?.data
        val partnerUid = room?.memberUids?.firstOrNull { it != currentUserId }
        if (partnerUid.isNullOrBlank()) flowOf(null)
        else chatRepo.observeMember(roomId, partnerUid, currentUserId)
            .catch { error ->
                val fse = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fse == null && error is CancellationException) throw error
                emit(null)
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val messagesState: StateFlow<UiState<List<ChatMessage>>> = unwrapUiState {
        chatRepo.observeMessages(roomId, currentUserId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val memoryItems: StateFlow<List<MemoryItem>> = chatRepo.observeMemoryItems(currentUserId)
        .catch { error ->
            val fse = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fse == null && error is CancellationException) throw error
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val memoryMeta: StateFlow<MemoryMeta> = chatRepo.observeMemoryMeta(currentUserId)
        .catch { error ->
            val fse = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fse == null && error is CancellationException) throw error
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), MemoryMeta())

    val localSettings: StateFlow<LocalSettings> = prefsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LocalSettings())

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

    private val _awaySummary = MutableStateFlow(AwaySummaryState())
    val awaySummary: StateFlow<AwaySummaryState> = _awaySummary.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _isLearningMemory = MutableStateFlow(false)
    val isLearningMemory: StateFlow<Boolean> = _isLearningMemory.asStateFlow()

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
    private var autoReplyJob: Job? = null
    private var learnSoonJob: Job? = null
    private var recordMeterJob: Job? = null
    private var audioProgressJob: Job? = null
    private var linkFetchJob: Job? = null
    private var dismissedPreviewUrl: String? = null
    private val inflightLinkUrls = mutableSetOf<String>()
    private var autoReplyInFlight = false
    private var lastSyncedPublicCard: String? = null
    private var awayCheckedOnOpen = false
    private var lastPartnerTyping = false
    private val seenMessageIds = mutableSetOf<String>()
    private val cleanedExpiredIds = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            prefsRepo.setCachedRoomId(roomId)
            chatRepo.updatePresence(roomId, online = true, typing = false)
        }
        observeIncomingSharedLinks()
        observeIncomingNotificationsAndReceipts()
        observePartnerTypingSound()
        startDisappearingCleanupLoop()
        observeMemoryCardSync()
    }

    private fun observeIncomingSharedLinks() {
        viewModelScope.launch {
            com.example.data.SharedIntentHandler.incomingSharedText.collect { pending ->
                if (!pending.isNullOrBlank()) {
                    com.example.data.SharedIntentHandler.consumeShare()
                    dismissedPreviewUrl = null
                    _editingMessage.value = null
                    _composerText.value = pending
                    scheduleComposerLinkPreviewFetch(pending, immediate = true)
                }
            }
        }
    }

    private fun observeMemoryCardSync() {
        viewModelScope.launch {
            memoryItems.collect { items ->
                val grouped = items.filter { !it.privateItem }.joinToString("|") { "${it.category}:${it.text}" }
                if (grouped != lastSyncedPublicCard) {
                    lastSyncedPublicCard = grouped
                    chatRepo.syncPublicMemoryCard(roomId, items)
                }
            }
        }
    }

    private fun observeIncomingNotificationsAndReceipts() {
        viewModelScope.launch {
            combine(messagesState, partnerMember, myMember, localSettings) { msgState, partner, me, settings ->
                Tuple4(msgState, partner, me, settings)
            }.collect { (msgState, partner, me, settings) ->
                val list = (msgState as? UiState.Success)?.data ?: return@collect
                if (seenMessageIds.isEmpty() && list.isNotEmpty()) {
                    seenMessageIds.addAll(list.map { it.id })
                    val maxTs = list.maxOfOrNull { it.clientTimeMs } ?: 0L
                    if (maxTs > 0L) {
                        NotificationHelper.markDispatchedUpTo(maxTs)
                        prefsRepo.updateLastNotifiedClientMs(maxTs)
                    }
                    checkAwayOnResume(settings.lastActiveEpochMs, list)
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
                        if ((!isAppForeground || !isChatScreenVisible) && settings.notificationsEnabled) {
                            NotificationHelper.showIncomingMessagesNotification(
                                context = appContext,
                                roomId = roomId,
                                myName = me?.displayName ?: "Me",
                                partnerName = partner?.displayName ?: "Friend",
                                partnerAvatarBase64 = partner?.avatarBase64.orEmpty(),
                                messages = freshFromPartner,
                                discreet = settings.discreetNotifications
                            )
                        } else {
                            if (isAppForeground && isChatScreenVisible && settings.chatSoundsEnabled) {
                                soundPlayer.playReceived()
                            }
                            NotificationHelper.markDispatchedUpTo(maxFreshTs)
                        }
                        prefsRepo.updateLastNotifiedClientMs(maxFreshTs)
                    }
                }

                cleanupExpiredMessages(list)
                markReceipts(list, me)
            }
        }
    }

    private fun observePartnerTypingSound() {
        viewModelScope.launch {
            partnerMember.collect { partner ->
                val typingNow = partner?.typing == true
                if (typingNow && !lastPartnerTyping &&
                    isAppForeground &&
                    isChatScreenVisible &&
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
                if (list.isNotEmpty()) {
                    cleanupExpiredMessages(list)
                }
            }
        }
    }

    private fun cleanupExpiredMessages(messages: List<ChatMessage>) {
        val now = System.currentTimeMillis()
        val expired = messages.filter { msg ->
            !msg.deleted &&
                currentUserId !in msg.hiddenFor &&
                msg.isExpiredAt(now) &&
                msg.id !in cleanedExpiredIds
        }
        if (expired.isEmpty()) return
        expired.forEach { msg ->
            cleanedExpiredIds.add(msg.id)
            viewModelScope.launch {
                if (msg.senderId == currentUserId) {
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
        val canRead = isAppForeground && isChatScreenVisible && (me?.sendReadReceipts != false)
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
            chatRepo.updatePresence(roomId, online = foreground, typing = false)
            if (foreground) {
                NotificationHelper.cancelChatNotification(appContext)
                val settings = prefsRepo.getSnapshot()
                val list = (messagesState.value as? UiState.Success)?.data.orEmpty()
                checkAwayOnResume(settings.lastActiveEpochMs, list)
                prefsRepo.updateLastActiveMs(System.currentTimeMillis())
                markReceipts(list, myMember.value)
            } else {
                prefsRepo.updateLastActiveMs(System.currentTimeMillis())
                learnMemory(manual = false)
            }
        }
    }

    fun onChatVisibilityChanged(visible: Boolean) {
        isChatScreenVisible = visible
        AppVisibilityTracker.isChatScreenVisible = visible
        if (visible && isAppForeground) {
            NotificationHelper.cancelChatNotification(appContext)
            val list = (messagesState.value as? UiState.Success)?.data.orEmpty()
            markReceipts(list, myMember.value)
        }
    }

    private fun checkAwayOnResume(lastActiveMs: Long, messages: List<ChatMessage>) {
        if (lastActiveMs <= 0L) return
        val elapsed = System.currentTimeMillis() - lastActiveMs
        if (elapsed < 120_000L && awayCheckedOnOpen) return
        if (elapsed < 120_000L) {
            awayCheckedOnOpen = true
            return
        }
        awayCheckedOnOpen = true

        val missed = messages.filter {
            it.senderId != currentUserId &&
                !it.autoReply &&
                !it.deleted &&
                currentUserId !in it.hiddenFor &&
                it.clientTimeMs > lastActiveMs
        }
        if (missed.isEmpty()) return

        val urgentCount = missed.count {
            it.resolvedType() == MessageType.TEXT && NotificationHelper.URGENT_REGEX.containsMatchIn(it.text)
        }
        val questionCount = missed.count {
            it.resolvedType() == MessageType.TEXT &&
                !NotificationHelper.URGENT_REGEX.containsMatchIn(it.text) &&
                NotificationHelper.QUESTION_REGEX.containsMatchIn(it.text)
        }
        val autoCount = messages.count {
            it.senderId == currentUserId && it.autoReply && it.clientTimeMs > lastActiveMs
        }

        _awaySummary.value = AwaySummaryState(
            visible = true,
            missedCount = missed.size,
            urgentCount = urgentCount,
            questionCount = questionCount,
            autoRepliedCount = autoCount,
            missedMessageIds = missed.map { it.id }.toSet()
        )

        if (myMember.value?.autoReplyAiEnabled == true) {
            summarizeAwayNow(missed)
        }
    }

    fun summarizeAwayNow(explicitMissed: List<ChatMessage>? = null) {
        val list = explicitMissed ?: run {
            val ids = _awaySummary.value.missedMessageIds
            val all = (messagesState.value as? UiState.Success)?.data.orEmpty()
            all.filter { it.id in ids }
        }
        if (list.isEmpty()) return
        _awaySummary.value = _awaySummary.value.copy(loading = true)
        viewModelScope.launch {
            val payload = list.takeLast(15).joinToString("\n") { m ->
                when (m.resolvedType()) {
                    MessageType.IMAGE -> "[Photo]"
                    MessageType.AUDIO -> "[Voice message]"
                    MessageType.TEXT -> m.text.take(200)
                }
            }
            aiRepo.summarizeAwayMessages(payload)
                .onSuccess { summary ->
                    _awaySummary.value = _awaySummary.value.copy(
                        loading = false,
                        summaryText = "Topics: $summary"
                    )
                }
                .onFailure { err ->
                    _awaySummary.value = _awaySummary.value.copy(loading = false)
                    showToast(err.localizedMessage ?: "Couldn't summarize missed messages")
                }
        }
    }

    fun dismissAwayCard() {
        _awaySummary.value = _awaySummary.value.copy(visible = false)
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
        if (isChatBlocked(room)) return

        val editing = _editingMessage.value
        if (editing != null) {
            _composerText.value = ""
            _editingMessage.value = null
            dismissComposerLinkPreview()
            viewModelScope.launch {
                chatRepo.editMessage(roomId, editing.id, text)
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
            val finalPreview = readyPreview ?: if (allowPreview && detectedUrl != null) {
                withTimeoutOrNull(2800L) {
                    LinkMetadataFetcher.fetchLinkPreview(detectedUrl)
                }?.also {
                    _linkPreviewCache.value = _linkPreviewCache.value + (detectedUrl to it)
                }
            } else null

            val payload = finalPreview?.toJson()?.take(675_000).orEmpty()
            chatRepo.sendMessage(
                roomId = roomId,
                memberUids = room.memberUids,
                type = MessageType.TEXT,
                text = text,
                mediaPayload = payload,
                mediaDurationMs = computeExpireDurationArg(),
                replyToId = replyId
            ).onSuccess {
                if (localSettings.value.chatSoundsEnabled) {
                    soundPlayer.playSent()
                }
                queueOfflineAutoReply()
                scheduleMemoryLearning()
            }.onFailure {
                showToast(it.localizedMessage ?: "Failed to send message")
            }
        }
    }

    fun sendPreparedPhotos(photos: List<PreparedPhotoSend>) {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        if (isChatBlocked(room) || photos.isEmpty()) return

        viewModelScope.launch {
            var sent = 0
            photos.forEachIndexed { idx, photo ->
                showToast("Sending photo ${idx + 1} of ${photos.size}…")
                val maxDim = if (photo.isHd) 1600 else 960
                val maxBytes = if (photo.isHd) 490_000 else 240_000
                val b64 = MediaUtils.compressBitmapToBase64(photo.bitmap, maxDimension = maxDim, maxBytes = maxBytes)
                if (b64.isNotBlank()) {
                    val replyId = _replyTo.value?.id.orEmpty()
                    val durationArg = if (photo.isViewOnce) VIEW_ONCE_MEDIA_MARKER else computeExpireDurationArg()
                    chatRepo.sendMessage(
                        roomId = roomId,
                        memberUids = room.memberUids,
                        type = MessageType.IMAGE,
                        text = photo.caption,
                        mediaPayload = b64,
                        mediaDurationMs = durationArg,
                        replyToId = replyId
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
                showToast(if (photos.size == 1) "Photo sent" else "Sent $sent of ${photos.size} photos")
                queueOfflineAutoReply()
            }
        }
    }

    fun startVoiceRecording() {
        val room = (roomState.value as? UiState.Success)?.data ?: return
        if (isChatBlocked(room) || _isRecording.value) return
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
        if (!_isRecording.value || isChatBlocked(room)) return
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
            chatRepo.sendMessage(
                roomId = roomId,
                memberUids = room.memberUids,
                type = MessageType.AUDIO,
                mediaPayload = b64,
                mediaDurationMs = durationMs,
                replyToId = replyId
            ).onSuccess {
                if (localSettings.value.chatSoundsEnabled) {
                    soundPlayer.playSent()
                }
                queueOfflineAutoReply()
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
                // Paused in place; keep progress frozen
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
        if (message.deleted) return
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
                    MessageType.TEXT -> Unit
                }
            }

            val recentLog = windowMsgs.joinToString("\n") { m ->
                val who = if (m.senderId == currentUserId) "Me: " else "Friend: "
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

    private fun queueOfflineAutoReply() {
        autoReplyJob?.cancel()
        autoReplyJob = viewModelScope.launch {
            delay(5000L)
            runOfflineAutoReply()
        }
    }

    private suspend fun runOfflineAutoReply() {
        if (autoReplyInFlight) return
        val room = (roomState.value as? UiState.Success)?.data ?: return
        val partner = partnerMember.value ?: return
        if (!partner.autoReplyEnabled || room.blockedBy.isNotEmpty()) return
        if (partner.online || partner.lastSeenMs <= 0L) return
        if (System.currentTimeMillis() - partner.lastSeenMs < 120_000L) return

        val messages = (messagesState.value as? UiState.Success)?.data.orEmpty()
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val partnerAutoMsgs = messages.filter { it.autoReply && it.senderId == partner.userId }
        val todayAutoCount = partnerAutoMsgs.count {
            SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(it.clientTimeMs)) == today
        }
        if (todayAutoCount >= 20) return

        val recentFixedSent = partnerAutoMsgs.any {
            it.clientTimeMs > partner.lastSeenMs && System.currentTimeMillis() - it.clientTimeMs < 1_800_000L
        }
        if (recentFixedSent && !partner.autoReplyAiEnabled) return

        autoReplyInFlight = true
        try {
            val statusNote = partner.autoReplyText.ifBlank { DEFAULT_AUTO_REPLY_TEXT }
            var aiAnswer: String? = null
            if (partner.autoReplyAiEnabled) {
                val latestFromMe = messages
                    .filter { it.senderId == currentUserId && !it.deleted && it.clientTimeMs > partner.lastSeenMs }
                    .takeLast(3)
                    .mapNotNull { m ->
                        when (m.resolvedType()) {
                            MessageType.TEXT -> m.text
                            MessageType.IMAGE -> "[sent a photo]"
                            MessageType.AUDIO -> _aiResults.value[m.id]?.let { "[voice message] $it" }
                                ?: "[sent a voice message]"
                        }
                    }
                    .joinToString("\n")

                if (latestFromMe.isNotBlank()) {
                    val history = messages
                        .filter { it.resolvedType() == MessageType.TEXT && !it.deleted && partner.userId !in it.hiddenFor }
                        .takeLast(20)
                        .joinToString("\n") { m ->
                            val who = when {
                                m.autoReply -> "MewChat AI: "
                                m.senderId == currentUserId -> "Friend: "
                                else -> "${partner.displayName}: "
                            }
                            "$who${m.text.take(300)}"
                        }
                    aiAnswer = aiRepo.generateAutoReply(
                        ownerName = partner.displayName.ifBlank { "Friend" },
                        statusNote = statusNote,
                        publicCard = partner.publicMemoryCard,
                        recentHistory = history,
                        latestFromFriend = latestFromMe
                    ).getOrNull()
                }
            }

            val combined = listOfNotNull(
                if (recentFixedSent) null else statusNote,
                aiAnswer?.takeIf { it.isNotBlank() }
            ).joinToString("\n\n")

            if (combined.isNotBlank()) {
                chatRepo.sendMessage(
                    roomId = roomId,
                    memberUids = room.memberUids,
                    type = MessageType.TEXT,
                    text = combined,
                    autoReplySenderId = partner.userId
                )
            }
        } finally {
            autoReplyInFlight = false
        }
    }

    private fun scheduleMemoryLearning() {
        learnSoonJob?.cancel()
        learnSoonJob = viewModelScope.launch {
            delay(60_000L)
            learnMemory(manual = false)
        }
    }

    fun learnMemory(manual: Boolean) {
        if (_isLearningMemory.value) return
        val meta = memoryMeta.value
        if (!manual && !meta.learnEnabled) return
        val all = (messagesState.value as? UiState.Success)?.data.orEmpty()
        val ownNew = all.filter {
            it.senderId == currentUserId &&
                !it.autoReply &&
                it.resolvedType() == MessageType.TEXT &&
                !it.deleted &&
                it.clientTimeMs > meta.lastLearnedEpochMs
        }
        if (ownNew.isEmpty()) {
            if (manual) showToast("No new messages to learn from yet")
            return
        }
        if (!manual && (ownNew.size < 8 || System.currentTimeMillis() - meta.lastRunEpochMs < 900_000L)) {
            return
        }

        _isLearningMemory.value = true
        val latestTs = ownNew.maxOf { it.clientTimeMs }
        viewModelScope.launch {
            try {
                val contextLog = all
                    .filter { it.resolvedType() == MessageType.TEXT && !it.deleted && !it.autoReply }
                    .filter { it.clientTimeMs > meta.lastLearnedEpochMs - 3_600_000L }
                    .takeLast(if (meta.lastLearnedEpochMs > 0L) 60 else 120)
                    .joinToString("\n") { m ->
                        val who = if (m.senderId == currentUserId) "ME: " else "OTHER: "
                        who + m.text.take(300)
                    }

                val currentItems = memoryItems.value
                aiRepo.learnDigitalProfile(currentItems, contextLog)
                    .onSuccess { delta ->
                        var count = currentItems.size
                        var changes = 0
                        delta.add.forEach { entry ->
                            if (count < 80 && currentItems.none { it.text == entry.text }) {
                                chatRepo.addMemoryItem(entry.category, entry.text, createdBy = "AI")
                                count++
                                changes++
                            }
                        }
                        delta.update.forEach { upd ->
                            val target = currentItems.firstOrNull { it.id == upd.id }
                            if (target != null && target.createdBy != "USER") {
                                chatRepo.updateMemoryItem(upd.id, upd.text)
                                changes++
                            }
                        }
                        delta.removeIds.forEach { id ->
                            val target = currentItems.firstOrNull { it.id == id }
                            if (target != null && target.createdBy != "USER") {
                                chatRepo.deleteMemoryItem(id)
                                changes++
                            }
                        }
                        chatRepo.updateMemoryMeta(
                            learnEnabled = meta.learnEnabled,
                            lastLearnedMs = latestTs,
                            lastRunMs = System.currentTimeMillis()
                        )
                        if (manual) {
                            showToast(
                                if (changes > 0) "Digital profile updated ($changes changes)"
                                else "Nothing new found to add"
                            )
                        }
                    }
                    .onFailure {
                        if (manual) showToast(it.localizedMessage ?: "MewChat AI couldn't update your profile")
                    }
            } finally {
                _isLearningMemory.value = false
            }
        }
    }

    fun addManualMemory(category: String, text: String) {
        viewModelScope.launch {
            chatRepo.addMemoryItem(category, text, createdBy = "USER")
                .onFailure { showToast(it.localizedMessage ?: "Couldn't add item") }
        }
    }

    fun editMemory(itemId: String, text: String) {
        viewModelScope.launch {
            chatRepo.updateMemoryItem(itemId, text)
                .onFailure { showToast("Couldn't edit item") }
        }
    }

    fun toggleMemoryPrivacy(item: MemoryItem) {
        viewModelScope.launch {
            chatRepo.toggleMemoryPrivacy(item)
        }
    }

    fun deleteMemory(itemId: String) {
        viewModelScope.launch {
            chatRepo.deleteMemoryItem(itemId)
        }
    }

    fun setMemoryLearnEnabled(enabled: Boolean) {
        val meta = memoryMeta.value
        viewModelScope.launch {
            chatRepo.updateMemoryMeta(enabled, meta.lastLearnedEpochMs, meta.lastRunEpochMs)
        }
    }

    fun saveProfile(displayName: String, phoneLabel: String, avatarUri: Uri? = null) {
        viewModelScope.launch {
            val avatarB64 = if (avatarUri != null) {
                showToast("Updating photo…")
                MediaUtils.compressUriToBase64(appContext, avatarUri, maxDimension = 256, maxBytes = 75_000)
            } else null
            chatRepo.updateProfile(roomId, displayName, phoneLabel, avatarB64)
                .onSuccess { showToast(if (avatarUri != null) "Photo updated" else "Profile saved") }
                .onFailure { showToast(it.localizedMessage ?: "Couldn't save profile") }
        }
    }

    fun saveProfileBitmap(displayName: String, phoneLabel: String, bitmap: Bitmap) {
        viewModelScope.launch {
            showToast("Updating photo…")
            val avatarB64 = MediaUtils.compressBitmapToBase64(bitmap, maxDimension = 256, maxBytes = 75_000)
            chatRepo.updateProfile(roomId, displayName, phoneLabel, avatarB64)
                .onSuccess { showToast("Profile photo updated") }
                .onFailure { showToast(it.localizedMessage ?: "Couldn't update photo") }
        }
    }

    fun updateReadReceipts(enabled: Boolean) {
        viewModelScope.launch {
            chatRepo.updateReadReceiptsSetting(roomId, enabled)
                .onSuccess { showToast(if (enabled) "Read receipts on" else "Read receipts off") }
                .onFailure { showToast("Couldn't update read receipts") }
        }
    }

    fun updateAutoReply(enabled: Boolean, aiEnabled: Boolean, text: String, notice: String? = null) {
        viewModelScope.launch {
            chatRepo.updateAutoReplySettings(roomId, enabled, aiEnabled, text)
                .onSuccess { if (!notice.isNullOrBlank()) showToast(notice) }
                .onFailure { showToast("Couldn't update auto-reply") }
        }
    }

    fun setAppTheme(theme: AppThemeStyle) {
        viewModelScope.launch {
            prefsRepo.setAppTheme(theme)
            showToast("Theme changed to ${theme.label}")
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

    fun leaveRoom() {
        viewModelScope.launch {
            chatRepo.updatePresence(roomId, online = false, typing = false)
            prefsRepo.setCachedRoomId("")
            chatRepo.leaveRoom()
        }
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

    fun isChatBlocked(room: ChatRoom): Boolean = room.blockedBy.isNotEmpty()

    override fun onCleared() {
        super.onCleared()
        recordMeterJob?.cancel()
        audioProgressJob?.cancel()
        voiceRecorder.stopAndDiscard()
        voicePlayer.stop()
        soundPlayer.release()
    }
}

private data class Tuple4<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
