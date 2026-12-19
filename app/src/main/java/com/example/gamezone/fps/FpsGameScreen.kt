package com.example.gamezone.fps

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

private fun Context.findActivity(): Activity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return null
}

private fun triggerHaptic(context: Context, kind: FpsGameEngine.HapticKind, enabled: Boolean) {
    if (!enabled) return
    runCatching {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return
        if (!vibrator.hasVibrator()) return
        val (ms, amp) = when (kind) {
            FpsGameEngine.HapticKind.SHOOT -> 18L to 90
            FpsGameEngine.HapticKind.HIT -> 24L to 140
            FpsGameEngine.HapticKind.HEADSHOT -> 45L to 230
            FpsGameEngine.HapticKind.DAMAGE -> 65L to 200
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(ms, amp))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(ms)
        }
    }
}

@Composable
fun FpsGameScreen(
    roomId: String,
    matchSize: FpsMatchSize,
    localUid: String,
    localName: String,
    localAvatarBase64: String = "",
    localTeam: FpsTeam,
    initialBotDifficulty: BotDifficulty = BotDifficulty.NORMAL,
    initialGameMode: FpsGameMode = FpsGameMode.TDM,
    initialMapId: FpsMapId = FpsMapId.SANDSTONE,
    isOnline: Boolean,
    soundEnabled: Boolean,
    onToggleSound: () -> Unit,
    onMinimizeToChat: () -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activity = remember(context) { context.findActivity() }
    val sound = remember { FpsSoundEngine() }
    val repo = remember(context) { FpsRepository(context.applicationContext) }
    val settingsStore = remember(context) { FpsSettingsStore(context.applicationContext) }
    val fpsSettings by settingsStore.settingsFlow.collectAsStateWithLifecycle(initialValue = FpsSettings())
    val loadout by settingsStore.loadoutFlow.collectAsStateWithLifecycle(initialValue = FpsLoadout())
    val statsFlow = remember(localUid) {
        if (localUid.isNotBlank()) repo.observeMyStats(localUid) else kotlinx.coroutines.flow.flowOf(null)
    }
    val myStats by statsFlow.collectAsStateWithLifecycle(initialValue = null)
    val playerLevel = (myStats?.level ?: 1).coerceAtLeast(1)
    val latestVibration by rememberUpdatedState(fpsSettings.vibrationEnabled)
    val latestLeftHanded by rememberUpdatedState(fpsSettings.leftHanded)

    LaunchedEffect(soundEnabled) {
        sound.soundEnabled = soundEnabled
    }

    // Lock to 16:9 Landscape fullscreen while inside Strike Zone 3D & cleanly restore on exit
    DisposableEffect(activity) {
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val window = activity?.window
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if (window != null) {
            val ctrl = WindowCompat.getInsetsController(window, window.decorView)
            ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctrl.hide(WindowInsetsCompat.Type.systemBars())
        }
        sound.unlock()
        onDispose {
            activity?.requestedOrientation = prevOrientation
            if (window != null) {
                val ctrl = WindowCompat.getInsetsController(window, window.decorView)
                ctrl.show(WindowInsetsCompat.Type.systemBars())
            }
            sound.release()
        }
    }

    var isHost by remember { mutableStateOf(!isOnline) }
    var engineRef: FpsGameEngine? = null
    val engine = remember(roomId, matchSize, localUid, initialGameMode, initialMapId) {
        FpsGameEngine(
            localUid = localUid,
            localName = localName,
            localTeam = localTeam,
            matchSize = matchSize,
            isOnline = isOnline,
            isHost = !isOnline,
            initialBotDifficulty = initialBotDifficulty,
            initialGameMode = initialGameMode,
            initialMapId = initialMapId,
            initialPlayerLevel = playerLevel,
            initialLoadout = loadout,
            sound = sound,
            onOnlineDamageEvent = { victimUid, dmg, killerName, headshot, weaponName ->
                if (isOnline) {
                    CoroutineScope(Dispatchers.IO).launch {
                        repo.applyDamageToRemotePlayer(
                            roomId = roomId,
                            victimUid = victimUid,
                            damage = dmg,
                            killerName = killerName,
                            killerTeam = engineRef?.getLocalPlayerState()?.team ?: localTeam,
                            headshot = headshot,
                            weaponName = weaponName
                        )
                    }
                }
            },
            onOnlineGrenadeThrown = { csv ->
                if (isOnline) {
                    CoroutineScope(Dispatchers.IO).launch {
                        val me = engineRef?.getLocalPlayerState() ?: return@launch
                        repo.pushPlayerState(
                            roomId = roomId,
                            localState = me,
                            grenadeEvent = csv
                        )
                    }
                }
            },
            onHapticEvent = { kind ->
                triggerHaptic(context.applicationContext, kind, latestVibration)
            }
        )
    }
    engineRef = engine

    // Apply live DataStore settings and weapon loadout changes immediately
    LaunchedEffect(fpsSettings) {
        engine.settings = fpsSettings
    }
    LaunchedEffect(loadout, playerLevel) {
        engine.applyLoadoutAndLevel(loadout, playerLevel)
    }

    // Online Firestore sync loop with RTT ping measurement & automatic reconnect
    LaunchedEffect(isOnline, roomId) {
        if (!isOnline) {
            engine.connectionState = FpsConnectionState.LOCAL
            engine.pingMs = -1
            return@LaunchedEffect
        }
        var initialized = false
        var consecutiveFailures = 0
        var reconnectAttempt = 0
        var listenerJob: Job? = null

        fun startRoomListener() {
            listenerJob?.cancel()
            listenerJob = launch {
                repo.observeRoomWithStatus(roomId).collect { res ->
                    res.onSuccess { doc ->
                        if (doc == null) return@onSuccess
                        consecutiveFailures = 0
                        reconnectAttempt = 0
                        engine.reconnectAttempt = 0
                        engine.connectionState = FpsConnectionState.CONNECTED
                        val hostNow = doc.hostUid == localUid
                        isHost = hostNow
                        engine.isHost = hostNow
                        if (!initialized) {
                            initialized = true
                            val teams = doc.memberUids.associateWith { doc.playerTeam(it) }
                            engine.setupInitialRoster(teams, doc.nameMap)
                        }
                        engine.applyRemoteRoomState(doc)
                    }.onFailure {
                        consecutiveFailures++
                        reconnectAttempt++
                        engine.reconnectAttempt = reconnectAttempt
                        engine.connectionState = if (reconnectAttempt >= 4) {
                            FpsConnectionState.OFFLINE
                        } else {
                            FpsConnectionState.RECONNECTING
                        }
                    }
                }
            }
        }

        engine.connectionState = FpsConnectionState.CONNECTED
        startRoomListener()

        while (isActive) {
            val waitMs = if (engine.connectionState == FpsConnectionState.RECONNECTING || engine.connectionState == FpsConnectionState.OFFLINE) {
                (1500L * reconnectAttempt.coerceIn(1, 5)).coerceAtMost(8000L)
            } else {
                165L
            }
            delay(waitMs)
            val me = engine.getLocalPlayerState() ?: continue
            val t0 = SystemClock.elapsedRealtime()
            val pushRes = repo.pushPlayerState(
                roomId = roomId,
                localState = me,
                extraBots = if (isHost) engine.getBotStatesForSync() else emptyMap(),
                alphaScore = if (isHost) engine.hudState.alphaScore else null,
                bravoScore = if (isHost) engine.hudState.bravoScore else null,
                pickupMask = if (isHost) engine.encodePickupMask() else null,
                ctfState = if (isHost && engine.gameMode == FpsGameMode.CTF) engine.encodeCtfState() else null,
                finishedWinner = if (isHost && engine.hudState.matchFinished) engine.hudState.winnerTeam else null
            )
            val rtt = (SystemClock.elapsedRealtime() - t0).toInt().coerceIn(1, 999)
            pushRes.onSuccess {
                val wasDown = engine.connectionState != FpsConnectionState.CONNECTED
                consecutiveFailures = 0
                reconnectAttempt = 0
                engine.reconnectAttempt = 0
                engine.pingMs = rtt
                engine.connectionState = FpsConnectionState.CONNECTED
                if (wasDown) startRoomListener()
            }.onFailure {
                consecutiveFailures++
                if (consecutiveFailures >= 2) {
                    reconnectAttempt++
                    engine.reconnectAttempt = reconnectAttempt
                    engine.pingMs = -1
                    engine.connectionState = if (reconnectAttempt >= 4) {
                        FpsConnectionState.OFFLINE
                    } else {
                        FpsConnectionState.RECONNECTING
                    }
                    startRoomListener()
                }
            }
        }
    }

    var hud by remember { mutableStateOf(engine.hudState) }
    LaunchedEffect(engine) {
        while (isActive) {
            hud = engine.hudState
            delay(33L) // ~30Hz crisp HUD refresh
        }
    }

    // Persist XP, level, combat stats, and daily mission progress once per completed match
    var statsSaved by remember(roomId) { mutableStateOf(false) }
    var earnedXp by remember(roomId) { mutableStateOf<Int?>(null) }
    var updatedLevel by remember(roomId) { mutableStateOf<Int?>(null) }
    LaunchedEffect(hud.matchFinished) {
        if (hud.matchFinished && !statsSaved) {
            statsSaved = true
            val won = if (hud.gameMode.isFreeForAll) {
                hud.winnerUid == localUid
            } else {
                hud.winnerTeam == hud.localTeam
            }
            repo.saveMatchResultStats(
                uid = localUid,
                displayName = localName,
                avatarBase64 = localAvatarBase64,
                kills = hud.myKills,
                deaths = hud.myDeaths,
                headshots = hud.myHeadshots,
                shotsHit = hud.myShotsHit,
                won = won,
                bestStreak = hud.myBestStreak
            ).onSuccess { (stats, xpGain) ->
                earnedXp = xpGain
                updatedLevel = stats.level
            }
            repo.recordMatchMissions(
                uid = localUid,
                kills = hud.myKills,
                headshots = hud.myHeadshots,
                won = won
            )
        }
    }

    var showPauseMenu by remember { mutableStateOf(false) }
    var showSettingsOverlay by remember { mutableStateOf(false) }
    BackHandler {
        when {
            showSettingsOverlay -> showSettingsOverlay = false
            else -> showPauseMenu = !showPauseMenu
        }
    }

    // Joystick thumb state
    var joyDx by remember { mutableFloatStateOf(0f) }
    var joyDy by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Color(0xFF8AB9E6))) {
        val screenW = constraints.maxWidth.toFloat()
        val screenH = constraints.maxHeight.toFloat()

        // 1. Real OpenGL ES 3D FPS World Surface
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(2)
                    setRenderer(
                        FpsGlRenderer(
                            onFrameUpdate = { dt, w, h, vp -> engine.step(dt, w, h, vp) },
                            renderStateProvider = { engine.getRenderSnapshot() }
                        )
                    )
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                }
            }
        )

        // 2. Touch Look/Aim Drag Surface (flips side for left-handed layout)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val inLookZone = if (latestLeftHanded) {
                            down.position.x <= size.width * 0.64f
                        } else {
                            down.position.x >= size.width * 0.36f
                        }
                        if (!inLookZone) return@awaitEachGesture
                        val activeId = down.id
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == activeId } ?: break
                            if (!change.pressed) break
                            val delta = change.positionChange()
                            if (delta != Offset.Zero) {
                                engine.addLookDelta(delta.x, delta.y)
                                change.consume()
                            }
                        }
                    }
                }
        )

        // 3. 3D-Projected Floating Enemy HP Bars & Teammate Indicators
        hud.projectedTags.forEach { tag ->
            val px = (tag.screenX * screenW).roundToInt()
            val py = (tag.screenY * screenH).roundToInt()
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.offset { IntOffset(px - 36, py - 24) }
            ) {
                Text(
                    text = if (tag.isEnemy) "${tag.name} (${tag.distance.toInt()}m)" else "▼ ${tag.name}",
                    color = if (tag.isEnemy) Color(0xFFFEE2E2) else Color(0xFFBAE6FD),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
                if (tag.isEnemy) {
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.65f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth((tag.hp / 100f).coerceIn(0f, 1f))
                                .background(Color(0xFFEF4444))
                        )
                    }
                }
            }
        }

        // 4. Sniper Full-Screen Scope or Dynamic CS Crosshair + Hit-Marker + Directional Damage Arc
        if (hud.isScoped && hud.weapon.isFullScope && hud.alive) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val cx = w * 0.5f
                val cy = h * 0.5f
                val radius = h * 0.44f

                val outer = Path().apply { addRect(Rect(0f, 0f, w, h)) }
                val hole = Path().apply { addOval(Rect(cx - radius, cy - radius, cx + radius, cy + radius)) }
                drawPath(
                    path = Path.combine(PathOperation.Difference, outer, hole),
                    color = Color.Black
                )
                drawCircle(Color(0xFF1E293B), radius, Offset(cx, cy), style = Stroke(width = 8f))
                drawCircle(Color(0xFF38BDF8).copy(alpha = 0.35f), radius - 4f, Offset(cx, cy), style = Stroke(width = 2f))
                drawLine(Color.Black, Offset(cx - radius, cy), Offset(cx + radius, cy), strokeWidth = 2.2f)
                drawLine(Color.Black, Offset(cx, cy - radius), Offset(cx, cy + radius), strokeWidth = 2.2f)
                for (i in 1..4) {
                    val step = i * (radius * 0.16f)
                    drawLine(Color.Black, Offset(cx + step, cy - 6f), Offset(cx + step, cy + 6f), 2f)
                    drawLine(Color.Black, Offset(cx - step, cy - 6f), Offset(cx - step, cy + 6f), 2f)
                    drawLine(Color.Black, Offset(cx - 6f, cy + step), Offset(cx + 6f, cy + step), 2f)
                    drawLine(Color.Black, Offset(cx - 6f, cy - step), Offset(cx + 6f, cy - step), 2f)
                }
                drawCircle(Color(0xFFEF4444), 4.5f, Offset(cx, cy))
            }
        } else if (hud.alive) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val gap = if (hud.isScoped) 5f else 11f
                val len = if (hud.isScoped) 10f else 14f
                val col = if (hud.isScoped) Color(0xFFEF4444) else loadout.crosshairColor.color
                drawLine(col, Offset(cx - gap - len, cy), Offset(cx - gap, cy), 3.2f, StrokeCap.Round)
                drawLine(col, Offset(cx + gap, cy), Offset(cx + gap + len, cy), 3.2f, StrokeCap.Round)
                drawLine(col, Offset(cx, cy - gap - len), Offset(cx, cy - gap), 3.2f, StrokeCap.Round)
                drawLine(col, Offset(cx, cy + gap), Offset(cx, cy + gap + len), 3.2f, StrokeCap.Round)
                drawCircle(col, 2.5f, Offset(cx, cy))

                if (hud.hitMarkerAlpha > 0.05f) {
                    val hc = if (hud.hitMarkerHeadshot) Color(0xFFFDE047) else Color.White
                    val a = hud.hitMarkerAlpha.coerceIn(0f, 1f)
                    val d1 = 8f
                    val d2 = 22f
                    drawLine(hc.copy(alpha = a), Offset(cx - d2, cy - d2), Offset(cx - d1, cy - d1), 4f, StrokeCap.Round)
                    drawLine(hc.copy(alpha = a), Offset(cx + d2, cy - d2), Offset(cx + d1, cy - d1), 4f, StrokeCap.Round)
                    drawLine(hc.copy(alpha = a), Offset(cx - d2, cy + d2), Offset(cx - d1, cy + d1), 4f, StrokeCap.Round)
                    drawLine(hc.copy(alpha = a), Offset(cx + d2, cy + d2), Offset(cx + d1, cy + d1), 4f, StrokeCap.Round)
                }
            }
        }

        // Red directional damage arc pointing toward where incoming damage came from
        if (hud.damageIndicator.alpha > 0.04f && hud.alive) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val r = (size.height * 0.24f).coerceIn(68f, 130f)
                val sweep = 46f
                // 0 deg = front (-90 in Canvas arc coords), so offset by -90f
                val startAngle = hud.damageIndicator.relativeAngleDeg - 90f - (sweep * 0.5f)
                drawArc(
                    color = Color(0xFFEF4444).copy(alpha = hud.damageIndicator.alpha.coerceIn(0f, 0.92f)),
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = 10f, cap = StrokeCap.Round)
                )
            }
        }

        // 5. Damage Red Screen-Edge Vignette
        if (hud.damageFlashAlpha > 0.05f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color(0xFFDC2626).copy(alpha = hud.damageFlashAlpha * 0.45f))
                        )
                    )
            )
        }

        // 6. Top-Left Mini-Map Radar (Pickups + Pulsing UAV Sweep) + Optional FPS Counter
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FpsMiniMapRadar(
                hud = hud,
                modifier = Modifier.size(96.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (fpsSettings.showFps) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.58f),
                        modifier = Modifier.testTag("fps_counter_pill")
                    ) {
                        Text(
                            text = "${hud.fpsEstimate} FPS",
                            color = if (hud.fpsEstimate >= 45) Color(0xFF4ADE80) else Color(0xFFFDE047),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (isOnline) {
                    val pingColor = when {
                        hud.connectionState != FpsConnectionState.CONNECTED -> Color(0xFFF87171)
                        hud.pingMs < 0 -> Color(0xFF94A3B8)
                        hud.pingMs < 85 -> Color(0xFF4ADE80)
                        hud.pingMs < 150 -> Color(0xFFFDE047)
                        else -> Color(0xFFF87171)
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.62f),
                        modifier = Modifier.testTag("fps_ping_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = if (hud.connectionState == FpsConnectionState.CONNECTED) Icons.Default.Wifi else Icons.Default.WifiOff,
                                contentDescription = "Connection status",
                                tint = pingColor,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = when {
                                    hud.connectionState == FpsConnectionState.RECONNECTING -> "RETRY #${hud.reconnectAttempt}"
                                    hud.connectionState == FpsConnectionState.OFFLINE -> "OFFLINE"
                                    hud.pingMs > 0 -> "${hud.pingMs} ms"
                                    else -> "SYNC"
                                },
                                color = pingColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }

        // 7. Top-Center Team Scoreboard + UAV Banner + Pickup Toast
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF0F172A).copy(alpha = 0.78f),
                modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (hud.gameMode == FpsGameMode.TDM || hud.gameMode == FpsGameMode.CTF) {
                        Text("CT ${hud.alphaScore}", color = FpsTeam.ALPHA.color, fontSize = 16.sp, fontWeight = FontWeight.Black)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val m = hud.timeLeftSec / 60
                            val s = hud.timeLeftSec % 60
                            Text("%d:%02d".format(m, s), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                            Text(
                                text = if (hud.gameMode == FpsGameMode.CTF) "CAPTURES TO ${hud.targetKills}" else "FIRST TO ${hud.targetKills}",
                                color = if (hud.gameMode == FpsGameMode.CTF) Color(0xFFFDE047) else Color(0xFFCBD5E1),
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text("${hud.bravoScore} T", color = FpsTeam.BRAVO.color, fontSize = 16.sp, fontWeight = FontWeight.Black)
                    } else {
                        val leaderKills = hud.scoreboard.maxOfOrNull { it.kills } ?: 0
                        Text("YOU ${hud.myKills}", color = Color(0xFF4ADE80), fontSize = 15.sp, fontWeight = FontWeight.Black)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val m = hud.timeLeftSec / 60
                            val s = hud.timeLeftSec % 60
                            Text("%d:%02d".format(m, s), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                            val sub = if (hud.gameMode == FpsGameMode.GUN_GAME) {
                                "TIER ${hud.gunGameTier + 1}/${hud.gunGameMaxTier}"
                            } else {
                                "FFA • TOP $leaderKills/${hud.targetKills}"
                            }
                            Text(sub, color = Color(0xFFFDE047), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Text("TOP $leaderKills", color = Color(0xFFF59E0B), fontSize = 15.sp, fontWeight = FontWeight.Black)
                    }
                }
            }

            val curAlphaFlag = hud.alphaFlag
            val curBravoFlag = hud.bravoFlag
            if (hud.gameMode == FpsGameMode.CTF && curAlphaFlag != null && curBravoFlag != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("fps_ctf_status_row")
                ) {
                    val aState = when (curAlphaFlag.status) {
                        FpsFlagStatus.HOME -> "HOME"
                        FpsFlagStatus.CARRIED -> "TAKEN"
                        FpsFlagStatus.DROPPED -> "DROP"
                    }
                    val bState = when (curBravoFlag.status) {
                        FpsFlagStatus.HOME -> "HOME"
                        FpsFlagStatus.CARRIED -> "TAKEN"
                        FpsFlagStatus.DROPPED -> "DROP"
                    }
                    Surface(
                        shape = CircleShape,
                        color = FpsTeam.ALPHA.color.copy(alpha = 0.22f),
                        modifier = Modifier.border(1.dp, FpsTeam.ALPHA.color.copy(alpha = 0.8f), CircleShape)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.Flag, contentDescription = null, tint = FpsTeam.ALPHA.color, modifier = Modifier.size(11.dp))
                            Text("CT: $aState", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = FpsTeam.BRAVO.color.copy(alpha = 0.22f),
                        modifier = Modifier.border(1.dp, FpsTeam.BRAVO.color.copy(alpha = 0.8f), CircleShape)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.Flag, contentDescription = null, tint = FpsTeam.BRAVO.color, modifier = Modifier.size(11.dp))
                            Text("T: $bState", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }

            if (hud.flagBannerAlpha > 0.06f && hud.flagBannerText.isNotBlank()) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF1D4ED8).copy(alpha = hud.flagBannerAlpha.coerceIn(0f, 0.94f)),
                    modifier = Modifier
                        .border(1.dp, Color(0xFFFDE047), CircleShape)
                        .testTag("fps_ctf_flag_banner")
                ) {
                    Text(
                        text = hud.flagBannerText,
                        color = Color(0xFFFDE047),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
                    )
                }
            }

            if (isOnline && (hud.connectionState == FpsConnectionState.RECONNECTING || hud.connectionState == FpsConnectionState.OFFLINE)) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF991B1B).copy(alpha = 0.92f),
                    modifier = Modifier
                        .border(1.dp, Color(0xFFFCA5A5), CircleShape)
                        .testTag("fps_reconnecting_banner")
                ) {
                    Text(
                        text = if (hud.connectionState == FpsConnectionState.OFFLINE) {
                            "Connection lost — retrying…"
                        } else {
                            "Reconnecting to match (attempt ${hud.reconnectAttempt})…"
                        },
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
                    )
                }
            }

            if (hud.tierUpBannerAlpha > 0.06f && hud.tierUpBannerText.isNotBlank()) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF7C3AED).copy(alpha = hud.tierUpBannerAlpha.coerceIn(0f, 0.94f)),
                    modifier = Modifier.border(1.dp, Color(0xFFFDE047), CircleShape)
                ) {
                    Text(
                        text = hud.tierUpBannerText,
                        color = Color(0xFFFDE047),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
                    )
                }
            }

            if (hud.uavRemainingSec > 0f) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF0284C7).copy(alpha = 0.88f),
                    modifier = Modifier
                        .border(1.dp, Color(0xFFBAE6FD), CircleShape)
                        .testTag("fps_uav_active_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Radar, contentDescription = null, tint = Color(0xFFFDE047), modifier = Modifier.size(13.dp))
                        Text(
                            text = if (hud.uavBannerAlpha > 0.25f) "UAV ONLINE • ${hud.uavRemainingSec.toInt()}s" else "UAV ${hud.uavRemainingSec.toInt()}s",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            if (hud.pickupBannerAlpha > 0.08f && hud.pickupBannerText.isNotBlank()) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF065F46).copy(alpha = hud.pickupBannerAlpha.coerceIn(0f, 0.9f))
                ) {
                    Text(
                        text = hud.pickupBannerText,
                        color = Color(0xFFECFDF5),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
                    )
                }
            }
        }

        // 8. Top-Right Utility Controls + Kill Feed
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = onToggleSound,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.42f), CircleShape).testTag("fps_sound_toggle")
                ) {
                    Icon(
                        if (soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = "Toggle FPS Sound",
                        tint = if (soundEnabled) Color(0xFFFDE047) else Color(0xFF94A3B8),
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = { showPauseMenu = true },
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.42f), CircleShape).testTag("fps_pause_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Menu", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            hud.killFeed.forEach { kf ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.58f)
                ) {
                    Text(
                        text = "${kf.killerName} ${if (kf.headshot) "✦ " else "▸ "}${kf.weaponName} ▸ ${kf.victimName}",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        LaunchedEffect(hud.alive) {
            if (!hud.alive) {
                joyDx = 0f
                joyDy = 0f
                engine.moveForward = 0f
                engine.moveRight = 0f
                engine.firingHeld = false
            }
        }

        if (hud.alive) {
        // 9. Smooth Move Joystick (flips to BottomEnd in Left-Handed mode)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(if (fpsSettings.leftHanded) Alignment.BottomEnd else Alignment.BottomStart)
                .padding(horizontal = 24.dp, vertical = 22.dp)
                .size(124.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f))
                .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val center = Offset(size.width * 0.5f, size.height * 0.5f)
                        val maxR = size.width * 0.40f
                        fun updateJoy(pos: Offset) {
                            val rel = pos - center
                            val len = hypot(rel.x, rel.y)
                            val clamped = if (len > maxR && len > 0f) rel * (maxR / len) else rel
                            joyDx = clamped.x
                            joyDy = clamped.y
                            engine.moveRight = (clamped.x / maxR).coerceIn(-1f, 1f)
                            engine.moveForward = (-clamped.y / maxR).coerceIn(-1f, 1f)
                        }
                        updateJoy(down.position)
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                            updateJoy(ch.position)
                            ch.consume()
                        }
                        joyDx = 0f; joyDy = 0f
                        engine.moveForward = 0f; engine.moveRight = 0f
                    }
                }
                .testTag("fps_move_joystick")
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(joyDx.roundToInt(), joyDy.roundToInt()) }
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.72f))
                    .border(2.dp, Color(0xFF0F172A).copy(alpha = 0.3f), CircleShape)
            )
        }

        // 10. Bottom-Center HP Bar + Weapon Switcher + Live Ammo + Killstreak progress
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "HP ${hud.hp}",
                    color = if (hud.hp > 35) Color(0xFF4ADE80) else Color(0xFFF87171),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black
                )
                LinearProgressIndicator(
                    progress = { (hud.hp / 100f).coerceIn(0f, 1f) },
                    color = if (hud.hp > 35) Color(0xFF22C55E) else Color(0xFFEF4444),
                    trackColor = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier.width(116.dp).height(7.dp).clip(CircleShape)
                )
                Text(
                    text = when {
                        hud.weapon.isMelee -> "MELEE"
                        hud.isReloading -> "RELOAD…"
                        else -> "${hud.ammoInMag}/${hud.effectiveMagSize}"
                    },
                    color = Color(0xFFFDE047),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black
                )
            }
            if (hud.gameMode == FpsGameMode.GUN_GAME) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF7C3AED).copy(alpha = 0.85f),
                    modifier = Modifier
                        .height(40.dp)
                        .border(1.dp, Color(0xFFFDE047), RoundedCornerShape(10.dp))
                        .testTag("fps_gun_game_tier_pill")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                        Text(
                            text = "TIER ${hud.gunGameTier + 1}/${hud.gunGameMaxTier} • ${hud.weapon.label}",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    loadout.slotWeapons().forEach { wep ->
                        val selected = hud.weapon == wep
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) Color(0xFFF59E0B) else Color(0xFF0F172A).copy(alpha = 0.72f),
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    1.dp,
                                    if (selected) Color.White else Color.White.copy(alpha = 0.25f),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { engine.selectWeapon(wep) }
                                .testTag("fps_weapon_${wep.shortName.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                Text(
                                    text = wep.shortName,
                                    color = if (selected) Color(0xFF0F172A) else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 11. Tactical Action Buttons (Fire, Scope/ADS, Jump, Crouch, Reload, Frag Grenade)
        Box(
            modifier = Modifier
                .align(if (fpsSettings.leftHanded) Alignment.BottomStart else Alignment.BottomEnd)
                .padding(horizontal = 20.dp, vertical = 18.dp)
                .size(182.dp)
        ) {
            // Big FIRE Button
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(82.dp)
                    .clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Color(0xFFEF4444).copy(alpha = 0.92f), Color(0xFF991B1B).copy(alpha = 0.85f))))
                    .border(2.5.dp, Color(0xFFFECACA), CircleShape)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val d = awaitFirstDown()
                            engine.firingHeld = true
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == d.id } ?: break
                                if (!ch.pressed) break
                            }
                            engine.firingHeld = false
                        }
                    }
                    .testTag("fps_fire_button")
            ) {
                Text("FIRE", color = Color.White, fontWeight = FontWeight.Black, fontSize = 14.sp)
            }

            // Scope / ADS Button (hidden when holding Knife melee)
            if (!hud.weapon.isMelee) {
                Surface(
                    shape = CircleShape,
                    color = if (hud.isScoped) Color(0xFFF59E0B) else Color(0xFF0F172A).copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 6.dp, top = 6.dp)
                        .size(52.dp)
                        .border(1.5.dp, Color.White.copy(alpha = 0.65f), CircleShape)
                        .clickable { engine.toggleScope() }
                        .testTag("fps_scope_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.MyLocation,
                            contentDescription = "Scope / ADS",
                            tint = if (hud.isScoped) Color(0xFF0F172A) else Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            // Frag Grenade Throw Button with remaining count
            Surface(
                shape = CircleShape,
                color = if (hud.grenadesLeft > 0) Color(0xFF065F46).copy(alpha = 0.88f) else Color(0xFF1E293B).copy(alpha = 0.6f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(x = (-18).dp, y = 2.dp)
                    .size(48.dp)
                    .border(
                        1.2.dp,
                        if (hud.grenadesLeft > 0) Color(0xFF34D399) else Color(0xFF475569),
                        CircleShape
                    )
                    .clickable(enabled = hud.grenadesLeft > 0) { engine.requestThrowGrenade() }
                    .testTag("fps_grenade_button")
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(
                        Icons.Default.LocalFireDepartment,
                        contentDescription = "Throw Frag Grenade",
                        tint = if (hud.grenadesLeft > 0) Color(0xFFFDE047) else Color(0xFF64748B),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "x${hud.grenadesLeft}",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            // Reload Button
            Surface(
                shape = CircleShape,
                color = Color(0xFF0F172A).copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 6.dp, bottom = 24.dp)
                    .size(48.dp)
                    .border(1.2.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                    .clickable { engine.startReload() }
                    .testTag("fps_reload_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reload", tint = Color(0xFFFDE047), modifier = Modifier.size(22.dp))
                }
            }

            // Jump Button
            Surface(
                shape = CircleShape,
                color = Color(0xFF0F172A).copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 14.dp, start = 12.dp)
                    .size(50.dp)
                    .border(1.2.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                    .clickable { engine.requestJump() }
                    .testTag("fps_jump_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("JUMP", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            // Crouch Toggle
            Surface(
                shape = CircleShape,
                color = if (hud.isCrouching) Color(0xFF38BDF8) else Color(0xFF0F172A).copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = (-48).dp, y = 32.dp)
                    .size(48.dp)
                    .border(1.2.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                    .clickable { engine.toggleCrouch() }
                    .testTag("fps_crouch_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = if (hud.isCrouching) "LOW" else "DUCK",
                        color = if (hud.isCrouching) Color(0xFF0F172A) else Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
        }

        // 12. Death Recap + Respawn Countdown + Teammate Spectate Overlay
        if (!hud.alive && !hud.matchFinished) {
            val recap = hud.deathRecap
            val isSpectating = hud.spectatingUid != null
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (isSpectating) Color.Transparent else Color.Black.copy(alpha = 0.50f))
            ) {
                Surface(
                    shape = RoundedCornerShape(if (isSpectating) 16.dp else 20.dp),
                    color = Color(0xFF0F172A).copy(alpha = if (isSpectating) 0.86f else 0.94f),
                    modifier = Modifier
                        .align(if (isSpectating) Alignment.TopCenter else Alignment.Center)
                        .padding(top = if (isSpectating) 62.dp else 0.dp)
                        .widthIn(min = if (isSpectating) 240.dp else 270.dp, max = 380.dp)
                        .border(1.5.dp, Color(0xFFEF4444), RoundedCornerShape(if (isSpectating) 16.dp else 20.dp))
                        .testTag("fps_death_recap_card")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = if (isSpectating) 18.dp else 26.dp, vertical = if (isSpectating) 10.dp else 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (isSpectating) 3.dp else 6.dp)
                    ) {
                        Text(
                            text = "ELIMINATED",
                            color = Color(0xFFF87171),
                            fontSize = if (isSpectating) 15.sp else 20.sp,
                            fontWeight = FontWeight.Black
                        )
                        if (recap != null) {
                            Text(
                                text = "By ${recap.killerName} • ${if (recap.headshot) "${recap.weaponName} HS" else recap.weaponName}",
                                color = recap.killerTeam.color,
                                fontSize = if (isSpectating) 11.sp else 14.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Text(
                            text = "Respawning in ${hud.respawnSec}s…",
                            color = Color.White,
                            fontSize = if (isSpectating) 11.sp else 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (isSpectating) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF0F172A).copy(alpha = 0.88f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 18.dp)
                            .border(1.5.dp, Color(0xFF38BDF8), CircleShape)
                            .testTag("fps_spectate_bar")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            if (hud.canCycleSpectate) {
                                IconButton(
                                    onClick = { engine.cycleSpectate(-1) },
                                    modifier = Modifier.testTag("fps_spectate_prev")
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = "Previous Teammate",
                                        tint = Color(0xFF38BDF8)
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.width(12.dp))
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "SPECTATING ${hud.spectatingName.orEmpty().uppercase()}",
                                    color = Color(0xFFBAE6FD),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${hud.spectatingHp} HP",
                                    color = if (hud.spectatingHp > 35) Color(0xFF4ADE80) else Color(0xFFF87171),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (hud.canCycleSpectate) {
                                IconButton(
                                    onClick = { engine.cycleSpectate(1) },
                                    modifier = Modifier.testTag("fps_spectate_next")
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = "Next Teammate",
                                        tint = Color(0xFF38BDF8)
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.width(12.dp))
                            }
                        }
                    }
                }
            }
        }

        // 13. Pause / Exit Menu (now includes Settings button)
        if (showPauseMenu && !showSettingsOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color(0xFF111C32),
                    modifier = Modifier.border(1.5.dp, Color(0xFFF59E0B), RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Strike Zone 3D", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
                        Text(
                            text = "K: ${hud.myKills} • D: ${hud.myDeaths} • HS: ${hud.myHeadshots} • Streak: ${hud.myStreak}",
                            color = Color(0xFFFDE047),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { showPauseMenu = false },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Resume", fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = { showSettingsOverlay = true },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8), contentColor = Color(0xFF0F172A)),
                                modifier = Modifier.height(48.dp).testTag("fps_open_settings_button")
                            ) {
                                Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Settings", fontWeight = FontWeight.Bold)
                            }
                            if (isOnline) {
                                Button(
                                    onClick = { showPauseMenu = false; onMinimizeToChat() },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6366F1)),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Chat", fontWeight = FontWeight.Bold)
                                }
                            }
                            Button(
                                onClick = { showPauseMenu = false; onExit() },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Exit", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // 13b. Live DataStore-Backed FPS Settings Overlay
        if (showSettingsOverlay) {
            FpsSettingsOverlay(
                settings = fpsSettings,
                onUpdate = { next ->
                    engine.settings = next
                    scope.launch { settingsStore.save(next) }
                },
                onResetDefaults = {
                    val defaults = FpsSettings()
                    engine.settings = defaults
                    scope.launch { settingsStore.save(defaults) }
                },
                onClose = { showSettingsOverlay = false }
            )
        }

        // 14. Victory / Match Scoreboard Overlay + XP Earned & Level Badge
        if (hud.matchFinished) {
            val won = if (hud.gameMode.isFreeForAll) {
                hud.winnerUid == localUid
            } else {
                hud.winnerTeam == hud.localTeam
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF0F172A),
                    modifier = Modifier
                        .widthIn(min = 380.dp, max = 560.dp)
                        .border(2.dp, if (won) Color(0xFFFDE047) else Color(0xFFEF4444), RoundedCornerShape(24.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (won) "VICTORY!" else "DEFEAT",
                            color = if (won) Color(0xFFFDE047) else Color(0xFFF87171),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = if (hud.gameMode.isFreeForAll) {
                                "${hud.gameMode.label} • Winner: ${hud.winnerName.ifBlank { "Top Player" }}"
                            } else {
                                "CT ${hud.alphaScore}  —  ${hud.bravoScore} T"
                            },
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        if (earnedXp != null) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFFF59E0B).copy(alpha = 0.2f),
                                modifier = Modifier.border(1.dp, Color(0xFFFDE047), CircleShape)
                            ) {
                                Text(
                                    text = "+${earnedXp} XP Earned" + (updatedLevel?.let { "  •  LVL $it" } ?: ""),
                                    color = Color(0xFFFDE047),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                            hud.scoreboard.take(8).forEach { p ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(p.team.color.copy(alpha = 0.14f))
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("${p.team.shortLabel} • ${p.name}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text("${p.kills} K / ${p.deaths} D", color = Color(0xFFFDE68A), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = onExit,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B), contentColor = Color(0xFF0F172A)),
                            modifier = Modifier.height(48.dp).testTag("fps_victory_exit_button")
                        ) {
                            Text("Back to Game Zone", fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FpsMiniMapRadar(hud: FpsHudState, modifier: Modifier = Modifier) {
    val uavActive = hud.uavRemainingSec > 0f
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF0F172A).copy(alpha = 0.78f),
        modifier = modifier.border(
            width = if (uavActive) 1.8.dp else 1.2.dp,
            color = if (uavActive) Color(0xFFFDE047) else Color(0xFF38BDF8).copy(alpha = 0.5f),
            shape = RoundedCornerShape(12.dp)
        )
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
            val w = size.width
            val scale = w / (FpsMap.HALF_SIZE * 2f)
            fun toMap(wx: Float, wz: Float): Offset =
                Offset((wx + FpsMap.HALF_SIZE) * scale, (wz + FpsMap.HALF_SIZE) * scale)

            // Pulsing radar sweep rings during UAV killstreak
            if (uavActive) {
                val pulse = ((System.currentTimeMillis() % 1100L) / 1100f)
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                drawCircle(
                    color = Color(0xFFFDE047).copy(alpha = (1f - pulse) * 0.5f),
                    radius = (size.width * 0.55f) * pulse,
                    center = center,
                    style = Stroke(width = 1.8f)
                )
            }

            // Draw map cover blocks
            for (b in FpsMap.boxes) {
                val tl = toMap(b.minX, b.minZ)
                drawRect(
                    color = Color(0xFF94A3B8).copy(alpha = 0.55f),
                    topLeft = tl,
                    size = Size((b.w * scale).coerceAtLeast(1.5f), (b.d * scale).coerceAtLeast(1.5f))
                )
            }

            // Draw available health (+) and ammo (square) pickups
            for (pk in hud.minimapPickups) {
                if (!pk.available) continue
                val pt = toMap(pk.spot.x, pk.spot.z)
                if (pk.spot.type == FpsPickupType.HEALTH) {
                    drawLine(Color(0xFF4ADE80), Offset(pt.x - 2.6f, pt.y), Offset(pt.x + 2.6f, pt.y), 1.8f)
                    drawLine(Color(0xFF4ADE80), Offset(pt.x, pt.y - 2.6f), Offset(pt.x, pt.y + 2.6f), 1.8f)
                } else {
                    drawRect(Color(0xFFFDE047), topLeft = Offset(pt.x - 2f, pt.y - 2f), size = Size(4f, 4f))
                }
            }

            // Draw Capture the Flag markers as crisp diamonds when in CTF mode
            if (hud.gameMode == FpsGameMode.CTF) {
                val flags = listOfNotNull(hud.alphaFlag, hud.bravoFlag)
                for (flag in flags) {
                    val fp = toMap(flag.x, flag.z)
                    val dPath = Path().apply {
                        moveTo(fp.x, fp.y - 5.2f)
                        lineTo(fp.x + 4.4f, fp.y)
                        lineTo(fp.x, fp.y + 5.2f)
                        lineTo(fp.x - 4.4f, fp.y)
                        close()
                    }
                    drawPath(dPath, flag.team.color)
                    drawPath(dPath, Color.White, style = Stroke(width = 1.2f))
                }
            }

            // Draw teammates always; draw all enemies loudly when UAV is active
            for (p in hud.minimapPlayers) {
                if (!p.alive) continue
                val pt = toMap(p.x, p.z)
                val isAlly = !hud.gameMode.isFreeForAll && p.team == hud.localTeam
                if (isAlly) {
                    drawCircle(Color(0xFF38BDF8), radius = 3.2f, center = pt)
                } else if (uavActive) {
                    drawCircle(Color(0xFFEF4444).copy(alpha = 0.45f), radius = 5.4f, center = pt)
                    drawCircle(Color(0xFFEF4444), radius = 3.1f, center = pt)
                } else {
                    drawCircle(Color(0xFFF59E0B), radius = 2.8f, center = pt)
                }
            }

            // Local player directional chevron
            val mePt = toMap(hud.localX, hud.localZ)
            rotate(degrees = hud.localYawDeg, pivot = mePt) {
                val path = Path().apply {
                    moveTo(mePt.x, mePt.y - 6f)
                    lineTo(mePt.x - 4.2f, mePt.y + 4.5f)
                    lineTo(mePt.x + 4.2f, mePt.y + 4.5f)
                    close()
                }
                drawPath(path, Color(0xFF4ADE80))
            }
        }
    }
}
