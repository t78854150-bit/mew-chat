package com.example.ui.navigation

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.ai.MewAiRepository
import com.example.data.CallRepository
import com.example.data.ChatRepository
import com.example.data.LocalPreferencesRepository
import com.example.data.LocalSettings
import com.example.data.NetworkMonitor
import com.example.data.SharedIntentHandler
import com.example.data.UiState
import com.example.data.UserAccount
import com.example.data.authEmailToE164
import com.example.data.authStateFlow
import com.example.data.signOutUser
import com.example.firebase.ensureFirebaseInitialized
import com.example.notifications.AppVisibilityTracker
import com.example.notifications.MessageSyncWorker
import com.example.notifications.MewListenerService
import com.example.notifications.NotificationHelper
import com.example.notifications.PushTriggerClient
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.LanguageSelectionScreen
import com.example.ui.call.CallOverlayHost
import com.example.ui.call.CallViewModel
import com.example.ui.call.OutgoingCallRequest
import com.example.ui.call.OutgoingGroupCallRequest
import com.example.ui.chat.ChatScreen
import com.example.ui.chat.ChatViewModel
import com.example.ui.group.CreateGroupScreen
import com.example.ui.group.GroupInfoScreen
import com.example.ui.home.ChatsListScreen
import com.example.ui.home.ChatsListViewModel
import com.example.ui.home.FindFriendScreen
import com.example.ui.lock.AppLockOverlay
import com.example.ui.lock.LockMode
import com.example.ui.screens.ContactInfoScreen
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.OwnProfileScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.MewChatTheme
import com.example.update.AppUpdateInfo
import com.example.update.AppUpdateManager
import com.example.gamezone.GameZoneScreen
import com.example.gamezone.LudoBackgroundFloatingBanner
import com.example.gamezone.LudoBackgroundSession
import com.example.gamezone.LudoGameScreen
import com.example.gamezone.LudoMode
import com.example.gamezone.LudoViewModel
import com.example.gamezone.fps.BotDifficulty
import com.example.gamezone.fps.FpsBackgroundFloatingBanner
import com.example.gamezone.fps.FpsBackgroundSession
import com.example.gamezone.fps.FpsGameMode
import com.example.gamezone.fps.FpsGameScreen
import com.example.gamezone.fps.FpsLeaderboardScreen
import com.example.gamezone.fps.FpsLoadoutScreen
import com.example.gamezone.fps.FpsLobbyScreen
import com.example.gamezone.fps.FpsMapId
import com.example.gamezone.fps.FpsMatchSize
import com.example.gamezone.fps.FpsMissionsScreen
import com.example.gamezone.fps.FpsTeam
import com.example.update.UpdateDownloadStatus
import androidx.navigation.compose.currentBackStackEntryAsState
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

const val ROUTE_CHATS = "chats"
const val ROUTE_FIND_FRIEND = "find_friend?phone={phone}"
const val ROUTE_CREATE_GROUP = "create_group"
const val ROUTE_CHAT = "chat/{roomId}"
const val ROUTE_SEARCH = "search/{roomId}"
const val ROUTE_GALLERY = "gallery/{roomId}"
const val ROUTE_CONTACT_INFO = "contact/{roomId}"
const val ROUTE_GROUP_INFO = "group/{roomId}"
const val ROUTE_OWN_PROFILE = "own_profile"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_GAME_ZONE = "game_zone"
const val ROUTE_LUDO_GAME = "ludo_game?mode={mode}&gameId={gameId}&count={count}"
const val ROUTE_FPS_LOBBY = "fps_lobby?roomId={roomId}&size={size}"
const val ROUTE_FPS_GAME = "fps_game?roomId={roomId}&size={size}&team={team}&online={online}&diff={diff}&mode={mode}&map={map}"
const val ROUTE_FPS_LEADERBOARD = "fps_leaderboard"
const val ROUTE_FPS_LOADOUT = "fps_loadout"
const val ROUTE_FPS_MISSIONS = "fps_missions"

@Composable
fun MewChatApp(
    isForeground: Boolean,
    lockRequiredTrigger: Long,
    onCallActiveStateChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()

    LaunchedEffect(isForeground) {
        AppVisibilityTracker.isAppForeground = isForeground
    }

    val firebaseInitError = remember(appContext) {
        runCatching {
            if (!ensureFirebaseInitialized(appContext)) {
                return@runCatching "Firebase could not be initialized."
            }
            null
        }.getOrElse { it.localizedMessage ?: it::class.java.simpleName }
    }

    if (firebaseInitError != null) {
        MewChatTheme(appTheme = AppThemeStyle.DARK) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = firebaseInitError,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
        return
    }

    val prefsRepo = remember(appContext) { LocalPreferencesRepository(appContext) }
    val chatRepo = remember(appContext) { ChatRepository(appContext) }
    val callRepo = remember(appContext) { CallRepository(appContext) }
    val aiRepo = remember { MewAiRepository() }
    val isOnline by NetworkMonitor.observeIsOnline(appContext).collectAsStateWithLifecycle()

    val settingsState = produceState<LocalSettings?>(initialValue = null, key1 = prefsRepo) {
        prefsRepo.settingsFlow.collect { value = it }
    }
    val settings = settingsState.value

    val pendingIncomingCallId by SharedIntentHandler.pendingIncomingCallId.collectAsStateWithLifecycle()
    val pendingCallActionTop by SharedIntentHandler.pendingCallAction.collectAsStateWithLifecycle()
    val wakingForCall = pendingIncomingCallId != null || pendingCallActionTop != null

    var splashDone by remember { mutableStateOf(wakingForCall) }
    LaunchedEffect(wakingForCall) {
        if (wakingForCall) {
            splashDone = true
        } else if (!splashDone) {
            delay(650L)
            splashDone = true
        }
    }

    val currentUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    var pendingDisplayName by remember { mutableStateOf("") }
    var pendingPhone by remember { mutableStateOf("") }
    var pendingPassword by remember { mutableStateOf("") }
    var authInProgress by remember { mutableStateOf(false) }

    var isLocked by remember { mutableStateOf(false) }
    var initializedLockCheck by remember { mutableStateOf(false) }

    LaunchedEffect(settings, lockRequiredTrigger) {
        val current = settings ?: return@LaunchedEffect
        if (!initializedLockCheck) {
            initializedLockCheck = true
            isLocked = current.appLockEnabled
        } else if (lockRequiredTrigger > 0L && current.appLockEnabled) {
            isLocked = true
        }
    }

    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var updateDismissed by remember { mutableStateOf(false) }
    var updateDownloadStatus by remember { mutableStateOf<UpdateDownloadStatus>(UpdateDownloadStatus.Idle) }

    fun startUpdateDownload(update: AppUpdateInfo) {
        if (updateDownloadStatus is UpdateDownloadStatus.Downloading) return
        Toast.makeText(context, "আপডেট ডাউনলোড হচ্ছে…", Toast.LENGTH_SHORT).show()
        scope.launch {
            AppUpdateManager.downloadAndInstallApk(appContext, update).collect { status ->
                updateDownloadStatus = status
                when (status) {
                    is UpdateDownloadStatus.Installing -> {
                        updateDismissed = true
                        updateDownloadStatus = UpdateDownloadStatus.Idle
                    }
                    is UpdateDownloadStatus.Failed -> {
                        updateDownloadStatus = UpdateDownloadStatus.Idle
                    }
                    else -> Unit
                }
            }
        }
    }

    val unknownAppsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val pending = availableUpdate ?: return@rememberLauncherForActivityResult
        if (AppUpdateManager.canInstallUnknownApps(appContext)) {
            startUpdateDownload(pending)
        } else {
            Toast.makeText(
                context,
                "আপডেট ইনস্টল করতে অজানা অ্যাপ ইনস্টল অনুমতি চালু করুন।",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    LaunchedEffect(Unit) {
        val update = AppUpdateManager.checkForUpdate(appContext)
        if (update != null) {
            availableUpdate = update
        }
    }

    MewChatTheme(
        appTheme = settings?.appTheme ?: AppThemeStyle.LIGHT,
        appLanguage = settings?.appLanguage ?: AppLanguage.ENGLISH
    ) {
        if (!splashDone || settings == null) {
            SplashScreen()
            return@MewChatTheme
        }

        if (settings.appLanguage == null) {
            LanguageSelectionScreen(
                onLanguageSelected = { chosen ->
                    scope.launch { prefsRepo.setAppLanguage(chosen) }
                }
            )
            return@MewChatTheme
        }

        val activeUpdate = availableUpdate
        if (activeUpdate != null && !updateDismissed) {
            val downloadingStatus = updateDownloadStatus as? UpdateDownloadStatus.Downloading
            val isDownloading = downloadingStatus != null
            AlertDialog(
                onDismissRequest = {
                    if (!isDownloading) updateDismissed = true
                },
                title = {
                    Text(
                        text = "নতুন আপডেট এসেছে",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "নতুন ভার্সন (${activeUpdate.tagName}) পাওয়া গেছে। সেরা অভিজ্ঞতা ও নতুন ফিচার পেতে এখনই আপডেট করুন।"
                        )
                        if (downloadingStatus != null) {
                            val progress = downloadingStatus.progressFraction
                            if (progress != null) {
                                val pct = (progress * 100).toInt()
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = "ডাউনলোড হচ্ছে… $pct%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text(
                                    text = "ডাউনলোড শুরু হচ্ছে…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (!AppUpdateManager.canInstallUnknownApps(appContext)) {
                                Toast.makeText(
                                    context,
                                    "অনুগ্রহ করে অজানা অ্যাপ ইনস্টল করার অনুমতি দিন",
                                    Toast.LENGTH_SHORT
                                ).show()
                                runCatching {
                                    unknownAppsLauncher.launch(
                                        AppUpdateManager.buildUnknownAppsSettingsIntent(appContext)
                                    )
                                }
                            } else {
                                startUpdateDownload(activeUpdate)
                            }
                        },
                        enabled = !isDownloading,
                        modifier = Modifier.testTag("update_dialog_confirm_button")
                    ) {
                        Text("আপডেট করুন")
                    }
                },
                dismissButton = {
                    if (!isDownloading) {
                        TextButton(
                            onClick = { updateDismissed = true },
                            modifier = Modifier.testTag("update_dialog_later_button")
                        ) {
                            Text("পরে")
                        }
                    }
                }
            )
        }

        if (isLocked && settings.appLockEnabled) {
            AppLockOverlay(
                mode = LockMode.UNLOCK,
                biometricEnabled = settings.biometricLockEnabled,
                prefsRepo = prefsRepo,
                onSuccess = { isLocked = false },
                onForgotResetSignOut = {
                    isLocked = false
                    MewListenerService.syncState(appContext, false)
                    scope.launch {
                        prefsRepo.setCachedRoomId("")
                        signOutUser(scope)
                    }
                }
            )
            return@MewChatTheme
        }

        val user = currentUser
        if (user == null) {
            LaunchedEffect(Unit) {
                MewListenerService.syncState(appContext, false)
            }
            AuthScreen(
                appScope = scope,
                onAuthPending = { name, phone, password ->
                    pendingDisplayName = name
                    pendingPhone = phone
                    pendingPassword = password
                    authInProgress = true
                },
                onAuthFailed = {
                    pendingDisplayName = ""
                    pendingPhone = ""
                    pendingPassword = ""
                    authInProgress = false
                },
                onAuthSuccess = { name, phone, password ->
                    if (name.isNotBlank()) pendingDisplayName = name
                    if (phone.isNotBlank()) pendingPhone = phone
                    if (password.isNotBlank()) pendingPassword = password
                    authInProgress = false
                }
            )
            return@MewChatTheme
        }

        key(user.uid) {
            var sessionError by remember(user.uid) { mutableStateOf<String?>(null) }
            var sessionReady by remember(user.uid) { mutableStateOf(false) }
            var sessionAttempt by remember(user.uid) { mutableIntStateOf(0) }
            val userAccountHolder = remember(user.uid) { MutableStateFlow<UserAccount?>(null) }

            val accountState by remember(user.uid, sessionAttempt) {
                chatRepo.observeUserAccount(user.uid)
                    .map<UserAccount?, UiState<UserAccount?>> { UiState.Success(it) }
                    .catch { emit(UiState.Error(it.localizedMessage ?: "Failed to load profile")) }
            }.collectAsStateWithLifecycle(initialValue = UiState.Loading)

            LaunchedEffect(accountState) {
                val acc = (accountState as? UiState.Success)?.data
                if (acc != null) {
                    userAccountHolder.value = acc
                }
            }

            LaunchedEffect(user.uid, sessionAttempt, authInProgress) {
                if (sessionReady || authInProgress) return@LaunchedEffect
                val phone = pendingPhone
                    .ifBlank { user.phoneNumber.orEmpty() }
                    .ifBlank { authEmailToE164(user.email) }
                val name = pendingDisplayName
                    .ifBlank { user.displayName.orEmpty() }

                chatRepo.ensureUserSessionAndKeys(
                    context = appContext,
                    displayName = name,
                    phoneLabel = phone,
                    rawPassword = pendingPassword.ifBlank { null },
                    preferCachedFast = wakingForCall
                ).onSuccess { initializedAcc ->
                    userAccountHolder.value = initializedAcc
                    pendingDisplayName = ""
                    pendingPhone = ""
                    pendingPassword = ""
                    sessionError = null
                    sessionReady = true
                }.onFailure { err ->
                    sessionError = err.localizedMessage ?: "Could not initialize encrypted session"
                }
            }

            when {
                !sessionReady && sessionError != null -> {
                    ErrorRetryScreen(
                        message = sessionError.orEmpty(),
                        onRetry = {
                            sessionError = null
                            sessionReady = false
                            sessionAttempt++
                        },
                        onSignOut = {
                            MewListenerService.syncState(appContext, false)
                            pendingDisplayName = ""
                            pendingPhone = ""
                            pendingPassword = ""
                            authInProgress = false
                            scope.launch {
                                prefsRepo.setCachedRoomId("")
                                signOutUser(scope)
                            }
                        }
                    )
                }

                !sessionReady -> {
                    LoadingScreen()
                }

                else -> {
                        val chatsListVm: ChatsListViewModel = viewModel(
                            key = "home_${user.uid}",
                            factory = viewModelFactory {
                                initializer {
                                    ChatsListViewModel(
                                        chatRepo = chatRepo,
                                        prefsRepo = prefsRepo,
                                        appContext = appContext,
                                        currentUserId = user.uid,
                                        userAccountFlow = userAccountHolder
                                    )
                                }
                            }
                        )

                        val callVm: CallViewModel = viewModel(
                            key = "call_${user.uid}",
                            factory = viewModelFactory {
                                initializer {
                                    CallViewModel(
                                        callRepo = callRepo,
                                        chatRepo = chatRepo,
                                        appContext = appContext,
                                        currentUserId = user.uid,
                                        myAccountProvider = { userAccountHolder.value }
                                    )
                                }
                            }
                        )

                        val callStatusBanner by callVm.statusBanner.collectAsStateWithLifecycle()
                        LaunchedEffect(callStatusBanner) {
                            val msg = callStatusBanner ?: return@LaunchedEffect
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            callVm.clearBanner()
                        }

                        LaunchedEffect(appContext, user.uid) {
                            MessageSyncWorker.schedule(appContext)
                        }

                        LaunchedEffect(user.uid, isOnline, sessionReady) {
                            if (!sessionReady || !isOnline) return@LaunchedEffect
                            val firestoreDb = FirebaseFirestore.getInstance(
                                appContext.getString(R.string.firestore_database_id)
                            )
                            runCatching {
                                val fcmToken = FirebaseMessaging.getInstance().token.await()
                                if (!fcmToken.isNullOrBlank()) {
                                    chatRepo.syncFcmToken(fcmToken)
                                }
                            }
                            runCatching {
                                PushTriggerClient.flushPendingMessagePushes(appContext, firestoreDb)
                            }
                        }

                        LaunchedEffect(
                            appContext,
                            user.uid,
                            isForeground,
                            settings.notificationsEnabled,
                            settings.instantNotifications
                        ) {
                            val shouldRun = settings.notificationsEnabled && settings.instantNotifications
                            if (!shouldRun) {
                                MewListenerService.syncState(appContext, false)
                            } else if (isForeground) {
                                MewListenerService.syncState(appContext, true)
                            }
                        }

                        val activeCall by callVm.activeCall.collectAsStateWithLifecycle()
                        val liveRoomCalls by callVm.liveRoomCalls.collectAsStateWithLifecycle()
                        LaunchedEffect(activeCall, pendingIncomingCallId, pendingCallActionTop) {
                            val currentCall = activeCall
                            if (currentCall != null && currentCall.id == pendingIncomingCallId) {
                                SharedIntentHandler.consumeIncomingCall()
                            }
                            val hasLiveCall = (currentCall != null && !currentCall.isTerminal()) ||
                                pendingIncomingCallId != null ||
                                pendingCallActionTop != null
                            onCallActiveStateChanged(hasLiveCall)
                        }

                        var activePinModal by remember { mutableStateOf<LockMode?>(null) }
                        var highlightMessageId by remember { mutableStateOf<String?>(null) }
                        val navController = rememberNavController()
                        val pendingNotifRoom by SharedIntentHandler.pendingNotificationRoomId.collectAsStateWithLifecycle()
                        val pendingCallAction by SharedIntentHandler.pendingCallAction.collectAsStateWithLifecycle()

                        LaunchedEffect(pendingNotifRoom) {
                            val targetRoom = pendingNotifRoom ?: return@LaunchedEffect
                            SharedIntentHandler.consumeOpenRoom()
                            navController.navigate("chat/${Uri.encode(targetRoom)}") {
                                launchSingleTop = true
                            }
                        }

                        LaunchedEffect(pendingCallAction) {
                            val (targetCallId, action) = pendingCallAction ?: return@LaunchedEffect
                            SharedIntentHandler.consumeCallAction()
                            if (action == NotificationHelper.CALL_ACTION_ACCEPT) {
                                callVm.acceptCallById(targetCallId)
                            }
                        }

                        if (activePinModal != null) {
                            val mode = activePinModal!!
                            AppLockOverlay(
                                mode = mode,
                                biometricEnabled = false,
                                prefsRepo = prefsRepo,
                                onSuccess = {
                                    when (mode) {
                                        LockMode.CREATE -> {
                                            activePinModal = null
                                            chatsListVm.showToast("PIN Lock enabled")
                                        }
                                        LockMode.VERIFY_TO_DISABLE -> {
                                            activePinModal = null
                                            chatsListVm.disableAppLock()
                                        }
                                        LockMode.VERIFY_TO_CHANGE -> {
                                            activePinModal = LockMode.CREATE
                                        }
                                        LockMode.UNLOCK -> {
                                            activePinModal = null
                                        }
                                    }
                                },
                                onCancel = { activePinModal = null }
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxSize()) {
                                NavHost(
                                    navController = navController,
                                    startDestination = ROUTE_CHATS
                                ) {
                                    composable(ROUTE_CHATS) {
                                        ChatsListScreen(
                                            viewModel = chatsListVm,
                                            onOpenChat = { roomId ->
                                                navController.navigate("chat/${Uri.encode(roomId)}")
                                            },
                                            onOpenFindFriend = { prefillPhone ->
                                                navController.navigate("find_friend?phone=${Uri.encode(prefillPhone)}")
                                            },
                                            onOpenCreateGroup = {
                                                navController.navigate(ROUTE_CREATE_GROUP)
                                            },
                                            onOpenOwnProfile = { navController.navigate(ROUTE_OWN_PROFILE) },
                                            onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                                            onOpenGameZone = { navController.navigate(ROUTE_GAME_ZONE) }
                                        )
                                    }

                                    composable(ROUTE_CREATE_GROUP) {
                                        CreateGroupScreen(
                                            viewModel = chatsListVm,
                                            onBack = { navController.popBackStack() },
                                            onGroupCreated = { roomId ->
                                                navController.navigate("chat/${Uri.encode(roomId)}") {
                                                    popUpTo(ROUTE_CHATS)
                                                }
                                            }
                                        )
                                    }

                                    composable(
                                        route = ROUTE_FIND_FRIEND,
                                        arguments = listOf(
                                            navArgument("phone") {
                                                type = NavType.StringType
                                                defaultValue = ""
                                            }
                                        )
                                    ) { backStackEntry ->
                                        val prefill = backStackEntry.arguments?.getString("phone").orEmpty()
                                        FindFriendScreen(
                                            viewModel = chatsListVm,
                                            initialPhone = prefill,
                                            onBack = { navController.popBackStack() },
                                            onChatOpened = { roomId ->
                                                navController.navigate("chat/${Uri.encode(roomId)}") {
                                                    popUpTo(ROUTE_CHATS)
                                                }
                                            },
                                            onOpenCreateGroup = {
                                                navController.navigate(ROUTE_CREATE_GROUP)
                                            }
                                        )
                                    }

                                    composable(
                                        route = ROUTE_CHAT,
                                        arguments = listOf(navArgument("roomId") { type = NavType.StringType })
                                    ) { backStackEntry ->
                                        val roomId = backStackEntry.arguments?.getString("roomId").orEmpty()
                                        val chatVm: ChatViewModel = viewModel(
                                            viewModelStoreOwner = backStackEntry,
                                            key = "${user.uid}_$roomId",
                                            factory = viewModelFactory {
                                                initializer {
                                                    ChatViewModel(
                                                        chatRepo = chatRepo,
                                                        aiRepo = aiRepo,
                                                        prefsRepo = prefsRepo,
                                                        appContext = appContext,
                                                        currentUserId = user.uid,
                                                        roomId = roomId,
                                                        myAccountProvider = { userAccountHolder.value }
                                                    )
                                                }
                                            }
                                        )

                                        LaunchedEffect(isForeground, roomId) {
                                            chatVm.onForegroundStateChanged(isForeground)
                                        }

                                        ChatScreen(
                                            viewModel = chatVm,
                                            highlightMessageId = highlightMessageId,
                                            onHighlightConsumed = { highlightMessageId = null },
                                            onBack = { navController.popBackStack() },
                                            onOpenContactInfo = { navController.navigate("contact/${Uri.encode(roomId)}") },
                                            onOpenGroupInfo = { navController.navigate("group/${Uri.encode(roomId)}") },
                                            onOpenSearch = { navController.navigate("search/${Uri.encode(roomId)}") },
                                            onOpenGallery = { navController.navigate("gallery/${Uri.encode(roomId)}") },
                                            onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                                            ongoingRoomCall = liveRoomCalls[roomId]?.takeIf { activeCall?.id != it.id },
                                            onJoinCall = { liveCall -> callVm.joinOngoingGroupCall(liveCall) },
                                            onStartCall = { partnerUid, partnerName, partnerAvatar, callType ->
                                                callVm.initiateCall(
                                                    OutgoingCallRequest(
                                                        roomId = roomId,
                                                        partnerUid = partnerUid,
                                                        partnerName = partnerName,
                                                        partnerAvatarBase64 = partnerAvatar,
                                                        callType = callType
                                                    )
                                                )
                                            },
                                            onStartGroupCall = { groupName, groupAvatar, memberUids, callType ->
                                                callVm.initiateGroupCall(
                                                    OutgoingGroupCallRequest(
                                                        roomId = roomId,
                                                        groupName = groupName,
                                                        groupAvatarBase64 = groupAvatar,
                                                        memberUids = memberUids,
                                                        callType = callType
                                                    )
                                                )
                                            },
                                            onJoinLudo = { gameId, count ->
                                                navController.navigate(
                                                    "ludo_game?mode=${LudoMode.ONLINE_FRIENDS.key}&gameId=${Uri.encode(gameId)}&count=$count"
                                                ) { launchSingleTop = true }
                                            },
                                            onJoinFps = { fpsRoomId, teamSize ->
                                                navController.navigate(
                                                    "fps_lobby?roomId=${Uri.encode(fpsRoomId)}&size=$teamSize"
                                                ) { launchSingleTop = true }
                                            }
                                        )
                                    }

                                composable(
                                    route = ROUTE_SEARCH,
                                    arguments = listOf(navArgument("roomId") { type = NavType.StringType })
                                ) { backStackEntry ->
                                    val roomId = backStackEntry.arguments?.getString("roomId").orEmpty()
                                    val chatEntry = remember(backStackEntry) {
                                        navController.getBackStackEntry("chat/${Uri.encode(roomId)}")
                                    }
                                    val chatVm: ChatViewModel = viewModel(
                                        viewModelStoreOwner = chatEntry,
                                        key = "${user.uid}_$roomId"
                                    )
                                    SearchScreen(
                                        viewModel = chatVm,
                                        onBack = { navController.popBackStack() },
                                        onSelectMessage = { msgId ->
                                            highlightMessageId = msgId
                                            navController.popBackStack()
                                        }
                                    )
                                }

                                composable(
                                    route = ROUTE_GALLERY,
                                    arguments = listOf(navArgument("roomId") { type = NavType.StringType })
                                ) { backStackEntry ->
                                    val roomId = backStackEntry.arguments?.getString("roomId").orEmpty()
                                    val chatEntry = remember(backStackEntry) {
                                        navController.getBackStackEntry("chat/${Uri.encode(roomId)}")
                                    }
                                    val chatVm: ChatViewModel = viewModel(
                                        viewModelStoreOwner = chatEntry,
                                        key = "${user.uid}_$roomId"
                                    )
                                    GalleryScreen(
                                        viewModel = chatVm,
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(
                                    route = ROUTE_CONTACT_INFO,
                                    arguments = listOf(navArgument("roomId") { type = NavType.StringType })
                                ) { backStackEntry ->
                                    val roomId = backStackEntry.arguments?.getString("roomId").orEmpty()
                                    val chatEntry = remember(backStackEntry) {
                                        navController.getBackStackEntry("chat/${Uri.encode(roomId)}")
                                    }
                                    val chatVm: ChatViewModel = viewModel(
                                        viewModelStoreOwner = chatEntry,
                                        key = "${user.uid}_$roomId"
                                    )
                                    ContactInfoScreen(
                                        viewModel = chatVm,
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(
                                    route = ROUTE_GROUP_INFO,
                                    arguments = listOf(navArgument("roomId") { type = NavType.StringType })
                                ) { backStackEntry ->
                                    val roomId = backStackEntry.arguments?.getString("roomId").orEmpty()
                                    val chatEntry = remember(backStackEntry) {
                                        navController.getBackStackEntry("chat/${Uri.encode(roomId)}")
                                    }
                                    val chatVm: ChatViewModel = viewModel(
                                        viewModelStoreOwner = chatEntry,
                                        key = "${user.uid}_$roomId"
                                    )
                                    GroupInfoScreen(
                                        viewModel = chatVm,
                                        onBack = { navController.popBackStack() },
                                        onOpenSearch = { navController.navigate("search/${Uri.encode(roomId)}") },
                                        onOpenGallery = { navController.navigate("gallery/${Uri.encode(roomId)}") },
                                        onOpenDirectRoom = { directRoomId ->
                                            navController.navigate("chat/${Uri.encode(directRoomId)}") {
                                                popUpTo(ROUTE_CHATS)
                                            }
                                        },
                                        onStartGroupCall = { groupName, groupAvatar, memberUids, callType ->
                                            callVm.initiateGroupCall(
                                                OutgoingGroupCallRequest(
                                                    roomId = roomId,
                                                    groupName = groupName,
                                                    groupAvatarBase64 = groupAvatar,
                                                    memberUids = memberUids,
                                                    callType = callType
                                                )
                                            )
                                        },
                                        onLeftOrDeleted = {
                                            navController.popBackStack(ROUTE_CHATS, inclusive = false)
                                        }
                                    )
                                }

                                composable(ROUTE_OWN_PROFILE) {
                                    OwnProfileScreen(
                                        viewModel = chatsListVm,
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(ROUTE_GAME_ZONE) {
                                    val localPrefs by chatsListVm.localSettings.collectAsStateWithLifecycle()
                                    val account by chatsListVm.userAccountFlow.collectAsStateWithLifecycle()
                                    GameZoneScreen(
                                        currentUid = user.uid,
                                        currentName = account?.displayName?.ifBlank { null } ?: "You",
                                        currentAvatarBase64 = account?.avatarBase64.orEmpty(),
                                        soundEnabled = localPrefs.gameSoundEnabled,
                                        onToggleSound = { chatsListVm.setGameSoundEnabled(!localPrefs.gameSoundEnabled) },
                                        onStartLocalLudo = {
                                            navController.navigate("ludo_game?mode=${LudoMode.VS_AI_1V1.key}&gameId=local&count=2") {
                                                launchSingleTop = true
                                            }
                                        },
                                        onOpenOnlineLudo = { gameId, count ->
                                            navController.navigate("ludo_game?mode=${LudoMode.ONLINE_FRIENDS.key}&gameId=${Uri.encode(gameId)}&count=$count") {
                                                launchSingleTop = true
                                            }
                                        },
                                        onStartLocalFps = { teamSize, team, diff, mode, mapId ->
                                            navController.navigate("fps_game?roomId=local&size=$teamSize&team=${team.key}&online=false&diff=${diff.key}&mode=${mode.key}&map=${mapId.key}") {
                                                launchSingleTop = true
                                            }
                                        },
                                        onOpenFpsLobby = { fpsRoomId, teamSize ->
                                            navController.navigate("fps_lobby?roomId=${Uri.encode(fpsRoomId)}&size=$teamSize") {
                                                launchSingleTop = true
                                            }
                                        },
                                        onOpenFpsLeaderboard = {
                                            navController.navigate(ROUTE_FPS_LEADERBOARD) {
                                                launchSingleTop = true
                                            }
                                        },
                                        onOpenFpsLoadout = {
                                            navController.navigate(ROUTE_FPS_LOADOUT) {
                                                launchSingleTop = true
                                            }
                                        },
                                        onOpenFpsMissions = {
                                            navController.navigate(ROUTE_FPS_MISSIONS) {
                                                launchSingleTop = true
                                            }
                                        },
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(
                                    route = ROUTE_LUDO_GAME,
                                    arguments = listOf(
                                        navArgument("mode") { type = NavType.StringType; defaultValue = LudoMode.VS_AI_1V1.key },
                                        navArgument("gameId") { type = NavType.StringType; defaultValue = "local" },
                                        navArgument("count") { type = NavType.IntType; defaultValue = 2 }
                                    )
                                ) { backStackEntry ->
                                    val mode = LudoMode.fromKey(backStackEntry.arguments?.getString("mode"))
                                    val gameId = backStackEntry.arguments?.getString("gameId").orEmpty().ifBlank { "local" }
                                    val count = backStackEntry.arguments?.getInt("count") ?: 2
                                    val account by chatsListVm.userAccountFlow.collectAsStateWithLifecycle()
                                    val ludoVm: LudoViewModel = viewModel(
                                        viewModelStoreOwner = backStackEntry,
                                        key = "${user.uid}_ludo_${mode.key}_$gameId",
                                        factory = viewModelFactory {
                                            initializer {
                                                LudoViewModel(
                                                    appContext = appContext,
                                                    prefsRepo = prefsRepo,
                                                    mode = mode,
                                                    onlineGameId = gameId,
                                                    localUid = user.uid,
                                                    localName = account?.displayName?.ifBlank { null } ?: "You",
                                                    localAvatarBase64 = account?.avatarBase64.orEmpty(),
                                                    initialPlayerCount = count
                                                )
                                            }
                                        }
                                    )
                                    val chatItemsState by chatsListVm.chatItemsState.collectAsStateWithLifecycle()
                                    LudoGameScreen(
                                        viewModel = ludoVm,
                                        chatItemsState = chatItemsState,
                                        onInviteToChat = { roomId, memberUids, gId, pCount ->
                                            chatsListVm.sendLudoInviteToRoom(roomId, memberUids, gId, pCount)
                                        },
                                        onMinimizeToChat = {
                                            navController.popBackStack(ROUTE_CHATS, inclusive = false)
                                        },
                                        onExitFully = { navController.popBackStack() }
                                    )
                                }

                                composable(
                                    route = ROUTE_FPS_LOBBY,
                                    arguments = listOf(
                                        navArgument("roomId") { type = NavType.StringType; defaultValue = "" },
                                        navArgument("size") { type = NavType.IntType; defaultValue = 2 }
                                    )
                                ) { backStackEntry ->
                                    val fpsRoomId = backStackEntry.arguments?.getString("roomId").orEmpty()
                                    val size = backStackEntry.arguments?.getInt("size") ?: 2
                                    val chatItemsState by chatsListVm.chatItemsState.collectAsStateWithLifecycle()
                                    FpsLobbyScreen(
                                        roomId = fpsRoomId,
                                        initialTeamSize = size,
                                        currentUid = user.uid,
                                        chatItemsState = chatItemsState,
                                        onInviteToChat = { chatRoomId, memberUids, fId, tSize ->
                                            chatsListVm.sendFpsInviteToRoom(chatRoomId, memberUids, fId, tSize)
                                        },
                                        onMatchStarted = { fId, tSize, diffKey, modeKey, mapKey ->
                                            navController.navigate(
                                                "fps_game?roomId=${Uri.encode(fId)}&size=$tSize&team=ALPHA&online=true&diff=$diffKey&mode=$modeKey&map=$mapKey"
                                            ) {
                                                popUpTo("fps_lobby?roomId={roomId}&size={size}") { inclusive = true }
                                                launchSingleTop = true
                                            }
                                        },
                                        onMinimizeToChat = {
                                            navController.popBackStack(ROUTE_CHATS, inclusive = false)
                                        },
                                        onExitFully = { navController.popBackStack() }
                                    )
                                }

                                composable(
                                    route = ROUTE_FPS_GAME,
                                    arguments = listOf(
                                        navArgument("roomId") { type = NavType.StringType; defaultValue = "local" },
                                        navArgument("size") { type = NavType.IntType; defaultValue = 2 },
                                        navArgument("team") { type = NavType.StringType; defaultValue = "ALPHA" },
                                        navArgument("online") { type = NavType.BoolType; defaultValue = false },
                                        navArgument("diff") { type = NavType.StringType; defaultValue = BotDifficulty.NORMAL.key },
                                        navArgument("mode") { type = NavType.StringType; defaultValue = FpsGameMode.TDM.key },
                                        navArgument("map") { type = NavType.StringType; defaultValue = FpsMapId.SANDSTONE.key }
                                    )
                                ) { backStackEntry ->
                                    val fpsRoomId = backStackEntry.arguments?.getString("roomId").orEmpty().ifBlank { "local" }
                                    val size = backStackEntry.arguments?.getInt("size") ?: 2
                                    val team = FpsTeam.fromKey(backStackEntry.arguments?.getString("team"))
                                    val online = backStackEntry.arguments?.getBoolean("online") ?: false
                                    val diff = BotDifficulty.fromKey(backStackEntry.arguments?.getString("diff"))
                                    val mode = FpsGameMode.fromKey(backStackEntry.arguments?.getString("mode"))
                                    val mapId = FpsMapId.fromKey(backStackEntry.arguments?.getString("map"))
                                    val localPrefs by chatsListVm.localSettings.collectAsStateWithLifecycle()
                                    val account by chatsListVm.userAccountFlow.collectAsStateWithLifecycle()
                                    FpsGameScreen(
                                        roomId = fpsRoomId,
                                        matchSize = FpsMatchSize.fromTeamSize(size),
                                        localUid = user.uid,
                                        localName = account?.displayName?.ifBlank { null } ?: "Player",
                                        localAvatarBase64 = account?.avatarBase64.orEmpty(),
                                        localTeam = team,
                                        initialBotDifficulty = diff,
                                        initialGameMode = mode,
                                        initialMapId = mapId,
                                        isOnline = online,
                                        soundEnabled = localPrefs.gameSoundEnabled,
                                        onToggleSound = { chatsListVm.setGameSoundEnabled(!localPrefs.gameSoundEnabled) },
                                        onMinimizeToChat = {
                                            navController.popBackStack(ROUTE_CHATS, inclusive = false)
                                        },
                                        onExit = { navController.popBackStack() }
                                    )
                                }

                                composable(ROUTE_FPS_LEADERBOARD) {
                                    val account by chatsListVm.userAccountFlow.collectAsStateWithLifecycle()
                                    FpsLeaderboardScreen(
                                        currentUid = user.uid,
                                        currentName = account?.displayName?.ifBlank { null } ?: "Player",
                                        currentAvatarBase64 = account?.avatarBase64.orEmpty(),
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(ROUTE_FPS_LOADOUT) {
                                    FpsLoadoutScreen(
                                        currentUid = user.uid,
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(ROUTE_FPS_MISSIONS) {
                                    val account by chatsListVm.userAccountFlow.collectAsStateWithLifecycle()
                                    FpsMissionsScreen(
                                        currentUid = user.uid,
                                        currentName = account?.displayName?.ifBlank { null } ?: "Player",
                                        currentAvatarBase64 = account?.avatarBase64.orEmpty(),
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(ROUTE_SETTINGS) {
                                    SettingsScreen(
                                        viewModel = chatsListVm,
                                        onBack = { navController.popBackStack() },
                                        onOpenOwnProfile = { navController.navigate(ROUTE_OWN_PROFILE) },
                                        onRequestPinFlow = { mode -> activePinModal = mode },
                                        onSignOut = {
                                            callVm.endOrCancelCall()
                                            MewListenerService.syncState(appContext, false)
                                            pendingDisplayName = ""
                                            pendingPhone = ""
                                            pendingPassword = ""
                                            authInProgress = false
                                            scope.launch {
                                                val rooms = chatRepo.fetchUserRoomsOnce(user.uid)
                                                rooms.forEach { r ->
                                                    chatRepo.updatePresence(r.id, online = false, typing = false)
                                                }
                                                chatRepo.clearFcmToken()
                                                prefsRepo.clearCachedUserAccount()
                                                prefsRepo.setCachedRoomId("")
                                                signOutUser(scope)
                                            }
                                        }
                                    )
                                }
                            }
                                val backStackEntry by navController.currentBackStackEntryAsState()
                                val currentRoute = backStackEntry?.destination?.route.orEmpty()
                                val ludoNotice by LudoBackgroundSession.noticeEvent.collectAsStateWithLifecycle()
                                LaunchedEffect(ludoNotice) {
                                    if (!ludoNotice.isNullOrBlank()) {
                                        Toast.makeText(context, ludoNotice, Toast.LENGTH_LONG).show()
                                        LudoBackgroundSession.clearNotice()
                                    }
                                }
                                LudoBackgroundFloatingBanner(
                                    visible = !currentRoute.startsWith("ludo_game") && !currentRoute.startsWith("fps_"),
                                    onReopen = { gameId, count ->
                                        navController.navigate(
                                            "ludo_game?mode=${LudoMode.ONLINE_FRIENDS.key}&gameId=${Uri.encode(gameId)}&count=$count"
                                        ) { launchSingleTop = true }
                                    },
                                    onCloseRoom = {
                                        LudoBackgroundSession.closeAndDeleteIfHost()
                                    },
                                    modifier = Modifier.align(Alignment.TopCenter)
                                )
                                val fpsNotice by FpsBackgroundSession.noticeEvent.collectAsStateWithLifecycle()
                                LaunchedEffect(fpsNotice) {
                                    if (!fpsNotice.isNullOrBlank()) {
                                        Toast.makeText(context, fpsNotice, Toast.LENGTH_LONG).show()
                                        FpsBackgroundSession.clearNotice()
                                    }
                                }
                                FpsBackgroundFloatingBanner(
                                    visible = !currentRoute.startsWith("fps_") && !currentRoute.startsWith("ludo_game"),
                                    onReopen = { fRoomId, tSize, isPlaying ->
                                        if (isPlaying) {
                                            navController.navigate("fps_game?roomId=${Uri.encode(fRoomId)}&size=$tSize&team=ALPHA&online=true") {
                                                launchSingleTop = true
                                            }
                                        } else {
                                            navController.navigate("fps_lobby?roomId=${Uri.encode(fRoomId)}&size=$tSize") {
                                                launchSingleTop = true
                                            }
                                        }
                                    },
                                    onCloseRoom = { FpsBackgroundSession.closeAndDeleteIfHost() },
                                    modifier = Modifier.align(Alignment.TopCenter)
                                )
                                CallOverlayHost(callViewModel = callVm)
                            }
                        }
                }
            }
        }
    }
}

@Composable
private fun LoadingScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun ErrorRetryScreen(
    message: String,
    onRetry: () -> Unit,
    onSignOut: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(message, color = MaterialTheme.colorScheme.error)
            Button(onClick = onRetry) { Text("Retry") }
            OutlinedButton(onClick = onSignOut) { Text("Sign Out") }
        }
    }
}

@Composable
private fun SplashScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(id = R.drawable.img_mew_logo),
                contentDescription = "Mew Chat",
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(24.dp)),
                contentScale = ContentScale.Crop
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Mew Chat",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}
