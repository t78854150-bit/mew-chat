package com.example.ui.navigation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.ai.MewAiRepository
import com.example.data.ChatRepository
import com.example.data.FIXED_PAIR_ROOM_ID
import com.example.data.LocalPreferencesRepository
import com.example.data.LocalSettings
import com.example.data.UiState
import com.example.data.UserAccount
import com.example.data.authEmailToE164
import com.example.data.authStateFlow
import com.example.data.signOutUser
import com.example.firebase.ensureFirebaseInitialized
import com.example.notifications.MessageSyncWorker
import com.example.notifications.MewListenerService
import com.example.ui.auth.AuthScreen
import com.example.ui.chat.ChatScreen
import com.example.ui.chat.ChatViewModel
import com.example.ui.lock.AppLockOverlay
import com.example.ui.lock.LockMode
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.MewChatTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

const val ROUTE_CHAT = "chat"
const val ROUTE_SEARCH = "search"
const val ROUTE_GALLERY = "gallery"
const val ROUTE_PROFILE = "profile"
const val ROUTE_MEMORY = "memory"
const val ROUTE_SETTINGS = "settings"

@Composable
fun MewChatApp(
    isForeground: Boolean,
    lockRequiredTrigger: Long
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()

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
    val aiRepo = remember { MewAiRepository() }

    val settingsState = produceState<LocalSettings?>(initialValue = null, key1 = prefsRepo) {
        prefsRepo.settingsFlow.collect { value = it }
    }
    val settings = settingsState.value

    var splashDone by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(650L)
        splashDone = true
    }

    val currentUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    var pendingDisplayName by remember { mutableStateOf("") }
    var pendingPhone by remember { mutableStateOf("") }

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

    MewChatTheme(appTheme = settings?.appTheme ?: AppThemeStyle.LIGHT) {
        if (!splashDone || settings == null) {
            SplashScreen()
            return@MewChatTheme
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
                onAuthSuccess = { name, phone ->
                    pendingDisplayName = name
                    pendingPhone = phone
                }
            )
            return@MewChatTheme
        }

        key(user.uid) {
            var pairingError by remember(user.uid) { mutableStateOf<String?>(null) }

            val accountState by remember(user.uid) {
                chatRepo.observeUserAccount(user.uid)
                    .map<UserAccount?, UiState<UserAccount?>> { UiState.Success(it) }
                    .catch { emit(UiState.Error(it.localizedMessage ?: "Failed to load profile")) }
            }.collectAsStateWithLifecycle(initialValue = UiState.Loading)

            LaunchedEffect(user.uid, accountState) {
                val acc = (accountState as? UiState.Success)?.data
                if (accountState is UiState.Success && acc?.activeRoomId != FIXED_PAIR_ROOM_ID) {
                    val phone = pendingPhone
                        .ifBlank { user.phoneNumber.orEmpty() }
                        .ifBlank { authEmailToE164(user.email) }
                    val name = pendingDisplayName
                        .ifBlank { acc?.displayName.orEmpty() }
                        .ifBlank { user.displayName.orEmpty() }
                        .ifBlank { phone.ifBlank { "Mew Friend" } }
                    chatRepo.ensureFixedPairRoom(name, phone)
                        .onSuccess {
                            pairingError = null
                            prefsRepo.setCachedRoomId(it)
                        }
                        .onFailure { err ->
                            pairingError = err.localizedMessage ?: "Could not connect to private chat"
                        }
                }
            }

            when (val acc = accountState) {
                UiState.Loading -> {
                    LoadingScreen()
                }

                is UiState.Error -> {
                    ErrorRetryScreen(
                        message = acc.message,
                        onRetry = {
                            scope.launch {
                                val phone = pendingPhone
                                    .ifBlank { user.phoneNumber.orEmpty() }
                                    .ifBlank { authEmailToE164(user.email) }
                                val name = pendingDisplayName
                                    .ifBlank { user.displayName.orEmpty() }
                                    .ifBlank { phone.ifBlank { "Mew Friend" } }
                                chatRepo.ensureFixedPairRoom(name, phone)
                            }
                        },
                        onSignOut = {
                            MewListenerService.syncState(appContext, false)
                            scope.launch {
                                prefsRepo.setCachedRoomId("")
                                signOutUser(scope)
                            }
                        }
                    )
                }

                is UiState.Success -> {
                    val roomId = acc.data?.activeRoomId.orEmpty()
                    if (roomId != FIXED_PAIR_ROOM_ID) {
                        if (pairingError != null) {
                            ErrorRetryScreen(
                                message = pairingError.orEmpty(),
                                onRetry = {
                                    pairingError = null
                                    scope.launch {
                                        val phone = pendingPhone
                                            .ifBlank { user.phoneNumber.orEmpty() }
                                            .ifBlank { authEmailToE164(user.email) }
                                        val name = pendingDisplayName
                                            .ifBlank { user.displayName.orEmpty() }
                                            .ifBlank { phone.ifBlank { "Mew Friend" } }
                                        chatRepo.ensureFixedPairRoom(name, phone)
                                            .onFailure { pairingError = it.localizedMessage }
                                    }
                                },
                                onSignOut = {
                                    MewListenerService.syncState(appContext, false)
                                    scope.launch {
                                        prefsRepo.setCachedRoomId("")
                                        signOutUser(scope)
                                    }
                                }
                            )
                        } else {
                            LoadingScreen()
                        }
                    } else {
                        key("${user.uid}_$roomId") {
                            val chatVm: ChatViewModel = viewModel(
                                key = "${user.uid}_$roomId",
                                factory = viewModelFactory {
                                    initializer {
                                        ChatViewModel(
                                            chatRepo = chatRepo,
                                            aiRepo = aiRepo,
                                            prefsRepo = prefsRepo,
                                            appContext = appContext,
                                            currentUserId = user.uid,
                                            roomId = roomId
                                        )
                                    }
                                }
                            )

                            LaunchedEffect(appContext, roomId) {
                                MessageSyncWorker.schedule(appContext)
                            }

                            LaunchedEffect(
                                appContext,
                                roomId,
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

                            LaunchedEffect(isForeground) {
                                chatVm.onForegroundStateChanged(isForeground)
                            }

                            var activePinModal by remember { mutableStateOf<LockMode?>(null) }
                            var highlightMessageId by remember { mutableStateOf<String?>(null) }
                            val navController = rememberNavController()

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
                                                chatVm.showToast("PIN Lock enabled")
                                            }
                                            LockMode.VERIFY_TO_DISABLE -> {
                                                activePinModal = null
                                                chatVm.disableAppLock()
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
                                NavHost(
                                    navController = navController,
                                    startDestination = ROUTE_CHAT
                                ) {
                                    composable(ROUTE_CHAT) {
                                        ChatScreen(
                                            viewModel = chatVm,
                                            highlightMessageId = highlightMessageId,
                                            onHighlightConsumed = { highlightMessageId = null },
                                            onOpenSearch = { navController.navigate(ROUTE_SEARCH) },
                                            onOpenGallery = { navController.navigate(ROUTE_GALLERY) },
                                            onOpenSettings = { navController.navigate(ROUTE_SETTINGS) }
                                        )
                                    }
                                    composable(ROUTE_SEARCH) {
                                        SearchScreen(
                                            viewModel = chatVm,
                                            onBack = { navController.popBackStack() },
                                            onSelectMessage = { msgId ->
                                                highlightMessageId = msgId
                                                navController.popBackStack()
                                            }
                                        )
                                    }
                                    composable(ROUTE_GALLERY) {
                                        GalleryScreen(
                                            viewModel = chatVm,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }
                                    composable(ROUTE_PROFILE) {
                                        ProfileScreen(
                                            viewModel = chatVm,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }
                                    composable(ROUTE_MEMORY) {
                                        MemoryScreen(
                                            viewModel = chatVm,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }
                                    composable(ROUTE_SETTINGS) {
                                        SettingsScreen(
                                            viewModel = chatVm,
                                            onBack = { navController.popBackStack() },
                                            onOpenProfile = { navController.navigate(ROUTE_PROFILE) },
                                            onOpenMemory = { navController.navigate(ROUTE_MEMORY) },
                                            onRequestPinFlow = { mode -> activePinModal = mode },
                                            onSignOut = {
                                                MewListenerService.syncState(appContext, false)
                                                scope.launch {
                                                    chatRepo.updatePresence(roomId, online = false, typing = false)
                                                    prefsRepo.setCachedRoomId("")
                                                    signOutUser(scope)
                                                }
                                            }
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
