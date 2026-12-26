package com.lilybloom.music.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.sharedui.resources.*
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.lyrics.lyricTimelinePositionMs
import com.lilybloom.music.data.lyrics.lyricActiveLineIndex
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.ui.rememberIsForeground
import kotlin.math.abs
import kotlinx.coroutines.flow.first

/** The current lyric, one line, directly above the scrubber. */
@Composable
internal fun CurrentLyricStrip(
    lines: List<LyricLine>,
    trackKey: String,
    playhead: LyricPlayhead,
    isPlaying: Boolean,
    durationMs: Long,
    lyricsUnavailable: Boolean,
    loadingText: String,
    onClick: () -> Unit,
) {
    val isSynced = remember(lines) { lines.any { it.timeMs > 0L } }
    // One clock for direction and line alike; two clocks could disagree
    // on the active line at a boundary.
    val clock = rememberLyricClock(
        trackKey, playhead, isPlaying,
        active = isSynced && lines.isNotEmpty(),
    )
    val stripRtl = if (isSynced) {
        rememberStripRtl(lines, trackKey, clock)
    } else {
        false
    }
    val align: Alignment = Alignment.CenterStart

    CompositionLocalProvider(LocalLayoutDirection provides if (stripRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = 6.dp),
        ) {
            if (lines.isNotEmpty()) {
                CurrentLyricLine(
                    lines = lines,
                    trackKey = trackKey,
                    clock = clock,
                    durationMs = durationMs,
                    onClick = onClick,
                    modifier = Modifier
                        .align(align),
                )
            } else if (lyricsUnavailable) {
                LyricsUnavailableLine(
                    trackKey = trackKey,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(align),
                )
            } else {
                LyricsLoadingLine(
                    text = loadingText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(align),
                )
            }
        }
    }
}

/** Whether the strip's current synced line reads right-to-left. */
@Composable
private fun rememberStripRtl(
    lines: List<LyricLine>,
    trackKey: String,
    clock: MutableLongState,
): Boolean {
    val index by remember(lines) {
        derivedStateOf { lyricActiveLineIndex(lines, clock.longValue, { it.timeMs }) }
    }
    val current = lines.getOrNull(index)
    val instrumental = current == null || current.isGap
    val firstSung = remember(lines) { lines.indexOfFirst { !it.isGap } }
    val intro = instrumental && firstSung >= 0 && index < firstSung
    val introLines = stringArrayResource(Res.array.lyrics_intro_lines)
    val introLine = remember(trackKey) { introLines.random() }
    val activeText = when {
        intro -> introLine
        instrumental -> stringResource(Res.string.instrumental)
        else -> current?.text ?: ""
    }
    return isRtl(activeText)
}

/** What the lyrics read the playhead through: the player's latest reading. */
@Stable
internal class LyricPlayhead(
    private val position: ReadOnlyPlaybackPosition,
    private val offsetMs: State<Int>,
    private val mapping: State<LyricTimelineMapping>,
) {
    // Timeline mapping first, then the listener offset; zero house shift.
    val positionMs: Long
        get() = lyricWordPositionMs(
            lyricTimelinePositionMs(position.positionMs, mapping.value), offsetMs.value,
        )

    val sampledAtNanos: Long get() = position.sampledAtNanos

    /** Changes whenever the lyrics are meant to jump: the player seeking. */
    val discontinuity: Long
        get() = (position.sampledSeeks.toLong() shl 32) or
            ((offsetMs.value * 31 + lyricMappingDiscontinuityKey(mapping.value))
                .toLong() and 0xFFFF_FFFFL)

    fun reading(isPlaying: Boolean): LyricClockReading {
        val sampledAt = sampledAtNanos
        return LyricClockReading(
            positionMs = positionMs,
            sampledAtMs = if (sampledAt > 0L) nanosToMs(sampledAt) else Double.NaN,
            discontinuity = discontinuity,
            isPlaying = (position.isPlaying ?: isPlaying) && position.advancing,
        )
    }
}

@Composable
internal fun rememberLyricPlayhead(
    position: ReadOnlyPlaybackPosition,
    mapping: LyricTimelineMapping = LyricTimelineMapping.Identity,
): LyricPlayhead {
    val offset = PlayerSettings.lyricsOffsetMs.collectAsStateWithLifecycle()
    val mappingState = rememberUpdatedState(mapping)
    return remember(position, offset) { LyricPlayhead(position, offset, mappingState) }
}

private fun nanosToMs(nanos: Long): Double = nanos / 1_000_000.0

/** The song position, ticking every frame. */
@Composable
internal fun rememberLyricClock(
    trackKey: Any,
    playhead: LyricPlayhead,
    isPlaying: Boolean,
    active: Boolean = true,
): MutableLongState {
    val clock = remember(trackKey) {
        mutableLongStateOf(Snapshot.withoutReadObservation { playhead.positionMs })
    }
    val engine = remember(trackKey) { LyricClock(clock.longValue) }

    val foreground = rememberIsForeground()
    LaunchedEffect(engine, playhead, isPlaying, active, foreground) {
        snapshotFlow { playhead.reading(isPlaying) }.collect { reading ->
            engine.observe(reading, nanosToMs(System.nanoTime()), active && foreground)?.let {
                clock.longValue = it
            }
        }
    }

    LaunchedEffect(engine, playhead, isPlaying, active, foreground) {
        if (!isPlaying || !active || !foreground) return@LaunchedEffect
        engine.restart()
        while (true) {
            withFrameNanos { frameNanos ->
                val system = System.nanoTime()
                val now = if (abs(system - frameNanos) < SAME_CLOCK_NANOS) frameNanos else system
                clock.longValue = engine.frame(nanosToMs(now), playhead.reading(isPlaying))
            }
        }
    }
    return clock
}

/** A frame time this close to [System.nanoTime] is on the same clock. */
private const val SAME_CLOCK_NANOS = 250_000_000L

/**
 * Unknown reads at identity position, so it shares Identity's key:
 * learning only that alignment is unknown must not jump the clock.
 */
internal fun lyricMappingDiscontinuityKey(mapping: LyricTimelineMapping): Int =
    when (mapping) {
        LyricTimelineMapping.Identity, LyricTimelineMapping.Unknown -> 0
        is LyricTimelineMapping.Offset -> mapping.offsetMs.hashCode()
        is LyricTimelineMapping.Segments -> mapping.hashCode()
    }
