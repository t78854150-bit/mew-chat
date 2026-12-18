package com.example.world

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.opengl.GLSurfaceView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UiState
import com.example.ui.chat.MemberAvatar
import com.example.ui.home.ChatListItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MewWorldScreen(
    viewModel: WorldViewModel,
    chatItemsState: UiState<List<ChatListItem>>,
    onOpenAvatarStudio: () -> Unit,
    onExitWorld: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val worldId by viewModel.worldId.collectAsStateWithLifecycle()
    val playerCount by viewModel.playerCount.collectAsStateWithLifecycle()
    val seatedSummary by viewModel.seatedTableSummary.collectAsStateWithLifecycle()
    val isSeatedOnBenchOnly by viewModel.isSeatedOnBenchOnly.collectAsStateWithLifecycle()
    val isSeatedAny by viewModel.isSeatedAny.collectAsStateWithLifecycle()
    val timeMode by viewModel.timeMode.collectAsStateWithLifecycle()
    val starScore by viewModel.starScore.collectAsStateWithLifecycle()
    val voiceEnabled by viewModel.voiceEnabled.collectAsStateWithLifecycle()
    val syncNote by viewModel.syncStatusNote.collectAsStateWithLifecycle()
    val nearbyPrompt by viewModel.nearbyPrompt.collectAsStateWithLifecycle()
    val vsBotEnabled by viewModel.vsBotEnabled.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    var chatInput by remember { mutableStateOf("") }
    var showInviteSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val renderer = remember {
        WorldGlRenderer(
            previewOnly = false,
            onTagsProjected = { tags -> viewModel.updateProjectedTags(tags) }
        )
    }

    val glSurfaceView = remember(context) {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(2)
            setEGLConfigChooser(WorldEglConfigChooser())
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    DisposableEffect(viewModel, renderer) {
        viewModel.attachRenderer { renderer.updateSnapshot(it) }
        onDispose { viewModel.detachRenderer() }
    }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    DisposableEffect(lifecycleOwner, glSurfaceView, context) {
        val activity = context.findActivity()
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    glSurfaceView.onResume()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    glSurfaceView.onPause()
                    activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glSurfaceView.onPause()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setVoiceEnabled(true)
        } else {
            viewModel.showToast("Microphone permission is needed for live voice chat in Mew World")
        }
    }

    BackHandler {
        when {
            showInviteSheet -> showInviteSheet = false
            isSeatedAny -> viewModel.standUp()
            else -> onExitWorld()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0F1E))
    ) {
        val isLandscape = maxWidth > maxHeight

        // 3D Park Canvas + Touch Orbit Camera
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        viewModel.onOrbitDrag(dragAmount.x, dragAmount.y)
                    }
                }
        ) {
            AndroidView(
                factory = { glSurfaceView },
                modifier = Modifier.fillMaxSize()
            )
            WorldFloatingTagsOverlay(tagsFlow = viewModel.projectedTags)
        }

        // Top HUD Controls
        val modeTitle = when (timeMode) {
            WorldTimeMode.DAY -> "Day Park"
            WorldTimeMode.SUNSET -> "Sunset Park"
            WorldTimeMode.NIGHT -> "Night Park"
        }
        WorldTopControlBar(
            worldTitle = if (worldId == "plaza_main") "Mew World • $modeTitle" else "Mew World ($modeTitle)",
            playerCount = playerCount,
            starScore = starScore,
            timeMode = timeMode,
            voiceEnabled = voiceEnabled,
            syncNote = syncNote,
            isLandscape = isLandscape,
            onBack = onExitWorld,
            onCycleTimeMode = { viewModel.cycleTimeMode() },
            onSelectTimeMode = { viewModel.setTimeMode(it) },
            onToggleVoice = {
                if (voiceEnabled) {
                    viewModel.setVoiceEnabled(false)
                } else {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) viewModel.setVoiceEnabled(true)
                    else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onOpenAvatarStudio = onOpenAvatarStudio,
            onOpenInviteSheet = { showInviteSheet = true },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .displayCutoutPadding()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )

        // Bottom HUD: Either Seated Tabletop Game (Ludo / Tic-Tac-Toe) OR Walking Controls
        val seated = seatedSummary
        if (seated != null) {
            val ludoStates by viewModel.ludoStates.collectAsStateWithLifecycle()
            val tttStates by viewModel.tttStates.collectAsStateWithLifecycle()
            val table = seated.table

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .displayCutoutPadding()
                    .navigationBarsPadding()
                    .padding(
                        top = if (isLandscape) 60.dp else 110.dp,
                        start = 8.dp,
                        end = 8.dp
                    ),
                contentAlignment = Alignment.BottomCenter
            ) {
                SeatedTableGameSheet(
                    table = table,
                    mySeatIndex = seated.mySeatIndex,
                    seat0Name = seated.seat0Name,
                    seat1Name = seated.seat1Name,
                    hasRemoteOpponent = seated.hasRemoteOpponent,
                    vsBotEnabled = vsBotEnabled,
                    isLandscape = isLandscape,
                    ludoState = ludoStates[table.id] ?: LudoGameState(tableId = table.id),
                    tttState = tttStates[table.id] ?: TicTacToeState(tableId = table.id),
                    onRollLudoDice = { viewModel.rollLudoDice(table.id) },
                    onMoveLudoToken = { idx -> viewModel.moveLudoToken(table.id, idx) },
                    onResetLudo = { viewModel.resetLudoMatch(table.id) },
                    onPlayTttCell = { idx -> viewModel.playTicTacToeCell(table.id, idx) },
                    onNextTttRound = { viewModel.nextTicTacToeRound(table.id) },
                    onToggleVsBot = { viewModel.toggleVsBot() },
                    onStandUp = { viewModel.standUp() }
                )
            }
        } else {
            WorldBottomInteractionBar(
                chatInput = chatInput,
                onChatInputChange = { chatInput = it },
                onSendChat = {
                    if (chatInput.isNotBlank()) {
                        viewModel.sendWorldChat(chatInput)
                        chatInput = ""
                    }
                },
                onEmote = { viewModel.triggerEmote(it) },
                onJump = { viewModel.triggerJump() },
                nearbyPrompt = nearbyPrompt,
                isSeatedOnBenchOnly = isSeatedOnBenchOnly,
                isLandscape = isLandscape,
                onSitAtPrompt = { viewModel.sitAtTarget(it) },
                onStandUpBench = { viewModel.standUp() },
                onJoystickMove = { dx, dy -> viewModel.onJoystickMove(dx, dy) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .displayCutoutPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (isLandscape) 64.dp else 116.dp)
        )
    }

    if (showInviteSheet) {
        ModalBottomSheet(
            onDismissRequest = { showInviteSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            val chatList = (chatItemsState as? UiState.Success)?.data.orEmpty()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Invite Friend or Group to Mew World",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Sends an encrypted Mew World invite card to their chat inbox so they can join your 3D world!",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (chatList.isEmpty()) {
                    Text(
                        text = "No active chats yet. Add a friend from Home first!",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 18.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 200.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(chatList, key = { it.room.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
                                        RoundedCornerShape(16.dp)
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (item.isGroup && item.partnerAvatarBase64.isBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Default.Groups,
                                                contentDescription = item.partnerName,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    } else {
                                        MemberAvatar(
                                            name = item.partnerName,
                                            avatarBase64 = item.partnerAvatarBase64,
                                            sizeDp = 40,
                                            onlineDot = item.partnerOnline
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.partnerName,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = item.partnerPhone,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            viewModel.sendInviteToChatRoom(
                                                room = item.room,
                                                members = item.members,
                                                partnerTitle = item.partnerName
                                            )
                                            showInviteSheet = false
                                        },
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("world_invite_chat_${item.room.id}")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Invite", fontSize = 12.sp, fontWeight = FontWeight.Bold)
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
