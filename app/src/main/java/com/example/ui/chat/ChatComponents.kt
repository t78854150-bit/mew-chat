package com.example.ui.chat

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LooksOne
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.example.data.ChatMessage
import com.example.data.MessageType
import com.example.data.PollData
import com.example.data.RoomMember
import com.example.gamezone.LudoInviteCodec
import com.example.gamezone.LudoInvitePayload
import com.example.gamezone.fps.FpsInviteCodec
import com.example.gamezone.fps.FpsInvitePayload
import com.example.gamezone.fps.VectorStrikeZoneIcon
import com.example.gamezone.VectorMiniLudoBoardBadge
import com.example.media.LinkPreviewData
import com.example.media.LinkUtils
import com.example.media.MediaUtils
import com.example.notifications.NotificationHelper
import com.example.ui.theme.LocalMewThemeExtras
import com.example.ui.theme.MewOnlineGreen
import com.example.ui.theme.MewQuestionAmber
import com.example.ui.theme.MewReadTickBlue
import com.example.ui.theme.MewUrgentRed
import com.example.ui.theme.str
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun MemberAvatar(
    name: String,
    avatarBase64: String,
    sizeDp: Int = 42,
    onlineDot: Boolean = false
) {
    val bmp: Bitmap? = remember(avatarBase64) { MediaUtils.decodeBase64Bitmap(avatarBase64) }
    val extras = LocalMewThemeExtras.current
    val defaultCircleColor = if (extras.style.isDark) Color(0xFF53636C) else Color(0xFFBCC7CE)
    val defaultIconTint = if (extras.style.isDark) Color(0xFFCFD8DC) else Color(0xFFFFFFFF)

    Box(modifier = Modifier.size(sizeDp.dp)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(defaultCircleColor)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "$name photo",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = "$name default profile photo",
                    tint = defaultIconTint,
                    modifier = Modifier
                        .size((sizeDp * 0.66f).dp)
                        .offset(y = (sizeDp * 0.06f).dp)
                )
            }
        }
        if (onlineDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(MewOnlineGreen)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
    }
}

@Composable
fun TypingIndicatorBubble(
    partnerName: String,
    partnerAvatarBase64: String
) {
    val extras = LocalMewThemeExtras.current
    val transition = rememberInfiniteTransition(label = "typing_dots")
    val dot1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = -6f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot1"
    )
    val dot2 by transition.animateFloat(
        initialValue = 0f,
        targetValue = -6f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, delayMillis = 140, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot2"
    )
    val dot3 by transition.animateFloat(
        initialValue = 0f,
        targetValue = -6f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, delayMillis = 280, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot3"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("partner_typing_bubble"),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MemberAvatar(
            name = partnerName,
            avatarBase64 = partnerAvatarBase64,
            sizeDp = 28,
            onlineDot = false
        )
        Surface(
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 6.dp),
            color = extras.bubbleTheirsBg,
            modifier = Modifier.border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 6.dp)
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(dot1, dot2, dot3).forEach { yOffset ->
                    Box(
                        modifier = Modifier
                            .offset(y = yOffset.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f))
                    )
                }
            }
        }
    }
}

@Composable
fun VoiceRecordingBar(
    elapsedMs: Long,
    isPaused: Boolean,
    amplitudes: List<Float>,
    onDiscard: () -> Unit,
    onTogglePause: () -> Unit,
    onSend: () -> Unit
) {
    val barColor = MaterialTheme.colorScheme.onSurfaceVariant
    val activeRed = MewUrgentRed

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
            .testTag("voice_recording_bar"),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top row: elapsed timer + live animated waveform
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (isPaused) MewQuestionAmber else activeRed)
                    )
                    Text(
                        text = formatRecordingTimer(elapsedMs),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // Live waveform bars
                val bars = remember(amplitudes) {
                    if (amplitudes.isEmpty()) List(20) { 0.16f } else amplitudes.takeLast(24)
                }
                Canvas(
                    modifier = Modifier
                        .width(140.dp)
                        .height(28.dp)
                ) {
                    val count = bars.size.coerceAtLeast(1)
                    val step = size.width / count
                    val barW = (step * 0.55f).coerceAtLeast(3f)
                    bars.forEachIndexed { idx, amp ->
                        val h = (size.height * amp.coerceIn(0.15f, 1f)).coerceAtLeast(4f)
                        val x = idx * step + (step - barW) / 2f
                        val y = (size.height - h) / 2f
                        drawRoundRect(
                            color = if (isPaused) barColor.copy(alpha = 0.45f) else barColor,
                            topLeft = Offset(x, y),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }
            }

            // Bottom row: Trash (Discard) | Pause/Resume Pill | Green Send
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(activeRed.copy(alpha = 0.14f))
                        .clickable(onClick = onDiscard)
                        .testTag("voice_record_discard_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Discard voice recording",
                        tint = activeRed,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                        .height(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onTogglePause)
                        .testTag("voice_record_pause_resume_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (isPaused) Icons.Default.Mic else Icons.Default.Pause,
                            contentDescription = if (isPaused) "Resume recording" else "Pause recording",
                            tint = if (isPaused) activeRed else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isPaused) "Resume" else "Pause",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MewOnlineGreen)
                        .clickable(onClick = onSend)
                        .testTag("voice_record_send_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send voice message",
                        tint = Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}


@Composable
fun PinnedMessageBar(
    message: ChatMessage,
    onJump: () -> Unit,
    onUnpin: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onJump)
            .testTag("pinned_message_bar"),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.PushPin,
                contentDescription = "Pinned message",
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Pinned message",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
                Text(
                    text = message.previewText(),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onUnpin,
                modifier = Modifier.testTag("unpin_bar_button")
            ) {
                Icon(Icons.Default.Close, contentDescription = "Unpin message", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun ComposerLinkPreviewBanner(
    preview: LinkPreviewData?,
    isLoading: Boolean,
    loadingUrl: String?,
    onDismiss: () -> Unit
) {
    val visible = preview != null || (isLoading && !loadingUrl.isNullOrBlank())
    AnimatedVisibility(visible = visible) {
        val domainLabel = preview?.domain
            ?: loadingUrl?.let { LinkUtils.extractCleanDomain(it) }.orEmpty()
        val thumbBmp = remember(preview?.thumbBase64) {
            preview?.thumbBase64?.takeIf { it.isNotBlank() }?.let { MediaUtils.decodeBase64Bitmap(it) }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                    RoundedCornerShape(16.dp)
                )
                .testTag("composer_link_preview_banner"),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            tonalElevation = 4.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumbBmp != null) {
                        Image(
                            bitmap = thumbBmp.asImageBitmap(),
                            contentDescription = "Link preview thumbnail",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                        if (preview?.isVideo == true) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.56f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(4.dp)
                                    .size(14.dp)
                            )
                        }
                    } else if (isLoading && preview == null) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = if (preview?.isVideo == true) Icons.Default.PlayArrow else Icons.Default.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = preview?.title?.ifBlank { domainLabel }
                            ?: "Loading link preview…",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (domainLabel.isNotBlank()) {
                        Text(
                            text = domainLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("composer_link_preview_dismiss")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Remove link preview",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatLinkPreviewCard(
    preview: LinkPreviewData,
    isMine: Boolean,
    onClick: () -> Unit
) {
    val thumbBmp = remember(preview.thumbBase64) {
        preview.thumbBase64.takeIf { it.isNotBlank() }?.let { MediaUtils.decodeBase64Bitmap(it) }
    }
    val cardBg = if (isMine) {
        Color.Black.copy(alpha = 0.22f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f)
    }
    val titleColor = if (isMine) Color.White else MaterialTheme.colorScheme.onSurface
    val subColor = if (isMine) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(cardBg)
            .clickable(onClick = onClick)
            .testTag("chat_link_preview_card")
    ) {
        if (thumbBmp != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(166.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = thumbBmp.asImageBitmap(),
                    contentDescription = preview.title.ifBlank { "Shared link thumbnail" },
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                if (preview.isVideo) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.56f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Open video",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }
        } else if (preview.isVideo) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = if (isMine) 0.16f else 0.08f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (isMine) Color.White.copy(alpha = 0.22f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = if (isMine) Color.White else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "Video / Reel",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (preview.title.isNotBlank()) {
                Text(
                    text = preview.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (preview.description.isNotBlank()) {
                Text(
                    text = preview.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = subColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (preview.domain.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = null,
                        tint = titleColor.copy(alpha = 0.88f),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = preview.domain,
                        style = MaterialTheme.typography.labelMedium,
                        color = titleColor.copy(alpha = 0.92f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private val MENTION_REGEX = Regex("@[A-Za-z0-9_\\-]+")

@Composable
private fun LinkifiedMessageText(
    text: String,
    primaryColor: Color,
    linkColor: Color,
    mentionColor: Color,
    onOpenLink: (String) -> Unit
) {
    val spans = remember(text) { LinkUtils.extractUrlsWithRanges(text) }
    val mentionMatches = remember(text) { MENTION_REGEX.findAll(text).map { it.range }.toList() }
    if (spans.isEmpty() && mentionMatches.isEmpty()) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = primaryColor
        )
        return
    }

    val annotated = remember(text, spans, mentionMatches, linkColor, mentionColor) {
        buildAnnotatedString {
            append(text)
            mentionMatches.forEach { range ->
                addStyle(
                    style = SpanStyle(
                        color = mentionColor,
                        fontWeight = FontWeight.Bold
                    ),
                    start = range.first,
                    end = range.last + 1
                )
            }
            spans.forEach { span ->
                addLink(
                    clickable = LinkAnnotation.Clickable(
                        tag = "url",
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline,
                                fontWeight = FontWeight.Medium
                            )
                        ),
                        linkInteractionListener = {
                            onOpenLink(span.normalizedUrl)
                        }
                    ),
                    start = span.start,
                    end = span.endExclusive
                )
            }
        }
    }

    Text(
        text = annotated,
        style = MaterialTheme.typography.bodyLarge.copy(color = primaryColor)
    )
}

private val GROUP_NAME_PALETTE = listOf(
    Color(0xFF0284C7),
    Color(0xFF0D9488),
    Color(0xFF7C3AED),
    Color(0xFFD97706),
    Color(0xFFDC2626),
    Color(0xFF059669),
    Color(0xFFDB2777)
)

private fun senderAccentColor(uid: String): Color =
    GROUP_NAME_PALETTE[abs(uid.hashCode()) % GROUP_NAME_PALETTE.size]

@Composable
fun SystemEventPill(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
            tonalElevation = 1.dp
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun MessageBubbleRow(
    message: ChatMessage,
    isMine: Boolean,
    partnerMember: RoomMember?,
    myName: String,
    myAvatarBase64: String = "",
    partnerName: String,
    currentUid: String,
    repliedMessage: ChatMessage?,
    aiOutput: String?,
    isAiBusy: Boolean,
    activeAudioId: String?,
    isPlayingAudio: Boolean,
    audioProgress: Float,
    audioPositionMs: Long,
    audioSpeed: Float,
    isHighlighted: Boolean,
    fallbackLinkPreview: LinkPreviewData? = null,
    isGroup: Boolean = false,
    membersMap: Map<String, RoomMember> = emptyMap(),
    isSenderAdmin: Boolean = false,
    isGroupAdmin: Boolean = false,
    onLongPress: () -> Unit,
    onSwipeReply: () -> Unit,
    onJumpToReply: (String) -> Unit,
    onToggleReaction: (String) -> Unit,
    onImageClick: (base64: String, caption: String) -> Unit,
    onOpenViewOncePhoto: (ChatMessage) -> Unit = {},
    onOpenLink: (url: String, isVideoHint: Boolean) -> Unit = { _, _ -> },
    onPlayAudio: () -> Unit,
    onSeekAudio: (Float) -> Unit,
    onCycleAudioSpeed: () -> Unit,
    onTranscribeAudio: () -> Unit,
    onVotePoll: (Int, Boolean) -> Unit = { _, _ -> },
    onClosePoll: () -> Unit = {},
    onJoinLudo: (String, Int) -> Unit = { _, _ -> },
    onJoinFps: (String, Int) -> Unit = { _, _ -> }
) {
    if (!message.deleted && message.resolvedType() == MessageType.SYSTEM) {
        SystemEventPill(message.text)
        return
    }

    val extras = LocalMewThemeExtras.current
    val accent = MaterialTheme.colorScheme.primary
    val scope = rememberCoroutineScope()
    val offsetX = remember(message.id) { Animatable(0f) }
    val triggerPx = with(LocalDensity.current) { 52.dp.toPx() }
    val senderMember = if (isGroup) membersMap[message.senderId] else partnerMember
    val senderDisplayName = senderMember?.displayName?.ifBlank { senderMember.phoneLabel }
        ?: if (isGroup) "Member" else partnerName

    val imageBitmap = remember(message.mediaPayload, message.type, message.mediaDurationMs) {
        if (message.resolvedType() == MessageType.IMAGE && !message.deleted && !message.isViewOncePhoto()) {
            MediaUtils.decodeBase64Bitmap(message.mediaPayload)
        } else null
    }
    val linkPreview = remember(message.mediaPayload, fallbackLinkPreview, message.type, message.deleted) {
        if (message.resolvedType() == MessageType.TEXT && !message.deleted) {
            LinkPreviewData.fromJson(message.mediaPayload) ?: fallbackLinkPreview
        } else null
    }
    val firstUrl = remember(message.text, message.type, message.deleted) {
        if (message.resolvedType() == MessageType.TEXT && !message.deleted) {
            LinkUtils.extractFirstUrl(message.text)
        } else null
    }
    val ludoInvite = remember(message.text, message.type, message.deleted) {
        if (message.resolvedType() == MessageType.TEXT && !message.deleted) {
            LudoInviteCodec.parse(message.text)
        } else null
    }
    val fpsInvite = remember(message.text, message.type, message.deleted) {
        if (message.resolvedType() == MessageType.TEXT && !message.deleted) {
            FpsInviteCodec.parse(message.text)
        } else null
    }

    val isUrgent = !isMine && !message.deleted && message.resolvedType() == MessageType.TEXT &&
        NotificationHelper.URGENT_REGEX.containsMatchIn(message.text)
    val isQuestion = !isMine && !message.deleted && !isUrgent && message.resolvedType() == MessageType.TEXT &&
        NotificationHelper.QUESTION_REGEX.containsMatchIn(message.text)

    val bubbleShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = if (isMine) 20.dp else 6.dp,
        bottomEnd = if (isMine) 6.dp else 20.dp
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
    ) {
        // Subtle reply icon behind swipe
        val swipeFraction = (abs(offsetX.value) / triggerPx).coerceIn(0f, 1f)
        if (swipeFraction > 0.15f) {
            Box(
                modifier = Modifier
                    .align(if (isMine) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 8.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f * swipeFraction)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Reply,
                    contentDescription = null,
                    tint = accent.copy(alpha = swipeFraction),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .then(
                    if (!message.deleted) {
                        Modifier.pointerInput(message.id, isMine) {
                            var triggered = false
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    scope.launch {
                                        offsetX.animateTo(0f, animationSpec = spring())
                                    }
                                    triggered = false
                                },
                                onDragCancel = {
                                    scope.launch {
                                        offsetX.animateTo(0f, animationSpec = spring())
                                    }
                                    triggered = false
                                },
                                onHorizontalDrag = { _, dragAmount ->
                                    val next = if (isMine) {
                                        // My messages: swipe right-to-left ONLY
                                        (offsetX.value + dragAmount).coerceIn(-triggerPx * 1.4f, 0f)
                                    } else {
                                        // Friend's messages: swipe left-to-right ONLY
                                        (offsetX.value + dragAmount).coerceIn(0f, triggerPx * 1.4f)
                                    }
                                    scope.launch { offsetX.snapTo(next) }
                                    val reached = if (isMine) next <= -triggerPx else next >= triggerPx
                                    if (!triggered && reached) {
                                        triggered = true
                                        onSwipeReply()
                                    }
                                }
                            )
                        }
                    } else Modifier
                ),
            horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
        ) {
            val highlightBorder = if (isHighlighted) {
                Modifier.border(2.dp, MewQuestionAmber, bubbleShape)
            } else Modifier

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isMine) {
                    MemberAvatar(
                        name = senderDisplayName,
                        avatarBase64 = senderMember?.avatarBase64.orEmpty(),
                        sizeDp = 26,
                        onlineDot = false
                    )
                }

                Box(
                    modifier = Modifier
                        .widthIn(max = 276.dp)
                        .clip(bubbleShape)
                    .then(
                        if (message.deleted) {
                            Modifier
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), bubbleShape)
                        } else if (isMine) {
                            Modifier.background(
                                Brush.linearGradient(listOf(extras.bubbleMineStart, extras.bubbleMineEnd))
                            )
                        } else {
                            Modifier
                                .background(extras.bubbleTheirsBg)
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), bubbleShape)
                        }
                    )
                    .then(highlightBorder)
                    .combinedClickable(
                        onClick = {
                            if (!message.deleted) {
                                when (message.resolvedType()) {
                                    MessageType.IMAGE -> {
                                        if (message.mediaPayload.isNotBlank()) {
                                            if (message.isViewOncePhoto()) {
                                                onOpenViewOncePhoto(message)
                                            } else {
                                                onImageClick(message.mediaPayload, message.text)
                                            }
                                        }
                                    }
                                    MessageType.TEXT -> {
                                        val targetUrl = linkPreview?.url ?: firstUrl
                                        if (!targetUrl.isNullOrBlank()) {
                                            onOpenLink(
                                                targetUrl,
                                                linkPreview?.isVideo ?: LinkUtils.isVideoOrReelUrl(targetUrl)
                                            )
                                        }
                                    }
                                    MessageType.AUDIO, MessageType.POLL, MessageType.SYSTEM -> Unit
                                }
                            }
                        },
                        onLongClick = { if (!message.deleted) onLongPress() }
                    )
                    .padding(horizontal = 13.dp, vertical = 9.dp)
                    .testTag("message_bubble_${message.id}")
            ) {
                if (message.deleted) {
                    Text(
                        text = "This message was deleted",
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val primaryTextColor = if (isMine) Color.White else MaterialTheme.colorScheme.onSurface
                    val mutedTextColor = if (isMine) Color.White.copy(alpha = 0.80f) else MaterialTheme.colorScheme.onSurfaceVariant

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (isGroup && !isMine) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = senderDisplayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = senderAccentColor(message.senderId),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isSenderAdmin) {
                                    TagBadge(str("Admin", "এডমিন"), MewOnlineGreen)
                                }
                            }
                        }

                        if (isUrgent || isQuestion) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (isUrgent) {
                                    TagBadge("Urgent", MewUrgentRed)
                                }
                                if (isQuestion) {
                                    TagBadge("Question", MewQuestionAmber)
                                }
                            }
                        }

                        if (repliedMessage != null) {
                            val replyAuthor = if (repliedMessage.senderId == currentUid) myName
                            else membersMap[repliedMessage.senderId]?.displayName?.ifBlank { partnerName } ?: partnerName
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black.copy(alpha = if (isMine) 0.22f else 0.08f))
                                    .clickable { onJumpToReply(repliedMessage.id) }
                                    .padding(horizontal = 9.dp, vertical = 6.dp)
                            ) {
                                Column {
                                    Text(
                                        text = replyAuthor,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isMine) Color.White.copy(alpha = 0.92f) else accent
                                    )
                                    Text(
                                        text = repliedMessage.previewText(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = mutedTextColor,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        when (message.resolvedType()) {
                            MessageType.IMAGE -> {
                                if (message.isViewOncePhoto()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color.Black.copy(alpha = if (isMine) 0.22f else 0.08f))
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                            .testTag("view_once_photo_pill_${message.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isMine) Color.White.copy(alpha = 0.22f)
                                                    else accent.copy(alpha = 0.16f)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.LooksOne,
                                                contentDescription = "View-once photo",
                                                tint = if (isMine) Color.White else accent,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "View-once photo",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = primaryTextColor
                                            )
                                            Text(
                                                text = if (isMine) "Sent · Disappears after viewing" else "Tap to view once",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = mutedTextColor
                                            )
                                        }
                                    }
                                } else {
                                    if (imageBitmap != null) {
                                        Image(
                                            bitmap = imageBitmap.asImageBitmap(),
                                            contentDescription = "Shared photo",
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(215.dp)
                                                .clip(RoundedCornerShape(12.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Text("Photo unavailable", color = primaryTextColor)
                                    }
                                    if (message.text.isNotBlank()) {
                                        Text(
                                            text = message.text,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = primaryTextColor
                                        )
                                    }
                                }
                            }

                            MessageType.AUDIO -> {
                                val isThisActive = activeAudioId == message.id
                                val isThisPlaying = isPlayingAudio && isThisActive
                                val effectiveProgress = if (isThisActive) audioProgress else 0f
                                val displayDurationMs = if (isThisActive && audioPositionMs > 0L) {
                                    audioPositionMs
                                } else {
                                    message.mediaDurationMs
                                }

                                val waveformHeights = remember(message.id) {
                                    val seed = message.id.hashCode()
                                    List(28) { idx ->
                                        val v = ((seed * (idx + 7)) xor (idx * 31)) and 0xFF
                                        0.25f + (v / 255f) * 0.72f
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isMine) Color.White.copy(alpha = 0.22f)
                                                    else accent.copy(alpha = 0.16f)
                                                )
                                                .clickable(onClick = onPlayAudio)
                                                .testTag("play_audio_${message.id}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (isThisPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = if (isThisPlaying) "Pause voice message" else "Play voice message",
                                                tint = if (isMine) Color.White else accent,
                                                modifier = Modifier.size(26.dp)
                                            )
                                        }

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            // WhatsApp-style interactive waveform progress scrubber
                                            val activeColor = if (isMine) Color.White else accent
                                            val inactiveColor = if (isMine) Color.White.copy(alpha = 0.36f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f)

                                            Canvas(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(26.dp)
                                                    .then(
                                                        if (isThisActive) {
                                                            Modifier.pointerInput(message.id) {
                                                                detectTapGestures { offset ->
                                                                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                                                    onSeekAudio(frac)
                                                                }
                                                            }
                                                        } else Modifier
                                                    )
                                            ) {
                                                val count = waveformHeights.size
                                                val step = size.width / count
                                                val barW = (step * 0.56f).coerceAtLeast(3f)
                                                waveformHeights.forEachIndexed { idx, hFrac ->
                                                    val barCenterFrac = (idx + 0.5f) / count.toFloat()
                                                    val filled = barCenterFrac <= effectiveProgress
                                                    val barH = size.height * hFrac
                                                    val x = idx * step + (step - barW) / 2f
                                                    val y = (size.height - barH) / 2f
                                                    drawRoundRect(
                                                        color = if (filled) activeColor else inactiveColor,
                                                        topLeft = Offset(x, y),
                                                        size = Size(barW, barH),
                                                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                                                    )
                                                }
                                                val thumbX = (size.width * effectiveProgress).coerceIn(5f, size.width - 5f)
                                                drawCircle(
                                                    color = activeColor,
                                                    radius = if (isThisActive) 6f else 4.5f,
                                                    center = Offset(thumbX, size.height / 2f)
                                                )
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = formatDurationMs(displayDurationMs),
                                                    color = mutedTextColor,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontFeatureSettings = "tnum"
                                                    )
                                                )
                                                if (isThisActive) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = if (isMine) Color.White.copy(alpha = 0.22f) else accent.copy(alpha = 0.14f),
                                                        modifier = Modifier
                                                            .clip(CircleShape)
                                                            .clickable(onClick = onCycleAudioSpeed)
                                                            .testTag("speed_audio_${message.id}")
                                                    ) {
                                                        val speedLabel = when (audioSpeed) {
                                                            1.5f -> "1.5x"
                                                            2f -> "2x"
                                                            else -> "1x"
                                                        }
                                                        Text(
                                                            text = speedLabel,
                                                            color = primaryTextColor,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Default.Mic,
                                                        contentDescription = null,
                                                        tint = mutedTextColor,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (aiOutput.isNullOrBlank()) {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable(enabled = !isAiBusy, onClick = onTranscribeAudio)
                                                .padding(vertical = 2.dp, horizontal = 4.dp)
                                                .testTag("transcribe_audio_${message.id}"),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            if (isAiBusy) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(13.dp),
                                                    strokeWidth = 2.dp,
                                                    color = primaryTextColor
                                                )
                                            } else {
                                                Icon(
                                                    Icons.Default.AutoAwesome,
                                                    contentDescription = null,
                                                    tint = if (isMine) Color.White.copy(alpha = 0.9f) else accent,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                            Text(
                                                text = "Show as text",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isMine) Color.White.copy(alpha = 0.9f) else accent
                                            )
                                        }
                                    }
                                }
                            }

                            MessageType.POLL -> {
                                val poll = remember(message.text) { message.parsePoll() }
                                if (poll == null) {
                                    Text(text = message.text, color = primaryTextColor)
                                } else {
                                    PollMessageCard(
                                        message = message,
                                        poll = poll,
                                        isMine = isMine,
                                        canClose = (isMine || isGroupAdmin) && !message.pollClosed,
                                        currentUid = currentUid,
                                        membersMap = membersMap,
                                        primaryTextColor = primaryTextColor,
                                        mutedTextColor = mutedTextColor,
                                        accent = accent,
                                        onVote = { idx -> onVotePoll(idx, poll.allowMultiple) },
                                        onClosePoll = onClosePoll
                                    )
                                }
                            }

                            MessageType.SYSTEM -> {
                                Text(text = message.text, color = primaryTextColor)
                            }

                            MessageType.TEXT -> {
                                if (ludoInvite != null) {
                                    LudoInviteMessageCard(
                                        invite = ludoInvite,
                                        isMine = isMine,
                                        messageId = message.id,
                                        primaryTextColor = primaryTextColor,
                                        mutedTextColor = mutedTextColor,
                                        onJoin = { onJoinLudo(ludoInvite.gameId, ludoInvite.playerCount) }
                                    )
                                } else if (fpsInvite != null) {
                                    FpsInviteMessageCard(
                                        invite = fpsInvite,
                                        isMine = isMine,
                                        messageId = message.id,
                                        primaryTextColor = primaryTextColor,
                                        mutedTextColor = mutedTextColor,
                                        onJoin = { onJoinFps(fpsInvite.roomId, fpsInvite.teamSize) }
                                    )
                                } else {
                                    if (linkPreview != null) {
                                        ChatLinkPreviewCard(
                                            preview = linkPreview,
                                            isMine = isMine,
                                            onClick = { onOpenLink(linkPreview.url, linkPreview.isVideo) }
                                        )
                                    }
                                    if (message.text.isNotBlank()) {
                                        LinkifiedMessageText(
                                            text = message.text,
                                            primaryColor = primaryTextColor,
                                            linkColor = if (isMine) Color(0xFFBAE6FD) else accent,
                                            mentionColor = if (isMine) Color(0xFFFDE68A) else accent,
                                            onOpenLink = { url ->
                                                onOpenLink(
                                                    url,
                                                    linkPreview?.isVideo == true || LinkUtils.isVideoOrReelUrl(url)
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (!aiOutput.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black.copy(alpha = if (isMine) 0.24f else 0.08f))
                                    .padding(horizontal = 9.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "MewChat AI: $aiOutput",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = primaryTextColor
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.align(Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (message.disappearingExpireAtMs() != null) {
                                Icon(
                                    imageVector = Icons.Default.Timer,
                                    contentDescription = "Disappearing message",
                                    tint = mutedTextColor,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                            if (currentUid in message.starredBy) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = "Starred",
                                    tint = MewQuestionAmber,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            if (message.edited) {
                                Text(
                                    text = "edited",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mutedTextColor
                                )
                            }
                            Text(
                                text = formatMessageTime(message.clientTimeMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = mutedTextColor
                            )
                            if (isMine) {
                                if (message.isPendingSync) {
                                    Icon(
                                        imageVector = Icons.Default.Schedule,
                                        contentDescription = "Waiting for connection",
                                        tint = mutedTextColor,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = str("Waiting for connection", "সংযোগের অপেক্ষায়"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mutedTextColor
                                    )
                                } else {
                                    val others = if (isGroup) {
                                        membersMap.values.filter { it.userId != currentUid }
                                    } else {
                                        listOfNotNull(partnerMember)
                                    }
                                    val receiptOthers = others.filter { it.sendReadReceipts }
                                    val isRead = receiptOthers.isNotEmpty() && receiptOthers.all { it.readMs >= message.clientTimeMs }
                                    val isDelivered = others.any { it.deliveredMs >= message.clientTimeMs }
                                    val icon = if (isRead || isDelivered) Icons.Default.DoneAll else Icons.Default.Done
                                    val tint = if (isRead) MewReadTickBlue else mutedTextColor
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = if (isRead) "Read" else if (isDelivered) "Delivered" else "Sent",
                                        tint = tint,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (isMine) {
                MemberAvatar(
                    name = myName,
                    avatarBase64 = myAvatarBase64,
                    sizeDp = 26,
                    onlineDot = false
                )
            }
        }

            if (!message.deleted && message.reactions.isNotEmpty()) {
                val grouped = message.reactions.values.groupingBy { it }.eachCount()
                FlowRow(
                    modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    grouped.forEach { (emoji, count) ->
                        val isMineReaction = message.reactions[currentUid] == emoji
                        Surface(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onToggleReaction(emoji) }
                                .border(
                                    1.dp,
                                    if (isMineReaction) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                    CircleShape
                                ),
                            shape = CircleShape,
                            color = if (isMineReaction) accent.copy(alpha = 0.20f) else MaterialTheme.colorScheme.surface
                        ) {
                            Text(
                                text = if (count > 1) "$emoji $count" else emoji,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LudoInviteMessageCard(
    invite: LudoInvitePayload,
    isMine: Boolean,
    messageId: String,
    primaryTextColor: Color,
    mutedTextColor: Color,
    onJoin: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = if (isMine) 0.26f else 0.08f))
            .border(
                1.dp,
                if (isMine) Color(0xFFFDE047).copy(alpha = 0.55f) else Color(0xFF7C3AED).copy(alpha = 0.45f),
                RoundedCornerShape(14.dp)
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            VectorMiniLudoBoardBadge(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Ludo Royal • ${invite.playerCount} Players",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryTextColor
                )
                Text(
                    text = "${invite.hostName} invited you • Code: ${invite.gameId}",
                    style = MaterialTheme.typography.labelSmall,
                    color = mutedTextColor
                )
            }
        }
        Button(
            onClick = onJoin,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isMine) Color(0xFFFDE047) else Color(0xFF7C3AED),
                contentColor = if (isMine) Color(0xFF0F172A) else Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("join_ludo_invite_$messageId")
        ) {
            Text("Join Ludo Match", fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun FpsInviteMessageCard(
    invite: FpsInvitePayload,
    isMine: Boolean,
    messageId: String,
    primaryTextColor: Color,
    mutedTextColor: Color,
    onJoin: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = if (isMine) 0.28f else 0.10f))
            .border(
                1.dp,
                if (isMine) Color(0xFFF59E0B).copy(alpha = 0.7f) else Color(0xFF38BDF8).copy(alpha = 0.55f),
                RoundedCornerShape(14.dp)
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            VectorStrikeZoneIcon(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(9.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Strike Zone 3D • ${invite.teamSize}v${invite.teamSize}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryTextColor
                )
                Text(
                    text = "${invite.hostName} invited you • Code: ${invite.roomId}",
                    style = MaterialTheme.typography.labelSmall,
                    color = mutedTextColor
                )
            }
        }
        Button(
            onClick = onJoin,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isMine) Color(0xFFF59E0B) else Color(0xFF0EA5E9),
                contentColor = if (isMine) Color(0xFF0F172A) else Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("join_fps_invite_$messageId")
        ) {
            Text("Join 3D Squad Match", fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun PollMessageCard(
    message: ChatMessage,
    poll: PollData,
    isMine: Boolean,
    canClose: Boolean,
    currentUid: String,
    membersMap: Map<String, RoomMember>,
    primaryTextColor: Color,
    mutedTextColor: Color,
    accent: Color,
    onVote: (Int) -> Unit,
    onClosePoll: () -> Unit
) {
    var showVoters by remember(message.id) { mutableStateOf(false) }
    val mySelected = message.mySelectedOptions(currentUid)
    val totalVoters = message.pollVotes.size
    val totalSelections = poll.options.indices.sumOf { idx -> message.votesForOption(idx).size }.coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("poll_card_${message.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Poll,
                contentDescription = null,
                tint = if (isMine) Color.White else accent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = poll.question,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = primaryTextColor
            )
        }

        Text(
            text = when {
                message.pollClosed -> str("Poll closed", "পোল বন্ধ হয়েছে")
                poll.allowMultiple -> str("Select one or more", "একাধিক উত্তর বেছে নিতে পারবেন")
                else -> str("Select one", "যেকোনো একটি বেছে নিন")
            },
            style = MaterialTheme.typography.labelSmall,
            color = mutedTextColor
        )

        poll.options.forEachIndexed { idx, optionLabel ->
            val voters = message.votesForOption(idx)
            val selected = idx in mySelected
            val fractionTarget = if (totalVoters > 0) {
                (voters.size.toFloat() / totalSelections.toFloat()).coerceIn(0f, 1f)
            } else 0f
            val animatedFrac by animateFloatAsState(
                targetValue = fractionTarget,
                animationSpec = tween(320),
                label = "poll_opt_${message.id}_$idx"
            )
            val optionBg = Color.Black.copy(alpha = if (isMine) 0.20f else 0.06f)
            val barFillColor = if (selected) {
                if (isMine) Color.White.copy(alpha = 0.30f) else accent.copy(alpha = 0.22f)
            } else {
                if (isMine) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
            }
            val optionBorder = if (selected) {
                if (isMine) Color.White.copy(alpha = 0.8f) else accent
            } else {
                Color.Transparent
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(optionBg)
                        .border(1.dp, optionBorder, RoundedCornerShape(12.dp))
                        .clickable(enabled = !message.pollClosed) { onVote(idx) }
                        .testTag("poll_option_${message.id}_$idx")
                ) {
                    if (animatedFrac > 0f) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(animatedFrac)
                                    .background(barFillColor)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                            contentDescription = if (selected) "Selected" else "Vote option",
                            tint = if (selected) {
                                if (isMine) Color.White else accent
                            } else mutedTextColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = optionLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = primaryTextColor,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = voters.size.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = primaryTextColor
                        )
                    }
                }

                if (showVoters && voters.isNotEmpty()) {
                    val youLabel = str("You", "আপনি")
                    val voterNames = voters.joinToString(", ") { uid ->
                        if (uid == currentUid) youLabel
                        else membersMap[uid]?.displayName?.ifBlank { membersMap[uid]?.phoneLabel } ?: "Member"
                    }
                    Text(
                        text = voterNames,
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedTextColor,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (totalVoters == 1) str("1 vote", "১টি ভোট") else str("$totalVoters votes", "${totalVoters}টি ভোট"),
                style = MaterialTheme.typography.labelSmall,
                color = mutedTextColor
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (totalVoters > 0) {
                    TextButton(
                        onClick = { showVoters = !showVoters },
                        modifier = Modifier.testTag("poll_view_votes_${message.id}")
                    ) {
                        Text(
                            text = if (showVoters) str("Hide votes", "লুকান") else str("View votes", "ভোট দেখুন"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isMine) Color.White else accent
                        )
                    }
                }
                if (canClose) {
                    TextButton(
                        onClick = onClosePoll,
                        modifier = Modifier.testTag("poll_close_${message.id}")
                    ) {
                        Text(
                            text = str("Close Poll", "বন্ধ করুন"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isMine) Color(0xFFFDE68A) else MewUrgentRed
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TagBadge(label: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.18f))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}

@Composable
fun DateDividerChip(epochMs: Long) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
            tonalElevation = 2.dp
        ) {
            Text(
                text = formatDayLabel(epochMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun FullScreenPhotoDialog(
    base64: String,
    caption: String = "",
    isViewOnce: Boolean = false,
    onDismiss: () -> Unit,
    onSaveWithFeedback: suspend () -> String
) {
    val bmp = remember(base64) { MediaUtils.decodeBase64Bitmap(base64) }
    val scope = rememberCoroutineScope()
    var popupNotice by remember(base64) { mutableStateOf<String?>(null) }
    var isSaving by remember(base64) { mutableStateOf(false) }

    LaunchedEffect(popupNotice) {
        if (popupNotice != null) {
            delay(2300L)
            popupNotice = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
                .systemBarsPadding()
                .navigationBarsPadding()
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Full screen shared photo",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 64.dp),
                    contentScale = ContentScale.Fit
                )
            }

            if (isViewOnce) {
                Surface(
                    color = Color(0xFF0F172A).copy(alpha = 0.86f),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp)
                        .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                        .zIndex(2f)
                        .testTag("view_once_fullscreen_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = null,
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "View-once · Disappears on close",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .zIndex(2f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isViewOnce) {
                    Button(
                        onClick = {
                            if (!isSaving) {
                                isSaving = true
                                scope.launch {
                                    val msg = onSaveWithFeedback()
                                    popupNotice = msg
                                    isSaving = false
                                }
                            }
                        },
                        enabled = !isSaving,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.testTag("photo_save_button")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save")
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .testTag("photo_close_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close preview", tint = Color.White)
                }
            }

            if (caption.isNotBlank()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 18.dp, vertical = 18.dp)
                ) {
                    Text(
                        text = caption,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            // Floating popup notice directly over the fullscreen image
            AnimatedVisibility(
                visible = popupNotice != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.Center)
                    .zIndex(5f)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF1E293B).copy(alpha = 0.94f),
                    tonalElevation = 8.dp,
                    modifier = Modifier
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                        .testTag("photo_save_popup_notice")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MewOnlineGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = popupNotice.orEmpty(),
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

fun formatMessageTime(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    return SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(epochMs))
}

fun formatDayLabel(epochMs: Long): String {
    if (epochMs <= 0L) return "Today"
    val calMsg = Calendar.getInstance().apply { timeInMillis = epochMs }
    val calNow = Calendar.getInstance()
    if (calMsg.get(Calendar.YEAR) == calNow.get(Calendar.YEAR) &&
        calMsg.get(Calendar.DAY_OF_YEAR) == calNow.get(Calendar.DAY_OF_YEAR)
    ) {
        return "Today"
    }
    calNow.add(Calendar.DAY_OF_YEAR, -1)
    if (calMsg.get(Calendar.YEAR) == calNow.get(Calendar.YEAR) &&
        calMsg.get(Calendar.DAY_OF_YEAR) == calNow.get(Calendar.DAY_OF_YEAR)
    ) {
        return "Yesterday"
    }
    return SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(epochMs))
}

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(1L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}

fun formatRecordingTimer(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}

fun formatLastSeen(lastSeenMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (lastSeenMs <= 0L) return "Offline"
    val diffMs = (nowMs - lastSeenMs).coerceAtLeast(0L)
    val diffSec = diffMs / 1000L
    val diffMin = diffMs / 60_000L
    val diffHr = diffMin / 60L
    return when {
        diffSec < 45L -> "Last seen just now"
        diffMin < 1L -> "Last seen ${diffSec}s ago"
        diffMin < 60L -> "Last seen ${diffMin}m ago"
        diffHr < 24L -> "Last seen ${diffHr}h ago"
        else -> "Last seen ${SimpleDateFormat("dd MMM, h:mm a", Locale.getDefault()).format(Date(lastSeenMs))}"
    }
}
