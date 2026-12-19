package com.example.gamezone.fps

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.example.ui.chat.MemberAvatar
import java.util.Locale

// Player XP, level, combat stats, and global Firestore leaderboard for Strike Zone 3D
@Composable
fun FpsLeaderboardScreen(
    currentUid: String,
    currentName: String,
    currentAvatarBase64: String,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val repo = remember(context) { FpsRepository(context.applicationContext) }
    val myStats by remember(currentUid) { repo.observeMyStats(currentUid) }
        .collectAsStateWithLifecycle(initialValue = null)
    val leaderboard by remember { repo.observeLeaderboard(40L) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val displayStats = myStats ?: FpsStats(
        userId = currentUid,
        displayName = currentName.ifBlank { "Player" },
        avatarBase64 = currentAvatarBase64
    )

    val bgBrush = Brush.verticalGradient(
        listOf(Color(0xFF090E1D), Color(0xFF152238), Color(0xFF0B1120))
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
                .widthIn(max = 640.dp)
                .align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("fps_leaderboard_back")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Icon(
                    Icons.Default.EmojiEvents,
                    contentDescription = null,
                    tint = Color(0xFFFDE047),
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Strike Zone Rankings",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "XP, Levels, Career Stats & Global Leaderboard",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Player Career Stats & Level Card
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = Color(0xFF111C32),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.5.dp,
                                Brush.linearGradient(listOf(Color(0xFFFDE047), Color(0xFF38BDF8))),
                                RoundedCornerShape(22.dp)
                            )
                            .testTag("fps_my_stats_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                MemberAvatar(
                                    name = displayStats.displayName,
                                    avatarBase64 = displayStats.avatarBase64,
                                    sizeDp = 50
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = displayStats.displayName,
                                        color = Color.White,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Level ${displayStats.level}  •  ${displayStats.xp} XP",
                                        color = Color(0xFFFDE047),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xFFF59E0B).copy(alpha = 0.2f),
                                    modifier = Modifier.border(1.dp, Color(0xFFFDE047), CircleShape)
                                ) {
                                    Text(
                                        text = "LVL ${displayStats.level}",
                                        color = Color(0xFFFDE047),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Black,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            // Level XP progress bar
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                LinearProgressIndicator(
                                    progress = { displayStats.xpProgress },
                                    color = Color(0xFFF59E0B),
                                    trackColor = Color(0xFF1E293B),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(CircleShape)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "${displayStats.xpIntoLevel} / ${displayStats.xpPerLevel} XP",
                                        color = Color(0xFF94A3B8),
                                        fontSize = 10.sp
                                    )
                                    Text(
                                        "Next: LVL ${displayStats.level + 1}",
                                        color = Color(0xFF38BDF8),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // Key stat tiles
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatMiniTile("K/D", String.format(Locale.US, "%.2f", displayStats.kdRatio), Color(0xFF38BDF8), Modifier.weight(1f))
                                StatMiniTile("HS %", "${displayStats.headshotPercent}%", Color(0xFFFDE047), Modifier.weight(1f))
                                StatMiniTile("WIN %", "${displayStats.winRatePercent}%", Color(0xFF4ADE80), Modifier.weight(1f))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatMiniTile("MATCHES", "${displayStats.matchesPlayed}", Color(0xFFE2E8F0), Modifier.weight(1f))
                                StatMiniTile("KILLS", "${displayStats.kills}", Color(0xFFF87171), Modifier.weight(1f))
                                StatMiniTile("STREAK", "${displayStats.bestStreak}", Color(0xFFA78BFA), Modifier.weight(1f))
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "GLOBAL LEADERBOARD",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                    )
                }

                if (leaderboard.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF111C32).copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = Color(0xFFF59E0B),
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = "Complete a match in Strike Zone 3D to appear on the global leaderboard!",
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(leaderboard, key = { _, row -> row.userId }) { idx, row ->
                        LeaderboardRowCard(
                            rank = idx + 1,
                            stats = row,
                            isMe = row.userId == currentUid
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMiniTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF0B1324),
        modifier = modifier.border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, color = accent, fontSize = 16.sp, fontWeight = FontWeight.Black)
            Text(label, color = Color(0xFF94A3B8), fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun LeaderboardRowCard(
    rank: Int,
    stats: FpsStats,
    isMe: Boolean
) {
    val rankColor = when (rank) {
        1 -> Color(0xFFFDE047)
        2 -> Color(0xFFE2E8F0)
        3 -> Color(0xFFD97706)
        else -> Color(0xFF64748B)
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isMe) Color(0xFF1E3A5F) else Color(0xFF111C32),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isMe) 1.5.dp else 1.dp,
                color = if (isMe) Color(0xFF38BDF8) else rankColor.copy(alpha = 0.28f),
                shape = RoundedCornerShape(16.dp)
            )
            .testTag("fps_lb_row_${stats.userId}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(rankColor.copy(alpha = 0.2f))
                    .border(1.dp, rankColor.copy(alpha = 0.7f), CircleShape)
            ) {
                Text("#$rank", color = rankColor, fontSize = 11.sp, fontWeight = FontWeight.Black)
            }
            MemberAvatar(name = stats.displayName, avatarBase64 = stats.avatarBase64, sizeDp = 38)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stats.displayName + if (isMe) " (You)" else "",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "LVL ${stats.level} • K/D ${String.format(Locale.US, "%.2f", stats.kdRatio)} • HS ${stats.headshotPercent}% • W ${stats.winRatePercent}%",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${stats.xp}", color = Color(0xFFFDE047), fontSize = 15.sp, fontWeight = FontWeight.Black)
                Text("XP", color = Color(0xFF94A3B8), fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
