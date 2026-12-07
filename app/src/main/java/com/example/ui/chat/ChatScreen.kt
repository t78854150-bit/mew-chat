package com.example.ui.chat

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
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
import androidx.compose.runtime.getValue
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ChatMessage
import com.example.data.UiState
import com.example.ui.theme.MewOnlineGreen
import com.example.ui.theme.MewUrgentRed
import com.example.ui.theme.MewVioletBright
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
    val playingAudioId by viewModel.playingAudioId.collectAsStateWithLifecycle()
    val awaySummary by viewModel.awaySummary.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var selectedMessageForSheet by remember { mutableStateOf<ChatMessage?>(null) }
    var fullScreenPhotoBase64 by remember { mutableStateOf<String?>(null) }
    var flashedId by remember { mutableStateOf<String?>(null) }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.sendImages(uris)
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.toggleVoiceRecording()
        } else {
            viewModel.showToast("Microphone permission is needed for voice messages")
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* handled gracefully */ }

    DisposableEffect(Unit) {
        viewModel.onChatVisibilityChanged(true)
        onDispose { viewModel.onChatVisibilityChanged(false) }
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
    val visibleMessages = remember(allMessages, viewModel.currentUserId) {
        allMessages.filter { viewModel.currentUserId !in it.hiddenFor }
    }
    val messageMap = remember(allMessages) { allMessages.associateBy { it.id } }

    LaunchedEffect(visibleMessages.size) {
        if (visibleMessages.isNotEmpty() && highlightMessageId == null) {
            listState.animateScrollToItem(visibleMessages.lastIndex)
        }
    }

    LaunchedEffect(highlightMessageId, visibleMessages.size) {
        if (!highlightMessageId.isNullOrBlank()) {
            val idx = visibleMessages.indexOfFirst { it.id == highlightMessageId }
            if (idx >= 0) {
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
        else -> formatLastSeen(partnerMember?.lastSeenMs ?: 0L)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(wallpaperBrush(localSettings.wallpaperIndex, localSettings.darkTheme))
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
                            .border(1.dp, MewVioletBright.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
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
                if (pinnedMsg != null && !pinnedMsg.deleted) {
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
                                            isPlayingAudio = playingAudioId == msg.id,
                                            isHighlighted = flashedId == msg.id,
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
                                            onImageClick = { b64 -> fullScreenPhotoBase64 = b64 },
                                            onPlayAudio = { viewModel.toggleAudioPlayback(msg) },
                                            onTranscribeAudio = { viewModel.transcribeVoiceMessage(msg) }
                                        )
                                    }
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
                                    color = MewVioletBright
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
                                onClick = {
                                    multiPhotoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.testTag("composer_photo_button")
                            ) {
                                Icon(
                                    Icons.Default.AddPhotoAlternate,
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
                                    if (isRecording) {
                                        viewModel.toggleVoiceRecording()
                                    } else {
                                        val hasMic = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (hasMic) {
                                            viewModel.toggleVoiceRecording()
                                        } else {
                                            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(if (isRecording) MewUrgentRed.copy(alpha = 0.2f) else Color.Transparent)
                                    .testTag("composer_mic_button")
                            ) {
                                Icon(
                                    imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                                    contentDescription = if (isRecording) "Stop and send voice message" else "Record voice message",
                                    tint = if (isRecording) MewUrgentRed else MaterialTheme.colorScheme.primary
                                )
                            }

                            IconButton(
                                onClick = { viewModel.sendTextOrSaveEdit() },
                                enabled = composerText.isNotBlank(),
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (composerText.isNotBlank()) MewVioletBright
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
            onSuggestReplies = { viewModel.suggestRepliesFor(msg) },
            onHideForMe = { viewModel.hideForMe(msg) },
            onDeleteForEveryone = { viewModel.deleteForEveryone(msg) }
        )
    }

    fullScreenPhotoBase64?.let { b64 ->
        FullScreenPhotoDialog(
            base64 = b64,
            onDismiss = { fullScreenPhotoBase64 = null },
            onSave = { viewModel.savePhotoToGallery(b64) }
        )
    }
}
