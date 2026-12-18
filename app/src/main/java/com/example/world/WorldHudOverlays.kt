package com.example.world

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Chair
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FaceRetouchingNatural
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun WorldFloatingTagsOverlay(
    tagsFlow: StateFlow<List<ProjectedTagAnchor>>,
    modifier: Modifier = Modifier
) {
    val tags by tagsFlow.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val tagWidthDp = 180.dp
    val halfWidthPx = with(density) { (tagWidthDp / 2f).roundToPx() }
    val verticalLiftPx = with(density) { 46.dp.roundToPx() }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val hPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        tags.filter { it.visible }.forEach { tag ->
            val px = (tag.xNorm * wPx).roundToInt()
            val py = (tag.yNorm * hPx).roundToInt()
            Column(
                modifier = Modifier
                    .offset { IntOffset(px - halfWidthPx, py - verticalLiftPx) }
                    .width(tagWidthDp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (tag.emoteEmoji.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF0F172A).copy(alpha = 0.84f),
                        shadowElevation = 4.dp
                    ) {
                        Text(
                            text = tag.emoteEmoji,
                            fontSize = 18.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (tag.chatBubble.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.94f),
                        shadowElevation = 6.dp
                    ) {
                        Text(
                            text = tag.chatBubble,
                            color = Color(0xFF0F172A),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = if (tag.isSpeaking) Color(0xFF059669).copy(alpha = 0.92f)
                    else Color(0xFF0F172A).copy(alpha = 0.78f),
                    border = if (tag.isSpeaking) androidx.compose.foundation.BorderStroke(1.5.dp, Color(0xFF6EE7B7)) else null
                ) {
                    Text(
                        text = if (tag.isSpeaking) "🎙 ${tag.displayName}" else tag.displayName,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun WorldTopControlBar(
    worldTitle: String,
    playerCount: Int,
    starScore: Int,
    timeMode: WorldTimeMode,
    voiceEnabled: Boolean,
    syncNote: String?,
    isLandscape: Boolean,
    onBack: () -> Unit,
    onCycleTimeMode: () -> Unit,
    onSelectTimeMode: (WorldTimeMode) -> Unit,
    onToggleVoice: () -> Unit,
    onOpenAvatarStudio: () -> Unit,
    onOpenInviteSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (isLandscape) {
        // Wide 16:9 single-row HUD bar to keep the 3D park unobstructed
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0xFF0F172A).copy(alpha = 0.82f),
                modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("world_exit_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Exit Mew World",
                        tint = Color.White
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = Color(0xFF0F172A).copy(alpha = 0.82f),
                modifier = Modifier
                    .widthIn(min = 160.dp, max = 250.dp)
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = worldTitle,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "👥 $playerCount • ⭐ $starScore • ${syncNote ?: "Live"}",
                        color = Color(0xFFCBD5E1),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(WorldTimeMode.entries, key = { it.name }) { mode ->
                    TimeModeChip(
                        mode = mode,
                        selected = timeMode == mode,
                        onClick = { onSelectTimeMode(mode) }
                    )
                }

                item(key = "avatar_btn") {
                    WorldActionChip(
                        label = "Avatar",
                        icon = Icons.Default.FaceRetouchingNatural,
                        contentDescription = "Customize 3D Avatar",
                        containerColor = Color(0xFF7C3AED).copy(alpha = 0.92f),
                        testTag = "world_customize_avatar_button",
                        onClick = onOpenAvatarStudio
                    )
                }

                item(key = "invite_btn") {
                    WorldActionChip(
                        label = "Invite",
                        icon = Icons.Default.GroupAdd,
                        contentDescription = "Invite Friend to Mew World",
                        containerColor = Color(0xFF0EA5E9).copy(alpha = 0.92f),
                        testTag = "world_invite_friend_button",
                        onClick = onOpenInviteSheet
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = if (voiceEnabled) Color(0xFF059669).copy(alpha = 0.90f)
                else Color(0xFF0F172A).copy(alpha = 0.82f),
                modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            ) {
                IconButton(
                    onClick = onToggleVoice,
                    modifier = Modifier.testTag("world_voice_toggle_button")
                ) {
                    Icon(
                        imageVector = if (voiceEnabled) Icons.Default.Mic else Icons.Default.MicOff,
                        contentDescription = if (voiceEnabled) "Mute voice mic" else "Enable voice chat",
                        tint = Color.White
                    )
                }
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF0F172A).copy(alpha = 0.80f),
                    modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("world_exit_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Exit Mew World",
                            tint = Color.White
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color(0xFF0F172A).copy(alpha = 0.80f),
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = worldTitle,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "👥 $playerCount  •  ⭐ $starScore  •  ${syncNote ?: "Park Live"}",
                            color = Color(0xFFCBD5E1),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = when (timeMode) {
                        WorldTimeMode.DAY -> Color(0xFF0284C7).copy(alpha = 0.92f)
                        WorldTimeMode.SUNSET -> Color(0xFFEA580C).copy(alpha = 0.92f)
                        WorldTimeMode.NIGHT -> Color(0xFF0F172A).copy(alpha = 0.86f)
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(48.dp)
                        .clip(CircleShape)
                        .border(1.dp, Color(0xFFFDE047).copy(alpha = 0.55f), CircleShape)
                        .clickable(onClick = onCycleTimeMode)
                        .testTag("world_time_toggle_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = when (timeMode) {
                                WorldTimeMode.NIGHT -> Icons.Default.DarkMode
                                WorldTimeMode.SUNSET -> Icons.Default.WbTwilight
                                WorldTimeMode.DAY -> Icons.Default.WbSunny
                            },
                            contentDescription = "Switch Day, Sunset or Night lighting",
                            tint = Color(0xFFFDE047),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = timeMode.labelEn,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = if (voiceEnabled) Color(0xFF059669).copy(alpha = 0.90f)
                    else Color(0xFF0F172A).copy(alpha = 0.80f),
                    modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                ) {
                    IconButton(
                        onClick = onToggleVoice,
                        modifier = Modifier.testTag("world_voice_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (voiceEnabled) Icons.Default.Mic else Icons.Default.MicOff,
                            contentDescription = if (voiceEnabled) "Mute voice mic" else "Enable voice chat",
                            tint = Color.White
                        )
                    }
                }
            }

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "avatar_btn") {
                    WorldActionChip(
                        label = "Avatar",
                        icon = Icons.Default.FaceRetouchingNatural,
                        contentDescription = "Customize 3D Avatar",
                        containerColor = Color(0xFF7C3AED).copy(alpha = 0.92f),
                        testTag = "world_customize_avatar_button",
                        onClick = onOpenAvatarStudio
                    )
                }

                item(key = "invite_btn") {
                    WorldActionChip(
                        label = "Invite",
                        icon = Icons.Default.GroupAdd,
                        contentDescription = "Invite Friend to Mew World",
                        containerColor = Color(0xFF0EA5E9).copy(alpha = 0.92f),
                        testTag = "world_invite_friend_button",
                        onClick = onOpenInviteSheet
                    )
                }

                items(WorldTimeMode.entries, key = { it.name }) { mode ->
                    TimeModeChip(
                        mode = mode,
                        selected = timeMode == mode,
                        onClick = { onSelectTimeMode(mode) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WorldActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    containerColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .height(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun TimeModeChip(
    mode: WorldTimeMode,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (selected) Color(0xFFFDE047) else Color(0xFF0F172A).copy(alpha = 0.80f),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .height(48.dp)
            .clip(CircleShape)
            .border(
                1.dp,
                if (selected) Color.White else Color.White.copy(alpha = 0.20f),
                CircleShape
            )
            .clickable(onClick = onClick)
            .testTag("world_time_chip_${mode.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = when (mode) {
                    WorldTimeMode.DAY -> Icons.Default.WbSunny
                    WorldTimeMode.SUNSET -> Icons.Default.WbTwilight
                    WorldTimeMode.NIGHT -> Icons.Default.DarkMode
                },
                contentDescription = "${mode.labelEn} lighting",
                tint = if (selected) Color(0xFF0F172A) else Color(0xFFFDE047),
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = mode.labelEn,
                color = if (selected) Color(0xFF0F172A) else Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun VirtualJoystick(
    onMove: (Float, Float) -> Unit,
    outerDp: Dp = 104.dp,
    modifier: Modifier = Modifier
) {
    val knobDp = 44.dp
    val maxRadiusPx = with(LocalDensity.current) { ((outerDp - knobDp) * 0.5f).toPx() }
    var offX by remember { mutableFloatStateOf(0f) }
    var offY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .size(outerDp)
            .clip(CircleShape)
            .background(Color(0xFF0F172A).copy(alpha = 0.52f))
            .border(2.dp, Color.White.copy(alpha = 0.30f), CircleShape)
            .pointerInput(maxRadiusPx) {
                detectDragGestures(
                    onDragEnd = {
                        offX = 0f
                        offY = 0f
                        onMove(0f, 0f)
                    },
                    onDragCancel = {
                        offX = 0f
                        offY = 0f
                        onMove(0f, 0f)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        var nx = offX + dragAmount.x
                        var ny = offY + dragAmount.y
                        val dist = hypot(nx, ny)
                        if (dist > maxRadiusPx) {
                            nx = (nx / dist) * maxRadiusPx
                            ny = (ny / dist) * maxRadiusPx
                        }
                        offX = nx
                        offY = ny
                        onMove(nx / maxRadiusPx, ny / maxRadiusPx)
                    }
                )
            }
            .testTag("world_joystick"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(offX.roundToInt(), offY.roundToInt()) }
                .size(knobDp)
                .clip(CircleShape)
                .background(Color(0xFF7C3AED).copy(alpha = 0.88f))
                .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape)
        )
    }
}

@Composable
fun WorldBottomInteractionBar(
    chatInput: String,
    onChatInputChange: (String) -> Unit,
    onSendChat: () -> Unit,
    onEmote: (AvatarEmote) -> Unit,
    onJump: () -> Unit,
    nearbyPrompt: WorldPromptTarget?,
    isSeatedOnBenchOnly: Boolean,
    isLandscape: Boolean,
    onSitAtPrompt: (WorldPromptTarget) -> Unit,
    onStandUpBench: () -> Unit,
    onJoystickMove: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    if (isLandscape) {
        // 16:9 ergonomic gaming layout: Joystick left, Sit/Chat center-bottom, Emotes & Jump right
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            VirtualJoystick(
                onMove = onJoystickMove,
                outerDp = 96.dp
            )

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (nearbyPrompt != null) {
                    Button(
                        onClick = { onSitAtPrompt(nearbyPrompt) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("world_sit_prompt_button")
                    ) {
                        Icon(Icons.Default.Chair, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(nearbyPrompt.labelEn, fontWeight = FontWeight.Bold)
                    }
                } else if (isSeatedOnBenchOnly) {
                    Button(
                        onClick = onStandUpBench,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("world_stand_bench_button")
                    ) {
                        Text("Stand Up", fontWeight = FontWeight.Bold, color = Color.Black)
                    }
                }

                WorldChatComposerRow(
                    chatInput = chatInput,
                    onChatInputChange = onChatInputChange,
                    onSendChat = onSendChat,
                    modifier = Modifier.widthIn(max = 420.dp)
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val emotes = AvatarEmote.entries.filter { it != AvatarEmote.NONE }
                    emotes.forEach { emote ->
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF0F172A).copy(alpha = 0.80f),
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                                .clickable { onEmote(emote) }
                                .testTag("world_emote_${emote.name}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(emote.emoji, fontSize = 18.sp)
                            }
                        }
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color(0xFFF59E0B).copy(alpha = 0.92f),
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .border(2.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                        .clickable(onClick = onJump)
                        .testTag("world_jump_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "Jump",
                            tint = Color(0xFF0F172A),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (nearbyPrompt != null) {
                Button(
                    onClick = { onSitAtPrompt(nearbyPrompt) },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .height(50.dp)
                        .testTag("world_sit_prompt_button")
                ) {
                    Icon(Icons.Default.Chair, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(nearbyPrompt.labelEn, fontWeight = FontWeight.Bold)
                }
            } else if (isSeatedOnBenchOnly) {
                Button(
                    onClick = onStandUpBench,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .height(48.dp)
                        .testTag("world_stand_bench_button")
                ) {
                    Text("Stand Up", fontWeight = FontWeight.Bold, color = Color.Black)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                VirtualJoystick(onMove = onJoystickMove, outerDp = 112.dp)

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val emotes = AvatarEmote.entries.filter { it != AvatarEmote.NONE }
                        items(emotes, key = { it.name }) { emote ->
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF0F172A).copy(alpha = 0.80f),
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                                    .clickable { onEmote(emote) }
                                    .testTag("world_emote_${emote.name}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(emote.emoji, fontSize = 20.sp)
                                }
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color(0xFFF59E0B).copy(alpha = 0.92f),
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .border(2.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                            .clickable(onClick = onJump)
                            .testTag("world_jump_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = "Jump",
                                tint = Color(0xFF0F172A),
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }
            }

            WorldChatComposerRow(
                chatInput = chatInput,
                onChatInputChange = onChatInputChange,
                onSendChat = onSendChat
            )
        }
    }
}

@Composable
private fun WorldChatComposerRow(
    chatInput: String,
    onChatInputChange: (String) -> Unit,
    onSendChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = chatInput,
            onValueChange = { if (it.length <= 120) onChatInputChange(it) },
            placeholder = { Text("Say hi to park friends…", color = Color(0xFF94A3B8), fontSize = 13.sp) },
            singleLine = true,
            shape = CircleShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color(0xFF0F172A).copy(alpha = 0.85f),
                unfocusedContainerColor = Color(0xFF0F172A).copy(alpha = 0.78f),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = Color(0xFF7C3AED),
                unfocusedBorderColor = Color.White.copy(alpha = 0.25f)
            ),
            modifier = Modifier
                .weight(1f)
                .testTag("world_chat_input")
        )

        Surface(
            shape = CircleShape,
            color = if (chatInput.isNotBlank()) Color(0xFF7C3AED) else Color(0xFF1E293B),
            modifier = Modifier.size(50.dp)
        ) {
            IconButton(
                onClick = onSendChat,
                enabled = chatInput.isNotBlank(),
                modifier = Modifier.testTag("world_chat_send_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send park speech bubble",
                    tint = Color.White
                )
            }
        }
    }
}
