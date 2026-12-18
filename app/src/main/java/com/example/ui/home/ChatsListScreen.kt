package com.example.ui.home

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.FaceRetouchingNatural
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.NetworkMonitor
import com.example.data.SharedIntentHandler
import com.example.data.UiState
import com.example.ui.chat.MemberAvatar
import com.example.ui.chat.formatDayLabel
import com.example.ui.chat.formatMessageTime
import com.example.ui.group.JoinGroupInviteDialog
import com.example.ui.theme.MewOnlineGreen
import com.example.ui.theme.MewReadTickBlue
import com.example.ui.theme.str

private enum class ChatsFilterTab { ALL, UNREAD, GROUPS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsListScreen(
    viewModel: ChatsListViewModel,
    onOpenChat: (String) -> Unit,
    onOpenFindFriend: (String) -> Unit,
    onOpenCreateGroup: () -> Unit,
    onOpenOwnProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenWorld: () -> Unit = {},
    onOpenAvatarStudio: () -> Unit = {}
) {
    val context = LocalContext.current
    val isOnline by NetworkMonitor.observeIsOnline(context).collectAsStateWithLifecycle()
    val chatItemsState by viewModel.chatItemsState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val userAccount by viewModel.userAccountFlow.collectAsStateWithLifecycle()
    val pendingSharedText by SharedIntentHandler.incomingSharedText.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showSearchBar by remember { mutableStateOf(false) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }
    var showJoinInviteDialog by remember { mutableStateOf(false) }
    var activeFilter by remember { mutableStateOf(ChatsFilterTab.ALL) }
    var longPressedItem by remember { mutableStateOf<ChatListItem?>(null) }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    BackHandler {
        when {
            longPressedItem != null -> longPressedItem = null
            showJoinInviteDialog -> {
                viewModel.clearInviteLookup()
                showJoinInviteDialog = false
            }
            showExitConfirmDialog -> showExitConfirmDialog = false
            showSearchBar -> {
                showSearchBar = false
                viewModel.onSearchQueryChanged("")
            }
            else -> showExitConfirmDialog = true
        }
    }

    val allChats = (chatItemsState as? UiState.Success)?.data.orEmpty()
    val unreadCount = remember(allChats) { allChats.count { it.hasUnread } }
    val groupCount = remember(allChats) { allChats.count { it.isGroup } }

    val filteredChats = remember(allChats, searchQuery, activeFilter) {
        val tabFiltered = when (activeFilter) {
            ChatsFilterTab.ALL -> allChats
            ChatsFilterTab.UNREAD -> allChats.filter { it.hasUnread }
            ChatsFilterTab.GROUPS -> allChats.filter { it.isGroup }
        }
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) tabFiltered
        else tabFiltered.filter { item ->
            item.partnerName.lowercase().contains(q) ||
                item.partnerPhone.lowercase().contains(q) ||
                item.lastMessagePreview.lowercase().contains(q)
        }
    }
    val looksLikePhoneQuery = remember(searchQuery) {
        searchQuery.count { it.isDigit() } >= 5
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clickable(onClick = onOpenOwnProfile)
                                .testTag("chats_own_avatar_button")
                        ) {
                            MemberAvatar(
                                name = userAccount?.displayName?.ifBlank { "Me" } ?: "Me",
                                avatarBase64 = userAccount?.avatarBase64.orEmpty(),
                                sizeDp = 40,
                                onlineDot = false
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mew Chat",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "End-to-end encrypted",
                                    tint = MewOnlineGreen,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = str("End-to-end encrypted", "এন্ড-টু-এন্ড এনক্রিপ্টেড"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = onOpenCreateGroup,
                            modifier = Modifier.testTag("chats_new_group_button")
                        ) {
                            Icon(Icons.Default.GroupAdd, contentDescription = "New Group")
                        }
                        IconButton(
                            onClick = { showJoinInviteDialog = true },
                            modifier = Modifier.testTag("chats_join_invite_button")
                        ) {
                            Icon(Icons.Default.Link, contentDescription = "Join Group via Code")
                        }
                        IconButton(
                            onClick = {
                                showSearchBar = !showSearchBar
                                if (!showSearchBar) viewModel.onSearchQueryChanged("")
                            },
                            modifier = Modifier.testTag("chats_search_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (showSearchBar) Icons.Default.Close else Icons.Default.Search,
                                contentDescription = "Search chats"
                            )
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("chats_settings_button")
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings")
                        }
                    }

                    AnimatedVisibility(visible = showSearchBar) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = viewModel::onSearchQueryChanged,
                            placeholder = { Text(str("Search chat, group, or number…", "চ্যাট, গ্রুপ বা নম্বর খুঁজুন…")) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp)
                                .padding(bottom = 10.dp)
                                .testTag("chats_search_input")
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = activeFilter == ChatsFilterTab.ALL,
                            onClick = { activeFilter = ChatsFilterTab.ALL },
                            label = { Text(str("All", "সব")) },
                            modifier = Modifier.testTag("chats_filter_all")
                        )
                        FilterChip(
                            selected = activeFilter == ChatsFilterTab.UNREAD,
                            onClick = { activeFilter = ChatsFilterTab.UNREAD },
                            label = {
                                Text(
                                    if (unreadCount > 0) "${str("Unread", "অপঠিত")} ($unreadCount)"
                                    else str("Unread", "অপঠিত")
                                )
                            },
                            modifier = Modifier.testTag("chats_filter_unread")
                        )
                        FilterChip(
                            selected = activeFilter == ChatsFilterTab.GROUPS,
                            onClick = { activeFilter = ChatsFilterTab.GROUPS },
                            label = {
                                Text(
                                    if (groupCount > 0) "${str("Groups", "গ্রুপ")} ($groupCount)"
                                    else str("Groups", "গ্রুপ")
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("chats_filter_groups")
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onOpenFindFriend(if (looksLikePhoneQuery) searchQuery.trim() else "") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("chats_new_chat_fab")
            ) {
                Icon(
                    imageVector = Icons.Default.AddComment,
                    contentDescription = "Find friend by phone number"
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 700.dp)
            ) {
                AnimatedVisibility(visible = !isOnline) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .testTag("chats_offline_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = str("You are offline", "আপনি অফলাইনে আছেন"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = str(
                                        "Showing cached chats. New messages wait and send automatically once online.",
                                        "সংরক্ষিত চ্যাট দেখানো হচ্ছে। নতুন মেসেজ দিলে নেট ফিরলে অটো চলে যাবে।"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }

                if (!pendingSharedText.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                RoundedCornerShape(16.dp)
                            )
                            .testTag("chats_pending_share_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = str("Tap a chat or group to send shared text", "পাঠাতে কোনো চ্যাট বা গ্রুপে ট্যাপ করুন"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = pendingSharedText.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { SharedIntentHandler.consumeShare() }) {
                                Icon(Icons.Default.Close, contentDescription = "Cancel share")
                            }
                        }
                    }
                }

                if (looksLikePhoneQuery) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenFindFriend(searchQuery.trim()) }
                            .testTag("chats_lookup_number_shortcut")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PersonSearch,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = str(
                                    "Search phone number \"${searchQuery.trim()}\" in Mew Chat",
                                    "Mew Chat-এ \"${searchQuery.trim()}\" নম্বর খুঁজুন"
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF1E1B4B), Color(0xFF5B21B6), Color(0xFF0F766E))
                            )
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenWorld)
                                .padding(horizontal = 4.dp)
                                .testTag("home_mew_world_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Public,
                                    contentDescription = "Enter Mew World 3D",
                                    tint = Color(0xFFFDE047),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = str("Mew World 3D", "Mew World 3D"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = str("Night Park • Ludo & Tic-Tac-Toe", "নাইট পার্ক • লুডু ও টিকিট্যাক"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFE2E8F0),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier
                                .height(48.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onOpenAvatarStudio)
                                .testTag("home_avatar_studio_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FaceRetouchingNatural,
                                    contentDescription = "Customize 3D Avatar",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = str("Avatar", "অ্যাভাটার"),
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                when (val state = chatItemsState) {
                    UiState.Loading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }

                    is UiState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = state.message,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = { viewModel.retryLoadChats() },
                                    modifier = Modifier.testTag("chats_retry_button")
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(str("Retry", "আবার চেষ্টা করুন"))
                                }
                            }
                        }
                    }

                    is UiState.Success -> {
                        if (filteredChats.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(76.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (activeFilter == ChatsFilterTab.GROUPS) Icons.Default.Groups else Icons.Default.PersonSearch,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(38.dp)
                                        )
                                    }
                                    Text(
                                        text = when {
                                            searchQuery.isNotBlank() -> str("No matching chats", "কোনো চ্যাট পাওয়া যায়নি")
                                            activeFilter == ChatsFilterTab.GROUPS -> str("No groups yet", "এখনও কোনো গ্রুপ নেই")
                                            activeFilter == ChatsFilterTab.UNREAD -> str("All caught up!", "সব মেসেজ পড়া হয়েছে!")
                                            else -> str("Start an encrypted chat", "সুরক্ষিত চ্যাট শুরু করুন")
                                        },
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (activeFilter == ChatsFilterTab.GROUPS) {
                                            Button(
                                                onClick = onOpenCreateGroup,
                                                shape = CircleShape,
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("chats_empty_create_group_button")
                                            ) {
                                                Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(str("Create Group", "গ্রুপ খুলুন"))
                                            }
                                            OutlinedButton(
                                                onClick = { showJoinInviteDialog = true },
                                                shape = CircleShape,
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("chats_empty_join_group_button")
                                            ) {
                                                Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(str("Join Code", "কোড দিন"))
                                            }
                                        } else {
                                            Button(
                                                onClick = { onOpenFindFriend(if (looksLikePhoneQuery) searchQuery.trim() else "") },
                                                shape = CircleShape,
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("chats_empty_find_friend_button")
                                            ) {
                                                Icon(Icons.Default.PersonSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(str("Find Friend by Number", "নম্বর দিয়ে বন্ধু খুঁজুন"), fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 88.dp)
                            ) {
                                items(filteredChats, key = { it.room.id }) { item ->
                                    ChatSummaryRow(
                                        item = item,
                                        onClick = { onOpenChat(item.room.id) },
                                        onLongClick = { longPressedItem = item }
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 82.dp, end = 16.dp),
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val sheetItem = longPressedItem
    if (sheetItem != null) {
        ModalBottomSheet(
            onDismissRequest = { longPressedItem = null }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = sheetItem.partnerName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.toggleRoomMuted(sheetItem.room.id, sheetItem.isMuted)
                            longPressedItem = null
                        }
                        .testTag("chat_row_sheet_mute_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (sheetItem.isMuted) Icons.AutoMirrored.Filled.VolumeUp
                            else Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (sheetItem.isMuted) {
                                str("Unmute notifications", "নোটিফিকেশন মিউট বন্ধ করুন")
                            } else {
                                str("Mute notifications", "নোটিফিকেশন মিউট করুন")
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    if (showJoinInviteDialog) {
        JoinGroupInviteDialog(
            viewModel = viewModel,
            onDismiss = { showJoinInviteDialog = false },
            onJoinedGroup = { roomId ->
                showJoinInviteDialog = false
                onOpenChat(roomId)
            }
        )
    }

    if (showExitConfirmDialog) {
        Dialog(
            onDismissRequest = { showExitConfirmDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                shadowElevation = 14.dp,
                modifier = Modifier
                    .padding(horizontal = 28.dp)
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.30f),
                        RoundedCornerShape(28.dp)
                    )
                    .testTag("exit_confirm_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_mew_logo),
                            contentDescription = "Mew Chat",
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    }

                    Text(
                        text = str("Exit Mew Chat?", "Mew Chat থেকে বের হবেন?"),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = str(
                            "Your encrypted chats remain safely synced and notifications stay active.",
                            "আপনার এনক্রিপ্টেড চ্যাট নিরাপদ থাকবে এবং নোটিফিকেশন চালু থাকবে।"
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showExitConfirmDialog = false },
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("exit_confirm_no")
                        ) {
                            Text(str("Stay", "থাকুন"), fontWeight = FontWeight.SemiBold)
                        }

                        Button(
                            onClick = {
                                showExitConfirmDialog = false
                                (context as? Activity)?.finish()
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("exit_confirm_yes")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(str("Exit", "বের হন"), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatSummaryRow(
    item: ChatListItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("chat_list_item_${item.room.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(54.dp)) {
            if (item.isGroup && item.partnerAvatarBase64.isBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Groups,
                        contentDescription = item.partnerName,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(28.dp)
                    )
                }
            } else {
                MemberAvatar(
                    name = item.partnerName,
                    avatarBase64 = item.partnerAvatarBase64,
                    sizeDp = 54,
                    onlineDot = item.partnerOnline
                )
            }
            if (item.isGroup) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
                ) {
                    Text(
                        text = "${item.memberCount}",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.partnerName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                if (item.lastMessageTimeMs > 0L) {
                    val day = formatDayLabel(item.lastMessageTimeMs)
                    val timeLabel = if (day == "Today") {
                        formatMessageTime(item.lastMessageTimeMs)
                    } else {
                        day
                    }
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.hasUnread) MewOnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (item.hasUnread) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (item.lastMessageIsMine && item.lastMessageTimeMs > 0L && !item.partnerTyping) {
                        if (item.room.isPendingSync) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = "Waiting for connection",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                        } else {
                            val icon = if (item.lastMessageRead || item.lastMessageDelivered) {
                                Icons.Default.DoneAll
                            } else {
                                Icons.Default.Done
                            }
                            val tint = if (item.lastMessageRead) MewReadTickBlue else MaterialTheme.colorScheme.onSurfaceVariant
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    val typingText = when {
                        !item.partnerTyping -> ""
                        item.isGroup && item.typingNames.size == 1 ->
                            "${item.typingNames.first().substringBefore(' ')} ${str("typing…", "টাইপ করছে…")}"
                        item.isGroup && item.typingNames.size > 1 ->
                            "${item.typingNames.size} ${str("typing…", "জন টাইপ করছে…")}"
                        else -> str("typing…", "টাইপ করছে…")
                    }
                    Text(
                        text = if (item.partnerTyping) typingText else "${item.lastSenderPrefix}${item.lastMessagePreview}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = when {
                            item.partnerTyping -> MewOnlineGreen
                            item.hasUnread -> MaterialTheme.colorScheme.onSurface
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = if (item.hasUnread || item.partnerTyping) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (item.isMuted) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = "Muted",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    if (item.hasUnread) {
                        Surface(
                            shape = CircleShape,
                            color = if (item.isMuted) MaterialTheme.colorScheme.onSurfaceVariant else MewOnlineGreen,
                            modifier = Modifier.size(20.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "1",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
