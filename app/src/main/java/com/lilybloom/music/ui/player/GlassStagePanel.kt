package com.lilybloom.music.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.ripple
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.State
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import com.lilybloom.music.R
import com.lilybloom.music.sharedui.resources.Res as SharedRes
import com.lilybloom.music.sharedui.resources.lyrics_not_available
import com.lilybloom.music.data.LocaleTags
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.lyrics.lyricTimelinePositionMs
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.model.PLAYER_ART_MEMORY_CACHE_KEY_EXTRA
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import android.widget.Toast
import com.lilybloom.music.playback.MusicOnlyPlayback
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.ui.player.MotionLyricLine
import com.lilybloom.music.ui.components.GlassMaterial
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.LocalAppBackdrop
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.liquidGlass
import com.lilybloom.music.ui.components.LocalLiquidGlassStaticCache
import com.lilybloom.music.ui.components.rememberVisualPerformancePolicy
import com.lilybloom.music.ui.poster.MiGanInpainter
import com.lilybloom.music.ui.poster.OrmbgSegmenter
import com.lilybloom.music.ui.rememberIsForeground
import com.lilybloom.music.ui.poster.PosterSubjectCutout
import com.lilybloom.music.ui.poster.cutOutPerson
import com.lilybloom.music.ui.poster.loadPosterPhoto
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToInt

/** Glass Stage's own artwork cache namespace; never the player's key. */

@Composable
internal fun GlassStagePanel(
    queue: List<Song>,
    queueIndex: Int,
    lyrics: List<LyricLine>?,
    lyricSubLines: List<LyricLine>?,
    position: State<ReadOnlyPlaybackPosition>,
    durationMs: Long,
    isPlaying: Boolean,
    lyricsChecked: Boolean,
    onJumpTo: (Int) -> Unit,
    onSeekFraction: (Float) -> Unit,
    style: GlassStageStyle,
    tab: GlassStagePanelTab,
    onTab: (GlassStagePanelTab) -> Unit,
    lyricSubMode: String?,
    lyricSubLoading: Boolean,
    onToggleLyricSub: (String) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ink = Color.White
    val brightPanel = style == GlassStageStyle.DarkLiquid
    val context = LocalContext.current
    val noLyricsNotice = org.jetbrains.compose.resources.stringResource(
        SharedRes.string.lyrics_not_available,
    )
    // No lyrics (or no document identity behind them): say so, never a
    // silent dead tap.
    val toggleSub: (String) -> Unit = { mode ->
        if (lyrics.isNullOrEmpty()) {
            Toast.makeText(context, noLyricsNotice, Toast.LENGTH_SHORT).show()
        } else {
            onToggleLyricSub(mode)
        }
    }
    BoxWithConstraints(
        modifier
            .then(
                if (brightPanel) {
                    // Bright photo: blur like the song card, no flat box.
                    Modifier.glassStageSurface(style, RoundedCornerShape(28.dp))
                } else {
                    Modifier
                },
            )
            .padding(top = 8.dp, start = 10.dp, end = 10.dp, bottom = 8.dp),
    ) {
        val endPad = if (maxWidth < 300.dp) 36.dp else 52.dp
        val segmentWidth = ((maxWidth - endPad - 12.dp) / 2).coerceIn(48.dp, 104.dp)
        val buttonSize = if (maxWidth < 210.dp) 34.dp else 40.dp
        // 48 dp touch around the same disc when the panel is wide enough.
        val buttonTouch = if (maxWidth >= 240.dp) 48.dp else buttonSize
        val buttonIcon = if (maxWidth < 210.dp) 18.dp else 20.dp
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Row(
            Modifier.padding(end = endPad).glassStageSurface(style, RoundedCornerShape(50)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            GlassStageSegment(
                stringResource(R.string.glass_stage_lyrics),
                tab == GlassStagePanelTab.Lyrics, ink, Modifier.width(segmentWidth),
            ) { onTab(GlassStagePanelTab.Lyrics) }
            GlassStageSegment(
                stringResource(R.string.glass_stage_queue),
                tab == GlassStagePanelTab.UpNext, ink, Modifier.width(segmentWidth),
            ) { onTab(GlassStagePanelTab.UpNext) }
        }
        }
        AnimatedContent(
            targetState = tab,
            modifier = Modifier.fillMaxWidth().weight(1f),
            transitionSpec = {
                val direction = if (targetState == GlassStagePanelTab.UpNext) 1 else -1
                (slideInHorizontally(tween(300)) { direction * it / 3 } + fadeIn(tween(300)))
                    .togetherWith(
                        slideOutHorizontally(tween(300)) { -direction * it / 3 } +
                            fadeOut(tween(220)),
                    )
            },
            label = "glassStageTab",
        ) { currentTab ->
            when (currentTab) {
                GlassStagePanelTab.Lyrics -> GlassStageLyricsColumn(
                    lyrics, lyricSubLines, position, durationMs, isPlaying, lyricsChecked,
                    onSeekFraction, style, Modifier.fillMaxSize(),
                )
                GlassStagePanelTab.UpNext -> GlassStageQueueColumn(
                    queue, queueIndex, onJumpTo, style,
                    Modifier.fillMaxSize(),
                )
            }
        }
        Row(
            Modifier.offset(x = (-10).dp).glassStageSurface(style, RoundedCornerShape(50))
                .padding(
                    horizontal = 10.dp,
                    vertical = if (buttonTouch > buttonSize) 2.dp else 6.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassStageIconButton(
                size = buttonSize,
                touchSize = buttonTouch,
                active = lyricSubMode == "roman",
                loading = lyricSubLoading && lyricSubMode == "roman",
                description = stringResource(R.string.glass_stage_romanization),
                onClick = { toggleSub("roman") },
            ) { Icon(Icons.Rounded.Language, null, tint = ink, modifier = Modifier.size(buttonIcon)) }
            GlassStageIconButton(
                size = buttonSize,
                touchSize = buttonTouch,
                active = lyricSubMode == "translate",
                loading = lyricSubLoading && lyricSubMode == "translate",
                description = stringResource(R.string.glass_stage_translate),
                onClick = { toggleSub("translate") },
            ) { Icon(Icons.Rounded.Translate, null, tint = ink, modifier = Modifier.size(buttonIcon)) }
            LyricMotionStyleButton(enabled = true, discSize = buttonSize, iconSize = buttonIcon, showActiveState = false)
            GlassStageIconButton(
                size = buttonSize,
                touchSize = buttonTouch,
                active = false,
                loading = false,
                description = stringResource(R.string.settings),
                onClick = onSettings,
            ) { Icon(Icons.Rounded.Settings, null, tint = ink, modifier = Modifier.size(buttonIcon)) }
        }
    }
    }
}

@Composable
internal fun GlassStageIconButton(
    size: Dp = 40.dp,
    touchSize: Dp = size,
    active: Boolean,
    loading: Boolean,
    description: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    Box(
        Modifier.size(touchSize).clip(CircleShape)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(size).clip(CircleShape)
                .background(
                    if (active) Color.White.copy(alpha = 0.30f) else Color.Transparent,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp,
                )
            } else icon()
        }
    }
}

internal val glassStageTextShadow = Shadow(Color.Black.copy(alpha = 0.38f), Offset(0f, 1f), 5f)

/** The only lyrics-column consumer of per-tick playback position. */
@Composable
internal fun GlassStageCurrentLyricLine(
    line: LyricLine,
    positionState: State<ReadOnlyPlaybackPosition>,
    isPlaying: Boolean,
    textShadow: Shadow,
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
        modifier = Modifier.fillMaxWidth(),
        mapping = mapping,
        speed = speed,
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
    style: GlassStageStyle = GlassStageStyle.Liquid,
    modifier: Modifier = Modifier,
) {
    val policy = rememberVisualPerformancePolicy()
    val textShadow = if (style == GlassStageStyle.DarkLiquid) {
        Shadow(Color.Black.copy(alpha = 0.74f), Offset(0f, 2f), 9f)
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
                        Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.floating_lyrics_loading),
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyLarge.copy(shadow = textShadow),
                    )
                }
            } else {
                Text(
                    stringResource(R.string.glass_stage_no_lyrics),
                    color = Color.White.copy(alpha = 0.85f),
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
                            nextLineStartMs = pairs.getOrNull(index + 1)?.first?.timeMs,
                            mapping = lyricMapping,
                            speed = playbackSpeed,
                        )
                    } else {
                        Text(
                            line.text,
                            color = Color.White,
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
                            color = Color.White.copy(alpha = if (current) 0.85f else 0.55f),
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

@Composable
internal fun GlassStageQueueColumn(
    queue: List<Song>,
    queueIndex: Int,
    onJumpTo: (Int) -> Unit,
    style: GlassStageStyle = GlassStageStyle.Liquid,
    modifier: Modifier = Modifier,
) {
    val textShadow = if (style == GlassStageStyle.DarkLiquid) {
        Shadow(Color.Black.copy(alpha = 0.74f), Offset(0f, 2f), 9f)
    } else {
        glassStageTextShadow
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val listState = rememberLazyListState()
        LaunchedEffect(queueIndex) {
            if (queueIndex in queue.indices && !listState.isScrollInProgress) {
                listState.scrollToItem(queueIndex)
            }
        }
        val rowKeys = remember(queue) {
            val seen = mutableMapOf<String, Int>()
            queue.map { item ->
                val base = item.queueEntryId ?: item.videoId
                val occurrence = seen.getOrDefault(base, 0)
                seen[base] = occurrence + 1
                "$base#$occurrence"
            }
        }
        // Autoplay radio refills this queue in the playback service when it runs out.
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(queue, key = { index, _ -> rowKeys[index] }) { index, item ->
                val current = index == queueIndex
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(if (current) Color.White.copy(alpha = 0.20f) else Color.Transparent)
                        .clickable { onJumpTo(index) }
                        .padding(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AsyncImage(rememberGlassArtRequest(item.artworkAt(192), 192), null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(42.dp).clip(RoundedCornerShape(9.dp)))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, color = Color.White, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Normal)
                        Text(item.artist, color = Color.White.copy(alpha = 0.72f), maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

