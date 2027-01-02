package com.lilybloom.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.HowToVote
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.ui.player.PlayerScrubber
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.icons.SfIcons
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RoomSongCard(state: ListenTogether.State, onBack: () -> Unit, compact: Boolean = false) {
    val track = state.playback.track
    val locked = state.controlsLocked
    var positionMs by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(state.playback.seq, state.playback.isPlaying) {
        while (true) {
            positionMs = ListenTogether.partyPositionMs() ?: 0L
            delay(if (state.playback.isPlaying) 250L else 1_000L)
        }
    }
    val localDurationMs by ListenTogether.localTrackDurationMs.collectAsStateWithLifecycle()
    val durationMs = track?.durationMs?.takeIf { it > 0L }
        ?: state.queue.items.firstOrNull { it.videoId == track?.videoId }?.durationMs?.takeIf { it > 0L }
        ?: localDurationMs
    val voted = state.you?.memberId != null && state.you?.memberId in state.playback.skipVoters
    Column(
        Modifier
            .fillMaxWidth()
            .roomGlass(
                RoundedCornerShape(24.dp),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            .padding(horizontal = 8.dp, vertical = if (compact) 6.dp else 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (track?.thumbnailUrl != null) {
                AsyncImage(
                    model = track.thumbnailUrl.artworkAt(256),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(if (compact) 48.dp else 64.dp).clip(RoundedCornerShape(14.dp)),
                )
            } else {
                Box(
                    Modifier.size(if (compact) 48.dp else 64.dp).clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(SfIcons.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = track?.title?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.listen_together_nothing_playing),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee(),
                )
                Text(
                    text = track?.artist.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        run {
            Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                PlayerScrubber(
                    shown = {
                        scrubbing ?: if (durationMs > 0L) {
                            (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                    },
                    durationMs = durationMs,
                    loading = false,
                    mixing = false,
                    transitionWindow = null,
                    onScrub = { if (!locked) scrubbing = it },
                    onScrubFinished = {
                        if (!locked) {
                            scrubbing?.let { ListenTogether.seek((it * durationMs).toLong()) }
                        }
                        scrubbing = null
                    },
                    wavy = true,
                    isPlaying = state.playback.isPlaying,
                    activeColor = MaterialTheme.colorScheme.onSurface,
                    inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.26f),
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                .roomGlass(
                    RoundedCornerShape(percent = 50),
                    fallbackColor = Color.Transparent,
                    glassAlpha = 0.25f,
                )
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = { ListenTogether.shuffleQueue() }, enabled = !locked) {
                Icon(
                    Icons.Rounded.Shuffle,
                    contentDescription = stringResource(R.string.listen_together_shuffle),
                    tint = if (state.playback.shuffleEnabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(if (state.playback.shuffleEnabled) 26.dp else 22.dp),
                )
            }
            IconButton(onClick = { ListenTogether.previous() }, enabled = !locked) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(30.dp))
            }
            IconButton(
                onClick = {
                    if (state.playback.isPlaying) ListenTogether.pause() else ListenTogether.play()
                },
                enabled = !locked && track != null,
                modifier = Modifier.size(56.dp),
            ) {
                Icon(
                    if (state.playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(40.dp),
                )
            }
            IconButton(onClick = { ListenTogether.next() }, enabled = !locked) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(30.dp))
            }
            IconButton(
                onClick = {
                    ListenTogether.setRepeat(
                        when (state.playback.repeatMode) {
                            "off" -> "all"
                            "all" -> "one"
                            else -> "off"
                        },
                    )
                },
                enabled = !locked,
            ) {
                Icon(
                    if (state.playback.repeatMode == "one") Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = stringResource(R.string.listen_together_repeat),
                    tint = if (state.playback.repeatMode == "off") {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
            var voteNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(state.playback.skipVoteEndsAtMs) {
                while (state.playback.skipVoteEndsAtMs > System.currentTimeMillis()) {
                    voteNowMs = System.currentTimeMillis()
                    delay(500)
                }
                voteNowMs = System.currentTimeMillis()
            }
            val voteSecondsLeft = ((state.playback.skipVoteEndsAtMs - voteNowMs) / 1000L)
                .coerceAtLeast(0L).toInt()
            val voteActive = state.playback.skipVotes > 0 && voteSecondsLeft > 0
            TextButton(
                onClick = { ListenTogether.voteSkip() },
                enabled = track != null && !(voted && voteActive),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                ),
            ) {
                Icon(Icons.Rounded.HowToVote, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    if (voteActive) {
                        stringResource(
                            R.string.listen_together_vote_skip_timer,
                            state.playback.skipVotes,
                            voteSecondsLeft,
                        )
                    } else {
                        stringResource(R.string.listen_together_vote_skip)
                    },
                )
            }
        }
    }
}

@Composable
internal fun RoomInfoPill(state: ListenTogether.State, onShareInvite: () -> Unit, onMembers: () -> Unit, onQueue: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoomInfoChip(
            text = state.members.size.toString(),
            modifier = Modifier.weight(0.7f),
            icon = true,
            onClick = onMembers,
        )
        RoomInfoChip(
            text = stringResource(R.string.listen_together_queue_count, state.queue.items.size),
            modifier = Modifier.weight(1f),
            onClick = onQueue,
        )
        RoomInfoChip(
            text = stringResource(R.string.listen_together_invite_code, state.code.orEmpty()),
            modifier = Modifier.weight(1.2f),
            accent = true,
            onClick = onShareInvite,
        )
    }
}

@Composable
private fun RoomInfoChip(
    text: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    icon: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Box(
        modifier
            .roomGlass(
                RoundedCornerShape(percent = 50),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            .then(
                if (onClick != null) {
                    Modifier.combinedClickable(
                        onClick = { onClick.invoke() },
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon) {
                Icon(
                    Icons.Rounded.Groups,
                    contentDescription = stringResource(R.string.listen_together_listening_count, text.toIntOrNull() ?: 0),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal,
            color = if (accent) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun RoomTabs(selected: RoomTab, onSelect: (RoomTab) -> Unit) {
    val labels = listOf(
        RoomTab.Chat to stringResource(R.string.listen_together_chat),
        RoomTab.Lyrics to stringResource(R.string.listen_together_tab_lyrics),
        RoomTab.Queue to stringResource(R.string.queue),
        RoomTab.Members to stringResource(R.string.listen_together_tab_members),
    )
    Row(
        Modifier
            .fillMaxWidth()
            .roomGlass(
                RoundedCornerShape(percent = 50),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            .padding(4.dp),
    ) {
        labels.forEach { (tab, label) ->
            val active = tab == selected
            Box(
                Modifier
                    .weight(1f)
                    .then(
                        if (active) {
                            Modifier.roomGlass(
                                RoundedCornerShape(percent = 50),
                                fallbackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                                glassAlpha = 0.55f,
                            )
                        } else {
                            Modifier.clip(RoundedCornerShape(percent = 50))
                        },
                    )
                    .clickable { onSelect(tab) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                )
            }
        }
    }
}
