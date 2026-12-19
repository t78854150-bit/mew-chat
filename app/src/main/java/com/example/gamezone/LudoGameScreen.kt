package com.example.gamezone

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UiState
import com.example.ui.chat.MemberAvatar
import com.example.ui.home.ChatListItem

/**
 * Upgraded, ultra-clear portrait Ludo Royal game screen:
 * - Atmospheric dark deep-purple/navy backdrop with dynamic glowing orbs matching active turn
 * - `×` minimize button keeps online rooms alive in background so users can chat freely
 * - Auto-expires unanswered rooms after 15 minutes with live MM:SS countdown in Waiting Lobby
 * - Bright 15x15 Ludo board, quick-pick #1-#4 pawn chips, glowing turn avatars, big 3D Dice spotlight
 */
@Composable
fun LudoGameScreen(
    viewModel: LudoViewModel,
    chatItemsState: UiState<List<ChatListItem>>,
    onInviteToChat: (roomId: String, memberUids: List<String>, gameId: String, playerCount: Int) -> Unit,
    onMinimizeToChat: () -> Unit,
    onExitFully: () -> Unit
) {
    // Hardware back minimizes online rooms so users can chat freely
    BackHandler {
        if (viewModel.mode == LudoMode.ONLINE_FRIENDS) {
            viewModel.minimizeToBackground()
            onMinimizeToChat()
        } else {
            onExitFully()
        }
    }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    DisposableEffect(Unit) {
        val activity = context as? Activity
        val prev = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose {
            if (prev != null) activity.requestedOrientation = prev
        }
    }

    val state by viewModel.gameState.collectAsStateWithLifecycle()
    val roomStatus by viewModel.roomStatus.collectAsStateWithLifecycle()
    val hostUid by viewModel.hostUid.collectAsStateWithLifecycle()
    val localSeat by viewModel.localSeat.collectAsStateWithLifecycle()
    val soundEnabled by viewModel.soundEnabled.collectAsStateWithLifecycle()
    val isDiceRolling by viewModel.isDiceRolling.collectAsStateWithLifecycle()
    val displayDiceFace by viewModel.displayDiceFace.collectAsStateWithLifecycle()
    val slidingAnim by viewModel.slidingAnim.collectAsStateWithLifecycle()
    val captureBurst by viewModel.captureBurst.collectAsStateWithLifecycle()
    val homeBurst by viewModel.homeBurst.collectAsStateWithLifecycle()
    val activeReaction by viewModel.activeReaction.collectAsStateWithLifecycle()
    val errorText by viewModel.errorText.collectAsStateWithLifecycle()
    val bgSession by LudoBackgroundSession.session.collectAsStateWithLifecycle()

    val isMyTurn = viewModel.isLocalPlayersTurn()
    val legalTokens = viewModel.currentLegalTokens()

    var showReactionPicker by remember { mutableStateOf(false) }
    var showInviteSheet by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }

    val pulseTransition = rememberInfiniteTransition(label = "hud_glow")
    val glowPulse by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(680, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow_val"
    )
    val diceShakeAngle by pulseTransition.animateFloat(
        initialValue = -15f,
        targetValue = 15f,
        animationSpec = infiniteRepeatable(tween(72, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dice_shake"
    )

    val activeSeatColor = Color(LudoSeatColor.bySeat(state.currentSeat).primaryHex)
    val activeSeatLight = Color(LudoSeatColor.bySeat(state.currentSeat).lightHex)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0A041A), Color(0xFF1A0E44), Color(0xFF0D1429))
                )
            )
    ) {
        // Dynamic atmospheric background bokeh orbs reflecting the active turn color
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(activeSeatColor.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.14f),
                    radius = size.width * 0.72f
                ),
                center = Offset(size.width * 0.5f, size.height * 0.14f),
                radius = size.width * 0.72f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF7C3AED).copy(alpha = 0.20f), Color.Transparent),
                    center = Offset(size.width * 0.2f, size.height * 0.88f),
                    radius = size.width * 0.65f
                ),
                center = Offset(size.width * 0.2f, size.height * 0.88f),
                radius = size.width * 0.65f
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. Sleek Top Bar (`×` Minimize keeps online room alive while chatting!)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF160B35).copy(alpha = 0.78f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (viewModel.mode == LudoMode.ONLINE_FRIENDS) {
                                viewModel.minimizeToBackground()
                                onMinimizeToChat()
                            } else {
                                onExitFully()
                            }
                        },
                        modifier = Modifier.testTag("ludo_minimize_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (viewModel.mode == LudoMode.ONLINE_FRIENDS) {
                                    "Minimize room to background and chat"
                                } else {
                                    "Exit game"
                                },
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (viewModel.mode == LudoMode.ONLINE_FRIENDS) {
                                    "Room ${viewModel.onlineGameId}"
                                } else {
                                    "Ludo Royal • 1v1 AI"
                                },
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (viewModel.mode == LudoMode.ONLINE_FRIENDS && bgSession?.isAutoExpireActive == true) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xFFF59E0B).copy(alpha = 0.25f)
                                ) {
                                    Text(
                                        text = bgSession?.formattedTimer().orEmpty(),
                                        color = Color(0xFFFDE047),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = state.statusText,
                            color = Color(0xFFFDE68A),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (viewModel.mode == LudoMode.ONLINE_FRIENDS) {
                        IconButton(
                            onClick = { showInviteSheet = true },
                            modifier = Modifier.testTag("ludo_invite_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Invite friends in chat", tint = Color(0xFF34D399))
                        }
                    }
                    IconButton(
                        onClick = viewModel::toggleSound,
                        modifier = Modifier.testTag("ludo_sound_toggle")
                    ) {
                        Icon(
                            imageVector = if (soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = if (soundEnabled) "Sound on" else "Sound off",
                            tint = if (soundEnabled) Color(0xFFFDE047) else Color(0xFF94A3B8)
                        )
                    }
                }
            }

            // 2. Top Player Row (2P: both players side-by-side at top! 3P/4P: Green & Yellow)
            val isTwoPlayer = state.activeSeats.size == 2
            val topSeats = if (isTwoPlayer) state.activeSeats else listOf(1, 2)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                topSeats.forEach { seat ->
                    val player = state.players[seat]
                    val isCurrent = state.currentSeat == seat && !state.isGameOver() && roomStatus == "PLAYING"
                    val reaction = activeReaction?.takeIf { it.seat == seat }
                    PlayerHudCard(
                        seat = seat,
                        player = player,
                        homeCount = state.homeCount(seat),
                        isCurrentTurn = isCurrent,
                        glowPulse = glowPulse,
                        reaction = reaction,
                        isYou = (viewModel.mode == LudoMode.ONLINE_FRIENDS && seat == localSeat) ||
                            (viewModel.mode != LudoMode.ONLINE_FRIENDS && seat == 0),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 3. Center Bright 15x15 Ludo Board
            LudoBoardCanvas(
                state = state,
                legalTokens = legalTokens,
                interactiveSeat = if (isMyTurn) state.currentSeat else null,
                slidingAnim = slidingAnim,
                captureBurst = captureBurst,
                homeBurst = homeBurst,
                onTokenTapped = viewModel::onUserTapToken,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 2.dp)
            )

            // 4. Bottom Player Row (only in 3P/4P friend matches)
            if (!isTwoPlayer) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf(0, 3).forEach { seat ->
                        if (seat in state.activeSeats) {
                            val player = state.players[seat]
                            val isCurrent = state.currentSeat == seat && !state.isGameOver() && roomStatus == "PLAYING"
                            val reaction = activeReaction?.takeIf { it.seat == seat }
                            PlayerHudCard(
                                seat = seat,
                                player = player,
                                homeCount = state.homeCount(seat),
                                isCurrentTurn = isCurrent,
                                glowPulse = glowPulse,
                                reaction = reaction,
                                isYou = (viewModel.mode == LudoMode.ONLINE_FRIENDS && seat == localSeat) ||
                                    (viewModel.mode != LudoMode.ONLINE_FRIENDS && seat == 0),
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // 5. Quick Pawn Picker Chips (shown when it's your turn with 2+ legal moves!)
            AnimatedVisibility(visible = isMyTurn && state.hasRolled && legalTokens.size >= 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF160B35).copy(alpha = 0.88f),
                        modifier = Modifier.border(1.dp, activeSeatLight.copy(alpha = 0.55f), CircleShape)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Move:",
                                color = Color(0xFFFDE68A),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            legalTokens.forEach { tokIdx ->
                                val prog = state.tokensForSeat(state.currentSeat)[tokIdx]
                                val label = if (prog < 0) "#${tokIdx + 1} Out" else "#${tokIdx + 1}"
                                Surface(
                                    shape = CircleShape,
                                    color = activeSeatColor,
                                    modifier = Modifier
                                        .height(34.dp)
                                        .clip(CircleShape)
                                        .clickable { viewModel.onUserTapToken(tokIdx) }
                                        .testTag("ludo_quick_pawn_$tokIdx")
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. Sleek Bottom Controls Dock: Turn Card • Glowing Dice Spotlight • Reaction/Chat Button
            val canRoll = isMyTurn && !state.hasRolled && !isDiceRolling && roomStatus == "PLAYING"
            val diceScale = when {
                isDiceRolling -> 1.14f
                canRoll -> 1.0f + glowPulse * 0.08f
                else -> 0.96f
            }

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF160B35).copy(alpha = 0.86f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .border(
                        1.2.dp,
                        if (canRoll) activeSeatLight.copy(alpha = 0.55f + glowPulse * 0.3f) else Color.White.copy(alpha = 0.14f),
                        RoundedCornerShape(24.dp)
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left: Clear Status Indicator
                    Column(
                        modifier = Modifier.widthIn(min = 96.dp, max = 120.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = activeSeatColor.copy(alpha = 0.25f)
                        ) {
                            Text(
                                text = LudoSeatColor.bySeat(state.currentSeat).label.uppercase(),
                                color = activeSeatLight,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = when {
                                state.isGameOver() -> "Game Over"
                                canRoll -> "Tap dice to roll!"
                                isMyTurn && state.hasRolled -> "Pick a pawn"
                                else -> "Opponent turn"
                            },
                            color = if (canRoll || (isMyTurn && state.hasRolled)) Color(0xFFFDE047) else Color(0xFFCBD5E1),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Center: BIG Tappable 3D Dice with radial spotlight glow
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(82.dp)
                                .scale(diceScale)
                                .clip(RoundedCornerShape(22.dp))
                                .background(
                                    if (canRoll) {
                                        Brush.radialGradient(
                                            listOf(activeSeatLight.copy(alpha = 0.58f), Color.Transparent)
                                        )
                                    } else {
                                        Brush.radialGradient(listOf(Color.Transparent, Color.Transparent))
                                    }
                                )
                                .clickable(enabled = canRoll) { viewModel.onUserTapDice() }
                                .testTag("ludo_dice_button")
                        ) {
                            LudoDiceFace(
                                value = displayDiceFace,
                                accentColor = activeSeatColor,
                                isActive = canRoll || isDiceRolling,
                                sizeDp = 68.dp,
                                modifier = Modifier.rotate(if (isDiceRolling) diceShakeAngle else 0f)
                            )
                        }
                    }

                    // Right: Quick Emoji/Chat Button
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF312E81),
                        modifier = Modifier
                            .size(54.dp)
                            .shadow(8.dp, CircleShape)
                            .clip(CircleShape)
                            .border(1.5.dp, Color(0xFFA78BFA).copy(alpha = 0.78f), CircleShape)
                            .clickable { showReactionPicker = true }
                            .testTag("ludo_chat_reaction_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.ChatBubbleOutline,
                                contentDescription = "Quick emoji and chat",
                                tint = Color.White,
                                modifier = Modifier.size(25.dp)
                            )
                        }
                    }
                }
            }
        }

        // Floating Quick Reaction Picker
        AnimatedVisibility(
            visible = showReactionPicker,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 116.dp, start = 16.dp, end = 16.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color(0xFF1A103C),
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .border(1.dp, Color(0xFF8B5CF6), RoundedCornerShape(22.dp))
                    .shadow(16.dp, RoundedCornerShape(22.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Quick Reactions", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        TextButton(onClick = { showReactionPicker = false }, modifier = Modifier.height(48.dp)) {
                            Text("Close", color = Color(0xFFC4B5FD), fontSize = 12.sp)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        LudoQuickChat.reactions.forEach { item ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        showReactionPicker = false
                                        viewModel.sendQuickReaction(item.badgeKey, item.label)
                                    }
                                    .padding(horizontal = 4.dp, vertical = 6.dp)
                                    .testTag("ludo_react_${item.badgeKey}")
                            ) {
                                VectorReactionBadge(item.badgeKey, modifier = Modifier.size(34.dp))
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(item.label, color = Color(0xFFE2E8F0), fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }

        // Sleek Waiting Lobby Overlay with × Minimize to Chat & 15-min Auto-Close Countdown!
        if (viewModel.mode == LudoMode.ONLINE_FRIENDS && roomStatus == "WAITING") {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = Color(0xFF1A103C),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 390.dp)
                        .border(1.5.dp, Color(0xFFFDE047).copy(alpha = 0.75f), RoundedCornerShape(26.dp))
                ) {
                    Box {
                        // Top-right × Minimize to background button
                        IconButton(
                            onClick = {
                                viewModel.minimizeToBackground()
                                onMinimizeToChat()
                            },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .testTag("ludo_lobby_minimize_x")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Minimize to chat", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            VectorMiniLudoBoardBadge(modifier = Modifier.size(56.dp))
                            Text("Waiting for Friends", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)

                            // Live 15-min countdown badge
                            if (bgSession?.isAutoExpireActive == true) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xFFF59E0B).copy(alpha = 0.22f),
                                    modifier = Modifier.border(1.dp, Color(0xFFFDE047).copy(alpha = 0.5f), CircleShape)
                                ) {
                                    Text(
                                        text = "Auto-closes in ${bgSession?.formattedTimer()} if no one joins",
                                        color = Color(0xFFFDE047),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            // Room Code Copy Chip
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF2E1065),
                                modifier = Modifier
                                    .clickable {
                                        clipboard.setText(AnnotatedString(viewModel.onlineGameId))
                                        copiedNotice = true
                                    }
                                    .testTag("ludo_copy_code_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "CODE: ${viewModel.onlineGameId}",
                                        color = Color(0xFFFDE047),
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy room code", tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (copiedNotice) {
                                Text("Room code copied!", color = Color(0xFF6EE7B7), fontSize = 12.sp)
                            }

                            // Visual Seat Slots
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                state.activeSeats.forEach { seat ->
                                    val p = state.players[seat]
                                    val sc = Color(LudoSeatColor.bySeat(seat).primaryHex)
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (p != null) sc.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f),
                                        modifier = Modifier
                                            .weight(1f)
                                            .border(
                                                1.dp,
                                                if (p != null) sc else Color.White.copy(alpha = 0.16f),
                                                RoundedCornerShape(12.dp)
                                            )
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(if (p != null) sc else Color(0xFF475569))
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = p?.name?.take(8) ?: "Open",
                                                color = if (p != null) Color.White else Color(0xFF94A3B8),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            Text(
                                text = "Tap × anytime to minimize & chat while waiting!",
                                color = Color(0xFFC4B5FD),
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center
                            )

                            Button(
                                onClick = { showInviteSheet = true },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("ludo_lobby_invite_chat")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Invite Friend in Chat", fontWeight = FontWeight.Bold)
                            }

                            if (hostUid == viewModel.localUid) {
                                Button(
                                    onClick = viewModel::startOnlineGameWithBots,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("ludo_lobby_start_with_bots")
                                ) {
                                    Text("Start Now (Fill empty with AI)", color = Color(0xFF0F172A), fontWeight = FontWeight.ExtraBold)
                                }
                                TextButton(
                                    onClick = {
                                        viewModel.closeOnlineRoomFully()
                                        onExitFully()
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Delete Room", color = Color(0xFFFCA5A5), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Victory Celebration Overlay
        val winner = state.winnerSeat
        if (winner != null) {
            val winnerInfo = state.players[winner]
            val winnerColor = Color(LudoSeatColor.bySeat(winner).primaryHex)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = Color(0xFF1E1046),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 360.dp)
                        .border(2.dp, Color(0xFFFDE047), RoundedCornerShape(26.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        VectorTrophyIcon(modifier = Modifier.size(86.dp))
                        Text(
                            text = "${winnerInfo?.name ?: LudoSeatColor.bySeat(winner).label} Wins!",
                            color = Color(0xFFFDE047),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )
                        Surface(shape = CircleShape, color = winnerColor.copy(alpha = 0.25f)) {
                            Text(
                                text = "Champion • ${LudoSeatColor.bySeat(winner).label}",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                        if (viewModel.mode != LudoMode.ONLINE_FRIENDS) {
                            Button(
                                onClick = viewModel::restartLocalMatch,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("ludo_play_again_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, tint = Color(0xFF0F172A))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Play Again", color = Color(0xFF0F172A), fontWeight = FontWeight.ExtraBold)
                            }
                        }
                        Button(
                            onClick = {
                                if (viewModel.mode == LudoMode.ONLINE_FRIENDS) LudoBackgroundSession.stopLocalOnly()
                                onExitFully()
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4C1D95)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("ludo_back_to_zone_button")
                        ) {
                            Text("Back to Game Zone", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    // Invite Friend via Mew Chat Dialog
    if (showInviteSheet) {
        val chats = (chatItemsState as? UiState.Success)?.data.orEmpty()
        AlertDialog(
            onDismissRequest = { showInviteSheet = false },
            containerColor = Color(0xFF1A103C),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = { Text("Send Ludo Invite", fontWeight = FontWeight.ExtraBold) },
            text = {
                if (chats.isEmpty()) {
                    Text("No active chats yet. Share room code ${viewModel.onlineGameId} with your friend!")
                } else {
                    LazyColumn(
                        modifier = Modifier.height((chats.size * 64).coerceAtMost(300).dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(chats, key = { it.room.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF2D1B69),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showInviteSheet = false
                                        onInviteToChat(
                                            item.room.id,
                                            item.room.memberUids,
                                            viewModel.onlineGameId,
                                            state.activeSeats.size
                                        )
                                    }
                                    .testTag("ludo_invite_chat_${item.room.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    MemberAvatar(
                                        name = item.partnerName,
                                        avatarBase64 = item.partnerAvatarBase64,
                                        sizeDp = 38
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.partnerName, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(if (item.isGroup) "Group chat" else "Tap to send invite", color = Color(0xFFC4B5FD), fontSize = 11.sp)
                                    }
                                    Icon(Icons.Default.Share, contentDescription = "Send", tint = Color(0xFF34D399), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInviteSheet = false }, modifier = Modifier.height(48.dp)) {
                    Text("Close", color = Color(0xFFFDE047))
                }
            }
        )
    }

    if (!errorText.isNullOrBlank()) {
        AlertDialog(
            onDismissRequest = viewModel::clearError,
            containerColor = Color(0xFF1A103C),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = { Text("Room Notice", fontWeight = FontWeight.Bold) },
            text = { Text(errorText.orEmpty()) },
            confirmButton = {
                Button(onClick = {
                    viewModel.clearError()
                    if (roomStatus == "WAITING" && state.players.isEmpty()) onExitFully()
                }) {
                    Text("OK")
                }
            }
        )
    }
}

@Composable
private fun PlayerHudCard(
    seat: Int,
    player: LudoPlayerInfo?,
    homeCount: Int,
    isCurrentTurn: Boolean,
    glowPulse: Float,
    reaction: LudoReactionEvent?,
    isYou: Boolean,
    modifier: Modifier = Modifier
) {
    val seatColor = LudoSeatColor.bySeat(seat)
    val accent = Color(seatColor.primaryHex)
    val light = Color(seatColor.lightHex)

    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = if (isCurrentTurn) Color(0xFF2E1868) else Color(0xFF150B33).copy(alpha = 0.88f),
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .then(
                    if (isCurrentTurn) {
                        Modifier
                            .shadow(elevation = (8 + glowPulse * 12).dp, shape = RoundedCornerShape(18.dp), ambientColor = light, spotColor = light)
                            .border(2.2.dp, light.copy(alpha = 0.68f + glowPulse * 0.32f), RoundedCornerShape(18.dp))
                    } else {
                        Modifier.border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                    }
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isCurrentTurn) {
                        Box(
                            modifier = Modifier
                                .size((42 + glowPulse * 7).dp)
                                .clip(CircleShape)
                                .background(light.copy(alpha = 0.42f))
                        )
                    }
                    if (player?.isBot == true) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(light, accent)))
                                .border(2.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.SmartToy, contentDescription = "AI Player", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .border(2.dp, if (isCurrentTurn) Color.White else accent, CircleShape)
                        ) {
                            MemberAvatar(
                                name = player?.name ?: seatColor.label,
                                avatarBase64 = player?.avatarBase64.orEmpty(),
                                sizeDp = 38
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = player?.name ?: "Open",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isCurrentTurn) {
                            VectorCrownIcon(modifier = Modifier.size(14.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        repeat(4) { idx ->
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (idx < homeCount) Color(0xFFFDE047) else Color.White.copy(alpha = 0.20f))
                                    .border(0.6.dp, if (idx < homeCount) Color(0xFFF59E0B) else Color.Transparent, CircleShape)
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = if (isYou && isCurrentTurn) "TURN" else "$homeCount/4",
                            color = if (isYou && isCurrentTurn) Color(0xFFFDE047) else Color(0xFFCBD5E1),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // Floating vector reaction bubble over player card
        if (reaction != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF0F172A),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 6.dp)
                    .border(1.dp, Color(0xFFFDE047), RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    VectorReactionBadge(reaction.badgeKey, modifier = Modifier.size(16.dp))
                    Text(reaction.text, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
