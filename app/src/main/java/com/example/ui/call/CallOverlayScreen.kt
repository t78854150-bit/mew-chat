package com.example.ui.call

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.call.RemoteParticipantState
import com.example.data.CallStatus
import com.example.data.CallType
import com.example.data.RoomMember
import com.example.ui.chat.MemberAvatar
import com.example.ui.theme.MewOnlineGreen
import com.example.ui.theme.str

@Composable
fun CallOverlayHost(
    callViewModel: CallViewModel
) {
    val context = LocalContext.current
    val activeCall by callViewModel.activeCall.collectAsStateWithLifecycle()
    val isMuted by callViewModel.isMuted.collectAsStateWithLifecycle()
    val isSpeakerOn by callViewModel.isSpeakerOn.collectAsStateWithLifecycle()
    val isCameraEnabled by callViewModel.isCameraEnabled.collectAsStateWithLifecycle()
    val callDurationSec by callViewModel.callDurationSec.collectAsStateWithLifecycle()
    val joinedChannel by callViewModel.joinedAgoraChannel.collectAsStateWithLifecycle()
    val remoteVideoUid by callViewModel.remoteVideoUid.collectAsStateWithLifecycle()
    val remoteVideoActive by callViewModel.remoteVideoActive.collectAsStateWithLifecycle()
    val remoteAudioMuted by callViewModel.remoteAudioMuted.collectAsStateWithLifecycle()
    val localSpeaking by callViewModel.localSpeaking.collectAsStateWithLifecycle()
    val remoteSpeaking by callViewModel.remoteSpeaking.collectAsStateWithLifecycle()
    val remoteParticipants by callViewModel.remoteParticipants.collectAsStateWithLifecycle()
    val groupMembersByUid by callViewModel.groupCallMembersByAgoraUid.collectAsStateWithLifecycle()
    val agoraError by callViewModel.agoraError.collectAsStateWithLifecycle()

    var isMinimized by remember(activeCall?.id) { mutableStateOf(false) }

    val acceptPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            callViewModel.acceptIncomingCall()
        }
    }

    val call = activeCall ?: return
    val isCaller = call.callerId == callViewModel.currentUserId
    val isGroup = call.isGroupCall()
    val status = call.resolvedStatus()
    val isVideo = call.resolvedType() == CallType.VIDEO
    val partnerName = when {
        isGroup -> call.groupName.ifBlank { "Group Call" }
        isCaller -> call.calleeName
        else -> call.callerName
    }
    val partnerAvatar = when {
        isGroup -> call.calleeAvatarBase64
        isCaller -> call.calleeAvatarBase64
        else -> call.callerAvatarBase64
    }
    val participantCount = remember(remoteParticipants.size, call.activeParticipantUids.size) {
        maxOf(remoteParticipants.size + 1, call.activeParticipantUids.size.coerceAtLeast(1))
    }

    val formattedTimer = remember(callDurationSec) {
        val m = callDurationSec / 60L
        val s = callDurationSec % 60L
        "%02d:%02d".format(m, s)
    }

    val statusText = when (status) {
        CallStatus.RINGING -> if (isCaller) {
            if (call.ringedAtMs > 0L) str("Ringing…", "রিং হচ্ছে…") else str("Calling…", "কল করা হচ্ছে…")
        } else {
            when {
                isGroup && isVideo -> str("${call.callerName} • Group video call", "${call.callerName} • গ্রুপ ভিডিও কল")
                isGroup -> str("${call.callerName} • Group voice call", "${call.callerName} • গ্রুপ ভয়েস কল")
                isVideo -> str("Incoming video call", "ভিডিও কল আসছে")
                else -> str("Incoming voice call", "ভয়েস কল আসছে")
            }
        }
        CallStatus.ACCEPTED -> when {
            isGroup && remoteParticipants.isNotEmpty() ->
                str("$participantCount in call • $formattedTimer", "$participantCount জন কলে • $formattedTimer")
            isGroup ->
                str("Waiting for members • $formattedTimer", "সদস্যদের অপেক্ষায় • $formattedTimer")
            remoteVideoUid != null || joinedChannel -> formattedTimer
            else -> str("Connecting…", "সংযোগ হচ্ছে…")
        }
        CallStatus.DECLINED -> str("Call declined", "কল কেটে দিয়েছে")
        CallStatus.ENDED -> str("Call ended", "কল শেষ হয়েছে")
        CallStatus.MISSED -> str("No answer", "উত্তর দেয়নি")
    }

    LaunchedEffect(status) {
        if (status != CallStatus.ACCEPTED && isMinimized) {
            isMinimized = false
        }
    }

    if (isMinimized && status == CallStatus.ACCEPTED) {
        Surface(
            color = Color(0xFF0F172A),
            contentColor = Color.White,
            shadowElevation = 10.dp,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .border(1.dp, Color(0xFF10B981).copy(alpha = 0.55f), RoundedCornerShape(24.dp))
                .clip(RoundedCornerShape(24.dp))
                .clickable { isMinimized = false }
                .testTag("call_minimized_pill")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MemberAvatar(
                    name = partnerName,
                    avatarBase64 = partnerAvatar,
                    sizeDp = 36,
                    onlineDot = true
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = partnerName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(if (isVideo) str("Video", "ভিডিও") else str("Voice", "ভয়েস"))
                            if (isGroup) append(" • $participantCount")
                            append(" • $formattedTimer")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MewOnlineGreen
                    )
                }
                IconButton(
                    onClick = { callViewModel.endOrCancelCall() },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFEF4444))
                        .testTag("call_minimized_end_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.CallEnd,
                        contentDescription = "End Call",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        return
    }

    BackHandler(enabled = true) {
        if (status == CallStatus.ACCEPTED) {
            isMinimized = true
        }
    }

    val backdrop = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF090D16),
            Color(0xFF171433),
            Color(0xFF0A1220)
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backdrop)
            .testTag("call_full_overlay")
    ) {
        val showSingleRemoteVideo = !isGroup && isVideo && remoteVideoUid != null && remoteVideoActive && status == CallStatus.ACCEPTED
        val showGroupGrid = isGroup && remoteParticipants.isNotEmpty() && status == CallStatus.ACCEPTED
        if (showSingleRemoteVideo) {
            val targetRemoteUid = remoteVideoUid!!
            key(call.id, targetRemoteUid) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            setZOrderOnTop(false)
                            setZOrderMediaOverlay(false)
                            callViewModel.agoraEngine.attachRemoteVideo(this, targetRemoteUid)
                        }
                    },
                    update = { view ->
                        callViewModel.agoraEngine.attachRemoteVideo(view, targetRemoteUid)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.55f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.72f)
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (status == CallStatus.ACCEPTED) {
                    IconButton(
                        onClick = { isMinimized = true },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .testTag("call_minimize_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Minimize call",
                            tint = Color.White
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }

                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.12f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = MewOnlineGreen,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isVideo) str("Mew Video • HD", "Mew ভিডিও • HD")
                            else str("Mew Voice • HD", "Mew ভয়েস • HD"),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (isVideo && isCameraEnabled && status != CallStatus.DECLINED && status != CallStatus.ENDED && status != CallStatus.MISSED) {
                    IconButton(
                        onClick = { callViewModel.switchCamera() },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .testTag("call_switch_camera_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cameraswitch,
                            contentDescription = "Switch camera",
                            tint = Color.White
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }
            }

            if (isVideo && isCameraEnabled && (isCaller || status == CallStatus.ACCEPTED) && !call.isTerminal()) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(width = 112.dp, height = 156.dp)
                            .border(1.5.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                    ) {
                        key(call.id, isCameraEnabled) {
                            AndroidView(
                                factory = { ctx ->
                                    SurfaceView(ctx).apply {
                                        setZOrderOnTop(true)
                                        setZOrderMediaOverlay(true)
                                        callViewModel.agoraEngine.attachLocalVideo(this)
                                    }
                                },
                                update = { view ->
                                    callViewModel.agoraEngine.attachLocalVideo(view)
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }

            if (showGroupGrid) {
                Spacer(modifier = Modifier.height(10.dp))
                GroupCallParticipantsGrid(
                    callId = call.id,
                    participants = remoteParticipants.values.toList(),
                    membersByUid = groupMembersByUid,
                    isVideoCall = isVideo,
                    onAttachVideo = { view, uid -> callViewModel.agoraEngine.attachRemoteVideo(view, uid) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                Spacer(modifier = Modifier.height(8.dp))
            } else {
                Spacer(modifier = Modifier.weight(1f))

                if (!showSingleRemoteVideo) {
                    PulsingCallerAvatar(
                        name = partnerName,
                        avatarBase64 = partnerAvatar,
                        isPulsing = status == CallStatus.RINGING || remoteSpeaking || localSpeaking
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }

            Text(
                text = partnerName,
                style = if (showGroupGrid) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = statusText,
                style = MaterialTheme.typography.titleMedium,
                color = if (status == CallStatus.ACCEPTED) MewOnlineGreen else Color.White.copy(alpha = 0.82f),
                fontWeight = FontWeight.Medium
            )

            if (!isGroup && remoteAudioMuted && status == CallStatus.ACCEPTED) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MicOff,
                            contentDescription = null,
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = str("$partnerName muted mic", "$partnerName মাইক মিউট করেছে"),
                            color = Color.White,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            AnimatedVisibility(visible = !agoraError.isNullOrBlank(), enter = fadeIn(), exit = fadeOut()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF7F1D1D).copy(alpha = 0.90f),
                    modifier = Modifier.padding(top = 12.dp)
                ) {
                    Text(
                        text = agoraError.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }

            if (!showGroupGrid) {
                Spacer(modifier = Modifier.weight(1f))
            } else {
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (!isCaller && status == CallStatus.RINGING) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 28.dp, start = 20.dp, end = 20.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(
                            onClick = { callViewModel.declineIncomingCall() },
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444))
                                .testTag("call_decline_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.CallEnd,
                                contentDescription = "Decline call",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = str("Decline", "কেটে দিন"),
                            color = Color.White.copy(alpha = 0.9f),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(
                            onClick = {
                                val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
                                if (isVideo) needed += Manifest.permission.CAMERA
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    needed += Manifest.permission.BLUETOOTH_CONNECT
                                }
                                val missing = needed.filter { perm ->
                                    ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
                                }
                                val micMissing = Manifest.permission.RECORD_AUDIO in missing
                                val camMissing = isVideo && Manifest.permission.CAMERA in missing
                                if (micMissing || camMissing) {
                                    acceptPermissionLauncher.launch(missing.toTypedArray())
                                } else {
                                    callViewModel.acceptIncomingCall()
                                }
                            },
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF10B981))
                                .testTag("call_accept_button")
                        ) {
                            Icon(
                                imageVector = if (isVideo) Icons.Default.Videocam else Icons.Default.Call,
                                contentDescription = "Accept call",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = str("Accept", "রিসিভ করুন"),
                            color = Color.White.copy(alpha = 0.9f),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(30.dp),
                    color = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 18.dp)
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(30.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CallControlButton(
                            icon = if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                            label = if (isMuted) str("Unmute", "আনমিউট") else str("Mute", "মিউট"),
                            active = isMuted,
                            contentDescription = "Toggle microphone",
                            tag = "call_mute_button",
                            onClick = { callViewModel.toggleMute() }
                        )

                        if (isVideo) {
                            CallControlButton(
                                icon = if (isCameraEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                                label = if (isCameraEnabled) str("Cam On", "ক্যামেরা") else str("Cam Off", "বন্ধ"),
                                active = !isCameraEnabled,
                                contentDescription = "Toggle camera",
                                tag = "call_camera_toggle_button",
                                onClick = { callViewModel.toggleCamera() }
                            )
                        }

                        CallControlButton(
                            icon = if (isSpeakerOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeDown,
                            label = str("Speaker", "স্পিকার"),
                            active = isSpeakerOn,
                            contentDescription = "Toggle speaker",
                            tag = "call_speaker_button",
                            onClick = { callViewModel.toggleSpeaker() }
                        )

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = { callViewModel.endOrCancelCall() },
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEF4444))
                                    .testTag("call_end_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CallEnd,
                                    contentDescription = "End Call",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = str("End", "শেষ"),
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallControlButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    contentDescription: String,
    tag: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(
                    if (active) Color.White else Color.White.copy(alpha = 0.16f)
                )
                .testTag(tag)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (active) Color(0xFF0F172A) else Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 11.sp
        )
    }
}

@Composable
private fun PulsingCallerAvatar(
    name: String,
    avatarBase64: String,
    isPulsing: Boolean
) {
    val transition = rememberInfiniteTransition(label = "call_pulse")
    val pulseScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (isPulsing) 1.24f else 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.42f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    Box(contentAlignment = Alignment.Center) {
        if (isPulsing) {
            Box(
                modifier = Modifier
                    .size(134.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(Color(0xFF7C3AED).copy(alpha = pulseAlpha))
            )
            Box(
                modifier = Modifier
                    .size(118.dp)
                    .scale((pulseScale + 1f) / 2f)
                    .clip(CircleShape)
                    .background(Color(0xFF0EA5E9).copy(alpha = pulseAlpha * 1.2f))
            )
        }
        Surface(
            shape = CircleShape,
            color = Color.White.copy(alpha = 0.12f),
            modifier = Modifier
                .size(106.dp)
                .border(2.5.dp, Color.White.copy(alpha = 0.45f), CircleShape)
        ) {
            Box(contentAlignment = Alignment.Center) {
                MemberAvatar(
                    name = name,
                    avatarBase64 = avatarBase64,
                    sizeDp = 98,
                    onlineDot = false
                )
            }
        }
    }
}

@Composable
private fun GroupCallParticipantsGrid(
    callId: String,
    participants: List<RemoteParticipantState>,
    membersByUid: Map<Int, RoomMember>,
    isVideoCall: Boolean,
    onAttachVideo: (SurfaceView, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val columns = if (participants.size <= 1) 1 else 2
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = modifier,
        contentPadding = PaddingValues(4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(participants, key = { it.uid }) { p ->
            val member = membersByUid[p.uid]
            val name = member?.displayName?.ifBlank { member.phoneLabel } ?: str("Member", "সদস্য")
            val avatar = member?.avatarBase64.orEmpty()
            val borderColor = if (p.speaking) MewOnlineGreen else Color.White.copy(alpha = 0.22f)
            val borderWidth = if (p.speaking) 2.5.dp else 1.dp

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.White.copy(alpha = 0.09f),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (participants.size == 1) 0.9f else 0.85f)
                    .border(borderWidth, borderColor, RoundedCornerShape(20.dp))
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (isVideoCall && p.videoActive) {
                        key(callId, p.uid) {
                            AndroidView(
                                factory = { ctx ->
                                    SurfaceView(ctx).apply {
                                        setZOrderOnTop(false)
                                        setZOrderMediaOverlay(false)
                                        onAttachVideo(this, p.uid)
                                    }
                                },
                                update = { view ->
                                    onAttachVideo(view, p.uid)
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            MemberAvatar(
                                name = name,
                                avatarBase64 = avatar,
                                sizeDp = 64,
                                onlineDot = p.speaking
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = name,
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.50f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = name,
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (p.audioMuted) {
                            Icon(
                                imageVector = Icons.Default.MicOff,
                                contentDescription = "Muted",
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
