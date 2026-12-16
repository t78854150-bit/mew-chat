package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.MessageType
import com.example.data.UiState
import com.example.ui.chat.ChatViewModel
import com.example.ui.chat.formatDayLabel
import com.example.ui.chat.formatMessageTime
import com.example.ui.theme.MewQuestionAmber
import com.example.ui.theme.str

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: ChatViewModel,
    onBack: () -> Unit,
    onSelectMessage: (String) -> Unit
) {
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val myMember by viewModel.myMember.collectAsStateWithLifecycle()
    val membersMap by viewModel.membersMap.collectAsStateWithLifecycle()

    var query by remember { mutableStateOf("") }
    var starredOnly by remember { mutableStateOf(false) }

    val allMessages = (messagesState as? UiState.Success)?.data.orEmpty()
    val results = remember(allMessages, query, starredOnly, viewModel.currentUserId) {
        val q = query.trim().lowercase()
        val now = System.currentTimeMillis()
        allMessages.asReversed().filter { msg ->
            val type = msg.resolvedType()
            val matchesQuery = q.isEmpty() || when (type) {
                MessageType.TEXT -> msg.text.lowercase().contains(q)
                MessageType.POLL -> (msg.parsePoll()?.question?.lowercase()?.contains(q) == true) ||
                    msg.parsePoll()?.options?.any { it.lowercase().contains(q) } == true
                MessageType.IMAGE -> msg.text.lowercase().contains(q)
                else -> false
            }
            !msg.deleted &&
                type != MessageType.SYSTEM &&
                viewModel.currentUserId !in msg.hiddenFor &&
                !msg.isExpiredAt(now) &&
                (!starredOnly || viewModel.currentUserId in msg.starredBy) &&
                matchesQuery
        }
    }

    val myName = myMember?.displayName?.ifBlank { "Me" } ?: "Me"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str("Search Messages", "মেসেজ খুঁজুন")) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("search_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text(str("Search keywords…", "শব্দ লিখে খুঁজুন…")) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_query_input")
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = starredOnly,
                        onClick = { starredOnly = !starredOnly },
                        label = { Text(str("Starred only", "শুধু স্টার করা")) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Star,
                                contentDescription = null,
                                tint = if (starredOnly) MewQuestionAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier.testTag("search_starred_filter")
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = str("${results.size} matches", "${results.size}টি পাওয়া গেছে"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (results.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = str("No matching messages found", "কোনো মেসেজ পাওয়া যায়নি"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(results, key = { it.id }) { msg ->
                            val who = if (msg.senderId == viewModel.currentUserId) myName
                            else membersMap[msg.senderId]?.displayName?.ifBlank { "Friend" } ?: "Friend"
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                        RoundedCornerShape(16.dp)
                                    )
                                    .clickable { onSelectMessage(msg.id) }
                                    .testTag("search_result_${msg.id}"),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = who,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "${formatDayLabel(msg.clientTimeMs)} • ${formatMessageTime(msg.clientTimeMs)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = msg.previewText(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
