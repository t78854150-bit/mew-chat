package com.example.ui.home

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.NetworkMonitor
import com.example.data.PhoneDirectoryEntry
import com.example.data.UiState
import com.example.data.phoneToPhoneKey
import com.example.ui.chat.MemberAvatar
import com.example.ui.group.JoinGroupInviteDialog
import com.example.ui.theme.MewOnlineGreen
import com.example.ui.theme.str

private data class DirectoryUserDisplay(
    val uid: String,
    val name: String,
    val phone: String,
    val avatarBase64: String,
    val online: Boolean,
    val roomId: String?,
    val entry: PhoneDirectoryEntry?
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FindFriendScreen(
    viewModel: ChatsListViewModel,
    initialPhone: String = "",
    onBack: () -> Unit,
    onChatOpened: (String) -> Unit,
    onOpenCreateGroup: () -> Unit = {}
) {
    val context = LocalContext.current
    val isOnline by NetworkMonitor.observeIsOnline(context).collectAsStateWithLifecycle()
    val searchState by viewModel.phoneSearchState.collectAsStateWithLifecycle()
    val isOpening by viewModel.isOpeningChat.collectAsStateWithLifecycle()
    val chatItemsState by viewModel.chatItemsState.collectAsStateWithLifecycle()
    val knownContacts by viewModel.knownContactsFlow.collectAsStateWithLifecycle()
    var phoneInput by remember(initialPhone) { mutableStateOf(initialPhone) }
    var showJoinInviteDialog by remember { mutableStateOf(false) }

    val connectedChats = (chatItemsState as? UiState.Success)?.data.orEmpty()
    val allDirectoryUsers = remember(connectedChats, knownContacts, viewModel.currentUserId, phoneInput) {
        val byUid = linkedMapOf<String, DirectoryUserDisplay>()
        connectedChats.forEach { item ->
            if (!item.isGroup && item.partnerUid.isNotBlank() && item.partnerUid != viewModel.currentUserId) {
                byUid[item.partnerUid] = DirectoryUserDisplay(
                    uid = item.partnerUid,
                    name = item.partnerName.ifBlank { item.partnerPhone.ifBlank { "Mew Friend" } },
                    phone = item.partnerPhone,
                    avatarBase64 = item.partnerAvatarBase64,
                    online = item.partnerOnline,
                    roomId = item.room.id,
                    entry = null
                )
            } else if (item.isGroup) {
                item.members.forEach { member ->
                    if (member.userId.isNotBlank() &&
                        member.userId != viewModel.currentUserId &&
                        member.e2eePublicKey.isNotBlank() &&
                        !byUid.containsKey(member.userId)
                    ) {
                        byUid[member.userId] = DirectoryUserDisplay(
                            uid = member.userId,
                            name = member.displayName.ifBlank { member.phoneLabel.ifBlank { "Mew Friend" } },
                            phone = member.phoneLabel,
                            avatarBase64 = member.avatarBase64,
                            online = member.online,
                            roomId = null,
                            entry = PhoneDirectoryEntry(
                                id = phoneToPhoneKey(member.phoneLabel),
                                userId = member.userId,
                                phoneKey = phoneToPhoneKey(member.phoneLabel),
                                phoneNumber = member.phoneLabel,
                                displayName = member.displayName,
                                avatarBase64 = member.avatarBase64,
                                e2eePublicKey = member.e2eePublicKey
                            )
                        )
                    }
                }
            }
        }
        knownContacts.forEach { entry ->
            if (entry.userId.isNotBlank() && entry.userId != viewModel.currentUserId && !byUid.containsKey(entry.userId)) {
                byUid[entry.userId] = DirectoryUserDisplay(
                    uid = entry.userId,
                    name = entry.displayName.ifBlank { entry.phoneNumber.ifBlank { "Mew Friend" } },
                    phone = entry.phoneNumber,
                    avatarBase64 = entry.avatarBase64,
                    online = false,
                    roomId = null,
                    entry = entry
                )
            }
        }
        val query = phoneInput.trim().lowercase()
        val digitsQuery = phoneInput.filter { it.isDigit() }
        val sorted = byUid.values.sortedWith(
            compareByDescending<DirectoryUserDisplay> { it.online }
                .thenBy { it.name.lowercase() }
        )
        if (query.isEmpty()) {
            sorted
        } else {
            sorted.filter { u ->
                u.name.lowercase().contains(query) ||
                    u.phone.lowercase().contains(query) ||
                    (digitsQuery.isNotEmpty() && u.phone.filter { it.isDigit() }.contains(digitsQuery))
            }
        }
    }

    LaunchedEffect(initialPhone) {
        viewModel.clearPhoneSearch()
        if (initialPhone.isNotBlank()) {
            viewModel.searchDirectoryByPhone(initialPhone)
        }
    }

    BackHandler {
        if (showJoinInviteDialog) {
            viewModel.clearInviteLookup()
            showJoinInviteDialog = false
        } else {
            viewModel.clearPhoneSearch()
            onBack()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str("New Chat & Groups", "নতুন চ্যাট ও গ্রুপ")) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            viewModel.clearPhoneSearch()
                            onBack()
                        },
                        modifier = Modifier.testTag("find_friend_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "offline_banner") {
                    AnimatedVisibility(visible = !isOnline) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("find_friend_offline_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CloudOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = str(
                                        "You are offline. New number lookup needs internet, but cached contacts below still open.",
                                        "আপনি অফলাইনে আছেন। নতুন নম্বর খুঁজতে নেট লাগবে, তবে নিচের সংরক্ষিত বন্ধুর চ্যাট খুলতে পারবেন।"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                item(key = "group_quick_actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onOpenCreateGroup,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("find_friend_new_group_button")
                        ) {
                            Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(str("New Group", "নতুন গ্রুপ"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { showJoinInviteDialog = true },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("find_friend_join_group_button")
                        ) {
                            Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(str("Join by Code", "কোডে যোগ দিন"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                item(key = "search_card") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                RoundedCornerShape(22.dp)
                            )
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = str("Search by phone number", "ফোন নম্বর দিয়ে খুঁজুন"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )

                            OutlinedTextField(
                                value = phoneInput,
                                onValueChange = { phoneInput = it },
                                label = { Text(str("Phone Number", "ফোন নম্বর")) },
                                placeholder = { Text("017XXXXXXXX") },
                                leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Phone,
                                    imeAction = ImeAction.Search
                                ),
                                keyboardActions = KeyboardActions(
                                    onSearch = { viewModel.searchDirectoryByPhone(phoneInput) }
                                ),
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("find_friend_phone_input")
                            )

                            Button(
                                onClick = { viewModel.searchDirectoryByPhone(phoneInput) },
                                enabled = phoneInput.isNotBlank() && searchState !is PhoneSearchState.Searching,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("find_friend_search_button")
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(str("Search Mew Chat", "Mew Chat-এ খুঁজুন"), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                item(key = "search_result") {
                    when (val state = searchState) {
                        PhoneSearchState.Idle -> Unit

                        PhoneSearchState.Searching -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }

                        is PhoneSearchState.Error -> {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = state.message,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }

                        is PhoneSearchState.NotFound -> {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                        RoundedCornerShape(22.dp)
                                    )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PersonSearch,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                    Text(
                                        text = str(
                                            "No account found for ${state.formattedPhone}",
                                            "${state.formattedPhone} নম্বরে কোনো অ্যাকাউন্ট পাওয়া যায়নি"
                                        ),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = str(
                                            "Ask your friend to sign up in Mew Chat with this mobile number first.",
                                            "আপনার বন্ধুকে আগে এই মোবাইল নম্বর দিয়ে Mew Chat-এ সাইন আপ করতে বলুন।"
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }

                        is PhoneSearchState.Found -> {
                            val entry = state.entry
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                        RoundedCornerShape(22.dp)
                                    )
                                    .testTag("find_friend_result_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        MemberAvatar(
                                            name = entry.displayName.ifBlank { entry.phoneNumber },
                                            avatarBase64 = entry.avatarBase64,
                                            sizeDp = 58
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.displayName.ifBlank { "Mew Friend" },
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = entry.phoneNumber,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(top = 4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Lock,
                                                    contentDescription = null,
                                                    tint = MewOnlineGreen,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = str("End-to-End Encrypted Ready", "এন্ড-টু-এন্ড এনক্রিপ্টেড"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MewOnlineGreen,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }

                                    if (state.isSelf) {
                                        Text(
                                            text = str("This is your own registered number.", "এটি আপনার নিজের নিবন্ধিত নম্বর।"),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        Button(
                                            onClick = {
                                                viewModel.openOrCreateChatWith(entry) { roomId ->
                                                    viewModel.clearPhoneSearch()
                                                    onChatOpened(roomId)
                                                }
                                            },
                                            enabled = !isOpening,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("find_friend_start_chat_button")
                                        ) {
                                            if (isOpening) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp,
                                                    color = Color.White
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(str("Opening Encrypted Chat…", "চ্যাট চালু হচ্ছে…"))
                                            } else {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(str("Start Encrypted Chat", "চ্যাট শুরু করুন"), fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "all_users_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = str("All Mew Chat Contacts", "সকল পরিচিত ইউজার"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${allDirectoryUsers.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (allDirectoryUsers.isEmpty()) {
                    item(key = "all_users_empty") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                    RoundedCornerShape(18.dp)
                                )
                        ) {
                            Text(
                                text = str(
                                    "Your connected Mew Chat friends and searched contacts appear here automatically.",
                                    "আপনার সংযুক্ত বন্ধু এবং আগে সার্চ করা ইউজারদের তালিকা এখানে অটোমেটিক দেখাবে।"
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    item(key = "all_users_list_card") {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.40f),
                                    RoundedCornerShape(22.dp)
                                )
                                .testTag("find_friend_all_users_card")
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                allDirectoryUsers.forEachIndexed { idx, user ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !isOpening) {
                                                val targetRoomId = user.roomId
                                                if (!targetRoomId.isNullOrBlank()) {
                                                    viewModel.clearPhoneSearch()
                                                    onChatOpened(targetRoomId)
                                                } else if (user.entry != null) {
                                                    viewModel.openOrCreateChatWith(user.entry) { roomId ->
                                                        viewModel.clearPhoneSearch()
                                                        onChatOpened(roomId)
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 12.dp)
                                            .testTag("find_friend_user_row_${user.uid}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        MemberAvatar(
                                            name = user.name,
                                            avatarBase64 = user.avatarBase64,
                                            sizeDp = 46,
                                            onlineDot = user.online
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = user.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (user.phone.isNotBlank()) {
                                                Text(
                                                    text = user.phone,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = CircleShape,
                                            color = if (user.online) MewOnlineGreen.copy(alpha = 0.14f)
                                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                        ) {
                                            Text(
                                                text = if (user.online) str("Online", "অনলাইন") else str("Chat", "চ্যাট"),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (user.online) MewOnlineGreen else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                    if (idx < allDirectoryUsers.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 74.dp, end = 16.dp),
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
                                        )
                                    }
                                }
                            }
                        }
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
                onChatOpened(roomId)
            }
        )
    }
}
