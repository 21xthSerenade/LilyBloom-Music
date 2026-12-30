package com.lilybloom.music.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.R
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.lyrics.lyricTimelinePositionMs
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.ui.player.MotionLyricLine
import com.lilybloom.music.ui.components.rememberVisualPerformancePolicy
import com.lilybloom.music.ui.rememberIsForeground
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal val glassStageTextShadow = Shadow(Color.Black.copy(alpha = 0.38f), Offset(0f, 1f), 5f)

/** The only lyrics-column consumer of per-tick playback position. */
@Composable
internal fun GlassStageCurrentLyricLine(
    line: LyricLine,
    positionState: State<ReadOnlyPlaybackPosition>,
    isPlaying: Boolean,
    textShadow: Shadow,
    ink: Color,
    nextLineStartMs: Long?,
    mapping: LyricTimelineMapping = LyricTimelineMapping.Identity,
    speed: Float = 1f,
) {
    MotionLyricLine(
        line = line,
        position = positionState.value,
        isPlaying = isPlaying,
        style = glassCurrentLyricStyle(MaterialTheme.typography.titleLarge)
            .copy(shadow = textShadow),
        nextLineStartMs = nextLineStartMs,
        color = ink,
        modifier = Modifier.fillMaxWidth(),
        mapping = mapping,
        speed = speed,
        centered = true,
    )
}

@Composable
internal fun GlassStageLyricsColumn(
    lyrics: List<LyricLine>?,
    lyricSubLines: List<LyricLine>?,
    positionState: State<ReadOnlyPlaybackPosition>,
    durationMs: Long,
    isPlaying: Boolean,
    lyricsChecked: Boolean,
    onSeekFraction: (Float) -> Unit,
    style: GlassStageStyle = GlassStageStyle.DarkClear,
    modifier: Modifier = Modifier,
) {
    val policy = rememberVisualPerformancePolicy()
    val ink = glassStageInk(style)
    val textShadow = if (style == GlassStageStyle.LightFrost) {
        Shadow(Color.White.copy(alpha = 0.35f), Offset(0f, 1f), 5f)
    } else {
        glassStageTextShadow
    }
    val pairs = remember(lyrics, lyricSubLines) { glassLyricPairs(lyrics, lyricSubLines) }
    if (pairs.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            if (!lyricsChecked) {
                // Still looking: loading, not "no lyrics".
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        Modifier.size(22.dp), color = ink, strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.floating_lyrics_loading),
                        color = ink.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyLarge.copy(shadow = textShadow),
                    )
                }
            } else {
                Text(
                    stringResource(R.string.glass_stage_no_lyrics),
                    color = ink.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodyLarge.copy(shadow = textShadow),
                )
            }
        }
        return
    }
    // No position read here: the parent must not subscribe to ticks.
    val startTimes = remember(pairs) { pairs.map { it.first.timeMs } }
    val lyricsOffsetMs by AppSettings.lyricsOffsetMs.collectAsStateWithLifecycle()
    val lyricMapping by GlassStageLyricTimeline.mapping.collectAsStateWithLifecycle()
    val playbackSpeed by AppSettings.playbackSpeed.collectAsStateWithLifecycle()
    // Frame clock only near the next line: extrapolate the 500 ms poll
    // sample there so the highlight is not late, sleep otherwise.
    var frameNanos by remember { mutableLongStateOf(0L) }
    val currentIndex by remember(
        startTimes, isPlaying, lyricsOffsetMs, lyricMapping, playbackSpeed,
    ) {
        derivedStateOf {
            val reading = positionState.value
            val extrapolated = if (isPlaying && reading.sampledAtNanos > 0L && frameNanos > 0L) {
                reading.positionMs +
                    (((frameNanos - reading.sampledAtNanos) / 1_000_000L)
                        .coerceAtLeast(0L) * playbackSpeed).toLong()
            } else {
                reading.positionMs
            }
            // Map into the lyric document's timeline before the offset.
            glassActiveLyricIndex(
                startTimes,
                lyricWordPositionMs(
                    lyricTimelinePositionMs(extrapolated, lyricMapping), lyricsOffsetMs,
                ),
            )
        }
    }
    val foreground = rememberIsForeground()
    LaunchedEffect(
        isPlaying, foreground, currentIndex, startTimes, lyricsOffsetMs,
        lyricMapping, playbackSpeed,
    ) {
        if (!isPlaying || !foreground) return@LaunchedEffect
        val activation = glassNextLyricActivationMs(startTimes, currentIndex)
            ?: return@LaunchedEffect
        fun extrapolatedNow(): Long {
            val reading = positionState.value
            if (reading.sampledAtNanos <= 0L) return reading.positionMs
            val ageMs = ((System.nanoTime() - reading.sampledAtNanos) / 1_000_000L)
                .coerceIn(0L, 1_000L)
            return reading.positionMs + (ageMs * playbackSpeed).toLong()
        }
        while (isActive) {
            if (!positionState.value.advancing) {
                delay(250L)
                continue
            }
            val waitMs = glassLyricFrameDelayMs(
                activation, extrapolatedNow(), lyricsOffsetMs,
                mapping = lyricMapping, speed = playbackSpeed,
            )
            if (waitMs > 0L) {
                // Recheck often enough that a seek is not slept through.
                delay(minOf(waitMs, 250L))
                continue
            }
            while (isActive && positionState.value.advancing) {
                withFrameNanos { frameNanos = it }
                // The index flip restarts this effect; this only guards
                // a boundary the derived index somehow did not take.
                if (lyricWordPositionMs(
                        lyricTimelinePositionMs(extrapolatedNow(), lyricMapping),
                        lyricsOffsetMs,
                    ) >= activation + 1_000L
                ) {
                    break
                }
            }
        }
    }
    // Highlight is locked to the second row; no slide offset.
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val currentStyle = glassCurrentLyricStyle(MaterialTheme.typography.titleLarge)
    val lineStyle = MaterialTheme.typography.bodyLarge.copy(lineHeight = 23.sp)
    val subStyle = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp)
    // Spring the column up one row on each line change; highlight stays row two.
    val lineShift = remember { Animatable(0f) }
    var shownIndex by remember { mutableStateOf(currentIndex) }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(12.dp))) {
        val textWidthPx = with(density) { (maxWidth - 16.dp).toPx() }.toInt().coerceAtLeast(1)
        fun measured(text: String, style: TextStyle, max: Int): Float =
            with(density) {
                textMeasurer.measure(
                    text = text,
                    style = style,
                    maxLines = max,
                    constraints = Constraints(maxWidth = textWidthPx),
                ).size.height.toDp().value
            }
        // Cache survives line changes; key covers density and font scale.
        val heightCache = remember(pairs) { mutableMapOf<LyricMeasureKey, Float>() }
        fun cachedHeight(index: Int): Float {
            val current = index == currentIndex
            val key = LyricMeasureKey(
                index = index,
                mainText = pairs[index].first.text,
                subText = pairs[index].second,
                current = current,
                textWidthPx = textWidthPx,
                density = density.density,
                fontScale = density.fontScale,
                mainStyle = if (current) currentStyle else lineStyle,
                subStyle = subStyle,
            )
            if (heightCache.size > 512) heightCache.clear()
            return heightCache.getOrPut(key) {
                val (line, sub) = pairs[index]
                val main = measured(line.text, key.mainStyle, 3)
                val subHeight = sub?.let { measured(it, subStyle, 2) } ?: 0f
                main + subHeight + 6f
            }
        }
        val first = (currentIndex - 1).coerceAtLeast(0)
        var last = currentIndex
        var used = (if (currentIndex > 0) cachedHeight(first) else 34f) +
            cachedHeight(currentIndex)
        while (last + 1 <= pairs.lastIndex &&
            used + 5f + cachedHeight(last + 1) <= maxHeight.value
        ) {
            last++
            used += 5f + cachedHeight(last)
        }
        LaunchedEffect(currentIndex) {
            if (currentIndex == shownIndex + 1) {
                lineShift.snapTo(cachedHeight(first) + 5f)
                lineShift.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 210f))
            } else if (currentIndex != shownIndex) {
                lineShift.snapTo(0f)
            }
            shownIndex = currentIndex
        }
        Column(
            Modifier.fillMaxWidth().graphicsLayer {
                translationY = with(density) { lineShift.value.dp.toPx() }
            },
            verticalArrangement = Arrangement.spacedBy(5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (currentIndex == 0) Spacer(Modifier.height(34.dp))
            for (index in first..last) {
                val (line, sub) = pairs[index]
                val current = index == currentIndex
                val edge = (index == first && currentIndex > 0) || index == last
                val rowAlphaState = animateFloatAsState(
                    when {
                        edge -> 0.34f
                        !current -> 0.42f
                        else -> 1f
                    },
                    spring(dampingRatio = 0.9f, stiffness = 260f),
                    label = "lyricAlpha",
                )
                val rowBlurState = animateFloatAsState(
                    when {
                        policy.lyricBlurScale <= 0.35f -> 0f
                        edge -> 2.8f * policy.lyricBlurScale
                        !current -> 1.6f * policy.lyricBlurScale
                        else -> 0f
                    },
                    spring(dampingRatio = 0.9f, stiffness = 260f),
                    label = "lyricBlur",
                )
                Column(
                    Modifier.fillMaxWidth()
                        .graphicsLayer {
                            // Deferred read: spring frames stay in the layer.
                            alpha = rowAlphaState.value
                            val blurPx = rowBlurState.value * density.density
                            renderEffect = if (blurPx > 0.05f) {
                                BlurEffect(blurPx, blurPx, TileMode.Decal)
                            } else {
                                null
                            }
                        }
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            if (durationMs > 0L) {
                                onSeekFraction(
                                    glassLyricSeekFraction(
                                        line.timeMs, lyricsOffsetMs, durationMs, lyricMapping,
                                    ),
                                )
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (current) {
                        // Smallest consumer: only this line reads position ticks.
                        GlassStageCurrentLyricLine(
                            line = line,
                            positionState = positionState,
                            isPlaying = isPlaying,
                            textShadow = textShadow,
                            ink = ink,
                            nextLineStartMs = pairs.getOrNull(index + 1)?.first?.timeMs,
                            mapping = lyricMapping,
                            speed = playbackSpeed,
                        )
                    } else {
                        Text(
                            line.text,
                            color = ink,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                shadow = textShadow,
                                lineHeight = 23.sp,
                            ),
                            maxLines = 3,
                            softWrap = true,
                            overflow = TextOverflow.Visible,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                    if (sub != null) {
                        Text(
                            sub,
                            color = ink.copy(alpha = if (current) 0.90f else 0.70f),
                            style = MaterialTheme.typography.bodySmall.copy(
                                shadow = textShadow, lineHeight = 18.sp,
                            ),
                            maxLines = 2,
                            softWrap = true,
                            overflow = TextOverflow.Visible,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}
