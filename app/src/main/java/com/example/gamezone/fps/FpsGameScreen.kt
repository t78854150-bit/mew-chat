package com.example.gamezone.fps

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.opengl.GLSurfaceView
import android.view.MotionEvent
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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private fun Context.findActivity(): Activity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return null
}

@Composable
fun FpsGameScreen(
    roomId: String,
    matchSize: FpsMatchSize,
    localUid: String,
    localName: String,
    localTeam: FpsTeam,
    isOnline: Boolean,
    soundEnabled: Boolean,
    onToggleSound: () -> Unit,
    onMinimizeToChat: () -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val sound = remember { FpsSoundEngine() }
    val repo = remember(context) { FpsRepository(context.applicationContext) }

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
    val engine = remember(roomId, matchSize, localUid) {
        FpsGameEngine(
            localUid = localUid,
            localName = localName,
            localTeam = localTeam,
            matchSize = matchSize,
            isOnline = isOnline,
            isHost = !isOnline,
            sound = sound,
            onOnlineDamageEvent = { victimUid, dmg, killerName, headshot, weaponName ->
                if (isOnline) {
                    CoroutineScope(Dispatchers.IO).launch {
                        repo.applyDamageToRemotePlayer(
                            roomId = roomId,
                            victimUid = victimUid,
                            damage = dmg,
                            killerName = killerName,
                            killerTeam = localTeam,
                            headshot = headshot,
                            weaponName = weaponName
                        )
                    }
                }
            }
        )
    }

    // Online Firestore sync loop (observe room + push player packet ~6Hz for crisp low-latency play)
    LaunchedEffect(isOnline, roomId) {
        if (!isOnline) return@LaunchedEffect
        var initialized = false
        launch {
            repo.observeRoom(roomId).collect { doc ->
                if (doc == null) return@collect
                isHost = doc.hostUid == localUid
                if (!initialized) {
                    initialized = true
                    val teams = doc.memberUids.associateWith { doc.playerTeam(it) }
                    engine.setupInitialRoster(teams, doc.nameMap)
                }
                engine.applyRemoteRoomState(doc)
            }
        }
        while (isActive) {
            delay(165L)
            val me = engine.getLocalPlayerState() ?: continue
            repo.pushPlayerState(
                roomId = roomId,
                localState = me,
                extraBots = if (isHost) engine.getBotStatesForSync() else emptyMap(),
                alphaScore = if (isHost) engine.hudState.alphaScore else null,
                bravoScore = if (isHost) engine.hudState.bravoScore else null,
                finishedWinner = if (isHost && engine.hudState.matchFinished) engine.hudState.winnerTeam else null
            )
        }
    }

    var hud by remember { mutableStateOf(engine.hudState) }
    LaunchedEffect(engine) {
        while (isActive) {
            hud = engine.hudState
            delay(33L) // ~30Hz crisp HUD refresh
        }
    }

    var showPauseMenu by remember { mutableStateOf(false) }
    BackHandler { showPauseMenu = !showPauseMenu }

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

        // 2. Right-half 360° Touch Look/Aim Drag Surface
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (down.position.x < size.width * 0.36f) return@awaitEachGesture
                        var activeId = down.id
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

        // 4. Sniper Full-Screen Scope Overlay (AWM Standoff 2 / CS Style)
        if (hud.isScoped && hud.weapon.isFullScope && hud.alive) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val cx = w * 0.5f
                val cy = h * 0.5f
                val radius = h * 0.44f

                // Outer black scope mask with circular lens hole
                val outer = Path().apply {
                    addRect(androidx.compose.ui.geometry.Rect(0f, 0f, w, h))
                }
                val hole = Path().apply {
                    addOval(androidx.compose.ui.geometry.Rect(cx - radius, cy - radius, cx + radius, cy + radius))
                }
                drawPath(
                    path = Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, outer, hole),
                    color = Color.Black
                )
                // Lens glass rim
                drawCircle(Color(0xFF1E293B), radius, Offset(cx, cy), style = Stroke(width = 8f))
                drawCircle(Color(0xFF38BDF8).copy(alpha = 0.35f), radius - 4f, Offset(cx, cy), style = Stroke(width = 2f))
                // Fine tactical sniper crosshairs + mil-dots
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
            // Standard crisp CS / Standoff 2 dynamic Crosshair + Hit-Marker
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val gap = if (hud.isScoped) 5f else 11f
                val len = if (hud.isScoped) 10f else 14f
                val col = if (hud.isScoped) Color(0xFFEF4444) else Color(0xFF22C55E)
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

        // 6. Top-Left Mini-Map Radar
        FpsMiniMapRadar(
            hud = hud,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
                .size(92.dp)
        )

        // 7. Top-Center Team Scoreboard (Blue CT vs Amber T + Timer)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF0F172A).copy(alpha = 0.78f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp)
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("CT ${hud.alphaScore}", color = FpsTeam.ALPHA.color, fontSize = 16.sp, fontWeight = FontWeight.Black)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val m = hud.timeLeftSec / 60
                    val s = hud.timeLeftSec % 60
                    Text("%d:%02d".format(m, s), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    Text("FIRST TO ${hud.targetKills}", color = Color(0xFFCBD5E1), fontSize = 8.sp, fontWeight = FontWeight.Bold)
                }
                Text("${hud.bravoScore} T", color = FpsTeam.BRAVO.color, fontSize = 16.sp, fontWeight = FontWeight.Black)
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

        // 9. Left-Thumb Smooth Move Joystick
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 24.dp, bottom = 22.dp)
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

        // 10. Bottom-Center HP Bar + Weapon Switcher + Live Ammo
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
                    modifier = Modifier.width(120.dp).height(7.dp).clip(CircleShape)
                )
                Text(
                    text = if (hud.isReloading) "RELOAD…" else "${hud.ammoInMag}/${hud.weapon.magSize}",
                    color = Color(0xFFFDE047),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FpsWeapon.entries.forEach { wep ->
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

        // 11. Right-Side Tactical Action Buttons (Fire, Scope/ADS, Jump, Crouch, Reload)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 18.dp)
                .size(168.dp)
        ) {
            // Big FIRE Button (hold for continuous auto-fire!)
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

            // Scope / ADS Button
            Surface(
                shape = CircleShape,
                color = if (hud.isScoped) Color(0xFFF59E0B) else Color(0xFF0F172A).copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 8.dp, top = 4.dp)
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

            // Reload Button
            Surface(
                shape = CircleShape,
                color = Color(0xFF0F172A).copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 16.dp, top = 22.dp)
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
                    .padding(bottom = 14.dp, start = 4.dp)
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
                    .offset(x = (-54).dp, y = 26.dp)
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

        // 12. Respawn Overlay
        if (!hud.alive && !hud.matchFinished) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF0F172A).copy(alpha = 0.9f),
                    modifier = Modifier.border(1.5.dp, Color(0xFFEF4444), RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("ELIMINATED", color = Color(0xFFF87171), fontSize = 20.sp, fontWeight = FontWeight.Black)
                        Text("Respawning in ${hud.respawnSec}s…", color = Color.White, fontSize = 14.sp)
                    }
                }
            }
        }

        // 13. Pause / Exit Menu
        if (showPauseMenu) {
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
                        Text("Kills: ${hud.myKills} • Deaths: ${hud.myDeaths}", color = Color(0xFFFDE047), fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { showPauseMenu = false },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Resume", fontWeight = FontWeight.Bold)
                            }
                            if (isOnline) {
                                Button(
                                    onClick = { showPauseMenu = false; onMinimizeToChat() },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8), contentColor = Color(0xFF0F172A)),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Minimize to Chat", fontWeight = FontWeight.Bold)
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

        // 14. Victory / Match Scoreboard Overlay
        if (hud.matchFinished) {
            val won = hud.winnerTeam == hud.localTeam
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
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (won) "VICTORY!" else "DEFEAT",
                            color = if (won) Color(0xFFFDE047) else Color(0xFFF87171),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = "CT ${hud.alphaScore}  —  ${hud.bravoScore} T",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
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
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF0F172A).copy(alpha = 0.72f),
        modifier = modifier.border(1.2.dp, Color(0xFF38BDF8).copy(alpha = 0.5f), RoundedCornerShape(12.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
            val w = size.width
            val h = size.height
            val scale = w / (FpsMap.HALF_SIZE * 2f)
            fun toMap(wx: Float, wz: Float): Offset =
                Offset((wx + FpsMap.HALF_SIZE) * scale, (wz + FpsMap.HALF_SIZE) * scale)

            // Draw map cover blocks
            for (b in FpsMap.boxes) {
                val tl = toMap(b.minX, b.minZ)
                drawRect(
                    color = Color(0xFF94A3B8).copy(alpha = 0.55f),
                    topLeft = tl,
                    size = Size((b.w * scale).coerceAtLeast(1.5f), (b.d * scale).coerceAtLeast(1.5f))
                )
            }

            // Draw teammates (always) & enemies when close/visible
            for (p in hud.minimapPlayers) {
                if (!p.alive) continue
                val pt = toMap(p.x, p.z)
                val isAlly = p.team == hud.localTeam
                if (isAlly) {
                    drawCircle(Color(0xFF38BDF8), radius = 3.2f, center = pt)
                } else {
                    drawCircle(Color(0xFFF59E0B), radius = 3.0f, center = pt)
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
