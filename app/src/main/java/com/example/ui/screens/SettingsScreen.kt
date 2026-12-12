package com.example.ui.screens

import android.Manifest
import android.app.NotificationManager
import android.content.Context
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.DisappearingTimer
import com.example.ui.home.ChatsListViewModel
import com.example.ui.lock.LockMode
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.LocalMewThemeExtras
import com.example.ui.theme.str

private data class SettingInfoPopup(
    val icon: ImageVector,
    val title: String,
    val description: String
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: ChatsListViewModel,
    onBack: () -> Unit,
    onOpenOwnProfile: () -> Unit,
    onRequestPinFlow: (LockMode) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val settings by viewModel.localSettings.collectAsStateWithLifecycle()
    val userAccount by viewModel.userAccountFlow.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var activeInfoPopup by remember { mutableStateOf<SettingInfoPopup?>(null) }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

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

    val notifManager = remember(context) {
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }
    var fullScreenCallAllowed by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                notifManager.canUseFullScreenIntent()
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                sysNotifAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
                    (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED)
                fullScreenCallAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                    notifManager.canUseFullScreenIntent()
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

    activeInfoPopup?.let { info ->
        AlertDialog(
            onDismissRequest = { activeInfoPopup = null },
            shape = RoundedCornerShape(24.dp),
            icon = {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = info.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            },
            title = {
                Text(
                    text = info.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Text(
                    text = info.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            },
            confirmButton = {
                FilledTonalButton(
                    onClick = { activeInfoPopup = null },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = str("Got it", "বুঝেছি"),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = str("Settings", "সেটিংস"),
                        fontWeight = FontWeight.Bold
                    )
                },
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
                // Profile Nav Card
                SettingsCard {
                    val currentName = userAccount?.displayName?.takeIf { it.isNotBlank() }
                    val profileInfoDesc = if (currentName != null) {
                        str(
                            "Signed in as $currentName. Tap this row to update your display name, profile photo, or view your registered number.",
                            "বর্তমান নাম: $currentName। আপনার নাম, প্রোফাইল ছবি পরিবর্তন করতে বা রেজিস্টার্ড নম্বর দেখতে এখানে ট্যাপ করুন।"
                        )
                    } else {
                        str(
                            "Edit your display name, profile photo, and view your registered phone number.",
                            "আপনার নাম ও প্রোফাইল ছবি পরিবর্তন করুন এবং রেজিস্টার্ড নম্বর দেখুন।"
                        )
                    }
                    NavRow(
                        icon = Icons.Default.Person,
                        title = str("My Profile", "আমার প্রোফাইল"),
                        infoDescription = profileInfoDesc,
                        tag = "settings_nav_profile",
                        onShowInfo = { activeInfoPopup = it },
                        onClick = onOpenOwnProfile
                    )
                }

                // App Language Card
                SettingsCard {
                    SectionHeader(
                        icon = Icons.Default.Translate,
                        title = str("Language · ভাষা", "ভাষা · Language"),
                        infoDescription = str(
                            "Switch the entire Mew Chat interface between English and বাংলা anytime.",
                            "যেকোনো সময় সম্পূর্ণ মিউ চ্যাট অ্যাপের ভাষা English এবং বাংলায় পরিবর্তন করুন।"
                        ),
                        infoTag = "settings_language_info",
                        onShowInfo = { activeInfoPopup = it }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppLanguage.entries.forEach { lang ->
                            val selected = (settings.appLanguage ?: AppLanguage.ENGLISH) == lang
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clickable { viewModel.setAppLanguage(lang) }
                                    .testTag("settings_language_${lang.code}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = lang.nativeName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                // Native Notifications & Privacy Card
                SettingsCard {
                    SectionHeader(
                        icon = Icons.Default.Notifications,
                        title = str("Notifications & Privacy", "নোটিফিকেশন ও প্রাইভেসি"),
                        infoDescription = str(
                            "Control how Mew Chat delivers alerts, lock-screen previews, read receipts, and chat sound effects.",
                            "মেসেজ নোটিফিকেশন, লক-স্ক্রিন প্রিভিউ, রিড রিসিপ্ট এবং চ্যাট সাউন্ড এখান থেকে নিয়ন্ত্রণ করুন।"
                        ),
                        infoTag = "settings_notifications_section_info",
                        onShowInfo = { activeInfoPopup = it }
                    )

                    ToggleRow(
                        icon = Icons.Default.NotificationsActive,
                        title = str("Native Notifications", "নোটিফিকেশন"),
                        infoDescription = str(
                            "Shows Android MessagingStyle alerts for incoming messages and lets you reply directly from the notification shade.",
                            "নতুন মেসেজ আসলে ফোনে মেসেজ অ্যালার্ট দেখাবে এবং নোটিফিকেশন থেকেই সরাসরি রিপ্লাই করা যাবে।"
                        ),
                        checked = settings.notificationsEnabled,
                        tag = "settings_notifications_switch",
                        onShowInfo = { activeInfoPopup = it },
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
                        icon = Icons.Default.Bolt,
                        title = str("Always-On Instant Alerts", "তাৎক্ষণিক ব্যাকগ্রাউন্ড অ্যালার্ট"),
                        infoDescription = str(
                            "Keeps a lightweight background listener active so messages alert you immediately even when the app is closed (shows a quiet status bar icon).",
                            "অ্যাপ বন্ধ থাকলেও সাথে সাথে মেসেজ অ্যালার্ট পেতে ব্যাকগ্রাউন্ড কানেকশন চালু রাখে (স্ট্যাটাস বারে একটি ছোট আইকন দেখাবে)।"
                        ),
                        checked = settings.instantNotifications && settings.notificationsEnabled,
                        tag = "settings_instant_notifications_switch",
                        onShowInfo = { activeInfoPopup = it },
                        onCheckedChange = { wantInstant ->
                            if (wantInstant && !settings.notificationsEnabled) {
                                viewModel.setNotificationsEnabled(true)
                            }
                            viewModel.setInstantNotificationsEnabled(wantInstant)
                        }
                    )

                    ToggleRow(
                        icon = Icons.Default.VisibilityOff,
                        title = str("Discreet Lock-Screen Preview", "লক-স্ক্রিন লেখা লুকান"),
                        infoDescription = str(
                            "Hides actual message content from notifications and lock-screen previews for extra privacy around others.",
                            "গোপনীয়তা রক্ষায় নোটিফিকেশন এবং লক-স্ক্রিনে মেসেজের মূল লেখা লুকিয়ে রাখবে।"
                        ),
                        checked = settings.discreetNotifications,
                        tag = "settings_discreet_switch",
                        onShowInfo = { activeInfoPopup = it },
                        onCheckedChange = { viewModel.setDiscreetNotifications(it) }
                    )

                    ToggleRow(
                        icon = Icons.Default.DoneAll,
                        title = str("Send Read Receipts", "রিড রিসিপ্ট (নীল টিক)"),
                        infoDescription = str(
                            "Shows blue double ticks to senders when you read their messages. Turning this off hides yours and others' read receipts.",
                            "আপনি মেসেজ পড়লে প্রেরক নীল টিক দেখতে পাবেন। বন্ধ করলে কেউ কারো পড়া হয়েছে কিনা দেখতে পাবে না।"
                        ),
                        checked = settings.sendReadReceipts,
                        tag = "settings_read_receipts_switch",
                        onShowInfo = { activeInfoPopup = it },
                        onCheckedChange = { viewModel.updateGlobalReadReceipts(it) }
                    )

                    ToggleRow(
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        title = str("Chat Sounds", "চ্যাট সাউন্ড"),
                        infoDescription = str(
                            "Plays soft chimes when typing, sending, or receiving messages inside chats.",
                            "চ্যাট করার সময় টাইপিং, মেসেজ পাঠানো এবং মেসেজ আসলে মিষ্টি সাউন্ড শোনাবে।"
                        ),
                        checked = settings.chatSoundsEnabled,
                        tag = "settings_chat_sounds_switch",
                        onShowInfo = { activeInfoPopup = it },
                        onCheckedChange = { viewModel.setChatSoundsEnabled(it) }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                    val notifPermStatusDesc = when {
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && sysNotifAllowed ->
                            str(
                                "Current status: Allowed automatically. Tap this row to open Android notification channel settings.",
                                "বর্তমান অবস্থা: অনুমতি দেওয়া আছে। চ্যানেল সেটিংস দেখতে এই অপশনে ট্যাপ করুন।"
                            )
                        sysNotifAllowed ->
                            str(
                                "Current status: Allowed. Tap this row anytime to customize system notification settings.",
                                "বর্তমান অবস্থা: অনুমতি দেওয়া আছে। সিস্টেম নোটিফিকেশন সেটিংস খুলতে ট্যাপ করুন।"
                            )
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedNotifOnce ->
                            str(
                                "Current status: Not granted yet. Tap this row to grant permission so Mew Chat can alert you on new messages.",
                                "বর্তমান অবস্থা: অনুমতি দেওয়া হয়নি। নতুন মেসেজের অ্যালার্ট পেতে ট্যাপ করে অনুমতি দিন।"
                            )
                        else ->
                            str(
                                "Current status: Blocked in Android settings. Tap this row to open system settings and enable notifications.",
                                "বর্তমান অবস্থা: ফোনের সেটিংস থেকে বন্ধ আছে। চালু করতে এই অপশনে ট্যাপ করুন।"
                            )
                    }
                    NavRow(
                        icon = Icons.Default.AdminPanelSettings,
                        title = str("Notification Permission", "নোটিফিকেশন অনুমতি"),
                        infoDescription = notifPermStatusDesc,
                        tag = "settings_notif_permission_row",
                        onShowInfo = { activeInfoPopup = it },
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

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        NavRow(
                            icon = Icons.Default.Call,
                            title = str("Full-Screen Incoming Calls", "ফুল-স্ক্রিন ইনকামিং কল"),
                            infoDescription = if (fullScreenCallAllowed) {
                                str(
                                    "Current status: Allowed. Incoming calls will pop up over your lock screen and play your ringtone like WhatsApp.",
                                    "বর্তমান অবস্থা: চালু আছে। লক স্ক্রিনেও হোয়াটসঅ্যাপের মতো কল ভেসে উঠবে ও রিংটোন বাজবে।"
                                )
                            } else {
                                str(
                                    "Current status: Not allowed yet. Tap here to enable Full-Screen Notifications so calls wake your lock screen immediately.",
                                    "বর্তমান অবস্থা: অনুমতি দেওয়া নেই। লক স্ক্রিনে সাথে সাথে কল ভেসে উঠতে এখানে ট্যাপ করে Full-Screen Notifications চালু করুন।"
                                )
                            },
                            tag = "settings_fullscreen_calls_row",
                            onShowInfo = { activeInfoPopup = it },
                            onClick = {
                                val fsiIntent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                                val fallbackIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                                runCatching { context.startActivity(fsiIntent) }
                                    .onFailure { runCatching { context.startActivity(fallbackIntent) } }
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    }

                    NavRow(
                        icon = Icons.Default.BatteryChargingFull,
                        title = str("Battery & Background Settings", "ব্যাটারি ও ব্যাকগ্রাউন্ড সেটিংস"),
                        infoDescription = str(
                            "Set Battery usage to Unrestricted in Android app info so message alerts arrive instantly even when Mew Chat is closed.",
                            "অ্যাপ বন্ধ থাকলেও সাথে সাথে মেসেজ অ্যালার্ট পেতে ফোনের অ্যাপ সেটিংস থেকে Battery অপশনটি Unrestricted করে দিন।"
                        ),
                        tag = "settings_battery_row",
                        onShowInfo = { activeInfoPopup = it },
                        onClick = {
                            val appSettingsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                            }
                            runCatching { context.startActivity(appSettingsIntent) }
                        }
                    )
                }

                // Disappearing Messages Card
                SettingsCard {
                    SectionHeader(
                        icon = Icons.Default.Timer,
                        title = str("Disappearing Messages", "অদৃশ্য মেসেজ টাইমার"),
                        infoDescription = str(
                            "Automatically delete new messages you send after your chosen timer expires.",
                            "নির্বাচিত সময় শেষ হলে আপনার পাঠানো নতুন মেসেজগুলো স্বয়ংক্রিয়ভাবে মুছে যাবে।"
                        ),
                        infoTag = "settings_disappearing_info",
                        onShowInfo = { activeInfoPopup = it }
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DisappearingTimer.entries.forEach { timer ->
                            val selected = settings.disappearingTimer == timer
                            Surface(
                                shape = CircleShape,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                },
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                        shape = CircleShape
                                    )
                                    .clickable { viewModel.setDisappearingTimer(timer) }
                                    .testTag("settings_disappearing_${timer.key}")
                            ) {
                                Text(
                                    text = timer.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }

                // App Lock Card
                SettingsCard {
                    SectionHeader(
                        icon = Icons.Default.Lock,
                        title = str("App Lock", "অ্যাপ লক"),
                        infoDescription = str(
                            "Secure your chats with a private 4-digit PIN and optional fingerprint or face unlock.",
                            "৪ সংখ্যার পিন এবং ফিঙ্গারপ্রিন্ট বা ফেস আনলক দিয়ে আপনার চ্যাট সুরক্ষিত রাখুন।"
                        ),
                        infoTag = "settings_app_lock_info",
                        onShowInfo = { activeInfoPopup = it }
                    )

                    val pinLockDesc = if (settings.appLockEnabled) {
                        str(
                            "Enabled: Mew Chat automatically locks after 30 seconds in the background and requires your 4-digit PIN to reopen.",
                            "চালু আছে: ব্যাকগ্রাউন্ডে ৩০ সেকেন্ড থাকলে অ্যাপ লক হয়ে যাবে এবং খুলতে ৪ সংখ্যার পিন লাগবে।"
                        )
                    } else {
                        str(
                            "Protect your conversations by setting a 4-digit PIN required whenever opening Mew Chat.",
                            "মিউ চ্যাট খোলার সময় ৪ সংখ্যার পিন দিয়ে চ্যাট সুরক্ষিত রাখুন।"
                        )
                    }
                    ToggleRow(
                        icon = Icons.Default.Pin,
                        title = str("4-Digit PIN Lock", "৪ সংখ্যার পিন লক"),
                        infoDescription = pinLockDesc,
                        checked = settings.appLockEnabled,
                        tag = "settings_pin_lock_switch",
                        onShowInfo = { activeInfoPopup = it },
                        onCheckedChange = { enable ->
                            if (enable) onRequestPinFlow(LockMode.CREATE)
                            else onRequestPinFlow(LockMode.VERIFY_TO_DISABLE)
                        }
                    )

                    if (settings.appLockEnabled) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        NavRow(
                            icon = Icons.Default.Key,
                            title = str("Change 4-Digit PIN", "পিন পরিবর্তন করুন"),
                            infoDescription = str(
                                "Verify your current 4-digit PIN and set a new PIN anytime.",
                                "আপনার বর্তমান ৪ সংখ্যার পিন যাচাই করে নতুন পিন সেট করুন।"
                            ),
                            tag = "settings_change_pin_button",
                            onShowInfo = { activeInfoPopup = it },
                            onClick = { onRequestPinFlow(LockMode.VERIFY_TO_CHANGE) }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        ToggleRow(
                            icon = Icons.Default.Fingerprint,
                            title = str("Biometric Unlock", "বায়োমেট্রিক আনলক"),
                            infoDescription = str(
                                "Unlock Mew Chat quickly using your phone's fingerprint or face authentication instead of typing your PIN.",
                                "পিন টাইপ না করেই আপনার ফোনের ফিঙ্গারপ্রিন্ট বা ফেস আনলক দিয়ে দ্রুত অ্যাপ আনলক করুন।"
                            ),
                            checked = settings.biometricLockEnabled,
                            tag = "settings_biometric_switch",
                            onShowInfo = { activeInfoPopup = it },
                            onCheckedChange = { viewModel.setBiometricLockEnabled(it) }
                        )
                    }
                }

                // App Theme Card
                SettingsCard {
                    SectionHeader(
                        icon = Icons.Default.Palette,
                        title = str("App Theme", "অ্যাপ থিম"),
                        infoDescription = str(
                            "Choose a color style and mood for your entire Mew Chat app.",
                            "পুরো মিউ চ্যাট অ্যাপের জন্য আপনার পছন্দের রঙ ও থিম বেছে নিন।"
                        ),
                        infoTag = "settings_theme_info",
                        onShowInfo = { activeInfoPopup = it }
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppThemeStyle.entries.forEach { style ->
                            val selected = settings.appTheme == style
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clickable { viewModel.setAppTheme(style) }
                                    .testTag("settings_theme_${style.key}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.linearGradient(listOf(style.swatchPrimary, style.swatchSecondary))
                                            )
                                            .border(1.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = style.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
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
                    Text(str("Sign Out", "সাইন আউট"), fontWeight = FontWeight.Bold)
                }

                Text(
                    text = str(
                        "Mew Chat · Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        "Mew Chat · ভার্সন ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 12.dp)
                        .testTag("settings_version_label")
                )

                Spacer(modifier = Modifier.height(8.dp))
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
private fun SettingIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SettingInfoButton(
    title: String,
    tag: String,
    onClick: () -> Unit
) {
    val contentDesc = str("Info about $title", "$title সম্পর্কে তথ্য")
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(32.dp)
            .minimumInteractiveComponentSize()
            .testTag(tag)
    ) {
        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = contentDesc,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SectionHeader(
    icon: ImageVector,
    title: String,
    infoDescription: String,
    infoTag: String,
    onShowInfo: (SettingInfoPopup) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingIconBadge(icon = icon)
        Spacer(modifier = Modifier.width(12.dp))
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(4.dp))
            SettingInfoButton(
                title = title,
                tag = infoTag,
                onClick = {
                    onShowInfo(SettingInfoPopup(icon = icon, title = title, description = infoDescription))
                }
            )
        }
    }
}

@Composable
private fun NavRow(
    icon: ImageVector,
    title: String,
    infoDescription: String,
    tag: String,
    onShowInfo: (SettingInfoPopup) -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingIconBadge(icon = icon)
        Spacer(modifier = Modifier.width(12.dp))
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(4.dp))
            SettingInfoButton(
                title = title,
                tag = "${tag}_info",
                onClick = {
                    onShowInfo(SettingInfoPopup(icon = icon, title = title, description = infoDescription))
                }
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    infoDescription: String,
    checked: Boolean,
    tag: String,
    onShowInfo: (SettingInfoPopup) -> Unit,
    onCheckedChange: (Boolean) -> Unit
) {
    val extras = LocalMewThemeExtras.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingIconBadge(icon = icon)
        Spacer(modifier = Modifier.width(12.dp))
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(4.dp))
            SettingInfoButton(
                title = title,
                tag = "${tag}_info",
                onClick = {
                    onShowInfo(SettingInfoPopup(icon = icon, title = title, description = infoDescription))
                }
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                checkedBorderColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = extras.switchOffThumb,
                uncheckedTrackColor = extras.switchOffTrack,
                uncheckedBorderColor = extras.switchOffBorder
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}
