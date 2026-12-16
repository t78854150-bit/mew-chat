package com.example.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.AddReaction
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ChatMessage
import com.example.data.MessageType

private val QUICK_REACTIONS = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

private val EMOJI_CATEGORIES = listOf(
    "Smileys" to listOf("😀", "😁", "😂", "🤣", "😊", "🥰", "😍", "😘", "😜", "🤗", "🤔", "😴", "🥳", "😭", "😡", "🤯"),
    "Hearts" to listOf("❤️", "💜", "💖", "💗", "💓", "💞", "💕", "🤍", "🖤", "✨", "🌟", "🔥", "💫", "🌸", "🌹", "🦋"),
    "Gestures" to listOf("👍", "👎", "👏", "🙌", "🤝", "🙏", "✌️", "🤞", "🫶", "💪", "👋", "🫡"),
    "Objects" to listOf("☕", "🍵", "🍕", "🍰", "🎧", "🎵", "📸", "📱", "💻", "🌙", "☀️", "🎁")
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EmojiAndActionSheet(
    message: ChatMessage,
    isMine: Boolean,
    canDeleteForEveryone: Boolean = isMine,
    isPinned: Boolean,
    currentUid: String,
    onDismiss: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onEdit: () -> Unit,
    onToggleStar: () -> Unit,
    onTogglePin: () -> Unit,
    onCopy: () -> Unit,
    onTranslate: () -> Unit,
    onAnalyzePhoto: () -> Unit = {},
    onSuggestReplies: () -> Unit,
    onHideForMe: () -> Unit,
    onDeleteForEveryone: () -> Unit
) {
    var showFullEmojiPicker by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableIntStateOf(0) }
    val isStarred = currentUid in message.starredBy

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Quick 6-emoji reaction bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                QUICK_REACTIONS.forEach { emoji ->
                    val selected = message.reactions[currentUid] == emoji
                    Surface(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable {
                                onReact(emoji)
                                onDismiss()
                            }
                            .testTag("quick_react_$emoji"),
                        shape = CircleShape,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(emoji, fontSize = 21.sp)
                        }
                    }
                }
                Surface(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable { showFullEmojiPicker = !showFullEmojiPicker }
                        .testTag("expand_emoji_picker_button"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.AddReaction,
                            contentDescription = "More emojis",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showFullEmojiPicker) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(EMOJI_CATEGORIES) { idx, (title, _) ->
                            FilterChip(
                                selected = selectedCategory == idx,
                                onClick = { selectedCategory = idx },
                                label = { Text(title) }
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EMOJI_CATEGORIES[selectedCategory].second.forEach { emoji ->
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                    .clickable {
                                        onReact(emoji)
                                        onDismiss()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(emoji, fontSize = 20.sp)
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            SheetActionItem(Icons.AutoMirrored.Filled.Reply, "Reply", "sheet_action_reply") {
                onReply(); onDismiss()
            }
            if (isMine && message.resolvedType() == MessageType.TEXT) {
                SheetActionItem(Icons.Default.Edit, "Edit", "sheet_action_edit") {
                    onEdit(); onDismiss()
                }
            }
            SheetActionItem(
                if (isStarred) Icons.Default.Star else Icons.Default.StarOutline,
                if (isStarred) "Unstar" else "Star",
                "sheet_action_star"
            ) {
                onToggleStar(); onDismiss()
            }
            SheetActionItem(
                Icons.Default.PushPin,
                if (isPinned) "Unpin" else "Pin to top",
                "sheet_action_pin"
            ) {
                onTogglePin(); onDismiss()
            }
            if (message.resolvedType() == MessageType.TEXT && message.text.isNotBlank()) {
                SheetActionItem(Icons.Default.ContentCopy, "Copy text", "sheet_action_copy") {
                    onCopy(); onDismiss()
                }
                SheetActionItem(Icons.Default.Translate, "Translate to Bangla (MewChat AI)", "sheet_action_translate") {
                    onTranslate(); onDismiss()
                }
                if (!isMine) {
                    SheetActionItem(Icons.Default.AutoAwesome, "Suggest 3 Replies (MewChat AI)", "sheet_action_suggest") {
                        onSuggestReplies(); onDismiss()
                    }
                }
            }
            if (message.resolvedType() == MessageType.IMAGE && !message.isViewOncePhoto() && message.mediaPayload.isNotBlank()) {
                SheetActionItem(Icons.Default.AutoAwesome, "Describe Photo (MewChat AI)", "sheet_action_analyze_photo") {
                    onAnalyzePhoto(); onDismiss()
                }
                if (!isMine) {
                    SheetActionItem(Icons.Default.AutoAwesome, "Suggest 3 Replies (MewChat AI)", "sheet_action_suggest_media") {
                        onSuggestReplies(); onDismiss()
                    }
                }
            }
            if (message.resolvedType() == MessageType.AUDIO && !isMine) {
                SheetActionItem(Icons.Default.AutoAwesome, "Suggest 3 Replies (MewChat AI)", "sheet_action_suggest_audio") {
                    onSuggestReplies(); onDismiss()
                }
            }
            SheetActionItem(Icons.Default.Delete, "Delete for me", "sheet_action_hide") {
                onHideForMe(); onDismiss()
            }
            if (canDeleteForEveryone) {
                SheetActionItem(
                    Icons.Default.DeleteForever,
                    "Delete for everyone",
                    "sheet_action_delete_everyone",
                    destructive = true
                ) {
                    onDeleteForEveryone(); onDismiss()
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun SheetActionItem(
    icon: ImageVector,
    label: String,
    tag: String,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint,
            fontWeight = FontWeight.Medium
        )
    }
}
