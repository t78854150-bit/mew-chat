package com.example.ui.chat

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ChatMessage
import com.example.data.MessageType
import com.example.data.RoomMember
import com.example.media.MediaUtils
import com.example.notifications.NotificationHelper
import com.example.ui.theme.MewBubbleGradientEnd
import com.example.ui.theme.MewBubbleGradientStart
import com.example.ui.theme.MewLavenderLight
import com.example.ui.theme.MewOnlineGreen
import com.example.ui.theme.MewQuestionAmber
import com.example.ui.theme.MewUrgentRed
import com.example.ui.theme.MewVioletBright
import com.example.ui.theme.MewVioletPrimary
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun wallpaperBrush(index: Int, darkTheme: Boolean): Brush {
    val bg = MaterialTheme.colorScheme.background
    return when (index) {
        1 -> Brush.verticalGradient(
            listOf(
                Color(if (darkTheme) 0xFF28194A else 0xFFEDE4FF),
                bg
            )
        )
        2 -> Brush.verticalGradient(
            listOf(
                Color(if (darkTheme) 0xFF1A2547 else 0xFFE3ECFF),
                Color(if (darkTheme) 0xFF161229 else 0xFFF7F5FC)
            )
        )
        3 -> Brush.verticalGradient(
            listOf(
                Color(if (darkTheme) 0xFF311635 else 0xFFFCE7F3),
                bg
            )
        )
        4 -> Brush.verticalGradient(
            listOf(
                Color(if (darkTheme) 0xFF13262B else 0xFFE0F2FE),
                Color(if (darkTheme) 0xFF18122B else 0xFFF5F3FF)
            )
        )
        else -> Brush.verticalGradient(
            listOf(
                MewVioletPrimary.copy(alpha = if (darkTheme) 0.18f else 0.10f),
                bg
            )
        )
    }
}

@Composable
fun MemberAvatar(
    name: String,
    avatarBase64: String,
    sizeDp: Int = 42,
    onlineDot: Boolean = false
) {
    val bmp: Bitmap? = remember(avatarBase64) { MediaUtils.decodeBase64Bitmap(avatarBase64) }
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "M"
    Box(modifier = Modifier.size(sizeDp.dp)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(listOf(MewVioletBright, MewBubbleGradientEnd))
                )
                .border(1.5.dp, MewLavenderLight.copy(alpha = 0.55f), CircleShape),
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
                Text(
                    text = initial,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = (sizeDp * 0.42f).sp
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AwaySummaryCard(
    state: AwaySummaryState,
    onSummarizeNow: () -> Unit,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(visible = state.visible) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .border(
                    1.dp,
                    MewVioletBright.copy(alpha = 0.45f),
                    RoundedCornerShape(20.dp)
                ),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            tonalElevation = 4.dp
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MewVioletBright,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${state.missedCount} new messages while you were away",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("away_card_dismiss_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss summary", modifier = Modifier.size(18.dp))
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (state.urgentCount > 0) {
                        StatusChip(
                            text = "${state.urgentCount} Urgent",
                            color = MewUrgentRed
                        )
                    }
                    if (state.questionCount > 0) {
                        StatusChip(
                            text = "${state.questionCount} Questions",
                            color = MewQuestionAmber
                        )
                    }
                    if (state.autoRepliedCount > 0) {
                        StatusChip(
                            text = "${state.autoRepliedCount} Auto-replied",
                            color = MewVioletBright
                        )
                    }
                }

                if (state.summaryText.isNotBlank()) {
                    Text(
                        text = state.summaryText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    TextButton(
                        onClick = onSummarizeNow,
                        enabled = !state.loading,
                        modifier = Modifier.testTag("away_summarize_button")
                    ) {
                        if (state.loading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("View Topic Summary")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun PinnedMessageBar(
    message: ChatMessage,
    onJump: () -> Unit,
    onUnpin: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onJump)
            .testTag("pinned_message_bar"),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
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
                tint = MewVioletBright,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Pinned message",
                    style = MaterialTheme.typography.labelSmall,
                    color = MewVioletBright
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

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun MessageBubbleRow(
    message: ChatMessage,
    isMine: Boolean,
    partnerMember: RoomMember?,
    myName: String,
    partnerName: String,
    currentUid: String,
    repliedMessage: ChatMessage?,
    aiOutput: String?,
    isAiBusy: Boolean,
    isPlayingAudio: Boolean,
    isHighlighted: Boolean,
    onLongPress: () -> Unit,
    onSwipeReply: () -> Unit,
    onJumpToReply: (String) -> Unit,
    onToggleReaction: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onPlayAudio: () -> Unit,
    onTranscribeAudio: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val triggerPx = with(LocalDensity.current) { 52.dp.toPx() }

    val imageBitmap = remember(message.mediaPayload, message.type) {
        if (message.resolvedType() == MessageType.IMAGE && !message.deleted) {
            MediaUtils.decodeBase64Bitmap(message.mediaPayload)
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .offset { IntOffset(offsetX.value.roundToInt(), 0) }
            .then(
                if (!message.deleted) {
                    Modifier.pointerInput(message.id) {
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
                                val next = (offsetX.value + dragAmount).coerceIn(0f, triggerPx * 1.4f)
                                scope.launch { offsetX.snapTo(next) }
                                if (!triggered && next >= triggerPx) {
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

        Box(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(bubbleShape)
                .then(
                    if (message.deleted) {
                        Modifier
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), bubbleShape)
                    } else if (isMine) {
                        Modifier.background(
                            Brush.linearGradient(listOf(MewBubbleGradientStart, MewBubbleGradientEnd))
                        )
                    } else {
                        Modifier
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f))
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), bubbleShape)
                    }
                )
                .then(highlightBorder)
                .combinedClickable(
                    onClick = {
                        if (message.resolvedType() == MessageType.IMAGE && !message.deleted && message.mediaPayload.isNotBlank()) {
                            onImageClick(message.mediaPayload)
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
                val mutedTextColor = if (isMine) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (message.autoReply || isUrgent || isQuestion) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (message.autoReply) {
                                TagBadge("MewChat AI · Auto-reply", if (isMine) Color.White else MewVioletBright)
                            }
                            if (isUrgent) {
                                TagBadge("Urgent", MewUrgentRed)
                            }
                            if (isQuestion) {
                                TagBadge("Question", MewQuestionAmber)
                            }
                        }
                    }

                    if (repliedMessage != null) {
                        val replyAuthor = if (repliedMessage.senderId == currentUid) myName else partnerName
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = if (isMine) 0.22f else 0.10f))
                                .clickable { onJumpToReply(repliedMessage.id) }
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                        ) {
                            Column {
                                Text(
                                    text = replyAuthor,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isMine) MewLavenderLight else MewVioletBright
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
                            if (imageBitmap != null) {
                                Image(
                                    bitmap = imageBitmap.asImageBitmap(),
                                    contentDescription = "Shared photo",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(210.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Text("Photo unavailable", color = primaryTextColor)
                            }
                        }

                        MessageType.AUDIO -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    IconButton(
                                        onClick = onPlayAudio,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = if (isMine) 0.22f else 0.14f))
                                            .testTag("play_audio_${message.id}")
                                    ) {
                                        Icon(
                                            imageVector = if (isPlayingAudio) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = if (isPlayingAudio) "Pause voice message" else "Play voice message",
                                            tint = primaryTextColor
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.GraphicEq,
                                        contentDescription = null,
                                        tint = mutedTextColor,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Text(
                                        text = formatDurationMs(message.mediaDurationMs),
                                        color = primaryTextColor,
                                        style = MaterialTheme.typography.labelLarge
                                    )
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
                                                tint = if (isMine) MewLavenderLight else MewVioletBright,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        Text(
                                            text = "Show as text",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isMine) MewLavenderLight else MewVioletBright
                                        )
                                    }
                                }
                            }
                        }

                        MessageType.TEXT -> {
                            Text(
                                text = message.text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = primaryTextColor
                            )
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
                            val isRead = partnerMember != null &&
                                partnerMember.sendReadReceipts &&
                                partnerMember.readMs >= message.clientTimeMs
                            val isDelivered = partnerMember != null && partnerMember.deliveredMs >= message.clientTimeMs
                            val icon = if (isRead || isDelivered) Icons.Default.DoneAll else Icons.Default.Done
                            val tint = if (isRead) Color(0xFF7DD3FC) else mutedTextColor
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
                                if (isMineReaction) MewVioletBright else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                CircleShape
                            ),
                        shape = CircleShape,
                        color = if (isMineReaction) MewVioletBright.copy(alpha = 0.24f) else MaterialTheme.colorScheme.surface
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
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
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
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    val bmp = remember(base64) { MediaUtils.decodeBase64Bitmap(base64) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.95f))
                .systemBarsPadding()
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Full screen shared photo",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentScale = ContentScale.Fit
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSave,
                    colors = ButtonDefaults.buttonColors(containerColor = MewVioletBright),
                    modifier = Modifier.testTag("photo_save_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save")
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

fun formatLastSeen(lastSeenMs: Long): String {
    if (lastSeenMs <= 0L) return "Offline"
    val diffMin = ((System.currentTimeMillis() - lastSeenMs) / 60_000L).coerceAtLeast(0L)
    return when {
        diffMin < 1L -> "Just now"
        diffMin < 60L -> "Last seen ${diffMin}m ago"
        else -> "Last seen ${SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(lastSeenMs))}"
    }
}
