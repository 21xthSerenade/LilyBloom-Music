package com.lilybloom.music.wear.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.onClick
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.Text
import com.lilybloom.music.wear.R
import com.lilybloom.music.wear.data.NowPlaying
import com.lilybloom.music.wear.data.PartyState
import com.lilybloom.music.wear.data.Volume
import kotlinx.coroutines.delay
import kotlin.math.abs

/** What the player can ask of the phone. */
class PlayerActions(
    val togglePlay: () -> Unit,
    val next: () -> Unit,
    val previous: () -> Unit,
    val toggleLike: () -> Unit,
    val volume: (Int) -> Unit,
    val seekTo: (Long) -> Unit,
    val openQueue: () -> Unit,
    val openMore: () -> Unit,
    val openParty: () -> Unit = {},
)

/** The phone's player, on a round screen. */
@Composable
fun NowPlayingScreen(
    np: NowPlaying,
    artwork: ImageBitmap?,
    volume: Volume?,
    actions: PlayerActions,
    party: PartyState? = null,
) {
    val view = LocalView.current
    val latestHapticsEnabled by rememberUpdatedState(np.hapticFeedback)
    var rotary by remember { mutableFloatStateOf(0f) }
    var volumeNudge by remember { mutableIntStateOf(0) }

    var scrubMs by remember { mutableStateOf<Long?>(null) }
    var scrubHeld by remember { mutableStateOf(false) }
    var scrubActivity by remember { mutableIntStateOf(0) }
    fun scrubBy(deltaMs: Long) {
        val from = scrubMs ?: return
        scrubMs = (from + deltaMs).coerceIn(0L, np.durationMs.coerceAtLeast(0L))
        scrubActivity++
    }
    fun commitScrub() {
        scrubMs?.let(actions.seekTo)
        scrubMs = null
        scrubHeld = false
    }
    LaunchedEffect(scrubActivity, scrubHeld) {
        if (scrubMs == null || scrubHeld) return@LaunchedEffect
        delay(SCRUB_SETTLE_MS)
        commitScrub()
    }
    LaunchedEffect(np.mediaId) {
        scrubMs = null
        scrubHeld = false
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onRotaryScrollEvent { event ->
                val px = event.verticalScrollPixels
                val steps = if (abs(px) >= ROTARY_STEP_PX) {
                    rotary = 0f
                    if (px > 0) 1 else -1
                } else {
                    rotary += px
                    (rotary / ROTARY_STEP_PX).toInt().also { rotary -= it * ROTARY_STEP_PX }
                }
                if (steps != 0) {
                    if (scrubMs != null) {
                        scrubBy(steps * SCRUB_STEP_MS)
                    } else {
                        actions.volume(steps)
                        volumeNudge++
                    }
                    if (latestHapticsEnabled) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
                true
            }
            .requestFocusOnHierarchyActive()
            .focusable(),
    ) {
        val w = maxWidth
        val h = maxHeight

        MeshBackground(np.colors)

        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(h * if (party?.inParty == true) 0.09f else 0.15f))
            key(np.mediaId) {
                Text(
                    text = np.title,
                    style = WearType.title,
                    color = Color.White,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .widthIn(max = w * 0.72f)
                        .basicMarquee(iterations = 2, initialDelayMillis = 1_200, repeatDelayMillis = 2_000),
                )
            }
            Text(
                text = np.artist,
                style = WearType.subtitle,
                color = Color.White.copy(alpha = 0.66f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = w * 0.64f),
            )

            if (party != null && party.inParty) {
                Spacer(Modifier.height(h * 0.015f))
                GlassPill(
                    text = stringResource(R.string.party_chip, party.code.orEmpty(), party.members),
                    onClick = actions.openParty,
                )
            }

            Spacer(Modifier.height(h * 0.035f))

            Row(verticalAlignment = Alignment.CenterVertically) {
                GlyphButton(
                    icon = R.drawable.ic_previous,
                    description = stringResource(R.string.previous),
                    size = w * 0.2f,
                    iconSize = w * 0.105f,
                    onClick = actions.previous,
                )
                Spacer(Modifier.width(w * 0.015f))
                PlayDisc(
                    np = np,
                    artwork = artwork,
                    size = h * 0.40f,
                    scrubMs = scrubMs,
                    onToggle = actions.togglePlay,
                    onScrubStart = {
                        scrubHeld = true
                        scrubMs = np.positionAt(System.currentTimeMillis())
                        scrubActivity++
                    },
                    onScrubBy = ::scrubBy,
                    onScrubRelease = {
                        scrubHeld = false
                        scrubActivity++
                    },
                    onCommit = ::commitScrub,
                )
                Spacer(Modifier.width(w * 0.015f))
                GlyphButton(
                    icon = R.drawable.ic_next,
                    description = stringResource(R.string.next),
                    size = w * 0.2f,
                    iconSize = w * 0.105f,
                    enabled = np.hasNext,
                    onClick = actions.next,
                )
            }

            Spacer(Modifier.height(h * 0.025f))

            if (party != null && party.lyricLine.isNotBlank()) {
                Text(
                    text = party.lyricLine,
                    style = WearType.rowSub,
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = w * 0.78f),
                )
                if (party.lyricNext.isNotBlank()) {
                    Text(
                        text = party.lyricNext,
                        style = WearType.caption,
                        color = Color.White.copy(alpha = 0.45f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = w * 0.7f),
                    )
                }
                Spacer(Modifier.height(h * 0.015f))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(w * 0.045f)) {
                val chip = w * 0.155f
                val glyph = w * 0.075f
                if (np.canLike) GlyphButton(
                    icon = if (np.liked) R.drawable.ic_heart_filled else R.drawable.ic_heart,
                    description = stringResource(if (np.liked) R.string.loved else R.string.love),
                    size = chip,
                    iconSize = glyph,
                    tint = if (np.liked) AccentRed else Color.White,
                    background = Color.White.copy(alpha = 0.14f),
                    onClick = actions.toggleLike,
                )
                GlyphButton(
                    icon = R.drawable.ic_queue,
                    description = stringResource(R.string.up_next),
                    size = chip,
                    iconSize = glyph,
                    background = Color.White.copy(alpha = 0.14f),
                    onClick = actions.openQueue,
                )
                GlyphButton(
                    icon = R.drawable.ic_more,
                    description = stringResource(R.string.more),
                    size = chip,
                    iconSize = glyph,
                    background = Color.White.copy(alpha = 0.14f),
                    onClick = actions.openMore,
                )
            }
        }

        VolumeReadout(volume = volume, nudge = volumeNudge, edgeInset = 5.dp)
    }
}

