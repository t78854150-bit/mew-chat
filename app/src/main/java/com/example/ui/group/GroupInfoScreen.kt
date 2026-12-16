package com.example.ui.group

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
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
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CallType
import com.example.data.PhoneDirectoryEntry
import com.example.data.RoomMember
import com.example.data.UiState
import com.example.ui.chat.ChatViewModel
import com.example.ui.chat.MemberAvatar
import com.example.ui.home.PhoneSearchState
import com.example.ui.theme.MewOnlineGreen
import com.example.ui.theme.str

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupInfoScreen(
    viewModel: ChatViewModel,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenDirectRoom: (String) -> Unit,
    onStartGroupCall: (groupName: String, groupAvatarBase64: String, memberUids: List<String>, callType: CallType) -> Unit,
    onLeftOrDeleted: () -> Unit
) {
    val context = LocalContext.current
    val roomState by viewModel.roomState.collectAsStateWithLifecycle()
    val membersList by viewModel.membersList.collectAsStateWithLifecycle()
    val knownContacts by viewModel.knownContactsFlow.collectAsStateWithLifecycle()
    val isMuted by viewModel.isMuted.collectAsStateWithLifecycle()
    val groupBusy by viewModel.groupBusy.collectAsStateWithLifecycle()
    val phoneSearchState by viewModel.memberPhoneSearchState.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    val room = (roomState as? UiState.Success)?.data
    val myUid = viewModel.currentUserId
    val isAdmin = room?.isAdmin(myUid) == true
    val canEditInfo = room?.canEditInfo(myUid) == true
    val canAddMembers = room?.canAddMembers(myUid) == true

    var showEditInfoDialog by remember { mutableStateOf(false) }
    var showAddMembersDialog by remember { mutableStateOf(false) }
    var selectedMemberForAction by remember { mutableStateOf<RoomMember?>(null) }
    var confirmLeaveDialog by remember { mutableStateOf(false) }
    var confirmDeleteDialog by remember { mutableStateOf(false) }
    var pendingGroupCallType by remember { mutableStateOf<CallType?>(null) }

    val callPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val reqType = pendingGroupCallType
        pendingGroupCallType = null
        if (reqType == null || room == null) return@rememberLauncherForActivityResult
        val hasMic = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val hasCam = reqType != CallType.VIDEO ||
            grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (hasMic && hasCam && room.memberUids.size >= 2) {
            onStartGroupCall(room.groupName.ifBlank { "Group Call" }, room.groupAvatarBase64, room.memberUids, reqType)
        } else if (!hasMic || !hasCam) {
            viewModel.showToast(
                if (reqType == CallType.VIDEO) "Microphone & camera permissions are needed for video calls"
                else "Microphone permission is needed for voice calls"
            )
        }
    }

    val needOtherMemberToast = str("Add at least 1 other member to call", "কল করতে অন্তত আরেকজন সদস্য যোগ করুন")
    fun launchGroupCall(callType: CallType) {
        val r = room ?: return
        if (r.memberUids.size < 2) {
            viewModel.showToast(needOtherMemberToast)
            return
        }
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (callType == CallType.VIDEO) needed += Manifest.permission.CAMERA
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) needed += Manifest.permission.BLUETOOTH_CONNECT
        val missing = needed.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        val criticalMissing = Manifest.permission.RECORD_AUDIO in missing ||
            (callType == CallType.VIDEO && Manifest.permission.CAMERA in missing)
        if (criticalMissing) {
            pendingGroupCallType = callType
            callPermissionLauncher.launch(missing.toTypedArray())
        } else {
            onStartGroupCall(r.groupName.ifBlank { "Group Call" }, r.groupAvatarBase64, r.memberUids, callType)
        }
    }

    BackHandler {
        when {
            selectedMemberForAction != null -> selectedMemberForAction = null
            showAddMembersDialog -> {
                viewModel.clearGroupPhoneSearch()
                showAddMembersDialog = false
            }
            showEditInfoDialog -> showEditInfoDialog = false
            else -> onBack()
        }
    }

    val iconPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null && room != null) {
            viewModel.updateGroupInfo(room.groupName, room.groupDescription, uri)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(str("Group Info", "গ্রুপের তথ্য"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("group_info_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (canEditInfo && room != null) {
                        IconButton(
                            onClick = { showEditInfoDialog = true },
                            modifier = Modifier.testTag("group_info_edit_button")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit group info")
                        }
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
            if (room == null) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                val sortedMembers = remember(membersList, room.adminUids, room.creatorId, myUid) {
                    membersList.sortedWith(
                        compareByDescending<RoomMember> { it.userId == myUid }
                            .thenByDescending { room.isAdmin(it.userId) }
                            .thenBy { it.displayName.lowercase() }
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 600.dp),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Header Identity Card
                    item(key = "group_identity_card") {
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(96.dp)
                                        .clickable(enabled = canEditInfo) {
                                            iconPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        }
                                        .testTag("group_info_avatar_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (room.groupAvatarBase64.isBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Groups,
                                                contentDescription = room.groupName,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(46.dp)
                                            )
                                        }
                                    } else {
                                        MemberAvatar(
                                            name = room.groupName,
                                            avatarBase64 = room.groupAvatarBase64,
                                            sizeDp = 96
                                        )
                                    }
                                    if (canEditInfo) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                                .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CameraAlt,
                                                contentDescription = "Change group icon",
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = room.groupName.ifBlank { "Mew Group" },
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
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
                                            "Group • ${room.memberUids.size} / 50 members",
                                            "গ্রুপ • ${room.memberUids.size} / ৫০ জন সদস্য"
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (room.groupDescription.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = room.groupDescription,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                } else if (canEditInfo) {
                                    TextButton(onClick = { showEditInfoDialog = true }) {
                                        Text(str("+ Add group description", "+ গ্রুপের বিবরণ যোগ করুন"))
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    QuickGroupAction(
                                        icon = Icons.Default.Call,
                                        label = str("Audio", "অডিও"),
                                        tag = "group_info_audio_call",
                                        onClick = { launchGroupCall(CallType.AUDIO) }
                                    )
                                    QuickGroupAction(
                                        icon = Icons.Default.Videocam,
                                        label = str("Video", "ভিডিও"),
                                        tag = "group_info_video_call",
                                        onClick = { launchGroupCall(CallType.VIDEO) }
                                    )
                                    QuickGroupAction(
                                        icon = Icons.Default.Search,
                                        label = str("Search", "খুঁজুন"),
                                        tag = "group_info_search",
                                        onClick = onOpenSearch
                                    )
                                    QuickGroupAction(
                                        icon = Icons.Default.PhotoLibrary,
                                        label = str("Media", "মিডিয়া"),
                                        tag = "group_info_media",
                                        onClick = onOpenGallery
                                    )
                                    QuickGroupAction(
                                        icon = if (isMuted) Icons.Default.NotificationsOff else Icons.Default.Notifications,
                                        label = if (isMuted) str("Muted", "মিউট") else str("Mute", "শব্দ"),
                                        tag = "group_info_mute",
                                        onClick = { viewModel.toggleMute() }
                                    )
                                }
                            }
                        }
                    }

                    // Invite Code Card
                    if (isAdmin || (room.inviteEnabled && room.inviteCode.isNotBlank())) {
                        item(key = "group_invite_card") {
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
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Link,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = str("Group Invite Code", "গ্রুপ ইনভাইট কোড"),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        if (isAdmin) {
                                            Switch(
                                                checked = room.inviteEnabled,
                                                enabled = !groupBusy,
                                                onCheckedChange = { enabled ->
                                                    viewModel.setGroupInviteLink(enable = enabled, resetCode = false)
                                                },
                                                modifier = Modifier.testTag("group_info_invite_switch")
                                            )
                                        }
                                    }

                                    if (room.inviteEnabled && room.inviteCode.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = room.inviteCode,
                                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp)
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    cm.setPrimaryClip(ClipData.newPlainText("Group Invite Code", room.inviteCode))
                                                    viewModel.showToast("Invite code copied")
                                                },
                                                shape = CircleShape,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("group_info_copy_invite")
                                            ) {
                                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(str("Copy", "কপি"))
                                            }
                                            Button(
                                                onClick = {
                                                    val shareText = "Join my Mew Chat group \"${room.groupName}\" using invite code: ${room.inviteCode}"
                                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                        type = "text/plain"
                                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                                    }
                                                    context.startActivity(Intent.createChooser(sendIntent, "Share group invite"))
                                                },
                                                shape = CircleShape,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("group_info_share_invite")
                                            ) {
                                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(str("Share", "শেয়ার"))
                                            }
                                        }

                                        if (isAdmin) {
                                            TextButton(
                                                onClick = { viewModel.setGroupInviteLink(enable = true, resetCode = true) },
                                                enabled = !groupBusy,
                                                modifier = Modifier
                                                    .align(Alignment.End)
                                                    .testTag("group_info_reset_invite")
                                            ) {
                                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(str("Reset Code", "কোড পরিবর্তন করুন"))
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = str(
                                                "Turn on to generate a shareable code anyone with Mew Chat can use to join.",
                                                "চালু করলে যে কেউ এই কোড দিয়ে গ্রুপে যোগ দিতে পারবে।"
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Permissions Card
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
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = str("Group Permissions", "গ্রুপের অনুমতি"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                GroupPermRow(
                                    label = str("Only admins can send messages", "শুধু এডমিনরা মেসেজ পাঠাতে পারবে"),
                                    checked = room.onlyAdminsCanMessage,
                                    enabled = isAdmin,
                                    tag = "group_perm_msg_switch",
                                    onCheckedChange = { next ->
                                        viewModel.updateGroupPermissions(
                                            onlyAdminsCanMessage = next,
                                            onlyAdminsCanEditInfo = room.onlyAdminsCanEditInfo,
                                            onlyAdminsCanAddMembers = room.onlyAdminsCanAddMembers
                                        )
                                    }
                                )
                                GroupPermRow(
                                    label = str("Only admins can edit group info", "শুধু এডমিনরা তথ্য বদলাতে পারবে"),
                                    checked = room.onlyAdminsCanEditInfo,
                                    enabled = isAdmin,
                                    tag = "group_perm_info_switch",
                                    onCheckedChange = { next ->
                                        viewModel.updateGroupPermissions(
                                            onlyAdminsCanMessage = room.onlyAdminsCanMessage,
                                            onlyAdminsCanEditInfo = next,
                                            onlyAdminsCanAddMembers = room.onlyAdminsCanAddMembers
                                        )
                                    }
                                )
                                GroupPermRow(
                                    label = str("Only admins can add members", "শুধু এডমিনরা সদস্য যোগ করতে পারবে"),
                                    checked = room.onlyAdminsCanAddMembers,
                                    enabled = isAdmin,
                                    tag = "group_perm_add_switch",
                                    onCheckedChange = { next ->
                                        viewModel.updateGroupPermissions(
                                            onlyAdminsCanMessage = room.onlyAdminsCanMessage,
                                            onlyAdminsCanEditInfo = room.onlyAdminsCanEditInfo,
                                            onlyAdminsCanAddMembers = next
                                        )
                                    }
                                )
                            }
                        }
                    }

                    // Participants Card
                    item(key = "group_participants_card") {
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
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = str(
                                            "${sortedMembers.size} Participants",
                                            "${sortedMembers.size} জন সদস্য"
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (canAddMembers && room.memberUids.size < 50) {
                                        TextButton(
                                            onClick = { showAddMembersDialog = true },
                                            modifier = Modifier.testTag("group_info_add_member_button")
                                        ) {
                                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(str("Add", "যোগ করুন"), fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                                sortedMembers.forEachIndexed { idx, member ->
                                    val isSelf = member.userId == myUid
                                    val memberIsAdmin = room.isAdmin(member.userId)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !isSelf) { selectedMemberForAction = member }
                                            .padding(horizontal = 16.dp, vertical = 11.dp)
                                            .testTag("group_member_row_${member.userId}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        MemberAvatar(
                                            name = member.displayName.ifBlank { member.phoneLabel },
                                            avatarBase64 = member.avatarBase64,
                                            sizeDp = 44,
                                            onlineDot = member.online
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (isSelf) {
                                                    "${member.displayName.ifBlank { "You" }} (${str("You", "আপনি")})"
                                                } else {
                                                    member.displayName.ifBlank { member.phoneLabel.ifBlank { "Member" } }
                                                },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (member.phoneLabel.isNotBlank()) {
                                                Text(
                                                    text = member.phoneLabel,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        if (memberIsAdmin) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MewOnlineGreen.copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = str("Admin", "এডমিন"),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MewOnlineGreen,
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                    if (idx < sortedMembers.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 72.dp, end = 16.dp),
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Danger Actions
                    item(key = "group_danger_actions") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { confirmLeaveDialog = true },
                                enabled = !groupBusy,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("group_info_exit_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(str("Exit Group", "গ্রুপ থেকে বের হন"), fontWeight = FontWeight.Bold)
                            }

                            if (room.creatorId == myUid) {
                                OutlinedButton(
                                    onClick = { confirmDeleteDialog = true },
                                    enabled = !groupBusy,
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("group_info_delete_button")
                                ) {
                                    Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(str("Delete Group", "গ্রুপ ডিলিট করুন"), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditInfoDialog && room != null) {
        EditGroupInfoDialog(
            initialName = room.groupName,
            initialDescription = room.groupDescription,
            onDismiss = { showEditInfoDialog = false },
            onSave = { name, desc ->
                showEditInfoDialog = false
                viewModel.updateGroupInfo(name, desc, null)
            }
        )
    }

    if (showAddMembersDialog && room != null) {
        AddParticipantsDialog(
            existingUids = room.memberUids.toSet(),
            knownContacts = knownContacts,
            phoneSearchState = phoneSearchState,
            isBusy = groupBusy,
            onSearchPhone = { viewModel.searchFriendForGroup(it) },
            onClearSearch = { viewModel.clearGroupPhoneSearch() },
            onDismiss = {
                viewModel.clearGroupPhoneSearch()
                showAddMembersDialog = false
            },
            onConfirmAdd = { selected ->
                viewModel.addGroupMembers(selected) {
                    showAddMembersDialog = false
                }
            }
        )
    }

    selectedMemberForAction?.let { member ->
        val memberIsAdmin = room?.isAdmin(member.userId) == true
        ModalBottomSheet(
            onDismissRequest = { selectedMemberForAction = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = member.displayName.ifBlank { member.phoneLabel },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                MemberSheetItem(
                    icon = Icons.AutoMirrored.Filled.Chat,
                    label = str("Message privately", "প্রাইভেট মেসেজ পাঠান"),
                    tag = "member_action_dm"
                ) {
                    selectedMemberForAction = null
                    viewModel.openDirectChatWithMember(member, onOpenDirectRoom)
                }

                if (isAdmin) {
                    MemberSheetItem(
                        icon = Icons.Default.AdminPanelSettings,
                        label = if (memberIsAdmin) {
                            str("Dismiss as admin", "এডমিন পদ সরান")
                        } else {
                            str("Make group admin", "গ্রুপ এডমিন বানান")
                        },
                        tag = "member_action_toggle_admin"
                    ) {
                        selectedMemberForAction = null
                        viewModel.setGroupMemberAdmin(member, makeAdmin = !memberIsAdmin)
                    }

                    MemberSheetItem(
                        icon = Icons.Default.PersonRemove,
                        label = str("Remove from group", "গ্রুপ থেকে সরিয়ে দিন"),
                        tag = "member_action_remove",
                        destructive = true
                    ) {
                        selectedMemberForAction = null
                        viewModel.removeGroupMember(member)
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }

    if (confirmLeaveDialog) {
        AlertDialog(
            onDismissRequest = { confirmLeaveDialog = false },
            title = { Text(str("Exit group?", "গ্রুপ থেকে বের হবেন?"), fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    str(
                        "You will stop receiving new messages and calls from this group.",
                        "গ্রুপ থেকে বের হলে নতুন মেসেজ ও কল আর পাবেন না।"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmLeaveDialog = false
                        viewModel.leaveGroup(onLeftOrDeleted)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(str("Exit", "বের হন"))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeaveDialog = false }) {
                    Text(str("Cancel", "বাতিল"))
                }
            }
        )
    }

    if (confirmDeleteDialog) {
        AlertDialog(
            onDismissRequest = { confirmDeleteDialog = false },
            title = { Text(str("Delete group?", "গ্রুপ ডিলিট করবেন?"), fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    str(
                        "This permanently deletes the group room and invite code for all members.",
                        "এতে গ্রুপটি ও ইনভাইট কোড সব সদস্যের জন্য স্থায়ীভাবে মুছে যাবে।"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDeleteDialog = false
                        viewModel.deleteGroupRoom(onLeftOrDeleted)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(str("Delete", "ডিলিট"))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteDialog = false }) {
                    Text(str("Cancel", "বাতিল"))
                }
            }
        )
    }
}

@Composable
private fun QuickGroupAction(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(tag)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(21.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun GroupPermRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
        )
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun MemberSheetItem(
    icon: ImageVector,
    label: String,
    tag: String,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun EditGroupInfoDialog(
    initialName: String,
    initialDescription: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var description by remember { mutableStateOf(initialDescription) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str("Edit Group Info", "গ্রুপের তথ্য এডিট করুন"), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 60) name = it },
                    label = { Text(str("Group Name", "গ্রুপের নাম")) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("edit_group_name_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { if (it.length <= 500) description = it },
                    label = { Text(str("Description", "বিবরণ")) },
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("edit_group_desc_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim(), description.trim()) },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.testTag("edit_group_save_button")
            ) {
                Text(str("Save", "সেভ"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str("Cancel", "বাতিল")) }
        }
    )
}

@Composable
private fun AddParticipantsDialog(
    existingUids: Set<String>,
    knownContacts: List<PhoneDirectoryEntry>,
    phoneSearchState: PhoneSearchState,
    isBusy: Boolean,
    onSearchPhone: (String) -> Unit,
    onClearSearch: () -> Unit,
    onDismiss: () -> Unit,
    onConfirmAdd: (List<PhoneDirectoryEntry>) -> Unit
) {
    var phoneInput by remember { mutableStateOf("") }
    val selected = remember { mutableStateMapOf<String, PhoneDirectoryEntry>() }
    val availableKnown = remember(knownContacts, existingUids) {
        knownContacts.filter { it.userId !in existingUids && it.e2eePublicKey.isNotBlank() }
    }
    val remainingSlots = (50 - existingUids.size).coerceAtLeast(0)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(26.dp))
                .testTag("add_participants_dialog")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = str("Add Participants", "সদস্য যোগ করুন"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = it },
                    placeholder = { Text(str("Friend's phone number…", "বন্ধুর ফোন নম্বর…")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchPhone(phoneInput) }),
                    trailingIcon = {
                        if (phoneInput.isNotEmpty()) {
                            IconButton(onClick = {
                                phoneInput = ""
                                onClearSearch()
                            }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("add_member_phone_input")
                )

                Button(
                    onClick = { onSearchPhone(phoneInput) },
                    enabled = phoneInput.count { it.isDigit() } >= 7,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("add_member_find_button")
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(str("Find by Phone", "নম্বর দিয়ে খুঁজুন"))
                }

                when (phoneSearchState) {
                    PhoneSearchState.Idle -> Unit
                    PhoneSearchState.Searching -> {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    }
                    is PhoneSearchState.Error -> {
                        Text(phoneSearchState.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    is PhoneSearchState.NotFound -> {
                        Text(
                            str("No user found for ${phoneSearchState.formattedPhone}", "${phoneSearchState.formattedPhone} পাওয়া যায়নি"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is PhoneSearchState.Found -> {
                        val entry = phoneSearchState.entry
                        if (entry.userId in existingUids || phoneSearchState.isSelf) {
                            Text(
                                str("${entry.displayName} is already in this group.", "${entry.displayName} ইতিমধ্যেই গ্রুপে আছেন।"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MewOnlineGreen
                            )
                        } else {
                            val checked = selected.containsKey(entry.userId)
                            CandidateAddRow(
                                entry = entry,
                                checked = checked,
                                onToggle = {
                                    if (checked) selected.remove(entry.userId)
                                    else if (selected.size < remainingSlots) selected[entry.userId] = entry
                                }
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = availableKnown.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = str("From your contacts", "আপনার পরিচিতি থেকে"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        availableKnown.take(6).forEach { entry ->
                            val checked = selected.containsKey(entry.userId)
                            CandidateAddRow(
                                entry = entry,
                                checked = checked,
                                onToggle = {
                                    if (checked) selected.remove(entry.userId)
                                    else if (selected.size < remainingSlots) selected[entry.userId] = entry
                                }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Text(str("Cancel", "বাতিল"))
                    }
                    Button(
                        onClick = { onConfirmAdd(selected.values.toList()) },
                        enabled = selected.isNotEmpty() && !isBusy,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f).height(46.dp).testTag("add_member_confirm_button")
                    ) {
                        Text(str("Add (${selected.size})", "যোগ (${selected.size})"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CandidateAddRow(
    entry: PhoneDirectoryEntry,
    checked: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MemberAvatar(
            name = entry.displayName.ifBlank { entry.phoneNumber },
            avatarBase64 = entry.avatarBase64,
            sizeDp = 38
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(entry.displayName.ifBlank { entry.phoneNumber }, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(entry.phoneNumber, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (checked) {
            Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
        } else {
            Checkbox(checked = false, onCheckedChange = { onToggle() })
        }
    }
}
