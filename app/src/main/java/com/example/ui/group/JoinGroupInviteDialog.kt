package com.example.ui.group

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.chat.MemberAvatar
import com.example.ui.home.ChatsListViewModel
import com.example.ui.home.InviteLookupState
import com.example.ui.theme.str

@Composable
fun JoinGroupInviteDialog(
    viewModel: ChatsListViewModel,
    onDismiss: () -> Unit,
    onJoinedGroup: (String) -> Unit
) {
    val lookupState by viewModel.inviteLookupState.collectAsStateWithLifecycle()
    val isJoining by viewModel.isJoiningGroup.collectAsStateWithLifecycle()
    var codeInput by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = {
            viewModel.clearInviteLookup()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                    RoundedCornerShape(26.dp)
                )
                .testTag("join_group_invite_dialog")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = str("Join Group via Code", "ইনভাইট কোড দিয়ে গ্রুপে যোগ দিন"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { if (it.length <= 32) codeInput = it.uppercase() },
                    label = { Text(str("Invite Code", "ইনভাইট কোড")) },
                    placeholder = { Text("MEW-XXXXXXXXXXXX") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Search
                    ),
                    keyboardActions = KeyboardActions(
                        onSearch = { viewModel.lookupGroupInvite(codeInput) }
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("join_group_code_input")
                )

                Button(
                    onClick = { viewModel.lookupGroupInvite(codeInput) },
                    enabled = codeInput.isNotBlank() && lookupState !is InviteLookupState.Searching,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("join_group_lookup_button")
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(str("Verify Invite Code", "কোড যাচাই করুন"), fontWeight = FontWeight.SemiBold)
                }

                when (val st = lookupState) {
                    InviteLookupState.Idle -> Unit
                    InviteLookupState.Searching -> {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    }
                    is InviteLookupState.Error -> {
                        Text(
                            text = st.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    is InviteLookupState.NotFound -> {
                        Text(
                            text = str(
                                "No group found for code ${st.code}.",
                                "${st.code} কোডে কোনো গ্রুপ পাওয়া যায়নি।"
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    is InviteLookupState.Found -> {
                        val invite = st.invite
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                    RoundedCornerShape(18.dp)
                                )
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    MemberAvatar(
                                        name = invite.groupName.ifBlank { "Mew Group" },
                                        avatarBase64 = invite.groupAvatarBase64,
                                        sizeDp = 48
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = invite.groupName.ifBlank { "Mew Group" },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = str(
                                                "${invite.memberCount} members",
                                                "${invite.memberCount} জন সদস্য"
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.Groups,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (invite.groupDescription.isNotBlank()) {
                                    Text(
                                        text = invite.groupDescription,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (!invite.enabled) {
                                    Text(
                                        text = str(
                                            "This invite code is currently disabled by an admin.",
                                            "এই ইনভাইট কোডটি বর্তমানে বন্ধ আছে।"
                                        ),
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                } else {
                                    Button(
                                        onClick = {
                                            if (st.alreadyMember) {
                                                viewModel.clearInviteLookup()
                                                onJoinedGroup(invite.roomId)
                                            } else {
                                                viewModel.joinGroupByInvite(invite, onJoinedGroup)
                                            }
                                        },
                                        enabled = !isJoining,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("join_group_confirm_button")
                                    ) {
                                        if (isJoining) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = Color.White
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(str("Joining…", "যোগ দিচ্ছি…"))
                                        } else {
                                            Text(
                                                text = if (st.alreadyMember) {
                                                    str("Open Group", "গ্রুপ খুলুন")
                                                } else {
                                                    str("Join Group", "গ্রুপে যোগ দিন")
                                                },
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        viewModel.clearInviteLookup()
                        onDismiss()
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("join_group_close_button")
                ) {
                    Text(str("Close", "বন্ধ করুন"))
                }
            }
        }
    }
}
