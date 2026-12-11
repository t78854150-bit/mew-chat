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
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.CallType
import com.example.data.ChatMessage
import com.example.data.MessageType
import com.example.data.NetworkMonitor
import com.example.data.UiState
import com.example.media.LinkUtils
import com.example.ui.media.ImageReviewEditorDialog
import com.example.ui.media.InAppBrowserDialog
import com.example.ui.theme.MewOnlineGreen
import com.example.ui.theme.appChatBackgroundBrush
import com.example.ui.theme.str
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    highlightMessageId: String?,
    onHighlightConsumed: () -> Unit,
    onBack: () -> Unit,
    onOpenContactInfo: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenSettings: () -> Unit,
    onStartCall: (partnerUid: String, partnerName: String, partnerAvatarBase64: String, callType: CallType) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isOnline by NetworkMonitor.observeIsOnline(context).collectAsStateWithLifecycle()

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
    var showAttachmentMenu by remember { mutableStateOf(false) }
    var showHeaderMenu by remember { mutableStateOf(false) }
    var pendingCallType by remember { mutableStateOf<CallType?>(null) }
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

    val callPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val reqType = pendingCallType
        pendingCallType = null
        if (reqType == null) return@rememberLauncherForActivityResult
        val hasMic = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val hasCam = reqType != CallType.VIDEO ||
            grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (hasMic && hasCam) {
            val activeRoom = (roomState as? UiState.Success)?.data
            val partnerUid = partnerMember?.userId?.takeIf { it.isNotBlank() }
                ?: activeRoom?.memberUids?.firstOrNull { it != viewModel.currentUserId }.orEmpty()
            if (partnerUid.isNotBlank()) {
                val pName = partnerMember?.displayName?.ifBlank { "Mew Friend" } ?: "Mew Friend"
                onStartCall(partnerUid, pName, partnerMember?.avatarBase64.orEmpty(), reqType)
            }
        } else {
            viewModel.showToast(
                if (reqType == CallType.VIDEO) "Microphone & camera permissions are needed for video calls"
                else "Microphone permission is needed for voice calls"
            )
        }
    }

    fun launchCallWithPermissions(callType: CallType) {
        val activeRoom = (roomState as? UiState.Success)?.data
        if (activeRoom != null && viewModel.isChatBlocked(activeRoom)) {
            viewModel.showToast("Unblock this chat before calling")
            return
        }
        val partnerUid = partnerMember?.userId?.takeIf { it.isNotBlank() }
            ?: activeRoom?.memberUids?.firstOrNull { it != viewModel.currentUserId }.orEmpty()
        if (partnerUid.isBlank()) {
            viewModel.showToast("Friend session is still loading…")
            return
        }
        val requiredPerms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (callType == CallType.VIDEO) requiredPerms += Manifest.permission.CAMERA
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requiredPerms += Manifest.permission.BLUETOOTH_CONNECT
        }
        val missing = requiredPerms.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        val criticalMissing = Manifest.permission.RECORD_AUDIO in missing ||
            (callType == CallType.VIDEO && Manifest.permission.CAMERA in missing)
        if (criticalMissing) {
            pendingCallType = callType
            callPermissionLauncher.launch(missing.toTypedArray())
        } else {
            val pName = partnerMember?.displayName?.ifBlank { "Mew Friend" } ?: "Mew Friend"
            onStartCall(partnerUid, pName, partnerMember?.avatarBase64.orEmpty(), callType)
        }
    }

    BackHandler {
        when {
            showAttachmentMenu -> showAttachmentMenu = false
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
            else -> onBack()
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
    val myAvatarBase64 = remember(myMember, viewModel) {
        myMember?.avatarBase64?.ifBlank { null } ?: viewModel.fallbackOwnAvatar()
    }
    val partnerName = partnerMember?.displayName?.ifBlank { "Mew Friend" } ?: "Mew Friend"
    val subtitle = when {
        partnerMember == null -> str("End-to-end encrypted", "এন্ড-টু-এন্ড এনক্রিপ্টেড")
        partnerMember?.typing == true -> str("typing…", "টাইপ করছে…")
        partnerMember?.online == true -> str("Online", "অনলাইন")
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
                            .padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("chat_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to chats")
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenContactInfo)
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .testTag("chat_header_contact_button"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MemberAvatar(
                                name = partnerName,
                                avatarBase64 = partnerMember?.avatarBase64.orEmpty(),
                                sizeDp = 40,
                                onlineDot = partnerMember?.online == true
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = partnerName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = "End-to-end encrypted",
                                        tint = MewOnlineGreen,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (partnerMember?.online == true || partnerMember?.typing == true) {
                                        MewOnlineGreen
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = { launchCallWithPermissions(CallType.AUDIO) },
                            modifier = Modifier.testTag("chat_voice_call_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = "Voice Call",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = { launchCallWithPermissions(CallType.VIDEO) },
                            modifier = Modifier.testTag("chat_video_call_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = "Video Call",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { showHeaderMenu = true },
                                modifier = Modifier.testTag("chat_more_menu_button")
                            ) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More chat options")
                            }
                            DropdownMenu(
                                expanded = showHeaderMenu,
                                onDismissRequest = { showHeaderMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(str("Search chat", "চ্যাট খুঁজুন")) },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                    onClick = {
                                        showHeaderMenu = false
                                        onOpenSearch()
                                    },
                                    modifier = Modifier.testTag("chat_search_button")
                                )
                                DropdownMenuItem(
                                    text = { Text(str("Shared photos", "শেয়ার করা ছবি")) },
                                    leadingIcon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                                    onClick = {
                                        showHeaderMenu = false
                                        onOpenGallery()
                                    },
                                    modifier = Modifier.testTag("chat_gallery_button")
                                )
                                DropdownMenuItem(
                                    text = { Text(str("Settings", "সেটিংস")) },
                                    leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                    onClick = {
                                        showHeaderMenu = false
                                        onOpenSettings()
                                    },
                                    modifier = Modifier.testTag("chat_settings_button")
                                )
                            }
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
                AnimatedVisibility(visible = !isOnline) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chat_offline_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = str(
                                    "You are offline — messages will send once connected",
                                    "আপনি অফলাইনে আছেন — সংযোগ পেলে মেসেজ চলে যাবে"
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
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

                // Messages List
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (val state = messagesState) {
                        UiState.Loading -> {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }
                        is UiState.Error -> {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                tonalElevation = 4.dp,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(24.dp)
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.35f),
                                        RoundedCornerShape(22.dp)
                                    )
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = state.message,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Center
                                    )
                                    Button(
                                        onClick = { viewModel.retryConnection() },
                                        shape = CircleShape,
                                        modifier = Modifier.testTag("chat_reconnect_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(str("Reconnect", "পুনরায় সংযুক্ত হন"))
                                    }
                                }
                            }
                        }
                        is UiState.Success -> {
                            if (visibleMessages.isEmpty()) {
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(24.dp),
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Lock,
                                                contentDescription = null,
                                                tint = MewOnlineGreen,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = str("End-to-End Encrypted", "এন্ড-টু-এন্ড এনক্রিপ্টেড"),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MewOnlineGreen,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        Text(
                                            text = str(
                                                "Messages, photos, and voice notes in this chat are encrypted on your device. Say hello!",
                                                "এই চ্যাটের মেসেজ, ছবি ও ভয়েস নোট আপনার ডিভাইসে এনক্রিপ্ট করা। কথা শুরু করুন!"
                                            ),
                                            style = MaterialTheme.typography.bodyMedium,
                                            textAlign = TextAlign.Center,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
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
                                            myAvatarBase64 = myAvatarBase64,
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

                    if (showAttachmentMenu) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { showAttachmentMenu = false }
                        )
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
                    editingMessage != null -> str("Editing message", "মেসেজ এডিট করছেন")
                    replyTo != null -> str(
                        "Replying to ${if (replyTo?.senderId == viewModel.currentUserId) myName else partnerName}",
                        "${if (replyTo?.senderId == viewModel.currentUserId) myName else partnerName}-কে উত্তর দিচ্ছেন"
                    )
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
                            .padding(12.dp)
                            .clickable(onClick = onOpenContactInfo),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = str(
                                "This chat is currently blocked. Tap here to manage block status.",
                                "এই চ্যাটটি ব্লক করা আছে। পরিবর্তন করতে এখানে ট্যাপ করুন।"
                            ),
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
                    Column(modifier = Modifier.fillMaxWidth()) {
                        AnimatedVisibility(
                            visible = showAttachmentMenu,
                            enter = fadeIn(tween(150)) +
                                expandVertically(expandFrom = Alignment.Bottom) +
                                scaleIn(
                                    initialScale = 0.86f,
                                    transformOrigin = TransformOrigin(0.10f, 1f)
                                ),
                            exit = fadeOut(tween(120)) +
                                shrinkVertically(shrinkTowards = Alignment.Bottom) +
                                scaleOut(
                                    targetScale = 0.86f,
                                    transformOrigin = TransformOrigin(0.10f, 1f)
                                ),
                            modifier = Modifier
                                .align(Alignment.Start)
                                .padding(start = 12.dp, bottom = 4.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                                shadowElevation = 10.dp,
                                tonalElevation = 6.dp,
                                modifier = Modifier
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                        RoundedCornerShape(24.dp)
                                    )
                                    .testTag("composer_attachment_tray")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable {
                                                showAttachmentMenu = false
                                                multiPhotoPicker.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("attach_option_gallery")
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(50.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.linearGradient(
                                                        listOf(Color(0xFF7C3AED), Color(0xFFEC4899))
                                                    )
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PhotoLibrary,
                                                contentDescription = "Select From Gallery",
                                                tint = Color.White,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                        Text(
                                            text = str("Gallery", "গ্যালারি"),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable {
                                                showAttachmentMenu = false
                                                if (ContextCompat.checkSelfPermission(
                                                        context,
                                                        Manifest.permission.CAMERA
                                                    ) == PackageManager.PERMISSION_GRANTED
                                                ) {
                                                    cameraPreviewLauncher.launch(null)
                                                } else {
                                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("attach_option_camera")
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(50.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.linearGradient(
                                                        listOf(Color(0xFF0EA5E9), Color(0xFF10B981))
                                                    )
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PhotoCamera,
                                                contentDescription = "Take Photo with Camera",
                                                tint = Color.White,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                        Text(
                                            text = str("Camera", "ক্যামেরা"),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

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
                                    onClick = { showAttachmentMenu = !showAttachmentMenu },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (showAttachmentMenu) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                            else Color.Transparent
                                        )
                                        .testTag("composer_attach_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AttachFile,
                                        contentDescription = "Attach media",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.rotate(35f)
                                    )
                                }

                                OutlinedTextField(
                                    value = composerText,
                                    onValueChange = {
                                        if (showAttachmentMenu) showAttachmentMenu = false
                                        viewModel.onComposerChanged(it)
                                    },
                                    placeholder = { Text(str("Message…", "মেসেজ লিখুন…")) },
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
                                        showAttachmentMenu = false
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
                                    onClick = {
                                        showAttachmentMenu = false
                                        viewModel.sendTextOrSaveEdit()
                                    },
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

}
