package com.example.gamezone.fps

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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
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

data class ActiveFpsSession(
    val roomId: String,
    val teamSize: Int,
    val hostUid: String,
    val localUid: String,
    val joinedCount: Int = 1,
    val status: String = "WAITING",
    val createdAtMs: Long = System.currentTimeMillis(),
    val remainingSeconds: Long = FPS_ROOM_AUTO_EXPIRE_MS / 1000L,
    val statusLabel: String = "Waiting for squad…"
) {
    val isAutoExpireActive: Boolean get() = status == "WAITING" && joinedCount <= 1

    fun formattedTimer(): String {
        val m = (remainingSeconds / 60L).coerceAtLeast(0L)
        val s = (remainingSeconds % 60L).coerceAtLeast(0L)
        return "%02d:%02d".format(m, s)
    }
}

/**
 * Keeps an online Strike Zone 3D room running in the background when the user taps `×` to chat.
 * Unanswered WAITING rooms auto-close & delete after 15 minutes if nobody joins.
 */
object FpsBackgroundSession {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _session = MutableStateFlow<ActiveFpsSession?>(null)
    val session: StateFlow<ActiveFpsSession?> = _session.asStateFlow()

    private val _noticeEvent = MutableStateFlow<String?>(null)
    val noticeEvent: StateFlow<String?> = _noticeEvent.asStateFlow()

    private var repo: FpsRepository? = null
    private var watchJob: Job? = null
    private var timerJob: Job? = null
    private var lastJoinedCount = 1

    fun startWatching(
        appContext: Context,
        roomId: String,
        teamSize: Int,
        localUid: String,
        hostUid: String
    ) {
        val cleanId = roomId.uppercase().trim()
        if (cleanId.isBlank() || cleanId == "LOCAL") return

        val existing = _session.value
        val startMs = if (existing?.roomId == cleanId) existing.createdAtMs else System.currentTimeMillis()
        if (existing?.roomId == cleanId && watchJob?.isActive == true) return

        val fpsRepo = FpsRepository(appContext.applicationContext)
        repo = fpsRepo
        lastJoinedCount = existing?.joinedCount ?: 1

        _session.value = ActiveFpsSession(
            roomId = cleanId,
            teamSize = teamSize.coerceIn(1, 4),
            hostUid = hostUid,
            localUid = localUid,
            joinedCount = lastJoinedCount,
            createdAtMs = startMs,
            remainingSeconds = remainingSecsFrom(startMs)
        )

        watchJob?.cancel()
        watchJob = scope.launch {
            fpsRepo.observeRoom(cleanId).collect { doc ->
                val cur = _session.value ?: return@collect
                if (doc == null) {
                    stopLocalOnly()
                    return@collect
                }
                val joined = doc.memberUids.size.coerceAtLeast(1)
                if (joined > lastJoinedCount && cur.status == "WAITING") {
                    _noticeEvent.value = "Player joined Strike Zone room $cleanId! Tap to open!"
                }
                lastJoinedCount = joined
                val max = doc.teamSize * 2
                val label = when {
                    doc.status == "FINISHED" -> "Match finished"
                    doc.status == "PLAYING" -> "Live ${doc.teamSize}v${doc.teamSize} • ${doc.alphaScore}-${doc.bravoScore}"
                    joined > 1 -> "$joined/$max ready • Tap to open lobby"
                    else -> "Waiting • Auto-closes in ${cur.formattedTimer()}"
                }
                _session.value = cur.copy(
                    hostUid = doc.hostUid,
                    teamSize = doc.teamSize,
                    joinedCount = joined,
                    status = doc.status,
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
                        val delId = cur.roomId
                        val isHost = cur.hostUid == cur.localUid
                        stopLocalOnly()
                        if (isHost) repo?.deleteRoom(delId)
                        _noticeEvent.value = "Strike Zone room $delId closed after 15 min (no one joined)"
                        break
                    } else {
                        _session.value = cur.copy(
                            remainingSeconds = left,
                            statusLabel = "Waiting • Auto-closes in ${"%02d:%02d".format(left / 60L, left % 60L)}"
                        )
                    }
                }
            }
        }
    }

    fun closeAndDeleteIfHost() {
        val cur = _session.value
        stopLocalOnly()
        if (cur != null && cur.hostUid == cur.localUid && cur.status == "WAITING") {
            scope.launch { repo?.deleteRoom(cur.roomId) }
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
        return ((FPS_ROOM_AUTO_EXPIRE_MS - elapsed) / 1000L).coerceAtLeast(0L)
    }
}

@Composable
fun FpsBackgroundFloatingBanner(
    visible: Boolean,
    onReopen: (roomId: String, teamSize: Int, isPlaying: Boolean) -> Unit,
    onCloseRoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val active by FpsBackgroundSession.session.collectAsStateWithLifecycle()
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
                    .shadow(14.dp, RoundedCornerShape(18.dp), ambientColor = Color(0xFFD97706), spotColor = Color(0xFFD97706))
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF0F172A), Color(0xFF1E3A5F), Color(0xFF78350F))))
                    .border(1.2.dp, Color(0xFFF59E0B).copy(alpha = 0.8f), RoundedCornerShape(18.dp))
                    .clickable { onReopen(cur.roomId, cur.teamSize, cur.status == "PLAYING") }
                    .testTag("fps_bg_banner_reopen")
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VectorStrikeZoneIcon(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Strike Zone 3D • ${cur.teamSize}v${cur.teamSize} • ${cur.roomId}",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = cur.statusLabel,
                            color = Color(0xFFFDE68A),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onCloseRoom,
                        modifier = Modifier.testTag("fps_bg_banner_close")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close FPS room", tint = Color.White)
                    }
                }
            }
        }
    }
}
