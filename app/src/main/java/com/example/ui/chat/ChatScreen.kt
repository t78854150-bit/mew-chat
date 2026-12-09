package com.example.ui.chat

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ChatMessage
import com.example.data.MessageType
import com.example.data.UiState
import com.example.media.LinkUtils
import com.example.ui.media.ImageReviewEditorDialog
import com.example.ui.media.InAppBrowserDialog
import com.example.ui.theme.MewOnlineGreen
import com.example.ui.theme.appChatBackgroundBrush
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    highlightMessageId: String?,
    onHighlightConsumed: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val roomState by viewModel.roomState.collectAsStateWithLifecycle()
    val myMember by viewModel.myMember.collectAsStateWithLifecycle()
    val partnerMember by viewModel.partnerMember.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val localSettings by viewModel.localSettings.collectAsStateWithLifecycle()
    val composerText by viewModel.composerText.collectAsStateWithLifecycle()
    val replyTo by viewModel.replyTo.collectAsStateWithLifecycle()
    val editingMessage by viewModel.editingMessage.collectAsStateWithLifecycle()
    val aiResults by viewModel.aiResults.collectAsStateWithLifecycle()
    val aiBusyIds by viewModel.aiBusyIds.collectAsStateWithLifecycle()
    val replySuggestions by viewModel.replySuggestions.collectAsStateWithLifecycle()
    val isRecording by viewModel.isRecording.collectAsStateWithLifecycle()
    val isRecordingPaused by viewModel.isRecordingPaused.collectAsStateWithLifecycle()
    val recordingElapsedMs by viewModel.recordingElapsedMs.collectAsStateWithLifecycle()
    val recordingAmplitudes by viewModel.recordingAmplitudes.collectAsStateWithLifecycle()
    val playingAudioId by viewModel.playingAudioId.collectAsStateWithLifecycle()
    val activeAudioId by viewModel.activeAudioId.collectAsStateWithLifecycle()
    val audioProgress by viewModel.audioProgress.collectAsStateWithLifecycle()
    val audioPositionMs by viewModel.audioPositionMs.collectAsStateWithLifecycle()
    val audioSpeed by viewModel.audioSpeed.collectAsStateWithLifecycle()
    val awaySummary by viewModel.awaySummary.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val composerLinkPreview by viewModel.composerLinkPreview.collectAsStateWithLifecycle()
    val composerPreviewUrl by viewModel.composerPreviewUrl.collectAsStateWithLifecycle()
    val isFetchingLinkPreview by viewModel.isFetchingLinkPreview.collectAsStateWithLifecycle()
    val linkPreviewCache by viewModel.linkPreviewCache.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var selectedMessageForSheet by remember { mutableStateOf<ChatMessage?>(null) }
    var fullScreenPhoto by remember { mutableStateOf<Pair<String, String>?>(null) }
    var activeViewOnceMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var inAppBrowserUrl by remember { mutableStateOf<String?>(null) }
    var pendingEditorUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var showImageSourceDialog by remember { mutableStateOf(false) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }
    var flashedId by remember { mutableStateOf<String?>(null) }
    var initialScrollDone by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lastSeenBottomMsgTs by remember { mutableLongStateOf(0L) }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris ->
        if (uris.isNotEmpty()) {
            pendingEditorUris = uris
        }
    }

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            viewModel.sendPreparedPhotos(listOf(com.example.ui.media.PreparedPhotoSend(bitmap = bitmap, caption = "", isHd = false)))
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraPreviewLauncher.launch(null)
        } else {
            viewModel.showToast("Camera permission is needed to take photo")
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startVoiceRecording()
        } else {
            viewModel.showToast("Microphone permission is needed for voice messages")
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* handled gracefully */ }

    BackHandler {
        when {
            inAppBrowserUrl != null -> inAppBrowserUrl = null
            activeViewOnceMessage != null -> {
                val closing = activeViewOnceMessage
                activeViewOnceMessage = null
                if (closing != null) viewModel.consumeViewOncePhoto(closing)
            }
            fullScreenPhoto != null -> fullScreenPhoto = null
            pendingEditorUris.isNotEmpty() -> pendingEditorUris = emptyList()
            selectedMessageForSheet != null -> selectedMessageForSheet = null
            editingMessage != null || replyTo != null -> viewModel.cancelReplyOrEdit()
            else -> showExitConfirmDialog = true
        }
    }

    DisposableEffect(Unit) {
        viewModel.onChatVisibilityChanged(true)
        onDispose { viewModel.onChatVisibilityChanged(false) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(15_000L)
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            delay(350L)
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted && localSettings.notificationsEnabled) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    val room = (roomState as? UiState.Success)?.data
    val allMessages = (messagesState as? UiState.Success)?.data.orEmpty()
    val visibleMessages = remember(allMessages, viewModel.currentUserId, nowMs) {
        allMessages.filter { viewModel.currentUserId !in it.hiddenFor && !it.isExpiredAt(nowMs) }
    }
    val messageMap = remember(allMessages) { allMessages.associateBy { it.id } }

    val showScrollToBottom by remember(visibleMessages.size) {
        derivedStateOf {
            visibleMessages.isNotEmpty() && listState.canScrollForward
        }
    }

    LaunchedEffect(visibleMessages.size, listState.canScrollForward) {
        if (!listState.canScrollForward && visibleMessages.isNotEmpty()) {
            val latest = visibleMessages.last().clientTimeMs
            if (latest > lastSeenBottomMsgTs) {
                lastSeenBottomMsgTs = latest
            }
        }
    }

    val unreadBelowCount by remember(visibleMessages, lastSeenBottomMsgTs, showScrollToBottom) {
        derivedStateOf {
            if (!showScrollToBottom || lastSeenBottomMsgTs == 0L) 0
            else visibleMessages.count {
                it.senderId != viewModel.currentUserId &&
                    !it.deleted &&
                    it.clientTimeMs > lastSeenBottomMsgTs
            }
        }
    }

    LaunchedEffect(visibleMessages.size, highlightMessageId) {
        if (visibleMessages.isNotEmpty() && highlightMessageId == null) {
            val targetIdx = if (partnerMember?.typing == true) visibleMessages.size else visibleMessages.lastIndex
            if (!initialScrollDone) {
                listState.scrollToItem(targetIdx)
                initialScrollDone = true
            } else {
                val lastSenderIsMe = visibleMessages.lastOrNull()?.senderId == viewModel.currentUserId
                if (lastSenderIsMe || !listState.canScrollForward) {
                    listState.animateScrollToItem(targetIdx)
                }
            }
        }
    }

    LaunchedEffect(partnerMember?.typing) {
        if (partnerMember?.typing == true && visibleMessages.isNotEmpty() && !listState.canScrollForward) {
            listState.animateScrollToItem(visibleMessages.size)
        }
    }

    LaunchedEffect(highlightMessageId, visibleMessages.size) {
        if (!highlightMessageId.isNullOrBlank()) {
            val idx = visibleMessages.indexOfFirst { it.id == highlightMessageId }
            if (idx >= 0) {
                initialScrollDone = true
                listState.animateScrollToItem(idx)
                flashedId = highlightMessageId
                delay(1800L)
                flashedId = null
            }
            onHighlightConsumed()
        }
    }

    val myName = myMember?.displayName?.ifBlank { "Me" } ?: "Me"
    val partnerName = partnerMember?.displayName?.ifBlank { "Friend" } ?: "Mew Friend"
    val subtitle = when {
        partnerMember == null -> "Waiting for friend…"
        partnerMember?.typing == true -> "typing…"
        partnerMember?.online == true -> "Online"
        else -> formatLastSeen(partnerMember?.lastSeenMs ?: 0L, nowMs)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(appChatBackgroundBrush())
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    tonalElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MemberAvatar(
                            name = partnerName,
                            avatarBase64 = partnerMember?.avatarBase64.orEmpty(),
                            sizeDp = 42,
                            onlineDot = partnerMember?.online == true
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = partnerName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (partnerMember?.online == true || partnerMember?.typing == true) {
                                    MewOnlineGreen
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onOpenSearch, modifier = Modifier.testTag("chat_search_button")) {
                            Icon(Icons.Default.Search, contentDescription = "Search chat")
                        }
                        IconButton(onClick = onOpenGallery, modifier = Modifier.testTag("chat_gallery_button")) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = "Shared photos")
                        }
                        IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("chat_settings_button")) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings")
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
                    .navigationBarsPadding()
                    .imePadding()
                    .widthIn(max = 700.dp)
                    .align(Alignment.Center)
            ) {
                // Waiting-for-friend banner
                if (room != null && room.memberUids.size < 2) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
                    ) {
                        Text(
                            text = "Your friend hasn't signed up yet — once they log in with their number, you'll be connected automatically.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }

                // Pinned message bar
                val pinnedMsg = room?.pinnedMessageId?.takeIf { it.isNotBlank() }?.let { messageMap[it] }
                if (pinnedMsg != null && !pinnedMsg.deleted && viewModel.currentUserId !in pinnedMsg.hiddenFor && !pinnedMsg.isExpiredAt(nowMs)) {
                    PinnedMessageBar(
                        message = pinnedMsg,
                        onJump = {
                            val idx = visibleMessages.indexOfFirst { it.id == pinnedMsg.id }
                            if (idx >= 0) {
                                scope.launch {
                                    listState.animateScrollToItem(idx)
                                    flashedId = pinnedMsg.id
                                    delay(1600L)
                                    flashedId = null
                                }
                            }
                        },
                        onUnpin = { viewModel.togglePin(pinnedMsg) }
                    )
                }

                AwaySummaryCard(
                    state = awaySummary,
                    onSummarizeNow = { viewModel.summarizeAwayNow() },
                    onDismiss = { viewModel.dismissAwayCard() }
                )

                // Messages List
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (val state = messagesState) {
                        UiState.Loading -> {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }
                        is UiState.Error -> {
                            Text(
                                text = state.message,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(24.dp)
                            )
                        }
                        is UiState.Success -> {
                            if (visibleMessages.isEmpty()) {
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(24.dp),
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                                ) {
                                    Text(
                                        text = "Say hello to your friend 👋",
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp)
                                    )
                                }
                            } else {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(vertical = 10.dp)
                                ) {
                                    itemsIndexed(
                                        items = visibleMessages,
                                        key = { _, msg -> msg.id }
                                    ) { index, msg ->
                                        val prev = visibleMessages.getOrNull(index - 1)
                                        val showDateDivider = prev == null ||
                                            formatDayLabel(prev.clientTimeMs) != formatDayLabel(msg.clientTimeMs)
                                        if (showDateDivider) {
                                            DateDividerChip(msg.clientTimeMs)
                                        }
                                        if (!msg.deleted && msg.resolvedType() == MessageType.TEXT && msg.mediaPayload.isBlank()) {
                                            LaunchedEffect(msg.id, msg.text) {
                                                viewModel.ensureLinkPreviewForMessage(msg)
                                            }
                                        }
                                        val fallbackPreview = remember(msg.id, msg.text, linkPreviewCache) {
                                            if (msg.resolvedType() == MessageType.TEXT && msg.mediaPayload.isBlank()) {
                                                LinkUtils.extractFirstUrl(msg.text)?.let { linkPreviewCache[it] }
                                            } else null
                                        }
                                        MessageBubbleRow(
                                            message = msg,
                                            isMine = msg.senderId == viewModel.currentUserId,
                                            partnerMember = partnerMember,
                                            myName = myName,
                                            partnerName = partnerName,
                                            currentUid = viewModel.currentUserId,
                                            repliedMessage = msg.replyToId.takeIf { it.isNotBlank() }?.let { messageMap[it] },
                                            aiOutput = aiResults[msg.id],
                                            isAiBusy = msg.id in aiBusyIds,
                                            activeAudioId = activeAudioId,
                                            isPlayingAudio = playingAudioId == msg.id,
                                            audioProgress = audioProgress,
                                            audioPositionMs = audioPositionMs,
                                            audioSpeed = audioSpeed,
                                            isHighlighted = flashedId == msg.id,
                                            fallbackLinkPreview = fallbackPreview,
                                            onLongPress = { selectedMessageForSheet = msg },
                                            onSwipeReply = { viewModel.startReply(msg) },
                                            onJumpToReply = { targetId ->
                                                val idx = visibleMessages.indexOfFirst { it.id == targetId }
                                                if (idx >= 0) {
                                                    scope.launch {
                                                        listState.animateScrollToItem(idx)
                                                        flashedId = targetId
                                                        delay(1600L)
                                                        flashedId = null
                                                    }
                                                }
                                            },
                                            onToggleReaction = { emoji -> viewModel.toggleReaction(msg, emoji) },
                                            onImageClick = { b64, cap -> fullScreenPhoto = b64 to cap },
                                            onOpenViewOncePhoto = { targetMsg ->
                                                if (targetMsg.senderId == viewModel.currentUserId) {
                                                    viewModel.showToast("View-once photo sent to friend")
                                                } else {
                                                    activeViewOnceMessage = targetMsg
                                                }
                                            },
                                            onOpenLink = { url, isVideoHint ->
                                                LinkUtils.openSmartChatLink(context, url, isVideoHint) { webUrl ->
                                                    inAppBrowserUrl = webUrl
                                                }
                                            },
                                            onPlayAudio = { viewModel.toggleAudioPlayback(msg) },
                                            onSeekAudio = { frac -> viewModel.seekAudio(msg, frac) },
                                            onCycleAudioSpeed = { viewModel.cycleAudioSpeed() },
                                            onTranscribeAudio = { viewModel.transcribeVoiceMessage(msg) }
                                        )
                                    }

                                    if (partnerMember?.typing == true) {
                                        item(key = "partner_typing_indicator") {
                                            TypingIndicatorBubble(
                                                partnerName = partnerName,
                                                partnerAvatarBase64 = partnerMember?.avatarBase64.orEmpty()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // WhatsApp-style Scroll-to-Bottom floating button with unread count badge when scrolled up
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showScrollToBottom,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 14.dp, bottom = 14.dp)
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                                shadowElevation = 6.dp,
                                tonalElevation = 4.dp,
                                modifier = Modifier
                                    .padding(top = 6.dp, end = 2.dp)
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                        CircleShape
                                    )
                                    .clickable {
                                        visibleMessages.lastOrNull()?.let {
                                            if (it.clientTimeMs > lastSeenBottomMsgTs) {
                                                lastSeenBottomMsgTs = it.clientTimeMs
                                            }
                                        }
                                        scope.launch {
                                            val lastIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                                            listState.animateScrollToItem(lastIdx)
                                        }
                                    }
                                    .testTag("chat_scroll_to_bottom_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardDoubleArrowDown,
                                        contentDescription = "Scroll to latest message",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            if (unreadBelowCount > 0) {
                                Surface(
                                    shape = CircleShape,
                                    color = MewOnlineGreen,
                                    shadowElevation = 4.dp,
                                    modifier = Modifier.testTag("chat_scroll_unread_badge")
                                ) {
                                    Text(
                                        text = if (unreadBelowCount > 99) "99+" else unreadBelowCount.toString(),
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Smart reply suggestion chips
                AnimatedVisibility(visible = replySuggestions.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(replySuggestions) { chip ->
                            SuggestionChip(
                                onClick = { viewModel.applySuggestion(chip) },
                                label = { Text(chip, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                        item {
                            IconButton(
                                onClick = { viewModel.dismissSuggestions() },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss suggestions", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // Reply or Edit bar
                val activeBannerTitle = when {
                    editingMessage != null -> "Editing message"
                    replyTo != null -> "Replying to ${if (replyTo?.senderId == viewModel.currentUserId) myName else partnerName}"
                    else -> null
                }
                val activeBannerText = editingMessage?.text ?: replyTo?.previewText()
                AnimatedVisibility(visible = activeBannerTitle != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeBannerTitle.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = activeBannerText.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { viewModel.cancelReplyOrEdit() },
                                modifier = Modifier.testTag("cancel_reply_edit_button")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Cancel")
                            }
                        }
                    }
                }

                // Blocked notice or Composer
                if (!isRecording && (room == null || !viewModel.isChatBlocked(room))) {
                    ComposerLinkPreviewBanner(
                        preview = composerLinkPreview,
                        isLoading = isFetchingLinkPreview,
                        loadingUrl = composerPreviewUrl,
                        onDismiss = { viewModel.dismissComposerLinkPreview() }
                    )
                }

                if (room != null && viewModel.isChatBlocked(room)) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = "This chat is currently blocked. Manage block status in Settings -> Profile.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else if (isRecording) {
                    VoiceRecordingBar(
                        elapsedMs = recordingElapsedMs,
                        isPaused = isRecordingPaused,
                        amplitudes = recordingAmplitudes,
                        onDiscard = { viewModel.cancelVoiceRecording() },
                        onTogglePause = { viewModel.pauseOrResumeVoiceRecording() },
                        onSend = { viewModel.sendVoiceRecording() }
                    )
                } else {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                RoundedCornerShape(26.dp)
                            ),
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        tonalElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            IconButton(
                                onClick = { showImageSourceDialog = true },
                                modifier = Modifier.testTag("composer_photo_button")
                            ) {
                                Icon(
                                    Icons.Default.Image,
                                    contentDescription = "Send photos",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }

                            OutlinedTextField(
                                value = composerText,
                                onValueChange = { viewModel.onComposerChanged(it) },
                                placeholder = { Text("Message…") },
                                maxLines = 4,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("composer_text_input"),
                                shape = RoundedCornerShape(20.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent
                                )
                            )

                            IconButton(
                                onClick = {
                                    val hasMic = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasMic) {
                                        viewModel.startVoiceRecording()
                                    } else {
                                        recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .testTag("composer_mic_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Mic,
                                    contentDescription = "Record voice message",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }

                            IconButton(
                                onClick = { viewModel.sendTextOrSaveEdit() },
                                enabled = composerText.isNotBlank(),
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (composerText.isNotBlank()) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .testTag("composer_send_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send message",
                                    tint = if (composerText.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    selectedMessageForSheet?.let { msg ->
        EmojiAndActionSheet(
            message = msg,
            isMine = msg.senderId == viewModel.currentUserId,
            isPinned = room?.pinnedMessageId == msg.id,
            currentUid = viewModel.currentUserId,
            onDismiss = { selectedMessageForSheet = null },
            onReact = { emoji -> viewModel.toggleReaction(msg, emoji) },
            onReply = { viewModel.startReply(msg) },
            onEdit = { viewModel.startEdit(msg) },
            onToggleStar = { viewModel.toggleStar(msg) },
            onTogglePin = { viewModel.togglePin(msg) },
            onCopy = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Message", msg.text))
                viewModel.showToast("Copied")
            },
            onTranslate = { viewModel.translateMessage(msg) },
            onAnalyzePhoto = { viewModel.analyzePhoto(msg) },
            onSuggestReplies = { viewModel.suggestRepliesFor(msg) },
            onHideForMe = { viewModel.hideForMe(msg) },
            onDeleteForEveryone = { viewModel.deleteForEveryone(msg) }
        )
    }

    fullScreenPhoto?.let { (b64, caption) ->
        FullScreenPhotoDialog(
            base64 = b64,
            caption = caption,
            onDismiss = { fullScreenPhoto = null },
            onSaveWithFeedback = { viewModel.savePhotoOnceWithFeedback(b64) }
        )
    }

    activeViewOnceMessage?.let { msg ->
        FullScreenPhotoDialog(
            base64 = msg.mediaPayload,
            caption = msg.text,
            isViewOnce = true,
            onDismiss = {
                activeViewOnceMessage = null
                viewModel.consumeViewOncePhoto(msg)
            },
            onSaveWithFeedback = { "Cannot save view-once photo" }
        )
    }

    inAppBrowserUrl?.let { targetUrl ->
        InAppBrowserDialog(
            initialUrl = targetUrl,
            onDismiss = { inAppBrowserUrl = null }
        )
    }

    if (pendingEditorUris.isNotEmpty()) {
        ImageReviewEditorDialog(
            initialUris = pendingEditorUris,
            onDismiss = { pendingEditorUris = emptyList() },
            onSend = { prepared ->
                pendingEditorUris = emptyList()
                viewModel.sendPreparedPhotos(prepared)
            }
        )
    }

    if (showExitConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showExitConfirmDialog = false },
            title = { Text("Exit Mew Chat?") },
            text = { Text("Do you want to close Mew Chat?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitConfirmDialog = false
                        (context as? Activity)?.finish()
                    },
                    modifier = Modifier.testTag("exit_confirm_yes")
                ) {
                    Text("Yes")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showExitConfirmDialog = false },
                    modifier = Modifier.testTag("exit_confirm_no")
                ) {
                    Text("No")
                }
            }
        )
    }

    if (showImageSourceDialog) {
        AlertDialog(
            onDismissRequest = { showImageSourceDialog = false },
            title = { Text("Send Photo") },
            text = { Text("Choose photo source.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showImageSourceDialog = false
                        multiPhotoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                ) {
                    Text("Select From Gallery")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showImageSourceDialog = false
                        if (ContextCompat.checkSelfPermission(
                                context,
                                android.Manifest.permission.CAMERA
                            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        ) {
                            cameraPreviewLauncher.launch(null)
                        } else {
                            cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
                        }
                    }
                ) {
                    Text("Take Photo with Camera")
                }
            }
        )
    }
}
