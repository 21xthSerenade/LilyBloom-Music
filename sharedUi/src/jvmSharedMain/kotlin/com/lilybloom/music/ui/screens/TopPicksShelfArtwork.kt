package com.lilybloom.music.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.gestures.ScrollableState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.canvas.CanvasSource
import com.lilybloom.music.ui.AppUi
import com.lilybloom.music.ui.player.CanvasArtworkPlayer
import com.lilybloom.music.ui.player.PlayerSettings
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import com.lilybloom.music.ui.components.MOTION_FRAME_GAP_MS
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.data.model.HEADER_ART_PX
import com.lilybloom.music.data.model.TopPick
import com.lilybloom.music.sharedui.resources.*
import com.lilybloom.music.ui.components.rememberBlurredBackdrop
import kotlin.math.PI
import kotlin.math.sin

/** One shine sweep across the laminated skin: 0 at the card's left edge. */
@Composable
internal fun rememberLaminatedShine(
    index: Int,
    rowState: LazyListState,
    shineEpoch: Int,
): State<Float> {
    val shine = remember { Animatable(1f) }
    val motion = LocalArtworkMotion.current
    val scrolling = LocalArtworkScrolling.current
    LaunchedEffect(shineEpoch, motion) {
        if (!motion) {
            shine.snapTo(1f)
            return@LaunchedEffect
        }
        snapshotFlow { rowState.layoutInfo.visibleItemsInfo.isNotEmpty() }.first { it }
        val info = rowState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == index }
            ?: return@LaunchedEffect
        val inView = minOf(item.offset + item.size, info.viewportEndOffset) -
            maxOf(item.offset, info.viewportStartOffset)
        if (inView < item.size * 0.55f) return@LaunchedEffect
        snapshotFlow { scrolling() }.first { !it }
        delay(minOf(index, 4) * 70L)
        shine.snapTo(0f)
        shine.animateTo(1f, tween(SHINE_SWEEP_MS, easing = FastOutSlowInEasing))
    }
    return shine.asState()
}

private const val SHINE_SWEEP_MS = 950

/** The laminated skin itself: a clear frame, a faint diagonal reflection and the. */
@Composable
internal fun LaminatedGlass(shine: State<Float>, modifier: Modifier = Modifier) {
    Box(
        modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val reflection = Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.10f),
                0.35f to Color.White.copy(alpha = 0.03f),
                0.6f to Color.Transparent,
                start = Offset.Zero,
                end = Offset(w, h),
            )
            val iridescence = Brush.linearGradient(
                0f to Color(0xFF7DE8FF).copy(alpha = 0.045f),
                0.5f to Color.Transparent,
                1f to Color(0xFFFF9DE2).copy(alpha = 0.04f),
                start = Offset(w, 0f),
                end = Offset(0f, h),
            )
            onDrawBehind {
                drawRect(reflection)
                drawRect(iridescence)
                val progress = shine.value
                if (progress < 1f) {
                    val center = -0.55f * w + progress * 2.1f * w
                    drawRect(
                        Brush.linearGradient(
                            0f to Color.Transparent,
                            0.38f to Color.White.copy(alpha = 0.05f),
                            0.5f to Color.White.copy(alpha = 0.16f),
                            0.56f to Color.White.copy(alpha = 0.07f),
                            0.72f to Color.Transparent,
                            start = Offset(center - 0.5f * w, h),
                            end = Offset(center + 0.5f * w, 0f),
                        ),
                    )
                }
                drawRoundRect(
                    brush = LaminateOuterFrameBrush,
                    topLeft = Offset(0.75.dp.toPx(), 0.75.dp.toPx()),
                    size = Size(w - 1.5.dp.toPx(), h - 1.5.dp.toPx()),
                    cornerRadius = CornerRadius(11.dp.toPx()),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
                drawRoundRect(
                    brush = LaminateInnerFrameBrush,
                    topLeft = Offset(6.dp.toPx(), 6.dp.toPx()),
                    size = Size(w - 12.dp.toPx(), h - 12.dp.toPx()),
                    cornerRadius = CornerRadius(7.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        },
    )
}

/** The laminate frame's two edge gradients; constant, so built once. */
private val LaminateOuterFrameBrush = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.42f),
        Color.White.copy(alpha = 0.14f),
        Color.White.copy(alpha = 0.22f),
    ),
)

private val LaminateInnerFrameBrush = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.26f),
        Color.White.copy(alpha = 0.05f),
    ),
)

/** A release's card, as Apple Music draws one: the cover whole, as a square at the top. */
@Composable
internal fun ReleaseArt(url: String?, modifier: Modifier, motion: CardMotionSource? = null) {
    var covered by remember { mutableFloatStateOf(0f) }
    Box(modifier.background(Color.Black)) {
        AsyncImage(
            model = rememberBlurredBackdrop(url.croppedAt(BACKDROP_SOURCE_PX).whenArtworkReady()),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.42f),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(ReleaseToneBrush),
        )
        AsyncImage(
            model = url.croppedAt(HEADER_ART_PX).whenArtworkReady(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    alpha = 1f - covered
                }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        ReleaseFadeMaskBrush,
                        blendMode = BlendMode.DstIn,
                    )
                },
        )
        CardMotion(
            motion,
            Modifier.fillMaxWidth().aspectRatio(1f),
            bottomFade = 0.22f,
            onCover = { covered = it },
        )
    }
}

/** Where a card's Apple Music clip comes from: [lookup]. */
internal class CardMotionSource(val key: Any, val lookup: suspend () -> CanvasArtwork?)

/** The artist's own looping clip, for the cards that show their face. */
internal fun TopPick.artistMotion(): CardMotionSource? {
    val channel = artistBrowseId ?: return null
    val name = artistName ?: return null
    return CardMotionSource(channel) { AppUi.host.artistMotion(channel, name) }
}

/** A card's clip over the still it sits on. */
@Composable
internal fun CardMotion(
    source: CardMotionSource?,
    modifier: Modifier,
    bottomFade: Float = 0f,
    onCover: (Float) -> Unit = {},
) {
    if (source == null || !LocalArtworkImages.current) return
    val disableSpotifyCanvas by PlayerSettings.disableSpotifyCanvas.collectAsStateWithLifecycle()
    val resolvedClip by produceState<CanvasArtwork?>(null, source.key, disableSpotifyCanvas) {
        if (disableSpotifyCanvas && value?.source == CanvasSource.SPOTIFY) value = null
        value = source.lookup()
    }
    val clip = resolvedClip?.takeIf { !disableSpotifyCanvas || it.source != CanvasSource.SPOTIFY }
    val slot = LocalClipSlot.current
    val reportFound by rememberUpdatedState(slot?.onClipFound)
    val found = clip != null
    DisposableEffect(found) {
        reportFound?.invoke(found)
        onDispose { reportFound?.invoke(false) }
    }
    val canvas = clip ?: return
    val motion = LocalArtworkMotion.current
    val mayPlay = slot?.mayPlay != false
    val scrolling = LocalArtworkScrolling.current
    var mounted by remember { mutableStateOf(false) }
    LaunchedEffect(motion, mayPlay, scrolling) {
        when {
            !mayPlay -> mounted = false
            motion -> if (!mounted) {
                delay(CLIP_START_DELAY_MS)
                snapshotFlow { scrolling() }.first { !it }
                mounted = true
            }
            else -> {
                delay(CLIP_RELEASE_DELAY_MS)
                mounted = false
            }
        }
    }
    if (!mounted) return
    CanvasArtworkPlayer(
        canvas = canvas,
        isPlaying = true,
        modifier = modifier,
        bottomFade = bottomFade,
        onCoverChanged = onCover,
        pausedForTransition = !motion || scrolling(),
    )
}

/** How long a card waits, once nothing stands in its clip's way. */
private const val CLIP_START_DELAY_MS = 400L

/** How long a clip stays paused and mounted once the page stops being looked at before its. */
private const val CLIP_RELEASE_DELAY_MS = 1_000L

/** The cover size the backdrop is cut from: it ends up 48px wide. */
private const val BACKDROP_SOURCE_PX = 160

/** Whether Top Picks' and Find Your Mood's artwork may move. */
val LocalArtworkMotion = compositionLocalOf { true }

/** Whether the page, or the row the artwork sits in. */
val LocalArtworkScrolling = staticCompositionLocalOf<() -> Boolean> { { false } }

/** [content], with [state]'s scrolling added to what [LocalArtworkScrolling] answers. */
@Composable
internal fun PausedWhileScrolling(state: ScrollableState, content: @Composable () -> Unit) {
    val outer = LocalArtworkScrolling.current
    val scrolling = remember(outer, state) { { outer() || state.isScrollInProgress } }
    CompositionLocalProvider(LocalArtworkScrolling provides scrolling, content = content)
}

/** One card's share of its row's clip: whether it [mayPlay]. */
internal class ClipSlot(val mayPlay: Boolean, val onClipFound: (Boolean) -> Unit)

/** The card's [ClipSlot], or null outside a row that shares one out. */
internal val LocalClipSlot = compositionLocalOf<ClipSlot?> { null }

/** Which of the cards with a clip the row's slot goes to: the one most fully in view. */
internal fun clipOwner(layout: LazyListLayoutInfo, hasClip: Map<Int, Boolean>): Int {
    val start = layout.viewportStartOffset
    val end = layout.viewportEndOffset
    return layout.visibleItemsInfo
        .filter { hasClip[it.index] == true && it.size > 0 }
        .maxByOrNull { (minOf(it.offset + it.size, end) - maxOf(it.offset, start)).toFloat() / it.size }
        ?.index ?: -1
}

/** Whether Top Picks may load its pictures yet. */
val LocalArtworkImages = compositionLocalOf { true }

/** This image, or nothing yet while [LocalArtworkImages] is holding pictures back. */
@Composable
internal fun String?.whenArtworkReady(): String? = if (LocalArtworkImages.current) this else null

/** One full breath of the stations' motion. */
internal const val STATION_PERIOD_MS = 9_000

/** A 0→1 loop of [periodMs], held wherever it is while [LocalArtworkMotion] is off or. */
@Composable
internal fun loopPhase(periodMs: Int): State<Float> {
    val phase = remember { mutableFloatStateOf(0f) }
    val running = LocalArtworkMotion.current
    val scrolling = LocalArtworkScrolling.current
    LaunchedEffect(running, periodMs, scrolling) {
        if (!running) return@LaunchedEffect
        var last = Long.MIN_VALUE
        while (true) {
            if (scrolling()) {
                snapshotFlow { scrolling() }.first { !it }
                last = Long.MIN_VALUE
            }
            withFrameNanos { now ->
                if (last != Long.MIN_VALUE) {
                    phase.floatValue = (phase.floatValue + (now - last) / (periodMs * 1_000_000f)) % 1f
                }
                last = now
            }
            delay(MOTION_FRAME_GAP_MS)
        }
    }
    return phase
}

/** Keeps a card's drawn artwork as a finished picture between its own frames. */
internal val RetainedArt = Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }

internal fun wave(phase: Float, offset: Float): Float = sin(2f * PI.toFloat() * (phase + offset))

/** Whatever a canvas can work out once per size rather than once per frame. */
internal class SizeCache<T : Any>(private val build: (Size) -> T) {
    private var size = Size.Unspecified
    private var value: T? = null

    fun get(current: Size): T {
        val cached = value
        if (cached != null && current == size) return cached
        size = current
        return build(current).also { value = it }
    }
}
