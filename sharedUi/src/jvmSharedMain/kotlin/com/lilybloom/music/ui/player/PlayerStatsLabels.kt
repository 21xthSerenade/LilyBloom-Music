package com.lilybloom.music.ui.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.isSpecified
import com.lilybloom.music.sharedui.resources.*

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.settings.TrackAnalysisState
import com.lilybloom.music.data.settings.AudioQuality
import com.lilybloom.music.data.model.Song

/** The two lines naming what the player is playing out of. */
internal data class PlaybackOriginParts(val label: String, val source: String)

/** "Playing from …", "Played by …" or the radio station, split into label and source. */
@Composable
internal fun playbackOriginParts(song: Song, playedBy: String?): PlaybackOriginParts {
    val source = playedBy ?: song.radioName ?: song.playbackSource ?: song.albumName
        ?: stringResource(Res.string.queue)
    val formatted = when {
        playedBy != null -> stringResource(Res.string.played_by, source)
        song.radioName != null -> stringResource(Res.string.playing_radio, source)
        else -> stringResource(Res.string.playing_from, source)
    }
    val label = formatted
        .replace(source, "")
        .trim()
        .trim(':', '：', '-', '–', '—')
        .trim()
        .ifBlank { formatted }
    return PlaybackOriginParts(label = label, source = source)
}

/** "Playing from …", "Played by …" or the radio station on one line. */
@Composable
internal fun playbackOriginText(song: Song, playedBy: String?): String =
    playedBy?.let {
        stringResource(Res.string.played_by, it)
    } ?: song.radioName?.let {
        stringResource(Res.string.playing_radio, it)
    } ?: stringResource(
        Res.string.playing_from,
        song.playbackSource ?: song.albumName ?: stringResource(Res.string.queue),
    )

/** The two-line caption naming what the player is playing out of. */
@Composable
internal fun PlaybackOriginCaption(
    parts: PlaybackOriginParts,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chrome = LocalPlayerChrome.current
    val shadow = Shadow(
        color = Color.Black.copy(alpha = 0.55f),
        offset = Offset(0f, 1f),
        blurRadius = 4f,
    )
    Column(
        modifier = modifier
            .widthIn(max = 190.dp)
            .additiveChrome(chrome)
            .clickable(onClick = onClick),
    ) {
        Text(
            text = parts.label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold,
                shadow = shadow,
            ),
            color = Color.White.copy(alpha = if (chrome) CHROME_FULL_ALPHA else 1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = parts.source,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Normal,
                shadow = shadow,
            ),
            color = Color.White.copy(alpha = if (chrome) CHROME_FULL_ALPHA * 0.78f else 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The quality badge between the timestamps — "Lossless", "Hi-Res". */
@Composable
internal fun PlaybackQualityLabel(
    song: Song,
    isLoading: Boolean,
    modifier: Modifier = Modifier,
) {
    val wifiQuality by PlayerSettings.audioQualityWifi.collectAsStateWithLifecycle()
    val cellularQuality by PlayerSettings.audioQualityCellular.collectAsStateWithLifecycle()
    val metered by PlayerSettings.meteredConnection.collectAsStateWithLifecycle()
    val ceilingOverride by PlayerSettings.streamCeilingOverride.collectAsStateWithLifecycle()
    val nerdStats by NerdStats.current.collectAsStateWithLifecycle()
    val chosenQuality = if (metered == true) cellularQuality else wifiQuality
    val effectiveQuality = ceilingOverride
        ?.takeIf { it.ordinal < chosenQuality.ordinal }
        ?: chosenQuality
    val racingLossless by NerdStats.racingLossless.collectAsStateWithLifecycle()
    LosslessOrStats(
        isLoading = isLoading,
        stillRacing = song.videoId in racingLossless,
        losslessRequested = effectiveQuality == AudioQuality.LOSSLESS,
        nerdStats = nerdStats,
        modifier = modifier,
    )
}

/** The foot of the sleeve: the Best Part button while there is one to offer. */
@Composable
internal fun SleeveNerdStats(
    song: Song,
    modifier: Modifier = Modifier,
    /** The button under the stats; nothing where the player offers none. */
    bestPart: @Composable () -> Unit = {},
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        bestPart()
    }
}

/** The measured stream line ("Opus · 48.0 kHz · 162 kbps · Stereo"). */
@Composable
internal fun StreamStatsLine(song: Song, modifier: Modifier = Modifier) {
    val showNerdStats by PlayerSettings.showNerdStats.collectAsStateWithLifecycle()
    if (showNerdStats) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            NerdStatsLines(song)
        }
    }
}

/** The measured stream line in small type, for under the artist when volume is hidden. */
@Composable
internal fun CompactStreamStatsLine(song: Song, modifier: Modifier = Modifier) {
    val showNerdStats by PlayerSettings.showNerdStats.collectAsStateWithLifecycle()
    val nerdStats by NerdStats.current.collectAsStateWithLifecycle()
    if (!showNerdStats) return
    nerdStats?.describe()?.let { stats ->
        Text(
            text = stats,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
            color = chromeWhite(0.55f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier.additiveChrome(LocalPlayerChrome.current),
        )
    }
}

/** Stats for nerds: the measured stream, and under it what Automix's analysis is doing. */
@Composable
private fun NerdStatsLines(song: Song) {
    val nerdStats by NerdStats.current.collectAsStateWithLifecycle()
    val smartFadeOn by PlayerSettings.smartFadeEnabled.collectAsStateWithLifecycle()
    val smartAnalysis by PlayerSettings.smartAnalysis.collectAsStateWithLifecycle()
    val automixDetail by PlayerSettings.automixDetail.collectAsStateWithLifecycle()
    val inParty by remember {
        PlayerPlatform.host.party.map { it.inParty }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = PlayerPlatform.host.party.value.inParty)
    val karaokeOn by PlayerSettings.karaokeEnabled.collectAsStateWithLifecycle()
    val cooling by PlayerSettings.automixCooling.collectAsStateWithLifecycle()
    val nerdStyle = MaterialTheme.typography.labelSmall.copy(
        shadow = Shadow(
            color = Color.Black.copy(alpha = 0.55f),
            offset = Offset(0f, 1f),
            blurRadius = 4f,
        ),
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        nerdStats?.describe()?.let { stats ->
            Text(
                text = stats,
                style = nerdStyle,
                color = Color.White.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        if (smartFadeOn) {
            Text(
                text = when {
                    inParty -> stringResource(Res.string.automix_stopped_in_party)
                    karaokeOn -> stringResource(Res.string.automix_stopped_karaoke)
                    song.isVideoOrigin ->
                        stringResource(Res.string.automix_not_supported_video)
                    cooling && (
                        smartAnalysis.current == TrackAnalysisState.WAITING ||
                            smartAnalysis.next == TrackAnalysisState.WAITING
                        ) -> stringResource(Res.string.automix_waiting_cool)
                    automixDetail != null -> automixDetail!!
                    else -> stringResource(
                        Res.string.automix_analysis_status,
                        smartAnalysis.current.localizedLabel(),
                        smartAnalysis.next.localizedLabel(),
                    )
                },
                style = nerdStyle,
                color = Color.White.copy(alpha = 0.5f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** The gap between the two timestamps under the seek bar. */
@Composable
private fun LosslessOrStats(
    isLoading: Boolean,
    stillRacing: Boolean,
    losslessRequested: Boolean,
    nerdStats: NerdStats.Snapshot?,
    modifier: Modifier = Modifier,
) {
    when {
        (stillRacing && nerdStats?.isLossless != true) ||
            (isLoading && losslessRequested && nerdStats == null) -> LosslessLabel(
            text = stringResource(Res.string.upgrading_quality),
            iconPainter = painterResource(Res.drawable.ic_lossless),
            pulsing = true,
            animated = false,
            modifier = modifier,
        )
        nerdStats?.isLossless == true -> LosslessLabel(
            text = stringResource(if (nerdStats.isHiRes) Res.string.hi_res_lossless else Res.string.lossless),
            iconPainter = painterResource(Res.drawable.ic_lossless),
            animated = true,
            modifier = modifier,
        )
        nerdStats?.isDolbyAtmos == true -> LosslessLabel(
            text = "Dolby Atmos",
            animated = true,
            iconPainter = painterResource(Res.drawable.ic_dolby_atmos),
            modifier = modifier,
        )
        nerdStats?.isHiQuality == true -> LosslessLabel(
            text = stringResource(Res.string.high_quality),
            animated = false,
            iconPainter = rememberVectorPainter(Icons.Rounded.Headphones),
            iconSize = 13.dp,
            modifier = modifier,
        )
        else -> {}
    }
}

/** A quality glyph ahead of the status label. */
@Composable
private fun LosslessLabel(
    text: String,
    animated: Boolean,
    iconPainter: Painter,
    modifier: Modifier = Modifier,
    /** Fades the whole label in and out, for a state that is still in progress. */
    pulsing: Boolean = false,
    /** Unspecified draws [iconPainter] at its own size. */
    iconSize: Dp = Dp.Unspecified,
) {
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val pulse = if (pulsing && !reduceAnimation) {
        rememberInfiniteTransition(label = "upgradingPulse").animateFloat(
            initialValue = 1f,
            targetValue = UPGRADING_PULSE_LOW,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = UPGRADING_PULSE_MS, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "upgradingPulseAlpha",
        )
    } else {
        null
    }
    val chrome = LocalPlayerChrome.current
    val dodged = chrome && SCRUBBER_LABELS_DODGED && !animated
    Row(
        modifier = modifier
            .graphicsLayer {
                alpha = pulse?.value ?: 1f
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .then(if (dodged) Modifier.brightRowChrome(true) else Modifier.additiveChrome(chrome)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (dodged) brightRowInk() else chromeWhite(if (animated) 0.7f else 0.45f)
        Icon(
            painter = iconPainter,
            contentDescription = null,
            tint = tint,
            modifier = if (iconSize.isSpecified) Modifier.size(iconSize) else Modifier,
        )
        Spacer(Modifier.width(4.dp))
        if (animated) {
            ShimmerText(text = text)
        } else {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = (MaterialTheme.typography.labelMedium.fontSize.value + BADGE_SIZE_BUMP).sp,
                ),
                color = if (dodged) brightRowInk() else chromeWhite(0.45f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The one-line caption Classic keeps above its credits. */
@Composable
internal fun PlaybackOriginCaption(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chrome = LocalPlayerChrome.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            shadow = Shadow(
                color = Color.Black.copy(alpha = 0.55f),
                offset = Offset(0f, 1f),
                blurRadius = 4f,
            ),
        ),
        color = Color.White.copy(alpha = if (chrome) CHROME_FULL_ALPHA else 1f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .additiveChrome(chrome)
            .clickable(onClick = onClick),
    )
}
