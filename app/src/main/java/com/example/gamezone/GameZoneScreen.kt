package com.example.gamezone

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Grid3x3
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gamezone.fps.BotDifficulty
import com.example.gamezone.fps.FpsBackgroundSession
import com.example.gamezone.fps.FpsGameMode
import com.example.gamezone.fps.FpsMapId
import com.example.gamezone.fps.FpsMatchSize
import com.example.gamezone.fps.FpsRepository
import com.example.gamezone.fps.FpsTeam
import com.example.gamezone.fps.VectorStrikeZoneIcon
import kotlinx.coroutines.launch

@Composable
fun GameZoneScreen(
    currentUid: String,
    currentName: String,
    currentAvatarBase64: String,
    soundEnabled: Boolean,
    onToggleSound: () -> Unit,
    onStartLocalLudo: () -> Unit,
    onOpenOnlineLudo: (gameId: String, playerCount: Int) -> Unit,
    onStartLocalFps: (teamSize: Int, team: FpsTeam, difficulty: BotDifficulty, gameMode: FpsGameMode, mapId: FpsMapId) -> Unit,
    onOpenFpsLobby: (roomId: String, teamSize: Int) -> Unit,
    onOpenFpsLeaderboard: () -> Unit,
    onOpenFpsLoadout: () -> Unit,
    onOpenFpsMissions: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { LudoRepository(context.applicationContext) }
    val previewSound = remember { LudoSoundEngine() }

    DisposableEffect(Unit) {
        onDispose { previewSound.release() }
    }

    var showFriendDialog by remember { mutableStateOf(false) }
    var showJoinDialog by remember { mutableStateOf(false) }
    var selectedPlayerCount by remember { mutableIntStateOf(2) }
    var joinCodeInput by remember { mutableStateOf("") }
    var isBusy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val fpsRepo = remember(context) { FpsRepository(context.applicationContext) }
    var showFpsLocalDialog by remember { mutableStateOf(false) }
    var showFpsCreateDialog by remember { mutableStateOf(false) }
    var showFpsJoinDialog by remember { mutableStateOf(false) }
    var selectedFpsSize by remember { mutableStateOf(FpsMatchSize.V2) }
    var selectedFpsTeam by remember { mutableStateOf(FpsTeam.ALPHA) }
    var selectedBotDifficulty by remember { mutableStateOf(BotDifficulty.NORMAL) }
    var selectedFpsMode by remember { mutableStateOf(FpsGameMode.TDM) }
    var selectedFpsMap by remember { mutableStateOf(FpsMapId.SANDSTONE) }
    var fpsJoinCode by remember { mutableStateOf("") }
    var fpsBusy by remember { mutableStateOf(false) }
    var fpsError by remember { mutableStateOf<String?>(null) }

    val bgBrush = Brush.verticalGradient(
        listOf(Color(0xFF0A041A), Color(0xFF1A0D42), Color(0xFF0D1429))
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            // Header with dedicated Game Zone controller SVG icon
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("game_zone_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                VectorGameZoneIcon(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Game Zone",
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Play games with AI & Mew Chat Friends",
                        color = Color(0xFFC4B5FD),
                        fontSize = 11.sp
                    )
                }
                IconButton(
                    onClick = {
                        previewSound.soundEnabled = !soundEnabled
                        if (!soundEnabled) previewSound.unlock()
                        onToggleSound()
                    },
                    modifier = Modifier.testTag("game_zone_sound_toggle")
                ) {
                    Icon(
                        imageVector = if (soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = if (soundEnabled) "Mute game sound" else "Unmute game sound",
                        tint = if (soundEnabled) Color(0xFFFDE047) else Color(0xFF94A3B8)
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Hero Ludo Royal Card
                item {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(18.dp, RoundedCornerShape(26.dp), ambientColor = Color(0xFF7C3AED), spotColor = Color(0xFF7C3AED))
                            .clip(RoundedCornerShape(26.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF2D0E66), Color(0xFF4F1D9B), Color(0xFF1B194C))
                                )
                            )
                            .border(
                                1.5.dp,
                                Brush.linearGradient(listOf(Color(0xFFFDE047), Color(0xFF38BDF8))),
                                RoundedCornerShape(26.dp)
                            )
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                VectorMiniLudoBoardBadge(
                                    modifier = Modifier
                                        .size(76.dp)
                                        .shadow(10.dp, RoundedCornerShape(16.dp))
                                        .clip(RoundedCornerShape(16.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xFFF59E0B).copy(alpha = 0.24f)
                                    ) {
                                        Text(
                                            text = "LIVE MULTIPLAYER",
                                            color = Color(0xFFFDE047),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Ludo Royal",
                                        color = Color.White,
                                        fontSize = 25.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = "Bright 15×15 board • 1v1 MewChat AI • 2/3/4P friend rooms",
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp
                                    )
                                }
                            }

                            // Primary Action: 1v1 vs MewChat AI
                            Button(
                                onClick = {
                                    previewSound.soundEnabled = soundEnabled
                                    previewSound.unlock()
                                    onStartLocalLudo()
                                },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                contentPadding = PaddingValues(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFFF59E0B), Color(0xFFEF4444))
                                        )
                                    )
                                    .testTag("game_zone_ludo_1v1_ai")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.SmartToy, contentDescription = null, tint = Color.White)
                                    Text(
                                        text = "1 vs 1 • Play MewChat AI",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }

                            // Secondary Action: Play with Friends (2 / 3 / 4 Players)
                            Button(
                                onClick = {
                                    previewSound.soundEnabled = soundEnabled
                                    previewSound.unlock()
                                    errorMsg = null
                                    showFriendDialog = true
                                },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                contentPadding = PaddingValues(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFF10B981), Color(0xFF0EA5E9))
                                        )
                                    )
                                    .testTag("game_zone_ludo_friends")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.GroupAdd, contentDescription = null, tint = Color.White)
                                    Text(
                                        text = "Play with Friends (2 / 3 / 4P)",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    errorMsg = null
                                    showJoinDialog = true
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFDE047)),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFDE047).copy(alpha = 0.50f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("game_zone_join_by_code")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Join Friend's Room Code", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Hero Strike Zone 3D FPS Card (16:9 Landscape Standoff 2 / CS Style)
                item {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(18.dp, RoundedCornerShape(26.dp), ambientColor = Color(0xFFD97706), spotColor = Color(0xFFD97706))
                            .clip(RoundedCornerShape(26.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF0F172A), Color(0xFF1E3A5F), Color(0xFF451A03))
                                )
                            )
                            .border(
                                1.5.dp,
                                Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFF38BDF8))),
                                RoundedCornerShape(26.dp)
                            )
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                VectorStrikeZoneIcon(
                                    modifier = Modifier
                                        .size(76.dp)
                                        .shadow(10.dp, RoundedCornerShape(16.dp))
                                        .clip(RoundedCornerShape(16.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xFF38BDF8).copy(alpha = 0.22f)
                                    ) {
                                        Text(
                                            text = "3D FPS • 16:9 LANDSCAPE",
                                            color = Color(0xFFBAE6FD),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Strike Zone 3D",
                                        color = Color.White,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = "3 Maps (Sandstone • Warehouse CQB • Ridge Outpost) • TDM, FFA, Gun Game & CTF • Level Attachments",
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    fpsError = null
                                    showFpsLocalDialog = true
                                },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                contentPadding = PaddingValues(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFFF59E0B), Color(0xFFEA580C))
                                        )
                                    )
                                    .testTag("game_zone_fps_quick_play")
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.SmartToy, contentDescription = null, tint = Color.White)
                                    Text("Quick Play vs Bots (1v1–4v4)", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }

                            Button(
                                onClick = {
                                    fpsError = null
                                    showFpsCreateDialog = true
                                },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                contentPadding = PaddingValues(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFF0284C7), Color(0xFF2563EB))
                                        )
                                    )
                                    .testTag("game_zone_fps_create_room")
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.GroupAdd, contentDescription = null, tint = Color.White)
                                    Text("Create Squad Room (1v1 / 2v2 / 3v3 / 4v4)", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    fpsError = null
                                    showFpsJoinDialog = true
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF38BDF8)),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("game_zone_fps_join_code")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Join Squad Room Code", fontWeight = FontWeight.Bold)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onOpenFpsLoadout,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFBAE6FD)),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("game_zone_fps_loadout")
                                ) {
                                    Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Loadout", fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onOpenFpsMissions,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF6EE7B7)),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF34D399).copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("game_zone_fps_missions")
                                ) {
                                    Icon(Icons.Default.TaskAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Missions", fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }

                            OutlinedButton(
                                onClick = onOpenFpsLeaderboard,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFDE047)),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFDE047).copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("game_zone_fps_leaderboard")
                            ) {
                                Icon(Icons.Default.EmojiEvents, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("XP, Stats & Global Leaderboard", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Upcoming Games Section
                item {
                    Text(
                        text = "More Games Coming Soon",
                        color = Color(0xFFE2E8F0),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        UpcomingGameCard(
                            title = "Tic-Tac-Toe",
                            subtitle = "Quick 1v1 duel",
                            icon = Icons.Default.Grid3x3,
                            accent = Color(0xFF38BDF8),
                            modifier = Modifier.weight(1f)
                        )
                        UpcomingGameCard(
                            title = "Carrom Blitz",
                            subtitle = "Classic striker",
                            icon = Icons.Default.SportsEsports,
                            accent = Color(0xFFF472B6),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    // Play with Friends Dialog: Choose 2P / 3P / 4P & Create Room
    if (showFriendDialog) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) showFriendDialog = false },
            containerColor = Color(0xFF1A103C),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = { Text("Create Ludo Room", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Select how many players can join this match:")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(2 to "1v1 (2P)", 3 to "3 Players", 4 to "4 Players").forEach { (count, label) ->
                            val selected = selectedPlayerCount == count
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) Color(0xFFF59E0B) else Color(0xFF2D1B69),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { selectedPlayerCount = count }
                                    .testTag("ludo_player_count_$count")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        color = if (selected) Color(0xFF0F172A) else Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = "Tip: Tap × inside the room to keep it running in the background while you chat! Unanswered rooms auto-close after 15 minutes.",
                        color = Color(0xFFC4B5FD),
                        fontSize = 12.sp
                    )
                    if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg.orEmpty(), color = Color(0xFFFCA5A5), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isBusy,
                    onClick = {
                        isBusy = true
                        errorMsg = null
                        scope.launch {
                            repo.createRoom(
                                hostUid = currentUid,
                                hostName = currentName,
                                hostAvatarBase64 = currentAvatarBase64,
                                playerCount = selectedPlayerCount
                            ).onSuccess { created ->
                                LudoBackgroundSession.startWatching(
                                    appContext = context.applicationContext,
                                    gameId = created.gameId,
                                    playerCount = created.playerCount,
                                    localUid = currentUid,
                                    hostUid = currentUid
                                )
                                isBusy = false
                                showFriendDialog = false
                                onOpenOnlineLudo(created.gameId, created.playerCount)
                            }.onFailure { err ->
                                isBusy = false
                                errorMsg = err.localizedMessage ?: "Couldn't create room"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("ludo_create_room_confirm")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Text("Create Room", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isBusy,
                    onClick = { showFriendDialog = false },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Cancel", color = Color(0xFFC4B5FD))
                }
            }
        )
    }

    // Join Room by Code Dialog
    if (showJoinDialog) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) showJoinDialog = false },
            containerColor = Color(0xFF1A103C),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = { Text("Join Ludo Room", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = joinCodeInput,
                        onValueChange = { joinCodeInput = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(10) },
                        label = { Text("Room Code", color = Color(0xFFC4B5FD)) },
                        placeholder = { Text("e.g. AB12CD", color = Color(0xFF64748B)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFFFDE047),
                            unfocusedBorderColor = Color(0xFF4C1D95)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ludo_join_code_input")
                    )
                    if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg.orEmpty(), color = Color(0xFFFCA5A5), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = joinCodeInput.length >= 4 && !isBusy,
                    onClick = {
                        isBusy = true
                        errorMsg = null
                        val code = joinCodeInput.trim()
                        scope.launch {
                            repo.joinRoom(code, currentUid, currentName, currentAvatarBase64)
                                .onSuccess {
                                    isBusy = false
                                    showJoinDialog = false
                                    onOpenOnlineLudo(code, 4)
                                }
                                .onFailure { err ->
                                    isBusy = false
                                    errorMsg = err.localizedMessage ?: "Room not found"
                                }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("ludo_join_room_confirm")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Text("Join Match", color = Color(0xFF0F172A), fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isBusy,
                    onClick = { showJoinDialog = false },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Cancel", color = Color(0xFFC4B5FD))
                }
            }
        )
    }

    // Strike Zone 3D: Quick Play vs Bots Dialog (1v1..4v4 + Side Selection)
    if (showFpsLocalDialog) {
        AlertDialog(
            onDismissRequest = { showFpsLocalDialog = false },
            containerColor = Color(0xFF111C32),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = { Text("Strike Zone 3D • Quick Match", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Game Mode:")
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FpsGameMode.entries.forEach { m ->
                            val sel = selectedFpsMode == m
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) Color(0xFF38BDF8) else Color(0xFF1E293B),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedFpsMode = m }
                                    .testTag("fps_local_mode_${m.key.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = m.shortLabel,
                                        color = if (sel) Color(0xFF0F172A) else Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    Text("Map:")
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FpsMapId.entries.forEach { mapOption ->
                            val sel = selectedFpsMap == mapOption
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) Color(0xFFA78BFA) else Color(0xFF1E293B),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedFpsMap = mapOption }
                                    .testTag("fps_local_map_${mapOption.key.lowercase()}")
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = mapOption.shortLabel,
                                        color = if (sel) Color(0xFF0F172A) else Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = mapOption.tag,
                                        color = if (sel) Color(0xFF1E1B4B) else Color(0xFF94A3B8),
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    Text("Match Size:")
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FpsMatchSize.entries.forEach { sz ->
                            val sel = selectedFpsSize == sz
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) Color(0xFFF59E0B) else Color(0xFF1E293B),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedFpsSize = sz }
                                    .testTag("fps_local_size_${sz.teamSize}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(sz.label, color = if (sel) Color(0xFF0F172A) else Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    if (!selectedFpsMode.isFreeForAll) {
                        Text("Choose Your Team:")
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FpsTeam.entries.forEach { t ->
                                val sel = selectedFpsTeam == t
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (sel) t.color else Color(0xFF1E293B),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { selectedFpsTeam = t }
                                        .testTag("fps_local_team_${t.shortLabel.lowercase()}")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(t.label, color = if (sel) Color(0xFF0F172A) else Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                    Text("Bot Difficulty:")
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BotDifficulty.entries.forEach { diff ->
                            val sel = selectedBotDifficulty == diff
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) Color(0xFF10B981) else Color(0xFF1E293B),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedBotDifficulty = diff }
                                    .testTag("fps_local_diff_${diff.key.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(diff.label, color = if (sel) Color(0xFF0F172A) else Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFpsLocalDialog = false
                        onStartLocalFps(selectedFpsSize.teamSize, selectedFpsTeam, selectedBotDifficulty, selectedFpsMode, selectedFpsMap)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B), contentColor = Color(0xFF0F172A)),
                    modifier = Modifier.height(48.dp).testTag("fps_local_start_confirm")
                ) {
                    Text("Deploy 3D", fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFpsLocalDialog = false }, modifier = Modifier.height(48.dp)) {
                    Text("Cancel", color = Color(0xFF94A3B8))
                }
            }
        )
    }

    // Strike Zone 3D: Create Online Squad Room Dialog (1v1 / 2v2 / 3v3 / 4v4)
    if (showFpsCreateDialog) {
        AlertDialog(
            onDismissRequest = { if (!fpsBusy) showFpsCreateDialog = false },
            containerColor = Color(0xFF111C32),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = { Text("Create 3D Squad Room", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Game Mode:")
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FpsGameMode.entries.forEach { m ->
                            val sel = selectedFpsMode == m
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) Color(0xFFF59E0B) else Color(0xFF1E293B),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedFpsMode = m }
                                    .testTag("fps_create_mode_${m.key.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = m.shortLabel,
                                        color = if (sel) Color(0xFF0F172A) else Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    Text("Starting Map (squad can vote in lobby):")
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FpsMapId.entries.forEach { mapOption ->
                            val sel = selectedFpsMap == mapOption
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) Color(0xFFA78BFA) else Color(0xFF1E293B),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedFpsMap = mapOption }
                                    .testTag("fps_create_map_${mapOption.key.lowercase()}")
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = mapOption.shortLabel,
                                        color = if (sel) Color(0xFF0F172A) else Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = mapOption.tag,
                                        color = if (sel) Color(0xFF1E1B4B) else Color(0xFF94A3B8),
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    Text("Select format (you can assign sides in TDM/CTF inside the lobby):")
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FpsMatchSize.entries.forEach { sz ->
                            val sel = selectedFpsSize == sz
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) Color(0xFF38BDF8) else Color(0xFF1E293B),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedFpsSize = sz }
                                    .testTag("fps_create_size_${sz.teamSize}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(sz.label, color = if (sel) Color(0xFF0F172A) else Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    Text("Bot AI Fill Difficulty:")
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BotDifficulty.entries.forEach { diff ->
                            val sel = selectedBotDifficulty == diff
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) Color(0xFF10B981) else Color(0xFF1E293B),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedBotDifficulty = diff }
                                    .testTag("fps_create_diff_${diff.key.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(diff.label, color = if (sel) Color(0xFF0F172A) else Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    Text(
                        text = "Tip: Tap × inside the lobby to keep the room running in the background while chatting. Auto-closes in 15 min if nobody joins.",
                        color = Color(0xFFFDE68A),
                        fontSize = 11.sp
                    )
                    if (!fpsError.isNullOrBlank()) {
                        Text(fpsError.orEmpty(), color = Color(0xFFFCA5A5), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !fpsBusy,
                    onClick = {
                        fpsBusy = true
                        fpsError = null
                        scope.launch {
                            fpsRepo.createRoom(currentUid, currentName, currentAvatarBase64, selectedFpsSize, selectedBotDifficulty, selectedFpsMode, selectedFpsMap)
                                .onSuccess { created ->
                                    FpsBackgroundSession.startWatching(
                                        appContext = context.applicationContext,
                                        roomId = created.roomId,
                                        teamSize = created.teamSize,
                                        localUid = currentUid,
                                        hostUid = currentUid
                                    )
                                    fpsBusy = false
                                    showFpsCreateDialog = false
                                    onOpenFpsLobby(created.roomId, created.teamSize)
                                }
                                .onFailure { err ->
                                    fpsBusy = false
                                    fpsError = err.localizedMessage ?: "Couldn't create room"
                                }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8), contentColor = Color(0xFF0F172A)),
                    modifier = Modifier.height(48.dp).testTag("fps_create_room_confirm")
                ) {
                    if (fpsBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color(0xFF0F172A), strokeWidth = 2.dp)
                    } else {
                        Text("Create Lobby", fontWeight = FontWeight.ExtraBold)
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !fpsBusy, onClick = { showFpsCreateDialog = false }, modifier = Modifier.height(48.dp)) {
                    Text("Cancel", color = Color(0xFF94A3B8))
                }
            }
        )
    }

    // Strike Zone 3D: Join Room by Code Dialog
    if (showFpsJoinDialog) {
        AlertDialog(
            onDismissRequest = { if (!fpsBusy) showFpsJoinDialog = false },
            containerColor = Color(0xFF111C32),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = { Text("Join Strike Zone Room", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = fpsJoinCode,
                        onValueChange = { fpsJoinCode = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(10) },
                        label = { Text("Squad Room Code", color = Color(0xFF38BDF8)) },
                        placeholder = { Text("e.g. ZX94KP", color = Color(0xFF64748B)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF38BDF8),
                            unfocusedBorderColor = Color(0xFF334155)
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("fps_join_code_input")
                    )
                    if (!fpsError.isNullOrBlank()) {
                        Text(fpsError.orEmpty(), color = Color(0xFFFCA5A5), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = fpsJoinCode.length >= 4 && !fpsBusy,
                    onClick = {
                        fpsBusy = true
                        fpsError = null
                        val code = fpsJoinCode.trim()
                        scope.launch {
                            fpsRepo.joinRoom(code, currentUid, currentName, currentAvatarBase64)
                                .onSuccess { joined ->
                                    fpsBusy = false
                                    showFpsJoinDialog = false
                                    onOpenFpsLobby(joined.roomId, joined.teamSize)
                                }
                                .onFailure { err ->
                                    fpsBusy = false
                                    fpsError = err.localizedMessage ?: "Room not found"
                                }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B), contentColor = Color(0xFF0F172A)),
                    modifier = Modifier.height(48.dp).testTag("fps_join_room_confirm")
                ) {
                    if (fpsBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color(0xFF0F172A), strokeWidth = 2.dp)
                    } else {
                        Text("Join Lobby", fontWeight = FontWeight.ExtraBold)
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !fpsBusy, onClick = { showFpsJoinDialog = false }, modifier = Modifier.height(48.dp)) {
                    Text("Cancel", color = Color(0xFF94A3B8))
                }
            }
        )
    }
}

@Composable
private fun UpcomingGameCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF1A103C).copy(alpha = 0.85f),
        modifier = modifier.border(1.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(20.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                }
                Icon(Icons.Default.Lock, contentDescription = "Coming soon", tint = Color(0xFF64748B), modifier = Modifier.size(16.dp))
            }
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$subtitle • Soon", color = Color(0xFF94A3B8), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
