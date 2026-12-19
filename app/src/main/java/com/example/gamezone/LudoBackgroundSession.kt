package com.example.gamezone

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ActiveLudoSession(
    val gameId: String,
    val playerCount: Int,
    val hostUid: String,
    val localUid: String,
    val joinedCount: Int = 1,
    val status: String = "WAITING",
    val isMyTurn: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val remainingSeconds: Long = LudoEngine.ROOM_AUTO_EXPIRE_MS / 1000L,
    val statusLabel: String = "Waiting for friends…"
) {
    val isAutoExpireActive: Boolean get() = status == "WAITING" && joinedCount <= 1

    fun formattedTimer(): String {
        val m = (remainingSeconds / 60L).coerceAtLeast(0L)
        val s = (remainingSeconds % 60L).coerceAtLeast(0L)
        return "%02d:%02d".format(m, s)
    }
}

/**
 * Keeps an online Ludo room alive in the background when the user taps `×` to chat.
 * Automatically closes & deletes unanswered WAITING rooms after 15 minutes if nobody joins.
 */
object LudoBackgroundSession {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _session = MutableStateFlow<ActiveLudoSession?>(null)
    val session: StateFlow<ActiveLudoSession?> = _session.asStateFlow()

    private val _noticeEvent = MutableStateFlow<String?>(null)
    val noticeEvent: StateFlow<String?> = _noticeEvent.asStateFlow()

    private var repo: LudoRepository? = null
    private var watchJob: Job? = null
    private var timerJob: Job? = null
    private var lastJoinedCount = 1

    fun startWatching(
        appContext: Context,
        gameId: String,
        playerCount: Int,
        localUid: String,
        hostUid: String
    ) {
        val cleanId = gameId.uppercase().trim()
        if (cleanId.isBlank() || cleanId == "LOCAL") return

        val existing = _session.value
        val startMs = if (existing?.gameId == cleanId) existing.createdAtMs else System.currentTimeMillis()
        if (existing?.gameId == cleanId && watchJob?.isActive == true) return

        val ludoRepo = LudoRepository(appContext.applicationContext)
        repo = ludoRepo
        lastJoinedCount = existing?.joinedCount ?: 1

        _session.value = ActiveLudoSession(
            gameId = cleanId,
            playerCount = playerCount.coerceIn(2, 4),
            hostUid = hostUid,
            localUid = localUid,
            joinedCount = lastJoinedCount,
            createdAtMs = startMs,
            remainingSeconds = remainingSecsFrom(startMs)
        )

        watchJob?.cancel()
        watchJob = scope.launch {
            ludoRepo.observeGame(cleanId).collect { doc ->
                val cur = _session.value ?: return@collect
                if (doc == null) {
                    // Room was deleted / expired
                    stopLocalOnly()
                    return@collect
                }
                val joined = doc.seatUids.values.count { it.isNotBlank() }.coerceAtLeast(1)
                val localSeat = doc.seatUids.entries.firstOrNull { it.value == localUid }?.key?.toIntOrNull()
                val myTurn = doc.status == "PLAYING" && localSeat != null && doc.currentSeat.toInt() == localSeat

                if (joined > lastJoinedCount && cur.status == "WAITING") {
                    _noticeEvent.value = "Friend joined Ludo room $cleanId! Tap to play!"
                }
                lastJoinedCount = joined

                val label = when {
                    doc.status == "FINISHED" -> "Match finished"
                    doc.status == "PLAYING" && myTurn -> "Your turn! Tap to roll"
                    doc.status == "PLAYING" -> "Match live • $joined/${doc.playerCount}"
                    joined > 1 -> "$joined/${doc.playerCount} ready • Tap to play"
                    else -> "Waiting • Auto-closes in ${cur.formattedTimer()}"
                }

                _session.value = cur.copy(
                    hostUid = doc.hostUid,
                    playerCount = doc.playerCount,
                    joinedCount = joined,
                    status = doc.status,
                    isMyTurn = myTurn,
                    statusLabel = label
                )
            }
        }

        timerJob?.cancel()
        timerJob = scope.launch {
            while (true) {
                delay(1_000L)
                val cur = _session.value ?: break
                if (cur.isAutoExpireActive) {
                    val left = remainingSecsFrom(cur.createdAtMs)
                    if (left <= 0L) {
                        val idToDelete = cur.gameId
                        val isHost = cur.hostUid == cur.localUid
                        stopLocalOnly()
                        if (isHost) {
                            repo?.deleteRoom(idToDelete)
                        }
                        _noticeEvent.value = "Ludo room $idToDelete closed after 15 min (no one joined)"
                        break
                    } else {
                        val updated = cur.copy(
                            remainingSeconds = left,
                            statusLabel = "Waiting • Auto-closes in ${"%02d:%02d".format(left / 60L, left % 60L)}"
                        )
                        _session.value = updated
                    }
                }
            }
        }
    }

    fun closeAndDeleteIfHost() {
        val cur = _session.value
        stopLocalOnly()
        if (cur != null && cur.hostUid == cur.localUid && cur.status == "WAITING") {
            scope.launch { repo?.deleteRoom(cur.gameId) }
        }
    }

    fun stopLocalOnly() {
        watchJob?.cancel()
        timerJob?.cancel()
        watchJob = null
        timerJob = null
        _session.value = null
    }

    fun clearNotice() {
        _noticeEvent.value = null
    }

    private fun remainingSecsFrom(createdAtMs: Long): Long {
        val elapsed = System.currentTimeMillis() - createdAtMs
        return ((LudoEngine.ROOM_AUTO_EXPIRE_MS - elapsed) / 1000L).coerceAtLeast(0L)
    }
}

/**
 * Sleek floating pill shown over Mew Chat screens when a Ludo room runs in the background.
 * Users can chat freely, watch the 15-min countdown, tap to reopen, or tap `×` to close.
 */
@Composable
fun LudoBackgroundFloatingBanner(
    visible: Boolean,
    onReopen: (gameId: String, playerCount: Int) -> Unit,
    onCloseRoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val active by LudoBackgroundSession.session.collectAsStateWithLifecycle()
    val cur = active

    AnimatedVisibility(
        visible = visible && cur != null,
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut() + slideOutVertically { -it / 2 },
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 6.dp, start = 12.dp, end = 12.dp)
    ) {
        if (cur != null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .shadow(14.dp, RoundedCornerShape(18.dp), ambientColor = Color(0xFF7C3AED), spotColor = Color(0xFF7C3AED))
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.horizontalGradient(
                            if (cur.isMyTurn) {
                                listOf(Color(0xFF5B21B6), Color(0xFFD97706))
                            } else {
                                listOf(Color(0xFF190C3E), Color(0xFF3B1A7A))
                            }
                        )
                    )
                    .border(
                        1.2.dp,
                        if (cur.isMyTurn) Color(0xFFFDE047) else Color(0xFFA78BFA).copy(alpha = 0.65f),
                        RoundedCornerShape(18.dp)
                    )
                    .clickable { onReopen(cur.gameId, cur.playerCount) }
                    .testTag("ludo_bg_banner_reopen")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VectorMiniLudoBoardBadge(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Ludo • ${cur.gameId}",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                            Surface(
                                shape = CircleShape,
                                color = if (cur.isAutoExpireActive) Color(0xFFF59E0B).copy(alpha = 0.25f) else Color(0xFF10B981).copy(alpha = 0.28f)
                            ) {
                                Text(
                                    text = if (cur.isAutoExpireActive) cur.formattedTimer() else "${cur.joinedCount}/${cur.playerCount}",
                                    color = if (cur.isAutoExpireActive) Color(0xFFFDE047) else Color(0xFF6EE7B7),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = "${cur.statusLabel} • Tap to return",
                            color = Color(0xFFE2E8F0),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onCloseRoom,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("ludo_bg_banner_close")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.28f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close Ludo room",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
