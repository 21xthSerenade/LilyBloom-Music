package com.lilybloom.music.ui.lyricvideo

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.coerceAtLeast
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.LiquidBubbleSlider
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.delay

/** The sticky preview's frame: large at the top of the setup scroll. */
@Composable
internal fun StickyPreviewFrame(
    scrollState: ScrollState,
    ratio: LyricVideoRatio,
    screenWidthDp: Int,
    screenHeightDp: Int,
    content: @Composable (Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val availableWidthDp = (screenWidthDp - 36).coerceAtLeast(1).toFloat()
    val heightByWidthDp = availableWidthDp * ratio.heightParts / ratio.widthParts
    val expandedHeightDp = minOf(screenHeightDp * 0.48f, heightByWidthDp)
    val collapsedHeightDp = minOf(screenHeightDp * 0.24f, heightByWidthDp)
    val shrinkDistanceDp = (expandedHeightDp - collapsedHeightDp).coerceAtLeast(0f)
    val shrinkFraction = if (shrinkDistanceDp > 0f) {
        val shrinkDistancePx = with(density) { shrinkDistanceDp.dp.toPx() }
        (scrollState.value / shrinkDistancePx).coerceIn(0f, 1f)
    } else {
        0f
    }
    val previewHeightDp = (expandedHeightDp - shrinkDistanceDp * shrinkFraction)
        .roundToInt().toFloat()
    val previewWidthDp = previewHeightDp * ratio.widthParts / ratio.heightParts
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        content(
            Modifier
                .size(previewWidthDp.dp, previewHeightDp.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        )
    }
}

/** The preview loop, on the song's own clock: the segment the export will cut plays under the
 * frame, the seek slider and timer follow it, and dragging the slider seeks the song itself. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun LyricVideoPreview(
    painter: LyricVideoPainter,
    sharpPainter: LyricVideoPainter? = null,
    song: com.lilybloom.music.data.model.Song,
    timeline: com.lilybloom.music.ui.player.ShareTimeline?,
    autoPlayAudio: Boolean,
    previewTick: State<Int>,
    frameModifier: Modifier,
) {
    val context = LocalContext.current
    if (timeline == null) {
        val stillPainter = sharpPainter ?: painter
        val still = remember(stillPainter) { stillPainter.render(null, null) }
        val stillImage = remember(still) { still.asImageBitmap() }
        Canvas(frameModifier) {
            previewTick.value
            stillPainter.render(null, still)
            drawImage(
                image = stillImage,
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                filterQuality = FilterQuality.Medium,
            )
        }
        return
    }
    val lengthMs = timeline.durationMs.coerceAtLeast(1L)
    val audio = remember(song.videoId) { LyricVideoAudio(context) }
    val playingState = remember(song.videoId) { mutableStateOf(autoPlayAudio) }
    val positionState = remember(timeline) { mutableLongStateOf(0L) }
    val displayedState = remember(timeline) { mutableFloatStateOf(0f) }
    val dragState = remember(timeline) { mutableStateOf<Long?>(null) }
    val audioUnavailableState = remember(timeline) { mutableStateOf(false) }
    var audioReady by remember(timeline) { mutableStateOf(false) }
    var resting by remember(timeline) { mutableStateOf(false) }
    val playingNow by rememberUpdatedState(playingState.value)

    DisposableEffect(audio) {
        onDispose { audio.release() }
    }
    LaunchedEffect(timeline) {
        positionState.longValue = 0L
        displayedState.floatValue = 0f
        dragState.value = null
        resting = false
        audioReady = false
        audioUnavailableState.value = false
        audio.onEnded = { resting = true }
        audio.onUnavailable = {
            audioReady = false
            audioUnavailableState.value = true
        }
        val loaded = audio.load(song, timeline, fromOutputMs = 0L, play = playingNow)
        audioReady = loaded
        audioUnavailableState.value = !loaded
    }
    LaunchedEffect(timeline) {
        var displayedMs = 0f
        var lastFrame = 0L
        var lastWrittenMs = 0L
        var anchorStale = true
        var seeking = false
        var seekWaitMs = 0f
        var restStartFrame: Long? = null
        var lastPublishFrame = 0L
        fun publish(force: Boolean = false, frame: Long = 0L) {
            if (!force && frame != 0L && playingNow && !resting &&
                lastPublishFrame != 0L &&
                frame - lastPublishFrame < 33_333_333L
            ) {
                return
            }
            if (frame != 0L) lastPublishFrame = frame
            displayedMs = displayedMs.coerceIn(0f, lengthMs.toFloat())
            if (displayedState.floatValue != displayedMs) {
                displayedState.floatValue = displayedMs
            }
            val rounded = displayedMs.roundToLong()
            if (positionState.longValue != rounded) {
                positionState.longValue = rounded
            }
            lastWrittenMs = rounded
        }
        while (true) {
            if (!playingNow && !resting) {
                if (positionState.longValue != lastWrittenMs) {
                    displayedMs = positionState.longValue.toFloat()
                    publish()
                }
                anchorStale = true
                lastFrame = 0L
                delay(120L)
                continue
            }
            withFrameNanos { frame ->
                val dtMs = if (lastFrame == 0L) {
                    0f
                } else {
                    ((frame - lastFrame) / 1_000_000f).coerceIn(0f, 250f)
                }
                lastFrame = frame
                if (positionState.longValue != lastWrittenMs) {
                    displayedMs = positionState.longValue.toFloat()
                    seeking = true
                    seekWaitMs = 0f
                    anchorStale = false
                }
                when {
                    resting -> {
                        displayedMs = lengthMs.toFloat()
                        publish()
                        val since = restStartFrame ?: frame.also { restStartFrame = it }
                        if ((frame - since) / 1_000_000L >= PREVIEW_REST_MS) {
                            restStartFrame = null
                            resting = false
                            displayedMs = 0f
                            publish()
                            seeking = true
                            seekWaitMs = 0f
                            if (audioReady) {
                                audio.seekToOutput(0L)
                                if (playingNow) audio.play()
                            }
                        }
                    }
                    !audioReady && !audioUnavailableState.value -> {
                        publish()
                    }
                    audioReady -> {
                        val sample = audio.outputPositionMs()
                            .coerceIn(0L, lengthMs)
                        when {
                            seeking -> {
                                if (playingNow) displayedMs += dtMs
                                seekWaitMs += dtMs
                                val error = sample - displayedMs
                                if (error in -240f..240f) {
                                    seeking = false
                                } else if (seekWaitMs > 600f) {
                                    seeking = false
                                    displayedMs = sample.toFloat()
                                }
                            }
                            anchorStale -> {
                                val error = sample - displayedMs
                                displayedMs = if (error in -240f..240f) {
                                    maxOf(displayedMs, sample.toFloat())
                                } else {
                                    sample.toFloat()
                                }
                                anchorStale = false
                            }
                            audio.isPlaying -> {
                                val predicted = displayedMs + dtMs
                                val error = sample - predicted
                                displayedMs = when {
                                    // Behind the audio by more than a
                                    // blink: snap, or the typing falls
                                    // further behind every heavy frame.
                                    error > 120f -> sample.toFloat()
                                    error < -240f -> displayedMs
                                    else -> maxOf(
                                        displayedMs,
                                        predicted + error * 0.5f,
                                    )
                                }
                            }
                            else -> {
                            }
                        }
                        publish(frame = frame)
                        if (sample >= lengthMs && !seeking) resting = true
                    }
                    else -> {
                        if (anchorStale) {
                            anchorStale = false
                        } else {
                            displayedMs += dtMs
                        }
                        if (displayedMs >= lengthMs) {
                            displayedMs = lengthMs.toFloat()
                            publish(force = true)
                            resting = true
                        } else {
                            publish(frame = frame)
                        }
                    }
                }
            }
        }
    }
    val previewBitmap = remember(painter) {
        Bitmap.createBitmap(painter.width, painter.height, Bitmap.Config.ARGB_8888)
    }
    val previewImage = remember(previewBitmap) { previewBitmap.asImageBitmap() }
    val sharpBitmap = remember(sharpPainter) {
        sharpPainter?.let {
            Bitmap.createBitmap(it.width, it.height, Bitmap.Config.ARGB_8888)
        }
    }
    val sharpImage = remember(sharpBitmap) { sharpBitmap?.asImageBitmap() }
    val chromeBitmap = remember(sharpPainter) {
        sharpPainter?.let {
            Bitmap.createBitmap(it.width, it.height, Bitmap.Config.ARGB_8888)
        }
    }
    val chromeImage = remember(chromeBitmap) { chromeBitmap?.asImageBitmap() }
    val onTogglePlay = remember(audio, timeline) {
        {
            if (playingState.value) {
                playingState.value = false
                audio.pause()
            } else {
                if (resting || positionState.longValue >= lengthMs) {
                    resting = false
                    positionState.longValue = 0L
                    displayedState.floatValue = 0f
                    if (audioReady) audio.seekToOutput(0L)
                }
                playingState.value = true
                if (audioReady) audio.play()
            }
            Unit
        }
    }
    val onSeekFinished = remember(audio, timeline) {
        { target: Long ->
            resting = false
            positionState.longValue = target.coerceIn(0L, lengthMs)
            displayedState.floatValue = positionState.longValue.toFloat()
            if (audioReady) {
                audio.seekToOutput(positionState.longValue)
                if (playingState.value) audio.play() else audio.pause()
            }
            Unit
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(frameModifier) {
            previewTick.value
            val shownMs = (dragState.value?.toFloat() ?: displayedState.floatValue)
                .coerceIn(0f, lengthMs.toFloat())
            val lite = playingState.value && dragState.value == null && !resting
            val activePainter = if (lite) painter else sharpPainter ?: painter
            val activeBitmap = if (activePainter === painter) {
                previewBitmap
            } else {
                sharpBitmap ?: previewBitmap
            }
            val activeImage = if (activePainter === painter) {
                previewImage
            } else {
                sharpImage ?: previewImage
            }
            painter.previewLite = lite
            activePainter.renderPrecise(
                timeline.trackMsAtFloat((shownMs * 1000f).roundToLong()),
                activeBitmap,
            )
            drawImage(
                image = activeImage,
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                filterQuality = FilterQuality.Medium,
            )
            if (lite && sharpPainter != null && chromeBitmap != null &&
                chromeImage != null
            ) {
                sharpPainter.renderCodeChrome(
                    timeline.trackMsAtFloat((shownMs * 1000f).roundToLong()),
                    chromeBitmap,
                )
                drawImage(
                    image = chromeImage,
                    dstSize = IntSize(
                        size.width.roundToInt(), size.height.roundToInt(),
                    ),
                    filterQuality = FilterQuality.Medium,
                )
            }
        }
        PreviewTransport(
            positionState = positionState,
            dragState = dragState,
            playingState = playingState,
            audioUnavailableState = audioUnavailableState,
            lengthMs = lengthMs,
            timeline = timeline,
            onTogglePlay = onTogglePlay,
            onSeekFinished = onSeekFinished,
        )
    }
}

/** The preview's play button, seek slider and timers. */
@Composable
private fun PreviewTransport(
    positionState: State<Long>,
    dragState: MutableState<Long?>,
    playingState: State<Boolean>,
    audioUnavailableState: State<Boolean>,
    lengthMs: Long,
    timeline: com.lilybloom.music.ui.player.ShareTimeline,
    onTogglePlay: () -> Unit,
    onSeekFinished: (Long) -> Unit,
) {
    val shownMs by remember(positionState, dragState, lengthMs) {
        derivedStateOf {
            val raw = (dragState.value ?: positionState.value).coerceIn(0L, lengthMs)
            if (raw >= lengthMs) lengthMs else (raw / 100L) * 100L
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    )
                    .clickable(role = Role.Button, onClick = onTogglePlay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (playingState.value) {
                        Icons.Rounded.Pause
                    } else {
                        Icons.Rounded.PlayArrow
                    },
                    contentDescription = stringResource(
                        if (playingState.value) R.string.pause else R.string.play,
                    ),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
            // Plain slider: the value moves with the song, and a
            // Prismal thumb squashes on its own the whole time.
            LiquidBubbleSlider(
        prismal = false,
                value = shownMs.toFloat(),
                onValueChange = { raw ->
                    dragState.value = raw.roundToInt().toLong()
                },
                onValueChangeFinished = {
                    dragState.value?.let(onSeekFinished)
                    dragState.value = null
                },
                valueRange = 0f..lengthMs.toFloat(),
                bubbleLabel = formatClockMs(shownMs),
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${formatClockMs(shownMs)} / ${formatClockMs(lengthMs)}",
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val segmentStart = timeline.segments.firstOrNull()?.first
            val segmentEnd = timeline.segments.lastOrNull()?.second
            if (segmentStart != null && segmentEnd != null) {
                Text(
                    text = stringResource(
                        R.string.poster_sound_range,
                        formatClockMs(segmentStart),
                        formatClockMs(segmentEnd),
                    ),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (audioUnavailableState.value) {
            Note(stringResource(R.string.lyric_video_preview_silent))
        }
    }
}

/** A beat on the finished verse before the preview loops back to the start. */
private const val PREVIEW_REST_MS = 1_200L
