package com.example.world

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SeatedTableGameSheet(
    table: WorldGameTable,
    mySeatIndex: Int,
    seat0Name: String,
    seat1Name: String,
    hasRemoteOpponent: Boolean,
    vsBotEnabled: Boolean,
    isLandscape: Boolean,
    ludoState: LudoGameState,
    tttState: TicTacToeState,
    onRollLudoDice: () -> Unit,
    onMoveLudoToken: (Int) -> Unit,
    onResetLudo: () -> Unit,
    onPlayTttCell: (Int) -> Unit,
    onNextTttRound: () -> Unit,
    onToggleVsBot: () -> Unit,
    onStandUp: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = if (isLandscape) 820.dp else 560.dp)
            .testTag("seated_game_sheet_${table.id}"),
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 14.dp, bottomEnd = 14.dp),
        color = Color(0xFF0F172A).copy(alpha = 0.94f),
        tonalElevation = 10.dp,
        shadowElevation = 18.dp
    ) {
        val headerActions: @Composable () -> Unit = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!hasRemoteOpponent) {
                    Surface(
                        shape = CircleShape,
                        color = if (vsBotEnabled) Color(0xFF7C3AED) else Color(0xFF1E293B),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleVsBot)
                            .testTag("game_toggle_bot_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SmartToy,
                                contentDescription = "Toggle Bot opponent",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (vsBotEnabled) "Bot ON" else "Bot OFF",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = onStandUp,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("game_stand_up_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Stand up from table",
                        tint = Color(0xFFF87171),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Stand", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (isLandscape) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                // Maximize square board size using almost all available vertical space
                val boardSide = minOf(maxHeight.coerceIn(220.dp, 360.dp), maxWidth * 0.48f)
                val subtitle = if (hasRemoteOpponent) "Playing live with friend"
                else if (vsBotEnabled) "vs Mew Bot"
                else "Waiting for friend"

                val landscapeHeader: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = table.labelEn,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF94A3B8),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        headerActions()
                    }
                }

                if (table.gameType == WorldTableGameType.LUDO) {
                    LudoBoardPanel(
                        state = ludoState,
                        mySeatIndex = mySeatIndex,
                        seat0Name = seat0Name,
                        seat1Name = if (hasRemoteOpponent) seat1Name else if (vsBotEnabled) "Mew Bot" else "Open Seat",
                        isLandscape = true,
                        landscapeBoardSideDp = boardSide,
                        landscapeHeader = landscapeHeader,
                        onRollDice = onRollLudoDice,
                        onTapToken = onMoveLudoToken,
                        onReset = onResetLudo
                    )
                } else {
                    TicTacToeBoardPanel(
                        state = tttState,
                        mySeatIndex = mySeatIndex,
                        seat0Name = seat0Name,
                        seat1Name = if (hasRemoteOpponent) seat1Name else if (vsBotEnabled) "Mew Bot" else "Open Seat",
                        isLandscape = true,
                        landscapeBoardSideDp = boardSide,
                        landscapeHeader = landscapeHeader,
                        onTapCell = onPlayTttCell,
                        onNextRound = onNextTttRound
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = table.labelEn,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (hasRemoteOpponent) "Playing live with friend" else if (vsBotEnabled) "Solo vs Mew Bot (friend can join Seat 2 anytime)" else "Waiting for friend in Seat 2",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8)
                        )
                    }
                    headerActions()
                }

                if (table.gameType == WorldTableGameType.LUDO) {
                    LudoBoardPanel(
                        state = ludoState,
                        mySeatIndex = mySeatIndex,
                        seat0Name = seat0Name,
                        seat1Name = if (hasRemoteOpponent) seat1Name else if (vsBotEnabled) "Mew Bot" else "Open Seat",
                        isLandscape = false,
                        landscapeBoardSideDp = 320.dp,
                        landscapeHeader = null,
                        onRollDice = onRollLudoDice,
                        onTapToken = onMoveLudoToken,
                        onReset = onResetLudo
                    )
                } else {
                    TicTacToeBoardPanel(
                        state = tttState,
                        mySeatIndex = mySeatIndex,
                        seat0Name = seat0Name,
                        seat1Name = if (hasRemoteOpponent) seat1Name else if (vsBotEnabled) "Mew Bot" else "Open Seat",
                        isLandscape = false,
                        landscapeBoardSideDp = 300.dp,
                        landscapeHeader = null,
                        onTapCell = onPlayTttCell,
                        onNextRound = onNextTttRound
                    )
                }
            }
        }
    }
}

@Composable
private fun LudoBoardPanel(
    state: LudoGameState,
    mySeatIndex: Int,
    seat0Name: String,
    seat1Name: String,
    isLandscape: Boolean,
    landscapeBoardSideDp: androidx.compose.ui.unit.Dp,
    landscapeHeader: (@Composable () -> Unit)?,
    onRollDice: () -> Unit,
    onTapToken: (Int) -> Unit,
    onReset: () -> Unit
) {
    val isMyTurn = state.currentTurnSeat == mySeatIndex && state.winnerSeat == null
    val legalTokens = if (isMyTurn && state.awaitingMove) {
        state.legalTokenIndices(mySeatIndex, state.lastDice).toSet()
    } else emptySet()

    val pulseTransition = rememberInfiniteTransition(label = "ludo_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse),
        label = "token_pulse"
    )

    val boardContent: @Composable (Modifier) -> Unit = { boardMod ->
        BoxWithConstraints(
            modifier = boardMod
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .border(2.5.dp, Color(0xFFE2E8F0), RoundedCornerShape(16.dp))
                .testTag("ludo_board_canvas")
        ) {
            val boardPx = constraints.maxWidth.toFloat()
            val cellPx = boardPx / 15f
            val density = LocalDensity.current

            Canvas(modifier = Modifier.fillMaxSize()) {
                val cell = size.width / 15f
                drawRect(color = Color(0xFFF8FAFC))

                // 4 Corner Yards
                drawRect(Color(0xFFEF4444), topLeft = Offset(0f, 0f), size = Size(cell * 6f, cell * 6f))
                drawRect(Color(0xFF10B981), topLeft = Offset(cell * 9f, 0f), size = Size(cell * 6f, cell * 6f))
                drawRect(Color(0xFF3B82F6), topLeft = Offset(cell * 9f, cell * 9f), size = Size(cell * 6f, cell * 6f))
                drawRect(Color(0xFFF59E0B), topLeft = Offset(0f, cell * 9f), size = Size(cell * 6f, cell * 6f))

                // White inner yard boxes + circular bases
                listOf(0f to 0f, 9f to 0f, 9f to 9f, 0f to 9f).forEach { (cx, cy) ->
                    drawRect(
                        Color.White,
                        topLeft = Offset((cx + 0.9f) * cell, (cy + 0.9f) * cell),
                        size = Size(cell * 4.2f, cell * 4.2f)
                    )
                }
                val baseSlots = listOf(1.5f to 1.5f, 1.5f to 3.5f, 3.5f to 1.5f, 3.5f to 3.5f)
                baseSlots.forEach { (r, c) ->
                    drawCircle(Color(0xFFFEE2E2), radius = cell * 0.60f, center = Offset((c + 0.5f) * cell, (r + 0.5f) * cell))
                    drawCircle(Color(0xFFDBEAFE), radius = cell * 0.60f, center = Offset((c + 9.5f) * cell, (r + 9.5f) * cell))
                }

                // Start squares + home stretches
                drawRect(Color(0xFFEF4444), topLeft = Offset(cell * 1f, cell * 6f), size = Size(cell, cell))
                for (c in 1..5) {
                    drawRect(Color(0xFFFCA5A5), topLeft = Offset(cell * c, cell * 7f), size = Size(cell, cell))
                }
                drawRect(Color(0xFF3B82F6), topLeft = Offset(cell * 13f, cell * 8f), size = Size(cell, cell))
                for (c in 9..13) {
                    drawRect(Color(0xFF93C5FD), topLeft = Offset(cell * c, cell * 7f), size = Size(cell, cell))
                }

                // Safe Star Squares
                WorldGamesLogic.STAR_DECOR_INDICES.forEach { idx ->
                    val (sr, sc) = WorldGamesLogic.OUTER_TRACK_COORDS[idx]
                    drawRect(
                        color = Color(0xFFFEF3C7),
                        topLeft = Offset(sc * cell, sr * cell),
                        size = Size(cell, cell)
                    )
                    drawCircle(
                        color = Color(0xFFD97706),
                        radius = cell * 0.25f,
                        center = Offset((sc + 0.5f) * cell, (sr + 0.5f) * cell)
                    )
                }

                // Center Home Triangles
                val cx = cell * 7.5f
                val cy = cell * 7.5f
                drawPath(Path().apply { moveTo(cell * 6f, cell * 6f); lineTo(cell * 6f, cell * 9f); lineTo(cx, cy); close() }, Color(0xFFEF4444))
                drawPath(Path().apply { moveTo(cell * 6f, cell * 6f); lineTo(cell * 9f, cell * 6f); lineTo(cx, cy); close() }, Color(0xFF10B981))
                drawPath(Path().apply { moveTo(cell * 9f, cell * 6f); lineTo(cell * 9f, cell * 9f); lineTo(cx, cy); close() }, Color(0xFF3B82F6))
                drawPath(Path().apply { moveTo(cell * 6f, cell * 9f); lineTo(cell * 9f, cell * 9f); lineTo(cx, cy); close() }, Color(0xFFF59E0B))

                // Crisp grid lines
                for (i in 0..15) {
                    val p = i * cell
                    drawLine(Color(0xFF64748B).copy(alpha = 0.50f), Offset(p, 0f), Offset(p, size.height), strokeWidth = 1.4f)
                    drawLine(Color(0xFF64748B).copy(alpha = 0.50f), Offset(0f, p), Offset(size.width, p), strokeWidth = 1.4f)
                }
            }

            // Positioned tokens with clear visual & comfortable 48dp hit target ONLY for clickable legal tokens
            val allTokens = buildList {
                state.redTokens.forEachIndexed { idx, prog ->
                    add(Triple(0, idx, WorldGamesLogic.tokenGridCoord(0, idx, prog)))
                }
                state.blueTokens.forEachIndexed { idx, prog ->
                    add(Triple(1, idx, WorldGamesLogic.tokenGridCoord(1, idx, prog)))
                }
            }

            val visualDiameter = with(density) { (cellPx * 0.88f).toDp().coerceIn(22.dp, 34.dp) }
            val hitBoxDp = 48.dp
            val hitBoxPx = with(density) { hitBoxDp.toPx() }

            // Render non-legal tokens first, legal tokens on top so legal tokens always get touch priority!
            val ordered = allTokens.sortedBy { (seat, tokenIdx, _) ->
                if (seat == mySeatIndex && tokenIdx in legalTokens) 1 else 0
            }

            ordered.forEach { (seat, tokenIdx, coord) ->
                val sameSquarePeers = allTokens.filter {
                    abs(it.third.first - coord.first) < 0.15f &&
                        abs(it.third.second - coord.second) < 0.15f
                }
                val peerIdx = sameSquarePeers.indexOfFirst { it.first == seat && it.second == tokenIdx }.coerceAtLeast(0)
                val offFracX = if (sameSquarePeers.size > 1) ((peerIdx % 2) - 0.5f) * 0.30f else 0f
                val offFracY = if (sameSquarePeers.size > 2) ((peerIdx / 2) - 0.5f) * 0.30f else 0f

                val centerX = (coord.second + 0.5f + offFracX) * cellPx
                val centerY = (coord.first + 0.5f + offFracY) * cellPx
                val isLegalMine = seat == mySeatIndex && tokenIdx in legalTokens
                val tokenColor = if (seat == 0) Color(0xFFDC2626) else Color(0xFF2563EB)

                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (centerX - hitBoxPx / 2f).roundToInt(),
                                (centerY - hitBoxPx / 2f).roundToInt()
                            )
                        }
                        .size(hitBoxDp)
                        .then(
                            if (isLegalMine) {
                                Modifier.clickable { onTapToken(tokenIdx) }
                            } else Modifier
                        )
                        .testTag("ludo_token_${seat}_$tokenIdx"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLegalMine) {
                        Box(
                            modifier = Modifier
                                .size(visualDiameter + 10.dp)
                                .scale(pulseScale)
                                .clip(CircleShape)
                                .border(3.dp, Color(0xFFFACC15), CircleShape)
                                .background(Color(0xFFFACC15).copy(alpha = 0.28f))
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(visualDiameter)
                            .clip(CircleShape)
                            .background(tokenColor)
                            .border(2.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${tokenIdx + 1}",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }

    val controlsActionRow: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.winnerSeat != null) {
                Button(
                    onClick = onReset,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("ludo_new_match_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "New Ludo match", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Rematch", fontWeight = FontWeight.Bold)
                }
            } else {
                val canRoll = isMyTurn && !state.awaitingMove && !state.pendingNoMovePass
                Button(
                    onClick = onRollDice,
                    enabled = canRoll,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (mySeatIndex == 0) Color(0xFFEF4444) else Color(0xFF3B82F6),
                        disabledContainerColor = Color(0xFF334155)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("ludo_roll_dice_button")
                ) {
                    Icon(Icons.Default.Casino, contentDescription = "Roll dice", tint = Color.White, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            state.lastDice != null -> "Rolled ${state.lastDice} — Pick Gutti"
                            canRoll -> "ROLL DICE"
                            else -> "Opponent Turn…"
                        },
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                }
            }

            // Dedicated Quick-Move #1..#4 Buttons so overlapping tokens on the board are effortless to control!
            if (legalTokens.isNotEmpty()) {
                val myProgressList = state.tokensFor(mySeatIndex)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (idx in 0..3) {
                        val isLegal = idx in legalTokens
                        val prog = myProgressList.getOrElse(idx) { 0 }
                        val label = when {
                            prog == 0 -> "Out"
                            prog == 57 -> "Home"
                            else -> "Sq $prog"
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isLegal) {
                                if (mySeatIndex == 0) Color(0xFFDC2626) else Color(0xFF2563EB)
                            } else Color(0xFF1E293B).copy(alpha = 0.65f),
                            border = androidx.compose.foundation.BorderStroke(
                                width = if (isLegal) 2.dp else 1.dp,
                                color = if (isLegal) Color(0xFFFACC15) else Color(0xFF334155)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .then(
                                    if (isLegal) Modifier.clickable { onTapToken(idx) }
                                    else Modifier
                                )
                                .testTag("ludo_quick_move_$idx")
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "#${idx + 1}",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = label,
                                    color = if (isLegal) Color(0xFFFEF08A) else Color(0xFF64748B),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isLandscape) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            boardContent(Modifier.size(landscapeBoardSideDp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(max = landscapeBoardSideDp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                landscapeHeader?.invoke()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SeatPlayerPill(
                        label = "Red • $seat0Name",
                        active = state.currentTurnSeat == 0 && state.winnerSeat == null,
                        accent = Color(0xFFEF4444),
                        modifier = Modifier.weight(1f)
                    )
                    SeatPlayerPill(
                        label = "Blue • $seat1Name",
                        active = state.currentTurnSeat == 1 && state.winnerSeat == null,
                        accent = Color(0xFF3B82F6),
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = state.statusNote.ifBlank { "Tap Roll Dice" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (state.winnerSeat != null) Color(0xFFFACC15) else Color.White
                )

                controlsActionRow()
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SeatPlayerPill(
                    label = "Red • $seat0Name",
                    active = state.currentTurnSeat == 0 && state.winnerSeat == null,
                    accent = Color(0xFFEF4444),
                    modifier = Modifier.weight(1f)
                )
                SeatPlayerPill(
                    label = "Blue • $seat1Name",
                    active = state.currentTurnSeat == 1 && state.winnerSeat == null,
                    accent = Color(0xFF3B82F6),
                    modifier = Modifier.weight(1f)
                )
            }

            boardContent(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
            )

            Text(
                text = state.statusNote.ifBlank { "Tap Roll Dice" },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (state.winnerSeat != null) Color(0xFFFACC15) else Color.White
            )
            controlsActionRow()
        }
    }
}

@Composable
private fun TicTacToeBoardPanel(
    state: TicTacToeState,
    mySeatIndex: Int,
    seat0Name: String,
    seat1Name: String,
    isLandscape: Boolean,
    landscapeBoardSideDp: androidx.compose.ui.unit.Dp,
    landscapeHeader: (@Composable () -> Unit)?,
    onTapCell: (Int) -> Unit,
    onNextRound: () -> Unit
) {
    val isMyTurn = state.currentTurnSeat == mySeatIndex && state.winnerSeat == null && !state.isDraw
    val statusText = when {
        state.winnerSeat == 0 -> "$seat0Name (X) wins!"
        state.winnerSeat == 1 -> "$seat1Name (O) wins!"
        state.isDraw -> "Draw match!"
        isMyTurn -> "Your turn — tap any empty tile"
        else -> "Waiting for opponent's move…"
    }

    val boardGrid: @Composable (Modifier) -> Unit = { boardMod ->
        Column(
            modifier = boardMod
                .aspectRatio(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF1E293B))
                .border(2.5.dp, Color(0xFF38BDF8).copy(alpha = 0.65f), RoundedCornerShape(18.dp))
                .padding(10.dp)
                .testTag("ttt_board_grid"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (r in 0..2) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (c in 0..2) {
                        val idx = r * 3 + c
                        val v = state.cells[idx]
                        val inWin = idx in state.winningLine
                        val canTap = isMyTurn && v == -1
                        val bg = when {
                            inWin -> Color(0xFFFACC15).copy(alpha = 0.28f)
                            canTap -> Color(0xFF162033)
                            else -> Color(0xFF0F172A)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(14.dp))
                                .background(bg)
                                .border(
                                    width = if (inWin) 3.dp else if (canTap) 1.5.dp else 1.dp,
                                    color = when {
                                        inWin -> Color(0xFFFACC15)
                                        canTap -> Color(0xFF38BDF8).copy(alpha = 0.55f)
                                        else -> Color(0xFF334155)
                                    },
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable(enabled = canTap) { onTapCell(idx) }
                                .testTag("ttt_cell_$idx"),
                            contentAlignment = Alignment.Center
                        ) {
                            when (v) {
                                0 -> Text(
                                    text = "X",
                                    color = Color(0xFFF43F5E),
                                    fontSize = 44.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                1 -> Text(
                                    text = "O",
                                    color = Color(0xFF22D3EE),
                                    fontSize = 44.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isLandscape) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            boardGrid(Modifier.size(landscapeBoardSideDp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(max = landscapeBoardSideDp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                landscapeHeader?.invoke()

                SeatPlayerPill(
                    label = "X • $seat0Name (${state.scoreSeat0})",
                    active = state.currentTurnSeat == 0 && state.winnerSeat == null && !state.isDraw,
                    accent = Color(0xFFF43F5E),
                    modifier = Modifier.fillMaxWidth()
                )
                SeatPlayerPill(
                    label = "O • $seat1Name (${state.scoreSeat1})",
                    active = state.currentTurnSeat == 1 && state.winnerSeat == null && !state.isDraw,
                    accent = Color(0xFF22D3EE),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.winnerSeat != null) Color(0xFFFACC15) else Color.White,
                    fontWeight = FontWeight.SemiBold
                )
                if (state.winnerSeat != null || state.isDraw) {
                    Button(
                        onClick = onNextRound,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("ttt_next_round_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Next round", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Next Round", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SeatPlayerPill(
                    label = "X • $seat0Name (${state.scoreSeat0})",
                    active = state.currentTurnSeat == 0 && state.winnerSeat == null && !state.isDraw,
                    accent = Color(0xFFF43F5E),
                    modifier = Modifier.weight(1f)
                )
                SeatPlayerPill(
                    label = "O • $seat1Name (${state.scoreSeat1})",
                    active = state.currentTurnSeat == 1 && state.winnerSeat == null && !state.isDraw,
                    accent = Color(0xFF22D3EE),
                    modifier = Modifier.weight(1f)
                )
            }

            boardGrid(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = statusText,
                    color = if (state.winnerSeat != null) Color(0xFFFACC15) else Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (state.winnerSeat != null || state.isDraw) {
                    Button(
                        onClick = onNextRound,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("ttt_next_round_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Next round", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Next Round", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SeatPlayerPill(
    label: String,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (active) accent.copy(alpha = 0.24f) else Color(0xFF1E293B),
        border = androidx.compose.foundation.BorderStroke(
            width = if (active) 2.dp else 1.dp,
            color = if (active) accent else Color(0xFF334155)
        )
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}
