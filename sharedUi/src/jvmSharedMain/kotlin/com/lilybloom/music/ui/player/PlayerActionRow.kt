package com.lilybloom.music.ui.player

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import com.lilybloom.music.sharedui.resources.*

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.icons.LilyBloomIcons
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt

/** Lyrics, output (and party when shown), and queue in every player pane. */
@Composable
internal fun PlayerActionRow(
    lyricsOpen: Boolean,
    queueOpen: Boolean,
    repeatMode: Int,
    shuffleEnabled: Boolean,
    queueRepeatBadgePresence: State<Float>,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onOpenOutput: () -> Unit,
    onListenTogether: () -> Unit,
    /** Opens [ListenTogetherMembersSheet] rather than settings directly. */
    onOpenListenTogetherMembers: () -> Unit,
) {
    val showPartyButton by PlayerSettings.showListenTogetherButton.collectAsStateWithLifecycle()
    val inParty = rememberPartyBadge().inParty
    val compact = !showPartyButton && !inParty
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val edgeInset = ((maxWidth - BOTTOM_ACTION_SIZE * 2 - pillWidth(3)) / 4).coerceAtLeast(0.dp)
        val compactInset = ((maxWidth - BOTTOM_ACTION_SIZE * 2 - pillWidth(2)) / 4).coerceAtLeast(0.dp)
        val closeIn = compactInset - edgeInset
        val compactness = animateFloatAsState(
            targetValue = if (compact) 1f else 0f,
            animationSpec = tween(220),
            label = "actionRowCompact",
        )
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = edgeInset),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset((closeIn.toPx() * compactness.value).roundToInt(), 0) },
            ) {
                BottomGlyph(
                    icon = LilyBloomIcons.LyricsQuote,
                    contentDescription = stringResource(if (lyricsOpen) Res.string.close_lyrics else Res.string.open_lyrics),
                    onClick = onToggleLyrics,
                    highlighted = lyricsOpen,
                    vibrant = true,
                )
            }
            OutputPartyPill(
                onOutput = onOpenOutput,
                onParty = onListenTogether,
                onOpenMembers = onOpenListenTogetherMembers,
            )
            val (badgeIcon, badgeStatus) = when {
                repeatMode == RepeatModes.ONE -> LilyBloomIcons.QueueRepeatOne to Res.string.repeat_one
                shuffleEnabled -> LilyBloomIcons.Shuffle to Res.string.shuffle_on
                repeatMode == RepeatModes.ALL -> LilyBloomIcons.QueueRepeat to Res.string.repeat_all
                else -> null to null
            }
            val blendInParent = badgeIcon != null && LocalPlayerChrome.current
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .offset { IntOffset(-(closeIn.toPx() * compactness.value).roundToInt(), 0) }
                    .then(if (badgeIcon != null) Modifier.queueRepeatDisc(queueRepeatBadgePresence) else Modifier)
                    .then(
                        when {
                            blendInParent && queueOpen && !BOTTOM_ROW_BRIGHT -> Modifier.additiveChrome(true)
                            blendInParent -> Modifier.brightRowChrome(blendInParent)
                            badgeIcon != null -> Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            else -> Modifier
                        },
                    ),
            ) {
                BottomGlyph(
                    icon = LilyBloomIcons.Queue,
                    contentDescription = stringResource(Res.string.up_next),
                    onClick = onToggleQueue,
                    highlighted = queueOpen,
                    haptic = if (queueOpen) Haptic.Tap else Haptic.Expand,
                    vibrant = true,
                    statusDescription = if (!queueOpen && badgeStatus != null) stringResource(badgeStatus) else null,
                    blendInParent = blendInParent,
                )
                if (badgeIcon != null) {
                    QueueRepeatBadge(badgeIcon, queueRepeatBadgePresence, blendInParent, Modifier.matchParentSize())
                }
            }
        }
    }
}
