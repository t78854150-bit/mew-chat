package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.FaceRetouchingNatural
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UiState
import com.example.ui.chat.ChatViewModel
import com.example.ui.chat.MemberAvatar
import com.example.ui.home.ChatsListViewModel
import com.example.ui.media.ProfileAvatarCropDialog
import com.example.ui.theme.MewOnlineGreen
import com.example.ui.theme.str

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnProfileScreen(
    viewModel: ChatsListViewModel,
    onBack: () -> Unit,
    onOpenAvatarStudio: () -> Unit = {}
) {
    val context = LocalContext.current
    val userAccount by viewModel.userAccountFlow.collectAsStateWithLifecycle()

    var displayName by remember(userAccount?.displayName) {
        mutableStateOf(userAccount?.displayName.orEmpty())
    }
    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }
    var showSourceDialog by remember { mutableStateOf(false) }
    var showNumberInfoDialog by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingCropUri = uri
        }
    }

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            viewModel.saveOwnProfileBitmap(displayName, bitmap)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraPreviewLauncher.launch(null)
        } else {
            viewModel.showToast("Camera permission is needed to take profile photo")
        }
    }

    val accent = MaterialTheme.colorScheme.primary

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str("My Profile", "আমার প্রোফাইল")) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("profile_back_button")) {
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clickable { showSourceDialog = true }
                                .testTag("profile_change_photo_button")
                        ) {
                            MemberAvatar(
                                name = displayName.ifBlank { "Me" },
                                avatarBase64 = userAccount?.avatarBase64.orEmpty(),
                                sizeDp = 90
                            )
                        }
                        TextButton(onClick = { showSourceDialog = true }) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(str("Change & Crop Photo", "ছবি পরিবর্তন ও ক্রপ করুন"))
                        }

                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { if (it.length <= 30) displayName = it },
                            label = { Text(str("Display Name", "নাম")) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_name_input")
                        )

                        Button(
                            onClick = { viewModel.saveOwnProfile(displayName, null) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("profile_save_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accent)
                        ) {
                            Text(str("Save Profile", "প্রোফাইল সেভ করুন"), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = str("Registered Number", "নিবন্ধিত নম্বর"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = { showNumberInfoDialog = true },
                                modifier = Modifier.testTag("profile_number_info_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = str("Number info", "নম্বরের তথ্য"),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Text(
                            text = userAccount?.phoneNumber?.ifBlank { "Verified Phone" } ?: "Verified Phone",
                            style = MaterialTheme.typography.titleMedium,
                            color = accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = str("3D World Character", "৩ডি ওয়ার্ল্ড ক্যারেক্টার"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = str(
                                "Customize your face, hair, hat, glasses, outfit, and colors for Mew World 3D.",
                                "Mew World 3D-র জন্য মুখ, চুল, টুপি, চশমা ও পোশাক নিজের মতো সাজিয়ে সেভ করুন।"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onOpenAvatarStudio,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("profile_avatar_studio_button")
                        ) {
                            Icon(Icons.Default.FaceRetouchingNatural, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(str("Customize 3D Avatar", "৩ডি অ্যাভাটার সাজান"), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    pendingCropUri?.let { uri ->
        ProfileAvatarCropDialog(
            sourceUri = uri,
            onDismiss = { pendingCropUri = null },
            onCropped = { croppedBmp ->
                pendingCropUri = null
                viewModel.saveOwnProfileBitmap(displayName, croppedBmp)
            }
        )
    }

    if (showSourceDialog) {
        AlertDialog(
            onDismissRequest = { showSourceDialog = false },
            title = { Text(str("Profile Photo Source", "প্রোফাইল ছবি বাছাই করুন")) },
            text = { Text(str("Choose how you want to set your profile photo.", "ছবি কোথা থেকে নেবেন তা বেছে নিন।")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSourceDialog = false
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                ) {
                    Text(str("Select From Gallery", "গ্যালারি থেকে নিন"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showSourceDialog = false
                        if (ContextCompat.checkSelfPermission(
                                context,
                                android.Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            cameraPreviewLauncher.launch(null)
                        } else {
                            cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
                        }
                    }
                ) {
                    Text(str("Take Photo with Camera", "ক্যামেরা দিয়ে তুলুন"))
                }
            }
        )
    }

    if (showNumberInfoDialog) {
        AlertDialog(
            onDismissRequest = { showNumberInfoDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MewOnlineGreen,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    text = str("Registered Number", "নিবন্ধিত নম্বর"),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = str(
                        "Friends can find you in Mew Chat using this phone number. All chats are end-to-end encrypted.",
                        "বন্ধুরা এই নম্বর দিয়ে আপনাকে Mew Chat-এ খুঁজে পাবে। সব চ্যাট এন্ড-টু-এন্ড এনক্রিপ্টেড।"
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = { showNumberInfoDialog = false }) {
                    Text(str("Got it", "বুঝেছি"), fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactInfoScreen(
    viewModel: ChatViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val partnerMember by viewModel.partnerMember.collectAsStateWithLifecycle()
    val roomState by viewModel.roomState.collectAsStateWithLifecycle()
    val fingerprint by viewModel.safetyFingerprint.collectAsStateWithLifecycle()
    val room = (roomState as? UiState.Success)?.data
    val isBlockedByMe = room != null && viewModel.currentUserId in room.blockedBy
    val accent = MaterialTheme.colorScheme.primary

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str("Contact Info", "পরিচিতির তথ্য")) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("contact_info_back_button")) {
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MemberAvatar(
                            name = partnerMember?.displayName ?: "Friend",
                            avatarBase64 = partnerMember?.avatarBase64.orEmpty(),
                            sizeDp = 88,
                            onlineDot = partnerMember?.online == true
                        )
                        Text(
                            text = partnerMember?.displayName?.ifBlank { "Mew Friend" } ?: "Mew Friend",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        val phone = partnerMember?.phoneLabel.orEmpty()
                        if (phone.isNotBlank()) {
                            Text(
                                text = phone,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // E2EE Safety Number Verification Card
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                        .testTag("e2ee_security_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = null,
                                tint = MewOnlineGreen
                            )
                            Text(str("End-to-End Encryption", "এন্ড-টু-এন্ড এনক্রিপশন"), style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = str(
                                "Messages, photos, and voice notes are encrypted with keys held only on your and your friend's devices.",
                                "মেসেজ, ছবি ও ভয়েস নোট শুধুমাত্র আপনার ও বন্ধুর ডিভাইসের সিক্রেট কী দিয়ে সুরক্ষিত।"
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (fingerprint.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = fingerprint,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                            TextButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Mew Chat Security Code", fingerprint))
                                    viewModel.showToast("Security code copied")
                                },
                                modifier = Modifier.testTag("copy_safety_code_button")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(str("Copy Safety Number", "নিরাপত্তা কোড কপি করুন"))
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = { viewModel.toggleBlock() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("contact_block_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = if (isBlockedByMe) {
                        ButtonDefaults.outlinedButtonColors(contentColor = accent)
                    } else {
                        ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    }
                ) {
                    Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (isBlockedByMe) str("Unblock Friend", "আনব্লক করুন") else str("Block Friend", "ব্লক করুন"),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
