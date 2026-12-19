package com.example.gamezone.fps

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UiState
import com.example.ui.chat.MemberAvatar
import com.example.ui.home.ChatListItem
import kotlinx.coroutines.launch

@Composable
fun FpsLobbyScreen(
    roomId: String,
    initialTeamSize: Int,
    currentUid: String,
    chatItemsState: UiState<List<ChatListItem>>,
    onInviteToChat: (roomId: String, memberUids: List<String>, fpsRoomId: String, teamSize: Int) -> Unit,
    onMatchStarted: (roomId: String, teamSize: Int, botDifficultyKey: String, gameModeKey: String, mapKey: String) -> Unit,
    onMinimizeToChat: () -> Unit,
    onExitFully: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { FpsRepository(context.applicationContext) }
    val roomFlow = remember(roomId) { repo.observeRoom(roomId) }
    val room by roomFlow.collectAsStateWithLifecycle(initialValue = null)
    val bgSession by FpsBackgroundSession.session.collectAsStateWithLifecycle()

    var showInviteDialog by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val activeRoom = room
    val isHost = activeRoom?.hostUid == currentUid
    val teamSize = activeRoom?.teamSize ?: initialTeamSize.coerceIn(1, 4)
    val matchSize = FpsMatchSize.fromTeamSize(teamSize)
    val difficulty = activeRoom?.resolvedDifficulty() ?: BotDifficulty.NORMAL
    val gameMode = activeRoom?.resolvedGameMode() ?: FpsGameMode.TDM
    val winningMap = activeRoom?.winningMapId() ?: FpsMapId.SANDSTONE
    val myVoteMap = activeRoom?.mapVotes?.get(currentUid)?.let { FpsMapId.fromKey(it) }
    val voteCounts = activeRoom?.voteCountsByMap().orEmpty()

    // Keep room live in background with 15-min auto-expiry
    LaunchedEffect(roomId, activeRoom?.hostUid) {
        FpsBackgroundSession.startWatching(
            appContext = context.applicationContext,
            roomId = roomId,
            teamSize = teamSize,
            localUid = currentUid,
            hostUid = activeRoom?.hostUid ?: currentUid
        )
    }

    // Auto-launch 3D FPS arena when host starts the match
    LaunchedEffect(activeRoom?.status) {
        if (activeRoom?.status == "PLAYING") {
            val launchMap = activeRoom.resolvedMapId()
            onMatchStarted(roomId, teamSize, difficulty.key, gameMode.key, launchMap.key)
        }
    }

    // Pressing Back minimizes room to background so user can chat freely
    BackHandler { onMinimizeToChat() }

    val bgBrush = Brush.verticalGradient(
        listOf(Color(0xFF0A0F1E), Color(0xFF16243D), Color(0xFF0B1120))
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
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top bar with Minimize (×) button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VectorStrikeZoneIcon(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Strike Zone 3D • ${matchSize.label}",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (isHost) "You are Host • Tap swap to pick sides" else "Waiting for Host to assign teams & start",
                        color = Color(0xFFFDE68A),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onMinimizeToChat,
                    modifier = Modifier.testTag("fps_lobby_minimize_x")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Minimize room to background", tint = Color.White)
                }
            }

            // Room Code + Live 15-min Auto-Close Pill + Copy
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF111C32),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ROOM CODE", color = Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = roomId.uppercase(),
                            color = Color(0xFFFDE047),
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 2.sp
                        )
                    }
                    if (bgSession?.isAutoExpireActive == true) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFFF59E0B).copy(alpha = 0.2f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Timer, contentDescription = null, tint = Color(0xFFFDE047), modifier = Modifier.size(14.dp))
                                Text(
                                    text = bgSession?.formattedTimer() ?: "15:00",
                                    color = Color(0xFFFDE047),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("FPS Room Code", roomId.uppercase()))
                            Toast.makeText(context, "Room code copied!", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("fps_lobby_copy_code")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy room code", tint = Color(0xFF38BDF8))
                    }
                }
            }

            // Game Mode selector (Host picks TDM / FFA / Gun Game; guests see active mode)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF111C32),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("MODE", color = Color(0xFFCBD5E1), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    if (isHost) {
                        FpsGameMode.entries.forEach { m ->
                            val selected = gameMode == m
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) Color(0xFF38BDF8) else Color(0xFF1E293B),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        scope.launch { repo.updateGameMode(roomId, m) }
                                    }
                                    .testTag("fps_lobby_mode_${m.key.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = m.shortLabel,
                                        color = if (selected) Color(0xFF0F172A) else Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF38BDF8).copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = gameMode.label.uppercase(),
                                color = Color(0xFFBAE6FD),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // Bot Difficulty selector (Host picks Easy / Normal / Hard; guests see active tier)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF111C32),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.3f), RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.SmartToy, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(18.dp))
                    Text("BOT AI", color = Color(0xFFCBD5E1), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(modifier = Modifier.width(2.dp))
                    if (isHost) {
                        BotDifficulty.entries.forEach { diff ->
                            val selected = difficulty == diff
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) Color(0xFFF59E0B) else Color(0xFF1E293B),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        scope.launch { repo.updateBotDifficulty(roomId, diff) }
                                    }
                                    .testTag("fps_lobby_diff_${diff.key.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = diff.label,
                                        color = if (selected) Color(0xFF0F172A) else Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFFF59E0B).copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = difficulty.label.uppercase(),
                                color = Color(0xFFFDE047),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // Map Selection & Live Voting strip (all squad members can vote)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF111C32),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFF10B981).copy(alpha = 0.38f), RoundedCornerShape(14.dp))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("VOTE MAP", color = Color(0xFFCBD5E1), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "Leading: ${winningMap.label}",
                            color = Color(0xFF6EE7B7),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FpsMapId.entries.forEach { mapOption ->
                            val isMyVote = myVoteMap == mapOption
                            val votes = voteCounts[mapOption] ?: 0
                            val isLeading = winningMap == mapOption
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = when {
                                    isMyVote -> Color(0xFF10B981).copy(alpha = 0.28f)
                                    isLeading -> Color(0xFF1E3A5F)
                                    else -> Color(0xFF1E293B)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        width = if (isMyVote) 1.5.dp else 1.dp,
                                        color = if (isMyVote) Color(0xFF34D399) else Color.White.copy(alpha = 0.1f),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        scope.launch {
                                            repo.voteMap(roomId, currentUid, mapOption)
                                            if (isHost) repo.selectMap(roomId, mapOption)
                                        }
                                    }
                                    .testTag("fps_lobby_map_${mapOption.key.lowercase()}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = mapOption.shortLabel,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = mapOption.tag,
                                        color = Color(0xFF94A3B8),
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "$votes vote${if (votes == 1) "" else "s"}",
                                        color = if (votes > 0) Color(0xFF6EE7B7) else Color(0xFF64748B),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (activeRoom == null) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFFF59E0B))
                }
            } else {
                // Team Alpha (Blue CT) vs Team Bravo (Amber T) Columns
                val alphaList = activeRoom.alphaMembers()
                val bravoList = activeRoom.bravoMembers()

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TeamColumn(
                        team = FpsTeam.ALPHA,
                        members = alphaList,
                        maxSlots = teamSize,
                        room = activeRoom,
                        isHost = isHost,
                        currentUid = currentUid,
                        onSwapTeam = { uid ->
                            scope.launch {
                                repo.assignPlayerTeam(roomId, uid, FpsTeam.BRAVO)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    TeamColumn(
                        team = FpsTeam.BRAVO,
                        members = bravoList,
                        maxSlots = teamSize,
                        room = activeRoom,
                        isHost = isHost,
                        currentUid = currentUid,
                        onSwapTeam = { uid ->
                            scope.launch {
                                repo.assignPlayerTeam(roomId, uid, FpsTeam.ALPHA)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Bottom action dock
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showInviteDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF38BDF8)),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("fps_lobby_invite_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Invite Chat", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    if (isHost) {
                        Button(
                            enabled = !busy,
                            onClick = {
                                busy = true
                                scope.launch {
                                    repo.startMatch(roomId).onFailure {
                                        Toast.makeText(context, it.localizedMessage ?: "Start failed", Toast.LENGTH_SHORT).show()
                                    }
                                    busy = false
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B), contentColor = Color(0xFF0F172A)),
                            modifier = Modifier
                                .weight(1.3f)
                                .height(50.dp)
                                .testTag("fps_lobby_start_btn")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Start 3D Match", fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        }
                    }
                }

                if (isHost) {
                    TextButton(
                        onClick = {
                            FpsBackgroundSession.closeAndDeleteIfHost()
                            onExitFully()
                        },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .height(48.dp)
                            .testTag("fps_lobby_delete_room")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFF87171), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Close & Delete Room", color = Color(0xFFF87171), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    // Invite Friends in Chat Dialog
    if (showInviteDialog) {
        val chats = (chatItemsState as? UiState.Success)?.data.orEmpty()
        AlertDialog(
            onDismissRequest = { showInviteDialog = false },
            containerColor = Color(0xFF111C32),
            titleContentColor = Color.White,
            title = { Text("Invite to Strike Zone 3D", fontWeight = FontWeight.ExtraBold) },
            text = {
                if (chats.isEmpty()) {
                    Text("No active chats yet. Share room code ${roomId.uppercase()}!", color = Color(0xFFCBD5E1))
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(chats, key = { it.room.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF1E293B),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onInviteToChat(item.room.id, item.room.memberUids, roomId, teamSize)
                                        showInviteDialog = false
                                    }
                                    .testTag("fps_invite_chat_${item.room.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    MemberAvatar(
                                        name = item.partnerName,
                                        avatarBase64 = item.partnerAvatarBase64,
                                        sizeDp = 36
                                    )
                                    Text(
                                        text = item.partnerName,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send invite", tint = Color(0xFFF59E0B), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInviteDialog = false }, modifier = Modifier.height(48.dp)) {
                    Text("Done", color = Color(0xFFFDE047))
                }
            }
        )
    }
}

@Composable
private fun TeamColumn(
    team: FpsTeam,
    members: List<String>,
    maxSlots: Int,
    room: FpsRoomDoc,
    isHost: Boolean,
    currentUid: String,
    onSwapTeam: (uid: String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0F172A).copy(alpha = 0.85f),
        modifier = modifier
            .fillMaxSize()
            .border(1.5.dp, team.color.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(team.color)
                )
                Text(
                    text = team.label,
                    color = team.color,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "${members.size}/$maxSlots Players",
                color = Color(0xFF94A3B8),
                fontSize = 11.sp
            )

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                items(maxSlots) { idx ->
                    val uid = members.getOrNull(idx)
                    if (uid != null) {
                        val name = room.nameMap[uid] ?: "Player"
                        val avatar = room.avatarMap[uid].orEmpty()
                        val isMe = uid == currentUid
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = team.color.copy(alpha = 0.16f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    if (isMe) Color.White.copy(alpha = 0.7f) else team.color.copy(alpha = 0.35f),
                                    RoundedCornerShape(12.dp)
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 8.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MemberAvatar(name = name, avatarBase64 = avatar, sizeDp = 30)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = name + if (isMe) " (You)" else "",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (uid == room.hostUid) {
                                        Text("HOST", color = Color(0xFFFDE047), fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                                if (isHost) {
                                    IconButton(
                                        onClick = { onSwapTeam(uid) },
                                        modifier = Modifier.testTag("fps_swap_team_$uid")
                                    ) {
                                        Icon(
                                            Icons.Default.SwapHoriz,
                                            contentDescription = "Move to ${team.opposite().shortLabel}",
                                            tint = team.opposite().color,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFF1E293B).copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.SmartToy, contentDescription = null, tint = Color(0xFF64748B), modifier = Modifier.size(16.dp))
                                Text(
                                    text = "Open • AI (${room.resolvedDifficulty().label})",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
