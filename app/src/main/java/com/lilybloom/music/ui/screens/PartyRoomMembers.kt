package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.components.IosDropdownMenu
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.iosMenuPanel
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.PartyMember
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.components.IosSwitch

@Composable
internal fun RoomMembers(state: ListenTogether.State, onLeave: () -> Unit) {
    val you = state.you
    var showBanned by remember { mutableStateOf(false) }
    val canModerateRoom = you?.isHost == true || you?.isCoHost == true
    Column(Modifier.fillMaxSize()) {
        if (canModerateRoom) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.listen_together_host_only),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.listen_together_host_only_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IosSwitch(
                    checked = state.hostOnlyControl,
                    onCheckedChange = { ListenTogether.setHostOnlyControl(it) },
                    enabled = you?.isHost == true,
                )
            }
        }
        if (canModerateRoom) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                MemberTabPill(
                    label = stringResource(R.string.listen_together_members_tab),
                    selected = !showBanned,
                    modifier = Modifier.weight(1f),
                ) { showBanned = false }
                MemberTabPill(
                    label = stringResource(R.string.listen_together_banned_tab),
                    selected = showBanned,
                    modifier = Modifier.weight(1f),
                ) { showBanned = true }
            }
        }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        ) {
            if (showBanned && canModerateRoom) {
                if (state.bannedMembers.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.listen_together_no_banned),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp),
                        )
                    }
                }
                itemsIndexed(state.bannedMembers, key = { _, member -> member.memberId }) { _, member ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (member.avatarUrl != null) {
                            AsyncImage(
                                model = member.avatarUrl.artworkAt(128),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(42.dp).clip(CircleShape),
                            )
                        } else {
                            Box(
                                Modifier.size(42.dp).clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = member.displayName.take(1)
                                        .uppercase(java.util.Locale.getDefault()),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = member.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { ListenTogether.unban(member.memberId) }) {
                            Text(stringResource(R.string.listen_together_unban))
                        }
                    }
                }
            } else {
                itemsIndexed(state.members, key = { _, member -> member.memberId }) { _, member ->
                    RoomMemberRow(state, member)
                }
            }
        }
        TextButton(
            onClick = onLeave,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.14f))
                .border(
                    0.5.dp,
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f),
                    RoundedCornerShape(percent = 50),
                ),
        ) {
            Text(
                text = stringResource(R.string.listen_together_leave),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun RoomMemberRow(state: ListenTogether.State, member: PartyMember) {
    val you = state.you
    val isYou = member.memberId == you?.memberId
    val canModerate = (you?.isHost == true || you?.isCoHost == true) && !member.isHost && !isYou
    var menuOpen by remember(member.memberId) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (member.avatarUrl != null) {
            AsyncImage(
                model = member.avatarUrl.artworkAt(128),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(42.dp).clip(CircleShape),
            )
        } else {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = member.displayName.take(1).uppercase(java.util.Locale.getDefault()),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = member.displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val role = when {
                member.isHost -> stringResource(R.string.listen_together_host)
                member.isCoHost -> stringResource(R.string.listen_together_co_host)
                !member.connected -> stringResource(R.string.listen_together_away)
                else -> null
            }
            val muted = if (member.chatMuted) {
                if (isYou) {
                    stringResource(R.string.listen_together_chat_muted)
                } else {
                    stringResource(R.string.listen_together_chat_muted_other, member.displayName)
                }
            } else {
                null
            }
            val subtitle = if (member.chatMuted && !isYou) {
                muted
            } else {
                listOfNotNull(role, muted).joinToString(" · ")
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (member.chatMuted) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        if (isYou) {
            Text(
                text = stringResource(R.string.listen_together_you),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (canModerate || (you?.isHost == true && !member.isHost && !isYou)) {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.more),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IosDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (you?.isHost == true) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (member.isCoHost) R.string.listen_together_remove_co_host
                                        else R.string.listen_together_make_co_host,
                                    ),
                                )
                            },
                            onClick = {
                                menuOpen = false
                                ListenTogether.setCoHost(member.memberId, !member.isCoHost)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (member.chatMuted) R.string.listen_together_chat_unmute
                                    else R.string.listen_together_chat_mute,
                                ),
                            )
                        },
                        onClick = {
                            menuOpen = false
                            ListenTogether.setChatMuted(member.memberId, !member.chatMuted)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.listen_together_remove)) },
                        onClick = {
                            menuOpen = false
                            ListenTogether.kick(member.memberId)
                        },
                    )
                }
            }
        }
    }
}


@Composable
private fun MemberTabPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier.height(36.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(
                if (selected) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.surface.copy(alpha = 0.14f),
            )
            .border(
                0.5.dp,
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f),
                RoundedCornerShape(percent = 50),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.surface
            else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}
