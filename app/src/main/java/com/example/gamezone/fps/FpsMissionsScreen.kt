package com.example.gamezone.fps

import android.widget.Toast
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/**
 * Firestore-backed Daily Missions screen showing per-UTC-day objectives
 * with live progress bars and one-tap XP reward claims.
 */
@Composable
fun FpsMissionsScreen(
    currentUid: String,
    currentName: String,
    currentAvatarBase64: String,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { FpsRepository(context.applicationContext) }
    val missionsFlow = remember(currentUid) { repo.observeDailyMissions(currentUid) }
    val missions by missionsFlow.collectAsStateWithLifecycle(
        initialValue = FpsDailyMissionsDoc(userId = currentUid, dateKey = repo.todayUtcDateKey())
    )
    val myStatsFlow = remember(currentUid) { repo.observeMyStats(currentUid) }
    val myStats by myStatsFlow.collectAsStateWithLifecycle(initialValue = null)

    var claimingId by remember { mutableStateOf<String?>(null) }

    val claimableCount = FpsMissionCatalog.dailyMissions.count {
        missions.isComplete(it) && !missions.isClaimed(it)
    }

    val bgBrush = Brush.verticalGradient(
        listOf(Color(0xFF070C18), Color(0xFF1A1E3D), Color(0xFF0B1120))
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
                    modifier = Modifier.testTag("fps_missions_back")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Icon(Icons.Default.TaskAlt, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Daily Missions", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Resets daily at 00:00 UTC • ${missions.dateKey}", color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
                if (claimableCount > 0) {
                    Surface(shape = CircleShape, color = Color(0xFFF59E0B)) {
                        Text(
                            text = "$claimableCount READY",
                            color = Color(0xFF0F172A),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Player Level & Total XP summary pill
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF0F172A),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .border(1.dp, Color(0xFFFDE047).copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            ) {
                val lvl = myStats?.level ?: 1
                val xp = myStats?.xp ?: 0
                val prog = myStats?.xpProgress ?: 0f
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFFDE047), modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Level $lvl", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        Spacer(modifier = Modifier.weight(1f))
                        Text("$xp XP Total", color = Color(0xFFFDE047), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(
                        progress = { prog },
                        color = Color(0xFFF59E0B),
                        trackColor = Color(0xFF1E293B),
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(FpsMissionCatalog.dailyMissions, key = { it.id }) { def ->
                    val progress = missions.progressFor(def.id).coerceAtMost(def.target)
                    val fraction = (progress.toFloat() / def.target.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val complete = missions.isComplete(def)
                    val claimed = missions.isClaimed(def)
                    val busy = claimingId == def.id

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (claimed) Color(0xFF0F172A).copy(alpha = 0.72f) else Color(0xFF111C32),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (complete && !claimed) 1.5.dp else 1.dp,
                                color = when {
                                    claimed -> Color(0xFF34D399).copy(alpha = 0.45f)
                                    complete -> Color(0xFFFDE047)
                                    else -> Color.White.copy(alpha = 0.12f)
                                },
                                shape = RoundedCornerShape(18.dp)
                            )
                            .testTag("fps_mission_${def.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(def.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                    Text(def.description, color = Color(0xFFCBD5E1), fontSize = 12.sp)
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xFFF59E0B).copy(alpha = 0.2f)
                                ) {
                                    Text(
                                        text = "+${def.xpReward} XP",
                                        color = Color(0xFFFDE047),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    color = if (complete) Color(0xFF34D399) else Color(0xFF38BDF8),
                                    trackColor = Color(0xFF1E293B),
                                    modifier = Modifier.weight(1f).height(8.dp).clip(CircleShape)
                                )
                                Text(
                                    text = "$progress / ${def.target}",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            when {
                                claimed -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(16.dp))
                                        Text("Reward Claimed", color = Color(0xFF34D399), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                complete -> {
                                    Button(
                                        enabled = !busy,
                                        onClick = {
                                            claimingId = def.id
                                            scope.launch {
                                                repo.claimMissionReward(
                                                    uid = currentUid,
                                                    displayName = currentName,
                                                    avatarBase64 = currentAvatarBase64,
                                                    missionId = def.id
                                                ).onSuccess { (_, gained) ->
                                                    Toast.makeText(context, "+$gained XP claimed!", Toast.LENGTH_SHORT).show()
                                                }.onFailure { err ->
                                                    Toast.makeText(context, err.localizedMessage ?: "Claim failed", Toast.LENGTH_SHORT).show()
                                                }
                                                claimingId = null
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B), contentColor = Color(0xFF0F172A)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("fps_mission_claim_${def.id}")
                                    ) {
                                        if (busy) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color(0xFF0F172A), strokeWidth = 2.dp)
                                        } else {
                                            Text("Claim +${def.xpReward} XP", fontWeight = FontWeight.ExtraBold)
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
}
