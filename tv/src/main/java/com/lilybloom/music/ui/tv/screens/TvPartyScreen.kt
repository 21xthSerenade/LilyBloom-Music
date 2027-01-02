package com.lilybloom.music.ui.tv.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.data.listentogether.JamInviteLink
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.PartyMember
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.tv.auth.TvQrCodeView
import com.lilybloom.music.ui.tv.components.TvArtwork
import com.lilybloom.music.ui.tv.components.TvButton
import com.lilybloom.music.ui.tv.components.TvChromePinned
import com.lilybloom.music.ui.tv.components.TvListHeader
import com.lilybloom.music.ui.tv.components.TvListRow
import com.lilybloom.music.ui.tv.components.TvTextField
import com.lilybloom.music.ui.tv.theme.TvGlass
import com.lilybloom.music.ui.tv.theme.TvType
import java.util.Locale
import kotlinx.coroutines.launch

private val PartyPresetReactions = listOf("🔥", "❤️", "😂", "👏", "🎉", "😮")

/**
 * Listen Together on the big screen: the same party the phone runs, laid out
 * for a remote. Room code and QR on the left, the shared queue in the middle,
 * chat on the right; every control is a focusable platter.
 */
@Composable
fun TvPartyScreen(
    viewModel: MainViewModel,
    onOpenNowPlaying: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvChromePinned()
    val state by ListenTogether.state.collectAsState()
    val chat by ListenTogether.chatMessages.collectAsState()
    val activity by ListenTogether.activity.collectAsState()
    val typing by ListenTogether.typingNames.collectAsState()
    val signedIn by viewModel.signedIn.collectAsState()
    val pendingInvite by JamInviteLink.pending.collectAsState()
    val scope = rememberCoroutineScope()

    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var nickname by remember { mutableStateOf(ListenTogether.nickname()) }
    var codeInput by remember { mutableStateOf("") }
    var chatInput by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { ListenTogether.ensureConnected() }
    DisposableEffect(Unit) {
        ListenTogether.setScreenActive(true)
        ListenTogether.setChatVisible(true)
        onDispose {
            ListenTogether.setScreenActive(false)
            ListenTogether.setChatVisible(false)
        }
    }

    // An invite link that opened the TV app joins (or switches to) that room.
    LaunchedEffect(pendingInvite) {
        val invite = pendingInvite ?: return@LaunchedEffect
        JamInviteLink.handled()
        if (state.code == invite.code) return@LaunchedEffect
        busy = true
        failure = null
        val target = ListenTogether.resolveSwitchTarget(
            invite.serverUrl,
            ListenTogether.customServerUrl.value,
        )
        failure = when (val result = ListenTogether.switchPartyWithRecovery(target, invite.code)) {
            is ListenTogether.SwitchPartyResult.Success -> null
            is ListenTogether.SwitchPartyResult.TargetFailedRecovered -> result.targetError
            is ListenTogether.SwitchPartyResult.TargetFailedNoParty -> result.targetError
        }
        busy = false
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 48.dp, end = 48.dp, top = 86.dp, bottom = 28.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Listen Together",
                    style = TvType.LargeTitle,
                    color = TvGlass.TextPrimary,
                )
                Text(
                    text = when {
                        !state.inParty -> "Start a party, or join one with its code."
                        state.connection == ListenTogether.Connection.LIVE ->
                            "Room ${state.code} · ${state.members.size} listening"
                        else -> "Room ${state.code} · connecting…"
                    },
                    style = TvType.Callout,
                    color = TvGlass.TextSecondary,
                )
            }
            if (state.inParty) {
                TvButton(text = "Now Playing", onClick = onOpenNowPlaying)
                Spacer(modifier = Modifier.width(10.dp))
                TvButton(
                    text = "Leave",
                    destructive = true,
                    onClick = { scope.launch { ListenTogether.leaveParty() } },
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))

        val problem = failure ?: state.error
        if (!problem.isNullOrBlank()) {
            Text(text = problem, style = TvType.Callout, color = TvGlass.Destructive)
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (!state.inParty) {
            TvPartyLobby(
                signedIn = signedIn,
                busy = busy,
                nickname = nickname,
                onNicknameChange = {
                    nickname = it.take(80)
                    ListenTogether.setNickname(nickname)
                },
                codeInput = codeInput,
                onCodeChange = {
                    codeInput = it.filter(Char::isLetterOrDigit)
                        .uppercase(Locale.ROOT)
                        .take(ListenTogether.CODE_LENGTH)
                    failure = null
                },
                onCreate = {
                    busy = true
                    failure = null
                    scope.launch {
                        failure = ListenTogether.createParty(nickname).exceptionOrNull()?.message
                        busy = false
                    }
                },
                onJoin = {
                    busy = true
                    failure = null
                    scope.launch {
                        failure = ListenTogether.joinParty(codeInput, nickname)
                            .exceptionOrNull()?.message
                        busy = false
                    }
                },
            )
            return@Column
        }

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            // Room, invite and members.
            Column(modifier = Modifier.width(300.dp).fillMaxHeight()) {
                val code = state.code.orEmpty()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TvQrCodeView(
                        content = ListenTogether.inviteLink(code),
                        size = 118.dp,
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = code,
                            style = TvType.LargeTitle.copy(fontSize = 34.sp, letterSpacing = 3.sp),
                            color = TvGlass.TextPrimary,
                        )
                        Text(
                            text = "Scan to join, or enter the code.",
                            style = TvType.Caption,
                            color = TvGlass.TextSecondary,
                        )
                        if (state.maxMembers > 0) {
                            Text(
                                text = "${state.members.size} of ${state.maxMembers} seats",
                                style = TvType.Caption,
                                color = TvGlass.TextTertiary,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (state.you?.isHost == true) {
                    TvListRow(
                        title = "Only I control the music",
                        subtitle = if (state.hostOnlyControl) {
                            "Members can chat and vote, not drive playback."
                        } else {
                            "Everyone can play, pause and queue."
                        },
                        value = if (state.hostOnlyControl) "On" else "Off",
                        onClick = { ListenTogether.setHostOnlyControl(!state.hostOnlyControl) },
                    )
                } else if (state.hostOnlyControl) {
                    Text(
                        text = "The host controls the music in this room.",
                        style = TvType.Caption,
                        color = TvGlass.TextSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                TvListHeader(title = "Members")
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(state.members, key = { it.memberId }) { member ->
                        TvPartyMemberRow(
                            member = member,
                            isYou = member.memberId == state.you?.memberId,
                            youAreHost = state.you?.isHost == true,
                            onToggleCoHost = {
                                ListenTogether.setCoHost(member.memberId, !member.isCoHost)
                            },
                            onKick = { ListenTogether.kick(member.memberId) },
                        )
                    }
                }
            }

            // Now playing, transport and the shared queue.
            Column(modifier = Modifier.weight(1.15f).fillMaxHeight()) {
                val track = state.playback.track
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TvArtwork(
                        url = track?.thumbnailUrl,
                        px = 256,
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.size(64.dp),
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track?.title?.takeIf { it.isNotBlank() } ?: "Nothing playing yet",
                            style = TvType.Headline,
                            color = TvGlass.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = listOfNotNull(
                                track?.artist?.takeIf { it.isNotBlank() },
                                state.playback.startedByName?.let { "picked by $it" },
                            ).joinToString(" · "),
                            style = TvType.Callout,
                            color = TvGlass.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    TvButton(
                        text = "Previous",
                        icon = Icons.Rounded.SkipPrevious,
                        enabled = !state.controlsLocked,
                        onClick = { ListenTogether.previous() },
                    )
                    TvButton(
                        text = if (state.playback.isPlaying) "Pause" else "Play",
                        icon = if (state.playback.isPlaying) {
                            Icons.Rounded.Pause
                        } else {
                            Icons.Rounded.PlayArrow
                        },
                        isPrimary = true,
                        enabled = !state.controlsLocked,
                        onClick = {
                            if (state.playback.isPlaying) ListenTogether.pause()
                            else ListenTogether.play()
                        },
                    )
                    TvButton(
                        text = "Next",
                        icon = Icons.Rounded.SkipNext,
                        enabled = !state.controlsLocked,
                        onClick = { ListenTogether.next() },
                    )
                    TvButton(
                        text = if (state.playback.skipVotes > 0) {
                            "Vote to skip · ${state.playback.skipVotes}"
                        } else {
                            "Vote to skip"
                        },
                        onClick = { ListenTogether.voteSkip() },
                    )
                }
                TvListHeader(title = "Up next together")
                if (state.queue.items.isEmpty()) {
                    Text(
                        text = "The shared queue is empty. Add songs from any phone in the room.",
                        style = TvType.Callout,
                        color = TvGlass.TextSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(
                            state.queue.items,
                            key = { index, item -> "$index:${item.videoId}" },
                        ) { index, item ->
                            TvListRow(
                                title = item.title.ifBlank { "Untitled" },
                                subtitle = item.artist.takeIf { it.isNotBlank() },
                                value = when {
                                    index == state.queue.index -> "Playing"
                                    item.fromAutoplay -> "Autoplay"
                                    else -> null
                                },
                                enabled = !state.controlsLocked,
                                onClick = { ListenTogether.setQueue(state.queue.items, index) },
                            )
                        }
                    }
                }
            }

            // Chat feed with preset reactions.
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                TvListHeader(title = "Room chat")
                val chatState = rememberLazyListState()
                LaunchedEffect(chat.size) {
                    if (chat.isNotEmpty()) chatState.animateScrollToItem(chat.lastIndex)
                }
                LazyColumn(
                    state = chatState,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    itemsIndexed(
                        activity.takeLast(6),
                        key = { index, entry -> "a:$index:${entry.atMs}:${entry.action}" },
                    ) { _, entry ->
                        Text(
                            text = listOf(entry.by, entry.action, entry.detail)
                                .filter { it.isNotBlank() }
                                .joinToString(" "),
                            style = TvType.Caption,
                            color = TvGlass.TextTertiary,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                    }
                    items(chat, key = { it.id }) { message ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .padding(horizontal = 13.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = message.displayName.ifBlank { "Someone" },
                                style = TvType.Caption.copy(fontWeight = FontWeight.W700),
                                color = TvGlass.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when {
                                    message.deleted -> "Message deleted"
                                    message.text.isNotBlank() -> message.text
                                    message.image != null -> "Sent a photo or GIF"
                                    else -> ""
                                },
                                style = TvType.Body,
                                color = TvGlass.TextPrimary,
                            )
                            if (message.reactions.isNotEmpty()) {
                                Text(
                                    text = message.reactions.entries.joinToString("  ") {
                                        "${it.key} ${it.value.size}"
                                    },
                                    style = TvType.Caption,
                                    color = TvGlass.TextSecondary,
                                )
                            }
                        }
                    }
                }
                if (typing.isNotEmpty()) {
                    Text(
                        text = "${typing.joinToString(", ")} is typing…",
                        style = TvType.Caption,
                        color = TvGlass.TextTertiary,
                        modifier = Modifier.padding(vertical = 5.dp),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    PartyPresetReactions.forEach { emoji ->
                        TvButton(text = emoji, onClick = { ListenTogether.sendChat(emoji) })
                    }
                }
                Spacer(modifier = Modifier.height(9.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    TvTextField(
                        value = chatInput,
                        onValueChange = {
                            chatInput = it.take(500)
                            if (it.isNotBlank()) ListenTogether.sendChatTyping()
                        },
                        placeholder = "Message the room",
                        modifier = Modifier.weight(1f),
                        onImeAction = {
                            val text = chatInput.trim()
                            if (text.isNotEmpty()) {
                                ListenTogether.sendChat(text)
                                chatInput = ""
                            }
                        },
                    )
                    TvButton(
                        text = "Send",
                        isPrimary = true,
                        enabled = chatInput.isNotBlank(),
                        onClick = {
                            val text = chatInput.trim()
                            if (text.isNotEmpty()) {
                                ListenTogether.sendChat(text)
                                chatInput = ""
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TvPartyLobby(
    signedIn: Boolean,
    busy: Boolean,
    nickname: String,
    onNicknameChange: (String) -> Unit,
    codeInput: String,
    onCodeChange: (String) -> Unit,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(26.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.material3.Icon(
                    imageVector = Icons.Rounded.Groups,
                    contentDescription = null,
                    tint = TvGlass.TextPrimary,
                    modifier = Modifier.size(36.dp),
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "Same song, same second, every screen in the room.",
                style = TvType.Title,
                color = TvGlass.TextPrimary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Create a room here and phones join by QR or code, " +
                    "or enter a code somebody already shared with you.",
                style = TvType.Callout,
                color = TvGlass.TextSecondary,
            )
            if (!signedIn) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Sign in from the account button to start or join a party.",
                    style = TvType.Callout,
                    color = TvGlass.Destructive,
                )
            }
        }
        Column(modifier = Modifier.width(430.dp)) {
            TvTextField(
                value = nickname,
                onValueChange = onNicknameChange,
                placeholder = "Your name in the room",
            )
            Spacer(modifier = Modifier.height(14.dp))
            TvButton(
                text = if (busy) "Working…" else "Create a party",
                isPrimary = true,
                enabled = signedIn && !busy && ListenTogether.hasServer,
                onClick = onCreate,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(24.dp))
            TvTextField(
                value = codeInput,
                onValueChange = onCodeChange,
                placeholder = "Room code",
                capitalization = KeyboardCapitalization.Characters,
                onImeAction = {
                    if (codeInput.length == ListenTogether.CODE_LENGTH) onJoin()
                },
            )
            Spacer(modifier = Modifier.height(14.dp))
            TvButton(
                text = if (busy) "Working…" else "Join with code",
                enabled = signedIn && !busy && ListenTogether.hasServer &&
                    codeInput.length == ListenTogether.CODE_LENGTH,
                onClick = onJoin,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun TvPartyMemberRow(
    member: PartyMember,
    isYou: Boolean,
    youAreHost: Boolean,
    onToggleCoHost: () -> Unit,
    onKick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TvArtwork(
            url = member.avatarUrl,
            px = 128,
            shape = CircleShape,
            modifier = Modifier.size(34.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = member.displayName.ifBlank { "Listener" } + if (isYou) " (you)" else "",
                style = TvType.Body,
                color = TvGlass.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    member.isHost -> "Host"
                    member.isCoHost -> "Co-host"
                    !member.connected -> "Away"
                    else -> "Listening"
                },
                style = TvType.Caption,
                color = TvGlass.TextSecondary,
            )
        }
        if (youAreHost && !isYou && !member.isHost) {
            TvButton(
                text = if (member.isCoHost) "Co-host ✓" else "Co-host",
                onClick = onToggleCoHost,
            )
            TvButton(text = "Kick", destructive = true, onClick = onKick)
        }
    }
}
