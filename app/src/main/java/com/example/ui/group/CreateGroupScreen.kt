package com.example.ui.group

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.PhoneDirectoryEntry
import com.example.data.UiState
import com.example.data.phoneToPhoneKey
import com.example.media.MediaUtils
import com.example.ui.chat.MemberAvatar
import com.example.ui.home.ChatsListViewModel
import com.example.ui.home.PhoneSearchState
import com.example.ui.theme.MewOnlineGreen
import com.example.ui.theme.str

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateGroupScreen(
    viewModel: ChatsListViewModel,
    onBack: () -> Unit,
    onGroupCreated: (String) -> Unit
) {
    val context = LocalContext.current
    val chatItemsState by viewModel.chatItemsState.collectAsStateWithLifecycle()
    val knownContacts by viewModel.knownContactsFlow.collectAsStateWithLifecycle()
    val phoneSearchState by viewModel.phoneSearchState.collectAsStateWithLifecycle()
    val isCreating by viewModel.isCreatingGroup.collectAsStateWithLifecycle()

    var groupName by remember { mutableStateOf("") }
    var groupDescription by remember { mutableStateOf("") }
    var avatarUri by remember { mutableStateOf<Uri?>(null) }
    var contactFilter by remember { mutableStateOf("") }
    var onlyAdminsCanMessage by remember { mutableStateOf(false) }
    var onlyAdminsCanEditInfo by remember { mutableStateOf(true) }
    var onlyAdminsCanAddMembers by remember { mutableStateOf(true) }
    var enableInviteLink by remember { mutableStateOf(true) }

    val selectedMap = remember { mutableStateMapOf<String, PhoneDirectoryEntry>() }

    DisposableEffect(Unit) {
        onDispose { viewModel.clearPhoneSearch() }
    }

    BackHandler {
        viewModel.clearPhoneSearch()
        onBack()
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) avatarUri = uri
    }

    val previewBitmap by produceState<Bitmap?>(initialValue = null, key1 = avatarUri) {
        value = avatarUri?.let { MediaUtils.loadEditableBitmap(context, it, maxDimension = 256) }
    }

    val allCandidates = remember(chatItemsState, knownContacts, viewModel.currentUserId) {
        val byUid = linkedMapOf<String, PhoneDirectoryEntry>()
        knownContacts.forEach { entry ->
            if (entry.userId.isNotBlank() &&
                entry.userId != viewModel.currentUserId &&
                entry.e2eePublicKey.isNotBlank()
            ) {
                byUid[entry.userId] = entry
            }
        }
        val rooms = (chatItemsState as? UiState.Success)?.data.orEmpty()
        rooms.forEach { item ->
            item.members.forEach { member ->
                if (member.userId.isNotBlank() &&
                    member.userId != viewModel.currentUserId &&
                    member.e2eePublicKey.isNotBlank() &&
                    !byUid.containsKey(member.userId)
                ) {
                    byUid[member.userId] = PhoneDirectoryEntry(
                        id = phoneToPhoneKey(member.phoneLabel),
                        userId = member.userId,
                        phoneKey = phoneToPhoneKey(member.phoneLabel),
                        phoneNumber = member.phoneLabel,
                        displayName = member.displayName,
                        avatarBase64 = member.avatarBase64,
                        e2eePublicKey = member.e2eePublicKey
                    )
                }
            }
        }
        byUid.values.sortedBy { it.displayName.lowercase() }
    }

    val filteredCandidates = remember(allCandidates, contactFilter) {
        val q = contactFilter.trim().lowercase()
        val digitsQ = contactFilter.filter { it.isDigit() }
        if (q.isEmpty()) allCandidates
        else allCandidates.filter { entry ->
            entry.displayName.lowercase().contains(q) ||
                entry.phoneNumber.lowercase().contains(q) ||
                (digitsQ.isNotEmpty() && entry.phoneNumber.filter { it.isDigit() }.contains(digitsQ))
        }
    }

    val looksLikePhone = remember(contactFilter) {
        contactFilter.count { it.isDigit() } >= 7
    }

    val canCreate = groupName.trim().isNotEmpty() && selectedMap.isNotEmpty() && !isCreating

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = str("New Group", "নতুন গ্রুপ"),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = str(
                                "${selectedMap.size} selected (up to 49)",
                                "${selectedMap.size} জন নির্বাচিত"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            viewModel.clearPhoneSearch()
                            onBack()
                        },
                        modifier = Modifier.testTag("create_group_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (canCreate) {
                        viewModel.createGroup(
                            groupName = groupName,
                            groupDescription = groupDescription,
                            avatarUri = avatarUri,
                            selectedMembers = selectedMap.values.toList(),
                            onlyAdminsCanMessage = onlyAdminsCanMessage,
                            onlyAdminsCanEditInfo = onlyAdminsCanEditInfo,
                            onlyAdminsCanAddMembers = onlyAdminsCanAddMembers,
                            enableInviteLink = enableInviteLink,
                            onCreated = onGroupCreated
                        )
                    }
                },
                expanded = true,
                icon = {
                    if (isCreating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
                        Icon(Icons.Default.Check, contentDescription = null)
                    }
                },
                text = {
                    Text(
                        text = if (isCreating) str("Creating…", "তৈরি হচ্ছে…")
                        else str("Create Group", "গ্রুপ তৈরি করুন"),
                        fontWeight = FontWeight.Bold
                    )
                },
                containerColor = if (canCreate) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (canCreate) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("create_group_submit_fab")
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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "group_header_card") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                RoundedCornerShape(22.dp)
                            )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                                        .border(
                                            1.5.dp,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                            CircleShape
                                        )
                                        .clickable {
                                            photoPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        }
                                        .testTag("create_group_pick_avatar"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val avatarPreview = previewBitmap
                                    if (avatarPreview != null) {
                                        Image(
                                            bitmap = avatarPreview.asImageBitmap(),
                                            contentDescription = "Group icon",
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.AddAPhoto,
                                            contentDescription = "Add group photo",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = groupName,
                                    onValueChange = { if (it.length <= 60) groupName = it },
                                    label = { Text(str("Group Subject *", "গ্রুপের নাম *")) },
                                    placeholder = { Text(str("e.g. Family, Friends…", "যেমন: বন্ধুদের আড্ডা…")) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("create_group_name_input")
                                )
                            }

                            OutlinedTextField(
                                value = groupDescription,
                                onValueChange = { if (it.length <= 500) groupDescription = it },
                                label = { Text(str("Description (optional)", "বিবরণ (ঐচ্ছিক)")) },
                                placeholder = { Text(str("What is this group about?", "গ্রুপটি কী বিষয়ে?")) },
                                maxLines = 3,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("create_group_desc_input")
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = MewOnlineGreen,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = str(
                                        "Messages, photos, voice notes, and polls are end-to-end encrypted.",
                                        "গ্রুপের সব মেসেজ, ছবি, ভয়েস ও পোল এন্ড-টু-এন্ড এনক্রিপ্টেড থাকবে।"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MewOnlineGreen
                                )
                            }
                        }
                    }
                }

                item(key = "group_permissions_card") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                RoundedCornerShape(22.dp)
                            )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = str("Group Settings", "গ্রুপ সেটিংস"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )

                            PermissionSwitchRow(
                                title = str("Only admins can send messages", "শুধু এডমিনরা মেসেজ পাঠাতে পারবে"),
                                checked = onlyAdminsCanMessage,
                                onCheckedChange = { onlyAdminsCanMessage = it },
                                testTag = "create_group_admin_msg_switch"
                            )
                            PermissionSwitchRow(
                                title = str("Only admins can edit group info", "শুধু এডমিনরা গ্রুপের তথ্য বদলাতে পারবে"),
                                checked = onlyAdminsCanEditInfo,
                                onCheckedChange = { onlyAdminsCanEditInfo = it },
                                testTag = "create_group_admin_info_switch"
                            )
                            PermissionSwitchRow(
                                title = str("Only admins can add members", "শুধু এডমিনরা নতুন সদস্য যোগ করতে পারবে"),
                                checked = onlyAdminsCanAddMembers,
                                onCheckedChange = { onlyAdminsCanAddMembers = it },
                                testTag = "create_group_admin_add_switch"
                            )
                            PermissionSwitchRow(
                                title = str("Enable shareable invite code", "ইনভাইট কোড শেয়ার করা যাবে"),
                                checked = enableInviteLink,
                                onCheckedChange = { enableInviteLink = it },
                                testTag = "create_group_invite_switch"
                            )
                        }
                    }
                }

                if (selectedMap.isNotEmpty()) {
                    item(key = "selected_members_strip") {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(selectedMap.values.toList(), key = { it.userId }) { entry ->
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier
                                        .clickable { selectedMap.remove(entry.userId) }
                                        .testTag("selected_member_chip_${entry.userId}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        MemberAvatar(
                                            name = entry.displayName.ifBlank { entry.phoneNumber },
                                            avatarBase64 = entry.avatarBase64,
                                            sizeDp = 28
                                        )
                                        Text(
                                            text = entry.displayName.ifBlank { entry.phoneNumber },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1
                                        )
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Remove ${entry.displayName}",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "add_participants_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = str("Add Participants", "সদস্য যোগ করুন"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedTextField(
                            value = contactFilter,
                            onValueChange = { contactFilter = it },
                            placeholder = { Text(str("Filter contacts or enter phone number…", "নাম খুঁজুন বা ফোন নম্বর লিখুন…")) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (contactFilter.isNotEmpty()) {
                                    IconButton(onClick = {
                                        contactFilter = ""
                                        viewModel.clearPhoneSearch()
                                    }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear")
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (looksLikePhone) viewModel.searchDirectoryByPhone(contactFilter)
                                }
                            ),
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("create_group_search_input")
                        )

                        AnimatedVisibility(visible = looksLikePhone) {
                            Button(
                                onClick = { viewModel.searchDirectoryByPhone(contactFilter) },
                                enabled = phoneSearchState !is PhoneSearchState.Searching,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("create_group_phone_lookup_button")
                            ) {
                                Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(str("Find \"${contactFilter.trim()}\" in Mew Chat", "Mew Chat-এ নম্বরটি খুঁজুন"))
                            }
                        }
                    }
                }

                item(key = "phone_lookup_result") {
                    when (val st = phoneSearchState) {
                        PhoneSearchState.Idle -> Unit
                        PhoneSearchState.Searching -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp))
                            }
                        }
                        is PhoneSearchState.Error -> {
                            Text(
                                text = st.message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        is PhoneSearchState.NotFound -> {
                            Text(
                                text = str(
                                    "No Mew Chat account found for ${st.formattedPhone}.",
                                    "${st.formattedPhone} নম্বরে কোনো অ্যাকাউন্ট পাওয়া যায়নি।"
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        is PhoneSearchState.Found -> {
                            if (!st.isSelf) {
                                val entry = st.entry
                                val isChecked = selectedMap.containsKey(entry.userId)
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.09f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                            RoundedCornerShape(18.dp)
                                        )
                                        .clickable {
                                            if (isChecked) selectedMap.remove(entry.userId)
                                            else if (selectedMap.size < 49) selectedMap[entry.userId] = entry
                                        }
                                        .testTag("create_group_lookup_found_row")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        MemberAvatar(
                                            name = entry.displayName.ifBlank { entry.phoneNumber },
                                            avatarBase64 = entry.avatarBase64,
                                            sizeDp = 44
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.displayName.ifBlank { "Mew Friend" },
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = entry.phoneNumber,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = { checked ->
                                                if (!checked) selectedMap.remove(entry.userId)
                                                else if (selectedMap.size < 49) selectedMap[entry.userId] = entry
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (filteredCandidates.isEmpty()) {
                    item(key = "no_contacts_hint") {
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
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Groups,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = str(
                                        "No saved contacts match yet. Type a friend's full phone number above to look them up and add them.",
                                        "এখানে কোনো পরিচিত বন্ধু পাওয়া যায়নি। ওপরে বন্ধুর ফোন নম্বর লিখে খুঁজে গ্রুপে যোগ করুন।"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    item(key = "contacts_pick_list") {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                    RoundedCornerShape(22.dp)
                                )
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                filteredCandidates.forEachIndexed { idx, entry ->
                                    val isSelected = selectedMap.containsKey(entry.userId)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                if (isSelected) selectedMap.remove(entry.userId)
                                                else if (selectedMap.size < 49) selectedMap[entry.userId] = entry
                                                else viewModel.showToast("Maximum 50 members allowed in a group.")
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp)
                                            .testTag("create_group_candidate_${entry.userId}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        MemberAvatar(
                                            name = entry.displayName.ifBlank { entry.phoneNumber },
                                            avatarBase64 = entry.avatarBase64,
                                            sizeDp = 44
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.displayName.ifBlank { entry.phoneNumber },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (entry.phoneNumber.isNotBlank()) {
                                                Text(
                                                    text = entry.phoneNumber,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = "Selected",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        } else {
                                            Checkbox(
                                                checked = false,
                                                onCheckedChange = {
                                                    if (selectedMap.size < 49) selectedMap[entry.userId] = entry
                                                    else viewModel.showToast("Maximum 50 members allowed in a group.")
                                                }
                                            )
                                        }
                                    }
                                    if (idx < filteredCandidates.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 70.dp, end = 14.dp),
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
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
}

@Composable
private fun PermissionSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
