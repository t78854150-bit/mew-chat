package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.DEFAULT_AUTO_REPLY_TEXT
import com.example.ui.chat.ChatViewModel
import com.example.ui.lock.LockMode
import com.example.ui.theme.MewVioletBright

private val AUTO_REPLY_PRESETS = listOf(
    "Busy right now, I'll reply soon" to "I'm busy right now, I'll get back to you soon.",
    "Sleeping, talk in the morning" to "I'm sleeping right now, let's talk in the morning.",
    "Away / studying, be right back" to "I'm away right now, I'll check messages in a bit.",
    "Call me if it's urgent" to "Can't check messages right now, call me if it's urgent."
)

private val WALLPAPER_SWATCHES = listOf(
    listOf(Color(0xFF7C3AED), Color(0xFF100E18)),
    listOf(Color(0xFF6D28D9), Color(0xFF28194A)),
    listOf(Color(0xFF3B82F6), Color(0xFF1A2547)),
    listOf(Color(0xFFDB2777), Color(0xFF311635)),
    listOf(Color(0xFF14B8A6), Color(0xFF13262B))
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: ChatViewModel,
    onBack: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenMemory: () -> Unit,
    onRequestPinFlow: (LockMode) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val settings by viewModel.localSettings.collectAsStateWithLifecycle()
    val myMember by viewModel.myMember.collectAsStateWithLifecycle()

    var autoReplyEnabled by remember(myMember?.autoReplyEnabled) {
        mutableStateOf(myMember?.autoReplyEnabled ?: false)
    }
    var autoReplyAiEnabled by remember(myMember?.autoReplyAiEnabled) {
        mutableStateOf(myMember?.autoReplyAiEnabled ?: false)
    }
    var autoReplyText by remember(myMember?.autoReplyText) {
        mutableStateOf(myMember?.autoReplyText?.ifBlank { DEFAULT_AUTO_REPLY_TEXT } ?: DEFAULT_AUTO_REPLY_TEXT)
    }
    var presetMenuOpen by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var sysNotifAllowed by remember {
        mutableStateOf(
            NotificationManagerCompat.from(context).areNotificationsEnabled() &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED)
        )
    }
    var askedNotifOnce by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                sysNotifAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
                    (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        askedNotifOnce = true
        sysNotifAllowed = granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (granted) {
            viewModel.setNotificationsEnabled(true)
        } else {
            viewModel.showToast("Notification permission denied. Tap Notification Permission to open Settings.")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Quick Nav Card
                SettingsCard {
                    NavRow(
                        icon = Icons.Default.Person,
                        title = "Profile & Friend",
                        subtitle = myMember?.displayName?.ifBlank { "Edit photo & name" } ?: "Edit photo & name",
                        tag = "settings_nav_profile",
                        onClick = onOpenProfile
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    NavRow(
                        icon = Icons.Default.Psychology,
                        title = "Digital Profile (Memory)",
                        subtitle = "AI learns your preferences & style",
                        tag = "settings_nav_memory",
                        onClick = onOpenMemory
                    )
                }

                // Native Notifications & Privacy Card
                SettingsCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Notifications, contentDescription = null, tint = MewVioletBright)
                        Text("Notifications & Privacy", style = MaterialTheme.typography.titleMedium)
                    }
                    ToggleRow(
                        title = "Native Notifications",
                        subtitle = "MessagingStyle alerts & inline reply",
                        checked = settings.notificationsEnabled,
                        tag = "settings_notifications_switch",
                        onCheckedChange = { wantEnable ->
                            if (wantEnable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    viewModel.setNotificationsEnabled(true)
                                } else {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            } else {
                                viewModel.setNotificationsEnabled(wantEnable)
                            }
                        }
                    )
                    ToggleRow(
                        title = "Always-On Instant Alerts",
                        subtitle = "Stay connected even when app is closed (shows quiet status bar icon)",
                        checked = settings.instantNotifications && settings.notificationsEnabled,
                        tag = "settings_instant_notifications_switch",
                        onCheckedChange = { wantInstant ->
                            if (wantInstant && !settings.notificationsEnabled) {
                                viewModel.setNotificationsEnabled(true)
                            }
                            viewModel.setInstantNotificationsEnabled(wantInstant)
                        }
                    )
                    ToggleRow(
                        title = "Discreet Lock-Screen Preview",
                        subtitle = "Hide message text in notifications",
                        checked = settings.discreetNotifications,
                        tag = "settings_discreet_switch",
                        onCheckedChange = { viewModel.setDiscreetNotifications(it) }
                    )
                    ToggleRow(
                        title = "Send Read Receipts",
                        subtitle = "Show blue ticks when you read messages",
                        checked = myMember?.sendReadReceipts ?: true,
                        tag = "settings_read_receipts_switch",
                        onCheckedChange = { viewModel.updateReadReceipts(it) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    NavRow(
                        icon = Icons.Default.NotificationsActive,
                        title = "Notification Permission",
                        subtitle = when {
                            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && sysNotifAllowed ->
                                "Allowed automatically on Android 12 or lower — tap for channel settings"
                            sysNotifAllowed ->
                                "Allowed — tap to open system notification settings"
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedNotifOnce ->
                                "Tap to allow notification permission"
                            else ->
                                "Blocked in system settings — tap to enable"
                        },
                        tag = "settings_notif_permission_row",
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !sysNotifAllowed &&
                                !askedNotifOnce
                            ) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                val notifIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                                val fallbackIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                                runCatching { context.startActivity(notifIntent) }
                                    .onFailure { runCatching { context.startActivity(fallbackIntent) } }
                            }
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    NavRow(
                        icon = Icons.Default.BatteryChargingFull,
                        title = "Battery & Background Settings",
                        subtitle = "Set Battery to Unrestricted so alerts arrive instantly when closed",
                        tag = "settings_battery_row",
                        onClick = {
                            val appSettingsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                            }
                            runCatching { context.startActivity(appSettingsIntent) }
                        }
                    )
                }

                // App Lock Card
                SettingsCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = MewVioletBright)
                        Text("App Lock", style = MaterialTheme.typography.titleMedium)
                    }
                    ToggleRow(
                        title = "4-Digit PIN Lock",
                        subtitle = if (settings.appLockEnabled) "Locks after 30s away" else "Protect chat with a PIN",
                        checked = settings.appLockEnabled,
                        tag = "settings_pin_lock_switch",
                        onCheckedChange = { enable ->
                            if (enable) onRequestPinFlow(LockMode.CREATE)
                            else onRequestPinFlow(LockMode.VERIFY_TO_DISABLE)
                        }
                    )
                    if (settings.appLockEnabled) {
                        TextButton(
                            onClick = { onRequestPinFlow(LockMode.VERIFY_TO_CHANGE) },
                            modifier = Modifier.testTag("settings_change_pin_button")
                        ) {
                            Text("Change 4-Digit PIN")
                        }
                        ToggleRow(
                            title = "Biometric Unlock",
                            subtitle = "Fingerprint or face unlock",
                            checked = settings.biometricLockEnabled,
                            tag = "settings_biometric_switch",
                            onCheckedChange = { viewModel.setBiometricLockEnabled(it) }
                        )
                    }
                }

                // MewChat AI Auto-Reply Card
                SettingsCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MewVioletBright)
                        Text("Offline Auto-Reply (MewChat AI)", style = MaterialTheme.typography.titleMedium)
                    }
                    ToggleRow(
                        title = "Enable Offline Auto-Reply",
                        subtitle = "Replies automatically when you're offline for 2+ minutes",
                        checked = autoReplyEnabled,
                        tag = "settings_autoreply_switch",
                        onCheckedChange = {
                            autoReplyEnabled = it
                            viewModel.updateAutoReply(it, autoReplyAiEnabled, autoReplyText)
                        }
                    )

                    ExposedDropdownMenuBox(
                        expanded = presetMenuOpen,
                        onExpandedChange = { presetMenuOpen = it }
                    ) {
                        OutlinedTextField(
                            value = "Choose a preset message",
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = presetMenuOpen) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                            shape = RoundedCornerShape(14.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = presetMenuOpen,
                            onDismissRequest = { presetMenuOpen = false }
                        ) {
                            AUTO_REPLY_PRESETS.forEach { (label, body) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        autoReplyText = body
                                        presetMenuOpen = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = autoReplyText,
                        onValueChange = { if (it.length <= 180) autoReplyText = it },
                        label = { Text("Custom auto-reply message") },
                        maxLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_autoreply_input")
                    )

                    ToggleRow(
                        title = "Let MewChat AI answer questions",
                        subtitle = "Uses Gemini AI while keeping private memories hidden",
                        checked = autoReplyAiEnabled,
                        tag = "settings_autoreply_ai_switch",
                        onCheckedChange = {
                            autoReplyAiEnabled = it
                            viewModel.updateAutoReply(autoReplyEnabled, it, autoReplyText)
                        }
                    )

                    Button(
                        onClick = {
                            viewModel.updateAutoReply(autoReplyEnabled, autoReplyAiEnabled, autoReplyText)
                            viewModel.showToast("Auto-reply settings saved")
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_autoreply_save_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MewVioletBright)
                    ) {
                        Text("Save Auto-Reply")
                    }
                }

                // Theme & Wallpaper Card
                SettingsCard {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium)
                    ToggleRow(
                        title = "Dark Soft Purple Theme",
                        subtitle = "Switch between dark plum and light lavender mist",
                        checked = settings.darkTheme,
                        tag = "settings_theme_switch",
                        onCheckedChange = { viewModel.setDarkTheme(it) }
                    )
                    Text("Chat Wallpaper", style = MaterialTheme.typography.bodyMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        WALLPAPER_SWATCHES.forEachIndexed { idx, colors ->
                            val selected = settings.wallpaperIndex == idx
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(colors))
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) Color.White else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                                    .clickable { viewModel.setWallpaperIndex(idx) }
                                    .testTag("settings_wallpaper_$idx"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = "Selected wallpaper",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("settings_sign_out_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sign Out", fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun NavRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MewVioletBright, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}
